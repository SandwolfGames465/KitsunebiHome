The temporary performance-test build captures full libVLC callback records only during performance-report consent. Production builds have neither the endpoint resource nor the native full-capture implementation. There are no player frame callbacks.

A player-owned worker drains a fixed 128-record native RAM queue every 150 ms. Each callback is capped at 8192 bytes. Oversized records are omitted entirely. Contention and overflow are counted in explicit omission records. This is bounded capture, not a guarantee of lossless logging during bursts.

Before persistence, complete URIs, HTTP request targets, domains, host/port pairs and IPv4/IPv6 addresses become [url]. Percent-encoded and JSON slash-escaped forms are matched without decoding retained text. Over-encoded records are omitted. Password/token/key assignments and header values are redacted. Ambiguous header continuations from the same module are redacted, but other modules do not inherit that state. Tune names and IDs appear only in redacted section headers.

Chunks seal at 6,000,000 UTF-8 bytes plus at most one bounded record. Bodies including metadata must stay strictly below 16,000,000 bytes. The normal performance report keeps its 5,000,000-byte cap and cadence. Chunk headers carry model, session start (UTC epoch), writer UUID and sequence; records carry monotonic timestamps.

The private spool fsyncs and atomically renames sanitized chunks before clearing RAM. It retains two chunks and drops the oldest non-in-flight chunk, noting cumulative loss. Modification time orders files across player restarts; names break timestamp ties. Failed or uncertain requests retry the identical body and sequence. The receiver must deduplicate by session/writer/sequence. This is at-least-once delivery, not exactly-once. A crash can lose an unsealed RAM tail.

Consent off or expiry stops native capture, seals the tail and permits a 32-second final upload window. Individual request deadlines fit that window; the spool is then cleared. An inactive player's parked spool expires at the original collection deadline. Stale same-session configuration cannot reactivate a stopped session. A new unrelated consent session prunes older files.

Lifecycle markers cover tune, Opening, buffering transitions, Stopped, EndReached, EncounteredError, silent retune and subscription-card presentation. They do not establish playback or caption-stutter causation.
