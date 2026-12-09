---
description: "Phase 0 step 7: upload engine, Telegram uploader, ack/failure handling, rate-limit, pause/cancel"
agent: build
---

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
