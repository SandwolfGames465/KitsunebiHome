package com.android.cts.kitsunebihome;
public class PerformancePureTest {
  private static int checks;
  static void check(boolean v){checks++;if(!v)throw new AssertionError("check "+checks);}
  public static void main(String[] args) {
    PerformanceIntervals x=new PerformanceIntervals();
    check(x.report("test").contains("N=0"));
    x.sample(1000000000L);x.sample(1016600000L);x.sample(1050000000L);
    String s=x.report("test");check(s.contains("N=2"));check(s.contains(">16.6 ms=1"));check(s.contains("worst=33.400"));
    x.resetAnchor();x.sample(20000000000L);check(x.report("test").contains("N=2"));
    PerformanceIntervals snap=x.snapshot();x.sample(23000000000L);
    check(snap.report("test").contains("N=2"));check(x.report("test").contains("P99=>2000"));
    PerformanceProcess p=new PerformanceProcess();
    p.begin(50,100,80,true);p.counts.incrementAndGet(PerformanceProcess.WIDGET_TICK);
    p.screen(150,false);p.screen(150,false);
    s=p.report(75,250,120);check(s.contains("CPU ms=25"));check(s.contains("Elapsed session ms=150"));
    check(s.contains("Uptime session ms=40"));check(s.contains("Interactive screen ms=50"));
    check(s.contains("Noninteractive screen ms=100"));check(s.contains("Screen transitions observed=1"));
    check(s.contains("widget tick callbacks=1"));check(s.contains("NOT kernel/system wakeups"));
    p.begin(20,500,300,true);check(p.counts.get(PerformanceProcess.WIDGET_TICK)==0);
    check(p.report(10,450,200).contains("CPU ms=0"));
    System.out.println(checks+" pure accounting/histogram checks passed");
  }
}
