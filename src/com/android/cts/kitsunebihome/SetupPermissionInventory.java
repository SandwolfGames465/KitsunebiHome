package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.pm.*;
import android.app.*;
import android.os.*;
import android.provider.Settings;
import java.util.*;

/** Installed merged manifest, not a copied list. No granting occurs during inspection. */
final class SetupPermissionInventory {
    enum Grantability { INSTALL_TIME, RUNTIME, DEVELOPMENT, SPECIAL_ACCESS, SIGNATURE_ONLY, MANAGER_AUTHORIZATION, UNKNOWN }
    enum State { GRANTED, DENIED, UNSUPPORTED, READBACK_FAILED }
    static final class Entry {
        final String permission;
        final Grantability grantability;
        final State state;
        final BackendOperations.Request request;
        Entry(String p,Grantability g,State s,BackendOperations.Request r){permission=p;grantability=g;state=s;request=r;}
    }
    interface Platform {
        String[] requested() throws Exception;
        int protection(String p) throws Exception;
        State permission(String p) throws Exception;
        State special(BackendOperations.AppOp op) throws Exception;
        int sdk();
    }
    static List<Entry> inspect(Platform p) throws Exception {
        String[] requested=p.requested();
        if(requested==null)return Collections.emptyList();
        List<Entry> result=new ArrayList<>();
        for(String name:new LinkedHashSet<String>(Arrays.asList(requested))){
            Grantability kind=Grantability.UNKNOWN;State state;BackendOperations.Request request=null;
            try {
                if(name==null)throw new IllegalArgumentException();
                BackendOperations.AppOp op=op(name,p.sdk());
                int protection=p.protection(name);
                int base=protection & PermissionInfo.PROTECTION_MASK_BASE;
                if(name.equals("moe.shizuku.manager.permission.API_V23"))kind=Grantability.MANAGER_AUTHORIZATION;
                else if(op!=null){kind=Grantability.SPECIAL_ACCESS;request=BackendOperations.allow(op);}
                else if(base==PermissionInfo.PROTECTION_NORMAL)kind=Grantability.INSTALL_TIME;
                else if(base==PermissionInfo.PROTECTION_DANGEROUS)kind=Grantability.RUNTIME;
                else if((protection & PermissionInfo.PROTECTION_FLAG_DEVELOPMENT)!=0)kind=Grantability.DEVELOPMENT;
                else kind=Grantability.SIGNATURE_ONLY;
                if(kind==Grantability.RUNTIME||kind==Grantability.DEVELOPMENT){
                    for(BackendOperations.Permission perm:BackendOperations.Permission.values())
                        if(perm.platformName().equals(name))request=BackendOperations.grant(perm);
                }
                // Explicit SDK bounds are not inferred from a grant bit on a newer OS.
                boolean obsolete=name.equals("android.permission.WRITE_EXTERNAL_STORAGE")&&p.sdk()>29
                    ||name.equals("android.permission.READ_EXTERNAL_STORAGE")&&p.sdk()>32;
                if(obsolete){state=State.UNSUPPORTED;request=null;}
                else state=op!=null?p.special(op):p.permission(name);
            } catch(PackageManager.NameNotFoundException unsupported){state=State.UNSUPPORTED;request=null;}
            catch(Exception failed){state=State.READBACK_FAILED;request=null;}
            result.add(new Entry(name,kind,state,request));
        }
        return Collections.unmodifiableList(result);
    }
    private static BackendOperations.AppOp op(String p,int sdk){
        if(p.equals("android.permission.PACKAGE_USAGE_STATS"))return BackendOperations.AppOp.GET_USAGE_STATS;
        if(p.equals("android.permission.SYSTEM_ALERT_WINDOW"))return BackendOperations.AppOp.SYSTEM_ALERT_WINDOW;
        if(p.equals("android.permission.WRITE_SETTINGS"))return BackendOperations.AppOp.WRITE_SETTINGS;
        if(sdk>=26&&p.equals("android.permission.REQUEST_INSTALL_PACKAGES"))return BackendOperations.AppOp.REQUEST_INSTALL_PACKAGES;
        if(sdk>=30&&p.equals("android.permission.MANAGE_EXTERNAL_STORAGE"))return BackendOperations.AppOp.MANAGE_EXTERNAL_STORAGE;
        if(sdk>=31&&p.equals("android.permission.SCHEDULE_EXACT_ALARM"))return BackendOperations.AppOp.SCHEDULE_EXACT_ALARM;
        return null;
    }
    static Platform android(final Context c){
        return new Platform(){
            final PackageManager pm=c.getPackageManager();
            public int sdk(){return Build.VERSION.SDK_INT;}
            public String[] requested()throws Exception{
                if(!BackendOperations.OWN_PACKAGE.equals(c.getPackageName()))throw new SecurityException();
                return pm.getPackageInfo(c.getPackageName(),PackageManager.GET_PERMISSIONS).requestedPermissions;
            }
            public int protection(String p)throws Exception{return pm.getPermissionInfo(p,0).protectionLevel;}
            public State permission(String p){return pm.checkPermission(p,c.getPackageName())==PackageManager.PERMISSION_GRANTED?State.GRANTED:State.DENIED;}
            public State special(BackendOperations.AppOp op){
                switch(op){
                    case SYSTEM_ALERT_WINDOW:
                        return state(Build.VERSION.SDK_INT>=23?Settings.canDrawOverlays(c):permission("android.permission.SYSTEM_ALERT_WINDOW")==State.GRANTED);
                    case WRITE_SETTINGS:
                        return state(Build.VERSION.SDK_INT>=23?Settings.System.canWrite(c):permission("android.permission.WRITE_SETTINGS")==State.GRANTED);
                    case REQUEST_INSTALL_PACKAGES:
                        return state(Build.VERSION.SDK_INT>=26&&pm.canRequestPackageInstalls());
                    case MANAGE_EXTERNAL_STORAGE:
                        return state(Build.VERSION.SDK_INT>=30&&Environment.isExternalStorageManager());
                    case SCHEDULE_EXACT_ALARM:
                        if(Build.VERSION.SDK_INT<31)return State.UNSUPPORTED;
                        AlarmManager alarm=(AlarmManager)c.getSystemService(Context.ALARM_SERVICE);
                        return alarm==null?State.READBACK_FAILED:state(alarm.canScheduleExactAlarms());
                    case GET_USAGE_STATS:
                        AppOpsManager ops=(AppOpsManager)c.getSystemService(Context.APP_OPS_SERVICE);
                        if(ops==null)return State.READBACK_FAILED;
                        int mode=ops.checkOpNoThrow("android:get_usage_stats",android.os.Process.myUid(),c.getPackageName());
                        return mode==AppOpsManager.MODE_ALLOWED?State.GRANTED:
                            mode==AppOpsManager.MODE_DEFAULT?permission("android.permission.PACKAGE_USAGE_STATS"):State.DENIED;
                    default:return State.UNSUPPORTED;
                }
            }
        };
    }
    private static State state(boolean granted){return granted?State.GRANTED:State.DENIED;}
    private SetupPermissionInventory(){}
}
