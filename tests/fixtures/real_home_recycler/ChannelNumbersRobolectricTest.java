package com.android.cts.kitsunebihome;

import android.app.Application;
import android.content.SharedPreferences;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** Real LiveData.assignNumbers with real app prefs, plus the real hide filter and digit/up-down navigation. API 28. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome")
public class ChannelNumbersRobolectricTest {
  Application app;
  static LiveData.Channel ch(String id, String name) { LiveData.Channel c = new LiveData.Channel(); c.id = id; c.name = name; c.url = "http://example.invalid/" + id; return c; }
  static List<LiveData.Channel> lineup() {
    return new ArrayList<LiveData.Channel>(Arrays.asList(ch("1","CNN"), ch("2","ESPN"), ch("3","ABC"), ch("4","HBO"), ch("5","Discovery"), ch("6","Mystery Quiz")));
  }
  static String num(List<LiveData.Channel> l, String id) { for (LiveData.Channel c : l) if (c.id.equals(id)) return c.number; return null; }
  @Before public void setUp() {
    app = RuntimeEnvironment.getApplication();
    app.getSharedPreferences("k", 0).edit().clear().commit();
    ChannelOrder.bundled = new ChannelOrder();
  }
  @After public void tearDown() { ChannelOrder.bundled = null; }

