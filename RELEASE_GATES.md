# Release gates

This file records the evidence required before any public release. The
machine-readable switch is `release-gates.properties` (currently
`telegram_tos_written_approval=false`). CI must never modify that file.

## Telegram API client gate (D-11, PRD §11)

**Status: NOT APPROVED.** `:provider:telegram` must not reach a release build,
a store listing, or a public sideload until every item below is checked and the
written approval is linked here.

| # | Gate | Owner | Status | Evidence link / record | Date |
|---|---|---|---|---|---|
| G-1 | ToS inquiry sent to Telegram Support using `docs/telegram-tos-inquiry.md` (clauses 1.3 and 3.3) | Human (owner) | ☐ Not sent | Copy of message / ticket ID / URL | |
| G-2 | Written response received from Telegram | Human (owner) | ☐ Not received | Durable link to the response | |
| G-3 | Telegram's answer on **ToS 1.3**: does it permit a gallery-first client without a chat UI? | Human (owner) | ☐ Not answered | Quote and link | |
| G-4 | Telegram's answer on **ToS 3.3**: does it apply to a personal archive channel? | Human (owner) | ☐ Not answered | Quote and link | |
| G-5 | Store-listing disclosure that the app uses the Telegram API (**ToS 2.2**) | Owner | ☐ Not prepared | Play listing text / screenshot | |
| G-6 | No "Telegram" in the app title (**ToS 2.3**; "Unofficial …" exception reviewed) | Owner | ☐ Not verified | Title / listing screenshot | |
| G-7 | No Telegram logo or branded asset (**ToS 2.4**) | Owner | ☐ Not verified | Asset audit link | |
| G-8 | Consent screen before any upload, including Telegram-cloud-not-E2EE and EXIF disclosure (**ToS 1.4**) | Owner / agent | ☐ Not implemented | Screen links and test evidence | |
| G-9 | No AI/ML processing of Telegram-obtained data; future features run only on local media (**ToS 1.5**) | Owner | ☐ Not implemented | Feature audit / test evidence | |
| G-10 | Plan B provider ready through `BackupStorageProvider` (WebDAV / SFTP / SMB) | Owner / agent | ☐ Not ready | Provider contract test / spike link | |

### How to flip the flag

1. Complete G-1 to G-10. **No answer from Telegram means not approved.**
2. Put the durable evidence link for G-2 in this file, then summarize the answer
   to 1.3 and 3.3 next to it.
3. Only a human flips `telegram_tos_written_approval=true` in
   `release-gates.properties`, in the same commit that updates this file.
4. Never flip the flag to make CI pass. CI only verifies it.

### Build enforcement

`./gradlew :app:assembleRelease` (and every `:app` release
`assemble` / `bundle` / `publish` task) depends on `:app:verifyReleaseGates`.
That task reads the repository-root `release-gates.properties`, checks whether
`:provider:telegram` is on the release runtime classpath, and fails the build
unless the flag is exactly `true`. Debug builds are unaffected.

## Other release gates

| Gate | Owner | Status | Evidence / decision |
|---|---|---|---|
| Final package id frozen before first Play upload (D-03) | Owner | ☐ Not decided | Record in `docs/DECISIONS_LOG.md` |
| Final product name and trademark clearance (D-12) | Owner / legal | ☐ Not decided | WIPO, India TM, Play, GitHub, domains |
| TDLib pinned commit and 16 KB-aligned native libraries (T0-1) | Agent / owner | ☐ Not verified | `third_party/tdlib.pin`, `tools/check-16kb.sh` output |
| Play target API 36 and current TDLib | Owner | ☐ Pending release build | Build manifest / Play Console |
| Store listing, privacy policy and permissions disclosure | Owner | ☐ Not prepared | Play Console draft |
