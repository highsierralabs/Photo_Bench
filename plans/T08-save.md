---
id: T08-save
title: The save sheet
status: done         # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T00, T04, T13]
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
  - plans/T00-foundation.md
  - plans/T13-ui-common.md
  - plans/T04-imaging.md
updated: 2026-12-18
---

# T08: The save sheet

## 1. Purpose

A user can save the picture as JPEG with a quality or as PNG, with the choice remembered; ask for a maximum file size and see the size and quality before saving; be told when a target cannot be met and take the offered downscale; see when the pixel cap scaled the picture; and share the saved file (OUT-1 to OUT-3, OUT-6, PF-2).

## 2. Context and orientation

- **Module:** `feature/save` (Android library, Compose). Package `com.highsierralabs.photobench.feature.save`; test APK `com.highsierralabs.photobench.feature.save.test` (T00 §4.1).
- **Done before this task starts** (`depends_on`):
  - **T00:** `core/model` (`EditDoc`, `SourceRef`, `Limits`: `PIXEL_CAP` 64,000,000 px, `QUALITY_FLOOR` 40, `DEFAULT_QUALITY` 92, `TARGET_PRESETS_BYTES`, `SAVE_RELATIVE_PATH`), `contracts` (`Imaging`, `OutputPlan`, `ExportRequest`, `ExportResult`, `EncodedFile`, `ExportProgress`, `MediaSaver`, `SavedPicture`, `shareIntent`, `Services`), `testing` (generated pictures, fakes, device helpers, `HostActivity`, `ShareReceiverActivity`), the scripts. The shapes are `plans/T00-foundation.md` §4.
  - **T13 (`ui/common`):** `PhotoBenchTheme`, `BenchScaffold`, `Formats` (`bytes`, `bytesExact`, `dimensions`, `megapixels`, `capNotice`), `BenchIcons` (`pb_ic_*`), the `pb_*` strings (`plans/T13-ui-common.md` §4).
  - **T04 (`imaging`):** the export (decode at the needed scale, paint, encode, strip, D-05), the size search (bisection on quality between the floor and 100, at most 7 full-size encodes, D-06: the file saved is the encode that was measured), the downscale offer (bisection on scale at quality 80), the PNG target, `plan`, and `MediaSaver` (a pending MediaStore row under `Pictures/Photo Bench/`, made visible when complete, removed on failure, never overwriting). `plans/T04-imaging.md` §4 says how each behaves.
- **Costs that shape the sheet** (`architecture.md` §2.2 and §5, measured on the phone): a 50 MP JPEG encode 0.33 to 0.85 s; a save at quality 92 about 1.5 s; the target-size search about 4 s; a 50 MP PNG 13 to 17 s and 30 to 67 MB. The emulator is about 2.5 times slower.
- **Where it sits:** the editor (T05) and the sheet do not know each other. The app (T10) shows the sheet over the editor, passing the `EditDoc` to save. A join reaches the sheet as an `EditDoc` whose source is a `SourceRef.Join(doc, layout)` (D-04).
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
| `core/model` `EditDoc.kt`, `Limits.kt` | The document (`source.displayName` for a `SourceRef.File`); the cap, the floor, the default quality, the target presets |
| `contracts` `Imaging.kt` (T00 §4.4.3) | `plan(doc): OutputPlan(size, uncapped, capped)`; `export(doc, request, onProgress)` with `ExportRequest.Quality(format: OutputFormat, quality)`, `JpegTarget(maxBytes)`, `PngTarget(maxBytes)`, results `Encoded(file: EncodedFile)`, `Unreachable(floorBytes, offer: Encoded?)`, `Failed(message)`, progress `ExportProgress(phase, fraction, step, of, lastQuality, lastBytes)`; cancellation by cancelling the calling coroutine (partial files deleted). `EncodedFile(file, format, size, quality)` with `bytes` and `delete()` |
| `contracts` `MediaSaver.kt` (T00 §4.4.4) | `save(file: EncodedFile, displayName): SavedPicture` (`uri`, `displayName` as stored, `bytes`, `size`, `mimeType`); never overwrites; throws `SaveException` |
| `contracts` `Services.kt` | `LocalServices` (`imaging`, `mediaSaver`) |
| `contracts` `Share.kt` (T00 §4.4.8) | `shareIntent(uris, mimeType)`: the chooser with `ACTION_SEND`, `EXTRA_STREAM`, `ClipData` and the read grant; the panel starts it with `context.startActivity` |
| `ui/common` (T13 §4) | `PhotoBenchTheme`; `BenchScaffold` (debug host); `Formats.bytes`, `bytesExact`, `dimensions`, `megapixels`, `capNotice(natural, output, CapSubject)`; `BenchIcons` (`Save`, `Share`, `Close`, `Check`); the `pb_*` strings |

### Provides (public API of `feature/save`, for T10)

- `@Composable fun SavePanel(doc: EditDoc, onSaved: (SavedPicture) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier)`.
  A self-contained panel: it obtains `Services` from the composition local and its own `SaveViewModel` keyed by the document, so T10 passes only the document and two callbacks. It lays itself out as a scrollable column at most 480 dp wide, meant for the tools area of `ui/common`'s layout: under the picture on a narrow window (it fits in about half the height and scrolls beyond), beside it on a wide one. T10 may also put it in a modal bottom sheet; it needs no particular container.
  - `onSaved` fires once per saved file, with `SavedPicture` from `contracts` (URI, final display name, byte count, `size: IntSize?`, MIME type). The panel stays open on its result view (Share, Done) until `onClose`.
  - `onClose` fires on Done, on the close button, and on back while nothing is running. While an estimate or a save runs, back cancels it first.
