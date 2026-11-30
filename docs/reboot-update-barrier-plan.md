# Auto Reboot / Updater barrier plan (draft, no code yet)

Policy (user, Nov 30): the scheduled reboot proceeds UNLESS any app holds a screen wake lock (ours or others, e.g. video). If held, delay and recheck until released, then run the existing 60s cancelable countdown, then reboot. Never reboot mid-install; update installs and the reboot share one barrier. A user cancel of an occurrence is honored.

## Feasibility (verify against current Android docs and on a device before claiming)
- Unprivileged apps cannot enumerate other apps' wake locks. isInteractive / screen-on alone is NOT a wake-lock signal. Unprivileged mode must say so and DEFER (fail closed), never guess idle.
- Privileged only (opted-in ADB loopback or root): fixed typed commands, e.g. dumpsys power (Wake Locks section: SCREEN_BRIGHT/FULL/DIM count, PARTIAL does not) and dumpsys window (keep-screen-on holder, on-screen FLAG_KEEP_SCREEN_ON windows). Formats vary by API level and OEM; reliability is a per-device capability probe, not an assumption.
- Our own FLAG_KEEP_SCREEN_ON is not an explicit WakeLock: read our own activity state directly, cross-check with the window dump when privileged.
- Parser: bounded size and time, fixed commands, no interpolation, strict grammar. Malformed, denied, timeout, unknown = UNKNOWN = defer.

## Design
- Pure decision: {screenLockHeld YES|NO|UNKNOWN, installInProgress, userCancelled} gives PROCEED|DEFER(reason).
- Recheck at schedule time, during the countdown, and right before the reboot call; a new lock or install cancels/defers. Bounded recheck interval; durable state survives process death; stale journal never blindly unlocks or hangs forever.
- Installs hold a durable operation marker; reboot waits for it; installs never start inside the countdown.
- Tests use a fake backend, never a real reboot.

## Tests
Fake dumpsys outputs: global lock, our lock, system lock, partial-only (no block), none, malformed, denied, timeout, unknown format; API 21/28/34; DST/timezone/missed job; cancel honored; recheck before reboot; install barrier with process death.
