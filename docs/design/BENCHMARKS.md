# Phase 1 performance: synthetic stress data, StrictMode, Macrobenchmarks and Baseline Profiles

This file gives the exact commands for the P8 checks on a physical phone. No device was
attached in this workspace (H-5), so **no numbers below were measured here**; the targets are
the acceptance targets, not results.

## 1. Build variants and why synthetic data is debug-only

- **`debug`** — includes the P8 debug-only pieces: the 50,000-row synthetic seeder and
  receiver, the in-memory `synthetic://` placeholder Coil fetcher, StrictMode and the Phase 0
  diagnostic harness. It is a stress/talkback build, not a performance measurement build.
- **`benchmarkRelease`** — a debug-signed, non-debuggable clone of `release` created by the
  `androidx.baselineprofile` plugin for Macrobenchmark runs. It contains the release source
  set only: no seeder/receiver, no StrictMode, and the release `addVariantImageComponents`
  stub registers no synthetic fetcher. Never distribute it; it only exists so a local phone
  can install a release-like APK without the release keystore.
- **`nonMinifiedRelease`** — the second debug-signed profiling clone, used by the
  Baseline Profile producer (`:benchmark`) during profile collection.
- **`release`** — the distributable variant. `assembleRelease` still depends on
  `verifyReleaseGates` and fails until `telegram_tos_written_approval=true` is recorded in
  `RELEASE_GATES.md` (do not flip it without written approval). The profiling clones are not
  part of the distribution gate.

The synthetic dataset is deliberately **not** used for Macrobenchmark/Baseline Profile runs.
Synthetic rows have `volume_name = "debug_synthetic"` and `content_uri =
"synthetic://media/debug_synthetic/<id>"`, served only by the debug placeholder fetcher. A
release-like build has no placeholder fetcher and would try to resolve that URI with
`ContentResolver`. Use real media on the phone with a warm index for the release-target
benchmarks; use the debug seed for database/grid stress and TalkBack/TalkBack font checks.

## 2. Debug-only synthetic seeder (50,000 rows)

The seeder writes only rows whose `volume_name` is `debug_synthetic` (IDs start at
`9_000_000_000_000`, `backup_intent = EXCLUDED`, no blob hash, `hash_status = NONE`). It
deletes/replaces only that volume, never real MediaStore rows, and `MediaIndexer`'s
reconciliation never marks synthetic rows `MISSING` (covered by
`MediaIndexerTest.mediaStoreSyncNeverTouchesDebugSyntheticRows` and
`DebugSyntheticSeederTest`).

Two equivalent entry points in a debug build:

1. **On-screen:** Library overflow → Settings → Developer → Diagnostics → Synthetic media
   (debug) → **Seed 50,000** or **Remove synthetic**.
2. **Over adb:**

```bash
# Seed/replace 50,000 synthetic rows (count is optional; 1..200000)
adb shell am broadcast -a com.example.gallerypoc.DEBUG_SEED_SYNTHETIC \
  -p com.example.gallerypoc --ei count 50000

# Read the sanitized status counts written to files/debug/synthetic-seed.json
adb shell run-as com.example.gallerypoc cat files/debug/synthetic-seed.json

# Remove every synthetic row (real rows stay untouched)
adb shell am broadcast -a com.example.gallerypoc.DEBUG_CLEAR_SYNTHETIC \
  -p com.example.gallerypoc
```

`files/debug/synthetic-seed.json` contains only `ok`, `action`, `volume_name`,
`requested_count`, `synthetic_rows`, `total_rows` and `generated_at_ms` — no media names,
paths or other PII. The receiver lives in the debug manifest only (`app/src/debug`).

## 3. Debug StrictMode

`GalleryVaultApp.onCreate()` calls `installVariantStrictMode()`. In debug it installs:

