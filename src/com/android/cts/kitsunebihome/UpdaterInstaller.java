package com.android.cts.kitsunebihome;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Build;
import android.util.AtomicFile;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;

/** Normal app-owned PackageInstaller engine. Null/timeout/lost callbacks never clear busy. */
final class UpdaterInstaller {
    static final String ACTION="com.android.cts.kitsunebihome.UPDATE_RESULT";
    static final String CHANNEL="updater_action";
    interface Backend {
        int create(UpdaterCandidate candidate) throws Exception;
        void write(int session,InputStream bytes,long size,String hash) throws Exception;
        void commit(int session,Intent callback) throws Exception;
        void abandon(int session) throws Exception;
    }
    final Context context;
    final UpdateRebootBarrier barrier;
    UpdaterInstaller(Context c){context=c.getApplicationContext();barrier=UpdateRebootBarrier.forContext(context);}

    /** Call on a worker. Reservation is durable before create; uncertainty keeps it reserved. */
    String install(UpdaterCandidate candidate) throws Exception {return install(candidate,new AppBackend(context));}
    String install(UpdaterCandidate candidate,Backend backend) throws Exception {
        String token;
        try {
            candidate.recheckInstalled(context);
            token=barrier.reserveInstall("app",candidate.packageName,candidate.versionCode);
            if(token==null)throw new IOException("Updater/reboot is busy");
        } catch(Exception failure) {candidate.close();throw failure;}
        int session=-1;boolean commitAttempted=false;
        try {
            save(token,candidate);
            session=backend.create(candidate);
            if(!barrier.recordSession(token,session))throw new IOException("Cannot persist install session");
            try(InputStream bytes=candidate.openStream()) {backend.write(session,bytes,candidate.size,candidate.sha256);}
            candidate.recheckInstalled(context);
            commitAttempted=true;
            backend.commit(session,callback(context,token));
            return token;
        } catch(Exception failure) {
            // A create exception might mean create succeeded remotely. Keep the reservation.
            // Before commit, successful abandonment is a confirmed terminal outcome.
            if(session>=0 && !commitAttempted) {
                try {backend.abandon(session);if(barrier.finishInstall(token))deleteRecord(token);}catch(Exception ignored){}
            }
            throw failure;
        } finally {candidate.close();}
    }
    static Intent callback(Context c,String token) {
        return new Intent(c,UpdaterInstallReceiver.class).setAction(ACTION)
                .setData(new Uri.Builder().scheme("kitsunebi-update").authority("result").appendPath(token).build());
    }
    /** Worker-only. Receiver delegates through its bounded asynchronous executor. */
    boolean onResult(Intent intent) {
        UpdateRebootBarrier.State state=barrier.read();
        if(!matches(state,intent))return false;
        int status=intent.getIntExtra(PackageInstaller.EXTRA_STATUS,Integer.MIN_VALUE);
        if(status==PackageInstaller.STATUS_PENDING_USER_ACTION) {
            try {
                Intent approval=intent.getParcelableExtra(Intent.EXTRA_INTENT);
                notifyApproval(state,approval);
            } catch(Exception ignored) { /* Keep busy; caller can show the durable waiting state. */ }
            return true;
        }
        // Explicit whitelist, never interpret arbitrary future/negative/absent values as terminal.
        if(status!=PackageInstaller.STATUS_SUCCESS && status!=PackageInstaller.STATUS_FAILURE
                && status!=PackageInstaller.STATUS_FAILURE_ABORTED && status!=PackageInstaller.STATUS_FAILURE_BLOCKED
                && status!=PackageInstaller.STATUS_FAILURE_CONFLICT && status!=PackageInstaller.STATUS_FAILURE_INCOMPATIBLE
                && status!=PackageInstaller.STATUS_FAILURE_INVALID && status!=PackageInstaller.STATUS_FAILURE_STORAGE
                && status!=PackageInstaller.STATUS_FAILURE_TIMEOUT)return false;
        if(barrier.finishInstall(state)) {
            deleteRecord(state.token);
            try {((NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(state.session);}catch(Exception ignored){}
            return true;
        }
        return false;
    }
    static boolean matches(UpdateRebootBarrier.State state,Intent i) {
        if(i==null || state.kind!=UpdateRebootBarrier.Kind.INSTALL || !"app".equals(state.backend)
                || state.session<0 || !ACTION.equals(i.getAction())
                || i.getIntExtra(PackageInstaller.EXTRA_SESSION_ID,-1)!=state.session)return false;
        Uri data=i.getData();
        return data!=null && "kitsunebi-update".equals(data.getScheme()) && "result".equals(data.getAuthority())
                && data.getQuery()==null && data.getFragment()==null
                && data.getPathSegments().size()==1 && constantTime(state.token,data.getLastPathSegment());
    }
    /** Worker-only. Restart reconciliation requires exact installed version and pinned CURRENT signers. */
    boolean reconcile() {
        UpdateRebootBarrier.State state=barrier.read();
        if(state.kind!=UpdateRebootBarrier.Kind.INSTALL || !"app".equals(state.backend))return false;
        try {
            Properties p=new Properties();
            try(InputStream in=record(state.token).openRead();ByteArrayOutputStream bytes=new ByteArrayOutputStream()) {
                byte[] buffer=new byte[512];int n;
                while((n=in.read(buffer))!=-1) {
                    if(n==0 || bytes.size()+n>4096)throw new IOException("Invalid install journal size");
                    bytes.write(buffer,0,n);
                }
                p.load(new ByteArrayInputStream(bytes.toByteArray()));
            }
            if(!state.packageName.equals(p.getProperty("package"))
                    || !Long.toString(state.version).equals(p.getProperty("version")))return false;
            UpdaterCandidate.Installed installed=UpdaterCandidate.installed(context,state.packageName);
            String fingerprints=join(UpdaterCandidate.fingerprints(installed.signers));
            if("com.android.vending".equals(installed.installer) || installed.version!=state.version || !constantTime(fingerprints,p.getProperty("signers")))return false;
            if(barrier.finishInstall(state)){deleteRecord(state.token);return true;}
        }catch(Exception ignored){}
        // getSessionInfo == null is not evidence of failure, even for an app-owned session.
        return false;
    }
    private AtomicFile record(String token){return new AtomicFile(new File(context.getNoBackupFilesDir(),"updater-install-"+token+".state"));}
    private void save(String token,UpdaterCandidate candidate)throws Exception {
        Properties p=new Properties();p.setProperty("package",candidate.packageName);
        p.setProperty("version",Long.toString(candidate.versionCode));p.setProperty("sha256",candidate.sha256);
        p.setProperty("size",Long.toString(candidate.size));p.setProperty("signers",join(UpdaterCandidate.fingerprints(candidate.currentSigners)));
        AtomicFile file=record(token);FileOutputStream out=null;
        try {out=file.startWrite();p.store(out,null);out.getFD().sync();file.finishWrite(out);}
        catch(Exception e){if(out!=null)file.failWrite(out);throw e;}
    }
    private void deleteRecord(String token){record(token).delete();}
    private static String join(Set<String> values){StringBuilder b=new StringBuilder();for(String v:values){if(b.length()>0)b.append(',');b.append(v);}return b.toString();}
    private static boolean constantTime(String a,String b){try{return a!=null&&b!=null&&MessageDigest.isEqual(a.getBytes("UTF-8"),b.getBytes("UTF-8"));}catch(Exception e){return false;}}
    private void notifyApproval(UpdateRebootBarrier.State state,Intent supplied) throws Exception {
        if(supplied==null)return;
        // Resolve only system handlers. Never trust a source-provided package/component or extras.
        PackageManager pm=context.getPackageManager();
        ResolveInfo resolved=pm.resolveActivity(supplied,PackageManager.MATCH_SYSTEM_ONLY);
        if(resolved==null || resolved.activityInfo==null || resolved.activityInfo.applicationInfo==null
                || (resolved.activityInfo.applicationInfo.flags&ApplicationInfo.FLAG_SYSTEM)==0)return;
        String pkg=resolved.activityInfo.packageName;
        if(!("com.android.packageinstaller".equals(pkg)||"com.google.android.packageinstaller".equals(pkg)
                ||"com.google.android.permissioncontroller".equals(pkg)||"com.android.permissioncontroller".equals(pkg)))return;
        Intent approval=new Intent(supplied).setComponent(new ComponentName(pkg,resolved.activityInfo.name));
        approval.setSelector(null);approval.setClipData(null);
        approval.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        int flags=PendingIntent.FLAG_UPDATE_CURRENT;
        if(Build.VERSION.SDK_INT>=23)flags|=PendingIntent.FLAG_IMMUTABLE;
        PendingIntent action=PendingIntent.getActivity(context,state.session,approval,flags);
        NotificationManager nm=(NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE);
        if(Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Update approval",NotificationManager.IMPORTANCE_DEFAULT));
        Notification.Builder builder=Build.VERSION.SDK_INT>=26?new Notification.Builder(context,CHANNEL):new Notification.Builder(context);
        nm.notify(state.session,builder.setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("Update needs your approval").setContentText(state.packageName)
                .setContentIntent(action).setAutoCancel(true).build());
    }
    static PendingIntent pendingCallback(Context context,int session,Intent callback) {
        // Mutable only so the platform installer can add status/session extras. The
        // fixed explicit component, action and nonce URI cannot be filled over.
        if(session<0 || callback==null || !ACTION.equals(callback.getAction())
                || !new ComponentName(context,UpdaterInstallReceiver.class).equals(callback.getComponent())
                || callback.getData()==null || callback.getSelector()!=null)
            throw new IllegalArgumentException("Invalid private installer callback");
        int flags=PendingIntent.FLAG_UPDATE_CURRENT;
        if(Build.VERSION.SDK_INT>=31)flags|=PendingIntent.FLAG_MUTABLE;
        return PendingIntent.getBroadcast(context,session,callback,flags);
    }
    static final class AppBackend implements Backend {
        final Context context;final PackageInstaller installer;
        AppBackend(Context c){context=c;installer=c.getPackageManager().getPackageInstaller();}
        public int create(UpdaterCandidate c)throws Exception {
            PackageInstaller.SessionParams p=new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            p.setAppPackageName(c.packageName);p.setSize(c.size);
            // Request only. The OS decides capability and can always require approval.
            if(Build.VERSION.SDK_INT>=31) {
                String owner=UpdaterCandidate.installed(context,c.packageName).installer;
                if(context.getPackageName().equals(c.packageName) || context.getPackageName().equals(owner))
                    p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
            }
            return installer.createSession(p);
        }
        public void write(int id,InputStream in,long size,String hash)throws Exception {
            try(PackageInstaller.Session session=installer.openSession(id);OutputStream out=session.openWrite("base.apk",0,size)) {
                MessageDigest digest=MessageDigest.getInstance("SHA-256");byte[] b=new byte[65536];long count=0;int n;
                while((n=in.read(b))!=-1){count+=n;if(count>size)throw new IOException("Owned APK grew");out.write(b,0,n);digest.update(b,0,n);}
                if(count!=size || !hash.equals(UpdaterCandidate.hex(digest.digest())))throw new IOException("Owned APK changed");
                session.fsync(out);
            }
        }
        public void commit(int id,Intent callback)throws Exception {
            PendingIntent result=pendingCallback(context,id,callback);
            try(PackageInstaller.Session session=installer.openSession(id)){session.commit(result.getIntentSender());}
        }
        public void abandon(int id){installer.abandonSession(id);}
    }
}
