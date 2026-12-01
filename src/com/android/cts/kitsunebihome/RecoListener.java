package com.android.cts.kitsunebihome;
import android.app.*; import android.content.*; import android.service.notification.*; import android.provider.Settings; import java.util.*;
public class RecoListener extends NotificationListenerService {
  static class Item { String key, title, text, packageName; PendingIntent pi; }
  static final List<Item> items = Collections.synchronizedList(new ArrayList<Item>());
  static boolean enabled(Context c) { String s = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners"); return s != null && s.contains(c.getPackageName()); }
  static final NotifStore STORE = new NotifStore();
  static volatile RecoListener live;
  /** Cancels one notification through the connected listener. False when the listener is not connected. */
  static boolean dismiss(String key) { RecoListener l = live; if (l == null) return false; try { l.cancelNotification(key); return true; } catch (RuntimeException e) { return false; } }
  /** Clears every clearable notification (the system keeps ongoing ones). */
  static boolean clearAll() { RecoListener l = live; if (l == null) return false; try { l.cancelAllNotifications(); return true; } catch (RuntimeException e) { return false; } }
  void track(StatusBarNotification sb) {
    Notification n = sb.getNotification();
    if (getPackageName().equals(sb.getPackageName()) || (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
    NotifStore.Item i = new NotifStore.Item(); i.key = sb.getKey(); i.pkg = sb.getPackageName(); i.when = sb.getPostTime(); i.clearable = sb.isClearable();
    CharSequence t = n.extras.getCharSequence(Notification.EXTRA_TITLE), x = n.extras.getCharSequence(Notification.EXTRA_TEXT);
    i.title = t == null ? "" : t.toString(); i.text = x == null ? "" : x.toString(); i.pi = n.contentIntent; STORE.put(i);
  }
  void add(StatusBarNotification sb) {
    try { track(sb); } catch (RuntimeException ignored) {}
    Notification n = sb.getNotification();
    if (!Notification.CATEGORY_RECOMMENDATION.equals(n.category)) return;
    Item i = new Item(); i.key = sb.getKey(); CharSequence t = n.extras.getCharSequence(Notification.EXTRA_TITLE), x = n.extras.getCharSequence(Notification.EXTRA_TEXT);
    i.title = t == null ? sb.getPackageName() : t.toString(); i.text = x == null ? "" : x.toString(); i.pi = n.contentIntent; i.packageName = sb.getPackageName(); items.add(i);
  }
  @Override public void onListenerDisconnected() { live = null; STORE.replaceAll(new ArrayList<NotifStore.Item>()); }
  @Override public void onListenerConnected() { live = this; items.clear(); STORE.replaceAll(new ArrayList<NotifStore.Item>()); try { for (StatusBarNotification s : getActiveNotifications()) add(s); } catch (Exception e) {} }
  @Override public void onNotificationPosted(StatusBarNotification sb) { PerformanceReport.note(PerformanceProcess.NOTIFICATION); add(sb); }
  @Override public void onNotificationRemoved(StatusBarNotification sb) { PerformanceReport.note(PerformanceProcess.NOTIFICATION); STORE.remove(sb.getKey()); synchronized (items) { Iterator<Item> it = items.iterator(); while (it.hasNext()) if (it.next().key.equals(sb.getKey())) it.remove(); } }
}
