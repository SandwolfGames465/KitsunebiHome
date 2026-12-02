# Landscape side dock

In landscape the app uses a horizontal shell (owns system insets) holding the content column and a full-height dock host. The dock lives only on Home and keeps the saved dock order, top to bottom (row 1 slots, then row 2). Portrait is unchanged: bottom dock, same saved order.

Setting: Tab Management, "Landscape dock side" (Left or Right, default Right), stored as landDockSide. Changing it rebuilds the layout.

Behavior: drag hover over the dock beats pager-edge paging; edge autoscroll when the dock overflows; remote Up/Down walks saved order, Left/Right toward the grid transfers focus (gridNear skips the widget header), outward key stays. Glass is drawn by the hosted dock background and refreshed on wallpaper/system-version change.

Tests: tests/fixtures/icon_physics/SideDockRobolectricTest.java (run via tests/icon_physics_activity_test.py). The separate portrait performance test retains bottom-dock open/close coverage. SideDockPreviewRobolectricTest generates phone/tablet/TV captures under tablet.previewDir/side-dock by default; preview.dir is an optional output override.

## Validation (final)
Native previews compare 1b8caf6 against HEAD for a 320dp phone (853x480), a TV (uiMode television, 1920x1080), Onn 713 and a 476dp tablet, both dock sides. Measured first-slot bounds equal the shell top padding with no scroll, translation or focus, so there is no top clip or lighter slot. The bottom partial icon is the expected overflow scroll. Portrait bottom-dock open/close perf sampling has its own test, and landscape keeps the drag reveal test.
