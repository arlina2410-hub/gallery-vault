# PRD v2 — Native Android Gallery with Discreet Personal Cloud Backup

**Status:** Execution-ready for **Phase 0**. Phases 1–4 are specified but only start after the Phase 0 exit report is accepted.
**Revision:** v2 (2026-12-09), a technical revision of v1 (authored by Gemini, planned with ChatGPT). Every change traces to a gap ID (G1–G34) in Appendix A.
**Codename:** `Project GalleryVault` — **codename only, never a public name or package id** (see G32).
**Platform:** Native Android, Kotlin, Jetpack Compose. `targetSdk = 36` (Play requirement), `minSdk` per Decision D-01.
**Audience:** `opencode` (build agent). Humans: the product owner.

---

## 0. How to read this document

- **MUST / MUST NOT / SHOULD / MAY** are normative.
- **Precedence:** this PRD > the active prompt (`/p0-XX`) > `AGENTS.md` > your own assumptions.
- **Ambiguity rule:** do not stop to plan or ask. Take the default from the Decisions Register (§2), append one line to `docs/DECISIONS_LOG.md`, and continue.
- **Never invent an API.** For TDLib, the source of truth is `td_api.tl` of the pinned TDLib commit. Grep it before using any class, field or method.
- **[HUMAN]** marks work an agent cannot do (accounts, legal mail, trademark checks, physical devices). Do not fake it; write the item to `docs/HUMAN_TASKS.md` and continue with everything unblocked.

---

## 1. Product principles

1. **Gallery first.** The app is a complete local gallery with zero cloud login and zero network.
2. **Discreet, not deceptive.** Backup UI stays visually quiet, but the app MUST NOT hide transfers, notifications, failures or permission limits.
3. **No custom backend.** All state lives on-device (Room) and in the user's own archive. No developer server ever receives media, metadata or credentials.
4. **Local and remote are independent.** Finishing an upload never deletes a local file. Local delete and remote delete are separate explicit actions; "also delete from cloud" is never a default.
5. **Provider independence.** The backup engine talks only to `BackupStorageProvider`. Telegram is replaceable (Plan B: WebDAV / SFTP / SMB) without touching gallery, database or queue.
6. **Consent for every action on the user's behalf.** Backup begins only after explicit, informed consent, and the app never acts on the user's Telegram account in ways the user has not been shown (Telegram API ToS 1.4).

---

## 2. Decisions Register

"Default" is what the agent uses until the owner overrides it.

| ID | Decision | Default | Owner | Needed by |
|---|---|---|---|---|
| D-01 | Min SDK | **29** (Android 10). v1 said 26; API 26–28 needs legacy-storage code paths (G1). Phase 0 does not depend on it (uses Photo Picker). Owner may revert to 26, which adds a legacy-storage compatibility work item to Phase 1. | Owner | Before Phase 1 |
| D-02 | Target / compile SDK | `targetSdk = 36`. `compileSdk` = whatever the latest stable dependencies require (≥ 36). | Fixed by Play policy | Phase 0 |
| D-03 | Package id | Phase 0 placeholder `com.example.gallerypoc`. Final id is chosen before Phase 4 and **cannot change after the first Play upload**. | Owner | Phase 4 |
| D-04 | Archive destination (v1) | Saved Messages only. Private channel stays deferred. | Decided | — |
| D-05 | Encryption | Phase 0–2: unencrypted test media on a test account. Phase 0 MUST still build the encryption seams (`ObjectCodec`, `CaptionCodec`, `ThumbnailStrategy`). Option A vs B decided before Phase 3. | Owner | Phase 3 |
| D-06 | DI / persistence / async | Hilt + KSP, Room, WorkManager, Kotlin coroutines + Flow. | Decided | — |
| D-07 | Toolchain | Latest **stable** AGP, Gradle, Kotlin, KSP, Compose BOM, Room, WorkManager, Media3, Coil, Hilt at implementation time, pinned in `gradle/libs.versions.toml`. Never use alpha/beta. JDK 17+. | Decided | Phase 0 |
| D-08 | TDLib source | Build from the official `tdlib/td` repo at the exact commit SHA pinned in `third_party/tdlib.pin` using `example/android` scripts (Java interface). No third-party AARs. Both `tools/build-tdlib.sh` and GitHub Actions consume `third_party/tdlib.pin`; record details in `docs/tdlib-notes.md`. | Decided | Phase 0 |
| D-09 | Time | All timestamps are UTC epoch milliseconds, read through an injected `Clock`. | Decided | — |
| D-10 | Integrity verification policy | Full round-trip SHA-256 verification is **mandatory in Phase 0** and **user-triggered ("Verify now") in the product**. Never automatic for the whole library. | Decided | — |
| D-11 | Release guard | A release build that includes `:provider:telegram` MUST fail unless Telegram's written approval is recorded (§11). | Decided | Phase 0 |
| D-12 | Product name | Not decided. Must not contain "Telegram" (ToS 2.3). Avoid "Vault" (Play "deceptive behavior" risk, name collisions). | Owner | Phase 4 |

---

## 3. Scope

| Domain | MVP (v1) | Deferred (v2+) |
|---|---|---|
| Gallery | Timeline (day/month headers), Albums/Folders, full-screen viewer (zoom, swipe, Media3 video), Favorites (Room-only), Search (date, filename, album), EXIF sheet, Share/Edit/Delete intents | Face/object clustering and semantic search (**must run only on local media, never on data obtained from Telegram — ToS 1.5**), built-in editor, trash vault |
| Media discovery | `MediaStore` incremental scan, ID-diff deletion detection, startup/resume reconciliation, Android 13+ granular permissions, Android 14+ partial access | SD-card / OTG hot-swap |
| Backup engine | Auto Camera backup + selected folders, excluded folders, Wi-Fi-only / mobile / charging toggles, pause/resume, manual item backup, WorkManager (auto) + UIDT (manual bulk, API 34+), crash-safe `client_tx_id` reconciliation, SHA-256 dedupe, remote-index dedupe | Multi-account, >2 GB / >4 GB splitting, "free up space" cleaner |
| Telegram provider | TDLib, phone/OTP/2FA, Saved Messages, `inputMessageDocument` + JPEG thumbnail + `#gv_v1` caption, error classification | Private archive channel, Premium UI perks |
| Cloud library & restore | Browse remote items from thumbnails, 1-tap and bulk restore, staging + SHA-256 verification + collision-safe naming | Streaming remote video, local-vs-cloud diff tool |
| Dashboard | Counts (local photos/videos, backed up, waiting, uploading, failed), last backup time, queue, partial-access banner | Analytics charts |
| Privacy | Consent screen (Option A) or client-side encryption (Option B), per D-05 | Passkey/hardware-key escrow |

---

## 4. Architecture

### 4.1 Module graph

