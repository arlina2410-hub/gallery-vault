# GalleryVault Phase 1 report

**Date:** 2026-12-17  
**Scope:** Phase 1 local gallery (P1–P8). No backup screens, upload buttons, Telegram login UI or placeholder backup features are included.  
**Device status:** No emulator or physical phone was attached in this environment (H-5), so **no device-level result or benchmark number is claimed here**. Every device-dependent item is marked **Unverified** with the exact check listed in `docs/HUMAN_TASKS.md` (P4–P8) and `docs/design/BENCHMARKS.md`.

Status vocabulary used below:

- **Fixed** — implemented and covered by JVM/Robolectric tests and/or the debug build gate; code-reviewed.
- **Deferred** — intentionally not built or postponed, with the reason and future condition recorded.
- **Unverified** — needs a real device/emulator, human action, or external service; not faked.

## 1. Build and verification log

| Check | Command | Result |
|---|---|---|
| Phase 1 gate | `JAVA_HOME=/usr/lib/jvm/java-21-openjdk-arm64 ANDROID_HOME=/root/android-sdk ./gradlew assembleDebug testDebugUnitTest --offline --console=plain --no-daemon` | `BUILD SUCCESSFUL in 11m 16s` (352 actionable tasks: 238 executed, 29 from cache, 85 up-to-date); debug APKs assembled (universal + 3 ABIs). Unit-test XML totals: app debug 6 tests/0 failures (`DebugSyntheticSeederTest`, `SyntheticMediaFactoryTest`, `MediaPermissionPolicyTest`), `:feature:gallery` 82 tests/0 failures (15 classes), `:core:media` 29/0, `:core:database` 42/0. |
| Benchmark/profile compile (after benchmark wiring, before final a11y edits) | `./gradlew :benchmark:compileBenchmarkReleaseKotlin :benchmark:compileNonMinifiedReleaseKotlin :app:compileBenchmarkReleaseKotlin :app:compileNonMinifiedReleaseKotlin --offline --console=plain --no-daemon` | `BUILD SUCCESSFUL in 13m 32s` (88 tasks; only pre-existing `MainActivity.kt` unused-`runCatching` warnings) |
| Release variant compilation / hygiene | `./gradlew :app:compileReleaseKotlin :feature:gallery:compileReleaseKotlin :benchmark:compileBenchmarkReleaseKotlin :benchmark:compileNonMinifiedReleaseKotlin --offline --console=plain --no-daemon` | `BUILD SUCCESSFUL in 3m 9s` (80 tasks; only the two pre-existing `MainActivity.kt` unused-`runCatching` warnings). Release bytecode contains no `DebugSyntheticSeeder`, `SyntheticMediaFactory`, `DebugSeedReceiver`, harness classes or synthetic fetcher factories; the release `VariantHooksKt.installVariantStrictMode()` is a single `return` and the release `SyntheticThumbnailsHookKt` stub is a no-op. `MainActivity` keeps the P7 class-name string behind `BuildConfig.DEBUG`; no harness activity is declared or compiled in release. |
| Baseline Profile task graph | `./gradlew :app:generateReleaseBaselineProfile --dry-run --offline --console=plain --no-daemon` | `BUILD SUCCESSFUL in 52s`; graph resolves `:app:generateReleaseBaselineProfile` → `:benchmark:connectedNonMinifiedReleaseAndroidTest` → `:benchmark:collectNonMinifiedReleaseBaselineProfile` → `:app:mergeReleaseBaselineProfile` → `:app:copyReleaseBaselineProfileIntoSrc` (device execution itself unverified — H-12) |
| Macrobenchmark on phone | `./gradlew :benchmark:connectedBenchmarkReleaseAndroidTest` | **Unverified** — no device attached (H-5/H-12) |
| Baseline Profile on phone | `./gradlew :app:generateReleaseBaselineProfile` | **Unverified** — no device attached (H-5/H-12); no profile committed |
| Release APK distribution gate | `./gradlew :app:assembleRelease` | **Blocked by design** while `telegram_tos_written_approval=false`; `verifyReleaseGates` must fail until H-3 is approved (flag not flipped) |

