---
id: T06-markup
title: Markup
status: done         # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T00, T04, T13]
owns:
  - plans/T06-markup.md
  - feature/markup/src/**
reads:
  - architecture.md
  - AGENTS.md
  - core/model/**
  - contracts/**
  - ui/common/**
  - testing/**
  - imaging/**
  - docs/BRIEF.md
  - plans/T00-foundation.md
  - plans/T13-ui-common.md
  - plans/T04-imaging.md
  - plans/T05-editor.md
updated: 2026-12-17
---

# T06: Markup

## 1. Purpose

A user can put text (with a size, a colour, and an outline or a backing box), arrows, lines and freehand strokes on a picture, choose colour and width, and select, move, restyle, edit (text) and delete any mark until the save, each action one undo step; the saved file shows the marks in the same place, proportion and look as the screen (ED-5, and this task's share of ED-7). There is exactly one way a mark is drawn: this task's `MarkPainter`, used by the screen and by the full-resolution export alike.

## 2. Context and orientation

- **Module:** `feature/markup` (Android library, Compose). Package `com.highsierralabs.photobench.feature.markup`; test APK `com.highsierralabs.photobench.feature.markup.test` (T00 §4.1). `feature/markup/build.gradle.kts` is T00's.
- **Done before this task starts** (`depends_on`):
  - **T00:** `core/model` (`EditDoc`, `Mark` and its kinds, `Backing`, `Affine`, `Vec2`, `History`, `EditSession`), `contracts` (`EditorTool`, `ToolSession`, `ToolHost`, `ToolFrame`, `MarkPainter`, `Imaging`, `Services`, the matrix conversions), `testing` (test pictures, pixel probes, `@PhoneSuite`, `PhonePhotos`, `FrameStats`, `InputInjector`, `HostActivity`), `scripts`. The shapes are `plans/T00-foundation.md` §4.
  - **T13 (`ui/common`, `testing-ui`):** `PhotoBenchTheme`, `BenchScaffold`, `ZoomableViewport`, `Modifier.toolPointerInput`, `ColourRow`, `SizePicker`, `MarkPalette`, `BenchIcons` (`pb_ic_*`), the `pb_*` strings; `testing-ui`'s stand-in host `ToolTestHost`, `ToolTestHostState`, `rememberToolTestHostState`, `ToolTestTags`, `HostTheme`. The shapes are `plans/T13-ui-common.md` §4.
  - **T04 (`imaging`):** `Imaging.paint` (picture, then marks through the `MarkPainter` it was built with), `Imaging.export`, `loadPreview`, `open`, and `ImagingFactory.create(context, markPainter, stripper)`, from which a debug host builds real `Services` with this task's `CanvasMarkPainter` passed in (T04 §4).
  - **Not T05.** This task runs in parallel with the editor and never depends on `feature/editor`. It is seen alone through its own debug host, which wraps `testing-ui`'s stand-in host (`ToolTestHost`, T13) around the markup tool, the real `Imaging` and this task's real painter.
- **Terms.**
  - *Source px*: upright full-resolution source pixels. *Screen px*: viewport pixels.
  - *S*: `ToolHost.sourceToScreen` (source px to screen px for the frame shown; the markup tool's frame is `ToolFrame.OUTPUT`).
  - *Mark-local units*: the coordinates a mark's points, stroke width and text size are stored in, all `Double` (T00 §4.2.5). A mark's `Affine` A maps them into source px (D-03).
  - *Placement*: when a mark is created at screen point q, its matrix is A = translate(S⁻¹(q)) · (L / s), where L is the linear part of S⁻¹ and s = `meanScale(S⁻¹)` (source px per screen px). Then S·A has linear part I/s: the mark is upright and undistorted on screen, and one local unit is one source px in size. Line and arrow ends, freehand points: (screen offset from q) · s. Stroke width and text size: dp · density · s.
  - *Draft*: a text mark being typed that is not yet committed.
- **The design this sits in:** D-01 (one painter for screen and file), D-03 (marks live on the picture: a later crop, turn, flip or resize carries them as if painted in), `architecture.md` §10's WYSIWYG risk (text drawn as a path if the hardware and software canvases disagree), PL-4 (a configuration change loses nothing; process death may lose text being typed).

## 3. Scope

- **Owns:** `feature/markup/src/**`: main (the painter, the markup tool, its pure geometry and interaction logic), test (JVM), androidTest (device cases, the debug host, the phone benchmark).
- **Read-only:** everything else, including `feature/markup/build.gradle.kts` (T00).
- **Non-goals:**
  - The editor screen, its viewport, top bar, undo and redo buttons and tool rail (T05). Here the stand-in host supplies them.
  - Painting the picture, export, encoding (T04). This task's painter draws marks only; T04 calls it.
  - The ED-7 end-to-end case on the whole document in the real app (T10).
  - Shapes other than arrows and lines, layers, stickers (non-goals, `architecture.md` §1).

## 4. Interfaces

### Consumes

| From | What |
|---|---|
| `core/model` `Mark.kt` (T00 §4.2.5) | `Mark` sealed: `Line(id, affine, colour, strokeWidth, start, end)`, `Arrow(...)` (head at `end`), `Freehand(..., points)`, `Text(..., content, size, backing)`, `Backing { NONE, OUTLINE, BOX }`; every length `Double`, in mark-local units; `Text.strokeWidth` unused (1.0) |
| `core/model` `EditDoc.kt`, `Geometry.kt`, `Affine`, `Vec2` | The document (`marks`, `nextMarkId()`); `Affine` (`then`, `inverse`, `det`, `meanScale`, `mapPoint`, `mapVector`, `translate`, `scale`) |
| `contracts` `EditorTool.kt` (T00 §4.4.7) | `EditorTool`, `ToolSession`, `ToolHost`, `ToolFrame` |
| `contracts` `MarkPainter.kt` (T00 §4.4.6) | The interface this task implements |
| `contracts` `AndroidAffine.kt` | `Affine.copyInto(Matrix)` |
| `contracts` `Imaging.kt` | `paint`, `export` (`ExportRequest.Quality(OutputFormat.PNG)`), `loadPreview`, `open`; tests and the debug host only |
| `ui/common` (T13 §4) | `PhotoBenchTheme`; `Modifier.toolPointerInput`; `ColourRow` with `MarkPalette`; `SizePicker` (`SizePreview.STROKE` or `LETTER`); `BenchIcons` (`Markup`, `Text`, `Arrow`, `Line`, `Freehand`, `Delete`, `Check`, `Palette`); the `pb_*` strings |
| `testing-ui` (T13 §4), `testing` (T00 §4.6) | `ToolTestHost`, `ToolTestHostState`, `rememberToolTestHostState`, `ToolTestTags`, `HostTheme`; `TestPictures.neutral`/`card`, `FixtureUris`, `Fixtures.large12MpJpeg()`, `PixelProbe`, `SavedFiles`, `PassThroughStripper`, `@PhoneSuite`, `PhonePhotos`, `FrameStats`, `InputInjector`, `TestReport`, `HostActivity` |

### Provides (public API of `feature/markup`)

- `class CanvasMarkPainter() : MarkPainter`: public no-argument constructor; safe to call from the main thread and an export thread at once (no shared mutable `Paint`, `Path` or cache without a lock; per-thread `Paint` objects). T10 builds `Services` with it; T04's `Imaging` calls it after drawing the picture, under the same canvas matrix rules (M2). Drawing for every kind follows §5 M1; the screen and the export use this class and nothing else.
- `fun markupTool(): EditorTool`: `id = "markup"`, frame `ToolFrame.OUTPUT`, icon `BenchIcons.Markup` (from `ui/common`'s set: this module ships no icon of its own, `architecture.md` D-24; an icon the set lacks is a contract change request to T13), its own label. T10 inserts it into the editor's rail.
- Test tags (resource ids): `pb.markup.kind.<text|arrow|line|freehand>`, `pb.markup.colour.<0..7>` (`ColourRow`'s `tagPrefix = "pb.markup.colour."`), `pb.markup.width`, `pb.markup.textSize` (`SizePicker`'s `tag`), `pb.markup.backing.<none|outline|box>`, `pb.markup.text` (the text field), `pb.markup.done`, `pb.markup.delete`, `pb.markup.selection` (the outline drawn round a selected mark, a node with bounds).
- **Debug host** (`feature/markup/src/androidTest/kotlin/.../feature/markup/DebugHostActivity.kt`, extending `testing`'s `HostActivity`, declared exported in the androidTest manifest; `node scripts/device.mjs host T06 --on phone --extra key=value ...`): inside `HostTheme(extras)`, `ToolTestHost(markupTool(), state)` with `state` from `rememberToolTestHostState` over a generated picture, real `Imaging` from `ImagingFactory.create(context, CanvasMarkPainter(), PassThroughStripper)`. Extras, read with `extras.string(...)`: `pb.picture` = `neutral` (default) | `dark` (the neutral picture darkened by the host) | `card` | `file:<device path>`; `pb.size` = `WxH` (default `4000x3000`); `pb.geometry` = `none` (default) | `rotated` (a crop, a quarter turn and +7 degrees, to see marks under geometry); `pb.probe` = `true` logs `PB_PROBE {json}` with the viewport rectangle. `pb.theme` and `pb.orientation` are the base's, as is the "Recreate" button.
- **Phone benchmark** (androidTest, `@PhoneSuite`): `Pf3FreehandBench.freehandStroke`, run by `node scripts/device-suite.mjs --phone`.

**As built (2026-12-17), beside the above; nothing promised was dropped.**
- `markupTool(): EditorTool` (id `markup`, `ToolFrame.OUTPUT`, `BenchIcons.Markup`, label `R.string.pb_markup_tool` "Markup"). `class CanvasMarkPainter()` as promised, plus `localBounds(mark): RectD` (the local bounds the hit-test and the selection outline use). `hitTest` treats `tolerancePx` as the stroke tolerance and half of it as the text tolerance.
- `object MarkupTags` holds every tag of the list above, plus `pb.markup.textHint` (the disabled field shown with Text chosen and nothing typed). Width and size presets are `pb.markup.width.preset.<i>` and `pb.markup.textSize.preset.<i>` (ui/common's `SizePicker`).
- Delete (`pb.markup.delete`) and Done (`pb.markup.done`) replace the kinds row while something is selected or typed; the kinds are not on screen then.
- Debug host extras beyond the list: `pb.marks` = `none` (default) | `sample` (a red boxed two-line text, a green arrow, a blue line, a magenta loop) | `backings` (Plain, Outline and Box in white, yellow and red); `pb.zoom` = a factor the viewport zooms by once. `PB_PROBE` lines also carry `zoom`, `marks` and `history`. Pure helpers public in main: `MarkGeometry`, `MarkHitTest`, `SizeConversion`, `Thinning`, `MarkupInteraction` (with `ToolState`, `MarkupStyle`, `TextDraft`, `MarkKind`).

## 5. Plan of work

**M1. The painter, and screen against file (riskiest).** Goal: every kind is drawn by one class, and a mark drawn at preview scale on the hardware screen canvas lands, at the full scale of the software export canvas, in the same relative place, size and look. Text is where the two canvases are most likely to disagree, so this is checked before any tool UI is built.
- `MarkGeometry` (pure Kotlin, JVM-tested), all in mark-local units:
  - Line: from `start` to `end`, round caps.
  - Arrow: head length h = 4w and half base 2w (w the stroke width); if the arrow is shorter than 2h, h becomes length / 2 and the base scales with it; filled triangle with its tip at `end`; the shaft, butt-capped, stops 0.5w inside the head's base so no cap pokes through and no gap shows.
  - Freehand: one point is not stored (see M2); two or more are drawn as a path of quadratic segments through the midpoints of successive points (move to the first, `quadTo(p[i], mid(p[i], p[i+1]))`, line to the last), round caps and joins.
  - Text: lines split on `\n`, each centred; line height 1.25 × size; the block centred on the local origin. Box backing: a rounded rectangle, padding 0.35 × size across and 0.2 × size down, radius 0.25 × size. Measuring goes through an injected `(line, size) -> width` function, so the layout is pure.
  - Bounds of each kind (local), used by hit-testing and the selection outline.
- `CanvasMarkPainter.draw(canvas, marks, sourceToCanvas)`: for each mark in list order, `canvas.save()`, `concat(sourceToCanvas · A)`, draw in local units, `restore()`. All sizes are local units, so the canvas matrix scales them; nothing is converted to pixels by hand.
  - Paint: anti-alias on; text with `isLinearText` and `isSubpixelText` on and hinting off, so glyph advances scale linearly; typeface `Typeface.DEFAULT_BOLD`.
  - Contrast colour for a text's outline or box: black when the text colour's relative luminance is above 0.4, else white.
  - Outline backing: the text stroked first (stroke width 0.16 × size, round joins, contrast colour), then filled in the text colour. Box backing: the box in the contrast colour at 72% opacity, then the text.
- `MarkScaleAgreementTest` (the device case of §6) is written now and run on the emulator. If text agrees within its thresholds, keep `drawText`. If it does not, switch text to a path (`Paint.getTextPath` per line, cached per mark value, drawn with `drawPath` on both canvases) and run the case again; record both results under Surprises and the choice in the Decision log.
- The debug host: `ToolTestHost` over a neutral picture with a fixed document of one mark of each kind (no tool UI yet beyond the stand-in's), to see the painter on screen.

Proof: `MarkGeometryTest` passes; `MarkScaleAgreementTest` passes on the phone AVD; a screenshot of the four marks on the host, at phone portrait, opened and described.

**M2. Placing marks.** Goal: each kind is drawn or placed by a finger, one undo step each, under the shared pointer rule (T13 §2's table: two fingers always zoom and pan and cancel a one-finger action).
- `MarkupInteraction` (pure state machine, JVM-tested) over a small event type of its own (down, move with historical points, up, cancel, tap, all in screen px) and a hit-test callback; output: propose, commit, cancel, select, deselect, begin draft.
- `SizeConversion` (pure): placement matrix as defined in §2; dp to local units at placement; for restyling an existing mark, the local-per-screen factor k = 1 / `meanScale`(S·A), so a width chosen in dp on screen now is stored as dp · density · k; a move by a screen delta d is A' = translate(L·d) · A, from the matrix at the start of the move and the total delta.
- The tool's session:
  - Kinds as a segmented button row with `BenchIcons.Text`, `Arrow`, `Line`, `Freehand`: Text, Arrow, Line, Freehand. Current style: colour, stroke width (dp), text size (dp), backing. Defaults: arrows, lines and freehand red at 4 dp; text white, 28 dp, outline.
  - Claim for `Modifier.toolPointerInput(key, claim, ...)`: a pointer that lands on the selected mark (move), or any pointer while the kind is Arrow, Line or Freehand (draw). With Text chosen, an unclaimed one-finger drag pans the viewport when zoomed.
  - Arrow and Line: down sets the start, the drag proposes the mark, release commits it; shorter than 12 dp on screen is not a mark, it is handled as a tap.
  - Freehand (`startImmediately`, so the stroke starts at the finger): keeps a point when it is at least 1.5 dp (screen) from the last kept one, historical points included; proposes the stroke as it grows; on release simplifies it (Ramer-Douglas-Peucker, tolerance 0.5 dp in screen units converted to local units), raising the tolerance by 1.5x until at most 2,000 points remain, and commits. A release before touch slop is a tap, not a dot.
  - Text: a tap on empty space with nothing selected begins a draft at that point (placement matrix, empty content) and focuses the text field (M4). Typing proposes the document with the draft; Done, a tap elsewhere, or `finishPending` commits it as one step; empty content commits nothing.
  - A second finger during any of these: `cancel()`, nothing committed.
- On the phone emulator, the user-made cases first, through `node scripts/device.mjs input` and screenshots in `.tmp/T06/m2/`: a tap with Arrow chosen (no mark), a short drag under 12 dp (no mark), a slow freehand loop, a freehand stroke that reverses on itself, a stroke started at the screen's left edge, a line cut off by a second finger and redrawn, a stroke while zoomed to 4x, a text placed near the picture's edge. Write what was seen under Progress.

Proof: `MarkupInteractionTest`, `SizeConversionTest` and `ThinningTest` pass; the device case `MarkupPlaceTest` passes; the screenshots opened and described.

**M3. Select, move, restyle, edit, delete.** Goal: the rest of ED-5.
- `MarkHitTest` (pure, in screen px): each mark's local geometry mapped through S·A; a line, arrow shaft or freehand polyline is hit within 16 dp plus half its on-screen stroke width; an arrow's head triangle is hit inside or within 16 dp; a text inside its on-screen box (the box backing's rectangle, or the text block's bounds) grown by 8 dp. Topmost wins (last in the list). `CanvasMarkPainter.hitTest` calls it with the platform's text measurer.
- A tap on a mark selects it; a tap on empty space with a selection only deselects. The selected mark shows a dashed outline round its on-screen bounds (drawn by the overlay, not part of the document).
- A drag that starts on the selected mark moves it (proposed each frame, one commit on release). A drag on an unselected mark with a drawing kind chosen draws a new mark over it.
- Controls switch to the selection: the colour row, the width or size picker, the backing choice (text), the text field holding the content (text), Delete, Done. Each restyle is one commit (a colour tap; a picker on release); it also becomes the current style for new marks. Editing a text proposes each keystroke and commits once on Done, deselect or `finishPending`; emptied text deletes the mark (one step).
- Undo and redo come from the host. When the committed document no longer holds the selected mark, the selection clears; a draft survives an undo of something else.

Proof: `MarkHitTestTest` passes; the device case `MarkupEditTest` passes; screenshots of a selected arrow, a text with a box, and a text being edited, opened and described.

**M4. Controls, the text field, configuration change.** Goal: the controls fit phone and wide windows, and nothing is lost on rotation.
- Controls layout: kinds row; colour row (`ColourRow(MarkPalette, ...)`: eight swatches, the palette in §10, which is `ui/common`'s `MarkPalette`); width picker (`SizePicker` with `SizePreview.STROKE`, 2 to 24 dp, presets 2, 4, 8, 12, 16) or, for text, size picker (`SizePreview.LETTER`, 12 to 96 dp, presets 16, 24, 36, 56) and backing (None, Outline, Box); the text field when a text is drafted or selected; Delete (`BenchIcons.Delete`) and Done (`BenchIcons.Check`) when something is selected. Narrow: rows under the picture; wide: stacked in the side panel (the stand-in host uses `BenchScaffold`, as the editor does).
- The text field sits in the controls area, never in a dialog, so the picture stays in sight; the scaffold's `imePadding` keeps it above the keyboard and the viewport refits to the space left. One line by default, growing to three; Enter inserts a line break, the Done button commits.
- State: the tool's state (kind, current style, selected mark id, the draft's matrix and content, the text field's value) is held in one saveable holder, so `recreate()` keeps all of it, including text being typed. The host keeps a proposal across a configuration change. After process death the draft may be lost (PL-4 allows it); a restored selection id that is not in the document clears.
- Debug host extras as in §4; the "Recreate" button is the `HostActivity` base's (`pb.host.recreate`).

Proof: on the debug host, screenshots at phone portrait and landscape, light and dark, with the keyboard up over a draft, opened and described; "Recreate" during typing kept the draft and the field's text; "Recreate" with a mark selected kept the selection.

**M5. Export, the phone benchmark, acceptance.** Goal: the export shows exactly what was placed and stops showing what was deleted; PF-3's freehand case can be measured on the phone.
- `MarkupExportTest` (§6).
- `Pf3FreehandBench.freehandStroke` (`@PhoneSuite`): launches the debug host with `ActivityScenario` (not a Compose test rule, whose clock drives recomposition), on the largest photo in the `photoDir` folder (`PhonePhotos.largest(context)`, closed in `@After`) or `Fixtures.large12MpJpeg()` in the dry run (`PhonePhotos.available` false); chooses Freehand; resets frame statistics (`FrameStats.reset`); injects through `InputInjector.drag(path: List<Vec2>, durationMs, rateHz)` a 2 s stroke at the display's refresh rate (a spiral of three turns across 60% of the viewport); waits for idle; reads `dumpsys gfxinfo` through `FrameStats.read`; checks one history entry (`historySize`) and a commit within 250 ms of release; prints through `TestReport.line`, in T00 §5 M8's format, `PF3 case=freehand photo=<file name> size=<W>x<H> frames=<n> refreshHz=<f> median=<ms> p95=<ms> max=<ms> settle=<ms>`. Judged by `device-suite.mjs --phone` against `architecture.md` §5 (median within one display frame, 95th percentile within two, none over 50 ms).
- Dry run on the emulator through `node scripts/check-task.mjs T06 --device --phone-suite-dry-run`; numbers under Surprises.
- If the dry run shows the painter rebuilding long freehand paths each frame as the cost, cache each mark's `Path` by mark value inside the painter (thread-safe) and record it.
- The whole acceptance list; each device case broken once.

Proof: every item of §6 has its evidence in Progress.

## 6. Validation and acceptance

- `node scripts/check-task.mjs T06` exits 0 (compile and JVM tests).
- `node scripts/check-task.mjs T06 --device` exits 0 on the phone AVD (it takes the shared emulator's lease and leaves out `@PhoneSuite` classes); T06's device cases together take under 60 s (starting value).
- `node scripts/check-task.mjs T06 --device --phone-suite-dry-run` prints one `PF3` line.
- `node scripts/deps-check.mjs` passes (no dependency on `feature/editor` or another feature).

**JVM unit tests** (outside the case count):

- `MarkGeometryTest`: `arrowheadScalesWithStroke`, `shortArrowShrinksHead`, `shaftStopsInsideHead`, `freehandPathStartsAndEndsOnItsPoints`, `quadSegmentsPassMidpoints`, `textBlockCentredOnOrigin`, `boxPaddingFollowsSize`, `multiLineHeight`.
- `ThinningTest`: `closePointsDropped`, `rdpKeepsCorners`, `toleranceIsInScreenUnits`, `capAt2000Points`, `twoPointStrokeKept`.
- `SizeConversionTest`: `placementIsUprightOnScreen` (S·A linear part is I/s under each quarter turn, a flip, +7 degrees, 3x zoom and a non-uniform scale), `widthRoundTripsThroughDp`, `restyleAtAnotherZoomGivesChosenScreenWidth`, `moveByScreenDeltaLandsUnderFinger`, `markFollowsLaterTurn` (after a turn of the document the mark's source position is unchanged).
- `MarkHitTestTest`: `lineInsideTolerance`, `lineOutsideTolerance`, `thickStrokeAddsHalfWidth`, `arrowHeadHit`, `textBoxHit`, `topmostWins`, `toleranceConstantInScreenPxAtAnyZoom`.
- `MarkupInteractionTest`: `tapOnMarkSelects`, `tapOnEmptyDeselectsOnly`, `tapOnEmptyWithTextBeginsDraft`, `tapWithArrowMakesNoMark`, `shortDragUnder12dpIsTap`, `slowFreehandKeepsShape`, `reversingFreehandKeepsBothLegs`, `dragOnSelectedMoves`, `dragOnUnselectedWithLineDraws`, `secondFingerCancelsWithoutCommit`, `oneCommitPerAction`, `restyleCommitsOnce`, `emptyDraftCommitsNothing`, `emptiedTextDeletes`, `undoOfSelectedClearsSelection`, `finishPendingCommitsDraft`.

**Device cases** (instrumented, phone AVD; ED-5 has three, all here; ED-7 one of its three, with T05's and T10's; `architecture.md` §6). Each uses the debug host's stand-in host (`ToolTestHost`) with the real `Imaging` and `CanvasMarkPainter`, generated pictures only, distinct saturated colours per mark on a neutral picture so a colour probe finds each mark. Screen pixels through `captureToImage` of the viewport (`ToolTestTags.VIEWPORT`); export pixels through `Imaging.export(doc, ExportRequest.Quality(OutputFormat.PNG))`, decoded with `SavedFiles.decode`; history counts from `ToolTestHostState.historySize`. Each was seen to fail once on the planted fault.

| Case | Commitment | Does and reads | Planted fault |
|---|---|---|---|
| `MarkScaleAgreementTest.previewAndFullScaleAgree` | ED-7 (1 of 3, with T05's `ScreenMatchesExportTest` and T10's `WysiwygTest`) | A 4000 x 3000 neutral picture with a crop, a quarter turn and +7 degrees; a red text with box backing ("Photo Bench 1234", two lines), a green arrow, a blue line, a magenta freehand loop, placed through the document. Capture the viewport at fit (preview scale, hardware canvas); cut the picture's rectangle; export at full size (software canvas) and reduce to the same size. For each colour: centroids agree within 1% of the picture's width, bounding-box edges within 1%, pixel counts within 15% | Strokes are drawn with the points mapped by the matrix by hand and the unscaled width, so widths do not scale with the export |
| `MarkupPlaceTest.eachKindPlacedThroughTheUi` | ED-5 (1 of 3) | Through the UI: Arrow with green chosen, a drag; Line blue, a drag; Freehand magenta, a slow zigzag of many moves; Text red, a tap, type "Hi", Done. After each, exactly one new history entry and the colour present on screen where the mark was drawn. Then a line drag with a second finger added mid-drag: no history entry and no blue pixels on that path | The line kind's release does not commit (the proposal is cancelled) |
| `MarkupEditTest.selectMoveRestyleEditDelete` | ED-5 (2 of 3) | From a committed document with a line and an arrow crossing, and a text: tap the crossing: the arrow (topmost) is selected (`pb.markup.selection` round it); drag it 200 px: its colour at the new place, not the old, one entry. Tap blue: the arrow is blue on screen. Width 16: its blue pixel count rises. Tap the text, set the content to "Hello world": its on-screen bounds widen; choose Box: contrast-colour pixels round it. Select the line, Delete: its colour is gone; undo: it is back. Each action exactly one entry | Hit-testing returns the bottom-most mark, so the line moves instead of the arrow |
| `MarkupExportTest.exportShowsMarksUntilDeleted` | ED-5 (3 of 3) | A document with one mark of each kind; export: each colour found at its mark's position mapped through the full output matrix. Delete the text and the freehand through the UI; export: those two colours absent, the other two present | The painter skips text on a canvas that is not hardware-accelerated (so the export lacks text) |

**Phone release check (PF-3, `@PhoneSuite`, not in the gate):** `Pf3FreehandBench.freehandStroke`, one of PF-3's three cases with T05's two (T10 adds none). Pass, judged by `device-suite.mjs --phone` from the `PF3` line: the median frame within one display frame, the 95th percentile within two, no frame over 50 ms (one frame = 1000 / refreshHz), one history entry, settle under 250 ms. Planted fault for the dry run: `Thread.sleep(30)` in the freehand move handler must raise the printed median above one frame and the p95 above two.

**What must be seen** (screenshots through `node scripts/device.mjs shot`, opened, described in Progress): each kind on a light and a dark picture (`pb.picture` = `neutral`, `dark` and `card`); text with each backing on a busy picture (`card`); a selected mark; the keyboard up over a draft at phone portrait; phone landscape with the controls beside the picture; light and dark themes; marks under the `rotated` geometry.

**Human checks:** text legibility of each backing on busy real photos (`architecture.md` §6's inspection); the screen against a 100% crop of the saved file for text (the ED-7 inspection); whether the palette reads on any picture; how drawing, selecting and moving feel under a real finger, and whether 16 dp hit tolerance is right on the phone; whether freehand looks smooth at the thinning tolerance.

## 7. Idempotence and recovery

- Every check is re-runnable. Device cases build their pictures in the test's own cache and delete their exports; nothing goes to MediaStore.
- The debug host and test APK install under this module's own package; reinstalling is harmless. Never uninstall another package.
- Never `connectedAndroidTest` or `connectedCheck` (`AGENTS.md` §3); device cases run only through `check-task.mjs T06 --device`.
- Scratch in `.tmp/T06/`; deleting it loses only screenshots.
- A half-done change in `feature/markup/src` breaks no sibling (D-09). `node scripts/check-task.mjs T06` is the way back to green.
- The switch to text drawn as paths (M1) is one internal function; switching back is safe at any time, and `MarkScaleAgreementTest` decides.

## 8. Progress

- [x] M1 The painter, and screen against file (2026-12-17). `MarkGeometry`, `CanvasMarkPainter` (per-thread `Paint`/`Path`/`Matrix`, `drawText` under linear text), the pure `MarkHitTest`, `SizeConversion`, `Thinning` and `MarkupInteraction` written together; `check-task T06`: JVM 42/42 passed. `MarkScaleAgreementTest` on phone2: pass, `text centroid=0.07% edges=0.10% count=1.3%`, `arrow 0.01% / 0.10% / 0.2%`, `line 0.12% / 0.00% / 0.4%`, `freehand 0.04% / 0.10% / 0.7%` (picture 954x1272 on screen, export 2595x3461). Planted fault (lines and freehand drawn with points mapped by hand and the unscaled width): FAIL `line count 176.2%, freehand edges 1.05%, freehand count 173.5%`; reverted, pass again. Screenshot `.tmp/T06/m1/sample.png` (portrait, light, rotated geometry, the four sample marks): the red text on its light-grey rounded box reads cleanly, two lines centred; the green arrow's head is a clean filled triangle with no cap poking through; the blue line has round ends; the magenta loop is smooth with no visible corners. The controls show the kinds row (Text, Arrow, Line, Draw with icons), the eight swatches with red selected, the width picker at 4.
- [x] M2 Placing marks (2026-12-17). `MarkupInteraction` drives the tool through `toolPointerInput`; `SizeConversion`, `Thinning` tested (JVM 43/43 with `dragOnDraftMovesItWithoutCommit`, added when moving a text being typed was made possible). `MarkupPlaceTest` on phone2: pass (`arrow: 945 px of its colour`, `line: 935`, `freehand: 791`, `text: 1686`, `second finger: blue before 10310, after 10310`, no entry). Planted fault (a line's release cancels instead of committing): FAIL `line: one history entry expected:<3> but was:<2>` (the JVM suite caught it too: 7 of 43 failed); reverted. User-made cases on phone2 through `device.mjs input`, screenshots in `.tmp/T06/m2/`: a tap with Arrow chosen made no mark and a 20 px drag (under 12 dp = 31.5 px) made none (probe: history stayed 1); an arrow drag placed a red arrow with its tip at the release point (`arrow.png`); a slow 31-point freehand loop (`input motionevent`, about 120 ms a point) is a smooth closed ellipse, and a stroke that goes right 300 px and comes back keeps both legs, its turn rounded inwards by about 15 px because the scripted points are 100 px apart (the midpoint smoothing; a finger gives points 1.5 dp apart) (`freehand.png`); **a stroke started at x = 3 px (the screen's left edge) closed the host** (the back gesture took it, `edge.png` shows the screen behind), so the overlay now excludes 40 dp strips along both side edges, over the picture's height (at most 200 dp, the system's limit), whenever a drag would draw or move; the same stroke then drew a line from the picture's edge and the host stayed (`edge2.png`); at 4x zoom (`pb.zoom=4`, a host extra added for this: one-finger input cannot pinch) a stroke and a line are 4 dp wide on screen under the finger (`zoom4.png`); a text begun 47 px inside the picture's top left corner centres on the tap, so half of it hangs over the edge and is clipped by the output rectangle as the export will be (`text-edge.png`), and the keyboard came up with the field, the colours and Delete and Done above it. A line cut off by a second finger: covered by the device case (`MultiTouch.dragThenSecondFinger`); `device.mjs input` has one finger only.
- [x] M3 Select, move, restyle, edit, delete (2026-12-17). `MarkHitTest` (JVM: the seven cases of §6 pass), selection outline (a white dashed line over a dark one, so it shows on any picture) with the node `pb.markup.selection`. `MarkupEditTest` on phone2: first run FAILED (`expected:<596.9> but was:<396.9>`: the drag drew a fourth mark instead of moving the arrow), because selecting a shape added a Delete/Done row, the controls grew and the viewport refitted, so the picture moved up under the test's stored point; repaired by the layout (Delete and Done take the kinds row's place while something is selected; Text keeps a disabled hint field), not by the test, and the test now also asserts that selecting a shape leaves the picture where it was. Then pass: `move: green at the new place 810, at the old 0`; `width: blue 11389 -> 37938`; `text: red width 62 -> 364`; `box: box-grey pixels 0 -> 30649`; delete and undo, each action one entry. Planted fault (hit-test returns the bottom-most mark): FAIL `the tap on the crossing did not select the arrow expected:<2> but was:<1>`; reverted. Screenshots `.tmp/T06/m3/`: `selected-arrow.png` (card picture: the outline sits round the arrow, Delete and Done replace the kinds, the picker shows its width), `selected-text.png` (the boxed two-line text selected: field with its content, colours, size, Plain/Outline/Box with Box chosen, all on screen without scrolling), `editing-text.png` (keyboard up: Delete and Done, the field and the colours stay above it, the picture refits above them and shows the typed "1234XY" live). Failed repairs to one behaviour: none (one layout change).
- [x] M4 Controls, the text field, configuration change (2026-12-17). One saveable holder (`ToolStateCodec`, strings, numbers round-trip exactly) keeps kind, style, selection and draft. Seen on phone2, screenshots `.tmp/T06/m4/`: Recreate while editing a selected text kept the selection, the field's "Photo Bench / 1234XY" and the proposal (history still 1; `recreate-typing.png`); Recreate while typing a new text kept the draft and the field ("Draft", history 1; `draft-before.png`, `draft-after-recreate.png`); the keyboard closes on recreate (focus is not restored). Phone landscape, dark theme, dark picture: the controls sit in the side panel, the marks read on the dark picture, the box shows light grey (`landscape-dark.png`); a text selected in landscape does not move the picture (`landscape-text-selected.png`). Texts in each backing in white, yellow and red on the busy card (`backings-card.png`) and on the neutral picture in the dark theme (`backings-neutral-dark.png`): Outline and Box read on both; Plain red on mid grey is weak, as plain text is.
- [x] M5 Export, the phone benchmark, acceptance (2026-12-17). `MarkupExportTest` on phone2: pass (`Text: 1486 px of its colour at its place`, `Arrow 1318`, `Line 1048`, `Freehand 1220`; after deleting text and freehand through the UI: `red 0, magenta 0, green 1318, blue 1048`). Planted fault (the painter skips text on a canvas that is not hardware-accelerated): FAIL `Text is not in the export at its place (0 px)`; reverted. `Pf3FreehandBench` dry run (`check-task T06 --device --on phone2 --phone-suite-dry-run`): `PF3 case=freehand photo=pbtest_large-v1-4000x3000.jpg size=4000x3000 frames=121 refreshHz=60.00 median=34.00 p95=53.00 max=200.00 settle=2`, one entry, 97 points kept; the last run, on the final code, `median=26.00 p95=42.00 max=150.00 settle=2` (the emulator varies run to run with four emulators on the PC). Planted fault (`Thread.sleep(30)` in the freehand move handler): `median=53.00 p95=69.00 max=250.00`; reverted. A control run with freehand not drawn at all gave `median=34.00 p95=46.00 max=48.00`: on the emulator the frame cost is the stand-in host repainting the picture, not the mark, so no `Path` cache was added. The phone's numbers are the orchestrator's (`device-suite.mjs --phone`). Final: `check-task T06 --device --on phone2`: JVM 43/43, device 4/4, 56 s in all (build 6 s); `deps-check: OK`.

Failed repairs: none.

## 9. Surprises and discoveries

- `device.mjs input tap` does not reach a tool as a tap: its down and up carry the same time and position, which `isSyntheticCancel()` (ui/common) reads as the system taking the pointer, so `toolPointerInput` sends Cancel and no Tap. A scripted tap on a tool's overlay must be `swipe x y x y 80`; device cases use `InputInjector.drag(listOf(p, p), 60, 60)`. Buttons and other clickables are not affected. `[O]`
- A stroke started at the screen's left edge closed the debug host (the back gesture), as wave 1 warned; fixed with `systemGestureExclusion` strips (M2). Only 200 dp a side can be excluded, so on a tall picture a stroke started at the edge outside that band still goes back. `[O]`
- The viewport refits when the controls change height, keeping the content point at its centre, so the picture moves by half the change. Selecting a shape no longer changes the height (M3); selecting a text while a shape kind is chosen still adds the field and the backing row and moves the picture (portrait only; beside the picture in landscape nothing moves). `[O]`
- ED-7 agreement with `drawText` under linear text, hinting off: text centroid 0.07%, edges 0.10%, pixel count 1.3% between the hardware screen and the software export; the path fallback was not needed. `[O]`
- The first run of `MarkScaleAgreementTest` (the first launch after install) failed with "text not on the screen" and every run since passed; the cause was not found. The cases now wait until the picture's centre on screen is no longer the backdrop before reading the screen. `[O]`
- PF-3 on the emulator: the median frame is 34 ms whether or not the stroke is drawn, so the emulator's numbers say nothing about the painter; the phone's run decides. `[O]`

## 10. Decision log

All numbers are starting values the executor may move with an entry here.

- 2026-12-17. Mark-local units are source px in size at placement, and the placement matrix makes the mark upright on screen (§2). Stroke width and text size chosen in dp are stored through the current matrix, so a mark looks on screen as chosen now and scales with the picture at export. Why: D-03 and ED-7 together; the canvas matrix then does all the scaling, on both canvases.
- 2026-12-17. A later flip mirrors marks, text included, and an unlocked resize stretches them, as if they had been painted in. Why: D-03 says so, and it is what the saved file will show; the user can delete and re-place a mark. The design took this as built (`architecture.md` D-25), and it is among the decisions put to the operator.
- 2026-12-17. Text is drawn with `drawText` under linear text if `MarkScaleAgreementTest` passes; otherwise as a path on both canvases. Why: `architecture.md` §10 names the path as the fallback; the check decides, first.
- 2026-12-17. Arrowhead length 4w, half base 2w, shrunk to half the arrow's length on short arrows. Why: proportional to the stroke at every width, readable at the thinnest preset (2 dp gives an 8 dp head).
- 2026-12-17. Freehand: points kept at 1.5 dp spacing, simplified at 0.5 dp on release, at most 2,000 points; drawn as quadratic segments through midpoints. A tap is not a dot. Why: smooth at 120 Hz input without unbounded documents; a dot would appear on every tap meant to deselect.
- 2026-12-17. Lines and arrows shorter than 12 dp are taps. Hit tolerance 16 dp beyond the stroke edge, 8 dp round a text box; topmost wins.
- 2026-12-17. A tap on empty space with a selection only deselects; with nothing selected and Text chosen it begins a text there. A drag on the selected mark moves it; a drag elsewhere with a drawing kind draws. There is no separate select mode. Why: each touch has one meaning; moving needs a selection first, so drawing over an existing mark still works.
- 2026-12-17. Outline and box colours are chosen automatically for contrast with the text colour (luminance threshold 0.4); box at 72% opacity; outline 0.16 × size. Why: "reads on any picture" without a second colour control; the mark type then needs no extra field.
- 2026-12-17. Palette: white, black, red #E53935, orange #FB8C00, yellow #FDD835, green #43A047, blue #1E88E5, magenta #D81B60. Defaults: shapes red 4 dp, text white 28 dp with outline. Width 2 to 24 dp; text 12 to 96 dp.
- 2026-12-17. Text being typed lives in the tool's saveable state and in a proposal; it survives `recreate()`; after process death it may be lost (PL-4's stated exception). Done, a tap elsewhere, a tool switch, an undo, a save each commit it first.
- 2026-12-17. The freehand PF-3 case runs in this module's debug host (stand-in host, real `Imaging`, real painter), not the real editor. Why: this task may not depend on `feature/editor`; the stand-in paints the same way through the same viewport. PF-3 stays at three cases (T05's two and this one); T10 adds none.
- 2026-12-17 (plan aligned with T00's contracts and T13's plan). Marks are `Double` throughout and `Backing` is `NONE`, `OUTLINE`, `BOX` (the first draft asked for `Float` and mixed-case constants); the stand-in host is `testing-ui`'s (T13), laid out with `BenchScaffold`; the pickers are `ColourRow` with `MarkPalette` and `SizePicker`; icons are `ui/common`'s `pb_ic_*`; the PF-3 bench reads `photoDir` and prints `refreshHz` and `median`; the debug host extends `HostActivity` and builds `Services` from `ImagingFactory` with `CanvasMarkPainter`.

- 2026-12-17 (executor). Text stays `drawText` (linear text, subpixel, hinting off, `Typeface.DEFAULT_BOLD`): `MarkScaleAgreementTest` passed with wide margins (Surprises). The path fallback is in place behind `CanvasMarkPainter.TEXT_AS_PATH` (false), one switch.
- 2026-12-17 (executor). `MarkupInteraction` takes `toolPointerInput`'s callbacks (claim, tap, dragStart, drag with historical points, dragEnd, cancel) as its events instead of a down/move/up type of its own: ui/common already turns pointers into exactly those, under T13's rules, and a second event type would only translate them back.
- 2026-12-17 (executor). `MarkPainter.hitTest`'s single `tolerancePx` is used for strokes and arrow heads; texts get half of it (16 dp and 8 dp from the tool, as §5 says).
- 2026-12-17 (executor). A tap anywhere while a new text is being typed commits it (nothing when empty) and does nothing else; a tap on the text itself keeps typing. A new text being typed can be dragged to where it belongs before Done (it hung half off the picture when begun near an edge, M2); the drag moves the draft and commits nothing. Drawing a new mark lets go of a selection, committing a pending text edit first. Restyling a text whose content was changed commits the content first (two entries for two actions).
- 2026-12-17 (executor). While a drag would draw or move (a drawing kind chosen, or a selection), the overlay excludes 40 dp strips along both side edges from the system's back gesture, over the picture's height and at most 200 dp a side (the system's limit). Why: a stroke from the edge closed the screen (Surprises).
- 2026-12-17 (executor). Controls: while something is selected (or a text is being typed) Delete and Done take the kinds row's place; with Text chosen and nothing typed a disabled field says "Tap to place text". Why: selecting a mark must not change the controls' height, or the viewport refits and the picture jumps under the finger (M3's first failure). Changing kind is not offered while something is selected (it would only deselect); Done or a tap elsewhere ends the selection.
- 2026-12-17 (executor). The freehand kind is labelled "Draw": "Freehand" with its icon did not fit a quarter of the phone's width.
- 2026-12-17 (executor). With the keyboard up over a text, the controls shrink to Delete and Done, the field and the colours, so the picture keeps a usable height above them.
- 2026-12-17 (executor). No `Path` cache: the dry run's frame time did not change when the stroke was not drawn at all (M5).

## 11. Contract change requests

Filed at planning; T00's plan and T13's plan settled all five, and T05's C1 to C11, which this task also relied on (their fates are in `plans/T05-editor.md` §11). Each request's fate is at its start. None open.

1. **R1** [provided by T13 (§4, `testing-ui`, not `testing`): `ToolTestHost(tool, state, modifier)`, `ToolTestHostState(initial, preview, imaging)` with `host`, `session`, `historySize`, `commitCount`, `proposalCount`, `sourceToScreen`, `frameToScreen`, `commitDirect`, `undo`, `redo`; `rememberToolTestHostState`; `ToolTestTags.VIEWPORT`, `UNDO`, `REDO`] **`testing`: the stand-in tool host.** `@Composable fun ToolTestHost(tool: EditorTool, state: ToolTestHostState, modifier: Modifier = Modifier)` and `class ToolTestHostState(initial: EditDoc, preview: Preview, imaging: Imaging)`, kept in a `ViewModel` of the host activity so it survives `recreate()`. It implements `ToolHost` over `EditSession` (T05's C2) with the same rules as the editor (C1); lays out `EditorScaffold` (C9) with a minimal top bar (Undo `pb.test.undo`, Redo `pb.test.redo`, both calling `finishPending()` first), `ZoomableViewport` (C7) painting `shown` through `Imaging.paint` in the tool's frame, the tool's overlay and controls. It exposes for tests: `session` (the `EditSession`), `historySize`, `commitCount`, `proposalCount`, `sourceToScreen`, `frameToScreen`, `commitDirect(doc)` (sets up a document without the UI), and tags the viewport `pb.test.viewport`. Why: this task is seen and tested alone without `feature/editor`; the brief says the stand-in comes from `testing`.
2. **R2** [folded (T00 §4.4.6); the clipping per frame is stated in `Imaging.paint`'s KDoc (§4.4.3)] **`contracts` `MarkPainter.kt`: the exact shape.** `fun draw(canvas: android.graphics.Canvas, marks: List<Mark>, sourceToCanvas: Affine)`; `fun hitTest(marks: List<Mark>, sourceToCanvas: Affine, x: Float, y: Float, tolerancePx: Float): Long?` (the id of the topmost mark hit, canvas px). KDoc: an implementation is called from the main thread and an export thread at once; `Imaging.paint` and the export call it after the picture, clipped to the output rectangle in the `Output` frame and unclipped in `Turned`, with `sourceToCanvas` the same matrix the picture was drawn under. Why: the one way a mark is drawn, for screen and file.
3. **R3** [folded (T00 §4.2.5, §4.2.10) with `Double` in place of `Float` (D-T00-12) and `Backing { NONE, OUTLINE, BOX }`; `Text` keeps a `strokeWidth` (unused, 1.0); the codec writes `Double.toString` and reads it back bit for bit] **`core/model` `Mark.kt`: the fields this plan needs.** All in mark-local units (KDoc as in §2): common `id: Long` (unique in a document; new id = largest + 1), `affine: Affine` (local to source), `colour: Int` (ARGB), `strokeWidth: Float`; `Line(start: Vec2, end: Vec2)`, `Arrow(start: Vec2, end: Vec2)`; `Freehand(points: List<Vec2>)` (two or more); `Text(content: String, size: Float, backing: Backing)` with `enum class Backing { None, Outline, Box }`, the block centred on the local origin, `content` may hold `\n`. Data classes with value equality (no arrays, so `commit` of an equal document pushes nothing). `SessionCodec` writes floats so they read back bit for bit (for example `Float.toRawBits` in hex), so a restored document equals the saved one. Why: the painter, the hit-test and the undo rule depend on these exact meanings; T04 needs none of them beyond passing marks to the painter.
4. **R4** [provided by T13 (§4 Pickers): `ColourRow(palette, selected, onPick, modifier, tagPrefix)`, `SizePicker(valueDp, rangeDp, presetsDp, onChange, onChangeFinished, modifier, tag, preview, colour)`, `MarkPalette` holding §10's eight colours] **`ui/common` pickers.** `ColourRow(palette: List<Int>, selected: Int?, onPick: (Int) -> Unit)` tagging swatch i `pb.markup.colour.<i>` through a tag prefix parameter; `SizePicker(valueDp: Float, rangeDp: ClosedFloatingPointRange<Float>, presetsDp: List<Float>, onChange: (Float) -> Unit, onChangeFinished: () -> Unit, tag: String)` showing a stroke or a letter preview at the chosen size. Why: `architecture.md` §3.2 puts the pickers in `ui/common`; the palette and ranges are this task's (§10), and a release callback is needed so a picker change commits once.
5. **R5** [folded (T00 §4.1): main `:ui:common`, lifecycle-viewmodel-compose, lifecycle-runtime-compose; test junit, coroutines-test; androidTest `:imaging` and `:testing-ui`] **Build (T00, `feature/markup/build.gradle.kts`):** `lifecycle-viewmodel-compose`, `lifecycle-runtime-compose`; for androidTest only: `imaging`, `testing`, Compose ui-test, androidx.test runner, core, ext.junit. Why: real `Imaging` in device cases and the debug host.

Needed from T04 (not a contract; T04's plan) [provided by T04 §4: `ImagingFactory.create(context, markPainter, stripper)`]: its `Imaging` implementation takes the `MarkPainter` in its constructor, and the debug `Services` factory takes one as a parameter, so this task's tests and host run the real painter inside the real export.

## 12. Outcomes and retrospective

Done 2026-12-17. Acceptance: `check-task T06` and `check-task T06 --device --on phone2` exit 0 (JVM 43/43; device 4/4; 56 s in all, so the four cases take about 50 s, under the 60 s starting value); `--phone-suite-dry-run` prints one `PF3` line; `deps-check: OK` (no dependency on another feature). Every device case was seen to fail on its planted fault (M1, M2, M3, M5). ED-5's three cases and ED-7's one are here; PF-3's freehand case is written and dry-run.

Not verified, and why:
- **On the operator's phone**: nothing. The PF-3 freehand numbers (median within one frame at 120 Hz) come only from `device-suite.mjs --phone`; the emulator's 34 ms median is the emulator's (M5).
- **How it feels under a real finger**, whether 16 dp hit tolerance is right, and whether freehand looks smooth at the thinning tolerance (§6 human checks): scripted input only.
- **Text legibility on real busy photos** and a 100% crop of a saved file beside the screen (the ED-7 inspection): generated pictures only.
- **Screen and export painting at the same moment** (two threads): the painter keeps everything per thread, but no case draws on both at once.
- **Process death**: a text being typed may be lost (PL-4 allows it); not exercised. The tool's restore after process death also depends on T10's session restore.
- **A second finger during a freehand stroke or a move**: JVM only (`secondFingerCancelsWithoutCommit`); on the device only a line was cut off.
- **Tablet and Android 10**: not run here.
- A stroke started at a screen edge outside the 200 dp band the system lets the overlay exclude still goes back (a stated limit).

Retrospective: building the pure state machine first, with the fake host over `EditSession`, made the UI mostly wiring; the JVM suite caught the line fault on its own (7 of 43 failed; the other faults were run on the device only). The device found what the JVM could not: the back gesture taking an edge stroke, `input tap` reading as a cancel, and the picture jumping when the controls changed height. Looking at screenshots changed the layout twice (the action row, the compact keyboard layout).