```mermaid
flowchart TB
    APP[":app (Hilt, NavHost, WorkManager, UIDT JobService, notifications)"] --> FG[":feature:gallery"]
    APP --> FC[":feature:cloud"]
    FG --> DS[":core:designsystem"]
    FC --> DS
    FG --> MEDIA[":core:media"]
    FC --> BACKUP[":core:backup"]
    MEDIA --> DB[":core:database"]
    BACKUP --> DB
    DB --> MODEL[":core:model (pure Kotlin)"]
    BACKUP --> MODEL
    MEDIA --> MODEL
    BACKUP --> PROVIDER["BackupStorageProvider (interface in :core:backup)"]
    TG[":provider:telegram"] --> PROVIDER
    FAKE[":provider:fake"] --> PROVIDER
    ALT[":provider:webdav / sftp / smb (Plan B)"] -.-> PROVIDER
    APP --> TG
```

### 4.2 Module boundaries

| Module | Owns | MUST NOT |
|---|---|---|
| `:app` | Application, Hilt graph, navigation, WorkManager config, UIDT `JobService`, notification channels, build-time release guard | SQL, TDLib calls, state transitions |
| `:core:designsystem` | Theme, tokens, motion specs, translucent surfaces (blur only on bars, with scrim fallback) | Business logic |
| `:core:model` | Pure Kotlin/JVM: state enums, `BackupState`/`RestoreState` reducers and legal-transition tables, `ErrorClassifier`, retry policy, size limits, `Clock`. Shared by database and backup so there is no dependency cycle. | Android, Room, TDLib imports |
| `:core:database` | Room DB (WAL), DAOs, `@Transaction` coordinators, migrations, exported schemas | `MediaStore`, TDLib |
| `:core:media` | `MediaStore` scan, SHA-256 hashing (64 KiB buffers), staging copy, EXIF, thumbnails | Network, provider awareness |
| `:core:backup` | Upload/restore engines, queue draining, reconciler, `BackupStorageProvider` interface, `FaultInjector`, codecs | Any `org.drinkless.*` import |
| `:provider:telegram` | TDLib host, auth, `TdGateway` impl, uploader, index scanner, error classifier | `MediaStore`, Compose UI |
| `:provider:fake` | In-memory provider for tests and contract suite | Production use |
| `:feature:gallery` / `:feature:cloud` | UI + view-models only | DAO writes outside repositories |

**Phase 0 module subset:** `:app`, `:core:model`, `:core:database`, `:core:backup`, `:core:media` (hash/staging/thumbnail only), `:provider:telegram`, `:provider:fake`. Do not create the other modules yet.

### 4.3 Required seams (build these in Phase 0)

- **`Clock`** — injected everywhere; tests use a fake.
- **`TdGateway`** — a thin Kotlin interface over TDLib (`send`, `updates: Flow`, `authState`, …). All TDLib access goes through it. A `FakeTdGateway` and a `FaultInjectingTdGateway` implement it for tests.
- **`FaultInjector`** — debug-only. Fault points are named (see §12). Actions: `KILL_PROCESS`, `THROW`, `DELAY`, `EMIT_ERROR`. Controllable from a debug menu and from `adb` (intent extra `fault=POINT:ACTION[:arg]`). Compiled out of release builds.
- **`ObjectCodec`** — transforms outbound bytes / inbound bytes. Phase 0 ships `IdentityCodec`. Option B later swaps in AEAD without touching the engine.
- **`CaptionCodec`** — encode/decode of remote metadata. Phase 0 ships `CaptionV1` (§8.3).
- **`ThumbnailStrategy`** — decides how remote thumbnails are produced and read. Phase 0 ships `NativeJpegThumbnail`.

### 4.4 `BackupStorageProvider` contract (semantics are normative; names may be adapted)

```kotlin
interface BackupStorageProvider {
    val capabilities: ProviderCapabilities        // maxFileBytes, nativeThumbnails, serverSearch
    val authState: StateFlow<ProviderAuthState>
    suspend fun resolveDestination(target: BackupTarget): DestinationResult
    suspend fun upload(req: UploadRequest): UploadHandle        // returns only after durable hand-off
    val events: Flow<ProviderEvent>                             // Progress, Acked(txId, remoteRef), Failed(txId, error)
    suspend fun findByTx(txId: String, sinceMs: Long): RemoteLookup   // Found | NotFound | Unknown
    suspend fun scanIndex(cursor: String?, onPage: suspend (List<RemoteEntry>) -> Unit): ScanResult
    suspend fun exists(refs: List<RemoteRef>): Map<RemoteRef, Boolean>
    suspend fun download(ref: RemoteRef, dest: File, onProgress: (Long) -> Unit)
    suspend fun downloadThumbnail(ref: RemoteRef, dest: File)
    suspend fun cancel(txId: String)
}
```

A provider-neutral **contract test suite** (`ProviderContractTest`) MUST exist; `:provider:fake` passes it in Phase 0, Telegram in Phase 0 (subset that is possible live), Plan B providers later (G31).

### 4.5 Process and threading model

- One process. One TDLib `Client` per process, owned by `TdClientHost` (Application-scoped singleton). Never create two clients; never open the TDLib database from two processes (G25).
- WorkManager workers and the UIDT service obtain the provider from DI and MUST wait for `authorizationStateReady` (with timeout) before sending.
- Room access on `Dispatchers.IO`; hashing and staging on a bounded dispatcher (parallelism 2, or 1 on low-RAM).
- `JobService.onStartJob` runs on the main thread: hand work to a coroutine scope immediately.

---

## 5. Platform compatibility matrix (G1, G2, G6, G7, G8)

| Capability | API level | Rule |
|---|---|---|
| Scoped storage, `RELATIVE_PATH`, `IS_PENDING` | 29+ | Baseline when D-01 = 29. If minSdk = 26, add legacy path: `DATA` column, `WRITE_EXTERNAL_STORAGE` (≤ 28) for restore, MediaScanner. |
| `MediaStore.getGeneration()`, `GENERATION_MODIFIED`, `IS_FAVORITE`, `createDeleteRequest` | 30+ | On 29, fall back to `DATE_MODIFIED` + `_ID` diff scan. |
| `READ_MEDIA_IMAGES` / `READ_MEDIA_VIDEO`, `POST_NOTIFICATIONS` | 33+ | ≤ 32: `READ_EXTERNAL_STORAGE`. |
| `READ_MEDIA_VISUAL_USER_SELECTED` (partial access) | 34+ | Request all three media permissions together. |
| User-Initiated Data Transfer (UIDT) | 34+ | Manual bulk only. API < 34: expedited worker or a foreground service for manual bulk. |
| FGS `dataSync` time limit | 35+ | Never one long service for a whole library. Per-file units. |
| 16 KB page size | 35+ devices | All native libs (TDLib `libtdjni.so`) MUST be 16 KB aligned. |
| Play target API | — | `targetSdk = 36` for new apps and updates since 2026-08-31. |

**Restore path rules (G6):** images MUST be inserted under `DCIM/` or `Pictures/`; videos under `DCIM/` or `Movies/`. Any other original `relative_path` maps to `Pictures/Restored/<album>/` (or `Movies/Restored/<album>/`). `RELATIVE_PATH` outside the allowed roots throws.

**WorkManager rules (G7):** `ContentUriTrigger` works only on **one-time** work. Pattern: a one-time `scan-delta` work with the trigger; when it fires, run the scan, then re-enqueue itself. A separate **periodic** work (`reconcile-periodic`, 15 min–6 h flex) is the safety net. Do not put a trigger on periodic work.