The debug gate runs the full JVM unit test suite including the P8 additions: `SyntheticMediaFactoryTest`,
`DebugSyntheticSeederTest` (Robolectric), `MediaIndexerTest.mediaStoreSyncNeverTouchesDebugSyntheticRows`,
and `TileDescriptionTest`, plus all prior Phase 0/P1–P7 tests.

## 2. Phase-by-phase status

| Step | Delivered | Review | Verification / remaining |
|---|---|---|---|
| **P1 Audit and setup** | `docs/design/AUDIT.md`, compileSdk/targetSdk 36, edge-to-edge + predictive back, apple-design skill cloned/git-ignored with SHA in `docs/design/SKILL_VERSION`, catalog pins for Paging/Room Paging/Coil 3/Haze/Telephoto/Media3/DataStore with licenses in `docs/design/DEPENDENCIES.md`, `:core:designsystem`/`:core:media`/`:feature:gallery` modules. | — | Compile/build verified locally; debug harness retained. **Unverified:** GitHub Actions APK build not executed in this environment; Phase 0 live/device flows still need H-5/H-6. |
| **P2 Design system** | §2 color/type/spacing/shape/motion tokens, system light/dark theme (no dynamic color), single `GlassSurface` with solid fallbacks (API < 31, low RAM, Reduce transparency), bundled Inter 4.1 + OFL, Nippo runtime fallback (not downloaded), open-licensed Material icons, `ColorContrastTest` for all pairs/glass, `BackupStatusSlot` default-empty, light/dark/200%/RTL previews. | `docs/design/reviews/design-system.md` | **Fixed:** tokens/contrast/glass tests. **Deferred:** Nippo face unavailable (H-11). **Unverified:** Haze blur over real photos on GPU (H-5). |
| **P3 Media index** | `:core:media` MediaStore index into `local_media`; newest-first batched first run; API 30+ `GENERATION_MODIFIED` incremental sync, API 29 `DATE_MODIFIED` overlap; full rescan on MediaStore version change; visible-ID reconciliation marking `MISSING`/`NOT_VISIBLE` (never deleting); upsert only MediaStore-owned columns (no `REPLACE`; favorites/backup data preserved); sync on start/resume/selection change/debounced ContentObserver; fake-source test suite. | — (covered by later reviews) | **Fixed + tested** (add/edit/delete/revoke/regrant/favorite survives rescan/version change/partial access). No schema change needed (definitions of `sort_time_ms`/`fingerprint` kept; no SHA-256). **Unverified:** P3 device check (partial access add old photo, delete in another app) — H-5. |
| **P4 Timeline** | Keyed local-time day/month headers from counts, Room Paging with placeholders/jumping/content types, `MediaThumbnailFetcher` via `ContentResolver.loadThumbnail` with generation/date-keyed RAM-sized caches, anchored 3/4/5/7 pinch + overflow, Living Date, scrub thumb, Jump to month, glass header/bottom bar, filter chips, hidden-album exclusion, On This Day, scroll/process-death restore; additive v1→v2 timeline index migration. | `docs/design/reviews/library.md` | **Fixed + tested.** No Critical; High findings fixed (large-text truncation, glass bottom-bar contrast/selection, scrub bubble clipping, TalkBack scrub/sheet). **Unverified:** P4 device checklist (pinch anchor deep scroll, TalkBack order, Haze, process death) — H-5. |
| **P5 Viewer** | Same-order/filter pager keyed by media ID with keyed restore; Telephoto zoom/sub-sampling/flick-to-dismiss; shared-element + predictive back; one reused Media3 player released on stop, muted start, scrubber/mute/0.5–2× speeds/audio focus; gradient scrims never blur; off-main-thread info/EXIF sheet with on-demand `ACCESS_MEDIA_LOCATION`; Share/Favorite/Edit/Use as/Delete (API 30+ `createDeleteRequest` single prompt, API 29 confirmation + recoverable consent); photo/video load and error states (P7). | `docs/design/reviews/viewer.md` | **Fixed + tested** (10 `ViewerModelsTest` tests etc.). No Critical; High fixed (video error recovery, scrim contrast). **Deferred:** Ultra HDR intentionally skipped (sub-sampling pipeline does not keep gain map); in-place photo retry (P7 review); Viewer paging scope from Albums/Search (P6 review). **Unverified:** P5 device checklist — H-5. |
| **P6 Selection, Albums, Search** | Long-press/drag selection across unloaded pages via DB range query, selection held in ViewModel (not SavedStateHandle); 100-item chunked delete and share cap with snackbar; albums grouped by `bucket_id` with cover/count SQL + DataStore hidden albums; Search over filename/album/dates, 250 ms debounce, escaped LIKE, four sorts with date headers only for date sorts, settled/pending/no-match states; Show in Library from albums/search/viewer; additive v2→v3 `date_added_sec` migration. | `docs/design/reviews/albums-search.md` | **Fixed + tested** (migrations v1→v3/v2→v3, DAO/policy tests). High fixes (duplicate album focus target, search contrast/label, delete-queue race, selection haptic). **Deferred/Open:** FTS not added (no measurement shows LIKE insufficient; revisit after P8 profiling); Viewer paging follows full timeline from Albums/Search; API 29 per-file delete consent may prompt per file. **Unverified:** P6 device checklist (500+ share/delete, drag auto-scroll, TalkBack) — H-5. |
| **P7 States, permissions, Settings, ACTION_VIEW** | Explain-before-asking permissions across API 29–36, Android 14+ partial-access banner/Manage, permanent-denial Open settings; empty/loading/error states for Library/Albums/Search/Viewer; ACTION_VIEW for image/video using only the temporary URI grant with impossible actions hidden and close returning to caller; Settings (Reduce transparency, hidden albums, version, debug-only Diagnostics moving the Phase 0 harness to `app/src/debug`). | `docs/design/reviews/states-settings.md` | **Fixed + tested** (policies/tests). High fixes (no auto prompt before explanation, chooser self-exclusion, external close returns to caller). **Deferred/Open:** in-place photo "Try again" on decode failure. **Unverified:** P7 device checklist (permission dialogs API 29/33/34+, Manage re-selection, ACTION_VIEW hand-off, Settings blur toggle) — H-5. |
| **P8 Performance, accessibility, final review** | Debug-only 50,000-row synthetic seeder + receiver + Diagnostics panel, scoped to `debug_synthetic` and proven not to touch real media; debug-only StrictMode; deterministic in-memory placeholder fetcher registered ahead of the MediaStore fetcher in debug with empty release stub; `reportFullyDrawn` wired after first timeline content frame; `:benchmark` Macrobenchmark module (cold start with `StartupTimingMetric` + `StartupMode.COLD`, timeline scroll with `FrameTimingMetric` + `StartupMode.WARM`) and Baseline Profile producer/consumer wiring; tile descriptions include type/date/time/duration/favorite/selected state with pure table tests; loading-indicator labels; Search header capped at 55% height and scrollable at 200% font; RTL origin/mirrored icons rechecked; 48 dp targets rechecked; animator-scale-0 behavior confirmed from Compose `MotionDurationScale`; `docs/design/BENCHMARKS.md`, `docs/design/reviews/phase1-final.md`, this report. | `docs/design/reviews/phase1-final.md` | **Fixed + tested/verified:** seeder isolation (tests), placeholder ordering (code-reviewed against Coil factory selection), tile descriptions (table tests), loading labels, Search large-font containment, benchmark wiring compilation. **Unverified:** StrictMode logcat on device, 50k seed on device, TalkBack at largest font, forced RTL, animator scale 0, 48 dp focus bounds, Macrobenchmark targets (<500 ms cold start, ≤16.6 ms P95 scroll), and Baseline Profile generation — H-5/H-12. **Deferred:** profile file not generated/committed until a real-phone run. |

