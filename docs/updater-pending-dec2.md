Downloaded update review queue

Normal-mode update passes retain verified candidates in a bounded private durable queue rather than launching Android's installer automatically. Each app row offers explicit Android installer review. Before handoff, installed package/version/current signer trust, source revision and candidate size/hash are checked again. Queue ownership is independent from install and permission-batch reservations. Unknown installer completion remains pinned by the existing durable barrier. Shizuku silent installation is not implemented by this slice.

Validation

Production javac and D8 min API21 passed. Exact-tree full icon/framework run permission-batch-full-a831d383-4156-49bf-9745-0c16efd90b4d passed all 45 expected classes, 548 tests, zero failures/errors and three skips. Source hashes, expected inventory and exit receipt validated. Dedicated updater run pending-dedicated-3733dc8c-5059-4cd4-9188-71380e1379cb passed installer 103 tests (API21/28/34), orchestration 63 tests (API21/28/34) and settings 16 tests. Old installer fixtures now explicitly model already-onboarded installations; orchestration also names its configured reboot backend, as real setup now requires a known owner. No production relaxation was made for fixtures.

No APK, push, release, tag or physical-device validation.