**UIDT rules (G8):** the job needs a network constraint, an estimated transfer size, and a progress notification set promptly (`setNotification`). Start it only from foreground UI. Handle `onStopJob` by persisting progress; every unit is resumable.

---

## 6. Data model (Room, WAL, 7 tables)

All multi-table changes run in one `@Transaction`. Schemas are exported to `core/database/schemas/`. Room `journalMode = WRITE_AHEAD_LOGGING` explicitly.

### 6.1 `local_media`
PK `(volume_name, media_store_id)`.

| Column | Type | Notes |
|---|---|---|
| `volume_name` | TEXT NOT NULL | e.g. `external_primary` (G4) |
| `media_store_id` | INTEGER NOT NULL | |
| `content_uri`, `relative_path`, `display_name`, `mime_type` | TEXT NOT NULL | |
| `media_type` | TEXT NOT NULL | `PHOTO` \| `VIDEO` |
| `size_bytes` | INTEGER NOT NULL | |
| `date_taken_ms` | INTEGER NULL | MediaStore may report null/0 (G5) |
| `date_modified_sec`, `generation_modified` | INTEGER NOT NULL | `generation_modified` = 0 when unavailable |
| `sort_time_ms` | INTEGER NOT NULL | `coalesce(date_taken, date_added*1000, date_modified*1000)` |
| `width`, `height` | INTEGER NOT NULL DEFAULT 0 | |
| `duration_ms` | INTEGER NULL | |
| `bucket_id`, `bucket_name` | TEXT NOT NULL | |
| `is_favorite` | INTEGER NOT NULL DEFAULT 0 | Room-only; not synced to system gallery |
| `blob_sha256` | TEXT NULL | FK → `content_blobs`, `ON DELETE SET NULL` |
| `hash_status` | TEXT NOT NULL | `NONE` \| `PENDING` \| `DONE` \| `FAILED` |
| `fingerprint` | TEXT NOT NULL | `size|date_modified|generation`; unchanged fingerprint ⇒ skip rehash |
| `backup_intent` | TEXT NOT NULL | `DEFAULT` (folder rules) \| `WANT` \| `EXCLUDED` |
| `source_status` | TEXT NOT NULL | `PRESENT` \| `MODIFIED` \| `MISSING` \| `NOT_VISIBLE` |

Indices: `(bucket_id, sort_time_ms)`, `(blob_sha256)`, `(generation_modified)`, `(hash_status, backup_intent)`.

`NOT_VISIBLE` (G3): in partial-access mode, items the user did not grant disappear from queries. They MUST become `NOT_VISIBLE`, never `MISSING`, and MUST NOT affect backup records.

### 6.2 `content_blobs`
`sha256` TEXT PK (lowercase hex, 64), `size_bytes`, `mime_type`, `first_seen_at_ms`. Rename/move/duplicate links several `local_media` rows to one blob and never re-uploads. Blobs may exist with no `local_media` (remote-only items from index rebuild).

### 6.3 `backup_targets`
`target_id` TEXT PK (UUID), `provider_type`, `account_identifier` (Telegram `user_id`, never a phone number), `destination_type` (`SAVED_MESSAGES` \| `PRIVATE_CHANNEL`), `destination_chat_id` NULL, `is_active`, `status` (`ACTIVE` \| `INACTIVE_ACCOUNT_CHANGED` \| `ACCESS_LOST`), `encryption_mode` (`NONE_DISCLOSED` \| `APP_AEAD_V1`).
`UNIQUE(provider_type, account_identifier, destination_type, destination_chat_id)`.
`ACCOUNT_CHANGED` is a **target status**, not a record state (G12): logging in as another `user_id` creates a new target and deactivates the old one; old records keep their state.

### 6.4 `backup_records`
Authoritative per `(target_id, blob_sha256)`. **A record exists only after the blob is hashed** (G10). "Local only" is derived: a hashed local item with no record for the active target.

`record_id` PK; `target_id` FK; `blob_sha256` FK; `state` (§7.1); `pause_reason` NULL (`WIFI` \| `CHARGING` \| `LOW_STORAGE` \| `NO_NETWORK` \| `BATTERY_SAVER`); `client_tx_id` NULL; `remote_message_id` NULL; `remote_file_unique_id` NULL; `remote_thumb_unique_id` NULL (**not** a TDLib `file.id`, which is local to one TDLib database — G22); `remote_acknowledged_at_ms` NULL; `verified_at_ms` NULL; `last_error_code` NULL; `last_error_message` NULL (sanitized: no paths, no phone numbers); `retry_count` DEFAULT 0; `next_retry_at_ms` NULL; `updated_at_ms`.
`UNIQUE(target_id, blob_sha256)`, `UNIQUE(target_id, remote_message_id)` (multiple NULLs allowed).

### 6.5 `upload_attempts`
Immutable audit + crash-recovery log. `attempt_id` PK; `record_id` FK CASCADE; `attempt_no`; `client_tx_id` UNIQUE; `td_pending_message_id` NULL; `staged_file_path` NULL; `staged_sha256`; `staged_bytes`; `started_at_ms`; `completed_at_ms` NULL; `outcome` (`IN_FLIGHT` \| `SUCCEEDED` \| `FAILED` \| `RECONCILED_REMOTE` \| `ORPHANED` \| `CANCELLED`).

### 6.6 `restore_jobs`
`restore_id` PK; `record_id` FK; `target_display_name`; `target_relative_path`; `final_display_name` NULL; `conflict_policy` (`AUTO_RENAME` \| `ASK` \| `SKIP`); `state` (§7.2); `bytes_downloaded`; `total_bytes`; `staging_path` NULL; `restored_content_uri` NULL; `error_message` NULL; `created_at_ms`; `updated_at_ms`.

### 6.7 `sync_checkpoints`
`key` TEXT PK, `value` TEXT, `updated_at_ms`. Keys: `media.version`, `media.generation.<volume>`, `remote.index.cursor.<target_id>`.

### 6.8 Transaction contracts (names normative)

| Method | Effect (single transaction) |
|---|---|
| `enqueueBackup(blobSha, targetId)` | Create record `QUEUED`, or no-op if one exists. If the remote index already contains the blob → create as `BACKED_UP`. |
| `beginStaging(recordId)` | `QUEUED → STAGING` |
| `beginUpload(recordId, txId, stagedPath, stagedSha, stagedBytes)` | Insert attempt `IN_FLIGHT`, set record `UPLOADING` + `client_tx_id`. **MUST commit before `provider.upload()` is called** (write-ahead rule). |
| `commitAck(txId, remoteRef)` | **Idempotent.** Keyed by `client_tx_id`. Atomically applies `UPLOADING → COMMITTING → BACKED_UP` (via the pure `:core:model` reducer) inside one `@Transaction`, marks attempt `SUCCEEDED`, sets `remote_*` fields and `remote_acknowledged_at_ms`. Safe if called twice or for an unknown temp id. |
| `markFailure(txId, ClassifiedError)` | Apply §8.4 mapping. |
| `startupRecovery()` | See §8.6. |
| `applyRemoteIndexPage(entries)` | Upsert blobs and `BACKED_UP` records; advance checkpoint in the same transaction. |
| `deactivateTarget(targetId, status)` | Target status change; bulk-set non-terminal records (`AUTH_REQUIRED`, `REMOTE_ACCESS_LOST`) as applicable. |

