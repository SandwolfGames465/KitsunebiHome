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
final class PlayerBanner {
  final LinearLayout view;
  final TextView number, name, programme, range, next, clock, status, details, format, floatingFormat;
  final ImageView logo;
  final ProgressBar progress;
  final Activity activity;
  final boolean wide;
  String logoUrl = "", lastVideo = "[...]", lastAudio = "";
  boolean live;
  static final String SAT_LABEL = "SAT over IP";
  /** Pure policy: the SAT over IP mark shows on Live TV only. */
  static boolean showSat(boolean live) { return live; }
  void setLive(boolean value) { if (live != value) { live = value; setFormat(lastVideo, lastAudio); } }
  PlayerBanner(Activity a, FrameLayout root) {
    activity = a; wide = a.getResources().getConfiguration().screenWidthDp >= 600;
    view = new LinearLayout(a); view.setOrientation(LinearLayout.VERTICAL);
    view.setBackgroundColor(0xe6101c2b);
    View accent = new View(a); accent.setBackgroundColor(0xffff9900);
    view.addView(accent, new LinearLayout.LayoutParams(-1, dp(3)));
    LinearLayout row = new LinearLayout(a); row.setGravity(Gravity.TOP);
    row.setPadding(dp(wide ? 22 : 10), dp(12), dp(wide ? 22 : 10), dp(12));
    view.addView(row, new LinearLayout.LayoutParams(-1, -2));
    LinearLayout station = new LinearLayout(a); station.setOrientation(LinearLayout.VERTICAL);
    LinearLayout top = new LinearLayout(a); top.setGravity(Gravity.CENTER_VERTICAL);
    number = text(wide ? 36 : 26, true); number.setTextColor(0xffffb54a); number.setMaxLines(1);
    top.addView(number, new LinearLayout.LayoutParams(-2, -2));
    logo = new ImageView(a); logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
    LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(wide ? 44 : 28), dp(wide ? 40 : 28)); ilp.leftMargin = dp(8);
    top.addView(logo, ilp); station.addView(top);
    name = text(wide ? 17 : 13, true); name.setMaxLines(2); station.addView(name);
    clock = text(wide ? 14 : 12, false); clock.setTextColor(0xffc4c4c4); clock.setSingleLine();
    station.addView(clock);
    row.addView(station, new LinearLayout.LayoutParams(dp(wide ? 205 : 112), -2));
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
    row.addView(middle, new LinearLayout.LayoutParams(0, -2, 1));
    format = formatText();
    FrameLayout formatSlot = new FrameLayout(a);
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
    setFormat("[...]", "");
  }
  TextView formatText() {
    TextView t = text(wide ? 14 : 12, true); t.setGravity(Gravity.RIGHT);
    t.setMaxLines(2); t.setFocusable(false); t.setClickable(false);
    GradientDrawable chip = new GradientDrawable(); chip.setColor(0xb5000000); chip.setCornerRadius(dp(3));
    t.setBackground(chip); t.setPadding(dp(5), dp(2), dp(5), dp(2));
    return t;
  }
  void setFormat(String video, String audio) {
    lastVideo = video; lastAudio = audio;
    setFormat(format, video, audio);
    setFormat(floatingFormat, video, audio);
  }
  void setFormat(TextView chip, String video, String audio) {
    String formats = audio.isEmpty() ? video : video + "\n" + audio;
    boolean sat = showSat(live);
    String prefix = "";
    int base = 0;
    String plain = formats;
    String satText = sat ? SAT_LABEL + "  " : "";
    plain = satText + formats;
    base = satText.length();
    int space = audio.indexOf(' ');
    String codec = space < 0 ? audio : audio.substring(0, space);
    int resource;
    switch (codec) {
      case "AC3": resource = R.drawable.audio_flag_ac3; break;
      case "DD+": resource = R.drawable.audio_flag_eac3; break;
      case "DTS": resource = R.drawable.audio_flag_dts; break;
      case "AAC": resource = R.drawable.audio_flag_aac; break;
      case "MP2": resource = R.drawable.audio_flag_mp2; break;
      case "MP3": resource = R.drawable.audio_flag_mp3; break;
      case "Opus": resource = R.drawable.audio_flag_opus; break;
      default: resource = 0;
    }
    chip.setContentDescription(plain);
    android.text.SpannableString label = new android.text.SpannableString(plain);
    int videoResource = 0;
    switch (video) {
      case "[SD]": videoResource = R.drawable.video_flag_sd; break;
      case "[HQ]": videoResource = R.drawable.video_flag_hq; break;
      case "[HDTV]": videoResource = R.drawable.video_flag_hdtv; break;
    }
    if (sat) {
      label.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), 0, 3, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
      label.setSpan(new android.text.style.RelativeSizeSpan(0.75f), 4, SAT_LABEL.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }
    applyFlag(label, videoResource, base, base + video.length(), dp(wide ? 18 : 16), dp(58));
    applyFlag(label, resource, base + video.length() + 1, base + video.length() + 1 + codec.length(),
        dp(wide ? 14 : 12), dp(49));
    chip.setText(label);
  }
  void applyFlag(android.text.SpannableString label, int resource, int start, int end, int height, int maxWidth) {
    if (resource == 0) return;
    android.graphics.drawable.Drawable flag = activity.getDrawable(resource);
    if (flag == null || flag.getIntrinsicHeight() <= 0 || flag.getIntrinsicWidth() <= 0) return;
    flag = flag.mutate();
    flag.setTint(Color.WHITE);
    int width = Math.min(maxWidth, Math.round((float) height * flag.getIntrinsicWidth() / flag.getIntrinsicHeight()));
    height = Math.max(1, Math.round((float) width * flag.getIntrinsicHeight() / flag.getIntrinsicWidth()));
    flag.setBounds(0, 0, width, height);
    label.setSpan(new android.text.style.ImageSpan(flag), start, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
  }
  void removeFrom(FrameLayout root) {
    root.removeView(view); root.removeView(floatingFormat);
  }
  TextView text(float size, boolean bold) {
    TextView t = new TextView(activity); t.setTextColor(Color.WHITE); t.setTextSize(size);
    t.setEllipsize(TextUtils.TruncateAt.END);
    if (bold) t.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
    return t;
  }
  int dp(int v) { return Math.round(v * activity.getResources().getDisplayMetrics().density); }
  void update(LiveData.Channel ch, String channelNumber, String title, String fallback, boolean live) {
    setLive(live);
    number.setText(live ? channelNumber : "");
    name.setText(live ? title : "KitsunebiHome");
    long now = System.currentTimeMillis(); SimpleDateFormat fmt = new SimpleDateFormat("h:mm a", Locale.getDefault());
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
