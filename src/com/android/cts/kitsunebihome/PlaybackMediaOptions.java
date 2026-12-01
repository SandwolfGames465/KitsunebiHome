package com.android.cts.kitsunebihome;

import java.util.Map;
import org.videolan.libvlc.Media;

/** Per-media only. Never change shared LibVLC state or forward raw playlist options. */
final class PlaybackMediaOptions {
  static void apply(Media media, PlaybackRequest request, boolean live) {
    for (Map.Entry<String, String> option : request.options.entrySet())
      if (!live || !option.getKey().equals("network-caching"))
        media.addOption(":" + option.getKey() + (option.getValue().isEmpty() ? "" : "=" + option.getValue()));
  }
}
