package com.android.cts.kitsunebihome;

import android.os.Looper;
import android.view.*;
import android.widget.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.shadows.ShadowSettings;

/** Countdown formatting and actual service tick/UI, never backend or native reboot execution. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public class RebootCountdownTextRobolectricTest {
  RebootCountdownService s;ServiceController<RebootCountdownService> controller;
  RebootCountdownService.Clock oldClock;boolean oldRoot;long oldRootUntil;long elapsed=100000,wall=200000;
  static String expected(int n){return "The satellite receiver will restart in "+n+" seconds. Press Cancel to keep using the receiver.";}
  @Before public void before(){
    ShadowSettings.setCanDrawOverlays(true);oldClock=RebootCountdownService.clock;oldRoot=RebootAccess.root;oldRootUntil=RebootAccess.rootUntil;
    RebootCountdownService.clock=new RebootCountdownService.Clock(){public long elapsed(){return elapsed;}public long wall(){return wall;}};
    // Countdown rendering assumes an explicitly selected, cached root capability.
    BackendSetup.select(RuntimeEnvironment.getApplication(),BackendHandoff.Mode.ROOT);
    controller=Robolectric.buildService(RebootCountdownService.class).create();s=controller.get();
    s.running=true;s.revision="test";s.zone=java.util.TimeZone.getDefault().getID();s.backend=RebootAccess.ROOT;RebootAccess.root=true;RebootAccess.rootUntil=Long.MAX_VALUE;
    RebootSchedule.prefs(s).edit().clear().putBoolean(RebootSchedule.ENABLED,true).putString(RebootSchedule.REVISION,"test").commit();
    s.barrier=new UpdateRebootBarrier(new java.io.File(s.getCacheDir(),"countdown-"+java.util.UUID.randomUUID()));s.reservation=s.barrier.reserveCountdown();assertNotNull(s.reservation);
    s.checking=true; // No screen/backend requests: only tick rendering and deadline branch under test.
  }
  @After public void close(){controller.destroy();OsdDialog.dismissAll();RebootCountdownService.clock=oldClock;RebootAccess.root=oldRoot;RebootAccess.rootUntil=oldRootUntil;}
  void boot(){s.begin();Shadows.shadowOf(Looper.getMainLooper()).idle();assertNotNull(s.dialog);assertTrue(s.valid());}
  @Test public void exactTemplateFor23OneZeroNoInsertedNewline(){for(int n:new int[]{23,1,0}){assertEquals(expected(n),RebootCountdownService.countdownText(n));assertFalse(RebootCountdownService.countdownText(n).contains("\n"));}}
  @Test public void realTickChangesLiveIntegerAndExistingZeroBranchIsUnchanged(){
    boot();s.deadline=elapsed+23000;s.tick.run();assertEquals(expected(23),s.label.getText().toString());
    elapsed+=22000;wall+=22000;s.tick.run();assertEquals(expected(1),s.label.getText().toString());
    elapsed+=1000;wall+=1000;s.executing=true;s.tick.run();assertEquals("zero dispatch branch does not change existing UI timing",expected(1),s.label.getText().toString());
    assertEquals(1,s.seconds);assertFalse(s.ending);
  }
  void fit(){boot();s.deadline=elapsed+23000;s.tick.run();
    android.util.DisplayMetrics m=s.getResources().getDisplayMetrics();int W=m.widthPixels,H=m.heightPixels;
    View decor=s.dialog.getWindow().getDecorView();int width=s.dialog.getWindow().getAttributes().width;
    decor.measure(View.MeasureSpec.makeMeasureSpec(width>0?width:W,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(H,View.MeasureSpec.AT_MOST));decor.layout(0,0,decor.getMeasuredWidth(),decor.getMeasuredHeight());
    assertEquals(expected(23),s.label.getText().toString());assertNotNull(s.label.getLayout());
    assertTrue("label horizontal fit",s.label.getWidth()<=W);assertTrue("dialog vertical fit "+decor.getMeasuredHeight()+"/"+H,decor.getMeasuredHeight()<=H);
    assertTrue("all wrapped lines visible "+s.label.getHeight()+"/"+s.label.getLayout().getHeight(),s.label.getHeight()>=s.label.getLayout().getHeight());
    ViewGroup content=(ViewGroup)s.label.getParent();View cancel=content.getChildAt(1);
    assertTrue("Cancel remains below text",cancel.getTop()>=s.label.getBottom());assertTrue("Cancel bottom fits",cancel.getBottom()<=content.getHeight());
    int[] cp=new int[2];cancel.getLocationInWindow(cp);assertTrue("Cancel is within actual decor height "+(cp[1]+cancel.getHeight())+"/"+decor.getHeight(),cp[1]+cancel.getHeight()<=decor.getHeight());
  }
  @Test @Config(qualifiers="w411dp-h800dp-xhdpi") public void phoneFit(){fit();}
  @Test @Config(qualifiers="w600dp-h1024dp-mdpi") public void fire7Fit(){fit();}
  @Test @Config(qualifiers="w650dp-h1040dp-mdpi") public void hd8Fit(){fit();}
  @Test @Config(qualifiers="w800dp-h1280dp-mdpi") public void hd10Fit(){fit();}
  @Test @Config(qualifiers="w960dp-h540dp-land-mdpi") public void tvSizedFit(){fit();}
  @Test @Config(qualifiers="w240dp-h320dp-mdpi") public void compactPortraitFit(){fit();}
  @Test @Config(qualifiers="w320dp-h240dp-land-mdpi") public void compactLandscapeFit(){fit();}
}
