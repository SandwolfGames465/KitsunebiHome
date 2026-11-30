package com.android.cts.kitsunebihome;

import android.view.*;
import androidx.recyclerview.widget.*;

/** Input facade for the guide's recycled vertical rows. Time-axis navigation is unchanged. */
final class GuidePager extends RecyclerView {
  final int rowHeight, headerHeight;
  final LinearLayoutManager rows;
  final MainActivity host;
  PageRecord owner;
  GuideRows content;
  int timeX, pendingRow = -1, focusSerial;
  boolean pendingProgram;
  long pendingAnchor;
  View pendingSource;
  long pendingSourceId = RecyclerView.NO_ID;
  Runnable pendingDone;
  Check pendingCheck;
  interface Check { boolean valid(); }

  GuidePager(MainActivity a, int rowHeight) {
    super(a); host = a; this.rowHeight = rowHeight; headerHeight = a.dp(32);
    rows = new LinearLayoutManager(a) {
      @Override public View onInterceptFocusSearch(View focused, int dir) {
        if (dir != View.FOCUS_UP && dir != View.FOCUS_DOWN) return null;
        View item = findContainingItemView(focused);
        int pos = item == null ? -1 : getPosition(item) - 1;
        if (pos < 0 || content == null) return null;
        int target = (pendingRow >= 0 ? pendingRow : pos) + (dir == View.FOCUS_UP ? -1 : 1);
        if (target < 0) { cancelPending(); return null; } // existing header/tab exit
        if (target >= content.channels.size()) return focused;
        GuideRows.Holder h = holder(pos);
        boolean program = h != null && h.programmes.hasFocus();
        long anchor = content.anchor(focused);
        requestRow(target, program, anchor, null, null, false);
        return focused;
      }
      @Override public View onFocusSearchFailed(View focused, int dir, RecyclerView.Recycler r, RecyclerView.State s) { return null; }
      @Override public void onLayoutCompleted(RecyclerView.State state) { super.onLayoutCompleted(state); finishPending(); }
    };
    setLayoutManager(rows); setItemAnimator(null); setFocusable(false);
    setPreserveFocusAfterLayout(false);
    addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
      public void onViewAttachedToWindow(View v) {}
      public void onViewDetachedFromWindow(View v) { cancelPending(); }
    });
  }

  boolean usable() { return owner != null && owner.active && owner.alive() && owner.guidePager == this && !host.isFinishing() && !host.isDestroyed(); }
  GuideRows.Holder holder(int row) {
    RecyclerView.ViewHolder h = findViewHolderForAdapterPosition(row + 1);
    return h instanceof GuideRows.Holder ? (GuideRows.Holder) h : null;
  }
  int verticalOffset() {
    int p = rows.findFirstVisibleItemPosition(); View v = rows.findViewByPosition(p);
    if (p < 0 || v == null) return 0;
    return (p == 0 ? 0 : headerHeight + (p - 1) * rowHeight) - v.getTop();
  }
  void scrollOffset(int y) {
    y = Math.max(0, y);
    if (y < headerHeight) rows.scrollToPositionWithOffset(0, -y);
    else rows.scrollToPositionWithOffset(1 + (y - headerHeight) / rowHeight, -((y - headerHeight) % rowHeight));
  }
  void cancelPending() { focusSerial++; pendingRow = -1; pendingSource = null; pendingDone = null; pendingCheck = null; }
  void requestRow(int row, boolean program, long anchor, Check check, Runnable done, boolean alignTop) {
    if (content == null || row < 0 || row >= content.channels.size() || !usable()) return;
    pendingRow = row; pendingProgram = program; pendingAnchor = anchor;
    pendingSource = host.getCurrentFocus();
    View sourceItem = pendingSource == null ? null : findContainingItemView(pendingSource);
    pendingSourceId = sourceItem == null ? RecyclerView.NO_ID : getChildViewHolder(sourceItem).getItemId();
    pendingCheck = check; pendingDone = done; focusSerial++;
    if (alignTop) rows.scrollToPositionWithOffset(row + 1, 0);
    else if (holder(row) == null) rows.scrollToPosition(row + 1);
    finishPending();
  }
  void finishPending() {
    if (pendingRow < 0) return;
    final int token = focusSerial;
    post(new Runnable() { public void run() {
      if (token != focusSerial || pendingRow < 0) return;
      if (!usable() || !host.hasWindowFocus() || (pendingCheck != null && !pendingCheck.valid())) { cancelPending(); return; }
      View focus = host.getCurrentFocus();
      // A user move to a header, tab or a different grid cell supersedes an asynchronous request.
      View oldItem = pendingSource == null ? null : findContainingItemView(pendingSource);
      boolean originalStillBound = oldItem != null && getChildViewHolder(oldItem).getItemId() == pendingSourceId;
      if (focus != pendingSource && focus != null &&
          (!LiveGuide.isDescendant(GuidePager.this, focus) || originalStillBound)) {
        cancelPending(); return;
      }
      GuideRows.Holder h = holder(pendingRow);
      if (h == null) return; // next layout completes the request, no busy polling
      View target = pendingProgram ? content.programTarget(h, pendingAnchor) : h.channel;
      Runnable done = pendingDone;
      cancelPending();
      int x=timeX;
      boolean selected=target.requestFocus();
      content.setTimeX(x); // focus must not shift the shared time axis to a wide cell's start
      if (selected && done != null) done.run();
    }});
  }
  @Override public boolean onInterceptTouchEvent(android.view.MotionEvent e) {
    if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) cancelPending();
    return super.onInterceptTouchEvent(e);
  }
  static int direction(int key) {
    switch (key) {
      case KeyEvent.KEYCODE_CHANNEL_UP: case KeyEvent.KEYCODE_PAGE_UP: case KeyEvent.KEYCODE_MEDIA_REWIND: return -1;
      case KeyEvent.KEYCODE_CHANNEL_DOWN: case KeyEvent.KEYCODE_PAGE_DOWN: case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: return 1;
      default: return 0;
    }
  }
  static int pageRows(int viewport, int rowHeight) { return Math.max(1, viewport / Math.max(1, rowHeight)); }
  void page(int direction) {
    if (!usable() || content == null || content.channels.isEmpty() || getHeight() <= 0) return;
    int viewport = getHeight() - getPaddingTop() - getPaddingBottom();
    int oldY = verticalOffset();
    int total = headerHeight + content.channels.size() * rowHeight;
    int newY = GuideFocus.clamp(oldY + direction * pageRows(viewport, rowHeight) * rowHeight, total, viewport);
    View focused = host.getCurrentFocus(); View item = focused == null ? null : findContainingItemView(focused);
    int position = item == null ? -1 : getChildAdapterPosition(item) - 1;
    if (position >= 0) {
      GuideRows.Holder h = holder(position);
      int row = Math.max(0, Math.min(content.channels.size() - 1, position + Math.round((float)(newY - oldY) / rowHeight)));
      requestRow(row, h != null && h.programmes.hasFocus(), content.anchor(focused), null, null, false);
    }
    scrollOffset(newY);
  }
  static GuidePager current() {
    MainActivity a = MainActivity.foreground;
    if (a == null || !a.hasWindowFocus() || !"livetv".equals(a.cur)) return null;
    GuidePager pager = a.guidePager;
    return pager != null && pager.isAttachedToWindow() && pager.isShown() ? pager : null;
  }
  static boolean dispatch(KeyEvent event) {
    GuidePager pager = current(); int direction = direction(event.getKeyCode());
    if (pager == null || direction == 0) return false;
    if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) pager.page(direction);
    return true;
  }
}
