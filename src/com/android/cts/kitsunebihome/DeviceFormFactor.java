package com.android.cts.kitsunebihome;

/** Advertised capabilities, not current immersive visibility or permission grants. */
final class DeviceFormFactor {
  enum State { PRESENT, ABSENT, UNKNOWN }
  enum Kind { TV, HANDHELD, HYBRID, AMBIGUOUS }
  static final class Evidence {
    boolean televisionUi, televisionFeature, leanback, leanbackOnly;
    State navigation = State.UNKNOWN, status = State.UNKNOWN, widgets = State.UNKNOWN;
    State providerPackage = State.UNKNOWN, providerAuthority = State.UNKNOWN, listingsPermission = State.UNKNOWN;
    State recommendations() { return and(or(providerPackage, providerAuthority), listingsPermission); }
  }
  static State or(State a, State b) {
    if (a == State.PRESENT || b == State.PRESENT) return State.PRESENT;
    return a == State.ABSENT && b == State.ABSENT ? State.ABSENT : State.UNKNOWN;
  }
  static State and(State a, State b) {
    if (a == State.ABSENT || b == State.ABSENT) return State.ABSENT;
    return a == State.PRESENT && b == State.PRESENT ? State.PRESENT : State.UNKNOWN;
  }
  static Kind classify(Evidence e) {
    // Runtime PM features win, even if supporting files or widget/bar evidence disagree.
    if (e.televisionUi || e.televisionFeature || e.leanback || e.leanbackOnly) return Kind.TV;
    State r = e.recommendations();
    if (e.navigation == State.PRESENT && e.widgets == State.PRESENT) {
      if (r == State.PRESENT) return Kind.HYBRID;
      if (r == State.ABSENT) return Kind.HANDHELD;
    }
    if (e.navigation == State.ABSENT && e.status == State.ABSENT
        && e.widgets == State.ABSENT && r == State.PRESENT) return Kind.TV;
    return Kind.AMBIGUOUS;
  }
  private DeviceFormFactor() {}
}
