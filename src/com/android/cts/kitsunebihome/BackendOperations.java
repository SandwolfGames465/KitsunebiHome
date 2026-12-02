package com.android.cts.kitsunebihome;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/** Unwired operation protocol. Identity readiness never supplies operation capabilities.
 * No caller-selected package, user, path, shell text, timeout or output allocation.
 * Install streaming and session ownership are deliberately outside this first protocol slice. */
final class BackendOperations {
    static final String OWN_PACKAGE="com.android.cts.kitsunebihome";
    static final int MAX_OUTPUT_BYTES=65536;
    enum Capability { GRANT_OWN_PERMISSION, SET_OWN_APPOP, REBOOT }
    enum Permission {
        WRITE_SECURE_SETTINGS, DUMP, READ_PHONE_STATE,
        READ_EXTERNAL_STORAGE, WRITE_EXTERNAL_STORAGE,
        READ_MEDIA_VIDEO, READ_MEDIA_AUDIO, POST_NOTIFICATIONS, READ_TV_LISTINGS;
        String platformName(){return "android.permission."+name();}
    }
    enum AppOp {
        SYSTEM_ALERT_WINDOW, GET_USAGE_STATS, MANAGE_EXTERNAL_STORAGE,
        WRITE_SETTINGS, REQUEST_INSTALL_PACKAGES, SCHEDULE_EXACT_ALARM
    }
    enum Kind { GRANT, APPOP_ALLOW, REBOOT }
    enum Outcome {
        COMPLETED, REFUSED, UNSUPPORTED, BUSY, TIMED_OUT_UNKNOWN, DISCONNECTED_UNKNOWN, FAILED
    }
    static final class Request {
        final Kind kind;
        final Permission permission;
        final AppOp appOp;
        private Request(Kind k,Permission p,AppOp a){kind=k;permission=p;appOp=a;}
        Capability capability(){
            switch(kind){
                case GRANT:return Capability.GRANT_OWN_PERMISSION;
                case APPOP_ALLOW:return Capability.SET_OWN_APPOP;
                case REBOOT:return Capability.REBOOT;
                default:throw new AssertionError();
            }
        }
        long timeoutMs(){return kind==Kind.REBOOT?10000:15000;}
        boolean mutates(){return true;}
        String[] argv(){
            // Derived locally, never from an IPC request or a selected Android user.
            return argvForUser(android.os.Process.myUid()/100000);
        }
        String[] argvForVerifiedTarget(BackendOperationTarget target){
            if(target==null||!target.executionIdentityMatches())throw new SecurityException("Verified current host required");
            return argvForUser(target.userId);
        }
        private String[] argvForUser(int userId){
            String user=Integer.toString(userId);
            switch(kind){
                case GRANT:return new String[]{"pm","grant","--user",user,OWN_PACKAGE,permission.platformName()};
                case APPOP_ALLOW:return new String[]{"appops","set","--user",user,OWN_PACKAGE,appOp.name(),"allow"};
                case REBOOT:return new String[]{"reboot"};
                default:throw new AssertionError();
            }
        }
    }
    static Request grant(Permission p){
        if(p==null)throw new IllegalArgumentException("Permission required");
        return new Request(Kind.GRANT,p,null);
    }
    static Request allow(AppOp a){
        if(a==null)throw new IllegalArgumentException("AppOp required");
        return new Request(Kind.APPOP_ALLOW,null,a);
    }
    static Request reboot(){return new Request(Kind.REBOOT,null,null);}

    /** Explicit per-operation evidence supplied by a future provider adapter, not identity status.
     * This immutable set is never inferred from BackendSessions.Status.READY or UID zero. */
    static final class Capabilities {
        private final Set<Capability> values;
        Capabilities(Set<Capability> input){
            if(input==null)throw new IllegalArgumentException("Capabilities required");
            EnumSet<Capability> copy=EnumSet.noneOf(Capability.class);
            copy.addAll(input);values=Collections.unmodifiableSet(copy);
        }
        boolean supports(Request request){return request!=null&&values.contains(request.capability());}
    }
    static final class Reply {
        final Outcome outcome;
        final boolean dispatched;
        final Integer exitCode;
        private final byte[] output;
        Reply(Outcome result,boolean sent,Integer exit,byte[] bytes){
            if(result==null||bytes==null||bytes.length>MAX_OUTPUT_BYTES)
                throw new IllegalArgumentException("Bounded reply required");
            if(result==Outcome.COMPLETED&&(!sent||exit==null))
                throw new IllegalArgumentException("Completion requires dispatch and exit evidence");
            if((result==Outcome.TIMED_OUT_UNKNOWN||result==Outcome.DISCONNECTED_UNKNOWN)&&exit!=null)
                throw new IllegalArgumentException("Unknown completion has no terminal exit evidence");
            if((result==Outcome.REFUSED||result==Outcome.UNSUPPORTED||result==Outcome.BUSY)
                    &&(sent||exit!=null))throw new IllegalArgumentException("Refusal cannot dispatch");
            outcome=result;dispatched=sent;exitCode=exit;output=bytes.clone();
        }
        byte[] output(){return output.clone();}
        // This is command-level success only, not permission readback or reboot completion.
        boolean commandSucceeded(){return outcome==Outcome.COMPLETED&&exitCode!=null&&exitCode==0;}
        boolean requiresReconciliation(){
            return dispatched&&(outcome==Outcome.TIMED_OUT_UNKNOWN||outcome==Outcome.DISCONNECTED_UNKNOWN);
        }
    }
    private BackendOperations(){}
}