## 3. Acceptance items — fixed / deferred / unverified

### P1 — audit and setup

- **Fixed:** real-code audit in `docs/design/AUDIT.md`; compileSdk/targetSdk 36; edge-to-edge and predictive-back handling; skill clone git-ignored and SHA recorded; catalog additions + license documentation; three new modules.
- **Unverified:** GitHub Actions APK build still runs (workflow not executed here); Phase 0 harness confirmation on a device (H-5/H-6). The debug harness itself is preserved and opens from Settings → Developer → Diagnostics.

### P2 — design system

- **Fixed:** tokens, system-following theme, one glass surface with solid fallbacks, bundled Inter + OFL, icon set, contrast unit test (floor 4.5:1), default-empty `BackupStatusSlot`, four previews.
- **Deferred:** Nippo display font not present; falls back to system sans-serif; supply via H-11 (`docs/design/FONTS.md`).
- **Unverified:** real-device Haze blur contrast/appearance over photos (H-5).

### P3 — media index

- **Fixed:** newest-first batched initial index; API 30+ generation-delta sync; API 29 date-overlap sync; version-change full rescan; visible-ID reconciliation → `MISSING`/`NOT_VISIBLE` without deletion; partial-access full ID reconciliation each permission/selection change; MediaStore-column-only upserts with no `REPLACE` and preserved favorite/backup data; start/resume/ContentObserver sync; fake-source tests for add/edit/delete/revoke/regrant/favorite/version change; `sort_time_ms` and `fingerprint` definitions unchanged; no SHA-256 hashing; no schema change.
- **Unverified:** P3 device flow — Android 14+ select photos, add an old photo to selection and see it appear; delete a file in another app and see it disappear (H-5).

