# Phase 0 Exit Report — Project GalleryVault

**Date:** 2026-12-14  
**Repository:** `https://github.com/arlina2410-hub/gallery-vault`  
**Branch / Verified Commit:** `main` @ `1eb83a1` (handoff baseline: `8ded00b`, local checkpoint `74e2a56`)  
**Phase 0 Exit Status:** **NOT COMPLETE — GATED ON LIVE TDLIB BUILD, DEVICE RUNS, AND HUMAN CREDENTIALS**

---

## 1. Phase 0 Step Status (P0-00 through P0-11)

| Step | Title | Classification | Summary |
|---|---|---|---|
| **P0-00** | Bootstrap | **COMPLETE** | 7-module Gradle Kotlin DSL project (`:app`, `:core:model`, `:core:database`, `:core:backup`, `:core:media`, `:provider:telegram`, `:provider:fake`), `libs.versions.toml`, ABI splits, `BuildConfig` secret plumbing, baseline docs. |
| **P0-01** | TDLib build & integration | **PARTIALLY COMPLETE** | `third_party/tdlib.pin`, `tools/build-tdlib.sh`, `tools/check-16kb.sh`, `docs/tdlib/td_api.tl`, `.github/workflows/build-apk.yml`, and `TdClientHost.tdlibVersion()` exist. Blocked locally by Windows host lacking Linux TDLib toolchain (`libtdjni.so` absent; local builds use git-ignored Java stubs), and GitHub Actions run `49268165439` failed in `Validate cache or build TDLib`. |
| **P0-02** | Model & state machines | **COMPLETE** | Pure Kotlin enums, `Clock`, `LegalTransitions` (PRD §7.1/§7.2), `BackupReducer`/`RestoreReducer`, `ErrorClassifier` (§8.4), `RetryPolicy`, `SizeLimits`. All 34 JVM unit tests pass. |
| **P0-03** | Database | **COMPLETE** | Room WAL DB (`GalleryDatabase` v1, exported `1.json`), all 7 tables, DAOs, `BackupTransactions`, `RestoreTransactions`, `RoomBackupTargetRegistrar`. All 32 Robolectric DB tests pass. |
| **P0-04** | Provider seams | **COMPLETE** | `BackupStorageProvider`, `ReconciliationSource`, `TdGateway`, `FakeTdGateway`, `FaultInjectingTdGateway`, `FaultInjector` (debug vs. release no-op), `ObjectCodec`/`IdentityCodec`, `CaptionV1Codec`, `ThumbnailStrategy`, `FakeBackupProvider`, `ProviderContractTest`, `verifyNoTdlibImports`. |
| **P0-05** | Telegram auth & session | **PARTIALLY COMPLETE** | `TdClientHost`, `TdAuthStateMapper`, `TdApiAuthStage`, `TdDatabaseKeyStore` (Android Keystore AES-256-GCM), `RoomBackupTargetRegistrar` (including `AUTH_REQUIRED -> QUEUED` on same-account re-auth), harness auth UI & test-DC toggle implemented. Live T0-2 and on-device Keystore test blocked by H-1, H-2, H-5, H-6. |
| **P0-06** | Staging, hashing, thumbnails | **PARTIALLY COMPLETE** | `StreamingSha256`, `StagingManager`, `ThumbnailGenerator`, `PickedMediaEnqueuer`, `MediaUploadStager` (marks `local_media` `MODIFIED` on `SourceChanged`). 19 JVM tests pass; 7 instrumented tests in `:core:media` are compiled in source only (no device attached, H-5). |
| **P0-07** | Upload engine & Telegram uploader | **PARTIALLY COMPLETE** | `UploadEngine`, `TelegramBackupStorageProvider.upload`, `TdClientHost.send`, `ErrorClassifier` & `FaultInjector` wiring, `QueuePanel`/`FaultPanel` implemented and verified against `FakeBackupProvider` / `FakeTdGateway`. Live T0-3, T0-6 and `TelegramUploadInstrumentedTest` blocked by H-1, H-2, H-5, H-6. |
| **P0-08** | Reconciler & kill tests | **PARTIALLY COMPLETE** | `StartupRecovery` (including stranded `STAGING -> QUEUED` recovery), `TdGatewayReconciliationSource`, `DebugStateDump`, `tools/kill-loop.sh`, and 26 unit tests (`StartupRecoveryTest` + `TdGatewayReconciliationSourceTest`) pass. Live T0-4, T0-5, T0-8 blocked by H-1, H-2, H-5, H-6. |
| **P0-09** | Remote index & restore | **PARTIALLY COMPLETE** | `RemoteIndexScanner`, `RestoreEngine`, `RestoreTransactions`, `AppPrivateRestoreSink`, `exists()` batching, cloud thumbnails, wipe harness, `tools/verify-index-restore.sh`, and unit tests pass. Live T0-7(a)/(b) blocked by H-1, H-2, H-5, H-6 / H-10. |
| **P0-10** | Release gate & human docs | **COMPLETE** | `:app:verifyReleaseGates` wired to release tasks, `.github/workflows/release-apk.yml`, `RELEASE_GATES.md`, `release-gates.properties` (`telegram_tos_written_approval=false`), `docs/telegram-tos-inquiry.md`, `docs/HUMAN_TASKS.md`. Negative & positive gate proofs observed. Human actions H-3/H-4/H-9 remain open. |
| **P0-11** | Exit report | **COMPLETE** | `docs/phase0-report.md` and `docs/tdlib-notes.md` updated with verified results and honest gaps; no features added. |