- `fun saveFileName(sourceDisplayName: String?, isJoin: Boolean, format: OutputFormat, now: java.time.LocalDateTime): String` (public for T10's end-to-end checks; pure). See M3.
- Nothing else public.

### As built (2026-12-17)

- `SavePanel(doc, onSaved, onClose, modifier)` and `saveFileName(sourceDisplayName, isJoin, format, now)` exactly as above.
- Also public: `object SaveTags` (the panel's test tags, for T10's end-to-end checks: `pb.save.save`, `pb.save.status`,
  `pb.save.result.name`, `pb.save.share`, `pb.save.done`, ...).
- Layout: header, scrolling controls, a footer that never scrolls (cap notice, status, progress, buttons). The footer is
  pinned only under a bounded height: inside a scrolling container pass `Modifier.heightIn(max = ...)` (`BenchScaffold`'s
  controls slot is one); given an exact height (`Modifier.height(...)`, a side panel) the controls fill what the footer
  leaves, so the buttons sit at the bottom. Width at most 480 dp.
- The panel needs an Activity context (Share calls `startActivity` on `LocalContext`) and `LocalServices`.
- Version 1.1 (M5): `SaveTags.NAME` (the field), `NAME_SUFFIX`, `NAME_MESSAGE` (the supporting text, merged into the
  field's node: read it with `useUnmergedTree = true`), `RESULT_TAKEN`. No public signature changed; `saveFileName` gives
  the same names as before, except that a default never starts with a dot (`..x.jpg` gave `..x_edited.jpg`, now
  `x_edited.jpg`).

## 5. Plan of work

**M1. The estimate and save state machine (riskiest).** Goal: in target mode the search runs before the user confirms, shows progress, can be stopped, restarts when an input changes, and the confirmed save writes exactly the encode that was measured.

States of `SaveViewModel` (one `StateFlow<SaveUiState>`):

| State | Entered when | Shown | Leaves to |
|---|---|---|---|
| `Editing(settings, plan)` | Open; any change in quality mode | Controls; the plan's dimensions; the cap notice if capped | `Saving` (Save in quality mode); `Estimating` (target mode, after the debounce) |
| `Estimating(step, of, lastQuality, lastBytes)` | Target mode on, or the target changed, 400 ms after the last change | "Finding the highest quality under 2 MB: step 3 of 7 (quality 70 gave 2.4 MB)", a progress bar, Stop | `Fits`, `Unreachable`, `Editing` (Stop or a change) |
| `Fits(encoded: EncodedFile)` (quality, bytes and size are the file's) | The search found a quality | "It will be 1.94 MB (1,941,233 bytes) at quality 87, 4,000 x 3,000"; Save | `Saving`; `Estimating` on a change |
| `Unreachable(floorBytes, offer: EncodedFile?)` | Even the floor is over the target | "2 MB cannot be reached at 12,000 x 9,000: at the lowest quality (40) it is 3.1 MB." and the offer: "Scaled to 8,400 x 6,300 it fits at quality 80: 1.97 MB." with "Save scaled"; with no offer (`null`: no downscale of 16 px or more fits), "No smaller size fits either." and no Save scaled | `Saving` (Save scaled, writing the offer's own encode); `Estimating` on a change |
| `PngTarget` | PNG with target mode on | The PNG explanation and its two offers (M2) | `Estimating` (either offer) |
| `Saving(phase, fraction)` | Save | Phase line from `ExportProgress.phase` ("Drawing", "Encoding", "Writing"), progress, Cancel | `Saved`; `Failed`; `Editing` (Cancel: T04 removes the pending row) |
| `Saved(picture)` | MediaSaver returned | Name, size, dimensions, Share, Done | `onClose` |
| `Failed(message)` | Export or save threw | The message, Try again | `Editing` |

The work:
- A change to the target, format or document cancels the running job, deletes its held encode, and (in target mode) starts a new estimate after the debounce. Stop leaves target mode on with a "Find size" button.
- Saving from `Fits` or `Unreachable` hands the held `EncodedFile` to `mediaSaver.save(encoded, saveFileName(...))`; it never encodes again (D-06). Saving in quality mode runs one `export(doc, ExportRequest.Quality(format, quality))`, then the save. `Estimating` runs `export(doc, ExportRequest.JpegTarget(maxBytes))` and shows each `ExportProgress` of phase `SEARCHING`.
- A held encode lives in T04's export cache; the ViewModel calls its `delete()` on change, on close (`onCleared`) and after it is saved.
- Unit tests drive the ViewModel's logic through a fake `Imaging` whose export suspends on a gate the test opens, with `kotlinx-coroutines-test` (T00 §4.1 puts it on every feature's test classpath), so the order of events is controlled.

Proof: `SaveStateMachineTest` passes (§6).

**M2. The panel.** Goal: every control and line of OUT-2, OUT-3 and PF-2 on screen, at phone and wide sizes.
- Format: segmented button JPEG | PNG. Under PNG a line: "PNG keeps every pixel exactly. At this size it is slow (about 15 s) and large." when the plan is above 20 MP, otherwise "PNG keeps every pixel exactly."
- Quality: a slider 10 to 100, default 92, its value shown; JPEG only; hidden in target mode (the search chooses).
- Target size: a switch "Limit file size"; chips 500 KB, 1 MB, 2 MB, 5 MB, 10 MB and "Other"; "Other" opens a number field (digits and one decimal point) with a KB | MB toggle. Accepted range 10 KB to 100 MB; outside it the field says "Between 10 KB and 100 MB" and no estimate runs.
- PNG with a target (`PngTarget`): "A PNG keeps every pixel, so its size cannot be squeezed to a limit." Offers: "Save as JPEG under 2 MB" (switches the format to JPEG for this save and estimates) and "Make it smaller and keep PNG" (`export(doc, ExportRequest.PngTarget(maxBytes))`, the PNG downscale that fits, with progress and Stop, then shows its dimensions and size before Save).
- Dimensions line from `Imaging.plan(doc).size` with `Formats.dimensions` and `Formats.megapixels`: "4,000 x 3,000 (12 MP)". When `plan.capped`, the cap notice above the Save button: `Formats.capNotice(plan.uncapped, plan.size, CapSubject.JOIN when the source is a SourceRef.Join, else CapSubject.PICTURE)`. The notice is shown before any save starts (PF-2).
- Buttons: Save (quality mode), Save (enabled in `Fits`), Save scaled (in `Unreachable` with an offer), Stop, Cancel, Share, Done, Try again. Icons, where a button has one, are `ui/common`'s `BenchIcons` (`Save`, `Share`, `Close`, `Check`); this module ships none (`architecture.md` D-24), and an icon the set lacks is a contract change request to T13.
- Layout: a scrollable column; on a narrow window the Save button row is pinned at the bottom of the panel so it never scrolls away.
- Debug host (`feature/save/src/androidTest/kotlin/.../feature/save/DebugHostActivity.kt`, extending `testing`'s `HostActivity`; `node scripts/device.mjs host T08 --on phone --extra key=value ...`): a generated picture in `BenchScaffold`'s picture slot with the panel in its controls slot, in `PhotoBenchTheme`, with real `Services` from `ImagingFactory.create(context, FakeMarkPainter, PassThroughStripper)` and a session the host creates.

Proof: screenshots of the debug host at phone portrait and landscape and on a wide window, in light and dark, in each state (`Editing`, `Estimating`, `Fits`, `Unreachable`, `PngTarget`, `Saving`, `Saved`, the cap notice), opened and described in Progress.

**M3. Remembered choice, name, result and Share.** Goal: OUT-1, OUT-2's memory, OUT-6.
- `SaveSettingsStore` (internal interface) with one implementation over `SharedPreferences` (file `save_settings`, private mode; this module's own store, as T00 has no preferences contract, D-T00-25; the app's backup is off, D-22, so it never leaves the device): format, JPEG quality, the last target in bytes, and whether target mode was on. Written when a save succeeds, not on every slider move, so an abandoned experiment does not become the default. Read when the panel opens. A test-only in-memory implementation for unit tests.
- Name (`saveFileName`): `<base>_edited.jpg` or `.png`, where `<base>` is the source's display name without its extension, with characters outside letters, digits, space, `-`, `_`, `.` and `(` `)` replaced by `_`, cut to 100 characters. A join: `Join_yyyyMMdd_HHmmss`. No display name: `Photo_yyyyMMdd_HHmmss_edited`. Collisions are `MediaSaver`'s to resolve (it never overwrites, T00 §4.4.4); the result view shows `SavedPicture.displayName`, the name MediaStore finally stored.
- Result view: "Saved to Pictures/Photo Bench as IMG_1234_edited.jpg", "1.94 MB, 4,000 x 3,000", Share, Done.
- Share: `context.startActivity(shareIntent(listOf(saved.uri), saved.mimeType))` (the chooser with `ACTION_SEND`, the MIME type, `EXTRA_STREAM` the saved URI, `ClipData` with it, `FLAG_GRANT_READ_URI_PERMISSION`), started from the panel's context.

Proof: `SaveFileNameTest` and `SaveSettingsStoreTest` pass; the device cases of §6 pass.

**M4. Acceptance.** All §6 cases; each device case seen to fail on its planted fault; the human-check list in the report.

**M5. Version 1.1 (DC-01): the name field (OUT-7, `architecture.md` §11.1 "Rename").** Goal: the panel shows the file name
it will use in a text field the user can change; the name handed to `MediaSaver` is the one shown; the result says the name
stored.
- **The field.** A single-line text field "File name" in the footer, directly above the buttons (so it is never scrolled
  away and Save is always beside it), with the suffix (`.jpg` / `.png`, from the format choice) as text beside it, outside
  the field. Prefilled with the default base: `saveFileName` (D-32) without its suffix (a new internal `saveBaseName`; the
  public `saveFileName` becomes base + suffix, unchanged for every input it had, except that a default base never starts
  with a dot). The date stamp of a join's or a nameless picture's default is taken when the document is set, not when the
  save is written, so the name shown is the name asked for.
- **Rules** (`SaveName`, pure): leading and trailing spaces trimmed; refused, with one short message under the field and
  Save (and Save scaled) disabled: any of `/ \ : * ? " < > |` (the message names the character), a control character, a
  leading dot, more than 120 characters (after trimming). An empty field (after trimming) saves under the default name; the
  field says so in its supporting text ("Left empty, it is saved as <default>.jpg") and its placeholder is the default
  (the placeholder removed in v1.3, M8).
- **Untouched follows the default.** Until the user edits the text, the field holds the current default (a new document
  gives a new default); a format change changes only the suffix beside it. Once edited (even cleared) the text stays.
- **Keyboard.** IME action Done clears the focus and hides the keyboard. With the keyboard up the panel keeps its height
  where its host does; while the field is focused, the keyboard is up and the panel is under 300 dp tall (a side panel
  above a landscape keyboard), it shows only its footer (status line, field, buttons) as one scrolling column, so the
  message and Save stay reachable by a scroll where they do not fit; the field keeps its place in the composition, so it
  keeps the focus. The debug host's side panel already loses the keyboard's height (its `safeDrawing` padding includes the
  keyboard), as the app's side panel does.
- **Saving.** The controller passes `<name>.<suffix>` to `MediaSaver.save`; the result line shows `SavedPicture.displayName`;
  when it differs from the name asked for, a second line says the asked name was taken and a number was added. The sheet
  never numbers a name itself (T04's saver does).
- **Not restored after process death** (PL-4, text being typed): the name lives in the controller only, not in the
  `SavedStateHandle`; a rotation keeps it (the ViewModel survives); the other inputs behave as before.

Proof: `SaveNameTest` (JVM) and `SaveNameDeviceTest` (device) pass (§6); screenshots of the sheet with the field in
portrait and landscape, with and without the keyboard, opened and described.

**M6. Version 1.1 fixes and polish (2026-12-18, the stranger's report, `.tmp/RUN/v11-fix-common.md`).** All polish (P);
no repair on this list. Started 09:25 by the clock.
- P1 **No suggestions on the name field.** Keyboard options: autocorrect off, capitalisation none, text keyboard (so
  spaces and the emoji key stay); suggestions off by `TYPE_TEXT_FLAG_NO_SUGGESTIONS`, which Compose 1.11.4's
  `KeyboardOptions` cannot set: the field is wrapped in `InterceptPlatformTextInput` (compose-ui, read from the pinned
  AAR) whose request adds the flag to the `EditorInfo`. Seen: the keyboard's suggestion strip before and after.
- P2 [2.10] **Done.** The IME action stays Done. Done saves when the name is valid and the plain Save is the action on
  offer (quality mode, or Fits in target mode); otherwise (a refused name, a search running, an offer or PNG choice,
  saving) it only closes the keyboard. Device: `typedNameIsStoredAndATakenNameIsNumbered` saves its first file by Done;
  `refusedCharacterDisablesSave` presses Done on a refused name and nothing is saved.
- P3 [3.6] **Landscape with the keyboard.** In the compact form (typing in a panel under 300 dp) the field and the
  button sit in one row, and the footer is centred in the space above the keyboard, so Save is whole without a scroll
  and the field is not pressed under the status bar. Seen: debug host landscape with the keyboard, before and after.
- P4 **Portrait band.** The app's portrait sheet (T10's `SaveSheet`, T11's one-height rule) is an exact 60% of the
  screen; with the size limit off the controls end well above the pinned footer. Looked at first in the debug host's
  new `pb.sheet=modal` (the app's sheet, rebuilt in the host); decided in the Decision log.
- P5 [2.10] **Leading spaces.** Checked whether the result line names the stored (trimmed) name; decided in the
  Decision log.
- **Left.**
  - "Limit file size" starting off on every open is the 1.0 design (S-1): a matter of taste for the operator.
  - P4, the portrait band: a matter of taste for the operator, and its lever is outside these paths. The band's size
    is the host's: the app gives the panel an exact 60% of the screen (`app/.../AppRoot.kt` `SaveSheet`, T10's path,
    T11's "one height for every state"), and the tallest common state fills it exactly (seen in the host's app-like
    sheet: the limit on with PNG, the dimensions line clipped under the divider, `before-p-sheet-target.png`). Inside an
    exact height the panel can only move the empty space (under the buttons, or by floating the footer up so the buttons
    jump when the limit is turned on), not remove it. Removing it means a sheet whose height follows the state (the app
    passing `Modifier.heightIn(max = ...)`, under which the panel already wraps its content), which is what T11 turned
    away from because the switch then moves under the finger. Steady sheet with room kept, or a sheet that grows: the
    operator's call, then T10's one-line change.

**M7. Version 1.1 review repairs (2026-12-18, `.tmp/RUN/v11-repair-common.md`; review round 1, finding 3, the save
part).** The field accepted names that imaging's saver rewrites before the insert (`DisplayNames.base`: a trailing dot
dropped, a base over 200 UTF-8 bytes cut), and the result screen called every difference a numbered clash. Rule: the
name typed is the name stored, or the field refuses it with a message saying why.
- `SaveName.check` also refuses a name ending in a dot (after trimming) and a name over `SaveName.MAX_BYTES` = 200 UTF-8
  bytes, the saver's own `DisplayNames.MAX_BASE_BYTES` (the saver applies it to the base before numbering, which leaves
  55 bytes of MediaStore's 255 for " (n).webp"). The other rewrites (`" * : < > ? |`, control characters, a leading
  dot, over 120 characters) were refused already.
- The default base (`baseOf`) is cut to fit the byte cap too, so a prefilled default always passes.
- `SaveWording.takenName` says "was taken, so a number was added" only when the stored name is the asked one with
  " (n)" before the suffix (the saver's and MediaStore's form); any other difference gets a neutral line.
- Tests first, each seen to fail on the code as it was: `SaveNameTest` (JVM: the trailing dot, the byte cap, the
  default, the taken line) and `SaveNameSaverAgreementTest` (device: every name the field accepts in a list of edge
  cases comes back from `DisplayNames.sanitise` unchanged; only a device test can reach imaging).
- Not mine: the `_clean` suffix lost under the byte cap (`feature/clean/CleanFileName.kt`, T09).

**M8. Version 1.3 (DC-04): the empty name field (OUT-7 v1.3 note, `architecture.md` §13.1).** The operator: a cleared
field still showed the old name (the greyed placeholder) until typing began. Goal: a cleared field shows nothing inside it;
the supporting line ("Left empty, it is saved as ...") stays the only place the default appears.
- Cause (read, then confirmed on screen): `NameRow`'s `OutlinedTextField` had `placeholder = { Text(n.defaultBase) }`.
  Removed. The second `OutlinedTextField` (Other's maximum size) has no placeholder; nothing else puts the default back
  in a cleared field: `NameField.edited("")` sets `touched`, `withDefault` keeps a touched text (a new document after a
  recreate), `setFormat` does not touch the name, and the ViewModel survives a configuration change.
- Decisions: no state change, so no new JVM case (`SaveNameTest.untouchedFollowsTheDefaultAndEditedStays` already
  covers a cleared field across a new document); "prefilled and following the default until edited" unchanged.
- Acceptance: new device case `SaveNameDeviceTest.clearedFieldStaysEmpty`: clear the field; its EditableText is empty
  and no node inside the field (unmerged tree) shows the default; the line under it names `<default>.jpg`; PNG chosen:
  still empty, the line names `.png`; the activity recreated (the ViewModel kept, a new document from the host): still
  empty; Save stores `<default>.png`. Seen to fail once with the placeholder put back. Screenshots portrait and landscape
  of a cleared field. `check-task T08 --device --on phone2` exits 0.

## 6. Validation and acceptance

- `node scripts/check-task.mjs T08` exits 0.
- `node scripts/check-task.mjs T08 --device` exits 0 on the phone AVD (it takes the shared emulator's lease).

**JVM unit tests** (fast, outside the case count):

- `SaveStateMachineTest`: `qualityModeSavesOnce`, `targetModeEstimatesAfterDebounce`, `changeDuringEstimateCancelsAndRestarts`, `stopLeavesTargetModeOnWithFindSize`, `fitsSavesTheHeldEncodeWithoutEncodingAgain` (the fake counts encodes), `unreachableSavesTheOffersEncode`, `pngWithTargetShowsExplanationAndNoEncode`, `cancelDuringSaveReturnsToEditing`, `failureShowsMessageAndRetry`, `heldEncodesAreDeletedOnChangeAndClose`.
- `TargetInputTest`: presets to bytes; typed "1.5 MB" is 1,500,000; "0", "abc", "200 MB" and "5 KB" refused.
- `SaveFileNameTest`: base from `PXL_20261201_123456789.jpg`; a name without extension; a join; no name; unsafe characters; a 300-character name.
- `SaveSettingsStoreTest` over the in-memory store: defaults JPEG 92, target off; written only on success.

**Device cases** (phone AVD, at most three per commitment across all plans; generated pictures from `testing`, built once per run, served by `FixtureUris` with names starting `pbtest_`, so every file saved from them starts so too; rows listed with `MediaStoreFixtures.rowsWithPrefix` and removed with `deleteWithPrefix`):

| Case | Commitment | Does and reads | Planted fault that must make it fail once |
|---|---|---|---|
| `SavePanelTest.defaultJpegSavesNewFileAndShares` | OUT-1 (1 of 3, with T04's `MediaSaverTest`), OUT-2 (default; 1 of 2), OUT-6 (1 of 1) | Opens the panel on a generated test card (`TestPictures.card`) from a content URI; checks the controls read JPEG and 92; hashes the source (`SavedFiles.sha256`); saves; a new MediaStore row exists under `Pictures/Photo Bench/` with the shown name; the saved file (`SavedFiles.copyToCache`) starts with the JPEG SOI and decodes to the card's dimensions, and its pixels match the card's colours at five probes within 8 of 255 (`PixelProbe`); the source hash is unchanged. Then Share: Espresso-Intents captures the chooser, its inner intent is `ACTION_SEND` with that URI in `EXTRA_STREAM` and in `ClipData`, with `FLAG_GRANT_READ_URI_PERMISSION`, and `testing`'s `ShareReceiverActivity` reads the URI and its `Received` hash equals the row's | The default quality is 80 instead of 92 (the control reads 80) |
| `SavePanelTest.pngIsRememberedAcrossRecreate` | OUT-2 (2 of 2) | Chooses PNG, saves (a small picture, so PNG is fast); recreates the host activity with `ActivityScenario.recreate()`; the reopened panel shows PNG selected; the stored preference reads PNG; the saved file starts with the PNG signature | The store is written but never read on open |
| `SavePanelTargetTest.threeTargetsFit` | OUT-3 (1 of 3) | A 6 MP noise picture (`TestPictures.noise`; JPEG at quality 92 is several MB). For 500 KB, 1 MB and 2 MB: the panel shows "It will be N ... at quality Q" before Save; after Save the file's byte count equals N and is at most the target; an export of the same document at Q+1 (when Q < 100) is over the target | The search result's quality is reported one lower than the encode it saved |
| `SavePanelTargetTest.unreachableTargetOffersDownscale` | OUT-3 (2 of 3) | Target 50 KB on the same picture: the panel shows the floor's size and the offer's dimensions, quality and size; Save scaled; the file is at most 50 KB and has the offered dimensions | "Save scaled" writes the unscaled floor encode |
| `SavePanelTargetTest.pngWithTargetExplainsAndOffers` | OUT-3 (3 of 3) | PNG with a 1 MB target: the explanation and both offers are shown and nothing is encoded; "Save as JPEG under 1 MB" leads to `Fits` and a saved JPEG at most 1 MB | The PNG branch is skipped and an estimate runs as PNG |
| `SavePanelCapTest.capNoticeBeforeSaveAndSavedDimensions` | PF-2 (1 of 3, with T07's `JoinCapTest`) | A document whose output is over the cap (a generated 4,000 x 3,000 card with `scaleX = scaleY = 2.4` in `EditDoc`, about 69 MP); the notice is on screen before Save, with the two sizes equal to `Imaging.plan(doc)`'s `uncapped` and `size`; after Save the file's dimensions equal the notice's scaled size | The notice shows the uncapped size twice |

**Version 1.1 (M5, OUT-7):**

- JVM `SaveNameTest`: each refused character (`/ \ : * ? " < > |`) refused with a message naming it; a control character;
  a leading dot (also after leading spaces); 120 characters accepted, 121 refused; leading and trailing spaces trimmed;
  empty and blank fields save under the default; the suffix follows the format; the untouched field follows a new
  document's default and a format change leaves the text alone; an edited field keeps its text; the saver is handed the
  shown name plus suffix; Save and Save scaled do nothing while the name is refused; the result's taken-name line.
- Device `SaveNameDeviceTest.typedNameIsStoredAndATakenNameIsNumbered` (OUT-7, 1 of 3 with T10's end-to-end case): type a
  name in the field, save; the MediaStore row's `DISPLAY_NAME` is that name plus `.jpg` and the result says it; Done, open
  again, the same name, save: the stored name carries a number and the result says the asked name was taken. Planted
  fault: the controller passes the default name, not the field's.
- Device `SaveNameDeviceTest.refusedCharacterDisablesSave` (OUT-7, 2 of 3): type a name with `:`; the message under the
  field names it and Save is disabled; nothing is saved; removing it enables Save. Planted fault: the rule lets `:` pass.
- `node scripts/check-task.mjs T08 --device --on phone2` exits 0.

**Version 1.3 (M8, OUT-7 v1.3 note):** device `SaveNameDeviceTest.clearedFieldStaysEmpty`: clear the focused field; its
text is empty and no node inside it shows the default; the line under it names the default; the same after PNG and after a
recreate; Save stores `<default>.png`. Planted fault: the placeholder put back.

`ShareReceiverActivity` is in the same test APK and shares its user id, so its read does not prove the grant works across apps; a test inside one package cannot show that, so sharing into a second app on the emulator is an inspection (`architecture.md` §6, OUT-6).

If `SavePanelCapTest`'s 64 MP export runs the emulator out of memory, that is a PF-1 finding for T04, reported with the numbers; the case is not shrunk.

**What must be seen** (screenshots opened and described in Progress): every state of M2 at phone portrait and landscape and on a wide window, in light and dark; the panel under a picture on the phone with the Save row visible without scrolling.

**Human checks:** whether "It will be ... at quality ..." reads as a promise a user trusts; whether the search's 4 s on a 50 MP photo feels acceptable with the progress line (the phone); a target-size save checked against a real site's limit (the operator's checklist, `docs/BRIEF.md` §7); the Share sheet opening other apps with the file (the phone).

## 7. Idempotence and recovery

- Device cases delete the MediaStore rows they created (`MediaStoreFixtures.deleteWithPrefix`) and their cached encodes in teardown; a failed run leaves at most rows in the emulator's `Pictures/Photo Bench/`, which the next run's setup deletes when their names start with the test prefix `pbtest_` (`Limits.TEST_NAME_PREFIX`).
- Clearing the debug host's data resets the remembered choice.
- Never `connectedAndroidTest` or `connectedCheck`; device cases run only through `check-task.mjs T08 --device`.
- Scratch in `.tmp/T08/`.

## 8. Progress

- [x] M1 The estimate and save state machine (2026-12-17). `SaveController` (plain class over a CoroutineScope, the
  ViewModel holds it) with the phases of M1; a generation counter drops late progress and late results of a superseded run
  (a late result is deleted). `SaveStateMachineTest` 11/11 over `GatedImaging` (every export suspends on a gate the test
  opens) and `RecordingSaver`: `qualityModeSavesOnce`, `targetModeEstimatesAfterDebounce` (no export at 399 ms, one at
  401 ms; three quick preset changes make one estimate), `changeDuringEstimateCancelsAndRestarts` (target, typed value,
  invalid value runs nothing, new document), `stopLeavesTargetModeOnWithFindSize`, `fitsSavesTheHeldEncodeWithoutEncodingAgain`
  (one export call; the saver got the held file, its bytes and quality), `unreachableSavesTheOffersEncode` (and no offer:
  nothing to save), `pngWithTargetShowsExplanationAndNoEncode` (and both offers), `cancelDuringSaveReturnsToEditing` (and a
  held encode whose write is cancelled stays held: back to Fits), `failureShowsMessageAndRetry` (export Failed, saver throws,
  export throws, Try again in target mode estimates), `heldEncodesAreDeletedOnChangeAndClose`, `savedEventsFireOncePerFile`.
- [x] M2 The panel (2026-12-17). `SavePanel` with header (title, Close), scrolling controls (format, PNG line, quality,
  Limit file size, presets and Other with KB | MB, dimensions) and a footer that never scrolls (cap notice, status line,
  progress, buttons). Debug host `DebugHostActivity` (extras in its KDoc). Screenshots under `.tmp/T08/shots/` (`p-` portrait,
  `l-` landscape, `-light-`/`-dark-`, one per state), described under "What was seen" below.
- [x] M3 Remembered choice, name, result and Share (2026-12-17). `PrefsSaveSettingsStore` (`save_settings`), written only
  on success, read when the panel opens (and when a released panel opens again); `saveFileName`; result view; Share through
  `shareIntent` from the panel's context. `SaveFileNameTest` 6/6, `SaveSettingsStoreTest` 3/3 (with a map-backed
  SharedPreferences, so the real store's read path is tested too), `TargetInputTest` 4/4.
- [x] M4 Acceptance (2026-12-17): see §6 evidence below.

- [x] Fixes before review (2026-12-17, `.tmp/design/pre-review-fixes.md` S-1 to S-3).
  - S-1, "Limit file size" starts off for every document: `SaveController.remembered()` reads format, quality and the last
    target from the store and forces `targetOn = false` (on open and after `release()`; a rotation or a restored
    `SavedStateHandle` keeps the panel's own switch). Check: `SaveSettingsStoreTest.limitFileSizeStartsOffForEveryNewDocument`
    (a remembered 30 KB target-mode save; the next document opens with the switch off, no export after 1 s, quality 71 and
    30 KB kept). Device: `SavePanelTargetTest.threeTargetsFit` now asserts after Done and reopen that the switch is off, no
    status line after the debounce, and that turning it on selects the previous preset; `launch()` turns the switch on by
    hand for `pb.targetOn=true`. Without the fix the JVM case failed (`SaveSettingsStoreTest.kt:67`) and the device case
    failed on `assertIsOff` (`ToggleableState = 'On'`); with it, both pass.
  - S-2, a bare number is no name: `saveFileName` uses `Photo_<yyyyMMdd>_<HHmmss>` (the injected `now`, local time) when
    the base is empty or only digits (`281.jpg` -> `Photo_20261217_090507_edited.jpg`); `IMG_1234`, `20261201_123456` and
    `1 2` are kept. Check: `SaveFileNameTest.bareNumberFromThePhotoPicker` (failed without the fix at line 40).
  - S-3, the offer says why: "Scaled to 974 x 649 it fits at quality 80: 49.3 KB (49,267 bytes). A smaller picture at
    good quality." Check: `SaveWordingTest.theDownscaleOfferSaysWhy` (failed without the fix; it also keeps the device
    cases' OFFER pattern matching).
  - Runs: with the three fixes undone `check-task T08`: `JVM 24/27 passed`, the three new cases failing; restored:
    `node scripts/check-task.mjs T08 --device --on phone3`: `JVM 27/27 passed`, `device 6/6 passed`, `CHECK PASS T08`
    (124 s; report lines as in the evidence below, unchanged).
  - Seen (`.tmp/T08/fix-*.png`, host with `pb.picture=noise pb.target=50000`): portrait and landscape both open with
    "Limit file size" off, quality slider shown and no search; after turning it on the footer reads "50 KB cannot be
    reached at 3,000 x 2,000: at the lowest quality (40) it is 406 KB." and "Scaled to 974 x 649 it fits at quality 80:
    49.3 KB (49,267 bytes). A smaller picture at good quality." with Save scaled; in landscape the two lines fit the side
    panel's footer above the button. S-2 is not visible in the host (its pictures are named `pbtest_*`).

- [x] M5 Version 1.1 (DC-01): the name field (2026-12-18). Milestone written before code. `SaveName.kt` (rules,
  `NameField`), `saveBaseName`, the field in the footer (`NameRow`), the compact form while typing in a short panel, the
  taken-name line; `SaveNameTest` 13/13 (JVM), `SaveNameDeviceTest` 2/2 (device).
  - The first check-task run failed to compile `imaging` (`MediaStoreSaver.kt:51`, T04 mid-write); a retry a few minutes
    later built. The first device run of `refusedCharacterDisablesSave` failed on a check fault: the supporting text is
    merged into the text field's semantics node, so its tag is found only in the unmerged tree (fixed in the test).
  - Evidence, `node scripts/check-task.mjs T08 --device --on phone2` (55 s): `JVM 40/40 passed`, `device 8/8 passed`,
    `CHECK PASS T08`; new report lines:
    ```
    refused: "bad:name" says a colon is refused, Save disabled, nothing saved; fixed, Save enabled
    renamed: typed "pbtest_renamed Lake Tahoe", stored pbtest_renamed Lake Tahoe.jpg
    taken: asked "pbtest_renamed Lake Tahoe.jpg" again, stored pbtest_renamed Lake Tahoe (1).jpg, result says it was taken
    ```
    The six 1.0 cases' lines are unchanged.
  - Planted faults (`device.mjs instrument --class ...#method`, one at a time, undone after; `grep PLANTED`: none left):
    `typedNameIsStoredAndATakenNameIsNumbered` with `save()` passing the default name: `the row is named as typed, plus
    the suffix expected:<pbtest_[renamed Lake Tahoe].jpg> but was:<pbtest_[small_edited].jpg>`;
    `refusedCharacterDisablesSave` with the rule letting `:` through: timeout waiting for the message (5 s).
  - Seen (`.tmp/T08/v11/*.png`, opened with the Read tool), phone2, light: portrait (`p-field`) the field "File name"
    prefilled `pbtest_card_edited` with `.jpg` beside it, directly above Save, the controls scrolling above it. Portrait
    with the keyboard (`p-kbd-refused`, typed `x:y` by `input text`): the tools rise over the picture, field red, "A file
    name cannot hold a colon (:)." under it, Save greyed, all above the keyboard, whose action key is a check mark. Done
    (`p-done`) closed the keyboard; the panel came back at the same height. Empty field with the keyboard
    (`p-kbd-empty`): the default as grey placeholder and "Left empty, it is saved as pbtest_small_edited.jpg", Save
    enabled. Typed `pbtest_Lake`, Done, Save (`p-saved`): "Saved to Pictures/Photo Bench as pbtest_Lake.jpg"; the same
    again (`p-saved-taken`): "... as pbtest_Lake (1).jpg" and "pbtest_Lake.jpg was taken, so a number was added."
    Landscape (`l-field`): the side panel's footer holds the field and Save, the controls scroll above. Landscape with the
    keyboard (`l-kbd-refused`): about 75 dp are left above the keyboard; the compact form shows the red field at the top
    and the start of the message; a slow swipe up in the panel (`l-kbd-scrolled`) showed the message and the greyed Save
    with the keyboard still up; three backspaces made the name valid (`l-kbd-fixed`: Save enabled); Done (`l-done`)
    restored the whole panel. Before the compact form scrolled (first try, `l-kbd`), Save could not be reached with the
    landscape keyboard up.

- [x] M6 Version 1.1 fixes and polish (2026-12-18, 09:25 to 09:47 by the clock). `SavePanel.kt` (keyboard options,
  `NoSuggestions`, Done saves, the compact row), `SaveNameDeviceTest` (first save by Done; Done on a refused name saves
  nothing), the debug host's `pb.sheet=modal`. Screenshots `.tmp/T08/v11fix/*.png`, phone4, light, all opened.
  - Runs: `node scripts/check-task.mjs T08 --device --on phone4` (09:33, 75 s; again at the end, 51 s): `JVM 40/40
    passed`, `device 8/8 passed`, `CHECK PASS T08`; report lines unchanged.
  - Changed case seen to fail: with `c.save()` taken out of the Done action (PLANTED, undone, `grep PLANTED`: none),
    `typedNameIsStoredAndATakenNameIsNumbered`: `ComposeTimeoutException: Condition still not satisfied after 180000 ms`.
  - P1: the focused field's EditorInfo (`dumpsys input_method` through `device.mjs shell`) read `inputType=0x1` with
    the interceptor switched off and `0x80001` (TEXT | NO_SUGGESTIONS) with it, `imeOptions=0x2000006` (Done) both
    times. On screen the emulator's Gboard showed no word suggestions on the letter keys in either build
    (`before-l-typed-suggestions.png`, `after-l-typed.png`), so the difference is not visible there; with the flag set
    it still showed "and | I | in" once, on the symbols page right after a colon (`after-l-refused.png`). The space bar
    and the emoji key are there in both.
  - P2: the keyboard's check key with a valid name saved at once (`after-l-done-saved.png`: "Saved to Pictures/Photo
    Bench as pbtest_small_edited.jpg"); with `pbtest_small_edi:ted` it closed the keyboard, the panel came back whole
    with the red message and a greyed Save, nothing saved (`after-l-refused-done.png`).
  - P3: before (`before-l-kbd.png`), the field pressed to the panel's top and Save cut off by the keyboard; after
    (`after-l-kbd.png`), field, `.jpg` and a whole Save in one row, centred in the ~85 dp the host leaves above the
    keyboard. With a refused name (`after-l-refused.png`) the row shows the red field and a greyed Save; the message's
    first line is cut by the keyboard in the host (it scrolls; the app's panel has about 40 dp more).
  - P4 (left, see Plan of work M6): `before-p-sheet.png` (a ~200 dp band above the footer with PNG and the limit off),
    `before-p-sheet-target.png` (the same sheet full with the limit on).
  - Portrait under the picture (`after-p.png`, `after-p-kbd.png`) unchanged: not the compact form.

- [x] M7 Version 1.1 review repairs (2026-12-18, 10:14 to 10:24 by the clock; review round 1, finding 3, save part).
  Milestone written before code. `SaveName.kt` (trailing dot, `MAX_BYTES` 200), `SaveWording.kt` (`NAME_TRAILING_DOT`,
  `nameTooManyBytes`, `nameChanged`, `takenName` only for " (n)"), `SaveFileName.kt` (`baseOf` cut to the byte cap);
  tests `SaveNameTest` (4 new or changed cases; line 63's `Ok("v2.")` replaced by the refusal), new device class
  `SaveNameSaverAgreementTest` (2 cases).
  - Seen to fail first, on the code as it was (only the new names added, no rule changed): `check-task T08`: `JVM 41/44`,
    `"v2." should be refused, was Ok(base=v2.)`; `"日..." (70) should be refused, was Ok(...)`; `expected:<v2..jpg [could
    not be stored as typ]ed.> but was:<v2..jpg [was taken, so a number was add]ed.>`. Device (`device.mjs instrument
    --class ...SaveNameSaverAgreementTest`, phone4): 0/2; `"v2." asked v2..jpg, the saver makes v2.jpg`, the same for
    `v2. `, `v2 .`, `v2...`, `x.jpeg.` and the 70 CJK characters (cut to 66); `everyDefaultIsStoredAsShown`: a 150-CJK
    source's default `<66 x 日>_edited.jpg` came back from the saver as `<66 x 日>.jpg` (the `_edited` lost: the sibling
    of the review's `_clean` case, in this module's default).
  - After: `node scripts/check-task.mjs T08 --device --on phone4` (98 s): `JVM 44/44 passed`, `device 10/10 passed`,
    `CHECK PASS T08`; new report line `agreement: 15 of 36 names accepted, each stored as typed in every format`; the
    M5 lines unchanged (`taken: ... stored pbtest_renamed Lake Tahoe (1).jpg, result says it was taken`).
  - Seen (`.tmp/T08/v11rep/*.png`, phone4, light, opened with the Read tool): portrait with the keyboard
    (`p-kbd-trailing-dot`): field `pbtest_small_edited_v2.` red with ".png" beside it, "A file name cannot end with a
    dot." under it, Save greyed, all above the keyboard. Landscape, keyboard closed (`l-trailing-dot`): the side panel's
    footer with the same red field, message and greyed Save. The byte message was not seen on screen (`input text`
    cannot type non-ASCII); its text is a JVM case.

- [x] M8 Version 1.3 (DC-04): the empty name field (2026-12-18, about 10:35 to 10:52 by the clock). Milestone written
  before code. `SavePanel.kt` `NameRow`: the `placeholder` removed (and its now unused `TextOverflow` import); new device
  case `SaveNameDeviceTest.clearedFieldStaysEmpty`. No state logic touched, so no JVM case added (a cleared field across
  a new document is `SaveNameTest.untouchedFollowsTheDefaultAndEditedStays`). No existing case asserted the placeholder.
  - Seen to fail first, on the code as it was (`device.mjs instrument --class ...SaveNameDeviceTest#clearedFieldStaysEmpty
    --on phone2`): `a node inside the field shows the default (focused, just cleared): 1` (SaveNameDeviceTest.kt:126),
    which also confirms the cause.
  - After: `node scripts/check-task.mjs T08 --device --on phone2` (57 s): `JVM 44/44 passed`, `device 11/11 passed`,
    `CHECK PASS T08`; new report line `cleared: field empty, no node in it shows pbtest_small_edited, the line names it;
    kept over PNG and a recreate; stored pbtest_small_edited.png`; the other report lines unchanged.
  - Seen (`.tmp/T08/v13/*.png`, phone2, light, opened with the Read tool), host with `pb.picture=small`: portrait
    (`p-open`) the field prefilled `pbtest_small_edited` `.jpg`; cleared by backspaces with the keyboard up
    (`p-cleared-kbd`): the outlined field empty, label "File name" on its border, ".jpg" beside it, "Left empty, it is
    saved as pbtest_small_edited.jpg" under it, Save enabled. Landscape (`l-open`, `l-cleared-kbd` the compact row with
    an empty field and Save beside it; `l-cleared` keyboard closed by Back, still focused: cursor at the left of an empty
    field, the line under it naming the default). PNG chosen, then the host's Recreate button (`l-png-recreated`): PNG
    selected, the field unfocused and empty with "File name" resting inside it as Material's label, ".png" beside it,
    "Left empty, it is saved as pbtest_small_edited.png".

Failed repairs: none. (One check fault fixed: the first device run compared MediaStore URIs, which name the volume
`external_primary` in the saver and `external` in `MediaStoreFixtures`: the check compares row ids now.)

### Evidence (2026-12-17)

Final run, `node scripts/check-task.mjs T08 --device --on phone4` (after the footer, exact-height, Other-into-view and comma
changes): `JVM 24/24 passed`, `device 6/6 passed`, `CHECK PASS T08` (46 s). Its report lines (identical to the first passing
run's):

```
cap: notice 9600x7200 -> 9237x6928 before saving; saved 9237x6928, 1066353 bytes
target 500000: shown and saved 496248 bytes at q47; q48=509849
target 1000000: shown and saved 973146 bytes at q70; q71=1011382
target 2000000: shown and saved 1964203 bytes at q86; q87=2059910
50 KB: floor 406 KB; offer 974x649 at q80, 49267 bytes; saved 49267 bytes at 974x649
saved pbtest_card_edited.jpg 356779 bytes, 4000x3000, source hash unchanged
shared pbtest_card_edited.jpg: ACTION_SEND, EXTRA_STREAM and ClipData carry the row, read grant set, receiver hash equal
PNG remembered: preference PNG, reopened panel after recreate shows PNG
PNG with 1 MB: explanation and both offers, export cache empty; as JPEG: 973146 bytes at q70
```

Each device case seen to fail on its planted fault (run alone with `node scripts/device.mjs instrument --task T08 --on phone4
--class ...`, which builds the test APK without the JVM tests; several faults are also caught by JVM tests, and check-task
skips the device run when a JVM test fails), then the fault undone (`grep -rc PLANTED feature/save/src`: none left):

| Case | Planted fault | Failure seen |
|---|---|---|
| `defaultJpegSavesNewFileAndShares` | `SaveSettings.quality` default 80 | `expected:<Quality [92]> but was:<Quality [80]>` |
| `pngIsRememberedAcrossRecreate` | `remembered()` returns the defaults (store never read on open) | PNG not selected in the reopened panel (assertIsSelected on `pb.save.format.png`) |
| `threeTargetsFit` | the Fits line says quality - 1 | `quality 47 gives 496248, not over 500000: the shown quality is not the highest that fits` |
| `unreachableTargetOffersDownscale` | Save scaled exports at the floor (40) at full size and saves that | `405538 > 50,000` |
| `pngWithTargetExplainsAndOffers` | the PNG branch skipped; an estimate runs as `PngTarget` | timeout waiting for the explanation (60 s) |
| `capNoticeBeforeSaveAndSavedDimensions` | the notice shows the uncapped size twice | `expected ... saved at 9,[237 x 6,928] ... but was ... saved at 9,[600 x 7,200]` |

### What was seen (screenshots opened with the Read tool)

- Portrait, light, every state (`p-light-*.png`): the panel sits under the picture and fits inside the 45% the scaffold
  gives it; the button row is visible without scrolling in every state. Editing: JPEG | PNG, "Quality 92" and a plain slider,
  Limit file size, "4,000 x 3,000 (12 MP)", Save. Estimating: "Finding the highest quality under 2 MB: step 3 of 7 (quality
  54 gave 2.29 MB)" (full-range noise), Stop, Save disabled. Fits: "It will be 496 KB (496,248 bytes) at quality 47, 3,000 x
  2,000." Unreachable (Other, 50 KB): "50 KB cannot be reached at 3,000 x 2,000: at the lowest quality (40) it is 406 KB." and
  "Scaled to 974 x 649 it fits at quality 80: 49.3 KB (49,267 bytes)." with Save scaled. PNG with a target: the explanation
  and the two offers as the buttons. Saving: "Writing to Pictures/Photo Bench", a progress bar near full, Cancel, the
  controls greyed. Saved: check mark, "Saved to Pictures/Photo Bench as pbtest_card_edited.png", "59.9 KB, 4,000 x 3,000",
  Share and Done. Failed (`pb.fail=save`): the saver's message in the error colour, Try again. Cap: the notice "This
  picture is 9,600 x 7,200 (69 MP). It will be saved at 9,237 x 6,928 to stay under the 64 MP limit." in a tonal box above
  Save, and the dimensions line reads the capped size.
- Landscape, light and dark (`l-*.png`): the panel is the scaffold's side panel beside the picture; with an exact height
  the buttons sit at its bottom; the controls scroll above the footer (with a PNG target about one row of controls shows,
  the rest scrolls). Saving a 6 MP PNG showed "Encoding as PNG" with a bar moving with the bytes written, then "Saved ...
  pbtest_noise_edited_3.png, 16.7 MB, 3,000 x 2,000" (the `_3` is MediaSaver's free-name rule after earlier host saves).
  Dark: the tonal and filled buttons invert as Material 3's dark scheme does; every text is legible.
- Estimating (`*-estimating.png`, host extra `pb.slowSearchMs=4000` so a step can be seen): "Finding the highest quality
  under 2 MB: step 2 of 7 (quality 69 gave 935 KB)" with a determinate bar, Stop, Save disabled.
- Back on the device during an estimate: the estimate stopped, "Stopped. Find size runs the search again.", Find size and a
  disabled Save (`p-light-back-stopped.png`); a second back closed the panel (`p-light-back-closed.png`).
- Other: choosing it scrolls the field into view (`p-light-other.png`); typing "0.75" with the decimal keyboard up (the
  panel stays above it, the picture shrinks) restarted the estimate as "under 750 KB" (`p-light-other-typed.png`).
- Seen and fixed: the M3 slider with 89 steps drew 89 tick dots (now continuous, rounded); in target mode the status lines
  and the PNG offers were pushed below the visible part of the panel (now in a footer that never scrolls); the Other field's
  range line was cut off at 168 dp (now shown only when the value is refused, field 176 dp).

## 9. Surprises and discoveries

- `testing`'s `TestPictures.noise` (full-range noise) is 1.96 MB at quality 42 at 6 MP (observed in the host), so 500 KB
  and 1 MB cannot be reached on it at full size: the target cases use `SoftNoise` (this module's androidTest: a gradient
  with +-28 noise), 3,000 x 2,000, which spans 496 KB at q47 to 1.96 MB at q86.
- `MediaStoreSaver` returns URIs on the volume `external_primary`; `MediaStoreFixtures.rowsWithPrefix` returns them on
  `external`. The same row, unequal `Uri`s: compare row ids.
- `advanceUntilIdle()` in `kotlinx-coroutines-test` does not run work in `backgroundScope`; `runCurrent()` and
  `advanceTimeBy` do. A test that drives a controller in `backgroundScope` must use those.
- `android.net.Uri` has a package-private constructor: a JVM test can make one with a subclass in package `android.net`
  (`src/test/kotlin/android/net/TestUri.kt`), so `SavedPicture` can be built without Robolectric or a mock library.
- An encode can outlive its run: if an export returns just as its coroutine is cancelled, the result is lost and the file
  stays in the export cache (the `withContext` resumption throws). The export cache is emptied at app start (T04's
  `deleteOlderThan`), so this is a bounded leak; a held encode also stays behind when the process is killed.
- (v1.1) An `OutlinedTextField`'s supporting text is merged into the field's semantics node: a test tag on it is found
  only with `useUnmergedTree = true`.
- (v1.1) On the phone emulator in landscape the keyboard leaves about 75 dp above it in the debug host (about 120 dp in
  the app's full-height side panel, estimated from the same keyboard, not seen): less than a field (64 dp) and a button
  row (72 dp) together. Gboard there does not switch to its full-screen extract editor for this field.
- (v1.1) T04's saver numbers a taken name as `name (1).jpg` (seen on phone2 2026-12-18; it was `name_2.jpg` in 1.0).
- (v1.1 M6) Compose 1.11.4's `KeyboardOptions(autoCorrectEnabled = false)` only leaves out `TYPE_TEXT_FLAG_AUTO_CORRECT`;
  it never sets `TYPE_TEXT_FLAG_NO_SUGGESTIONS`. `InterceptPlatformTextInput` (compose-ui, experimental) can add it, and
  the legacy `OutlinedTextField(value: String)` goes through it (EditorInfo `0x1` -> `0x80001`, read with `dumpsys
  input_method`). The emulator's Gboard shows no word suggestions on letters either way, so a screenshot cannot show
  the difference there.
- (v1.1 M6) `node scripts/device.mjs shell --on <role> --task <id> -- dumpsys input_method` prints the focused field's
  `inputType` and `imeOptions`: a way to check keyboard options without looking at the keyboard.
- A 6 MP soft-noise PNG saved in under 2 s on the emulator, so the Saving state is short there; a 50 MP PNG is the case
  where it matters (13 to 17 s on the phone, not measured here).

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
- 2026-12-17 (revised when the plan was aligned with T00). Unit tests use a gated fake `Imaging` and `kotlinx-coroutines-test`, which T00 added to the catalog at the version Compose brings (T00 §4.1, M1).
- 2026-12-17 (plan aligned with T00's contracts and T13's plan). `OutputFormat` replaces `SaveFormat`; `MediaSaver.save(file, displayName)` takes the MIME type and size from the `EncodedFile`; `SavedPicture.size` is an `IntSize?`; `Unreachable`'s offer may be null; sharing is `shareIntent` and `startActivity` (no sharer service); the formats and the cap notice are `ui/common`'s `Formats`; icons are `ui/common`'s `pb_ic_*`; the share receiver and the MediaStore helpers are `testing`'s.

- 2026-12-17 (executor). The state machine is `SaveController`, a plain class over a `CoroutineScope`, held by
  `SaveViewModel` (which adds the `SavedStateHandle`): the JVM tests drive it with a test scope and no ViewModel. The
  ViewModel has one fixed key (`pb.save.panel`) and is told the document with `setDocument`; a new document cancels and
  restarts like any other change, instead of a ViewModel per document, which would keep the old one's held encode until the
  activity ends. The panel releases the controller (cancel, delete what is held, read the store again) when it leaves the
  composition other than for a configuration change.
- 2026-12-17 (executor). The panel's footer never scrolls: the cap notice, the status line, the progress bar and the buttons.
  Seen on the phone: in target mode the result lines were below the visible part of a scrolling column. PF-2's notice is in
  the footer for the same reason. With a PNG target the two offers are the buttons ("Make it smaller and keep PNG",
  "Save as JPEG under 1 MB"), not a disabled Save.
- 2026-12-17 (executor). The pinned footer needs a bounded height: `ui/common`'s `BenchScaffold` puts its controls in a
  `verticalScroll`, which measures children with an unbounded height. Under an unbounded height the panel lays out in one
  column (no crash, footer last); a host that wants the footer pinned passes `Modifier.heightIn(max = ...)`, as the debug
  host does (45% of the height under the picture, the side panel's height beside it). Noted for T10.
- 2026-12-17 (executor). "Save as JPEG under ..." switches the visible format to JPEG and estimates at once (no debounce);
  a successful save then remembers JPEG, since that is what the user saw and saved. Read as the plan's "for this save":
  nothing is remembered until the save succeeds.
- 2026-12-17 (executor). Cancel during the write of a held encode returns to Fits (or Unreachable) with the encode still
  held, not to Editing: the measured file is still valid, and estimating again would cost the search. Cancel of a quality
  mode save returns to Editing as planned.
- 2026-12-17 (executor). Try again returns to the controls; in target mode it estimates again at once.
- 2026-12-17 (executor). The downscale search after an unreachable quality search is shown as its own line ("2 MB cannot be
  reached at full size. Finding a smaller size that fits: step 2 of 6 ..."): T04 reports both searches as `SEARCHING` with
  `step` counting from 1 again, which is how the panel tells them apart.
- 2026-12-17 (executor). Sizes in sentences use `Formats.bytes` (three significant digits: "2.40 MB", "49.3 KB"), so the
  plan's "2.4 MB" reads "2.40 MB"; the exact count follows in brackets where a promise is made (Fits, the offer).
- 2026-12-17 (executor). A typed target is rounded down to whole bytes ("12.3409 KB" is 12,340). With nothing remembered the
  target is the 2 MB preset. "Other" opens with the current preset's value in the field.
- 2026-12-17 (executor). Back while the panel is shown: stops what runs, else closes (`BackHandler` always on). The close
  button stops what runs, then closes.
- 2026-12-17 (executor). The target-size device cases use `SoftNoise` (this module's androidTest), not `TestPictures.noise`:
  on full-range noise 500 KB and 1 MB cannot be reached at full size (§9). The debug host's test card is a PNG fixture
  (lossless source) so the pixel probes measure only the save's own JPEG.
- 2026-12-17 (executor). Given an exact height the controls fill what the footer leaves (seen in landscape: with only a
  maximum height the panel wrapped its content and the buttons floated mid-panel). Choosing Other scrolls its field into
  view. A comma typed in the field is taken as the decimal point (the decimal keyboard offers one; "1,5" was silently
  refused before).
- 2026-12-17 (executor). The debug host's `pb.slowSearchMs` (androidTest only) delays each reported search step, to look at
  Estimating; nothing in main has a delay.
- 2026-12-17 (fixes before review, S-1). The remembered choice keeps the format, the quality and the last target value;
  the "Limit file size" switch is not remembered: it starts off whenever the panel opens on a document. The last target
  is still offered when the switch is turned on (a value, not a search, so nothing runs by itself). The store still
  writes `target_on`; it is no longer read into the panel.
- 2026-12-17 (fixes before review, S-2). A display name whose base is only digits (the Photo Picker's `281.jpg`) counts as
  no name: `Photo_<yyyyMMdd>_<HHmmss>_edited`, the same base as feature/clean's names for such pictures (T09 C-2).
- 2026-12-17 (executor). Each saved file in the device cases is also read with `CleanCheck.assertClean` (OUT-4's two readers,
  `architecture.md` §6: every file saved in the device suite); with `PassThroughStripper` that shows `Bitmap.compress`
  writes nothing to remove at these settings.

- 2026-12-18 (M5). The name field sits in the footer above the buttons, not among the scrolling controls: it is part of
  the act of saving, and there it can never be scrolled away from Save. The suffix is plain text beside the field (M3's
  `suffix` slot hides it while the field is empty and unfocused).
- 2026-12-18 (M5). "Touched" means edited at least once: a cleared field stays empty (and saves under the default) rather
  than refilling itself; a new document refills only an untouched field.
- 2026-12-18 (M5). The default's date stamp is taken when the document is set (it was taken at the write): the name shown
  is then exactly the one asked for.
- 2026-12-18 (M5). The refusal message names the character ("a colon (:)"); the rules are checked in the order
  character, control, leading dot, length, so one message shows at a time. A typed `.jpg` is not stripped (the saver
  strips a known extension from the wish; the result shows what was stored).
- 2026-12-18 (M5). While typing in a panel under 300 dp tall with the keyboard up, only the footer shows, scrolling (a
  first version that only left out the header could not reach Save in landscape). Autocorrect is off for the field.
- 2026-12-18 (M5). When the stored name differs from the one asked for, the result adds "<asked> was taken, so a number
  was added." (`architecture.md` §11.3: "the result says so").

- 2026-12-18 (M6, P1). Suggestions are turned off with `InterceptPlatformTextInput` around the name row, adding
  `TYPE_TEXT_FLAG_NO_SUGGESTIONS` to the EditorInfo (compose-ui 1.11.4, read with javap from the pinned AAR; marked
  experimental). Not `KeyboardType.Password` or a URI keyboard: those change the keys (and a password field is treated as
  secret by keyboards), and the brief keeps spaces and emoji. Capitalisation is set to None outright.
- 2026-12-18 (M6, P2). **Done saves** when the name is valid and the plain Save is on offer (quality mode, or Fits): the
  key shows a check mark, the stranger expected it to save, and a save never overwrites anything (a stray one adds a
  file the user can delete). It is the same call as the Save button (`SaveController.save`, which already does nothing
  for a refused name, with the limit on before a fit, or in any other phase), so a refused name, a running search, an
  offer or the PNG choices only close the keyboard. Save scaled is never taken by Done: a smaller picture is a choice to
  make by its own button.
- 2026-12-18 (M6, P3). While typing in a short panel (the compact form, M5) the plain Save sits in the field's row and
  the footer is centred in what the keyboard leaves; other actions keep their row under the field. The field stays first
  in the row and Save comes after it, so the field keeps its place in the composition (and the focus).
- 2026-12-18 (M6, P5). Leading spaces: left as is. The result line names the stored name: spaces typed before
  `pbtest_small_edited` and Done gave "Saved to Pictures/Photo Bench as pbtest_small_edited (1).jpg" (numbered because
  an earlier look had taken the name; the taken line named the trimmed `pbtest_small_edited.jpg`), so the user sees
  what was stored. A line under the field while typing would flash on and off with every trailing space between words.
- 2026-12-18 (M7). **Refuse, do not normalise.** What the saver would rewrite is refused under the field with the reason,
  so the name typed is the name stored or the user is told why first. Normalising while typing would change the text
  under the cursor (a dot typed on the way to `v2.1` would vanish). The byte cap is the saver's own 200
  (`DisplayNames.MAX_BASE_BYTES`, applied to the base before numbering; " (n).webp" fits in the 55 bytes MediaStore's
  255 leaves), copied as `SaveName.MAX_BYTES` because `feature/save` main may not depend on `imaging` (§3.2); the device
  agreement case runs the field's rule against `DisplayNames.sanitise` itself, so a drift between the two fails it. The
  120-character rule speaks first; the byte message says why letters outside A to Z count more.
- 2026-12-18 (M7). **The taken line** only when the stored name is the asked one with " (n)" before the suffix
  (`DisplayNames.firstFree`'s and MediaStore's form); any other difference, which the field now refuses ahead of time,
  gets "<asked> could not be stored as typed." rather than a claim of a clash. The old JVM case's `Lake_2.jpg` was not
  the saver's form and is now that neutral case.

- 2026-12-18 (M8). The name field has no placeholder (`architecture.md` §13.1): the supporting line is the one place the
  default shows. The label stays: an unfocused empty field shows "File name" resting inside it (Material's label, not a
  name), which says what the box is for. The "follows the default until edited" rule is unchanged.

## 11. Contract change requests

Filed at planning; T00's plan and T13's plan settled all eight (2026-12-17). Each request's fate is at its start. None open.

1. [folded as `OutputPlan(size: IntSize, uncapped: IntSize, capped: Boolean)` (T00 §4.4.3)] **`contracts` `Imaging.kt`: `plan`.** `fun plan(doc: EditDoc): OutputPlan`, `OutputPlan(width, height, uncappedWidth, uncappedHeight, capped: Boolean)`, pure and cheap, computed by the same code the export uses. Why: PF-2's notice must show before saving, and the sheet must not do T03's or T01's maths.
2. [folded (T00 §4.4.3) with these differences: the format is `OutputFormat`; `Encoded(file: EncodedFile)` alone, the format, quality, size and bytes being the `EncodedFile`'s; `Unreachable(floorBytes, offer: Encoded?)`, null when no downscale fits; `ExportProgress(phase, fraction, step, of, lastQuality, lastBytes)` as asked] **`contracts` `Imaging.kt`: export request and result.**
   `ExportRequest = Quality(format: JPEG|PNG, quality: Int) | JpegTarget(maxBytes: Long) | PngTarget(maxBytes: Long)`.
   `ExportResult = Encoded(file: EncodedFile, format, quality: Int?, width, height, bytes: Long) | Unreachable(floorBytes: Long, offer: Encoded) | Failed(message)`.
   `EncodedFile` is a cache file T04 owns, with `delete()`. For `PngTarget` T04 returns the downscaled PNG that fits as `Encoded`. Progress: `onProgress(ExportProgress)` with `phase` (decoding, drawing, encoding, searching, writing), `step` and `of` for the search, and the last tried quality and size. Cancellation by cancelling the coroutine, which deletes partial files.
   Why: OUT-3's "shows the size and quality before saving" and D-06 need the measured encode to be held and saved later; the unreachable offer must be its own measured encode; §4 does not define PNG with a target.
3. [folded as `save(file: EncodedFile, displayName): SavedPicture` (MIME type and size from the file) and `SavedPicture(uri, displayName, bytes, size: IntSize?, mimeType)` (T00 §4.4.4); T09's streaming variant is `saveStream`] **`contracts` `MediaSaver.kt`: save from a file, a resolved name, the result.**
   `suspend fun save(file: EncodedFile, displayName: String, mimeType: String, width: Int, height: Int): SavedPicture`, `SavedPicture(uri: Uri, displayName: String, bytes: Long, width: Int, height: Int, mimeType: String)`. `displayName` is the wish; `MediaSaver` never overwrites: it inserts into `Pictures/Photo Bench/` and returns the name MediaStore stored (MediaStore appends a number on a clash `[M]`; T04 confirms on the emulator and on Android 10). Why: OUT-1 "never overwritten", and the result line shows the true name. T09 asks for a streaming variant of the same call.
4. [folded as `SourceRef.File.displayName: String?` (T00 §4.2.4)] **`core/model` `SourceRef`: the display name.** The stored-file `SourceRef` carries the original's display name (from `OpenableColumns.DISPLAY_NAME`) when the sender gave one, or null. Why: the saved name is derived from it, and after process death the original URI is gone.
5. [folded (T00 §4.4.8, `Share.kt`), as asked; the caller starts it with `startActivity`, there is no sharer service (T00 D-T00-25)] **`contracts` share helper.** `fun shareIntent(uris: List<Uri>, mimeType: String): Intent` returning the chooser: `ACTION_SEND` for one, `ACTION_SEND_MULTIPLE` for several, `EXTRA_STREAM`, `ClipData` of all URIs, `FLAG_GRANT_READ_URI_PERMISSION`. Why: T08 and T09 both share and may not depend on each other.
6. [provided by T13 (§4 Wording): `Formats.bytes`, `bytesExact`, `dimensions`, `megapixels`, `capNotice(natural, output, subject: CapSubject)`] **`ui/common` formats and the cap notice.** `Formats.bytes(n)` ("1.94 MB", decimal), `Formats.dimensions(w, h)`, `Formats.megapixels(w, h)`, `capNotice(natural, output)`. Shared with T07 (its request 7) so the join screen and the sheet say the same thing.
7. [folded (T00 §4.6.2, §4.6.3, §4.6.8): `TestPictures.noise`, `card`, `colourCard`; `FixtureUris` with `pbtest_` names; `ShareReceiverActivity`; `MediaStoreFixtures.rowsWithPrefix` and `deleteWithPrefix`] **`testing` fixtures.** A noise picture of a given size (JPEG at 92 several MB at 6 MP); test cards of given size and colours; content URIs with display names that start with `pbtest_` (so every file saved from them can be found and deleted by prefix); a receiving activity for `ACTION_SEND` in the test APK that records the URI and its bytes' hash; a MediaStore helper that lists and deletes rows under `Pictures/Photo Bench/` by name prefix.
8. [folded (T00 §4.1): main `:ui:common`, lifecycle-viewmodel-compose; androidTest `:imaging` and `:testing-ui`, espresso-intents coming through `testing`] **Build (T00, `feature/save/build.gradle.kts`):** `lifecycle-viewmodel-compose`; `androidx-test-espresso-intents` for androidTest; `imaging` for androidTest and the debug host only.

## 12. Outcomes and retrospective

Delivered (2026-12-17): `feature/save` with the public `SavePanel` and `saveFileName` of §4 (plus `SaveTags`), the state
machine of M1, the panel of M2, the remembered choice, the name, the result and Share of M3, a debug host, 24 JVM tests
and the six device cases of §6, each seen to fail on its planted fault.

Not verified, and why:
- A tablet or other wide window: the tablet emulator is not this task's; "beside the picture" was seen on the phone in
  landscape (the scaffold's BESIDE placement), not at tablet sizes.
- Sharing into a second app, and the chooser itself: the case stubs the chooser with Espresso-Intents and delivers the
  inner intent to the test APK's own receiver, which shares the package's user id (§6 note); an inspection for the
  orchestrator.
- 50 MP timings (the search's 4 s, PNG's 13 to 17 s) and how the progress lines feel: phone-only human checks (§6). On the
  emulator a 6 MP search and a 6 MP PNG each took a few seconds; the cap case (64 MP JPEG) saved inside its 300 s wait.
- Process death with the panel open: the inputs are kept in the `SavedStateHandle`, but no case kills the process
  (`am instrument` force-stops the package, AGENTS.md); not exercised.
- Back during a save (only back during an estimate was tried on the device: it stopped the estimate, a second back closed
  the panel, `p-light-back-*.png`); back during a save is unit-tested (`cancelDuringSaveReturnsToEditing`).
- A cancel landing in the instant after MediaStore published the row: the file would exist while the panel shows the
  cancel (window of one main-thread dispatch); not tested.

Version 1.1 (M5, 2026-12-18): the name field of OUT-7 as planned: prefilled with the default, the suffix beside it
following the format, refused names explained and Save disabled, an empty field saving under the default, the stored
name in the result with a line when it was numbered; 13 JVM cases, 2 device cases (each seen to fail on its planted
fault), `check-task T08 --device --on phone2` green (40 JVM, 8 device).

Not verified (v1.1):
- The app's own containers with the keyboard up (T10's): the portrait `ModalBottomSheet` (height 60% of the screen) and the
  landscape side panel. The panel itself behaves in the debug host as described; how the modal sheet pads for the
  keyboard at Material 3 1.4.0 was not checked here.
- Android 10 (the api29 smoke is the orchestrator's) and the operator's phone; dark theme with the field (light only).
- Process death with a typed name: the name is not in the `SavedStateHandle` by construction (a JVM case checks
  `SaveInputs` carries none); no case kills the process.
- Typing with a real keyboard in a device case: the cases type through Compose's text actions; the real keyboard was
  used only by hand (`input text`, backspace, Done) for the screenshots.

Version 1.1 fixes and polish (M6, 2026-12-18): P1 to P3 done (no suggestions flag, Done saves where Save would, the
compact row with Save beside the field); P5 checked and left (the result names the stored, trimmed name); P4 and the
switch starting off left for the operator (Plan of work M6, "Left"). Not verified: that the operator's phone keyboard
hides suggestions (the emulator's Gboard showed none on letters with or without the flag, and one strip after a colon
with it); the app's own landscape side panel with the new row (seen in the debug host only, about 85 dp above the
keyboard against about 126 dp in the app); dark theme.

Version 1.1 review repairs (M7, 2026-12-18): finding 3's save part repaired. The field refuses a trailing dot and a name
over 200 UTF-8 bytes (the saver's rewrites), a default from a long non-Latin source is cut to fit, and the result says a
number was added only when one was. 44 JVM, 10 device, `CHECK PASS T08` on phone4. Not verified: the byte message on
screen (not typeable by `input text`); MediaStore's own behaviour at exactly 200 bytes plus a number (the saver's cap is
T04's and was not re-measured); Android 10. Outside these paths: `feature/clean/CleanFileName.kt` (T09) still loses
`_clean` under the saver's byte cap (the review's third example).

Version 1.3 (M8, 2026-12-18): a cleared name field shows nothing inside it; the line under it names the default; the
field stays empty over a format change and a recreate; Save stores the default. One line removed from `SavePanel.kt`, one
device case (seen to fail on the old code), `CHECK PASS T08` on phone2 (44 JVM, 11 device). Not verified: the app's own
sheet and side panel (T10's end-to-end case), a physical rotation (the recreate button and `ActivityScenario.recreate`
stand for it: both are a configuration change with the ViewModel kept), dark theme, Android 10, the operator's phone.

Retrospective: the first layout put the result lines at the end of the scrolling column, where in target mode they were
below the visible part on a phone; only the screenshots showed it. The footer that never scrolls fixed it in every state.
