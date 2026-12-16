# Phase 1 Audit — GalleryVault

Snapshot of the real repository at commit `3db8932` (`docs: add Phase 1 UI spec`), 2026-12-16.
Items that P1 changes are marked **P1 action** and recorded in `docs/DECISIONS_LOG.md` and
`docs/design/DEPENDENCIES.md`.

## 1. Modules

Included in `settings.gradle.kts` (7 modules):

| Module | Type | Role in code |
|---|---|---|
| `:app` | Android application | `GalleryVaultApp` (Hilt, Room, `TdClientHost`, `UploadEngine`, `RestoreEngine`, startup recovery), `MainActivity` Phase 0 harness, debug-only fault/dump receivers, `verifyReleaseGates`. |
| `:core:model` | Kotlin/JVM | State enums, reducers, `LegalTransitions`, `ErrorClassifier`, `RetryPolicy`, `SizeLimits`, `Clock`, `RemoteIndex`, `UploadStager`, `BackupTargetRegistrar`. No Android imports. |
| `:core:database` | Android library (KSP, Room) | `GalleryDatabase` (version 1), 7 entities/DAOs, `Converters`, `@Transaction` coordinators (`BackupTransactions`, `RestoreTransactions`, `RoomBackupTargetRegistrar`), exported schema `core/database/schemas/com.example.gallerypoc.core.database.GalleryDatabase/1.json`. |
| `:core:backup` | Android library (+ `testFixtures`) | Provider-neutral `BackupStorageProvider`, `ReconciliationSource`, codecs, `UploadEngine`, `StartupRecovery`, `RestoreEngine`, debug/release `FaultInjector`, `ProviderContractTest`; `verifyNoTdlibImports` guard. |
| `:core:media` | Android library | `StreamingSha256` (64 KiB buffers), `StagingManager`, `ThumbnailGenerator`, `MediaUploadStager`, `PickedMediaEnqueuer`. |
| `:provider:telegram` | Android library | Single-process `TdClientHost`, `TdGateway`, FIFO/live scanning, `TelegramBackupStorageProvider`, `TdDatabaseKeyStore`, TDLib Java/native source set wiring. |
| `:provider:fake` | Android library | In-memory `FakeBackupProvider` and contract test. |

Missing at this snapshot: `:core:designsystem`, `:feature:gallery` (`:core:media` already exists).
**P1 action:** create the two missing modules and include all three in `settings.gradle.kts`.

## 2. SDK and toolchain versions (at snapshot)

- **SDK:** `minSdk = 29` everywhere; `targetSdk = 36` in `:app`; `:app` `compileSdk = 37`
  with `compileSdkMinor = 1`; all library modules `compileSdk = 36`.
- **Gradle:** wrapper `gradle-9.9.3-bin.zip`.
- **AGP:** `9.5.3`. **Kotlin:** `2.5.0`. **KSP:** `2.3.15`. **Hilt:** `2.61`.
- **Compose:** BOM `2026.12.00` (UI/runtime/foundation `1.13.1`, Material3 `1.5.0`), Compose
  compiler plugin `2.5.0`.
- **Other:** `androidx.core:core-ktx` `1.19.1`, `activity-compose` `1.13.0`, lifecycle `2.11.1`,
  Room `2.8.5`, WorkManager `2.12.0`, coroutines `1.11.0`, JUnit `4.13.2`, Robolectric `4.18.1`.
- No Paging, Room Paging, Coil 3, Haze, Telephoto, Media3 or DataStore entries exist in
  `gradle/libs.versions.toml`.

**P1 action:** set `compileSdk = 36` and `targetSdk = 36` on `:app` and all modules. The latest
stable Compose BOM (`2026.12.00`), `core-ktx` `1.19.1`, Coil `3.6.0+` and Haze `1.7.3+` require
`compileSdk = 37`; under `compileSdk = 36` the toolchain stays at the pinned versions and those
libraries are pinned to their latest stable `compileSdk = 36`-compatible releases (details in
`docs/design/DEPENDENCIES.md`).

## 3. `local_media` schema (Room version 1)