---

## 2. Phase 0 Acceptance Criteria (T0-1 … T0-11)

| Test | Status | Evidence (Command, Result, Date) | Next Action & Owner |
|---|---|---|---|
| **T0-1 Build** | **BLOCKED (environment / CI fail)** | `third_party/tdlib.pin` pins TDLib `v1.8.71` (`b04fce43724cbbe58646f8a1966bb8fc9c3c2a6d`), NDK `28.2.13676358`, OpenSSL `openssl-3.5.10`. Local `third_party/tdlib/libs/` has no `libtdjni.so` (only compile stubs in `java/`). `.\gradlew.bat --no-daemon assembleDebug` built 4 debug APKs (`app-arm64-v8a-debug.apk`, `app-armeabi-v7a-debug.apk`, `app-x86_64-debug.apk`, `app-universal-debug.apk`) on 2026-12-14 without native `.so`s. GitHub Actions run `49268165439` failed in `Validate cache or build TDLib` (2026-12-14). `tools/check-16kb.sh` not run. | **Owner / Dev:** Inspect GitHub Actions job `151579219587` log line 2795 (requires repo admin access) and run `tools/build-tdlib.sh` + `tools/check-16kb.sh` on Linux/WSL2 (H-6), then verify version display on device (H-5). |
| **T0-2 Auth** | **PASS (fakes only, live pending)** | `TdAuthStateMapperTest` (3/3), `FakeTdGatewayAuthFlowTest` (3/3), `TdlibDirectoriesTest` (1/1), `RoomBackupTargetRegistrarTest` (4/4, including `AUTH_REQUIRED -> QUEUED` re-auth) passed on 2026-12-14 via `.\gradlew.bat --no-daemon assembleDebug testDebugUnitTest`. `TdDatabaseKeyStoreTest` (2 instrumented tests) is compiled in source, not executed (no device). Live test-DC sign-in not run. | **Human (H-1, H-2, H-5) + Dev (H-6):** Provide `TG_API_ID`/`TG_API_HASH`, test-DC account, native TDLib build, and device; run Live T0-2 checklist in `docs/HUMAN_TASKS.md` + `:provider:telegram:connectedDebugAndroidTest`. |
| **T0-3 Upload** | **PASS (fakes only, live pending)** | `UploadEngineTest` (7/7), `TelegramBackupStorageProviderTest` (5/5), `CaptionV1CodecTest` (11/11), `StagingManagerTest` (11/11), `StreamingSha256Test` (4/4), `JpegSizeFitterTest` (4/4) passed on 2026-12-14. `TelegramUploadInstrumentedTest` and `:core:media` instrumented tests (7 tests) compiled only, not executed. Live JPEG + video upload to test-DC Saved Messages not run. | **Human (H-1, H-2, H-5) + Dev (H-6):** Run Live T0-3 checklist in `docs/HUMAN_TASKS.md` and `connectedDebugAndroidTest` once TDLib `.so`, credentials, and device exist. |
| **T0-4 Crash after send (10×)** | **PASS (fakes only, live pending)** | `StartupRecoveryTest` (13/13) and `BackupTransactionsTest` (16/16) passed on 2026-12-14; `DebugStateDump`, `DebugDumpReceiver`, and `tools/kill-loop.sh` implemented. Live 10-iteration kill loop not run. | **Human (H-1, H-2, H-5) + Dev (H-6):** Run `tools/kill-loop.sh` (10 iterations) against test DC with TDLib debug APK. |
| **T0-5 Other kill points** | **PASS (fakes only, live pending)** | `FaultInjectorTest` (8/8), `FaultInjectingTdGatewayTest` (4/4), `StartupRecoveryTest` (13/13, including kill during `STAGING`), and `RestoreEngineTest` (`during-download fault leaves no staging file`) passed on 2026-12-14. `GalleryVaultApp` wires `faultInjector` to both `UploadEngine` and `RestoreEngine`. Live `--all-faults` kill loop not run. | **Human (H-1, H-2, H-5) + Dev (H-6):** Run `tools/kill-loop.sh --all-faults` against test DC and record each point in `docs/tdlib-notes.md`. |
| **T0-6 Rate limit** | **PASS (fakes only, live pending)** | `ErrorClassifierTest` (22/22) and `UploadEngineTest > FLOOD_WAIT persists next_retry_at_ms and resumes after the window` passed on 2026-12-14 (`60 s` wait + `0–10 %` jitter capped at `30 s` via `FakeClock`). `MainActivity` `FaultPanel` defaults to `AFTER_BEGIN_UPLOAD_BEFORE_SEND:EMIT_ERROR:FLOOD_WAIT_5`. Live harness fault-injection run not executed on device. | **Human (H-5) + Dev (H-6):** Verify injected `FLOOD_WAIT` flow in harness UI on device/emulator with TDLib build. |
| **T0-7 Rebuild + restore** | **PASS (fakes only, live pending)** | `RemoteIndexScannerTest` (6/6), `RemoteIndexAndObserversTest` (5/5), `TelegramBackupStorageProviderTest` (5/5, including batched `exists` <= 100), and `RestoreEngineTest` (3/3, including SHA-256 mismatch rejection & retry) passed on 2026-12-14. `tools/verify-index-restore.sh` exists. Live T0-7(a) and human-assisted T0-7(b) not run. | **Human (H-1, H-2, H-5, H-10) + Dev (H-6):** Run `tools/verify-index-restore.sh` and `docs/HUMAN_TASKS.md` T0-7(a)/(b) checklists on test DC. |
| **T0-8 TDLib pending-send experiment** | **PASS (fakes only, live pending)** | `TdGatewayReconciliationSourceTest` (13/13) and `StartupRecoveryTest` (13/13) verify both adopt-pending and delete-failed/dropped-send branches using `FakeTdGateway.simulateRestart()`. Live pinned TDLib `1.8.71` behaviour under process kill (with and without network) not yet observed. | **Human (H-1, H-2, H-5) + Dev (H-6):** Run Live T0-8 checklist in `docs/HUMAN_TASKS.md` and record observed `getChatHistory(onlyLocal=true)` state in `docs/tdlib-notes.md`. |
| **T0-9 Reducers & classifier** | **PASS** | `.\gradlew.bat --no-daemon assembleDebug testDebugUnitTest --console=plain` on 2026-12-14: `LegalTransitionsTest` (6/6 — full 17×17 backup matrix + 9×9 restore matrix), `ErrorClassifierTest` (22/22), `ClockTest` (3/3), `SizeLimitsTest` (3/3) all passed. `:core:backup:verifyNoTdlibImports` passed. | None. |
| **T0-10 Release guard** | **PASS** | On `1eb83a1` (2026-12-14): `.\gradlew.bat --no-daemon :app:verifyReleaseGates --console=plain` **FAILED** (exit code 1) with `telegram_tos_written_approval=false`, printing the `RELEASE_GATES.md` / `docs/telegram-tos-inquiry.md` error. In temporary worktree `%TEMP%\gv-gate-proof` with flag `true`, `:app:verifyReleaseGates` **PASSED** (`BUILD SUCCESSFUL in 1m 55s`, exit code 0), then worktree was removed; repo flag stays `false`. Note: full `assembleRelease` was not run in the worktree (`.github/workflows/release-apk.yml` enforces both `:app:verifyReleaseGates` and `:app:assembleRelease`). | None for Phase 0 guard verification (keep `telegram_tos_written_approval=false` until G-1..G-10 complete). |
| **T0-11 Human gates** | **PASS** | `docs/telegram-tos-inquiry.md`, `RELEASE_GATES.md` (G-1..G-10 + other gates), `release-gates.properties` (`false`), and `docs/HUMAN_TASKS.md` (H-1..H-10 + live checklists) exist, are accurate, and contain zero secrets. | **Human (owner):** Execute H-1, H-2, H-3 (send ToS inquiry), H-4 (naming/trademark), H-5, H-9. |

