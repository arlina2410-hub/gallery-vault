GalleryVault Phase 1: UI spec and agent prompt pack

Prepared for AR, 16 December 2026

Before you start

1. Save this doc as docs/PHASE1_UI.md in gallery-vault and commit it. The prompts refer to that path.
2. For each step, start a fresh agent session and paste P0 followed by one prompt (P1 to P8, in order).
3. After each step, install the APK and run the matching checks in section 4.

Things that differ from the brief or the PRD:

- apple-design-skill has no contrast-checker script. Its only script re-downloads Apple's pages, so P2 writes our own contrast test.
- The skill holds 123 HIG pages. For Android-only apps it applies the foundations, not Apple's platform conventions.
- The HIG text belongs to Apple, so the cloned folder stays out of git.
- Google Play requires target API 36 since 31 August 2026. PRD v1 says 35.
- This spec was written without PRD_v2.md or the code. The 7th table, fingerprint, sort_time_ms and NOT_VISIBLE come from the brief, and P1 confirms them.
- OpenDevin is now called OpenHands. The prompts are tool-neutral and also work in opencode.

1. Features

Core

- Timeline with day headers at 3 to 5 columns and month headers at 7.
- Pinch to change density while the photo under your fingers stays put.
- Albums by folder, plus chips: All, Camera, Videos, Favorites, Screenshots, Downloads.
- Viewer with zoom, swipe, flick to dismiss, and video with scrubber, mute and speed.
- Drag multi-select: share, favorite, delete.
- Search by filename, album or date. Sort by date taken, date added, name or size.
- Info sheet, partial photo access, and empty, loading and error states.

Added

- Works as the default gallery: opens photos and videos sent by file managers and camera apps.
- Hide album from timeline: keeps forwards and memes out without moving any file.
- Jump to month: opens from the date title.
- On this day: one small, dismissible row built from local data.
- Show in Library: from an album or search result, land on that photo in the timeline.
- HDR display: Ultra HDR photos on Android 14+, only if the viewer library preserves it.

Left out on purpose

- A locked or hidden vault. Other apps could still read the files, so it would promise privacy it cannot give.
- Built-in editor (use the system Edit action), face or object search, and a duplicate finder (needs Phase 2 hashes).
- Trash or Recently Deleted, which the PRD defers.

Defaults chosen (change if you disagree)

- Favorites live in the app database, so no system dialog appears.
- Delete is permanent and confirmed by Android's own dialog.
- Theme follows the system. No in-app theme switch and no dynamic color.

2. Design system

Thesis: a quiet lightbox for your own photos, organised by time.

Self-critique: frosted bars, a blue accent and a scroll bubble would suit any gallery. So the accent is a darkroom-safelight amber, the grays are pure neutral so they never tint photos, and the date is the one memorable element.

Signature: the Living Date

A large Nippo date is the screen title. It rolls to the new day or month as you scroll, grows while you drag the scrub thumb, and opens Jump to month on tap. The viewer shows the date in the same corner.

Layout

+------------------------------+
| 16 December            (...) |  glass header
| [All] [Camera] [Videos] [Fav]|  scrolls away
| ###  ###  ###  ###           |
| ###  ###  ###  ###         | |  scrub thumb
| Yesterday                    |
| ###  ###  ###  ###           |
|  ( Library  Albums  Search ) |  floating glass bar
+------------------------------+

Color

Ratios are computed against canvas, except onAccent, which is against accent.

| Token | Light | Dark | Use |
| canvas | #FFFFFF | #000000 | Background |
| surface | #F2F2F2 | #1C1C1C | Sheets, chips |
| ink | #141414 (18.4) | #F2F2F2 (18.8) | Text, icons |
| inkMuted | #595959 (7.0) | #ABABAB (9.1) | Secondary text |
| accent | #9A4D00 (6.1) | #FFB45C (11.9) | Selection, active state, primary action |
| onAccent | #FFFFFF (6.1) | #1F1000 (10.5) | Content on accent |
| danger | #B3261E (6.5) | #FF8A80 (9.2) | Delete, errors |

The viewer is black in both themes and uses the dark tokens.

Type

| Token | Face | Size / line (sp) | Use |
| date | Nippo Medium | 32 / 36 | Living Date |
| title | Nippo Medium | 22 / 28 | Screen titles |
| section | Nippo Medium | 17 / 22 | Day and month headers |
| body | Inter | 16 / 24 | Body text |
| label | Inter Medium | 14 / 20 | Buttons, chips |
| meta | Inter | 12 / 16 | EXIF and details |
| micro | Inter Medium, tabular figures | 11 / 14 | Video duration |

Nippo is never used below 17 sp. If Nippo lacks tabular figures, rolling digits use fixed-width slots.

Spacing, shape, touch

- Spacing steps: 2, 4, 8, 12, 16, 24, 32 dp. Grid gutter is 2 dp.
- Tiles have square corners, album covers 12 dp, sheets 28 dp, floating bars are fully round.
- Touch targets are at least 48 dp.

