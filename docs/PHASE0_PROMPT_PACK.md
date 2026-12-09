# Phase 0 Prompt Pack for opencode

Twelve prompts that take an empty repo to a finished Phase 0 (PRD v2 §13). They are written so the **build agent** can start immediately: no plan mode, no approval step, ambiguity resolved by the PRD's Decisions Register.

## How to use

1. Copy this folder's contents into your repo root: `AGENTS.md`, `docs/`, `.opencode/commands/`.
2. Run `opencode` in the repo root and make sure the active agent is **build** (not plan). The command files also pin `agent: build`.
3. Run the prompts **in order, one per session** (start a fresh session per step to keep context small):
   `/p0-00-bootstrap` → `/p0-01-tdlib-build` → `/p0-02-model-statemachine` → `/p0-03-database` → `/p0-04-provider-seams` → `/p0-05-telegram-auth` → `/p0-06-staging-thumbnail` → `/p0-07-upload-engine` → `/p0-08-reconciler-kill-tests` → `/p0-09-index-restore` → `/p0-10-release-gate-human-docs` → `/p0-11-exit-report`
4. Each step ends with a commit and a three-line report. Read the report before starting the next step.
5. **Your human tasks** (the agent cannot do them): get `api_id`/`api_hash`, create a Telegram **test-DC** account, send the ToS inquiry, run trademark/name clearance. `/p0-00` creates `docs/HUMAN_TASKS.md` listing them. Steps that need them continue with fakes and mark live checks as pending.
6. If you only have the prompts as text (no slash commands), paste the body of a section as your message.

Steps are numbered `P0-00 … P0-11`; each section below is the exact prompt body.

---

## P0-00 · Bootstrap
<!--cmd name=p0-00-bootstrap desc="Phase 0 step 0: repo skeleton, toolchain, secrets plumbing, harness shell"-->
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
<!--end-->

---

## P0-01 · TDLib build and integration
<!--cmd name=p0-01-tdlib-build desc="Phase 0 step 1: reproducible TDLib build, 16 KB alignment, JNI smoke test"-->
Mode: build agent. Execute directly; do not write a plan and wait.

**Read first:** `docs/PRD_v2.md` §2 (D-08), §5, §8.1; `AGENTS.md`.

**Do**
1. Select a single TDLib commit SHA once, commit it in `third_party/tdlib.pin` alongside `NDK_VERSION` (r28+), `OPENSSL_VERSION`, `ABIS`, and `BUILD_FLAGS`. Clone `https://github.com/tdlib/td` **outside** the repo (for example `~/build/td`) at that exact pinned SHA and follow its `example/android/README.md` (`check-environment.sh`, `fetch-sdk.sh` or an existing SDK, `build-openssl.sh`, `build-tdlib.sh`, **Java interface**) so native libraries are 16 KB aligned. On Windows use WSL2 or the official Dockerfile.
2. Write `tools/build-tdlib.sh` consuming `third_party/tdlib.pin` (never floating `master`). Output goes to `third_party/tdlib/` (git-ignored): `libs/<abi>/libtdjni.so` and `java/org/drinkless/tdlib/{Client,TdApi}.java`.
3. Copy the scheme file to `docs/tdlib/td_api.tl` (committed, for grepping and for pinning).
4. Wire into `:provider:telegram`: `jniLibs` for `arm64-v8a` and `armeabi-v7a` (and `x86_64` for debug only), Java sources via `srcDir`. Fail the Gradle build with a clear message if `third_party/tdlib/` is missing.
5. Write `tools/check-16kb.sh` that runs `llvm-readelf -lW` on each `libtdjni.so` and fails unless every `LOAD` segment has alignment `0x4000` (or larger). If alignment fails, rebuild with a newer NDK or add `-Wl,-z,max-page-size=16384` to the linker flags and rebuild.
6. Smoke test in the harness: create a TDLib client, call `getOption("version")` and show the result.
7. Create `.github/workflows/build-apk.yml` (push/PR CI): pin all GitHub Actions to reviewed immutable commit SHAs with least-privilege `permissions: { contents: read }`; cache TDLib outputs keyed by `third_party/tdlib.pin` (`TDLIB_COMMIT`, `NDK_VERSION`, `OPENSSL_VERSION`, SDK/toolchain, ABI list, build flags) + `runner.os`/`runner.arch`; validate cached native outputs and run `tools/check-16kb.sh` on every packaged ABI; run `./gradlew testDebugUnitTest assembleDebug` without requiring `TG_API_ID`/`TG_API_HASH`; verify both `arm64-v8a` and universal debug APKs exist and pass APK sanity checks; generate `build-manifest.json` (repo SHA, build type, TDLib commit, NDK version, APK filenames) and upload both APKs + manifest as artifacts.
8. Create `docs/tdlib-notes.md` with: TD commit hash, NDK and OpenSSL versions, build date, alignment result per ABI, `docs/tdlib/td_api.tl` path, and a section "Open experiments" (empty for now).