---

## 3. Implemented Functionality & Relevant Source Files

- **`:core:model`** — Pure Kotlin state machines, transition tables, reducers, error classifier, retry policy, size limits, injected `Clock`, `UploadStager` seam:
  - `core/model/src/main/kotlin/com/example/gallerypoc/core/model/{BackupState,RestoreState,ModelEnums,LegalTransitions,StateReducer,ProviderError,ErrorClassifier,RetryPolicy,SizeLimits,Clock,RemoteIndex,UploadStager,BackupTargetRegistrar}.kt`
- **`:core:database`** — Room database (WAL), schema export (`core/database/schemas/com.example.gallerypoc.core.database.GalleryDatabase/1.json`), 7 entities/DAOs, `@Transaction` coordinators (`BackupTransactions`, `RestoreTransactions`, `RoomBackupTargetRegistrar`):
  - `core/database/src/main/kotlin/com/example/gallerypoc/core/database/{GalleryDatabase,Converters,BackupTransactions,RestoreTransactions,RoomBackupTargetRegistrar,SyncCheckpointKeys}.kt`
  - `core/database/src/main/kotlin/com/example/gallerypoc/core/database/dao/*.kt` and `entity/*.kt`
- **`:core:media`** — Streaming 64 KiB SHA-256, `StagingManager` (free-space preflight + before/after snapshot validation + orphan sweep), `ThumbnailGenerator` (<= 320 px, <= 200 KB JPEG, EXIF/video rotation), `MediaUploadStager`, `PickedMediaEnqueuer`:
  - `core/media/src/main/kotlin/com/example/gallerypoc/core/media/{StreamingSha256,StagingManager,ThumbnailGenerator,MediaUploadStager,PickedMediaEnqueuer}.kt`
