# Icon load scheduling

Metadata scans and pin labels stay on launcher-apps. Resource/icon decode runs on a separate single launcher-icons lane. Its priority queue prefers attached, shown, globally visible subscribers, with FIFO ordering inside each priority. Rebinding, attachment/layout and RecyclerView scrolling refresh priorities. A native decode already in progress is not forcibly interrupted.

The main thread alone owns subscribers and jobs. Keys coalesce all consumers, including repeated binds of the same ImageView. Rebind/recycle/detach removes the old subscriber. The last subscriber cancels/removes queued work; an active cancelled decode discards its result. Reattachment requests again. Weak references prevent queued icons retaining cells. Generation and exact-job identity prevent late results clearing/replacing a new job or entering memory. Existing bounded RAM and no-upscale rendering are unchanged. No disk layer in this commit.

Controlled scheduler tests cover visible-before-offscreen plus first publication while tail blocked, bidirectional metadata isolation, last/shared subscribers, queued and running cancellation, same-key replacement, dedup, real attachment/detachment, recycle, resize, generation and close. API21/24/28 fixtures are simulations, not phone timings. Existing activity fixture drains now explicitly await both lanes, without weakening assertions.
