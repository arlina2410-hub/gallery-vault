# TDLib build notes

Source of truth for all native inputs: `third_party/tdlib.pin`. Rebuild with
`tools/build-tdlib.sh`; verify alignment with `tools/check-16kb.sh`.

| Item | Value |
|---|---|
| TDLib version | 1.8.71 |
| TDLib commit | `b04fce43724cbbe58646f8a1966bb8fc9c3c2a6d` |
| Pinned schema | `docs/tdlib/td_api.tl` (same commit) |
| Android NDK | `28.2.13676358` (r28c) |
| OpenSSL | `openssl-3.5.10` (LTS, static) |
| Android API level | 29 |
| ABIs | `arm64-v8a`, `armeabi-v7a`, `x86_64` (debug) |
| Build flags | `-DCMAKE_BUILD_TYPE=RelWithDebInfo -DTD_ENABLE_PCH=ON -DTD_ENABLE_LTO=OFF` |
| Build host | Windows 10 x64 + WSL2 Ubuntu 26.04, 4 GB RAM |
| Build date (UTC) | pending |

LTO is disabled for Phase 0 because the 4 GB build host cannot link TDLib with
full LTO reliably. The official `example/android` scripts are still used; the
script removes the hardcoded `-flto -Oz` when `BUILD_FLAGS` contains
`TD_ENABLE_LTO=OFF`. Re-enable it for release builds on a machine with enough
RAM, then update the pin, the notes and the cache key.

## 16 KB alignment

`tools/check-16kb.sh` runs `llvm-readelf -lW` and requires every `LOAD` segment
to have `p_align >= 0x4000`.

| ABI | LOAD `p_align` | Result |
|---|---|---|
| `arm64-v8a` | pending | pending |
| `armeabi-v7a` | pending | pending |
| `x86_64` | pending | pending |

## T0-1 evidence

Pending on-device/emulator run. The harness shows `TDLib <version>` on the
main screen after `TdClientHost` calls `getOption("version")` on the
process-wide client.

## T0-2 evidence (auth + Keystore)

Pending live run on the test DC (H-1, H-2, H-5). The exact steps and expected
results are in `docs/HUMAN_TASKS.md` under "Live T0-2 run". Local evidence:
`TdAuthStateMapperTest`, `FakeTdGatewayAuthFlowTest`, `TdlibDirectoriesTest`
and `TdDatabaseKeyStoreTest` (instrumented; compiled, not yet run).

## Open experiments
