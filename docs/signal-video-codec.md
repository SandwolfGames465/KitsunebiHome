Signal Info video codec comes only from a uniquely selected video ES in the accepted fresh track snapshot. It never uses dimensions, the first/only track, or cached current-video metadata to guess. Negative, missing, duplicate or cross-type duplicate IDs are unavailable. Existing worker-side selection recheck and main generation rejection remain in force.

Formatting checks the printable little-endian VLC FourCC, then codec, then originalCodec, mapping recognized video identifiers to concise labels. Unrecognized or absent identifiers remain unavailable, without exposing raw strings or credentials. Audio formatting, decoded-resolution badges and native binaries are unchanged.

Deterministic tests exercise selected IDs, ambiguity, format aliases and fallbacks, old API helpers, accepted/rejected generations and Signal Info wiring. They are not evidence from the user's actual stream or vendor ROM. Java8, D8 min21 and real Android7 host ART verification remain required before completion.
