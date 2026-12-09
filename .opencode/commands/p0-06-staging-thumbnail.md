---
description: "Phase 0 step 6: streaming SHA-256, staging copy, thumbnails, Photo Picker enqueue"
agent: build
---

Mode: build agent. Execute directly; do not write a plan and wait.

**Read first:** `docs/PRD_v2.md` §6.1–§6.2, §8.2 steps 1–2, §10.2, §10.3.

**Do** (in `:core:media`)
1. `StreamingSha256`: 64 KiB buffer, never loads a whole file.
2. `StagingManager`: stream-copy from a `Uri` into app-private staging **while hashing**; record size, `date_modified` and generation before and after; if they changed or the staged SHA-256 differs from the expected blob hash, report `SourceChanged`. Free-space preflight (`free ≥ size + 256 MiB`, injectable `FreeSpaceProvider`) ⇒ `LowStorage`. Cleanup after terminal states and an **orphan sweep** (delete staging files not referenced by an `IN_FLIGHT` attempt).
3. `ThumbnailGenerator`: JPEG, ≤ 320 px on each side, ≤ 200 KB (reduce quality until it fits), correct EXIF orientation; photos via `ImageDecoder`/sampled decode, videos via a frame grab. Returns width/height for `InputThumbnail`.
4. Harness: pick files with the system Photo Picker (`PickVisualMedia`, no storage permission), hash them, create/reuse `content_blobs`, and call `enqueueBackup` so records appear as `QUEUED` in the live list.
5. Tests: hash known vectors; a 200 MB file hashed with bounded memory; changed-source detection; low-space path; thumbnail size limits; orphan sweep.

**Verify:** `./gradlew :core:media:testDebugUnitTest` plus instrumented tests for staging and thumbnails.

**Done when:** a picked photo and video reach `QUEUED` with a correct `blob_sha256`, and staging leaves no orphan files.

**Commit:** `feat(core-media): streaming hash, staging, thumbnails, picker enqueue`
