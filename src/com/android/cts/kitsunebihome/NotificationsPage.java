package com.android.cts.kitsunebihome;
import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.Typeface;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Notifications tab: every notification the listener sees, open / dismiss / clear all, D-pad friendly. Rows rebuild in place and keep focus by position. */
final class NotificationsPage {
  private NotificationsPage() {}

  static View build(final MainActivity a) {
    final LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(a.dp(16), a.dp(12), a.dp(16), a.dp(12));
    final PageRecord rec = a.owner();
    if (!RecoListener.enabled(a)) {
      root.addView(RecoPage.link(a, "Grant notification access to show notifications (tap here).", new View.OnClickListener() { public void onClick(View v) {
        try { a.startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")); } catch (Exception e) { Toast.makeText(a, "Unavailable on this device", Toast.LENGTH_SHORT).show(); } }}));
      return RecoPage.scroll(a, root);
    }
    final TextView clear = RecoPage.link(a, "Clear all", new View.OnClickListener() { public void onClick(View v) {
      if (!RecoListener.clearAll()) Toast.makeText(a, "Notification access is not connected", Toast.LENGTH_SHORT).show(); }});
    final LinearLayout list = new LinearLayout(a); list.setOrientation(LinearLayout.VERTICAL);
    final TextView empty = RecoPage.msg(a, "No notifications.", false);
    root.addView(clear); root.addView(list); root.addView(empty);
    final Runnable fill = new Runnable() { public void run() { fill(a, list, empty, clear); }};
    fill.run();
    RecoListener.STORE.setOnChange(new Runnable() { public void run() {
      a.runOnUiThread(new Runnable() { public void run() { if (a.isFinishing() || a.isDestroyed() || (rec != null && !rec.alive())) return; fill.run(); }}); }});
    return RecoPage.scroll(a, root);
  }

  /** Rebuilds rows from the store. Focus stays on the same row key if it survives, else the same position, else Clear all. */
  static void fill(final MainActivity a, final LinearLayout list, TextView empty, TextView clear) {
    int focusIdx = -1; String focusKey = null;
    for (int i = 0; i < list.getChildCount(); i++) if (list.getChildAt(i).hasFocus()) { focusIdx = i; focusKey = (String) list.getChildAt(i).getTag(); }
    boolean hadFocus = focusIdx >= 0;
    list.removeAllViews();
    List<NotifStore.Item> items = RecoListener.STORE.snapshot();
    int keep = -1;
    for (int i = 0; i < items.size(); i++) { NotifStore.Item it = items.get(i); list.addView(row(a, it)); if (it.key.equals(focusKey)) keep = i; }
    empty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
    clear.setVisibility(RecoListener.STORE.clearableCount() > 0 ? View.VISIBLE : View.GONE);
    if (!hadFocus) return;
    if (keep < 0) keep = NotifStore.focusAfterRemove(focusIdx, items.size());
    if (keep >= 0) list.getChildAt(keep).requestFocus(); else if (clear.getVisibility() == View.VISIBLE) clear.requestFocus();
  }

  static View row(final MainActivity a, final NotifStore.Item it) {
    LinearLayout r = new LinearLayout(a); r.setOrientation(LinearLayout.HORIZONTAL); r.setGravity(Gravity.CENTER_VERTICAL); r.setTag(it.key);
    r.setPadding(a.dp(10), a.dp(10), a.dp(12), a.dp(10)); r.setFocusable(true); r.setClickable(true); r.setBackground(a.focusBg(0x99000000));
    LinearLayout tx = new LinearLayout(a); tx.setOrientation(LinearLayout.VERTICAL);
    String app = RecoPage.appLabel(a.getPackageManager(), it.pkg);
    TextView ap = new TextView(a); ap.setText(app == null ? "" : app); ap.setTextColor(MainActivity.ORANGE); ap.setTextSize(a.land ? 13 : 11); a.shadow(ap); tx.addView(ap);
    TextView t = new TextView(a); t.setText(it.title == null || it.title.length() == 0 ? "(no title)" : it.title); t.setTextColor(0xffffffff); t.setTextSize(a.land ? 17 : 15); t.setTypeface(Typeface.DEFAULT_BOLD); t.setMaxLines(2); t.setEllipsize(android.text.TextUtils.TruncateAt.END); a.shadow(t); tx.addView(t);
    if (it.text != null && it.text.length() > 0) { TextView s = new TextView(a); s.setText(it.text); s.setTextColor(0xffe0e0e0); s.setTextSize(a.land ? 14 : 12); s.setMaxLines(3); s.setEllipsize(android.text.TextUtils.TruncateAt.END); a.shadow(s); tx.addView(s); }
    r.addView(tx, new LinearLayout.LayoutParams(0, -2, 1f));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.leftMargin = a.dp(8);
    r.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { open(a, it); }});
    // D-pad: OK opens, long OK / MENU dismisses (touch: long press), plus an explicit Dismiss target for touch.
    if (it.clearable) {
      r.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { dismiss(a, it); return true; }});
      TextView x = RecoPage.link(a, "Dismiss", new View.OnClickListener() { public void onClick(View v) { dismiss(a, it); }});
      r.addView(x, lp);
    }
    return r;
  }

  static void open(MainActivity a, NotifStore.Item it) {
    try { if (it.pi instanceof PendingIntent) ((PendingIntent) it.pi).send(); else Toast.makeText(a, "This notification has nothing to open", Toast.LENGTH_SHORT).show(); }
    catch (Exception e) { Toast.makeText(a, "Could not open", Toast.LENGTH_SHORT).show(); }
  }
  static void dismiss(MainActivity a, NotifStore.Item it) { if (!RecoListener.dismiss(it.key)) Toast.makeText(a, "Notification access is not connected", Toast.LENGTH_SHORT).show(); }
}
