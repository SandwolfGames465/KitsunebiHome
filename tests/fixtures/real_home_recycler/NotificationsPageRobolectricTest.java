package com.android.cts.kitsunebihome;
import android.content.*;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;

/** Real MainActivity + real NotificationsPage rows over the real store. Robolectric API 28, not hardware. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE,qualifiers="w960dp-h540dp-land-xhdpi")
public class NotificationsPageRobolectricTest {
  MainActivity a; ActivityController<MainActivity> c;
  @Before public void up() {
    ShadowSettings.setCanDrawOverlays(true);
    c = Robolectric.buildActivity(MainActivity.class).setup().visible(); a = c.get(); idle();
    RecoListener.STORE.replaceAll(new ArrayList<NotifStore.Item>());
  }
  @After public void down() { RecoListener.STORE.setOnChange(null); RecoListener.STORE.replaceAll(new ArrayList<NotifStore.Item>()); RecoListener.live = null; if (c != null) c.pause().stop().destroy(); }
  void idle() { Shadows.shadowOf(Looper.getMainLooper()).idle(); }
  static NotifStore.Item it(String k, long w, boolean cl) { NotifStore.Item i = new NotifStore.Item(); i.key = k; i.pkg = "p.x"; i.title = "T" + k; i.text = "body " + k; i.when = w; i.clearable = cl; return i; }
  View find(View v, String s) { if (v instanceof TextView && ((TextView) v).getText().toString().equals(s)) return v; if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) { View f = find(g.getChildAt(i), s); if (f != null) return f; } } return null; }
  LinearLayout list, root; TextView empty, clear;
  void mount() { list = new LinearLayout(a); empty = new TextView(a); clear = new TextView(a); }
  @Test public void rowsNewestFirstWithDismissOnlyWhenClearable() {
    mount(); RecoListener.STORE.put(it("a", 10, true)); RecoListener.STORE.put(it("b", 20, false));
    NotificationsPage.fill(a, list, empty, clear);
    assertEquals(2, list.getChildCount());
    assertEquals("b", list.getChildAt(0).getTag()); assertNull("ongoing has no Dismiss", find(list.getChildAt(0), "Dismiss")); assertNotNull(find(list.getChildAt(1), "Dismiss"));
    assertEquals(View.GONE, empty.getVisibility()); assertEquals(View.VISIBLE, clear.getVisibility());
  }
  @Test public void emptyShowsMessageAndHidesClearAll() {
    mount(); NotificationsPage.fill(a, list, empty, clear);
    assertEquals(0, list.getChildCount()); assertEquals(View.VISIBLE, empty.getVisibility()); assertEquals(View.GONE, clear.getVisibility());
  }
  @Test public void focusStaysOnSameRowWhenOtherArrivesAndMovesToNeighbourWhenRemoved() {
    mount(); ViewGroup top = (ViewGroup) a.getWindow().getDecorView(); ((ViewGroup) top.getChildAt(0)).addView(list);
    for (int i = 0; i < 3; i++) RecoListener.STORE.put(it("k" + i, 10 + i, true));
    NotificationsPage.fill(a, list, empty, clear);                       // order k2,k1,k0
    list.getChildAt(1).requestFocus(); assertTrue(list.getChildAt(1).hasFocus());
    RecoListener.STORE.put(it("k9", 99, true));                          // new row on top
    NotificationsPage.fill(a, list, empty, clear);
    assertEquals("k1", list.getFocusedChild().getTag());
    RecoListener.STORE.remove("k1");
    NotificationsPage.fill(a, list, empty, clear);
    assertNotNull(list.getFocusedChild()); assertEquals(3, list.getChildCount());
  }
  @Test public void dismissAndClearAllWithoutListenerFailSafely() {
    assertFalse(RecoListener.dismiss("x")); assertFalse(RecoListener.clearAll());
    mount(); RecoListener.STORE.put(it("a", 1, true)); NotificationsPage.fill(a, list, empty, clear);
    find(list.getChildAt(0), "Dismiss").performClick(); idle();
    assertEquals("store unchanged when access not connected", 1, RecoListener.STORE.size());
  }
  @Test public void notificationsTabBuildsGrantLinkWithoutAccess() {
    PageRecord r = a.buildRecord("notifications");
    assertNotNull(find(r.view, "Grant notification access to show notifications (tap here)."));
  }
}
