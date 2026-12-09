---
description: "Phase 0 step 9: remote index rebuild from captions, thumbnails, download + SHA-256 verified restore"
agent: build
---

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