- **`:core:backup`** — Provider-neutral `BackupStorageProvider`, `ReconciliationSource`, `ObjectCodec`/`IdentityCodec`, `CaptionV1Codec`, `ThumbnailStrategy`, `UploadEngine` (concurrency 2 or 1 on low RAM, > 512 MiB mutex, write-ahead `beginUpload`, idempotent `commitAck`, pause/pause-now), `StartupRecovery`, `RestoreEngine` + `AppPrivateRestoreSink`, debug-only `FaultInjector` (release no-op), `ProviderContractTest`, Gradle `verifyNoTdlibImports` guard:
  - `core/backup/src/main/kotlin/com/example/gallerypoc/core/backup/provider/{BackupStorageProvider,ProviderTypes,ReconciliationSource,ThumbnailStrategy}.kt`
  - `core/backup/src/main/kotlin/com/example/gallerypoc/core/backup/codec/{CaptionV1Codec,ObjectCodec}.kt`
  - `core/backup/src/main/kotlin/com/example/gallerypoc/core/backup/upload/UploadEngine.kt`
  - `core/backup/src/main/kotlin/com/example/gallerypoc/core/backup/recovery/StartupRecovery.kt`
  - `core/backup/src/main/kotlin/com/example/gallerypoc/core/backup/restore/{RestoreEngine,RestoreSink}.kt`
  - `core/backup/src/{debug,release}/kotlin/com/example/gallerypoc/core/backup/fault/FaultInjector.kt`
  - `core/backup/src/testFixtures/kotlin/com/example/gallerypoc/core/backup/contract/ProviderContractTest.kt`
