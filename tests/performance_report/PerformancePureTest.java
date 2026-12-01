package com.android.cts.kitsunebihome;
public class PerformancePureTest {
  private static int checks;
  static void check(boolean v){checks++;if(!v)throw new AssertionError("check "+checks);}
  public static void main(String[] args) {
    PerformanceIntervals x=new PerformanceIntervals();
    check(x.report("test").contains("N=0"));
    x.sample(1000000000L);x.sample(1016600000L);x.sample(1050000000L);
    String s=x.report("test");check(s.contains("N=2"));check(s.contains("long intervals (>1.5x refresh)=1"));check(s.contains("worst=33.400"));
    x.resetAnchor();x.sample(20000000000L);check(x.report("test").contains("N=2"));
    PerformanceIntervals snap=x.snapshot();x.sample(23000000000L);
    check(snap.report("test").contains("N=2"));check(x.report("test").contains("P99=>2000"));
    // The J7 report's 16.639 ms is ordinary 60 Hz, not a long interval.
    for (float hz : new float[]{60, 59.94f, 90, 120, 144}) {
      PerformanceIntervals cadence=new PerformanceIntervals();cadence.refreshRate(hz);
      long period=Math.round(1000000000.0/hz),t=1000000000L;cadence.sample(t);
      for(int i=0;i<100;i++){t+=period;cadence.sample(t);}
      s=cadence.report("cadence");check(s.contains("N=100"));check(s.contains("refresh)=0"));
      t+=period+period/2;cadence.sample(t);check(cadence.report("cadence").contains("refresh)=0"));
      t+=period+period/2+1;cadence.sample(t);check(cadence.report("cadence").contains("refresh)=1"));
      PerformanceIntervals before=cadence.snapshot();cadence.refreshRate(30);cadence.sample(t+10000000000L);
      check(before.report("cadence").contains("N=102"));check(cadence.report("cadence").contains("N=102"));
    }
    PerformanceIntervals j7=new PerformanceIntervals();j7.sample(1000000000L);j7.sample(1016639000L);
    check(j7.report("J7").contains("refresh)=0"));
    for(float invalid:new float[]{0,-1,Float.NaN,Float.POSITIVE_INFINITY}) {
      PerformanceIntervals fallback=new PerformanceIntervals();fallback.refreshRate(invalid);
      fallback.sample(1000000000L);fallback.sample(1016666667L);
      check(fallback.report("fallback").contains("refresh)=0"));
    }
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
