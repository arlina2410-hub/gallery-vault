---
description: "Phase 0 step 8: startup recovery, TDLib pending-send experiment, kill-loop automation"
agent: build
---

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