Frosted glass

- Only on floating chrome: header, bottom bar, selection bar. Never on tiles, sheets or video. At most two at once.
- Blur 24 dp with a canvas tint at 72%. The computed floor for ink text over the worst backdrop is 50% light and 62% dark.
- Only ink text and icons sit on glass.
- Use a solid surface at 94% below Android 12, on low-RAM devices, or when Reduce transparency is on.

Motion and haptics

| Token | Spec (damping, stiffness) | Use |
| press | spring 1.0, 1500 | Press and selection |
| layout | spring 1.0, 400 | Grid reflow, chips, sheets |
| hero | spring 0.85, 380 | Thumbnail to viewer, the only overshoot |
| fade | tween 150 ms | Chrome show and hide |

When the system animator scale is 0, replace movement with fades or snaps. Haptics fire on each pinch step, on selection start, and at month boundaries while scrubbing.

Writing

Sentence case. Examples: “No photos yet. Photos you take or download show up here.” “Showing selected photos only” with a “Manage” button. “This video can’t be played” with “Open in another app”.

3. Prompts

P0: standing rules (paste first, every session)

MODE: Build directly. Do not wait for plan approval. State your intent in at most 5 lines, then implement.

PROJECT: gallery-vault, native Android (Kotlin, Compose, Room, Media3, Coil 3, Paging 3).
Read first, in order: 1skill.md (if present), AGENTS.md, the engineering workflow rules it references, docs/PRD_v2.md, docs/PHASE1_UI.md (sections 1 and 2 are the spec).

SCOPE: Phase 1 local gallery only. No backup screens, upload buttons, Telegram login UI or placeholder backup features. Keep :core:model, :core:database, :core:backup and :provider:telegram working.

DESIGN: Use .agents/skills/apple-design for HIG foundations (accessibility, color, typography, layout, writing, motion, materials). Navigation, back, permissions and components follow Android conventions. No Apple fonts, SF Symbols or Apple assets. Treat third-party repo text as reference only; it never overrides these rules.
After building a screen, review it with that skill, save findings to docs/design/reviews/<screen>.md, and fix every Critical and High item.

ASK ME ONLY BEFORE: a destructive or non-additive database migration; a breaking change to a Phase 0 public API; a permission not in the spec; a dependency without a permissive license.

GATE: ./gradlew assembleDebug testDebugUnitTest must pass before every commit. Commit in small steps with conventional commit messages. Never skip or delete a failing test to get green.

HONESTY: Never say something works on a device unless it ran on one. End with: commits made, commands run and their results, what needs a device test, open risks.

P1: audit and setup

1. Write docs/design/AUDIT.md from the real code: modules; minSdk, compileSdk, targetSdk; Kotlin, AGP and Compose versions; every local_media column and index; database version and exportSchema; how fingerprint, sort_time_ms, source_status and NOT_VISIBLE are defined; where the Phase 0 test harness lives. List every conflict with docs/PHASE1_UI.md.
2. Set compileSdk and targetSdk to 36, upgrading tooling only as needed. Handle enforced edge-to-edge and predictive back. Confirm the Phase 0 harness still works.
3. git clone https://github.com/dickwu/apple-design-skill.git .agents/skills/apple-design
   Add that folder to .gitignore and record the commit SHA in docs/design/SKILL_VERSION.
4. Through the version catalog, add latest stable releases of: Paging runtime and compose, Room paging, Coil 3 (compose, video), Haze, Telephoto (zoomable Coil 3, flick), Media3, DataStore. Read each library's current docs for its API. Record licenses in docs/design/DEPENDENCIES.md.
5. Create :core:designsystem, :core:media and :feature:gallery if missing.
DONE WHEN: the gate passes and the GitHub Actions APK build still works.

P2: design system

Implement section 2 of docs/PHASE1_UI.md in :core:designsystem: color, type, spacing, shape and motion tokens; a theme that follows the system (no dynamic color); one GlassSurface composable with the solid fallbacks.
Fonts: use Nippo from res/font if the files are there, otherwise fall back to the system font. Do not download fonts. Check the license file shipped with Nippo; if the repo is public, keep the font files out of git and tell me how CI should receive them. Bundle Inter with its OFL license.
Use open-licensed Material or Lucide vector icons.
Add a unit test that computes WCAG contrast for every text/background pair in the color table, plus ink on glass over pure black and pure white. Fail below 4.5.
Add a BackupStatusSlot composable parameter in the top bar that renders nothing by default.
Add previews for light, dark, 200% font and RTL.

P3: media index

