package com.android.cts.kitsunebihome;

import android.os.Parcel;

/** Versioned bounded wire format, no Bundle, Serializable, caller paths, users or argv. */
final class BackendOperationWire {
    static final String DESCRIPTOR="com.android.cts.kitsunebihome.BackendOperation.v1";
    static final int MAX_REQUEST_BYTES=512;
    static final int MAX_REPLY_BYTES=BackendOperations.MAX_OUTPUT_BYTES+128;
    static void writeRequest(Parcel p,BackendOperations.Request r){
        if(r==null)throw new IllegalArgumentException();
        p.writeInterfaceToken(DESCRIPTOR);
        p.writeInt(1);
        switch(r.kind){
            case GRANT:p.writeInt(1);p.writeInt(permissionId(r.permission));break;
            case APPOP_ALLOW:p.writeInt(2);p.writeInt(appOpId(r.appOp));break;
            case REBOOT:p.writeInt(3);p.writeInt(0);break;
            default:throw new IllegalArgumentException();
        }
    }
    static BackendOperations.Request readRequest(Parcel p){
        if(p.dataSize()>MAX_REQUEST_BYTES||p.dataAvail()<12)throw new IllegalArgumentException("Invalid request size");
        p.enforceInterface(DESCRIPTOR);
        if(p.dataAvail()!=12||p.readInt()!=1)throw new IllegalArgumentException("Invalid request schema");
        int kind=p.readInt(),value=p.readInt();
        switch(kind){
            case 1:return BackendOperations.grant(permission(value));
            case 2:return BackendOperations.allow(appOp(value));
            case 3:if(value==0)return BackendOperations.reboot();
            default:throw new IllegalArgumentException("Invalid request kind");
        }
    }
    static void writeReply(Parcel p,BackendOperations.Reply r){
        p.writeNoException();p.writeInt(1);p.writeInt(outcomeId(r.outcome));p.writeInt(r.dispatched?1:0);
        p.writeInt(r.exitCode==null?0:1);if(r.exitCode!=null)p.writeInt(r.exitCode);
        byte[] bytes=r.output();p.writeInt(bytes.length);p.writeByteArray(bytes);
    }
    static BackendOperations.Reply readReply(Parcel p){
        if(p.dataSize()>MAX_REPLY_BYTES||p.dataAvail()<28)throw new IllegalArgumentException("Invalid reply size");
        p.readException();
        if(p.readInt()!=1)throw new IllegalArgumentException("Invalid reply schema");
        BackendOperations.Outcome o=outcome(p.readInt());int sent=p.readInt(),hasExit=p.readInt();
        if((sent!=0&&sent!=1)||(hasExit!=0&&hasExit!=1))throw new IllegalArgumentException("Invalid flags");
        Integer exit=hasExit==1?p.readInt():null;
        int n=p.readInt();
        if(n<0||n>BackendOperations.MAX_OUTPUT_BYTES||p.dataAvail()<4)throw new IllegalArgumentException("Invalid output size");
        // Validate both explicit size and Parcel's own array prefix before allocating.
        int at=p.dataPosition(),encoded=p.readInt();p.setDataPosition(at);
        if(encoded!=n||p.dataAvail()!=4+((n+3)&~3))throw new IllegalArgumentException("Invalid output frame");
        byte[] bytes=new byte[n];p.readByteArray(bytes);
        if(p.dataAvail()!=0)throw new IllegalArgumentException("Trailing reply bytes");
        return new BackendOperations.Reply(o,sent==1,exit,bytes);
    }
    private static int permissionId(BackendOperations.Permission p){
        switch(p){
            case WRITE_SECURE_SETTINGS:return 1;case DUMP:return 2;case READ_PHONE_STATE:return 3;
            case READ_EXTERNAL_STORAGE:return 4;case WRITE_EXTERNAL_STORAGE:return 5;
            case READ_MEDIA_VIDEO:return 6;case READ_MEDIA_AUDIO:return 7;case POST_NOTIFICATIONS:return 8;case READ_TV_LISTINGS:return 9;
            default:throw new IllegalArgumentException();
        }
    }
    private static BackendOperations.Permission permission(int n){
        switch(n){
            case 1:return BackendOperations.Permission.WRITE_SECURE_SETTINGS;case 2:return BackendOperations.Permission.DUMP;
            case 3:return BackendOperations.Permission.READ_PHONE_STATE;case 4:return BackendOperations.Permission.READ_EXTERNAL_STORAGE;
            case 5:return BackendOperations.Permission.WRITE_EXTERNAL_STORAGE;case 6:return BackendOperations.Permission.READ_MEDIA_VIDEO;
            case 7:return BackendOperations.Permission.READ_MEDIA_AUDIO;case 8:return BackendOperations.Permission.POST_NOTIFICATIONS;
            case 9:return BackendOperations.Permission.READ_TV_LISTINGS;default:throw new IllegalArgumentException("Unknown permission");
        }
    }
    private static int appOpId(BackendOperations.AppOp a){
        switch(a){
            case SYSTEM_ALERT_WINDOW:return 1;case GET_USAGE_STATS:return 2;case MANAGE_EXTERNAL_STORAGE:return 3;
            case WRITE_SETTINGS:return 4;case REQUEST_INSTALL_PACKAGES:return 5;case SCHEDULE_EXACT_ALARM:return 6;default:throw new IllegalArgumentException();
        }
    }
    private static BackendOperations.AppOp appOp(int n){
        switch(n){
            case 1:return BackendOperations.AppOp.SYSTEM_ALERT_WINDOW;case 2:return BackendOperations.AppOp.GET_USAGE_STATS;
            case 3:return BackendOperations.AppOp.MANAGE_EXTERNAL_STORAGE;case 4:return BackendOperations.AppOp.WRITE_SETTINGS;
            case 5:return BackendOperations.AppOp.REQUEST_INSTALL_PACKAGES;
            case 6:return BackendOperations.AppOp.SCHEDULE_EXACT_ALARM;default:throw new IllegalArgumentException("Unknown appop");
        }
    }
    private static int outcomeId(BackendOperations.Outcome o){
        switch(o){
            case COMPLETED:return 1;case REFUSED:return 2;case UNSUPPORTED:return 3;case BUSY:return 4;
            case TIMED_OUT_UNKNOWN:return 5;case DISCONNECTED_UNKNOWN:return 6;case FAILED:return 7;default:throw new IllegalArgumentException();
        }
    }
    private static BackendOperations.Outcome outcome(int n){
        switch(n){
            case 1:return BackendOperations.Outcome.COMPLETED;case 2:return BackendOperations.Outcome.REFUSED;
            case 3:return BackendOperations.Outcome.UNSUPPORTED;case 4:return BackendOperations.Outcome.BUSY;
            case 5:return BackendOperations.Outcome.TIMED_OUT_UNKNOWN;case 6:return BackendOperations.Outcome.DISCONNECTED_UNKNOWN;
            case 7:return BackendOperations.Outcome.FAILED;default:throw new IllegalArgumentException("Unknown outcome");
        }
    }
    private BackendOperationWire(){}
}
