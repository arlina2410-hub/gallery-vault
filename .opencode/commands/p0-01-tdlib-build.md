---
description: "Phase 0 step 1: reproducible TDLib build, 16 KB alignment, JNI smoke test"
agent: build
---

Mode: build agent. Execute directly; do not write a plan and wait.

**Read first:** `docs/PRD_v2.md` §2 (D-08), §5, §8.1; `AGENTS.md`.

**Do**
1. Select a single TDLib commit SHA once, commit it in `third_party/tdlib.pin` alongside `NDK_VERSION` (r28+), `OPENSSL_VERSION`, `ABIS`, and `BUILD_FLAGS`. Clone `https://github.com/tdlib/td` **outside** the repo (for example `~/build/td`) at that exact pinned SHA and follow its `example/android/README.md` (`check-environment.sh`, `fetch-sdk.sh` or an existing SDK, `build-openssl.sh`, `build-tdlib.sh`, **Java interface**) so native libraries are 16 KB aligned. On Windows use WSL2 or the official Dockerfile.
2. Write `tools/build-tdlib.sh` consuming `third_party/tdlib.pin` (never floating `master`). Output goes to `third_party/tdlib/` (git-ignored): `libs/<abi>/libtdjni.so` and `java/org/drinkless/tdlib/{Client,TdApi}.java`.
3. Copy the scheme file to `docs/tdlib/td_api.tl` (committed, for grepping and for pinning).
4. Wire into `:provider:telegram`: `jniLibs` for `arm64-v8a` and `armeabi-v7a` (and `x86_64` for debug only), Java sources via `srcDir`. Fail the Gradle build with a clear message if `third_party/tdlib/` is missing.
5. Write `tools/check-16kb.sh` that runs `llvm-readelf -lW` on each `libtdjni.so` and fails unless every `LOAD` segment has alignment `0x4000` (or larger). If alignment fails, rebuild with a newer NDK or add `-Wl,-z,max-page-size=16384` to the linker flags and rebuild.
6. Smoke test in the harness: create a TDLib client, call `getOption("version")` and show the result.
7. Create `.github/workflows/build-apk.yml` (push/PR CI): pin all GitHub Actions to reviewed immutable commit SHAs with least-privilege `permissions: { contents: read }`; cache TDLib outputs keyed by `third_party/tdlib.pin` (`TDLIB_COMMIT`, `NDK_VERSION`, `OPENSSL_VERSION`, SDK/toolchain, ABI list, build flags) + `runner.os`/`runner.arch`; validate cached native outputs and run `tools/check-16kb.sh` on every packaged ABI; run `./gradlew testDebugUnitTest assembleDebug` without requiring `TG_API_ID`/`TG_API_HASH`; verify both `arm64-v8a` and universal debug APKs exist and pass APK sanity checks; generate `build-manifest.json` (repo SHA, build type, TDLib commit, NDK version, APK filenames) and upload both APKs + manifest as artifacts.
8. Create `docs/tdlib-notes.md` with: TD commit hash, NDK and OpenSSL versions, build date, alignment result per ABI, `docs/tdlib/td_api.tl` path, and a section "Open experiments" (empty for now).

**Verify:** `tools/check-16kb.sh` passes; `./gradlew assembleDebug`; the harness shows the TDLib version on a device or emulator.

**Done when:** PRD test **T0-1** passes and is evidenced in `docs/tdlib-notes.md`.

**Commit:** `feat(provider-telegram): reproducible TDLib build and JNI smoke test`
