---
description: "Phase 0 step 0: repo skeleton, toolchain, secrets plumbing, harness shell"
agent: build
---

Mode: build agent. Execute directly; do not write a plan and wait.

**Read first:** `AGENTS.md`, `docs/PRD_v2.md` §0–§5, §14.

**Do**
1. Check the environment (JDK 17+, Android SDK, `git`, `bash`, `cmake`, `php`, `perl`, `gperf`, ability to install NDK r28+). Record findings in `docs/DECISIONS_LOG.md`. If the host is Windows, note in `docs/HUMAN_TASKS.md` that TDLib must be built in WSL2 or with the official Dockerfile.
2. Create the Gradle multi-module project (Kotlin DSL, version catalog `gradle/libs.versions.toml`, latest **stable** versions, KSP, Hilt, Room, WorkManager, Compose BOM, coroutines). Modules: `:app`, `:core:model` (pure Kotlin/JVM: enums, reducers, `Clock`, error types), `:core:database`, `:core:backup`, `:core:media`, `:provider:telegram`, `:provider:fake`. Package base `com.example.gallerypoc` (placeholder, PRD D-03). `minSdk = 29`, `targetSdk = 36`, `compileSdk` as the dependencies require.
3. Dependency direction: `:app` → all; `:core:database` → `:core:model`; `:core:backup` → `:core:model`, `:core:database`; `:core:media` → `:core:model`, `:core:database`; providers → `:core:backup`, `:core:model`. No cycles.
4. Secrets & APK splits: read `TG_API_ID` / `TG_API_HASH` from `local.properties` or environment variables into `BuildConfig` (empty defaults so PR/debug builds work without them). Configure `splits { abi { enable true; reset(); include("arm64-v8a", "armeabi-v7a", "x86_64"); universalApk true } }` (debug) so `assembleDebug` outputs installable `arm64-v8a` and universal APKs. Add `local.properties.example`, `.gitignore` (including `local.properties`, `third_party/*.so`, `third_party/tdlib/`, `*.keystore`, while keeping `third_party/tdlib.pin` tracked).
5. Create `docs/DECISIONS_LOG.md`, `docs/HUMAN_TASKS.md` (H-1 api_id/hash, H-2 test-DC account, H-3 ToS inquiry sent, H-4 name/trademark clearance, H-5 emulator or device for kill tests), `RELEASE_GATES.md` and `release-gates.properties` containing `telegram_tos_written_approval=false`.
6. `:app`: single-activity Compose harness showing app name, build type, and placeholders for later panels. Hilt wired.

**Verify:** `./gradlew assembleDebug testDebugUnitTest`; if an emulator is connected, `./gradlew installDebug` and confirm the screen renders.

**Done when:** the project builds from a clean checkout, module graph matches PRD §4.2 (+ `:core:model`), docs exist, no secrets are committed.

**Commit:** `chore: bootstrap multi-module project and docs`
