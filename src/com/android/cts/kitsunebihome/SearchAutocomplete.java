package com.android.cts.kitsunebihome;

import java.util.List;
import java.util.concurrent.*;

/** The panel's actual consent-aware dispatch path, with injectable transport and publication queue. */
final class SearchAutocomplete {
  interface Consent { boolean allowed(); }
  interface Transport { List<SearchModel.Entry> fetch(String query, boolean google, SearchWeb.Request request) throws Exception; }
  interface Result { void accept(List<SearchModel.Entry> values); }
  private final ThreadPoolExecutor worker;
  private final Executor publish;
  private final Consent consent;
  private final Transport transport;
  private long generation;
  private boolean closed;
  private SearchWeb.Request active;
  private Future<?> task;
  SearchAutocomplete(ThreadPoolExecutor worker, Executor publish, Consent consent, Transport transport) {
    this.worker = worker; this.publish = publish; this.consent = consent; this.transport = transport;
  }
  long reset() {
    SearchWeb.Request old;
    Future<?> previous;
    long token;
    synchronized (this) {
      token = ++generation; old = active; active = null; previous = task; task = null;
      worker.getQueue().clear();
    }
    if (old != null) old.cancel();
    if (previous != null) previous.cancel(true);
    return token;
  }
  private synchronized boolean allowed(long token) { return !closed && generation == token && consent.allowed(); }
  void submit(final long token, final String query, final boolean google, final Result result) {
    synchronized (this) {
      if (!allowed(token)) return;
      final SearchWeb.Request request = new SearchWeb.Request(new SearchWeb.Permission() { public boolean allowed() { return SearchAutocomplete.this.allowed(token); }});
      active = request;
      task = worker.submit(new Runnable() { public void run() {
        // Do not even enter the transport for obsolete queued work or revoked consent.
        if (!allowed(token) || request.cancelled()) return;
        try {
          final List<SearchModel.Entry> values = transport.fetch(query, google, request);
          if (!allowed(token) || request.cancelled()) return;
          publish.execute(new Runnable() { public void run() { if (allowed(token) && !request.cancelled()) result.accept(values); }});
        } catch (Exception ignored) { /* Local and direct web search remain usable. */ }
      }});
    }
  }
  void close() {
    synchronized (this) { closed = true; }
    reset(); worker.shutdownNow();
  }
}