- **`:provider:fake`** — In-memory scriptable `FakeBackupProvider` + `FakeProviderContractTest`.
- **`:provider:telegram`** — Single-process `TdClientHost`, `TdGateway` (+ `FakeTdGateway`, `FaultInjectingTdGateway`), `TdAuthStateMapper`, `TdApiAuthStage`, `TdDatabaseKeyStore`, `TelegramBackupStorageProvider`, `RemoteIndexScanner`, `TdGatewayReconciliationSource`:
  - `provider/telegram/src/main/kotlin/com/example/gallerypoc/provider/telegram/*.kt`
- **`:app`** — `GalleryVaultApp` (Hilt, Room, `TdClientHost`, `UploadEngine`, `RestoreEngine`, startup recovery mutex, wipe controls), `MainActivity` Compose harness, debug receivers (`DebugFaultReceiver`, `DebugDumpReceiver`), `:app:verifyReleaseGates`:
  - `app/src/main/kotlin/com/example/gallerypoc/{GalleryVaultApp,MainActivity}.kt`
  - `app/src/debug/kotlin/com/example/gallerypoc/debug/{DebugFaultEntryPoint,DebugStateDump}.kt`
  - `app/build.gradle.kts`
- **Tooling & Workflows:**
  - `tools/{build-tdlib.sh,check-16kb.sh,kill-loop.sh,verify-index-restore.sh}`
  - `.github/workflows/{build-apk.yml,release-apk.yml}`

---

## 4. Test Commands and Actual Results

### 4.1 `.\gradlew.bat --no-daemon assembleDebug testDebugUnitTest --console=plain` (2026-12-14, post-fix)

- **Result:** `BUILD SUCCESSFUL in 9m 32s` (exit code `0`; 263 tasks: 13 executed, 250 up-to-date).
- **Important caveat:** Compiled against git-ignored, schema-matched Java stubs in `third_party/tdlib/java/org/drinkless/tdlib/{Client,TdApi}.java`; native `libtdjni.so` libraries are absent locally (H-6). APKs were compiled only and **not** installed or executed on a device.
- **Boundary check:** `:core:backup:verifyNoTdlibImports` **PASSED**.
- **JVM unit tests (177 executed, 177 passed, 0 skipped, 0 failed, 0 errors):**

| Module | Test Suites & Counts | Result |
|---|---|---|
| `:core:model` | `ClockTest` (3), `ErrorClassifierTest` (22), `LegalTransitionsTest` (6), `SizeLimitsTest` (3) | **34 / 34 passed** |
| `:core:backup` | `CaptionV1CodecTest` (11), `IdentityCodecTest` (1), `FaultInjectorTest` (8), `StartupRecoveryTest` (13), `RestoreEngineTest` (3), `UploadEngineTest` (7) | **43 / 43 passed** |
| `:core:database` | `BackupTransactionsTest` (16), `RemoteIndexAndObserversTest` (5), `RoomBackupTargetRegistrarTest` (4), `SchemaConstraintsTest` (7) | **32 / 32 passed** |
| `:core:media` | `JpegSizeFitterTest` (4), `StagingManagerTest` (11), `StreamingSha256Test` (4) | **19 / 19 passed** |
| `:provider:fake` | `FakeBackupProviderTest` (4), `FakeProviderContractTest` (10) | **14 / 14 passed** |
| `:provider:telegram` | `FakeTdGatewayAuthFlowTest` (3), `FaultInjectingTdGatewayTest` (4), `RemoteIndexScannerTest` (6), `TdAuthStateMapperTest` (3), `TdGatewayReconciliationSourceTest` (13), `TdlibDirectoriesTest` (1), `TelegramBackupStorageProviderTest` (5) | **35 / 35 passed** |
| `:app` | No unit test sources (`NO-SOURCE`) | **0 tests** |

### 4.2 Release Gate Verification (2026-12-14)