- `ThreadPolicy`: `detectDiskReads`, `detectDiskWrites`, `detectNetwork`, `penaltyLog`.
- `VmPolicy`: `detectLeakedClosableObjects`, `penaltyLog`.

Release (and both profiling clones) compile the no-op `VariantHooks.kt` and install nothing.
Watch violations in logcat while scrolling, seeding, opening the viewer and rotating:

```bash
adb logcat -c
adb logcat -s StrictMode:V
```

Violations are warnings only (`penaltyLog`), never crashes. Expected result: no main-thread
disk/network or leaked-closable reports during ordinary Library/Albums/Search/Viewer use
after the first launch; a leak or main-thread read found here should be fixed in the owning
step, not silenced.

## 4. Phone prerequisites

- Physical Android phone with **USB debugging** enabled and authorized (`adb devices`
  shows `device`). API 29+ for the app; **API 33+ recommended** (API 34+ preferred) because
  Baseline Profile collection through `BaselineProfileRule` needs API 33+ or a rooted device
  on older releases.
- Screen unlocked, stay-awake enabled, animations at system defaults for the benchmark run.
- A real gallery on the phone: a few hundred photos/videos spanning several days/months
  gives the timeline something to scroll. Use **test copies only** for anything destructive.
- Full media access for the app. Grant from the phone UI on first launch, or over adb:
  - API 33+:
    ```bash
    adb shell pm grant com.example.gallerypoc android.permission.READ_MEDIA_IMAGES
    adb shell pm grant com.example.gallerypoc android.permission.READ_MEDIA_VIDEO
    ```
  - API 29–32:
    ```bash
    adb shell pm grant com.example.gallerypoc android.permission.READ_EXTERNAL_STORAGE
    ```
- **Warm index:** launch the installed build once, wait until the timeline stops filling
  (media index batch sync complete), scroll through a few screens, then press Home. The
  benchmarks do not re-index from scratch inside the measured window.

## 5. Macrobenchmarks (`:benchmark` module)

Module: `:benchmark` (`com.android.test`, target `:app`, self-instrumenting, debug-signed
AAR dependencies catalogued in `gradle/libs.versions.toml`):

- `StartupBenchmark.coldStartupToFirstContent` — `StartupTimingMetric`, `StartupMode.COLD`,
  `CompilationMode.Partial()`, 10 iterations, waits for the `timeline_grid` resource id.
  `LibraryScreen` calls `reportFullyDrawn()` after the first timeline content frame, so
  `timeToFullDisplayMs` is the cold-start-to-first-thumbnail metric.
- `TimelineScrollBenchmark.timelineScroll` — `FrameTimingMetric`, `StartupMode.WARM`,
  `CompilationMode.Partial()`, 5 iterations, then flings the timeline grid down three times
  and up once (falls back to a swipe if the resource id is not exposed).

Build/install the release-like target and run the tests with the phone attached:

```bash
# From the repo root, with ANDROID_HOME/platform-tools on PATH.
adb devices

# Optional explicit install; connectedBenchmarkReleaseAndroidTest also installs app + test APK.
./gradlew :app:installBenchmarkRelease

# Grant permissions + warm the index once (commands in section 4).

# Run both Macrobenchmarks on the connected phone
./gradlew :benchmark:connectedBenchmarkReleaseAndroidTest

# Or one at a time
./gradlew :benchmark:connectedBenchmarkReleaseAndroidTest \
  "-Pandroid.testInstrumentationRunnerArguments.class=com.example.gallerypoc.benchmark.StartupBenchmark"
./gradlew :benchmark:connectedBenchmarkReleaseAndroidTest \
  "-Pandroid.testInstrumentationRunnerArguments.class=com.example.gallerypoc.benchmark.TimelineScrollBenchmark"
```

Results are printed in the Gradle/logcat output and copied as JSON under
`benchmark/build/outputs/connected_android_test_additional_output/` (the exact folder is
printed at the end of the run). Key metrics:

