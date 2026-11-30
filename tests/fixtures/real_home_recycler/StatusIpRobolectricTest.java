package com.android.cts.kitsunebihome;

import android.app.Dialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.*;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;

/** Real launcher/status-strip/settings and network callbacks, using Android network data shadows. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE,qualifiers="w960dp-h540dp-land-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class StatusIpRobolectricTest {
  MainActivity a; ActivityController<MainActivity> controller;
  ConnectivityManager cm; ShadowConnectivityManager net; Network wifi;
  @Before public void before() {
    Context app=RuntimeEnvironment.getApplication(); ShadowSettings.setCanDrawOverlays(true); new java.io.File(app.getFilesDir(),"clock_format.txt").delete();
    app.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putBoolean("hideDock",true).putBoolean("dataHidden",true).putString("homeApps","").putString("tabs","home,apps").putBoolean("tabsCustomized",true).apply();
    app.getSharedPreferences("last_input",0).edit().clear().putString(LastInput.PREF,"generic").apply();
    cm=(ConnectivityManager)app.getSystemService(Context.CONNECTIVITY_SERVICE);net=Shadows.shadowOf(cm);net.clearAllNetworks();
    wifi=ShadowNetwork.newInstance(22);
    NetworkInfo info=ShadowNetworkInfo.newInstance(NetworkInfo.DetailedState.CONNECTED,ConnectivityManager.TYPE_WIFI,0,true,true);
    net.addNetwork(wifi,info);net.setActiveNetworkInfo(info);
    NetworkCapabilities caps=ShadowNetworkCapabilities.newInstance();Shadows.shadowOf(caps).addTransportType(NetworkCapabilities.TRANSPORT_WIFI);
    net.setNetworkCapabilities(wifi,caps);address("192.168.4.20");
  }
  void setup(boolean tv) {
    Shadows.shadowOf(RuntimeEnvironment.getApplication().getPackageManager()).setSystemFeature(PackageManager.FEATURE_LEANBACK,tv);
    controller=Robolectric.buildActivity(MainActivity.class).setup().visible();a=controller.get();layout();
  }
  @After public void after() {
    if(controller!=null)controller.pause().stop().destroy();
    if(a!=null)a.h.removeCallbacksAndMessages(null);
    OsdDialog.dismissAll(); GlobalOsd.dismiss();
  }
  void layout(){a.root.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));a.root.layout(0,0,1920,1080);}
  void drain(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
  void address(String ip){try {LinkProperties props=new LinkProperties();if(ip!=null)props.addLinkAddress(new LinkAddress(java.net.InetAddress.getByName(ip),24));net.setLinkProperties(wifi,props);}catch(Exception e){throw new AssertionError(e);}}
  int callbacks(){return net.getNetworkCallbacks().size();}
  TextView label(){return a.statusIp.label;}
  View find(View v,String text){if(v instanceof TextView && ((TextView)v).getText().toString().contains(text))return v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){View x=find(g.getChildAt(i),text);if(x!=null)return x;}}return null;}
  View setting(){LauncherControls.general(a);Dialog d=ShadowDialog.getLatestDialog();assertTrue(d.isShowing());return find(d.getWindow().getDecorView(),"Show IP on Status Bar");}
  void enable(){View toggle=setting();assertNotNull(toggle);toggle.performClick();drain();assertTrue(a.sp.getBoolean(StatusIp.KEY,false));}
  void text(String value){
    boolean shown=a.statusIp.started && StatusIp.offered(a) && (a.hint.getVisibility()==View.VISIBLE || !value.isEmpty());
    String expected=shown?ClockFormat.strip(a,System.currentTimeMillis(),value):"";
    assertEquals(expected,label().getText().toString());assertEquals(shown?View.VISIBLE:View.GONE,label().getVisibility());
  }

  @Test public void tvDefaultOffHasClockWithoutNetworkCallback(){setup(true);assertFalse(a.sp.getBoolean(StatusIp.KEY,false));assertEquals(0,callbacks());text("");assertNotNull(setting());}
  @Test public void exactOsdToggleShowsIpAtRightEdgeAndPersists(){setup(true);enable();assertEquals(1,callbacks());text("192.168.4.20");layout();ViewGroup strip=(ViewGroup)label().getParent();assertEquals(strip.getWidth(),label().getRight());assertTrue(label().getLeft()>=a.hint.getRight());assertEquals(Gravity.RIGHT,label().getGravity()&Gravity.HORIZONTAL_GRAVITY_MASK);a.build();drain();text("192.168.4.20");assertEquals(1,callbacks());}
  @Test public void actualTouchHintsDisappearButIpRemains(){setup(true);enable();android.view.MotionEvent touch=android.view.MotionEvent.obtain(100,101,android.view.MotionEvent.ACTION_DOWN,2,2,0);touch.setSource(InputDevice.SOURCE_TOUCHSCREEN);LastInput.note(a,touch);touch.recycle();drain();a.updateHint();layout();assertEquals(View.GONE,a.hint.getVisibility());text("192.168.4.20");assertTrue(label().getHeight()>0);assertTrue(((View)label().getParent()).getHeight()>0);}
  @Test public void linkPropertiesCallbackUpdatesCurrentIpv4(){setup(true);enable();ConnectivityManager.NetworkCallback cb=a.statusIp.callback;address("192.168.4.21");cb.onLinkPropertiesChanged(wifi,cm.getLinkProperties(wifi));drain();text("192.168.4.21");assertEquals(1,callbacks());}
  @Test public void lostNetworkAndNoAddressKeepClock(){setup(true);enable();ConnectivityManager.NetworkCallback cb=a.statusIp.callback;net.removeNetwork(wifi);cb.onLost(wifi);drain();text("");}
  @Test public void linkLocalAndEmptyPropertiesKeepClock(){setup(true);enable();ConnectivityManager.NetworkCallback cb=a.statusIp.callback;address("169.254.1.8");cb.onLinkPropertiesChanged(wifi,cm.getLinkProperties(wifi));drain();text("");address(null);cb.onLinkPropertiesChanged(wifi,cm.getLinkProperties(wifi));drain();text("");}
  @Test public void stopUnregistersAndQueuedOrLateCallbacksCannotResurrect(){setup(true);enable();StatusIp old=a.statusIp;ConnectivityManager.NetworkCallback cb=old.callback;address("192.168.4.22");cb.onLinkPropertiesChanged(wifi,cm.getLinkProperties(wifi));controller.pause().stop();assertEquals(0,callbacks());assertFalse(old.started);assertNull(old.callback);cb.onAvailable(wifi);drain();text("");}
  @Test public void rebuildAndRestartKeepOneCallbackAndRejectOldWork(){setup(true);enable();StatusIp old=a.statusIp;ConnectivityManager.NetworkCallback stale=old.callback;stale.onAvailable(wifi);a.build();drain();assertNotSame(old,a.statusIp);assertFalse(old.started);assertNull(old.callback);assertEquals(View.GONE,old.label.getVisibility());assertEquals(1,callbacks());text("192.168.4.20");stale.onLost(wifi);drain();text("192.168.4.20");controller.pause().stop();assertEquals(0,callbacks());controller.start().resume().visible();drain();assertEquals(1,callbacks());text("192.168.4.20");a.statusIp.refresh();a.statusIp.start();assertEquals(1,callbacks());}
  @Test public void togglingOffUnregistersAndNeverChangesHintMode(){setup(true);enable();String hint=LastInput.kind(a);View toggle=setting();assertNotNull(toggle);toggle.performClick();drain();assertFalse(a.sp.getBoolean(StatusIp.KEY,false));assertEquals(0,callbacks());text("");assertEquals(hint,LastInput.kind(a));}
  @Test @Config(qualifiers="w360dp-h640dp-port-mdpi") public void phoneSettingAbsentEvenIfPreferenceWasSaved(){RuntimeEnvironment.getApplication().getSharedPreferences("k",0).edit().putBoolean(StatusIp.KEY,true).apply();setup(false);assertFalse(StatusIp.offered(a));assertNull(setting());assertEquals(0,callbacks());text("");}
  @Test @Config(qualifiers="w1280dp-h800dp-land-xhdpi") public void tabletSettingAbsentAndNoCallback(){setup(false);assertFalse(StatusIp.offered(a));assertNull(setting());a.sp.edit().putBoolean(StatusIp.KEY,true).apply();a.statusIp.refresh();assertEquals(0,callbacks());text("");}
  @Test @Config(qualifiers="w960dp-h540dp-land-television-xhdpi") public void televisionModeOffersSettingWithoutLeanbackFeature(){setup(false);assertFalse(a.getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK));assertTrue(StatusIp.offered(a));enable();text("192.168.4.20");}
}
