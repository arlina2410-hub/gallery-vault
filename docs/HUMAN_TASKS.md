# Human tasks

Items marked **[HUMAN]** cannot be faked or automated by the build agent. The agent
continues with everything unblocked and links each item to the step that needs it.
Record evidence (links, dates, sanitized output) where indicated; never commit secrets,
phone numbers, OTPs, session data or private media.

| ID | Task | Needed by | Status |
|---|---|---|---|
| **H-1** | Create a Telegram application at <https://my.telegram.org> with the owner's own account and `api_id` / `api_hash` (ToS 2.1). Put them in `local.properties` only for local builds; add `TG_API_ID` / `TG_API_HASH` to GitHub Actions Secrets for protected release builds. Never commit them. | `/p0-05` (auth) onward | **Open** |
| **H-2** | Create and keep a Telegram **test-DC** account (`use_test_dc = true`, debug only; PRD §12 / G26). Never store anything private there. If the test DC rejects the project `api_id`, record it in `docs/tdlib-notes.md` and report back. | `/p0-05` (auth), live scenarios | **Open** |
| **H-3** | Send the written ToS inquiry in `docs/telegram-tos-inquiry.md` to Telegram Support (clauses 1.3 and 3.3), then record the send date, recipient/channel and the answer in `RELEASE_GATES.md` with a durable proof link. **No answer = not approved.** Do not flip `telegram_tos_written_approval`. | Public release with `:provider:telegram` | **Open — letter drafted, not sent** |
| **H-4** | Name and trademark clearance for the final product name and package id (D-12, D-03). Follow the checklist below. The name must not contain "Telegram" and should avoid "Vault"; do not use Apple assets. | Phase 4 / first Play upload | **Open** |
| **H-5** | Provide an emulator or physical device (prefer arm64, API 34+) for install checks, process-kill loops and live kill tests (T0-2 to T0-8). | `/p0-08` onward | **Open — none currently attached** |
| **H-6** | Build TDLib on a Linux host: use **WSL2 Ubuntu** or the official TDLib Dockerfile. The Windows side has no `cmake`, `php`, `perl`, `gperf`, NDK r28+ or cmdline-tools. Install the NDK and toolchain there. | T0-1, live scenarios | **Open** |
| **H-7** | Run the live T0-2 auth check on the test DC using the checklist below and record the result in `docs/tdlib-notes.md`. Requires H-1, H-2 and H-5. | `/p0-05` (auth) | **Open - pending credentials/device** |
| **H-8** | Run the remaining live Phase 0 scenarios (T0-3, T0-4, T0-5, T0-7b, T0-8) using the checklists below and record sanitized evidence. Requires H-1, H-2, H-5 and a debug build containing TDLib. | Phase 0 exit report | **Open** |
| **H-9** | Create the release signing keystore outside the repository, then add `RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`, `TG_API_ID` and `TG_API_HASH` to GitHub Actions Secrets. Configure a protected `release` environment with required reviewers and protect `v*` tags. Never commit signing material. | `.github/workflows/release-apk.yml` | **Open** |
| **H-10** | Run live **T0-7(a)** and **T0-7(b)** with `tools/verify-index-restore.sh`; record sanitized counts and the digest match. Blocked here: no `TG_API_ID`/`TG_API_HASH`, no attached device, and no real TDLib build (H-6). | `/p0-09` done criteria | **Open - blocked on H-1/H-2/H-5/H-6** |
| **H-11** | Supply `nippo_medium.ttf` and its shipped license file; confirm the license permits app embedding/redistribution and record proof in `RELEASE_GATES.md`. Inject the font in CI from a secret or private artifact (see `docs/design/FONTS.md`); never commit it to the public repo. | P2 Nippo typography on branded builds | **Open — no Nippo files/license in checkout** |
| **H-12** | Run the P8 phone checks in `docs/design/BENCHMARKS.md` and the P8 section below: 50,000-row debug seed (real media untouched), StrictMode logcat, TalkBack at largest font, RTL, animator scale 0, 48 dp targets, Macrobenchmarks (cold start `timeToFullDisplayMs` < 500 ms; scroll `frameDurationCpuMs` P95 ≤ 16.6 ms) and `./gradlew :app:generateReleaseBaselineProfile`, then record the phone model, API level and raw metrics in `docs/design/PHASE1_REPORT.md`. | P8 performance and accessibility targets | **Open — no device attached (H-5)** |

