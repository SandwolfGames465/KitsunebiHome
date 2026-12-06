Compact assigned-app label correction, approved December 6, 2026.

The strip and General Settings formerly shared CompactTarget.label, which uses
RemoteAppActions.label to generate Open <application label> (<package>).
The application label was already correct; no activity label was involved.

Only the compact strip now calls CompactTarget.stripLabel. App assignments show
PackageManager.getApplicationLabel, with the package itself as a bounded display
fallback when unavailable or blank. Built-in tab names are unchanged. General
Settings still calls CompactTarget.label and retains the verbose detail.

No change to selection, saved package assignment, launch resolution, key dispatch,
default, picker, mappings, shortcut records, text size, or other strip controls.
Custom shortcut records are not supported by CompactTarget's package/tab model;
HomeShortcuts keeps explicit labels and is not routed through this app formatter.

CompactStripLabelRobolectricTest exercises actual updateHint widgets on API21,
API24 and API28. It covers Notifications, ContactBook, long Unicode, a real app
name beginning Open, a missing app, built-in names, unchanged Settings summary,
unchanged preference snapshots and launch intent, and unchanged controls. Unicode
ellipsis uses native API28 font metrics; legacy text shadows are not fit evidence.
