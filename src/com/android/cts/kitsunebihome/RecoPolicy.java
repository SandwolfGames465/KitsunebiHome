package com.android.cts.kitsunebihome;
import java.util.*;
/** Pure policy for the Recommendations page. */
final class RecoPolicy {
  private RecoPolicy() {}
  static int columns(boolean landscape) { return landscape ? 2 : 1; }
  static boolean allowedArtUri(String u) {
    if (u == null) return false; String s = u.trim().toLowerCase(Locale.US);
    return s.startsWith("http://") || s.startsWith("https://") || s.startsWith("content://") || s.startsWith("android.resource://");
  }
  /** Ordered, de-duplicated, allowed art candidates; nulls and unsupported schemes dropped. */
  static List<String> candidates(String... uris) {
    LinkedHashSet<String> out = new LinkedHashSet<String>();
    if (uris != null) for (String u : uris) if (allowedArtUri(u)) out.add(u.trim());
    return new ArrayList<String>(out);
  }
  static int rows(int items, int cols) { return cols <= 0 ? 0 : (items + cols - 1) / cols; }
  /** Second card line: channel name if known, else app label, then the legacy description if any. Null-safe, empty when nothing is known. */
  static String secondary(String channel, String appLabel, String description) {
    StringBuilder sb = new StringBuilder();
    String first = channel != null && channel.trim().length() > 0 ? channel.trim() : appLabel != null && appLabel.trim().length() > 0 ? appLabel.trim() : null;
    if (first != null) sb.append(first);
    if (description != null && description.trim().length() > 0 && !description.trim().equals(first)) { if (sb.length() > 0) sb.append(" \u00b7 "); sb.append(description.trim()); }
    return sb.toString();
  }
}
