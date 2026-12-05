Compact ribbon verification

MainActivity.updateHint creates three equally weighted slots in LSK, OK, RSK order. The default LSK label and destination are Notifications; CompactTarget persists an assigned tab or package. RSK opens the existing Control Panel. Center OK remains a normal focused-content click, not a ribbon action.

Verification found Android's automatically focusable clickable labels could become D-pad stops despite the existing comment. The labels now explicitly disable focus while retaining their existing touch click listeners. No dimensions, colors, labels, or placement changed.

CompactRibbonRobolectricTest exercises the actual compact MainActivity view hierarchy, slot weights/labels, touch destinations, paired physical-key events, assignment across rebuild, Control Panel opening, focused-content center click, and pause cancellation. CompactSoftkeysRobolectricTest additionally covers repeats, canceled/mismatched events, ordinary devices and center-key pass-through. The focus test explicitly supplies Robolectric's separate ShadowActivity current-focus field; actual view focus is asserted independently.

This is source, view-model and synthetic-input evidence. No physical flip-phone rendering or device testing is claimed.
