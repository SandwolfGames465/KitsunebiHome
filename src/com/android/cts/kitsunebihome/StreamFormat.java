package com.android.cts.kitsunebihome;

import java.util.Locale;

/** Source format metadata, not the audio output device's configuration. */
final class StreamFormat {
  int width, height, observedTrackWidth, observedTrackHeight;
  String audioLabel = "";
  // A layout callback is fresher than VLC's sometimes-cached HLS track metadata.
  // Only accept the track again once its own dimensions actually change.
  boolean observeTrack(int w, int h) {
    if (w <= 0 || h <= 0 || (w == observedTrackWidth && h == observedTrackHeight)) return false;
    observedTrackWidth = w; observedTrackHeight = h; return true;
  }
  void layoutTrackBaseline(int w, int h) {
    if (w > 0 && h > 0) { observedTrackWidth = w; observedTrackHeight = h; }
  }
  boolean audioChange(String label) {
    if (label == null || label.isEmpty()) {
      boolean had = !audioLabel.isEmpty();
      audioLabel = ""; return had; // Known to unknown is a transition; unknown never keeps a stale label.
    }
    boolean changed = !audioLabel.isEmpty() && !audioLabel.equals(label);
    audioLabel = label; return changed;
  }
  boolean resolution(int w, int h) {
    if (w <= 0 && h <= 0) { width = height = observedTrackWidth = observedTrackHeight = 0; return false; }
    if (w <= 0 || h <= 0) return false;
    boolean changed = height > 0 && tier(h) != tier(height);
    width = w; height = h;
    return changed;
  }
  static int tier(int height) { return height <= 0 ? 0 : height >= 800 ? 4 : height >= 600 ? 3 : height >= 420 ? 2 : 1; }
  String video() { return new String[] {"", "[LQ]", "[SD]", "[HQ]", "[HDTV]"}[tier(height)]; }
  /** Selected source codec, independent of decoded dimensions and presentation tier. */
  static String video(int fourcc, String codec, String originalCodec) {
    StringBuilder code = new StringBuilder(4);
    for (int i = 0; i < 4; i++) {
      char c = (char) ((fourcc >>> (i * 8)) & 255);
      if (c < 32 || c > 126) { code.setLength(0); break; }
      code.append(c);
    }
    String label = videoCodec(code.toString());
    if (label.isEmpty()) label = videoCodec(codec);
    return label.isEmpty() ? videoCodec(originalCodec) : label;
  }
  private static String videoCodec(String codec) {
    String c = codec == null ? "" : codec.trim().toLowerCase(Locale.ROOT);
    switch (c) {
      case "h264": case "avc1": case "avc3": case "avc": case "h.264": return "H.264 / AVC";
      case "hevc": case "h265": case "hvc1": case "hev1": case "h.265": return "H.265 / HEVC";
      case "mpgv": case "mp2v": case "mpeg2": case "mpeg-2": return "MPEG-2 Video";
      case "mp1v": case "mpeg1": case "mpeg-1": return "MPEG-1 Video";
      case "mp4v": case "mpeg4": case "xvid": case "divx": case "dx50": return "MPEG-4 Video";
      case "vp80": case "vp8": return "VP8";
      case "vp90": case "vp09": case "vp9": return "VP9";
      case "av01": case "av1": return "AV1";
      case "theo": case "theora": return "Theora";
      case "wvc1": case "vc-1": case "vc1": return "VC-1";
      case "wmv3": return "WMV3";
      case "mjpg": case "mjpeg": return "MJPEG";
      case "apch": case "apcn": case "apcs": case "apco": case "ap4h": case "ap4x": case "prores": return "ProRes";
      default: return "";
    }
  }
  static String audio(int fourcc, String fallback, int channels) {
    // VLC FourCC packs its first ASCII character in the low byte.
    StringBuilder code = new StringBuilder(4);
    for (int i = 0; i < 4; i++) {
      char c = (char) ((fourcc >>> (i * 8)) & 255);
      if (c < 32 || c > 126) return audio(fallback, channels);
      code.append(c);
    }
    String label = audio(code.toString(), channels);
    return label.isEmpty() ? audio(fallback, channels) : label;
  }
  static String audio(String codec, int channels) {
    String c = codec == null ? "" : codec.trim().toLowerCase(Locale.ROOT);
    if (c.equals("mp4a") || c.equals("aac") || c.equals("adts")) c = "AAC";
    else if (c.equals("a52") || c.equals("ac-3") || c.equals("ac3")) c = "AC3";
    else if (c.equals("eac3") || c.equals("ec-3") || c.equals("e-ac-3")) c = "DD+";
    else if (c.equals("mpga") || c.equals("mp2")) c = "MP2";
    else if (c.equals("mp3")) c = "MP3";
    else if (c.equals("dts") || c.equals("dca")) c = "DTS";
    else if (c.equals("opus")) c = "Opus";
    else if (c.equals("flac")) c = "FLAC";
    else if (c.equals("pcm") || c.matches("[su](8|16[lb]|24[lb]|32[lb])") || c.equals("f32l") || c.equals("f64l")) c = "PCM";
    else if (c.equals("vorb") || c.equals("vorbis")) c = "Vorbis";
    else return "";
    String layout;
    switch (channels) {
      case 1: layout = "Mono"; break;
      case 2: layout = "Stereo"; break;
      case 3: layout = "3.0"; break;
      case 4: layout = "4.0"; break;
      case 5: layout = "5.0"; break;
      case 6: layout = "5.1"; break;
      case 7: layout = "6.1"; break;
      case 8: layout = "7.1"; break;
      default: layout = channels > 0 ? channels + " ch" : ""; break;
    }
    return layout.isEmpty() ? c : c + " " + layout;
  }
}
