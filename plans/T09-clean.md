---
id: T09-clean
title: Remove metadata
status: draft        # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T00, T02, T04, T13]
owns:
  - plans/T09-clean.md
  - feature/clean/src/**
reads:
  - architecture.md
  - AGENTS.md
  - docs/BRIEF.md
  - core/model/**
  - contracts/**
  - ui/common/**
  - testing/**
  - core/meta/**
  - imaging/**
  - plans/T00-foundation.md
  - plans/T13-ui-common.md
  - plans/T02-meta.md
  - plans/T04-imaging.md
updated: 2026-12-17
---

# T09: Remove metadata

## 1. Purpose

A user can pick or share in one or several pictures, read in plain words what each carries, get cleaned copies named `_clean` in `Pictures/Photo Bench/` with the image data untouched, be offered a JPEG copy for HEIC, and share the copies on (OUT-5). The copies it writes are among the files OUT-4 is checked on.

## 2. Context and orientation

- **Module:** `feature/clean` (Android library, Compose). Package `com.highsierralabs.photobench.feature.clean`; test APK `com.highsierralabs.photobench.feature.clean.test` (T00 §4.1).
- **Done before this task starts** (`depends_on`):
  - **T00:** `core/model` (`MetaReport`, `MetaKind`, `PictureFormat`, `CleanBlocker`, `SourceRef`, `EditDoc`, `SessionCodec`, `Limits`: `HEIC_COPY_QUALITY` 95, `CLEAN_SUFFIX`), `contracts` (`Imaging`, `OpenResult`, `MediaSaver`, `SavedPicture`, `shareIntent`, `Services`), `testing` (generated pictures with fabricated metadata, GPS included; fakes; the independent `ContainerWalker` and `CleanCheck`; `HostActivity`; `PhonePhotos`), the scripts. The shapes are `plans/T00-foundation.md` §4.
  - **T13 (`ui/common`):** `PhotoBenchTheme`, `toolPlacement` (the 600 dp rule), `Formats.bytes`, `BenchIcons` (`pb_ic_*`), the `pb_*` strings (`plans/T13-ui-common.md` §4).
  - **T02 (`core/meta`):** the report ("what it carries") and the lossless stripper for JPEG, PNG and WebP, pure Kotlin, no pixel decoding (D-05), by the names of `plans/T02-meta.md` §4: `Meta.report(source: ByteSource): MetaResult<MetaReport>` and `Meta.strip(source: ByteSource, out: OutputStream, mode: StripMode.CLEAN): MetaResult<StripSummary>`, streaming, two passes, nothing written before the input is known good. This module calls `core/meta` directly (T00 D-T00-25: there is no inspector contract). The clean keeps the EXIF orientation field alone when the picture's orientation is anything other than 1 (`architecture.md` D-19, settled; `MetaReport.kept`) and drops everything after a JPEG's primary EOI, the gain map included.
  - **T04 (`imaging`):** `Imaging.open(uri, session)` (copies the URI into the flow's session folder, `noBackupFilesDir/sessions/<id>/`, D-14), `openInput(ref)`, previews, the export (used only for the HEIC JPEG copy), `MediaSaver`; `ImagingFactory` for the debug host.
- **The three ways in** are all routed by the app (T10): the home screen's "Remove metadata" button (T10 launches `services.picker.rememberLauncher(PicturePicker.NO_LIMIT, ...)`, T13's `SystemPicturePicker`, one or several), the "Remove metadata" share target (IN-3), and the editor's button for an unedited picture. This module receives a list of inputs, launches no picker and never opens the editor.
- **Terms.** *Item*: one input picture in the flow. *Lossless clean*: T02's stripper on JPEG, PNG or WebP. *JPEG copy*: the HEIC fallback, a re-encode at quality 95 through T04's export. *Copy*: the new file in `Pictures/Photo Bench/`.
- **Non-goal the app states here:** Ultra HDR gain maps are not kept, so cleaned Pixel photos are standard dynamic range (`architecture.md` §1 "Non-goals", A3). The flow says so on screen whenever an item carries a gain map.
- **Original files are never written to.** The flow reads the session copy made by `Imaging.open`; the sender's URI is opened for reading once, by T04.

## 3. Scope

- **Owns:** `feature/clean/src/**` (main, test, androidTest, the debug host), including the phone-suite test class of M4.
- **Read-only:** everything else; `feature/clean/build.gradle.kts` is T00's.
- **Non-goals:**
  - Parsing containers, the report's kinds, the strip itself (T02).
  - Copying URIs into the session, decoding, encoding, MediaStore (T04).
  - Intent handling for the share target and the picker, and the editor's button (T10).
  - Running the check on the operator's photos: `node scripts/device-suite.mjs --phone`, run by the orchestrator. This task provides the test class it runs and never touches the photos.

## 4. Interfaces

### Consumes

| From | What |
|---|---|
| `core/model` `MetaReport.kt` (T00 §4.2.8) | `MetaReport(format, kinds, orientation, colourProfile, metadataBytes, cleanable, blocker)` with its computed `kept`; `PictureFormat` (`JPEG`, `PNG`, `WEBP`, `HEIF`, `OTHER`); `MetaKind`; `CleanBlocker` |
| `core/model` `EditDoc.kt` | `EditDoc.unedited(ref)` for the HEIC JPEG copy |
| `core/model` `SessionCodec.kt` | `encodeSourceRef`/`decodeSourceRef` for the `SavedStateHandle` |
| `core/meta` (T02 §4) | `ByteSource`, `Meta.report`, `Meta.strip(..., StripMode.CLEAN)`, `MetaResult`, `StripSummary` |
| `contracts` `Imaging.kt` (T00 §4.4.3) | `open(uri, services.session): OpenResult` (`Opened(ref, bytes)`, `Unsupported(mimeType, detected, deviceCannotDecode)`, `Unreadable(reason)`), `openInput(ref): InputStream`, `loadPreview(ref, maxLongSide)`, `export(EditDoc.unedited(ref), ExportRequest.Quality(OutputFormat.JPEG, Limits.HEIC_COPY_QUALITY))` |
| `contracts` `MediaSaver.kt` (T00 §4.4.4) | `saveStream(displayName, mimeType, size: IntSize?, write: suspend (OutputStream) -> Unit): SavedPicture` (a throw inside `write` removes the row), `save(file: EncodedFile, displayName)` for the HEIC copy; never overwrites, returns the stored name |
| `contracts` `Share.kt` | `shareIntent(uris, mimeType)`, started with `context.startActivity` |
| `androidx.exifinterface` | The HEIC summary (`ExifInterface(InputStream)`) |
| `ui/common` (T13 §4) | `PhotoBenchTheme`, `toolPlacement`, `Formats.bytes`, `BenchIcons` (`Clean`, `Share`, `Check`, `Close`, `Info`), the `pb_*` strings |

### Provides (public API of `feature/clean`, for T10)

- `sealed interface CleanInput { data class FromUri(val uri: Uri) : CleanInput; data class FromSession(val ref: SourceRef.File) : CleanInput }`. `FromUri` for the picker and the share target; `FromSession` for the editor's button, whose picture is already in the session.
- `class CleanViewModel : ViewModel`, built by `CleanViewModel.factory(services: Services, inputs: List<CleanInput>)` and created with a `SavedStateHandle`. It keeps, in that handle, the opened refs (`SessionCodec.encodeSourceRef`) and each finished copy (URI, name, bytes), so rotation and process death keep the list and the results; it also exposes `val refs: StateFlow<List<SourceRef.File>>`, which T10 writes as `SessionState.clean` (the app is the one session writer, D-28); a clean that was running when the process died is not resumed (PL-4), and its item shows its report again with Clean available.
- `@Composable fun CleanScreen(viewModel: CleanViewModel, onDone: () -> Unit, modifier: Modifier = Modifier)`. `onDone` on Done or back after the flow; T10 then deletes the session folder the flow used.
- Nothing else public. The phone-suite class (M4) is in this module's androidTest source set, named in §6 for the script.

## 5. Plan of work

**M1. The engine, end to end on the emulator (riskiest).** Goal: from inputs to copies with the bytes right, streamed, one item at a time.
- `CleanEngine` (internal):
  - `prepare(input)`: `FromUri` goes through `imaging.open(uri, services.session)`; `Unsupported` and `Unreadable` become the item's state. Then the report: `Meta.report(ByteSource { imaging.openInput(ref) })` for JPEG, PNG and WebP (`ref.format`); for HEIF, a `MetaReport(format = HEIF, kinds, orientation, colourProfile, metadataBytes = 0, cleanable = false, blocker = CleanBlocker.NOT_LOSSLESS)` built from `ExifInterface` on `openInput(ref)` (location from the GPS tags, camera from make and model, dates from the date tags, thumbnail from `hasThumbnail`, software, author from artist and copyright, comments from the description and user comment, XMP from the XMP tag). The mapping sits behind a small `TagSource` interface so it is unit-tested without Android. A `Failed` report (truncated, malformed) makes the item "cannot be read".
  - `clean(item, onProgress)`: a lossless item is `mediaSaver.saveStream(cleanFileName(...), ref.mimeType, size, write = { out -> ... })`, where `write` runs `Meta.strip(ByteSource { imaging.openInput(ref) }, countingWrapper(out), StripMode.CLEAN)` (progress: bytes read over the stored size) and throws when the result is `Failed`, so `MediaSaver` removes the pending row; `size` is `ref.size` when the orientation is 1 and `null` otherwise (the stored pixels of a turned picture are not its upright size). A HEIC item whose JPEG copy was chosen goes through `imaging.export(EditDoc.unedited(ref), ExportRequest.Quality(OutputFormat.JPEG, Limits.HEIC_COPY_QUALITY))` (orientation applied on decode and the copy stripped by `imaging`'s stripper under `EXPORT`, so it opens upright and needs no orientation field), then `mediaSaver.save(encoded.file, name)`, and the encoded file is deleted.
  - On any failure the pending row is removed by `MediaSaver` (`SaveException`) and the item reports it; the next item goes on.
- `cleanFileName(displayName: String?, format, now)`: `<base>_clean.<ext>`. `<base>` is the display name without its extension, made safe as in T08's rule (letters, digits, space, `-`, `_`, `.`, `(`, `)`; others become `_`; at most 100 characters). `<ext>` keeps the original's extension when it names the same format (`jpg`, `jpeg`, `JPG` stay as they were; `png`; `webp`), otherwise the canonical one; a HEIC's JPEG copy is `.jpg`. No display name: `Photo_yyyyMMdd_HHmmss_clean.<ext>`. `MediaSaver` resolves a clash with an existing file and returns the stored name (`SavedPicture.displayName`, T00 §4.4.4).
- MIME of a copy: the input's (`image/jpeg`, `image/png`, `image/webp`); `image/jpeg` for a HEIC's copy.
- A debug host (`feature/clean/src/androidTest/kotlin/.../feature/clean/DebugHostActivity.kt`, extending `testing`'s `HostActivity`; `node scripts/device.mjs host T09 --on phone --extra key=value ...`) that runs the flow in `PhotoBenchTheme` over `testing`'s fixtures served by `FixtureUris`, with real `Services` from `ImagingFactory.create(context, FakeMarkPainter, PassThroughStripper)` and a session it creates (the stripper given to the factory is used only by the HEIC copy's export; the lossless clean is `core/meta`'s own).

Proof: on the emulator through the debug host, one `Fixtures.ultraHdrLikeJpeg()` cleans to a copy whose scan bytes equal the input's (`ContainerWalker.imageDataHash`) and which ends at the primary EOI (`ContainerWalker.walk(...).trailingBytes == 0`), checked in a scratch instrumented run; `MetaWordingTest`, `CleanFileNameTest`, `HeicReportMappingTest` pass.

**M2. The screen.** Goal: every line of OUT-5 the user reads, and the actions.
- Top: title "Remove metadata", the count ("3 pictures"). When any item carries an HDR gain map: "Ultra HDR photos come out as standard dynamic range: the HDR layer is removed with the metadata."
- One card per item: thumbnail (`loadPreview` at 96 dp's pixel size), the display name, and the report line from the wording table below; under it the item's state.
- Wording, from `MetaReport.kinds`, in this order, joined with commas, the first word capitalised, prefixed "Carries: " and ending with a full stop. The `when` over `MetaKind` has no `else`, so a kind added to `core/model` fails the compile here. Orientation is "kept" when `MetaReport.kept` holds `ORIENTATION` (any orientation other than 1 on a cleanable picture, D-19).

| Kind (`MetaKind`) | Words |
|---|---|
| `LOCATION` | location |
| `CAMERA` | camera model and settings |
| `DATES` | dates and times |
| `THUMBNAIL` | thumbnail |
| `SOFTWARE` | software used |
| `AUTHOR` | author or copyright |
| `COMMENTS` | comments or description |
| `XMP` | extra description data (XMP) |
| `IPTC` | press and caption data (IPTC) |
| `CONTENT_CREDENTIALS` | content credentials (a record of how it was made and edited) |
| `HDR_GAIN_MAP` | Ultra HDR gain map |
| `OTHER_EMBEDDED` | other embedded images |
| `ORIENTATION`, removed | orientation |
| `ORIENTATION`, kept | orientation (kept, so it opens the right way up) |
| `OTHER` | other metadata |

| Item case | Line(s) shown |
|---|---|
| Carries nothing | "Carries no metadata. The copy will be the same picture under a new name." |
| HEIC/HEIF | The "Carries: ..." line from `ExifInterface`, then "It may carry more that this app cannot list." and "HEIC cannot be cleaned without re-encoding. A JPEG copy at high quality (95) has none of it." with a checkbox "Make a JPEG copy", off until ticked |
| Unsupported type | "Not a supported picture. Supported: JPEG, PNG, WebP, HEIC." The item is skipped |
| Unreadable | "This file cannot be read. It will be skipped." |

- Item states under the line: waiting; "Cleaning" with a progress bar; "Saved as PXL_..._clean.jpg, 4.2 MB (357 KB smaller)"; "Not saved: <reason>".
- Bottom bar: "Clean 3 pictures" (counts the items that will be written: lossless ones plus ticked HEIC ones; disabled at zero); while running, Stop (finishes nothing more; the copy in progress is removed; finished copies stay); after the run, "Share 3 copies" and Done.
- Share: `context.startActivity(shareIntent(uris, mime))` with every finished copy's URI: `ACTION_SEND` for one, `ACTION_SEND_MULTIPLE` for several; MIME the common type, or `image/*` when mixed.
- Layout: the list is the main area; on a wide window (`toolPlacement(widthDp, heightDp) == BESIDE`, the 600 dp rule) the bar sits beside the list instead of under it. Icons are `ui/common`'s `BenchIcons` (`Clean`, `Share`, `Check`, `Info`); this module ships none (`architecture.md` D-24), and an icon the set lacks is a contract change request to T13.

Proof: screenshots of the debug host at phone portrait and landscape and on a wide window, in light and dark, before, during and after a clean of the mixed fixture set, opened and described in Progress.

**M3. The run, restore and edge cases.** Goal: several items, failures in the middle, rotation and process death.
- `CleanQueue` (internal, pure Kotlin over a `CleanEngine` interface): runs items in input order, one at a time; a failed item does not stop the rest; Stop cancels the current item only; a restored queue skips items already finished.
- `SavedStateHandle` holds the encoded refs (`SessionCodec.encodeSourceRef`) and the finished copies.
- The original's bytes are never opened for writing: the engine has no code path that writes to an input URI or a session copy (reviewed, and hashed in the device case).

Proof: `CleanQueueTest` passes; on the emulator, rotating during a three-item clean keeps the list, the finished results and the running item.

**M4. Acceptance, and the phone-suite class.** Goal: §6's cases, each seen to fail once on its planted fault, and the class the orchestrator's phone suite runs.
- `RealPhotosCleanTest` (androidTest, annotated with `testing`'s `@PhoneSuite` so the gate and `check-task --device` leave it out):
  - Reads the photo folder only through `testing`'s `PhonePhotos` (T00 §4.6.6), which takes the `photoDir` argument the scripts pass. When `PhonePhotos.available` is false, the test skips with `assumeTrue` and the message "photoDir not given: real-photo check skipped".
  - For each of `PhonePhotos.names()`, `PhonePhotos.copy(context, name).use { photo -> ... }` copies the file into the test's own cache as the shell user (so the test APK needs no storage permission) and deletes it on `close()`. The copy goes through the same `CleanEngine` path the flow uses (its `ByteSource` over `photo.file`) into `testing`'s `FileMediaSaver` in the test's own cache. Nothing is written to the phone's `Pictures/` or MediaStore.
  - For each file it checks: the copy's scan data equals the input's (`ContainerWalker.imageDataHash` of both); the copy ends at its primary EOI with nothing after (`ContainerWalker.walk(copy).trailingBytes == 0`); `CleanCheck.findings(copy, allowOrientation = the input's orientation is not 1)` is empty (the walker: no APP1 EXIF or XMP, no APP11, no MPF, no ISO 21496-1 APP2, no COM, no APP13; `ExifInterface`: none of the tags it knows but orientation when allowed); `ContainerWalker.hasIcc(copy)` when the input had one.
  - It prints through `TestReport.line`, per file, only `PhonePhotos.describe(name)` (file name and pixel size), the input and output byte counts and PASS or FAIL. A failure message names the file and the segment kind or tag name, never a tag's value. Each output is deleted after its check.

## 6. Validation and acceptance

- `node scripts/check-task.mjs T09` exits 0.
- `node scripts/check-task.mjs T09 --device` exits 0 on the phone AVD (it takes the shared emulator's lease and leaves out `@PhoneSuite`).
- `node scripts/check-task.mjs T09 --device --phone-suite-dry-run --arg photoDir=/data/local/tmp/photobench-t09-photos` runs `RealPhotosCleanTest` on generated fixtures pushed there (§6's table).

**JVM unit tests** (fast, outside the case count):

- `MetaWordingTest`: every kind alone; all together in order; orientation kept and removed; nothing; the HEIC lines; capitalisation and punctuation.
- `CleanFileNameTest`: `PXL_20261201_123456789.jpg` to `PXL_20261201_123456789_clean.jpg`; `.JPG` kept; `.jpeg` kept; a PNG named `.jpg` gets `.png`; HEIC to `.jpg`; no name; unsafe characters; 300 characters.
- `HeicReportMappingTest`: a fake `TagSource` with GPS, make, date and a thumbnail gives location, camera, dates, thumbnail; with no tags gives nothing.
- `CleanQueueTest`: order kept; a failure in the middle and the rest done; Stop keeps finished copies and removes the current one; a restored queue does not redo finished items.

**Device cases for OUT-5** (at most three: two in the gate on the phone AVD and one in the phone suite). All use generated pictures with fabricated metadata from `testing` (`Fixtures.ultraHdrLikeJpeg(orientation)`, `pngWithEverything()`, `webpWithEverything()`, `plainJpeg()`, `truncatedJpeg()`, `gif()`, `heic()`), delivered as content URIs by `FixtureUris.of` with names starting `pbtest_`; the files they save are also read by OUT-4's two parsers (`CleanCheck`), and their rows removed with `MediaStoreFixtures.deleteWithPrefix`.

| Case | Where | Does and reads | Planted fault that must make it fail once |
|---|---|---|---|
| `CleanFlowTest.cleansJpegPngWebpAndShares` | Phone AVD (gate) | Inputs: `Fixtures.ultraHdrLikeJpeg()` (EXIF with GPS, make, model and dates, XMP and extended XMP, APP11 JUMBF, ICC, MPF, ISO 21496-1 APP2, an EXIF thumbnail, a trailing gain-map JPEG with its own XMP and EXIF), `Fixtures.ultraHdrLikeJpeg(orientation = 6)` (stored sideways), `Fixtures.pngWithEverything()` (`eXIf`, `iTXt` XMP, `tEXt`, `zTXt`, `tIME`, `iCCP`), `Fixtures.webpWithEverything()` (`EXIF`, `XMP `, `ICCP`). Reads each card's report text on screen against the expected wording and the Ultra HDR line. Clean. For each: a MediaStore row named `pbtest_<name>_clean.<ext>`; the JPEG copies' scan data equal the inputs' (`ContainerWalker.imageDataHash`) and end at the primary EOI; the PNG and WebP copies decode to pixels equal to the inputs' decode (`SavedFiles.decode`, `PixelProbe.meanAbsDiff` 0); `CleanCheck.assertClean(copy, expectIcc = true, allowOrientation = true)` for the sideways copy, and with `allowOrientation = false` for the rest; the sources' hashes unchanged. Share: Espresso-Intents captures `ACTION_SEND_MULTIPLE` with the four URIs in `EXTRA_STREAM` and `ClipData` and the read grant; `testing`'s `ShareReceiverActivity` reads each URI and its hash equals the row's | `CleanEngine` copies the input to the output without calling the stripper |
| `CleanFlowTest.heicUnreadableUnsupportedAndEmpty` | Phone AVD (gate) | Inputs: a HEIC with EXIF (GPS, make, date) from `Fixtures.heic()`, `Fixtures.truncatedJpeg()`, `Fixtures.gif()`, `Fixtures.plainJpeg()`. Reads the screen: the HEIC card's lines and its checkbox; "cannot be read"; "Not a supported picture. Supported: ..."; "Carries no metadata". Ticks "Make a JPEG copy"; Clean. The HEIC's copy is `pbtest_<name>_clean.jpg`, starts with the JPEG SOI, decodes upright with the HEIC's dimensions (pixel probe of the fixture's marked corner), and both parsers find no metadata; the empty JPEG's copy has the same scan data; the two bad files produced no row and the others went on. `Fixtures.heic()` is null in this build (T00 D-T00-17), so the HEIC input is left out with a line `QUALIFY skipped: HEIC part (<Fixtures.heicUnavailableReason>)` printed through `TestReport.line` (not `assumeTrue`, which would skip the whole method), and the rest runs; if T04 M8 finds a recipe and `testing` adopts it, the HEIC part runs | The HEIC branch is sent to the stripper (a `.jpg` that is HEIC inside: the SOI check fails) |
| `RealPhotosCleanTest.cleansRealPhotos` | The phone, through `node scripts/device-suite.mjs --phone`, run by the orchestrator | As in M4: scan data identical, ends at the primary EOI, gain map and every metadata segment gone, ICC kept, on the operator's Ultra HDR photos | Proven on the emulator with the planted fault of the first case and a generated folder passed as `photoDir` (the executor pushes generated fixtures with `node scripts/device.mjs push --on phone --task T09 <local> /data/local/tmp/photobench-t09-photos` and runs `check-task.mjs T09 --device --phone-suite-dry-run --arg photoDir=...`, never the operator's photos) |

**What must be seen** (screenshots opened and described in Progress): the flow at phone portrait and landscape and on a wide window, in light and dark, with the mixed set before, during and after the clean; the HEIC card with its offer; the Ultra HDR line.

**Human checks:** whether the plain words read clearly to someone who does not know what EXIF is; the share from "Remove metadata" onward to a real app on the phone, a short trip as the brief wants (the operator's checklist); a cleaned Pixel photo opened in Google Photos on the phone, to see it is the same picture in standard dynamic range.

## 7. Idempotence and recovery

- Device cases delete the MediaStore rows they made (name prefix `pbtest_`) and their session copies in teardown; the next run's setup deletes leftovers with that prefix.
- `RealPhotosCleanTest` writes only into the test's own cache and deletes each output after checking it; it never deletes the photo folder (the script does).
- Never `connectedAndroidTest` or `connectedCheck`; device cases run only through `check-task.mjs T09 --device`.
- Scratch in `.tmp/T09/`. Never place an operator photo there or anywhere in the tree.

## 8. Progress

- [ ] M1 The engine, end to end on the emulator
- [ ] M2 The screen
- [ ] M3 The run, restore and edge cases
- [ ] M4 Acceptance, and the phone-suite class

Failed repairs: none

## 9. Surprises and discoveries

None yet.

## 10. Decision log

Numbers are starting values the executor may move with an entry here.

- 2026-12-17. Every input goes through `Imaging.open` into the session (D-14) before it is read. Why: a share grant ends with the task, and process death must keep the list. Cost: one temporary copy per picture, removed when the flow ends.
- 2026-12-17. A picture that carries nothing is still copied. Why: the user asked for a clean copy to send on, and the Share step treats every item alike.
- 2026-12-17. The HEIC JPEG copy is opt-in per item (a checkbox, off). Why: OUT-5 says the app "offers" it; a re-encode is a different promise from the rest of the flow.
- 2026-12-17. Items are cleaned one at a time, in input order. Why: memory (a HEIC copy decodes a full picture) and a readable progress list.
- 2026-12-17. The wording table above, in a fixed order, with no catch-all branch.
- 2026-12-17. The phone-suite class reads the photo folder through `testing`'s `PhonePhotos` (a shell-user `cat` into the test's cache) and writes nothing outside its cache. Why: the test APK holds no storage permission (PL-3 forbids one in the app, and the test APK should not add one), and writing copies of the operator's photos to `Pictures/` would put them in the gallery and its backups.
- 2026-12-17. Orientation is kept on a clean copy for every orientation other than 1. Why: `architecture.md` D-19 (the reading of OUT-5's exception); T02 implements it and `MetaReport.kept` says it.
- 2026-12-17 (plan aligned with T00's contracts and T13's plan). T02's real names (`Meta.report`, `Meta.strip` over a `ByteSource`) replace the assumed `MetaReader`/`MetaStripper`, called directly (no inspector contract); `open(uri, session)` and its three results; `saveStream(displayName, mimeType, size: IntSize?, write)` with a throw in `write` abandoning the row; `PictureFormat.OTHER` (no `UNKNOWN`); `EditDoc.unedited(ref)`; the wording table gains `IPTC` and `OTHER`, which the contract's `MetaKind` has and the first draft's table lacked (its `when` with no `else` would not compile without them); the phone-suite class reads through `PhonePhotos` and checks with `ContainerWalker` and `CleanCheck`; the view model also exposes its refs for T10 to write as `SessionState.clean`; icons are `ui/common`'s `pb_ic_*`.

## 11. Contract change requests

Filed at planning; T00's plan settled all nine (2026-12-17). Each request's fate is at its start. None open.

1. [folded (T00 §4.2.8): `PictureFormat.HEIF`, and `OTHER` in place of `UNKNOWN`; `kept` computed (orientation alone, any orientation other than 1, D-19); a public constructor] **`core/model` `MetaReport.kt`.** (a) The format enum includes `HEIF` (and `UNKNOWN`), so a HEIC is identified without being cleanable. (b) `kept: Set<MetaKind>`: the kinds a lossless clean keeps (only orientation, for a sideways-stored picture, D-07), so the wording can say "kept". (c) A public constructor, so T09 can build the HEIC report from `ExifInterface`. Why: OUT-5's report for every case without guessing.
2. [folded as `EditDoc.unedited(source)`; the size is `source.size` (T00 §4.2.4)] **`core/model`: an unedited document.** `EditDoc.unedited(source: SourceRef, sourceSize: IntSize)` (identity geometry, scale 1, no marks). Why: the HEIC copy goes through the export, and T09 should not know the crop's conventions.
3. [folded as `SessionCodec.encodeSourceRef`/`decodeSourceRef` (T00 §4.2.10)] **`core/model` `SessionCodec`: a `SourceRef` alone.** Encode and decode a single `SourceRef` to a string. Why: `SavedStateHandle` holds the flow's refs across process death.
4. [folded (T00 §4.4.3): (a) as `open(uri, session)` returning `Opened(ref, bytes)` (the name, MIME type and upright size are in `ref: SourceRef.File`), `Unsupported(mimeType, detected, deviceCannotDecode)` or `Unreadable(reason)`; (b) as `openInput(ref: SourceRef.File): InputStream`] **`contracts` `Imaging.kt`.** (a) `open(uri)` returns `Opened(ref, displayName: String?, mimeType: String, bytes: Long, width: Int, height: Int)` or a typed failure (`Unsupported(mimeType)`, `Unreadable`), the same request as T07's 5. (b) `fun openInput(ref: SourceRef): InputStream` on the stored bytes of a single-file ref. Why: the stripper reads the original bytes as a stream; the report needs the name and type.
5. [folded as `saveStream(displayName, mimeType, size: IntSize?, write)` (T00 §4.4.4)] **`contracts` `MediaSaver.kt`: a streaming save.** `suspend fun saveStream(displayName: String, mimeType: String, width: Int?, height: Int?, write: suspend (OutputStream) -> Unit): SavedPicture`, with the same never-overwrite and returned-name rule as T08's request 3, and the pending row removed if `write` throws or is cancelled. Why: a 50 MP JPEG need not be held in memory to be cleaned ("streams where avoidable").
6. [folded as `shareIntent(uris, mimeType)` (T00 §4.4.8)] **`contracts` share helper.** As T08's request 5.
7. [folded (T00 §4.3, §4.6), except the HEIC, which is declined for now: `Fixtures.heic()` returns null with `heicUnavailableReason` (no HEIC encoder without a library outside the catalog, D-T00-17; T04 M8 tries once). The rest: `Fixtures.ultraHdrLikeJpeg(orientation)`, `pngWithEverything()`, `webpWithEverything()`, `plainJpeg()`, `truncatedJpeg()`, `gif()`; `FixtureUris` with `pbtest_` names; `ContainerWalker`, `CleanCheck`; `FileMediaSaver`; `MediaStoreFixtures`; `ShareReceiverActivity`; `@PhoneSuite`, `PhonePhotos`] **`testing` fixtures and helpers.**
   - JPEG with everything, Ultra-HDR-like: EXIF (GPS, make, model, dates, software, artist), XMP and extended XMP, IPTC (APP13), COM, EXIF thumbnail, ICC, MPF, APP11 JUMBF, ISO 21496-1 APP2, a trailing gain-map JPEG with its own XMP and EXIF; orientation 1 and 6 variants; a known list of the kinds it carries.
   - PNG with `eXIf`, `iTXt` (XMP), `tEXt`, `zTXt`, `tIME`, `iCCP`; WebP (VP8X) with `EXIF`, `XMP `, `ICCP`.
   - A JPEG with no metadata; a truncated JPEG; a GIF.
   - A HEIC with EXIF (GPS, make, date) and a marked corner, by whatever means T00 can produce one (a generated or public-domain file with its source recorded), or a stated reason why none is available on an emulator.
   - All served as content URIs with display names starting `pbtest_`.
   - The independent marker and chunk walker (`architecture.md` §6, OUT-4): segment list, the primary image's scan bytes, the primary EOI offset, trailing bytes; PNG and WebP chunk lists.
   - A file-backed `MediaSaver` fake; a MediaStore helper that lists and deletes rows by prefix; a receiving `ACTION_SEND`/`ACTION_SEND_MULTIPLE` test activity that records URIs and hashes.
   - The `@PhoneSuite` annotation.
8. [folded (T00 §4.8, M8): (a) the folder goes to `/data/local/tmp/photobench-photos/` and every module's `@PhoneSuite` classes run with `-e photoDir`; (b) as asked, `@TwoPhase` left out too; (c) `device.mjs push --on <role> --task <id>`, remote paths under `/data/local/tmp/photobench-`, plus `check-task --device --phone-suite-dry-run --arg`] **`scripts`.** (a) `device-suite.mjs --phone` pushes the photo folder to a device folder (for example `/data/local/tmp/photo-bench-photos/`, readable by the shell user), runs `am instrument -e class <pkg>.RealPhotosCleanTest -e photoDir <that folder>` on the phone only, prints the test's lines, and deletes the folder afterwards, as `architecture.md` §6 requires. (b) The gate's and `check-task.mjs --device`'s instrument runs pass `-e notAnnotation <pkg>.PhoneSuite`. (c) A way for the executor to push generated fixture files to a device folder (`device.mjs push --on phone <local> <device dir>`) to prove the phone-suite class on the emulator.
9. [folded (T00 §4.1): main `:core:meta`, `:ui:common`, exifinterface, lifecycle-viewmodel-compose, lifecycle-viewmodel-savedstate; androidTest `:imaging` and `:testing-ui`, espresso-intents through `testing`] **Build (T00, `feature/clean/build.gradle.kts`):** `core/meta`, `androidx-exifinterface`, `lifecycle-viewmodel-compose` and `lifecycle-viewmodel-savedstate`, `androidx-test-espresso-intents` for androidTest, and `imaging` for androidTest and the debug host only.

## 12. Outcomes and retrospective

Not started.