---

## 7. State machines

### 7.1 Backup (`backup_records.state`)

**Dashboard mapping (G13):** *Backed up* = `BACKED_UP` + `INTEGRITY_VERIFIED`. There is no state named `REMOTE_ACKNOWLEDGED`; that is the *meaning* of `BACKED_UP` (`remote_acknowledged_at_ms != null`).

| From | Allowed next | Trigger notes |
|---|---|---|
| `QUEUED` | `STAGING`, `PAUSED_CONSTRAINTS`, `PAUSED_USER`, `LOCAL_SOURCE_MISSING`, `UNSUPPORTED_TOO_LARGE`, `AUTH_REQUIRED`, `REMOTE_ACCESS_LOST` | |
| `STAGING` | `UPLOADING`, `QUEUED` (source changed → rehash), `LOCAL_SOURCE_MISSING`, `PAUSED_CONSTRAINTS` (`LOW_STORAGE`), `PAUSED_USER`, `FAILED_RETRYABLE`, `UNSUPPORTED_TOO_LARGE` | copy + re-hash on staged bytes (G11, G14) |
| `UPLOADING` | `COMMITTING`, `RECONCILIATION_REQUIRED`, `RATE_LIMITED`, `FAILED_RETRYABLE`, `NEEDS_ATTENTION`, `AUTH_REQUIRED`, `UNSUPPORTED_TOO_LARGE`, `REMOTE_ACCESS_LOST`, `PAUSED_USER` (cancel-now, only after cancellation confirmed) | |
| `COMMITTING` | `BACKED_UP`, `RECONCILIATION_REQUIRED` | Entered atomically inside `commitAck` (`UPLOADING → COMMITTING → BACKED_UP`); v1 called this `VERIFYING` |
| `RECONCILIATION_REQUIRED` | `BACKED_UP`, `QUEUED`, `FAILED_RETRYABLE`, `AUTH_REQUIRED` | |
| `BACKED_UP` | `INTEGRITY_VERIFIED`, `REMOTE_MISSING`, `REMOTE_ACCESS_LOST` | |
| `INTEGRITY_VERIFIED` | `REMOTE_MISSING`, `REMOTE_ACCESS_LOST` | only after full download + SHA-256 match (`verified_at_ms`) |
| `RATE_LIMITED` | `QUEUED`, `PAUSED_USER` | `next_retry_at_ms` from server |
| `FAILED_RETRYABLE` | `QUEUED`, `NEEDS_ATTENTION`, `PAUSED_USER` | capped exponential backoff |
| `NEEDS_ATTENTION` | `QUEUED` (manual retry) | "dismiss" deletes the record (item becomes "local only") |
| `UNSUPPORTED_TOO_LARGE` | `QUEUED` (account became Premium) | dismiss deletes the record |
| `LOCAL_SOURCE_MISSING` | `QUEUED` (blob re-discovered locally) | garbage-collect after 30 days |
| `PAUSED_CONSTRAINTS` | `QUEUED`, `PAUSED_USER` | |
| `PAUSED_USER` | `QUEUED` | |
| `AUTH_REQUIRED` | `QUEUED` (re-auth as the **same** `user_id`) | applied in bulk by `deactivateTarget`/auth events |
| `REMOTE_ACCESS_LOST` | `QUEUED` (destination restored) | applied in bulk |
| `REMOTE_MISSING` | `QUEUED` (user opts to re-backup and local exists) | dismiss deletes the record |

Every transition MUST go through one pure reducer. Illegal transitions return an error and are logged; they never write. The table above is the test oracle (G11): unit tests iterate the full state × state matrix.

**Pause / cancel semantics (G17):** *Pause* stops new `STAGING` starts; an in-flight upload finishes. *Pause now* calls `provider.cancel(txId)`: only after TDLib confirms cancellation/completion may the attempt be marked `CANCELLED`, staged bytes deleted, and state set to `PAUSED_USER`. If cancellation is ambiguous, retain staged bytes and transition to `RECONCILIATION_REQUIRED` so startup recovery reconciles after restart.

### 7.2 Restore (`restore_jobs.state`)
`PENDING → DOWNLOADING → VERIFYING_HASH → RESOLVING_CONFLICT → INSERTING → COMPLETED`; error exits `FAILED_RETRYABLE`, `FAILED_PERMANENT`; user exit `CANCELLED`.

- Bytes land in app-private staging. Stream SHA-256 and compare to `content_blobs.sha256`. Mismatch: delete staging, `FAILED_RETRYABLE`, **never** touch `MediaStore`.
- Before insert, check `(relative_path, display_name)` collisions. Never overwrite. Default `AUTO_RENAME` (`IMG_1234 (1).jpg`).
- Insert with `IS_PENDING = 1`, write, set `IS_PENDING = 0`, refresh the catalog.
- A restored file is re-hashed by the scanner, matches the existing blob, and MUST NOT trigger a re-upload (tested).

---

## 8. Telegram provider (`:provider:telegram`)

### 8.1 TDLib parameters and lifecycle
- Parameters (verify field names in pinned `td_api.tl`): `api_id`, `api_hash`, `database_directory` (app-private), `files_directory`, `database_encryption_key` (32 random bytes, wrapped by Android Keystore), `use_message_database = true`, `use_file_database = true`, `use_chat_info_database = true`, `use_secret_chats = false`, `use_test_dc` (debug builds only), `system_language_code`, `device_model`, `system_version`, `application_version`.
- `TdClientHost` runs the authorization state machine: `WaitTdlibParameters → WaitPhoneNumber → (WaitEmailAddress/WaitEmailCode if asked) → WaitCode → (WaitPassword for 2FA) → Ready`. `LoggingOut`/`Closed` after having been `Ready` ⇒ engine-level `AUTH_REQUIRED` (G23).
- Keep TDLib current. An outdated TDLib can fail login with `406 UPDATE_APP_TO_LOGIN` (G25).
- `api_id`/`api_hash` come from `local.properties` → `BuildConfig`. Never committed. They are extractable from the APK; that is accepted by Telegram, but they MUST never appear in logs.
- `androidx.security:security-crypto` is deprecated: do not use it. Wrap the DB key with a Keystore AES-GCM key via a small own wrapper or Tink (G30).