### P4 — timeline

- **Fixed:** local-time day/month header positions built from counts (not separators); Room PagingSource ordered `sort_time_ms DESC, media_store_id DESC`, placeholders + jumping, stable unique keys, content types; generation/date-keyed `ContentResolver.loadThumbnail` fetcher and RAM-sized memory/disk caches; anchored 3/4/5/7 pinch + overflow; Living Date, scrub thumb, Jump to month, all TalkBack-operable; glass header/bottom bar; filter chips; hidden-album exclusion; On This Day; scroll/process-death restore; additive v1→v2 migration + tests.
- **Deferred/low:** scrub-grab haptic (pinch and month-boundary haptics exist; selection haptic added in P6).
- **Unverified:** P4 device checklist — pinned photo under fingers at depth, jump two years, TalkBack traversal, haptics, dark/200% layout, Haze over photos, process death restore (H-5).

### P5 — viewer

- **Fixed:** filtered same-order pager keyed by ID; Telephoto zoom/sub-sampling + flick-to-dismiss; shared-element transition and predictive back; one reused Media3 player released on stop, starts muted, scrubber, mute, speeds 0.5/1/1.5/2, audio focus/noisy route; tap chrome toggle, gradient scrims (never blur); off-main-thread EXIF info sheet; `ACCESS_MEDIA_LOCATION` only on explicit Show location; Share/Favorite/Edit/Use as; delete with single system request on API 30+ and confirmation/consent on API 29; video error with self-filtered Open in another app; photo loading/error states (P7); 10 JVM tests.
- **Deferred:** Ultra HDR on Android 14+ intentionally not enabled because the Telephoto sub-sampling pipeline does not preserve the gain map; revisit only if pipeline support arrives.
- **Unverified:** P5 device checklist — large-photo zoom, flick, long-video playback/audio focus, corrupt video recovery, Details/location prompt, favorite after force stop, delete flows on API 29 vs 30+, process death restore, TalkBack/200%/RTL, Ultra HDR skip observation (H-5).

### P6 — selection, albums, search

- **Fixed:** long-press/drag selection with edge auto-scroll and cross-page DB range resolution; IDs in ViewModel, not SavedStateHandle; 500+ item share cap (100) with clear count snackbar; 100-item chunked delete; Albums grouped by `bucket_id` with SQL cover/count, duplicate-name buckets kept distinct; Hide/Show from timeline persisted in DataStore; Search filename/album/date parsing (`March 2025`, `2025`, ISO dates), 250 ms debounce, literal `%`/`_` via escaped LIKE, four sorts with date headers only for date sorts, settled/no-match handling, SavedStateHandle restore; Show in Library from album/search/viewer; additive v2→v3 `date_added_sec` migration + tests.
- **Deferred/open:** FTS not added (no measurement yet justifies it); Viewer opened from Albums/Search pages the full visible timeline order; API 29 bulk delete may raise one recoverable-consent prompt per file.
- **Unverified:** P6 device checklist — 500+ selection drag/share/delete with test copies, albums hide/show persistence, search debounce/escaping/sorts, process death on Search, 200%/RTL, logcat PII check (H-5).

### P7 — states, permissions, Settings, ACTION_VIEW

