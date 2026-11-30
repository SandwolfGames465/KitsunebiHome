AndroidX resource binding

The manual build must run `python3 tools/fix-androidx-r.py out/gen` immediately after AAPT2 link and before javac. This supplements modern AAPT2 and the unfiltered SDK 36 resource link, it does not replace either.

AAPT2 `--extra-packages` gives every package the merged styleable layout. That is not the ABI expected by precompiled AAR bytecode. In the shipped customview 1.0.0 R.txt, ColorStateListItem_alpha is index 0 and ColorStateListItem_android_alpha is index 1. RecyclerView 1.3.2 expects android_orientation at index 2. Regenerating these indices from merged resources silently changes what existing bytecode reads.

The helper reads each extracted dependency's AndroidManifest.xml and R.txt under libs/androidx/x. It writes dependency R.java files only, preserving original array slot order and index constants. Custom attributes and all other resources bind to final application R IDs. Framework attribute slots retain the dependency's original validated framework IDs. Longest array-name prefix matching supports underscores in styleable and attribute names. Empty symbol tables are valid. Missing bindings, duplicate indices, incomplete arrays, conflicting dependency packages and invalid framework IDs fail the build before any generated files are changed.

Customview 1.0 transitively exported two old private Core color names. Core 1.7 renamed ripple_material_light and secondary_text_default_material_light with the androidx_core_ prefix. Those two explicitly documented aliases bind to the corresponding current Core colors when no exact linked name exists. No other missing names are silently guessed.

Run `python3 tests/androidx_resources_test.py` for isolated fixtures. Run `python3 tests/androidx_resources_test.py /path/to/generated/java/root` to additionally copy real linked output into a temporary directory, regenerate all dependency R classes, check every original symbol and styleable attribute binding, assert the customview and RecyclerView regressions, and javac all generated R.java classes. The supplied generated directory remains unchanged.
