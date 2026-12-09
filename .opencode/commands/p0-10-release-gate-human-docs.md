---
description: "Phase 0 step 10: enforced Telegram release gate, ToS inquiry draft, human task list"
agent: build
---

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
