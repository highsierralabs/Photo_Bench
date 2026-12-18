---
id: T08-save
title: The save sheet
status: draft        # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T00, T04]
owns:
  - plans/T08-save.md
  - feature/save/src/**
reads:
  - architecture.md
  - AGENTS.md
  - docs/BRIEF.md
  - core/model/**
  - contracts/**
  - ui/common/**
  - testing/**
  - imaging/**
  - plans/T04-imaging.md
updated: 2026-12-17
---

# T08: The save sheet

## 1. Purpose

A user can save the picture as JPEG with a quality or as PNG, with the choice remembered; ask for a maximum file size and see the size and quality before saving; be told when a target cannot be met and take the offered downscale; see when the pixel cap scaled the picture; and share the saved file (OUT-1 to OUT-3, OUT-6, PF-2).

## 2. Context and orientation

- **Module:** `feature/save` (Android library, Compose). Package per T00's convention.
- **Done before this task starts** (`depends_on`):
  - **T00:** `core/model` (`EditDoc`, `SourceRef`, `Limits`: cap 64,000,000 px, quality floor 40, default quality 92), `contracts` (`Imaging`, `MediaSaver`, `Services`), `ui/common` (theme, tools layout), `testing` (generated pictures, fakes, device helpers), the scripts.
  - **T04 (`imaging`):** the export (decode at the needed scale, paint, encode, strip, D-05), the size search (bisection on quality between the floor and 100, at most 7 full-size encodes, D-06: the file saved is the encode that was measured), the downscale offer's arithmetic (bisection on scale at quality 80), and `MediaSaver` (a pending MediaStore row under `Pictures/Photo Bench/`, made visible when complete, removed on failure). T04's plan had no body when this was written; the shapes below are what this plan relies on and are filed in §11.
- **Costs that shape the sheet** (`architecture.md` §2.2 and §5, measured on the phone): a 50 MP JPEG encode 0.33 to 0.85 s; a save at quality 92 about 1.5 s; the target-size search about 4 s; a 50 MP PNG 13 to 17 s and 30 to 67 MB. The emulator is about 2.5 times slower.
- **Where it sits:** the editor (T05) and the sheet do not know each other. The app (T10) shows the sheet over the editor, passing the `EditDoc` to save. A join reaches the sheet as an `EditDoc` whose source is a `JoinDoc` (D-04).
- **Terms.** *Quality mode*: JPEG at a chosen quality, or PNG; no size limit. *Target mode*: a maximum size in bytes; JPEG quality is searched. *Estimate*: the encode run in target mode before the user confirms, held as an encoded file until saved or discarded. *Plan*: the output pixel size and whether the cap scaled it, known without pixels.
- **Units.** 1 KB = 1,000 bytes and 1 MB = 1,000,000 bytes, for targets and for every size shown (§10).

## 3. Scope

- **Owns:** `feature/save/src/**` (main, test, androidTest, the debug host).
- **Read-only:** everything else; `feature/save/build.gradle.kts` is T00's.
- **Non-goals:**
  - Encoding, the stripper, the size search, the downscale arithmetic, MediaStore (T04).
  - Where the sheet is shown and how it is dismissed into the editor (T10); the editor itself (T05).
  - Process-death restore of a running save (not restored, PL-4). The sheet's settings survive rotation and process death; a running estimate or save does not survive process death.
  - Metadata checks of the saved file beyond reading it back in the device cases (OUT-4 is checked on every saved file by the suite's parsers; the stripper is T02's and T04's).

## 4. Interfaces

### Consumes

| From | What |
|---|---|
| `core/model` `EditDoc.kt`, `Limits.kt` | The document; the cap, the floor, the default quality |
| `contracts` `Imaging.kt` | `plan(doc)`, `export(doc, request, onProgress)` with the result kinds of §11; cancellation by cancelling the calling coroutine |
| `contracts` `MediaSaver.kt` | Save an encoded file as a new picture with a requested display name; returns the saved picture (§11) |
| `contracts` `Services.kt` | The composition local |
| `contracts` share helper | Build the `ACTION_SEND` chooser intent with the read grant (§11) |
| `ui/common` | Theme, the tools layout, `Formats.bytes`, `Formats.dimensions`, `capNotice` (§11) |

### Provides (public API of `feature/save`, for T10)

- `@Composable fun SavePanel(doc: EditDoc, onSaved: (SavedPicture) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier)`.
  A self-contained panel: it obtains `Services` from the composition local and its own `SaveViewModel` keyed by the document, so T10 passes only the document and two callbacks. It lays itself out as a scrollable column at most 480 dp wide, meant for the tools area of `ui/common`'s layout: under the picture on a narrow window (it fits in about half the height and scrolls beyond), beside it on a wide one. T10 may also put it in a modal bottom sheet; it needs no particular container.
  - `onSaved` fires once per saved file, with `SavedPicture` from `contracts` (URI, final display name, byte count, width, height, MIME type). The panel stays open on its result view (Share, Done) until `onClose`.
  - `onClose` fires on Done, on the close button, and on back while nothing is running. While an estimate or a save runs, back cancels it first.
- `fun saveFileName(sourceDisplayName: String?, isJoin: Boolean, format: SaveFormat, now: java.time.LocalDateTime): String` (public for T10's end-to-end checks; pure). See M3.
- Nothing else public.

## 5. Plan of work

**M1. The estimate and save state machine (riskiest).** Goal: in target mode the search runs before the user confirms, shows progress, can be stopped, restarts when an input changes, and the confirmed save writes exactly the encode that was measured.

States of `SaveViewModel` (one `StateFlow<SaveUiState>`):

| State | Entered when | Shown | Leaves to |
|---|---|---|---|
| `Editing(settings, plan)` | Open; any change in quality mode | Controls; the plan's dimensions; the cap notice if capped | `Saving` (Save in quality mode); `Estimating` (target mode, after the debounce) |
| `Estimating(step, of, lastQuality, lastBytes)` | Target mode on, or the target changed, 400 ms after the last change | "Finding the highest quality under 2 MB: step 3 of 7 (quality 70 gave 2.4 MB)", a progress bar, Stop | `Fits`, `Unreachable`, `Editing` (Stop or a change) |
| `Fits(quality, bytes, width, height, encoded)` | The search found a quality | "It will be 1.94 MB (1,941,233 bytes) at quality 87, 4,000 x 3,000"; Save | `Saving`; `Estimating` on a change |
| `Unreachable(floorBytes, offer)` | Even the floor is over the target | "2 MB cannot be reached at 12,000 x 9,000: at the lowest quality (40) it is 3.1 MB." and the offer: "Scaled to 8,400 x 6,300 it fits at quality 80: 1.97 MB." with "Save scaled" | `Saving` (Save scaled, writing the offer's own encode); `Estimating` on a change |
| `PngTarget` | PNG with target mode on | The PNG explanation and its two offers (M2) | `Estimating` (either offer) |
| `Saving(phase, fraction)` | Save | Phase line ("Drawing", "Encoding", "Writing"), progress, Cancel | `Saved`; `Failed`; `Editing` (Cancel: T04 removes the pending row) |
| `Saved(picture)` | MediaSaver returned | Name, size, dimensions, Share, Done | `onClose` |
| `Failed(message)` | Export or save threw | The message, Try again | `Editing` |

The work:
- A change to the target, format or document cancels the running job, deletes its held encode, and (in target mode) starts a new estimate after the debounce. Stop leaves target mode on with a "Find size" button.
- Saving from `Fits` or `Unreachable` hands the held encoded file to `MediaSaver`; it never encodes again (D-06). Saving in quality mode runs one export, then the save.
- A held encode lives in T04's export cache; the ViewModel deletes it on change, on close (`onCleared`) and after it is saved.
- Unit tests drive the ViewModel's logic through a fake `Imaging` whose export suspends on a gate the test opens, so the order of events is controlled without `kotlinx-coroutines-test` (not in the catalog; §10).

Proof: `SaveStateMachineTest` passes (§6).

**M2. The panel.** Goal: every control and line of OUT-2, OUT-3 and PF-2 on screen, at phone and wide sizes.
- Format: segmented button JPEG | PNG. Under PNG a line: "PNG keeps every pixel exactly. At this size it is slow (about 15 s) and large." when the plan is above 20 MP, otherwise "PNG keeps every pixel exactly."
- Quality: a slider 10 to 100, default 92, its value shown; JPEG only; hidden in target mode (the search chooses).
- Target size: a switch "Limit file size"; chips 500 KB, 1 MB, 2 MB, 5 MB, 10 MB and "Other"; "Other" opens a number field (digits and one decimal point) with a KB | MB toggle. Accepted range 10 KB to 100 MB; outside it the field says "Between 10 KB and 100 MB" and no estimate runs.
- PNG with a target (`PngTarget`): "A PNG keeps every pixel, so its size cannot be squeezed to a limit." Offers: "Save as JPEG under 2 MB" (switches the format to JPEG for this save and estimates) and "Make it smaller and keep PNG" (asks T04 for the PNG downscale that fits, §11, with progress and Stop, then shows its dimensions and size before Save).
- Dimensions line from `Imaging.plan(doc)`: "4,000 x 3,000 (12 MP)". When the plan is capped, the cap notice from `ui/common` above the Save button: the uncapped and the saved dimensions. The notice is shown before any save starts (PF-2).
- Buttons: Save (quality mode), Save (enabled in `Fits`), Save scaled (in `Unreachable`), Stop, Cancel, Share, Done, Try again.
- Layout: a scrollable column; on a narrow window the Save button row is pinned at the bottom of the panel so it never scrolls away.
- Debug host: a generated picture shown by `ui/common`'s tools layout with the panel in the tools area, real `Services` from T04's factory.

Proof: screenshots of the debug host at phone portrait and landscape and on a wide window, in light and dark, in each state (`Editing`, `Estimating`, `Fits`, `Unreachable`, `PngTarget`, `Saving`, `Saved`, the cap notice), opened and described in Progress.

**M3. Remembered choice, name, result and Share.** Goal: OUT-1, OUT-2's memory, OUT-6.
- `SaveSettingsStore` (internal interface) with one implementation over `SharedPreferences` (file `save_settings`, private mode): format, JPEG quality, the last target in bytes, and whether target mode was on. Written when a save succeeds, not on every slider move, so an abandoned experiment does not become the default. Read when the panel opens. A test-only in-memory implementation for unit tests.
- Name (`saveFileName`): `<base>_edited.jpg` or `.png`, where `<base>` is the source's display name without its extension, with characters outside letters, digits, space, `-`, `_`, `.` and `(` `)` replaced by `_`, cut to 100 characters. A join: `Join_yyyyMMdd_HHmmss`. No display name: `Photo_yyyyMMdd_HHmmss_edited`. Collisions are `MediaSaver`'s to resolve (§11); the result view shows the name MediaStore finally stored.
- Result view: "Saved to Pictures/Photo Bench as IMG_1234_edited.jpg", "1.94 MB, 4,000 x 3,000", Share, Done.
- Share: the chooser intent from the share helper (`ACTION_SEND`, the MIME type, `EXTRA_STREAM` the saved URI, `ClipData` with it, `FLAG_GRANT_READ_URI_PERMISSION`), started from the panel's context.

Proof: `SaveFileNameTest` and `SaveSettingsStoreTest` pass; the device cases of §6 pass.

**M4. Acceptance.** All §6 cases; each device case seen to fail on its planted fault; the human-check list in the report.

## 6. Validation and acceptance

- `node scripts/check-task.mjs T08` exits 0.
- `node scripts/check-task.mjs T08 --device` exits 0 on the phone AVD.

**JVM unit tests** (fast, outside the case count):

- `SaveStateMachineTest`: `qualityModeSavesOnce`, `targetModeEstimatesAfterDebounce`, `changeDuringEstimateCancelsAndRestarts`, `stopLeavesTargetModeOnWithFindSize`, `fitsSavesTheHeldEncodeWithoutEncodingAgain` (the fake counts encodes), `unreachableSavesTheOffersEncode`, `pngWithTargetShowsExplanationAndNoEncode`, `cancelDuringSaveReturnsToEditing`, `failureShowsMessageAndRetry`, `heldEncodesAreDeletedOnChangeAndClose`.
- `TargetInputTest`: presets to bytes; typed "1.5 MB" is 1,500,000; "0", "abc", "200 MB" and "5 KB" refused.
- `SaveFileNameTest`: base from `PXL_20261201_123456789.jpg`; a name without extension; a join; no name; unsafe characters; a 300-character name.
- `SaveSettingsStoreTest` over the in-memory store: defaults JPEG 92, target off; written only on success.

**Device cases** (phone AVD, at most three per commitment; generated pictures from `testing`, built once per run):

| Case | Commitment | Does and reads | Planted fault that must make it fail once |
|---|---|---|---|
| `SavePanelTest.defaultJpegSavesNewFileAndShares` | OUT-1, OUT-2 (default), OUT-6 | Opens the panel on a generated test card from a content URI; checks the controls read JPEG and 92; hashes the source; saves; a new MediaStore row exists under `Pictures/Photo Bench/` with the shown name; the saved file starts with the JPEG SOI and decodes to the card's dimensions, and its pixels match the card's colours at five probes within 8 of 255; the source hash is unchanged. Then Share: Espresso-Intents captures the chooser, its inner intent is `ACTION_SEND` with that URI in `EXTRA_STREAM` and in `ClipData`, with `FLAG_GRANT_READ_URI_PERMISSION`, and a receiving test activity in the test APK reads the URI and its bytes' hash equals the row's | The default quality is 80 instead of 92 (the control reads 80) |
| `SavePanelTest.pngIsRememberedAcrossRecreate` | OUT-2 | Chooses PNG, saves (a small picture, so PNG is fast); recreates the host activity with `ActivityScenario.recreate()`; the reopened panel shows PNG selected; the stored preference reads PNG; the saved file starts with the PNG signature | The store is written but never read on open |
| `SavePanelTargetTest.threeTargetsFit` | OUT-3 | A 6 MP noise picture (JPEG at quality 92 is several MB). For 500 KB, 1 MB and 2 MB: the panel shows "It will be N ... at quality Q" before Save; after Save the file's byte count equals N and is at most the target; an export of the same document at Q+1 (when Q < 100) is over the target | The search result's quality is reported one lower than the encode it saved |
| `SavePanelTargetTest.unreachableTargetOffersDownscale` | OUT-3 | Target 50 KB on the same picture: the panel shows the floor's size and the offer's dimensions, quality and size; Save scaled; the file is at most 50 KB and has the offered dimensions | "Save scaled" writes the unscaled floor encode |
| `SavePanelTargetTest.pngWithTargetExplainsAndOffers` | OUT-3 | PNG with a 1 MB target: the explanation and both offers are shown and nothing is encoded; "Save as JPEG under 1 MB" leads to `Fits` and a saved JPEG at most 1 MB | The PNG branch is skipped and an estimate runs as PNG |
| `SavePanelCapTest.capNoticeBeforeSaveAndSavedDimensions` | PF-2 | A document whose output is over the cap (a generated 4,000 x 3,000 card with output scale 2.4 in `EditDoc`, about 69 MP); the notice is on screen before Save, with the two sizes equal to `Imaging.plan`'s; after Save the file's dimensions equal the notice's scaled size | The notice shows the uncapped size twice |

A receiving activity in the same test APK shares the app's user id, so its read does not prove the grant works across apps; that is T10's end-to-end check with the installed app, or a named gap (noted in the report).

If `SavePanelCapTest`'s 64 MP export runs the emulator out of memory, that is a PF-1 finding for T04, reported with the numbers; the case is not shrunk.

**What must be seen** (screenshots opened and described in Progress): every state of M2 at phone portrait and landscape and on a wide window, in light and dark; the panel under a picture on the phone with the Save row visible without scrolling.

**Human checks:** whether "It will be ... at quality ..." reads as a promise a user trusts; whether the search's 4 s on a 50 MP photo feels acceptable with the progress line (the phone); a target-size save checked against a real site's limit (the operator's checklist, `docs/BRIEF.md` §7); the Share sheet opening other apps with the file (the phone).

## 7. Idempotence and recovery

- Device cases delete the MediaStore rows they created (by URI) and their cached encodes in teardown; a failed run leaves at most rows in the emulator's `Pictures/Photo Bench/`, which the next run's setup deletes when their names start with the test prefix `pbtest_`.
- Clearing the debug host's data resets the remembered choice.
- Never `connectedAndroidTest` or `connectedCheck`; device cases run only through `check-task.mjs T08 --device`.
- Scratch in `.tmp/T08/`.

## 8. Progress

- [ ] M1 The estimate and save state machine
- [ ] M2 The panel
- [ ] M3 Remembered choice, name, result and Share
- [ ] M4 Acceptance

Failed repairs: none

## 9. Surprises and discoveries

None yet.

## 10. Decision log

Numbers are starting values the executor may move with an entry here.

- 2026-12-17. Target-mode search runs automatically 400 ms after the last change, not on a button. Why: OUT-3 says the size and quality are shown before saving; a debounced run gives that without an extra tap, and at about 4 s on 50 MP the cost is acceptable.
- 2026-12-17. Quality mode shows no size before saving. Why: OUT-3 asks for it in target mode only; an encode per slider move would cost up to 0.85 s each at 50 MP for a number nobody asked for.
- 2026-12-17. Decimal units (1 KB = 1,000 bytes). Why: an upload limit written "2 MB" may mean 2,000,000 or 2,097,152 bytes; staying under the smaller one keeps "never larger than the target" true for either.
- 2026-12-17. The remembered choice is format, quality, last target and target-mode on or off, in `SharedPreferences` behind an internal interface in this module, written on a successful save. Why: the platform's own store, no new library, nothing another module needs; written on success so an abandoned try is not remembered.
- 2026-12-17. Saved name `<original base>_edited.<ext>`, `Join_<date>_<time>` for a join, collisions resolved by `MediaSaver`. Why: the user finds the copy beside the original's name; `_clean` is reserved for OUT-5's unedited copies.
- 2026-12-17. Quality slider 10 to 100. Why: the floor of 40 bounds the search, not the user's own choice.
- 2026-12-17. Typed targets from 10 KB to 100 MB.
- 2026-12-17. The PNG slowness line shows above 20 MP.
- 2026-12-17. Unit tests use a gated fake instead of `kotlinx-coroutines-test`, which is not in the catalog. If T00 adds the test artifact of the coroutines version Compose already brings, the tests may use it.

## 11. Contract change requests

State: proposed, to be folded into T00 before it runs.

1. **`contracts` `Imaging.kt`: `plan`.** `fun plan(doc: EditDoc): OutputPlan`, `OutputPlan(width, height, uncappedWidth, uncappedHeight, capped: Boolean)`, pure and cheap, computed by the same code the export uses. Why: PF-2's notice must show before saving, and the sheet must not do T03's or T01's maths.
2. **`contracts` `Imaging.kt`: export request and result.**
   `ExportRequest = Quality(format: JPEG|PNG, quality: Int) | JpegTarget(maxBytes: Long) | PngTarget(maxBytes: Long)`.
   `ExportResult = Encoded(file: EncodedFile, format, quality: Int?, width, height, bytes: Long) | Unreachable(floorBytes: Long, offer: Encoded) | Failed(message)`.
   `EncodedFile` is a cache file T04 owns, with `delete()`. For `PngTarget` T04 returns the downscaled PNG that fits as `Encoded`. Progress: `onProgress(ExportProgress)` with `phase` (decoding, drawing, encoding, searching, writing), `step` and `of` for the search, and the last tried quality and size. Cancellation by cancelling the coroutine, which deletes partial files.
   Why: OUT-3's "shows the size and quality before saving" and D-06 need the measured encode to be held and saved later; the unreachable offer must be its own measured encode; §4 does not define PNG with a target.
3. **`contracts` `MediaSaver.kt`: save from a file, a resolved name, the result.**
   `suspend fun save(file: EncodedFile, displayName: String, mimeType: String, width: Int, height: Int): SavedPicture`, `SavedPicture(uri: Uri, displayName: String, bytes: Long, width: Int, height: Int, mimeType: String)`. `displayName` is the wish; `MediaSaver` never overwrites: it inserts into `Pictures/Photo Bench/` and returns the name MediaStore stored (MediaStore appends a number on a clash `[M]`; T04 confirms on the emulator and on Android 10). Why: OUT-1 "never overwritten", and the result line shows the true name. T09 asks for a streaming variant of the same call.
4. **`core/model` `SourceRef`: the display name.** The stored-file `SourceRef` carries the original's display name (from `OpenableColumns.DISPLAY_NAME`) when the sender gave one, or null. Why: the saved name is derived from it, and after process death the original URI is gone.
5. **`contracts` share helper.** `fun shareIntent(uris: List<Uri>, mimeType: String): Intent` returning the chooser: `ACTION_SEND` for one, `ACTION_SEND_MULTIPLE` for several, `EXTRA_STREAM`, `ClipData` of all URIs, `FLAG_GRANT_READ_URI_PERMISSION`. Why: T08 and T09 both share and may not depend on each other.
6. **`ui/common` formats and the cap notice.** `Formats.bytes(n)` ("1.94 MB", decimal), `Formats.dimensions(w, h)`, `Formats.megapixels(w, h)`, `capNotice(natural, output)`. Shared with T07 (its request 7) so the join screen and the sheet say the same thing.
7. **`testing` fixtures.** A noise picture of a given size (JPEG at 92 several MB at 6 MP); test cards of given size and colours; content URIs with display names that start with `pbtest_` (so every file saved from them can be found and deleted by prefix); a receiving activity for `ACTION_SEND` in the test APK that records the URI and its bytes' hash; a MediaStore helper that lists and deletes rows under `Pictures/Photo Bench/` by name prefix.
8. **Build (T00, `feature/save/build.gradle.kts`):** `lifecycle-viewmodel-compose`; `androidx-test-espresso-intents` for androidTest; `imaging` for androidTest and the debug host only.

## 12. Outcomes and retrospective

Not started.
