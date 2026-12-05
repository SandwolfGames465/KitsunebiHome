Phone portrait icon row sizing

PhoneGridRows uses the real display pixel aspect, not the usable area left after bars, tabs, search, or dock. Integer cross-products keep the inclusive boundaries exact. Below 1.89 there are four icon rows, from 1.89 up to but excluding 2.08 there are five, and 2.08 or taller has six. Landscape, compact/flip, existing tablet tiers, and TV presentation do not opt in.

The shared Apps/Home IconGrid divides its actual padded viewport among those rows. Integer pixel remainders go to the first rows so a full group exactly fills that viewport. Columns, icon sizes, label styles, and nonphone sizing are unchanged. The existing optional full-width Home widget header remains naturally sized and scrollable; it is not turned into an icon row. Folder/game uses of the same icon grid share the phone rule.

A viewport/inset change invalidates row measurement once after layout. This is necessary because scrollable child measure specs are UNSPECIFIED even when the parent viewport shrinks, so View.measure could otherwise retain the old row height. Stable IDs remain and cached cells are not recreated for this invalidation.

PhoneRowsRobolectricTest covers exact threshold edges, invalid geometry, 16:9, 18:9 and 19.5:9 real-screen anchors, actual Apps and Home row geometry, both four and five unchanged columns, fractional pixel distribution, padding/insets, a chrome-driven viewport shrink, rotation in both directions, and tablet/flip/TV exclusions. Existing compact and tablet sizing tests run alongside it. These are source/view geometry tests, not physical-device screenshots or rendering claims.
