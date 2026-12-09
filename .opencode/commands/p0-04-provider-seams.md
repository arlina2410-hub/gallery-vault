---
description: "Phase 0 step 4: BackupStorageProvider, TdGateway, FaultInjector, codecs, fake provider + contract tests"
agent: build
---

Mode: build agent. Execute directly; do not write a plan and wait.

**Read first:** `docs/PRD_v2.md` §4.3, §4.4, §8.3, §12.

**Do**
1. In `:core:backup`: `BackupStorageProvider` and its neutral types (`UploadRequest`, `UploadHandle`, `ProviderEvent`, `RemoteRef`, `RemoteEntry`, `RemoteLookup`, `ProviderCapabilities`, `ProviderAuthState`) following PRD §4.4 semantics. No Telegram types.
2. `FaultInjector` (debug-only; release build gets a no-op). Fault points and actions per PRD §12; controllable via an intent extra `fault=POINT:ACTION[:arg]` handled in a debug-only entry point, plus a debug panel hook. Release builds MUST not contain the injector logic.
3. Codecs: `ObjectCodec` + `IdentityCodec`; `CaptionCodec` + `CaptionV1` exactly per §8.3 (compact JSON, stable order, ≤ 1,024 chars, truncate `name` then `album`, tolerate unknown keys, reject/skip malformed, never emit GPS/PII); `ThumbnailStrategy` interface.
4. `:provider:fake`: in-memory provider with scriptable behavior (delays, failures, FLOOD_WAIT, "TDLib resumes pending sends after restart" on/off) and an abstract `ProviderContractTest` suite in `:core:backup` test fixtures that the fake passes.
5. In `:provider:telegram`: the internal `TdGateway` interface (send request, observe updates, auth state) plus `FakeTdGateway` and `FaultInjectingTdGateway`. No real TDLib calls yet.
6. Tests: `CaptionV1` round trips (including unicode names, 1,024-char limit, malformed input), contract suite on the fake, `FaultInjector` unit tests.

**Verify:** `./gradlew testDebugUnitTest`.

**Done when:** `:core:backup` compiles with zero `org.drinkless` imports (add a Gradle/Lint or test check that fails if one appears).

**Commit:** `feat(core-backup): provider contract, fault injector, caption codec`
