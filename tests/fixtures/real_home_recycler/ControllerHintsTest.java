package com.android.cts.kitsunebihome;
import android.app.Application;
import android.view.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.InputDeviceBuilder;

/** Production identity/terminology plus hint persistence; no physical controller trial. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={21,28,34},manifest=Config.NONE,packageName="com.android.cts.kitsunebihome")
public class ControllerHintsTest {
  final int gp=InputDevice.SOURCE_GAMEPAD, js=InputDevice.SOURCE_JOYSTICK;
  @Test public void exact360AndOneSeriesIds() {
    for(int p:new int[]{0x028e,0x028f,0x0291,0x02a9,0x0719})
      assertEquals("xbox360",ControllerHints.family(0x045e,p,gp,false));
    for(int p:new int[]{0x02d1,0x02dd,0x02e3,0x02ea,0x0b00,0x0b12,0x02fd,0x0b20,0x0b13,0x0b05,0x0b22})
      assertEquals("xbox",ControllerHints.family(0x045e,p,js,false));
  }
  @Test public void noVendorOnlyNameGuessOrNonControllerMatch() {
    assertEquals("",ControllerHints.family(0x045e,0,gp,false));
    assertEquals("",ControllerHints.family(0x9999,0x028e,gp,false));
    assertEquals("",ControllerHints.family(0x045e,0x028e,InputDevice.SOURCE_KEYBOARD,false));
    assertEquals("",ControllerHints.family(0x045e,0x028e,gp,true));
    assertEquals("",ControllerHints.family((InputDevice)null));
    assertEquals("gamepad",LastInput.classify(null,gp,false,false,true));
    assertEquals("touch",LastInput.classify("xbox",gp,true,false,true));
  }
  @Test @Config(sdk=34) public void actualInputDeviceIdentityUsesVendorProductAndSourcesNotItsName() {
    InputDevice xbox=InputDeviceBuilder.newBuilder().setId(42).setName("Misleading Remote")
      .setVendorId(0x045e).setProductId(0x028e).setSources(gp).build();
    assertEquals("xbox360",ControllerHints.family(xbox));
    InputDevice unknown=InputDeviceBuilder.newBuilder().setId(43).setName("Xbox Wireless Controller")
      .setVendorId(0).setProductId(0).setSources(gp).build();
    assertEquals("",ControllerHints.family(unknown));
  }
  @Test public void xboxTerminologyAndPersistenceDoNotAdvertiseDifferentActions() {
    Application app=RuntimeEnvironment.getApplication();
    for(String f:new String[]{"xbox360","xbox"}) {
      assertTrue(LastInput.valid(f));
      app.getSharedPreferences("last_input",0).edit().putString(LastInput.PREF,f).commit();
      assertEquals(f,LastInput.kind(app));
      String hint=LastInput.hints(app);
      assertTrue(hint.contains("(A) Select"));assertTrue(hint.contains("(X) Libraries"));
      assertTrue(hint.contains(f.equals("xbox360")?"(Start) Options":"(Menu) Options"));
      assertEquals(f.equals("xbox360")?"Back":"View",ControllerHints.buttonName(f,KeyEvent.KEYCODE_BUTTON_SELECT));
      assertEquals(f.equals("xbox360")?"Guide":"Xbox",ControllerHints.buttonName(f,KeyEvent.KEYCODE_BUTTON_MODE));
      assertEquals("LB",ControllerHints.buttonName(f,KeyEvent.KEYCODE_BUTTON_L1));
      assertEquals("RB",ControllerHints.buttonName(f,KeyEvent.KEYCODE_BUTTON_R1));
      assertEquals("LT",ControllerHints.buttonName(f,KeyEvent.KEYCODE_BUTTON_L2));
      assertEquals("RT",ControllerHints.buttonName(f,KeyEvent.KEYCODE_BUTTON_R2));
      assertEquals("Left stick",ControllerHints.buttonName(f,KeyEvent.KEYCODE_BUTTON_THUMBL));
      assertEquals("Right stick",ControllerHints.buttonName(f,KeyEvent.KEYCODE_BUTTON_THUMBR));
      assertTrue(ControllerHints.legend(f).contains("mappings are unchanged"));
    }
  }
  @Test public void ds4ExactIdsAndLabelsNotDualsenseOrVendorOnly() {
    for(int p:new int[]{0x05c4,0x09cc,0x0ba0})
      assertEquals("ds4",ControllerHints.family(0x054c,p,gp,false));
    for(int p:new int[]{0,0x0ce6}) assertEquals("",ControllerHints.family(0x054c,p,gp,false));
    assertEquals("",ControllerHints.family(0x1111,0x05c4,gp,false));
    assertEquals("",ControllerHints.family(0x054c,0x05c4,gp,true));
    assertEquals("Cross",ControllerHints.buttonName("ds4",KeyEvent.KEYCODE_BUTTON_A));
    assertEquals("Circle",ControllerHints.buttonName("ds4",KeyEvent.KEYCODE_BUTTON_B));
    assertEquals("Square",ControllerHints.buttonName("ds4",KeyEvent.KEYCODE_BUTTON_X));
    assertEquals("Triangle",ControllerHints.buttonName("ds4",KeyEvent.KEYCODE_BUTTON_Y));
    assertEquals("SHARE",ControllerHints.buttonName("ds4",KeyEvent.KEYCODE_BUTTON_SELECT));
    assertEquals("OPTIONS",ControllerHints.buttonName("ds4",KeyEvent.KEYCODE_BUTTON_START));
    assertEquals("PS",ControllerHints.buttonName("ds4",KeyEvent.KEYCODE_BUTTON_MODE));
    assertEquals("L1",ControllerHints.buttonName("ds4",KeyEvent.KEYCODE_BUTTON_L1));
    assertEquals("R1",ControllerHints.buttonName("ds4",KeyEvent.KEYCODE_BUTTON_R1));
    assertEquals("L2",ControllerHints.buttonName("ds4",KeyEvent.KEYCODE_BUTTON_L2));
    assertEquals("R2",ControllerHints.buttonName("ds4",KeyEvent.KEYCODE_BUTTON_R2));
    assertEquals("L3",ControllerHints.buttonName("ds4",KeyEvent.KEYCODE_BUTTON_THUMBL));
    assertEquals("R3",ControllerHints.buttonName("ds4",KeyEvent.KEYCODE_BUTTON_THUMBR));
    Application app=RuntimeEnvironment.getApplication();
    app.getSharedPreferences("last_input",0).edit().putString(LastInput.PREF,"ds4").commit();
    assertEquals("ds4",LastInput.kind(app));assertTrue(LastInput.hints(app).contains("(Cross) Select"));
    assertTrue(LastInput.hints(app).contains("(OPTIONS) Options"));
  }
  static final class RecordingCanvas extends android.graphics.Canvas {
    int lines,circles,rects;
    @Override public void drawLine(float x1,float y1,float x2,float y2,android.graphics.Paint p){lines++;}
    @Override public void drawCircle(float x,float y,float r,android.graphics.Paint p){circles++;}
    @Override public void drawRect(float l,float t,float r,float b,android.graphics.Paint p){rects++;}
  }
  @Test public void originalGeometrySpansKeepReadableNamesAndNeverMutateTextPaint() {
    String text=ControllerHints.hints("ds4"); CharSequence decorated=ControllerGlyphs.decorate(text);
    assertEquals(text,decorated.toString());assertTrue(decorated instanceof android.text.Spanned);
    android.text.Spanned spans=(android.text.Spanned)decorated;
    ControllerGlyphs.Shape[] glyphs=spans.getSpans(0,spans.length(),ControllerGlyphs.Shape.class);
    assertEquals(4,glyphs.length);
    android.graphics.Paint p=new android.graphics.Paint();p.setTextSize(24);p.setColor(0xff123456);p.setStyle(android.graphics.Paint.Style.FILL);
    RecordingCanvas c=new RecordingCanvas();
    for(ControllerGlyphs.Shape g:glyphs){
      assertTrue(g.getSize(p,decorated,0,1,new android.graphics.Paint.FontMetricsInt())>0);
      g.draw(c,decorated,0,1,0,0,24,32,p);
    }
    assertEquals(5,c.lines);assertEquals(1,c.circles);assertEquals(1,c.rects);
    assertEquals(android.graphics.Paint.Style.FILL,p.getStyle());assertEquals(0xff123456,p.getColor());
    assertTrue(ControllerGlyphs.decorate("(A) Select") instanceof String);
  }

  @Test public void ds3SelectStartPsStayDistinctFromDs4AndKeepMappings() {
    assertEquals("ds3",ControllerHints.family(0x054c,0x0268,gp,false));
    assertEquals("",ControllerHints.family(0x054c,0x0268,InputDevice.SOURCE_KEYBOARD,false));
    assertEquals("",ControllerHints.family(0x054c,0x0268,gp,true));
    assertEquals("SELECT",ControllerHints.buttonName("ds3",KeyEvent.KEYCODE_BUTTON_SELECT));
    assertEquals("START",ControllerHints.buttonName("ds3",KeyEvent.KEYCODE_BUTTON_START));
    assertEquals("PS",ControllerHints.buttonName("ds3",KeyEvent.KEYCODE_BUTTON_MODE));
    assertEquals("Cross",ControllerHints.buttonName("ds3",KeyEvent.KEYCODE_BUTTON_A));
    assertEquals("Circle",ControllerHints.buttonName("ds3",KeyEvent.KEYCODE_BUTTON_B));
    assertEquals("Square",ControllerHints.buttonName("ds3",KeyEvent.KEYCODE_BUTTON_X));
    assertEquals("Triangle",ControllerHints.buttonName("ds3",KeyEvent.KEYCODE_BUTTON_Y));
    Application app=RuntimeEnvironment.getApplication();
    app.getSharedPreferences("last_input",0).edit().putString(LastInput.PREF,"ds3").commit();
    assertEquals("ds3",LastInput.kind(app));
    assertTrue(LastInput.hints(app).contains("(START) Options"));
    assertFalse(LastInput.hints(app).contains("OPTIONS"));
    assertTrue(ControllerHints.legend("ds3").contains("SELECT / START / PS"));
    assertEquals(LastInput.hints(app),ControllerGlyphs.decorate(LastInput.hints(app)).toString());
    assertEquals("ds4",ControllerHints.family(0x054c,0x05c4,gp,false));
  }

  @Test @Config(sdk=34) public void lastEventIdentityNotOtherConnectedPadsControlsPersistedHints() throws Exception {
    Application app=RuntimeEnvironment.getApplication();
    org.robolectric.util.ReflectionHelpers.setStaticField(LastInput.class,"lastTime",-1L);
    MainActivity.foreground=null;
    InputDevice known=InputDeviceBuilder.newBuilder().setId(42).setName("Controller")
      .setVendorId(0x045e).setProductId(0x028e).setSources(gp).build();
    InputDevice unknown=InputDeviceBuilder.newBuilder().setId(43).setName("Xbox Wireless Controller")
      .setVendorId(0).setProductId(0).setSources(gp).build();
    android.util.SparseArray<InputDevice> devices=new android.util.SparseArray<InputDevice>();
    devices.put(42,known);devices.put(43,unknown);
    Object global=org.robolectric.util.ReflectionHelpers.callStaticMethod(
      Class.forName("android.hardware.input.InputManagerGlobal"),"getInstance");
    // Pinned Robolectric 4.14 fixture bridge, never used by production.
    Object shadow=org.robolectric.shadow.api.Shadow.extract(global);
    org.robolectric.util.ReflectionHelpers.callInstanceMethod(shadow,"setInputDevices",
      org.robolectric.util.ReflectionHelpers.ClassParameter.from(android.util.SparseArray.class,devices));
    assertSame(known,InputDevice.getDevice(42));
    assertSame(unknown,InputDevice.getDevice(43));
    assertFalse(known.isVirtual());
    assertEquals(gp,known.getSources());
    assertEquals("xbox360",ControllerHints.family(known));
    KeyEvent first=new KeyEvent(100,100,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BUTTON_A,0,0,42,0,0,gp);
    // Robolectric 4.14 ShadowInputEvent.getDevice returns its own supplied field,
    // not InputDevice.getDevice(getDeviceId()). Supply the same registered device.
    Shadows.shadowOf(first).setDevice(known);
    assertEquals(42,first.getDeviceId());assertEquals(gp,first.getSource());
    assertSame(InputDevice.getDevice(first.getDeviceId()),first.getDevice());
    assertEquals("xbox360",ControllerHints.family(first.getDevice()));
    assertTrue(LastInput.qualifies(first));
    LastInput.note(app,first);assertEquals("xbox360",LastInput.kind(app));
    assertSame(first.getDevice(),LastInput.device);assertEquals(42,LastInput.deviceId);
    KeyEvent second=new KeyEvent(101,101,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BUTTON_A,0,0,43,0,0,gp);
    Shadows.shadowOf(second).setDevice(unknown);
    assertEquals(43,second.getDeviceId());assertEquals(gp,second.getSource());
    assertSame(InputDevice.getDevice(second.getDeviceId()),second.getDevice());
    assertEquals("",ControllerHints.family(second.getDevice()));
    LastInput.note(app,second);assertEquals("gamepad",LastInput.kind(app));
    assertSame(second.getDevice(),LastInput.device);assertEquals(43,LastInput.deviceId);
    KeyEvent system=new KeyEvent(102,102,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_HOME,0,0,42,0,0,gp);
    Shadows.shadowOf(system).setDevice(known);
    assertSame(InputDevice.getDevice(system.getDeviceId()),system.getDevice());
    LastInput.note(app,system);assertEquals("gamepad",LastInput.kind(app));
    assertSame(unknown,LastInput.device);assertEquals(43,LastInput.deviceId);
    KeyEvent stale=new KeyEvent(99,99,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BUTTON_A,0,0,42,0,0,gp);
    Shadows.shadowOf(stale).setDevice(known);
    assertSame(InputDevice.getDevice(stale.getDeviceId()),stale.getDevice());
    LastInput.note(app,stale);assertEquals("gamepad",LastInput.kind(app));
    assertSame(unknown,LastInput.device);assertEquals(43,LastInput.deviceId);
  }

}