### 8.2 Upload pipeline
1. `STAGING`: stream `ContentResolver.openInputStream` into app-private staging while computing SHA-256 (64 KiB buffer). Free-space preflight: require `free ≥ size + 256 MiB`, else `PAUSED_CONSTRAINTS(LOW_STORAGE)`. Compare size/`date_modified`/generation before and after. If the staged SHA-256 ≠ `blob_sha256`, the file changed: mark `local_media` `MODIFIED`, requeue for rehash (G14).
2. Generate JPEG thumbnail (≤ 320 px each side; keep ≤ 200 KB; verify limit in schema docs).
3. `beginUpload(...)` commits (write-ahead).
4. Ensure the TDLib update observer (`TdGateway.updates` collector) is active and subscribed **before** calling `sendMessage`, so an early `updateMessageSendSucceeded` or `updateMessageSendFailed` cannot be missed.
5. `sendMessage` to the Saved Messages chat (`createPrivateChat(getMe().id)`) with `InputMessageDocument`: `document = InputFileLocal(stagedPath)`, `thumbnail = InputThumbnail(InputFileLocal(thumbPath), w, h)`, `disable_content_type_detection = true`, `caption = FormattedText(text, entities = [])` (**no entity parsing**, so the JSON is stored verbatim), notifications disabled.
6. Handle updates idempotently by **`client_tx_id` parsed from the message caption**, not by TDLib temporary message id (the mapping can be lost across restarts): `updateMessageSendSucceeded` ⇒ `commitAck`; `updateMessageSendFailed` ⇒ `markFailure`.
7. Delete staged bytes only after TDLib confirms cancellation or completion and a terminal transition (`BACKED_UP`, `FAILED_*`, `CANCELLED`) commits. If cancellation is ambiguous, retain staged bytes and transition to `RECONCILIATION_REQUIRED`. `InputFileLocal` paths MUST stay valid until TDLib finishes.

**Size limits (G24):** soft pre-check at **2,097,152,000 bytes** (2000 MiB) for free accounts and **4,194,304,000 bytes** (4000 MiB) for Premium (`getMe().is_premium`). These come from Telegram's upload part-count limits (not 2/4 GiB) and were **not re-verified** when this PRD was written: confirm them against the pinned TDLib behavior in Phase 0 and record the result in `docs/tdlib-notes.md`. The server error is always authoritative.

### 8.3 Caption protocol `#gv_v1` (Option A, plaintext)

```text
#gv_v1 {"tx":"<uuid>","sha256":"<hex>","sz":3145728,"ts":1796806800000,"w":4032,"h":3024,"dur":null,"type":"image/jpeg","album":"Camera","name":"PXL_20261209_090000.jpg"}
```

- Compact UTF-8 JSON, stable key order, ≤ 1,024 characters. If too long, drop `name`, then `album`.
- `ts` = capture time (`sort_time_ms`).
- **MUST NOT** contain GPS, device serials, phone numbers or any PII.
- Parsers MUST tolerate unknown keys and malformed captions (count and skip).
- Under Option B this caption is replaced by `#gv_v2` (§9.3). A plaintext caption on an encrypted blob would defeat the encryption (G27).

### 8.4 Error classification (`updateMessageSendFailed` and request errors)

| Signal | Result |
|---|---|
| Authorization state leaves `Ready` | Engine `AUTH_REQUIRED` (bulk) |
| Code 429, or text containing `FLOOD_WAIT_<n>` / `retry after <n>` | `RATE_LIMITED`, `next_retry_at_ms = now + n*1000 + jitter(0–10 %, ≤ 30 s)`. Parse defensively; if no number found use 60 s. Verify the actual shape in pinned `td_api.tl`. |
| 400 with `FILE_PARTS_INVALID` / size text, and file ≥ 90 % of limit | `UNSUPPORTED_TOO_LARGE` |
| Other 400 (`MEDIA_INVALID`, …) | `NEEDS_ATTENTION` |
| 403 / `CHAT_WRITE_FORBIDDEN` / `CHANNEL_PRIVATE` on a non-Saved-Messages destination | `REMOTE_ACCESS_LOST` |
| Timeout, network, 5xx | `FAILED_RETRYABLE`, backoff 30 s, 2 m, 10 m, 30 m, 2 h, then 6 h cap; after 8 retries → `NEEDS_ATTENTION` |
| Staging I/O error | `FAILED_RETRYABLE` or `PAUSED_CONSTRAINTS(LOW_STORAGE)` |
| Unknown | `FAILED_RETRYABLE`; after 3 → `NEEDS_ATTENTION` |

The classifier is a pure function with table-driven unit tests.

### 8.5 Remote index and existence (G18, G20, G21, G16)
- **Rebuild / dedupe:** `scanIndex` pages through the destination chat (`searchChatMessages` with a document filter and query `#gv_v`, falling back to paged `getChatHistory`). Each page is parsed into `RemoteEntry`, applied with `applyRemoteIndexPage`, and the cursor is checkpointed. Resumable. Malformed captions are counted and skipped.
- **Reconcile lookup:** `findByTx(txId, sinceMs)` scans only messages newer than `attempt.started_at_ms − 5 min` (bounded), by search first, history window second. Server search can lag, so `NotFound` from search alone MUST fall through to the history window before it is believed.
- **Existence audit:** a low-frequency worker calls `getMessages` in batches of ≤ 100 ids; null entries ⇒ `REMOTE_MISSING`.
- **Durable ids:** TDLib `file.id` is local to one database. Persist only `remote_message_id` and `remote_file_unique_id`; re-resolve with `getMessage` after a wipe.
- **Cloud thumbnails:** message → `document.thumbnail.file` → `downloadFile`. Originals are never downloaded for browsing.

### 8.6 Startup recovery (G20)
On start, **before any retry is allowed**:
1. Every `upload_attempts` row `IN_FLIGHT` ⇒ parent record `RECONCILIATION_REQUIRED`; delete orphan staging files not referenced by an `IN_FLIGHT` attempt.
2. **Check TDLib's own pending sends** (messages in the destination chat whose sending state is pending/failed). TDLib may resume or retain unsent messages across restarts; whether it does for the pinned version MUST be established empirically in task P0-08 and recorded in `docs/tdlib-notes.md`. The reconciler MUST handle both outcomes: adopt a TDLib-resumed send (wait for its ack), or delete the pending message before re-queuing.
3. For each reconciling record: `findByTx` (and `blob_sha256` lookup in the remote index). `Found` ⇒ inside one `@Transaction`, persist the complete `remoteRef` (`remote_message_id`, `remote_file_unique_id`, `remote_thumb_unique_id`), `remote_acknowledged_at_ms`, transition state to `BACKED_UP`, and mark the `upload_attempts` row outcome as `RECONCILED_REMOTE`. `NotFound` and no TDLib pending ⇒ `QUEUED`. `Unknown` ⇒ `FAILED_RETRYABLE`.
4. Duplicate guard: a record may never be re-queued while a TDLib pending message with its `tx` exists.

---

## 9. Security and privacy

### 9.1 Threat model
Telegram cloud chats (Saved Messages included) are **not end-to-end encrypted**; local compromise of Room/TDLib files; plaintext leakage via thumbnails **and captions**; exfiltration of sessions/keys; supply-chain risk in native libraries.

### 9.2 Always
- TDLib database encrypted with a Keystore-wrapped key. No session, `api_hash` or key ever leaves the device.
- Logs: no PII, no file names, no phone numbers, no captions, no file paths. Release builds log warnings and above only.
- Backup files may contain GPS inside the EXIF of the original bytes; the consent screen MUST say so.

### 9.3 Public-release gate (D-05): Option A or Option B

**Option A — disclosed unencrypted.** Onboarding consent states that Telegram cloud storage is not E2EE and that originals (including EXIF location) are stored as-is. Native Telegram previews stay intact.

