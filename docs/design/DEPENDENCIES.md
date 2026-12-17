# Phase 1 Dependencies and Licenses

All versions are pinned in `gradle/libs.versions.toml`. Only stable releases are used.
Licenses were checked from each artifact's POM / repository license file; every direct and
transitive dependency listed here uses an allowed permissive license (Apache-2.0, MIT, BSD, ISC
or BSL-1.0). No GPL/AGPL code and no `androidx.security:security-crypto` are present.

## Requested Phase 1 libraries

| Library | Version | Coordinates added to catalog | License | Current API notes (docs read 2026-12-16) |
|---|---|---|---|---|
| Paging runtime + Compose | `3.5.3` | `androidx.paging:paging-runtime`, `androidx.paging:paging-compose` | Apache-2.0 | `PagingSource`/`Pager(PagingConfig)` produce a `Flow<PagingData<T>>`; collect in Compose with `collectAsLazyPagingItems()` / `LazyPagingItems<T>` (`itemKey`, `itemContentType`, `loadState`). `cachedIn` for ViewModel. Docs: <https://developer.android.com/topic/libraries/architecture/paging/v3-paged-data>, <https://developer.android.com/reference/kotlin/androidx/paging/compose/package-summary>. |
| Room Paging | `2.8.5` | `androidx.room:room-paging` | Apache-2.0 | Pairs with the existing Room `2.8.5`; DAO queries returning `PagingSource<Int, T>` integrate with Paging 3. Docs: <https://developer.android.com/training/data-storage/room>. |
| Coil 3 (compose, video) | `3.5.0` | `io.coil-kt.coil3:coil-compose`, `io.coil-kt.coil3:coil-video` | Apache-2.0 | `AsyncImage(model = ..., contentDescription = ...)` and `ImageLoader`; `coil-video` adds `VideoFrameDecoder` for video thumbnails/frames (register it in the image loader components or request it via `ImageRequest`). Docs: <https://coil-kt.github.io/coil/compose/>, <https://coil-kt.github.io/coil/videos/>. |
| Haze | `1.7.2` | `dev.chrisbanes.haze:haze` | Apache-2.0 | `rememberHazeState()`, `Modifier.hazeSource(state)` on content and `Modifier.hazeEffect(state = ..., style = ...)` on floating chrome; `HazeStyle`/`HazeEffectScope` configure blur and tint (needed for the 24 dp / 72% glass spec with solid fallbacks handled by `:core:designsystem`). API documented at the `1.7.2` tag: <https://github.com/chrisbanes/haze/blob/1.7.2/docs/usage.md>. |
| Telephoto zoomable image (Coil 3) | `0.19.0` | `me.saket.telephoto:zoomable-image-coil3` | Apache-2.0 | `ZoomableImage(model, contentDescription, state = rememberZoomableImageState(rememberZoomableState()))` with automatic sub-sampling for large images; supports `onClick`/`onLongClick` instead of `clickable`. Docs: <https://saket.github.io/telephoto/zoomableimage/>. |
| Telephoto flick | `0.19.0` | `me.saket.telephoto:flick` | Apache-2.0 | `rememberFlickToDismissState(dismissThresholdRatio, rotateOnDrag)` + `FlickToDismiss(state, content)` (`@ExperimentalTelephotoApi`); observe `gestureState` (`Dragging`/`Dismissing`/`Dismissed`) to pop the viewer after dismissal. Source docs: <https://github.com/saket/telephoto/tree/trunk/flick>. |
| Media3 | `1.11.1` | `androidx.media3:media3-exoplayer`, `androidx.media3:media3-ui` | Apache-2.0 | Build/reuse `ExoPlayer.Builder(context).build()`, `setMediaItem(MediaItem.fromUri(uri))`, `prepare()`, release on stop; `media3-ui` provides `PlayerView` if needed. Docs: <https://developer.android.com/media/media3/exoplayer>, <https://developer.android.com/media/media3/exoplayer/hello-world>. |
| DataStore (Preferences) | `1.3.0` | `androidx.datastore:datastore-preferences` | Apache-2.0 | `preferencesDataStore` / `DataStore<Preferences>`, `data` Flow and `edit { }` for small settings such as hidden albums; not for media rows (Room handles those). Docs: <https://developer.android.com/topic/libraries/architecture/datastore>. |

## Compatibility pins for `compileSdk = 36`

The latest stable releases of some libraries require `minCompileSdk = 37` (declared in each AAR's
`META-INF/com/android/build/gradle/aar-metadata.properties`). Because P1 fixes `compileSdk = 36`,
those libraries are pinned to the latest stable release whose AAR metadata accepts API 36. Full
latest versions remain noted for a later deliberate SDK bump.

| Library | Pinned | Latest stable (requires compileSdk 37) | Reason |
|---|---|---|---|
| Compose BOM | `2026.06.01` (Compose UI/foundation/runtime `1.11.4`, Material3 `1.4.0`) | `2026.12.00` (UI `1.13.1`, Material3 `1.5.0`) | `ui-android 1.12.0+` and `material3 1.5.0` declare `minCompileSdk=37`; `1.11.4`/`1.4.0` require 35. |
| `androidx.core:core-ktx` | `1.18.0` | `1.19.1` | `1.19.x` declares `minCompileSdk=37`; `1.18.0` requires 36. |
| Coil 3 | `3.5.0` | `3.7.0` | `coil-compose-android`/`coil-video` `3.6.0+` declare `minCompileSdk=37`; `3.5.0` requires 36. |
| Haze | `1.7.2` | `2.3.0` | `haze-android` `1.7.3+`/`2.x` declares `minCompileSdk=37`; `1.7.2` has no API 37 floor. |
| Lifecycle | `2.10.0` | `2.11.1` | `lifecycle-runtime-ktx 2.11.x` pulls `lifecycle-runtime-compose-android 2.11.x`, which declares `minCompileSdk=37`; `2.10.0` requires 35. |

