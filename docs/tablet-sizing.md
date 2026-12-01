# Tablet sizing


Final approved rule (both orientations). Television UI mode or the television hardware feature retains existing dimensions first; optional Leanback and tvdpi are not TV. For every other device, smallestScreenWidthDp sw700 and above is always HD 10, and no physical reading can downgrade it (a credible 6-inch sw700 panel and the stock Onn sw713 are both HD 10). Below sw700 the base is phone under 476, Fire 7 for 476 to 599, HD 8 for 600 to 699. A corroborated physical diagonal may only lower that base: under 6.5 inches phone, 6.5 to under 7.5 Fire 7, 7.5 to under 9 HD 8, 9 and over HD 10. It never promotes the base. Logical density alone is never a classification shortcut, so a logical 160dpi sw800 10-inch tablet is HD 10.

Physical validity (TabletLayout.inches): Android reports xdpi/ydpi in the panel's NATURAL orientation (they do not rotate with the display), so Sample keeps natural pixel geometry and natural dpi axes: current-orientation pixels are swapped back to natural for odd rotations and dpi is never swapped. Required: finite xdpi and ydpi each 60 to 1000, axis ratio at most 1.20, diagonal 3 to 24 inches, positive pixels, and full logical short side (min pixels x 160 / densityDpi) within max(8dp, 2%) of sw from below. On API 23+ the active Display.Mode physical size, normalised to natural, must equal real metrics, otherwise fall back. API 21/22 have no Display.Mode: only a regular Activity on the default display, not multi-window, with real short side at least 90% of the sw-implied size. Each sample is two identical reads (display, mode, rotation, geometry), else discarded. The Tracker records only credible samples, keyed by display, mode id, mode and natural geometry; it discards metrics when samples for the same mode disagree by over 5% on natural axes or diagonal, or when xdpi/ydpi track a density change with the same mode (logical DPI echo, sticky). Invalid samples never poison later valid ones. Any invalid or missing reading falls back to the sw base. MainActivity registers a DisplayListener (removed in onDestroy), coalesced on the main thread; it rebuilds only when the computed layout actually differs, ignoring other displays and unchanged callbacks. Configuration changes also re-run classification.

## Explicit selected dimensions

| Profile | Portrait columns | Icon | Minimum grid row pitch | Labels | Search slot | Tab text |
| --- | --- | --- | --- | --- | --- | --- |
| Fire 7 small/low DPI | 5 | 72dp | 140dp | 16sp | 48dp | 16sp |
| HD 8 | 5 | 72dp | 128dp | 15sp | 40dp | 18sp |
| HD 10 | 5 | 64dp | 132dp | 16sp | 40dp | 18sp |

Landscape uses eight grid columns and the same icon, label and row dimensions as portrait. Landscape search and tab headers retain their existing sizes; only portrait uses the search and tab values above. Portrait tablet tabs have 18dp horizontal and 10dp vertical padding. Labels retain one-line end ellipsis; grid rows center their contents and may grow with font scaling rather than clip text. Dock/recents icons and labels use the tablet sizing, but do not inherit the tall grid row minimum. Folder labels use the same sizing and ellipsis. Search/menu buttons and outer inset behavior are otherwise unchanged.

The dimensions are explicit approximations chosen from the approved reference report, not claims of pixel-exact Fire OS duplication. Base small-tablet dimensions live in values-sw476dp, HD 8 overrides in values-sw600dp and HD 10 overrides in values-sw700dp. Named low-DPI dimensions remain separate and take precedence at every eligible smallest width. All reads are behind the runtime gate, so qualifiers cannot change TV or phone layouts by themselves. Landscape column count is the integer override in values-sw476dp-land.

## Required boundary behavior

sw475 retains phone dimensions. sw476 to sw599 is Fire 7, sw600 to sw699 HD 8, sw700, sw713 and sw800 always HD 10 at every logical density including 160, 180 and 213dpi. Physical readings only lower tiers below sw700. The confirmed HD 8 reference is sw600 at about 213 logical dpi.

Phones, including sw320 and the sw411 J7, and every TV layout retain their old geometry. Phone landscape is unchanged in this sizing commit. No optional phone fit work, gesture animation workaround, or overlap fix is included. The newly authorized shared right-edge landscape dock is separate work after this sizing commit.

## Verification and previews

The activity harness compiles production qualified resources into a temporary resource-only archive and generates its test R class. It does not build/sign an application APK. Set AAPT2 and ANDROID_JAR when using an installed SDK instead of the repo tools.

Run `python3 tests/icon_physics_activity_test.py` for the activity suites. Set TABLET_PREVIEW_DIR to retain matched before/after native Skia PNGs. TabletSizingRobolectricTest exercises classification and real resource resolution on API 21 and 30, including configuration changes, retained-Home invalidation, TV precedence and unchanged phone/TV sizes. TabletPreviewRobolectricTest checks real grid row geometry, contained label bounds at default and 1.3 font scale, conventional modeled insets, and pixel-identical before/after renders for excluded phone/TV configurations.

Preview pairs use identical fixture apps, names, icons, window sizes and modeled status/navigation insets. They cover small-tablet sw476/213dpi at 634x1067, Fire 7 sw600/160dpi at 600x1024, HD 8 sw600/213dpi at 800x1280, stock Onn sw713/180dpi at 800x1280, and HD 10 sw800/240dpi at 1200x1920. Before disables only the new tablet profile and therefore draws the prior sizing branch. Long labels intentionally ellipsize; partially visible last scroll rows are expected. These are native software Android hierarchy renders, not hardware screenshots or system-compositor/gesture tests.

## Landscape reference evidence and inference

`/home/kit/fire-refs/fireos7-home.jpg` is an 825x516 landscape screenshot with eight actual app-grid columns, three complete rows and a partly visible next row. This is the column-count evidence. `/home/kit/fire-refs/fireos7-library.jpg` is a 1920x1200 Library screenshot with nine-item horizontal shelves, not a multi-row Home app grid; its shelf count was not used as a grid-column target. The 2018 Fire OS 6 landscape reference was unavailable. Applying eight columns across all three tablet tiers is therefore a deliberate inference from the Fire OS 7 Home reference, not a claim of verified OS 6/Fire 7/HD 10 grid counts.

Matched landscape preview pairs cover small-tablet sw476/213dpi at 634x1067, Fire 7 sw600/160dpi at 1024x600, HD 8 sw600/213dpi at 1280x800, stock Onn sw713/180dpi at 1280x800, and a sw836 Samsung-class fixture at 2000x1254 with illustrative 240dpi logical density. The last render is a sizing fixture, not a claim about the user's Samsung panel or actual density. Apps and Home are both rendered, including a real full-width header and five populated dock slots. The sparse four-favorite Home fixture is intentionally not padded with invented apps. Widget, grid and dock bounds are checked. The bottom dock stays structurally unchanged in this commit; the separately authorized right-side dock will replace it consistently on landscape phones/tablets/TVs.
