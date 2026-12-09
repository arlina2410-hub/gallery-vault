---
description: "Phase 0 step 3: Room schema (7 tables), DAOs, transaction coordinators, tests"
agent: build
---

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