- **Fixed:** no auto prompt; explanation with Allow access across API 29–36 mapping; partial-access banner + Manage; permanent-denial Open settings; permission status in Settings; loading/empty/error states for Library/Albums/Search/Viewer with next steps; ACTION_VIEW image/video over `content`/`file` using only temporary grant, actions impossible without library row hidden, close returns to caller; Settings Reduce transparency wired above theme, hidden albums sorted list, version; Phase 0 harness moved to debug source set/manifest, launched only from debug Diagnostics, absent from release.
- **Deferred/open:** in-place "Try again" for a failed photo decode.
- **Unverified:** P7 device checklist — permission dialogs on API 29/33/34+, partial Manage re-selection, permanent denial round-trip, corrupt photo/video states, Reduce transparency blur fallback, hidden albums propagation, file-manager ACTION_VIEW/rotation/return, TalkBack/200%/RTL, no PII in logcat (H-5).

### P8 — performance, accessibility, final review

- **Fixed:** debug-only 50,000-row seeder scoped to `debug_synthetic` (real rows never read/updated/deleted; MediaStore reconciliation never marks synthetic rows missing; tests); debug StrictMode (thread disk/network + leaked closeables, log penalty; release no-op); Macrobenchmark module with cold start (`StartupTimingMetric`, `StartupMode.COLD`, `CompilationMode.Partial()`, 10 iterations, `reportFullyDrawn` after first timeline content) and timeline scroll (`FrameTimingMetric`, `StartupMode.WARM`, 5 iterations, flings); Baseline Profile generation setup (plugin producer/consumer, `useConnectedDevices = true`, debug-signed profiling clones, `profileinstaller`, `profileable`); tile descriptions include type, date, time, duration, favorite, selected state (table-tested); TalkBack labels on loading indicators; Search header capped/scrollable at 200% font; RTL mirrored icons/start origin; 48 dp minimum targets re-audited; animator scale 0 confirmed against Compose motion duration scale; full cross-screen HIG review in `docs/design/reviews/phase1-final.md`; exact phone commands in `docs/design/BENCHMARKS.md`.
- **Deferred:** Baseline Profile file not generated/committed until `:app:generateReleaseBaselineProfile` runs on a physical phone; synthetic dataset is debug-only and not used for release-target benchmarks.
- **Unverified (targets pending on phone, H-12):** StrictMode logcat on device; 50k seed/TalkBack interactions on device; largest font (200%), forced RTL, animator scale 0 and 48 dp focus bounds on device; cold-start `timeToFullDisplayMs` **< 500 ms**; scroll `frameDurationCpuMs` P95 **≤ 16.6 ms** (and record `frameOverrunMs`); Baseline Profile generation; release hygiene check by running the device checklist.

### Device checks from `docs/PHASE1_UI.md` §4

| Check | Status |
|---|---|
| P1: install over Phase 0 build — no crash, no lost data | **Unverified** — H-5 |
| P3: partial selection, add old photo appears, delete elsewhere disappears | **Unverified** — H-5 |
| P4: deep timeline pinch anchors under fingers; jump back two years | **Unverified** — H-5 |
| P5: zoom large photo, flick away, play long video, favorite survives force stop | **Unverified** — H-5 |
| P6: select 500+ items and share, delete test copies only | **Unverified** — H-5 |
| P7: open a photo from a file manager | **Unverified** — H-5 |
| P8: TalkBack + largest font, then benchmarks (and Baseline Profile) | **Unverified** — H-5/H-12 |

## 4. Known gaps and open risks

