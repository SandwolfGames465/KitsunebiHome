package com.android.cts.kitsunebihome;

import android.content.Context;
import android.view.InputDevice;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/** Bundled remote artwork only. Never modifies learned mappings or enables keys. */
public final class RemoteProfiles {
  private RemoteProfiles() {}
  private static JSONObject bundled;

  private static synchronized JSONObject root(Context c) {
    if (bundled != null) return bundled;
    try (InputStream in = c.getAssets().open("remote_profiles.json")) {
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      byte[] buf = new byte[4096]; int n;
      while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
      bundled = new JSONObject(out.toString("UTF-8"));
    } catch (Exception e) { return new JSONObject(); }
    return bundled;
  }
  public static String[] ids() { return new String[]{"auto", "googletv", "onn_old", "firetv", "firetv_apps"}; }
  public static String[] labels() {
    return new String[]{"Automatic", "Onn Google TV (newer, input)",
      "Onn Google TV (older, star / blue Free TV)", "Fire TV gen 1 (no volume)", "Fire TV (app shortcut buttons)"};
  }
  private static boolean valid(String id) {
    for (String candidate : ids()) if (candidate.equals(id)) return true;
    return false;
  }
  /** Persist artwork preference in k/remoteProfile, independent of RemoteMap's file. */
  public static void select(Context c, String id) {
    c.getSharedPreferences("k", 0).edit().putString("remoteProfile", valid(id) ? id : "auto").apply();
  }
  private static JSONObject profile(Context c, String id) {
    JSONArray a = root(c).optJSONArray("profiles");
    if (a != null) for (int i = 0; i < a.length(); i++) {
      JSONObject p = a.optJSONObject(i);
      if (p != null && id.equals(p.optString("id"))) return p;
    }
    return new JSONObject();
  }
  /** Effective artwork ID, or auto when no physical remote is recognized. */
  public static String selected(Context c) {
    String choice = c.getSharedPreferences("k", 0).getString("remoteProfile", "auto");
    if (valid(choice) && !"auto".equals(choice)) return choice;
    String last = LastInput.kind(c);
    return "firetv".equals(last) || "googletv".equals(last) || "onn_old".equals(last) ? last : "auto";
  }
  /** Match only the device that sent this event. Never scan connected hardware. */
  static String matchDevice(Context c, InputDevice d) {
    if (d == null) return "auto";
    JSONArray profiles = root(c).optJSONArray("profiles");
    if (profiles == null) return "auto";
    String name = d.getName() == null ? "" : d.getName().toLowerCase(Locale.ROOT);
    for (int pass = 0; pass < 2; pass++) {
      for (int i = 0; i < profiles.length(); i++) {
        JSONObject p = profiles.optJSONObject(i); if (p == null) continue;
        JSONArray matches = p.optJSONArray(pass == 0 ? "vendorIds" : "btNameContains");
        if (matches == null) continue;
        for (int j = 0; j < matches.length(); j++) {
          String token = matches.optString(j).toLowerCase(Locale.ROOT);
          if (pass == 0 && matches.optInt(j, -1) == d.getVendorId()) return p.optString("id");
          if (pass == 1 && !token.isEmpty() && name.contains(token)) return p.optString("id");
        }
      }
    }
    JSONArray generic = root(c).optJSONArray("genericRemoteNameContains");
    if (generic != null) for (int i = 0; i < generic.length(); i++) {
      String token = generic.optString(i).toLowerCase(Locale.ROOT);
      if (!token.isEmpty() && name.contains(token)) return "generic";
    }
    return "auto";
  }
  public static String label(Context c) {
    return profile(c, selected(c)).optString("label", "Automatic (no remote detected)");
  }
  private static JSONObject set(Context c) {
    JSONObject sets = root(c).optJSONObject("iconSets");
    JSONObject p = profile(c, selected(c));
    JSONObject s = sets == null ? null : sets.optJSONObject(p.optString("iconSet"));
    return s == null ? new JSONObject() : s;
  }
  /** Empty means this artwork has no such button. Not a key-support check. */
  public static String glyph(Context c, String buttonId) {
    JSONObject g = set(c).optJSONObject("glyphs");
    return g == null ? "" : g.optString(buttonId, "");
  }
  /** Use as contentDescription for icon-only controls. */
  public static String buttonLabel(Context c, String buttonId) {
    JSONObject labels = set(c).optJSONObject("labels");
    return labels == null ? buttonId.replace('_', ' ') : labels.optString(buttonId, buttonId.replace('_', ' '));
  }
  public static String hints(Context c) {
    return hints(c, selected(c));
  }
  static String hints(Context c, String id) {
    return profile(c, id).optString("hints", "");
  }
  /** Shared owned vector geometry, including generic remote fallback. No font glyph fallback. */
  static Drawable vector(Context c, String buttonId, int color, int size) {
    int rid;
    switch (buttonId) {
      case "select": rid = R.drawable.ri_select; break;
      case "back": rid = R.drawable.ri_back; break;
      case "home": rid = R.drawable.ri_home; break;
      case "menu": rid = R.drawable.ri_menu; break;
      case "settings": rid = R.drawable.ri_settings; break;
      case "guide": rid = R.drawable.ri_guide; break;
      default: return null;
    }
    Drawable v = c.getDrawable(rid);
    if (v == null) return null;
    v = v.mutate(); v.setTint(color); v.setBounds(0, 0, size, size);
    return v;
  }
  /** Density-sized glyph badge, suitable for compound drawables. Set its contentDescription separately. */
  public static Drawable drawable(Context c, String buttonId, int color) {
    final String text = glyph(c, buttonId);
    int rid = text.isEmpty() ? 0 : c.getResources().getIdentifier("ri_" + buttonId, "drawable", c.getPackageName());
    if (rid != 0) {
      Drawable v = c.getDrawable(rid);
      if (v != null) {
        v = v.mutate(); v.setTint(color);
        final int vs = Math.round(48 * c.getResources().getDisplayMetrics().density);
        v.setBounds(0, 0, vs, vs); return v;
      }
    }
    final int size = Math.round(48 * c.getResources().getDisplayMetrics().density);
    Drawable icon = new Drawable() {
      final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
      { paint.setColor(color); paint.setTextAlign(Paint.Align.CENTER); }
      @Override public void draw(Canvas canvas) {
        Rect b = getBounds(); if (text.isEmpty() || b.isEmpty()) return;
        paint.setTextSize(b.height() * .55f);
        float width = paint.measureText(text);
        if (width > b.width() * .9f) paint.setTextSize(paint.getTextSize() * b.width() * .9f / width);
        Paint.FontMetrics fm = paint.getFontMetrics();
        canvas.drawText(text, b.exactCenterX(), b.exactCenterY() - (fm.ascent + fm.descent) / 2, paint);
      }
      @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
      @Override public void setColorFilter(ColorFilter f) { paint.setColorFilter(f); invalidateSelf(); }
      @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
      @Override public int getIntrinsicWidth() { return size; }
      @Override public int getIntrinsicHeight() { return size; }
    };
    icon.setBounds(0, 0, size, size); return icon;
  }
}
