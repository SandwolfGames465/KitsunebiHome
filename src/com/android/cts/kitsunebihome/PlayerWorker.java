package com.android.cts.kitsunebihome;

import java.util.LinkedHashMap;
import java.util.Map;

/** One daemon owner, bounded latest-per-purpose mailbox. Never waits for native code on close.
 * Interrupt is advisory only: a stuck JNI call cannot be cancelled. No replacement thread is made.
 */
final class PlayerWorker {
  private final LinkedHashMap<String, Runnable> pending = new LinkedHashMap<String, Runnable>();
  private final Thread thread;
  private boolean closed, busy;
  PlayerWorker(String name) {
    thread = new Thread(new Runnable() { public void run() { loop(); } }, name);
    thread.setDaemon(true); thread.start();
  }
  synchronized boolean submit(String key, Runnable work) {
    if (closed) return false;
    if (!pending.containsKey(key) && pending.size() >= 8) return false;
    pending.put(key, work); notifyAll(); return true;
  }
  synchronized boolean busy() { return busy || !pending.isEmpty(); }
  synchronized int queued() { return pending.size(); }
  synchronized void clear() { pending.clear(); }
  synchronized void clearExcept(String keep) {
    java.util.Iterator<String> keys = pending.keySet().iterator();
    while (keys.hasNext()) if (!keep.equals(keys.next())) keys.remove();
  }
  synchronized void close() { closed = true; pending.clear(); notifyAll(); thread.interrupt(); }
  boolean alive() { return thread.isAlive(); }
  private void loop() {
    for (;;) {
      Runnable next;
      synchronized (this) {
        while (!closed && pending.isEmpty()) try { wait(); } catch (InterruptedException ignored) { }
        if (closed) return;
        Map.Entry<String, Runnable> e = pending.entrySet().iterator().next();
        next = e.getValue(); pending.remove(e.getKey()); busy = true;
      }
      try { next.run(); } catch (RuntimeException e) { android.util.Log.w("KitsunebiPlayer", "Worker operation failed", e); }
      finally { synchronized (this) { busy = false; } }
    }
  }
}
