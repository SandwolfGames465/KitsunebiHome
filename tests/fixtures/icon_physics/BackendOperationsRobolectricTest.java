package com.android.cts.kitsunebihome;

import java.util.EnumSet;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(manifest=Config.NONE,sdk=28)
public class BackendOperationsRobolectricTest {
    @Test public void grantsOnlyTargetOwnPackageAndUser(){
        for(BackendOperations.Permission p:BackendOperations.Permission.values()){
            String[] a=BackendOperations.grant(p).argv();
            assertArrayEquals(new String[]{"pm","grant","--user",
                Integer.toString(android.os.Process.myUid()/100000),
                BackendOperations.OWN_PACKAGE,"android.permission."+p.name()},a);
        }
    }
    @Test public void appopsOnlyAllowOwnPackage(){
        for(BackendOperations.AppOp op:BackendOperations.AppOp.values()){
            String[] a=BackendOperations.allow(op).argv();
            assertEquals("appops",a[0]);assertEquals(BackendOperations.OWN_PACKAGE,a[4]);
            assertEquals(op.name(),a[5]);assertEquals("allow",a[6]);
        }
    }
    @Test public void rebootHasNoArguments(){assertArrayEquals(new String[]{"reboot"},BackendOperations.reboot().argv());}
    @Test(expected=IllegalArgumentException.class) public void nullPermissionRejected(){BackendOperations.grant(null);}
    @Test(expected=IllegalArgumentException.class) public void nullAppopRejected(){BackendOperations.allow(null);}
    @Test public void identityDoesNotCreateOperationCapability(){
        BackendSessions.Snapshot identity=new BackendSessions.Snapshot(BackendSessions.Provider.ROOT,BackendSessions.Status.READY,0);
        assertTrue(identity.supports(BackendSessions.Capability.IDENTITY));
        assertFalse(new BackendOperations.Capabilities(EnumSet.noneOf(BackendOperations.Capability.class)).supports(BackendOperations.reboot()));
    }
    @Test public void capabilitiesAreSpecificAndCopied(){
        EnumSet<BackendOperations.Capability> source=EnumSet.of(BackendOperations.Capability.GRANT_OWN_PERMISSION);
        BackendOperations.Capabilities caps=new BackendOperations.Capabilities(source);source.add(BackendOperations.Capability.REBOOT);
        assertTrue(caps.supports(BackendOperations.grant(BackendOperations.Permission.DUMP)));
        assertFalse(caps.supports(BackendOperations.reboot()));assertFalse(caps.supports(null));
    }
    @Test public void timeoutsFixedAndBounded(){
        assertEquals(15000,BackendOperations.grant(BackendOperations.Permission.DUMP).timeoutMs());
        assertEquals(15000,BackendOperations.allow(BackendOperations.AppOp.SYSTEM_ALERT_WINDOW).timeoutMs());
        assertEquals(10000,BackendOperations.reboot().timeoutMs());
    }
    @Test public void outputDefensivelyCopied(){
        byte[] input={1};BackendOperations.Reply r=new BackendOperations.Reply(BackendOperations.Outcome.COMPLETED,true,0,input);
        input[0]=2;byte[] read=r.output();read[0]=3;assertEquals(1,r.output()[0]);assertTrue(r.commandSucceeded());
    }
    @Test(expected=IllegalArgumentException.class) public void outputTooLargeRejected(){
        new BackendOperations.Reply(BackendOperations.Outcome.FAILED,true,1,new byte[BackendOperations.MAX_OUTPUT_BYTES+1]);
    }
    @Test(expected=IllegalArgumentException.class) public void completionNeedsDispatchEvidence(){
        new BackendOperations.Reply(BackendOperations.Outcome.COMPLETED,false,0,new byte[0]);
    }
    @Test(expected=IllegalArgumentException.class) public void refusalCannotDispatch(){
        new BackendOperations.Reply(BackendOperations.Outcome.REFUSED,true,null,new byte[0]);
    }
    @Test public void timeoutAndDisconnectCannotCountAsSuccess(){
        for(BackendOperations.Outcome o:new BackendOperations.Outcome[]{BackendOperations.Outcome.TIMED_OUT_UNKNOWN,BackendOperations.Outcome.DISCONNECTED_UNKNOWN}){
            BackendOperations.Reply r=new BackendOperations.Reply(o,true,null,new byte[0]);
            assertTrue(r.requiresReconciliation());assertFalse(r.commandSucceeded());
        }
    }
    @Test public void exitFailureIsNotSuccess(){
        assertFalse(new BackendOperations.Reply(BackendOperations.Outcome.COMPLETED,true,1,new byte[0]).commandSucceeded());
    }
    @Test public void commandArraysNotMutableState(){
        BackendOperations.Request r=BackendOperations.reboot();r.argv()[0]="arbitrary";
        assertEquals("reboot",r.argv()[0]);
    }
}
