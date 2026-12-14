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

The TDLib build script adds `-Wl,-z,max-page-size=16384` to the `tdjni` linker
options for `armeabi-v7a`. NDK r28 already aligns the other configured ABIs, but
32-bit ARM needs this explicit linker option.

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

### T0-8 — TDLib pending-send behaviour (pending live)

Pinned TDLib `1.8.71` (`b04fce43724cbbe58646f8a1966bb8fc9c3c2a6d`). The live observation is
**not run**: no credentials (H-1/H-2), no device (H-5) and no built TDLib outputs (H-6).

Fake evidence is complete. `FakeTdGateway.simulateRestart()` scripts the three outcomes the
pinned client may produce, and the reconciler branches are covered by:

- `TdGatewayReconciliationSourceTest` — resumed send is found by `findByTx`; a retained
  pending send is reported through `pendingSends()` and is not returned as `Found`; a failed
  pending send is deleted; a dropped send leaves neither a remote message nor a pending send.
- `StartupRecoveryTest` — resumed ⇒ `BACKED_UP` + `RECONCILED_REMOTE`; retained ⇒ adopted and
  never re-queued; failed ⇒ deleted before `QUEUED`; delete failure or an unavailable pending
  check ⇒ `FAILED_RETRYABLE`, never a duplicate.

Behaviour to record during the live run (steps in `docs/HUMAN_TASKS.md`, "Live T0-8 run"):
whether TDLib **resumes**, **retains** or **drops** the unsent message after `sendMessage` and a
process kill, with and without network, and the resulting `getChatHistory(onlyLocal = true)`
sending state. Record sanitized output only (state names, counts, no captions or file names).

### T0-4 / T0-5 — live kill loops (pending live)

`tools/kill-loop.sh` runs the 10× `AFTER_TD_SEND_BEFORE_DB_COMMIT:KILL_PROCESS` loop, or
`--all-faults` for every PRD §12 point. It prompts for one harness enqueue per iteration
(`UploadEngine` starts only after startup recovery). Not run here: no device/credentials and no
TDLib outputs. The JVM equivalents of the recovery paths are covered by `StartupRecoveryTest`.

## Phase 0 findings summary (pinned schema vs. live observation)

| Topic | Pinned `docs/tdlib/td_api.tl` (`v1.8.71`) | Live observation status |
|---|---|---|
| **Pending-send behaviour (T0-8)** | `messageSendingStatePending` and `messageSendingStateFailed(error, can_retry, ..., retry_after:double)` exist in `td_api.tl`; `getChatHistory(only_local = true)` exposes local pending/failed messages. | **Pending live run** (H-1/H-2/H-5/H-6). Fake coverage complete in `TdGatewayReconciliationSourceTest` and `StartupRecoveryTest`. |
| **`FLOOD_WAIT` error shape (T0-6)** | `error code:int32 message:string = Error`; `messageSendingStateFailed` also carries `retry_after:double`. `ErrorClassifier` parses `FLOOD_WAIT_<n>` and `retry after <n>` on `code == 429` or message text, defaulting to `60 s` with `0–10%` jitter capped at `30 s`. | **Pending live run** (`FaultInjector` + `UploadEngineTest` verified the 60 s window with `FakeBackupProvider`). |
| **Thumbnail limits (`inputThumbnail`)** | `inputThumbnail` spec in `td_api.tl` requires JPEG (or WEBP for stickers), `< 200 KB`, width/height `<= 320` (use `0` if unknown). `ThumbnailGenerator` enforces `<= 320 px` and `<= 200,000 B` (quality `90→10`, then `0.75x` shrink). | **Pending live server acceptance** (H-1/H-2/H-5/H-6). `JpegSizeFitterTest` passes on JVM; `ThumbnailGeneratorInstrumentedTest` is compiled but not run on device (H-5). |
| **Upload size limits (G24)** | `SizeLimits` pre-checks `2,097,152,000 B` (2000 MiB free) and `4,194,304,000 B` (4000 MiB Premium via `user.is_premium`); `TelegramBackupStorageProvider.upload` rejects above limit with `400 FILE_TOO_BIG` before calling `send`, while server size errors remain authoritative. | **Pending live confirmation** against test/prod DC (H-1/H-2/H-5/H-6). |
| **16 KB alignment (T0-1)** | `third_party/tdlib.pin` pins NDK `28.2.13676358` (r28c) and `ABIS="arm64-v8a armeabi-v7a x86_64"`. | **Pending build** — Windows host cannot build TDLib; GitHub Actions run `49268165439` failed in `Validate cache or build TDLib` (raw log requires repo admin access). |

