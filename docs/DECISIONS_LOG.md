# Decisions log

One line per decision: date, decision, why. Defaults come from PRD §2.

## 2026-12-09 — Phase 0 bootstrap (`/p0-00`)

- **Environment (host):** Windows 10 x64 with **4 GB RAM**. `java` was not on PATH and no JDK was installed; a local Temurin JDK 21.0.13 was unpacked to `%LOCALAPPDATA%\gallery-vault-tools\jdk-21.0.13.1+2` and used via `JAVA_HOME`. Android SDK at `%LOCALAPPDATA%\Android\Sdk` with platforms `android-36` and `android-37.0`, build-tools `36.0.0`, platform-tools; **no NDK and no cmdline-tools**. `git` 2.46.2. WSL2 Ubuntu is installed (stopped). `bash`, `cmake`, `php`, `perl`, `gperf` are absent on the Windows side. NDK r28+ is not installed yet, but the SDK directory is writable and the network is reachable, so it can be installed once `cmdline-tools` is added. The SDK reports platform 36 from the folder `platforms/android-36-2` (inconsistent location warning, still compiles).
- **Low-RAM tuning:** Gradle heap is capped at 1280 MB, Kotlin daemon at 1024 MB, `org.gradle.parallel=false`, `org.gradle.workers.max=2`. A 4 GB host cannot run the default 4 GB heap plus the Kotlin daemon.
- **TDLib build host:** native TDLib cannot be built on the Windows side as-is; use WSL2 Ubuntu or the official Dockerfile (tracked as H-6 in `docs/HUMAN_TASKS.md`).
- **Toolchain pins:** AGP 9.5.3, Gradle 9.9.3, Kotlin 2.5.0, KSP 2.3.15, Hilt 2.61, Room 2.8.5, WorkManager 2.12.0, Compose BOM 2026.12.00, coroutines 1.11.0 — latest stable versions at implementation time (PRD D-07). AGP 9.5 supports up to API 37 and JDK 17+.
- **AGP 9 built-in Kotlin:** Android modules do **not** apply `org.jetbrains.kotlin.android` (incompatible with AGP 9's new DSL). Compose and JVM modules apply `org.jetbrains.kotlin.plugin.compose` / `org.jetbrains.kotlin.jvm` at 2.5.0, which aligns KGP across the build.
- **SDK levels:** `minSdk = 29` (D-01), `targetSdk = 36`, `compileSdk = 36` (installed platform; AGP 9.5 supports 37 if a dependency demands it later).
- **Room:** dependencies use KSP; schema export is configured with the `room.schemaLocation` KSP argument instead of the Room Gradle plugin, reducing plugin/AGP compatibility surface. Revisit in `/p0-03` if schema export needs the official plugin.
- **ABI splits:** enabled globally as required by `/p0-00` — `arm64-v8a`, `armeabi-v7a`, `x86_64`, plus universal APK. PRD §14 still governs release ABIs (x86_64 debug only).
- **Secrets:** `TG_API_ID`/`TG_API_HASH` are read from `local.properties`, then environment variables, with empty defaults (`0` / `""`) so PR and debug builds work without credentials. They are written to `BuildConfig` only and never logged.
- **App label:** `Gallery POC` placeholder; the public name is undecided (D-12) and must not contain "Telegram".

## 2026-12-09 — Phase 0 TDLib build (`/p0-01`)

- **Pin:** TDLib `v1.8.71` commit `b04fce43724cbbe58646f8a1966bb8fc9c3c2a6d`, NDK `28.2.13676358` (r28c, 16 KB-aligned by default), OpenSSL `openssl-3.5.10` (latest 3.5 LTS), API 29, ABIs `arm64-v8a armeabi-v7a x86_64`. Why: D-08 requires one exact commit and no third-party AARs; r28+ is needed for 16 KB pages.
- **LTO off for Phase 0:** `BUILD_FLAGS` sets `TD_ENABLE_LTO=OFF`; the wrapper removes the hardcoded `-flto -Oz` from TDLib's Android example. Why: the owner host has 4 GB RAM and cannot complete the full-LTO link reliably. Re-enable on a larger runner before release; cached outputs are keyed by the pin, so the change invalidates them.
- **x86_64 is debug-only:** the library exposes `arm64-v8a`/`armeabi-v7a` to all variants and adds `x86_64` only in debug. Why: PRD §14 release ABIs and local emulator smoke tests.

## 2026-12-10 — Phase 0 model and state machines (`/p0-02`)

- **Retry budget:** `priorRetries` counts retries already made. Transient failures schedule retries 1–8 (30 s, 2 m, 10 m, 30 m, 2 h, then 6 h cap); the failure after the 8th retry yields `NEEDS_ATTENTION`. Unknown errors use the same schedule but stop after 3 retries. Non-retry outcomes (auth, access lost, too large, rate limit, pause) keep `retry_count` unchanged so they do not consume the transient budget.
- **403 on Saved Messages:** PRD §8.4 scopes 403 / `CHAT_WRITE_FORBIDDEN` / `CHANNEL_PRIVATE` to non-Saved-Messages destinations. A 403 on Saved Messages falls through to the unknown row (`FAILED_RETRYABLE`, then `NEEDS_ATTENTION` after 3).
- **Restore table:** §7.2 shows only the happy chain plus error/user exits. `LegalTransitions.restore` allows every non-terminal state → `FAILED_RETRYABLE` / `FAILED_PERMANENT` / `CANCELLED`, `FAILED_RETRYABLE` → `PENDING` for a retry, and no exits from `COMPLETED` / `FAILED_PERMANENT` / `CANCELLED`.
- **Reducer API:** callers pass the target chosen by the coordinator or classifier (`BackupEvent(target)`, `RestoreEvent(target)`); the pure reducer only enforces the table and returns no state on an illegal transition.
- **Size pre-check boundary:** a file exactly at the account limit passes the soft pre-check (`>` comparison); the server error remains authoritative per §8.2.

## 2026-12-10 — Phase 0 database (`/p0-03`)

- **Shared model types:** `RemoteRef`, `RemoteIndexEntry`, `MediaType`, `EncryptionMode` and `ConflictPolicy` live in `:core:model` because both `:core:database` and the future `:core:backup` engine need them, and `:core:database` must not depend on `:core:backup`.
- **Generated keys:** `backup_records.record_id`, `upload_attempts.attempt_id` and `restore_jobs.restore_id` are `INTEGER PRIMARY KEY AUTOINCREMENT`; the PRD does not fix their type. `client_tx_id` remains the UUID string that keys acks and reconciliation; `backup_targets.target_id` stays a TEXT UUID per §6.3.
- **`provider_type`:** free TEXT identifier (for example `telegram`), because §6.3 enumerates no provider values; `account_identifier` stores the Telegram user id, never a phone number.
- **Restore FK:** `restore_jobs.record_id` cascades on record delete. A restore job has no meaning without its record, and §7.1 says dismiss deletes the record.
- **Remote-index dedupe:** `applyRemoteIndexPage` creates `BACKED_UP` records for new blobs. For an existing record it rewrites remote fields and state only when the §7.1 reducer allows `BACKED_UP` (already backed up or reconciling); otherwise the record is left untouched. The engine's index-before-enqueue order is the dedupe path; the reducer is never bypassed.
- **Target uniqueness with NULL chat:** SQLite treats NULLs as distinct, so the §6.3 unique index does not prevent duplicate `SAVED_MESSAGES` targets with `destination_chat_id = NULL`. The PRD NULL semantics are kept; target creation (auth step) must look up before inserting.
- **`deactivateTarget`:** `ACCESS_LOST` bulk-applies `REMOTE_ACCESS_LOST` only where the reducer allows it; `INACTIVE_ACCOUNT_CHANGED` leaves old records untouched (G12). Bulk `AUTH_REQUIRED` moves come from auth events, not from this method.
- **`markFailure` errors:** the normative signature carries only `ClassifiedError`; `last_error_code` / `last_error_message` are written by the upload engine when it has a sanitized `ProviderError`, so no PII enters the database layer.
- **Database tests:** Robolectric 4.18.1 (MIT) runs in-memory Room tests as JVM unit tests. No emulator or device is attached (H-5), so the connected variant is not used.
- **WAL:** `GalleryDatabase.open` sets `WRITE_AHEAD_LOGGING` explicitly; in-memory test databases keep Room's default because WAL does not apply to them.
- **Verification blocker:** TDLib outputs are still missing (`/p0-01`, H-6), so the Telegram module guard stops full-project configuration. The database module was verified with the guard temporarily relaxed and restored before commit; full `assembleDebug` stays blocked until the TDLib build exists.

## 2026-12-10 - Phase 0 provider seams and codecs (`/p0-04`)

- **Neutral RemoteRef:** reused from `:core:model` (decided in `/p0-03`) instead of redefining it in `:core:backup`; `RemoteEntry` composes it with the parsed `CaptionV1`. The backup module must not depend on provider SDK types.
- **Caption overflow:** PRD §8.3 is authoritative: drop `name` first, then `album`. The step prompt's word "truncate" is implemented as those two field drops; no partial names or albums are emitted.
- **Caption parser:** hand-written minimal JSON reader instead of a new dependency; it tolerates unknown keys (including nested values), requires the six identity fields, validates the lowercase 64-hex SHA-256, and rejects malformed/overlong captions as `null` so callers can count and skip.
- **FaultInjector variants:** the real injector lives in `:core:backup` `src/debug`; `src/release` provides the same class with no parsing, no rules, no kill and no delay logic. Fault point/action/error types stay in `main` because their names are part of the test contract, not injector logic.
- **Fault entry point:** debug-only `DebugFaultReceiver` (`fault` string extra, action `com.example.gallerypoc.DEBUG_FAULT`) and `DebugFaultEntryPoint.rules` as the debug-panel hook. The receiver exists only in the debug manifest and is exported for `adb`.
- **Provider contract:** `ProviderContractTest` lives in `:core:backup` test fixtures; `:provider:fake` runs it and extends it with fake-specific scripted-behaviour tests. The fake stores test-sized byte arrays only.
- **TdGateway auth:** `authState` exposes the neutral `ProviderAuthState` (with an `AuthorizationStep` for the auth UI), so `/p0-05` maps TDLib authorization states directly into the shared type.
- **Verification blocker:** TDLib outputs are still missing (H-6). `:core:backup` and `:provider:fake` were verified with the Telegram module guard temporarily relaxed; the Telegram module's own JVM tests were verified with its TDLib-only probe temporarily excluded. Guard and probe restored before commit; full `assembleDebug`/root `testDebugUnitTest` stay blocked until the TDLib build exists.

## 2026-12-10 — Phase 0 Telegram auth (`/p0-05`)

- **TDLib parameters:** used the field order of the pinned 1.8.71 `setTdlibParameters` schema (`use_test_dc`, directories, key, three DB flags, `use_secret_chats`, credentials, device/app info). The live DC uses `filesDir/tdlib/live/*` and the test DC `filesDir/tdlib/test/*` so the two databases can never be opened together.
- **DB key wrapping:** 32 random bytes are wrapped with a non-exportable Android Keystore AES-256-GCM key; `IV || ciphertext` is stored in private SharedPreferences. `androidx.security:security-crypto` is not used (G30). A failed unwrap is surfaced as an auth failure instead of silently deleting/replacing the key and destroying the session.
- **Auth mapping:** `ProviderAuthState.SignedOut` is the neutral representation of `LoggingOut`/`Closing`/`Closed`; the engine translates it to its own `AUTH_REQUIRED` state (G23). Email stages are mapped too because the pinned server may request them.
- **Ready side effects:** TDLib `Ready` is exposed immediately; `getMe`, `createPrivateChat` and target registration follow asynchronously and fill the account flow. If that setup fails, auth becomes `Failed` and the account flow stays null.
- **Target registration seam:** `:provider:telegram` must not depend on Room (P0-00 dependency direction), so the host calls `BackupTargetRegistrar` from `:core:model`; `RoomBackupTargetRegistrar` in `:core:database` implements the transaction, account-change deactivation and activation. `provider_type=telegram`, `account_identifier=user_id`, Saved Messages chat id stored as text.
- **Test DC toggle:** persisted in debug-only prefs and applied on the next app start. Recreating a client inside one process risks a second client/database open, which PRD §4.5 forbids.
- **Uploads:** `TdGateway.send` stays a guarded failure until the P0-07 pipeline; no engine calls it yet.
- **Verification blocker:** TDLib outputs are still missing (H-6). JVM tests were compiled/run against temporary schema-matched Java stubs under the git-ignored `third_party/tdlib/`; the instrumented Keystore test is compiled but not run (no device, H-5). Live T0-2 remains pending H-1/H-2/H-5 and is documented in `docs/HUMAN_TASKS.md`.
- **compileSdk:** raised the app to Android 37.1 because the pinned latest-stable Compose 1.13.1 and `androidx.core` 1.19.1 require it; `targetSdk` stays 36. Gradle auto-installs `platforms;android-37.1`, and the CI workflow now requests that package plus `build-tools;37.0.0`.
- **Kotlin metadata:** forced `org.jetbrains.kotlin:kotlin-metadata-jvm` to the pinned Kotlin (2.5.0) in `:app` because Hilt 2.61's aggregating processor embeds a reader that only supports metadata up to 2.4.0 and otherwise fails on app classes.

## 2026-12-11 — Phase 0 release gate and human docs (`/p0-10`)

- **Gate implementation:** `:app:verifyReleaseGates` resolves `releaseRuntimeClasspath` at execution time and fails only when `:provider:telegram` is actually on it. The task is wired to every `:app` task whose name starts with `assemble`, `bundle` or `publish` and contains `Release`; debug tasks are untouched. The flag check is an exact string comparison with `true`, so whitespace or a missing file fails closed.
- **Signing:** the release signing config is created only when `RELEASE_KEYSTORE_FILE` is set, with the remaining keystore values read from environment variables. Local release builds without secrets stay unsigned; CI passes GitHub Actions Secrets only to the build step and never writes them to disk outside `$RUNNER_TEMP`.
- **Release workflow:** `.github/workflows/release-apk.yml` runs on manual dispatch or `v*` tags behind the `release` environment, uses the same pinned action SHAs as the debug workflow, asserts `release-gates.properties` is unchanged, verifies signed `arm64-v8a` + universal APKs and the 16 KB alignment, writes `build-manifest.json`, and attaches assets only for tags.
- **ToS draft:** `docs/telegram-tos-inquiry.md` is a factual letter for a human to send through Telegram Support; it asks about clauses 1.3 and 3.3 and states that no written answer means not approved. The inquiry is tracked as H-3 and has not been sent.
- **Gate evidence:** `RELEASE_GATES.md` is a checklist with owner, status, evidence-link and date fields. `docs/HUMAN_TASKS.md` now includes the sending channel, trademark/name-clearance steps, release-secret setup (H-9) and the remaining live-run checklists (T0-2 to T0-8).
- **T0-10 scratch proof:** in a temporary worktree with the repo flag `false`, `:app:verifyReleaseGates` failed with the explanatory message; with the flag `true` it passed (`BUILD SUCCESSFUL`). The worktree used git-ignored TDLib Java/native stand-ins because H-6 is still open; the checked-in flag was restored to `false` and never left `true`.

## 2026-12-11 — Phase 0 staging, hashing, thumbnails (`/p0-06`)

- **Staging source seam:** `StagingManager` works on a `StagingSource` (`snapshot()` + `openStream()`); `ContentUriSource` is the only Android `Uri` adapter. Why: the copy/hash/change-detection logic runs as plain JVM unit tests while production still stages from the Photo Picker URI.
- **Free-space reserve:** `DEFAULT_RESERVE_BYTES = 256 MiB`; the boundary is inclusive (`free >= size + reserve`), matching PRD §8.2 step 1. Unknown source size fails closed before copying.
- **Staging change check:** before/after `SourceSnapshot` must be identical **and** the copied byte count must equal both the snapshot size and the staged file length; any mismatch with the expected blob SHA-256 is `SourceChanged`, and every non-success path deletes the partial file (orphan sweep covers crashes).
- **Orphan sweep API:** `sweepOrphans(inFlightStagedPaths)` takes the `upload_attempts.staged_file_path` values of `IN_FLIGHT` rows; startup recovery owns the database query so `:core:media` stays free of transaction logic.
- **Thumbnail budget:** 320 px maximum side, 200,000-byte JPEG budget; quality drops 90→10, then dimensions shrink by 0.75 up to six times. Photo orientation is delegated to `ImageDecoder`; video rotation is applied only when the extracted frame aspect does not already match the display aspect.
- **Harness enqueue:** the Photo Picker path hashes with `StreamingSha256`, writes/reuses `content_blobs`, and calls `BackupTransactions.enqueueBackup`. It never creates a fake `backup_targets` row: without an authenticated active target the picker stays disabled and says so.
- **No storage permission:** `PickVisualMedia` is used for images and videos; the app requests no media permission in this step.

## 2026-12-12 - Phase 0 remote index and verified restore (`/p0-09`)

- **Scanner ownership:** `RemoteIndexScanner` stays provider-local and reports each parsed page plus its cursor through a callback. `:provider:telegram` cannot import `:core:database`, so `:app` commits `applyRemoteIndexPage(entries, cursor)` in one Room transaction per page; this is the PRD §8.5 resumable checkpoint.
- **Cursor format:** `search:<from_message_id>`, `history:<from_message_id>` and `done`. Search is tried first; a provider error or an empty first page switches permanently to paged history for that scan. `history:<id>` resumes without repeating search.
- **Message seam:** one internal `TdMessage` now carries date, sending state, caption and the document/thumbnail identity together, because the scanner, cloud-thumbnail path, existence audit and reconciliation all read different parts of the same message. No `org.drinkless` type leaves the gateway.
- **Durable ids:** the scanner persists only `messageId` and the TDLib `uniqueId` values. Downloads call `getMessage` again and use that message's current `file.id`, so a wiped TDLib database does not break restore (G22).
- **Cloud thumbnails:** `downloadMessageThumbnail` resolves `message -> document.thumbnail.file -> downloadFile`; the harness never calls the original download for browsing.
- **Existence audit:** `exists` chunks refs into groups of at most 100, calls `getMessages` once per chunk and treats a null entry as missing. `BackupTransactions.markRemoteMissing` applies `REMOTE_MISSING` only through the reducer.
- **Restore engine:** lives in `:core:backup`, writes every state change through `RestoreTransactions`/`RestoreReducer`, stages downloads under `cacheDir/restore-staging`, streams SHA-256 with `StreamingSha256`, and on mismatch deletes staging before `FAILED_RETRYABLE`. `RestoreSink` is the Phase 3 `MediaStore` seam; Phase 0 uses `AppPrivateRestoreSink` with collision-safe `(1)` names.
- **Wipe controls:** "Wipe Room only" clears Room and keeps the TDLib session. Because the active target row is gone with Room, the host immediately re-registers the Saved Messages target, so "Rebuild index" is enabled without an app restart. "Wipe everything" closes Room, deletes the DB, `filesDir`, cache and TDLib key prefs, then kills the process because one process may own only one TDLib client. The harness asks for a second tap.
- **Live verification:** `tools/verify-index-restore.sh` installs the debug app, walks the T0-7(a)/(b) harness steps, pulls `files/restored` with `run-as` and compares SHA-256. It is not run here: `local.properties` has no credentials, no device is attached, and `/p0-07` has not produced an upload engine. T0-7(a)/(b) remain in `docs/HUMAN_TASKS.md` (H-10).
- **Verification build:** TDLib outputs are still absent (H-6); the module was compiled against git-ignored, schema-matched `Client.java`/`TdApi.java` stubs under `third_party/tdlib/java` generated from `docs/tdlib/td_api.tl`, plus `UpdateFile` for download progress. The stubs are not committed.
- **Host build settings:** `gradle.properties` keeps the reduced daemon memory (`-Xmx1024m`, 384m metaspace, one worker) that let the 4 GB dev host finish `assembleDebug testDebugUnitTest` next to other sessions; CI is unaffected. Revisit before release builds.

## 2026-12-12 — Phase 0 startup recovery and kill tests (`/p0-08`)

- **Reconciliation seam:** `ReconciliationSource` in `:core:backup` carries `findByTx`, `pendingSends` and `deletePendingSend`; `BackupStorageProvider` extends it so startup recovery never imports a provider. `:provider:telegram` implements it over `TdGateway`, keeping `org.drinkless` out of `:core:backup`.
- **Lookup order:** `findByTx` searches first, then pages a bounded history window. A search miss or a search error alone is never `NotFound`. Only `Sent` messages count as `Found`; a pending message must be adopted by the pending check instead of being mistaken for a committed remote.
- **Pending outcomes:** a non-failed pending send is adopted and its attempt stays `IN_FLIGHT`; a failed one is deleted and only then re-queued. If the pending check itself or the delete fails, the record goes `FAILED_RETRYABLE` and is never re-queued while TDLib may still own the message. Both TDLib restart behaviours (resume/adopt, retain, drop) are simulated in `FakeTdGateway`.
- **Upload staging:** `filesDir/staging` is the single upload staging directory, matching `/p0-07`'s `MediaUploadStager`; `GalleryVaultApp.runStartupRecovery()` sweeps it once the account is ready.
- **Startup hook:** recovery runs once per process after the account becomes non-null, serialized by a mutex; the debug dump reuses the same entry point so `tools/kill-loop.sh` can count duplicates after a relaunch.
- **Debug dump:** debug-only receiver `com.example.gallerypoc.DEBUG_DUMP_STATE` writes `files/debug/state-dump.json` (queue state, per-SHA remote counts, duplicates, lost record ids, recovery counters) atomically for `adb run-as`. It contains hashes, never names or paths.
- **Kill loop:** `tools/kill-loop.sh` installs the fault before the upload, waits for process death, relaunches, dumps and asserts one remote message per SHA with no lost records. It prompts for the per-iteration enqueue because the harness owns media picking; `UploadEngine` starts only after startup recovery, so a kill before the first pick cannot race the fault rule.
- **Verification blocker:** TDLib outputs are still missing (H-6), so the Telegram and app modules were compiled against the existing git-ignored schema-matched stubs; no device is attached (H-5). Live T0-4/T0-5/T0-8 stay pending in `docs/HUMAN_TASKS.md`.