Source: `core/database/src/main/kotlin/com/example/gallerypoc/core/database/entity/LocalMediaEntity.kt`
and exported schema `1.json`. Primary key: composite `(volume_name, media_store_id)`.

| Column | SQLite type / nullability | Default | Notes |
|---|---|---|---|
| `volume_name` | TEXT NOT NULL | — | PK part; e.g. `external_primary`; picker uses `picker`. |
| `media_store_id` | INTEGER NOT NULL | — | PK part. |
| `content_uri` | TEXT NOT NULL | — | Content URI (`content://...`). |
| `relative_path` | TEXT NOT NULL | — | Folder path. |
| `display_name` | TEXT NOT NULL | — | File name (never logged). |
| `mime_type` | TEXT NOT NULL | — | MIME type. |
| `media_type` | TEXT NOT NULL | — | Enum name: `PHOTO`, `VIDEO` (`Converters` stores `Enum.name`). |
| `size_bytes` | INTEGER NOT NULL | — | Byte size. |
| `date_taken_ms` | INTEGER NULL | NULL | MediaStore may report null/0. |
| `date_modified_sec` | INTEGER NOT NULL | — | Seconds. |
| `generation_modified` | INTEGER NOT NULL | — | `0` when unavailable. |
| `sort_time_ms` | INTEGER NOT NULL | — | See definitions below. |
| `width` | INTEGER NOT NULL | `0` | |
| `height` | INTEGER NOT NULL | `0` | |
| `duration_ms` | INTEGER NULL | NULL | Video duration. |
| `bucket_id` | TEXT NOT NULL | — | Folder identifier (unique per volume in MediaStore, stored as string). |
| `bucket_name` | TEXT NOT NULL | — | Display folder name. |
| `is_favorite` | INTEGER NOT NULL | `0` | Room-only boolean, not synced to system gallery. |
| `blob_sha256` | TEXT NULL | NULL | FK → `content_blobs.sha256` (`ON UPDATE NO ACTION ON DELETE SET NULL`). |
| `hash_status` | TEXT NOT NULL | — | Enum: `NONE`, `PENDING`, `DONE`, `FAILED`. |
| `fingerprint` | TEXT NOT NULL | — | See definitions below. |
| `backup_intent` | TEXT NOT NULL | — | Enum: `DEFAULT`, `WANT`, `EXCLUDED`. |
| `source_status` | TEXT NOT NULL | — | Enum: `PRESENT`, `MODIFIED`, `MISSING`, `NOT_VISIBLE`. |

Indices (exported and created by Room):

1. `index_local_media_blob_sha256` on `(blob_sha256)`.
2. `index_local_media_bucket_id_sort_time_ms` on `(bucket_id, sort_time_ms)`.
3. `index_local_media_generation_modified` on `(generation_modified)`.
4. `index_local_media_hash_status_backup_intent` on `(hash_status, backup_intent)`.

No index exists on `(sort_time_ms, media_store_id)`; P4's required ordering
`sort_time_ms DESC, media_store_id DESC` is not backed by a dedicated index (P3 may add one by
additive migration if measurements require it). There is no `date_added` column, although PRD
§6.1 uses `date_added` in the `sort_time_ms` formula and PHASE1_UI P6 sorts by date added.

### Database version and export

- `GalleryDatabase` is Room `@Database(..., version = 1, exportSchema = true)`.
- KSP sets `room.schemaLocation = $projectDir/schemas`.
- Exported schema: `core/database/schemas/com.example.gallerypoc.core.database.GalleryDatabase/1.json`
  (identity hash `83331f7227c936c3ea84c4c7a4b79bd6`).
- `GalleryDatabase.open` sets `WRITE_AHEAD_LOGGING`; there are no migrations or
  destructive-migration fallbacks.
- Seven tables: `local_media`, `content_blobs`, `backup_targets`, `backup_records`,
  `upload_attempts`, `restore_jobs`, `sync_checkpoints`.

## 4. Definitions in current code

