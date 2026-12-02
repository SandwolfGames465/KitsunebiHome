package com.android.cts.kitsunebihome;
import android.os.Parcel;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(manifest=Config.NONE,sdk=27)
public class ShizukuInstallWireRobolectricTest {
    interface Invalid {void run()throws Exception;}
    void rejected(Invalid x)throws Exception{
        try{x.run();fail("Accepted invalid install metadata");}catch(IllegalArgumentException expected){}
    }
    @Test public void canonicalCommandsHaveOnlyFixedArguments(){
        assertArrayEquals(new String[]{"help"},UpdaterShell.Operation.decode(0,0,-1).args());
        assertArrayEquals(new String[]{"install-create","-r","-S","7"},UpdaterShell.Operation.decode(1,7,-1).args());
        assertArrayEquals(new String[]{"install-write","-S","7","42","base.apk","-"},UpdaterShell.Operation.decode(2,7,42).args());
        assertArrayEquals(new String[]{"install-commit","42"},UpdaterShell.Operation.decode(3,0,42).args());
    }
    @Test public void refusesUnknownIdsAndNoncanonicalFields()throws Exception{
        rejected(()->UpdaterShell.Operation.decode(4,0,-1));
        rejected(()->UpdaterShell.Operation.decode(-1,0,-1));
        rejected(()->UpdaterShell.Operation.decode(0,1,-1));
        rejected(()->UpdaterShell.Operation.decode(0,0,0));
        rejected(()->UpdaterShell.Operation.decode(1,0,-1));
        rejected(()->UpdaterShell.Operation.decode(1,UpdaterShell.MAX_BYTES+1,-1));
        rejected(()->UpdaterShell.Operation.decode(1,1,0));
        rejected(()->UpdaterShell.Operation.decode(2,1,-1));
        rejected(()->UpdaterShell.Operation.decode(3,1,0));
        rejected(()->UpdaterShell.Operation.decode(3,0,-1));
    }
    @Test public void metadataRoundTripsWithoutAnyHostOrBinding()throws Exception{
        Parcel p=Parcel.obtain();
        try{
            ShizukuInstallWire.writeRequest(p,new ShizukuInstallWire.Request(UpdaterShell.Operation.decode(1,33,-1),null));
            p.setDataPosition(0);
            try(ShizukuInstallWire.Request r=ShizukuInstallWire.readRequest(p)){
                assertEquals(UpdaterShell.Kind.CREATE,r.operation.kind);assertEquals(33,r.operation.size);assertNull(r.input);
            }
        }finally{p.recycle();}
    }
    @Test public void writeRequiresDescriptor()throws Exception{
        rejected(()->new ShizukuInstallWire.Request(UpdaterShell.Operation.decode(2,1,0),null));
    }
    @Test public void trailingBytesAndOversizedFramesAreRejected()throws Exception{
        Parcel p=Parcel.obtain();
        try{
            ShizukuInstallWire.writeRequest(p,new ShizukuInstallWire.Request(UpdaterShell.Operation.decode(0,0,-1),null));
            p.writeInt(7);p.setDataPosition(0);rejected(()->ShizukuInstallWire.readRequest(p));
            p.setDataPosition(0);p.writeByteArray(new byte[1024]);p.setDataPosition(0);
            rejected(()->ShizukuInstallWire.readRequest(p));
        }finally{p.recycle();}
    }
}
