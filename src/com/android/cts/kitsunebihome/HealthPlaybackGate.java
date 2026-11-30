package com.android.cts.kitsunebihome;

import android.app.ActivityManager;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.media.AudioManager;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Process;
import java.util.List;

/** Decides whether anything is playing. Unknown own-player state blocks probes (fail closed). */
final class HealthPlaybackGate {
  private HealthPlaybackGate() {}

  /** True when the probe must not run: playing, paused, acquiring, or state unknown. */
  static boolean isPlaying(Context c) { return state(c) != HealthProbePolicy.IDLE; }

  static int state(Context c) {
    int own = HealthProbePolicy.ownPlayerState(false, false, false);
    try { own = ownPlayer(c); } catch (RuntimeException ignored) {}
    if (own != HealthProbePolicy.IDLE) return own;
    boolean music = false;
    try { AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE); music = am != null && am.isMusicActive(); }
    catch (RuntimeException ignored) {}
    return HealthProbePolicy.combine(own, music, sessions(c));
  }

  /** Same-UID process list: exact "pkg:player" present blocks, even paused. Must also list this process. */
  private static int ownPlayer(Context c) {
    ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
    List<ActivityManager.RunningAppProcessInfo> l = am == null ? null : am.getRunningAppProcesses();
    if (l == null) return HealthProbePolicy.UNKNOWN;
    String player = c.getPackageName() + ":player"; int me = Process.myPid(), uid = Process.myUid();
    boolean self = false, has = false;
    for (ActivityManager.RunningAppProcessInfo p : l) {
      if (p.uid != uid) continue;
      if (p.pid == me) self = true;
      if (player.equals(p.processName)) has = true;
    }
    return HealthProbePolicy.ownPlayerState(true, self, has);
  }

  /** External media sessions; needs notification-listener access, otherwise caller falls back to isMusicActive. */
  private static int sessions(Context c) {
    try {
      MediaSessionManager m = (MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE);
      if (m == null) return HealthProbePolicy.IDLE;
      List<MediaController> l = m.getActiveSessions(new ComponentName(c, RecoListener.class));
      if (l == null) return HealthProbePolicy.IDLE;
      for (MediaController mc : l) {
        PlaybackState s = mc.getPlaybackState();
        if (s != null && (s.getState() == PlaybackState.STATE_PLAYING || s.getState() == PlaybackState.STATE_BUFFERING
            || s.getState() == PlaybackState.STATE_CONNECTING)) return HealthProbePolicy.PLAYING;
      }
    } catch (SecurityException ignored) { } catch (RuntimeException ignored) { }
    return HealthProbePolicy.IDLE;
  }

  /**
   * Call from the :player process before it starts media. Cancels the pending and in-flight job
   * (JobScheduler is per-UID, so this reaches the main process). Main must call
   * ChannelHealthJob.schedule(Context) from onResume to bring it back. No exit-time call is needed.
   */
  static void playerStarting(Context c) {
    try { JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
      if (js != null) { js.cancel(HealthProbePolicy.JOB_ID); js.cancel(HealthProbePolicy.KICK_JOB_ID); } } catch (RuntimeException ignored) {}
  }
}