- **`fingerprint`:** `PickedMediaEnqueuer` writes
  `"${before.sizeBytes}|${before.dateModifiedSec}|${before.generationModified}"` — i.e. decimal
  `size|date_modified_seconds|generation`. This matches PRD §6.1's
  `size|date_modified|generation`. It is a TEXT column only; no other producer/consumer exists yet.
  Unchanged fingerprint is meant to skip rehash in P3, but there is no rehash code in Phase 0.
- **`sort_time_ms`:** actually set to `clock.nowMs()` at pick/enqueue time in
  `PickedMediaEnqueuer` (line 58), not computed from media dates. `MediaUploadStager` passes
  `media.sortTimeMs` through as the caption `ts`. PRD §6.1 defines it as
  `coalesce(date_taken, date_added*1000, date_modified*1000)`, which requires `date_added` (not in
  the current table). PHASE1_UI P3 says "Keep the existing definition of `sort_time_ms`", which is
  therefore ambiguous/in conflict with PRD §6.1; P3 must settle it before indexing.
- **`source_status`:** enum `SourceStatus { PRESENT, MODIFIED, MISSING, NOT_VISIBLE }`
  (`core/model/.../ModelEnums.kt`), stored as enum name TEXT NOT NULL. `PickedMediaEnqueuer`
  creates rows as `PRESENT`. `LocalMediaDao` provides:
  - `updateSourceStatus(volumeName, mediaStoreId, status)`;
  - `markModifiedForRehash(...)` → `source_status = 'MODIFIED'`, `hash_status = 'PENDING'`;
  - `markNotVisible(volumeName, mediaStoreIds)` → sets `NOT_VISIBLE` only;
  - `findFirstByBlob` filters `source_status = 'PRESENT'`; `observeAll` has no status filter.
  `MediaUploadStager` calls `BackupTransactions.markLocalSourceModified` on `SourceChanged`
  (sets `MODIFIED` + hash `PENDING`).
- **`NOT_VISIBLE`:** defined as the partial-access state (PRD G3) for rows whose MediaStore IDs
  were not granted/disappeared while in partial-access mode; it must never be treated as
  `MISSING` and must never touch backup records. Current `LocalMediaDao.markNotVisible` updates
  only `local_media` (no backup-record writes), but no caller invokes it yet and queries do not
  exclude `NOT_VISIBLE`; P3 must reconcile and filter it. `MISSING`/`NOT_VISIBLE` are never
  deleted by any Phase 0 code.

## 5. Phase 0 harness and tests

- **Harness UI:** `app/src/main/kotlin/com/example/gallerypoc/MainActivity.kt`
  (`HarnessScreen`: TDLib version, test-DC toggle, Telegram auth form, Photo Picker enqueue,
  upload queue/fault panels, cloud index/restore/wipe controls).
- **Application wiring:** `app/src/main/kotlin/com/example/gallerypoc/GalleryVaultApp.kt`
  (singletons, startup recovery, test-DC pref, `wipeRoomOnly`, `wipeEverything`).
- **Debug-only receivers:** `app/src/debug/kotlin/com/example/gallerypoc/debug/`
  (`DebugFaultEntryPoint`, `DebugStateDump`) registered in `app/src/debug/AndroidManifest.xml`.
- **JVM unit tests:** `core/*/src/test`, `provider/*/src/test` (177 tests reported passing in
  `docs/phase0-report.md`, 2026-12-14); no tests exist under `app/src/test`.
- **Instrumented tests (not run; no device/emulator, H-5):**
  `core/media/src/androidTest` (3 classes), `provider/telegram/src/androidTest` (2 classes).
- **Test fixtures:** `core/backup/src/testFixtures/.../ProviderContractTest.kt`.
- **Host caveat:** `third_party/tdlib` Java/native outputs are git-ignored; local builds rely on
  TDLib Java stubs under `third_party/tdlib/java` while `libtdjni.so` is absent (H-6).
- **Harness/docs tooling:** `tools/{build-tdlib.sh,check-16kb.sh,kill-loop.sh,verify-index-restore.sh}`,
  live checklists in `docs/HUMAN_TASKS.md`, Phase 0 report in `docs/phase0-report.md`.

## 6. Conflicts with `docs/PHASE1_UI.md`

