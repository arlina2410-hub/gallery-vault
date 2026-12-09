---
description: "Phase 0 step 5: TdClientHost, auth state machine, Keystore-wrapped DB key, harness auth UI"
agent: build
---

Mode: build agent. Execute directly; do not write a plan and wait.

**Read first:** `docs/PRD_v2.md` §4.5, §8.1, §9.2, §11; `docs/tdlib/td_api.tl` (grep every call you use).

**Do**
1. `TdClientHost` (Application singleton): creates the single `Client`, exposes `TdGateway`, runs `setTdlibParameters` with the fields **actually present in the pinned schema** (`api_id`, `api_hash`, directories, `database_encryption_key`, message/file/chat-info DB flags, `use_test_dc` in debug only, device/system/app info). Use separate database directories for production DC and test DC.
2. Generate a 32-byte random database key and wrap it with an Android Keystore AES-GCM key through a small own wrapper (not `security-crypto`). Never log the key.
3. Map TDLib authorization states to `ProviderAuthState`: phone → (email states if requested) → code → password (2FA) → ready; `LoggingOut`/`Closed` after `Ready` ⇒ `AUTH_REQUIRED`. Logout supported.
4. After `Ready`: `getMe`, store `user_id` as `account_identifier`, `is_premium`, resolve the Saved Messages chat with `createPrivateChat`, and create/activate the `backup_targets` row (`SAVED_MESSAGES`). A different `user_id` ⇒ `deactivateTarget(old, INACTIVE_ACCOUNT_CHANGED)` and a new target.
5. Harness UI: test-DC toggle (debug), phone, code, 2FA password, logout. Never log or persist the phone number or code.
6. If `TG_API_ID`/`TG_API_HASH` are empty, the UI shows a clear "configure local.properties" message instead of crashing; add the item to `docs/HUMAN_TASKS.md`.

**Verify:** unit tests for state mapping with `FakeTdGateway`; an instrumented test for the Keystore wrapper; then the live check on the test DC (**[HUMAN]** supplies OTP/2FA: write the exact steps and expected results into `docs/HUMAN_TASKS.md` if credentials are not available).

**Done when:** PRD test **T0-2** passes live, or is marked "pending live run" with the fake-gateway evidence complete.

**Commit:** `feat(provider-telegram): TdClientHost, auth flow, Keystore-wrapped DB key`