**Verify:** `tools/check-16kb.sh` passes; `./gradlew assembleDebug`; the harness shows the TDLib version on a device or emulator.

**Done when:** PRD test **T0-1** passes and is evidenced in `docs/tdlib-notes.md`.

**Commit:** `feat(provider-telegram): reproducible TDLib build and JNI smoke test`
<!--end-->

---

## P0-02 · Model and state machines
<!--cmd name=p0-02-model-statemachine desc="Phase 0 step 2: pure-Kotlin enums, reducers, error classifier, retry policy, Clock + table-driven tests"-->
Mode: build agent. Execute directly; do not write a plan and wait.

**Read first:** `docs/PRD_v2.md` §6, §7, §8.4, §8.2 (size limits).

**Do** (all in `:core:model`, pure Kotlin, no Android imports)
1. Define `Clock` (+ `SystemClock`, `FakeClock`), and sealed/enum types for `BackupState`, `PauseReason`, `RestoreState`, `SourceStatus`, `HashStatus`, `BackupIntent`, `TargetStatus`, `AttemptOutcome`.
2. Implement the **legal-transition table from PRD §7.1 as data** (`LegalTransitions`, including `UPLOADING → COMMITTING → BACKED_UP`), and a pure reducer `reduce(state, event): Result` where illegal transitions return an error and never produce a new state. Do the same for the restore machine (§7.2).
3. Implement provider-neutral `ProviderError` (code, message text, kind) and `ErrorClassifier` implementing the table in §8.4 exactly: FLOOD_WAIT parsing (with default 60 s and jitter 0–10 % capped at 30 s, jitter source injected), size-limit logic (≥ 90 % of limit), 403 mapping, capped exponential backoff (30 s, 2 m, 10 m, 30 m, 2 h, 6 h cap; 8 retries then `NEEDS_ATTENTION`).
4. `SizeLimits`: 2,097,152,000 bytes free, 4,194,304,000 bytes Premium, soft pre-check helper.
5. Tests (JUnit, table-driven): iterate the **full state × state matrix** and assert it equals the PRD table; classifier test for every row of §8.4 with real-looking error strings (`FLOOD_WAIT_37`, `Too Many Requests: retry after 37`, `FILE_PARTS_INVALID`, `CHAT_WRITE_FORBIDDEN`, timeouts, unknown); backoff schedule; `FakeClock`-driven `next_retry_at_ms` math.

**Verify:** `./gradlew :core:model:test`.

**Done when:** PRD test **T0-9** passes. If the PRD table and your implementation disagree, the PRD wins; if you find a PRD error, implement the PRD, then log the discrepancy in `docs/DECISIONS_LOG.md`.

**Commit:** `feat(core-model): state machines, error classifier, retry policy`
<!--end-->

---

## P0-03 · Database
<!--cmd name=p0-03-database desc="Phase 0 step 3: Room schema (7 tables), DAOs, transaction coordinators, tests"-->
Mode: build agent. Execute directly; do not write a plan and wait.

**Read first:** `docs/PRD_v2.md` §6 (all), §7.1, §8.6.

