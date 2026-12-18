---
id: T04-imaging
title: Imaging: decode, paint, export, save
status: draft        # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T00]
owns:
  - plans/T04-imaging.md
  - imaging/src/**
reads:
  - architecture.md
  - AGENTS.md
  - core/model/**
  - contracts/**
  - ui/common/**
  - testing/**
  - docs/BRIEF.md
  - plans/T00-foundation.md
  - plans/T02-meta.md
  - plans/T05-editor.md
  - plans/T06-markup.md
  - plans/T07-join-screen.md
  - plans/T08-save.md
  - plans/T09-clean.md
  - .tmp/proto/app/src/androidTest/kotlin/com/highsierralabs/photobench/proto/BenchTest.kt
updated: 2026-12-17
---

# T04: Imaging: decode, paint, export, save

## 1. Purpose

Everything that touches pixels and files: open a picture with its orientation applied, load a preview, paint a document onto a canvas, export it at full resolution with sharp downscaling, encode JPEG or PNG, search for a quality under a byte target, save through MediaStore without changing the original, and keep the session on disk. Carries PF-1: a 50 MP photo goes through every one of these without running out of memory. No screen of its own: the editor (T05), markup (T06), join screen (T07), save sheet (T08), clean flow (T09) and the app (T10) reach all of it through the interfaces of `contracts`.

## 2. Context and orientation

- **Module:** `imaging` (Android library), package `com.highsierralabs.photobench.imaging` (T00 §4.1). Its build file is T00's: `api(:contracts)` and AndroidX ExifInterface; no edge to `core/meta`, `core/join`, `ui/common` or any feature (`architecture.md` §3.2, D-21; T00 D-T00-09).
- **Done before this task starts:** T00 only. The contract shapes are T00 §4: `core/model` (§4.2: `SizeI`, `RectD`, `Affine` with `then`, `Geometry` with its five-step map, `EditDoc` with `outputSize()` and `sourceToOutput()`, `SourceRef.File(key, displayName, mimeType, storedSize, orientation)`, `SourceRef.Join(doc, layout)`, `JoinLayout` with `CellPlacement(cellIndex, src, dst)`, `PictureFormat.sniff`, `MetadataStripper`, `StripPolicy`, `SessionState`, `SessionCodec`, `Limits` with `fitUnderCap`), `contracts` (§4.4: `Preview`, `PictureSource`, `Imaging`, `OpenResult`, `ExportRequest`, `ExportResult`, `DownscaleOffer`, `MediaSaver`, `SavedPicture`, `SessionStore`, `SessionId`, `MarkPainter`, `Services`, `toMatrix`/`setOn`), `testing` (§4.6: `TestPictures`, `Fixtures` with `orientedJpeg` and `large(FIFTY_MP)`, `SavedFiles`, `CleanCheck`, `ContainerWalker` through the fixtures, `MediaStoreFixtures`, `TestPhotos`, `TestArgs`, `TestReport.metric`, `@PhoneOnly`, `@Smoke`, `PassThroughStripper`, `NoMarksPainter`, `HostActivity`), `scripts` (`check-task.mjs`, `device.mjs instrument|push|rm|host|shot`, `device-suite.mjs`). If T00 changed a shape while folding requests, T00's file wins; use it and log the mapping in §10.
- **Not done, and not to be waited for:** T01, T02, T03 and T13 run beside this task. The stripper (T02) is reached through `MetadataStripper` (T00 §4.2.6), faked by `testing`'s `PassThroughStripper` and by a recording fake written in this module's androidTest; a join's layout arrives inside `SourceRef.Join` (T03 computes it; tests build `JoinLayout` values by hand); marks are drawn by the injected `MarkPainter` (T06's later), faked here by `BoxMarkPainter` (androidTest: fills each mark's bounding box with its colour, so mark placement shows in pixels).
- **What the prototype showed** (`architecture.md` §2.2, `AGENTS.md` §3 "Bitmaps, memory and encoding"; its source `.tmp/proto/.../BenchTest.kt`, scratch, may be gone): bitmap pixels are native memory, about 190 MB a 50 MP bitmap; decode, draw turned 7.3 degrees and cropped, recycle, JPEG 92 peaked at 346 MB native on the 2 GB emulator (341 MB over a 5 MB baseline) in 3.5 s; six 8160x6120 bitmaps were held at once. The emulator's Java heap limit is 192 MB (`Runtime.maxMemory()`, prototype output). A decoded Pixel photo carries a gain map: `setGainmap(null)` after every decode on API 34 and up. A bitmap a `Canvas` drew into is freed only after `canvas.setBitmap(null)`. JPEG size rises strictly with quality; a quarter-size proxy does not predict full-size bytes (7.1x to 12.6x): the search encodes at full size. PNG of 50 MP: 13 to 17 s on the phone, 30 to 67 MB. An 8160x6120 test picture takes about 13 s to build on the emulator: `Fixtures.large` makes it once per device.
- **Terms.**
  - *Upright size*: the stored size turned by the EXIF orientation (5 to 8 swap the sides): `SourceRef.size`. All of `core/model` works in upright source px (T00 §4.2.3).
  - *Reduction chain*: how a source is brought to a scale `s` (output px per source px, below 1): for JPEG the decoder's power-of-two `inSampleSize` (DCT scaling, at most 8), then exact halving steps, then one filtered step of less than 2x, which is the painter's own draw (`architecture.md` §5).
  - *Heavy lane*: one process-wide mutex taken by every operation that allocates a full-size bitmap (an export, a full decode of a PNG, WebP or HEIF for a preview, each join cell's decode during an export), so two never overlap (§5: one full-size source and one full-size output at a time).
  - *Session root*: `noBackupFilesDir/sessions/`; a session is a folder there named by its `SessionId`, holding the copied originals and `state.json` (§10).

## 3. Scope

- **Owns:** `imaging/src/**`: `main` (the implementations and the factory), `test` (JVM unit tests of the pure parts), `androidTest` (device cases, the phone-only class, the debug host, `BoxMarkPainter`, a native-heap sampler, a recording stripper).
- **Read-only:** everything else; `imaging/build.gradle.kts` is T00's.
- **Non-goals:**
  - Drawing marks (T06), join layout and its cap (T03), resize and crop arithmetic (T01), the report and the stripper (T02). Reached through the contracts.
  - Any screen; the save sheet's states and wording (T08); the clean flow (T09); the join screen's own preview drawing (T07 §10); navigation, when sessions are created and deleted, binding real implementations (T10).
  - A region decode for sharper pixels at high zoom (T05 §10 declined it).
  - OUT-3's device cases (T08 holds three), ED-7's (T05, T06, T10 hold three), PL-4's (T10).

## 4. Interfaces

### Consumes

T00 §4.2 and §4.4 as listed in §2; `MarkPainter.draw(canvas, marks, sourceToCanvas)` (T00 §4.4.6); `MetadataStripper.strip(..., StripPolicy.EXPORT)` (T00 §4.2.6, or the streaming form of §11 C-1 if folded); `Limits` (`PIXEL_CAP`, `fitUnderCap`, `capScale`, `QUALITY_FLOOR`, `QUALITY_MAX`, `DOWNSCALE_OFFER_QUALITY`, `PREVIEW_LONG_SIDE_MIN`, `SAVE_RELATIVE_PATH`, `SESSION_MAX_AGE_DAYS`).

### Provides

Implementations of T00 §4.4, plus a factory. What later plans may rely on:

- **`object ImagingFactory`** (main): `fun create(context: Context, markPainter: MarkPainter, stripper: MetadataStripper): ImagingParts`, with `ImagingParts(imaging: Imaging, mediaSaver: MediaSaver, sessions: SessionStore)`. One `ImagingParts` per process (the heavy lane and the export cache are process-wide; a second `create` returns objects that share them). T10 calls it in its `Application` with T06's `CanvasMarkPainter` and T02's stripper; the debug hosts and device cases of T05 to T09 call it with `testing`'s fakes where the real one is not theirs (T05 §2, T06 §2 and T07 §2 assume this factory). `HostActivity.services()` (T00 §4.6.6) is overridden with it in this module's host.
- **`Imaging`** (T00 §4.4.3), main-safe, cancellable (a cancelled call throws `CancellationException` and leaves no file):
  - `open(uri, session)`: streams the bytes into the session folder as `<session>/src-NN.<ext>` (the sender's URI opened with `openInputStream` only, once), sniffs the type with `PictureFormat.sniff` on the first 32 bytes (never the name), reads the stored size (`inJustDecodeBounds`) and the EXIF orientation (`ExifInterface` on the copy; undefined, 0 or above 8 is 1), the sender's `OpenableColumns.DISPLAY_NAME` (`""` when none). `Opened(SourceRef.File)`, or `Unsupported(mimeType)` for `OTHER` and for a HEIF the device cannot decode, or `Failed(reason)` (unreadable, the grant gone, a bounds decode that fails for JPEG, PNG or WebP). A refused input leaves no file behind.
  - `source(ref): PictureSource`: for `SourceRef.File`, a source that decodes by the reduction chain; for `SourceRef.Join`, one that draws each `CellPlacement` from its cell's file, one cell at a time (M5). `preview(maxLongSide)` returns a `Preview` whose bitmap has the gain map dropped and mip maps on (`setHasMipMap(true)`, so a zoomed-out hardware draw does not alias); `drawInto(canvas, sourceToCanvas)` decodes at the scale that matrix needs.
  - `readOriginal(ref)`: the copy's bytes, unchanged (T09).
  - `paint(canvas, doc, preview, outputToCanvas)` and `paintFrame(canvas, doc, preview, frameToCanvas, withMarks)`: the document painter (D-01): the preview bitmap under `preview.sourceToBitmap` inverted, then `doc.sourceToOutput()` (or `geometry.sourceToFrame` for `paintFrame`), then the canvas matrix; clipped to the output rectangle in `paint`; then `markPainter.draw(canvas, doc.marks, sourceToCanvas)` with the same source-to-canvas matrix. No I/O, no decode, no bitmap allocation; one scratch `Matrix` per thread.
  - `export(doc, request, onProgress)`: full resolution from the original through `source(doc.source).drawInto` with the same draw calls as `paint`, the cap applied (`Limits.fitUnderCap`, `cappedFrom` set when it scaled), JPEG flattened on white, the output bitmap in the source's colour space, encoded, then `MetadataStripper` as the last step (D-05). With `targetBytes`: the size search of M6, whose `Encoded` is the very stripped encode it measured (D-06), or `TargetUnreachable(targetBytes, bytesAtFloor, offer)` with the offer's own encode. `onProgress` from 0 to 1, from any thread.
  - Requested additions it will implement once T00 folds them (§11): `plan(doc)` (T08 request 1), the richer progress and `PngTarget` (T08 request 2), `loadPixels` and `loadRegionPixels` (T07 request 3), and the file-backed result and stripper of C-1.
- **`MediaSaver.save(bytes, displayName, mimeType)`** (T00 §4.4.4): a new row in `MediaStore.Images.Media.getContentUri(VOLUME_EXTERNAL_PRIMARY)` with `DISPLAY_NAME`, `MIME_TYPE`, `RELATIVE_PATH = Limits.SAVE_RELATIVE_PATH`, `IS_PENDING = 1`; the bytes copied; `IS_PENDING = 0`; on any failure or cancellation the row is deleted and `SaveException` thrown. The wished name is sanitised (no path separators or control characters, at most 120 characters before the extension, the extension from the MIME type) and made free among the rows this app can see (`name`, `name_2`, `name_3`, ...); MediaStore resolves a clash with a row it cannot see; the returned `displayName` is read back from the row. Nothing but the new row is ever opened for writing.
- **`SessionStore`** (T00 §4.4.5) on the session root: `create` makes the folder; `write` encodes with `SessionCodec` into `state.json.new`, `fd.sync()`, renames over `state.json`; `read` returns null for a missing folder, a missing file or a `SessionFormatException` (the reason logged, never the content); `latest` is the folder with the newest `state.json`; `delete` removes the folder; `deleteOlderThan(days)` removes folders whose newest file is older than that, and empties the export cache (`cacheDir/export/`). `folder(id)` does no I/O.
- **Debug host** (androidTest, `node scripts/device.mjs host T04 --on phone --scene <s>`): scenes `card` (a test card opened through `open`, painted at screen size by `paint` with `BoxMarkPainter` and a document with a crop, a quarter turn, +7.3 degrees and four marks), `frame` (the same through `paintFrame`), `export` (that document exported as PNG and shown beside the screen picture). For looking only.

## 5. Plan of work

**M1. The 50 MP export path and its memory, first.** Goal: PF-1 inside the real export before anything is built on it. Work:
- `ReductionPlan` (pure): from the stored size, the format and the needed scale `s` (the larger axis length of the linear part of source-to-output), the `inSampleSize` (JPEG: the largest power of two not above `1/s`, at most 8; PNG and WebP: 1, see M3; HEIF: as JPEG, unverified), the exact halvings after it, and the factor left for the final draw, in (0.5, 1], or above 1 for an enlargement.
- The single-file `PictureSource.drawInto`: decode with `inPreferredConfig = ARGB_8888`, the colour space as decoded, `setGainmap(null)` at once (API 34+); halvings by drawing with `Matrix.setScale(0.5f, 0.5f)` and `FILTER_BITMAP_FLAG` into a `floor(w/2) x floor(h/2)` bitmap of the same colour space, each step's input recycled after `canvas.setBitmap(null)`; then one `drawBitmap` with `FILTER_BITMAP_FLAG or ANTI_ALIAS_FLAG` under `sourceToCanvas` composed with the orientation (`OrientationMatrix`, pure, as `Affine`) and the reduction; the decoded bitmap recycled before returning.
- `export` for `ExportRequest(JPEG, quality)` under the heavy lane: output size from `doc.outputSize()` and `Limits.fitUnderCap`; output bitmap `ARGB_8888` in the source's colour space (sRGB when null or not RGB), `eraseColor(WHITE)` for JPEG; `drawInto` with `doc.sourceToOutput()` then the cap scale; marks through `markPainter`; `canvas.setBitmap(null)`; encode with `Bitmap.compress` to a file in `cacheDir/export/` (not a growing `ByteArrayOutputStream`, §10); read it back, strip with `StripPolicy.EXPORT`, return `Encoded` with the stripped bytes and size; output bitmap recycled; temporary files deleted in `finally`. `ensureActive()` between phases and between halvings; progress after each phase.
- Device case `LargeExportTest.fiftyMegapixelExport` (§6) on `Fixtures.large(FIFTY_MP)` with this module's `NativeHeapSampler` (5 ms polling of `Debug.getNativeHeapAllocatedSize`, as the prototype), reporting through `TestReport.metric`.
Proof: the case passes on the phone AVD and prints native peak, Java heap peak and time per phase; the numbers go into Progress beside the prototype's (346 MB, 3.5 s).

**M2. Open: copy, sniff, size, orientation; previews.** Goal: IN-4. Work: the copy streamed with a 64 KiB buffer into the session folder, the extension from the sniffed type; `PictureFormat.sniff` (T00's rule); a bounds decode failing on HEIF is `Unsupported("image/heif")` (the device cannot decode it), on JPEG, PNG or WebP `Failed`; `OTHER` is `Unsupported` with the sender's MIME type; any failure deletes the partial copy. `OrientationMatrix` gives the upright size and the stored-to-upright `Affine` for all eight values, consistent with `SourceRef.File.size` (T00 §4.2.2). `preview(maxLongSide)`: the reduction chain to the scale that brings the upright long side to `maxLongSide` (never above 1); `Preview.sourceToBitmap` maps upright source px to the preview bitmap's px. A full decode (PNG, WebP, HEIF) runs in the heavy lane.
Proof: `OrientationMatrixTest` (JVM); device case `OpenTest.formatsAndOrientationsOpenUpright`.

**M3. Sharp reduction for every format.** Goal: ED-1's "downscaling stays sharp at large reductions" for PNG and WebP, whose sampled decode is point sampling, not an average `[M]` (the checkerboard decides; see its planted fault). Work: PNG and WebP decode at full size (sample 1) and reduce by exact halvings, which average 2x2 blocks, then the final draw. A non-JPEG whose full decode would exceed `NON_JPEG_FULL_DECODE_PX` (starting value 100 MP, §10) is sampled to fit, named in KDoc and reported to T12 as a known limit. JPEG keeps the DCT reduction up to 8, then halvings.
Proof: `ReductionPlanTest` (JVM); device case `ExportSharpnessTest.checkerboardReducedEightTimesIsEvenGrey`.

**M4. The painter under every geometry; the export's pixel rules; PNG; cancellation.** Goal: D-01's one painter for screen and file; §5's colour and transparency values; progress and a way to cancel a 13 to 17 s PNG. Work: `paint` and `paintFrame` as in §4. Export: the source's colour space kept (a join of mixed spaces is sRGB); JPEG flattened on white; PNG keeps alpha (`hasAlpha` from the source). `ExportRequest(PNG)`: progress from bytes written against an estimate (a PNG encode of a band of one sixteenth of the rows, copied into a small bitmap, times 16; shown at most 0.95 until done); cancellation through an `OutputStream` that throws `IOException` once the coroutine is cancelled, checked again after `compress` returns, the partial file deleted. The debug host.
Proof: device cases `ExportGeometryTest.cornersFollowTurnsFlipsStraightenAndScale` and `ExportPixelsTest.alphaFlattenedAndColourSpaceKept`; the host's three scenes screenshotted at phone portrait and landscape, opened, and described in Progress (painted card beside its export).

**M5. The join as a picture source.** Goal: D-04 without a flattened file, at the memory of one cell at a time. Work: `JoinPictureSource` over `SourceRef.Join(doc, layout)`: `drawInto(canvas, sourceToCanvas)` fills `RectD.of(layout.canvasSize)` with `doc.background` under the matrix, then for each `CellPlacement` in order: decode that cell's file at the scale its `dst` needs under the matrix (the reduction chain, sample chosen for the `src` rectangle's share), draw its `src` rectangle (in the cell's upright px, T00 §4.2.5) into its `dst` rectangle clipped to `dst`, recycle before the next cell; `ensureActive()` between cells. During an export this runs in the heavy lane, so a 3x3 join of 50 MP photos holds the output and one cell. `preview(maxLongSide)` decodes each cell once at its share of the long side (at least 256 px) and composes them into one preview bitmap of the join (for the editor, JN-5). Colour space: the cells' common one, else sRGB.
Proof: device case `JoinSourceTest.cellsLandInTheirRectangles` with hand-made `JoinLayout`s; `LargeExportTest` step (c) (§6).

**M6. The size search.** Goal: OUT-3's engine and D-06. Work:
- `SizeSearch` (pure, over a suspend `measure(quality): Long` that encodes, strips and returns the stripped size, keeping that encode until it is beaten or the search ends): integers from `QUALITY_FLOOR` (40) to `QUALITY_MAX` (100); `lo` = highest quality measured to fit, `hi` = lowest measured not to fit; first probe 100 (fits: done, one encode), then midpoints; at most 7 encodes (100, then at most 6 to separate 61 values). The result is the fitting encode with the highest quality measured, never re-encoded, so it never exceeds the target even if size were not monotonic in quality. 40 not fitting is unreachable.
- Unreachable: the full-size output bitmap is kept (the source already released), and `ScaleSearch` reduces it by the chain (halvings, one filtered step) to candidate sizes at `DOWNSCALE_OFFER_QUALITY` (80): first guess `sqrt(target / bytesAt80) * 0.95` (80 measured at full size if the search did not), then bisection on the long side in whole pixels until the bracket is under max(16 px, 1% of the long side), at most 6 renders, keeping the largest fitting encode: `DownscaleOffer(scale, size, encoded)`. A target that no long side of 16 px or more meets gives `offer = null`.
- If T08's `PngTarget` is folded (§11 C-3): the full-size PNG only if the band estimate is at most 0.9 of the target; otherwise, or if it does not fit, `ScaleSearch` with PNG encodes from the band estimate, at most 5.
- Progress: the search's steps map onto 0..1 (`step / 7`), or T08's richer form if folded.
Proof: `SizeSearchTest` and `ScaleSearchTest` (JVM); `LargeExportTest` step (b).

**M7. MediaSaver and the session store.** Goal: OUT-1's mechanics; PL-4's storage. Work: `MediaStoreSaver` and `FileSessionStore` as in §4; `DisplayNames` (pure: sanitise; first free name among taken ones); the session store's file logic in a class over `java.io.File` only, so it runs in JVM tests.
Proof: `DisplayNamesTest`, `FileSessionStoreTest` (JVM); device case `MediaSaverTest.newRowsNeverCollideAndTheSourceIsUntouched`.

**M8. HEIC: one honest attempt, and the statement either way.** Goal: IN-4's "HEIC/HEIF where the device decodes them", verified as far as an emulator allows (`architecture.md` §1 gap; T00 D-T00-17: no HEIC fixture from `testing`). Timebox: 45 minutes of work. Work, in this module's androidTest only, in order until one works: (1) `MediaCodecList(REGULAR_CODECS).findEncoderForFormat` for `image/vnd.android.heic`, then for `video/hevc` at 512x512; if one exists, feed one frame of a generated card converted to YUV 4:2:0 and mux the output with `MediaMuxer(path, MUXER_OUTPUT_HEIF)` (API 28+); (2) whether the emulator's camera app writes HEIC (T00's suggestion; one try through `device.mjs shell -- am start -a android.media.action.STILL_IMAGE_CAMERA` and a shutter key, the file found under `/sdcard/DCIM`); (3) whether this PC's `ffmpeg -muxers` lists a HEIF muxer, and if so a HEIC made from a generated card, committed under `imaging/src/androidTest/assets/` with its command in this plan. Then open, preview and export it. Record which route worked, or that none did and why, under Surprises, and tell the orchestrator so `testing` can adopt the recipe for T09.
- The fallback statement, if none works: "HEIC and HEIF pictures are recognised by their file header and handed to the platform's decoder. This build could not make or open one on the emulators, so opening them is unverified; on a device that cannot decode one, the app says it cannot open it and names the types it supports. Rotation stored inside a HEIC is not verified." It goes to T12 for the build page's known limits.
Proof: device case `OpenTest.heicOpensPreviewsAndExports`, which skips through `assumeTrue` with the stated reason when no HEIC exists (the scripts print it as a `QUALIFY skipped` line).

**M9. The phone-only class.** Goal: PF-1 and OUT-4 on the operator's real photos, run by the orchestrator only. Work: `PhonePhotosTest` (`@PhoneOnly`), using `TestPhotos` (T00 §4.6.4): `assumeTrue(TestPhotos.available)` (otherwise skipped with "PF-1 phone check: no photoDir"), one photo at a time through `copyToCache` then `open`, `deleteCopies` in `@After`; nothing written to MediaStore; output only through `TestReport.metric` and lines `PF1 <TestPhotos.describe(name)> <operation> <ms> peak=<MB>` and `OUT4 <describe(name)> PASS|FAIL <check>`, never an EXIF value or a pixel.
Proof: on the emulator, with generated pictures pushed by `node scripts/device.mjs push --on phone --task T04 <local> /data/local/tmp/photobench-t04-photos` and run by `node scripts/device.mjs instrument --on phone --task T04 --module imaging --class com.highsierralabs.photobench.imaging.PhonePhotosTest -e photoDir /data/local/tmp/photobench-t04-photos`: the lines print and both methods pass; with the planted fault of §6 the OUT-4 method fails; the folder is removed with `device.mjs rm`.

## 6. Validation and acceptance

Commands (each Gradle call preceded in the same shell call by `export JAVA_HOME="C:/Program Files/Android/Android Studio/jbr"`):

- `node scripts/check-task.mjs T04` exits 0 (compile and JVM tests; the JVM suite under 20 s).
- `node scripts/check-task.mjs T04 --device` exits 0 on the phone AVD; T04's device cases together under 120 s (starting value; the large fixture shared through `Fixtures.large`).
- `node scripts/check-task.mjs T04 --class com.highsierralabs.photobench.imaging.SizeSearchTest` runs one class; likewise each class below.
- `node scripts/deps-check.mjs` passes.
- A search of `imaging/src/main` for `openOutputStream`, `openFileDescriptor` and write modes (`"w"`, `"rw"`, `"wt"`) finds them only in `MediaStoreSaver`, on the row it inserted; for `largeHeap`, `ByteArrayOutputStream` around `compress`, and `ImageDecoder` (BitmapFactory is the one decoder, so orientation is applied once, by this module) finds nothing.

**JVM unit tests** (outside the case count):

- `OrientationMatrixTest`: for each of 1 to 8, the upright size equals `SourceRef.File.size` and the stored corners land where EXIF says; `undefinedAndOutOfRangeAreOne`; `composesWithReductionScale`.
- `ReductionPlanTest`: `jpegSampleIsPowerOfTwoAtMost8`, `halvingsLeaveFinalFactorAboveHalf`, `enlargementDecodesFull`, `pngAndWebpDecodeFull`, `nonJpegOverBudgetSamples`, `nonUniformScaleUsesLargerAxis`.
- `SizeSearchTest` (synthetic size curves): `fitsAt100InOneEncode`, `monotoneFindsHighestFittingQuality` (200 random monotone curves: the true highest, and the next quality up was measured not to fit), `atMostSevenEncodes`, `nonMonotoneNeverReturnsOverTarget`, `returnedEncodeIsTheMeasuredOne` (no encode after the search), `floorNotFittingIsUnreachable`, `beatenEncodesAreDropped`, `cancelBetweenEncodesLeavesNothing`.
- `ScaleSearchTest`: `offerFitsAndIsLargestWithinBracket`, `atMostSixRenders`, `firstGuessFromBytesAt80`, `tooSmallTargetGivesNoOffer`, and, if C-3 is folded, `pngTargetFullSizeWhenEstimateFits`, `pngTargetAtMostFiveEncodes`.
- `DisplayNamesTest`: `freeNameKept`, `takenGetsSuffix2Then3`, `extensionFromMime`, `slashesAndControlsRemoved`, `longNameCut`, `emptyNameGetsDefault`.
- `FileSessionStoreTest` (temporary folders, `SessionCodec` from `core/model`): `writeThenReadRoundTrips`, `interruptedWriteLeavesOldState` (a stale `.new` file is ignored and replaced), `missingIsNull`, `corruptIsNullAndNotThrown`, `latestIsNewest`, `deleteOlderThanSevenDaysKeepsRecent`, `deleteRemovesFolder`.
- `PngProgressEstimateTest`: `bandEstimateTimesSixteen`, `fractionCappedUntilDone`.

**Device cases** (phone AVD, in the gate; generated pictures only; at most three per commitment across all plans, this task's count given). Each must be seen to fail once on its planted fault, the failing output pasted into Progress.

| Case | Commitment (count) | Does and reads | Planted fault |
|---|---|---|---|
| `LargeExportTest.fiftyMegapixelExport` | PF-1 (1 of 3: this, `PhonePhotosTest.pf1RealPhotos`, T10's scripted pass) | `Fixtures.large(FIFTY_MP)`; a document with a quarter turn, +7.3 degrees, the largest upright crop and four `BoxMarkPainter` marks. (a) JPEG 92: size equals `doc.outputSize()` under the cap, the bytes decode, native peak above the baseline under 1.25 x (source decode bytes + output bytes) + 32 MB (about 480 MB here; starting value), and within 32 MB of the baseline after release and a GC. (b) `targetBytes = 2,000,000`: `Encoded` with at most that many bytes, at most 7 encodes (counted by a recording stripper), the same native bound. (c) A 3x3 `SourceRef.Join` of nine cells on the same file with a hand-made grid layout at the cap: size equals the layout's canvas, native peak under 1.25 x (one cell decode + output) + 32 MB. (d) PNG of (a)'s document, cancelled once progress passes the encode's start: the call ends within 3 s, the export cache is empty, and the Java heap peak of a complete PNG run (done once before) is printed beside `Runtime.maxMemory()` (§10, C-1) | Recycle the decoded source after encoding instead of before (the native peak passes the bound) |
| `OpenTest.formatsAndOrientationsOpenUpright` (`@Smoke`) | IN-4 (1 of 3: this, the HEIC case, T10's unsupported-type case) | `Fixtures.orientedJpeg(1..8)`, and a PNG and a WebP of the test card stored turned with orientation 6 written by `ExifInterface.saveAttributes` in this test; each inserted with `MediaStoreFixtures.insert` and opened by its URI. `Opened` with the upright size; an unedited PNG export has the red corner square at its top-left (`SavedFiles.pixel`). A PNG whose display name ends `.jpg` opens as PNG; a GIF (made in the test from bytes) is `Unsupported` and leaves nothing in the session folder | Orientations 5 to 8 turn without the transpose |
| `OpenTest.heicOpensPreviewsAndExports` | IN-4 (2 of 3) | The HEIC from M8: `Opened` with its size; the preview is not blank; a JPEG 95 export decodes to the HEIC's upright size with the marked corner in place. Skips with the stated reason when none exists | HEIF treated as `OTHER` |
| `ExportGeometryTest.cornersFollowTurnsFlipsStraightenAndScale` | ED-3 (1 of 3, with T05's one) | `TestPictures.testCard(1200, 800)`: exports for the four turns, the flip, a turn after the flip, +10 degrees with a crop inside, and scale 0.37: each file's corner colours (`TestPictures.CORNERS`) where `doc.sourceToOutput()` sends them, and its size `doc.outputSize()`; with `BoxMarkPainter` marks, each mark's colour centroid where the matrix sends the mark's centre, within 1% of the width | Apply the flip after the quarter turns (T00 §4.2.3 puts it first) |
| `ExportPixelsTest.alphaFlattenedAndColourSpaceKept` | §5's "transparent pixels flattened onto white" and "output keeps the source's colour space" (targets, not a commitment's count; OUT-4's three are `PhonePhotosTest.exportCarriesNoMetadataOrGainMap` and T10's two) | A half-transparent PNG card made in the test: the JPEG export reads white there (within 2 of 255), the PNG export keeps alpha 0. A Display P3 card made in the test: the JPEG and PNG exports decode as Display P3 (so the profile was written) | Skip `eraseColor(WHITE)` for JPEG (the transparent half reads black) |
| `ExportSharpnessTest.checkerboardReducedEightTimesIsEvenGrey` | ED-1 (1 of 3, with T05's one) | `TestPictures.checkerboard(4096, 4096, 1)` encoded with `Fixtures.encode` as JPEG 100, PNG and WebP (lossless); each exported at scale 1/8 to 512 x 512: `SavedFiles.lumaStats` mean within 127.5 plus or minus 12 and spread under 12 (point sampling or moire gives a mean near 0 or 255, or a large spread); printed per format | Decode PNG and WebP with `inSampleSize = 8` |
| `JoinSourceTest.cellsLandInTheirRectangles` | JN-1, JN-3, JN-4 (1 of 3, with T07's one) | `TestPictures.colorCard`s of unlike shapes; three hand-made layouts (a row of three with a gap, a 2x2 fit grid with border and background, a fill cell whose `src` is off-centre on a test card): each cell's colour at its `dst` centre, the background in the gap and border, no cell colour 2 px outside any `dst` edge, canvas size equal to the layout's, the test card's ruled edge where its `src` puts it | Draw each cell's whole picture into `dst`, ignoring `src` |
| `MediaSaverTest.newRowsNeverCollideAndTheSourceIsUntouched` (`@Smoke`) | OUT-1 (1 of 3, with T08's one) | A source card inserted with `MediaStoreFixtures.insert` and hashed (`SavedFiles.sha256`); opened, exported and saved twice with the same wished name: two rows under `Pictures/Photo Bench/` (`MediaStoreFixtures.savedUnder`), two different stored names, both published (`IS_PENDING = 0`), each file's bytes equal to its export; the source's hash unchanged. A save whose input stream fails midway (a test hook in `MediaStoreSaver`, internal) leaves no row and throws `SaveException`. Rows removed with `deleteOwned` | Leave the row in place when the copy fails |

**Smoke subset:** the two `@Smoke` cases above run in `node scripts/device-suite.mjs --avd api29 --smoke` (pending rows, `RELATIVE_PATH` and name clashes on Android 10) and `--avd tablet --smoke`.

**Phone-only** (`@PhoneOnly`, not in the gate; run by the orchestrator with `node scripts/device-suite.mjs --phone`):

- `PhonePhotosTest.pf1RealPhotos` (PF-1, 2 of 3): for each photo: open, preview at 2,048, JPEG 92 unedited and with M1's document, `targetBytes = 2,000,000`; for one 50 MP photo a PNG export; a 3x3 join of up to nine of them (cells repeated if fewer) at the cap. No out-of-memory error, sizes as expected, native peaks under the same bounds; times printed.
- `PhonePhotosTest.exportCarriesNoMetadataOrGainMap` (OUT-4, 1 of 3, with T10's two): each photo's unedited and edited JPEG exports made with `PassThroughStripper`, so the check is of the export itself before the stripper (T10's case checks the saved file with the real one): `CleanCheck.assertClean(bytes, expectIcc = true)` (no EXIF field, XMP, IPTC, comment, thumbnail, MPF, APP11, ISO 21496-1 or trailing data, ICC present); decoding the export shows `hasGainmap()` false (API 34+). Planted fault for the emulator dry run: copy the source's EXIF onto the export with `ExifInterface.saveAttributes`; the method must fail.

**Human checks:** whether a 50 MP export looks as sharp as the original at 100% and its downscales look clean (inspection, `architecture.md` §6 ED-1); a Display P3 export's colours against the screen (inspection); the export time on the phone against §5's 1.5 s (read from the phone run's lines); a real HEIC, if the operator has one (none in the test set).

## 7. Idempotence and recovery

- Every check is re-runnable. Device cases build their pictures once per run, delete their exports, and call `MediaStoreFixtures.deleteOwned` in `@After`.
- The export cache (`cacheDir/export/`) is emptied by each export's `finally` for its own files and by `deleteOlderThan`.
- The session store's atomic write leaves the previous state readable after a crash mid-write.
- Never `connectedAndroidTest` or `connectedCheck`; device cases only through `check-task.mjs T04 --device` or `device.mjs instrument`. The operator's photos only through the phone-only class, run by the orchestrator.
- Scratch in `.tmp/T04/`. A half-done change in `imaging/src` breaks only `imaging` and the androidTest of the features that use it; `node scripts/check-task.mjs T04` is the way back to green.

## 8. Progress

- [ ] M1 The 50 MP export path and its memory, first
- [ ] M2 Open: copy, sniff, size, orientation; previews
- [ ] M3 Sharp reduction for every format
- [ ] M4 The painter under every geometry; the export's pixel rules; PNG; cancellation
- [ ] M5 The join as a picture source
- [ ] M6 The size search
- [ ] M7 MediaSaver and the session store
- [ ] M8 HEIC: one honest attempt, and the statement either way
- [ ] M9 The phone-only class

Failed repairs: none

## 9. Surprises and discoveries

None yet.

## 10. Decision log

All numbers are starting values the executor may move with an entry here.

- 2026-12-17. Sessions live in `noBackupFilesDir/sessions/`, not the cache folder. Why: the system may clear the cache while the app is in the background, which would break PL-4's restore after process death; `noBackupFilesDir` is never cleared by the system and never backed up (D-22). The 7-day clean-up is ours. This moves D-14's folder, not its idea; the orchestrator corrects `architecture.md` §3.3.
- 2026-12-17. PNG and WebP are decoded at full size and reduced by halvings; above 100 MP a non-JPEG is sampled to fit, a named limit. Why: their sampled decode skips pixels `[M]` and would alias (ED-1); the checkerboard case proves it either way.
- 2026-12-17. The JPEG decoder's reduction is used up to 8 only. Why: libjpeg's DCT scaling covers 1/2, 1/4 and 1/8 `[M]`; halvings do the rest.
- 2026-12-17. BitmapFactory is the only decoder; `ImageDecoder` is not used. Why: `ImageDecoder` may apply EXIF orientation itself `[M]`, and this module applies it once, from `SourceRef.File.orientation`.
- 2026-12-17. Encodes go to a file in the cache, never a `ByteArrayOutputStream`. Why: a growing array doubles its capacity; for a 67 MB PNG that is more than the emulator's 192 MB Java heap. The contract's `ByteArray` results are read back from the file at their exact size (see C-1 for the request to drop them).
- 2026-12-17. The size search measures the stripped bytes and returns that very encode. Why: those are the bytes saved; T02 guarantees an `EXPORT` strip is never longer than its input.
- 2026-12-17. Quality search: probe 100, then bisection, at most 7 encodes; scale search on the rendered full-size output at quality 80, at most 6 renders, bracket max(16 px, 1%). Why: §5's 7 encodes in about 4 s; reducing the rendered output needs no second decode and keeps marks in proportion.
- 2026-12-17. A join is drawn one cell at a time inside `drawInto`. Why: an intermediate join bitmap at the cap is 256 MB on top of the output's 256 MB; one cell at a time keeps §5's memory rule.
- 2026-12-17. PNG progress from bytes written against a one-sixteenth band estimate, capped at 0.95. Why: `Bitmap.compress` reports nothing; a reduced copy mispredicts sizes by 7x to 12x (§2.2).
- 2026-12-17. A heavy lane for every full-size allocation. Why: §5's rule must hold across callers (an estimate in the save sheet while a preview loads elsewhere).
- 2026-12-17. Memory bound for the device cases: 1.25 x (source decode bytes + output bytes) + 32 MB above the baseline; within 32 MB of it after release and a GC. Why: the prototype's 341 MB delta is 0.96 x that sum; the margin covers encode buffers and sampling.
- 2026-12-17. The phone OUT-4 case checks the export before the stripper. Why: `imaging` has no edge to `core/meta`; it shows the stronger fact that the export carries nothing of the source by itself. The saved file with the real stripper is T10's case.
- 2026-12-17. HEIC: at most 45 minutes on making one, three routes in order; the fallback statement is in M8.
- 2026-12-17. Gate time for this module's device cases: under 120 s.

## 11. Contract change requests

State: proposed, to be folded into T00 before it runs. All additive or a change of a type that nothing implements yet.

- **C-1. Bytes on disk, not on the Java heap: `MetadataStripper`, `ExportResult.Encoded`, `MediaSaver` (T00 §4.2.6, §4.4.3, §4.4.4).** Evidence: the emulator's Java heap limit is 192 MB (prototype, `Runtime.maxMemory()`); a 50 MP PNG export is 30 to 67 MB (§2.2). T00's shapes hold every file as a `ByteArray`: the PNG export then needs its encode read back (67 MB), the stripper's input and its output (`StripResult.bytes`, another 67 MB) alive at once, and the result kept in the sheet while MediaStore writes it: about 134 MB at the peak on a 192 MB heap, before the app's own objects. Request: (a) `MetadataStripper.strip(input: java.io.File, output: java.io.File, policy): StripSummary` (format, removed kinds, kept orientation, bytes out), streaming (T02 §2.2 already streams); (b) `ExportResult.Encoded` holds an `EncodedFile` (a file in the export cache with `byteCount` and `delete()`) instead of `bytes` (T08 request 2 asks the same); (c) `MediaSaver.save(file: EncodedFile, displayName, mimeType)` and T09's `saveStream(displayName, mimeType, write)` (T09 request 5). If T00 keeps the `ByteArray` shapes, M1 (d) measures the Java heap peak of a complete 50 MP PNG export against `Runtime.maxMemory()` and reports it; above three quarters of the limit it is a PF-1 finding.
- **C-2. `Imaging.loadPixels(ref, maxLongSide)` and `Imaging.loadRegionPixels(ref, uprightRect)`** with `Pixels(width, height, argb: IntArray, sourceSize)` (T07 request 3). T04 implements them: `loadPixels` by the reduction chain into an ARGB array, upright; `loadRegionPixels` by `BitmapRegionDecoder` on the stored rectangle that the orientation maps the upright one to, at full resolution, in the heavy lane only when the region is over 16 MP.
- **C-3. T08's requests 1 and 2 (`plan(doc)`, `PngTarget`, the richer `ExportProgress`).** T04 implements them as written there if T00 folds them; `plan` is `doc.outputSize()` and `Limits.fitUnderCap` (with the join's `layout.naturalSize` for a join source), the same code `export` uses.
- **C-4. `SourceRef.File.key` and the session root (T00 §4.2.2).** KDoc: the key is relative to the folder `SessionStore` keeps its sessions in, and `Imaging` resolves it there. Why: T00's example says "the app's session root"; T04 puts that root in `noBackupFilesDir` (§10), and T09 and T10 must not build paths themselves.
- **C-5. `PictureFormat.sniff` and AVIF (T00 §4.2.6).** T00's rule takes `mif1` and `msf1` as HEIF by the major brand; T02's (T02 M5) also reads the compatible brands and calls a file with an `avif` brand `OTHER`. One rule should be written in both places; T04 uses the contract's, and a misread AVIF ends as `Unsupported` when the bounds decode fails, so this is a consistency request, not a blocker.

## 12. Outcomes and retrospective

Not started.
