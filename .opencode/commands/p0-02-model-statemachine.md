---
description: "Phase 0 step 2: pure-Kotlin enums, reducers, error classifier, retry policy, Clock + table-driven tests"
agent: build
---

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
