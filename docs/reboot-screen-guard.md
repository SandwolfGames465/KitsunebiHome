The reboot screen guard samples fixed privileged power and window diagnostics before opening the countdown, every two seconds during it, again at zero, and after the reboot backend handshake immediately before dispatch. It has no package exemptions. Full, bright and dim screen locks block reboot; partial CPU locks and an ordinary interactive screen do not. A displayed KEEP_SCREEN_ON window, including a displayed picture-in-picture window, blocks through WindowManager's effective mHoldScreenWindow evidence. Picture-in-picture without a screen hold is not itself a wake lock.

The supported window diagnostic profile requires the display-content section, explicit display IDs, one effective holder per display and the windows section. Unsupported/OEM/older layouts defer rather than infer clear. Both diagnostics must be complete, strict UTF-8, newline terminated, within one MiB each, zero-exit, error-free and internally consistent. Missing permission, malformed framing, unknown wake-lock levels, truncation, a busy diagnostic worker, transport loss and timeout all defer. Snapshot checks cannot make an atomic promise against a lock acquired after the last snapshot and before the kernel processes reboot.

The diagnostic adapter has one nonqueued worker, one timeout scheduler and a bounded cleanup worker. Each sample has a 4.5-second whole-operation budget and each operation receives the remaining budget. Reads enforce output bounds before allocation. A stuck worker makes subsequent requests fail closed rather than spawning more threads. Only existing trusted local ADB, an explicitly selected and freshly probed root backend, or existing system REBOOT plus DUMP permission can read diagnostics. It never enables debugging, grants permission, discovers devices or accepts shell text.

A blocked occurrence persists a separate token-bound exact retry alarm at least two minutes later. Each retry must start a new full visible countdown. The retry has a three-hour limit from the first attempt, and is invalidated by changed settings, timezone or explicit cancellation. It survives ordinary process loss while waiting. Android may delay alarms under idle policy. A process killed while it owns a durable countdown reservation remains busy and needs inspection, never a timeout release. The journal currently does not prove whether a lost process dispatched. A visible countdown is never resumed after death.

The service conservatively marks possible dispatch under the same monitor used by cancellation cleanup. Once marked, timeout, cancellation or a missing result cannot release the cross-process reservation. A successful reboot clears process state through a real device restart, not a fake terminal assumption. Backend failure before dispatch releases only its owned countdown token.

AOSP evidence inspected on November 30, 2026

https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/services/core/java/com/android/server/wm/DisplayContent.java

DisplayContent selects mTmpHoldScreenWindow only for surfaced, displayed windows with FLAG_KEEP_SCREEN_ON and emits mHoldScreenWindow in its display dump. The same traversal accounts for displayed picture-in-picture windows, not only the focused fullscreen application.

https://developer.android.com/reference/android/view/WindowManager.LayoutParams.html

FLAG_KEEP_SCREEN_ON applies while a window is visible. It is not equivalent to the device merely being interactive.

The parser fixtures are synthetic AOSP-shaped diagnostics, not hardware captures. Runtime tests use fake privileged transports and fake reboot operations exclusively. No physical-device compatibility or actual reboot is claimed.
