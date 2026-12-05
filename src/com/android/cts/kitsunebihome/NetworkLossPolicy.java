package com.android.cts.kitsunebihome;

/** Pure clock-driven state machine for Live TV network loss. Times are monotonic ms supplied by caller. */
public final class NetworkLossPolicy {
    public static final int ONLINE = 0, CHECKING = 1, TIMED_OUT = 2;
    public static final long TIMEOUT_MS = 60000L, DEBOUNCE_MS = 500L;
    public static final String TIMEOUT_MSG =
        "The VulpoSAT wireless hub is not connected. Connect to WiFi, or contact customer service.";

    public static final class Action {
        public final int state, percent;
        public final boolean retune, changed;
        Action(int s, int p, boolean r, boolean c) { state = s; percent = p; retune = r; changed = c; }
    }

    private int state = ONLINE, percent = 0;
    private long checkStart = 0, onlineSince = -1;
    private boolean online = true, playbackBlocked;

    public int state() { return state; }

    /** Report connectivity (callback or poll). Duplicate reports are harmless. */
    public Action onOnline(boolean nowOnline, long now) {
        online = nowOnline;
        if (!nowOnline) {
            onlineSince = -1;
            if (state == ONLINE) { state = CHECKING; percent = 0; checkStart = now; return act(false, true); }
        } else if (state != ONLINE && onlineSince < 0) {
            onlineSince = now;
        }
        return tick(now);
    }

    public Action tick(long now) {
        if (playbackBlocked) return act(false, false);
        if (state != ONLINE && online && onlineSince >= 0 && now - onlineSince >= DEBOUNCE_MS) {
            state = ONLINE; percent = 0; onlineSince = -1;
            return act(true, true);
        }
        if (state == CHECKING) {
            long e = now - checkStart;
            if (e >= TIMEOUT_MS) { state = TIMED_OUT; percent = 100; return act(false, true); }
            int p = (int) Math.min(99, Math.max(0, e * 100 / TIMEOUT_MS));
            if (p != percent) { percent = p; return act(false, true); }
        }
        return act(false, false);
    }

    /** Play/OK on the timeout message: restart the 60s check. */
    public Action retry(long now) {
        if (state == TIMED_OUT) {
            playbackBlocked = false;
            state = CHECKING; percent = 0; checkStart = now;
            if (online) onlineSince = now;
            return act(false, true);
        }
        return act(false, false);
    }

    /** Native restart deadline, latched until explicit retry even when connectivity stays online. */
    public Action playbackTimedOut() {
        playbackBlocked = true; state = TIMED_OUT; percent = 100; onlineSince = -1;
        return act(false, true);
    }

    public void reset() { playbackBlocked = false; state = ONLINE; percent = 0; onlineSince = -1; online = true; }

    private Action act(boolean retune, boolean changed) { return new Action(state, percent, retune, changed); }
}
