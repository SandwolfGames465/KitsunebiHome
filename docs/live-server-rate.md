# Learned server-rate sampling

## Confirmed source errors

Before this fix TuneInHold dropped the first counter value as a baseline, but divided later byte deltas by time since tune start. For example, a baseline arriving 8 seconds after tune followed by 1 MB in one second was recorded over nine seconds. The timer also repeatedly sampled the same cached asynchronous snapshot with new main-thread timestamps. A counter reset retained earlier bytes and elapsed time. These can distort the estimate independently of number formatting.

The worker now timestamps successful VLC stats acquisition with elapsedRealtime. Only accepted snapshots for the active generation, outside pending tune/pause/error/offline and while the startup hold is active, feed the sampler. The periodic buffer tick remains a decision timer, not a counter sampler. Time before the first valid observation and main-thread delivery delay are not part of the measurement. Equal/out-of-order timestamps, negative counters and observations preceding the tune are ignored. A counter decrease, including unsigned wrap, clears the window and establishes a new baseline rather than adding an enormous delta or retaining old bytes. A subsequent independently timed observation is required. User pause/resume also clears the window and sets a monotonic acquisition-time boundary so delayed pre-resume snapshots cannot reintroduce the pause gap. Startup hold deadlines are not restarted.

Host keys use s2 plus the existing hashed host, so old diluted estimates cannot keep pulling new values down. Channel keys, channel history, explicit settings and URL privacy are unchanged. Old host entries are no longer read and remain subject to existing bounded pruning. Invalid nonpositive/nonfinite/out-of-range samples cannot create or refresh entries. Existing conservative EWMA, expiry and bounds are otherwise unchanged.

## What this number means

The display retains the Server speed row but identifies a value as learned input. It is observed access/input byte delivery during the startup hold, not a speed test, server capacity, demux bitrate, actual queue depth, or adaptive HTTP throughput. The first frame may release the hold before two usable observations exist; that tune cannot create a rate. Zero or missing evidence remains Unavailable. Tiny positive evidence is not rounded to 0.00 and is not replaced with an invented minimum.

Sampling is intentionally not extended into 30 seconds of normal playback. VLC can throttle reads after cache fill; an average then may merely reflect stream consumption. No demux counter is substituted to make the number appear faster. Existing per-host history is a heuristic and can vary across networks, channels and access modules. The startup controller uses it only as an early conservative cap, never to inflate fresh observed delivery.

The changes establish concrete source-level underestimation and freshness fixes. They do not establish why the reported device had a particular tiny value. Without that tune's timestamped input stats and access-module evidence, an adaptive path reporting little/no relevant access traffic remains a separate possible limitation. A true network/server-capacity measurement would require appropriate transfer instrumentation, not relabeling public VLC counters.

## Evidence and limits

Focused deterministic cases exercise delayed baselines/publication, duplicate and out-of-order timestamps, real idle intervals, counter reset/wrap, missing timestamps/counters, tiny positive rates, host-version invalidation, preservation of channel/settings data, invalid-write rejection and actual Activity snapshot generation/pending/pause/release gates. The existing pure hold suite remains applicable. These are controlled tests, not physical-device or actual-server measurements.

Upstream reference for distinct public read/demux counters: https://github.com/videolan/vlc-3.0/blob/master/lib/media.c . Adaptive HTTP uses its own transfer observer in upstream implementation; this is reference context, not proof of the exact bundled native binary or the device's access module. Pinned native libraries are not modified.
