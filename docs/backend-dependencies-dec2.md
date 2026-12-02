Backend dependency delta, December 2

Pinned libsu core 6.0.0, Apache 2.0, John topjohnwu Wu. No service/io/nio modules.
Pinned Shizuku API/provider/shared/aidl 13.1.5, MIT, Rikka.
Full licenses are packaged under assets/licenses. About-screen aggregation remains a separate release gate.

Actual downloaded AAR manifest inventory:
libsu core minSdk 19; no permissions or components.
Shizuku api minSdk 24; no permissions or components.
Shizuku aidl/shared minSdk 23; no permissions or components.
Shizuku provider minSdk 23; requests moe.shizuku.manager.permission.API_V23 and declares application metadata moe.shizuku.client.V3_SUPPORT=true. No provider component is automatically declared by its AAR.

The custom pipeline does not merge manifests. This dependency-only commit adds no app permissions/components/metadata. A later provider integration must explicitly copy the upstream permission/metadata and protect the exported provider with INTERACT_ACROSS_USERS_FULL. Provider initialization must disable automatic Sui before super.onCreate. Never initialize libsu or request permission during construction or detection.

API 21 remains the application baseline. libsu core declares 19. Shizuku 13.1.5 is NOT API21 compatible; isolate every Shizuku reference behind API24-gated classes and disable its provider on older releases. A successful Java compile is not API21 runtime verification. The pinned modern backend is unavailable below 24, not silently substituted with su/ADB or an unsupported override.

Docs consulted: chub searches libsu and Shizuku yielded no relevant entries. Official upstream README, libsu 6.0.0 Shell.java and BuilderImpl.java, and published Shizuku 13.1.5 sources/POMs/manifests were inspected instead.
https://github.com/topjohnwu/libsu
https://github.com/RikkaApps/Shizuku-API
libsu default Builder falls back to sh. Use setCommands("su") plus isRoot verification for an explicit root-only session, never the global main shell.
Dependencies and extracted classes are independently SHA256 pinned by tools/bootstrap-privileged-runtime.sh. Existing androidx annotation runtime satisfies transitive annotations.