- `StartupTimingMetric`: `timeToInitialDisplayMs` and `timeToFullDisplayMs`.
- `FrameTimingMetric`: `frameDurationCpuMs` (P50/P90/P95/P99) and `frameOverrunMs`.

## 6. Baseline Profile generation

The `androidx.baselineprofile` Gradle plugin 1.5.0 is applied to both `:app` (consumer) and
`:benchmark` (producer). The producer declares `baselineProfile { useConnectedDevices = true }`
and `:app` registers `baselineProfile(project(":benchmark"))`; `:app` also sets
`baselineProfile { saveInSrc = true }` so a phone-generated profile lands under
`app/src/release/generated/baselineProfiles/`. The app ships `androidx.profileinstaller`
and declares `<profileable android:shell="true" />`.

```bash
# Phone connected/unlocked with full media access and a warm index (section 4).
./gradlew :app:generateReleaseBaselineProfile
```

This invokes the `BaselineProfileGenerator` tests (`startup` with
`includeInStartupProfile = true` and `timelineScroll`) on the connected phone; the resolved
task chain (verified with `--dry-run`) is
`:app:generateReleaseBaselineProfile` → `:benchmark:connectedNonMinifiedReleaseAndroidTest`
→ `:benchmark:collectNonMinifiedReleaseBaselineProfile` → `:app:mergeReleaseBaselineProfile`
→ `:app:copyReleaseBaselineProfileIntoSrc`. No Gradle Managed Device or emulator is used.
After a successful real-device run, inspect the generated file
under `app/src/release/generated/baselineProfiles/` (do not commit a profile generated
without a real device), rebuild, and confirm the packaged artifact:

```bash
./gradlew :app:assembleBenchmarkRelease
unzip -l app/build/outputs/apk/benchmarkRelease/app-benchmarkRelease-universal.apk | grep baseline.prof
```

The profile is not committed in this checkout because no device was attached (H-5); the
first real-phone run produces it.

## 7. Acceptance targets (release-like build, warm index)

| Target | Metric | Pass criterion |
|---|---|---|
| First thumbnail from cold start | `StartupBenchmark` → `timeToFullDisplayMs` (median of 10 cold iterations, `reportFullyDrawn` after first content frame) | **< 500 ms** |
| Timeline scrolling smoothness | `TimelineScrollBenchmark` → `FrameTimingMetric` `frameDurationCpuMs` P95 across 5 iterations | **≤ 16.6 ms** |
| Secondary scroll check | `frameOverrunMs` P95 | **≤ 0 ms** (record actual value; 16.6 ms assumes a 60 Hz panel; higher-refresh phones have a shorter frame period) |

Record the phone model, Android API level, panel refresh rate, build variant, media count
and the raw metric rows with the run date in the P8 verification notes. Until those runs
exist, both targets remain **unverified on device** in `docs/design/PHASE1_REPORT.md` and
`docs/HUMAN_TASKS.md` (H-5 / H-12).

## 8. Accessibility checks on the same debug build

While the debug build is installed (with or without the synthetic dataset):

1. Enable TalkBack and set **Display → Font size** to the largest (200%).
2. Library: verify tile announcements include type, date, time, duration (videos),
   favorite and selected state; the Living Date, filter chips, scrub thumb, overflow and
   Jump to month sheet are reachable and selectable/operable.
3. Walk Albums, Search, Viewer (photo, video, info sheet, external viewer), Settings,
   empty/loading/error states, and the 50,000-row synthetic dataset; find no clipped text
   or unreachable actions.
4. Switch the system language/force-RTL layout direction (`Developer options → Force RTL
   layout direction`) and confirm directional icons mirror and layouts flip.
5. Set **Developer options → Animator duration scale** to **Off**: transitions and
   animations snap/fade instead of moving; nothing becomes invisible or stuck.
6. Verify touch targets are at least 48 dp (TalkBack focus bounds or Layout Inspector).