**Option B — `APP_AEAD_V1`.** Requirements (details finalized in the Phase 3 design spike):
- **Streaming AEAD only** (G28): per-segment authenticated encryption (for example Tink `StreamingAead` AES-256-GCM-HKDF with 1 MiB segments, or libsodium `secretstream`). MUST NOT use a single `Cipher.doFinal` over a large file; decrypt MUST not release plaintext before its segment verifies. XChaCha20-Poly1305 and Argon2id are **not** in Android's JCA — use libsodium or Tink plus an Argon2 binding; AES-256-GCM is the lower-friction default.
- **Key hierarchy:** random 256-bit Master Key (MK). Local wrap by Android Keystore (StrongBox/TEE when present). Recovery wrap by Argon2id-derived KEK (parameters at or above current OWASP minimums) **or** a generated 256-bit recovery key (preferred default; passphrase optional with strength check).
- **Key envelope (G29):** a versioned blob holding the recovery-wrapped MK, KDF parameters and salt, stored in the archive as a dedicated document (caption `#gv_key_v1`), so a fresh device can recover. Without it, recovery is impossible.
- **Metadata (G27):** caption becomes `#gv_v2 tx=<uuid> <base64url(AEAD(metadata_json))>`. `tx` is a random per-attempt UUID and is the only plaintext field. Remote dedupe id = `HMAC-SHA256(dedupe_key, sha256)`, never the raw SHA-256.
- **Thumbnails (G27):** `inputThumbnail` must be a valid JPEG, so an encrypted thumbnail cannot be passed through it. Plaintext thumbnails are **off by default** (opt-in, disclosed). The default encrypted design is a **thumbnail sidecar pack** (encrypted document holding many thumbnails + index). Phase 3 must spike this before committing.
- **AAD** binds the stable blob identity and format version, not the per-attempt `client_tx_id`; the header carries everything needed to decrypt (G29).
- **Lost key:** zero-knowledge; blobs are unrecoverable. UI requires explicit acknowledgment before enabling.
- Per Decision D-04, **Saved Messages** remains the active destination for all v1 builds (including Option B if selected) unless the owner explicitly amends D-04 after Telegram API Clause 3.3 review.

---

## 10. Permissions, scanning, background work

### 10.1 Media permissions
- API 33: `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`. API 34+: also `READ_MEDIA_VISUAL_USER_SELECTED`. Partial access = full read denied while selected-photos granted ⇒ non-blocking banner: *"Showing selected photos only — grant full access to back up your entire camera roll."*
- `ACCESS_MEDIA_LOCATION` only for the local EXIF sheet; never in captions.
- `POST_NOTIFICATIONS` (API 33+) requested when enabling auto-backup or starting a UIDT transfer.

### 10.2 Scanning (G3, G4, G5, G19)
1. **Delta scan** by `GENERATION_MODIFIED` (API 30+) or `DATE_MODIFIED` (API 29), per volume.
2. **ID-diff pass** at startup/resume: query `_ID` only, diff with Room. Absent ids ⇒ `MISSING` (or `NOT_VISIBLE` in partial-access mode).
3. Store `MediaStore.getVersion()` and per-volume generation in `sync_checkpoints`. A changed version ⇒ full rescan and re-match by hash.
4. **Hash lazily:** a throttled hash pass over items with `backup_intent` resolved to `WANT` (or `DEFAULT` inside backed-up folders), **newest first**, skipping items whose `fingerprint` is unchanged. Backfill progress is shown in the dashboard.

### 10.3 Background work
- **Auto:** WorkManager `CoroutineWorker`, user constraints (`UNMETERED`, optional charging), plus the one-time trigger chain and periodic reconcile from §5.
- **Manual bulk (API 34+):** UIDT. **Below 34:** expedited worker or foreground service.
- **Per-file, resumable units.** Concurrency: max **2** uploads; **1** on `isLowRamDevice` or < 4 GB RAM; files > 512 MiB stage one at a time.
- Streaming I/O in 64 KiB buffers; never `readBytes()` a video. Cap Coil caches relative to RAM.
- Notifications: transfers, failures and permission limits are always visible in the notification shade.

---

## 11. Compliance gates

Telegram API Terms of Service (fetched 2026-12-09, `core.telegram.org/api/terms`):

| Clause | Requirement | Project impact |
|---|---|---|
| 1.1 | Guard privacy; comply with Security Guidelines | TDLib DB encrypted; privacy review in Phase 4 |
| **1.3** | All basic features of the main Telegram apps must work in the client | **Primary risk:** a gallery-first client with no chat UI |
| **1.4** | No actions on the user's behalf without knowledge and consent; no interference with basic Telegram functionality | Consent screen before any upload; visible notifications (P6) |
| **1.5** | No use of Telegram-obtained data to train or run AI/ML | Deferred AI features run only on local media (§3) |
| 2.1–2.4 | Own `api_id`; prominent disclosure in store listing and in-app; no "Telegram" in title (except "Unofficial …"); no Telegram logo | Naming, store listing, onboarding |
| 3.3 | Channel-content apps must support official sponsored messages | Applies if a private channel archive is used |
| 4.1–4.2 | 10-day cure period, then API revocation and store takedown | Plan B must be shippable |

**Release gate policy**
1. Store listing, open-source status, sideloading or a token chat screen are **not** exemptions.
2. **[HUMAN]** Before any public release, send Telegram a written description of the product (gallery-first TDLib client; Saved Messages only; no peer chat UI) asking whether 1.3 permits it and whether 3.3 applies to a personal archive channel. The agent drafts the letter (`docs/telegram-tos-inquiry.md`); a human sends it. **No answer = not approved.**
3. **Enforced in the build (D-11):** `release-gates.properties` holds `telegram_tos_written_approval=false`. A Gradle task `verifyReleaseGates` is wired into every release assemble/bundle task. If `:provider:telegram` is on the release classpath and the flag is not `true`, the build fails with an explanatory message. Flipping the flag requires a link to the written approval in `RELEASE_GATES.md`.
4. If approval is not granted: keep the gallery and all `:core:*` modules, remove `:provider:telegram`, and ship a Plan B provider (WebDAV / SFTP / SMB) through `BackupStorageProvider`. The contract suite (§4.4) and `:provider:fake` keep the interface honest. A WebDAV provider spike is scheduled at the end of Phase 2 so Plan B is real before the gate answer arrives.
5. **Honest expectation:** treat approval as uncertain. Nothing built in Phases 0–2 depends on Telegram being approved.

---

## 12. Test strategy and fault injection

| Layer | What | Where |
|---|---|---|
| Unit (JVM) | Reducers (full state matrix), error classifier, caption codec, retry/backoff, size limits, `Clock`-driven timers | `:core:backup` |
| Database | Room in-memory tests, migrations, transaction atomicity, uniqueness constraints | `:core:database` (instrumented or Robolectric) |
| Instrumented | Staging/hash, upload pipeline against `FakeTdGateway`, startup recovery | `:app` androidTest |
| Live Telegram | Phase 0 T0 scenarios on the **Telegram test DC** | manual + scripted via `adb` |
| Contract | `ProviderContractTest` against every provider | per provider |
| Performance | Macrobenchmark (`StartupTimingMetric`, `FrameTimingMetric`) | Phase 1+ |