**Do** (in `:core:database`, depends on `:core:model`)
1. Implement the Room database with `WRITE_AHEAD_LOGGING`, exported schemas in `core/database/schemas/`, and the **seven tables of PRD §6** with every column, FK, index and unique constraint. Enums stored as TEXT via converters.
2. DAOs and a `BackupTransactions` class implementing the §6.8 contracts: `enqueueBackup`, `beginStaging`, `beginUpload`, `commitAck`, `markFailure`, `startupRecovery` (the DB part only: mark `IN_FLIGHT` attempts and set parents to `RECONCILIATION_REQUIRED`), `applyRemoteIndexPage`, `deactivateTarget`. Each is one `@Transaction` and applies state changes **only through the `:core:model` reducer**.
3. `commitAck` MUST be idempotent, keyed by `client_tx_id`, and atomically apply `UPLOADING → COMMITTING → BACKED_UP` via the `:core:model` reducer inside one `@Transaction` (calling it twice, or for a tx whose temp id is unknown, is safe).
4. Observable queries (Flow) for the harness: queue list, counts by state.
5. Tests: in-memory Room. Cover uniqueness constraints (`(target, blob)`, `(target, remote_message_id)` with multiple NULLs), FK cascade on `upload_attempts`, atomicity (a failing second statement rolls back the first), `beginUpload` write-ahead behavior, idempotent `commitAck`, `applyRemoteIndexPage` upsert + checkpoint, and `NOT_VISIBLE` never touching records.

**Verify:** `./gradlew :core:database:testDebugUnitTest` (or the connected variant if Robolectric is not used) and `assembleDebug`.

**Done when:** schema JSON is exported and committed, all contracts have tests, no module-boundary violation.

**Commit:** `feat(core-database): Room schema v1 and backup transactions`
<!--end-->

---

## P0-04 · Provider seams
<!--cmd name=p0-04-provider-seams desc="Phase 0 step 4: BackupStorageProvider, TdGateway, FaultInjector, codecs, fake provider + contract tests"-->
Mode: build agent. Execute directly; do not write a plan and wait.

**Read first:** `docs/PRD_v2.md` §4.3, §4.4, §8.3, §12.

**Do**
1. In `:core:backup`: `BackupStorageProvider` and its neutral types (`UploadRequest`, `UploadHandle`, `ProviderEvent`, `RemoteRef`, `RemoteEntry`, `RemoteLookup`, `ProviderCapabilities`, `ProviderAuthState`) following PRD §4.4 semantics. No Telegram types.
2. `FaultInjector` (debug-only; release build gets a no-op). Fault points and actions per PRD §12; controllable via an intent extra `fault=POINT:ACTION[:arg]` handled in a debug-only entry point, plus a debug panel hook. Release builds MUST not contain the injector logic.
3. Codecs: `ObjectCodec` + `IdentityCodec`; `CaptionCodec` + `CaptionV1` exactly per §8.3 (compact JSON, stable order, ≤ 1,024 chars, truncate `name` then `album`, tolerate unknown keys, reject/skip malformed, never emit GPS/PII); `ThumbnailStrategy` interface.
4. `:provider:fake`: in-memory provider with scriptable behavior (delays, failures, FLOOD_WAIT, "TDLib resumes pending sends after restart" on/off) and an abstract `ProviderContractTest` suite in `:core:backup` test fixtures that the fake passes.
5. In `:provider:telegram`: the internal `TdGateway` interface (send request, observe updates, auth state) plus `FakeTdGateway` and `FaultInjectingTdGateway`. No real TDLib calls yet.
6. Tests: `CaptionV1` round trips (including unicode names, 1,024-char limit, malformed input), contract suite on the fake, `FaultInjector` unit tests.

**Verify:** `./gradlew testDebugUnitTest`.

**Done when:** `:core:backup` compiles with zero `org.drinkless` imports (add a Gradle/Lint or test check that fails if one appears).

**Commit:** `feat(core-backup): provider contract, fault injector, caption codec`
<!--end-->

---

## P0-05 · Telegram auth and session
<!--cmd name=p0-05-telegram-auth desc="Phase 0 step 5: TdClientHost, auth state machine, Keystore-wrapped DB key, harness auth UI"-->
Mode: build agent. Execute directly; do not write a plan and wait.

