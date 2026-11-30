package com.android.cts.kitsunebihome;

import java.util.Random;

/** Receiver-like presenter for real tune-in progress. Pure Java, no timers. */
public final class AcquisitionProgress {
    public static final int MAX_BEFORE_LOCK = 99;
    private Random rnd = new Random(0);
    private long lastNow;
    private long nextStepAt;
    private int shown;
    private int target;      // latest real bounded percent
    private boolean started;

    public AcquisitionProgress() { reset(0L, 0L); }

    public synchronized void reset(long seed, long now) {
        rnd = new Random(seed);
        lastNow = now;
        shown = 0;
        target = 0;
        started = false;
        nextStepAt = now + delay();
    }

    private long delay() {
        if (rnd.nextInt(8) == 0) return 1500L;
        return 350L + rnd.nextInt(1351);
    }

    /** locked = actual playback confirmed (frame shown and hold released). */
    public synchronized int update(long now, int actualPercent, boolean locked) {
        if (now < lastNow) { nextStepAt = now + delay(); }
        lastNow = now;
        if (started) return 100;
        if (locked) { started = true; shown = 100; return 100; }
        int raw = Math.max(0, Math.min(MAX_BEFORE_LOCK, actualPercent));
        target = raw;
        if (shown > raw) { shown = raw; nextStepAt = now + delay(); return shown; }
        if (now >= nextStepAt) {
            int gap = target - shown;
            if (gap > 0) {
                int r = rnd.nextInt(10);
                if (r == 0 && shown > 3) {
                    shown -= 1 + rnd.nextInt(3);
                    if (shown < 1) shown = 1;
                } else if (r < 3) {
                    shown = target;
                } else {
                    int step = 1 + rnd.nextInt(Math.max(1, Math.min(gap, 12)));
                    shown = Math.min(target, shown + step);
                }
            } else if (shown > 3 && shown == target && rnd.nextInt(12) == 0) {
                shown -= 1 + rnd.nextInt(2);
            }
            nextStepAt = now + delay();
        }
        return shown;
    }
}
