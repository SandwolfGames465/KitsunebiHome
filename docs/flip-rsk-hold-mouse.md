# Flip RSK hold toggles mouse mode

On flip-class devices, holding the right softkey (RSK) toggles mouse mode system-wide through the accessibility service.

Behavior
- Short RSK press: DOWN and UP are returned unhandled (false) from HomeKeyService.onKeyEvent, so the foreground app (Vulpoware menu, stock Settings) receives the original events untouched. Inside the launcher, short RSK still opens Settings through the launcher's own key handling.
- Early auto-repeats before the long-press threshold are still treated as a short press and pass through.
- Hold: once FLAG_LONG_PRESS is set or the elapsed time reaches ViewConfiguration.getLongPressTimeout(), mouse mode toggles once. Later repeats and the UP of that press are consumed.
- Non-flip devices and API below 24: no-op.

Known limitation (honest)
The initial DOWN of a press is delivered to the foreground app before the hold can be recognised. The service cannot take it back. Consuming the later repeats and UP therefore leaves the app with a DOWN and no UP for a long hold, an unbalanced stream. It is acceptable here because only the short press must stay untouched. It is not invisible to the app.

AOSP evidence (read, saved outside the repo in /home/kit/rsk-keyfilter-source-evidence.txt)
- services/accessibility/java/com/android/server/accessibility/KeyEventDispatcher.java: notifyKeyEventLocked returns false when no service filters key events, and events a service leaves unhandled are forwarded on with sendToTarget().
- core/java/android/accessibilityservice/AccessibilityService.java: onKeyEvent returns true when the event is consumed, false is the usual result. Events are copies, the original is not modified. Services should keep a well-formed DOWN/UP stream.
