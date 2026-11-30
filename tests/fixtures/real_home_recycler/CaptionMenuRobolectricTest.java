package com.android.cts.kitsunebihome;

import android.app.Application;
import android.content.Intent;
import android.view.KeyEvent;
import android.view.View;
import android.widget.TextView;
import java.io.File;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;

/** Production PlayerActivity (real menu, blackout, key routing, private receiver) under Robolectric. libVLC is not started: only initVlc and the native track port are replaced. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome")
@LooperMode(LooperMode.Mode.PAUSED)
public class CaptionMenuRobolectricTest {
  public static class TestPlayer extends PlayerActivity {
    static CaptionController.Track[] tracks = new CaptionController.Track[0];
    static int cur = -1;
    @Override void initVlc() {}
    @Override CaptionController.Port capsPort() {
      return new CaptionController.Port() {
        public CaptionController.Track[] tracks() { return tracks; }
        public int current() { return cur; }
        public boolean select(int id) { cur = id; return true; }
      };
    }
  }
  RemoteControl.Proc savedProc; Application app; ActivityController<TestPlayer> ctl; TestPlayer a;
  @Before public void before() {
    app = RuntimeEnvironment.getApplication();
    savedProc = RemoteControl.proc;
    RemoteControl.proc = new RemoteControl.Proc() {
      public String cmdline(int pid) { return app.getPackageName() + ":player"; }
      public int uid(int pid) { return 10001; } public int myUid() { return 10001; } public int myPid() { return 4242; } };
    TestPlayer.tracks = new CaptionController.Track[0]; TestPlayer.cur = -1;
    CaptionSettings.set(app, false);
    new File(app.getFilesDir(), RemoteControl.BLANK).delete(); new File(app.getFilesDir(), RemoteControl.MARKER).delete();
    start();
  }
  void start() {
    Intent i = new Intent(app, TestPlayer.class).putExtra("live", true).putExtra("uris", new String[] {"http://example.invalid/a"})
        .putExtra("titles", new String[] {"A"}).putExtra("index", 0);
    ctl = Robolectric.buildActivity(TestPlayer.class, i).create().start().resume().visible();
    a = ctl.get();
  }
  static long t0 = 1000;
  boolean key(int code, int action, int repeat, long down) {
    return a.dispatchKeyEvent(new KeyEvent(down, down + repeat, action, code, repeat));
  }
  /** One full press: DOWN then UP. Returns whether DOWN was consumed. */
  boolean press(int code) { long d = (t0 += 100); boolean r = key(code, KeyEvent.ACTION_DOWN, 0, d); a.onKeyDown(code, new KeyEvent(d, d, KeyEvent.ACTION_DOWN, code, 0)); key(code, KeyEvent.ACTION_UP, 0, d); return r; }
  void okPress() { long d = (t0 += 100); KeyEvent e = new KeyEvent(d, d, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0);
    a.onKeyDown(KeyEvent.KEYCODE_DPAD_CENTER, e);
    a.dispatchKeyEvent(new KeyEvent(d, d + 5, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0)); }
  void openMenu() { a.hide.run(); okPress(); if (!(a.menu != null && a.menu.open())) okPress();
    assertNotNull("menu live=" + a.live + " err=" + a.error + " active=" + a.active + " blank=" + a.blank + " destroyed=" + a.destroyed + " banner=" + (a.banner == null ? null : a.banner.view.getVisibility()), a.menu); }
  File blankMarker() { return new File(app.getFilesDir(), RemoteControl.BLANK); }
  File controlMarker() { return new File(app.getFilesDir(), RemoteControl.MARKER); }
  String label(int i) { return ((TextView) a.menu.rowView(i)).getText().toString(); }
  void recv(String action) throws Exception {
    java.lang.reflect.Field f = PlayerActivity.class.getDeclaredField("controlReceiver"); f.setAccessible(true);
    android.content.BroadcastReceiver r = (android.content.BroadcastReceiver) f.get(a);
    r.onReceive(a, new Intent(RemoteControl.BROADCAST).putExtra(RemoteControl.EXTRA, action));
  }
  static View captionRow(View view) {
    if (view instanceof TextView && ((TextView) view).getText().toString().startsWith("Closed Captions")) return view;
    if (view instanceof android.view.ViewGroup) {
      android.view.ViewGroup group = (android.view.ViewGroup) view;
      for (int n = 0; n < group.getChildCount(); n++) { View found = captionRow(group.getChildAt(n)); if (found != null) return found; }
    }
    return null;
  }
  @Test public void topLevelModelAndRenderedGlobalMenuHaveNoCaptionEntry() {
    for (LauncherControls.MenuEntry entry : LauncherControls.topLevelModel(app)) {
      assertFalse("captions".equals(entry.section));
      assertFalse(entry.label.contains("Captions"));
    }
    org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
    try {
      assertTrue(GlobalOsd.open(app));
      android.view.ViewGroup panel = (android.view.ViewGroup) GlobalOsd.panelForTest();
      assertEquals("Control Panel", ((TextView) panel.getChildAt(0)).getText().toString());
      assertNull(captionRow(panel));
    }
    finally { GlobalOsd.dismiss(); OsdDialog.dismissAll(); }
  }
  @Test public void liveTvSettingsRetainsWorkingCaptionSettingsEntry() {
    org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
    try {
      LauncherControls.open(app, "live");
      assertFalse(OsdDialog.OPEN.isEmpty());
      OsdDialog live = OsdDialog.OPEN.get(OsdDialog.OPEN.size() - 1);
      View row = captionRow(live.getWindow().getDecorView()); assertNotNull(row); assertTrue(row.performClick());
      OsdDialog captions = OsdDialog.OPEN.get(OsdDialog.OPEN.size() - 1);
      assertNotSame(live, captions);
      assertNotNull(captionRow(captions.getWindow().getDecorView()));
      assertFalse(CaptionSettings.enabled(app));
    } finally { OsdDialog.dismissAll(); GlobalOsd.dismiss(); }
  }
  @Test public void defaultsOffAndMenuHasExactLabels() {
    assertFalse(a.captions.enabled());
    openMenu();
    assertTrue(a.menu.open()); assertEquals(3, a.menu.rowCount());
    assertTrue(label(0).startsWith("CC")); assertTrue(label(1).startsWith("Signal Info")); assertTrue(label(2).startsWith("Blank Screen"));
  }
  @Test public void ccDisabledWhenNoTracksAndKeepsLabel() {
    openMenu();
    assertFalse(a.menu.rowEnabled(0)); assertFalse(a.menu.rowView(0).isEnabled());
    assertEquals("CC", label(0).trim());
    assertTrue(a.menu.rowView(0).getContentDescription().toString().contains("no captions"));
    assertEquals(1, a.menu.selected());
  }
  @Test public void ccEnabledWithTracksAndTouchSelects() {
    TestPlayer.tracks = new CaptionController.Track[] {new CaptionController.Track(3, "English")};
    openMenu();
    assertTrue(a.menu.rowEnabled(0));
    a.menu.rowView(0).performClick();
    assertTrue(a.captions.enabled()); assertEquals(3, TestPlayer.cur);
    openMenu(); a.menu.rowView(1).performClick();
    assertTrue(a.menu.signalOpen());
  }
  @Test public void touchOnDisabledCcDoesNothing() {
    openMenu(); a.menu.rowView(0).performClick();
    assertFalse(a.captions.enabled());
  }
  @Test public void pickerKeepsExactIdWithDuplicateNamesAndRejectsChanges() {
    TestPlayer.tracks = new CaptionController.Track[] {new CaptionController.Track(5, "English"), new CaptionController.Track(9, "English")};
    openMenu(); a.menu.rowView(0).performClick();
    assertEquals(2, a.menuMode); assertEquals(3, a.menu.rowCount());
    TestPlayer.tracks = new CaptionController.Track[] {new CaptionController.Track(9, "English"), new CaptionController.Track(5, "English")};
    a.menu.rowView(2).performClick();
    assertEquals(9, TestPlayer.cur);
  }
  @Test public void pickerWithRemovedTrackFallsBackToTopMenu() {
    TestPlayer.tracks = new CaptionController.Track[] {new CaptionController.Track(5, "English"), new CaptionController.Track(9, "French")};
    openMenu(); a.menu.rowView(0).performClick();
    TestPlayer.tracks = new CaptionController.Track[] {new CaptionController.Track(5, "English")};
    a.menu.rowView(2).performClick();
    assertEquals(-1, TestPlayer.cur); assertEquals(1, a.menuMode);
  }
  @Test public void captionsKeyTogglesOnceAndConsumesUp() {
    TestPlayer.tracks = new CaptionController.Track[] {new CaptionController.Track(3, "English")};
    long d = 5000;
    KeyEvent down = new KeyEvent(d, d, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_CAPTIONS, 0);
    a.onKeyDown(KeyEvent.KEYCODE_CAPTIONS, down);
    assertTrue(a.captions.enabled());
    a.onKeyDown(KeyEvent.KEYCODE_CAPTIONS, new KeyEvent(d, d + 50, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_CAPTIONS, 1));
    assertTrue(a.captions.enabled());
    assertTrue(a.dispatchKeyEvent(new KeyEvent(d, d + 90, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_CAPTIONS, 0)));
  }
  @Test public void captionChoicePersistsAcrossActivities() {
    TestPlayer.tracks = new CaptionController.Track[] {new CaptionController.Track(3, "English")};
    a.captions.toggle(); assertTrue(a.captions.enabled());
    PlayerActivity.current = null; ctl.pause().stop().destroy(); TestPlayer.cur = -1; start();
    assertTrue(a.captions.enabled());
  }
  @Test public void blankScreenCoversEverythingAndRestoresOnAnyKeyWithTail() {
    openMenu(); a.menu.rowView(2).performClick();
    assertTrue(a.blank); assertEquals(View.VISIBLE, a.blackout.getVisibility());
    android.view.ViewGroup top = (android.view.ViewGroup) a.blackout.getParent();
    assertSame(a.blackout, top.getChildAt(top.getChildCount() - 1));
    assertTrue(blankMarker().exists());
    a.showInfo(); assertSame(a.blackout, top.getChildAt(top.getChildCount() - 1));
    long d = 9000;
    assertTrue(key(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.ACTION_DOWN, 0, d));
    assertFalse(a.blank); assertFalse(blankMarker().exists());
    assertTrue(key(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.ACTION_DOWN, 1, d));
    assertTrue(key(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.ACTION_UP, 0, d));
    long d2 = 9500; // a fresh press is no longer swallowed
    assertFalse(a.blankTail.consume(new KeyEvent(d2, d2, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, 0)));
  }
  @Test public void blankRestoresOnTouchAndSwallowsIt() {
    openMenu(); a.menu.rowView(2).performClick(); assertTrue(a.blank);
    long t = 1;
    assertTrue(a.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, 1, 1, 0)));
    assertFalse(a.blank);
    assertTrue(a.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + 5, android.view.MotionEvent.ACTION_UP, 1, 1, 0)));
  }
  @Test public void privateCommandWhileBlankOnlyRestores() throws Exception {
    a.blank(); assertTrue(a.blank);
    a.index = 0; recv("channel_up");
    assertFalse(a.blank); assertEquals(0, a.index);
    a.blank(); recv("unblank"); assertFalse(a.blank);
  }
  @After public void after() { RemoteControl.proc = savedProc; TestPlayer.tracks = new CaptionController.Track[0]; TestPlayer.cur = -1; }
  @Test public void hardExitClearsOwnedMarkers() throws Exception {
    a.blank(); assertTrue(blankMarker().exists());
    a.hardExit();
    assertFalse("blank", blankMarker().exists()); assertFalse("control " + (controlMarker().exists() ? new java.util.Scanner(controlMarker()).nextLine() + " me=" + RemoteControl.proc.myPid() : ""), controlMarker().exists());
  }
  @Test public void failedRetryKeepsPriorityOverMenuAndDigits() {
    a.error = true; a.hide.run();
    okPress();
    assertTrue(a.menu == null || !a.menu.open());
  }
  @Test public void signalInfoWithNoChannelsAndNoPlayerIsHonest() {
    openMenu(); a.menu.rowView(1).performClick();
    assertTrue(a.menu.signalOpen());
    StringBuilder sb = new StringBuilder();
    android.view.ViewGroup g = (android.view.ViewGroup) a.menu.view.getChildAt(0);
    for (int i = 0; i < g.getChildCount(); i++) sb.append(((TextView) g.getChildAt(i)).getText()).append('|');
    String s = sb.toString();
    assertTrue(s, s.contains("Unavailable")); assertFalse(s, s.contains("http")); assertFalse(s, s.contains("NaN"));
  }
  @Test public void longCaptionListIsBoundedAndLastRowScrollsIntoView() {
    openMenu();
    String[] l = new String[40]; for (int i = 0; i < l.length; i++) l[i] = "Caption language number " + i + " with a very long descriptive track name that must ellipsize";
    a.menu.show(l, new String[l.length], 0);
    int w = 800, h = 300;
    a.top.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
    a.top.layout(0, 0, w, h);
    PlayerMenu.Bounded v = a.menu.view;
    assertTrue("height " + v.getMeasuredHeight(), v.getMeasuredHeight() <= h);
    assertTrue("width " + v.getMeasuredWidth(), v.getMeasuredWidth() <= w);
    assertTrue(v.getMeasuredHeight() < 40 * a.menu.rowView(0).getMeasuredHeight());
    for (int i = 0; i < 39; i++) a.menu.move(1);
    assertEquals(39, a.menu.selected());
    a.top.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
    a.top.layout(0, 0, w, h);
    View last = a.menu.rowView(39);
    int viewport = v.getHeight() - v.getPaddingTop() - v.getPaddingBottom();
    assertTrue(last.getBottom() <= v.getScrollY() + viewport && last.getTop() >= v.getScrollY());
  }
}
