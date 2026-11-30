package com.android.cts.kitsunebihome;
import java.util.*;
public class NotifStoreTest {
  static int n; static void ok(boolean b, String m) { n++; if (!b) throw new AssertionError(m); }
  static NotifStore.Item it(String k, long w, boolean c) { NotifStore.Item i = new NotifStore.Item(); i.key = k; i.when = w; i.clearable = c; i.title = k; return i; }
  public static void main(String[] a) {
    NotifStore s = new NotifStore(); final int[] ch = {0}; s.setOnChange(new Runnable() { public void run() { ch[0]++; } });
    s.put(it("a", 10, true)); s.put(it("b", 30, false)); s.put(it("c", 20, true));
    List<NotifStore.Item> l = s.snapshot();
    ok(l.size() == 3 && l.get(0).key.equals("b") && l.get(1).key.equals("c") && l.get(2).key.equals("a"), "newest first");
    ok(s.clearableCount() == 2, "clearable count");
    s.put(it("a", 40, true)); ok(s.size() == 3 && s.snapshot().get(0).key.equals("a"), "update replaces and moves");
    int c0 = ch[0]; s.remove("zzz"); ok(ch[0] == c0, "missing remove silent");
    s.remove("b"); ok(s.size() == 2 && ch[0] == c0 + 1, "remove notifies");
    for (int i = 0; i < 300; i++) s.put(it("k" + i, 100 + i, true)); ok(s.size() == NotifStore.MAX, "bounded");
    ok(s.snapshot().get(0).key.equals("k299"), "newest kept");
    ok(NotifStore.focusAfterRemove(0, 0) == -1 && NotifStore.focusAfterRemove(2, 3) == 2 && NotifStore.focusAfterRemove(3, 3) == 2 && NotifStore.focusAfterRemove(1, 5) == 1, "focus");
    s.replaceAll(new ArrayList<NotifStore.Item>()); ok(s.size() == 0, "replaceAll empty");
    System.out.println("notif store ok: " + n + " checks");
  }
}
