package com.android.cts.kitsunebihome;
import java.io.*;
import java.util.UUID;

/** Kernel boot identity, never wall time, process uptime, or a framework-restart counter. */
final class SetupBootIdentity {
    interface Source { String read(); }
    static final Source KERNEL = () -> {
        try (InputStream in=new FileInputStream("/proc/sys/kernel/random/boot_id")) {
            byte[] data=new byte[64];int used=0,n;
            while(used<data.length&&(n=in.read(data,used,data.length-used))>0)used+=n;
            if(used==data.length)return null;
            return valid(new String(data,0,used,"US-ASCII").trim());
        }catch(IOException|SecurityException denied){return null;}
    };
    static String valid(String id){
        if(id==null||id.length()!=36)return null;
        try{return UUID.fromString(id).toString().equals(id)?id:null;}
        catch(IllegalArgumentException bad){return null;}
    }
    private SetupBootIdentity(){}
}
