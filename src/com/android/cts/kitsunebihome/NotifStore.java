package com.android.cts.kitsunebihome;
import java.util.*;

/** Pure in-memory list behind the Notifications tab. Newest first, bounded, keyed by notification key. No Android types. */
final class NotifStore {
  static final int MAX = 200;
  static final class Item { String key, pkg, title, text; long when; boolean clearable; Object pi; }
  private final List<Item> items = new ArrayList<Item>();
  private Runnable onChange;
  synchronized void setOnChange(Runnable r) { onChange = r; }
  private void changed() { Runnable r = onChange; if (r != null) r.run(); }
  synchronized List<Item> snapshot() { return new ArrayList<Item>(items); }
  synchronized int size() { return items.size(); }
  synchronized int clearableCount() { int n = 0; for (Item i : items) if (i.clearable) n++; return n; }
  void put(Item n) {
    synchronized (this) {
      for (Iterator<Item> it = items.iterator(); it.hasNext();) if (it.next().key.equals(n.key)) it.remove();
      int at = 0; while (at < items.size() && items.get(at).when > n.when) at++;
      items.add(at, n);
      while (items.size() > MAX) items.remove(items.size() - 1);
    }
    changed();
  }
  void remove(String key) {
    boolean hit = false;
    synchronized (this) { for (Iterator<Item> it = items.iterator(); it.hasNext();) if (it.next().key.equals(key)) { it.remove(); hit = true; } }
    if (hit) changed();
  }
  void replaceAll(List<Item> l) { synchronized (this) { items.clear(); } for (Item i : l) put(i); changed(); }
  /** Index to focus after the row at index was removed: same position, else the new last row, else -1. */
  static int focusAfterRemove(int removed, int newSize) { return newSize <= 0 ? -1 : Math.min(removed, newSize - 1); }
}
