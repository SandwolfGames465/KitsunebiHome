package com.android.cts.kitsunebihome;

import java.io.IOException;
import dadb.AdbStream;
import okio.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=28)
public class BoundedAdbShellRobolectricTest {
    static AdbStream stream(final Buffer bytes){
        return new AdbStream(){
            public BufferedSource getSource(){return bytes;}
            public BufferedSink getSink(){throw new AssertionError("Reader must not write");}
            public void close(){throw new AssertionError("Caller owns closure");}
        };
    }
    static void packet(Buffer b,int id,byte[] data){
        b.writeByte(id);b.writeIntLe(data.length);b.write(data);
    }
    static void exit(Buffer b,int code){packet(b,3,new byte[]{(byte)code});}
    void rejected(Buffer b){
        try{BoundedAdbShell.readExit(stream(b));fail("Invalid/incomplete response accepted");}
        catch(IOException|IllegalStateException expected){}
    }
    @Test public void stdoutAndStderrDoNotBecomeExitEvidence()throws Exception{
        Buffer b=new Buffer();packet(b,1,new byte[]{1,2,3});packet(b,2,new byte[]{4,5});exit(b,7);
        assertEquals(7,BoundedAdbShell.readExit(stream(b)));
    }
    @Test public void exitUnsignedByte()throws Exception{
        Buffer b=new Buffer();exit(b,255);assertEquals(255,BoundedAdbShell.readExit(stream(b)));
    }
    @Test public void eofWithoutExitIsUnknown(){Buffer b=new Buffer();packet(b,1,new byte[]{1});rejected(b);}
    @Test public void hugeDeclaredPayloadCannotAccumulateHugeBuffer(){
        Buffer b=new Buffer();b.writeByte(1);b.writeIntLe(Integer.MAX_VALUE);
        b.write(new byte[BackendOperations.MAX_OUTPUT_BYTES*2]);rejected(b);
        assertTrue(b.size()>=BackendOperations.MAX_OUTPUT_BYTES);
    }
    @Test public void cumulativeOutputIsBounded(){
        Buffer b=new Buffer();byte[] chunk=new byte[4096];
        for(int i=0;i<20;i++)packet(b,1,chunk);
        exit(b,0);rejected(b);
    }
    @Test public void emptyFramesConsumeBudget(){
        Buffer b=new Buffer();for(int i=0;i<14000;i++)packet(b,1,new byte[0]);
        exit(b,0);rejected(b);
    }
    @Test public void exactWireBudgetAcceptsExit()throws Exception{
        Buffer b=new Buffer();packet(b,1,new byte[BackendOperations.MAX_OUTPUT_BYTES-11]);exit(b,0);
        assertEquals(0,BoundedAdbShell.readExit(stream(b)));
    }
    @Test public void overBudgetExitIsNotSuccess(){
        Buffer b=new Buffer();packet(b,1,new byte[BackendOperations.MAX_OUTPUT_BYTES-10]);exit(b,0);rejected(b);
    }
    @Test public void malformedExitLengthFails(){Buffer b=new Buffer();packet(b,3,new byte[2]);rejected(b);}
    @Test public void unknownFrameTypeFails(){Buffer b=new Buffer();packet(b,99,new byte[0]);rejected(b);}
}