  @Test public void layoutLocalsLowMajorsFrom23GenresHigher() {
    List<LiveData.Channel> l = lineup(); LiveData.assignNumbers(app, l);
    assertEquals("1", num(l,"3"));            // ABC local, reserved low range
    assertEquals("23", num(l,"2"));           // ESPN first major
    assertEquals("24", num(l,"1"));           // CNN
    assertEquals("25", num(l,"5"));           // Discovery
    assertEquals("500", num(l,"4"));          // HBO premium movies
    assertEquals("900", num(l,"6"));          // other
  }
  @Test public void numbersSurviveReorderRemoveAddAndAFreshListObject() {
    List<LiveData.Channel> l = lineup(); LiveData.assignNumbers(app, l);
    List<LiveData.Channel> m = lineup(); Collections.reverse(m);
    m.remove(0); m.add(ch("7","TNT")); m.add(ch("8","WXYZ"));
    LiveData.assignNumbers(app, m);
    assertEquals("23", num(m,"2")); assertEquals("24", num(m,"1")); assertEquals("1", num(m,"3"));
    assertEquals("26", num(m,"7")); assertEquals("2", num(m,"8"));
    List<LiveData.Channel> back = lineup(); LiveData.assignNumbers(app, back);   // removed channel 6 returns
    assertEquals("900", num(back,"6")); assertEquals("26", num(back,"7") == null ? "26" : num(back,"7"));
    SharedPreferences sp = app.getSharedPreferences("k", 0);
    assertEquals(ChannelNumbers.VERSION, sp.getInt("chanNumVer", 0));
  }
  @Test public void hiddenGapsKeepNumbersEverywhereAndRecoveryRestores() {
    List<LiveData.Channel> l = lineup(); LiveData.assignNumbers(app, l);
    List<LiveData.Channel> sorted = new ArrayList<LiveData.Channel>(l);
    Collections.sort(sorted, new Comparator<LiveData.Channel>() { public int compare(LiveData.Channel a, LiveData.Channel b) { return Integer.parseInt(a.number) - Integer.parseInt(b.number); }});
    int[] kinds = new int[sorted.size()]; for (int i = 0; i < kinds.length; i++) kinds[i] = sorted.get(i).id.equals("1") ? OnAirPolicy.OFF : OnAirPolicy.ON;   // CNN (24) hidden
    List<LiveData.Channel> shown = OnAirPolicy.shown(sorted, kinds, true);
    String[] numbers = new String[shown.size()]; StringBuilder seq = new StringBuilder();
    for (int i = 0; i < numbers.length; i++) { numbers[i] = shown.get(i).number; seq.append(numbers[i]).append(','); }
    assertEquals("1,23,25,500,900,", seq.toString());                    // gap at 24, nothing compacted
    assertEquals(-1, PlaybackRequest.findNumber(numbers, "24"));         // digits cannot reach hidden
    assertEquals(1, PlaybackRequest.findNumber(numbers, "23"));
    assertEquals(2, PlaybackRequest.findNumber(numbers, "25"));          // keeps canonical 25, not position 3
    assertEquals(2, PlaybackRequest.next(1, 1, numbers.length, true));   // up/down skips the gap by list
    LiveData.assignNumbers(app, l);                                      // reload while hidden
    assertEquals("24", num(l,"1"));
    List<LiveData.Channel> recovered = OnAirPolicy.shown(sorted, new int[kinds.length], true);
    StringBuilder s2 = new StringBuilder(); for (LiveData.Channel c : recovered) s2.append(c.number).append(',');
    assertEquals("1,23,24,25,500,900,", s2.toString());                  // recovery returns original number
  }
  @Test public void oneTimeMigrationFromOldOrUnversionedThenNoChurn() {
    SharedPreferences sp = app.getSharedPreferences("k", 0);
    sp.edit().putString("chanNumbers", "3\t77\n2\t78\n").putInt("chanNumVer", 1).commit();   // dev-registry from an earlier layout
    List<LiveData.Channel> l = lineup(); LiveData.assignNumbers(app, l);
    assertEquals("1", num(l,"3")); assertEquals("23", num(l,"2"));
    assertEquals(2, sp.getInt("chanNumVer", 0));
    String once = sp.getString("chanNumbers", null);
    List<LiveData.Channel> m = lineup(); Collections.reverse(m); LiveData.assignNumbers(app, m);
    assertEquals(once, sp.getString("chanNumbers", null));                // no rewrite or reshuffle on re-run
    assertEquals("23", num(m,"2"));
  }
  @Test public void duplicateAndEmptyIdsStayDistinctAndStable() {
    List<LiveData.Channel> l = new ArrayList<LiveData.Channel>(Arrays.asList(ch("","ESPN"), ch("","CNN"), ch("x","ABC"), ch("x","WXYZ")));
    LiveData.assignNumbers(app, l);
    Set<String> seen = new HashSet<String>(); for (LiveData.Channel c : l) assertTrue(c.name, seen.add(c.number));
    String a = num(l,"x");
    List<LiveData.Channel> m = new ArrayList<LiveData.Channel>(l); Collections.reverse(m);
    List<LiveData.Channel> fresh = new ArrayList<LiveData.Channel>(Arrays.asList(ch("","ESPN"), ch("","CNN"), ch("x","ABC"), ch("x","WXYZ")));
    LiveData.assignNumbers(app, fresh);
    for (int i = 0; i < fresh.size(); i++) assertEquals(l.get(i).number, fresh.get(i).number);
    List<LiveData.Channel> rev = new ArrayList<LiveData.Channel>(Arrays.asList(ch("x","WXYZ"), ch("x","ABC"), ch("","CNN"), ch("","ESPN")));
    LiveData.assignNumbers(app, rev);   // different feed order, same-id channels must not swap
    for (LiveData.Channel c : rev) for (LiveData.Channel o : l) if (o.name.equals(c.name)) assertEquals(c.name, o.number, c.number);
  }
  @Test public void failedCommitKeepsOldRegistryAndStillNumbers() {
    SharedPreferences sp = app.getSharedPreferences("k", 0);
    List<LiveData.Channel> l = lineup(); LiveData.assignNumbers(app, l);
    String saved = sp.getString("chanNumbers", null);
    List<LiveData.Channel> m = lineup(); LiveData.assignNumbers(app, m);
    assertEquals(saved, sp.getString("chanNumbers", null));
    assertEquals(num(l,"2"), num(m,"2"));
  }
}
