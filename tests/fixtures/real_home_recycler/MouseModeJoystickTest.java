package com.android.cts.kitsunebihome;
import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.hardware.input.InputManager;
import android.os.*;
import android.util.SparseArray;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.InputDeviceBuilder;
import static org.robolectric.Shadows.shadowOf;

/** Real MotionEvents enter the production service callback. Not a hardware or OS-delivery proof. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=34,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome",shadows={MouseModeJoystickTest.ConnectedServiceShadow.class,
  MouseModeJoystickTest.EnumerableInputManagerShadow.class,MouseModeJoystickTest.EnumerableInputManagerGlobalShadow.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class MouseModeJoystickTest {
  /** Only the absent service-manager metadata bridge is simulated. Production
   * Api34.capture still reads/writes the real AccessibilityServiceInfo source mask. */
  @Implements(AccessibilityService.class)
  public static class ConnectedServiceShadow extends org.robolectric.shadows.ShadowAccessibilityService {
    AccessibilityServiceInfo info=new AccessibilityServiceInfo();
    int writes;
    @Implementation protected AccessibilityServiceInfo getServiceInfo() { return info; }
    @Implementation protected void setServiceInfo(AccessibilityServiceInfo next) { info=next; writes++; }
  }
  // Pinned Robolectric 4.14.1 hardcodes Global.getInputDeviceIds() to an empty
  // array. Its InputManager shadow also returns empty on API34 (the registry
  // moved to Global). Delegate ONLY enumeration to the actual Android methods:
  // InputDevice -> InputManager -> InputManagerGlobal -> mInputDevices.keyAt().
  // All device lookup/population/listener behavior remains on the stock shadows.
  @Implements(value=InputManager.class,minSdk=34)
  public static class EnumerableInputManagerShadow extends org.robolectric.shadows.ShadowInputManager {
    @RealObject private InputManager manager;
    @Implementation protected int[] getInputDeviceIds() {
      return org.robolectric.shadow.api.Shadow.directlyOn(manager,InputManager.class,"getInputDeviceIds");
    }
  }
  @Implements(className="android.hardware.input.InputManagerGlobal",isInAndroidSdk=false,minSdk=34)
  public static class EnumerableInputManagerGlobalShadow extends org.robolectric.shadows.ShadowInputManagerGlobal {
    @RealObject private Object global;
    @Implementation protected int[] getInputDeviceIds() {
      return org.robolectric.shadow.api.Shadow.directlyOn(global,
        "android.hardware.input.InputManagerGlobal","getInputDeviceIds");
    }
  }
  Application app; HomeKeyService s; CursorJoystick j; InputDevice pad;
  @Before public void setup() throws Exception {
    app=RuntimeEnvironment.getApplication(); RemoteLearning.cancel(); GlobalOsd.dismiss();
    app.getSharedPreferences("k",0).edit().putBoolean("xboxCursor",true).commit();
    s=Robolectric.buildService(HomeKeyService.class).create().get(); j=new CursorJoystick(s); s.joystick=j;
    HomeKeyService.boundsHook=()->new int[]{1280,720};
    shadowOf((PowerManager)s.getSystemService(Context.POWER_SERVICE)).setIsInteractive(true);
    shadowOf((KeyguardManager)s.getSystemService(Context.KEYGUARD_SERVICE)).setKeyguardLocked(false);
    pad=InputDeviceBuilder.newBuilder().setId(42).setName("Unreliable controller name").setVendorId(0x045e)
      .setProductId(0x028e).setSources(InputDevice.SOURCE_JOYSTICK|InputDevice.SOURCE_GAMEPAD)
      .addMotionRange(MotionEvent.AXIS_Z,InputDevice.SOURCE_JOYSTICK,-1,1,.15f,0,0)
      .addMotionRange(MotionEvent.AXIS_RZ,InputDevice.SOURCE_JOYSTICK,-1,1,.15f,0,0).build();
    SparseArray<InputDevice> devices=new SparseArray<>();devices.put(42,pad);
    // Match the existing ControllerHintsTest bridge for pinned Robolectric 4.14.
    // API34 keeps its registry on InputManagerGlobal, not InputManager.
    Object global=org.robolectric.util.ReflectionHelpers.callStaticMethod(
      Class.forName("android.hardware.input.InputManagerGlobal"),"getInstance");
    Object shadow=org.robolectric.shadow.api.Shadow.extract(global);
    org.robolectric.util.ReflectionHelpers.callInstanceMethod(shadow,"setInputDevices",
      org.robolectric.util.ReflectionHelpers.ClassParameter.from(SparseArray.class,devices));
    assertArrayEquals("public enumeration must read the same real registry as lookup",
      new int[]{42},InputDevice.getDeviceIds());
    assertSame(pad,InputDevice.getDevice(42));
    assertTrue("production controller detection must enumerate the registered pad",j.hasController());
    assertEquals(42,pad.getId()); assertFalse(pad.isVirtual());
    assertEquals(0x045e,pad.getVendorId()); assertEquals(0x028e,pad.getProductId());
    assertTrue(pad.supportsSource(InputDevice.SOURCE_JOYSTICK));
    assertEquals(.15f,pad.getMotionRange(MotionEvent.AXIS_Z,InputDevice.SOURCE_JOYSTICK).getFlat(),0);
    assertEquals(.15f,pad.getMotionRange(MotionEvent.AXIS_RZ,InputDevice.SOURCE_JOYSTICK).getFlat(),0);
    j.allowed=true; j.awake=true;
    j.capture(true); // Use the production registration path against connected metadata.
    assertTrue(j.subscribed);
    assertEquals(InputDevice.SOURCE_JOYSTICK,s.getServiceInfo().getMotionEventSources());
  }
  @After public void cleanup() { s.exitMouse(); HomeKeyService.boundsHook=null; }
  MotionEvent event(float x,float y,long time) {
    MotionEvent.PointerProperties pp=new MotionEvent.PointerProperties();pp.id=0;pp.toolType=MotionEvent.TOOL_TYPE_UNKNOWN;
    MotionEvent.PointerCoords pc=new MotionEvent.PointerCoords();pc.setAxisValue(MotionEvent.AXIS_Z,x);pc.setAxisValue(MotionEvent.AXIS_RZ,y);
    MotionEvent e=MotionEvent.obtain(time,time,MotionEvent.ACTION_MOVE,1,new MotionEvent.PointerProperties[]{pp},new MotionEvent.PointerCoords[]{pc},0,0,1,1,42,0,InputDevice.SOURCE_JOYSTICK,0);
    // ShadowInputEvent has a separate device field. Wire the same registered pad,
    // rather than allowing a null event device to bypass the real identity check.
    shadowOf(e).setDevice(pad);
    assertEquals(42,e.getDeviceId()); assertEquals(InputDevice.SOURCE_JOYSTICK,e.getSource());
    assertSame(InputDevice.getDevice(e.getDeviceId()),e.getDevice());
    assertEquals(0x045e,e.getDevice().getVendorId()); assertEquals(0x028e,e.getDevice().getProductId());
    assertTrue(CursorJoystick.microsoft(e.getDevice()));
    assertEquals(x,e.getAxisValue(MotionEvent.AXIS_Z),0);
    assertEquals(y,e.getAxisValue(MotionEvent.AXIS_RZ),0);
    return e;
  }
  @Test public void realServiceMotionCallbackMovesUsingOnlyRightAxes() {
    s.onMotionEvent(event(.1f,0,SystemClock.uptimeMillis()));assertFalse(s.mouse);
    s.onMotionEvent(event(1,0,SystemClock.uptimeMillis())); assertTrue(s.mouse);float x=s.cx;
    shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(64));
    assertTrue(s.cx>x); assertEquals(0,j.ay,0);
    s.onMotionEvent(event(0,0,SystemClock.uptimeMillis()));x=s.cx;
    shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(64));assertEquals(x,s.cx,0);
  }
  @Test public void staleSamplesAndDisabledSourceNeverInventGlobalMovement() {
    s.onMotionEvent(event(1,0,SystemClock.uptimeMillis()-1000));assertFalse(s.mouse);
    j.subscribed=false;s.onMotionEvent(event(1,0,SystemClock.uptimeMillis()));assertFalse(s.mouse);
  }
  @Test public void exactIdentityNotNameOrVendorOnly() {
    assertTrue(CursorJoystick.microsoft(pad));
    assertFalse(CursorJoystick.microsoft(InputDeviceBuilder.newBuilder().setId(43).setName("Xbox Controller")
      .setVendorId(0x045e).setProductId(0).setSources(InputDevice.SOURCE_JOYSTICK).build()));
  }
  void install(String pkg,int category) {
    PackageInfo p=new PackageInfo();p.packageName=pkg;p.applicationInfo=new ApplicationInfo();
    p.applicationInfo.packageName=pkg;p.applicationInfo.category=category;shadowOf(app.getPackageManager()).installPackage(p);
  }
  String policyState(AccessibilityEvent e) {
    AccessibilityServiceInfo info=s.getServiceInfo();
    return " eventType="+e.getEventType()+" package="+e.getPackageName()
      +" servicePackage="+s.getPackageName()+" foreground="+j.foreground
      +" nonGame="+j.nonGame(String.valueOf(e.getPackageName()))+" enabled="+j.enabled()
      +" interactive="+j.interactive()+" controller="+j.hasController()
      +" suspended="+s.suspended(true)+" allowed="+j.allowed+" subscribed="+j.subscribed
      +" sourceMask="+(info==null?-1:info.getMotionEventSources())
      +" flags="+(info==null?-1:info.flags)+" now="+SystemClock.uptimeMillis()+" policyAt="+j.policyAt;
  }
  @Test public void foregroundPolicyUsesRealPackageCategoryAndExplicitOverride() {
    install("fixture.game",ApplicationInfo.CATEGORY_GAME);install("fixture.app",ApplicationInfo.CATEGORY_PRODUCTIVITY);
    assertFalse(j.nonGame("fixture.game"));assertTrue(j.nonGame("fixture.app"));
    AccessibilityEvent e=AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);e.setPackageName("fixture.app");
    assertEquals("event must carry the real window-state type"+policyState(e),AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,e.getEventType());
    assertEquals("event must carry the installed app package"+policyState(e),"fixture.app",String.valueOf(e.getPackageName()));
    assertTrue("installed app must be non-game before override"+policyState(e),j.nonGame("fixture.app"));
    assertTrue("opt-in must remain enabled"+policyState(e),j.enabled());
    assertTrue("fixture must be interactive and unlocked"+policyState(e),j.interactive());
    assertTrue("controller must be enumerable, not merely addressable by ID"+policyState(e),j.hasController());
    assertFalse("fixture must not suspend input"+policyState(e),s.suspended(true));
    assertEquals("initial source mask must be registered"+policyState(e),InputDevice.SOURCE_JOYSTICK,s.getServiceInfo().getMotionEventSources());
    s.onAccessibilityEvent(e);
    assertEquals("production service must receive the actual package event"+policyState(e),"fixture.app",j.foreground);
    assertTrue("first real window event must allow the app"+policyState(e),j.allowed);
    assertTrue("first real window event must retain source capture"+policyState(e),j.subscribed);
    assertEquals("first event source mask must remain registered"+policyState(e),InputDevice.SOURCE_JOYSTICK,s.getServiceInfo().getMotionEventSources());
    long policyAt=j.policyAt; // Change classification without advancing the one-second poll.
    app.getSharedPreferences("k",0).edit().putString("ov_fixture.game","apps").putString("ov_fixture.app","games").commit();
    assertTrue(j.nonGame("fixture.game"));assertFalse(j.nonGame("fixture.app"));
    assertFalse(j.nonGame("com.android.systemui"));assertFalse(j.nonGame(null));
    assertEquals("fixture.app",j.foreground);
    assertTrue(SystemClock.uptimeMillis()-policyAt<1000);
    s.onAccessibilityEvent(e);
    assertFalse("same-package override event must immediately disallow capture"+policyState(e),j.allowed);
    assertFalse("same-package override event must unsubscribe capture"+policyState(e),j.subscribed);
    assertEquals("override event must clear the real source mask"+policyState(e),0,s.getServiceInfo().getMotionEventSources());
    ConnectedServiceShadow metadata=org.robolectric.shadow.api.Shadow.extract(s);
    assertTrue("registration and unregistration must both write real source masks",metadata.writes>=2);
    e.recycle();
  }
  @Test public void disconnectedControllerOrSuspendedInputStopsTick() {
    s.onMotionEvent(event(1,0,SystemClock.uptimeMillis()));assertTrue(s.mouse);
    j.listener.onInputDeviceRemoved(42);assertEquals(0,j.ax,0);
    float x=s.cx;shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(64));assertEquals(x,s.cx,0);
    s.suspendMouse();assertFalse(s.ticking);assertEquals(0,j.ax,0);
  }
}
