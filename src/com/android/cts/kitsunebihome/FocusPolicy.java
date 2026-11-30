package com.android.cts.kitsunebihome;

/** Pure row-major grid D-pad policy for the Apps grid (no Android types). */
final class FocusPolicy {
  static final int LEFT = 17, UP = 33, RIGHT = 66, DOWN = 130;
  static final int STAY = -1, EXIT_UP = -2, EXIT_DOWN = -3, NONE = -4;

  /** Next position from pos, or STAY (consume, edge), EXIT_UP/EXIT_DOWN (leave grid), NONE (not a grid key). */
  static int move(int pos, int count, int cols, int dir) {
    if (count <= 0 || cols <= 0 || pos < 0 || pos >= count) return NONE;
    if (dir == LEFT) return pos > 0 ? pos - 1 : STAY;
    if (dir == RIGHT) return pos < count - 1 ? pos + 1 : STAY;
    if (dir == UP) return pos - cols >= 0 ? pos - cols : EXIT_UP;
    if (dir == DOWN) {
      if (pos + cols < count) return pos + cols;
      int lastRow = (count - 1) / cols;
      return pos / cols < lastRow ? count - 1 : EXIT_DOWN;
    }
    return NONE;
  }

  /** Pending target while an off-screen item is being scrolled in; latest key always rebases on it. */
  static final class Pending {
    static final int MAX_TRIES = 4;
    int pos = -1, tries;
    int base(int focusedPos) { return pos >= 0 ? pos : focusedPos; }
    void set(int p) { pos = p; tries = 0; }
    void clear() { pos = -1; tries = 0; }
    /** Called after each layout; true when the target view is attached and should take focus. */
    boolean resolve(boolean attached) {
      if (pos < 0) return false;
      if (attached) return true;
      if (++tries > MAX_TRIES) clear();
      return false;
    }
  }
}