- **Negative check (`release-gates.properties` = `false`):** `.\gradlew.bat --no-daemon :app:verifyReleaseGates --console=plain` **FAILED** as designed (exit code `1`, `1m 45s`) pointing to `RELEASE_GATES.md` and `docs/telegram-tos-inquiry.md`.
- **Positive scratch check (`%TEMP%\gv-gate-proof` worktree with flag `true`):** `:app:verifyReleaseGates` **PASSED** (`BUILD SUCCESSFUL in 1m 55s`, exit code `0`); temporary worktree removed afterwards and repo `release-gates.properties` left `false`.

### 4.3 Tests Not Run

- **`connectedDebugAndroidTest`** (`:core:media` 7 tests: `PickedMediaEnqueuerInstrumentedTest`, `StagingManagerInstrumentedTest`, `ThumbnailGeneratorInstrumentedTest`; `:provider:telegram` 3 tests: `TdDatabaseKeyStoreTest`, `TelegramUploadInstrumentedTest`): **Not run** — no attached physical device or running emulator (H-5) and no native TDLib build (H-6).
- **`tools/check-16kb.sh`**, **`tools/kill-loop.sh`**, **`tools/verify-index-restore.sh`**, and all **live Telegram test-DC runs (T0-1..T0-8)**: **Not run** — blocked by H-1, H-2, H-5, H-6.

---

## 5. GitHub Actions Results (`8ded00b`)