**Read first:** `docs/PRD_v2.md` §4.5, §8.1, §9.2, §11; `docs/tdlib/td_api.tl` (grep every call you use).

**Do**
1. `TdClientHost` (Application singleton): creates the single `Client`, exposes `TdGateway`, runs `setTdlibParameters` with the fields **actually present in the pinned schema** (`api_id`, `api_hash`, directories, `database_encryption_key`, message/file/chat-info DB flags, `use_test_dc` in debug only, device/system/app info). Use separate database directories for production DC and test DC.
2. Generate a 32-byte random database key and wrap it with an Android Keystore AES-GCM key through a small own wrapper (not `security-crypto`). Never log the key.
3. Map TDLib authorization states to `ProviderAuthState`: phone → (email states if requested) → code → password (2FA) → ready; `LoggingOut`/`Closed` after `Ready` ⇒ `AUTH_REQUIRED`. Logout supported.
4. After `Ready`: `getMe`, store `user_id` as `account_identifier`, `is_premium`, resolve the Saved Messages chat with `createPrivateChat`, and create/activate the `backup_targets` row (`SAVED_MESSAGES`). A different `user_id` ⇒ `deactivateTarget(old, INACTIVE_ACCOUNT_CHANGED)` and a new target.
5. Harness UI: test-DC toggle (debug), phone, code, 2FA password, logout. Never log or persist the phone number or code.
6. If `TG_API_ID`/`TG_API_HASH` are empty, the UI shows a clear "configure local.properties" message instead of crashing; add the item to `docs/HUMAN_TASKS.md`.

**Verify:** unit tests for state mapping with `FakeTdGateway`; an instrumented test for the Keystore wrapper; then the live check on the test DC (**[HUMAN]** supplies OTP/2FA: write the exact steps and expected results into `docs/HUMAN_TASKS.md` if credentials are not available).

**Done when:** PRD test **T0-2** passes live, or is marked "pending live run" with the fake-gateway evidence complete.

**Commit:** `feat(provider-telegram): TdClientHost, auth flow, Keystore-wrapped DB key`
<!--end-->

---

## P0-06 · Staging, hashing, thumbnails
<!--cmd name=p0-06-staging-thumbnail desc="Phase 0 step 6: streaming SHA-256, staging copy, thumbnails, Photo Picker enqueue"-->
Mode: build agent. Execute directly; do not write a plan and wait.

**Read first:** `docs/PRD_v2.md` §6.1–§6.2, §8.2 steps 1–2, §10.2, §10.3.

**Do** (in `:core:media`)
1. `StreamingSha256`: 64 KiB buffer, never loads a whole file.
2. `StagingManager`: stream-copy from a `Uri` into app-private staging **while hashing**; record size, `date_modified` and generation before and after; if they changed or the staged SHA-256 differs from the expected blob hash, report `SourceChanged`. Free-space preflight (`free ≥ size + 256 MiB`, injectable `FreeSpaceProvider`) ⇒ `LowStorage`. Cleanup after terminal states and an **orphan sweep** (delete staging files not referenced by an `IN_FLIGHT` attempt).
3. `ThumbnailGenerator`: JPEG, ≤ 320 px on each side, ≤ 200 KB (reduce quality until it fits), correct EXIF orientation; photos via `ImageDecoder`/sampled decode, videos via a frame grab. Returns width/height for `InputThumbnail`.
4. Harness: pick files with the system Photo Picker (`PickVisualMedia`, no storage permission), hash them, create/reuse `content_blobs`, and call `enqueueBackup` so records appear as `QUEUED` in the live list.
5. Tests: hash known vectors; a 200 MB file hashed with bounded memory; changed-source detection; low-space path; thumbnail size limits; orphan sweep.

**Verify:** `./gradlew :core:media:testDebugUnitTest` plus instrumented tests for staging and thumbnails.

**Done when:** a picked photo and video reach `QUEUED` with a correct `blob_sha256`, and staging leaves no orphan files.

**Commit:** `feat(core-media): streaming hash, staging, thumbnails, picker enqueue`
<!--end-->

---

