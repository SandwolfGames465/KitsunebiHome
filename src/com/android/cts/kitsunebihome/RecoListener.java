package com.android.cts.kitsunebihome;
import android.app.*; import android.content.*; import android.service.notification.*; import android.provider.Settings; import java.util.*;
public class RecoListener extends NotificationListenerService {
  static class Item { String key, title, text, packageName; PendingIntent pi; }
  static final List<Item> items = Collections.synchronizedList(new ArrayList<Item>());
  static boolean enabled(Context c) { String s = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners"); return s != null && s.contains(c.getPackageName()); }
  void add(StatusBarNotification sb) {
    Notification n = sb.getNotification();
    if (!Notification.CATEGORY_RECOMMENDATION.equals(n.category)) return;
    Item i = new Item(); i.key = sb.getKey(); CharSequence t = n.extras.getCharSequence(Notification.EXTRA_TITLE), x = n.extras.getCharSequence(Notification.EXTRA_TEXT);
    i.title = t == null ? sb.getPackageName() : t.toString(); i.text = x == null ? "" : x.toString(); i.pi = n.contentIntent; i.packageName = sb.getPackageName(); items.add(i);
  }
  @Override public void onListenerConnected() { items.clear(); try { for (StatusBarNotification s : getActiveNotifications()) add(s); } catch (Exception e) {} }
  @Override public void onNotificationPosted(StatusBarNotification sb) { add(sb); }
  @Override public void onNotificationRemoved(StatusBarNotification sb) { synchronized (items) { Iterator<Item> it = items.iterator(); while (it.hasNext()) if (it.next().key.equals(sb.getKey())) it.remove(); } }
}
