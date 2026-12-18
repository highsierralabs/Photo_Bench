---
id: T09-clean
title: Remove metadata
status: draft        # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T00, T02, T04]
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
  - plans/T02-meta.md
  - plans/T04-imaging.md
updated: 2026-12-17
---

# T09: Remove metadata

## 1. Purpose

A user can pick or share in one or several pictures, read in plain words what each carries, get cleaned copies named `_clean` in `Pictures/Photo Bench/` with the image data untouched, be offered a JPEG copy for HEIC, and share the copies on (OUT-5). The copies it writes are among the files OUT-4 is checked on.

## 2. Context and orientation

- **Module:** `feature/clean` (Android library, Compose). Package per T00's convention.
- **Done before this task starts** (`depends_on`):
  - **T00:** `core/model` (`MetaReport` and its kinds, `SourceRef`, `EditDoc`, `Limits`: HEIC fallback quality 95), `contracts` (`Imaging`, `MediaSaver`, `Services`), `ui/common`, `testing` (generated pictures with fabricated metadata, GPS included; fakes; the independent marker and chunk walker), the scripts.
  - **T02 (`core/meta`):** the report ("what it carries") and the lossless stripper for JPEG, PNG and WebP, pure Kotlin, no pixel decoding (D-05). It keeps the EXIF orientation field alone for a sideways-stored picture (D-07) and drops everything after a JPEG's primary EOI, the gain map included. T02's plan had no body when this was written: this plan assumes stream forms, `MetaReader.report(input: InputStream): MetaReport` and `MetaStripper.strip(input: InputStream, output: OutputStream): StripResult`; the executor uses T02's real names and records the mapping in the Decision log. If T02 offers only byte arrays, the flow still works (a 50 MP Pixel JPEG is about 15 to 25 MB), and the executor notes it under Surprises.
  - **T04 (`imaging`):** `Imaging.open` (copies the URI into the session's cache, D-14), previews, the export (used only for the HEIC JPEG copy), `MediaSaver`.
- **The three ways in** are all routed by the app (T10): the home screen's "Remove metadata" button (Photo Picker, one or several), the "Remove metadata" share target (IN-3), and the editor's button for an unedited picture. This module receives a list of inputs and never opens the editor.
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
| `core/model` `MetaReport.kt` | Format, kinds found, whether a lossless clean is possible, and which kinds a clean keeps (§11) |
| `core/model` `EditDoc.kt` | An unedited document for the HEIC JPEG copy (§11) |
| `core/meta` (T02) | `report`, `strip` (assumed names, above) |
| `contracts` `Imaging.kt` | `open(uri)` with its result (§11), `openInput(ref)` (§11), `loadPreview(ref, maxLongSide)`, `export(doc, Quality(JPEG, 95))` |
| `contracts` `MediaSaver.kt` | Streaming save with a resolved name (§11) |
| `contracts` share helper | `shareIntent(uris, mimeType)` (T08's request 5) |
| `androidx.exifinterface` | The HEIC summary (`ExifInterface(InputStream)`) |
| `ui/common` | Theme, tools layout, `Formats.bytes` |

### Provides (public API of `feature/clean`, for T10)

- `sealed interface CleanInput { data class FromUri(val uri: Uri) : CleanInput; data class FromSession(val ref: SourceRef) : CleanInput }`. `FromUri` for the picker and the share target; `FromSession` for the editor's button, whose picture is already in the session.
- `class CleanViewModel : ViewModel`, built by `CleanViewModel.factory(services: Services, inputs: List<CleanInput>)` and created with a `SavedStateHandle`. It keeps, in that handle, the opened refs and each finished copy (URI, name, bytes), so rotation and process death keep the list and the results; a clean that was running when the process died is not resumed (PL-4), and its item shows its report again with Clean available.
- `@Composable fun CleanScreen(viewModel: CleanViewModel, onDone: () -> Unit, modifier: Modifier = Modifier)`. `onDone` on Done or back after the flow; T10 then deletes the session folder the flow used.
- Nothing else public. The phone-suite class (M4) is in this module's androidTest source set, named in §6 for the script.

## 5. Plan of work

**M1. The engine, end to end on the emulator (riskiest).** Goal: from inputs to copies with the bytes right, streamed, one item at a time.
- `CleanEngine` (internal):
  - `prepare(input)`: `FromUri` goes through `Imaging.open`; a refusal becomes `Unsupported(mime)` or `Unreadable`. Then the report: T02's reader on `Imaging.openInput(ref)` for JPEG, PNG and WebP; for HEIC/HEIF, a `MetaReport` built from `ExifInterface` (location from the GPS tags, camera from make and model, dates from the date tags, thumbnail from `hasThumbnail`, software, author from artist and copyright, comments from the description and user comment, XMP from the XMP tag), marked not losslessly cleanable. The mapping sits behind a small `TagSource` interface so it is unit-tested without Android.
  - `clean(item, onProgress)`: lossless items stream `openInput(ref)` through T02's stripper into `MediaSaver`'s output stream, with a counting wrapper for progress (bytes read over the stored size). A HEIC item whose JPEG copy was chosen goes through `Imaging.export` of an unedited `EditDoc` at JPEG 95 (orientation applied on decode, so the copy opens upright and needs no orientation field), then `MediaSaver` from the encoded file.
  - On any failure the pending row is removed by `MediaSaver` and the item reports it; the next item goes on.
- `cleanFileName(displayName: String?, format, now)`: `<base>_clean.<ext>`. `<base>` is the display name without its extension, made safe as in T08's rule (letters, digits, space, `-`, `_`, `.`, `(`, `)`; others become `_`; at most 100 characters). `<ext>` keeps the original's extension when it names the same format (`jpg`, `jpeg`, `JPG` stay as they were; `png`; `webp`), otherwise the canonical one; a HEIC's JPEG copy is `.jpg`. No display name: `Photo_yyyyMMdd_HHmmss_clean.<ext>`. `MediaSaver` resolves a clash with an existing file and returns the stored name (§11).
- MIME of a copy: the input's (`image/jpeg`, `image/png`, `image/webp`); `image/jpeg` for a HEIC's copy.
- A debug host that runs the flow over `testing`'s fixtures as content URIs, with real `Services` from T04's factory.

Proof: on the emulator through the debug host, one Ultra-HDR-like JPEG fixture cleans to a copy whose scan bytes equal the input's and which ends at the primary EOI (checked by `testing`'s walker in a scratch instrumented run); `MetaWordingTest`, `CleanFileNameTest`, `HeicReportMappingTest` pass.

**M2. The screen.** Goal: every line of OUT-5 the user reads, and the actions.
- Top: title "Remove metadata", the count ("3 pictures"). When any item carries an HDR gain map: "Ultra HDR photos come out as standard dynamic range: the HDR layer is removed with the metadata."
- One card per item: thumbnail (`loadPreview` at 96 dp's pixel size), the display name, and the report line from the wording table below; under it the item's state.
- Wording, from `MetaReport` kinds, in this order, joined with commas, the first word capitalised, prefixed "Carries: " and ending with a full stop. The `when` over the kinds has no `else`, so a kind added to `core/model` fails the compile here.

| Kind | Words |
|---|---|
| location | location |
| camera | camera model and settings |
| dates | dates and times |
| thumbnail | thumbnail |
| software | software used |
| author | author or copyright |
| comments | comments or description |
| XMP | extra description data (XMP) |
| content credentials | content credentials (a record of how it was made and edited) |
| HDR gain map | Ultra HDR gain map |
| other embedded images | other embedded images |
| orientation, removed | orientation |
| orientation, kept | orientation (kept, so it opens upright) |

| Item case | Line(s) shown |
|---|---|
| Carries nothing | "Carries no metadata. The copy will be the same picture under a new name." |
| HEIC/HEIF | The "Carries: ..." line from `ExifInterface`, then "It may carry more that this app cannot list." and "HEIC cannot be cleaned without re-encoding. A JPEG copy at high quality (95) has none of it." with a checkbox "Make a JPEG copy", off until ticked |
| Unsupported type | "Not a supported picture. Supported: JPEG, PNG, WebP, HEIC." The item is skipped |
| Unreadable | "This file cannot be read. It will be skipped." |

- Item states under the line: waiting; "Cleaning" with a progress bar; "Saved as PXL_..._clean.jpg, 4.2 MB (357 KB smaller)"; "Not saved: <reason>".
- Bottom bar: "Clean 3 pictures" (counts the items that will be written: lossless ones plus ticked HEIC ones; disabled at zero); while running, Stop (finishes nothing more; the copy in progress is removed; finished copies stay); after the run, "Share 3 copies" and Done.
- Share: `shareIntent` with every finished copy's URI: `ACTION_SEND` for one, `ACTION_SEND_MULTIPLE` for several; MIME the common type, or `image/*` when mixed.
- Layout: the list is the main area; on a wide window (the 600 dp rule, via `ui/common`) the bar sits beside the list instead of under it.

Proof: screenshots of the debug host at phone portrait and landscape and on a wide window, in light and dark, before, during and after a clean of the mixed fixture set, opened and described in Progress.

**M3. The run, restore and edge cases.** Goal: several items, failures in the middle, rotation and process death.
- `CleanQueue` (internal, pure Kotlin over a `CleanEngine` interface): runs items in input order, one at a time; a failed item does not stop the rest; Stop cancels the current item only; a restored queue skips items already finished.
- `SavedStateHandle` holds the encoded refs (through `SessionCodec`, §11) and the finished copies.
- The original's bytes are never opened for writing: the engine has no code path that writes to an input URI or a session copy (reviewed, and hashed in the device case).

Proof: `CleanQueueTest` passes; on the emulator, rotating during a three-item clean keeps the list, the finished results and the running item.

**M4. Acceptance, and the phone-suite class.** Goal: §6's cases, each seen to fail once on its planted fault, and the class the orchestrator's phone suite runs.
- `RealPhotosCleanTest` (androidTest, annotated with `testing`'s `@PhoneSuite` so the gate leaves it out, §11):
  - Reads the instrumentation argument `photoDir`, a folder on the device. When it is absent, the test skips with `assumeTrue` and the message "photoDir not given: real-photo check skipped".
  - Lists the folder and reads each file through `InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("ls -1 <dir>")` and `"cat <dir>/<name>"`, which run as the shell user, so the test APK needs no storage permission. Each file is streamed twice: once for `testing`'s walker to take the primary image's scan data and structure, once through the same `CleanEngine` path the flow uses into a file-backed `MediaSaver` in the test's own cache. Nothing is written to the phone's `Pictures/` or MediaStore.
  - For each file it checks: the copy's scan data equals the input's byte for byte; the copy ends at its primary EOI with nothing after; no APP1 EXIF or XMP, no APP11, no MPF, no ISO 21496-1 APP2, no COM, no APP13 in the copy (the walker); `ExifInterface` on the copy finds none of the tags it knows except an orientation field when the input's was not 1; an ICC profile is present when the input had one.
  - It prints, per file, only the file name, the pixel size, the input and output byte counts and PASS or FAIL. A failure message names the file and the segment kind or tag name, never a tag's value. Each output is deleted after its check.

## 6. Validation and acceptance

- `node scripts/check-task.mjs T09` exits 0.
- `node scripts/check-task.mjs T09 --device` exits 0 on the phone AVD.

**JVM unit tests** (fast, outside the case count):

- `MetaWordingTest`: every kind alone; all together in order; orientation kept and removed; nothing; the HEIC lines; capitalisation and punctuation.
- `CleanFileNameTest`: `PXL_20261201_123456789.jpg` to `PXL_20261201_123456789_clean.jpg`; `.JPG` kept; `.jpeg` kept; a PNG named `.jpg` gets `.png`; HEIC to `.jpg`; no name; unsafe characters; 300 characters.
- `HeicReportMappingTest`: a fake `TagSource` with GPS, make, date and a thumbnail gives location, camera, dates, thumbnail; with no tags gives nothing.
- `CleanQueueTest`: order kept; a failure in the middle and the rest done; Stop keeps finished copies and removes the current one; a restored queue does not redo finished items.

**Device cases for OUT-5** (at most three: two in the gate on the phone AVD and one in the phone suite). All use generated pictures with fabricated metadata from `testing`, delivered as content URIs; the files they save are also read by OUT-4's two parsers.

| Case | Where | Does and reads | Planted fault that must make it fail once |
|---|---|---|---|
| `CleanFlowTest.cleansJpegPngWebpAndShares` | Phone AVD (gate) | Inputs: an Ultra-HDR-like JPEG (EXIF with GPS, make, model and dates, XMP and extended XMP, APP11 JUMBF, ICC, MPF, ISO 21496-1 APP2, an EXIF thumbnail, a trailing gain-map JPEG with its own XMP and EXIF), a JPEG stored sideways (orientation 6, GPS), a PNG with `eXIf`, `iTXt` XMP, `tEXt` and `iCCP`, a WebP with `EXIF`, `XMP ` and `ICCP`. Reads each card's report text on screen against the expected wording and the Ultra HDR line. Clean. For each: a MediaStore row named `pbtest_<name>_clean.<ext>`; the JPEG copies' scan data equal the inputs' and end at the primary EOI; the PNG and WebP copies decode to pixels equal to the inputs' decode; the walker and `ExifInterface` find nothing, except the orientation field alone in the sideways copy; ICC present; the sources' hashes unchanged. Share: Espresso-Intents captures `ACTION_SEND_MULTIPLE` with the four URIs in `EXTRA_STREAM` and `ClipData` and the read grant; a receiving test activity reads each URI and its hash equals the row's | `CleanEngine` copies the input to the output without calling the stripper |
| `CleanFlowTest.heicUnreadableUnsupportedAndEmpty` | Phone AVD (gate) | Inputs: a HEIC with EXIF (GPS, make, date), a truncated JPEG, a GIF, a JPEG with no metadata. Reads the screen: the HEIC card's lines and its checkbox; "cannot be read"; "Not a supported picture. Supported: ..."; "Carries no metadata". Ticks "Make a JPEG copy"; Clean. The HEIC's copy is `pbtest_<name>_clean.jpg`, starts with the JPEG SOI, decodes upright with the HEIC's dimensions (pixel probe of the fixture's marked corner), and both parsers find no metadata; the empty JPEG's copy has the same scan data; the two bad files produced no row and the others went on. If `testing` cannot supply a HEIC on this emulator, the HEIC part skips with the fixture's stated reason and the rest runs | The HEIC branch is sent to the stripper (a `.jpg` that is HEIC inside: the SOI check fails) |
| `RealPhotosCleanTest.cleansRealPhotos` | The phone, through `node scripts/device-suite.mjs --phone`, run by the orchestrator | As in M4: scan data identical, ends at the primary EOI, gain map and every metadata segment gone, ICC kept, on the operator's Ultra HDR photos | Proven on the emulator with the planted fault of the first case and a generated folder passed as `photoDir` (the executor pushes generated fixtures through `scripts/device.mjs`, never the operator's photos) |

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
- 2026-12-17. The phone-suite class reads the photo folder through `executeShellCommand` as the shell user and writes nothing outside its cache. Why: the test APK holds no storage permission (PL-3 forbids one in the app, and the test APK should not add one), and writing copies of the operator's photos to `Pictures/` would put them in the gallery and its backups.

## 11. Contract change requests

State: proposed, to be folded into T00 before it runs.

1. **`core/model` `MetaReport.kt`.** (a) The format enum includes `HEIF` (and `UNKNOWN`), so a HEIC is identified without being cleanable. (b) `kept: Set<MetaKind>`: the kinds a lossless clean keeps (only orientation, for a sideways-stored picture, D-07), so the wording can say "kept". (c) A public constructor, so T09 can build the HEIC report from `ExifInterface`. Why: OUT-5's report for every case without guessing.
2. **`core/model`: an unedited document.** `EditDoc.unedited(source: SourceRef, sourceSize: IntSize)` (identity geometry, scale 1, no marks). Why: the HEIC copy goes through the export, and T09 should not know the crop's conventions.
3. **`core/model` `SessionCodec`: a `SourceRef` alone.** Encode and decode a single `SourceRef` to a string. Why: `SavedStateHandle` holds the flow's refs across process death.
4. **`contracts` `Imaging.kt`.** (a) `open(uri)` returns `Opened(ref, displayName: String?, mimeType: String, bytes: Long, width: Int, height: Int)` or a typed failure (`Unsupported(mimeType)`, `Unreadable`), the same request as T07's 5. (b) `fun openInput(ref: SourceRef): InputStream` on the stored bytes of a single-file ref. Why: the stripper reads the original bytes as a stream; the report needs the name and type.
5. **`contracts` `MediaSaver.kt`: a streaming save.** `suspend fun saveStream(displayName: String, mimeType: String, width: Int?, height: Int?, write: suspend (OutputStream) -> Unit): SavedPicture`, with the same never-overwrite and returned-name rule as T08's request 3, and the pending row removed if `write` throws or is cancelled. Why: a 50 MP JPEG need not be held in memory to be cleaned ("streams where avoidable").
6. **`contracts` share helper.** As T08's request 5.
7. **`testing` fixtures and helpers.**
   - JPEG with everything, Ultra-HDR-like: EXIF (GPS, make, model, dates, software, artist), XMP and extended XMP, IPTC (APP13), COM, EXIF thumbnail, ICC, MPF, APP11 JUMBF, ISO 21496-1 APP2, a trailing gain-map JPEG with its own XMP and EXIF; orientation 1 and 6 variants; a known list of the kinds it carries.
   - PNG with `eXIf`, `iTXt` (XMP), `tEXt`, `zTXt`, `tIME`, `iCCP`; WebP (VP8X) with `EXIF`, `XMP `, `ICCP`.
   - A JPEG with no metadata; a truncated JPEG; a GIF.
   - A HEIC with EXIF (GPS, make, date) and a marked corner, by whatever means T00 can produce one (a generated or public-domain file with its source recorded), or a stated reason why none is available on an emulator.
   - All served as content URIs with display names starting `pbtest_`.
   - The independent marker and chunk walker (`architecture.md` §6, OUT-4): segment list, the primary image's scan bytes, the primary EOI offset, trailing bytes; PNG and WebP chunk lists.
   - A file-backed `MediaSaver` fake; a MediaStore helper that lists and deletes rows by prefix; a receiving `ACTION_SEND`/`ACTION_SEND_MULTIPLE` test activity that records URIs and hashes.
   - The `@PhoneSuite` annotation.
8. **`scripts`.** (a) `device-suite.mjs --phone` pushes the photo folder to a device folder (for example `/data/local/tmp/photo-bench-photos/`, readable by the shell user), runs `am instrument -e class <pkg>.RealPhotosCleanTest -e photoDir <that folder>` on the phone only, prints the test's lines, and deletes the folder afterwards, as `architecture.md` §6 requires. (b) The gate's and `check-task.mjs --device`'s instrument runs pass `-e notAnnotation <pkg>.PhoneSuite`. (c) A way for the executor to push generated fixture files to a device folder (`device.mjs push --on phone <local> <device dir>`) to prove the phone-suite class on the emulator.
9. **Build (T00, `feature/clean/build.gradle.kts`):** `core/meta`, `androidx-exifinterface`, `lifecycle-viewmodel-compose` and `lifecycle-viewmodel-savedstate`, `androidx-test-espresso-intents` for androidTest, and `imaging` for androidTest and the debug host only.

## 12. Outcomes and retrospective

Not started.