| # | Conflict / gap | Detail and P1 handling |
|---|---|---|
| 1 | `compileSdk` target | PHASE1_UI P1 requires `compileSdk = 36` and `targetSdk = 36`; `:app` is at `compileSdk = 37.1` because catalog Compose BOM `2026.12.00` and `core-ktx` `1.19.1` require API 37. PRD D-02 allows latest-stable requirements (`>= 36`), while P1 fixes 36. **P1 action:** set 36 and pin latest stable versions that compile against 36. |
| 2 | Latest-stable dependency versions need API 37 | Coil `3.6.0`–`3.7.0` and Haze `1.7.3`–`2.3.0` (and Compose BOM `2026.08.00+`, `core-ktx 1.19.x`) declare `minCompileSdk=37`. **P1 action:** use `compileSdk 36`-compatible stable pins (Compose BOM `2026.06.01`, `core-ktx 1.18.0`, Coil `3.5.0`, Haze `1.7.2`) and document deviations. |
| 3 | Missing modules | PHASE1_UI P1 asks for `:core:designsystem`, `:core:media`, `:feature:gallery` if missing. Only `:core:media` exists; PRD §4.2 said not to create the others in Phase 0. **P1 action:** create `:core:designsystem` and `:feature:gallery` scaffolds. |
| 4 | Backup UI still on main screen | Phase 1 scope forbids backup screens, upload buttons, Telegram login UI and placeholders. The current main screen *is* the Phase 0 backup/upload/auth harness (`MainActivity`). P1 must keep it working; P4/P7 replace/relocate it to debug-only Settings > Developer Diagnostics. **P1 action:** keep it, only add insets/back handling. |
| 5 | Edge-to-edge not handled | Enforced edge-to-edge (API 35+/target 36) is not implemented: no `enableEdgeToEdge()` and content has only `padding(24.dp)`; it would draw under system bars/IME. **P1 action:** call `enableEdgeToEdge()` and apply `safeDrawingPadding()`; `adjustResize` for IME. |
| 6 | Predictive back not declared | Manifest has no `android:enableOnBackInvokedCallback`; default Activity back is used (no `onBackPressed` override). **P1 action:** opt in explicitly; no custom back handling exists to migrate. |
| 7 | `sort_time_ms` ambiguity | Current value is `clock.nowMs()` (pick time), not PRD's `coalesce(date_taken, date_added*1000, date_modified*1000)`; `date_added` column does not exist. PHASE1_UI P3 says "keep existing definition", conflicting with PRD §6.1. **P3 update:** resolved for MediaStore rows as `date_taken_ms` when non-null and > 0, else `date_modified_sec * 1000` (existing schema has no `date_added`); see `DECISIONS_LOG.md` 2026-12-17. P6 may add `date_added` by additive migration if needed. |
| 8 | Missing `date_added` for P6 sort | P6 needs sort by date added; `local_media` has `date_taken_ms` and `date_modified_sec` but no `date_added`/`date_added_ms`. **Open for P3/P6:** additive migration. |
| 9 | `NOT_VISIBLE` not yet applied | Enum/DAO exist, but no sync code calls `markNotVisible`; queries do not filter `NOT_VISIBLE`, and `observeAll` includes every status. PRD G3 requires filtering in partial access and no backup-record mutation. **P3 update:** `MediaIndexer` now marks absent rows `NOT_VISIBLE` in partial/no-access mode (never `MISSING`, never deleted) and re-reads them by ID on regrant; P4 queries must still filter `NOT_VISIBLE` (and `MISSING`) out of visible grids. |
| 10 | Paging order index | P4 requires `ORDER BY sort_time_ms DESC, media_store_id DESC` plus unique stable keys; existing indices do not cover it, and `(sort_time_ms, media_store_id)` can collide across volumes because PK is `(volume_name, media_store_id)`. **Open for P3/P4** (index/migration and tie-break consideration). |
| 11 | Media permissions absent | Manifest only has `INTERNET` and `ACCESS_NETWORK_STATE`; no `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED` (API 34+), older `READ_EXTERNAL_STORAGE`, or `ACCESS_MEDIA_LOCATION`. Phase 0 uses Photo Picker only. **P3 update:** manifest now declares the four media read permissions from PRD §10.1; runtime request UI/banner and `ACCESS_MEDIA_LOCATION` (P5/P7) remain open. |
| 12 | Harness compile footprint | `MainActivity` includes backup/auth/upload panels unconditionally in main source set; PHASE1_UI P7 wants harness debug-only in Settings. **Open for P7.** |
| 13 | Design system not built | App uses bare `MaterialTheme` and `Theme.Material.Light.NoActionBar`; no `:core:designsystem`, tokens, glass, fonts, or icons exist; no Nippo/Inter files are present. PHASE1_UI P2/P3 implement these. **P1 action:** module scaffold + dependencies only; no Apple assets/fonts. |
| 14 | New dependencies absent | Catalog has no Paging, Room Paging, Coil 3, Haze, Telephoto, Media3 or DataStore. **P1 action:** add catalog entries and `docs/design/DEPENDENCIES.md`; preserve `:core:media` free of network/provider deps by placing UI/loader/playback libs in `:feature:gallery`/`:core:designsystem`. |
| 15 | CI SDK package mismatch | `.github/workflows/build-apk.yml` and `release-apk.yml` install `platforms;android-37.1 build-tools;37.0.0`; this matches the old `:app` 37.1 but not the P1 `compileSdk 36` requirement. **P1 action:** request `platforms;android-36 build-tools;36.0.0`. Note: TDLib cache/build step (`H-6`) is an existing CI failure independent of this change. |
| 16 | Review skill not tracked correctly | `.agents/skills/apple-design` was cloned untracked; `.gitignore` did not ignore it and no `docs/design/SKILL_VERSION` existed. **P1 action:** ignore the folder and record clone SHA `eb3fb3a0dccdd957c53a48a28c258cd9163d942b`. |
| 17 | Device verification impossible | PHASE1_UI's "install over the Phase 0 build" check cannot run here: no emulator/device attached (H-5) and native TDLib is absent (H-6). Local gate can only compile/run JVM tests. **Open (human):** H-5. |
| 18 | Phase 1 spec note vs PRD_v2 | The PHASE1_UI preamble says PRD v1 says target 35; the repo's `docs/PRD_v2.md` already pins `targetSdk 36` (D-02). No code conflict, recorded here for completeness. |
| 19 | PRD "7th table"/fields confirmation | The spec says the 7th table, `fingerprint`, `sort_time_ms` and `NOT_VISIBLE` came from a brief and P1 confirms them. Confirmed: 7 tables exist; `local_media` has all listed columns/indices/FK; `fingerprint` and `sort_time_ms` exist (with semantics caveats #7–#9 above); `SourceStatus.NOT_VISIBLE` exists. |

## 7. P1 setup outcome

Applied after this baseline snapshot (commit 2 of P1, see `docs/DECISIONS_LOG.md` 2026-12-16):
`:app` and all modules use `compileSdk = 36` and `targetSdk = 36`; Compose BOM `2026.06.01`
(UI `1.11.4`, Material3 `1.4.0`), `core-ktx 1.18.0`, Coil `3.5.0` and Haze `1.7.2` are the
compileSdk-36-compatible pins. `:core:designsystem` and `:feature:gallery` are created and
included; the catalog adds Paging `3.5.3`, Room Paging `2.8.5`, Coil 3 `3.5.0` (compose/video),
Haze `1.7.2`, Telephoto `0.19.0` (zoomable Coil 3/flick), Media3 `1.11.1` (ExoPlayer/UI) and
DataStore `1.3.0`. `MainActivity` calls `enableEdgeToEdge()` and wraps the harness in
`safeDrawingPadding()`; the manifest opts into predictive back
(`android:enableOnBackInvokedCallback="true"`) and `adjustResize`; both GitHub workflows request
`platforms;android-36 build-tools;36.0.0`.

See `docs/design/DEPENDENCIES.md`, `docs/design/SKILL_VERSION`, and the P1 commits for details.
Items #4, #7–#13 and #17–#19 remain open for later prompts/human tasks; #14–#16 are applied and
#19 is confirmed.
