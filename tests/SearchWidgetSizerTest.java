package com.android.cts.kitsunebihome;
import java.util.*;
public class SearchWidgetSizerTest {
  static int n = 0;
  static void check(boolean b, String m) { if (!b) throw new AssertionError(m); n++; }
  static class Rec implements SearchWidgetSizer.Sink {
    List<String> calls = new ArrayList<>(); boolean fail;
    public void options(int a, int b, int c, int d) { if (fail) throw new IllegalStateException(); calls.add("opt:" + a + "," + b + "," + c + "," + d); }
  }
  public static void main(String[] x) {
    Rec r = new Rec(); SearchWidgetSizer s = new SearchWidgetSizer(r);
    check(s.apply(540, 144, 3f, true), "applied");
    check(r.calls.size() == 1 && r.calls.get(0).equals("opt:180,48,180,48"), "single exact options update " + r.calls);
    check(!s.apply(540, 144, 3f, true) && r.calls.size() == 1, "unchanged no-op");
    check(s.apply(900, 144, 3f, true) && r.calls.get(1).equals("opt:300,48,300,48"), "resize");
    int c = r.calls.size();
    check(!s.apply(300, 144, 3f, false) && r.calls.size() == c, "detached skipped");
    check(!s.apply(0, 144, 3f, true) && !s.apply(300, 0, 3f, true), "zero size skipped");
    r.fail = true;
    check(!s.apply(600, 144, 3f, true), "failure reported");
    r.fail = false;
    check(s.apply(600, 144, 3f, true) && r.calls.get(r.calls.size() - 1).equals("opt:200,48,200,48"), "retry same size after failure");
    check(!s.apply(600, 144, 3f, true), "no repeat after success");
    System.out.println("search widget sizer " + n + " checks pass");
  }
}
