package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import java.util.IdentityHashMap;
import java.util.Objects;

/** Main-thread, lifecycle-owned watcher. Observes key resets, not a fictional SystemUI restart broadcast. */
final class CarrierReapply {
  private static CarrierReapply shared;
  private static final IdentityHashMap<Object, Boolean> owners = new IdentityHashMap<Object, Boolean>();
  static void attach(Context c, Object owner) {
    owners.put(owner, Boolean.TRUE);
    if (shared == null) { shared = new CarrierReapply(c); shared.start(); }
    else shared.refresh();
  }
  static void detach(Object owner) {
    owners.remove(owner);
    if (owners.isEmpty() && shared != null) { shared.stop(); shared = null; }
  }

  interface Access { boolean allowed(); }
  final Context context;
  final SharedPreferences prefs;
  final SoftmodSettings.Store store;
  final String manufacturer;
  final Access access;
  final Handler handler = new Handler(Looper.getMainLooper());
  boolean started, observing, suspended;
  long window;
  int repairs;
  final ContentObserver observer = new ContentObserver(handler) {
    @Override public void onChange(boolean self) { changed(); }
    @Override public void onChange(boolean self, android.net.Uri uri) { changed(); }
  };
  final SharedPreferences.OnSharedPreferenceChangeListener policy = new SharedPreferences.OnSharedPreferenceChangeListener() {
    public void onSharedPreferenceChanged(SharedPreferences p, String key) {
      if (SoftmodSettings.K_CARRIER_HIDE.equals(key)) {
        suspended = false; repairs = 0; window = SystemClock.uptimeMillis(); refresh();
      }
    }
  };
  final Runnable check = new Runnable() { public void run() { recheck(); } };

  CarrierReapply(final Context c) {
    this(c, SoftmodSettings.real(c), Build.MANUFACTURER, new Access() {
      public boolean allowed() { return SoftmodSettings.granted(c); }
    });
  }
  CarrierReapply(Context c, SoftmodSettings.Store s, String maker, Access a) {
    context = c.getApplicationContext(); store = s; manufacturer = maker; access = a;
    prefs = SoftmodSettings.prefs(c);
  }
  boolean eligible() {
    return started && !suspended && SoftmodSettings.samsung(manufacturer) && access.allowed()
        && prefs.getBoolean(SoftmodSettings.K_CARRIER_HIDE, false)
        && prefs.contains(SoftmodSettings.K_CARRIER_ADDED)
        && !prefs.getBoolean(SoftmodSettings.K_CARRIER_PENDING, false);
  }
  void start() {
    if (started) return;
    started = true;
    prefs.registerOnSharedPreferenceChangeListener(policy);
    refresh();
  }
  void unwatch() {
    handler.removeCallbacksAndMessages(null);
    if (observing) {
      observing = false;
      try { context.getContentResolver().unregisterContentObserver(observer); } catch (RuntimeException e) { }
    }
  }
  void refresh() {
    if (!eligible()) { unwatch(); return; }
    if (observing) { changed(); return; }
    try {
      context.getContentResolver().registerContentObserver(Settings.Secure.getUriFor(SoftmodSettings.ICON_LIST), false, observer);
      observing = true;
      // Finite startup checks cover a late SystemUI reset and missed initial notifications.
      for (long delay : new long[]{1000, 5000, 15000, 60000}) handler.postDelayed(new Runnable() {
        public void run() { recheck(); }
      }, delay);
      recheck();
    } catch (RuntimeException e) { suspended = true; unwatch(); }
  }
  void changed() {
    if (!eligible()) { unwatch(); return; }
    handler.removeCallbacks(check);
    handler.postDelayed(check, 300); // coalesce provider notifications and our own write callbacks
  }
  void recheck() {
    if (!eligible()) { unwatch(); return; }
    try {
      String current = store.get("secure", SoftmodSettings.ICON_LIST);
      String next = SoftmodSettings.carrierReapplyList(current, SoftmodSettings.set(prefs, SoftmodSettings.K_CARRIER_ADDED));
      if (Objects.equals(next, current)) return;
      long now = SystemClock.uptimeMillis();
      if (now - window >= 60000) { window = now; repairs = 0; }
      // An external tool repeatedly removing our exact tokens must not cause an endless write fight.
      if (repairs >= 4) { suspended = true; unwatch(); return; }
      if (!eligible()) { unwatch(); return; }
      repairs++;
      if (!store.put("secure", SoftmodSettings.ICON_LIST, next)
          || !Objects.equals(next, store.get("secure", SoftmodSettings.ICON_LIST))) {
        suspended = true; unwatch();
      }
    } catch (RuntimeException e) { suspended = true; unwatch(); }
  }
  void stop() {
    started = false; unwatch();
    prefs.unregisterOnSharedPreferenceChangeListener(policy);
  }
}
