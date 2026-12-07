package com.android.cts.kitsunebihome;

import org.videolan.libvlc.interfaces.IMedia;

/** Live format metadata helpers. Media.getTrack/getTrackCount serve a snapshot cached after the first read, so fresh tracks come from the bundled library's own private native method (no hidden platform API). */
final class FormatMetadata {
  private FormatMetadata() {}
  private static final java.lang.reflect.Method NATIVE_TRACKS = lookup();
  private static java.lang.reflect.Method lookup() {
    try {
      java.lang.reflect.Method m = org.videolan.libvlc.Media.class.getDeclaredMethod("nativeGetTracks");
      m.setAccessible(true);
      return m.getReturnType() == IMedia.Track[].class ? m : null;
    } catch (Exception | LinkageError e) { return null; }
  }

  /** Fresh native tracks. Media.getTrack/getTrackCount serve a snapshot cached forever after the first read (even empty), so call the bundled private nativeGetTracks directly. It does not touch that cache. Null means unavailable (treat as unknown). */
  static IMedia.Track[] freshTracks(IMedia media) {
    if (NATIVE_TRACKS == null || !(media instanceof org.videolan.libvlc.Media) || media.isReleased()) return null;
    try {
      synchronized (media) { return media.isReleased() ? null : (IMedia.Track[]) NATIVE_TRACKS.invoke(media); }
    } catch (Exception | LinkageError e) { return null; }
  }

  /** The audio track whose id equals the selected ES id, or null. Never guesses first or only track. */
  static IMedia.AudioTrack selectedAudio(IMedia.Track[] tracks, int selectedId) {
    if (tracks == null || selectedId < 0) return null;
    for (IMedia.Track t : tracks) if (t instanceof IMedia.AudioTrack && t.id == selectedId) return (IMedia.AudioTrack) t;
    return null;
  }

  /** Exactly one selected video ES in the fresh snapshot. Missing or ambiguous is unknown. */
  static IMedia.VideoTrack selectedVideo(IMedia.Track[] tracks, int selectedId) {
    if (tracks == null || selectedId < 0) return null;
    IMedia.VideoTrack selected = null;
    for (IMedia.Track track : tracks) if (track != null && track.id == selectedId) {
      // Duplicate ids, including a different track type, cannot establish selection.
      if (!(track instanceof IMedia.VideoTrack) || selected != null) return null;
      selected = (IMedia.VideoTrack) track;
    }
    return selected;
  }

  static String videoLabel(IMedia.VideoTrack video) {
    return video == null ? "" : StreamFormat.video(video.fourcc, video.codec, video.originalCodec);
  }

  /** Visible layout size from a layout callback, or 0 if invalid. */
  static int[] layoutSize(int width, int height, int visibleWidth, int visibleHeight) {
    if (width <= 0 || height <= 0) return new int[] {0, 0};
    return new int[] {visibleWidth > 0 ? visibleWidth : width, visibleHeight > 0 ? visibleHeight : height};
  }

  static String audioLabel(IMedia.AudioTrack a) {
    String label = StreamFormat.audio(a.fourcc, a.codec, a.channels);
    return label.isEmpty() ? StreamFormat.audio(a.originalCodec, a.channels) : label;
  }

  /** Applies a layout callback. Zero or negative dimensions mean the video is gone and clear it. Returns true on an LQ/SD/HQ/HDTV tier change. */
  static boolean applyLayout(StreamFormat f, int width, int height, int visibleWidth, int visibleHeight) {
    int[] size = layoutSize(width, height, visibleWidth, visibleHeight);
    if (size[0] <= 0 || size[1] <= 0) { f.resolution(0, 0); return false; }
    return f.resolution(size[0], size[1]);
  }

  /** Applies the selected audio track from fresh tracks. Unknown or unmatched clears the label. Returns true on a known label change. */
  static boolean applyAudio(StreamFormat f, IMedia.Track[] tracks, int selectedId) {
    IMedia.AudioTrack t = selectedAudio(tracks, selectedId);
    return f.audioChange(t == null ? "" : audioLabel(t));
  }
}