## P0-07 · Upload engine and Telegram uploader
<!--cmd name=p0-07-upload-engine desc="Phase 0 step 7: upload engine, Telegram uploader, ack/failure handling, rate-limit, pause/cancel"-->
Mode: build agent. Execute directly; do not write a plan and wait.

**Read first:** `docs/PRD_v2.md` §6.8, §7.1, §8.2, §8.3, §8.4, §10.3, §12; `docs/tdlib/td_api.tl`.

**Do**
1. `UploadEngine` in `:core:backup`: drains `QUEUED` with concurrency 2 (1 on low-RAM), files > 512 MiB staged one at a time. Flow per item: `beginStaging` → stage → `beginUpload` (**commit before `provider.upload()`**) → upload → events → `commitAck` / `markFailure`. Retry scheduling uses persisted `next_retry_at_ms` and `Clock`. Pause (no new starts) and pause-now (`provider.cancel`: mark `CANCELLED` and delete staged bytes **only after** TDLib cancellation/completion is confirmed; if cancellation is ambiguous, retain staging and transition to `RECONCILIATION_REQUIRED` for restart recovery).
2. `TelegramProvider` in `:provider:telegram`: ensure the TDLib update observer (`TdGateway.updates` collector) is active and subscribed **before** calling `sendMessage` so no early ack/failure is missed. Call `sendMessage` with `InputMessageDocument` (`InputFileLocal` document, `InputThumbnail` JPEG, `disable_content_type_detection = true`, caption `FormattedText` with **no entity parsing**, notifications disabled). Verify each field name in `docs/tdlib/td_api.tl` first. Handle `updateMessageSendSucceeded`/`Failed` **by `client_tx_id` parsed from the caption**, not by temporary message id. Size pre-check via `SizeLimits` and `is_premium`; server size errors are authoritative.
3. Translate TDLib errors to `ProviderError` and use `ErrorClassifier`; authorization loss triggers bulk `AUTH_REQUIRED`.
4. Wire `FaultInjector` points `AFTER_STAGING_BEFORE_BEGIN_UPLOAD`, `AFTER_BEGIN_UPLOAD_BEFORE_SEND`, `AFTER_TD_SEND_BEFORE_DB_COMMIT`, `BEFORE_ACK_COMMIT`, and the `FLOOD_WAIT(n)` error emission.
5. Harness: live queue list with state, progress, `next_retry_at_ms`, pause/resume/pause-now, retry, and a debug panel for fault injection.
6. Tests: engine against `FakeProvider` (happy path, FLOOD_WAIT timing, retryable failures, pause, cancel, duplicate ack); instrumented test with `FakeTdGateway`.

**Verify:** `./gradlew testDebugUnitTest connectedDebugAndroidTest` (where a device exists); then the live upload on the test DC (**[HUMAN]** logs in once).

**Done when:** PRD tests **T0-3** and **T0-6** pass (live where credentials exist, otherwise with fakes and marked pending live).

**Commit:** `feat(core-backup): upload engine and Telegram uploader`
<!--end-->

---

## P0-08 · Reconciler and kill tests
<!--cmd name=p0-08-reconciler-kill-tests desc="Phase 0 step 8: startup recovery, TDLib pending-send experiment, kill-loop automation"-->
Mode: build agent. Execute directly; do not write a plan and wait.

**Read first:** `docs/PRD_v2.md` §8.5, §8.6, §12, §13 (T0-4, T0-5, T0-8).

