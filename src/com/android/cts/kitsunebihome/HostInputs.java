package com.android.cts.kitsunebihome;

import android.app.AlertDialog;
import android.content.*;
import android.graphics.drawable.Drawable;
import android.media.tv.*;
import android.view.*;
import android.widget.*;
import java.util.*;

final class HostInputs {
  static List<TvInputInfo> detected(MainActivity a) {
    List<TvInputInfo> result = new ArrayList<TvInputInfo>();
    try {
      TvInputManager m = (TvInputManager) a.getSystemService(Context.TV_INPUT_SERVICE);
      if (m != null) for (TvInputInfo i : m.getTvInputList()) {
        // Include physical passthrough sources, never tuner/streaming services.
        if (i.isPassthroughInput()) result.add(i);
      }
      Collections.sort(result, new Comparator<TvInputInfo>() {
        public int compare(TvInputInfo x, TvInputInfo y) { return x.getId().compareTo(y.getId()); }
      });
    } catch (RuntimeException | LinkageError e) { result.clear(); }
    return result;
  }

  static String label(MainActivity a, TvInputInfo i) {
    try {
      CharSequence custom = android.os.Build.VERSION.SDK_INT >= 24 ? i.loadCustomLabel(a) : null;
      if (custom != null && custom.length() > 0) return custom.toString();
      CharSequence name = i.loadLabel(a); if (name != null && name.length() > 0) return name.toString();
    } catch (RuntimeException e) { /* Missing vendor resources. */ }
    switch (i.getType()) {
      case TvInputInfo.TYPE_HDMI: return "HDMI";
      case TvInputInfo.TYPE_COMPONENT: return "Component";
      case TvInputInfo.TYPE_COMPOSITE: return "AV";
      case TvInputInfo.TYPE_DISPLAY_PORT: return "DisplayPort";
      case TvInputInfo.TYPE_SVIDEO: return "S-Video";
      case TvInputInfo.TYPE_DVI: return "DVI";
      case TvInputInfo.TYPE_VGA: return "VGA";
      default: return "Input";
    }
  }

  static void launch(MainActivity a, TvInputInfo input) {
    try { a.startActivity(new Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(input.getId()))); }
    catch (RuntimeException e) { Toast.makeText(a, "This device cannot open that TV input", Toast.LENGTH_LONG).show(); }
  }

  static void show(final MainActivity a) {
    final List<TvInputInfo> inputs = detected(a);
    if (inputs.isEmpty()) { Toast.makeText(a, "No TV inputs detected", Toast.LENGTH_SHORT).show(); return; }
    String[] labels = new String[inputs.size()];
    for (int n = 0; n < labels.length; n++) labels[n] = label(a, inputs.get(n));
    new AlertDialog.Builder(a).setTitle("Video Inputs").setItems(labels, new DialogInterface.OnClickListener() {
      public void onClick(DialogInterface d, int w) { launch(a, inputs.get(w)); }
    }).setNegativeButton("Cancel", null).show();
  }

  static View widget(final MainActivity a, String place) {
    if (!a.sp.getBoolean("inputsWidget", false) || !a.sp.getString("inputsPlace", "home").equals(place)) return null;
    final List<TvInputInfo> inputs = detected(a); if (inputs.isEmpty()) return null;
    HorizontalScrollView scroll = new HorizontalScrollView(a); scroll.setHorizontalScrollBarEnabled(false);
    LinearLayout row = new LinearLayout(a); row.setPadding(0, a.dp(4), 0, a.dp(4)); scroll.addView(row);
    for (final TvInputInfo input : inputs) {
      LinearLayout tile = new LinearLayout(a); tile.setOrientation(LinearLayout.VERTICAL);
      tile.setGravity(Gravity.CENTER); tile.setPadding(a.dp(10), a.dp(10), a.dp(10), a.dp(10));
      tile.setBackground(a.focusBg(0x99000000)); tile.setFocusable(true); tile.setClickable(true);
      String name = label(a, input); tile.setContentDescription(name);
      Drawable icon = null; try { icon = input.loadIcon(a); } catch (RuntimeException e) {}
      if (icon != null) {
        ImageView image = new ImageView(a); image.setImageDrawable(icon); image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        tile.addView(image, new LinearLayout.LayoutParams(a.dp(36), a.dp(36)));
      }
      TextView text = new TextView(a); text.setText(name); text.setTextColor(0xffffffff); text.setTextSize(15);
      text.setGravity(Gravity.CENTER); text.setMaxLines(2); a.shadow(text); tile.addView(text, new LinearLayout.LayoutParams(-1, -2));
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(a.dp(128), a.dp(90)); lp.rightMargin = a.dp(6);
      row.addView(tile, lp);
      tile.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { launch(a, input); }});
      tile.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) {
        new AlertDialog.Builder(a).setTitle("Inputs widget").setItems(new String[]{"Remove widget"}, new DialogInterface.OnClickListener() {
          public void onClick(DialogInterface d, int w) { a.sp.edit().putBoolean("inputsWidget", false).apply(); a.select(a.cur); }
        }).setNegativeButton("Cancel", null).show(); return true;
      }});
    }
    return scroll;
  }
}
