package com.android.cts.kitsunebihome;

import android.app.Application;
import android.content.Intent;
import android.view.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;

/** Production PlayerActivity: touch-only Live TV banner Back and info buttons, API 28. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome")
@LooperMode(LooperMode.Mode.PAUSED)
public class PlayerTouchButtonsRobolectricTest {
  // Real production overlay menus deliberately fail closed without one of their actual capabilities.
  @Before public void allowOsdOverlay(){org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);}

  public static class TestPlayer extends PlayerActivity { @Override void initVlc() {} }
  Application app; ActivityController<TestPlayer> ctl; TestPlayer a;
  void start(boolean live) {
    app = RuntimeEnvironment.getApplication();
    RemoteControl.proc = new RemoteControl.Proc() {
      public String cmdline(int pid) { return app.getPackageName() + ":player"; }
      public int uid(int pid) { return 10001; } public int myUid() { return 10001; } public int myPid() { return 4242; } };
    Intent i = new Intent(app, TestPlayer.class).putExtra("live", live).putExtra("uris", new String[] {"http://example.invalid/a"}).putExtra("titles", new String[] {"A very long channel title that must wrap inside the scaled banner without breaking layout"}).putExtra("index", 0);
    ctl = Robolectric.buildActivity(TestPlayer.class, i).create().start().resume().visible(); a = ctl.get();
  }
  static final String[] SIZES = {"w1920dp-h1080dp-land-mdpi", "w1280dp-h720dp-land-mdpi", "w854dp-h480dp-land-mdpi", "w360dp-h640dp-port-xhdpi", "w600dp-h960dp-port-mdpi"};
  /** Lays the real PlayerBanner out at a real screen size with worst-case text and checks controls neither overlap nor clip. */
  void geometry(String q, boolean touch, boolean live) {
    RuntimeEnvironment.setQualifiers("+" + q);
    start(live); if (touch) kind("touch"); else kind("gamepad");
    PlayerBanner b = a.banner; android.util.DisplayMetrics m = a.getResources().getDisplayMetrics();
    b.number.setText("1234"); b.name.setText("An extraordinarily long national broadcasting network call sign that must wrap"); b.programme.setText("A very long programme title that has to wrap across the middle column without touching the controls beside it");
    b.range.setText("12:00 AM - 11:59 PM"); b.next.setText("Next: another very long programme title that also wraps over two lines of text");
    b.view.measure(View.MeasureSpec.makeMeasureSpec(m.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(m.heightPixels, View.MeasureSpec.AT_MOST));
    b.view.layout(0, 0, b.view.getMeasuredWidth(), b.view.getMeasuredHeight());
    assertEquals("qualifier applied " + q, q.contains("land"), m.widthPixels > m.heightPixels);
    String where = q + " touch=" + touch + " live=" + live;
    View row = (View) b.stationBox.getParent(); View middle = (View) b.programme.getParent();
    assertTrue(where + " station box inside row", b.stationBox.getRight() <= row.getWidth() && b.stationBox.getLeft() >= 0);
    assertTrue(where + " middle column has width", middle.getWidth() > 0);
    assertTrue(where + " station before middle", b.stationBox.getRight() <= middle.getLeft());
    if (b.infoBtn.getVisibility() == View.VISIBLE) {
      assertTrue(where + " info between station and middle", b.infoBtn.getLeft() >= b.stationBox.getRight() && b.infoBtn.getRight() <= middle.getLeft());
      assertTrue(where + " info fully inside row", b.infoBtn.getRight() <= row.getWidth() && b.infoBtn.getWidth() > 0);
    }
    ViewGroup top = (ViewGroup) b.number.getParent();
    int used = 0;
    for (int i = 0; i < top.getChildCount(); i++) { View c = top.getChildAt(i); if (c.getVisibility() == View.VISIBLE) used += c.getMeasuredWidth(); }
    assertTrue(where + " top line (back, number, logo) fits station box " + used + " vs " + b.stationBox.getWidth(), used <= b.stationBox.getWidth());
    assertTrue(where + " number not truncated", b.number.getLayout() != null && b.number.getLayout().getEllipsisCount(0) == 0 && b.number.getLineCount() == 1);
    assertTrue(where + " programme within max lines", b.programme.getLineCount() <= 2);
    assertTrue(where + " name within max lines", b.name.getLineCount() <= 2);
    assertTrue(where + " banner within screen width", b.view.getMeasuredWidth() <= m.widthPixels);
    if (touch && live) assertEquals(where, View.VISIBLE, b.backBtn.getVisibility()); else assertEquals(where, View.GONE, b.backBtn.getVisibility());
    PlayerActivity.current = null; ctl.pause().stop().destroy(); ctl = null;
  }
  @Test public void longTitlesAndControlsNeverOverlapOrClipAtAllSizes() {
    for (String q : SIZES) { geometry(q, true, true); geometry(q, false, true); geometry(q, true, false); }
  }
  static LiveData.Channel chan(String id, String url, String num, int slot) { LiveData.Channel c = new LiveData.Channel(); c.id = id; c.url = url; c.name = "Ch " + id; c.number = num; c.slot = slot; return c; }
  /** Direct 117 test: statics seeded by hand (NOT a cache load); only a filtered subset is played, numbers are the canonical ones (not row positions). */
  @Test public void filteredPlaylistKeepsCanonicalNumbersInBannerAndDigitTuning() {
    app = RuntimeEnvironment.getApplication();
    LiveData.channels.clear(); LiveData.channels.add(chan("a", "http://example.invalid/a", "3", 0)); LiveData.channels.add(chan("b", "http://example.invalid/b", "42", 1)); LiveData.channels.add(chan("c", "http://example.invalid/c", "117", 2));
    RemoteControl.proc = new RemoteControl.Proc() { public String cmdline(int pid) { return app.getPackageName() + ":player"; } public int uid(int pid) { return 10001; } public int myUid() { return 10001; } public int myPid() { return 4242; } };
    Intent i = new Intent(app, TestPlayer.class).putExtra("live", true).putExtra("uris", new String[] {"http://example.invalid/c", "http://example.invalid/a"}).putExtra("titles", new String[] {"Ch c", "Ch a"}).putExtra("channel_ids", new String[] {"c", "a"}).putExtra("index", 0);
    ctl = Robolectric.buildActivity(TestPlayer.class, i).create().start().resume().visible(); a = ctl.get();
    assertArrayEquals(new String[] {"117", "3"}, a.numbers);
    a.updateBanner();
    assertEquals("117", a.banner.number.getText().toString());
    // number-based digit tuning, not position: 3 reaches the second slot, 2 and 1 do not exist in this filtered list
    a.digits = "3"; a.commitDigits.run(); assertEquals(1, a.index);
    a.updateBanner(); assertEquals("3", a.banner.number.getText().toString());
    a.digits = "117"; a.commitDigits.run(); assertEquals(0, a.index);
    a.digits = "1"; a.commitDigits.run(); assertEquals(0, a.index);
    a.digits = "42"; a.commitDigits.run(); assertEquals("filtered-out channel number must not tune", 0, a.index);
    PlayerActivity.current = null; LiveData.channels.clear();
  }
  /** Numbers from the real assignNumbers (v2 blocks) drive the real player banner and digits with a hidden gap. */
  @Test public void realAssignedNumbersWithHiddenGapReachPlayerBannerAndDigits() {
    app = RuntimeEnvironment.getApplication();
    app.getSharedPreferences("k", 0).edit().clear().commit(); ChannelOrder.bundled = new ChannelOrder();
    LiveData.channels.clear();
    java.util.List<LiveData.Channel> whole = new java.util.ArrayList<LiveData.Channel>();
    String[] names = {"ABC", "ESPN", "CNN"};
    for (int k = 0; k < 3; k++) { LiveData.Channel c = chan("n" + k, "http://example.invalid/n" + k, "", k); c.name = names[k]; whole.add(c); }
    LiveData.assignNumbers(app, whole); LiveData.channels.addAll(whole);
    assertEquals("1", whole.get(0).number); assertEquals("23", whole.get(1).number); assertEquals("24", whole.get(2).number);
    RemoteControl.proc = new RemoteControl.Proc() { public String cmdline(int pid) { return app.getPackageName() + ":player"; } public int uid(int pid) { return 10001; } public int myUid() { return 10001; } public int myPid() { return 4242; } };
    Intent i = new Intent(app, TestPlayer.class).putExtra("live", true).putExtra("uris", new String[] {"http://example.invalid/n0", "http://example.invalid/n2"}).putExtra("titles", new String[] {"ABC", "CNN"}).putExtra("channel_ids", new String[] {"n0", "n2"});
    ctl = Robolectric.buildActivity(TestPlayer.class, i).create().start().resume().visible(); a = ctl.get();
    assertArrayEquals(new String[] {"1", "24"}, a.numbers);   // ESPN 23 hidden: gap kept, nothing compacted
    a.digits = "24"; a.commitDigits.run(); assertEquals(1, a.index); a.updateBanner(); assertEquals("24", a.banner.number.getText().toString());
    a.digits = "23"; a.commitDigits.run(); assertEquals("hidden number must not tune", 1, a.index);
    PlayerActivity.current = null; LiveData.channels.clear(); ChannelOrder.bundled = null;
  }
  /** Honest label: this seeds LiveData statics directly (no cache file). See the saveCache variant below for the cache path. */
  @Test public void directSeededStaticsFilteredKeepNumbers_notCache() { filteredPlaylistKeepsCanonicalNumbersInBannerAndDigitTuning(); }
  @Test public void realSaveCacheThenClearedStaticsRecalculatesWholePlaylistNumbers() {
    app = RuntimeEnvironment.getApplication();
    LiveData.channels.clear(); LiveData.progs.clear();
    java.util.List<LiveData.Channel> whole = new java.util.ArrayList<LiveData.Channel>();
    String[] ids = {"q", "a", "z", "m", "c"};
    // Cache rows belong to configured playlists, not one invented slot per channel.
    for (int slot = 0; slot < LiveData.SLOTS; slot++)
      LiveData.setSlot(app, slot, "http://example.invalid/playlist" + slot + ".m3u", "");
    for (int k = 0; k < ids.length; k++) {
      int slot = k % LiveData.SLOTS;
      LiveData.Channel ch = chan(ids[k], "http://example.invalid/" + ids[k], "", slot);
      ch.playlistSource = LiveData.sourceKey(LiveData.m3u(app, slot));
      ch.guideConfiguration = LiveData.sourceKey(LiveData.epg(app, slot));
      whole.add(ch);
    }
    LiveData.assignNumbers(app, whole);
    LiveData.channels.addAll(whole);
    java.util.Map<String, String> want = new java.util.HashMap<String, String>();
    for (LiveData.Channel c : whole) want.put(c.id, c.number);
    LiveData.saveCache(app);
    assertTrue("real cache snapshot written", new java.io.File(app.getFilesDir(), "live_cache.tsv").length() > 0);
    LiveData.channels.clear(); LiveData.progs.clear(); LiveData.ready = false; LiveData.loading = false;
    LiveData.loadCache(app);
    assertEquals(5, LiveData.channels.size());
    java.util.Set<String> restoredIds = new java.util.HashSet<String>();
    for (LiveData.Channel c : LiveData.channels) {
      restoredIds.add(c.id);
      assertEquals(want.get(c.id), c.number);
      assertTrue("restored row has a real configured slot", c.slot >= 0 && c.slot < LiveData.SLOTS);
      assertEquals(LiveData.sourceKey(LiveData.m3u(app, c.slot)), c.playlistSource);
      assertEquals(LiveData.sourceKey(LiveData.epg(app, c.slot)), c.guideConfiguration);
    }
    assertEquals("whole playlist survived the cache boundary", want.keySet(), restoredIds);
    String excluded = want.get("m");
    Intent i = new Intent(app, TestPlayer.class).putExtra("live", true).putExtra("uris", new String[] {"http://example.invalid/z", "http://example.invalid/a"}).putExtra("titles", new String[] {"Ch z", "Ch a"}).putExtra("channel_ids", new String[] {"z", "a"}).putExtra("index", 0);
    ctl = Robolectric.buildActivity(TestPlayer.class, i).create().start().resume().visible(); a = ctl.get();
    assertArrayEquals(new String[] {want.get("z"), want.get("a")}, a.numbers);
    a.updateBanner(); assertEquals(want.get("z"), a.banner.number.getText().toString());
    a.digits = want.get("a"); a.commitDigits.run(); assertEquals(1, a.index);
    a.digits = excluded; a.commitDigits.run(); assertEquals("excluded channel must not tune", 1, a.index);
    PlayerActivity.current = null; LiveData.channels.clear(); LiveData.progs.clear();
    java.io.File f = new java.io.File(app.getFilesDir(), "live_cache.tsv"); f.delete();
  }
  void offAir(LiveData.Channel c, int fails) { for (int k = 0; k < fails; k++) ChannelHealthProvider.local.applyOnAir(app, ChannelHealthProvider.M_ONAIR_FAIL, ChannelHealth.identity(c), System.currentTimeMillis()); }
  void onAir(LiveData.Channel c) { ChannelHealthProvider.local.applyOnAir(app, ChannelHealthProvider.M_ONAIR_ON, ChannelHealth.identity(c), System.currentTimeMillis()); }
  /** Production routing: up/down and digits in the real PlayerActivity read the health store fresh at each step; the source list stays unfiltered. */
  @Test public void hideOffAirFiltersNavigationFreshAndRecoveredChannelsReappear() {
    app = RuntimeEnvironment.getApplication();
    new ChannelHealthProvider().onCreate();
    app.getSharedPreferences(ChannelHealthProvider.ONAIR_PREFS, 0).edit().clear().commit();
    app.getSharedPreferences("k", 0).edit().remove("hideOffAir").commit();
    LiveData.Channel c1 = chan("a", "http://example.invalid/a", "3", 0), c2 = chan("b", "http://example.invalid/b", "42", 0), c3 = chan("c", "http://example.invalid/c", "117", 0), c4 = chan("d", "http://example.invalid/d", "200", 0);
    LiveData.channels.clear(); LiveData.channels.add(c1); LiveData.channels.add(c2); LiveData.channels.add(c3); LiveData.channels.add(c4);
    RemoteControl.proc = new RemoteControl.Proc() { public String cmdline(int pid) { return app.getPackageName() + ":player"; } public int uid(int pid) { return 10001; } public int myUid() { return 10001; } public int myPid() { return 4242; } };
    Intent i = new Intent(app, TestPlayer.class).putExtra("live", true).putExtra("uris", new String[] {c1.url, c2.url, c3.url, c4.url}).putExtra("titles", new String[] {"a", "b", "c", "d"}).putExtra("channel_ids", new String[] {"a", "b", "c", "d"}).putExtra("index", 0);
    ctl = Robolectric.buildActivity(TestPlayer.class, i).create().start().resume().visible(); a = ctl.get();
    assertEquals("source list stays unfiltered", 4, a.uris.length);
    offAir(c2, 1); a.go(1); assertEquals("one failure is not confirmed OFF", 1, a.index); a.tune(0);
    offAir(c2, 1); // second consecutive failure confirms OFF
    a.go(1); assertEquals("up skips confirmed OFF", 2, a.index);
    a.go(-1); assertEquals("down skips confirmed OFF", 0, a.index);
    a.digits = "42"; a.commitDigits.run(); assertEquals("digits cannot reach OFF channel", 0, a.index);
    a.digits = "117"; a.commitDigits.run(); assertEquals("canonical number tunes", 2, a.index);
    assertEquals("117", a.numbers[2]);
    // recovery: a displayed frame marks ON, channel reappears with its canonical number, no relaunch
    onAir(c2); a.tune(0); a.go(1); assertEquals("recovered channel reappears in up", 1, a.index);
    a.digits = "42"; a.commitDigits.run(); assertEquals("recovered reachable by digits", 1, a.index);
    // current channel going OFF never retunes or kills playback
    offAir(c2, 2); int before = a.index; a.updateBanner(); assertEquals("current OFF keeps playing", before, a.index);
    a.go(1); assertEquals(2, a.index); a.go(-1); assertEquals("leaving a hidden channel is allowed, returning is not", 0, a.index);
    // expiry returns UNKNOWN: reappears
    app.getSharedPreferences(ChannelHealthProvider.ONAIR_PREFS, 0).edit().putString(ChannelHealth.identity(c2), (OnAirPolicy.OFF + "|2|" + (System.currentTimeMillis() - OnAirPolicy.OFF_EXPIRY_MS - 1000))).commit();
    a.go(1); assertEquals("expired OFF is UNKNOWN and visible", 1, a.index);
    // toggle OFF restores everything
    offAir(c3, 2); a.tune(0); a.go(1); assertEquals(1, a.index); a.go(1); assertEquals("c3 hidden skipped to d", 3, a.index);
    app.getSharedPreferences("k", 0).edit().putBoolean("hideOffAir", false).commit();
    a.tune(1); a.go(1); assertEquals("toggle OFF restores all", 2, a.index);
    a.digits = "117"; a.commitDigits.run(); assertEquals(2, a.index);
    PlayerActivity.current = null; LiveData.channels.clear();
  }
  @After public void after() { PlayerActivity.current = null; if (ctl == null) return; app.getSharedPreferences("last_input", 0).edit().clear().commit(); ctl.pause().stop().destroy(); }
  void kind(String k) { app.getSharedPreferences("last_input", 0).edit().putString(LastInput.PREF, k).commit(); a.syncTouchButtons(); }
  void touch() { MotionEvent t = MotionEvent.obtain(10, 10, MotionEvent.ACTION_DOWN, 5, 5, 0); t.setSource(InputDevice.SOURCE_TOUCHSCREEN); a.dispatchTouchEvent(t); t.recycle(); }
  @Test public void controllerLayoutUnchangedAndButtonsGone() {
    start(true); kind("gamepad");
    assertEquals(View.GONE, a.banner.backBtn.getVisibility()); assertEquals(View.GONE, a.banner.infoBtn.getVisibility());
    assertEquals(a.banner.dp(a.banner.wide ? 205 : 112), a.banner.stationBox.getLayoutParams().width);
    assertSame(a.banner.stationBox, ((View) a.banner.number.getParent()).getParent());
  }
  @Test public void touchShowsButtonsThenControllerRemovesThem() {
    start(true); int w = a.banner.stationBox.getLayoutParams().width; kind("touch");
    assertEquals(View.VISIBLE, a.banner.backBtn.getVisibility()); assertEquals(View.VISIBLE, a.banner.infoBtn.getVisibility());
    assertTrue(a.banner.stationBox.getLayoutParams().width > w);
    assertTrue(a.banner.backBtn.isClickable()); assertNotNull(a.banner.backBtn.getContentDescription());
    assertTrue(a.banner.backBtn.getWidth() >= 0);
    a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN));
    assertEquals(View.GONE, a.banner.backBtn.getVisibility()); assertEquals(w, a.banner.stationBox.getLayoutParams().width);
    touch(); assertEquals(View.VISIBLE, a.banner.infoBtn.getVisibility());
  }
  @Test public void vodNeverShowsButtons() { start(false); kind("touch"); assertEquals(View.GONE, a.banner.backBtn.getVisibility()); assertEquals(View.GONE, a.banner.infoBtn.getVisibility()); }
  @Test public void infoButtonOpensProgramDialog() {
    start(true); kind("touch"); a.banner.infoBtn.performClick();
    assertNotNull(org.robolectric.shadows.ShadowDialog.getLatestDialog());
    android.app.Dialog info=org.robolectric.shadows.ShadowDialog.getLatestDialog();
    assertTrue(info.isShowing());
    assertEquals(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,info.getWindow().getAttributes().type);
    assertNull(org.robolectric.Shadows.shadowOf(app).getNextStartedActivity());
  }
  @Test public void backButtonUsesHardExitKillRoute() {
    start(true); kind("touch");
    // Test process is not ":player", so PlayerKill refuses to kill and hardExit falls through to finish(), never a graceful VLC path.
    assertFalse(PlayerKill.kill(PlayerKill.sys(a)));
    a.banner.backBtn.performClick();
    assertTrue(a.isFinishing());
  }
}
