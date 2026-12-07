# Approved flip 48px layout

Portrait compact presentation only. The 240x320 model preserves the OS status inset (18px in the approved reference), allocates 18 physical pixels to tabs, 23 to the ribbon, and 261 to the Apps viewport with three 87px rows. Apps horizontal inset is 6px. Grid icons use 48px square artwork without changing decoder semantics. Labels use 11px text, a 26px two-line box, 3px icon gap and 2/8px top/bottom padding. Larger fonts and other actual window insets can reduce available space; the model does not overwrite OS insets.

The ribbon retains assigned LSK, OK and Settings labels/actions, with 14px text, proportional 112/40/88 slot allocations and separators. RSK gesture dispatch is unchanged here and remains a separately queued fix. No vendor mouse-mode claim. Compact landscape retains the earlier compact sizing.

Get More Apps and Order are removed from the portrait compact Apps header and appear once each in the existing shared Settings model. They invoke the existing getMore and iconSortMenu via existing launcherAction routing. Folder back navigation is retained. This is not a Control Panel restructure or a search implementation. Phone/tablet/TV classes, status-bar policy and decoders are not changed.

Focused native API28 fixtures exercise modeled post-inset geometry, native fonts and ribbon no-ellipsis, nine 87px slots, two-line icon labels, menu uniqueness/actions, landscape boundaries and the existing physical LSK/RSK actions. These are synthetic framework checks, not a physical flip or C9 mouse-mode validation.
