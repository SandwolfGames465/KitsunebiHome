package com.android.cts.kitsunebihome;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ImageSpan;

/** Preserve profile labels and bindings, replacing only their legacy remote artwork tokens.
 * Controller families retain their existing original geometry and terminology. */
final class HintGlyphs {
  private HintGlyphs() {}
  static CharSequence decorate(Context c, String text, int color, float textSize) {
    CharSequence controller = ControllerGlyphs.decorate(text);
    SpannableString out = new SpannableString(controller);
    String[] tokens = {"●", "↶", "⌂", "☰", "⚙", "TV"};
    String[] buttons = {"select", "back", "home", "menu", "settings", "guide"};
    int size = Math.max(1, Math.round(textSize * 1.25f));
    for (int i = 0; i < tokens.length; i++) {
      String token = tokens[i];
      for (int at = text.indexOf(token); at >= 0; at = text.indexOf(token, at + token.length())) {
        // Tokens stand alone. Never replace letters inside an action or product name.
        int end = at + token.length();
        if ((at > 0 && !Character.isWhitespace(text.charAt(at - 1)))
            || (end < text.length() && !Character.isWhitespace(text.charAt(end)))) continue;
        Drawable icon = RemoteProfiles.vector(c, buttons[i], color, size);
        if (icon != null) out.setSpan(new ImageSpan(icon, ImageSpan.ALIGN_BASELINE),
            at, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
      }
    }
    return out;
  }
}
