package com.android.cts.kitsunebihome;

import java.lang.reflect.Field;
import org.videolan.libvlc.interfaces.IMedia;

/** Live format metadata helpers. Media caches its native track array forever after the first read, so it is dropped before each read. */
final class FormatMetadata {
  private FormatMetadata() {}

  /** Fresh native tracks. Media.getTrack/getTrackCount serve a snapshot cached forever after the first read (even empty), so call the bundled private nativeGetTracks directly. It does not touch that cache. Null means unavailable (treat as unknown). */
  static IMedia.Track[] freshTracks(IMedia media) {
    if (!(media instanceof org.videolan.libvlc.Media) || media.isReleased()) return null;
    try {
      java.lang.reflect.Method m = org.videolan.libvlc.Media.class.getDeclaredMethod("nativeGetTracks");
      m.setAccessible(true);
      synchronized (media) { return media.isReleased() ? null : (IMedia.Track[]) m.invoke(media); }
    } catch (Exception | LinkageError e) { return null; }
  }

  /** The audio track whose id equals the selected ES id, or null. Never guesses first or only track. */
  static IMedia.AudioTrack selectedAudio(IMedia.Track[] tracks, int selectedId) {
    if (tracks == null || selectedId < 0) return null;
    for (IMedia.Track t : tracks) if (t instanceof IMedia.AudioTrack && t.id == selectedId) return (IMedia.AudioTrack) t;
    return null;
  }

  /** Visible layout size from a layout callback, or 0 if invalid. */
  static int[] layoutSize(int width, int height, int visibleWidth, int visibleHeight) {
    if (width <= 0 || height <= 0) return new int[] {0, 0};
    return new int[] {visibleWidth > 0 ? visibleWidth : width, visibleHeight > 0 ? visibleHeight : height};
  }
}