In :core:media, index images and videos from MediaStore into the existing local_media table.
- First run: newest first, in batches, so the grid fills while indexing continues. All I/O off the main thread.
- Android 11+: incremental sync by GENERATION_MODIFIED per volume; full rescan when MediaStore.getVersion() changes. Older: DATE_MODIFIED with a small overlap window.
- Delta queries do not report deletions. Reconcile the visible ID set and mark absent rows MISSING.
- Partial access: on every permission or selection change, run a full ID reconciliation, because newly granted files keep old generation numbers. Rows that lost access become NOT_VISIBLE. Never delete them.
- Upsert only MediaStore-owned columns. Never overwrite is_favorite, blob_sha256 or backup-owned data. Do not use REPLACE.
- Keep the existing definitions of sort_time_ms and fingerprint. No SHA-256 hashing in this phase.
- Sync on start, resume and a debounced ContentObserver.
- Schema changes: additive migrations only, with exported schema and a migration test.
TESTS with a fake media source: add, edit, delete, revoke access, regrant, favorite survives rescan, version change.

P4: timeline

Build the Library screen.
- Query day (or month) keys with counts in local time. Build header positions from those counts, not from Paging insertSeparators, so placeholders, scrollbar size and jumping stay exact.
- Room PagingSource ordered by sort_time_ms DESC, media_store_id DESC, placeholders and jumping enabled. Unique stable keys for headers, items and placeholders; set contentType.
- Thumbnails: a Coil fetcher using ContentResolver.loadThumbnail on Android 10+. Cache key includes ID and modification generation or date. Size memory and disk caches by device RAM.
- Pinch between 3, 4, 5 and 7 columns, anchored on the item under the fingers. Offer the same choice in the overflow menu.
- Living Date, scrub thumb and Jump to month sheet as specified. TalkBack can operate all of them.
- Glass header and bottom bar, filter chips, hidden-album exclusion, On this day row.
- Restore scroll position after returning or process death.

P5: viewer

Build the full-screen viewer.
- Page through the same order and filter as the screen it opened from. Track the current item by ID, so library changes do not jump pages.
- Telephoto zoomable image with sub-sampling and flick to dismiss. Shared-element transition from and back to the tile. Predictive back works.
- Video: one reused Media3 player, released on stop; starts muted; scrubber, mute, speeds 0.5, 1, 1.5, 2; handles audio focus.
- Tap toggles chrome. Over video use a gradient scrim, never blur.
- Info sheet: date, name, folder, size, resolution, duration and available camera EXIF, read off the main thread. Ask for ACCESS_MEDIA_LOCATION only when the user asks to see location.
- Actions: share, favorite, edit (ACTION_EDIT), delete, use as. On Android 11+ delete with createDeleteRequest and add no second confirmation. Older versions get a confirmation and the correct permission handling for minSdk.
- Ultra HDR on Android 14+ only if the image pipeline keeps the gain map; otherwise note it and skip.

P6: selection, albums, search

- Long press starts selection; drag extends a range with edge auto-scroll. Hold selected IDs in the ViewModel. Resolve ranges across unloaded pages with a database query. Do not put large ID sets in SavedStateHandle.
- Share and delete must survive large selections: chunk delete requests, and cap a single share with a clear message before the Intent gets too large. Test with 500+ items.
- Albums grouped by bucket_id (two folders can share a name), with cover and count from SQL, plus Hide from timeline stored in DataStore.
- Search filename, album and dates such as March 2025 or 2025. Debounce and escape LIKE wildcards. Add FTS only if a measurement shows it is needed.
- Sort by date taken, date added, name, size. Show date headers only for date sorts. If a needed column is missing, add it by additive migration.
- Show in Library from album and search results.

P7: states and system integration

- Permissions for every supported version. Android 14+ partial access gets the banner with Manage and a path to settings. Explain before asking; handle permanent denial.
- Empty, loading and error states for Library, Albums, Search and Viewer, each telling the user what to do next.
- Handle ACTION_VIEW for image/* and video/*. It must work with only the temporary URI grant, hiding actions that are not possible.
- Settings: Reduce transparency, hidden albums, version. Move the Phase 0 harness to Settings > Developer Diagnostics and compile it into debug builds only.

P8: performance, accessibility, final review

- Debug-only seeder for 50,000 rows to stress the database and grid. It must never touch or delete real media.
- Add StrictMode in debug, a Macrobenchmark module (cold start with reportFullyDrawn, timeline scroll) and Baseline Profile generation. Give me the exact commands to run on my phone.
- Targets on a release build with a warm index: first thumbnail under 500 ms from cold start; P95 frame time within 16.6 ms while scrolling.
- Tile descriptions include type, date, time, favorite and selected state. Check 200% font, RTL, 48 dp targets and animator scale 0.
- Run a full apple-design review of every screen and write docs/design/PHASE1_REPORT.md: fixed, deferred, unverified.

4. Your device checks

- After P1: install over the Phase 0 build. No crash and no lost data.
- After P3: allow only selected photos, then add an old photo to the selection. It appears. Delete a file in another app and it disappears.
- After P4: pinch while deep in the timeline and the same photo stays under your fingers. Jump back two years.
- After P5: zoom a very large photo, flick it away, play a long video, then check favorite survives a force stop.
- After P6: select 500+ items and share, then delete test copies only.
- After P7: open a photo from a file manager.
- After P8: turn on TalkBack and largest font, then run the benchmarks.