## H-3 — sending the ToS inquiry

1. Fill the placeholders in `docs/telegram-tos-inquiry.md` (date, name, reply address).
2. Send it through the official Telegram Support form at <https://telegram.org/support>
   (closest category, subject as written). If the owner has a known written API contact,
   use it and record that address. Do **not** send from the test-DC account.
3. Keep the exact text, send date and confirmation/ticket ID. Put the date in `G-1` of
   `RELEASE_GATES.md`.
4. When a reply arrives, store a durable copy, fill `G-2`, quote the answers to 1.3 and
   3.3 in `G-3` / `G-4`, and then decide whether the release gate may be flipped.
5. If there is no reply, leave the flag `false`. No answer is treated as **not approved**.

## H-4 — name and trademark clearance (D-12, D-03)

1. Shortlist 3 candidate names that do not contain "Telegram", avoid "Vault", and do not
   use Apple fonts, icons or other Apple assets.
2. **WIPO** Global Brand Database (<https://branddb.wipo.int>) — search each candidate in
   classes 9 (software) and 42 (technology services); record the result.
3. **India TM** — run the IP India public trademark search (Trade Marks → Public Search)
   for each candidate in classes 9 and 42; record the result. Consult Indian counsel
   before filing or launching if anything similar appears.
4. **Google Play** — search the store for identical/similar names, check that the package
   id is unique, and confirm the final package id **before** the first Play upload (it
   cannot change afterwards).
5. **GitHub** — search organisations, users and repositories; reserve the chosen
   organisation/repository name.
6. **Domains** — check and register the matching `.com` plus the primary regional domain
   (for example `.in`); optionally reserve `.app`. Do not publish the app before the
   domain decision.
7. Record the shortlist, search results and final name/package id in
   `docs/DECISIONS_LOG.md` and in the "Other release gates" table in `RELEASE_GATES.md`.
   Have counsel review before the first store upload.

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

## Live T0-3 run (upload one photo and one video)

Prerequisites: T0-2 reachable, H-1/H-2/H-5, TDLib outputs built (H-6).

1. Sign in on the **test DC** and confirm an active Saved Messages target.
2. Pick one JPEG and one short video with the system Photo Picker.
3. Expected: both records move `QUEUED → STAGING → UPLOADING → BACKED_UP`.
4. In the test account's Saved Messages, expected: each original is stored as a
   **document** (not a compressed photo/video), with a JPEG thumbnail and a `#gv_v1`
   caption containing `tx`, `sha256`, `sz`, `ts`, `w`, `h`, `dur`, `type`, `album`,
   `name` (album/name may be dropped when the caption would exceed 1024 characters).
5. Expected: no GPS, phone number, device serial or session data in the caption. Record
   sanitized proof (message state, caption keys, not the full filename) in
   `docs/tdlib-notes.md`.

## Live T0-4 run (kill after send; 10 iterations)

1. Enqueue a small test photo so it reaches `UPLOADING`.
2. Inject `AFTER_TD_SEND_BEFORE_DB_COMMIT:KILL_PROCESS` through the debug fault receiver
   or the debug panel; the process must die before the DB commit. `tools/kill-loop.sh`
   automates the 10 iterations (it asks you to enqueue one item per iteration).
3. Restart and let startup recovery finish.
4. Expected: the record ends `BACKED_UP`, and the destination contains **exactly one**
   remote document for that SHA-256. No staged duplicate remains.
5. Repeat 10 times. Expected: 0 duplicate messages, 0 lost uploads. Record the count and
   sanitized evidence.

## Live T0-5 run (other kill points)

Repeat the enqueue/restart cycle for each fault point in PRD §12:
`AFTER_STAGING_BEFORE_BEGIN_UPLOAD`, `AFTER_BEGIN_UPLOAD_BEFORE_SEND`,
`BEFORE_ACK_COMMIT`, `DURING_DOWNLOAD`, `DURING_RESTORE_INSERT`. `tools/kill-loop.sh
--all-faults` cycles them and checks the state dump after each relaunch.

Expected for each: the record reaches a correct state, no duplicate remote message is
created, and no orphan staging file remains after recovery. Record each point and its
result in `docs/tdlib-notes.md`.

## Live T0-7(a)/(b) run (index rebuild and verified restore)

Prerequisites: H-1, H-2, H-5, H-6 and a debug build with TDLib. The harness enqueues through
`UploadEngine` (`/p0-07`), so step 1 below needs no manual upload.

**T0-7(a) — wipe Room only**

1. Sign in on the test DC and back up at least one item; confirm `BACKED_UP`.
2. Tap **Wipe Room only**. Expected: the queue is empty, the sign-in stays `Ready`.
3. Tap **Rebuild index**. Expected: `Index: N page(s), M item(s), K skipped`, and the
   records come back as `BACKED_UP` from their captions.
4. Tap **Load cloud thumbnails**. Expected: thumbnails render and no original is
   downloaded (watch TDLib traffic or the app-private `thumb-*.jpg` cache only).
5. Tap **Audit existence**. Expected: `0 marked REMOTE_MISSING`.
6. Tap **Download + verify**. Expected: `Restore state: COMPLETED`, a file appears under
   `files/restored/`, and its SHA-256 equals the original.
7. Run `tools/verify-index-restore.sh --expected-sha <original sha256>` and record the
   output in the T0-7 row of the Phase 0 report.

**T0-7(b) — full app-data wipe + re-login (HUMAN-assisted)**

1. While `Ready`, tap **Wipe everything** (two taps: the app then exits), or run
   `adb shell pm clear com.example.gallerypoc`. This deletes Room, the TDLib database,
   app-private restored files and the wrapped DB key. The server-side messages remain.
2. Relaunch and sign in again to the **same** test account (phone + OTP + 2FA). Expected:
   a new TDLib database and a newly wrapped key; no old local state is reused.
3. Repeat T0-7(a) steps 3–6. Expected: rebuild finds the old captions, thumbnails load,
   and the restored SHA-256 matches the original.
4. Expected: the rebuilt record is not queued for upload again (the remote index already
   contains its SHA-256).
5. Record sanitized evidence (counts, state names, digest match) in
   `docs/tdlib-notes.md` and the Phase 0 report. Never record phone numbers, OTPs,
   captions, file names or session data.

## Live T0-8 run (TDLib pending-send behaviour)

1. Kill the process at `AFTER_TD_SEND_BEFORE_DB_COMMIT`.
2. Before the next send, inspect whether the pinned TDLib resumes, retains or drops the
   unsent message after restart; record the observed behaviour in `docs/tdlib-notes.md`.
3. Expected: the reconciler either adopts the resumed send and waits for its ack, or
   removes the pending message before re-queuing. No duplicate message is produced.

## P4 Library timeline device check (H-5)

Prerequisites: H-5 (device/emulator API 29+ preferred arm64 API 34+), a debug build with at
least a few hundred test photos/videos spanning several days and months (include a photo from
today's month/day in an earlier year for On This Day). No live Telegram credentials needed.

1. Fresh install: grant the media permission when prompted. Expected: the Library fills
   newest-first; denials show the permission empty state with an Allow action; partial access
   shows the banner and a working Manage action.
2. Check thumbnails load via `ContentResolver.loadThumbnail` for photos and videos (video badge and
   duration), and that editing/replacing a file refreshes its thumbnail instead of showing a stale
   cached one.
3. Pinch between 3, 4, 5 and 7 columns while deep in the timeline. Expected: the same photo stays
   under the fingers after each step; headers switch between day (3-5) and month (7); a single
   continuous pinch can cross multiple steps; the overflow menu shows the same grid sizes and
   marks the current one.
4. Scroll through month boundaries: the Living Date rolls to the new day/month; tap it or the
   overflow "Jump to month" and pick a month; expected jump lands on that month. Drag the scrub
   thumb: the bubble follows inside the thumb, day/month text updates, and haptics fire at each
   month boundary.
5. TalkBack: reach the header date, filter chips, tiles, scrub thumb, overflow menu and Jump to
   month sheet. Expected: headings/selected states are announced, filters are operable and show a
   checkmark plus selected state, the scrub thumb supports setProgress and Previous/Next month and
   Jump to month custom actions, and tiles announce photo/video with date (and favorite state).
6. Toggle dark mode and set font scale to 200%: Living Date, On This Day and bottom bar must wrap
   or grow without clipping; the bottom bar stacks and stays clear of the grid and scrub track; glass
   keeps ink-only text/icons legible over real photos.
7. On This Day: with a matching earlier-year photo, the row appears at the top with thumbnails and
   years; dismiss it and relaunch the same day (it stays dismissed), then check it returns on a
   different date if the clock advances. Tapping a thumbnail currently calls the P5 `onOpenMedia`
   hook (no viewer in P4).
8. Scroll deep into the timeline and kill the process (`adb shell am force-stop
   com.example.gallerypoc`), then relaunch. Expected: the same photo and offset restore once the
   first page loads; returning from another app keeps position. Change a filter chip: expected reset
   to the top and cleared saved anchor.
9. In a debug build, open overflow → Settings → Developer → Diagnostics; expected the Phase 0
   harness opens and Back returns to Settings. In a release build the diagnostics item must be
   absent. Confirm no backup/upload/Telegram UI is reachable from the Library.

## P5 Viewer device check (H-5)

Prerequisites: H-5 (device/emulator, API 29 and API 30+ preferred arm64 API 34+), a debug build
with a very large photo (e.g. 50 MP), normal photos and videos, a long video, a photo with camera
EXIF, one photo with GPS, and one deliberately unsupported/corrupt video file. Use test copies for
delete checks. No live Telegram credentials needed.

1. Open a photo from the Library timeline. Expected: a shared-element transition grows from the
   tile, the Living Date stays top-left and matches the Library, swiping pages through the same
   filter/hidden-album order, and predictive back (gesture and system Back) scales/fades toward
   the Library tile and returns to the same position.
2. Pinch-zoom deep into the very large photo. Expected: sub-sampled detail stays usable, pan/pinch
   remain smooth, page swipes are locked only while zoomed, and tapping toggles chrome with the
   image's labelled Hide/Show controls action. Flick the photo away (while not zoomed): expected it
   dismisses cleanly. Rotate or resize the window and confirm no stale zoom lock remains.
3. Play the long video. Expected: it starts muted, one player is reused when paging between videos,
   leaving the app/page pauses and stops it, and returning to the video restarts cleanly. Scrub to
   the middle and near the end (position updates, seek lands accurately), toggle mute and verify
   the state announcement, cycle 0.5×/1×/1.5×/2× speeds, and check the bottom row sits on the
   gradient scrim over bright frames. Start another audio app / receive a call or plug-unplug
   headphones: expected audio focus pause/resume or pause on noisy route as appropriate.
4. Open the deliberately unsupported/corrupt video. Expected: polite announcement of "This video
   can't be played" with an "Open in another app" button; tapping opens a chooser, and a missing
   handler shows the unavailable-action snackbar instead of crashing.
5. Open Details. Expected: date, name, folder, size, resolution, video duration when applicable
   and available camera EXIF load without blocking the UI. Before tapping "Show location" there
   must be no `ACCESS_MEDIA_LOCATION` prompt and no coordinates. Tap "Show location": the
   permission prompt appears; granting shows coordinates for the GPS photo, denying shows the
   denied message with a "Show location" retry, and a photo without GPS says no location saved.
   Use the close button (sheet slides away) and swipe dismiss. Confirm no file names, paths, GPS
   or EXIF values appear in logcat.
6. Toggle Favorite in More actions: expected no system dialog, an immediate state change and
   timeline update, and the page does not jump. Force-stop (`adb shell am force-stop
   com.example.gallerypoc`), relaunch and open the viewer: expected Favorite survived. Share,
   Edit and Use As open their choosers and cancel cleanly; if no handler exists, the snackbar
   appears.
7. Delete on API 30+: tap Delete and expect one system delete dialog with no second in-app
   confirmation; confirm removes the file and cancel keeps it. Delete on API 29: expect the
   in-app confirmation first, then the direct delete; if the recoverable security consent appears,
   grant it and confirm the file is deleted, and verify denial/failure keeps the file with a
   snackbar. No additional storage permission prompt should appear.
8. With the viewer open on page N, trigger process death (`adb shell am force-stop
   com.example.gallerypoc`) and relaunch. Expected: the viewer restores the same query and current
   item by ID (or clamps to a fallback page if that item disappeared); returning from another app
   keeps the page. Back closes the viewer and returns to the Library.
9. TalkBack: open a photo and a video. Expected traversal reaches Back, the Living Date heading,
   Details and More actions before the media; photo/video tap actions are labelled; video
   scrubber, play/pause, mute (with state) and speed choices (selected/checkmark) are operable;
   the error overlay is announced politely. At 200% font and RTL the top date wraps, the sheet
   scrolls and video controls stay reachable without clipping. In light system theme the status
   and navigation icons remain light on the black viewer, and chrome stays readable over white
   or bright frames.
10. On Android 14+, confirm the viewer intentionally renders Ultra HDR photos without gain-map HDR
    (the sub-sampling pipeline does not preserve it); this is the documented skip, revisit only if
    the pipeline gains gain-map support.

## P6 Selection, Albums and Search device check (H-5)

Prerequisites: H-5 (device/emulator; API 29 and API 30+ preferred, arm64 API 34+), a debug build
with a library of 500+ items (including at least two buckets whose display names match and at
least one test copy per delete check), and a folder with `%` or `_` in a filename. Use test copies
for delete checks only. No live Telegram credentials needed.

1. Long-press a tile. Expected: selection starts with a haptic tick, the top bar shows the count,
   and the floating action bar replaces the tab bar. Tap more tiles to toggle them: each selected
   tile shows the dark scrim, amber border, check badge and "Selected" state. Drag to the top and
   bottom edges and hold: expected edge auto-scroll continues and the range extends as new rows
   appear, including across pages not yet loaded. Back clears selection first; leaving the app and
   returning (or rotating) keeps the selection, while force-stop/process death does not store the
   ID set in SavedStateHandle.
2. With 500+ items selected, tap Share: expected the chooser receives at most 100 items and a
   snackbar states the shared count out of the total; "Select all" then Share reports the cap.
   Favorite toggles all selected items with no system dialog. Delete test copies on API 30+:
   expected chunked system delete dialogs (one per 100 items) with no extra in-app confirmation;
   cancel keeps the remaining items and confirm deletes that chunk. Delete on API 29: expected one
   in-app confirmation, then direct delete; if recoverable consent appears grant it and confirm
   deletion, and verify denial/failure leaves files with a snackbar. Cancel/deny paths must never
   delete files outside the selection.
3. TalkBack on the selection UI: selected tiles announce selected/favourite state and expose a
   Select long-click action; top-bar Close/Select all and the three bottom actions are reachable
   and labelled. At 200% font the count/action labels wrap or stack without clipping; actions are
   ink-only on glass with adequate contrast over bright photos.
4. Albums: open the Albums tab from the bottom bar. Expected: buckets are grouped by `bucket_id`
   (two folders that share a display name appear as separate albums), covers and counts match,
   and the empty state appears with no visible media. Open an album: expected detail rows show
   thumbnail, name, album/date metadata and a labelled overflow. Hide an album from its overflow:
   its items disappear from Library/timeline but the album stays listed with the "Hidden from
   timeline" badge and "Show in timeline" action; toggle it back and confirm items return. Verify
   the hidden state survives app restart. Confirm Back closes album detail first and Back again
   returns to Library.
5. Show in Library: from an album detail row, choose overflow → Show in Library. Expected: the
   app returns to the Library on the All timeline, the album is unhidden if it was hidden, and the
   grid scrolls to and highlights the matching row. Repeat from a search result and from the
   Viewer overflow; expected the same jump and the Viewer closes cleanly.
6. Search: type a filename fragment, an album name, `50%` or `a_b`, `March 2025`, `2025`,
   `2025-03-15` and a date plus a filename term. Expected results settle after the debounce with
   no false "No matches" flash, pending shows progress, no-match copy appears only when settled,
   `%`/`_` match literally, and filename/album/date terms combine. Cycle all four sort chips: Date
   taken and Date added show day headers, Name and Size show no headers; order changes correctly.
   Clear button empties the query. Force-stop while on Search and relaunch: expected the selected
   tab, query and sort restore.
7. Open a photo and a video from album detail and from search results. Expected: the Viewer opens
   and swipes through visible media; Back returns to the tab it was opened from. Rotate/resize and
   use predictive back; check 200% font and RTL on Albums, Search and their empty/no-results
   states. Confirm logcat has no file names, paths, dates or other PII from selection, albums or
   search.

## P7 States, permissions, Settings and ACTION_VIEW device check (H-5)

Prerequisites: H-5 (device/emulator; ideally API 29, API 33 and API 34+ profiles), a debug build
and a release build, a library with a few photos/videos, one very large/corrupt photo and one
corrupt video, and a file manager that can open images/videos. Use test copies for destructive
checks. No live Telegram credentials needed.

1. Fresh install. Expected: the Library shows the "Allow access to your photos" explanation and
   "Allow access" button; no system permission dialog appears on launch. Tap Allow access:
   the system prompt appears for the right API level (storage on API 29–32; photos/videos on
   API 33; photos/videos with selected-access option on API 34+). Deny once: the explanation
   returns; deny permanently (or revoke in Settings): "Photo access is turned off" appears with
   "Open settings", and returning after granting updates the Library without a restart.
2. Android 14+ partial access: on the prompt choose selected photos/videos. Expected: the
   Library shows "Showing selected photos only" with "Manage"; tapping Manage opens the system
   selection sheet, adding a photo makes it appear after returning, and the banner remains
   accurate. Remove all access and confirm "Not allowed" plus the permission explanation.
3. Settings photo access: open overflow → Settings. Expected: "Photo access" shows the current
   state and "Open system settings" opens the app's system settings page; changing permission
   there updates Library and Settings on return. Repeat step 1 on API 29, 32/33 and 36 so the
   pre-ask explanation and permanent-denial path are covered on each branch.
4. States: with no media/permission or a filter with no matches, confirm Library empty copy,
   "Show all photos", Albums empty/loading/error+Try again, Search prompt/loading/error+Try
   again/no matches, and Viewer loading/error/no-longer-available copy. Open the corrupt photo:
   expect "This item can't be opened" with Close; open a very large photo: expect "Loading…"
   before the image. Open the corrupt video: expect "This video can't be played" and "Open in
   another app"; the chooser must not list GalleryVault, and if no other handler exists the
   snackbar appears instead of a crash.
5. Settings: overflow → Settings; toggle Reduce transparency off/on. Expected: Library header
   and bottom bar switch between blur (API 31+, non-low-RAM) and solid bars, and the choice
   survives app restart. Hide an album in Albums, open Settings → Hidden albums: the album is
   listed sorted by name with its count; tap Show and confirm it disappears from the list and
   returns to the Library timeline. Confirm the empty and error/loading states for hidden albums,
   and the app version under About. In a debug build, Developer → Diagnostics opens the Phase 0
   harness (non-exported) and Back returns to Settings; in a release build no Developer section
   or harness screen is present.
6. ACTION_VIEW: from a file manager open a photo and a video with GalleryVault. Expected: each
   opens immediately using the temporary URI grant (no photo permission prompt required, no
   Library/Room mutation), the top bar has Back and More only, and More offers only Share and
   Open in another app (no Favorite, Edit, Use as, Details, Show in Library or Delete). Rotate
   while open: the item stays. Back or close returns to the file manager. Share and Open in
   another app open chooser sheets; no entry loops back to GalleryVault. Repeat with a video
   whose playback fails to confirm the same recovery path.
7. Accessibility and adaptation: TalkBack on permission/partial banners, empty/error messages
   (titles are headings), Settings switch (state announced, one focus target), hidden-album
   Show labels, and external viewer Back/More. At 200% font and RTL verify Settings and state
   messages wrap without clipping and all actions stay reachable. Check light/dark theme and
   logcat: no file names, paths, URIs, phone numbers, GPS or keys from P7 flows.

## P8 Performance, accessibility and benchmark device check (H-5, H-12)

Prerequisites: H-5 (physical phone preferred, API 34+ recommended; API 33+ needed for
Baseline Profile collection), USB debugging, a real gallery on the phone (test copies only
for destructive checks) and the debug build. Full command reference:
`docs/design/BENCHMARKS.md`.

1. **Debug synthetic seeder (never touches real media).** Note the real photo count first.
   Seed 50,000 rows either from Library overflow → Settings → Developer → Diagnostics →
   Synthetic media (debug) → **Seed 50,000**, or over adb:
   `adb shell am broadcast -a com.example.gallerypoc.DEBUG_SEED_SYNTHETIC -p com.example.gallerypoc --ei count 50000`,
   then `adb shell run-as com.example.gallerypoc cat files/debug/synthetic-seed.json`.
   Expected: `volume_name=debug_synthetic`, `synthetic_rows=50000`, real rows still present
   and unchanged; the Library shows 50,000 colour placeholders (no disk/MediaStore reads),
   scrolls and jump-to-month/scrub work; removing the seed
   (`DEBUG_CLEAR_SYNTHETIC` or **Remove synthetic**) restores the real-only timeline and
   real files/photos are never deleted or modified. After a normal media sync, synthetic
   rows must not appear as missing/errors.
2. **StrictMode (debug only).** With `adb logcat -c` then `adb logcat -s StrictMode:V`
   running, scroll the seeded timeline, pinch columns, open Albums/Search, open a
   photo/video and its Details sheet, rotate, and return. Expected: no main-thread
   disk/network violations or leaked-closeable reports in ordinary navigation; note any
   reported stack traces in the report. On a release-like build StrictMode is absent.
3. **TalkBack + largest font (200%).** Enable TalkBack and set Display → Font size to the
   largest (200%). Walk Library, Albums, Search, Viewer (photo, video, info sheet), external
   viewer, Settings and every empty/loading/error state. Expected: tiles announce type,
   date, time, duration for video, favorite and selected state; loading indicators have
   labels; no important text or action is clipped or unreachable; Search's header scrolls
   internally instead of pushing results off-screen; all tiles/chips/controls have at least
   48 dp touch targets.
4. **RTL and animator scale 0.** Force RTL layout direction (Developer options → Force RTL
   layout direction) and walk the screens: directional icons (Back, list/overflow) mirror
   and the Living Date/header layout flips without clipping. Set Developer options →
   Animator duration scale to **Off** and walk Library → Viewer → back, pinch/scrub, filter
   chips and sheets: movement snaps/fades, nothing disappears or gets stuck.
5. **Macrobenchmarks on a release-like build.** Following §4–§5 of
   `docs/design/BENCHMARKS.md`, install `benchmarkRelease`, grant media access, warm the
   index once, then run `./gradlew :benchmark:connectedBenchmarkReleaseAndroidTest`.
   Expected targets with real media and warm index: `timeToFullDisplayMs` (median cold
   start, `reportFullyDrawn` after first timeline content) **< 500 ms**;
   `frameDurationCpuMs` P95 scrolling **≤ 16.6 ms** (record `frameOverrunMs` P95 too).
   Do not use the synthetic debug dataset for these release-target numbers.
6. **Baseline Profile generation.** With the phone connected, unlocked and permissions
   granted, run `./gradlew :app:generateReleaseBaselineProfile`. Expected: the two
   `BaselineProfileGenerator` tests pass on the phone (`useConnectedDevices = true`, no
   emulator), a profile appears under `app/src/release/generated/baselineProfiles/`, and
   `assembleBenchmarkRelease` packages it as `assets/dexopt/baseline.prof`. Review before
   committing; record the command output, phone model, Android API, media count and date.
7. **Release hygiene.** Confirm the release-like build (and `release` when the gate is
   approved) has no Developer → Diagnostics row, no debug harness/seeder/receiver classes,
   and that `assembleRelease` still fails `verifyReleaseGates` while
   `telegram_tos_written_approval=false`.
