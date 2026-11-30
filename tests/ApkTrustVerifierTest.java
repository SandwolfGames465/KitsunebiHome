package com.android.cts.kitsunebihome;
import java.io.*;
import java.util.*;
import com.android.apksig.ApkVerifier;

/** Same byte-for-byte harness runs on a JVM and via dalvikvm on API21 ART. */
public final class ApkTrustVerifierTest {
    static File dir; static byte[] a,b; static int checks;
    static byte[] read(String name) throws Exception {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try(InputStream in=new FileInputStream(new File(dir,name))) {
            byte[] buf=new byte[8192]; int n;
            while((n=in.read(buf))!=-1)out.write(buf,0,n);
        }
        return out.toByteArray();
    }
    static void check(boolean ok,String what) {checks++;if(!ok)throw new AssertionError(what);}
    static void verdict(String name,int sdk,byte[][] certs,String installer,ApkTrustVerifier.Verdict want) {
        ApkTrustVerifier.Verdict got=ApkTrustVerifier.verify(new File(dir,name+".apk"),sdk,certs,installer);
        check(got==want,name+" sdk="+sdk+" expected "+want+" got "+got);
    }
    static boolean raw(String name,int min,int max) throws Exception {
        return new ApkVerifier.Builder(new File(dir,name+".apk"))
            .setMinCheckedPlatformVersion(min).setMaxCheckedPlatformVersion(max).build().verify().isVerified();
    }
    public static void main(String[] args) throws Exception {
        String[] plain = {"", "f", "fo", "foo", "foob", "fooba", "foobar"};
        String[] encoded = {"", "Zg==", "Zm8=", "Zm9v", "Zm9vYg==", "Zm9vYmE=", "Zm9vYmFy"};
        for (int i = 0; i < plain.length; i++) {
            byte[] bytes = plain[i].getBytes("UTF-8");
            check(com.android.apksig.internal.util.Base64Compat.getEncoder().encodeToString(bytes)
                    .equals(encoded[i]), "Base64 encode vector " + i);
            check(Arrays.equals(bytes, com.android.apksig.internal.util.Base64Compat.getDecoder()
                    .decode(encoded[i])), "Base64 decode vector " + i);
            check(Arrays.equals(bytes, com.android.apksig.internal.util.Base64Compat.getDecoder()
                    .decode(encoded[i].replace("=", ""))), "Base64 unpadded vector " + i);
        }
        for (String bad : new String[]{"=AAA", "Zg=", "Zg===", "Z g==", "Zg==!", "Zg==\n", "A", "Zg==AA", "AA=A", "\u0100AAA"}) {
            boolean rejected = false;
            try { com.android.apksig.internal.util.Base64Compat.getDecoder().decode(bad); }
            catch (IllegalArgumentException expected) { rejected = true; }
            check(rejected, "Base64 reject malformed input");
        }
        dir=new File(args[0]); a=read("a.der");b=read("b.der");
        check(raw("v12",21,21),"raw API21 verification");
        for(int sdk:new int[]{21,23,24,27,28,32,33,36}) {
            verdict("v12",sdk,new byte[][]{a},null,ApkTrustVerifier.Verdict.VERIFIED);
            verdict("v123",sdk,new byte[][]{a},null,ApkTrustVerifier.Verdict.VERIFIED);
            verdict("v12",sdk,new byte[][]{b},null,ApkTrustVerifier.Verdict.SIGNER_MISMATCH);
            verdict("multi",sdk,new byte[][]{b,a},null,ApkTrustVerifier.Verdict.VERIFIED);
            verdict("multi",sdk,new byte[][]{a},null,ApkTrustVerifier.Verdict.SIGNER_MISMATCH);
            verdict("v12",sdk,new byte[][]{a,b},null,ApkTrustVerifier.Verdict.SIGNER_MISMATCH);
            verdict("payload-tampered",sdk,new byte[][]{a},null,ApkTrustVerifier.Verdict.INVALID_APK);
            verdict("unsigned",sdk,new byte[][]{a},null,ApkTrustVerifier.Verdict.INVALID_APK);
        }
        // Genuine target28 v1 remains platform-valid even on modern Android.
        for(int sdk:new int[]{21,23,24,27,28,29,30,32,33,36}) {
            check(raw("v1",sdk,sdk),"raw legacy v1 sdk="+sdk);
            verdict("v1",sdk,new byte[][]{a},null,ApkTrustVerifier.Verdict.VERIFIED);
            verdict("v1",sdk,new byte[][]{b},null,ApkTrustVerifier.Verdict.SIGNER_MISMATCH);
        }
        // Android 11+ enforces target30's minimum v2; older devices do not.
        for(int sdk:new int[]{21,24,28,29,30,33,36}) {
            boolean allowed=sdk<30;
            check(raw("target30-v1",sdk,sdk)==allowed,"raw target30 v1 sdk="+sdk);
            verdict("target30-v1",sdk,new byte[][]{a},null,allowed
                    ?ApkTrustVerifier.Verdict.VERIFIED:ApkTrustVerifier.Verdict.INVALID_APK);
            verdict("target30-v12",sdk,new byte[][]{a},null,ApkTrustVerifier.Verdict.VERIFIED);
        }
        // Removing v2 must not turn a modern-signed APK into genuine legacy v1.
        check(raw("v2-stripped",21,23),"old platforms ignore v2 stripping marker");
        verdict("v2-stripped",21,new byte[][]{a},null,ApkTrustVerifier.Verdict.VERIFIED);
        for(int sdk:new int[]{24,28,30,33,36}) {
            check(!raw("v2-stripped",sdk,sdk),"raw stripped v2 sdk="+sdk);
            verdict("v2-stripped",sdk,new byte[][]{a},null,ApkTrustVerifier.Verdict.INVALID_APK);
        }
        verdict("v3-tampered",24,new byte[][]{a},null,ApkTrustVerifier.Verdict.VERIFIED);
        verdict("v3-tampered",28,new byte[][]{a},null,ApkTrustVerifier.Verdict.INVALID_APK);
        verdict("v3-tampered",33,new byte[][]{a},null,ApkTrustVerifier.Verdict.INVALID_APK);
        check(raw("v3-tampered",24,27),"v2 must remain valid when v3 is corrupted");
        check(!raw("v3-tampered",21,33),"SDK range must catch corrupted v3");
        check(raw("v123",21,36),"valid SDK range");
        verdict("v31",28,new byte[][]{a},null,ApkTrustVerifier.Verdict.VERIFIED);
        verdict("v31",33,new byte[][]{b},null,ApkTrustVerifier.Verdict.VERIFIED);
        verdict("v31",33,new byte[][]{a},null,ApkTrustVerifier.Verdict.SIGNER_MISMATCH);
        verdict("v31",33,new byte[][]{a,b},null,ApkTrustVerifier.Verdict.SIGNER_MISMATCH);
        verdict("v31-tampered",24,new byte[][]{a},null,ApkTrustVerifier.Verdict.VERIFIED);
        verdict("v31-tampered",33,new byte[][]{b},null,ApkTrustVerifier.Verdict.INVALID_APK);
        verdict("does-not-exist",33,new byte[][]{a},"com.android.vending",ApkTrustVerifier.Verdict.PLAY_SKIPPED);
        verdict("v12",33,new byte[0][],null,ApkTrustVerifier.Verdict.INVALID_APK);
        verdict("v12",20,new byte[][]{a},null,ApkTrustVerifier.Verdict.INVALID_APK);
        System.out.println("PASS "+checks+" cryptographic trust checks, runtime="+System.getProperty("java.vm.name")+" version="+System.getProperty("java.vm.version"));
    }
}