**Telegram test DC (G26):** set `use_test_dc = true` (debug only). Test phone numbers `99966XYYYY` (X = DC 1–3) log in with code `XXXXX` (X repeated; some builds use six repeats). **[HUMAN]** creates and keeps the test account; never store anything private there. If the test DC rejects the project `api_id`, record it in `docs/tdlib-notes.md` and raise a human task.

**Fault points** (`FaultInjector`): `AFTER_STAGING_BEFORE_BEGIN_UPLOAD`, `AFTER_BEGIN_UPLOAD_BEFORE_SEND`, `AFTER_TD_SEND_BEFORE_DB_COMMIT`, `BEFORE_ACK_COMMIT`, `DURING_DOWNLOAD`, `DURING_RESTORE_INSERT`. Emitted errors: `FLOOD_WAIT(seconds)`, `AUTH_LOST`, `FILE_TOO_BIG`, `NETWORK_DROP`. Real `FLOOD_WAIT` cannot be forced on demand, so exit criteria that need it use the injector; a live attempt is best-effort.

---

## 13. Phases and measurable acceptance

### Phase 0 — Feasibility and gates (current)
**Deliverable:** one-activity Compose harness + `:provider:telegram` + Room prototype, built through prompts `/p0-00 … /p0-11`.
**Harness screens:** auth (phone/OTP/2FA); pick files with the system Photo Picker (no storage permission needed); enqueue; live queue list from Room; debug panel (fault injection, test-DC toggle, wipe Room, wipe everything); "Reconcile now"; "Rebuild index from Telegram"; "Download + verify".

| Test | Pass criteria |
|---|---|
| **T0-1 Build** | TDLib built from pinned commit with NDK ≥ r28; `libtdjni.so` for `arm64-v8a` is 16 KB aligned (`LOAD` segments `p_align = 0x4000`); app starts and reports the TDLib version. |
| **T0-2 Auth** | Phone + OTP + 2FA succeed on the test DC; after force-stop and cold start the session is `Ready` with no re-login; DB key is Keystore-wrapped. |
| **T0-3 Upload** | 1 original JPEG + 1 video land in Saved Messages as documents with JPEG thumbnail and `#gv_v1` caption; record reaches `BACKED_UP`. |
| **T0-4 Crash after send** | Kill the process at `AFTER_TD_SEND_BEFORE_DB_COMMIT`; after restart the reconciler ends in `BACKED_UP` with exactly **1** remote message for that SHA-256. Repeat **10 times**: 0 duplicates, 0 lost. |
| **T0-5 Other kill points** | Each fault point in §12 recovers to a correct state; no orphan staging files after recovery. |
| **T0-6 Rate limit** | Injected `FLOOD_WAIT(n)` ⇒ `RATE_LIMITED` with `next_retry_at_ms` within `[now+n s, now+1.1·n s+30 s]`; item resumes and completes after the window. |
| **T0-7 Rebuild + restore** | (a) Wipe Room only, rebuild index from captions, download one original, SHA-256 matches. (b) **[HUMAN-assisted]** wipe app data entirely, re-login, rebuild, download: SHA-256 matches. |
| **T0-8 TDLib pending-send experiment** | `docs/tdlib-notes.md` records what the pinned TDLib does with unsent messages after a kill, and the reconciler handles it (G20). |
| **T0-9 Reducers** | Table-driven tests cover every legal and illegal transition in §7.1; classifier tests cover every row of §8.4. |
| **T0-10 Release guard** | `assembleRelease` fails with the flag `false`, passes with `true` (verified in a scratch copy, then restored to `false`). |
| **T0-11 Human gates** | `docs/telegram-tos-inquiry.md`, `RELEASE_GATES.md`, `docs/HUMAN_TASKS.md` (api_id, test account, ToS mail, trademark/name clearance) exist and are accurate. |

Phase 0 ends with `docs/phase0-report.md` (evidence per test, deviations, open risks). The owner accepts it before Phase 1.

### Phase 1 — Local-first gallery
`:core:designsystem`, `:core:media`, `:feature:gallery`: Timeline (Paging 3 over Room), Albums, zoomable viewer, Media3 playback, Favorites, Search, EXIF sheet, partial-access banner, delete/share/edit intents (Android 11+ `createDeleteRequest`).
**Acceptance (reference device: mid-range arm64, 6 GB RAM, API 34; low-RAM profile: 3 GB):** on a 10,000-item synthetic library, `FrameTimingMetric` P95 frame overrun ≤ 0 ms on 60 Hz and P99 ≤ 4 ms while scrolling; median `timeToInitialDisplay` ≤ 500 ms over 10 warm cold-starts (index cached); full partial-access support; no item marked `MISSING` when the user narrows access.

### Phase 2 — Persistent backup engine and dashboard
`:core:backup` full engine, WorkManager and UIDT workers, dashboard, discreet status pill, OEM battery guidance, `ProviderContractTest` + WebDAV spike.
**Acceptance:** 10 consecutive random process kills during a 200-file batch ⇒ 0 duplicate remote messages, 0 lost queue items; auto-backup respects Wi-Fi/charging constraints; staging never exceeds the free-space guard.

### Phase 3 — Cloud library, restore, optional encryption
Cloud grid from remote thumbnails, 1-tap and bulk restore, collision-safe insertion, on-demand "Verify now", and Option B if chosen (design spike first).
**Acceptance:** restoring 50 mixed photos/videos with filename collisions ⇒ 100 % SHA-256 match, 0 silent overwrites, 0 corrupt `MediaStore` entries under simulated network drops; restored files are not re-uploaded.

### Phase 4 — Hardening and release gate
TalkBack audit, RTL and large-font checks, Room migration tests, OWASP MASVS review, final package id and name (D-03, D-12), Play listing (ToS 2.2 disclosure), and the **Telegram gate**: ship `:provider:telegram` only with written approval recorded; otherwise ship Plan B.

---

## 14. Repository conventions

```text
/
├─ .github/workflows/
│  ├─ build-apk.yml                  # Push/PR CI: tests + arm64-v8a & universal debug APKs + manifest
│  └─ release-apk.yml                # Protected manual/tag release APKs (gated by verifyReleaseGates)
├─ AGENTS.md
├─ RELEASE_GATES.md
├─ release-gates.properties
├─ local.properties.example          # TG_API_ID, TG_API_HASH (real file is git-ignored)
├─ third_party/tdlib.pin             # Committed TDLib commit SHA, NDK/OpenSSL versions, ABIs, flags
├─ gradle/libs.versions.toml
├─ app/  core/{model,database,backup,media,designsystem}/  provider/{telegram,fake}/  feature/{gallery,cloud}/
├─ tools/                            # build-tdlib.sh, check-16kb.sh, kill-loop.sh
└─ docs/
   ├─ PRD_v2.md  PHASE0_PROMPT_PACK.md
   ├─ DECISIONS_LOG.md  HUMAN_TASKS.md
   ├─ tdlib/td_api.tl
   ├─ tdlib-notes.md  phase0-report.md  telegram-tos-inquiry.md
```

