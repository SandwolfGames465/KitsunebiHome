package com.android.cts.kitsunebihome;

import java.util.Locale;

/** Fixed-size histogram, with exact misses and worst interval. */
final class PerformanceIntervals {
  static final long STEP = 250000L;
  static final int BINS = 8001;
  static final long DURATION_MS = 72L * 60 * 60 * 1000;
  private final long[] bins = new long[BINS];
  private long previous, count, misses, worst;
  private long refreshPeriod = 16666667L, minimumPeriod, maximumPeriod;

  /** Nominal display cadence, not a measured presentation timestamp. */
  void refreshRate(float hz) {
    long next = hz >= 1 && hz <= 1000 ? Math.round(1000000000.0 / hz) : 16666667L;
    if (next != refreshPeriod) { refreshPeriod = next; resetAnchor(); }
  }

  void resetAnchor() { previous = 0; }
  void sample(long ns) {
    long before = previous;
    previous = ns;
    if (before == 0 || ns <= before) return;
    long delta = ns - before;
    count++;
    if (delta > refreshPeriod + refreshPeriod / 2) misses++;
    if (minimumPeriod == 0 || refreshPeriod < minimumPeriod) minimumPeriod = refreshPeriod;
    if (refreshPeriod > maximumPeriod) maximumPeriod = refreshPeriod;
    if (delta > worst) worst = delta;
    bins[(int)Math.min(BINS - 1, (delta - 1) / STEP)]++;
  }
  PerformanceIntervals snapshot() {
    PerformanceIntervals copy = new PerformanceIntervals();
    System.arraycopy(bins, 0, copy.bins, 0, BINS);
    copy.count = count; copy.misses = misses; copy.worst = worst;
    copy.refreshPeriod = refreshPeriod; copy.minimumPeriod = minimumPeriod; copy.maximumPeriod = maximumPeriod;
    return copy;
  }
  private String percentile(int p) {
    long rank = (count * p + 99) / 100;
    long sum = 0;
    for (int i = 0; i < BINS; i++) {
      sum += bins[i];
      if (sum >= rank) return i == BINS - 1 ? ">2000" :
          String.format(Locale.US, "%.2f", (i + 1) * STEP / 1e6);
    }
    return "n/a";
  }
  String report(String label) {
    if (count == 0) return label + " | N=0 | no samples\n";
    return String.format(Locale.US, "%s | N=%d | long intervals (>1.5x refresh)=%d (%.2f%%) | P95=%s ms | P99=%s ms | worst=%.3f ms | nominal refresh period=%.3f..%.3f ms%n",
        label, count, misses, 100.0 * misses / count, percentile(95), percentile(99), worst / 1e6, minimumPeriod / 1e6, maximumPeriod / 1e6);
  }
}