**Do**
1. `StartupRecovery` per §8.6: attempts `IN_FLIGHT` ⇒ `RECONCILIATION_REQUIRED`; orphan staging sweep; **check TDLib pending/failed messages in the destination chat** through `TdGateway`; `findByTx(txId, sinceMs)` (search first, bounded history window second; `NotFound` from search alone is not believed); outcomes `Found` ⇒ inside one `@Transaction`, persist complete `remoteRef` (`remote_message_id`, `remote_file_unique_id`, `remote_thumb_unique_id`), `remote_acknowledged_at_ms`, state `BACKED_UP`, and attempt outcome `RECONCILED_REMOTE`; `NotFound ∧ no pending ⇒ QUEUED`; `Unknown ⇒ FAILED_RETRYABLE`. Never re-queue while a pending TDLib message with the same `tx` exists.
2. **Experiment (T0-8):** with the live test account, kill the process after `sendMessage` and before the ack, restart, and observe whether the pinned TDLib resumes, retains or drops the unsent message, with and without network. Record exact observations, TDLib commit and steps in `docs/tdlib-notes.md` ("Open experiments"). Make the reconciler handle **both** behaviors (adopt a resumed send, or delete the pending message then re-queue). If live access is missing, implement both branches against `FakeTdGateway` variants and add the live run to `docs/HUMAN_TASKS.md`.
3. Debug-only state dump (intent action or `ContentProvider`) that writes queue state and remote-duplicate counts as JSON to the app files dir so scripts can read it without root (`run-as`).
4. `tools/kill-loop.sh`: launches the app with `fault=AFTER_TD_SEND_BEFORE_DB_COMMIT:KILL_PROCESS`, waits for death, relaunches, waits for quiescence, dumps state, asserts exactly one remote message per SHA-256 and no lost items; repeats **10 times**. Add a second mode that cycles through every fault point.
5. Harness button "Count remote messages by SHA-256".

**Verify:** unit/instrumented tests for both TDLib behaviors; run `tools/kill-loop.sh` against the test DC if available.

**Done when:** PRD tests **T0-4**, **T0-5**, **T0-8** pass (or are marked pending live with fake evidence complete).

**Commit:** `feat(core-backup): startup recovery, kill-loop tooling, TDLib pending experiment`
<!--end-->

---

## P0-09 · Remote index and restore
<!--cmd name=p0-09-index-restore desc="Phase 0 step 9: remote index rebuild from captions, thumbnails, download + SHA-256 verified restore"-->
Mode: build agent. Execute directly; do not write a plan and wait.

**Read first:** `docs/PRD_v2.md` §7.2, §8.5, §13 (T0-7), `docs/tdlib/td_api.tl`.

**Do**
1. `RemoteIndexScanner` in `:provider:telegram`: pages through the Saved Messages chat (`searchChatMessages` with a document filter and query `#gv_v`, fallback to paged `getChatHistory`), parses captions with `CaptionV1`, counts and skips malformed ones, calls `applyRemoteIndexPage` per page with a persisted cursor (resumable).
2. `downloadThumbnail` (message → `document.thumbnail.file` → `downloadFile`) and a minimal Cloud list in the harness showing remote thumbnails **without downloading originals**.
3. `RestoreEngine` (minimal for Phase 0): `restore_jobs` state machine, download to app-private staging, streaming SHA-256 vs `content_blobs.sha256`, on mismatch delete staging and `FAILED_RETRYABLE`, on success move to an app-private `restored/` folder. Define a `RestoreSink` interface so Phase 3 can plug in `MediaStore` insertion. Persist only `remote_message_id`/`remote_file_unique_id`; re-resolve TDLib file ids with `getMessage`.
4. `exists()` batched existence audit (≤ 100 ids per call; null entry ⇒ `REMOTE_MISSING`) with a harness button.
5. Harness buttons: "Wipe Room only", "Wipe everything", "Rebuild index", "Download + verify".
6. Tests: scanner with `FakeTdGateway` pages (including malformed captions and a resumed cursor), restore mismatch path, `DURING_DOWNLOAD` fault.

**Verify:** unit/instrumented tests; live: upload → wipe Room → rebuild → download → compare SHA-256 (script it in `tools/`). The full app-data wipe + re-login variant is **[HUMAN-assisted]**; document the exact steps in `docs/HUMAN_TASKS.md`.

**Done when:** PRD test **T0-7(a)** passes (live where credentials exist) and T0-7(b) is documented.

**Commit:** `feat(provider-telegram): remote index rebuild and verified restore`
<!--end-->

---

## P0-10 · Release gate and human-gate documents
<!--cmd name=p0-10-release-gate-human-docs desc="Phase 0 step 10: enforced Telegram release gate, ToS inquiry draft, human task list"-->
Mode: build agent. Execute directly; do not write a plan and wait.

**Read first:** `docs/PRD_v2.md` §2 (D-11, D-12), §11, §15.