- **Workflow:** `.github/workflows/build-apk.yml` (`Build debug APKs`), run [`49268165439`](https://github.com/arlina2410-hub/gallery-vault/actions/runs/49268165439), job `151579219587` (`build`), head SHA `8ded00b638a724a5e6109eca10f827d366a80a50`.
- **Timing & conclusion:** Started `2026-12-14T10:44:50Z`, completed `2026-12-14T11:55:11Z` (~70 min), conclusion: **`failure`**.
- **Step breakdown:**
  - `Set up job`, `Checkout`, `Set up JDK 17`, `Set up Android SDK`, `Install TDLib build tools`, `Cache TDLib outputs`: **success**
  - `Validate cache or build TDLib` (`10:45:18Z`–`11:55:09Z`): **failure** (`Process completed with exit code 1.` at line 2795; exact failure text could not be fetched via API because raw job logs return `403 Must have admin rights to Repository`)
  - `Unit tests and debug APKs`, `Verify debug APKs`, `Write build manifest`, `Upload debug APKs and manifest`, `Post Cache TDLib outputs`: **skipped**
- **Note:** Prior to our post-handoff fixes (`74e2a56` / `1eb83a1`), `8ded00b` also had two JUnit4 `InvalidTestClassError` failures (`RestoreEngineTest.setUp()` and `UploadEngineTest.setUp()`) locally, which would also have failed `Unit tests and debug APKs` had CI reached it. Those test failures are now fixed in `1eb83a1`.

---

## 6. Known Defects, Fixes Applied Post-Handoff, and Remaining Work

### Fixed during continuation (`74e2a56` .. `1eb83a1`)
1. `RestoreEngineTest.setUp()` and `UploadEngineTest.setUp()` returned `Long` instead of `Unit` (`InvalidTestClassError` in JUnit4) — fixed with `runBlocking<Unit>`.
2. `UploadEngineTest` had semaphore scheduling races on `maxConcurrency = 1` when two items were enqueued before `startEngine` — fixed so both `pause` and `auth loss` tests enqueue the second item after the first holds the permit.
3. `MediaUploadStager` did not mark `local_media` `MODIFIED` on `SourceChanged` (would loop on the same row) — fixed via `BackupTransactions.markLocalSourceModified`.
4. `RoomBackupTargetRegistrar` did not move `AUTH_REQUIRED` records back to `QUEUED` on same-account re-auth — fixed via `BackupTransactions.requeueAuthRequired`.
5. `BackupTransactions.startupRecovery()` ignored stranded `STAGING` records (e.g., kill at `AFTER_STAGING_BEFORE_BEGIN_UPLOAD`) — fixed to transition `STAGING -> QUEUED`.
6. `GalleryVaultApp` omitted `injector = faultInjector` when constructing `RestoreEngine` (leaving `DURING_DOWNLOAD` / `DURING_RESTORE_INSERT` unwired in debug builds) — fixed.
7. `MainActivity` `FaultPanel` prefilled `BEFORE_ACK_COMMIT:EMIT_ERROR:FLOOD_WAIT_5` (which enters `RECONCILIATION_REQUIRED` instead of `RATE_LIMITED`) — changed default to `AFTER_BEGIN_UPLOAD_BEFORE_SEND:EMIT_ERROR:FLOOD_WAIT_5`.

### Remaining / Open Defects & Technical Debt
- **CI TDLib build failure:** Run `49268165439` failed after ~70 min in `Validate cache or build TDLib` (job `151579219587`). Potential causes to check immediately in the CI log include `tools/check-16kb.sh` checking `armeabi-v7a` (a 32-bit ABI) or a build/disk error inside `tools/build-tdlib.sh` (which runs `fetch-sdk.sh` redundantly and builds 3 ABIs with `CMAKE_BUILD_PARALLEL_LEVEL=2`).
- **`last_error_code` / `last_error_message` columns:** `BackupRecordEntity` defines these columns, but `BackupTransactions.markFailure` does not populate them (logged in `docs/DECISIONS_LOG.md`, 2026-12-10).
- **Room `pause_reason` cleanup:** `BackupRecordDao.clearRetry` and `applyRemoteRef` do not clear `pause_reason` after a record recovers from `PAUSED_CONSTRAINTS`.
- **`TdClientHost` upload `fileName`:** `InputFileLocal(request.documentPath)` passes the UUID staging filename (`stage-<uuid>.bin`) to TDLib, while the original `displayName` lives inside `CaptionV1` (`name`). Acceptable for Phase 0 privacy; revisit if Phase 1/3 UX expects original filenames on Telegram documents.

---

## 7. Deviations from PRD and PRD Notes

- **Deviations (documented in `docs/DECISIONS_LOG.md`):**
  1. `TD_ENABLE_LTO=OFF` in `third_party/tdlib.pin` for Phase 0 due to the 4 GB dev host RAM limit (re-enable on a larger runner for release).
  2. `compileSdk = 37` (`compileSdkMinor = 1`) on `:app` because pinned stable `androidx.core:core-ktx` `1.19.1` and Compose BOM `2026.12.00` require it; `targetSdk` remains `36` (D-02).
  3. `kotlin-metadata-jvm` forced to `2.5.0` in `:app` because Hilt `2.61` embeds an older metadata reader.
  4. `:provider:telegram` compiled locally against schema-matched Java stubs under git-ignored `third_party/tdlib/java/` pending a Linux/CI TDLib build (H-6).
- **PRD clarifications / discrepancies found:**
  1. **PRD §8.2 size constants (G24):** `2,097,152,000 B` (2000 MiB) and `4,194,304,000 B` (4000 MiB) remain unverified against a live Telegram DC until H-1/H-2/H-5/H-6 are unblocked.
  2. **PRD §13 T0-1 vs. `third_party/tdlib.pin`:** PRD T0-1 explicitly requires 16 KB LOAD alignment (`p_align = 0x4000`) for `arm64-v8a`, whereas `tools/check-16kb.sh` fails if *any* ABI under `third_party/tdlib/libs/` (including 32-bit `armeabi-v7a`) has alignment `< 0x4000`. Proposed PRD wording: clarify whether `tools/check-16kb.sh` enforces `0x4000` on 64-bit ABIs (`arm64-v8a`, `x86_64`) or requires `-Wl,-z,max-page-size=16384` explicitly for `armeabi-v7a` too.
  3. **PRD §7.1 `STAGING` recovery:** PRD §8.6 mentions recovering `IN_FLIGHT` attempts, but killing at `AFTER_STAGING_BEFORE_BEGIN_UPLOAD` (§12) precedes `beginUpload`. `startupRecovery()` must (and now does) also return stranded `STAGING` records to `QUEUED`.

---

## 8. Human-Blocked and Environment-Blocked Tasks

- **Human-blocked (`docs/HUMAN_TASKS.md`):**
  - **H-1:** Obtain `TG_API_ID` / `TG_API_HASH` from <https://my.telegram.org> (`local.properties` currently has empty values; GitHub Secrets unconfigured).
  - **H-2:** Provision and keep a Telegram test-DC account (`99966XYYYY`).
  - **H-3:** Fill placeholders and send `docs/telegram-tos-inquiry.md` to Telegram Support (clauses 1.3 & 3.3); record ticket/answer in `RELEASE_GATES.md`.
  - **H-4:** Name and trademark clearance (WIPO, IP India, Google Play, GitHub, domains) for D-03 / D-12.
  - **H-5:** Attach physical device or launch emulator for instrumented tests (`connectedDebugAndroidTest`) and live T0-2..T0-8 runs.
  - **H-7 / H-8 / H-10:** Execute live T0-2, T0-3, T0-4, T0-5, T0-7(a)/(b), and T0-8 checklists.
  - **H-9:** Create release signing keystore outside repo and configure GitHub Actions Secrets + protected `release` environment.
- **Environment-blocked:**
  - **H-6 (Local Windows host):** Windows 10 x64 with 4 GB RAM lacks `cmake`, `php`, `perl`, `gperf`, NDK r28+, and `libtdjni.so` (`WSL2 Ubuntu` is stopped). Gradle requires `--no-daemon` and single-worker low-RAM settings.
  - **CI TDLib build:** GitHub Actions run `49268165439` failed in `Validate cache or build TDLib` (raw job log requires repository owner/admin access to inspect).

---

## 9. Top Risks (Including Telegram Gate & Plan B)

1. **Telegram API ToS 1.3 / 3.3 Rejection or Silence (CRITICAL):** `telegram_tos_written_approval` is `false` and the inquiry (`H-3`) has not been sent. Without written approval, `:provider:telegram` cannot ship in any release build (`verifyReleaseGates` enforces this). **Plan B mitigation:** `BackupStorageProvider` and `ProviderContractTest` are already decoupled (`verifyNoTdlibImports` passes); shipping Plan B requires implementing a WebDAV / SFTP / SMB provider module against `BackupStorageProvider` + passing `ProviderContractTest`, removing `implementation(project(":provider:telegram"))` from `app/build.gradle.kts`, and adding a credential/endpoint setup screen.
2. **Unbuilt / Failing Native TDLib Artifact:** Neither local WSL2 nor GitHub Actions has produced a verified 16 KB-aligned `libtdjni.so` yet (`49268165439` failed at 70 min). Until `libtdjni.so` builds and loads, `TdClientHost` JNI calls, T0-1..T0-8 live flows, and `tdlib` size/pending-send assumptions remain unverified.
3. **Unverified TDLib Pending-Send Behaviour (T0-8):** If TDLib `1.8.71` behaves differently across process kills than modeled in `FakeTdGateway`, `TdGatewayReconciliationSource` or `TdClientHost` may need adjustment during live T0-8 testing.
4. **Low-RAM Build Host:** Local 4 GB RAM host causes ~9–24 min Gradle builds and cannot comfortably host an Android emulator alongside Gradle.

---

## 10. Go / No-Go Recommendation for Phase 1

**Recommendation: NO-GO for Phase 1 start until live TDLib Phase 0 checks pass (conditional GO only on pure-local gallery scaffolding if the owner explicitly waives live TDLib gating).** All Phase 0 architecture, module boundaries, pure-Kotlin state reducers, Room transactions, staging/hashing/thumbnail code, upload/restore engines, startup recovery, release gate enforcement, and 177 JVM unit tests are complete and passing, **but** Phase 0's core feasibility proof—building 16 KB-aligned `libtdjni.so` (T0-1), logging into the Telegram test DC (T0-2), uploading/reconciling/restoring real media (T0-3..T0-8), and running `connectedDebugAndroidTest`—has not executed yet due to CI failure `49268165439` and open human tasks (`H-1`..`H-6`, `H-10`). Before proceeding to Phase 1, the owner must unblock `H-1`, `H-2`, `H-5`, and `H-6` (and inspect CI run `49268165439` logs), send `H-3` (`docs/telegram-tos-inquiry.md`), and record decisions **D-01** (`minSdk = 29` vs. `26`) and **D-05** (Option A disclosed unencrypted vs. Option B `APP_AEAD_V1`, needed before Phase 3).
