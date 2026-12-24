---
id: T04-imaging
title: Imaging: decode, paint, export, save
status: done                # draft | ready | in-progress | blocked | done | abandoned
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
updated: 2026-12-24
---

# T04: Imaging: decode, paint, export, save

## 1. Purpose

Everything that touches pixels and files: open a picture with its orientation applied, load a preview, paint a document onto a canvas, export it at full resolution with sharp downscaling, encode JPEG or PNG, search for a quality under a byte target, save through MediaStore without changing the original, and keep the session on disk. Carries PF-1: a 50 MP photo goes through every one of these without running out of memory. No screen of its own: the editor (T05), markup (T06), join screen (T07), save sheet (T08), clean flow (T09) and the app (T10) reach all of it through the interfaces of `contracts`.

## 2. Context and orientation

- **Module:** `imaging` (Android library), package `com.highsierralabs.photobench.imaging` (T00 §4.1). Its build file is T00's: `api(:contracts)` and AndroidX ExifInterface; no edge to `core/meta`, `core/join`, `ui/common` or any feature (`architecture.md` §3.2, D-21; T00 D-T00-09).
- **Done before this task starts:** T00 only. The contract shapes are `plans/T00-foundation.md` §4, and this task implements them as written there: `core/model` (§4.2: `IntSize`, `IntRect`, `RectD`, `Affine` with `then`, `Geometry` with `turnedFrameSize`, `sourceToTurned` and `sourceToOutput` (§4.2.3), `EditDoc` with `outputPixelSize()` and `sourceToOutput()`, `SourceRef.File(key, format, size, orientation, displayName, mimeType)`, `SourceRef.Join(doc, layout)`, `JoinLayout(canvas, natural, scale, capped, cells, emptySlots)` with `CellPlacement(index, id, slot, dst, src)`, `Pixels`, `PictureFormat.sniff`, `MetadataStripper`, `StripPolicy`, `StripResult`, `SessionState`, `SessionCodec`, `Limits` with `capToPixels`), `contracts` (§4.4: `Purpose`, `PreparedPicture`, `Preview`, `PictureSource`, `Imaging`, `OpenResult`, `OutputFormat`, `ExportRequest`, `EncodedFile`, `ExportResult`, `ExportPhase`, `ExportProgress`, `OutputPlan`, `MediaSaver`, `SavedPicture`, `SaveException`, `SessionStore`, `SessionId`, `MarkPainter`, `ToolFrame`, `Services`, the matrix conversions `copyInto`/`toMatrix` of `AndroidAffine.kt`), `testing` (§4.6: `TestPictures`, `Fixtures` with `orientedJpeg`, `orientedPng`, `orientedWebp`, `gif`, `heic` and `large8160x6120Jpeg()`, `FixtureUris`, `MediaStoreFixtures`, `SavedFiles`, `PixelProbe`, `CleanCheck`, `NativeHeapProbe`, `PhonePhotos`, `TestArgs`, `TestReport`, `@PhoneSuite`, `@Smoke`, `PassThroughStripper`, `RecordingStripper`, `FakeMarkPainter`, `HostActivity`, `HostExtras`), `scripts` (§4.8: `check-task.mjs` with `--class` and `--phone-suite-dry-run`, `device.mjs instrument|push|rm|host|shot`, `device-suite.mjs`). If T00 changed a shape while writing the files, the file wins; use it and log the mapping in §10.
- **Not done, and not to be waited for:** T01, T02, T03 and T13 run beside this task. The stripper (T02's `FileStripper`) is reached through `MetadataStripper` (T00 §4.2.8, file to file), faked by `testing`'s `PassThroughStripper` and counted by its `RecordingStripper`; a join's layout arrives inside `SourceRef.Join` (T03 computes it, T10 builds the ref; tests build `JoinLayout` values by hand); marks are drawn by the injected `MarkPainter` (T06's `CanvasMarkPainter` later), faked here by `BoxMarkPainter` (androidTest: fills each mark's bounding box with its colour, so mark placement shows in pixels; `testing`'s `FakeMarkPainter` draws nothing).
- **What the prototype showed** (`architecture.md` §2.2, `AGENTS.md` §3 "Bitmaps, memory and encoding"; its source `.tmp/proto/.../BenchTest.kt`, scratch, may be gone): bitmap pixels are native memory, about 190 MB a 50 MP bitmap; decode, draw turned 7.3 degrees and cropped, recycle, JPEG 92 peaked at 346 MB native on the 2 GB emulator (341 MB over a 5 MB baseline) in 3.5 s; six 8160x6120 bitmaps were held at once. The emulator's Java heap limit is 192 MB (`Runtime.maxMemory()`, prototype output). A decoded Pixel photo carries a gain map: `setGainmap(null)` after every decode on API 34 and up. A bitmap a `Canvas` drew into is freed only after `canvas.setBitmap(null)`. JPEG size rises strictly with quality; a quarter-size proxy does not predict full-size bytes (7.1x to 12.6x): the search encodes at full size. PNG of 50 MP: 13 to 17 s on the phone, 30 to 67 MB. An 8160x6120 test picture takes about 13 s to build on the emulator: `Fixtures.large8160x6120Jpeg()` makes it once per device and returns a copy in the caller's cache.
- **Terms.**
  - *Upright size*: the stored size turned by the EXIF orientation (5 to 8 swap the sides): `SourceRef.size`. All of `core/model` works in upright source px (T00 §4.2.3).
  - *Reduction chain*: how a source is brought to a scale `s` (output px per source px, below 1): for JPEG the decoder's power-of-two `inSampleSize` (DCT scaling, at most 8), then exact halving steps, then one filtered step of less than 2x, which is the painter's own draw (`architecture.md` §5).
  - *Heavy lane*: one process-wide mutex taken by every operation that allocates a full-size bitmap (an export, a full decode of a PNG, WebP or HEIF for a preview, each join cell's decode during an export), so two never overlap (§5: one full-size source and one full-size output at a time).
  - *Session root*: `noBackupFilesDir/sessions/` (`SessionStore.root`); a session is a folder there, `noBackupFilesDir/sessions/<id>/`, named by its `SessionId`, holding the copied originals and `state.json` (D-14 as corrected, §10). `SourceRef.File.key` is relative to the root (`"<id>/src-01.jpg"`).

## 3. Scope

- **Owns:** `imaging/src/**`: `main` (the implementations and the factory), `test` (JVM unit tests of the pure parts), `androidTest` (device cases, the phone-suite class, the debug host, `BoxMarkPainter`). The native-heap probe and the recording stripper are `testing`'s (`NativeHeapProbe`, `RecordingStripper`).
- **Read-only:** everything else; `imaging/build.gradle.kts` is T00's.
- **Non-goals:**
  - Drawing marks (T06), join layout and its cap (T03), resize and crop arithmetic (T01), the report and the stripper (T02). Reached through the contracts.
  - Any screen; the save sheet's states and wording (T08); the clean flow (T09); the join screen's own preview drawing (T07 §10); navigation, when sessions are created and deleted, binding real implementations (T10).
  - A region decode for sharper pixels at high zoom (T05 §10 declined it).
  - OUT-3's device cases (T08 holds three), ED-7's (T05, T06, T10 hold three), PL-4's (T10).

## 4. Interfaces

### Consumes

T00 §4.2 and §4.4 as listed in §2; `MarkPainter.draw(canvas, marks, sourceToCanvas)` (T00 §4.4.6); `MetadataStripper.strip(input: File, output: File, StripPolicy.EXPORT): StripResult` (T00 §4.2.8; on `Refused` the stripper has deleted its output); `Limits` (`PIXEL_CAP`, `MAX_SIDE`, `capToPixels`, `DEFAULT_QUALITY`, `QUALITY_FLOOR`, `QUALITY_MAX`, `DOWNSCALE_OFFER_QUALITY`, `PREVIEW_LONG_SIDE`, `SAVE_RELATIVE_PATH`, `SESSION_MAX_AGE_DAYS`, `TEST_NAME_PREFIX`).

### Provides

Implementations of T00 §4.4, plus a factory. What later plans may rely on:

- **`object ImagingFactory`** (main): `fun create(context: Context, markPainter: MarkPainter, stripper: MetadataStripper): ImagingParts`, with `ImagingParts(imaging: Imaging, mediaSaver: MediaSaver, sessions: SessionStore)` (T04's own API, kept by T00 §11). One `ImagingParts` per process (the heavy lane and the export cache are process-wide; a second `create` returns objects that share them). From the parts a caller builds the contract's `Services(imaging, mediaSaver, sessions, picker, session)` (T00 §4.4.9) per flow, with `session = sessions.create()`. T10 calls `create` in its `Application` with T06's `CanvasMarkPainter` and T02's `FileStripper`; the debug hosts and device cases of T05 to T09 call it with `testing`'s fakes where the real one is not theirs (`FakeMarkPainter`, `PassThroughStripper`; T06 passes its own `CanvasMarkPainter`), and a picker of their choice (`FakePicturePicker` in tests). Every module's debug host lives in its own `src/androidTest`, extends `testing`'s `HostActivity` and builds its `Services` from this factory inside `Content(extras)`; so does this module's.
- **`Imaging`** (T00 §4.4.3), main-safe, cancellable (a cancelled call throws `CancellationException` and leaves no file):
  - `open(uri, session)`: streams the bytes into `sessions.folder(session)` as `src-NN.<ext>` (key `"<id>/src-NN.<ext>"`, relative to `SessionStore.root`; the sender's URI opened with `openInputStream` only, once), sniffs the type with `PictureFormat.sniff` on the first 32 bytes (never the name), reads the stored size (`inJustDecodeBounds`) and the EXIF orientation (`ExifInterface` on the copy; undefined, 0 or above 8 is 1), the sender's `OpenableColumns.DISPLAY_NAME` (`null` when none). `Opened(ref = SourceRef.File(key, format, upright size, orientation, displayName, mimeType = format.mimeType), bytes)`; `Unsupported(mimeType = the sender's type, detected, deviceCannotDecode)` for `OTHER` (`deviceCannotDecode = false`) and for a HEIF the device cannot decode (`true`); `Unreadable(reason)` for a file that cannot be read, a grant that is gone, or a bounds decode that fails for JPEG, PNG or WebP (the reason names no metadata value). A refused input leaves no file behind.
  - `openInput(ref)`: the stored copy, unchanged, as an `InputStream` (not on the main thread; the caller closes it). T09 reads the original's bytes through it.
  - `source(ref): PictureSource` and `PictureSource.prepare(scale, purpose): PreparedPicture` (T00 §4.4.2): for `SourceRef.File`, a prepared picture decoded by the reduction chain for that scale; for `SourceRef.Join`, one that draws each `CellPlacement` from its cell's file, one cell at a time (M5). `PreparedPicture.draw(canvas, sourceToCanvas)` draws under the matrix with no allocation; `release()` frees its bitmaps.
  - `loadPreview(source, maxLongSide): Preview`: a `PreparedPicture` for the screen whose bitmap has the gain map dropped and mip maps on (`setHasMipMap(true)`, so a zoomed-out hardware draw does not alias); `sourceSize` is the upright full-resolution size; its internal source-to-bitmap map is applied inside `draw`.
  - `paint(canvas, doc, preview, frame, frameToCanvas)`: the document painter (D-01), one call for both frames. The source-to-canvas matrix is `doc.sourceToOutput() then frameToCanvas` for `ToolFrame.OUTPUT`, clipped to the output rectangle, and `doc.geometry.sourceToTurned(doc.sourceSize) then frameToCanvas` for `ToolFrame.5.4`, unclipped (the whole straightened picture); the preview is drawn under it, then `markPainter.draw(canvas, doc.marks, sourceToCanvas)` with the same matrix, in both frames. No I/O, no decode, no bitmap allocation; one scratch `Matrix` per thread.
  - `plan(doc): OutputPlan(size, uncapped, capped)`: pure, any thread, the export's own sizes: `uncapped = doc.outputPixelSize()`, `size = Limits.capToPixels(uncapped)`, `capped = size != uncapped`. For a `SourceRef.Join` whose `layout.capped`, `uncapped` is the layout's own `natural` size carried through the document's geometry and scale (the turned frame's output scaled per axis by natural / canvas, exactly `layout.natural` for an unedited join) and `capped` is true, so the save sheet's notice shows the same two numbers as the join screen (F-1, 2026-12-17; it was the size divided by `layout.scale`, which ignores that the cap keeps gap and border).
  - `export(doc, request, onProgress)`: full resolution from the original through `source(doc.source).prepare(scale, Purpose.EXPORT)` with the same draw calls as `paint` in the `OUTPUT` frame, at `plan(doc).size`, JPEG flattened on white, the output bitmap in the source's colour space, encoded into a file in the export cache (`cacheDir/export/`), then `stripper.strip(encoded, stripped, StripPolicy.EXPORT)` as the last step (D-05; the unstripped file deleted; `Refused` becomes `Failed`). `ExportRequest.Quality(format, quality)` gives `Encoded(EncodedFile(stripped, format, size, quality))`; `JpegTarget(maxBytes)` runs the size search of M6, whose `Encoded` is the very stripped encode it measured (D-06), or gives `Unreachable(floorBytes, offer)` with the offer's own `Encoded` at `DOWNSCALE_OFFER_QUALITY` (null when no downscale of 16 px or more fits); `PngTarget(maxBytes)` gives the full-size PNG when it fits, else the downscaled PNG that fits (M6), else `Unreachable(floorBytes, null)`. `onProgress(ExportProgress(phase, fraction, step, of, lastQuality, lastBytes))` from any thread. Held results are the caller's to `delete()`.
  - `loadPixels(ref, maxLongSide): Pixels` (upright, reduced by the reduction chain with a filtered last step) and `loadRegionPixels(ref, uprightRect): Pixels` (full resolution, by `BitmapRegionDecoder` on the stored rectangle that the orientation maps the upright one to, in the heavy lane only when the region is over 16 MP), for T07's empty-space detection.
- **`MediaSaver`** (T00 §4.4.4): `save(file: EncodedFile, displayName)` and `saveStream(displayName, mimeType, size, write)`. Each makes a new row in `MediaStore.Images.Media.getContentUri(VOLUME_EXTERNAL_PRIMARY)` with `DISPLAY_NAME`, `MIME_TYPE` (`file.format.mimeType` for `save`), `RELATIVE_PATH = Limits.SAVE_RELATIVE_PATH`, `IS_PENDING = 1`; streams the file's bytes in (or hands the row's `OutputStream` to `write`); `IS_PENDING = 0`; returns `SavedPicture(uri, displayName, bytes, size, mimeType)`. No whole file is held in memory (D-27). On any failure or cancellation, a throw inside `write` included, the row is deleted; a cancellation is rethrown, anything else is thrown as `SaveException` with its cause. The wished name is sanitised (no path separators or control characters, `" * : < > ? |` as `_` and a leading dot prefixed by `_` as MediaStore does, at most 120 characters and 200 UTF-8 bytes before the extension, the extension from the MIME type) and made free among the rows this app can see (`name`, `name (1)`, `name (2)`, ..., MediaStore's own form since v1.1; `name_2` in 1.0); MediaStore numbers a clash with a row or file it cannot see; a pending row whose `DISPLAY_NAME` and file name disagree is deleted and the next number tried; the returned `displayName` is read back from the row (OUT-7). Nothing but the new row is ever opened for writing.
- **`SessionStore`** (T00 §4.4.5) on the session root, `root = noBackupFilesDir/sessions/`: `create` makes `noBackupFilesDir/sessions/<id>/`; `write(id, state: SessionState)` encodes with `SessionCodec.encode` into `state.json.new`, `fd.sync()`, renames over `state.json` (T10 is the one caller; nothing in this module writes a session as a side effect, D-28); `read` returns null for a missing folder, a missing file or a `SessionFormatException` (the reason logged, never the content); `latest` is the folder with the newest `state.json`; `delete` removes the folder; `deleteOlderThan(maxAgeDays = Limits.SESSION_MAX_AGE_DAYS)` removes folders whose newest file is older than that, empties the export cache (`cacheDir/export/`) and returns how many sessions went. `folder(id)` does no I/O.
- **Debug host** (`imaging/src/androidTest/.../imaging/DebugHostActivity.kt`, extending `HostActivity`; `node scripts/device.mjs host T04 --on phone --extra pb.scene=<s>`): scenes `card` (a test card opened through `open`, painted at screen size by `paint` in the `OUTPUT` frame with `BoxMarkPainter` and a document with a crop, a quarter turn, +7.3 degrees and four marks), `frame` (the same in the `TURNED` frame), `export` (that document exported as PNG and shown beside the screen picture). For looking only.

## 5. Plan of work

**M1. The 50 MP export path and its memory, first.** Goal: PF-1 inside the real export before anything is built on it. Work:
- `ReductionPlan` (pure): from the stored size, the format and the needed scale `s` (the larger axis length of the linear part of source-to-output), the `inSampleSize` (JPEG: the largest power of two not above `1/s`, at most 8; PNG and WebP: 1, see M3; HEIF: as JPEG, unverified), the exact halvings after it, and the factor left for the final draw, in (0.5, 1], or above 1 for an enlargement.
- The single-file `PictureSource.prepare(scale, Purpose.EXPORT)` and its `PreparedPicture.draw`: decode with `inPreferredConfig = ARGB_8888`, the colour space as decoded, `setGainmap(null)` at once (API 34+); halvings by drawing with `Matrix.setScale(0.5f, 0.5f)` and `FILTER_BITMAP_FLAG` into a `floor(w/2) x floor(h/2)` bitmap of the same colour space, each step's input recycled after `canvas.setBitmap(null)`; then one `drawBitmap` with `FILTER_BITMAP_FLAG or ANTI_ALIAS_FLAG` under `sourceToCanvas` composed with the orientation (`OrientationMatrix`, pure, as `Affine`) and the reduction; the decoded bitmap recycled before returning.
- `export` for `ExportRequest.Quality(OutputFormat.JPEG, quality)` under the heavy lane: output size `plan(doc).size` (`doc.outputPixelSize()` through `Limits.capToPixels`); output bitmap `ARGB_8888` in the source's colour space (sRGB when null or not RGB), `eraseColor(WHITE)` for JPEG; the prepared picture drawn with `doc.sourceToOutput()` then the cap scale; marks through `markPainter` under the same matrix; `canvas.setBitmap(null)`; encode with `Bitmap.compress` to a file in `cacheDir/export/` (not a growing `ByteArrayOutputStream`, §10); `stripper.strip(thatFile, strippedFile, StripPolicy.EXPORT)`; return `Encoded(EncodedFile(strippedFile, format, size, quality))`, whose `bytes` is the stripped file's length; output bitmap recycled; the unstripped file and any partial file deleted in `finally`. `ensureActive()` between phases and between halvings; `ExportProgress` after each phase.
- Device case `LargeExportTest.fiftyMegapixelExport` (§6) on `Fixtures.large8160x6120Jpeg()` (opened through `FixtureUris.ofFile`) with `testing`'s `NativeHeapProbe.start()` (5 ms polling, as the prototype), reporting through `TestReport.metric`.
Proof: the case passes on the phone AVD and prints native peak, Java heap peak and time per phase; the numbers go into Progress beside the prototype's (346 MB, 3.5 s).

**M2. Open: copy, sniff, size, orientation; previews.** Goal: IN-4. Work: the copy streamed with a 64 KiB buffer into the session folder, the extension from the sniffed type; `PictureFormat.sniff` (T00's rule); a bounds decode failing on HEIF is `Unsupported(mimeType, PictureFormat.HEIF, deviceCannotDecode = true)`, on JPEG, PNG or WebP `Unreadable`; `OTHER` is `Unsupported(the sender's MIME type, PictureFormat.OTHER, false)`; any failure deletes the partial copy. `OrientationMatrix` gives the upright size and the stored-to-upright `Affine` for all eight values, consistent with `SourceRef.File.size` (T00 §4.2.4). `loadPreview(source, maxLongSide)`: the reduction chain to the scale that brings the upright long side to `maxLongSide` (never above 1; callers pass at least `Limits.PREVIEW_LONG_SIDE` or the window's long side); the preview keeps its source-to-bitmap map internally and applies it in `draw`. A full decode (PNG, WebP, HEIF) runs in the heavy lane.
Proof: `OrientationMatrixTest` (JVM); device case `OpenTest.formatsAndOrientationsOpenUpright`.

**M3. Sharp reduction for every format.** Goal: ED-1's "downscaling stays sharp at large reductions" for PNG and WebP, whose sampled decode is point sampling, not an average `[M]` (the checkerboard decides; see its planted fault). Work: PNG and WebP decode at full size (sample 1) and reduce by exact halvings, which average 2x2 blocks, then the final draw. A non-JPEG whose full decode would exceed `NON_JPEG_FULL_DECODE_PX` (starting value 100 MP, §10) is sampled to fit, named in KDoc and reported to T12 as a known limit. JPEG keeps the DCT reduction up to 8, then halvings.
Proof: `ReductionPlanTest` (JVM); device case `ExportSharpnessTest.checkerboardReducedEightTimesIsEvenGrey`.

**M4. The painter under every geometry; the export's pixel rules; PNG; cancellation.** Goal: D-01's one painter for screen and file; §5's colour and transparency values; progress and a way to cancel a 13 to 17 s PNG. Work: `paint` in both frames as in §4. Export: the source's colour space kept (a join of mixed spaces is sRGB); JPEG flattened on white; PNG keeps alpha (`hasAlpha` from the source). `ExportRequest.Quality(OutputFormat.PNG)`: progress from bytes written against an estimate (a PNG encode of a band of one sixteenth of the rows, copied into a small bitmap, times 16; shown at most 0.95 until done); cancellation through an `OutputStream` that throws `IOException` once the coroutine is cancelled, checked again after `compress` returns, the partial file deleted. The debug host.
Proof: device cases `ExportGeometryTest.cornersFollowTurnsFlipsStraightenAndScale` and `ExportPixelsTest.alphaFlattenedAndColourSpaceKept`; the host's three scenes screenshotted at phone portrait and landscape, opened, and described in Progress (painted card beside its export).

**M5. The join as a picture source.** Goal: D-04 without a flattened file, at the memory of one cell at a time. Work: `JoinPictureSource` over `SourceRef.Join(doc, layout)`: its prepared picture's `draw(canvas, sourceToCanvas)` fills `RectD.of(layout.canvas)` with `doc.background` under the matrix (the gaps, the border and `layout.emptySlots` stay background), then for each `CellPlacement` in order: decode that cell's file (`doc.cells[placement.index].source`, resolved by its key) at the scale its `dst` needs under the matrix (the reduction chain, sample chosen for the `src` rectangle's share), draw its `src` rectangle (in the cell's upright px, T00 §4.2.6) into its `dst` rectangle clipped to `dst`, recycle before the next cell; `ensureActive()` between cells. During an export this runs in the heavy lane, so a 3x3 join of 50 MP photos holds the output and one cell. `loadPreview(SourceRef.Join, maxLongSide)` decodes each cell once at its share of the long side (at least 256 px) and composes them into one preview bitmap of the join (for the editor, JN-5). Colour space: the cells' common one, else sRGB.
Proof: device case `JoinSourceTest.cellsLandInTheirRectangles` with hand-made `JoinLayout`s; `LargeExportTest` step (c) (§6).

**M6. The size search.** Goal: OUT-3's engine and D-06. Work:
- `SizeSearch` (pure, over a suspend `measure(quality): Long` that encodes, strips and returns the stripped size, keeping that encode until it is beaten or the search ends): integers from `QUALITY_FLOOR` (40) to `QUALITY_MAX` (100); `lo` = highest quality measured to fit, `hi` = lowest measured not to fit; first probe 100 (fits: done, one encode), then midpoints; at most 7 encodes (100, then at most 6 to separate 61 values). The result is the fitting encode with the highest quality measured, never re-encoded, so it never exceeds the target even if size were not monotonic in quality. 40 not fitting is unreachable.
- Unreachable: the full-size output bitmap is kept (the source already released), and `ScaleSearch` reduces it by the chain (halvings, one filtered step) to candidate sizes at `DOWNSCALE_OFFER_QUALITY` (80): first guess `sqrt(target / bytesAt80) * 0.95` (80 measured at full size if the search did not), then bisection on the long side in whole pixels until the bracket is under max(16 px, 1% of the long side), at most 6 renders, keeping the largest fitting encode: the offer is that encode as an `ExportResult.Encoded` (its `EncodedFile` carries the size and the quality), in `Unreachable(floorBytes, offer)`. A target that no long side of 16 px or more meets gives `offer = null`.
- `ExportRequest.PngTarget(maxBytes)`: the full-size PNG only if the band estimate is at most 0.9 of the target; otherwise, or if it does not fit, `ScaleSearch` with PNG encodes from the band estimate, at most 5; the fitting PNG is the `Encoded`, none fitting is `Unreachable(floorBytes, null)`.
- Progress: `ExportProgress(ExportPhase.SEARCHING, fraction = step / of, step, of, lastQuality, lastBytes)` after each measured encode (T08 shows "step 3 of 7 (quality 70 gave 2.4 MB)").
Proof: `SizeSearchTest` and `ScaleSearchTest` (JVM); `LargeExportTest` step (b).

**M7. MediaSaver and the session store.** Goal: OUT-1's mechanics; PL-4's storage. Work: `MediaStoreSaver` and `FileSessionStore` as in §4; `DisplayNames` (pure: sanitise; first free name among taken ones); the session store's file logic in a class over `java.io.File` only, so it runs in JVM tests.
Proof: `DisplayNamesTest`, `FileSessionStoreTest` (JVM); device case `MediaSaverTest.newRowsNeverCollideAndTheSourceIsUntouched`.

**M8. HEIC: one honest attempt, and the statement either way.** Goal: IN-4's "HEIC/HEIF where the device decodes them", verified as far as an emulator allows (`architecture.md` §1 gap; T00 D-T00-17: no HEIC fixture from `testing`). Timebox: 45 minutes of work. Work, in this module's androidTest only, in order until one works: (1) `MediaCodecList(REGULAR_CODECS).findEncoderForFormat` for `image/vnd.android.heic`, then for `video/hevc` at 512x512; if one exists, feed one frame of a generated card converted to YUV 4:2:0 and mux the output with `MediaMuxer(path, MUXER_OUTPUT_HEIF)` (API 28+); (2) whether the emulator's camera app writes HEIC (T00's suggestion; one try through `device.mjs shell -- am start -a android.media.action.STILL_IMAGE_CAMERA` and a shutter key, the file found under `/sdcard/DCIM`); (3) whether this PC's `ffmpeg -muxers` lists a HEIF muxer, and if so a HEIC made from a generated card, committed under `imaging/src/androidTest/assets/` with its command in this plan. Then open, preview and export it. Record which route worked, or that none did and why, under Surprises, and tell the orchestrator so `testing` can adopt the recipe for T09.
- The fallback statement, if none works: "HEIC and HEIF pictures are recognised by their file header and handed to the platform's decoder. This build could not make or open one on the emulators, so opening them is unverified; on a device that cannot decode one, the app says it cannot open it and names the types it supports. Rotation stored inside a HEIC is not verified." It goes to T12 for the build page's known limits.
Proof: device case `OpenTest.heicOpensPreviewsAndExports`, which skips through `assumeTrue` with the stated reason when no HEIC exists (the scripts print it as a `QUALIFY skipped` line).

**M9. The phone-suite class.** Goal: PF-1 and OUT-4 on the operator's real photos, run by the orchestrator only. Work: `PhonePhotosTest` (`@PhoneSuite`), using `PhonePhotos` (T00 §4.6.6), which reads the `photoDir` argument: `assumeTrue(PhonePhotos.available)` (otherwise skipped with "PF-1 phone check: no photoDir"), one photo at a time through `PhonePhotos.copy(context, name).use { photo -> imaging.open(photo.uri, session) ... }` (the copy is deleted on `close()`); nothing written to MediaStore; output only through `TestReport.metric` and `TestReport.line` lines `PF1 <PhonePhotos.describe(name)> <operation> <ms> peak=<MB>` and `OUT4 <describe(name)> PASS|FAIL <check>`, never an EXIF value or a pixel.
Proof: on the emulator, with generated pictures pushed by `node scripts/device.mjs push --on phone --task T04 <local> /data/local/tmp/photobench-t04-photos` and run by `node scripts/check-task.mjs T04 --device --phone-suite-dry-run --arg photoDir=/data/local/tmp/photobench-t04-photos`: the lines print and both methods pass; with the planted fault of §6 the OUT-4 method fails; the folder is removed with `node scripts/device.mjs rm --on phone --task T04 /data/local/tmp/photobench-t04-photos`.

**M10. Version 1.1 (DC-01, `architecture.md` §11; brief of 2026-12-18).** Two small items; nothing in the contracts changes.
- (a) **The circle in this module's test painter.** `BoxMarkPainter.localBox` (androidTest `TestSupport.kt`) has no `Mark.Circle` branch since T00 M9 and no longer compiles (T00 Progress M9, S-23). Add it consistent with the `Mark.Circle` KDoc: the box is the outer edge, `radius + strokeWidth / 2` each way from the local origin; `draw` paints a circle as a circle (a ring of `strokeWidth` on `radius`, or `FILL_AND_STROKE` out to the outer edge when `filled`), the other kinds as boxes as before, so a circle's colour centroid is its centre either way. Check that `imaging/src/main` reaches marks only through `MarkPainter` (no `when` over `Mark`, no `is Mark.`).
- (b) **Rename on save (OUT-7, §11.1 "Rename").** T08's save sheet will pass a user-typed name to `MediaSaver.save`/`saveStream`. Find out on the API 36 emulator what MediaStore does with a display name already taken in `Pictures/Photo Bench/` (by a row this app sees, by a pending row, by a file it cannot see), and which characters it rewrites; read API 29's behaviour from the platform source (the Android 10 emulator is not running). OUT-7 needs: never overwrite (OUT-1), a taken name gets a number, `SavedPicture.displayName` is the name actually stored. Where MediaStore does not already give that on both, `MediaStoreSaver` and `DisplayNames` do it. Decisions in §10.
- Device case `MediaSaverTest.aTakenNameIsNumberedAndReportedAsStored` (`@Smoke`, so it runs on the Android 10 AVD in `device-suite.mjs --avd api29 --smoke`; OUT-7, 1 of 3 with T08's and T10's): the same wished name saved twice; both rows exist; the second's returned name differs from the first's and equals its row's `DISPLAY_NAME`; the first file's bytes are unchanged after the second save; a name with characters MediaStore rewrites comes back as its row stores it. Planted fault: the saver returns the wished name instead of the stored one, or skips its own numbering (whichever the measurements show matters).
Acceptance: `node scripts/check-task.mjs T04 --device --on phone` passes; the new case seen to fail once on a broken copy; the findings and the saver's guarantee written here and reported for T08.

**M11. Version 1.2 (DC-02, `architecture.md` §12.1 "One region renderer"; brief of 2026-12-18, wave 2).** Override T00's `Imaging.renderRegion(doc, frame, frameRect, scale)` (M10 of T00, KDoc in `Imaging.kt` and `RenderedRegion.kt`) in `AndroidImaging`, replacing the default `renderRegionByPainting` (whole source at the needed sample, unbounded). Nothing in the contracts changes.
- **The result:** `RenderedRegion.layout(frameRect, scale)`; a transparent ARGB_8888 bitmap of its size (in the picture's colour space: the decoded region's for a file, the cells' common one for a join, as the export); `paintDoc(canvas, doc, picture, frame, layout.frameToBitmap)`, the one painter (D-01): the same clip, the same picture draw, the same `markPainter` call as `paint` and the export; `RenderedRegion(bitmap, frame, layout.frameRect, layout.scale)`.
- **The picture it draws** is a region picture, not a preview: for a `SourceRef.File`, the part of the upright source the bitmap shows (the bitmap's rectangle, intersected in OUTPUT with the output rectangle, mapped back through `sourceToFrame then frameToBitmap`, intersected with the picture), grown by two reduced pixels for the filtered draw, mapped to stored px by the orientation and aligned outward to the reduction (`sample << halvings`, at least 16 for JPEG's blocks), decoded by `BitmapRegionDecoder` at the `ReductionPlan` sample for the scale, the gain map dropped, then halved exactly as `Bitmaps.decodeReduced` does; drawn as a `BitmapPicture` (the same filtered draw and clip to the picture). When halvings are needed the region is decoded in **strips** (rows a multiple of the reduction, each strip at most `REGION_STRIP_PX`, starting value 4 MP decoded) and each strip is halved and copied into one reduced bitmap: aligned 2x2 means do not depend on where a strip starts, so the reduced bitmap is the export's own chain for that rectangle, and the decoded part held at once is one strip. For a `SourceRef.Join`: `JoinPicture` with a visible rectangle (the bitmap's): each cell decodes only its part of the visible rectangle by the same region decode; a cell outside it is not decoded.
- **Decisions:** (1) No scale cap inside the renderer: T00's KDoc says the caller caps (Preview at 1 in OUTPUT); the decode is never finer than the source (sample 1). (2) The heavy lane is taken only when one decoded part would pass `Bitmaps.LANE_FREE_PX` (16 MP), as `loadRegionPixels` does; a screen-sized request never does. (3) A source `BitmapRegionDecoder` cannot open (a HEIF on a device without region support) falls back to the default body for that request, logged without a value; a known limit. (4) PNG and WebP keep sample 1 (the decoder's sampling aliases, M3), so their strips are what bound memory. (5) A test hook, `RegionDecodeLog` (internal, a sink a test sets; null in production), records each decode's stored rectangle, sample and decoded size, so a device case asserts on what was decoded, not on time.
- **Device cases** (new class `RenderRegionTest`, two methods):
  - `regionsMatchTheExport`: (a) a noise-textured 2400x1600 card (so a one-pixel shift shows everywhere) with a quarter turn, +7.3 degrees, the inscribed crop and one mark of each kind (`BoxMarkPainter`: line, arrow, freehand, text, circle): a 500x400 OUTPUT region at scale 1 against the same rectangle of the PNG export (per-channel difference: mean and 99th percentile under starting margins), and the whole output at scale 0.25 against the export reduced 4x by block means (looser margins); a TURNED region is non-blank and transparent outside the turned picture. (b) a 3-picture join (row with gap and border) of textured cards: the same two comparisons against the join's PNG export. In both, the decoded rectangles (from `RegionDecodeLog`) lie inside what the region shows plus the margin, and a cell outside the region is not decoded.
  - `largeRegionIsBoundedAndCancellable`: `Fixtures.large8160x6120Jpeg()` with M1's document: a 1080x2400 OUTPUT region at scale 1: decoded pixels, and pixels held at once, at most 2 x the region's (never the whole 50 MP); native peak above the baseline (`NativeHeapProbe`) under 1.25 x (result + decoded) x 4 B + 32 MB, printed with the time; the whole output at a phone's fit (long side 2400): no decode at sample 1, at most `BAND_PX` held at once; the whole output at MAX_SIDE (scale 0.583, no halving): cut into bands, at most `BAND_PX` held at once; a request cancelled after its first band throws `CancellationException` and the native heap returns within 32 MB of the baseline.
- **Bands** (added while executing, Decision log): a request whose part of the source would pass `RegionPlan.BAND_PX` (8 MP) held at once is painted in horizontal bands of the result (`RegionBand.split`, halving a band until it fits), each clipped to its own whole rows and decoding only its own part, so Preview's largest request (the whole picture at MAX_SIDE, scale about 0.58, where no halving applies and strips cannot help) never decodes the whole source.
- **Planted faults:** an off-by-one stored offset in the region decode (fails `regionsMatchTheExport`); the whole picture decoded instead of the region (fails `largeRegionIsBoundedAndCancellable`).
- **Measured into this plan:** time and native peak for a screen-sized region of a 50 MP picture.
Acceptance: `node scripts/check-task.mjs T04` and `--device --on phone` pass (JVM and device counts printed); both faults seen to fail, then restored; the measurement here; nothing outside `imaging/src/**` and this plan written.

**M12. Version 1.2 review repairs (`.tmp/RUN/v12-repair-common.md`; review 7, findings 10 and 11). Done 2026-12-18 (Progress).**
- **10, the region renderer's memory bound for every input.** (a) Bands become tiles: `RegionBand.split` halves the longer side of a band (columns too, not only rows) while its plan holds more than `BAND_PX`, so a band's decoded source part is bounded in both axes (a strong straighten maps one result row onto a long diagonal of the source). (b) A coarser sample where one result pixel spans many source pixels: per request (one sample for every band, so no seam), per file or join cell, the export's sample is doubled while the request's decode would pass max(`BAND_PX`, `COARSE_SLACK` x what the export's chain decodes for a uniform scale at the same larger axis), so an unlocked resize (2400 x 1 from 4000 x 12500) no longer decodes the whole source at sample 1. Normal requests (uniform scale, a straighten) keep the export's sample, so their pixels stay the export's. The planning moves into a pure `RegionPlanner` so a JVM case runs it on the reviewer's two inputs. (c) The fallback (a picture `BitmapRegionDecoder` cannot open) is bounded: the default body runs only when its preview decode stays within `FALLBACK_PX`; otherwise the call throws `RegionRefused` (an `IOException`), which the callers (`PreviewPage`, `Loupe`) already catch, keeping the base picture.
- **11, a finished region released when its caller is cancelled before receiving it.** `renderRegion` keeps the result it built and releases it if a `CancellationException` (or any failure) reaches it on the way back across its dispatcher boundaries. T00 repairs the contract's default body.
- Tests (each seen to fail first): JVM `RegionPlannerTest.straightened45AtScale055IsTiledAndBounded` and `.unlockedResizeTo2400x1IsSampledCoarser` (total and per-band decoded px), `.fallbackIsBoundedOrRefused`; device: `RenderRegionTest.largeRegionIsBoundedAndCancellable` extended with a held dispatcher that delays the caller's resumption past a cancel (the built bitmap must be recycled).
- Acceptance: `node scripts/check-task.mjs T04 --device --on phone` passes; the existing device cases unchanged (pixels equal to the export).

### Version 1.6 (DC-07), M13: painting the blur tool's areas

Written by the orchestrator with design 6 (`architecture.md` §15.2, D-42, D-43); the executor fills
in the detail before its first line of code. Needs T00's M16 (`Cover`, `CoverGeometry`,
`EditDoc.covers`, `Limits`). The commitments it carries: BL-5 (the effects), BL-6 (the file, Preview
and the loupe show what the screen shows), BL-7 (covered means covered; the order), and BL-8's
50 MP and frame-time parts.

**M13.1, first: the tile, timed.** `paintDoc` draws the picture, then the areas, then the marks. A
Solid area is `CoverGeometry.sourceOutline` filled (non-zero winding, anti-aliased) with its colour.
Any other area is its **effect tile**: a small ARGB bitmap on a grid in the area's own frame (cell
size from `CoverGeometry.scale`, at most `Limits`' cells a side, the cells growing past that), drawn
under the source-to-canvas matrix, clipped to the outline; Gaussian drawn filtered, Pixelate and
Frosted unfiltered. The grid's cells are **area averages** of the picture, taken from a reduced copy
of the whole picture (long side `Limits.PREVIEW_LONG_SIDE` or the preview in hand), through exact
halvings so that no cell is point-sampled; a cell outside the picture takes the nearest colour
inside. The effect maths (the Gaussian kernel on the grid, the frost's fixed pseudo-random step from
the cell's position and the area's id) are pure functions on `IntArray`s in their own file, with JVM
tests. The prototype (`architecture.md` §15.1; `.tmp/PROTO-blur/proto.mjs` if it is still there) is
the model. **Time it inside the real painter on the emulator** for the worst case (an area over the
whole of a 50 MP picture at the weakest strength, and a typical one a quarter of the picture
across), tile build and draw separately, and write the figures in Progress. If a build cannot be
afforded on every frame of a drag, build a coarser tile while the area is changing and the full one
when it has settled; say which in the Decision log. Report this milestone before going on if the
figures say the design does not hold.

**M13.2: the store, the export and the region renderer.** Tiles live in a small in-memory store in
`imaging`, keyed by the source and the area's **whole value** (a changed strength, size, turn or
place is another tile), bounded by `Limits`, safe from the main thread and an export thread at once,
never on disk. On the screen a missing tile is built from the preview on the call that paints it.
The export and `renderRegion` make sure of every tile they need **before** their own decode (from
the store, or from a reduced decode they prepare and release), so the full-size source and the
output are still the only large bitmaps alive (PF-1), and a region render never builds a tile from
the part of the picture its band happens to hold. A join source works the same way (D-04).
`renderRegionByPainting` and the fallback path draw the areas too.

**Proof (device cases in `imaging`'s own test APK, at most three a commitment).**

- BL-5: each effect over a striped card, exported: the stripes' contrast inside the area falls, and
  falls further at a higher strength; Pixelate gives flat blocks of the expected size; Solid gives
  the colour. Unit: the grid effects (a Gaussian keeps the mean and spreads more with strength; a
  pixelate block is its cells' mean; frost only moves values and is the same on every run).
- BL-6: one document with a crop, a straighten and an area of each effect, painted through `paint`
  from a preview into a bitmap and exported: the two agree within a margin (block by block for
  Pixelate and Frosted); a `renderRegion` rectangle against the same rectangle of the export; after
  a flip and a quarter turn the area is where the geometry puts it.
- BL-7: a Solid area over a high-contrast patch: in a PNG every pixel more than two in from the
  edge is exactly the colour, in a JPEG within the encoder's tolerance; a blurred area made later
  that overlaps it leaves the overlap the colour; a mark over an area shows above it.
- BL-8: the generated 8160 x 6120 picture with a large blurred area exports without running out of
  memory; the peak is recorded beside 1.5.0's.
- Each new case is seen to fail once on a broken copy; the faults of `architecture.md` §15.4 that
  live here (the export leaving areas out, a see-through Solid, a tile at an offset in the file only,
  a blur above a Solid, an ignored strength, a store key without the strength) are planted with the
  orchestrator and tabled in this plan.

**The executor's detail (2026-12-23, before the first line of code).**

- `CoverGrid.kt` (pure, JVM-tested): `Raster` (packed 8-bit pixels, premultiplied, in the picture's own
  colour space; the maths treats all four channels alike), `Pyramid` (a picture and its exact halvings),
  `TileGrid` (the grid: cells anchored at the area's centre in its local frame, limited to the part of
  the area's box that lies over the picture, at most `COVER_TILE_MAX_CELLS` a side) and `CoverGrid`
  (sample the cells, Gaussian, frost, and `build` = all of it for one area).
- `CoverStore.kt` (pure, JVM-tested): a bounded least-recently-used map, safe from two threads.
- `CoverTiles.kt`: `CoverTile` (the small bitmap, its grid-to-source map, smooth or hard, opaque or not),
  the **base** of a source (its whole picture halved to a long side of at most 1,024 px by a power of two
  that depends on the source's size alone, so a screen preview and the export's own decode lead to the
  same grid of pixels), and `CoverTiles`: `forPaint(doc, preview)` for the screen, `ensure(doc)` for the
  export and the region renderer, which loads a preview-sized decode only when a tile and the base are
  both missing. The caller holds the `TileSet` it was given, so nothing evicted meanwhile is missed.
- `CoverPainter.kt`: the outline filled with a `BitmapShader` of the tile (or the Solid's colour).
- `paintDoc` takes the `TileSet` as a parameter: a band's picture cannot be asked for a tile, and an
  area with no tile in the export is an exception, never a skipped area.
- A tile of a picture with transparent parts can itself be see-through; drawn over the picture it would
  let the original show. Such a tile **replaces** what is under it (SRC inside the outline) on a
  transparent canvas: the region's, the PNG's, a layer on the screen, and for a JPEG a transparent
  output flattened onto white after painting.

### Version 1.6, M13.3: a frost that hides

Follow-up to M13 (2026-12-23), from a look at the real app: Frosted at 50 left a face recognisable,
its eyes and mouth clusters of speckle. Each grain took its colour from the **unblurred** grid, so the
speckle kept the picture's own contrast and read as a dither does. Wanted: at 50 a face a quarter of the
picture across and a line of text 1.5% of the long side tall are no longer made out, the grain still
shows, 1 still visibly changes the area, 100 leaves nothing. BL-5 as worded is unchanged.

- `CoverGrid.build`, Frosted: the grid's cells are softened by a Gaussian whose sigma is
  `FROST_SOFTENING` x the reach (started at a half; built at three quarters), then scattered by `frosted` as before. The softened copy
  is worked out on a grid of whole multiples of the cell, anchored at the area's centre like the cells
  (sigma stays at least two of its cells wide where the multiple is over 1), and read back between them:
  a Gaussian of up to 12 cells on the fine grid would cost far more in a drag (PF-3).
- Unchanged: the grid, its cap, the step's hash, the store and its key, `core/model`.
- Unit: each frosted cell is the softened value of a cell within the reach; a dark spot smaller than the
  reach leaves no grain near its own colour. Device: BL-5's case with its new figures; BL-6 as it is.
- Debug host scene `frost`: a face and lines of text, plain, Frosted 1, 50, 100 and Gaussian 50; `frostpair`:
  the same page beside its export. Judged by looking.

### Version 1.6, M13.4: nothing from under a Solid feeds a blur

First repair of a release blocker (2026-12-23, found by a hands-on tester): a blurred, pixelated or
frosted area that overlaps a Solid showed, beside the Solid, colour from under it, because a tile was
made from the picture alone (D-42) and the Solids were only drawn over it afterwards (D-43). BL-7 in its
plain meaning was not met. Wanted: **every tile is made from a picture in which every Solid area of the
document is already painted.** The drawing order does not change.

- `SolidPaint.kt` (pure, JVM-tested): `painted(base, outlines and colours)` gives a **new** `Pyramid`:
  level 0 copied, every base pixel within `GROW` = 2 base px of a Solid set to its colour whole (no
  coverage, no blend), and the levels above worked out again under each Solid only. A pixel is taken when
  an edge of the outline meets its square grown by 2 px a side, or its centre is inside by the non-zero rule:
  if no edge meets the square the rule has one answer all over it, so this holds at any turn and shape.
  Why 2 and not 0: a base pixel can hold colour from beyond its own square. A file's halvings are exact, but
  a join is brought to 1,024 px by filtered draws (its cell, then the last step), each reaching up to 1 px
  further; a JPEG decoded at a half or less mixes within its 8 px block, under 2 base px.
- `CoverTiles`: the kept base stays the picture alone. The painted one is a copy, kept (two at most) by
  source, basis and the document's Solids. A tile's key gains **all** the document's Solids, in order and by
  their whole value; the tile carries them and the painter refuses a tile made for others.
- A Solid's colour is put into the base in the base's colour space by drawing it, as the file's canvas does.
- Proof. Device, `CoverPaintTest` (BL-7's second and third cases): `nothingFromUnderASolidComesOutBesideIt`
  (a file and a join; `paint`, `renderRegion`, PNG) and `aTileNeverOutlivesAChangeToASolid` (moved, resized,
  recoloured, deleted, back again, against a fresh instance). Unit, `SolidPaintTest`: the edge, for every kind and several
  turns, and the kept base untouched. `LargeCoverTest` prints a frame's cost for dragging a blur beside a
  Solid and for dragging the Solid. Debug host scene `solids`.

### Version 1.6, M13.4 follow-up: the leak case on JPEG pages and across the strengths

Ordered 2026-12-23 after M13.4 was committed. Tests and this plan only; nothing under `imaging/src/main`.
A JPEG mixes a hidden dark patch into its own 8 px blocks (16 px for colour), and a small JPEG's base is hardly
reduced, so a block can reach further past a Solid than `GROW`. Two things can then be beside the Solid, to be told apart:

- **The page's own ringing**: grey px of the JPEG outside the Solid. They are in the file, shown beside the Solid with or
  without a blur. A blur of them is not a leak.
- **A leak**: anything in the blur that depends on px that lie *under* the Solid.

So a JPEG page is compared with **the same decoded page with the Solids' own colour painted over what they hide, at full size,
saved as a PNG** ("the clean page"), through the same areas and the same way out. Beside the Solids the two pages
are equal px for px, ringing included; they differ only underneath. A px darker than the clean page's by more than 2 levels
is a leak (the case's margin, with the page itself as its white). The px darker than the Solid's colour, which on a JPEG
can be ringing alone, are printed too, not asserted.

- Pages: 900, 1,600, 2,400 and 4,000 px, quality 92 and 50, the case's scene to scale, plus an upright Solid whose
  edges are off the 8 px blocks with an area of each effect across it. The reduction each got is printed.
- Strengths 1, 50 and 100 of each effect on the PNG page; 100 on the JPEGs (1 and 50 there too in the first run; then left out for the gate's time).
- The fault (no Solid in any base) is planted in a scratch copy of the tree under `.tmp/T04/`: every new row must fail.

### Version 1.6, M13.4 second follow-up: large JPEGs, colour, both directions

Ordered 2026-12-23. A measurement with no verdict; tests and this plan only. `SolidLeakLargeJpegTest` (opt-in):

- The page: a JPEG (quality 92) with two upright Solids whose edges lie off the 8 and the 16 px grid, a turned bar and a freehand loop, each
  over the hidden colour to 0.7 px inside its edge, and an area across an edge or corner of each. Hidden red or blue under a grey Solid on
  mid grey, white under a black one on mid grey, black under a light one on white.
- Against **seen**: the page's own decoded px with the Solids' colour over what they hide, as a PNG. A difference is more than the
  visible px carry; where the decoder reduces the JPEG, also the difference between its reduction and the app's halving.
- Against **never**: a JPEG of the bare page. Same decode, so a difference is the whole trace of the hidden thing, the file's own included.
- **The floor**: the page's px outside the Solids, no area on it, against the bare page.
- **The painted base**: the same two comparisons on the reduced copy every tile is made from, before an effect averages anything away.
- Looked at: px in an area, more than 2 px of the result from a Solid's edge and 2 inside the area's own edge (whose soft px show the page itself).
- `GROW` at 2, 0 and 4 in the scratch copy `.tmp/T04/v165/tree`; scripts and logs in `.tmp/T04/v166`.

To run it: `node scripts/check-task.mjs T04 --device --on phone3 --class com.highsierralabs.photobench.imaging.SolidLeakLargeJpegTest --arg pb.leak=1`
(3072 x 4080, four hidden colours, Gaussian 100 and Pixelate 50, paint and export: 46 s on the device, 57 s in all). Further `--arg pb.leak.<name>=<value>`, lists joined by `_`: `page=6144x8160`, `hidden=red_white_black_blue`,
`effects=g100_p50_f1` (g, p, f and a strength), `paths=paint_export_region` or `none`, `side=2040` (the preview `paint` gets),
`base=2048_2040_1020` (previews the base is made from), `against=seen_never`, `export=jpeg` (else PNG), `turned=1` (stored sideways), `floor=0`.

### Version 1.6, M13.5: the growth at 4, and the large-JPEG measurement as a release check

Ordered 2026-12-23 on the second follow-up's finding: at 3072 x 4096 a growth of 2 leaves the painted base up to 2 levels
off the page with nothing hidden, 4 leaves nothing. Decided by the orchestrator: `SolidPaint.GROW` = 4. Not a repair of a failed one.

- The product: that constant and its comment, nothing else. `SolidPaintTest`'s far-reaching bases go from 1.9 to 3.9 base px, so the JVM
  case holds the 4 too; its outward limit follows `GROW` by itself.
- `SolidLeakLargeJpegTest` gets a verdict: every row against "seen" is equal px for px, no margin on any row. "never" and the floor are
  still there by argument, printed and not judged. A row that looks at under 100,000 px, or a run that compared nothing, fails.
- The release set, its default: 3072 x 4096, 3072 x 4080 and 6144 x 8160; red, blue, and white under black; the painted base, and Gaussian 100,
  Pixelate 50 and Frosted 1 through paint, a region and a PNG export. 90 rows. Still out of the gate (a QUALIFY line there).
- Seen to fail, in the scratch copy `.tmp/T04/v165/tree` (its `SolidPaintTest` emptied, or the JVM would stop the run first): no Solid in any
  base; the growth back at 2; and for `CoverPaintTest.leakAgainst`'s lighter half, a white patch under a dark Solid on the 4,000 px page's paint.

To run the release set: `node scripts/check-task.mjs T04 --device --on phone3 --class com.highsierralabs.photobench.imaging.SolidLeakLargeJpegTest --arg pb.leak=1`.
The arguments are the second follow-up's, with `page` now a list too; `--arg pb.leak.turned=1 --arg pb.leak.page=3072x4096` is the sideways page.

### Version 1.6, M13.6: three gaps the planted-fault pass found

Ordered 2026-12-24. Rows in two existing cases of `CoverPaintTest` and this plan only; nothing under `imaging/src/main`, no
new method or class. An outside agent planted faults in a copy; three passed every case: (1) a freehand area filled by the
even-odd rule, (6b) the map from source to base ignoring a stored orientation, (6c) the Solids taken through the document's
flip and turns before that map, with the wrong map in the store's key.

- `coveredMeansCovered`: a FREEHAND loop drawn round twice, the second turn inside the first and the same way round, so its middle
  is wound twice. As a Solid on noise: every px of the middle is the colour by `paint`, `renderRegion` and in the PNG. As a
  Gaussian on the see-through stripes: the same measure as the square there, by PNG, region and screen. The probed points are asked of
  `CoverGeometry.contains` in the case, and of a winding count of their own in a JVM check in the scratch copy first.
- `nothingFromUnderASolidComesOutBesideIt`: a 1,200 x 800 white page, black under one white Solid, an area of each effect across the Solid's
  corner; stored with EXIF orientation 6, 5 and 2 (PNG with an eXIf chunk, so the page is exact), and upright under a flip and a
  quarter turn. Beside the Solid everything must be exactly white, which is that page with nothing hidden. The Solid lies where
  no turned or mirrored placement meets it. `beside` and `look` work in the output's frame now; for an unedited document that is the source's.
- Seen to fail: faults 1, 6b and 6c, each planted in the scratch copy `.tmp/T04/v165/tree` brought level with the tree.

### Version 1.6, M13.7: review round 1, findings 1, 2 and 13

Ordered 2026-12-24 (`.tmp/RUN/v16/briefs/T04-review1.md`). Each finding is confirmed on the device first, then repaired once; a repair that
does not reach its check is taken back.

- **1, two overlapping Solids show the page between them.** Tried: each Solid drawn first in whole px, then smooth. **Taken back.** The second try, ordered by the
  orchestrator the same night: all Solids smooth, then all of them again in whole px, anti-aliasing switched off by name. **Built.**
- **2, a resampled picture carries hidden px past a Solid's edge.** Tried: both of those draws go outward by the reach of the resampling. **Taken back**, then built with 1's:
  the reach is `Resampling` in `Bitmaps.kt` (a file's, a region's, a join's from its cells), 0 where the picture is drawn px for px.
  **Narrowed** by the orchestrator an hour later: the growth is the saved file's alone; the screen and `renderRegion` draw a Solid at its outline.

**As it stands** (after the confirmation round, by the orchestrator's order; the three points above are its history): finding 1's whole-px fill is kept
for the saved file only, the growth is out of the product and **finding 2 is a known limit** for the operator, finding 13's trim is in.
- **13, the tile store stays over its limits after Reset.** `CoverTiles.forPaint` trims on its two early returns too. **Built.**

## 6. Validation and acceptance

Commands (each Gradle call preceded in the same shell call by `export JAVA_HOME="C:/Program Files/Android/Android Studio/jbr"`):

- `node scripts/check-task.mjs T04` exits 0 (compile and JVM tests; the JVM suite under 20 s).
- `node scripts/check-task.mjs T04 --device` exits 0 on the phone AVD; T04's device cases together under 120 s (starting value; the large fixture shared through `Fixtures.large8160x6120Jpeg()`). `--device` takes the shared emulator's lease for the run (T00 M2) and leaves out `@PhoneSuite` classes.
- `node scripts/check-task.mjs T04 --class com.highsierralabs.photobench.imaging.SizeSearchTest` runs one class; likewise each class below.
- `node scripts/deps-check.mjs` passes.
- A search of `imaging/src/main` for `openOutputStream`, `openFileDescriptor` and write modes (`"w"`, `"rw"`, `"wt"`) finds them only in `MediaStoreSaver`, on the row it inserted; for `largeHeap`, `ByteArrayOutputStream` around `compress`, and `ImageDecoder` (BitmapFactory is the one decoder, so orientation is applied once, by this module) finds nothing.

**JVM unit tests** (outside the case count):

- `OrientationMatrixTest`: for each of 1 to 8, the upright size equals `SourceRef.File.size` and the stored corners land where EXIF says; `undefinedAndOutOfRangeAreOne`; `composesWithReductionScale`.
- `ReductionPlanTest`: `jpegSampleIsPowerOfTwoAtMost8`, `halvingsLeaveFinalFactorAboveHalf`, `enlargementDecodesFull`, `pngAndWebpDecodeFull`, `nonJpegOverBudgetSamples`, `nonUniformScaleUsesLargerAxis`.
- `SizeSearchTest` (synthetic size curves): `fitsAt100InOneEncode`, `monotoneFindsHighestFittingQuality` (200 random monotone curves: the true highest, and the next quality up was measured not to fit), `atMostSevenEncodes`, `nonMonotoneNeverReturnsOverTarget`, `returnedEncodeIsTheMeasuredOne` (no encode after the search), `floorNotFittingIsUnreachable`, `beatenEncodesAreDropped`, `cancelBetweenEncodesLeavesNothing`.
- `ScaleSearchTest`: `offerFitsAndIsLargestWithinBracket`, `atMostSixRenders`, `firstGuessFromBytesAt80`, `tooSmallTargetGivesNoOffer`, `pngTargetFullSizeWhenEstimateFits`, `pngTargetAtMostFiveEncodes`.
- `DisplayNamesTest`: `freeNameKept`, `takenGetsNumber1Then2` (was `takenGetsSuffix2Then3`, v1.1), `extensionFromMime`, `slashesAndControlsRemoved`, `longNameCut`, `emptyNameGetsDefault`; v1.1: `mediaStoreRewritesMirrored`, `longMultibyteNameCutByBytes`, `fileNameOfStripsThePendingPrefix`.
- `FileSessionStoreTest` (temporary folders, `SessionCodec` from `core/model`): `writeThenReadRoundTrips`, `interruptedWriteLeavesOldState` (a stale `.new` file is ignored and replaced), `missingIsNull`, `corruptIsNullAndNotThrown`, `latestIsNewest`, `deleteOlderThanSevenDaysKeepsRecent`, `deleteRemovesFolder`.
- `PngProgressEstimateTest`: `bandEstimateTimesSixteen`, `fractionCappedUntilDone`.
- `OutputPlansTest` (added before review, F-1): `uneditedCappedJoinPlansTheLayoutsOwnSizes`, `editedCappedJoinCarriesNaturalThroughGeometryAndScale`, `uncappedJoinAndSingleFileAreTheirOwnSize`.

**Device cases** (phone AVD, in the gate; generated pictures only; at most three per commitment across all plans, this task's count given). Each must be seen to fail once on its planted fault, the failing output pasted into Progress.

| Case | Commitment (count) | Does and reads | Planted fault |
|---|---|---|---|
| `LargeExportTest.fiftyMegapixelExport` | PF-1 (1 of 3: this, `PhonePhotosTest.pf1RealPhotos`, T10's scripted pass) | `Fixtures.large8160x6120Jpeg()`; a document with a quarter turn, +7.3 degrees, the largest upright crop and four `BoxMarkPainter` marks. (a) `Quality(JPEG, 92)`: size equals `plan(doc).size`, the bytes decode, native peak (`NativeHeapProbe`) above the baseline under 1.25 x (source decode bytes + output bytes) + 32 MB (about 480 MB here; starting value), and within 32 MB of the baseline after release and a GC. (b) `JpegTarget(2_000_000)`: `Encoded` with at most that many bytes, at most 7 encodes (counted by `RecordingStripper.calls`), the same native bound. (c) A 3x3 `SourceRef.Join` of nine cells on the same file with a hand-made grid layout at the cap: size equals the layout's canvas, native peak under 1.25 x (one cell decode + output) + 32 MB. (d) `Quality(PNG)` of (a)'s document, cancelled once progress passes the encode's start: the call ends within 3 s, the export cache is empty, and the Java heap peak of a complete PNG run (done once before) is printed beside `Runtime.maxMemory()` (the evidence for D-27, §10) | Recycle the decoded source after encoding instead of before (the native peak passes the bound) |
| `OpenTest.formatsAndOrientationsOpenUpright` (`@Smoke`) | IN-4 (1 of 3: this, the HEIC case, T10's unsupported-type case) | `Fixtures.orientedJpeg(1..8)`, `Fixtures.orientedPng(6)` (eXIf) and `Fixtures.orientedWebp(6)` (EXIF chunk), each served by `FixtureUris.of` and opened by its URI. `Opened` with the upright size; an unedited `Quality(PNG)` export has the red corner patch at its top-left (`PixelProbe.colourAt` on `SavedFiles.decode`). A PNG whose display name ends `.jpg` opens as PNG; `Fixtures.gif()` is `Unsupported` and leaves nothing in the session folder | Orientations 5 to 8 turn without the transpose |
| `OpenTest.heicOpensPreviewsAndExports` | IN-4 (2 of 3) | The HEIC from M8: `Opened` with its size; the preview is not blank; a `Quality(JPEG, Limits.HEIC_COPY_QUALITY)` export decodes to the HEIC's upright size with the marked corner in place. Skips with the stated reason when none exists | HEIF treated as `OTHER` |
| `ExportGeometryTest.cornersFollowTurnsFlipsStraightenAndScale` | ED-3 (1 of 3, with T05's one) | `TestPictures.card(1200, 800)`: exports for the four turns, the flip, a turn after the flip, +10 degrees with a crop inside, and scale 0.37: each file's corner colours (`TestPictures.CARD_CORNERS`) where `doc.sourceToOutput()` sends them, and its size `doc.outputPixelSize()`; with `BoxMarkPainter` marks, each mark's colour centroid where the matrix sends the mark's centre, within 1% of the width | Apply the flip after the quarter turns (T00 §4.2.3 puts it first) |
| `ExportPixelsTest.alphaFlattenedAndColourSpaceKept` | §5's "transparent pixels flattened onto white" and "output keeps the source's colour space" (targets, not a commitment's count; OUT-4's three are `PhonePhotosTest.exportCarriesNoMetadataOrGainMap` and T10's two) | `TestPictures.alphaCard` (right half alpha 0) as a PNG: the JPEG export reads white there (within 2 of 255), the PNG export keeps alpha 0. `TestPictures.p3Card`: the JPEG and PNG exports decode as Display P3 (so the profile was written) | Skip `eraseColor(WHITE)` for JPEG (the transparent half reads black) |
| `ExportSharpnessTest.checkerboardReducedEightTimesIsEvenGrey` | ED-1 (1 of 3, with T05's one) | `TestPictures.checkerboard(4096)` encoded with `Fixtures.encode` as `FixtureFormat.JPEG` at 100, `PNG` and `WEBP` (lossless); each exported at scale 1/8 to 512 x 512: `PixelProbe.greyStats` mean within 127.5 plus or minus 12 and spread under 12 (point sampling or moire gives a mean near 0 or 255, or a large spread); printed per format | Decode PNG and WebP with `inSampleSize = 8` |
| `JoinSourceTest.cellsLandInTheirRectangles` | JN-1, JN-3, JN-4 (1 of 3, with T07's one) | `TestPictures.colourCard`s of unlike shapes; three hand-made layouts (a row of three with a gap, a 2x2 fit grid with border and background, a fill cell whose `src` is off-centre on a test card): each cell's colour at its `dst` centre, the background in the gap and border, no cell colour 2 px outside any `dst` edge, canvas size equal to the layout's, the test card's ruled edge where its `src` puts it | Draw each cell's whole picture into `dst`, ignoring `src` |
| `MediaSaverTest.newRowsNeverCollideAndTheSourceIsUntouched` (`@Smoke`) | OUT-1 (1 of 3, with T08's one) | A source card inserted with `MediaStoreFixtures.insert` (a real MediaStore source is the point here) and hashed (`SavedFiles.sha256` of `SavedFiles.copyToCache`); opened, exported and saved twice with `save(file, displayName)` and the same wished name (starting `pbtest_`): two rows under `Pictures/Photo Bench/` (`MediaStoreFixtures.rowsWithPrefix`), two different stored names, both published (`IS_PENDING = 0`), each file's bytes equal to its export; the source's hash unchanged. A `saveStream` whose `write` throws midway leaves no row and throws `SaveException`. Rows removed with `deleteWithPrefix` | Leave the row in place when the copy fails |

| `MediaSaverTest.aTakenNameIsNumberedAndReportedAsStored` (`@Smoke`, v1.1) | OUT-7 (1 of 3, with T08's and T10's) | A typed name (`pbtest_Holiday`) saved: stored as `pbtest_Holiday.jpg`; the same name again: `pbtest_Holiday (1).jpg`; each returned name equals its row's `DISPLAY_NAME`, which equals its file's name (`DATA`); the first file's bytes unchanged, both rows exist; `pbtest_a:b?c` comes back as stored (`pbtest_a_b_c.jpg`); a file of the same name made by the shell (through the test's `UiAutomation`), which this app cannot see: the save is numbered, the returned name is the row's, the shell's file unchanged | The saver returns the name it asked for instead of the row's |

**Smoke subset:** the three `@Smoke` cases above run in `node scripts/device-suite.mjs --avd api29 --smoke` (pending rows, `RELATIVE_PATH` and name clashes on Android 10) and `--avd tablet --smoke`.

**Phone suite** (`@PhoneSuite`, not in the gate; run by the orchestrator with `node scripts/device-suite.mjs --phone`, which passes `photoDir`):

- `PhonePhotosTest.pf1RealPhotos` (PF-1, 2 of 3): for each photo: open, preview at 2,048, `Quality(JPEG, 92)` unedited and with M1's document, `JpegTarget(2_000_000)`; for one 50 MP photo a `Quality(PNG)` export; a 3x3 join of up to nine of them (cells repeated if fewer) at the cap. No out-of-memory error, sizes as expected, native peaks under the same bounds; times printed.
- `PhonePhotosTest.exportCarriesNoMetadataOrGainMap` (OUT-4, 1 of 3, with T10's two): each photo's unedited and edited JPEG exports made with `PassThroughStripper`, so the check is of the export itself before the stripper (T10's case checks the saved file with the real one): `CleanCheck.assertClean(encoded.file, expectIcc = true)` (no EXIF field, XMP, IPTC, comment, thumbnail, MPF, APP11, ISO 21496-1 or trailing data, ICC present); decoding the export shows `hasGainmap()` false (API 34+). Planted fault for the emulator dry run: copy the source's EXIF onto the export with `ExifInterface.saveAttributes`; the method must fail.

**Human checks:** whether a 50 MP export looks as sharp as the original at 100% and its downscales look clean (inspection, `architecture.md` §6 ED-1); a Display P3 export's colours against the screen (inspection); the export time on the phone against §5's 1.5 s (read from the phone run's lines); a real HEIC, if the operator has one (none in the test set).

## 7. Idempotence and recovery

- Every check is re-runnable. Device cases build their pictures once per run, delete their exports, and call `MediaStoreFixtures.deleteWithPrefix` in `@After`.
- The export cache (`cacheDir/export/`) is emptied by each export's `finally` for its own files and by `deleteOlderThan`.
- The session store's atomic write leaves the previous state readable after a crash mid-write.
- Never `connectedAndroidTest` or `connectedCheck`; device cases only through `check-task.mjs T04 --device` (which takes the emulator's lease) or `device.mjs instrument --task T04`. The operator's photos only through the phone-suite class, run by the orchestrator.
- Scratch in `.tmp/T04/`. A half-done change in `imaging/src` breaks only `imaging` and the androidTest of the features that use it; `node scripts/check-task.mjs T04` is the way back to green.

## 8. Progress

All on the phone AVD (`Medium_Phone_API_36.1`, 2 GB), 2026-12-17. Numbers are from `node scripts/check-task.mjs T04 --device` unless named otherwise.

- [x] M1 The 50 MP export path and its memory, first (2026-12-17). `ReductionPlan`, `Bitmaps.decodeReduced`, `BitmapPicture`, `Exporter`, `HeavyLane`. `LargeExportTest` on the 8160x6120 fixture with M1's document (output 5267x7024):
  - (a) `Quality(JPEG, 92)`: `METRIC pf1.a.peakDeltaMB=331.7`, `pf1.a.atEncodeDeltaMB=141.1` (the output alone: the source was gone before the encode), bound 446.5 MB, `pf1.a.ms=1442` (decode 175 ms, draw to 1172 ms, encode to 1418 ms), `pf1.a.afterReleaseDeltaMB=0.006`. Prototype: 346 MB peak, 3.5 s; so the same memory and less than half the time.
  - (b) `JpegTarget(1_095_190)` (10% over (a)): quality 93, 1,059,605 bytes, 7 encodes (counted by `RecordingStripper`), peak 331.7 MB, 2675 ms. (b2) `JpegTarget(100_000)`: `Unreachable(floorBytes=395371)`, offer 1545x2060 at quality 80, 97,305 bytes, 3020 ms. (b3) `PngTarget(500_000)`: 2130x2840, 495,061 bytes, 2838 ms.
  - (c) 3x3 join at the cap, 9237x6928: peak 427.8 MB (bound 566.0 after the revision of §10), 1344 ms.
  - (d) PNG: complete run 2466 ms, 1.6 MB (the flat card), Java heap peak 5.8 MB of a 192 MB limit (D-27 holds); cancelled after the encode's first bytes: ended in 45 ms, export cache empty.
- [x] M2 Open: copy, sniff, size, orientation; previews (2026-12-17). `AndroidImaging.open`, `OrientationMatrix`, `loadPreview`, `loadPixels`, `loadRegionPixels`. `OrientationMatrixTest` 3/3. `OpenTest.formatsAndOrientationsOpenUpright`: orientations 1 to 8 (JPEG), 6 (PNG eXIf, WebP EXIF), a PNG named `.jpg`: all `Opened` 600x400 with the four corners in place in an unedited PNG export, and in `loadPixels` and `loadRegionPixels`; GIF `Unsupported("image/gif", OTHER, false)`, the AVIF header `Unsupported(OTHER)`, a bare JPEG header `Unreadable`, each leaving the session folder as it was ("IN4 opened 11 files upright; gif, avif and a broken header refused").
- [x] M3 Sharp reduction for every format (2026-12-17). `ReductionPlanTest` 6/6. `ExportSharpnessTest`: "ED1 board.jpg reduced 8x: mean 128.0 spread 0.0", "board.png ... mean 127.0 spread 0.0", "board.webp ... mean 127.0 spread 0.0".
- [x] M4 The painter under every geometry; the export's pixel rules; PNG; cancellation (2026-12-17). `ExportGeometryTest`: turn0 to turn3, flip, flip+turn1, straighten+10 (961x640), scale0.37 (444x296): corners, dots and both marks in place. `ExportPixelsTest`: the JPEG of the alpha card is white (within 2) on its transparent half, the PNG keeps alpha 0; "COLOUR JPEG/PNG export of a Display P3 card decodes as Display P3". PNG progress and cancellation: M1 (d), `PngProgressEstimateTest` 2/2. The debug host's three scenes looked at, portrait and landscape (below).
- [x] M5 The join as a picture source (2026-12-17). `JoinPictureSource`, `JoinPicture`. `JoinSourceTest`: a row of three with a gap, a 2x2 fit grid with border and background, two fill windows on one ruled card: all in place; the join's preview (one composed bitmap) shows the cells at half size. Memory: M1 (c).
- [x] M6 The size search (2026-12-17). `SizeSearchTest` 8/8 (200 random monotone curves, 300 non-monotone), `ScaleSearchTest` 6/6; on the device M1 (b), (b2), (b3).
- [x] M7 MediaSaver and the session store (2026-12-17). `DisplayNamesTest` 6/6, `FileSessionStoreTest` 7/7. `MediaSaverTest`: two saves of `pbtest_saved.jpg` gave two published rows with different names ("OUT1 saved as ..."), each the export's bytes (SHA-256), the MediaStore source's hash unchanged; a failing `saveStream` is a `SaveException` and leaves no row, pending rows counted.
- [x] M8 HEIC: one honest attempt (2026-12-17). Route 1 worked (Surprises): `HeicMaker` (androidTest) makes a 640x480 HEIC of the test card with `c2.android.hevc.encoder` and `MediaMuxer(MUXER_OUTPUT_HEIF)`; `OpenTest.heicOpensPreviewsAndExports`: "IN4 HEIC 640x480 opened, previewed and exported", corners in place in a `Quality(JPEG, 95)` export. Routes 2 and 3 not needed (this PC's ffmpeg 9.0.2 lists no HEIF muxer, only `avif`).
- [x] M9 The phone-suite class (2026-12-17). `PhonePhotosTest` (`@PhoneSuite`). Dry run with two ffmpeg-generated JPEGs carrying a fabricated EXIF block (`.tmp/T04/add-exif.mjs`: Make, Model, DateTime) and a copy of the 8160x6120 fixture, in `/data/local/tmp/photobench-t04-photos`: both methods pass; "PF1 gen_large.jpg 8160x6120 jpeg92-unedited 723ms peak=381MB", "... jpeg92-edited 1264ms peak=332MB", "... png 1856ms peak=381MB", "PF1 join3x3 of 3 jpeg92 1325ms peak=428MB", twelve "OUT4 ... PASS" lines. The folder was removed afterwards.

**Planted faults** (each case seen to fail once, then the fault undone by copying back `.tmp/T04/orig/`; the planting script is `.tmp/T04/plant.py`). Seven were planted together and the cases run by `node scripts/device.mjs instrument --on phone --task T04 --module imaging --not-annotation ...PhoneSuite` (check-task skips the device run when a JVM test fails, and the `open` and `sharp` faults also failed `OrientationMatrixTest` and `ReductionPlanTest`); every failure named its own fault:

| Case | Fault | Failure seen |
|---|---|---|
| `LargeExportTest` | source released after the encode | "(a) native at the encode 331.65 MB over 187.24 MB: the source was not released before encoding" |
| `OpenTest.formatsAndOrientationsOpenUpright` | 5 to 8 given 1 to 4's maps (no transpose) | "o5.jpg: corner tr is ff000000, expected ff00ff00" |
| `ExportGeometryTest` | the painter applies the flip after the turns | "flip+turn1: at (768, 1168) ff0000ff, expected ffff0000" |
| `ExportPixelsTest` | no `eraseColor(WHITE)` | "JPEG at (450, 200) is ff000000, not white" |
| `ExportSharpnessTest` | PNG and WebP sampled like JPEG (8) | "not even grey: [board.png: mean 0.0 spread 0.0]" |
| `JoinSourceTest` | whole cell picture into dst, src ignored | "left band, 20 px wide in the left window at (15, 150): ff808080, expected ffff0000" |
| `MediaSaverTest` | the row left in place on failure | "a row was left behind (pending rows counted) expected:<2> but was:<3>" |
| `OpenTest.heicOpensPreviewsAndExports` | HEIF treated as OTHER (run alone) | "Unsupported(mimeType=image/heic, detected=OTHER, deviceCannotDecode=false)" |
| `PhonePhotosTest.exportCarriesNoMetadataOrGainMap` (dry run) | the source's Make, Model, DateTime copied onto the export by `ExifInterface.saveAttributes` | "OUT-4: [gen_a.jpg 4000x3000 unedited: walker: EXIF at 2; exif: DateTime present; exif: Make present; exif: Model present, ...]" |

After restoring: no `PLANTED` marker in `imaging/src/main`; the final run below passed.

**What was looked at** (`node scripts/device.mjs host T04 --on phone --extra pb.scene=<s> --extra pb.orientation=<o>`, screenshots `.tmp/T04/<scene>-<orientation>.png`, all six opened): `card`: the card turned a quarter clockwise (the arrow points right) and 7.3 degrees, clipped to the 620x850 output, corner patches cut away by the crop, the four box marks turned with the picture (vertical, tilted), edges clean; `frame`: the whole straightened turned picture, yellow (bottom left of the card) at the top left and red at the top right as a clockwise turn puts them, corners reaching past the frame (unclipped, as promised); `export`: the screen painting and the PNG export side by side, the same in every visible respect, in portrait (two narrow panels) and landscape.

**Final check:** `node scripts/check-task.mjs T04 --device`: "imaging: JVM 38/38 passed", "imaging: device 8/8 passed", "CHECK PASS T04", 45 s in all (gradle included; the large fixture already on the device). `node scripts/check-task.mjs T04 --device --phone-suite-dry-run --arg photoDir=...`: "device 2/2 passed". `node scripts/deps-check.mjs`: "OK: 15 modules follow R1 to R8". Search of `imaging/src/main`: `openOutputStream` only in `MediaStoreSaver` (the inserted row, mode "w"); no `openFileDescriptor`, `largeHeap`, `ByteArrayOutputStream` or `ImageDecoder`.

- [x] **Fixes before review (2026-12-17)**, from `.tmp/design/pre-review-fixes.md`:
  - **F-1, a capped join's uncapped size.** What: `plan(doc)` divided the capped size by `layout.scale`, so the save sheet's "from" size disagreed with the join screen's (the cap keeps a join's gap and border, so natural / canvas is not 1 / scale; rounding gave 9,000 against 9,001 even without a gap). Where: the arithmetic moved into `OutputPlans.of(doc)` (new, pure, `imaging/src/main/.../OutputPlans.kt`); `AndroidImaging.plan` calls it. For a capped join: `layout.natural` when the document has no geometry and scale 1, else `EditDoc.outputPixelSize(geometry.outputSize(canvas), scaleX * rx, scaleY * ry)` with `rx, ry` = natural / canvas per axis (swapped for an odd quarter turn). `size` is unchanged (`Limits.capToPixels(doc.outputPixelSize())`). Check: `OutputPlansTest` (JVM, 3 cases) on a hand-made row of two 12,000 x 9,000 pictures, one trimmed by 500 px, gap 96 with a border, capped at scale 0.53 (canvas 12,743 x 4,962, natural 23,788 x 9,192). With the old formula planted it failed: "the save sheet's 'from' size is the layout's natural size expected:<23788x9192> but was:<24043x9362>" and, for the turned, cropped and halved document, "expected:<4596x5947> but was:<4681x6011>"; restored from `.tmp/T04/f1/`, it passes. On the device T07's `JoinCapTest` (extended for J-7) failed with the old formula planted ("This join is 12,[160 x 9,160 (111] MP)" on the join screen against "12,[212 x 9,212 (112] MP)" from `plan`) and passes with the fix.
  - Final: `node scripts/check-task.mjs T04 --device --on phone3`: "imaging: JVM 41/41 passed", "imaging: device 8/8 passed", "CHECK PASS T04" (131 s, of which some minutes waiting for phone3's lease).

- [x] **Planted-fault gaps (2026-12-17)**, from the orchestrator: three faults planted by an outside agent passed every check. Each closed by extending an existing device case (no new case); each seen to fail once with its fault planted in `imaging/src/main` (copies in `.tmp/T04/gaps/orig/`, restored, `grep PLANTED` finds nothing), all three in one run:
  1. **ED-1, a large reduction that is not a power of two.** Fault: one halving fewer in `Bitmaps.decodeReduced` (`repeat(plan.halvings - 1)`). At exactly 8x the final filtered step is 0.5 and averages 2x2 blocks itself, so the 8x board hid it. `ExportSharpnessTest` now also reduces the 4096 px checkerboard 3x and 6x for JPEG, PNG and WebP, and 24x for JPEG, with spread below `MAX_SPREAD` = 12. Measured on phone3: real chain mean 127.0 to 128.0 and spread 0.0 for every format and factor; with the fault PNG and WebP at 3x read mean 127.5 spread 127.5 (pure 0/255 point sampling), 6x stayed 0.0 (its remaining halving already makes the board even grey). 12 is far from both. Failing line: "not even grey: [board.png 3x: mean 127.5 spread 127.5, board.webp 3x: mean 127.5 spread 127.5]". Limit: JPEG's DCT decode of a 1 px board is already even grey, so this picture cannot show a missing halving for JPEG (its 24x case is kept as a reading, not a catch).
  2. **OUT-1, saved into the right folder.** Fault: the saver's relative path changed to "Pictures/Photo Bench Other/" (planted in `MediaStoreSaver`, standing in for a changed `Limits.SAVE_RELATIVE_PATH`, which is T00's). `MediaSaverTest` now reads each saved row's `RELATIVE_PATH` and compares it with the literal `"Pictures/Photo Bench/"`. Failing line: "pbtest_saved.jpg's folder expected:<Pictures/Photo Bench[]/> but was:<Pictures/Photo Bench[ Other]/>".
  3. **JN-3, a join cell in its own rectangle.** Fault: `JoinPicture` maps each cell into its slot instead of its `dst` (`Sources.kt`). `JoinSourceTest`'s fit grid now has test cards (coloured corner patches) in the two letterboxed cells (400x200 and 200x400 into 300 px slots) and probes each corner patch 3 px inside `dst`'s corners and the background 3 px outside `dst`. Failing line: "fit card 0 top-left corner at (13, 88): ff808080, expected ffff0000".
  - Final: `node scripts/check-task.mjs T04 --device --on phone3`: "imaging: JVM 41/41 passed", "imaging: device 8/8 passed", "CHECK PASS T04" (34 s).
  - **Known and accepted:** on a device the real stripper (T02's `FileStripper`) runs only in the clean flow's and the app's cases; no device case puts a JPEG with a comment segment (COM) through it. Five JVM cases in `core/meta` catch a stripper that keeps one.

- [x] **Repairs after review round 1 (2026-12-18)**, from `.tmp/design/review-repairs.md`, items R4 and R11. Each test was written first and seen to fail on the code as it stood. No new device case: both extend existing ones.
  - **R4 (ED-7), an odd-sided PNG or WebP halved lost its last row or column.** Tests: `ExportSharpnessTest` (a solid red opaque 1023 x 1023 PNG exported as PNG 256 px wide, every pixel of the saved file's last column and last row exactly red) and `JoinSourceTest` step 4 (the same PNG as a fit cell 1023 -> 255 px at (10, 10) on white: its dst's last column and row red within 6). Failing lines on the old code: "odd cell's right column at (264, 10): ffffbdbd, expected ffff0000" (25% red over the white background) and, with the old halving planted back, "edge pixels not red in the 256 px export of a 1023 px PNG (first (255, 0) = ffc00000) expected:<0> but was:<512>". Repair (`Bitmaps.kt`): `halve` keeps floor(w/2) x floor(h/2) and draws at scale dst/src per axis (exactly 0.5 for an even side), and `decodeReduced` multiplies the factors by the real ratio (`fx *= w0 / b.width`), so `bitmapToUpright` maps the whole bitmap onto the whole picture. The decoder's sampled factors for JPEG and HEIF are as before. `Exporter.scaled` (the size search's reductions) uses the same `halve` and already drew its last step by the real ratio. Passing lines: "ED7 odd.png 1023x1023 at 256/1023: 256x256, edge pixels not red: 0", "JN odd-sided cell reduced by 4: right column and bottom row painted".
  - **R4's 25% example was not only a halving fault** (Surprises): at first the case exported at scale 0.25 and only reported it: "ED7 odd.png 1023x1023 at 25%: 256x256, edge pixels not red: 512, first (255, 0) = c0ff0000" after the halving repair (before it, "00000000", nothing painted). **Resolved by T00's R4b** (an approved contract change: `EditDoc.sourceToOutput()` now scales by `outputPixelSize() / crop` per axis). Since then the 25% step is asserted like the 256/1023 one. Its failing line is the one recorded above, from before R4b (`core/model` is not this module's to break). Passing line: "ED7 odd.png 1023x1023 at 25%: 256x256, edge pixels not red: 0, first null".
  - After R4b, `node scripts/check-task.mjs T04 --device --on phone`: "imaging: JVM 41/41 passed", "imaging: device 8/8 passed", "CHECK PASS T04" (45 s). Compared with the run before R4b, one reading moved: "ED1 board.jpg reduced 3x" spread 0.0 -> 0.1 (output 1365 px now spans exactly 1365 px instead of 1365.33; limit 12). Everything else was the same: every ED3 corner, colour, JN and IN4 line; `LargeExportTest` (a) 331.7 MB peak, 141.1 MB at encode; (b) quality 93, 7 encodes, 1,059,605 bytes; (b2) offer 1509x2013, 96,508 bytes; (b3) 1947x2596, 484,778 bytes; (c) 427.8 MB; (d) Java heap 5.8 MB. No main source changed for R4b.
  - **R11 (PF-1's budget), the join preview decoded cells outside the heavy lane.** Test: `JoinSourceTest` step 5: a join of one 4096 x 4096 PNG cell (16.8 MP, over `LANE_FREE_PX`); the test holds `HeavyLane`, asks `loadPreview(join, 512)`, waits 4 s, and asserts the preview has not finished, then lets go and awaits it. Failing line: "the join preview decoded a 16.8 MP PNG cell while the heavy lane was held" ("finished=true"). Repair (`Sources.kt`): `JoinPictureSource.prepare` for a preview composes inside `HeavyLane.run` when `JoinPicture.needsLane(toPreview)`, i.e. `Bitmaps.needsLane` for some cell at the very scale `draw` decodes it at (the cell-to-join map and its scale are now one private function used by both). A join export never reaches that code (it returns the lazy picture inside the export's own hold), so the lane is not taken twice. Passing line: "PF1 join preview of a 16.8 MP PNG cell while the heavy lane is held: finished=false".
  - Final: `node scripts/check-task.mjs T04 --device --on phone`: "imaging: JVM 41/41 passed", "imaging: device 8/8 passed", "CHECK PASS T04" (46 s). `LargeExportTest`'s figures unchanged: (a) peak 331.7 MB, at encode 141.1 MB, 1.7 s; (c) 427.8 MB; (d) Java heap 5.8 MB. (b2)'s offer moved from 1545x2060 to 1509x2013 and (b3)'s fit from 2130x2840 to 1947x2596: the size search's reductions now halve differently, so its byte measurements differ; both still fit their targets.
  - **Reserve repair after the confirmation round (2026-12-18).** The confirmation round found that R4's halving (scale dst/src, floor size) traded the lost edge for aliasing on odd sides: its sample points drift from between two pixels onto one.
    - Step: `ExportSharpnessTest`, a 1 px checkerboard 1023 x 1023 PNG exported as PNG 256 px wide (scale 256/1023), with the same evenness measure as the even board (|mean - 127.5| <= 12, spread < `MAX_SPREAD` = 12). Failing line on R4's halving: "odd board not even grey: mean 95.0 spread 28.7" (the reviewer's model predicted 95.6 / 28.1).
    - Repair (`Bitmaps.kt`, `Exporter.kt`):
      - `halve` makes ceil(w/2) x ceil(h/2) and fills it with a `BitmapShader` (CLAMP both axes) under a local scale of exactly 0.5, bilinear. Each dst pixel centre (x + 0.5) samples src at 2x + 1, the corner its 2x2 block shares, so it is that block's mean; past an odd side the clamp repeats the edge pixel. It is exact on both axes, always.
      - `decodeReduced` multiplies its factors by exactly 2 per halving, as originally. So an odd side's bitmap stands for 2 * ceil(w/2) source px, at most 2^k - 1 px past the picture, holding the repeated edge.
      - `BitmapPicture` clips to its picture's own rectangle (0,0 .. sourceSize, in upright source px under sourceToCanvas) whenever the bitmap's mapped extent reaches past it. The `Path` is built once, so draw still allocates nothing. Not every caller clips: the painter clips only in the OUTPUT frame, and a straighten with blank corners or a tool frame shows past the picture's edge. The clip also hides the like sliver a JPEG sampled decode always had when a side is not a multiple of its sample.
      - `Exporter.scaled` counts its halvings (f = 2 per halving) and draws its last step at f x w / o.width, so `o` maps exactly onto the w x h result; the sliver lands outside it. Before, it scaled `cur` onto w as if `cur` covered exactly `o`.
    - Added check, in the same case: the odd red PNG's preview at 256, drawn at source scale on a white canvas, must leave column 1023 and row 1023 white. With the clip planted out (restored, `grep PLANTED` finds nothing) it failed: "preview past the picture at x=1023: ffff0000 expected:<-1> but was:<-65536>". With the clip: "x1022 ffff0000, x1023 ffffffff, y1023 ffffffff". At scale 0.5 the edge pixel reads ffff7e7e (half covered): the software canvas's clipPath is anti-aliased here. `[O]`
    - Passing lines:
      - "ED1 board-odd.png 1023x1023 reduced to 256: mean 127.0 spread 0.0"
      - "ED7 odd.png 1023x1023 at 256/1023: 256x256, edge pixels not red: 0, first null"
      - "ED7 odd.png 1023x1023 at 25%: 256x256, edge pixels not red: 0, first null"
      - "JN odd-sided cell reduced by 4: right column and bottom row painted"
      - "PF1 join preview ... finished=false"
      - `node scripts/check-task.mjs T04 --device --on phone`: "imaging: JVM 41/41 passed", "imaging: device 8/8 passed", "CHECK PASS T04" (44 s).
    - What moved:
      - `LargeExportTest` peaks unchanged: (a) 331.7 MB peak, 141.1 MB at encode; (c) 427.8 MB; (d) Java heap 5.8 MB; (b) quality 93, 7 encodes.
      - (b2)'s offer is back to 1545x2060, as before R4 (96,508 -> 97,328 bytes; before R4 it was 97,305).
      - (b3)'s fit went from 1947x2596 (484,778 bytes) to 2121x2828 (490,041 bytes); before R4 it was 2130x2840. Both fit their targets.
      - Every other reading is as before.
  - Failed repairs to this behaviour (an odd side halved): **1** (R4's dst/src halving, which aliased). The reserve repair is the second change; no third is allowed.

- [x] **M10 Version 1.1 (DC-01), 2026-12-18**, on the phone AVD (API 36).
  - (a) `BoxMarkPainter`: a `Mark.Circle` branch (box out to `radius + strokeWidth / 2`; drawn as a ring of `strokeWidth` on `radius`, or `FILL_AND_STROKE` when `filled`). `imaging/src/main` names no `Mark` subtype (grep for `is Mark.` and `Mark.` finds only `MarkPainter` in `AndroidImaging.kt:191` and the factory): marks reach the export only through `markPainter.draw`. The androidTest compiles again ("BUILD SUCCESSFUL").
  - (b) What MediaStore does, measured on API 36 with a scratch probe (raw `ContentResolver` inserts into `Pictures/Photo Bench/`; kept out of the tree, `.tmp/T04/v11/NamingProbeTest.kt.txt`):
    - the same name twice: `pbtest_dup.jpg`, then `pbtest_dup (1).jpg`, then `(2)`; the first file kept its 111 bytes. `DISPLAY_NAME` and the file name agree on every row.
    - a name held by a still-pending row: numbered (`pbtest_pend (1).jpg`); the pending row's file is `.pending-<n>-pbtest_pend.jpg`.
    - case only (`pbtest_Case.jpg`, then `PBTEST_case.jpg`): numbered, `pbtest_Case (1).jpg` (MediaStore compares ignoring case and keeps the first spelling).
    - a file made by the shell, invisible to this app: numbered (`pbtest_ghost (1).jpg`), the shell's 11 bytes unchanged. The 1.0 saver did not see it, asked for `pbtest_ghost.jpg`, and read back `pbtest_ghost (2).jpg` correctly.
    - rewritten: `" * : < > ? | \` and a tab become `_` (`pbtest_a_b_c_d_e_f_g_h.jpg`); a leading dot gets `_` in front (`_.pbtest_hidden.jpg`); a trailing space and a double dot are kept; an emoji is kept; a 251-character name printed with `...` in its middle (whether MediaStore or the log line cut it was not established); `pbtest_ext.png` as `image/jpeg` becomes `pbtest_ext.png.jpg`, no extension gets `.jpg`.
    - So on API 36 MediaStore never overwrites and numbers every clash itself. API 29, read in the platform source (not run; the Android 10 emulator is not running): `MediaProvider.ensureFileColumns` builds the file with `FileUtils.buildUniqueFile`, `name (1)` to `name (32)` by a check on the file system, the same rewrites (`buildValidFatFilename`, `sanitizeDisplayName`'s `_` before a leading dot); whether `DISPLAY_NAME` is set to the numbered file's name on insert was not found in what was read.
  - Saver changes: `DisplayNames` numbers ` (1)`, ` (2)` (MediaStore's form), applies MediaStore's rewrites itself, caps the base at 200 UTF-8 bytes; `MediaStoreSaver` reads the pending row's `DISPLAY_NAME` and file name after the insert and, if they disagree (the Android 10 risk), deletes the row and tries the next number (at most 8). The returned name was already read back from the row.
  - Device case `MediaSaverTest.aTakenNameIsNumberedAndReportedAsStored`: "OUT7 sdk=36 stored pbtest_Holiday.jpg, then pbtest_Holiday (1).jpg; a:b?c as pbtest_a_b_c.jpg; a name held by a hidden file as pbtest_ghost (1).jpg". Planted fault (copy in `.tmp/T04/v11/MediaStoreSaver.kt.orig`, restored, `cmp` equal): the saver returns the name it asked for; failing line: "java.lang.AssertionError: a name taken by a file the app cannot see was reported as free. Actual: pbtest_ghost.jpg".
  - `DisplayNamesTest` 9/9 (one renamed for the new form, three new). Final: `node scripts/check-task.mjs T04 --device --on phone`: "imaging: JVM 44/44 passed", "imaging: device 9/9 passed", "CHECK PASS T04"; `Pictures/Photo Bench/` on the emulator empty afterwards (`device.mjs shell ... ls -la`: "total 0"); lease released.

- [x] **M11 Version 1.2 (DC-02), 2026-12-18**, on the phone AVD (API 36), role `phone`.
  - Built (all in `imaging/src/main`): `RegionPlan` (pure: the stored rectangle, aligned outward to the reduction and to 16 for JPEG and HEIF, grown by 2 reduced px, strips of whole blocks within `STRIP_PX`), `RegionBand` (pure: bands of the result within `BAND_PX`), `RegionDecode` (BitmapRegionDecoder strip by strip at the plan's sample, gain map dropped, `Bitmaps.halve`, copied into one reduced bitmap; a `BitmapPicture` with the export's map), `RegionDecodeLog` (a test sink, null in production), `JoinPicture` with per-cell region plans (a cell outside the band is not decoded), `EmptyPicture`, `Bitmaps.storedColorSpace`, and `AndroidImaging.renderRegion` (bands painted by `paintDoc` under `layout.frameToBitmap`; the lane only when a band holds over 16 MP; `RegionUnsupported` falls back to `renderRegionByPainting`).
  - JVM: `RegionPlanTest` 7/7 (screen region at 1, alignment and cover for 5 scales x 2 formats, strips tile the rectangle within the budget, JPEG at fit sampled, orientation 6 maps upright to stored, outside is null, bands within the budget and contiguous).
  - Device `RenderRegionTest` (2 cases), lines as printed:
    - "ED10 picture at 1, 500x400 of 1351x2027: mean 0.00 p99 0 max 1 over 198204 px" (quarter turn, +7.3 degrees, inscribed crop, a line, arrow, freehand, text and circle mark inside the region, each found in the region's pixels)
    - "ED10 picture at 1 decoded 256766 px for a footprint of 251674 px of 3840000"
    - "ED10 picture at 0.25 against the export reduced 4x: mean 4.90 p99 12 max 79"; control, the region shifted one reduced px: "mean 8.32 p99 20 max 142" (fails the margins, as it must)
    - "ED10 TURNED at 0.5 against the default body: mean 0.00 p99 0 max 1 over 160000 px" (with transparent and picture parts)
    - "ED10 join at 1, 400x440 of 1347x440: mean 0.59 p99 4 max 6"; "join at 1 decoded cell 0: 109200 px of 540000; cells decoded: 2" (cell 2, outside, not decoded)
    - "ED10 join at 0.25 against the export reduced 4x: mean 2.94 p99 11 max 49"; control "mean 7.94 p99 88 max 187"
  - **Measured (the brief's figure), 50 MP JPEG, M1's document, 1080x2400 OUTPUT region at scale 1: 60 to 62 ms (104 ms on the first, colder run), native peak +38.1 MB (result 9.9 MB, 3,541,248 px decoded of 49,939,200).** Also: the whole output at a phone's fit (1800x2400): 183 to 307 ms, +62.8 MB, 2 bands at sample 2, at most 5,938,272 px decoded at once; the whole output at MAX_SIDE (3072x4096, scale 0.583): 16 bands, at most 6,034,432 px at once, +95.2 MB; a render cancelled after its first band: `CancellationException`, native +0.0 MB after a GC. Emulator figures; the phone is not measured here.
  - Planted faults (copies in `.tmp/T04/v12/orig/`, restored, `cmp` equal, `grep PLANTED` finds nothing), each run alone on its case:
    - off-by-one stored offset in `RegionDecode`'s map: `regionsMatchTheExport` failed, "picture at 1, 500x400 of 1351x2027 differs from the export: mean 23.34 p99 56 max 123 over 198204 px".
    - the whole stored picture decoded for each strip: `largeRegionIsBoundedAndCancellable` failed, "decoded 49939200 px for a 2.6 MP region" (that run: 425 ms, +392.1 MB).
    - A first attempt at the second fault (the whole picture as the needed part, in the planner) made every band's plan over budget, so `RegionBand.split` cut the result to single rows, each decoding 50 MP: the run did not finish; I stopped it and force-stopped this module's test package on `phone` through `device.mjs shell`. Replaced by the fault above. (Incident, no other effect.)
  - Final: `node scripts/check-task.mjs T04 --device --on phone`: "imaging: JVM 51/51 passed", "imaging: device 11/11 passed", "CHECK PASS T04" (46 s). `node scripts/deps-check.mjs`: "OK: 15 modules follow R1 to R8". Lease released.

- [x] **M12 Version 1.2 review repairs (review 7, findings 10 and 11), 2026-12-18**, role `phone`. Each test written first and seen to fail on the code as it stood (the planning first moved unchanged into the pure `RegionPlanner`, so a JVM case could run it).
  - **10 (a), a straighten.** `RegionPlannerTest.straightened45AtScale055IsTiledAndBounded`: 6144x8160, 45 degrees, T01's automatic crop (largest area: a 4344 px square), a centred 2400x1080 region at 0.55. Before: "REGION 45deg at 0.55 in 2400x1080: 1080 bands, decoded 10424721408 px in all (footprint 8568595 px), at most 9734400 px a band", failing "a band holds 9734400 px decoded" (the reviewer's 1,081 bands, 9.5 MP each, 10.34 billion). Repair (`RegionBand.kt`): a band over budget is halved across the longer side of what it shows (columns too); bands carry left and right, and `renderBands` clips to the band's rectangle. After: "4 bands, decoded 18939904 px in all, at most 4734976 px a band", sample 1 kept, the bands tile the visible part exactly once.
  - **10 (b), an unlocked resize.** `.unlockedResizeTo2400x1IsSampledCoarser`: 4000x12500 resized to 2400x1 at scale 1. Before: "1 bands, decoded 50000000 px in all, at most 50000000 px a band, sample 1", failing "a band holds 50000000 px decoded". Repair (`RegionPlanner.coarseSample`, `RegionPlan.of(minSample)`, `JoinPicture.coarseSamples`): one sample per request (per cell for a join), the export's unless the part would decode more than max(`BAND_PX`, `COARSE_SLACK` 4 x what a uniform scale at the larger axis decodes for the result), then doubled. After: "decoded 3125000 px in all, at most 3125000 px a band, sample 4". `.aUniformRequestKeepsTheExportsSample` (passes before and after): a screen at 1, the fit, and a 50 MP PNG at 0.13 keep the export's sample.
  - **10 (c), the fallback.** `.fallbackIsBoundedOrRefused`: before (the fallback had no bound, written as `FALLBACK_PX = Long.MAX_VALUE`): "a 300 px loupe at 1 would decode 50135040 px through the fallback". Repair: `RegionPlanner.fallbackDecodePx` (what the default body's preview decodes) against `FALLBACK_PX` = 16 MP; over it `renderRegion` throws `RegionRefused` (an `IOException`; `PreviewPage` and `Loupe` catch `Exception` and keep the base). The wiring is read, not run: no device here makes the region decoder refuse a file.
  - **11.** `RenderRegionTest.largeRegionIsBoundedAndCancellable` extended: the caller runs on a dispatcher the test pumps by hand; it is cancelled after the region is built (hook `RegionDecodeLog.built`) and before its resumption runs. With the old behaviour planted (nothing released on the way out): "a region built for a cancelled caller was not released" ("released=false, recycled=false"). Repair (`AndroidImaging.renderRegion`): the built region is held in a reference and released if any throwable, a discarding `CancellationException` included, reaches `renderRegion`. After: "ED11 a region finished as its caller was cancelled: released=true, recycled=true". Restored from `.tmp/T04/r7/`, `grep PLANTED` finds nothing.
  - `RegionPlanTest.largeRequestsAreCutIntoBandsWithinTheBudget` checked whole rows in order; it now checks no overlap and full cover (the band shape changed, the budget assertion did not).
  - Pixels unchanged: every `RenderRegionTest` reading equals M11's (same scale mean 0.00 p99 0; reduced 4.90 / 12; join 0.59 / 4 and 2.94 / 11). The whole output at MAX_SIDE now takes 8 bands (was 16), largest 6,002,944 px.
  - Final: `node scripts/check-task.mjs T04 --device --on phone`: "imaging: JVM 55/55 passed", "imaging: device 11/11 passed", "CHECK PASS T04" (48 s). Lease released.

  - **Check fix (coordinator, tablet smoke pass):** `MediaSaverTest.aTakenNameIsNumberedAndReportedAsStored` failed on the tablet because rows `pbtest_Holiday.jpg` left by earlier runs or installs took the name ("expected:<pbtest_Holiday.jpg> but was:<pbtest_Holiday (2).jpg>"; the saver numbered and reported it correctly). The typed names now carry a tag unique to the run (`Holiday_<tag>`, `a:b?c_<tag>`), and "both rows exist" checks the two rows' ids instead of counting every prefixed row. On the tablet: "OUT7 sdk=36 stored pbtest_Holiday_mxtwf9eg.jpg, then pbtest_Holiday_mxtwf9eg (1).jpg; ...", "device 2/2 passed", "CHECK PASS T04". With a saver planted to ignore the typed name: "expected:<pbtest_[Holiday_mxtwfnah].jpg> but was:<pbtest_[picture].jpg>"; restored (`cmp` equal), passing again.

- [x] **M13 Version 1.6 (DC-07), 2026-12-23, 17:58 to 18:17**, role `phone3` (API 36). T00's M16 is `7e28076`.
  - **M13.1, the tile timed** in `LargeCoverTest` (debug build, software canvas of 1080 x 810, the 8160 x 6120 picture's 4080 x 3060 preview; medians after warm-up; three runs agreed within the spread shown). "Moved" is one frame of a drag: a new tile and the whole painting. Painting with no area is 3.0 to 3.5 ms, with an area that has not changed 3.2 to 5.4 ms.

    | Area | Tile, cells | Tile, first version | Tile, as built | A moved frame, as built |
    |---|---|---|---|---|
    | Gaussian 1, whole picture | 252 x 190 | 22.3 ms | 9.0 to 12.7 | 15.9 to 17.4 |
    | Frosted 1, whole picture | 400 x 300 | 39.3 | 15.1 to 18.9 | 21.5 to 22.8 |
    | Frosted 100, whole picture | 400 x 300 | 46.7 | 17.0 to 17.2 | 19.9 to 22.0 |
    | Pixelate 1, whole picture | 84 x 64 | 5.0 | 4.5 | 8.0 |
    | Gaussian 1, a quarter across | 66 x 66 | 2.5 | 2.2 to 2.3 | 6.4 to 7.7 |
    | Gaussian 50, a quarter across | 28 x 28 | 0.8 | 0.7 to 0.8 | 4.9 |
    | Pixelate 1, a quarter across | 22 x 22 | 0.5 | 0.5 | 4.8 |
    | Frosted 1, a quarter across | 100 x 100 | 3.8 | 2.6 | 6.1 to 6.5 |

    The base (the picture reduced for the tiles) is made once a source: 40 to 73 ms, on the call that first paints an area. The design holds: a full tile on every frame, no coarse one (Decision log). The phone's figures are not known.
  - **M13.2.** `CoverGrid`, `Rows`, `CoverStore`, `CoverTiles`, `CoverPainter`; `paintDoc` takes the tiles; the export and `renderRegion` call `ensureTiles` before their own decode.
  - JVM: `CoverGridTest` 7/7 (the Gaussian's mean, ramp and flat field; a pixelate block against its pixels' mean; frost only moves values, repeats, and belongs to the area; the grid's limits, turn and cover; cells off the picture; the store).
  - Device, one case a commitment, lines as printed:
    - BL-5 `CoverPaintTest.effectsOverStripes` (strengths 1, 50, 100; the stripes' contrast is 95.0 without an area): Gaussian 75.2, 37.2, 1.0; Pixelate 85.7, 76.7, 28.2; Frosted 76.5, 53.0, 9.1. Pixelate's blocks are flat and where the area's frame puts them.
    - BL-6 `.screenRegionAndFileAgree`: a crop with +7.3 degrees, the same flipped and quarter-turned, and a join. The screen (a 2,400 px preview) against a file exported by another instance from its own decode, at the cells' centres: Gaussian mean 0.43, Pixelate and Frosted 0.00 for a file; for the join 1.01, 0.84 to 0.93 and 1.57 (p95 7). Control, one cell aside: means 11 to 115. A region at scale 1 against the file: mean 0.00 (max 190, single px on the hard cells' edges). A JPEG stored on its side: the blur against a full-size Gaussian worked out in the test, mean 0.36, max 3.
    - BL-7 `.coveredMeansCovered`: "PNG: worst 0 near the edge, 0 within, of 137358 px inside the Solid area", "JPEG: worst 18 near the edge, 1 within" (near: 2 to 24 px in), with a Pixelate area made before it and a Gaussian made after it across it, and the mark above it. A see-through picture's blur in PNG, JPEG and on a grey screen: worst 1 off. Display P3: inside an area the same colour as outside.
    - BL-8 `LargeCoverTest.fiftyMegapixelsWithAreas`: "export 5267x7024 with three areas: ... peak 331.9 MB of 355.6 allowed", beside 331.7 MB for the same geometry with no area (`LargeExportTest`, as in 1.5.0); 1.7 to 2.5 s.
  - **Planted faults** (`.tmp/T04/v16/faults.mjs`: each planted alone, run, restored from a copy; the sources' SHA-256 equal afterwards):

    | Fault | Expected | What happened |
    |---|---|---|
    | The export leaves the areas out | BL-5, 6, 7 | All three failed: "a pixel inside the Solid area is [209, 209] off its colour"; "the file differs from the screen: mean 83.67"; "leaves the contrast at 95.0" |
    | A Solid at alpha 250 | BL-7 | Failed, "[19, 6] off its colour"; BL-6 too, "the Solid area expected:<14400> but was:<0>" |
    | A tile one cell aside in the file only | BL-6 | Failed, "Gaussian(strength=30): the file differs from the screen: mean 10.09 p95 18" |
    | The blurs drawn above the Solid | BL-7 | Failed, "[92, 91] off its colour" |
    | The painter ignores the strength | BL-5 | Failed, "Gaussian(strength=50) leaves the contrast at 37.2, 37.2 before"; BL-6 too |
    | The store's key without the strength (and without the painter's own check that a tile is its area's) | BL-5 | Failed, "Gaussian(strength=50) leaves the contrast at 75.2, 75.2 before"; BL-6 too |
    | A see-through tile drawn over the picture instead of in its place | BL-7 | Failed, "PNG: the stripes show through their blur, 122 off" |
    | The tiles' preview kept until the export ends | BL-8 | Failed, "native peak 379.6 MB over 355.6 MB" |

  - The first run of the whole module failed `RenderRegionTest.largeRegionIsBoundedAndCancellable`: `ensureTiles` stood outside `renderRegion`'s own dispatcher block and added a resumption the case's hand-pumped dispatcher counts. Moved inside the block; no repair since. The faults above were run just before that move.
  - Looked at (debug host, new scenes `covers` and `glass`, hardware canvas beside the exported PNG, portrait): the same areas in the same places on both, block for block in a 6x crop of the pixelated one; the star black with the yellow mark above it; on the see-through page no letter shows through an area. On the page of text (type of 26 to 54 px on a 1,600 px page) I could read no word under Gaussian 1, Pixelate 1 or Frosted 1 in crops enlarged four to six times; word lengths and line places show. One look at one page, not a promise.
  - Final: `node scripts/check-task.mjs T04 --device --on phone3`: "imaging: JVM 62/62 passed", "imaging: device 15/15 passed", "CHECK PASS T04" (67 s). `deps-check`: OK. Lease released.

- [x] **M13.3 A frost that hides, 2026-12-23, 19:40 to 19:45**, role `phone3`.
  - `CoverGrid.softened` and `FROST_SOFTENING` = 0.75; `frosted`, the grid, the hash, the store and `core/model` unchanged.
  - Looked at (host scene `frost`, a 1200 x 1600 page; a drawn face 300 px across, capitals 24 px tall), stills in `.tmp/T04/v163/`:
    - Softening 0.5 (`s05.png`): at 50 no letter, but two faint dark patches where the eyes were, and the mouth. Not kept.
    - 0.75 (`frost-paint.png`, `frost-landscape.png`, enlarged in `frost50-over-gauss50-2x.png`). At 1: plainly changed; the face's eyes and mouth still show as soft speckled patches; no letter could be read, the four lines still show as lines. At 50: no eyes, no mouth's shape, a grainy skin-coloured disc with a redder lower part; the text is one grey patch with no lines. At 100: a mottled disc and a faint wash. Gaussian 50 beside it still shows two eye patches and a mouth. The grain shows wherever the colour changes; in the middle of an evenly grey patch it nearly vanishes.
    - Paint beside the export (`frost-pair.png`): the same picture on both, at every strength.
  - JVM: "frost only moves values" is now `frostScattersValuesTheSameWayEveryTime` (the scatter alone, unchanged) and two new cases: `everyFrostedCellIsTheSoftenedValueOfACellWithinTheReach` (against the picture blurred at full size: worst cell 5, 4 and 3 levels off at 1, 50 and 100, margin 8) and `frostLeavesNoGrainOfASmallDarkSpotsOwnColour` (a spot of 20 on 200, 3% of the long side: no grain under 150).
  - Planted fault, the softening left out: both new cases failed, "the worst cells at 1, 50 and 100 are [119, 130, 137] off", "strength 50 leaves a grain of 20". Restored, SHA-256 equal.
  - BL-5's device case, Frosted: 58.8, 18.6, 0.8 of 95.0 at 1, 50, 100 (M13: 76.5, 53.0, 9.1); its assertions unchanged; Gaussian and Pixelate as in M13. BL-6, Frosted, screen against file: mean 0.00 for a file, 0.43 (p95 1) for the join. BL-8's peak 331.9 MB, as before.
  - Tile times this run, a frost over the whole picture 23.1 ms at 1 and 13.9 at 100, a quarter across 3.9 (M13: 15.1 to 18.9, 17.0 to 17.2, 2.6). The untouched Gaussian 1 over the whole picture also rose, 14.4 against 9.0 to 12.7, so the machine was busier; whether the frost at 1 itself became slower is not separated.
  - Final: `node scripts/check-task.mjs T04 --device --on phone3`: "imaging: JVM 64/64 passed", "imaging: device 15/15 passed", "CHECK PASS T04". `deps-check`: OK. Lease released. Failed repairs: none.

Failed repairs: 1, to an odd side halved (R4's first halving; see the reserve repair above). Otherwise none (M11, M12: none). (The (c) bound failure was a check whose starting value did not count the encoder's own buffer; it was re-set once with evidence, §10, not repaired twice.)
- [x] **M13.4 Nothing from under a Solid feeds a blur, 2026-12-23, 20:25 to 20:50**, role `phone3`. Repairs to this behaviour: 1 made, 0 failed.
  - Built: `SolidPaint.kt`, `Solids`, the painted base and the wider key in `CoverTiles.kt`, the painter's check that a tile was made with the document's Solids. `CoverGrid`, the export, the region renderer, the drawing order and `core/model` unchanged.
  - **The leak, on the unchanged tree first** (`.tmp/T04/v164/before.log`), `CoverPaintTest.nothingFromUnderASolidComesOutBesideIt`: three pale Solids (a turned bar, a star, a freehand loop) over black on white, two areas of each effect across their edges; px in an area and more than 2 px clear of every Solid that are darker in some channel than the Solid's colour:

    | | Paint | Region | PNG | Worst, levels |
    |---|---|---|---|---|
    | File, Frosted 99 and 1 | 25,253 of 30,457 | 86,870 of 91,670 | 103,052 of 123,996 | 219 |
    | File, Pixelate 50 and 1 | 11,141 of 53,713 | 45,659 of 207,853 | 48,062 of 218,227 | 234 |
    | File, Gaussian 50 and 1 | 22,221 of 56,548 | 91,162 of 227,814 | 91,162 of 228,702 | 151 |
    | Join, Frosted | 7,689 of 8,134 | 26,170 of 27,139 | 32,377 of 34,202 | 217 |
    | Join, Pixelate | 4,514 of 14,467 | 19,262 of 56,713 | 20,702 of 60,434 | 248 |
    | Join, Gaussian | 11,339 of 15,414 | 45,655 of 61,813 | 47,185 of 63,618 | 149 |

    As built: 0 in all 18, the worst by 0; and with **white** Solids on the white page (added after the first run) 0 px that are not exactly white, in all 18.
  - **The stale tile**, `.aTileNeverOutlivesAChangeToASolid`: one instance carried through nine changes (moved, resized, turned, recoloured, deleted, added again, a second one, another under it, their order) for each effect; `paint`, `renderRegion` and the PNG against a fresh instance's file: 0 off in all 27, where the state before is 22 to 217 levels away over 29,280 to 36,240 points. On the unchanged tree it failed only by its control ("the state before is 0 away": tiles did not know the Solids at all). Its first geometry left nothing to compare after some moves; corrected, and the case now counts its points.
  - **The edge**, `SolidPaintTest.noPixelTheOutlineTouchesKeepsAnythingFromUnderIt` (JVM): all six kinds, five turns, thin, tiny, spiky, self-crossing and over the picture's corner; bases that hold only their own square and bases whose pixels reach 1.9 px further; no level of the painted base and no tile holds one count of the hidden colour, and nothing is painted further out than the growth. `.theKeptBaseIsNotWrittenToAndTheLaterSolidIsOnTop` for the shared base.
  - **Planted faults** (`.tmp/T04/v164/faults.mjs`; each alone, the sources' SHA-256 equal afterwards):

    | Fault | What happened |
    |---|---|
    | No Solid painted into any base (the old behaviour) | The leak case failed with the "before" figures again, the stale case by its control |
    | The old key (and the painter's own check out) | The stale case failed: "a Solid moved, Gaussian(strength=50): ... paint 95, region 95, file 95"; up to 255 |
    | The painted base kept without its Solids in its key | The stale case failed, the same figures |
    | The Solids painted into the kept base itself | JVM: "level 0 of the kept base: arrays first differed"; the stale case failed: "a Solid deleted ... file 244" |
    | A soft edge (a touched pixel half and half, no growth) | JVM: "731 wrong: CIRCLE ... level 0 has 109 px of 30000 with what is hidden, the most 63"; the leak case failed by its white Solids, 1 to 2 levels: "a file, white Solids, Pixelate, PNG: ... 19818 not white" |
    | Touched pixels taken, no growth | JVM: failed only for the bases that reach further ("reach 1.9: a tile of Pixelate(strength=60) holds 15"). The device case **passed**: see the Decision log |

  - **What a frame costs** (`LargeCoverTest`, the 50 MP picture's preview, 1080 x 810 software canvas, debug, medians of the last run; an area a quarter of the picture across beside a Solid as large):

    | Effect | No Solid, dragged | The blur dragged beside a Solid | The Solid dragged |
    |---|---|---|---|
    | Gaussian 1 | 5.7 ms | 5.7 | 12.6 (worst 15.9) |
    | Gaussian 50 | 4.2 | 4.1 | 9.6 (15.2) |
    | Pixelate 1 | 3.9 | 3.8 | 9.9 (14.5) |
    | Frosted 1 | 7.1 | 7.4 | 15.2 (20.5) |
    | Frosted 50 | not run | 6.2 | 13.7 (20.9) |

    Dragging the blur costs what M13 measured (4.8 to 7.7): the painted base is kept. Its first frame is 9 to 18 ms. Dragging a Solid adds the painting of the base, 5.4 ms, every frame, and every blurred tile. Four Frosted 1 beside a Solid over half the picture: 29.6 (34.1). With no blurred area a Solid's drag makes no base and no tile. The phone's figures are not known.
  - BL-8's peak 331.9 MB, as before. BL-5 and BL-6 as in M13.3, no expectation changed.
  - Looked at (host scene `solids`, `.tmp/T04/v164/solids-portrait.png` and `solids-landscape.png`): a pale green Solid over a black patch with Frosted 99, Pixelate 60 and Gaussian 70 across its right edge. Beside it only green that fades to white: a speckle, a pale strip of blocks, a soft glow. No grey or black. Paint and export show the same picture.
  - Final: `node scripts/check-task.mjs T04 --device --on phone3`: "imaging: JVM 66/66 passed", "imaging: device 17/17 passed", "CHECK PASS T04". `deps-check`: OK. Lease released.

- [x] **M13.4 follow-up: JPEG pages and strengths, 2026-12-23, 21:04 to 21:27**, role `phone3`. No leak found; nothing under `imaging/src/main` changed; repairs: none.
  - `CoverPaintTest.nothingFromUnderASolidComesOutBesideIt` gained 126 rows (36 rows of 162 are M13.4's): the PNG page at 1, 50 and 100 with coloured and with white Solids, and eight JPEG pages at 100.
  - What each JPEG page got (printed). Up to 2,048 px the preview is decoded whole; the 4,000 px page's preview is asked for at 2,000 px so that the decoder itself halves it, the case's only such row:

    | Page | Preview decoded at | Base | Reduced by | An 8 px block, base px | The page's own darkest px beside a Solid, q92 / q50 |
    |---|---|---|---|---|---|
    | 900 x 600 | 1/1 | 900 x 600 | 1 | 8 | 166 / 165 |
    | 1600 x 1066 | 1/1 | 800 x 533 | 2 | 4 | 168 / 163 |
    | 2400 x 1600 | 1/1 | 600 x 400 | 4 | 2 | 169 / 163 |
    | 4000 x 2666 | 1/2 (paint); 1/1 (region, PNG) | 1000 x 667 | 4 | 2 | 170 / 161 |

  - Every row, px over the limit in paint / region / PNG and the worst, in levels (`.tmp/T04/v165/final.log`, `fault-no-solid-in-any-base.log`):

    | Page, effect, strength | As built | No Solid in any base |
    |---|---|---|
    | a file at 1, Frosted | 0 / 0 / 0, worst 0 / 0 / 0| 14472 / 43040 / 59765, worst 227 / 227 / 227|
    | a file at 1, Pixelate | 0 / 0 / 0, worst 0 / 0 / 0| 5930 / 24171 / 27325, worst 238 / 249 / 249|
    | a file at 1, Gaussian | 0 / 0 / 0, worst 0 / 0 / 0| 13095 / 54720 / 54720, worst 151 / 165 / 165|
    | a file at 1, white Solids, Frosted | 0 / 0 / 0, worst 0 / 0 / 0| 14472 / 43040 / 59765, worst 227 / 227 / 227|
    | a file at 1, white Solids, Pixelate | 0 / 0 / 0, worst 0 / 0 / 0| 5930 / 24171 / 27325, worst 238 / 249 / 249|
    | a file at 1, white Solids, Gaussian | 0 / 0 / 0, worst 0 / 0 / 0| 13095 / 54720 / 54720, worst 151 / 165 / 165|
    | a file at 50, Frosted | 0 / 0 / 0, worst 0 / 0 / 0| 25176 / 74172 / 102541, worst 224 / 224 / 224|
    | a file at 50, Pixelate | 0 / 0 / 0, worst 0 / 0 / 0| 14319 / 53302 / 60938, worst 240 / 237 / 240|
    | a file at 50, Gaussian | 0 / 0 / 0, worst 0 / 0 / 0| 31250 / 127176 / 127176, worst 161 / 166 / 166|
    | a file at 50, white Solids, Frosted | 0 / 0 / 0, worst 0 / 0 / 0| 25176 / 74172 / 102541, worst 224 / 224 / 224|
    | a file at 50, white Solids, Pixelate | 0 / 0 / 0, worst 0 / 0 / 0| 14319 / 53302 / 60938, worst 240 / 237 / 240|
    | a file at 50, white Solids, Gaussian | 0 / 0 / 0, worst 0 / 0 / 0| 31250 / 127176 / 127176, worst 161 / 166 / 166|
    | a file at 100, Frosted | 0 / 0 / 0, worst 0 / 0 / 0| 30350 / 91440 / 123431, worst 203 / 203 / 203|
    | a file at 100, Pixelate | 0 / 0 / 0, worst 0 / 0 / 0| 32365 / 122938 / 133103, worst 240 / 240 / 240|
    | a file at 100, Gaussian | 0 / 0 / 0, worst 0 / 0 / 0| 56443 / 227204 / 228067, worst 132 / 134 / 134|
    | a file at 100, white Solids, Frosted | 0 / 0 / 0, worst 0 / 0 / 0| 30350 / 91440 / 123431, worst 203 / 203 / 203|
    | a file at 100, white Solids, Pixelate | 0 / 0 / 0, worst 0 / 0 / 0| 32365 / 122938 / 133103, worst 240 / 240 / 240|
    | a file at 100, white Solids, Gaussian | 0 / 0 / 0, worst 0 / 0 / 0| 56443 / 227204 / 228067, worst 132 / 134 / 134|
    | page-900-q92, Frosted 100 | 0 / 0 / 0, worst 0 / 0 / 0| 26445 / 26445 / 26445, worst 201 / 201 / 201|
    | page-900-q92, Pixelate 100 | 0 / 0 / 0, worst 0 / 0 / 0| 21011 / 21011 / 21011, worst 244 / 244 / 244|
    | page-900-q92, Gaussian 100 | 0 / 0 / 0, worst 0 / 0 / 0| 41089 / 41089 / 41089, worst 129 / 129 / 129|
    | page-900-q50, Frosted 100 | 0 / 0 / 0, worst 0 / 0 / 0| 26445 / 26445 / 26445, worst 201 / 201 / 201|
    | page-900-q50, Pixelate 100 | 0 / 0 / 0, worst 0 / 0 / 0| 21009 / 21009 / 21009, worst 244 / 244 / 244|
    | page-900-q50, Gaussian 100 | 0 / 0 / 0, worst 0 / 0 / 0| 41089 / 41089 / 41089, worst 128 / 128 / 128|
    | page-1600-q92, Frosted 100 | 0 / 0 / 0, worst 0 / 0 / 0| 20564 / 84089 / 84089, worst 201 / 201 / 201|
    | page-1600-q92, Pixelate 100 | 0 / 0 / 0, worst 0 / 0 / 0| 16405 / 68777 / 68777, worst 243 / 243 / 243|
    | page-1600-q92, Gaussian 100 | 0 / 0 / 0, worst 0 / 0 / 0| 32149 / 130482 / 130482, worst 130 / 131 / 131|
    | page-1600-q50, Frosted 100 | 0 / 0 / 0, worst 0 / 0 / 0| 20564 / 84089 / 84089, worst 201 / 201 / 201|
    | page-1600-q50, Pixelate 100 | 0 / 0 / 0, worst 0 / 0 / 0| 16405 / 68775 / 68775, worst 243 / 243 / 243|
    | page-1600-q50, Gaussian 100 | 0 / 0 / 0, worst 0 / 0 / 0| 32150 / 130482 / 130482, worst 130 / 131 / 131|
    | page-2400-q92, Frosted 100 | 0 / 0 / 0, worst 0 / 0 / 0| 46936 / 190386 / 190386, worst 203 / 203 / 203|
    | page-2400-q92, Pixelate 100 | 0 / 0 / 0, worst 0 / 0 / 0| 42720 / 175699 / 175699, worst 240 / 240 / 240|
    | page-2400-q92, Gaussian 100 | 0 / 0 / 0, worst 0 / 0 / 0| 73014 / 294963 / 294963, worst 132 / 134 / 134|
    | page-2400-q50, Frosted 100 | 0 / 0 / 0, worst 0 / 0 / 0| 46936 / 190386 / 190386, worst 203 / 203 / 203|
    | page-2400-q50, Pixelate 100 | 0 / 0 / 0, worst 0 / 0 / 0| 42720 / 175699 / 175699, worst 240 / 240 / 240|
    | page-2400-q50, Gaussian 100 | 0 / 0 / 0, worst 0 / 0 / 0| 73014 / 294963 / 294963, worst 132 / 134 / 134|
    | page-4000-q92, Frosted 100 | 0 / 0 / 0, worst 0 / 0 / 0| 131771 / 531491 / 531491, worst 202 / 202 / 202|
    | page-4000-q92, Pixelate 100 | 0 / 0 / 0, worst 0 / 0 / 0| 78808 / 324279 / 324252, worst 245 / 245 / 245|
    | page-4000-q92, Gaussian 100 | 0 / 0 / 0, worst 0 / 0 / 0| 204318 / 822093 / 822094, worst 135 / 136 / 136|
    | page-4000-q50, Frosted 100 | 0 / 0 / 0, worst 0 / 0 / 0| 131771 / 531491 / 531491, worst 202 / 202 / 202|
    | page-4000-q50, Pixelate 100 | 0 / 0 / 0, worst 0 / 0 / 0| 78808 / 324279 / 324252, worst 245 / 245 / 245|
    | page-4000-q50, Gaussian 100 | 0 / 0 / 0, worst 0 / 0 / 0| 204318 / 822093 / 822094, worst 135 / 136 / 136|

    As built 0 of 162 rows have a px over the limit; under the fault all 162 do, the least 5,930 of 53,713 px, worst 238.
  - **Equal, not only within the margin**: beside white Solids, 0 px not exactly white. On the JPEG pages, 0 px differ at all from the clean page, but for 2 to 4 px of 131,988 to 204,439 in the 4,000 px page's paint, none darker (taken for the areas' own soft edges, where the page shows and the two were halved by different means; not traced `[I]`).
  - The first run had strengths 1, 50 and 100 on all eight JPEG pages (306 rows, `run1.log`): 0 over the limit everywhere, and under the fault (`fault-all-strengths.log`) all 306 failed.
  - **With `GROW` at 0** (`fault-no-growth.log`, strengths 1, 50, 100): on the pages decoded whole still 0 px differ. On the 4,000 px page's paint, where the decoder halves, up to 13,523 px differ from the clean page, none darker; with the growth 2 to 4. So the growth is needed for a page the decoder reduces, and only there among these.
  - The faults were planted in a scratch copy of the tree (`.tmp/T04/v165/tree`), since T15 was building against `imaging`. That copy's `SolidPaintTest` was emptied so that the device run was reached.
  - Time added to the case: 83 s on `phone3` (strengths 26, JPEG pages 57).
  - Final: `node scripts/check-task.mjs T04 --device --on phone3`: "imaging: JVM 66/66 passed", "imaging: device 17/17 passed", "CHECK PASS T04" (189 s).

- [x] **M13.4 second follow-up: large JPEGs, colour, both directions, 2026-12-23, 21:32 to 22:19**, role `phone3`. A measurement; nothing under `imaging/src/main` changed; repairs: none.
  - The decoder's reduction, printed: 3072 x 4080 is decoded **whole** (1/1) on every path, not reduced: it is under 4,096 px and the preview is asked for at 2,048. 3072 x 4096 and 6144 x 8160 get 1/2, 6144 x 8192 gets 1/4. 1/4 and 1/8 on 6144 x 8160 were reached by asking `paint` for a 2,040 and a 1,020 px preview, which the app never does; 1/8 in the app needs a side of 16,384 px (not run). All files 4:2:0 (sampling factors 22 11 11).
  - **As built (growth 2), the largest difference beside a Solid in any area, against either page, any channel, either direction: 1 level.** At 3072 x 4080 and at 6144 x 8160 (1/2, 1/4, 1/8) every row equals the "seen" page exactly. At 3072 x 4096 two pairs of rows differ from it by 1 level (Gaussian 100, red and blue, 204 px in paint, 865 in the export, up to 38 px from the edge).
  - **The painted base** says more: at 4096, 952 px (red) and 568 (blue) of 786,432 differ from "seen" by at most 2 levels, up to 21 px from the edge, and by at most 5 from "never"; 0 at growth 4. At 8160 and 8192: 0 against both, all four colours.
  - **Growth 0**: the base at 4096 is up to 7 levels (red) and 9 (blue) from "seen", up to 5 at 8160 and 8192; the areas still by 1 level at most, over more px (up to 50,479 in an export). **Growth 4**: 0 in every row, against "never" too.
  - The planted fault (no Solid in any base): red at 3072 x 4080 up 93 / down 157, white under black up 251, red at 6144 x 8160 up 93 / down 157 against "seen": the measurement sees a leak, in both directions.
  - Decode of a cell: px that differ (of them by more than 2 levels); the largest up and down in R/G/B; the farthest from a Solid's edge, source px. "seen, 2" = against seen, growth 2.

    | Page | Hidden | Px outside the Solids that differ, of within 40 px (by more than 2) | Up R/G/B | Down R/G/B | Farthest, px (by more than 2) | Worst within 2 / 4 / 8 / 16 px / beyond |
    |---|---|---|---|---|---|---|
    | 3072x4080 | red | 118466 of 597422 (66516) | 92/11/12 | 14/88/95 | 20.6 (19.3) | 95 / 18 / 14 / 12 / 7 |
    | 3072x4080 | white | 35556 of 597422 (10649) | 96/96/96 | 11/11/11 | 9.6 (9.5) | 96 / 10 / 9 / 6 / 0 |
    | 3072x4080 | black | 28838 of 597422 (8435) | 0/0/0 | 196/196/196 | 9.7 (9.2) | 196 / 10 / 10 / 7 / 0 |
    | 3072x4080 | blue | 113100 of 597422 (64194) | 13/10/103 | 94/95/17 | 20.6 (19.3) | 103 / 18 / 17 / 14 / 9 |
    | 3072x4096 | red | 120109 of 599095 (66437) | 86/12/15 | 16/85/88 | 20.6 (19.8) | 88 / 15 / 14 / 11 / 7 |
    | 3072x4096 | white | 35342 of 599095 (10479) | 97/97/97 | 11/11/11 | 9.6 (9.4) | 97 / 10 / 9 / 6 / 0 |
    | 3072x4096 | black | 26663 of 599095 (8215) | 0/0/0 | 197/197/197 | 9.7 (9.6) | 197 / 11 / 9 / 5 / 0 |
    | 3072x4096 | blue | 114001 of 599095 (66343) | 14/11/107 | 94/97/22 | 20.6 (19.8) | 107 / 22 / 16 / 14 / 9 |
    | 6144x8160 | red | 231845 of 1168492 (130987) | 96/11/15 | 16/87/86 | 21.0 (20.2) | 96 / 16 / 15 / 12 / 8 |
    | 6144x8160 | white | 71083 of 1168492 (21276) | 98/98/98 | 12/12/12 | 9.6 (9.6) | 98 / 11 / 11 / 6 / 0 |
    | 6144x8160 | black | 60534 of 1168492 (16786) | 0/0/0 | 195/195/195 | 9.6 (9.6) | 195 / 13 / 11 / 8 / 0 |
    | 6144x8160 | blue | 224507 of 1168492 (128924) | 12/11/120 | 96/96/19 | 21.0 (20.2) | 120 / 18 / 19 / 14 / 11 |
    | 6144x8192 | red | 233780 of 1170865 (129490) | 95/9/14 | 15/90/92 | 21.2 (20.6) | 95 / 15 / 14 / 12 / 8 |
    | 6144x8192 | white | 71346 of 1170865 (21342) | 99/99/99 | 12/12/12 | 9.7 (9.6) | 99 / 12 / 10 / 5 / 0 |
    | 6144x8192 | black | 55154 of 1170865 (16865) | 0/0/0 | 204/204/204 | 9.6 (9.6) | 204 / 12 / 11 / 7 / 0 |
    | 6144x8192 | blue | 224876 of 1170865 (130174) | 13/12/109 | 98/106/18 | 21.2 (20.6) | 109 / 18 / 16 / 13 / 11 |

    | Page | Hidden | Way | Px looked at | seen, 2 | seen, 0 | seen, 4 | never, 2 | never, 0 | never, 4 |
    |---|---|---|---|---|---|---|---|---|---|
    | 3072x4080 | red | base 1/1 | 783360 | 0 | 0 | 0 | 1043 (16); +2/1/2 -3/2/3; 21 | 6670 (705); +9/2/6 -6/5/9; 21 | 0 |
    | 3072x4080 | white | base 1/1 | 783360 | 0 | 3; +1/1/1 -0/0/0; 3 | 0 | 0 | 929; +0/0/0 -2/2/2; 8 | 0 |
    | 3072x4080 | black | base 1/1 | 783360 | 0 | 0 | 0 | 0 | 1535 (10); +0/0/0 -3/3/3; 8 | 0 |
    | 3072x4080 | blue | base 1/1 | 783360 | 0 | 0 | 0 | 657 (17); +2/0/3 -2/2/3; 21 | 6596 (701); +3/1/12 -4/3/7; 21 | 0 |
    | 3072x4096 | red | base 1/2 | 786432 | 952; +2/2/2 -1/1/1; 21 | 5865 (137); +3/4/4 -7/1/3; 21 | 0 | 481 (41); +3/1/5 -3/2/4; 19 | 4755 (1056); +7/3/8 -7/4/8; 19 | 0 |
    | 3072x4096 | white | base 1/2 | 786432 | 0 | 439; +1/1/1 -0/0/0; 8 | 0 | 0 | 464; +0/0/0 -1/1/1; 8 | 0 |
    | 3072x4096 | black | base 1/2 | 786432 | 0 | 1343; +2/2/2 -0/0/0; 8 | 0 | 0 | 619; +0/0/0 -1/1/1; 8 | 0 |
    | 3072x4096 | blue | base 1/2 | 786432 | 568; +1/1/2 -1/1/1; 21 | 5698 (173); +3/2/4 -2/1/9; 21 | 0 | 236 (43); +2/1/4 -2/2/4; 19 | 4469 (998); +5/3/8 -5/3/9; 19 | 0 |
    | 6144x8160 | red | base 1/2 | 783360 | 0 | 2616 (3); +1/2/2 -3/0/1; 24 | 0 | 0 | 1517 (4); +1/0/1 -2/2/3; 16 | 0 |
    | 6144x8160 | red | base 1/4 | 783360 | 0 | 3212 (3); +2/2/3 -3/0/1; 24 | 0 | 0 | 898; +1/1/2 -2/1/2; 16 | 0 |
    | 6144x8160 | red | base 1/8 | 783360 | 0 | 3242 (6); +2/3/3 -3/0/1; 24 | 0 | 0 | 297; +1/1/2 -1/1/2; 15 | 0 |
    | 6144x8160 | blue | base 1/2 | 783360 | 0 | 2982 (9); +1/1/1 -1/1/4; 24 | 0 | 0 | 1497 (9); +1/0/2 -2/2/3; 16 | 0 |
    | 6144x8160 | blue | base 1/4 | 783360 | 0 | 3665 (7); +2/2/2 -0/0/4; 24 | 0 | 0 | 853 (1); +1/1/2 -1/1/3; 15 | 0 |
    | 6144x8160 | blue | base 1/8 | 783360 | 0 | 3687 (13); +2/2/3 -0/0/4; 24 | 0 | 0 | 264; +1/1/2 -1/1/2; 15 | 0 |
    | 6144x8192 | red | base 1/4 | 786432 | 0 | 3202 (2); +2/2/2 -3/0/1; 26 | 0 | 0 | 892; +1/1/2 -2/1/2; 16 | 0 |
    | 6144x8192 | blue | base 1/4 | 786432 | 0 | 3668 (5); +2/2/2 -0/0/5; 26 | 0 | 0 | 869 (2); +1/1/2 -2/1/3; 16 | 0 |
    | 3072x4080 | red | g100 export | 878190 | 0 | 0 | 0 | 6646; +0/0/1 -1/0/0; 284 | 10276; +0/0/0 -0/1/0; 179 | 0 |
    | 3072x4080 | red | f100 export | 878190 | 0 | 0 | 0 | 16658; +0/0/1 -0/0/0; 284 | 6996; +0/0/0 -1/1/1; 316 | 0 |
    | 3072x4080 | red | p100 export | 878190 | 0 | 0 | 0 | 9555; +0/0/0 -1/0/0; 249 | 1980; +0/0/0 -1/0/0; 56 | 0 |
    | 3072x4080 | red | g100 paint | 215827 | 0 | 0 | 0 | 1645; +0/0/1 -1/0/0; 282 | 2538; +0/0/0 -0/1/0; 178 | 0 |
    | 3072x4080 | red | f100 paint | 215827 | 0 | 0 | 0 | 4099; +0/0/1 -0/0/0; 282 | 1685; +0/0/0 -1/1/1; 315 | 0 |
    | 3072x4080 | red | p100 paint | 215827 | 0 | 0 | 0 | 2337; +0/0/0 -1/0/0; 248 | 459; +0/0/0 -1/0/0; 54 | 0 |
    | 3072x4080 | red | g100 region | 240828 | 0 | 0 | 0 | 387; +0/0/0 -1/0/0; 233 | 0 | 0 |
    | 3072x4080 | red | f100 region | 240828 | 0 | 0 | 0 | 0 | 3891; +0/0/0 -1/1/1; 316 | 0 |
    | 3072x4080 | red | p100 region | 240828 | 0 | 0 | 0 | 9555; +0/0/0 -1/0/0; 249 | 0 | 0 |
    | 3072x4080 | black | g100 export | 878190 | 0 | 0 | 0 | 0 | 6557; +0/0/0 -1/1/1; 100 | 0 |
    | 3072x4080 | black | p50 export | 878190 | 0 | 0 | 0 | 0 | 10400; +0/0/0 -1/1/1; 109 | 0 |
    | 3072x4080 | black | g100 paint | 215827 | 0 | 0 | 0 | 0 | 1527; +0/0/0 -1/1/1; 100 | 0 |
    | 3072x4080 | black | p50 paint | 215827 | 0 | 0 | 0 | 0 | 2495; +0/0/0 -1/1/1; 107 | 0 |
    | 3072x4080 | blue | g100 export | 878190 | 0 | 0 | 0 | 391; +0/0/0 -0/0/1; 233 | 33773; +0/0/0 -1/1/0; 274 | 0 |
    | 3072x4080 | blue | p50 export | 878190 | 0 | 0 | 0 | 0 | 18725; +0/0/0 -1/0/0; 109 | 0 |
    | 3072x4080 | blue | f100 export | 878190 | 0 | 0 | 0 | 0 | 17603; +0/0/1 -1/1/1; 316 | 0 |
    | 3072x4080 | blue | p100 export | 878190 | 0 | 0 | 0 | 9555; +0/0/0 -0/0/1; 249 | 11457; +0/0/0 -1/0/1; 245 | 0 |
    | 3072x4080 | blue | g100 paint | 215827 | 0 | 0 | 0 | 89; +0/0/0 -0/0/1; 233 | 8357; +0/0/0 -1/1/0; 273 | 0 |
    | 3072x4080 | blue | p50 paint | 215827 | 0 | 0 | 0 | 0 | 4524; +0/0/0 -1/0/0; 108 | 0 |
    | 3072x4080 | blue | f100 paint | 215827 | 0 | 0 | 0 | 0 | 4287; +0/0/1 -1/1/1; 315 | 0 |
    | 3072x4080 | blue | p100 paint | 215827 | 0 | 0 | 0 | 2337; +0/0/0 -0/0/1; 248 | 2739; +0/0/0 -1/0/1; 244 | 0 |
    | 3072x4080 | blue | g100 region | 240828 | 0 | 0 | 0 | 387; +0/0/0 -0/0/1; 233 | 23503; +0/0/0 -1/0/0; 274 | 0 |
    | 3072x4080 | blue | p50 region | 240828 | 0 | 0 | 0 | 0 | 18725; +0/0/0 -1/0/0; 109 | 0 |
    | 3072x4080 | blue | f100 region | 240828 | 0 | 0 | 0 | 0 | 14339; +0/0/0 -1/1/1; 316 | 0 |
    | 3072x4080 | blue | p100 region | 240828 | 0 | 0 | 0 | 9555; +0/0/0 -0/0/1; 249 | 9477; +0/0/0 -1/0/0; 245 | 0 |
    | 3072x4080 | red | g1 export | 878190 | 0 | 0 | 0 | 697; +0/0/1 -1/0/0; 73 | 2233; +0/0/0 -1/1/1; 75 | 0 |
    | 3072x4080 | red | f1 export | 878190 | 0 | 0 | 0 | 0 | 32; +0/0/0 -0/1/1; 6 | 0 |
    | 3072x4080 | red | g1 paint | 215827 | 0 | 0 | 0 | 170; +0/0/1 -1/0/0; 73 | 550; +0/0/0 -1/1/1; 73 | 0 |
    | 3072x4080 | red | f1 paint | 215827 | 0 | 0 | 0 | 0 | 3; +0/0/0 -0/1/1; 6 | 0 |
    | 3072x4080 | black | g1 export | 878190 | 0 | 0 | 0 | 0 | 5818; +0/0/0 -1/1/1; 67 | 0 |
    | 3072x4080 | black | p1 export | 878190 | 0 | 0 | 0 | 0 | 2451; +0/0/0 -1/1/1; 56 | 0 |
    | 3072x4080 | black | f1 export | 878190 | 0 | 0 | 0 | 0 | 3277; +0/0/0 -1/1/1; 102 | 0 |
    | 3072x4080 | black | g1 paint | 215827 | 0 | 0 | 0 | 0 | 1305; +0/0/0 -1/1/1; 67 | 0 |
    | 3072x4080 | black | p1 paint | 215827 | 0 | 0 | 0 | 0 | 553; +0/0/0 -1/1/1; 54 | 0 |
    | 3072x4080 | black | f1 paint | 215827 | 0 | 0 | 0 | 0 | 797; +0/0/0 -1/1/1; 102 | 0 |
    | 3072x4080 | blue | g1 export | 878190 | 0 | 0 | 0 | 393; +0/0/0 -0/0/1; 73 | 8082; +0/0/0 -1/1/1; 75 | 0 |
    | 3072x4080 | blue | p1 export | 878190 | 0 | 0 | 0 | 0 | 26304; +0/0/0 -1/1/0; 56 | 0 |
    | 3072x4080 | blue | f1 export | 878190 | 0 | 0 | 0 | 0 | 7480; +0/0/0 -1/1/1; 103 | 0 |
    | 3072x4080 | blue | g1 paint | 215827 | 0 | 0 | 0 | 104; +0/0/0 -0/0/1; 73 | 1854; +0/0/0 -1/1/1; 74 | 0 |
    | 3072x4080 | blue | p1 paint | 215827 | 0 | 0 | 0 | 0 | 6154; +0/0/0 -1/1/0; 54 | 0 |
    | 3072x4080 | blue | f1 paint | 215827 | 0 | 0 | 0 | 0 | 1781; +0/0/0 -1/1/1; 104 | 0 |
    | 3072x4096 | red | g100 export | 884452 | 865; +1/0/0 -0/0/0; 38 | 47333; +0/0/1 -0/0/0; 275 | 0 | 14528; +0/0/1 -0/0/0; 285 | 36993; +0/0/1 -0/0/0; 275 | 0 |
    | 3072x4096 | red | f1 export | 884452 | 0 | 4463; +1/1/1 -0/0/0; 143 | 0 | 0 | 1151; +0/0/1 -1/0/0; 66 | 0 |
    | 3072x4096 | red | g100 paint | 215845 | 204; +1/0/0 -0/0/0; 37 | 11627; +0/0/1 -0/0/0; 273 | 0 | 3522; +0/0/1 -0/0/0; 283 | 9090; +0/0/1 -0/0/0; 273 | 0 |
    | 3072x4096 | red | f1 paint | 215845 | 0 | 1059; +1/1/1 -0/0/0; 141 | 0 | 0 | 290; +0/0/1 -1/0/0; 66 | 0 |
    | 3072x4096 | black | g100 export | 884452 | 0 | 4293; +1/1/1 -0/0/0; 100 | 0 | 0 | 7361; +0/0/0 -1/1/1; 230 | 0 |
    | 3072x4096 | black | f1 export | 884452 | 0 | 2021; +1/1/1 -0/0/0; 130 | 0 | 0 | 1691; +0/0/0 -1/1/1; 92 | 0 |
    | 3072x4096 | black | g100 paint | 215845 | 0 | 1021; +1/1/1 -0/0/0; 99 | 0 | 0 | 1813; +0/0/0 -1/1/1; 229 | 0 |
    | 3072x4096 | black | f1 paint | 215845 | 0 | 478; +1/1/1 -0/0/0; 130 | 0 | 0 | 416; +0/0/0 -1/1/1; 91 | 0 |
    | 3072x4096 | blue | g100 export | 884452 | 865; +0/0/1 -0/0/0; 38 | 21291; +0/1/0 -0/0/0; 275 | 0 | 0 | 28229; +0/1/0 -0/1/0; 275 | 0 |
    | 3072x4096 | blue | p50 export | 884452 | 0 | 0 | 0 | 0 | 4489; +0/0/0 -0/1/0; 101 | 0 |
    | 3072x4096 | blue | f1 export | 884452 | 0 | 11293; +1/1/1 -0/0/0; 156 | 0 | 0 | 1267; +1/0/0 -0/0/1; 91 | 0 |
    | 3072x4096 | blue | g100 paint | 215845 | 204; +0/0/1 -0/0/0; 37 | 5292; +0/1/0 -0/0/0; 273 | 0 | 0 | 6986; +0/1/0 -0/1/0; 273 | 0 |
    | 3072x4096 | blue | p50 paint | 215845 | 0 | 0 | 0 | 0 | 1024; +0/0/0 -0/1/0; 98 | 0 |
    | 3072x4096 | blue | f1 paint | 215845 | 0 | 2705; +1/1/1 -0/0/0; 157 | 0 | 0 | 302; +1/0/0 -0/0/1; 90 | 0 |
    | 3072x4096 sideways | red | g100 paint | 215845 | 0 | not run | not run | 3522; +0/0/1 -0/0/0; 283 | not run | not run |
    | 3072x4096 sideways | red | g100 export | 884452 | 0 | not run | not run | 14528; +0/0/1 -0/0/0; 285 | not run | not run |
    | 3072x4096 sideways | red | g100 region | 242531 | 0 | not run | not run | 8219; +0/0/1 -0/0/0; 251 | not run | not run |
    | 6144x8160 | red | f1 export | 3547632 | 0 | 840; +1/1/1 -0/0/0; 168 | 0 | 0 | 0 | 0 |
    | 6144x8160 | red | f1 paint | 215691 | 0 | 55; +1/1/1 -0/0/0; 166 | 0 | 0 | 0 | 0 |
    | 6144x8160 | blue | g100 export | 3547632 | 0 | 50479; +1/0/0 -0/0/0; 535 | 0 | 0 | 0 | 0 |
    | 6144x8160 | blue | f1 export | 3547632 | 0 | 36818; +1/1/1 -0/0/0; 224 | 0 | 0 | 0 | 0 |
    | 6144x8160 | blue | g100 paint | 215691 | 0 | 3120; +1/0/0 -0/0/0; 533 | 0 | 0 | 0 | 0 |
    | 6144x8160 | blue | f1 paint | 215691 | 0 | 2179; +1/1/1 -0/0/0; 221 | 0 | 0 | 0 | 0 |
    | 6144x8160 | red | f1 paint (1/4) | 215691 | 0 | 55; +1/1/1 -0/0/0; 166 | 0 | 0 | 0 | 0 |
    | 6144x8160 | red | f1 paint (1/8) | 215691 | 0 | 55; +1/1/1 -0/0/0; 166 | 0 | 0 | 0 | 0 |

    Rows with 0 px different, against both pages:

    | Page | Way | Growths | Hidden |
    |---|---|---|---|
    | 6144x8160 | base 1/2 | all three growths | white, black |
    | 6144x8160 | base 1/4 | all three growths | white, black |
    | 6144x8160 | base 1/8 | all three growths | white, black |
    | 6144x8192 | base 1/4 | all three growths | white, black |
    | 3072x4080 | p50 export | all three growths | red, white |
    | 3072x4080 | p50 paint | all three growths | red, white |
    | 3072x4080 | p50 region | all three growths | red, white, black |
    | 3072x4080 | g100 export | all three growths | white |
    | 3072x4080 | f100 export | all three growths | white, black |
    | 3072x4080 | p100 export | all three growths | white, black |
    | 3072x4080 | g100 paint | all three growths | white |
    | 3072x4080 | f100 paint | all three growths | white, black |
    | 3072x4080 | p100 paint | all three growths | white, black |
    | 3072x4080 | g100 region | all three growths | white, black |
    | 3072x4080 | f100 region | all three growths | white, black |
    | 3072x4080 | p100 region | all three growths | white, black |
    | 3072x4080 | p1 export | all three growths | red, white |
    | 3072x4080 | p1 paint | all three growths | red, white |
    | 3072x4080 | g1 export | all three growths | white |
    | 3072x4080 | f1 export | all three growths | white |
    | 3072x4080 | g1 paint | all three growths | white |
    | 3072x4080 | f1 paint | all three growths | white |
    | 3072x4096 | p50 export | all three growths | red, white, black |
    | 3072x4096 | p50 paint | all three growths | red, white, black |
    | 3072x4096 | g100 export | all three growths | white |
    | 3072x4096 | f1 export | all three growths | white |
    | 3072x4096 | g100 paint | all three growths | white |
    | 3072x4096 | f1 paint | all three growths | white |
    | 3072x4096 sideways | p50 paint | not all three growths | red, white, black, blue |
    | 3072x4096 sideways | f1 paint | not all three growths | red, white, black, blue |
    | 3072x4096 sideways | p50 export | not all three growths | red, white, black, blue |
    | 3072x4096 sideways | f1 export | not all three growths | red, white, black, blue |
    | 3072x4096 sideways | p50 region | not all three growths | red, white, black, blue |
    | 3072x4096 sideways | f1 region | not all three growths | red, white, black, blue |
    | 3072x4096 sideways | g100 paint | not all three growths | white, black, blue |
    | 3072x4096 sideways | g100 export | not all three growths | white, black, blue |
    | 3072x4096 sideways | g100 region | not all three growths | white, black, blue |
    | 6144x8160 | g100 export | all three growths | red, white, black |
    | 6144x8160 | p50 export | all three growths | red, white, black, blue |
    | 6144x8160 | g100 paint | all three growths | red, white, black |
    | 6144x8160 | p50 paint | all three growths | red, white, black, blue |
    | 6144x8160 | f1 export | all three growths | white, black |
    | 6144x8160 | f1 paint | all three growths | white, black |
    | 6144x8160 | f100 region | not all three growths | red, white |
    | 6144x8160 | p100 region | not all three growths | red, white |
    | 6144x8160 | f100 paint | not all three growths | red, white |
    | 6144x8160 | p100 paint | not all three growths | red, white |
    | 6144x8160 | f100 export | not all three growths | red, white |
    | 6144x8160 | p100 export | not all three growths | red, white |
    | 6144x8160 | g100 region | not all three growths | blue, black |
    | 6144x8160 | p50 region | not all three growths | blue, black |
    | 6144x8160 | f1 region | not all three growths | blue, black |
    | 6144x8160 sideways | p50 paint | not all three growths | red, white |
    | 6144x8160 sideways | f1 paint | not all three growths | red, white |
    | 6144x8160 sideways | p50 region | not all three growths | red, white |
    | 6144x8160 sideways | f1 region | not all three growths | red, white |
    | 6144x8160 sideways | p50 export | not all three growths | red, white |
    | 6144x8160 sideways | f1 export | not all three growths | red, white |
    | 6144x8160 | p50 paint (1/4) | all three growths | red, white |
    | 6144x8160 | f1 paint (1/4) | all three growths | white |
    | 6144x8160 | p50 paint (1/8) | all three growths | red, white |
    | 6144x8160 | f1 paint (1/8) | all three growths | white |

    218 rows, 1124 comparisons

  - Exports are PNG at every size (3 to 4 s for three at 12 MP, about 9.5 s at 50 MP). Not run: growth 0 and 4 on the sideways pages and on the region, Frosted 100 and Pixelate 100 rows of 6144 x 8160; there Frosted 100 and Pixelate 100 and the sideways page with black or blue hidden; a JPEG export (the argument is there, never used); areas on the 6144 x 8192 page (its base only); a page of 16,384 px.
  - `CoverPaintTest.leakAgainst` now counts a difference of more than the margin either way and prints both directions. The 4,000 px paint row passes with it: 2 to 4 px differ, none darker, the most lighter by 2. No fault was planted for the lighter side alone. Final: `node scripts/check-task.mjs T04 --device --on phone3`: "imaging: JVM 66/66 passed", "imaging: device 17/18 passed" and a QUALIFY line for the opt-in case, "CHECK PASS T04" (190 s; 189 before).

- [x] **M13.5 The growth at 4 and the release check, 2026-12-23, 22:27 to 22:52**, role `phone3`. Repairs: none made, none needed. Logs in `.tmp/T04/v167`.
  - Product: `SolidPaint.GROW` 2.0 to 4.0 and its comment. `SolidPaintTest`: the bases' reach 1.9 to 3.9 (and the box it samples 10 px wider to hold it). No other expectation names the growth; no threshold of an existing case changed, no row added to the gate's case.
  - **The release set on the tree** (`release-set.log`): 191 s in all, 178 s on the device. Every one of the 90 rows "0 of ... differ", then

    ```
    LEAK 0 of 90 rows differ from "seen"; took 178 s
    == check-task T04: 191 s
      imaging: JVM 66/66 passed
      imaging: device 1/1 passed
    CHECK PASS T04
    ```

  - **Seen to fail**, scratch copy:

    | Planted | Printed |
    |---|---|
    | Growth 2, the release set (`growth-2.log`) | "6 of 90 rows are not the page with nothing hidden", CHECK FAIL. All at 3072 x 4096: the painted base, red 952 of 786432 (up 2/2/2 down 1/1/1), blue 568 (up 1/1/2 down 1/1/1); Gaussian 100, red and blue each 204 of 215845 in paint and 865 of 884452 in the export, by 1 level. The other 84 rows equal, the region's and the two photograph sizes' among them |
    | No Solid in any base, the release set (`no-solids.log`) | "81 of 90 rows", CHECK FAIL: every area row. Red (Pixelate 50, export, 3072 x 4096): 245843 of 884452, up 93/0/0 down 0/157/157. White under black, the same row: up 251/251/251 down 0/0/0. The 9 painted-base rows stay equal: they call `paintedBase` themselves, and this fault is in the caller |
    | `SolidPaint.painted` paints nothing, the base rows alone (`no-solids-base.log`) | "9 of 9 rows", CHECK FAIL. 3072 x 4096: red 175132 of 786432, up 94/4/5 down 12/160/160; white 169671, up 255/255/255 down 0/0/0 |
    | Growth 2, `SolidPaintTest` | "386 wrong: CIRCLE 130.0x130.0 at 0.0, reach 3.9: level 0 has 398 px of 30000 with what is hidden, the most 47"; JVM 65/66. So the gate holds the 4 too, by arithmetic |
    | `CoverPaintTest.leakAgainst`'s lighter half: white under black on grey, 4,000 px, q92, no Solid in any base (`lighter.log`) | the row that is not exact: "page-4000-q92, Frosted 100, paint: 131700 of 131988 px off from with nothing hidden, the worst darker by 0, lighter by 203"; Pixelate 93425 of 197081, lighter by 245; Gaussian 204246 of 204439, lighter by 134. Darker by 0 in all: only the new half sees it |

  - **At 4, the rows not run before**, on the tree, against "seen" and "never" both, 0 px differ in every one: 3072 x 4096 stored sideways (red, blue, white, black; g100, p50, f1; paint, region, export; 36 rows, 86 s); 6144 x 8160 Frosted 100 and Pixelate 100 (red, white; all three ways, and the base; 61 s), its regions (blue, black; g100, p50, f1; 20 s), and sideways (red, white; p50, f1; 73 s).
  - **The untraced difference**: upright 3072 x 4096, red, Gaussian 100, export: 0 of 884452 (865 at growth 2); paint 0 (204). Sideways: 0 and 0.
  - **Memory** (`LargeCoverTest`): peak 331.9 MB of 355.6 allowed, as before.
  - **A drag frame beside a Solid**, median ms, M13.4's final / the second follow-up's / now: the blur dragged, Gaussian 1 5.7 / 5.6 / 5.7, Gaussian 50 4.1 / 4.2 / 4.2, Pixelate 1 3.8 / 3.9 / 3.8, Frosted 1 7.4 / 7.2 / 7.0, Frosted 50 6.2 / 6.6 / 6.1; the Solid dragged 12.6 / 13.1 / 13.8, 9.6 / 11.4 / 12.1, 9.9 / 10.8 / 10.7, 15.2 / 14.6 / 14.5, 13.7 / 13.3 / 13.3; four Frosted 1 beside a large Solid 29.6 / 30.3 / 30.0. Within what runs at growth 2 differ by among themselves (M13.4's follow-up had 15.5, 14.6, 11.6, 16.3, 14.3): no measurable change.
  - Final (`final.log`): `node scripts/check-task.mjs T04 --device --on phone3`: "imaging: JVM 66/66 passed", "imaging: device 17/18 passed", "QUALIFY skipped: ...SolidLeakLargeJpegTest#nothingFromUnderASolidComesOutBesideItOnLargeJpegs (... run only on request (--arg pb.leak=1))", "CHECK PASS T04" (189 s; 190 before). Afterwards only `SolidPaint.GROW`'s comment was reworded; `check-task T04` without a device passed on it. Lease released.

- [x] **M13.6 Three gaps closed by rows, 2026-12-24, 00:26 to 00:53**, role `phone3`. Repairs: none made. Nothing under `imaging/src/main` changed. Scripts and logs in `.tmp/T04/v168`.
  - The probed points first, in the JVM (`TwiceProbeTest`, scratch copy only): "54952 px and 280 points: wound twice, contains = true", the turns counted by the angle swept, not by `CoverGeometry`.
  - `coveredMeansCovered`, 6 rows. As built: Solid, 0 of 54952 px off its colour by paint, region and PNG; Gaussian 50 on the stripes, worst 3 (limit 8) by PNG, region and screen.
  - `nothingFromUnderASolidComesOutBesideIt`, 4 pages of 9 rows (three effects, three ways): stored with orientation 2, 5 and 6, and flipped and turned. As built: 0 px darker and 0 not white in all 36, 21393 to 86418 px a row.
  - **Seen to fail**, scratch copy, the outside agent's own replacements, `CoverPaintTest` (4/5 passed, CHECK FAIL each time):

    | Planted | Printed |
    |---|---|
    | 1, even-odd (`fault-1.log`) | all 6 new rows: "a loop drawn twice, Solid, paint: 54952 of 54952 px wound twice are not its colour", region and PNG the same; "a loop drawn twice, PNG: the stripes show through their blur, 100 off", region 100, screen 79 |
    | 6b, stored orientation ignored (`fault-6b.log`) | all 27 rows of orientation 2, 5 and 6: "stored with orientation 6, Frosted, PNG: 21599 of 86417 px darker than its colour, the worst by 220; 27458 not white"; Pixelate 10903, Gaussian 24873. The flipped and turned rows stay at 0 |
    | 6c, the document's flip and turn applied, in the key (`fault-6c.log`) | all 9 rows of the flipped and turned document: "Frosted, PNG: 21555 of 86418 px darker than its colour, the worst by 220; 27459 not white"; Pixelate 10904, Gaussian 23892. The stored rows stay at 0 |

  - The Solid was first at (880, 200), which is on the page's anti-diagonal; moved to (1020, 300), clear of its seven turned and mirrored places (worked out by `edit3.mjs`), and 6b, 6c and the final check run again: the figures above are the second ones. Fault 1 was not run again: its rows did not change.
  - The older 189 rows beside a Solid look at the same px as before `beside` moved to the output's frame, with the same verdicts.
  - Final (`final.log`), on the tree: "imaging: JVM 66/66 passed", "imaging: device 17/18 passed", the release check's QUALIFY line, "CHECK PASS T04", 202 s in all (199 before the Solid was moved; M13.5: 189; the outside agent's unplanted runs: 222 and 205). The turned pages took TURNED s by the case's own clock; the loop rows are not timed apart. The release set was not run.

- [x] **M13.7 Review round 1, 2026-12-24, 01:49 to 02:12**, role `phone`. Findings 1 and 2 confirmed, their one repair failed and was taken back (repaired by the second, below). Finding 13 confirmed and repaired. Failed repairs: finding 1, one; finding 2, one (the same run). Scripts and logs in `.tmp/T04/v169`.
  - **On the tree as it was** (`before.log`): "device 2/5 passed", CHECK FAIL.
    - Finding 1: 33 of 36 rows failed, over a white page. The reviewer's pair to 513 px: "331 of 13158 px inside show the page, the worst 127" by paint, region and PNG (their arithmetic said about 16). Turned 20 degrees: 212 px, worst 139; black and red, 203, worst 139. At 2,048 px (scale 1), turned: 491, worst 122; with half a px of overlap, turned, 837, worst 139. Only the upright pair with 2 px of overlap at scale 1 was exact.
    - Finding 2: the reviewer's page to 512: 72 px differ by up to 28 in the PNG and the region (255 to 227; they predicted about 225). Other pages, black to the edge under a square, a bar, a turned bar, a star and a circle, in the table.
    - Finding 13: "the tile store holds 20 tiles for 20 areas and 20 after Reset, of at most 16", and 20 after all but three were deleted.
  - **The repair of 1 and 2 as run** (`after1.log`, `attempt/attempt-and-rows.patch`): "device 3/5 passed", CHECK FAIL (`nothingFromUnderASolidComesOutBesideIt`, `coveredMeansCovered`). `coveredMeansCovered` also failed a line it had passed: PNG, 1 level off the Solid's colour near its edge, where 0 is allowed; it stopped there, so finding 1's rows never ran with the repair. `screenRegionAndFileAgree` passed, thresholds untouched. PNG rows, px that differ / worst level / farthest px outside the outline:

    | Page | Before | With the attempt | Growth asked for, output px |
    |---|---|---|---|
    | The reviewer's stripe to 512 | 72 / 28 / 0.50 | 0 | 2.0 |
    | Full size, scale 1 | 4369 / 67 / 0.63 | 4140 / 38 / 0.63 | 0 |
    | To 0.5 | 2208 / 79 / 0.63 | 1846 / 9 / 0.63 | 0.35 |
    | To 0.37 | 2078 / 80 / 1.26 | 55 / 1 / 1.26 | 1.4 |
    | To 0.2 | 1206 / 81 / 1.44 | 6 / 1 / 1.29 | 1.6 |
    | To 1.5 | 15880 / 96 / 2.64 | 390 / 1 / 2.64 | 2.3 |
    | To 0.6 by 0.35 | 1999 / 96 / 0.95 | 296 / 1 / 0.95 | 0.74 |
    | Straightened 3.3 degrees, full size | 8074 / 87 / 1.53 | 230 / 1 / 1.53 | 1.5 |
    | Straightened, to 0.37 | 2496 / 81 / 1.10 | 35 / 1 / 1.06 | 1.4 |
    | Flipped and turned, to 0.37 | 2013 / 87 / 1.10 | 36 / 1 / 1.10 | 1.4 |
    | A join, cells at 0.45 | 5671 / 105 / 1.61 | 98 / 1 / 1.56 | not worked out |
    | A join to 0.6 | 2740 / 99 / 0.99 | 180 / 1 / 0.89 | not worked out |

    A region of the whole output at scale 1 gave the PNG's figures in every one of these. The screen's paint before: up to 3.18 px outside at 1.7 times, 4.63 on the join; with the attempt at most 1 level off except at scale 1, where it is the PNG's row.
  - **Not judged, a JPEG of that page** against its own decoded px with the Solids over them, before / with the attempt: to 0.5, 5148 px, worst 69, 4.70 px outside / 4457, worst 5, 4.70 px; to 0.37, 3561, 70, 4.02 / 774, 3, 4.02; to 0.2, 1685, 75, 2.37 / 98, 1, 2.37. A growth by the filter's reach does not make a JPEG that its decoder reduces exact.
  - **Finding 13 after**: 16 after Reset, 16 after the deletions. A device row in `aTileNeverOutlivesAChangeToASolid`, not a JVM case: `CoverTiles` works on Android bitmaps, and `CoverStore` alone, which a JVM case can reach, was not at fault.
  - **The tree as left** (`final.log`): "imaging: JVM 66/66 passed", "imaging: device 17/18 passed", "CHECK PASS T04", 210 s in all (206 before). The one skipped is the release set.
  - **The release set** (`release.log`): "LEAK 0 of 90 rows differ from seen; took 183 s", "CHECK PASS T04", 197 s in all, run after the last change to `imaging/src` (a comment in the case file).

- [x] **M13.7, the second repair of findings 1 and 2, 2026-12-24, 02:13 to 02:38**, role `phone`. It reached every check in its first run; failed repairs stay at one each. Logs in `.tmp/T04/v170`.
  - `CoverPainter.drawSolid`: every Solid smooth, then every Solid in whole px, both grown by `reach`; the whole px 1/16 px more, since the canvas rounds an outline. All the smooth ones first, or the second Solid's soft edge would move the first one's px by a level.
  - **Every judged row equal to the page with nothing hidden, px for px**, the join's too: 59 rows in the gate's cases (`final.log`: finding 1's 18, finding 2's 41), 96 of finding 2's with `--arg pb.edges=1` (`extent.log`). The rows' pages are now black in exactly the px whose centres are inside. PNG, px that differ / worst level / farthest px outside, and how far past its outline a black Solid was drawn, soft edge included:

    | Page | Before | After | Growth worked out | Drawn out to, before | after |
    |---|---|---|---|---|---|
    | The reviewer's stripe to 512 | 72 / 28 / 0.50 | 0 | 2.01 | 0 | 2.50 |
    | Full size, scale 1 | 2222 / 166 / 0.01 | 0 | 0 | 0.64 | 0.64 |
    | To 0.5 | 1762 / 107 / 0.35 | 0 | 0.35 | 0.80 | 0.97 |
    | To 0.37 | 1820 / 95 / 1.16 | 0 | 1.37 | 0.73 | 2.02 |
    | To 0.2 | 1149 / 81 / 1.34 | 0 | 1.63 | 0.68 | 2.25 |
    | To 1.5 | 10828 / 171 / 1.73 | 0 | 2.25 | 0.69 | 2.92 |
    | To 0.6 by 0.35 | 1639 / 148 / 0.61 | 0 | 0.74 | 0.67 | 1.43 |
    | Straightened, full size | 6187 / 152 / 1.25 | 0 | 1.50 | 0.72 | 2.19 |
    | Straightened, to 0.37 | 2325 / 92 / 1.16 | 0 | 1.4 | 0.68 | 2.05 |
    | Flipped and turned, to 0.37 | 1858 / 92 / 1.09 | 0 | 1.37 | 0.72 | 2.01 |
    | A join, cells at 0.45 | 4925 / 114 / 1.37 | 0 | 1.67 | 0.66 | 2.33 |
    | A join to 0.6 | 2488 / 113 / 0.75 | 0 | 1.00 | 0.66 | 1.67 |

  - Finding 1, before (`before.log`): 18 of 18 rows fail, worst 139. After: 0.
  - **Printed, not judged**, a JPEG its decoder reduces, before / after: to 0.5, 5095 px, worst 107 / 3132, worst 4, 4.46 px outside; to 0.37, 3603, 94 / 663, 3, 4.00 px; to 0.2, 1648, 80 / 25, 1, 2.25 px. At 1 and 0.7, which it decodes whole: 0.
  - **Left out of the gate's case** (in `pb.edges=1`): the screen at 1.7, 0.6 and 0.3 and the two regions off the px grid, for every page but the full-size one.
  - **Seen to fail**, scratch copy `.tmp/T04/v170/tree`: the whole-px pass taken out (`planted.log`): "device 3/5 passed", CHECK FAIL; full size "2222 of 1080000 px differ (2033 inside), the worst by 166"; `coveredMeansCovered` stops at its older PNG line, 1 level off. With finding 1's rows moved ahead of that line (`planted-seams.log`): 13 of 18 fail, "837 of 222841 px inside show the page, the worst 139"; four at 513 px by 1 level, and five pass there because the growth covers the seam. The growth taken out instead (`planted-reach.log`): CHECK FAIL, the stripe "72 of 262144 px differ, the worst by 28", to 1.5 "7195 ... the worst by 171, up to 1.73 px outside"; at scale 1 those rows stay exact, as they should.
  - **Looked at** (host scene `edge`, `before-edge.png`, `after-edge.png`, `fit-pair.png`). At fit, a 1,200 x 1,600 page at 0.46: the Solids are **about 4 to 5 screen px larger on every side**, corners and the star's tips are rounded off, the slanting edge is a hard staircase where it was soft. More than in the file, because the screen's picture is mip-mapped and the reach allows for the coarser level (4.5 px worked out). The region Preview shows at its closest, and the export's own px: the same place and size, sharp corner kept, one or two half-tone px a step where there were three or four.
  - **PF-3**, a Solid dragged beside a blur, median ms, M13.4's / before this repair, tonight / with it: Gaussian 1 12.6 / 14.2 / 14.4, Gaussian 50 9.6 / 13.1 / 12.5, Pixelate 1 9.9 / 11.2 / 11.9, Frosted 1 15.2 / 15.7 / 15.6, Frosted 50 13.7 / 14.8 / 14.7; four Frosted 1 29.6 / 32.7 / 34.1. No change that stands out from the runs' own spread.
  - **The tree as left** (`final.log`): "imaging: JVM 66/66 passed", "imaging: device 17/18 passed", "CHECK PASS T04", 221 s (210 before). BL-6 passes, thresholds untouched. The release set (`release.log`): "LEAK 0 of 90 rows differ", "CHECK PASS T04", 193 s.

- [x] **M13.7, the growth narrowed to the file, 2026-12-24, 02:40 to 03:00**, role `phone`. The orchestrator's order corrected, not a repair that failed: grown on the screen, a Solid looked 4 to 5 px larger at fit than the file covers, and the screen must never show more hidden than the file holds. Logs in `.tmp/T04/v171`.
  - `paintDoc` takes `forFile`: true from `Exporter` alone, which paints once and searches sizes on that bitmap; false from `paint` and `renderRegion`, where `drawSolid` gets a reach of 0. Both passes stay on every path, so finding 1 holds on all three.
  - Rows. Judged and exact: finding 1's 18; finding 2's PNG for all 12 pages. Finding 2's by paint and region are printed. New and judged, black Solids on each white page: on the screen and in a region drawn at most 1.25 of their px past the outline (1 at first, below), and on the file's own px grid no px that the file does not cover as much (touched there, touched in the file; whole there, whole in the file).
  - **Drawn out to**, px past the outline (source px), the soft edge included, on the file's grid; no px was more covered on the screen or in a region than in the file on any page:

    | Page | Screen and region (the same) | File |
    |---|---|---|
    | The stripe to 512 | 0.00 (0.00) | 2.50 (21.09) |
    | Full size | 0.64 (0.64) | 0.64 (0.64) |
    | To 0.5 | 0.80 (1.60) | 0.97 (1.94) |
    | To 0.37 | 0.73 (1.97) | 2.02 (5.45) |
    | To 0.2 | 0.68 (3.42) | 2.25 (11.25) |
    | To 1.5 | 0.69 (0.46) | 2.92 (1.95) |
    | To 0.6 by 0.35 | 0.67 (1.47) | 1.43 (3.13) |
    | Straightened | 0.72 (0.72) | 2.19 (2.19) |
    | Straightened, to 0.37 | 0.68 (1.82) | 2.05 (5.54) |
    | Flipped and turned, to 0.37 | 0.72 (1.94) | 2.01 (5.43) |
    | A join | 0.66 (0.66) | 2.33 (2.33) |
    | A join to 0.6 | 0.66 (1.11) | 1.67 (2.79) |

  - **A screen coarser than the file cannot meet the rule in source px**, and there it is printed, not judged: its soft edge is a px of its own wide. Full size shown at 0.3: 0.93 px, 3.09 source px, against the file's 0.64. That is a part-covered px, as before tonight, not the growth.
  - **One row fails, outside the gate** (`--arg pb.edges=1`, `edges.log`): the join shown at 0.3, 1.04 px past the outline where 1 is allowed. The painter from before tonight gives the same 1.04 there (`before-tonight.log`): it is the smooth edge as it always was, not the growth. Left failing then; the limit was moved by the orchestrator's order, next entry.
  - **Seen to fail**, scratch copy: the export's growth taken out (`planted-export.log`), CHECK FAIL: 11 of the 12 PNG rows, the stripe "72 of 262144 px differ, the worst by 28", to 1.5 "7195 of 2430000 px differ, the worst by 171" (full size, drawn px for px, needs none). The growth put back on every path (`planted-everywhere.log`), CHECK FAIL: to 0.37 "paint at 1.0: 4.33 px past its outline (11.71 source px); the file 2.02 (5.45 source px); 5844 px more covered than in the file".
  - **Looked at** (`now-edge.png`, `fit-pair.png`, against `.tmp/T04/v170/before-edge.png`): at fit the Solids are where and as large as before tonight, corners and star tips sharp again; a slanting edge steps a little harder, its half-tones one or two px long instead of three or four. The scale-1 region and the export look alike.
  - **The tree as left** (`final.log`): "imaging: JVM 66/66 passed", "imaging: device 17/18 passed", "CHECK PASS T04", 232 s (221 before: the new row). `screenRegionAndFileAgree` passes untouched; its region against file now reads mean 0.25 and 0.42 on the two straightened pages (0.00 before; 1.0 allowed), p95 0. The release set (`release.log`): "LEAK 0 of 90 rows differ", "CHECK PASS T04", 195 s.

- [x] **M13.7, the new row's limit, 2026-12-24, 03:00 to 03:07**, role `phone`. By the orchestrator's order the 1 px, a guess made before any figure, is 1.25 px on every row that uses it: between 1.04 (the painter from before tonight, a join shown at 0.3) and 4.33 (the growth on every path, the page to 0.37). Nothing else changed; no product file. Logs in `.tmp/T04/v172`. With `--arg pb.edges=1`: 96 judged rows (84 of the new kind, 12 PNG), "imaging: device 1/1 passed", "CHECK PASS T04". The full run: "imaging: JVM 66/66 passed", "imaging: device 17/18 passed", "CHECK PASS T04", 230 s.

- [x] **M13.7, the growth taken out, 2026-12-24, 03:28 to 03:55**, role `phone`. Findings 1 and 13 repaired; **finding 2 a known limit, not repaired**. Logs in `.tmp/T04/v173`.
  - **Why it was taken out.** The confirmation round, reading the source, found new defects in it: a join's farthest cell set the growth of every Solid (a 64 px picture beside a 2,048 px one: about 48 px, over a neighbouring Solid too); the stroke that carried it painted a line where an outline retraces itself; and the whole-px pass on the screen could close a real gap between two Solids seen from afar. Two tries and new defects: reconsidered, not patched a third time.
  - **The product against `9dc7212`**: `CoverPainter.drawSolid` (for a file, a second plain fill of every Solid in whole px, after the smooth ones), the `forFile` argument through `AndroidImaging` and `Exporter`, and `CoverTiles`' trim. `Bitmaps.kt`, `Sources.kt` and `RegionDecode.kt` are byte for byte that commit's.
  - **How near an edge the whole px can miss** (`measure.log`): px whose centre is inside but which the fill left out lay at most 0.0011 px in on the seam rows' squares and 0.0208 px on the other shapes. Such a px keeps its smooth edge, so it can hold up to about half of what is hidden there `[I]`: 0 to 35 of them a page. The rows judge centres more than 1/32 px in.
  - **Judged in the gate**: finding 1's 6 rows for the PNG, each px exactly one of the Solids' colours; the direction rows, 29, which now compare how dark each px is (more than 3 levels darker on the screen than in the file is "more covered"). Printed: finding 1's 12 rows by paint and region (unrepaired there, 212 to 1,074 px, worst 139: less covered than the file, never more), and finding 2's for the stripe and the page to 0.37. The rest of finding 2 only with `--arg pb.edges=1` (84 direction rows judged there; passed).
  - **Finding 2 as it stands**, PNG, px that differ / worst level / farthest px outside:

    | Page | Before any repair | Now |
    |---|---|---|
    | The reviewer's stripe to 512 | 72 / 28 / 0.50 | 72 / 28 / 0.50 |
    | Full size, scale 1 | 2222 / 166 / 0.01 | 0 |
    | To 0.5 | 1762 / 107 / 0.35 | 575 / 96 / 0.35 |
    | To 0.37 | 1820 / 95 / 1.16 | 995 / 95 / 1.16 |
    | To 0.2 | 1149 / 81 / 1.34 | 739 / 80 / 1.34 |
    | To 1.5 | 10828 / 171 / 1.73 | 7482 / 171 / 1.73 |
    | To 0.6 by 0.35 | 1639 / 148 / 0.61 | 463 / 124 / 0.61 |
    | Straightened, full size | 6187 / 152 / 1.25 | 3093 / 152 / 1.25 |
    | Straightened, to 0.37 | 2325 / 92 / 1.16 | 1210 / 92 / 1.16 |
    | Flipped and turned, to 0.37 | 1858 / 92 / 1.09 | 1069 / 90 / 1.09 |
    | A join, cells at 0.45 | 4925 / 114 / 1.37 | 2736 / 114 / 1.37 |
    | A join to 0.6 | 2488 / 113 / 0.75 | 1222 / 99 / 0.75 |

    Fewer px than before any repair, because the whole-px fill clears those inside the outline; outside it nothing is changed, to the same distance. A picture saved at its own size, not straightened, has none.
  - **Seen to fail**, scratch copy: the file's whole-px fill taken out (`planted-none.log`), "device 4/5 passed", CHECK FAIL: all 6 PNG seam rows, "819 of 222823 px inside are not a Solid's colour, the worst 128 off", "331 of 13158 ... the worst 127 off". The same fill given to the screen and the region too (`planted-screen.log`, every scale): **"device 5/5 passed", CHECK PASS. No check here holds that mistake**: the direction rows compare px for px at the file's own scale, where both would then draw the same, and at other scales they judge only the distance past the outline, which a whole-px fill does not move.
  - **Looked at** (`edge.png`, `fit-pair.png`): the screen at fit is as before tonight, place, size and soft edge; so is the region. The export's edge has the same corner and place, its steps a little harder, one or two half-tone px where the region has three or four.
  - **The tree as left** (`final.log`): "imaging: JVM 66/66 passed", "imaging: device 17/18 passed", "CHECK PASS T04", 237 s (210 before M13.7), and again on the final text, a comment re-wrapped (`final2.log`), 230 s. The release set (`release.log`): "LEAK 0 of 90 rows differ", "CHECK PASS T04", 198 s.

- [x] **M13.7, long edges measured, 2026-12-24, 04:11 to 04:25**, role `phone`. A measurement: nothing under `imaging/src/main` changed. The reserve round predicted that the whole-px fill of a saved file can miss a px 0.05 px inside two Solids with long, nearly parallel edges. **It does.** Logs in `.tmp/T04/v174`.
  - Its case: two black freehand Solids on a white 3,072 x 6,000 page, saved as PNG at that size. Px (2009, 5590), 0.0526 px inside both, is (71,71,71) where it should be black. Over the seam, every px whose centre is inside either:

    | The pair | Px not black | More than 1/32 px in | Worst level | Deepest |
    |---|---|---|---|---|
    | Edges 5,800 px long, nearly upright | 390 of 179,510 | 140 | 143 | 0.0750 px |
    | 2,900 px long, nearly upright | 84 of 89,755 | 3 | 143 | 0.0362 px |
    | 5,800 px long, turned a quarter, nearly level | 0 of 179,510 | 0 | 0 | none |

    The same place on the shorter edges, 0.0534 px inside both, is black. So the miss grows with the length of a nearly upright edge.
  - The row is in `coveredMeansCovered`, the long pair in the gate and the other two with `--arg pb.edges=1`. It does not meet the squares' limit of 1/32 px, which was not moved: the row is judged on nothing deeper than 0.25 px showing the page.
  - The comment on `CoverPainter.drawSolid` ("inside by more than about 0.02 px") and the 0.0208 px of the entry above are what the shorter shapes gave, too small for an edge like this; the comment was left, the product being closed.
  - `final.log`: "imaging: JVM 66/66 passed", "imaging: device 17/18 passed", "CHECK PASS T04", 248 s (230 before). The two opt-in variants passed in `measure.log`, whose code differs only in a comment and in running all three. The release set was not rerun: no product file changed.

## 9. Surprises and discoveries

- **A join whose cells are large JPEGs may need more than 4** `[I]`, not tried: a cell the decoder reduces can bring a colour block of up to 4 base px, and the join's two filtered draws reach up to 1 px further each. By what one file showed it would be a level or two of the hidden colour at most, and only just past the growth. (M13.5)
- **A 3072 x 4080 photograph is not reduced by the decoder**: 2048 / 4080 is just over a half, so the sample is 1 and the app does all the halving. The growth is tightest at a long side of exactly 4,096 px (3072 x 4096): there the decoder halves and a base px is 4 source px, so 2 of them are 8, less than the 16 px a colour block covers. At 6144 x 8160 a base px is 8, so 2 are 16. `[O]` for the reductions, `[I]` for the reason. (M13.4 second follow-up)
- **An area's own anti-aliased edge shows the page under it**: near a Solid that px carries the file's own trace (up to 3 levels). A comparison of areas has to leave it out. `[O]`

- **A small JPEG's blocks do not carry what a Solid hides past the growth** (2026-12-23, M13.4 follow-up). Up to 2,048 px long it is decoded whole and halved by exact means, so a base px clear of the outline is made only of px the page shows beside the Solid. The block's mixing happened in the encoder: it is grey in the page itself (down to 161 of 255 here), there without any blur. Only a decode at a half or less mixes px in the app. `[O]` for the counts, `[I]` for the reason.
- **M13.4's "before" figures belong to an earlier scene** (the black 3 px inside the edge; 0.7 px since). The same fault on the scene as committed gives slightly more: a file, Frosted, 25,499 / 87,315 / 104,040, worst 223, not 25,253 / 86,870 / 103,052, worst 219. `[O]`
- **At 4,000 px an export and a whole-picture region of the same document differ by 1 or 2 levels in 1 to 245 px** beside the Solids (seen with `GROW` at 0, JPEG against PNG page). So the case compares like with like: export with export, region with region. `[O]`

- **The JPEG encoder holds its own copy of the picture.** In the 64 MP join export the native heap stood at 249 MB with the output alone, then peaked at 428 MB during `Bitmap.compress(JPEG)`: 179 MB more, 0.73 of the output's bytes (consistent with one 3-byte-per-pixel buffer `[I]`). In the 37 MP single export the draw peak (source plus output) is higher than this, so it did not show there. At the 64 MP cap on the phone an export peaks near output x 1.75 (about 450 MB) plus one cell. `[O]`
- **An unedited 50 MP export holds two full-size bitmaps** (source and output, 190 MB each): 381 MB peak on the emulator. Within §5's rule (one source, one output); noted for T08's expectations. `[O]`
- **HEIC can be made on the emulator** with platform APIs only: `MediaCodecList.findEncoderForFormat` returns null for `video/hevc` with `COLOR_FormatYUV420Flexible`, but `c2.android.hevc.encoder` is in `codecInfos` and encodes one frame that `MediaMuxer(MUXER_OUTPUT_HEIF)` writes with the track typed `image/vnd.android.heic`; BitmapFactory decodes it. Recipe: `imaging/src/androidTest/.../HeicMaker.kt`. `testing` could adopt it for T09's HEIC clean case (orchestrator's call). Rotation stored inside a HEIC (`irot`) is still not verified. `[O]`
- **Pending MediaStore rows are invisible to a plain query on API 30 and up**: `MediaStoreFixtures.rowsWithPrefix` and `deleteWithPrefix` (testing, T00's) do not see a row left pending by a failed save, so a "no row left behind" check through them passes even when the row is left. `MediaSaverTest` counts and deletes with `QUERY_ARG_MATCH_PENDING = MATCH_INCLUDE` (and `setIncludePending` below API 30). T08's OUT-1 case should do the same. `[O]`
- **The large fixture is not representative for PNG or size**: its 37 MP PNG is 1.6 MB in 2.5 s; the phone's real photos give 30 to 67 MB in 13 to 17 s (§2.2). The phone suite measures the real thing. `[O]`
- **check-task skips the device run when a JVM test fails**, so a planted fault that a JVM test also catches is run with `device.mjs instrument` directly. `[O]`
- **A percentage resize leaves a fraction of the last output pixel unpainted, by the model's arithmetic** (2026-12-18, review R4). `Resize.compute(ByPercent(25))` (`core/geometry`) gives scale 0.25 and size round(1023 x 0.25) = 256, while `EditDoc.sourceToOutput()` (`core/model`) maps the picture by 0.25, onto 255.75 px: the saved file's last column and row are 75% painted (an opaque red PNG: alpha 0xc0 there), whatever the reduction chain does. A width or height request is exact (scale = side / base). Not this module's to change (the painter follows the frozen `sourceToOutput`); reported to the orchestrator. **Resolved** the same day by T00's R4b: `sourceToOutput` maps onto the rounded output rectangle, and the 25% export now paints its last row and column (Progress). `[O]`

- **MediaStore numbers a taken name itself on API 36, pending rows and files this app cannot see included, and never overwrites** (2026-12-18, M10): `name (1).jpg`, `name (2).jpg`, compared ignoring case; it rewrites `" * : < > ? | \` and control characters to `_` and puts `_` before a leading dot; a mismatched extension is appended to, not replaced (`x.png` as JPEG is `x.png.jpg`). The test's own `UiAutomation.executeShellCommand` can make a file in `Pictures/Photo Bench/` that the app cannot see; it splits on whitespace with no quoting, so the script uses `${IFS}` and `Photo?Bench`. `[O]`
- **Android 10 numbers the file, not necessarily the row** (read in `MediaProvider.ensureFileColumns` and `FileUtils.buildUniqueFile` at `android-10.0.0_r1`; not run): the unique name is chosen by a file-system check and written to `DATA`; whether `DISPLAY_NAME` follows was not established. `MediaStoreSaver` checks the two agree and retries otherwise; the `@Smoke` OUT-7 case asserts they agree, so `device-suite.mjs --avd api29 --smoke` will show it. `[W]`/`[I]`

- **A region at the export's scale is the export's pixels** (2026-12-18, M11): for an axis-aligned scale-1 region of a turned and straightened PNG the difference is 0 (max 1); for a scaled join cell it is up to 6 levels (p99 4), which I take to be the software canvas's bilinear weights quantised at a slightly different sample position (the map carries the region's own offset) `[I]`. A one-pixel shift gives a mean of 23. `[O]`
- **Strips alone do not bound memory** (2026-12-18, M11): at a scale between 0.5 and 1 there is no halving, so the whole needed part is one decode; Preview's whole picture at MAX_SIDE (scale 0.58 on a 50 MP picture) would decode all 50 MP at sample 1. Hence the bands of the result. `[O]` (from the plan, then the measurement: 16 bands, at most 6.0 MP at once)

- **A see-through picture shows through its own blur** (2026-12-23, M13): the average of see-through pixels is see-through, so a tile drawn over the picture leaves the original visible under it (planted: 122 levels off). It has to take the picture's place; a JPEG's white then goes under everything after the painting. The design did not mention it. `[O]`
- **`Bitmap.getPixels` converts to sRGB**, which would clip a Display P3 picture's tile. The tiles read and write the bitmap's own bytes (`copyPixelsToBuffer` and back, into a bitmap of the same colour space). `[M]` for the clipping; the P3 colour inside and outside an area was checked equal. `[O]`
- **A join's preview has any scale**, a file's only powers of two: with a 2,400 px screen preview and the export's 2,048 px one, halving alone gave bases of 600 and 1,024 px and pixelate blocks up to 25 levels apart. A join's base is therefore brought to exactly 1,024 px. `[O]`
- **`renderRegion` must not add a resumption on the caller's dispatcher**: `RenderRegionTest`'s cancellation case counts them. `[O]`

- **`Paint()` is anti-aliased by default from Android 12 (API 31)** `[W: the platform's own source, Paint.java, 36.1]`, and not on Android 10: a draw in whole px needs `isAntiAlias = false` said outright. M13.7's repair relied on the bare constructor for its whole-px pass, so on the device that pass was smooth: `[I]`, from the source and from what was left at scale 1 (67 levels to 38). The page of its rows was drawn with a bare `Paint()` too, so its hidden black spills a part of a px past the outline, and those rows ask a little more than the finding does. The reviewer's stripe, whole px by its coordinates, came out exact on all 8 rows. (M13.7)
- **A smooth draw of a colour over px that already hold that colour can move them by a level** `[I]` (the PNG line of `coveredMeansCovered`, 1 where it was 0). So the whole-px draw has to come after the smooth one, not before it as the review suggested. The second repair does so, and the line reads 0 again. (M13.7)

## 10. Decision log

All numbers are starting values the executor may move with an entry here.

- 2026-12-17. Sessions live in `noBackupFilesDir/sessions/<id>/`, not the cache folder. Why: the system may clear the cache while the app is in the background, which would break PL-4's restore after process death; `noBackupFilesDir` is never cleared by the system and never backed up (D-22). The 7-day clean-up is ours. This moved D-14's folder, not its idea; `architecture.md` D-14 and §3.3 now say the same.
- 2026-12-17. PNG and WebP are decoded at full size and reduced by halvings; above 100 MP a non-JPEG is sampled to fit, a named limit. Why: their sampled decode skips pixels `[M]` and would alias (ED-1); the checkerboard case proves it either way.
- 2026-12-17. The JPEG decoder's reduction is used up to 8 only. Why: libjpeg's DCT scaling covers 1/2, 1/4 and 1/8 `[M]`; halvings do the rest.
- 2026-12-17. BitmapFactory is the only decoder; `ImageDecoder` is not used. Why: `ImageDecoder` may apply EXIF orientation itself `[M]`, and this module applies it once, from `SourceRef.File.orientation`.
- 2026-12-17. Encodes go to a file in the cache, never a `ByteArrayOutputStream`. Why: a growing array doubles its capacity; for a 67 MB PNG that is more than the emulator's 192 MB Java heap. The contracts carry files, not byte arrays (`architecture.md` D-27, C-1 folded): the stripper goes file to file, the result is an `EncodedFile`, the saver takes a file or a stream.
- 2026-12-17. The size search measures the stripped bytes and returns that very encode. Why: those are the bytes saved; T02 guarantees an `EXPORT` strip is never longer than its input.
- 2026-12-17. Quality search: probe 100, then bisection, at most 7 encodes; scale search on the rendered full-size output at quality 80, at most 6 renders, bracket max(16 px, 1%). Why: §5's 7 encodes in about 4 s; reducing the rendered output needs no second decode and keeps marks in proportion.
- 2026-12-17. A join is drawn one cell at a time inside its prepared picture's `draw`. Why: an intermediate join bitmap at the cap is 256 MB on top of the output's 256 MB; one cell at a time keeps §5's memory rule.
- 2026-12-17. PNG progress from bytes written against a one-sixteenth band estimate, capped at 0.95. Why: `Bitmap.compress` reports nothing; a reduced copy mispredicts sizes by 7x to 12x (§2.2).
- 2026-12-17. A heavy lane for every full-size allocation. Why: §5's rule must hold across callers (an estimate in the save sheet while a preview loads elsewhere).
- 2026-12-17. Memory bound for the device cases: 1.25 x (source decode bytes + output bytes) + 32 MB above the baseline; within 32 MB of it after release and a GC. Why: the prototype's 341 MB delta is 0.96 x that sum; the margin covers encode buffers and sampling.
- 2026-12-17. The phone OUT-4 case checks the export before the stripper. Why: `imaging` has no edge to `core/meta`; it shows the stronger fact that the export carries nothing of the source by itself. The saved file with the real stripper is T10's case.
- 2026-12-17 (plan aligned with T00's contracts). The first draft's names are replaced by the contract's: `open` gives `Opened(ref, bytes)`, `Unsupported(mimeType, detected, deviceCannotDecode)`, `Unreadable(reason)`; `openInput` replaces `readOriginal`; `loadPreview` and `PictureSource.prepare(...).draw` replace `preview` and `drawInto`; one `paint(..., frame, frameToCanvas)` replaces `paint` and `paintFrame`; `ExportRequest.Quality/JpegTarget/PngTarget`, `Encoded(EncodedFile)` and `Unreachable(floorBytes, offer: Encoded?)` replace the single request, the byte result and `DownscaleOffer`; `plan` returns `OutputPlan(size, uncapped, capped)`; `Limits.capToPixels` replaces `fitUnderCap`; the test helpers are `testing`'s `NativeHeapProbe`, `RecordingStripper`, `PhonePhotos`, `@PhoneSuite`, `Fixtures.large8160x6120Jpeg()`. `ImagingFactory` stays this module's own API.
- 2026-12-17. HEIC: at most 45 minutes on making one, three routes in order; the fallback statement is in M8.
- 2026-12-17. Gate time for this module's device cases: under 120 s.

Made while executing (2026-12-17):

- **Memory bound re-set** for `LargeExportTest` and `PhonePhotosTest`: 1.25 x max(source decode + output, 1.75 x output) + 32 MB, not 1.25 x (source + output) + 32 MB. Why: the JPEG encoder's own buffer, 0.73 x the output bytes at 64 MP (Surprises); the old figure failed (c) at 427.8 MB against 396.7 MB on unchanged code, a fault in the check. §5's rule (one full-size source and one output) is unchanged and is what the new encode-time check below enforces.
- **An encode-time check added to `LargeExportTest`**: native above the baseline when the encode starts under 1.1 x output bytes + 32 MB. Why: the planted fault (source released after the encode) keeps source plus output during the encode, 332 MB, which the peak bound (447 MB) does not catch; the encode-time check does (331.7 MB against 187.2 MB).
- **(b)'s target is 10% over (a)'s bytes**, not 2,000,000. Why: the flat card is about 1 MB at quality 92, so a 2 MB target would end at an early probe and test little; 10% over makes the search separate 93 (fits) from 94 (does not). (b2), an unreachable target with its offer, and (b3), a `PngTarget`, were added inside the same case (no new case): the size-search paths on a real 37 MP output.
- **Heavy lane only for a decode at sample 1 of more than 16 MP** (`Bitmaps.needsLane`, `LANE_FREE_PX`), and for an export and a region over 16 MP. Why: a small PNG preview need not wait behind a 15 s PNG export; the rule is about full-size bitmaps.
- **PNG output carries alpha only when it can show**: the source has alpha or the output rectangle reaches outside the picture (`AndroidImaging.leavesBlank`); a JPEG output is opaque, filled white first. Why: an RGBA PNG of an opaque 50 MP photo is a third more data to encode.
- **A join's colour space from bounds decodes** (`BitmapFactory.Options.outColorSpace`): the common one, else sRGB, known before the output is allocated. A join has alpha only when its background does.
- **Region decode** by `BitmapRegionDecoder` (`newInstance(path)` from API 31, the deprecated form below), drawn upright unfiltered.
- **Names**: copies are `src-NN.<jpg|png|webp|heic>` in the session folder; session ids `s-<yyyyMMdd-HHmmss UTC>-<4 hex>`; a saved name with nothing left after sanitising is `picture`; an unknown MIME type gets `.img`. A known picture extension at the end of a wish is replaced by the MIME type's.
- **`PngTarget` with nothing fitting**: `Unreachable(floorBytes = the smallest PNG measured, else the band estimate, null)`.
- **HEIC fixture made at test time** by `HeicMaker` (640x480), not committed as an asset: route 1 worked, so no binary enters the tree.
- **Planted faults run together** (seven at once, then the HEIC one alone): each case failed with a message naming its own fault (Progress), which is what the brief asks; it saved six device runs.
- 2026-12-17 (fixes before review, F-1). **A capped join's uncapped size comes from `layout.natural`**, carried through the document's geometry and scale per axis, not from the capped size divided by `layout.scale`. Why: the cap does not scale a join's gap and border (T03 §2.1), so dividing by the content scale gives a size nobody laid out, and the save sheet disagreed with the join screen. For an edited join (a straighten, a crop) the per-axis ratio is an approximation of what the join would give uncapped, which is all the notice needs; an unedited join is exact. The arithmetic is a pure `OutputPlans` object so a JVM test covers it.

- 2026-12-18 (reserve repair, supersedes the next entry). **A halving is ceil(w/2) x ceil(h/2), an exact 2x2 mean at scale 0.5 with the edge clamped**, factors exactly 2 per halving, and `BitmapPicture` clips to its picture. Why: the dst/src scale of R4 aliased an odd-sided 1 px checkerboard (mean 95.0, spread 28.7); the exact mean keeps ED-1 on odd sides, and ceil plus the clip keeps ED-7's whole picture. Cost: at most one row and one column per halving.
- 2026-12-18 (review R4, superseded the same day). **A halving keeps floor(w/2) x floor(h/2)** and scales by dst/src. Why: floor keeps every bitmap of the chain the size it was (memory and the planned sizes unchanged) and keeps the step a reduction, never an enlargement; ceil would make an odd side's step map under 2 source px per pixel. An even side is still an exact 2x2 mean.
- 2026-12-18 (review R4). **At first the 25% case of the brief was reported, not asserted;** the asserted export was 256 px wide (scale 256/1023). Why: at 25% the uncovered quarter pixel came from the model's rounding (Surprises), outside this module and its frozen contracts. The 256/1023 export fails on the old halving and passes on the new one, which is the defect the item names. **Superseded** after T00's R4b: both steps are asserted, at the orchestrator's direction.
- 2026-12-18 (review R11). **The join preview takes the lane only when a cell needs it** (`Bitmaps.needsLane` at that cell's scale), not always. Why: a join of small cells need not wait behind a 15 s PNG export; it is the same rule `FilePictureSource` follows.

- 2026-12-18 (M10, OUT-7). **A taken name is numbered `name (1)`, `name (2)`, ..., MediaStore's own form, replacing 1.0's `name_2`.** Why: MediaStore numbers clashes it resolves that way, so a name numbered by this module and one numbered by MediaStore look alike; and T09's clean names already use `_2` for their sequence. No test outside `imaging` depended on `_2` (grep).
- 2026-12-18 (M10). **The saver keeps its own numbering although MediaStore numbers on API 36.** Why: on Android 10 the unique name is chosen for the file and may not reach `DISPLAY_NAME` (read, not run); numbering among the visible rows first makes the common case independent of that. A row whose `DISPLAY_NAME` and file name disagree is deleted and the next number tried, at most 8 times, then `SaveException`.
- 2026-12-18 (M10). **MediaStore's rewrites applied here too** (`" * : < > ? |` to `_`, `_` before a leading dot, a 200-byte cap on the base). Why: the numbering compares the name asked for with the names stored; if MediaStore rewrote it afterwards, a clash with the rewritten name would be found by MediaStore, not here. T08 refuses those characters in the field (§11.1); this is the saver's own guarantee for any caller (T09's names, a wish from elsewhere).
- 2026-12-18 (M10). **The device case's planted fault is a wrong returned name, not missing numbering.** Why: on API 36 MediaStore numbers by itself, so removing this module's numbering changes nothing a case can see there; the returned-name fault is what the hidden-file step catches. The retry on disagreement cannot be made to fire on API 36; it is exercised only where MediaStore splits the two (Android 10, if it does).

- 2026-12-18 (M11). **No scale cap inside `renderRegion`.** Why: T00's KDoc says the caller caps (Preview at 1 in OUTPUT); the decode is never finer than the source anyway (sample 1).
- 2026-12-18 (M11). **Region bitmap in the picture's colour space** (a bounds decode's for a file, the cells' common one for a join), as the export. Why: the same pixels as the export; drawing onto the screen converts.
- 2026-12-18 (M11). **Strips of at most 4 MP decoded (`STRIP_PX`), bands of at most 8 MP held (`BAND_PX`), margin 2 reduced px.** Starting values. Why: a screen region is one band (3.5 MP decoded at scale 1 on 50 MP); 8 MP is half the heavy lane's 16 MP, so no screen request takes the lane; 2 px covers the bilinear footprint and the anti-aliased edge.
- 2026-12-18 (M11). **Bands added to the plan while executing** (Surprises): each band is clipped to whole rows of the result, so each pixel is painted once by the same painter (marks included, drawn once per band and clipped); a band over budget is halved down to one row.
- 2026-12-18 (M11). **Margins of `RenderRegionTest`:** same scale mean <= 1.0 and p99 <= 8 (measured 0.00 / 0 for a file, 0.59 / 4 for a join cell); reduced mean <= 6.0 and p99 <= 20 (measured 4.90 / 12 and 2.94 / 11). The reduced margin was first 4.0 / 32 (my guess); the noise-textured card gave a mean of 4.90 on correct code, the difference between the chain's two filters (2x2 means, then a rotated bilinear draw) and a box mean of a full-size bilinear draw. Moved to 6.0 / 20 with a control in the same case: the region shifted one reduced pixel must fail them, and does (mean 8.32, 7.94). The same-scale case is the one that catches a misplacement (mean 23 for one stored pixel).
- 2026-12-18 (M11). **A source BitmapRegionDecoder cannot open falls back to `renderRegionByPainting`**, logged without a value. Why: HEIF region decoding is not verified on these devices; correct pixels with unbounded memory beat no picture. Not exercised by a case (the emulator's HEIC opens through the region decoder or was not tried: not established).

- 2026-12-18 (M12, review 7 finding 10). **Bands are cut across the longer side of what they show**, columns as well as rows. Why: a straightened result row is a diagonal of the source whose bounding box no row split can shrink.
- 2026-12-18 (M12). **A coarser sample only past max(`BAND_PX`, 4 x the uniform-scale decode), one per request (per cell for a join).** Why: it fires where one result pixel spans far more source pixels across one axis than the other (an unlocked resize), and nowhere the export's chain is built for (uniform scales, straightens, a PNG's sample 1 at any reduction), so those pixels stay the export's; one sample per request leaves no seam between bands. Such a request's pixels are coarser than the export's across its long axis: accepted, it is a picture squeezed to a sliver.
- 2026-12-18 (M12). **The fallback runs only within 16 MP decoded (`LANE_FREE_PX`), else `RegionRefused`.** Why: refusing keeps the bound for every input with no change in the callers, which already keep the base picture on a failure; 16 MP still lets a 12 MP HEIC through at actual size.
- 2026-12-18 (M12, finding 11). **The result is released in `renderRegion` itself**, the outermost frame, so every dispatcher boundary inside it is covered; after the last `withContext` returns there is no suspension before the caller has it.

- 2026-12-23 (M13.1). **A full tile on every frame of a drag; no coarse tile while the finger is down.** Why: an area a quarter of the picture across costs 0.5 to 3 ms a frame, one over the whole picture 5 to 19 ms after two changes (two channels to a multiplication; rows split over up to four threads for grids past 12,000 cells). A coarse tile would need the painter to be told that a drag is on and to be called again when it ends; without that the coarse one would stay on the screen and differ from the file (BL-6). Lost: a whole-picture frost dragged on a 120 Hz screen may miss frames; the phone's checkpoint shows it.
- 2026-12-23 (M13). **The base is at most 1,024 px long**, halved from §5's 2,048 px preview. Why: the finest grid, the frost's grain of 1/400, still has 1.28 px a cell, and the base stays small (about 4 MB; two sources kept). For a file its size depends on the source alone.
- 2026-12-23 (M13). **The store never drops a tile of the document being painted**, so past 16 tiles or 8 MB it holds that document's and no more. Why: with 17 areas a plain limit would work every tile out again on every frame. Cost: many large frosts hold about 0.5 MB each.
- 2026-12-23 (M13). **The grid covers only the part of the area over the picture**, and the tile's edge repeats past it. Why: a Bar may be eight times the picture's length; 512 cells over all of it would make its blocks coarse for nothing. The cells stay anchored at the area's centre.
- 2026-12-23 (M13). **Areas are not clipped to the picture**, as marks are not: one hanging over the edge covers what lies beside it in the TURNED frame and in blank corners. Why: what is shown selected is what is covered (§15.2).
- 2026-12-23 (M13). **The outline is filled with the tile as a shader, not the tile drawn under a clip.** Why: one anti-aliased edge for every effect and the Solid alike.
- 2026-12-23 (M13). **A tile missing at the export, or belonging to another area, is an exception, not a skipped area** (BL-7). On the screen an area is skipped only when the preview has been released, when the picture is not drawn either.
- 2026-12-23 (M13). **Opening a file forgets tiles kept under its key.** Why: a deleted copy's name can be given again in a session.
- 2026-12-23 (M13). **Margins of `CoverPaintTest`:** screen against file, mean 2.0 and p95 8 at the cells' centres (measured at most 1.57 and 7, the join's frost; a control one cell aside must fail them); a JPEG's Solid within 60 from 2 to 24 px in and 3 past that (measured 18 and 1); a PNG's exact.
- 2026-12-23 (M13.3). **The frost scatters a softened picture; sigma 0.75 of the reach.** Why: unsoftened grains keep the picture's contrast and a face reads through them. A half still hinted at the eyes at 50; three quarters did not and kept the grain. Past the brief's "a third to a half", as it allowed. `Limits`' reach is unchanged. Lost: strong grain over evenly coloured parts.
- 2026-12-23 (M13.3). **Softened on cells a whole number of times larger, read back between them.** Why: at 100 the sigma is 18 cells; on the fine grid that is a kernel of 109 taps each way on every frame of a drag. It costs at most 5 levels against a full-size blur.
- 2026-12-23 (M13.3). **The new unit case's margin is 8 levels**, first guessed 4. Why: right code measured 5, 4, 3 on random patches (the larger cells widen the blur slightly); the planted fault gives 119 and more.
- 2026-12-23 (M13.4). **A tile's key holds every Solid of the document, not those within reach.** Why: a reach worked out wrongly is the leak again; too broad only costs a rebuild. Lost: dragging a Solid rebuilds blurred tiles far from it. Fast enough on the emulator to keep.
- 2026-12-23 (M13.4). **The colour goes 2 base px past the outline** (`SolidPaint.GROW`), on top of taking every pixel the outline touches. Why: a reduced pixel can hold colour from beyond its own square (a join's two filtered draws; a JPEG decoded small). The need is arithmetic, shown in the JVM case with bases built to reach that far; on the device, with one join and a PNG, no growth passed too. Kept: it errs outward, 0.2% of a 1,024 px long side.
- 2026-12-23 (M13.4). **The painted base is a kept copy, two at most (about 4 MB each on the Java heap)**, its reductions worked out again only under the Solids. Why: a blur's drag then costs no more than before.
- 2026-12-23 (M13.4). **Beside white Solids on a white page the leak case asks for exactly white.** Why: a soft edge came to 1 or 2 levels, inside the margin of 2 that the coloured Solids' check has. A mean of equal values is that value, and as built all 18 counts were 0.
- 2026-12-23 (M13.4 follow-up). **A JPEG page's limit is the same decoded page with the Solids' colour over what they hide, px by px**, not one level for "white". Why: the ringing reaches 161 of 255 beside a Solid; one limit that low would let a leak of 90 levels pass, and pure white would report the page's own grey. The two pages are equal wherever the picture shows, so a difference can only come from underneath. Rows made by the same steps on both must be equal; the 4,000 px paint, halved by the decoder on one side and by the app on the other, has the case's margin of 2.
- 2026-12-23 (M13.4 follow-up). **JPEG pages at strength 100 only.** Why: 1 and 50 showed the same (0 as built, all failing under the fault) and cost about 90 s more of the gate.
- 2026-12-23 (M13.4 second follow-up). **Two pages to compare with, and the painted base beside the areas.** Why: the PNG page alone mixes a leak with the difference between two ways of halving, the bare JPEG alone mixes it with the file's own trace; and a strong effect averages a base px's few levels to under one. Against both, and before the averaging, each can be told.

- 2026-12-23 (M13.5). **The growth is 4 base px, not 2** (the orchestrator's decision; replaces M13.4's entry above). Why: at 3072 x 4096 two were not exactly enough and four were, and an exact rule is one a check can hold. Lost: the Solid's colour reaches a blur beside it from 2 base px further out, 0.4% of a 1,024 px long side in all.
- 2026-12-23 (M13.5). **The release check has no margin on any row.** Why: all 90 are equal at 4, though a JPEG is halved by its decoder and "seen" by the app (these pages are flat beside the Solids); the differences growth 2 leaves are of 1 and 2 levels, so any margin would hide them. "never" is not judged: it carries the file's own trace too.
- 2026-12-23 (M13.5). **The sideways page is not in the release set.** Why: at growth 2 no area row of it differed, so it holds nothing the upright one does not; 86 s more. It is two arguments away.

- 2026-12-24 (M13.6). **PNG pages with an eXIf chunk, and white Solids.** Why: a lossless white page with nothing hidden is exactly white, so the rows need no second page and no margin; the way from stored to upright is the same code for every format.
- 2026-12-24 (M13.6). **Four pages, not three.** Why: orientation 2 only mirrors, 5 mirrors and turns, 6 only turns, and each page costs about 1.3 s.

- 2026-12-24 (M13.7). **The repair of findings 1 and 2 taken back, not corrected and run again.** Why: the brief allows one repair a finding, and this one did not reach its check. What a second one would change is known (the two Surprises above, and a page drawn without anti-aliasing) and is the orchestrator's to order. The rows went with it, since they fail on the tree: `.tmp/T04/v169/attempt/`.

- 2026-12-24 (M13.7). *Withdrawn with the growth, the same night.* **The growth is a bound from above, in every direction the same, by a round-joined stroke.** Why: a filter reaches farthest across a px's corner, and one stroke covers that at any turn with no geometry of its own. Lost: about 0.4 of the reach along an upright edge, sharp corners where the picture is resampled, and on the screen the coarser mip level's reach although it may add next to nothing.

- 2026-12-24 (M13.7). **"Never more covered than the file" is judged px for px on the file's own grid**, not by a distance in source px at every zoom. Why: a coarser screen's soft edge is wider in source px whatever the painter does. Lost: nothing is asserted about a zoomed-out screen but the px limit (1.25).

## 11. Contract change requests

Version 1.6: none. `CoverGeometry`, `CoverScale` and `Limits` gave all that was needed. M13.3 needs no number moved either; two texts elsewhere now say less than is true: the KDoc of `CoverEffect.Frosted` (`Cover.kt`, "each showing the picture a fixed pseudo-random step away": the softened picture) and `architecture.md` §15.2 ("each cell takes the average of a cell a fixed pseudo-random step away") with §5's row for Frosted (add: from a copy softened by 0.75 of that distance).

M13.4 needs no contract change. Texts elsewhere that are now wrong or say less than is true, for their owners: `architecture.md` D-42 ("from a reduced copy of the whole picture": with the document's Solids painted in), D-43 ("A tile is made from the picture alone"), §5's tile row and §15.2; `AGENTS.md`, "tiles are keyed by the source and the area's whole value" (and all the Solids').

Filed at planning; T00's plan folded all five (2026-12-17). Each request's fate is at its start. None open.

- **C-1** [folded (T00 §4.2.8, §4.4.3, §4.4.4; `architecture.md` D-27) as `MetadataStripper.strip(input: File, output: File, policy): StripResult`, `ExportResult.Encoded(file: EncodedFile)` with `EncodedFile(file, format, size, quality)`, `bytes` and `delete()`, and `MediaSaver.save(file: EncodedFile, displayName)` (the MIME type is in the file) and `saveStream(displayName, mimeType, size, write)`. M1 (d) still prints the Java heap peak as evidence] **Bytes on disk, not on the Java heap: `MetadataStripper`, `ExportResult.Encoded`, `MediaSaver` (T00 §4.2.6, §4.4.3, §4.4.4).** Evidence: the emulator's Java heap limit is 192 MB (prototype, `Runtime.maxMemory()`); a 50 MP PNG export is 30 to 67 MB (§2.2). T00's shapes hold every file as a `ByteArray`: the PNG export then needs its encode read back (67 MB), the stripper's input and its output (`StripResult.bytes`, another 67 MB) alive at once, and the result kept in the sheet while MediaStore writes it: about 134 MB at the peak on a 192 MB heap, before the app's own objects. Request: (a) `MetadataStripper.strip(input: java.io.File, output: java.io.File, policy): StripSummary` (format, removed kinds, kept orientation, bytes out), streaming (T02 §2.2 already streams); (b) `ExportResult.Encoded` holds an `EncodedFile` (a file in the export cache with `byteCount` and `delete()`) instead of `bytes` (T08 request 2 asks the same); (c) `MediaSaver.save(file: EncodedFile, displayName, mimeType)` and T09's `saveStream(displayName, mimeType, write)` (T09 request 5). If T00 keeps the `ByteArray` shapes, M1 (d) measures the Java heap peak of a complete 50 MP PNG export against `Runtime.maxMemory()` and reports it; above three quarters of the limit it is a PF-1 finding.
- **C-2** [folded (T00 §4.4.3, §4.2.7), on `SourceRef.File`] **`Imaging.loadPixels(ref, maxLongSide)` and `Imaging.loadRegionPixels(ref, uprightRect)`** with `Pixels(width, height, argb: IntArray, sourceSize)` (T07 request 3). T04 implements them: `loadPixels` by the reduction chain into an ARGB array, upright; `loadRegionPixels` by `BitmapRegionDecoder` on the stored rectangle that the orientation maps the upright one to, at full resolution, in the heavy lane only when the region is over 16 MP.
- **C-3** [folded (T00 §4.4.3): `plan(doc): OutputPlan(size, uncapped, capped)`, `ExportRequest.PngTarget`, `ExportProgress(phase, fraction, step, of, lastQuality, lastBytes)`; implemented as §4 says] **T08's requests 1 and 2 (`plan(doc)`, `PngTarget`, the richer `ExportProgress`).** T04 implements them as written there if T00 folds them; `plan` is `doc.outputSize()` and `Limits.fitUnderCap` (with the join's `layout.naturalSize` for a join source), the same code `export` uses.
- **C-4** [folded (T00 §4.2.4 KDoc; `SessionStore.root`, §4.4.5)] **`SourceRef.File.key` and the session root (T00 §4.2.2).** KDoc: the key is relative to the folder `SessionStore` keeps its sessions in, and `Imaging` resolves it there. Why: T00's example says "the app's session root"; T04 puts that root in `noBackupFilesDir` (§10), and T09 and T10 must not build paths themselves.
- **C-5** [folded (T00 §4.2.8): one rule, AVIF checked first; T02 calls the same function] **`PictureFormat.sniff` and AVIF (T00 §4.2.6).** T00's rule takes `mif1` and `msf1` as HEIF by the major brand; T02's (T02 M5) also reads the compatible brands and calls a file with an `avif` brand `OTHER`. One rule should be written in both places; T04 uses the contract's, and a misread AVIF ends as `Unsupported` when the bounds decode fails, so this is a consistency request, not a blocker.

## 12. Outcomes and retrospective

Done 2026-12-17. Every acceptance item of §6 ran, with the evidence in Progress: `check-task T04` (JVM 38/38, under 1 s of test time), `check-task T04 --device` (8/8, 45 s with the build), each class runnable alone with `--class`, `deps-check` OK, the source search clean, the phone-suite dry run 2/2, every device case seen to fail on its planted fault.

As built, beside §4 (additive; nothing promised was dropped): `ImagingFactory.sessionRoot(context)` and `ImagingFactory.exportCache(context)` name the two folders; `FileSessionStore(root, exportCache, log, now)` is public, so a JVM test elsewhere can use it; `AndroidImaging`, `MediaStoreSaver`, `Exporter` and `HeavyLane` are internal (reach them through `ImagingParts`). `BoxMarkPainter` and `HeicMaker` live in this module's androidTest.

Not verified, and why:
- **On the operator's phone**: nothing; `PhonePhotosTest` is the orchestrator's to run (`device-suite.mjs --phone`). The phone's export time against §5's 1.5 s, its PNG time and the real photos' gain maps are read from that run.
- **PF-1 at the cap with real photos**: the emulator's join used the flat card; the 64 MP JPEG encode's own buffer (Surprises) was measured only on the emulator.
- **HEIC**: made by the emulator's own HEVC encoder and decoded by its own decoder; a real camera HEIC, rotation stored inside a HEIC (`irot`), and a device that cannot decode HEIF (`deviceCannotDecode = true`) were not exercised. For T12's known limits: "HEIC and HEIF pictures are opened by the platform's decoder; this build tested one made on the emulator. Rotation stored inside a HEIC is not verified."
- **A non-JPEG over 100 MP** is sampled by the decoder (point sampling, may alias at large reductions): a named limit, not tested on a real file of that size. For T12.
- **Android 10 and the tablet**: the two `@Smoke` cases are for `device-suite.mjs --avd api29|tablet --smoke`, the orchestrator's; not run here.
- **Human checks of §6** (sharpness at 100%, P3 colours by eye): not done; the host's screenshots show the painting and the export agree at screen size only.

Fixes before review (2026-12-17): F-1 done (Progress). Not verified: the edited-join case of `plan` against a real uncapped layout of the same edit (there is none to compare with; the per-axis carry is a stated approximation for a straightened or cropped join); the save sheet's own screen (T08's) was not looked at here, only `plan`'s numbers against the join screen's notice.

**Version 1.1, M10 (2026-12-18).** Done: the test painter draws circles; the saver guarantees OUT-7's naming (below), proved on API 36 by a new `@Smoke` case seen to fail on a planted wrong name. What the saver guarantees, for T08 and T10: `save`/`saveStream(displayName, ...)` take the typed name with or without a suffix (a known picture suffix is replaced by the format's); never overwrite; a taken name (case ignored, by a visible row, a pending row or a file the app cannot see) is stored as `name (1).ext`, `name (2).ext`, ...; `SavedPicture.displayName` is the row's `DISPLAY_NAME` read back after publishing, equal to the file's name; characters MediaStore rewrites (`" * : < > ? |`, control characters, a leading dot) are rewritten the same way before the insert, so the returned name shows them as stored; an empty or all-refused name is `picture.ext`. Not verified: Android 10 (not running): the case is `@Smoke` for `device-suite.mjs --avd api29 --smoke`, which also checks the shell trick and whether the retry is needed; the tablet.

**Version 1.2, M11 (2026-12-18).** Done: `AndroidImaging.renderRegion` overrides the contract's default with region decodes (strips, bands, per cell for a join), drawn by the one painter; 2 device cases and 7 JVM cases, both device cases seen to fail on a planted fault. For T13, T05, T07: call `imaging.renderRegion(doc, frame, frameRect, scale)` off the main thread or from a coroutine (it is main-safe), cancel the older job when a newer request goes out, `release()` what you replace; a screen-sized request on a 50 MP picture took about 60 ms and 38 MB on the emulator. Not verified: the operator's phone (timing and memory are emulator figures); HEIF through the region decoder (no case opens a HEIC with `renderRegion`; the fallback is untested); Android 10 and the tablet (the new cases are not `@Smoke`); PNG or WebP over 100 MP (sampled by the decoder, as M3); nothing on screen, since this module has no view of the region (T13's Preview page is where it shows).

**Version 1.2 review repairs, M12 (2026-12-18).** Done: findings 10 and 11 repaired, each shown by a test that failed first (Progress). Not verified: the fallback's refusal on a device (no device here makes `BitmapRegionDecoder` refuse a file; the decision is a JVM case, the wiring read); the coarse sample's pixels on a device (no device case renders an unlocked resize); joins' per-cell coarsening (by reading; it is the file rule applied per cell); the contract's default body still discards a result on cancel until T00's repair.

**Version 1.6, M13 (2026-12-23).** Done: the areas are painted between the picture and the marks on the screen, in the export and in the region renderer, from one tile an area; 4 device cases and 7 JVM cases, eight planted faults each caught. For T15 and T10: nothing to call; put the areas in `EditDoc.covers` and paint. Not verified: the phone (frame times, the 40 to 73 ms once a source when its first area is painted); Android 10 and the tablet (the new cases are not `@Smoke` and ran on API 36 only); two threads painting at once (the store is synchronised and tiles never change; read, not run); HEIC, WebP and a source past 100 MP with areas; the region renderer's fallback with areas (no device here refuses a file); that a given strength hides a given text.

**Version 1.6, M13.3 (2026-12-23).** Done: Frosted scatters a softened picture; at 50 the drawn face and 1.5% text are no longer made out. Not verified: a photograph of a real face (the stills use a drawn one); the installed app; the phone; that a given strength hides a given thing (only Solid is sure).

**Version 1.6, M13.4 (2026-12-23).** Done: every tile is made from a copy of the base with the document's Solids painted in, so a blur beside a Solid spreads the Solid's colour and nothing it hides. Not verified: the phone (above all the frames of a Solid dragged beside blurs); a JPEG or HEIC source in the leak case (its pages are PNGs, alone and in a join); the installed app and the tool's own screen; Android 10 and the tablet. Unchanged and outside this: the Solid's own outline is anti-aliased, so the one output pixel on it is a blend with the picture.

**Version 1.6, M13.4 follow-up (2026-12-23).** The leak case now covers strengths 1, 50 and 100 and JPEG pages of 900 to 4,000 px at quality 92 and 50; no row leaks. Not verified: a real photograph; hidden colour (the hidden patch is black, so the encoder's coarser colour blocks are not tried); a JPEG over 4,096 px, where the export's and the region's own base is decoded reduced too (only paint was tried on such a decode, at 1/2, not 1/4 or 1/8); a join of JPEGs; HEIC and WebP; a JPEG stored on its side; the phone.

**Version 1.6, M13.4 second follow-up (2026-12-23).** Measured: on JPEGs of 3072 x 4080, 3072 x 4096 and 6144 x 8160 with red, blue, white or black hidden, nothing beside a Solid is more than 1 level from the page with nothing hidden, in either direction, where the file's own px beside the Solid are up to 11 levels off at 4 to 8 px (black, white) and 19 (colour). Growth 2 is not quite enough to make the 4,096 px page's base equal (2 levels at most); 4 is, everywhere tried. Whether those 2 levels are hidden colour or the two ways of halving is not separated; in the areas, where blue differs from "seen" by 1 level it equals the bare page exactly, so there it is not the hidden colour. At 6144 x 8160 every area row equals the bare page exactly even at growth 0. Not verified: a real photograph (these pages are flat, so nothing masks or adds to a trace); a page of 16,384 px (1/8 on the app's own path); other qualities than 92; 4:4:4 files; HEIC; the phone's decoder; a join of large JPEGs.

**Version 1.6, M13.5 (2026-12-23).** Done: the growth is 4 base px, and `SolidLeakLargeJpegTest` is a release check that fails at 2, and with the Solids left out in both directions. Every row run at 4 is exactly equal. Not verified: a join of large JPEGs (see Surprises); a real photograph; other qualities than 92, 4:4:4 files, HEIC; a page of 16,384 px; the phone, its decoder and its frames; the look of the slightly wider rim of the Solid's colour (no still was taken for this change).

**Version 1.6, M13.6 (2026-12-24).** Done: BL-7's cases now fail for an even-odd fill, for a stored orientation ignored and for the document's turns applied where a tile's source is painted. Not verified: orientations 3, 4, 7 and 8; a turned JPEG in these rows (they are PNG); a document of a turned file that is itself turned; the freehand loop inside a tile's source (`SolidPaint`, which `SolidPaintTest` covers with other outlines).

Retrospective: building the measurement into the real export first paid off: the first full run showed the encoder's buffer, which the prototype could not have shown (its 37 MP case peaks in the draw). Planting the faults together was quick and every message was specific; one fault (source kept through the encode) was invisible to the planned peak bound, which is why the encode-time check exists.

**Version 1.6, M13.7 (2026-12-24).** Done: finding 1 of review round 1 repaired in the saved file (a px whose centre is inside a Solid, by more than about 0.02 px, is a Solid's colour alone, also where two Solids overlap slightly; along a nearly upright edge 5,800 px long, by more than about 0.08 px); finding 13 repaired. **A known limit, finding 2:** in a picture saved at another size, straightened or joined, px up to about 1.7 px outside a Solid can hold part of what lies hard against the inside of its edge, up to 171 of 255 levels at 150% on a page made to show it; growing the Solids over them was built and taken out. A reduced JPEG reaches farther, 4.5 px. On the screen and in Preview a seam between two overlapping Solids can still show the page. **Not held by any check:** a whole-px fill given to the screen. Not shown: HEIC, a real photograph, the px of a GPU canvas.