**Do**
1. Implement the Gradle task `verifyReleaseGates` and wire it into every release `assemble`/`bundle`/`publish` task of `:app`. It reads `release-gates.properties`; if `:provider:telegram` is on the release runtime classpath and `telegram_tos_written_approval` is not exactly `true`, the build fails with a message pointing to `RELEASE_GATES.md`. Debug builds are unaffected.
2. Prove it in a scratch copy (`git worktree` or temp dir): `assembleRelease` fails with `false`, succeeds with `true`. Do not leave the flag `true`; it must stay `false` in the repo. Add `.github/workflows/release-apk.yml` (protected manual/`v*` tag trigger, pinned immutable action SHAs, least-privilege `contents: write`, keystore + `TG_API_ID`/`TG_API_HASH` from GitHub Secrets only, never modifies `release-gates.properties`, runs `verifyReleaseGates`, verifies signed `arm64-v8a` + universal APKs + `build-manifest.json`, and attaches to GitHub Release only when permitted).
3. `RELEASE_GATES.md`: a checklist with owner and evidence-link fields: ToS inquiry sent (date), written response received (link), Telegram 1.3 and 3.3 answers, store-listing disclosure (ToS 2.2), no "Telegram" in title (2.3), no Telegram logo (2.4), consent screen present (1.4), no AI/ML on Telegram-obtained data (1.5), Plan B provider ready.
4. `docs/telegram-tos-inquiry.md`: a polite, precise letter to Telegram Support that a human can send. Describe the product factually (gallery-first Android app; TDLib; user's own account; Saved Messages only; originals stored as documents with a metadata caption; no peer-to-peer chat UI; explicit consent before any upload; visible progress and notifications; no developer backend). Ask two questions: does ToS 1.3 permit this client, and does 3.3 apply to a personal archive channel. State that no reply will be treated as "not approved". Do not claim anything the product does not do.
5. Finalize `docs/HUMAN_TASKS.md`: api_id/hash, test-DC account, ToS letter (with the sending channel to use), trademark/name clearance steps (WIPO, India TM, Google Play, GitHub, domains), emulator/device, live-run checklists left from earlier steps.

**Verify:** the scratch-copy proof; `./gradlew assembleDebug testDebugUnitTest`.

**Done when:** PRD tests **T0-10** and **T0-11** pass.

**Commit:** `feat(app): enforced Telegram release gate and human-gate docs`
<!--end-->

---

## P0-11 · Exit report
<!--cmd name=p0-11-exit-report desc="Phase 0 step 11: run all T0 tests, produce evidence report, no new features"-->
Mode: build agent. Execute directly; do not write a plan and wait. **Add no features in this step.**

**Read first:** `docs/PRD_v2.md` §13 (Phase 0), `docs/tdlib-notes.md`, `docs/HUMAN_TASKS.md`, `docs/DECISIONS_LOG.md`.

**Do**
1. Run every automated check: `./gradlew clean assembleDebug testDebugUnitTest connectedDebugAndroidTest` (where devices exist), `tools/check-16kb.sh`, `tools/kill-loop.sh` (if live access exists), and the release-gate proof.
2. Write `docs/phase0-report.md` with a table: **T0-1 … T0-11**, status (`PASS` / `PASS (fakes only, live pending)` / `BLOCKED (human task)` / `FAIL`), evidence (command, result, sanitized log excerpt, date), and for each non-PASS the exact next action and owner.
3. List deviations from the PRD (and why), PRD errors found (proposed wording), and the top risks, including the Telegram gate status and what Plan B would require.
4. Update `docs/tdlib-notes.md` with the final findings (pending-send behavior, FLOOD_WAIT error shape, thumbnail limits observed, size limits observed).
5. End with a one-paragraph go/no-go recommendation for Phase 1 and the decisions the owner must make (D-01, D-05).

**Verify:** the report is complete, every claim has evidence, nothing in the report is invented. If a live check could not run, say so plainly.

**Done when:** `docs/phase0-report.md` exists and the repo builds cleanly.

**Commit:** `docs: Phase 0 exit report`
<!--end-->
