package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Top-mounted cable-box OSD, deliberately independent of the video surface. */
class PlayerBanner {
  final LinearLayout view;
  final TextView number, name, programme, range, next, clock, status, details;
  final LinearLayout format, floatingFormat;
  final FrameLayout formatSlot;
  Boolean lastRenderedLive; String renderedVideo, renderedAudio;
  final ImageView logo;
  final TextView backBtn, infoBtn; final LinearLayout stationBox; boolean touchButtons;
  final ProgressBar progress;
  final Activity activity;
  final boolean wide, narrowPortrait; final float scale;
  String logoUrl = "", lastVideo = "", lastAudio = "";
  boolean live;
  static final String SAT_LABEL = "SAT over IP";
  /** Pure policy: the SAT over IP mark shows on Live TV only. */
  static boolean showSat(boolean live) { return live; }
  void setLive(boolean value) { if (live != value) { live = value; setFormat(lastVideo, lastAudio); } }
  PlayerBanner(Activity a, FrameLayout root) {
    activity = a; android.content.res.Configuration cfg = a.getResources().getConfiguration();
    scale = BannerScale.factor(cfg.screenWidthDp, cfg.screenHeightDp);
    wide = cfg.screenWidthDp >= 600 || BannerScale.landscape(cfg.screenWidthDp, cfg.screenHeightDp);
    narrowPortrait = !wide;
    view = new LinearLayout(a); view.setOrientation(LinearLayout.VERTICAL);
    view.setBackgroundColor(0xe6101c2b);
    View accent = new View(a); accent.setBackgroundColor(Accent.get());
    view.addView(accent, new LinearLayout.LayoutParams(-1, dp(3)));
    LinearLayout row = new LinearLayout(a); row.setGravity(Gravity.TOP);
    row.setPadding(dp(wide ? 22 : 10), dp(12), dp(wide ? 22 : 10), dp(12));
    view.addView(row, new LinearLayout.LayoutParams(-1, -2));
    LinearLayout station = new LinearLayout(a); station.setOrientation(LinearLayout.VERTICAL);
    LinearLayout top = new LinearLayout(a); top.setGravity(Gravity.CENTER_VERTICAL);
    backBtn = touchButton("\u2190", "Back"); backBtn.setVisibility(View.GONE);
    LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(44), dp(44)); blp.rightMargin = dp(6);
    top.addView(backBtn, blp);
    number = text(wide ? 36 : 26, true); number.setTextColor(0xffffb54a); number.setMaxLines(1);
    top.addView(number, new LinearLayout.LayoutParams(-2, -2));
    logo = new ImageView(a); logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
    LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(wide ? 44 : 28), dp(wide ? 40 : 28)); ilp.leftMargin = dp(8);
    top.addView(logo, ilp); station.addView(top);
    name = text(wide ? 17 : 13, true); name.setMaxLines(2); station.addView(name);
    clock = text(wide ? 14 : 12, false); clock.setTextColor(0xffc4c4c4); clock.setSingleLine();
    station.addView(clock);
    stationBox = station;
    row.addView(station, narrowPortrait ? new LinearLayout.LayoutParams(0, -2, 1)
        : new LinearLayout.LayoutParams(dp(wide ? 205 : 112), -2));
    infoBtn = touchButton("i", "Program info"); infoBtn.setVisibility(View.GONE);
    LinearLayout.LayoutParams ilp2 = new LinearLayout.LayoutParams(dp(44), dp(44)); ilp2.leftMargin = dp(4);
    row.addView(infoBtn, ilp2);
    LinearLayout middle = new LinearLayout(a); middle.setOrientation(LinearLayout.VERTICAL);
    middle.setPadding(dp(12), 0, dp(8), 0);
    programme = text(wide ? 22 : 16, true); programme.setMaxLines(2); middle.addView(programme);
    range = text(wide ? 14 : 12, false); range.setTextColor(0xffc4d0dd); middle.addView(range);
    progress = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
    progress.setMax(1000); progress.setProgressTintList(ColorStateList.valueOf(0xffffa329));
    LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, dp(4)); plp.topMargin = dp(7); plp.bottomMargin = dp(7);
    middle.addView(progress, plp);
    next = text(wide ? 15 : 12, false); next.setMaxLines(2); middle.addView(next);
    status = text(wide ? 14 : 12, false); status.setTextColor(0xffffc56e); status.setMaxLines(3);
    LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2); slp.topMargin = dp(6); middle.addView(status, slp);
    if (narrowPortrait) {
      // Programme text must not compete with fixed station, touch controls and badges.
      middle.setPadding(dp(10), 0, dp(10), dp(12));
      view.addView(middle, new LinearLayout.LayoutParams(-1, -2));
    } else row.addView(middle, new LinearLayout.LayoutParams(0, -2, 1));
    format = formatText();
    formatSlot = new FrameLayout(a);
    formatSlot.addView(format, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.RIGHT));
    row.addView(formatSlot, new LinearLayout.LayoutParams(dp(wide ? 118 : 108), -2));
    details = text(wide ? 13 : 11, false); details.setMaxLines(8); details.setTextColor(0xffd5e1ef);
    details.setPadding(dp(12), 0, dp(12), dp(8)); details.setVisibility(View.GONE);
    view.addView(details, new LinearLayout.LayoutParams(-1, -2));
    root.addView(view, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
    floatingFormat = formatText();
    FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.RIGHT);
    fp.topMargin = dp(15); fp.rightMargin = dp(wide ? 22 : 10);
    floatingFormat.setVisibility(View.GONE); root.addView(floatingFormat, fp);
    setFormat("", "");
  }
  TextView touchButton(String label, String description) {
    TextView t = new TextView(activity); t.setText(label); t.setTextColor(Color.WHITE); t.setGravity(Gravity.CENTER);
    t.setTextSize(sp(22)); t.setTypeface(Typeface.DEFAULT_BOLD);
    GradientDrawable bg = new GradientDrawable(); bg.setColor(0x66ffffff); bg.setCornerRadius(dp(22)); bg.setStroke(Math.max(1, dp(1)), 0xaaffffff);
    t.setBackground(bg); t.setContentDescription(description); t.setClickable(true); t.setFocusable(false);
    return t;
  }
  /** Touch mode on Live TV only: Back and program info appear and the station block shifts right. Otherwise GONE, no reserved space. */
  void setTouchButtons(boolean on) {
    if (touchButtons == on) return;
    touchButtons = on;
    int v = on ? View.VISIBLE : View.GONE;
    backBtn.setVisibility(v); infoBtn.setVisibility(v);
    ViewGroup.LayoutParams lp = stationBox.getLayoutParams();
    if (!narrowPortrait) lp.width = dp(wide ? 205 : 112) + (on ? dp(50) : 0);
    stationBox.setLayoutParams(lp);
  }
  static final int BADGE_DP = 20;
  /** Vertical right-aligned chip: SAT over IP, audio flag, video tier last, each BADGE_DP tall. */
  LinearLayout formatText() {
    LinearLayout c = new LinearLayout(activity); c.setOrientation(LinearLayout.VERTICAL);
    c.setGravity(Gravity.RIGHT); c.setFocusable(false); c.setClickable(false);
    GradientDrawable chip = new GradientDrawable(); chip.setColor(0xb5000000); chip.setCornerRadius(dp(3));
    c.setBackground(chip); c.setPadding(dp(5), dp(3), dp(5), dp(3));
    return c;
  }
  /** Pure policy: ordered visible badge kinds. Unknown values are omitted entirely. */
  static String[] badgeKinds(boolean sat, int videoRes, int audioRes) {
    ArrayList<String> k = new ArrayList<>();
    if (sat) k.add("sat"); if (audioRes != 0) k.add("audio"); if (videoRes != 0) k.add("video");
    return k.toArray(new String[0]);
  }
  static int videoResource(String video) {
    switch (video == null ? "" : video) {
      case "[LQ]": return R.drawable.video_flag_lq;
      case "[SD]": return R.drawable.video_flag_sd;
      case "[HQ]": return R.drawable.video_flag_hq;
      case "[HDTV]": return R.drawable.video_flag_hdtv;
      default: return 0;
    }
  }
  static int audioResource(String audio) {
    String a = audio == null ? "" : audio; int sp = a.indexOf(' ');
    switch (sp < 0 ? a : a.substring(0, sp)) {
      case "AC3": return R.drawable.audio_flag_ac3;
      case "EAC3":
      case "DD+": return R.drawable.audio_flag_eac3;
      case "DTS": return R.drawable.audio_flag_dts;
      case "AAC": return R.drawable.audio_flag_aac;
      case "MP2": return R.drawable.audio_flag_mp2;
      case "MP3": return R.drawable.audio_flag_mp3;
      case "OPUS":
      case "Opus": return R.drawable.audio_flag_opus;
      case "PCM": return R.drawable.audio_flag_pcm;
      case "FLAC": return R.drawable.audio_flag_flac;
      case "Vorbis": return R.drawable.audio_flag_vorbis;
      default: return 0;
    }
  }
  void setFormat(String video, String audio) {
    String v = video == null ? "" : video, au = audio == null ? "" : audio;
    lastVideo = v; lastAudio = au;
    if (lastRenderedLive != null && lastRenderedLive == live && v.equals(renderedVideo) && au.equals(renderedAudio)) return;
    lastRenderedLive = live; renderedVideo = v; renderedAudio = au;
    setFormat(format, v, au);
    setFormat(floatingFormat, v, au);
    format.setVisibility(format.getChildCount() == 0 ? View.GONE : View.VISIBLE);
    formatSlot.setVisibility(format.getChildCount() == 0 ? View.GONE : View.VISIBLE);
    // The floating popup's visibility belongs to PlayerActivity; only force it away when empty.
    if (floatingFormat.getChildCount() == 0) floatingFormat.setVisibility(View.GONE);
  }
  void setFormat(LinearLayout chip, String video, String audio) {
    boolean sat = showSat(live);
    int vr = videoResource(video), ar = audioResource(audio);
    chip.removeAllViews();
    StringBuilder desc = new StringBuilder();
    if (sat) {
      TextView t = new TextView(activity); t.setText(SAT_LABEL); t.setTextColor(Color.WHITE);
      t.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
      t.setSingleLine(); t.setIncludeFontPadding(false); t.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
      t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, satTextPx(dp(wide ? 118 : 108) - dp(10)));
      chip.addView(t, row(-2)); desc.append(SAT_LABEL);
    }
    if (ar != 0 && addFlag(chip, ar, !sat)) desc.append(desc.length() > 0 ? ", " : "").append(audio);
    if (vr != 0 && addFlag(chip, vr, chip.getChildCount() == 0)) desc.append(desc.length() > 0 ? ", " : "").append(video);
    chip.setContentDescription(desc.toString());
  }
  /** Largest size up to 20dp (glyphs ~14dp, comparable to flags) that fits the reserved slot width. */
  float satTextPx(int maxWidthPx) {
    android.graphics.Paint p = new android.graphics.Paint(); p.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
    float size = dp(BADGE_DP); p.setTextSize(size);
    float w = p.measureText(SAT_LABEL);
    if (w > maxWidthPx) size = Math.max(dp(12), size * maxWidthPx / w);
    return size;
  }
  LinearLayout.LayoutParams row(int w) {
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, dp(BADGE_DP)); lp.gravity = Gravity.RIGHT; return lp;
  }
  android.graphics.drawable.Drawable loadFlag(int resource) { return activity.getDrawable(resource); }
  boolean addFlag(LinearLayout chip, int resource, boolean first) {
    android.graphics.drawable.Drawable d = loadFlag(resource);
    if (d == null || d.getIntrinsicHeight() <= 0 || d.getIntrinsicWidth() <= 0) return false;
    d = d.mutate(); d.setTint(Color.WHITE);
    ImageView v = new ImageView(activity); v.setImageDrawable(d); v.setAdjustViewBounds(true);
    v.setScaleType(ImageView.ScaleType.FIT_END);
    int w = Math.round((float) dp(BADGE_DP) * d.getIntrinsicWidth() / d.getIntrinsicHeight());
    LinearLayout.LayoutParams lp = row(w); if (chip.getChildCount() > 0) lp.topMargin = dp(2);
    chip.addView(v, lp); return true;
  }
  void removeFrom(FrameLayout root) {
    root.removeView(view); root.removeView(floatingFormat);
  }
  TextView text(float size, boolean bold) {
    TextView t = new TextView(activity); t.setTextColor(Color.WHITE); t.setTextSize(sp(size));
    t.setEllipsize(TextUtils.TruncateAt.END);
    if (bold) t.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
    return t;
  }
  int dp(int v) { return Math.round(v * scale * activity.getResources().getDisplayMetrics().density); }
  float sp(float v) { return BannerScale.size(v, scale); }
  void update(LiveData.Channel ch, String channelNumber, String title, String fallback, boolean live) {
    setLive(live);
    number.setText(live ? channelNumber : "");
    name.setText(live ? title : "KitsunebiHome");
    long now = System.currentTimeMillis(); SimpleDateFormat fmt = ClockFormat.timeFormatter(activity);
    clock.setText(fmt.format(new Date(now)));
    String url = ch == null ? "" : ch.logo;
    if (!url.equals(logoUrl)) { logoUrl = url; LiveGuide.loadLogo(activity, url, logo); }
    logo.setVisibility(url.length() == 0 ? View.GONE : View.VISIBLE);
    LiveData.Prog[] nn = ch == null ? new LiveData.Prog[]{null, null} : LiveData.nowNext(ch.id, now);
    programme.setText(live ? (nn[0] == null ? "No programme information" : nn[0].title) : title);
    range.setText(nn[0] == null ? (live ? "Live TV" : "") : fmt.format(new Date(nn[0].start)) + " to " + fmt.format(new Date(nn[0].stop)));
    if (nn[0] != null) progress.setProgress((int) Math.max(0, Math.min(1000, (now - nn[0].start) * 1000 / Math.max(1, nn[0].stop - nn[0].start))));
    else progress.setProgress(0);
    progress.setVisibility(live && nn[0] != null ? View.VISIBLE : View.GONE);
    next.setText(nn[1] == null ? (live ? "Next: no programme information" : (fallback == null ? "" : fallback))
        : "Next: " + nn[1].title + "  " + fmt.format(new Date(nn[1].start)));
  }
}