1. **No device/emulator verification (H-5).** All visual, gesture, haptic, TalkBack, system-dialog, Haze and process-death behavior is source-inspected and partly unit-tested, not device-tested. This is the primary Phase 1 risk.
2. **Performance targets unmeasured (H-12).** The Macrobenchmark and Baseline Profile wiring compiles, but cold-start `< 500 ms` and scroll P95 `≤ 16.6 ms` are targets, not results. If the phone run misses them, likely follow-ups are profile generation, image decode/thumbnail cache tuning and Compose recomposition profiling. No Baseline Profile file is committed yet.
3. **Nippo display typeface missing (H-11).** The Living Date/titles use the system fallback; the brand typography is latent until the font/license arrives.
4. **Viewer scope from Albums/Search.** P5 requires the viewer to page in the order/filter of the opening screen; P6 album/search entries open the viewer in full visible timeline order. Product decision or a later viewer-scope extension is needed.
5. **Photo decode failure lacks in-place retry.** The error state offers Close only; a retry action is a small P7 follow-up.
6. **API 29 bulk delete consent.** May show one system consent prompt per file; needs API 29 device check.
7. **Ultra HDR skipped.** Android 14+ gain-map HDR is not displayed because the current image pipeline does not preserve it; documented and intentional.
8. **Low-priority design polish.** No increased-contrast palette (AA already passes), no glass hairline, "Use as" lacks a leading icon, external viewer has no date heading (limits are intentional), and the decorative tile duration badge can ellipsize at 7 columns/200% font while the spoken description keeps full duration.
9. **Debug StrictMode may reveal existing issues on device.** It is `penaltyLog` only and debug-only; any violations found should be fixed rather than disabled.
10. **Pre-existing Phase 0 items outside Phase 1 UI.** TDLib native outputs are absent (H-6), so live Phase 0 scenarios and some Robolectric app-context tests remain blocked; release distribution still requires H-1/H-3/H-9 (flag not flipped). GitHub Actions CI was not executed in this local environment.
11. **Synthetic data vs release benchmark distinction.** The debug 50k placeholder grid validates database/grid stress; it does not validate real `ContentResolver` thumbnail performance. Keep real media for the Macrobenchmark numbers.

## 5. Exact device checks (run on your phone)

All detailed steps are in `docs/HUMAN_TASKS.md`:

- **P4** — “P4 Library timeline device check (H-5)” (12 steps).
- **P5** — “P5 Viewer device check (H-5)” (10 steps).
- **P6** — “P6 Selection, Albums and Search device check (H-5)” (7 steps).
- **P7** — “P7 States, permissions, Settings and ACTION_VIEW device check (H-5)” (7 steps).
- **P8** — “P8 Performance, accessibility and benchmark device check (H-5, H-12)” (7 steps) and `docs/design/BENCHMARKS.md`.

P8 command summary (full detail and prerequisites in `docs/design/BENCHMARKS.md`):

```bash
# Debug build stress seed (never touches real media)
adb shell am broadcast -a com.example.gallerypoc.DEBUG_SEED_SYNTHETIC \
  -p com.example.gallerypoc --ei count 50000
adb shell run-as com.example.gallerypoc cat files/debug/synthetic-seed.json
adb shell am broadcast -a com.example.gallerypoc.DEBUG_CLEAR_SYNTHETIC \
  -p com.example.gallerypoc

# StrictMode (debug only)
adb logcat -s StrictMode:V

# Release-like phone build: grant permissions, warm the index once, then:
./gradlew :benchmark:connectedBenchmarkReleaseAndroidTest
# Targets: timeToFullDisplayMs < 500 ms (median cold start)
#          frameDurationCpuMs P95 <= 16.6 ms (scroll; record frameOverrunMs P95)

# Baseline Profile generation on the connected phone:
./gradlew :app:generateReleaseBaselineProfile
# Then review app/src/release/generated/baselineProfiles/ before committing.
```

On-device checks to perform manually in the same debug build: TalkBack + largest font (200%) across every screen/state (tile labels include type/date/time/duration/favorite/selected; loading labels announced; Search header scrolls internally), forced RTL (mirrored Back/list icons, flipped Living Date motion origin), Developer options → Animator duration scale = Off (snaps/fades, no stuck states), and 48 dp touch-target bounds.

**Record after running:** phone model, Android API level, panel refresh rate, build variant, media count, raw startup/scroll metrics, Baseline Profile command result, StrictMode findings, and date — replace the “Unverified/pending” statuses in this report with the real results.

## 6. Human tasks affecting Phase 1

| ID | Item | Status |
|---|---|---|
| **H-5** | Device/emulator for P4–P8 checks and Phase 0 live checks | **Open — none attached** |
| **H-11** | Nippo font + license | **Open — not in checkout** |
| **H-12** | P8 phone checks: 50k seed, StrictMode, TalkBack/200%/RTL/animator 0/48 dp, Macrobenchmarks, Baseline Profile | **Open — blocked on H-5** |
| H-1/H-2/H-3/H-6/H-7/H-8/H-9/H-10 | Phase 0 backup/Telegram credentials, ToS approval, TDLib build, live scenarios, signing | Open — pre-existing, outside Phase 1 UI |
| H-4 | Product name/trademark clearance | Open — Phase 4 / release |
