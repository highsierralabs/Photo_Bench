---
id: T09-clean
title: Remove metadata
status: done         # draft | ready | in-progress | blocked | done | abandoned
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
updated: 2026-12-19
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

**As built (2026-12-17).** As above, plus `object CleanTags` (public test tags: `CLOSE`, `HDR_NOTICE`, `LIST`, `BAR`,
`CLEAN`, `STOP`, `SHARE`, `DONE`, `item(i)`, `report(i)`, `state(i)`, `jpegCopy(i)`). `CleanViewModel.factory` needs the
`APPLICATION_KEY` creation extra only to read the display name of a picture that could not be opened (without it such a
card says "Picture N"); `viewModel(factory = ...)` in an activity supplies it. `refs` lists the refs in the order they
were opened (a picture that could not be opened has none). Back, the close button and Done all call `onDone`, after a
running clean has been stopped. `CleanScreen` draws its own background and applies `safeDrawingPadding`. The phone-suite
class is `com.highsierralabs.photobench.feature.clean.RealPhotosCleanTest`.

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

**M5. Version 1.1 (DC-01): the metadata viewer (OUT-8, `architecture.md` §11.1 "Metadata viewer" and "Privacy of the
viewer").** The operator's words: "The remove metadata tab should also have a metadata viewer option where you can view
the actual metadata that is saved in a picture. An (i) next to the pictures file name"; their choice "Every field, grouped".
- **The (i).** Each card's name row gets an `IconButton` (`BenchIcons.Info`, 48 dp target, content description "Metadata
  of <name>", tag `CleanTags.info(i)`) when the item has a session copy (`info.ref`) in JPEG, PNG, WebP or HEIF and a
  lister is bound. It stays available while a clean runs (reading never writes).
- **The lister.** A `MetadataLister?` (T00 M9 seam, D-T00-49) enters through `CleanViewModel.factory(services, inputs,
  lister = MetaLister)`: T10's existing two-argument call keeps compiling and gets the real lister (T02 landed during
  this work, commit 7c7b73d); null hides the (i). HEIF never goes to the lister: `HeicListing` reads it through
  ExifInterface.
- **Reading.** `CleanViewModel.openViewer(i)` reads the session's stored copy (`imaging.openInput(ref)` as the stream
  opener) on `Dispatchers.IO`; the state (`ViewerState`: Loading, Shown, Failed) lives only in memory. The open index is
  kept in the SavedStateHandle (an index, no value) so a recreate keeps the viewer open; nothing of the listing is stored.
- **The page.** Drawn over the clean screen, full size (the screen below hidden from semantics): Back button and the
  picture's name at the top, then a scrolling list (content at most 720 dp wide, centred on a wide window): the lines
  "This file could not be read to the end: what was read before it is shown." (`complete = false`) and, for HEIC, "Only
  what Android's own reader understands is shown. A HEIC file may carry more."; the groups of `MetaListing.groups` in
  `MetaGroup` order with readable headings, each field as label over value; XMP in monospace; "Present, not shown" with
  each block's name and size (`Formats.bytes`); "No metadata found." when the listing is empty. Back (system or button)
  closes it. Values are not selectable (selection offers Copy, which would put a value on the clipboard).
- **HEIC.** `HeicListing`: ExifInterface on the stored copy; an explicit list of tag names (not reflection) mapped to
  the groups of `MetaListing.kt`'s KDoc with readable labels and formatted values (rationals as numbers, GPS from
  `latLong`/`getAltitude` as signed decimals, a few enums by name); the thumbnail and maker note as blocks with their sizes;
  `complete = false` when ExifInterface throws while reading. Pure mapping over a small attribute interface, unit-tested.
- **Privacy.** No `Log` call anywhere in `feature/clean/src/main`; nothing from a listing reaches the SavedStateHandle, a
  session file, the clipboard or a test's output (tests name keys and groups, never values).
- **Phone suite.** `RealPhotosMetadataTest` (`@PhoneSuite`): photos through `PhonePhotos` as `RealPhotosCleanTest` does;
  `core.meta.MetaLister` and HEIC through `HeicListing`; prints per file only `PhonePhotos.describe(name)`, the format, the
  counts of fields and blocks and complete yes/no. Fails only when the lister throws or a JPEG comes back incomplete. Skips
  with a message when there is no `photoDir`.

Acceptance (M5):
- JVM: `ViewerWordingTest` (sections in `MetaGroup` order, empty groups left out, XMP monospace, block lines, empty,
  incomplete, HEIC lines), `HeicListingTest` (a fake attribute set gives each field in its group with its formatted value;
  GPS signed; nothing gives an empty listing; a throwing read gives `complete = false`).
- Device (`check-task T09 --device --on phone4`): `MetadataViewerTest.showsEveryPlantedValueAndLogsNone` (the (i) on
  `Fixtures.viewer(JPEG|PNG|WEBP)` with `FixedMetadataLister(ViewerPlanted.listing(...))` wrapped in a recorder: every
  planted value and block size on screen, headings in order, the lister read the session copy's bytes off the main thread,
  Back closes; then `logcat -d` for this process holds none of `ViewerPlanted.STRINGS`), and
  `MetadataViewerTest.heicReaderReadsEveryExifValue` (`HeicListing` over the viewer fixtures, which ExifInterface reads:
  every planted EXIF field in its group). Each seen to fail once on a planted fault.
- Phone-suite dry run on the emulator: the class skips, saying why.
- Screenshots (phone4, portrait and landscape): the clean screen with the (i) buttons; the viewer on the JPEG fixture.

**M6. Version 1.1 fixes and polish** (stranger report 2, `.tmp/RUN/v11-fix-common.md`; all polish items, P). Started
2026-12-18 09:25 by the clock.
- P [1.7] The file-name notice offers no rename control: reworded to say what the user can do (rename the copy afterwards
  in a files app, or open the picture with "Edit a picture" and save it under a new name), no control promised.
- P [1.6] Picker pictures come without names: the notice says what really happens for both ways in, in the About
  screen's words ("The file name is kept when the picture comes with one"): kept when it comes with one; a dated name
  (`Photo_<date>_<time>_clean`) when it does not. Three cases: all named, none named, mixed.
- P [2.9] Copies of one run that would share a name are numbered as the saver numbers a taken name (`name (1).ext`,
  `name (2).ext`), not `_clean_2`: `RunNamer` keeps the names it gave in the run and applies the saver's rule
  (`DisplayNames.firstFree`: ` (n)` before the extension, compared ignoring case), so every name of a run is unique
  before the saver sees it.
- P [1.9] The summary claims no more than the file holds: when the card is read, the same listing the viewer would show
  (the bound lister; ExifInterface's for HEIC) is read once more and reduced to a `MetaDetail` (flags only, no value: maker,
  model, lens, capture settings, serial numbers, maker notes, an empty XMP packet, nothing listed). The CAMERA kind's
  words come from it ("camera maker and model", "camera model, lens and settings"; "camera details" when nothing more
  is known) and an XMP packet with no content is "an empty XMP packet". The kinds themselves stay core/meta's (T02's
  report decides what is removed; the detail only words it). Nothing is needed from T02 for this.
- P The (i) on a picture that carries nothing: hidden when the listing is empty and complete (the viewer would only say
  "No metadata found."; the card already says "Carries no metadata").
- P The viewer in phone landscape and with much metadata: looked at and tidied (see Progress).

Acceptance (M6): JVM `MetaWordingTest`, `CleanFileNameTest` extended (notice cases, detail words, ` (1)` numbering);
`check-task T09 --device --on phone4` passes with `CleanFlowTest` brought up to date; before and after screenshots
opened (bare-name notice, named notice, summary vs viewer, (i) on a plain JPEG, viewer landscape).

