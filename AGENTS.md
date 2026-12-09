# AGENTS.md — Project GalleryVault (codename)

Native Android gallery (Kotlin, Compose) with discreet personal-cloud backup through a replaceable `BackupStorageProvider` (Telegram/TDLib first, Plan B WebDAV/SFTP/SMB).

## Mode: build, not plan
- You are the **build agent**. Implement directly. **Do not enter plan mode, do not write a plan and wait for approval.** The plan is pre-approved: `docs/PRD_v2.md` plus the active `/p0-XX` command.
- If the repo contains `1skill.md` (root or `skills/`), read it first and follow it. For Phase 0 it does **not** require a separate planning step; `docs/PRD_v2.md` is the approved plan.
- Work in small steps. After each step: build, run the relevant tests, commit.

## Source of truth (highest first)
1. `docs/PRD_v2.md` 2. the active `/p0-XX` command 3. this file 4. your assumptions.

## When something is unclear
Take the default from PRD §2 (Decisions Register), append one line to `docs/DECISIONS_LOG.md` (date, decision, why), and keep going. Ask the human only for **[HUMAN]** items, by writing them to `docs/HUMAN_TASKS.md` and continuing with whatever is unblocked. Never fake a human step (accounts, OTP, legal mail, trademark).

## Hard rules
- **Never invent APIs.** For TDLib, grep `docs/tdlib/td_api.tl` of the pinned commit before using any class, field or function. For Android/Jetpack, check the dependency's real signatures.
- **Module boundaries** (PRD §4.2): `:core:backup` MUST NOT import `org.drinkless.*`. All TDLib access goes through `TdGateway`. Only repositories/`@Transaction` coordinators write to Room.
- **Write-ahead rule:** commit `beginUpload` to Room before calling `provider.upload()`. Ack handling is idempotent and keyed by `client_tx_id`.
- **Local and remote are independent:** nothing deletes a local file as a side effect of backup.
- **Privacy:** no PII in logs, captions, crash messages. No file names, paths, phone numbers, GPS, `api_hash`, session data or keys in logs. Captions follow PRD §8.3 exactly.
- **Secrets:** `TG_API_ID` / `TG_API_HASH` live only in `local.properties` (git-ignored) for local builds or GitHub Actions Secrets for protected CI/release builds → `BuildConfig`. Commit `local.properties.example` only. Never expose secrets to untrusted PR workflows and never log them.
- **Time:** inject `Clock`; never call `System.currentTimeMillis()` in business logic.
- **Dependencies:** latest *stable* only, pinned in `gradle/libs.versions.toml`. Allowed licenses: Apache-2.0, MIT, BSD, ISC, BSL-1.0. **No AGPL/GPL code.** Immich is study-only. No Apple fonts/assets. No `androidx.security:security-crypto` (deprecated).
- **TDLib:** build from official `tdlib/td` at the exact commit pinned in `third_party/tdlib.pin`; no third-party AARs. One `Client` per process.
- **CI/CD & APKs:** pin GitHub Actions to reviewed immutable commit SHAs with least-privilege `permissions:`. CI must never flip `telegram_tos_written_approval`.
- **Telegram branding:** the word "Telegram" never appears in the app title; no Telegram logo.
- **Release gate:** `:provider:telegram` must never reach a release build unless `release-gates.properties` has `telegram_tos_written_approval=true` with proof linked in `RELEASE_GATES.md`. Do not flip that flag yourself.

## Definition of done (every step)
- `./gradlew assembleDebug testDebugUnitTest` passes.
- New logic has tests (reducers, classifier, codecs are table-driven JVM tests).
- No TODO left without a matching line in `docs/HUMAN_TASKS.md` or `docs/DECISIONS_LOG.md`.
- One conventional commit per step, e.g. `feat(core-backup): backup state reducer`.

## Style
Kotlin official style; explicit visibility; no `!!` outside tests; sealed types for states and errors; Flow for streams; structured concurrency (no `GlobalScope`).

## Report format when a step ends
Three lines max: what was built, what was verified (commands + result), what is blocked (with `HUMAN_TASKS.md` entry if any).
