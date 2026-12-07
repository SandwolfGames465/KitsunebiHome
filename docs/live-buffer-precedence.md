Explicit Live TV buffer precedence
==================================
An existing liveCacheMs preference is an explicit choice, including 7500.
Every channel tune starts at that setting, even if an older learned target is larger.
Without an explicit preference, the existing default/learned policy is retained.
Post-start stalls still raise this tune's target, as the settings dialog already promises.
A later tune again respects the explicit setting. No history is erased.

Signal Info now identifies the target as setting, default, learned, or auto-raised.
The separate player info text no longer calls repeated increases a one-time change.
Server speed is learned from acquisition-period byte throughput, not a speed test.
Positive values below 625 bytes/second previously formatted to 0.00 Mbps.
They now show <0.01 Mbps. Missing/zero learned server rate stays Unavailable.
This explains a source-proven rounding path, not the unknown actual device sample.
No native decoder or codec-selection behavior is changed in this item.