**M7. Version 1.1 review repairs** (review round 1, `.tmp/RUN/v11-repair-common.md`; findings 1, 2, the clean-name part of
3, and the D-37 wording item from T02). Started 2026-12-18 10:12 by the clock.
- [1] No ExifInterface helper that logs values is called: not `getLatLong` (it logs both coordinates and refs with `Log.w`
  when a conversion fails, past any `runCatching`), and `getAttribute("GPSTimeStamp")` only when its raw value is three
  rationals (24 bytes; otherwise 1.4.2 logs the array). Latitude, longitude and altitude are converted here from the
  rational strings and their refs. The HEIC report (1.0's path) reads through the same guarded accessor.
- [2] The HEIC listing lists every GPS tag ExifInterface 1.4.2 exposes, each with its unit or reference folded in (speed
  km/h, mph, knots; directions true or magnetic north; destination distance km, miles, nautical miles; destination
  coordinates as the capture ones); a ref with no value is listed by itself. The report's LOCATION set gets the same tags.
- [3] A clean name's base is cut, before `_clean` is added, so that base + `_clean` + a run's numbering stays within
  imaging's `DisplayNames.MAX_BASE_BYTES` (200 UTF-8 bytes) and `MAX_BASE` (120 characters): `_clean` is never cut.
- [D-37] Waiting for T02's report: `MetaDetail` must still say "location" for a redacted GPS IFD and not "an empty XMP
  packet" for a blanked one.

**M8. D-37 on HEIC, the reserve repair** (confirmation round, `review-5.out` "## 3. Android redaction"; the second
repair of this behaviour, the last change before the release). Started 2026-12-18 10:34 by the clock.
- [1] Hidden GPS is decided on the raw value bytes (`getAttributeBytes`, which logs nothing), as core/meta decides it for
  JPEG, PNG and WebP: at least one rational-typed GPS tag with a value, and every GPS tag's value bytes zero (64 KiB
  scanned at most). The strings `getAttribute` gives cannot tell a zeroed rational (0/1 after its constructor) from a real
  0/1. The test fake derives its strings from the bytes as ExifInterface 1.4.2 does.
- [2] A non-rational tag (ASCII `GPSSatellites` "0/0") never counts: its bytes are not zero and it is not rational-typed.
- [3] HEIC XMP: an all-NUL packet is core/meta's `XMP_HIDDEN`, a packet with NUL runs `XMP_PART_HIDDEN` and the marked
  text, built as core/meta's `Text.xmpShown` builds it (that function is internal to core/meta).
- [4] The card's summary says "location" and "hidden by Android" for these cases, as for JPEG.

Acceptance (M8): new JVM cases in `HeicListingTest` seen red on the code as it was; a device case in
`MetadataViewerTest` (the JPEG viewer fixture with its GPS and XMP ranges zeroed as MediaProvider zeroes them, read by
`HeicListing.read`) seen red, then green; `check-task T09 --device --on phone4` passes.

