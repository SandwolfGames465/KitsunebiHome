package com.android.cts.kitsunebihome;

import android.content.Context;
import android.media.AudioManager;
import android.os.Build;

/** Optional session-scoped platform effect. API 28 classes stay in Api28. */
final class AudioLimiter {
  interface Handle {}
  final int sessionId;
  private final Handle effect; // Retain until the isolated player process dies.

  private AudioLimiter(int id, Handle handle) { sessionId = id; effect = handle; }

  static AudioLimiter create(Context context) {
    if (Build.VERSION.SDK_INT < 28) return null;
    try {
      AudioManager manager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
      if (manager == null) return null;
      int id = manager.generateAudioSessionId();
      if (id <= 0) return null; // Never attach an effect to global session zero.
      return new AudioLimiter(id, Api28.attach(id));
    } catch (RuntimeException | LinkageError unavailable) {
      return null;
    }
  }

  private static final class Api28 {
    private static final class Effect implements Handle {
      final android.media.audiofx.DynamicsProcessing value;
      Effect(android.media.audiofx.DynamicsProcessing value) { this.value = value; }
    }
    static Handle attach(int id) {
      android.media.audiofx.DynamicsProcessing effect = null;
      try {
        android.media.audiofx.DynamicsProcessing.Config.Builder builder =
            new android.media.audiofx.DynamicsProcessing.Config.Builder(
                android.media.audiofx.DynamicsProcessing.VARIANT_FAVOR_TIME_RESOLUTION,
                2, false, 0, false, 0, false, 0, true);
        builder.setInputGainAllChannelsTo(0f);
        builder.setLimiterAllChannelsTo(new android.media.audiofx.DynamicsProcessing.Limiter(
            true, true, 0, 0.1f, 60f, 1000f, -1f, 0f));
        // The framework adapts the supplied channels to the engine's actual count.
        effect = new android.media.audiofx.DynamicsProcessing(0, id, builder.build());
        if (!effect.hasControl() || effect.setEnabled(true) != 0 || !effect.getEnabled())
          throw new IllegalStateException("Limiter could not be enabled");
        int channels = effect.getChannelCount();
        if (channels <= 0 || !effect.getConfig().isLimiterInUse())
          throw new IllegalStateException("Limiter stage unavailable");
        for (int channel = 0; channel < channels; channel++) {
          android.media.audiofx.DynamicsProcessing.Limiter stage =
              effect.getLimiterByChannelIndex(channel);
          if (!stage.isInUse() || !stage.isEnabled() || stage.getThreshold() > -0.9f
              || stage.getRatio() < 100f || stage.getPostGain() > 0f)
            throw new IllegalStateException("Limiter settings rejected");
        }
        return new Effect(effect);
      } catch (RuntimeException | LinkageError unavailable) {
        if (effect != null) {
          try { effect.release(); } catch (RuntimeException | LinkageError ignored) {}
        }
        throw unavailable;
      }
    }
  }
}
