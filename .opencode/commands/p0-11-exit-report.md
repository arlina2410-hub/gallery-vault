---
description: "Phase 0 step 11: run all T0 tests, produce evidence report, no new features"
agent: build
---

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