Acceptance (M7): JVM `HeicListingTest` (conversion, every GPS tag and ref, a source scan for logging helpers),
`HeicReportMappingTest`, `CleanFileNameTest` (a long CJK base keeps `_clean` through `DisplayNames.base`'s rule), each seen
to fail on the code as it was; `check-task T09 --device --on phone4` passes.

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

- [x] M1 The engine, end to end on the emulator (2026-12-17). `CleanEngine`/`RealCleanEngine`, `LosslessClean` (the one
  lossless path, shared with the phone-suite class), `CleanFileName`, `MetaWording`, `HeicReport` (+ `TagSource`).
  `check-task T09`: JVM 22/22. Proven on phone4 inside `CleanFlowTest` (not a separate scratch run): both Ultra HDR-like
  JPEG copies have the input's `imageDataHash` and `trailingBytes == 0`.
- [x] M2 The screen (2026-12-17). `CleanScreen`, `CleanTags`, the debug host (scenes mixed, bad, six, one; extras
  pb.theme, pb.orientation, pb.heic, pb.autoclean, pb.slowMs). Screenshots: see "What was seen" below.
- [x] M3 The run, restore and edge cases (2026-12-17). `CleanQueue` (pure), `CleanViewModel` with its SavedStateHandle
  (refs, JPEG-copy choices, finished copies, failures). `CleanQueueTest` 5/5.
- [x] M4 Acceptance, and the phone-suite class (2026-12-17). `CleanFlowTest` (2 cases), `RealPhotosCleanTest` (@PhoneSuite).
  First full device run 2026-12-17: `device 2/2 passed`, `CHECK PASS T09` (19 s).

Final checks (2026-12-17): `node scripts/check-task.mjs T09 --device --on phone4`: "feature/clean: JVM 23/23 passed",
"feature/clean: device 2/2 passed", one QUALIFY (the HEIC fixture carries no EXIF), "CHECK PASS T09" (17 s). The case
lines: "pbtest_ultra_hdr_clean.jpg: 50133 -> 42073 bytes, clean, colour profile kept", "..._sideways_clean.jpg: 50124 ->
42100", "pbtest_everything_clean.png: 4438 -> 3034", "pbtest_everything_clean.webp: 1958 -> 766 ... none in the input",
"pbtest_IMG_0001_clean.jpg: 42829 -> 68868 bytes, JPEG copy, clean". Phone-suite dry run (`--phone-suite-dry-run --arg
photoDir=/data/local/tmp/photobench-t09-photos`, two JPEGs built by `.tmp/T09/make-photos.mjs` from an ffmpeg test
pattern: fabricated EXIF with orientation 1 and 6, XMP, APP11, MPF and a trailing second JPEG): "pass
RealPhotosCleanTest#cleansRealPhotos", "gen_sideways.jpg 3000x4000: 592427 -> 591258 bytes PASS", "gen_upright.jpg
4000x3000: 592427 -> 591222 bytes PASS", "CHECK PASS T09". The folder was removed afterwards (`device.mjs rm`). Main
source search: no `openOutputStream`, `FileOutputStream`, `openFileDescriptor` or file write in `feature/clean/src/main`;
its only writes are `MediaSaver` rows.

What was seen (phone4, 1080x2400; screenshots under `.tmp/T09/shots/`, all opened):
- `mixed-portrait-light.png`: title, "4 pictures", the Ultra HDR notice, four cards with upright thumbnails (the
  sideways JPEG's preview is upright), the full "Carries:" lines, the sideways one ending "orientation (kept, so it opens
  the right way up).", "Clean 4 pictures". Cards first blended into the background: given an outline.
- `six-cleaning-portrait-dark.png`: "Cleaning" with a progress bar on item 1, "Waiting" on the rest, "Cleaning 1 of 5"
  and Stop in the bar. The notice had scrolled half out of view (it arrives after the first card): fixed by scrolling to
  the top when it appears and the list is still at its top (`recreate-before.png` shows it fixed).
- `six-done-portrait-dark.png`: the saved line and, under it, the whole list repeated as "Removed: ...": a wall of text.
  Changed to "All of it was removed." when the strip removed exactly what the report listed (with the orientation
  variant), the strip's own list otherwise, plus "Still in the copy: ..." for anything listed and not removed.
- `bad-landscape-light.png` (beside layout, the bar on the right): the HEIC card (thumbnail, "This app found no metadata it
  can list, but a HEIC file may carry some.", the offer, the unticked box), "Clean 1 picture" (the plain JPEG), the
  truncated JPEG with an info icon and "This file cannot be read. It will be skipped." The Ultra HDR notice showed for this
  set, which has no picture that will be cleaned with a gain map (the truncated fixture carries gain-map data): fixed,
  the notice counts only pictures that will be cleaned losslessly; case 2 now asserts it is absent.
- `bad-done-portrait-dark.png`: the HEIC's copy "Saved as pbtest_IMG_0001_clean_2.jpg, 68.9 KB (26.0 KB larger). A JPEG
  copy with no metadata."; the GIF "Not a supported picture. Supported: JPEG, PNG, WebP, HEIC. It will be skipped."; the
  plain JPEG "Carries no metadata..." and its saved line; "Share 2 copies" beside "Done". (`_2`: an earlier host run's
  copy had the name; the saver's clash rule.)
- `recreate-before.png` / `recreate-after.png`: the host's Recreate tapped during a slowed four-item clean: after it the
  first copy's result, the running item ("Cleaning", its bar further on) and "Cleaning 2 of 4" are all still there (M3).
- `six-stopped-portrait-light.png`: Stop during item 2: item 1 saved, item 2 back to its report, "Clean 3 pictures"
  (sideways, PNG, WebP; the HEIC unticked, the truncated skipped), "Share 1 copy", "Done".
- `six-done-landscape-dark.png`: beside layout after a six-item run: "Share 5 copies" and "Done" stacked on the right,
  "All of it was removed." under each saved line.
- `one-portrait-light.png`: one picture, "1 picture", "Clean 1 picture". `after-close.png`: the close button ends the
  host (onDone, then finish): the launcher shows.
Not looked at: a tablet window (no tablet emulator for this task); system font scaling.

Planted faults (each seen to fail once, then undone):
- Case 1, `CleanEngine` copies the input to the output without calling the stripper (`LosslessClean.run`'s strip replaced
  by `copyTo`): `failure CleanFlowTest#cleansJpegPngWebpAndShares`, "pbtest_ultra_hdr_clean.jpg: bytes after the primary
  EOI expected:<0> but was:<1584>". Undone.
- Case 2, the HEIC branch sent to the stripper (`ItemKind.HEIC` routed to `LosslessClean.run` as `image/jpeg`):
  `failure CleanFlowTest#heicUnreadableUnsupportedAndEmpty`. `Meta.strip` refuses HEIF (NOT_LOSSLESS), so no `.jpg` that is
  HEIC inside can even be written: the case failed waiting for the second copy ("Condition still not satisfied after
  60000 ms" in `cleanAndWait`). Undone; `cleanAndWait` then made to wait for the run's end and assert the number of copies
  with the failed items' reasons in the message, so the same fault now fails at once and says why (not re-run against
  the fault, to spare the shared lease).
- Phone-suite class, the same fault as case 1, on the dry-run folder: "gen_sideways.jpg 3000x4000: 592427 -> 592427 bytes
  FAIL", "gen_upright.jpg 4000x3000: 592427 -> 592427 bytes FAIL", `failure RealPhotosCleanTest#cleansRealPhotos`. Undone;
  the dry run passes again (above).

Failed repairs: none

Fixes before review (2026-12-17, `.tmp/design/pre-review-fixes.md` C-1 to C-4):
- [x] C-1, what is kept is not in "Carries": `MetaWording.carriesLines` lists only what the copy loses ("Carries:
  location, ... other embedded images.") and puts "Kept: the orientation, so it opens the right way up." on its own line
  (only the orientation kept: "Carries nothing to remove. ..."); the after-clean "Kept:" line uses the same sentence.
  Checks: `MetaWordingTest.orientationKeptAndRemoved` (changed) and, on the device, `CleanFlowTest.cleansJpegPngWebpAndShares`
  now reads the sideways card's lines (first starts "Carries: " without "orientation", last is the Kept line). With the
  old wording planted the JVM case failed and the device case failed at `CleanFlowTest.kt:128` (expected the Kept line,
  was "... orientation (kept, so it opens the right way up)").
- [x] C-2, names for pictures that arrive as bare numbers: `CleanFileName.isBare` (no name, nothing usable, or a base of
  digits only); such a card is titled "Picture N" (its place in the list, `CleanItem.name`) and its copy is
  `Photo_<yyyyMMdd>_<HHmmss>_clean.<ext>` from the run's start (local time, the engine's injected clock), then
  `..._clean_2`, `_3` within one run (`RunNamer`, reset by `CleanEngine.startRun()`, which `CleanViewModel.clean()`
  calls). A real name is kept as before (OUT-5). Checks: `CleanFileNameTest.bareNumberFromThePhotoPicker`,
  `CleanFileNameTest.oneRunNumbersItsUnnamedPictures`, `CleanItemTest.aBareNumberIsShownAsPictureN`; each failed with
  `isBare` reduced to "no name".
- [x] C-3, the file name travels with the copy: a second notice, "The file name is kept. Rename the copy if the name
  itself gives something away.", under the Ultra HDR one when a picture that will be copied has a real name
  (`CleanUiState.anyRealName`). Checks: `CleanItemTest.theNameNoticeShowsWhenACopyKeepsARealName`; device case 1 scrolls
  to and sees `CleanTags.NAME_NOTICE`. With `anyRealName` planted false both failed (the device case at its scroll to
  `pb.clean.name`).
- [x] C-4, one short line per picture after a clean: a saved card hides its report and shows "Saved as X_clean.jpg, 8.06
  KB smaller. Everything listed was removed." (or "... but the orientation.", "Some of it is still in the copy: see the
  details.", "A JPEG copy with no metadata."), with a Details button (`CleanTags.details(i)`) that shows the report, the
  full saved line and the full removal sentence again. Checks: `MetaWordingTest.oneShortLinePerSavedPicture` (failed
  with the old two-sentence form planted); device case 1 reads the short line, sees the report hidden, taps Details and
  reads `ALL_BUT_ORIENTATION` and the Kept line (not run against a planted fault: the JVM case covers the wording).
- Runs: with the four faults planted `check-task T09`: `JVM 23/29 passed` (the six new or changed cases failing);
  restored: `node scripts/check-task.mjs T09 --device --on phone3`: `JVM 29/29 passed`, `device 2/2 passed`, one QUALIFY
  (the HEIC fixture's EXIF), `CHECK PASS T09` (18 s).
- Seen on phone3 (`.tmp/T09/fix-*.png`): `fix-bare-portrait.png` (host `pb.bare=2`: the first two pictures given bare
  numbers): "Picture 1", "Picture 2", then `pbtest_everything.png`; the two notices; the sideways card's Carries line
  without orientation and "Kept: the orientation, ..." below it. `fix-six-done-portrait.png`: after a six-item clean each
  card has its name, one check-marked line and Details; `fix-six-details-portrait.png`: Details on the sideways card shows
  the Carries and Kept lines, "Saved as ..., 42.1 KB (8.02 KB smaller)." and "All of it was removed but the orientation,
  ...", with Hide details. `fix-six-done-landscape.png`: the beside layout, both notices on one line each, the short line
  across the card, Share 4 copies and Done on the right. The bare-name host was looked at only, not cleaned (its copies
  would not carry the test prefix).

Repairs after review round 1 (2026-12-18, `.tmp/design/review-repairs.md` R8a and R10). JVM only (no emulator role in
this round); the orchestrator runs the module's device cases.
- [x] R8a, a mixed batch loses finished results after process death (PL-4). Test: `CleanRestoreTest` (new):
  `aMixedBatchKeepsItsResultsWhenTheUnsupportedInputIsGone` (a GIF-like input that gets no ref, as `Imaging.open`'s
  Unsupported, then a JPEG; clean; the handle's values copied into a fresh `SavedStateHandle`; a new view model over
  `FromSession` of `refs` only: the item is Saved, `copies` (what Share and "Share N copies" read) holds the copy, nothing
  is left to clean, and Clean writes no second copy) and `theJpegCopyChoiceAndAFailureFollowTheirPicture` (GIF, HEIC with
  the JPEG copy ticked and failing, JPEG: after the restore the HEIC keeps its tick and its failure, the JPEG its copy).
  Failing on the code as it stood: "CleanRestoreTest > aMixedBatchKeepsItsResultsWhenTheUnsupportedInputIsGone FAILED
  java.lang.AssertionError: restored item is Idle" and "theJpegCopyChoiceAndAFailureFollowTheirPicture FAILED
  java.lang.AssertionError: HEIC choice kept". Repair, `CleanViewModel.kt` only: when the saved list's length differs from
  the inputs, `reindex` moves every saved entry (refs, copies, failures, JPEG-copy choices) from its place in the first
  list to the new place of the same picture, matched by its session key (`SourceRef.File.key`, from the saved encoded
  ref against the `FromSession` input's ref), and drops entries of pictures no longer there; with no match at all it is
  the old reset. No change to `app` or a contract. Passing: "feature/clean: JVM 32/32 passed", "CHECK PASS T09".
- [x] R10, a HEIC over the pixel cap is reduced without notice (PF-2). Test: `MetaWordingTest.anOverCapHeicNamesTheSizeOfItsCopy`
  (a 9000x8000 HEIC: the lines are the old ones plus "This picture is 9,000 x 8,000 (72 MP). It will be saved at 8,485 x
  7,542 to stay under the 64 MP limit.", and that size equals `Limits.capToPixels(EditDoc.unedited(ref).outputPixelSize())`;
  with nothing listed the notice is the third line; 4000x3000 and 8000x8000 (exactly 64 MP) unchanged). Seen failing with
  the new parameter added and ignored: "MetaWordingTest > anOverCapHeicNamesTheSizeOfItsCopy FAILED
  java.lang.AssertionError: expected:<[Carries: location., ..., This picture is 9,000 x 8,000 (72 MP). It will be saved at
  8,485 x 7,542 to stay under the 64 MP limit.]> but was:<[Carries: location., ...". Repair: `MetaWording.heic(report,
  ref)` appends `MetaWording.capNotice(ref)`, which is `Formats.capNotice` (ui/common, the app's PF-2 wording) of the
  unedited document's output size and its `Limits.capToPixels` (the formula imaging's `OutputPlans.of` applies in the
  export), or nothing under the cap; `CleanScreen` passes the item's ref. Files: `MetaWording.kt`, `CleanScreen.kt`.
  Passing: "feature/clean: JVM 32/32 passed", "CHECK PASS T09".
- Not verified: the HEIC notice on a device (the HEIC fixture is 640x480, under the cap, and an over-cap HEIC is not made
  here); a real process death through the app (T00: `am instrument` cannot carry state across a kill; `checks/restore.mjs`
  is T10's). Failed repairs this round: none.

Version 1.1 (DC-01), M5 the metadata viewer (2026-12-18, phone4):
- [x] M5 written into §5 before code. Files: main `ViewerWording.kt`, `HeicListing.kt`, `MetadataViewer.kt` (new),
  `CleanViewModel.kt` (lister parameter, `ViewerState`, `openViewer`/`closeViewer`, `KEY_VIEWER`, `factoryWith`),
  `CleanScreen.kt` (the (i), the overlay, `CleanTags.info`/`VIEWER*`); tests `ViewerWordingTest` (5), `HeicListingTest`
  (5), `CleanViewerStateTest` (5); androidTest `MetadataViewerTest` (2 cases), `RealPhotosMetadataTest` (@PhoneSuite),
  `TestSupport.kt` (`ViewerListers`, `RecordingLister`, the viewer fixtures), `DebugHostActivity.kt` (scene `viewer`,
  `pb.viewer=<i>`, `pb.lister=fake`). No `Log`, clipboard or println in `feature/clean/src/main` (grep).
- First compile waited about 3 minutes on T02's `core/meta` mid-write (`Listing.kt` did not compile); retried.
- `node scripts/check-task.mjs T09 --device --on phone4`: "feature/clean: JVM 47/47 passed", "feature/clean: device 4/4
  passed", one QUALIFY (the HEIC fixture's EXIF, as before), "CHECK PASS T09" (25 s). Case lines: "viewer JPEG: 28
  fields in 10 groups, 3 blocks shown", "viewer PNG: 27 fields in 9 groups, 2 blocks", "viewer WEBP: 23 fields in 8
  groups, 2 blocks", "viewer HEIC: ExifInterface's listing, the reader's limit and \"nothing found\" shown", "log check:
  1048 lines of this process read, none of 25 planted strings in them", "HEIC reader over the JPEG viewer fixture: 23
  fields, 2 blocks, all 20 planted EXIF fields found" (PNG 22, WebP 21, all 20 each).
- Phone-suite dry run, no photos: both @PhoneSuite classes skip ("photoDir not given: real-photo metadata listing
  skipped"). With the two generated JPEGs of M4 pushed to `/data/local/tmp/photobench-t09-photos` (removed after):
  "pass RealPhotosMetadataTest#listsRealPhotos", "gen_sideways.jpg 3000x4000 JPEG: 6 fields, 3 blocks, complete yes PASS",
  "gen_upright.jpg 4000x3000 JPEG: 6 fields, 3 blocks, complete yes PASS" (the real MetaLister).
- Planted faults (`.tmp/T09/plant.py`: patch, run one case, restore, hash equal each time, "restored True"):
  - A, the viewer shows each label where its value belongs: `failure MetadataViewerTest#showsEveryPlantedValueAndLogsNone`,
    "the viewer does not show LOCATION GPSLatitude (JPEG)".
  - B, the viewer logs each value it shows (`Log.d` in a SideEffect): the same case fails at the log check, "planted
    strings (by index in ViewerPlanted.STRINGS) found in the log ... was:<[0, 1, 2, ... 24]>".
  - C, the HEIC reader drops ExifInterface's position: `failure MetadataViewerTest#heicReaderReadsEveryExifValue`, "JPEG:
    planted EXIF fields not found in their group ... [LOCATION GPSLatitude, LOCATION GPSLongitude]".
  - (First tries of B, a `Log.i` in the view model, and C, Make filed under Software, were caught by the JVM tests, so
    check-task skipped the device run: replaced by faults only the device can see.)
- Seen (phone4, `.tmp/T09/v11/`, all opened; host scene `viewer`, real `MetaLister`, fabricated values only):
  `clean-info-portrait.png` (light): four cards, an (i) at the right of each name, aligned with it, the report below as
  before; `viewer-real-portrait.png`: Back arrow, "Metadata" over "pbtest_viewer.jpg", "Location" with GPS version,
  Latitude 12.5°, Longitude -140.25°, Altitude, then "Camera and lens", "Dates and times", readable labels;
  `viewer-real-portrait-end.png`: IPTC (caption, two keywords, by-line), "Comments and descriptions", the XMP packet in
  monospace wrapped, "Present, not shown" with "Maker notes: 64 bytes", "Thumbnail (EXIF): 4.91 KB", "Content credentials
  (C2PA): 79 bytes"; `clean-info-landscape.png` (dark, beside layout): the (i) at the card's right edge, the bar on the
  right; `viewer-landscape.png`: the viewer over the whole window, the list 720 dp wide and centred;
  `viewer-landscape-recreated.png`: after the host's Recreate, still open on the same picture; `after-back-landscape.png`:
  an edge back gesture closed the viewer, the list as it was. `viewer-jpeg-portrait.png` is the fake lister (labels are
  keys there, by the fixture's design).
- Failed repairs: none.

Version 1.1 fixes and polish, M6 (2026-12-18, phone4; started 09:25 by the clock):
- [x] M6 written into §5 before code. Files: main `MetaDetail.kt` (new), `MetaWording.kt` (`camera`, `detail` threaded
  through `words`/`list`/`carries`/`heic`/`removed`/`afterClean`, `RENAME_ADVICE`, `NAME_KEPT`, `NAME_DATED`,
  `NAME_MIXED`, `nameNotice`), `CleanFileName.kt` (`firstFree`, `RunNamer` numbering, `of` without an ordinal),
  `CleanViewModel.kt` (`CleanItem.detail`, `showsInfo`, `detailOf`, `anyBareName`, `nameNotice`), `CleanScreen.kt`
  (the notice, the detail, the (i) rule), `MetadataViewer.kt` (label beside value on a list 560 dp wide or more); tests
  `MetaDetailTest` (4, new), `MetaWordingTest` (+1, two updated), `CleanFileNameTest` (+1, two updated),
  `CleanViewerStateTest` (the summary's read counted before the viewer's), androidTest `CleanFlowTest` (the card's words
  computed with the same `MetaDetail` from core/meta's `MetaLister`).
- `check-task T09`: "feature/clean: JVM 53/53 passed", "CHECK PASS T09" (11 s). First device run: "device 3/4
  passed", `MetadataViewerTest#showsEveryPlantedValueAndLogsNone` failing at the scroll to the HEIC card's (i), which this
  change hides (the test was built before its update); the test now asserts the (i) is absent and opens the viewer
  from the view model, and counts no HEIF call to the lister instead of three calls in all (the summary now reads
  through the lister too). `CleanFlowTest` passed with the narrowed words on that first run.
- The orchestrator's question (T02 done; the stranger's "XMP packet (empty)"): `EmptyXmpTest` (JVM, new) runs core/meta's
  `MetaLister` on a JPEG holding the stranger's packet (58 characters, `<x:xmpmeta ...><rdf:RDF/></x:xmpmeta>`, checked
  in the stranger's sample file with its own script): the value is the markup, not "(empty)". The same packet blanked to
  zero bytes gives "(empty)". This module hands the lister the session copy's bytes unchanged
  (`lister.list({ imaging.openInput(ref) }, ref.format)`), and the app binds the real `MetaLister`
  (`AppRoot.kt`, two-argument `factory`). So the bytes the stranger's device read had no text in that packet: inferred,
  not reproduced, that the copy the Photo Picker served (or imaging's copy of it) differs from the file there; not
  core/meta's doing. What would settle it: pick that sample through the Photo Picker in the app on an emulator and
  compare the session copy's XMP segment with the file's (T04's or the orchestrator's; this task's host has no picker).
  Either way the viewer now says what such a packet holds: "No properties: the packet is only an empty frame." over its
  markup, or "No text: the packet is empty." in place of "(empty)" (`ViewerWording.xmpNote`); the summary says "an empty
  XMP packet" for both.
- `check-task T09 --device --on phone4` (second run, 09:47): "feature/clean: JVM 55/55 passed", "feature/clean: device
  4/4 passed", one QUALIFY (the HEIC fixture's EXIF, as before), "CHECK PASS T09" (50 s); "viewer HEIC: ExifInterface's
  listing, the reader's limit and \"nothing found\" shown", "log check: 1051 lines ..., none of 25 planted strings".
- Seen (phone4, `.tmp/T09/v11fix/`, all opened, fabricated values only). Before: `before-mixed-bare.png` (two picker
  pictures as "Picture 1/2" under "The file name is kept. Rename the copy ..."; "camera model and settings"),
  `before-bad.png` (an (i) on the plain JPEG that carries nothing and on the HEIC with nothing listed),
  `before-viewer-land.png` (landscape viewer: four fields a screen, label over value, the right two thirds empty).
  After: `after-mixed-bare.png` (the mixed notice: kept when it comes with one, the others dated, the rename advice;
  "camera maker, model, settings and serial numbers"), `after-all-bare.png` (only the Photo Picker line, no rename
  advice), `after-bad.png` (named notice with the advice; no (i) on the plain JPEG or the empty HEIC; the truncated JPEG
  keeps its (i)), `after-viewer-cards.png` (viewer fixtures: "camera maker, model, lens, settings, serial numbers and
  maker notes"), `after-viewer-land.png`, `after-viewer-land2.png` (label left, value right, about twice the fields a
  screen; headings and rules as before), `after-viewer-portrait.png` (portrait unchanged, label over value).
- Failed repairs: none (all items are polish).

Version 1.1 review repairs, M7 (2026-12-18, phone4; started 10:12 by the clock):
- [x] Red first, on the code as it was (`:feature:clean:testDebugUnitTest`, the three classes): 26 tests, 8 failed:
  `coordinatesAreConvertedFromTheRationalStrings` (expected `-37.775°`, was null), `anUnreadableCoordinateIsShownAsWrittenNotDropped`
  (expected `37, 46, 30 (X)`, was null), `noExifInterfaceHelperThatLogsValuesIsCalled` (HeicListing.kt calls `latLong`),
  `everyGpsTagAloneIsListedAsLocation` (`GPSVersionID alone lists as empty`), `destinationOnlyIsLocationWithUnits`,
  `speedAndDirectionsCarryTheirReference` (expected `50 km/h`, was `50`), `everyGpsTagIsReadAndIsLocation`
  (`GPSLatitudeRef is read`), `aLongMultibyteNameKeepsCleanThroughTheSaversCut` (the saver's cut took `_clean` off 70 CJK
  characters).
- [x] [1] ExifInterface 1.4.2 read with `javap -c` (the classes.jar in the Gradle cache): the public helpers that log a
  value are `getLatLong` (Log.w with both coordinates and refs), `getAttribute("GPSTimeStamp")` (Log.w with the array
  when it is not three rationals) and `setAttribute`; `getAltitude`, `getAttributeBytes`, `hasThumbnail`,
  `getThumbnailRange` log nothing; `getThumbnailBytes` logs only an exception (Log.d). `HeicListing.guarded` is the one
  getAttribute call; the GPS time stamp is asked for only when its raw value is 24 bytes, else listed as
  "(in the file, not in a readable form)". Coordinates and altitude converted from the strings (`HeicListing.coordinate`).
  `HeicReport.read` (1.0's path) goes through the same accessor.
- [x] [2] Every GPS tag 1.4.2 exposes (32, GPSInfoIFDPointer aside) listed, refs folded in (km/h, mph, knots; true or
  magnetic north; km, miles, nautical miles; signed coordinates); a ref with no value listed alone. The report's LOCATION
  set gets the 14 tags it lacked.
- [x] [3] `CleanFileName` cuts the base to `MAX_BASE_BYTES` = 200 - 6 - 7 = 187 UTF-8 bytes before `_clean`, so
  base + `_clean` + ` (9999)` fits imaging's 200-byte and 120-character cut.
- [x] [D-37] (T02's change in the tree) `MetaDetail.xmpHidden` from `MetaLister.isHiddenXmp`; XMP words "extra description
  data (XMP), some or all hidden by Android", never "an empty XMP packet" for it; the viewer's empty note is not shown for
  it. A redacted GPS IFD (`GPS_HIDDEN_KEY` field, report kind LOCATION) says "location". `EmptyXmpTest` expected the old
  "(empty)" for a blanked packet and failed once T02's change was in; it now pins the hidden reading. The D-37 cases were
  written with the change (the flag they test did not exist before), so they were not seen red.
- [x] Green: `:feature:clean:testDebugUnitTest` 66 tests, 0 failures.
- Failed repairs: none.

M8, D-37 on HEIC, the reserve repair (2026-12-18, phone4; started 10:34 by the clock):
- [x] The real representation, read with `javap -c` in ExifInterface 1.4.2's classes.jar: `Rational(n, 0)` stores 0/1;
  `getStringValue` joins rationals as `n/d` with `,`; ASCII stops at the first NUL (a zeroed ref is ""), non-printing
  bytes become `?`; BYTE/UNDEFINED of one byte 0 or 1 is "0"/"1", otherwise the bytes as US-ASCII with NULs kept (a zeroed
  GPSVersionID is four NULs); SHORT joins numbers; `getAttribute("GPSTimeStamp")` of three rationals is `%02d:%02d:%02d`
  (zeroed: "00:00:00"); no GPS tag is in the decimal-compatibility set; `getAttributeBytes` returns the stored bytes and
  logs nothing; a tag whose format is neither its own nor UNDEFINED is skipped at parse.
- [x] Red first, on the old rule (`HeicListingTest`, 16 tests, 3 failed): `aGpsBlockAndroidZeroedIsOneHiddenLocationField`
  (line 284: expected the hidden field, was `(GPSLatitude, 0, 0, 0), (GPSLongitude, 0, 0, 0), (GPSAltitude, 0 m), ...`),
  `anAsciiSatellitesValueOfZeroSlashZeroIsShownNotHidden` (line 317: expected null, was the hidden text),
  `anXmpPacketAndroidBlankedIsHiddenNotGone` (line 330: expected `XMP_HIDDEN`, was null). `aRealZeroCoordinateIsACoordinate`
  passed on both (a guard).
- [x] Fix (`HeicListing.kt`): `ExifAttributes.bytes`; `gpsZeroed` over the bytes (core/meta's rule); `xmpHidden` for the
  XMP field. Green: `:feature:clean:testDebugUnitTest` 70 tests, 0 failures.
- [x] Device case `MetadataViewerTest#heicReaderSaysHiddenForWhatAndroidZeroed` (the JPEG viewer fixture, every GPS
  range and the XMP range from `getAttributeRange` zeroed, read by `HeicListing.read`): red on the old rule on phone4
  (`location keys expected:<[GPSInfoIFDPointer]> but was:<[GPSLatitude, GPSLongitude, GPSAltitude]>`), and it printed the
  library's own strings: `GPSLatitude=0/1,0/1,0/1, GPSLatitudeRef=, GPSLongitudeRef=, GPSVersionID=\0\0\0\0,
  GPSAltitudeRef=0, GPSAltitude=0/1`, as the bytecode said and the JVM fake now gives.
- [x] `check-task T09 --device --on phone4`: JVM 70/70, device 5/5, CHECK PASS T09 (36 s); log check 1050 lines, none
  of 25 planted strings.
- Failed repairs to D-37 on HEIC: one before this (M7 follow-up: its fake gave 0/0, a form the library never gives).

### Dismissible notes (2026-12-19, version 1.3.2, the operator's request after 1.3.1)

The operator: "I want to be able to dismiss the (i) panels that appear at the top of the remove metadata page. They
should be shown to the user and if the user dismisses them they do not reappear after that."

- [x] `NoticeStore.kt` (new): `CleanNotice` (ULTRA_HDR, FILE_NAME: one key for the file-name note in all three of its
  wordings), `NoticeStore` with an in-memory store for tests, `PrefsNoticeStore` over SharedPreferences file
  `clean_notices` (private; backup is off, D-22; clearing the app's storage brings the notes back). No new library.
- [x] `CleanViewModel`: a `notices` parameter (in-memory by default), `dismissedNotices` and `dismissNotice`; the
  factory binds `PrefsNoticeStore` on the application. `CleanScreen`: each note has an X (48 dp, TalkBack "Dismiss this
  note", tag `<note tag>.dismiss`); a dismissed note is not composed, and the scroll-to-top effect follows only shown notes.
- [x] Tests: JVM `CleanViewerStateTest.dismissedNotesStayDismissedInALaterFlow`; device `CleanNoticeTest` (both notes
  shown with an X; the HDR one dismissed and gone, absent in a second flow from the real factory while the name note is
  shown; the name note dismissed, neither in a third flow, the cards still there; the store on disk holds both).
  `CleanFlowTest` clears the store first, since it expects the notes shown.
- [x] `check-task T09 --device --on phone`: JVM 71/71, device 6/6, CHECK PASS T09; "v1.3.2 notes: both shown with an
  X; HDR dismissed, gone in flow 2 while the name note stayed; name dismissed, neither in flow 3; stored [ULTRA_HDR,
  FILE_NAME]".
- [x] Planted faults, each restored: `dismissNotice` not writing to the store failed the JVM case
  (CleanViewerStateTest.kt:95); the factory binding the in-memory store failed the device case
  ("Failed: assertDoesNotExist", device 0/1).
- [x] **Looked at on phone** (the debug host, portrait, `.tmp/T09/notes-132.png`, `notes-132b.png`): both notes with an
  X at the right, the text wrapping beside it; a real tap on the first X removed it and the list moved up.
- Not tried: landscape (the same list in the BESIDE placement), TalkBack, the app's own build on a device.
- Failed repairs: none.

### Leaving a picture out (2026-12-19, for a version after 1.3.2, the operator's request)

The operator: "If the user selects more than one image, after the images load and their metadata information is
displayed, the user should be able to deselect an image from the list if it doesn't contain metadata or they don't want
to erase the metadata for that selected image."

- [x] `CleanViewModel`: `CleanItem.included` (true by default) and `choosable` (read, LOSSLESS, not saved);
  `writes` needs `included`; `CleanUiState.choosing` (more than one picture); `setIncluded` (ignored during a run),
  kept as the left-out indices under `pb.clean.leftOut` and moved with its picture by `reindex` after process death.
  The Ultra HDR note and the file-name note count only pictures still ticked.
- [x] `CleanScreen`: with more than one picture each choosable card shows a "Clean this picture" box (tag
  `pb.clean.item.<i>.include`) under its report, the same row as the HEIC card's JPEG-copy box; a card left out reads
  dimmed like a skipped one. A HEIC card has no second box: its JPEG-copy box (off by default) already says whether a copy
  is made. Skipped cards (unsupported, unreadable) and saved cards have none. The Clean button counts ticked pictures.
- [x] Tests: JVM `CleanChoiceTest` (3 cases: left out, not cleaned, the HDR note follows; ticked again after a run, cleaned
  alone; one picture, no choice; the choice survives process death and follows its picture when the restored list is
  shorter). Device `CleanChoiceFlowTest` (2 cases: four fixtures all ticked, "Clean 4 pictures"; card 0 unticked by a tap,
  "Clean 3 pictures", 3 copies and 3 rows, card 0 Idle, the saved cards without a box, Clean gone then back as "Clean 1
  picture" when card 0 is ticked again; one picture shows no box).
- [x] `check-task T09 --device --on phone`: JVM 74/74, device 8/8, CHECK PASS T09.
- [x] Planted faults, each restored: `writes` ignoring `included` failed two JVM cases (CleanChoiceTest.kt:82, :110);
  the box's tap always passing true failed the device case ("Failed to assert ... ToggleableState = 'Off'", device 1/2).
- [x] **Looked at on phone** (the debug host, `.tmp/T09/choice-1.png` to `choice-3.png`, `choice-land.png`): six
  pictures, each JPEG, PNG and WebP card with a ticked box under its report, "Clean 4 pictures"; a real tap on the first
  card's box unticked it, dimmed its report and made the button "Clean 3 pictures"; the HEIC card shows only "Make a JPEG
  copy", the unreadable card no box; landscape (BESIDE) shows the same cards with the bar at the side.
- Decided: the box is not offered for a single picture. Not tried: TalkBack, the tablet, the app's own build on a device.
- [x] **Then the operator: "Make the pictures with nothing to remove start unticked."** `CleanItem.nothingToRemove` (a
  lossless picture whose card says "Carries no metadata" or "Carries nothing to remove": nothing but a kept orientation)
  and `startsIncluded(choosing)`; the starting state is set when the picture is read. The user's own ticks and unticks are
  kept (`pb.clean.ticked`, `pb.clean.leftOut`) and win over it, after process death too. A single picture with nothing
  to remove has no box and is still cleaned, as before.
- [x] Tests: JVM `CleanChoiceTest` gains two cases (an empty and an orientation-only JPEG start unticked beside a ticked
  one, the user's choices survive death; one empty picture is still cleaned). Device `CleanFlowTest`'s
  `heicUnreadableUnsupportedAndEmpty`: Clean counts nothing at first; the plain JPEG's box starts off and is ticked
  before Clean. `check-task T09 --device --on phone`: JVM 76/76, device 8/8, CHECK PASS T09.
- [x] Planted fault, restored: `startsIncluded` always true failed the new JVM case (75/76) and, with that case set aside
  for the run, the device case ("expected:<[]> but was:<[3]>", device 0/1).
- [x] **Looked at on phone** (`.tmp/T09/choice-empty.png`, scene `bad`): the plain JPEG's "Clean this picture" box is
  off, the HEIC's JPEG-copy box off, and the button greyed as "Nothing to clean".
- Failed repairs: none.

## 9. Surprises and discoveries

- 2026-12-18 (M7). ExifInterface 1.4.2's `getAttribute("GPSTimeStamp")` logs the stamp's values when it is not three
  rationals, besides `getLatLong`'s warning: any HEIC read here goes through `HeicListing.guarded`. Its constructor's own
  parse logs only structure (tag names, formats, offsets), and its value dump runs only when `log.tag.ExifInterface` is
  DEBUG (read from the bytecode; not run).

- 2026-12-18 (M6). core/meta reports the gain map after the primary EOI as both HDR_GAIN_MAP and OTHER_EMBEDDED (T02
  decision log, 2026-12-17), so an Ultra HDR card says "Ultra HDR gain map, other embedded images" when the gain map is
  the only embedded image. Left as is: OTHER_EMBEDDED also stands for a motion photo's video, which the listing names
  only as a gain-map or unknown block, so this module cannot tell the two apart. Reported for T02.

- 2026-12-18 (M5). ExifInterface invents values: for the emulator's HEIC (no EXIF in it) it lists `LightSource` 0, and it
  fills `Orientation`, `ImageWidth` and `ImageLength` itself (`addDefaultValuesForCompatibility`, the HEIF container's
  rotation). The HEIC listing leaves out `ImageWidth`/`ImageLength` and shows `Orientation` only when it is not 0 or 1 and
  `LightSource` only when it is not 0; seen on the device case before the fix ("listed keys [LightSource]").
- 2026-12-18 (M5). A test tag on a Surface around a Text gives a node without Text semantics; tag the Text.
- 2026-12-18 (M5). check-task skips the device run when a JVM test fails, so a planted fault for a device case must be
  one the JVM tests cannot see (a composable, or the Android-only ExifInterface adapter).

- 2026-12-17. `Fixtures.webpWithEverything()` carries no ICCP chunk (`Fixtures.withMeta` calls `WebpFixtures.container`
  without `icc`), so the plan's `expectIcc = true` for the WebP copy cannot hold: the case asserts a profile exactly when
  the input has one (`ContainerWalker.hasIcc` of the input) and prints which.
- 2026-12-17. `Fixtures.heic()` now returns a real 640x480 HEIC on the phone emulators, with no EXIF, XMP or rotation in
  it (MediaMuxer writes none, and nothing here writes metadata into HEIF). The HEIC part of case 2 runs; the HEIC
  report's kinds (GPS, make, date) are covered only by `HeicReportMappingTest` on the JVM, and the device case prints a
  QUALIFY line saying so.
- 2026-12-17. `Meta.strip(CLEAN)` keeps no orientation in a simple (non-VP8X) WebP, while `MetaReport.kept` says
  ORIENTATION for any cleanable picture with orientation 2..8. A simple WebP cannot hold EXIF, so the two never disagree
  in practice; the "done" line is written from the strip's own summary anyway, never from the report.
- 2026-12-17. A Text inside a Row with a test tag has no Text semantics of its own: the state line is merged
  (`semantics(mergeDescendants = true)`), which also makes TalkBack read the saved line and the removed line as one.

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

- 2026-12-17 (executor). "The first word capitalised" read as the line's first word: "Carries: location, camera model and
  settings." (lower case after the colon, as English writes it).
- 2026-12-17 (executor). Four more item cases than the plan's table, each with its own line: a HEIF this device cannot
  decode ("This device cannot open HEIC pictures, so no copy can be made. It will be skipped."); a picture core/meta
  reports with blocker UNSUPPORTED_FEATURE ("stored in a way this app cannot clean without re-encoding"); a HEIC whose
  ExifInterface lists nothing ("This app found no metadata it can list, but a HEIC file may carry some."); and the
  unsupported line ends "It will be skipped." like the unreadable one.
- 2026-12-17 (executor). After a copy is saved its card says what the strip did, from `StripSummary` (`removed`,
  `orientationKept`), not from the report: "Removed: ... Kept: orientation, so it opens the right way up." A HEIC copy
  says "A JPEG copy with no metadata." The saved line says "(N larger)" when a copy is larger (a HEIC's JPEG copy).
- 2026-12-17 (executor). The debug host and the device cases build imaging with core/meta's `FileStripper` (as the app
  binds it), not `PassThroughStripper`, so the HEIC copy's export is stripped as in the app.
- 2026-12-17 (executor). `CleanTags` is public (test tags only), for T10's end-to-end tests; nothing else beyond §4.
- 2026-12-17 (executor). Back, the close button and Done all call `onDone` after stopping a running clean
  (`leave`). Stop cancels the run: the current copy is removed by the saver, finished copies stay, the rest return to
  their report and Clean counts them again. A failed item counts again too (Clean retries it).
- 2026-12-17 (executor). HEIC tag mapping reads an explicit list of ExifInterface tag names, not reflection over its TAG_
  fields, which the release build's shrinker may remove.
- 2026-12-17 (executor). Thumbnails: `loadPreview(ref, 288)` (96 dp at up to 3x), shown at 72 dp, held by the view model
  and released in `onCleared`; none for items that will be skipped.

- 2026-12-17 (fixes before review). A name is "bare" when its base, without a picture extension, is empty or only digits
  (the Photo Picker's `277.jpg`); the same rule as feature/save's S-2, and the same base form `Photo_<yyyyMMdd>_<HHmmss>`.
  One stamp per run (taken when Clean starts), numbered `_clean_2`, `_clean_3` after the first, placed after `_clean` as
  MediaSaver places its own clash numbers. The list says "Picture N" by the card's place, the same fallback a picture that
  could not be read already had.
- 2026-12-17 (fixes before review). The file-name notice shows only when a picture that will be copied (lossless or
  HEIC) has a real name: a skipped picture's name goes nowhere.
- 2026-12-17 (fixes before review). After a clean a card collapses to one line with "Details"; there is no chevron icon
  in `ui/common`'s set, so the toggle is a text button. `CleanTags.details(i)` is added to the public tags.

- 2026-12-18 (R8a). Saved entries stay keyed by index (no change to the stored format, so a rotation is untouched); only
  a restore whose input list differs in length re-maps them by the picture's session key. Why: the smallest sound change
  inside this module; the key is the session copy's path, unique within the flow.
- 2026-12-18 (R10). The cap line is a separate last line of the HEIC card, in `Formats.capNotice`'s words (subject
  "picture"), shown whether or not the box is ticked, so it is read before the choice.

- 2026-12-18 (M5). The viewer is an overlay drawn over the clean screen (the list stays composed, its scroll kept, hidden
  from semantics with `clearAndSetSemantics`), not a dialog or a route: it works the same in every layout and Back is a
  `BackHandler` composed after the screen's own. Content at most 720 dp wide, centred, on a wide window.
- 2026-12-18 (M5). Values are not selectable: Compose's selection toolbar offers Copy, which would put a value on the
  clipboard (OUT-8: the app copies none of the values).
- 2026-12-18 (M5). Only the open card's index is saved (`pb.clean.viewer`), so a recreate or a restore reopens the
  viewer by reading the file again; R8a's reindex moves it with its picture. Nothing of a listing is saved.
- 2026-12-18 (M5). The (i) shows when a lister is bound and the session copy is JPEG, PNG, WebP or HEIF, whatever the
  item's state (a truncated JPEG gets one: the lister lists what it read, `complete = false`). It stays enabled during a run.
- 2026-12-18 (M5). `factory(services, inputs, lister = MetaLister)`: T02 had landed when the device run started, so the
  default is the real lister and T10's call needs no change. The internal `factoryWith(..., lister, wrap)` replaced the
  wrap overload (a trailing lambda could otherwise SAM-convert to the fun interface `MetadataLister`).
- 2026-12-18 (M5). HEIC fields use ExifInterface's tag names as keys (MetaField's key rule), readable labels, rationals
  as decimals, units on exposure, aperture, focal length, bias and distances, a few enums by name with the number after
  ("sRGB (1)"); values cut at 2,000 characters except XMP. ExifInterface's own compatibility defaults are left out
  (Surprises).
- 2026-12-18 (M5). The log case reads the whole process log with `UiAutomation.executeShellCommand("logcat -d --pid")`
  (shell user, every tag) and names leaks by their index in `ViewerPlanted.STRINGS`, never the string.

- 2026-12-18 (M6, 1.9). The summary's words are narrowed by the listing, not by a change to core/meta: `MetaKind` is a
  frozen contract and T02's report stays the authority on what the strip removes. The view model reads the listing once
  when a card is read (the same lister the viewer uses; ExifInterface's for HEIC) and keeps only `MetaDetail`'s flags.
  Without a detail (no lister, a failed read) CAMERA says "camera details", which claims nothing the file may lack; the
  old "camera model and settings" claimed settings even when none were there.
- 2026-12-18 (M6, after T02 finished). T02 now offers `Meta.detailedReport` (`KindDetail`: CAMERA_MODEL,
  CAMERA_SETTINGS, CAMERA_SERIAL, MAKER_NOTES, XMP_CONTENT). Not adopted in this wave: the listing gives finer words
  (maker, model and lens apart), is the very thing the viewer shows beside the summary, and covers HEIC through the same
  path; the cost is one more read of the session copy per card. A later change may switch JPEG, PNG and WebP to it and
  keep the listing for HEIC.
- 2026-12-18 (M6, the (i)). Hidden when the listing is empty and complete: the viewer would only say "No metadata
  found.", and the card already says "Carries no metadata" (or, for HEIC, that nothing could be listed). A truncated file
  keeps its (i): what was read before the damage is listed.
- 2026-12-18 (M6, 2.9). The run numbers its own names with the saver's rule (` (n)` before the extension, ignoring
  case) rather than leaving a clash to the saver, so the names are unique whatever saver is bound (the test fake
  numbers the same way). A name already in Pictures/Photo Bench is still numbered by the saver.
- 2026-12-18 (M6, landscape viewer). On a list 560 dp wide or more a field's label sits beside its value (36/64); XMP's
  monospace text stays under its label, as it can run to many lines.
- 2026-12-18 (M7, finding 1). Coordinates converted here rather than by ExifInterface: an unreadable value or ref is
  shown as written ("37, 46, 30 (X)"), never dropped. A GPS time stamp that is not three rationals is listed as present
  and unreadable instead of being read, since reading it would log it.
- 2026-12-18 (M7, finding 3). Room kept for a run's numbering up to ` (9999)`; imaging's own numbering of a name taken in
  the folder comes after its cut, as before (DisplayNames' own 200-byte margin).
- 2026-12-18 (M8, D-37 on HEIC). The rule: hidden when at least one rational-typed GPS tag (EXIF 2.32's RATIONAL GPS
  tags, 13) has a value and every GPS tag's stored value bytes are zero, at most 64 KiB looked at: core/meta's own rule,
  so a real 0/1 coordinate (a non-zero denominator byte), refs or none, stays a coordinate, and an ASCII "0/0" never
  counts. Chosen over a rule on getAttribute's strings, which cannot tell a zeroed rational from a real 0/1 (both "0/1")
  and would call a real 0 m altitude with no ref hidden. A GPS tag of UNDEFINED type holding only zeros where a rational
  belongs counts as rational-typed (ExifInterface accepts UNDEFINED for any tag); its bytes are what Android's zeroing
  leaves, so that is the same answer.
- 2026-12-18 (M8, HEIC XMP). core/meta's `Text.xmpShown` and `Hints.xmpBlanking` are internal, so their rule is repeated
  in `HeicListing.xmpHidden` over `getAttributeBytes("Xmp")`, with core/meta's public `XMP_HIDDEN`, `XMP_PART_HIDDEN` and
  `XMP_HIDDEN_MARK`, and its 20,000-character cut. A packet with no NUL is shown as before (getAttribute's string).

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

Done 2026-12-17. Every item of §6 ran, with the evidence in Progress: `check-task T09` (JVM 23/23), `check-task T09
--device --on phone4` (2/2), the phone-suite dry run (1/1, two generated photos PASS); each of the three device cases
seen to fail on its planted fault; screenshots of every state in portrait and landscape (the beside layout), light and
dark, with one and six pictures, opened and described. No contract change request; no library, permission or agreed row
touched.

What the flow does: reads each input through `Imaging.open` into the session (originals are opened once, for reading, by
imaging), reports it in plain words from `Meta.report` (HEIC from ExifInterface), writes `_clean` copies through
`MediaSaver.saveStream` with `Meta.strip(CLEAN)` streaming from the session copy (no picture held in memory, D-27), keeps
the orientation field alone for orientation 2..8 and says so (D-19), offers HEIC a JPEG copy at 95 through imaging's
export, goes on past a failed picture, stops on request removing only the copy in progress, survives a recreate, and
shares every copy in one intent.

Not verified:
- On the operator's phone: `RealPhotosCleanTest` is written and proven on the emulator with generated photos only; the
  real run is the orchestrator's (`device-suite.mjs --phone`).
- Process death: the SavedStateHandle records (refs, choices, copies, failures) round-trip in a JVM test and the view
  model restores from them, but no device case kills the process (T00: `am instrument` cannot carry state across a kill;
  T10's checks cover PL-4 for the app).
- The HEIC report's kinds on a device (the fixture carries no EXIF); a HEIF the device cannot decode (no such fixture);
  a picture with blocker UNSUPPORTED_FEATURE (no fixture); a save failure in the middle of a run on the device (the
  queue's handling is JVM-tested with a failing and a throwing step).
- Share into another app (an inspection); the chooser was stubbed and the inner intent delivered to `testing`'s
  receiver inside the same package.
- Tablet window, font scaling, TalkBack.
- Large pictures: no 50 MP clean was run here (PF-1 is the orchestrator's on the phone); the path streams, so memory does
  not grow with the picture `[I]`.

**Version 1.1, M5 (2026-12-18): done.** The (i) beside each picture's name opens a full-page, read-only viewer of every
value the app can read (T02's `MetaLister` for JPEG, PNG and WebP; ExifInterface for HEIC), grouped in `MetaGroup` order,
XMP in monospace, blocks as present with their sizes, the incomplete and HEIC lines, "No metadata found.". Evidence in
Progress: JVM 47/47, device 4/4 on phone4, three planted faults each failing a new device case, the phone-suite class
proven on generated photos, screenshots in portrait and landscape opened. No contract change, no library, no agreed row.
Not verified: the phone-suite run on the operator's photos (the orchestrator's `device-suite.mjs --phone`); a HEIC
carrying real EXIF on a device (none can be made here; the mapping is JVM-tested and the ExifInterface adapter is
device-tested over the JPEG, PNG and WebP fixtures); a tablet window; TalkBack reading of the viewer; a real process death
with the viewer open (JVM-tested through the SavedStateHandle only); an XMP packet of tens of KB on screen (scroll cost).

Retrospective: the real work was in the wording's truthfulness. Three things only the screenshots showed: the gain-map
notice for a set where only a skipped file carried one, the "Removed:" line repeating the report as a wall of text, and
the notice scrolling out of view when it arrived. Lease waits on the shared emulator cost about 40 minutes of the run.

**Version 1.1 fixes and polish, M6 (2026-12-18, 09:25 to 09:48 by the clock): done.** All six polish items done, none
left. The file-name notice says what really happens for both ways in (kept when the picture comes with one; dated when
the Photo Picker hides it) and no longer promises a rename control; a run numbers repeated names ` (1)`, ` (2)` as the
saver does; the summary's camera and XMP words come from the same listing the viewer shows ("camera maker and model",
"an empty XMP packet"); the (i) is hidden where the viewer would only say "No metadata found."; the viewer puts label
beside value on a wide list and says in words when an XMP packet holds nothing. Evidence in Progress: JVM 55/55, device
4/4 on phone4, before and after screenshots opened. Not verified: the stranger's own picture through the Photo Picker
(the "(empty)" XMP is explained only as far as the lister: see Progress); the new XMP note on a device (no device
fixture holds an empty packet; JVM-tested); the summary on a real Pixel photo (the orchestrator's phone suite); tablet
width for the two-column viewer; TalkBack reading of the two-column row. No contract change, no library, no agreed row.

**Version 1.1 review repairs, M7 (2026-12-18, 10:12 to 10:21 by the clock): done.** Findings 1, 2 and the clean-name
part of 3 repaired, and the D-37 wording done on T02's change. No ExifInterface helper that logs a value is called from
this module (a JVM source scan holds it: no coordinate, setter or GPS date-time helper, one getAttribute call, guarded);
coordinates and altitude are converted here; every GPS tag is listed with its unit or reference and counted as location
by the report; a clean name keeps `_clean` through imaging's 200-byte cut. Evidence: the eight new cases failed on the
old code (Progress), then `check-task T09 --device --on phone4`: JVM 66/66, device 4/4, CHECK PASS (56 s); the device
log check read 1061 lines with none of 25 planted strings, and the HEIC reader over the viewer fixtures found all 20
planted EXIF fields through the guarded path. Not verified: a HEIC with real GPS, a malformed time stamp or a bad ref on
a device (no HEIC fixture carries EXIF; JVM only); what ExifInterface gives for a HEIC whose GPS values Android zeroed
(it would list zeros, not "hidden": D-37 is core/meta's, for JPEG, PNG and WebP); the saver's cut checked against a copy
of its rule, not DisplayNames itself (imaging is not on this module's JVM classpath). No contract change, no library, no
agreed row, nothing written outside `feature/clean/src/**` and this plan.

**M7 follow-up (2026-12-18, 10:22 to 10:24): done.** A HEIC whose GPS values Android zeroed now lists core/meta's one
hidden-location field (`MetaLister.GPS_HIDDEN_KEY`, `GPS_HIDDEN`, LOCATION) instead of zeros. The tell is core/meta's:
at least one rational 0/0, and every other GPS value zero bytes as ExifInterface spells them (`0`, `0,0,0,0`,
`00:00:00`, empty). A real 0/1 is still a coordinate, and the report still says location. Red first:
`aGpsBlockAndroidZeroedIsOneHiddenLocationField` expected the hidden field but got `(GPSLatitude, 0/0, 0/0, 0/0), ...`.
Then `check-task T09 --device --on phone4`: JVM 67/67, device 4/4, CHECK PASS. Not verified: ExifInterface's spelling of
a zeroed HEIC GPS block on a device (inferred from its bytecode and the JPEG layout; no HEIC fixture carries EXIF).

**M8, D-37 on HEIC, the reserve repair (2026-12-18, 10:34 to 10:53 by the clock): done.** A HEIC whose GPS values
Android zeroed lists core/meta's one hidden-location field, decided on the stored value bytes by core/meta's rule (one
rational-typed GPS tag with a value, every GPS value byte zero); a real 0/1 stays a coordinate and an ASCII "0/0" is shown.
A HEIC XMP packet Android blanked is `XMP_HIDDEN` or `XMP_PART_HIDDEN` with marks, so the (i) stays and the summary says
"hidden by Android"; a zeroed GPS block's summary says "location". Evidence in Progress: three JVM cases and one device
case red on the old rule, then JVM 70/70, device 5/5, CHECK PASS. Not verified: a real HEIC carrying EXIF or XMP on a
device (none can be made here; the device case reads a JPEG through the same ExifInterface attribute code); a real
Photo Picker copy of such a HEIC. The XMP rule repeats core/meta's internal `Text.xmpShown` (no public function).
