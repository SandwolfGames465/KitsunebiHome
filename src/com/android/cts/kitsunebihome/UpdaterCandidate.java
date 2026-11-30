package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.pm.*;
import android.os.Build;
import com.android.apksig.apk.ApkUtils;
import java.io.*;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;

/** Owned, unlinked, read-only APK. No caller pathname is ever approved for later use. */
final class UpdaterCandidate implements Closeable {
    static final long MAX_BYTES = 512L * 1024 * 1024;
    final String packageName, sha256;
    final long versionCode, size;
    final int minSdk;
    final byte[][] currentSigners;
    private FileInputStream owned;
    private boolean claimed;
    private UpdaterCandidate(String pkg, long version, long length, String hash, int min,
                             byte[][] signers, FileInputStream bytes) {
        packageName=pkg;versionCode=version;size=length;sha256=hash;minSdk=min;
        currentSigners=copy(signers);owned=bytes;
    }
    static final class Installed {
        final long version;
        final String installer;
        final byte[][] signers;
        Installed(long v,String i,byte[][] s) { version=v;installer=i;signers=s; }
    }
    @SuppressWarnings("deprecation")
    static Installed installed(Context context,String pkg) throws Exception {
        PackageManager pm=context.getPackageManager();
        PackageInfo p=pm.getPackageInfo(pkg,Build.VERSION.SDK_INT>=28
                ? PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES);
        Signature[] signatures=Build.VERSION.SDK_INT>=28
                ? (p.signingInfo==null?null:p.signingInfo.getApkContentsSigners()):p.signatures;
        if(signatures==null || signatures.length==0)throw new IOException("Installed current signers unavailable");
        byte[][] der=new byte[signatures.length][];
        for(int i=0;i<der.length;i++)der[i]=signatures[i].toByteArray();
        String installer=Build.VERSION.SDK_INT>=30
                ? pm.getInstallSourceInfo(pkg).getInstallingPackageName():pm.getInstallerPackageName(pkg);
        return new Installed(version(p),installer,der);
    }
    /** expectedSize -1 and expectedHash null are permitted only for explicit direct/GitHub sources. */
    static UpdaterCandidate verify(Context context,InputStream download,String expectedPackage,
                                   long expectedSize,String expectedHash) throws Exception {
        Installed installed=installed(context,expectedPackage);
        if("com.android.vending".equals(installed.installer))throw new IOException("Play-installed app skipped");
        if(expectedSize==0 || expectedSize < -1 || expectedSize>MAX_BYTES)throw new IOException("Invalid expected size");
        if(expectedHash!=null && !expectedHash.matches("(?i)[0-9a-f]{64}"))throw new IOException("Invalid SHA-256");
        File dir=new File(context.getNoBackupFilesDir(),"updater-private");
        if(!dir.isDirectory() && !dir.mkdirs())throw new IOException("Private candidate directory unavailable");
        File file=File.createTempFile("candidate-",".apk",dir);
        FileInputStream retained=null;
        try {
            MessageDigest digest=MessageDigest.getInstance("SHA-256");long count=0;
            long started=System.nanoTime();
            try(FileOutputStream out=new FileOutputStream(file)) {
                byte[] buffer=new byte[65536];int n;
                while((n=download.read(buffer))!=-1) {
                    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("APK download cancelled");
                    if(n==0 || System.nanoTime()-started>120000000000L)throw new IOException("APK download made no bounded progress");
                    count+=n;
                    if(count>MAX_BYTES || (expectedSize>=0 && count>expectedSize))throw new IOException("APK exceeds size limit");
                    out.write(buffer,0,n);digest.update(buffer,0,n);
                }
                out.getFD().sync();
            }
            String hash=hex(digest.digest());
            if(count==0 || (expectedSize>=0 && count!=expectedSize)
                    || (expectedHash!=null && !hash.equalsIgnoreCase(expectedHash)))throw new IOException("APK size/hash mismatch");
            if(!file.setReadOnly())throw new IOException("Cannot seal private candidate");
            if(ApkTrustVerifier.verify(file,Build.VERSION.SDK_INT,installed.signers,installed.installer)
                    !=ApkTrustVerifier.Verdict.VERIFIED)throw new IOException("APK signature verification refused");
            PackageInfo archive=context.getPackageManager().getPackageArchiveInfo(file.getAbsolutePath(),0);
            if(archive==null || !expectedPackage.equals(archive.packageName))throw new IOException("Wrong APK package");
            long version=version(archive);
            if(version<=installed.version)throw new IOException("APK is not a newer version");
            int min;
            try(ZipFile zip=new ZipFile(file)) {
                ZipEntry manifest=zip.getEntry("AndroidManifest.xml");
                if(manifest==null)throw new IOException("Missing manifest");
                try(InputStream in=zip.getInputStream(manifest);ByteArrayOutputStream out=new ByteArrayOutputStream()) {
                    byte[] b=new byte[8192];int n;
                    while((n=in.read(b))!=-1){if(out.size()+n>4*1024*1024)throw new IOException("Manifest too large");out.write(b,0,n);}
                    min=ApkUtils.getMinSdkVersionFromBinaryAndroidManifest(ByteBuffer.wrap(out.toByteArray()));
                }
            }
            if(min>Build.VERSION.SDK_INT)throw new IOException("APK needs newer Android");
            retained=new FileInputStream(file);
            if(!file.delete())throw new IOException("Cannot unlink owned candidate");
            UpdaterCandidate candidate=new UpdaterCandidate(expectedPackage,version,count,hash,min,installed.signers,retained);
            retained=null;return candidate;
        } finally { if(retained!=null)retained.close();file.delete(); }
    }
    synchronized InputStream openStream() throws IOException {
        if(claimed || owned==null)throw new IOException("Candidate stream already consumed/closed");
        claimed=true;return owned;
    }
    void recheckInstalled(Context context) throws Exception {
        Installed now=installed(context,packageName);
        if("com.android.vending".equals(now.installer) || now.version>=versionCode
                || !sameSigners(now.signers,currentSigners))throw new IOException("Installed app changed; verify again");
    }
    public synchronized void close() throws IOException {if(owned!=null){owned.close();owned=null;}}
    @SuppressWarnings("deprecation") static long version(PackageInfo p) {
        return Build.VERSION.SDK_INT>=28?p.getLongVersionCode():(p.versionCode & 0xffffffffL);
    }
    static boolean sameSigners(byte[][] a,byte[][] b) throws Exception {
        return fingerprints(a).equals(fingerprints(b));
    }
    static Set<String> fingerprints(byte[][] signers) throws Exception {
        if(signers==null || signers.length==0)throw new IOException("No current signers");
        Set<String> set=new TreeSet<>();for(byte[] s:signers){if(s==null || s.length==0)throw new IOException("Empty signer");set.add(hex(MessageDigest.getInstance("SHA-256").digest(s)));}return set;
    }
    static String hex(byte[] bytes){StringBuilder s=new StringBuilder();for(byte b:bytes)s.append("0123456789abcdef".charAt((b&255)>>>4)).append("0123456789abcdef".charAt(b&15));return s.toString();}
    private static byte[][] copy(byte[][] a){byte[][] c=new byte[a.length][];for(int i=0;i<a.length;i++)c[i]=a[i].clone();return c;}
}
