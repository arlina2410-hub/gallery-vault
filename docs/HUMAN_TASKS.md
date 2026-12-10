# Human tasks

Items marked **[HUMAN]** cannot be faked or automated by the build agent. The agent
continues with everything unblocked and links each item to the step that needs it.

| ID | Task | Needed by | Status |
|---|---|---|---|
| **H-1** | Create a Telegram application at <https://my.telegram.org> with the owner's own `api_id` / `api_hash` (ToS 2.1) and put them in `local.properties` only. Never commit them. | `/p0-05` (auth) onward | **Open** |
| **H-2** | Create and keep a Telegram **test-DC** account (`use_test_dc = true`, debug only). PRD §12 / G26. Never store anything private there. If the test DC rejects the project `api_id`, record it in `docs/tdlib-notes.md` and report back. | `/p0-05` (auth), live scenarios | **Open** |
| **H-3** | Send the written ToS inquiry to Telegram (clauses 1.3 and 3.3), drafted in `docs/telegram-tos-inquiry.md`, and record the answer in `RELEASE_GATES.md` with proof. No answer = not approved. | Public release with `:provider:telegram` | **Open** — draft not written yet (`/p0-10`) |
| **H-4** | Name and trademark clearance for the final product name and package id (D-12, D-03): WIPO/trademark, Play Store, GitHub, domain. The name must not contain "Telegram"; avoid "Vault". | Phase 4 / first Play upload | **Open** |
| **H-5** | Provide an emulator or physical device (prefer arm64, API 34+) for install checks, process-kill loops and live kill tests (T0-4, T0-5). | `/p0-08` onward | **Open** — none currently attached |
| **H-6** | TDLib native builds on this Windows host must run in **WSL2 Ubuntu** or with the official TDLib Dockerfile: the Windows side has no `cmake`, `php`, `perl`, `gperf`, NDK r28+, or cmdline-tools. Install the NDK and toolchain there. | `/p0-01` (TDLib build) | **Open** |
| **H-7** | Run the live T0-2 auth check on the test DC using the steps below and record the result in `docs/tdlib-notes.md`. Requires H-1 credentials, H-2 test account, H-5 device. | `/p0-05` (auth) | **Open** — pending credentials/device |

## Live T0-2 run (auth on the test DC)

Prerequisites: H-1 (`TG_API_ID` / `TG_API_HASH` in `local.properties`), H-2 (test-DC
account), H-5 (device or emulator).

1. Build and install the debug app. Expected: the auth panel is shown; without
   credentials it instead shows "Telegram credentials are missing" and the app does
   not crash.
2. Turn on **Use Telegram test DC**, then restart the app. Expected: the toggle stays
   on and the app uses `filesDir/tdlib/test/`.
3. Enter the test phone number `99966XYYYY` (X = test DC 1–3). Expected: the panel asks
   for the login code, not for a password yet.
4. Enter the OTP `XXXXX` (X repeated; some builds use six repeats). Expected: either the
   `Ready` state, or the 2FA password field when the account has a password.
5. If asked, enter the 2FA password. Expected: `Signed in as user <id>` (Premium flag may
   be either), and a `backup_targets` row with `provider_type=telegram`,
   `account_identifier=<user_id>`, `destination_type=SAVED_MESSAGES`, `is_active=1`,
   `status=ACTIVE`.
6. Force-stop and cold start the app (`adb shell am force-stop com.example.gallerypoc`,
   then relaunch). Expected: `Ready` without a phone number or OTP.
7. Tap **Log out**. Expected: `SignedOut` and no crash.
8. With a second test account, restart and sign in. Expected: the old target becomes
   `is_active=0`, `status=INACTIVE_ACCOUNT_CHANGED`; the new user id gets a new target.
   Old `backup_records` stay untouched.
9. Keystore check (device required): `./gradlew :provider:telegram:connectedDebugAndroidTest`.
   Expected: `TdDatabaseKeyStoreTest` passes; the wrapped key in SharedPreferences is not
   the raw 32-byte key and reloads to the same bytes.