- Dependency allowlist: Apache-2.0, MIT, BSD, ISC, BSL-1.0 (TDLib). **No AGPL/GPL code.** Immich is study-only (AGPL-3.0). Record each new dependency's license in `docs/DECISIONS_LOG.md`.
- Do not ship Apple fonts, icons or assets; use open-licensed fonts (G34).
- Commits: one per prompt step, conventional style (`feat(core-backup): …`). The build and unit tests MUST pass at every commit.
- APK vs. AAB packaging: Gradle `splits { abi { enable true; universalApk true } }` produces directly installable **`arm64-v8a` split APKs** and **universal APKs** for GitHub distribution/sideloading (Play Store AABs remain supported for Phase 4). Ship `arm64-v8a` and `armeabi-v7a` in release, and `x86_64` only in debug builds.

### 14.1 GitHub Actions CI/CD & APK Distribution
- **Workflow 1 — `.github/workflows/build-apk.yml` (Push / Pull Request CI):**
  - Least-privilege `permissions: { contents: read }`. Pin every GitHub Action to a reviewed immutable commit SHA (never mutable `@v4` tags).
  - Restore/build TDLib using `third_party/tdlib.pin`. Cache key MUST include: `TDLIB_COMMIT`, `NDK_VERSION`, `OPENSSL_VERSION`, Android SDK/toolchain, ABI list, build flags, and `runner.os`/`runner.arch`. Validate cached native outputs (`libtdjni.so` per ABI + Java bindings) and run `tools/check-16kb.sh` on every packaged ABI.
  - Normal PR/debug builds MUST succeed without `TG_API_ID`/`TG_API_HASH`; never expose repository secrets to untrusted `pull_request` workflows and never log them.
  - Run `./gradlew testDebugUnitTest assembleDebug` using Android's standard debug signing.
  - Verify both the `arm64-v8a` debug APK and universal debug APK exist and pass APK sanity checks (`aapt2 dump badging` / zip verification).
  - Generate `build-manifest.json` (repository commit SHA, build type, TDLib commit, NDK version, APK filenames) and upload both APKs + manifest as GitHub Actions Artifacts.
- **Workflow 2 — `.github/workflows/release-apk.yml` (Protected Manual / Tag Release):**
  - Triggered only via `workflow_dispatch` or `v*` tag on protected branches/environments (`permissions: { contents: write }`, pinned immutable action SHAs).
  - Reads `TG_API_ID`, `TG_API_HASH`, and private keystore credentials (`RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`) exclusively from GitHub Actions Secrets. Never commit signing material.
  - Keep `telegram_tos_written_approval=false` in git; CI MUST NEVER modify `release-gates.properties` automatically. Release builds run `verifyReleaseGates` and fail cleanly unless the gate is explicitly satisfied.
  - When permitted, verify both signed release APKs (`arm64-v8a` + universal) + `build-manifest.json` and attach them to the GitHub Release.

---

## 15. Open items

| Item | Owner | Blocks | Path |
|---|---|---|---|
| Telegram 1.3 / 3.3 clarification | Human | Public release with TDLib | Letter drafted in Phase 0; Plan B otherwise |
| `api_id` / `api_hash`, test-DC account | Human | T0-2 onward | `docs/HUMAN_TASKS.md` |
| Min SDK (D-01) | Owner | Phase 1 | Confirm 29 or revert to 26 |
| Option A vs B (D-05) | Owner | Phase 3 | Decide after Phase 0 report |
| Option B thumbnail design (sidecar pack) | Agent spike | Phase 3 | Phase 3 design spike |
| Final name and package id (D-03, D-12) | Owner / Legal | Phase 4 | WIPO, trademark, Play, GitHub, domain checks |
| AREA repository verification | Developer | Version pins/checklists | Informational; does not block Phase 0 |
| Apple design reference repository | Owner | Final design tokens | Adapt principles only; no Apple assets |

---

## Appendix A — Gap register (v1 → v2)

| ID | Gap in v1 | Resolved in |
|---|---|---|
| G1 | Min SDK 26 vs APIs that need 29/30/33/34; no fallback matrix | §2 D-01, §5 |
| G2 | Target SDK 35 is stale (Play requires 36 since 2026-08-31); 16 KB page size for native libs | §2 D-02, §5, T0-1 |
| G3 | Partial access would be read as deletion; delta scan cannot see deletions | §6.1, §10.2 |
| G4 | MediaStore ids/generations are per volume and reset with the provider | §6.1, §10.2 |
| G5 | NOT NULL columns vs real MediaStore nulls | §6.1 |
| G6 | Restore paths outside allowed roots throw | §5 |
| G7 | Content-URI triggers don't work on periodic work | §5 |
| G8 | UIDT constraints; no manual-bulk path below API 34 | §5, §10.3 |
| G9 | No Paging 3, blur budget or benchmark method | §2 (D-06), §4.2, §13 |
| G10 | `blob_sha256 NOT NULL` vs pre-hash states | §6.4, §7.1 |
| G11 | No staging state; missing transitions; unreachable `REMOTE_ACCESS_LOST` | §7.1 |
| G12 | `ACCOUNT_CHANGED` is target-level; auth/access loss are bulk events | §6.3, §7.1 |
| G13 | `REMOTE_ACKNOWLEDGED` vs `BACKED_UP`; stale example timestamp | §7.1, §8.3 |
| G14 | Staging doubles disk use; no preflight | §8.2 |
| G15 | `INTEGRITY_VERIFIED` has no trigger policy | §2 D-10 |
| G16 | `REMOTE_MISSING` detection undefined | §8.5 |
| G17 | Pause/cancel semantics undefined | §7.1 |
| G18 | No remote-index dedupe | §6.8, §8.5 |
| G19 | Eager hashing cost and backfill order undefined | §10.2 |
| G20 | TDLib pending-message persistence vs reconciler; ack handler fragility | §8.2, §8.6, T0-8 |
| G21 | Unbounded / undefined remote scan | §8.5 |
| G22 | TDLib `file.id` is not durable | §6.4, §8.5 |
| G23 | Auth errors come from authorization state; `retry_after` parsing; ambiguous 400 mapping | §8.1, §8.4 |
| G24 | Send flags, caption parsing, thumbnail limits, size constants (2000/4000 MiB) | §8.2 |
| G25 | No official AAR; stale TDLib breaks login; single-client rule | §2 D-08, §4.5, §8.1 |
| G26 | No test infrastructure; FLOOD_WAIT/kill not deterministic | §4.3, §12 |
| G27 | Option B leaks via plaintext caption/thumbnail; thumbnails cannot be encrypted through `inputThumbnail` | §8.3, §9.3 |
| G28 | Single-shot AEAD cannot stream-verify; XChaCha/Argon2id not in JCA | §9.3 |
| G29 | Wrapped-key location undefined; AAD tied to per-attempt tx id | §9.3 |
| G30 | `security-crypto` deprecated; secret handling | §8.1 |
| G31 | ToS 1.4/1.5 missed; no enforced gate; no second provider to validate the interface | §11, §4.4 |
| G32 | Codename collisions and "vault" connotation; package id immutable | §2 D-03, D-12 |
| G33 | Exit criteria ambiguous (Room vs session wipe; human task); acceptance not measurable | §13 |
| G34 | Apple assets; dependency licenses; "ABI-split AAB" wording | §14 |