Already-compatible existing/new pins (verified or unchanged): Kotlin `2.5.0`, AGP `9.5.3`, KSP
`2.3.15`, Hilt `2.61`, Room `2.8.5`, WorkManager `2.12.0`, coroutines `1.11.0`,
`activity-compose 1.13.0` (`minCompileSdk=36`),
Media3 `1.11.1` (`minCompileSdk=36`), Paging `3.5.3` (`minCompileSdk=34`/`35`),
Room Paging `2.8.5` (`minCompileSdk=34`), DataStore `1.3.0` (`minCompileSdk=34`), Telephoto
`0.19.0` (`minCompileSdk=1`). Coil/Telephoto/JUnit test libraries are unchanged and use Apache-2.0
or MIT.

## P8 performance and benchmark tooling

| Library / plugin | Version | Coordinates in catalog | License | Placement / notes |
|---|---|---|---|---|
| Macrobenchmark JUnit4 | `1.5.0` | `androidx.benchmark:benchmark-macro-junit4` | Apache-2.0 | `:benchmark` test module only (`MacrobenchmarkRule`, `StartupTimingMetric`, `FrameTimingMetric`, `BaselineProfileRule`); API verified with `javap` against the resolved AAR. |
| Baseline Profile Gradle plugin | `1.5.0` | plugin `androidx.baselineprofile` | Apache-2.0 | Applied to `:app` (consumer, `saveInSrc = true`) and `:benchmark` (producer, `useConnectedDevices = true`); creates `benchmarkRelease`/`nonMinifiedRelease` profiling clones from `release`. |
| Profile Installer | `1.4.1` | `androidx.profileinstaller:profileinstaller` | Apache-2.0 | `:app` runtime dependency so release builds install the packaged Baseline Profile. |
| UI Automator | `2.4.1` | `androidx.test.uiautomator:uiautomator` | Apache-2.0 | `:benchmark` for `By.res("timeline_grid")` and fling actions (Compose `testTag` exposed via `testTagsAsResourceId`). |
| AndroidX Test Runner | `1.7.0` | `androidx.test:runner` | Apache-2.0 | `:benchmark` instrumentation runner (`androidx.test.runner.AndroidJUnitRunner`). |
| AndroidX Test Ext JUnit | `1.3.0` | `androidx.test.ext:junit` | Apache-2.0 | `:benchmark` (`AndroidJUnit4` runner); the same coordinate was already used by debug unit tests. |
| Robolectric | `4.18.1` | `org.robolectric:robolectric` | MIT | Existing debug test dependency (already pinned); enables `app/src/testDebug` seeder tests and `testOptions.unitTests.isIncludeAndroidResources = true`. |

All P8 licenses were checked in the resolved Gradle cache POMs on 2026-12-17 (Apache-2.0
for the AndroidX artifacts and plugin). `:benchmark` is a `com.android.test` module with
`targetProjectPath = ":app"` and `experimentalProperties["android.experimental.self-instrumenting"] = true`;
it is not a runtime dependency of the app.

## Module placement

- `:core:designsystem` — Compose BOM/UI/Material3/foundation, Material icons core, preview tooling, Haze (glass surface).
- `:core:designsystem` assets — Inter 4.1 Regular/Medium (OFL-1.1) with `INTER_OFL.txt`; Nippo is not committed (see `docs/design/FONTS.md`). `androidx.compose.material:material-icons-core` (Apache-2.0) is BOM-managed and provides the Material overflow icon.
- `:feature:gallery` — Paging runtime + Compose, Room Paging, Coil 3 compose + video, Telephoto
  zoomable + flick, Media3 ExoPlayer + UI, DataStore Preferences, plus `:core:designsystem`,
  `:core:model`, `:core:database`, `:core:media`.
- `:benchmark` — Macrobenchmark JUnit4, UI Automator, AndroidX Test runner/JUnit; debug-signed
  `benchmarkRelease`/`nonMinifiedRelease` profiling variants only (never distributed).
- `:core:media` — remains free of network/provider/UI libraries (PRD §4.2); its existing
  hash/staging/thumbnail/upload-stager code is unchanged in P1.

## License verification

Direct artifact POMs checked on Google Maven / Maven Central on 2026-12-16:

- `androidx.paging:paging-runtime:3.5.3`, `paging-compose:3.5.3`, `androidx.room:room-paging:2.8.5`,
  `androidx.datastore:datastore-preferences:1.3.0`, `androidx.media3:media3-exoplayer:1.11.1`,
  `androidx.media3:media3-ui:1.11.1` — The Apache Software License, Version 2.0.
- `io.coil-kt.coil3:coil-compose:3.5.0`, `coil-video:3.5.0` — The Apache License, Version 2.0.
- `dev.chrisbanes.haze:haze:1.7.2` — The Apache Software License, Version 2.0.
- `me.saket.telephoto:zoomable-image-coil3:0.19.0`, `flick:0.19.0` — The Apache Software License,
  Version 2.0 (repo `LICENSE` is Apache-2.0).
- Existing Compose/AndroidX/Coroutines libraries and Hilt/Dagger are Apache-2.0. The pre-existing
  test libraries include JUnit 4.13.2 (EPL-1.0) and Robolectric 4.18.1 (MIT); P1 adds no new test
  dependency and does not rely on JUnit at runtime.
