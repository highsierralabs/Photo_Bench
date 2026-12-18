---
id: T06-markup
title: Markup
status: draft        # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T00, T04]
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
  - plans/T04-imaging.md
  - plans/T05-editor.md
updated: 2026-12-17
---

# T06: Markup

## 1. Purpose

A user can put text (with a size, a colour, and an outline or a backing box), arrows, lines and freehand strokes on a picture, choose colour and width, and select, move, restyle, edit (text) and delete any mark until the save, each action one undo step; the saved file shows the marks in the same place, proportion and look as the screen (ED-5, and this task's share of ED-7). There is exactly one way a mark is drawn: this task's `MarkPainter`, used by the screen and by the full-resolution export alike.

## 2. Context and orientation

- **Module:** `feature/markup` (Android library, Compose). Package `com.highsierralabs.photobench.feature.markup` unless T00 names another; follow T00's convention. `feature/markup/build.gradle.kts` is T00's.
- **Done before this task starts** (`depends_on`):
  - **T00:** `core/model` (`EditDoc`, `Mark` and its kinds, `Affine`, `Vec2`, `History`, `EditSession`), `contracts` (`EditorTool`, `ToolSession`, `ToolHost`, `ToolFrame`, `MarkPainter`, `Imaging`, `Services`), `ui/common` (theme, `EditorScaffold`, `ZoomableViewport`, `Modifier.toolPointerInput`, colour and size pickers), `testing` (the stand-in tool host, test pictures, pixel probes, `@PhoneSuite`, `FrameStats`, `InputInjector`), `scripts`. The shapes this plan relies on are T05's requests C1 to C11 (in `plans/T05-editor.md` §11, written together with this plan) and this plan's own requests R1 to R5 (§11).
  - **T04 (`imaging`):** `Imaging.paint` (picture, then marks through the `MarkPainter` it was built with), `Imaging.export`, `loadPreview`, `open`, and a factory that builds real `Services` for a debug host with a `MarkPainter` passed in.
  - **Not T05.** This task runs in parallel with the editor and never depends on `feature/editor`. It is seen alone through its own debug host, which wraps `testing`'s stand-in host (`ToolTestHost`, R1) around the markup tool, the real `Imaging` and this task's real painter.
- **Terms.**
  - *Source px*: upright full-resolution source pixels. *Screen px*: viewport pixels.
  - *S*: `ToolHost.sourceToScreen` (source px to screen px for the frame shown; the markup tool's frame is `Output`).
  - *Mark-local units*: the coordinates a mark's points, stroke width and text size are stored in. A mark's `Affine` A maps them into source px (D-03).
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
| `core/model` `Mark.kt` | `Mark` sealed: `Text`, `Arrow`, `Line`, `Freehand`, with the fields of R3 |
| `core/model` `EditDoc.kt`, `Geometry.kt`, `Affine`, `Vec2` | The document; `Affine` helpers of T05's C4 (`det`, `meanScale`, `mapPoint`, `mapVector`, factories) |
| `contracts` `EditorTool.kt` | T05's C1: `EditorTool`, `ToolSession`, `ToolHost`, `ToolFrame` |
| `contracts` `MarkPainter.kt` | The interface this task implements (R2) |
| `contracts` `Imaging.kt` | `paint`, `export` (PNG), `loadPreview`, `open`; tests and the debug host only |
| `ui/common` | Theme; `Modifier.toolPointerInput` (T05's C8); colour picker and size picker (R4) |
| `testing` | `ToolTestHost` (R1); test pictures, pixel probes, `@PhoneSuite`, `PhonePhoto`, `FrameStats`, `InputInjector` (T05's C10) |

### Provides (public API of `feature/markup`)

- `class CanvasMarkPainter() : MarkPainter`: public no-argument constructor; safe to call from the main thread and an export thread at once (no shared mutable `Paint`, `Path` or cache without a lock; per-thread `Paint` objects). T10 builds `Services` with it; T04's `Imaging` calls it after drawing the picture, under the same canvas matrix rules (M2). Drawing for every kind follows §5 M1; the screen and the export use this class and nothing else.
- `fun markupTool(): EditorTool`: `id = "markup"`, frame `Output`, its own icon and label. T10 inserts it into the editor's rail.
- Test tags (resource ids): `pb.markup.kind.<text|arrow|line|freehand>`, `pb.markup.colour.<0..7>`, `pb.markup.width`, `pb.markup.textSize`, `pb.markup.backing.<none|outline|box>`, `pb.markup.text` (the text field), `pb.markup.done`, `pb.markup.delete`, `pb.markup.selection` (the outline drawn round a selected mark, a node with bounds).
- **Debug host** (androidTest, `node scripts/device.mjs host T06 --on phone`): `ToolTestHost` with `markupTool()` over a generated picture, real `Imaging` from T04's factory built with `CanvasMarkPainter`. Extras (T05's C11.5): `pb.picture` = `neutral` (default) | `dark` (the neutral picture darkened by the host) | `card` | `file:<device path>`; `pb.size` = `WxH` (default `4000x3000`); `pb.geometry` = `none` (default) | `rotated` (a crop, a quarter turn and +7 degrees, to see marks under geometry); `pb.theme`; `pb.orientation`; `pb.probe` = `true` logs `PB_PROBE {json}` with the viewport rectangle.
- **Phone benchmark** (androidTest, `@PhoneSuite`): `Pf3FreehandBench.freehandStroke`, run by `node scripts/device-suite.mjs --phone`.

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

**M2. Placing marks.** Goal: each kind is drawn or placed by a finger, one undo step each, under the shared pointer rule (T05 M1's table: two fingers always zoom and pan and cancel a one-finger action).
- `MarkupInteraction` (pure state machine, JVM-tested) over a small event type of its own (down, move with historical points, up, cancel, tap, all in screen px) and a hit-test callback; output: propose, commit, cancel, select, deselect, begin draft.
- `SizeConversion` (pure): placement matrix as defined in §2; dp to local units at placement; for restyling an existing mark, the local-per-screen factor k = 1 / `meanScale`(S·A), so a width chosen in dp on screen now is stored as dp · density · k; a move by a screen delta d is A' = translate(L·d) · A, from the matrix at the start of the move and the total delta.
- The tool's session:
  - Kinds as a segmented button row: Text, Arrow, Line, Freehand. Current style: colour, stroke width (dp), text size (dp), backing. Defaults: arrows, lines and freehand red at 4 dp; text white, 28 dp, outline.
  - Claim for `toolPointerInput`: a pointer that lands on the selected mark (move), or any pointer while the kind is Arrow, Line or Freehand (draw). With Text chosen, an unclaimed one-finger drag pans the viewport when zoomed.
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
- Controls layout: kinds row; colour row (eight swatches, the palette in §10); width picker (2 to 24 dp, presets 2, 4, 8, 12, 16) or, for text, size picker (12 to 96 dp, presets 16, 24, 36, 56) and backing (None, Outline, Box); the text field when a text is drafted or selected; Delete and Done when something is selected. Narrow: rows under the picture; wide: stacked in the side panel (the stand-in host uses `EditorScaffold`).
- The text field sits in the controls area, never in a dialog, so the picture stays in sight; the scaffold's `imePadding` keeps it above the keyboard and the viewport refits to the space left. One line by default, growing to three; Enter inserts a line break, the Done button commits.
- State: the tool's state (kind, current style, selected mark id, the draft's matrix and content, the text field's value) is held in one saveable holder, so `recreate()` keeps all of it, including text being typed. The host keeps a proposal across a configuration change. After process death the draft may be lost (PL-4 allows it); a restored selection id that is not in the document clears.
- Debug host extras and a "Recreate" item, as T05's host has.

Proof: on the debug host, screenshots at phone portrait and landscape, light and dark, with the keyboard up over a draft, opened and described; "Recreate" during typing kept the draft and the field's text; "Recreate" with a mark selected kept the selection.

**M5. Export, the phone benchmark, acceptance.** Goal: the export shows exactly what was placed and stops showing what was deleted; PF-3's freehand case can be measured on the phone.
- `MarkupExportTest` (§6).
- `Pf3FreehandBench.freehandStroke` (`@PhoneSuite`): launches the debug host with `ActivityScenario` (not a Compose test rule, whose clock drives recomposition), on the photo from `pbPhoto` or a generated 12 MP picture in the dry run; chooses Freehand; resets frame statistics; injects through `InputInjector` a 2 s stroke at the display's refresh rate (a spiral of three turns across 60% of the viewport); waits for idle; reads `dumpsys gfxinfo`; checks one history entry and a commit within 250 ms of release; prints `PF3 case=freehand photo=<file name> size=<W>x<H> frames=<n> p95=<ms> max=<ms> settle=<ms>`. Judged by `device-suite.mjs --phone`.
- Dry run on the emulator through `node scripts/check-task.mjs T06 --device --phone-suite-dry-run`; numbers under Surprises.
- If the dry run shows the painter rebuilding long freehand paths each frame as the cost, cache each mark's `Path` by mark value inside the painter (thread-safe) and record it.
- The whole acceptance list; each device case broken once.

Proof: every item of §6 has its evidence in Progress.

## 6. Validation and acceptance

- `node scripts/check-task.mjs T06` exits 0 (compile and JVM tests).
- `node scripts/check-task.mjs T06 --device` exits 0 on the phone AVD; T06's device cases together take under 60 s (starting value).
- `node scripts/check-task.mjs T06 --device --phone-suite-dry-run` prints one `PF3` line.
- `node scripts/deps-check.mjs` passes (no dependency on `feature/editor` or another feature).

**JVM unit tests** (outside the case count):

- `MarkGeometryTest`: `arrowheadScalesWithStroke`, `shortArrowShrinksHead`, `shaftStopsInsideHead`, `freehandPathStartsAndEndsOnItsPoints`, `quadSegmentsPassMidpoints`, `textBlockCentredOnOrigin`, `boxPaddingFollowsSize`, `multiLineHeight`.
- `ThinningTest`: `closePointsDropped`, `rdpKeepsCorners`, `toleranceIsInScreenUnits`, `capAt2000Points`, `twoPointStrokeKept`.
- `SizeConversionTest`: `placementIsUprightOnScreen` (S·A linear part is I/s under each quarter turn, a flip, +7 degrees, 3x zoom and a non-uniform scale), `widthRoundTripsThroughDp`, `restyleAtAnotherZoomGivesChosenScreenWidth`, `moveByScreenDeltaLandsUnderFinger`, `markFollowsLaterTurn` (after a turn of the document the mark's source position is unchanged).
- `MarkHitTestTest`: `lineInsideTolerance`, `lineOutsideTolerance`, `thickStrokeAddsHalfWidth`, `arrowHeadHit`, `textBoxHit`, `topmostWins`, `toleranceConstantInScreenPxAtAnyZoom`.
- `MarkupInteractionTest`: `tapOnMarkSelects`, `tapOnEmptyDeselectsOnly`, `tapOnEmptyWithTextBeginsDraft`, `tapWithArrowMakesNoMark`, `shortDragUnder12dpIsTap`, `slowFreehandKeepsShape`, `reversingFreehandKeepsBothLegs`, `dragOnSelectedMoves`, `dragOnUnselectedWithLineDraws`, `secondFingerCancelsWithoutCommit`, `oneCommitPerAction`, `restyleCommitsOnce`, `emptyDraftCommitsNothing`, `emptiedTextDeletes`, `undoOfSelectedClearsSelection`, `finishPendingCommitsDraft`.

**Device cases** (instrumented, phone AVD; ED-5 has three, ED-7 one of its three, `architecture.md` §6). Each uses the debug host's stand-in host with the real `Imaging` and `CanvasMarkPainter`, generated pictures only, distinct saturated colours per mark on a neutral picture so a colour probe finds each mark. Screen pixels through `captureToImage` of the viewport; export pixels through `Imaging.export` as PNG, decoded in the test. Each was seen to fail once on the planted fault.

| Case | Commitment | Does and reads | Planted fault |
|---|---|---|---|
| `MarkScaleAgreementTest.previewAndFullScaleAgree` | ED-7 (T06's share) | A 4000 x 3000 neutral picture with a crop, a quarter turn and +7 degrees; a red text with box backing ("Photo Bench 1234", two lines), a green arrow, a blue line, a magenta freehand loop, placed through the document. Capture the viewport at fit (preview scale, hardware canvas); cut the picture's rectangle; export at full size (software canvas) and reduce to the same size. For each colour: centroids agree within 1% of the picture's width, bounding-box edges within 1%, pixel counts within 15% | Strokes are drawn with the points mapped by the matrix by hand and the unscaled width, so widths do not scale with the export |
| `MarkupPlaceTest.eachKindPlacedThroughTheUi` | ED-5 | Through the UI: Arrow with green chosen, a drag; Line blue, a drag; Freehand magenta, a slow zigzag of many moves; Text red, a tap, type "Hi", Done. After each, exactly one new history entry and the colour present on screen where the mark was drawn. Then a line drag with a second finger added mid-drag: no history entry and no blue pixels on that path | The line kind's release does not commit (the proposal is cancelled) |
| `MarkupEditTest.selectMoveRestyleEditDelete` | ED-5 | From a committed document with a line and an arrow crossing, and a text: tap the crossing: the arrow (topmost) is selected (`pb.markup.selection` round it); drag it 200 px: its colour at the new place, not the old, one entry. Tap blue: the arrow is blue on screen. Width 16: its blue pixel count rises. Tap the text, set the content to "Hello world": its on-screen bounds widen; choose Box: contrast-colour pixels round it. Select the line, Delete: its colour is gone; undo: it is back. Each action exactly one entry | Hit-testing returns the bottom-most mark, so the line moves instead of the arrow |
| `MarkupExportTest.exportShowsMarksUntilDeleted` | ED-5 | A document with one mark of each kind; export: each colour found at its mark's position mapped through the full output matrix. Delete the text and the freehand through the UI; export: those two colours absent, the other two present | The painter skips text on a canvas that is not hardware-accelerated (so the export lacks text) |

**Phone release check (PF-3, `@PhoneSuite`, not in the gate):** `Pf3FreehandBench.freehandStroke`, one of PF-3's three cases with T05's two. Pass, judged by `device-suite.mjs --phone`: p95 at most 16.7 ms, no frame over 50 ms, one history entry, settle under 250 ms. Planted fault for the dry run: `Thread.sleep(30)` in the freehand move handler must raise the printed p95 above 16.7 ms.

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

- [ ] M1 The painter, and screen against file
- [ ] M2 Placing marks
- [ ] M3 Select, move, restyle, edit, delete
- [ ] M4 Controls, the text field, configuration change
- [ ] M5 Export, the phone benchmark, acceptance

Failed repairs: none

## 9. Surprises and discoveries

None yet.

## 10. Decision log

All numbers are starting values the executor may move with an entry here.

- 2026-12-17. Mark-local units are source px in size at placement, and the placement matrix makes the mark upright on screen (§2). Stroke width and text size chosen in dp are stored through the current matrix, so a mark looks on screen as chosen now and scales with the picture at export. Why: D-03 and ED-7 together; the canvas matrix then does all the scaling, on both canvases.
- 2026-12-17. A later flip mirrors marks, text included, and an unlocked resize stretches them, as if they had been painted in. Why: D-03 says so, and it is what the saved file will show; the user can delete and re-place a mark. The operator may want text kept readable after a flip (report).
- 2026-12-17. Text is drawn with `drawText` under linear text if `MarkScaleAgreementTest` passes; otherwise as a path on both canvases. Why: `architecture.md` §10 names the path as the fallback; the check decides, first.
- 2026-12-17. Arrowhead length 4w, half base 2w, shrunk to half the arrow's length on short arrows. Why: proportional to the stroke at every width, readable at the thinnest preset (2 dp gives an 8 dp head).
- 2026-12-17. Freehand: points kept at 1.5 dp spacing, simplified at 0.5 dp on release, at most 2,000 points; drawn as quadratic segments through midpoints. A tap is not a dot. Why: smooth at 120 Hz input without unbounded documents; a dot would appear on every tap meant to deselect.
- 2026-12-17. Lines and arrows shorter than 12 dp are taps. Hit tolerance 16 dp beyond the stroke edge, 8 dp round a text box; topmost wins.
- 2026-12-17. A tap on empty space with a selection only deselects; with nothing selected and Text chosen it begins a text there. A drag on the selected mark moves it; a drag elsewhere with a drawing kind draws. There is no separate select mode. Why: each touch has one meaning; moving needs a selection first, so drawing over an existing mark still works.
- 2026-12-17. Outline and box colours are chosen automatically for contrast with the text colour (luminance threshold 0.4); box at 72% opacity; outline 0.16 × size. Why: "reads on any picture" without a second colour control; the mark type then needs no extra field.
- 2026-12-17. Palette: white, black, red #E53935, orange #FB8C00, yellow #FDD835, green #43A047, blue #1E88E5, magenta #D81B60. Defaults: shapes red 4 dp, text white 28 dp with outline. Width 2 to 24 dp; text 12 to 96 dp.
- 2026-12-17. Text being typed lives in the tool's saveable state and in a proposal; it survives `recreate()`; after process death it may be lost (PL-4's stated exception). Done, a tap elsewhere, a tool switch, an undo, a save each commit it first.
- 2026-12-17. The freehand PF-3 case runs in this module's debug host (stand-in host, real `Imaging`, real painter), not the real editor. Why: this task may not depend on `feature/editor`; the stand-in paints the same way through the same viewport. T10 may repeat it in the app if the orchestrator wants the editor's chrome counted.

## 11. Contract change requests

State: proposed, to be folded into T00 before it runs. This task also relies on T05's C1 to C11 exactly as written in `plans/T05-editor.md` §11 (the tool interface, `EditSession`, the turned frame, the `Affine` helpers, `Imaging.paint`'s frame argument, the viewport and pointer helper, the scaffold, the test helpers, the script options), and asks for nothing beyond them there.

1. **R1. `testing`: the stand-in tool host.** `@Composable fun ToolTestHost(tool: EditorTool, state: ToolTestHostState, modifier: Modifier = Modifier)` and `class ToolTestHostState(initial: EditDoc, preview: Preview, imaging: Imaging)`, kept in a `ViewModel` of the host activity so it survives `recreate()`. It implements `ToolHost` over `EditSession` (T05's C2) with the same rules as the editor (C1); lays out `EditorScaffold` (C9) with a minimal top bar (Undo `pb.test.undo`, Redo `pb.test.redo`, both calling `finishPending()` first), `ZoomableViewport` (C7) painting `shown` through `Imaging.paint` in the tool's frame, the tool's overlay and controls. It exposes for tests: `session` (the `EditSession`), `historySize`, `commitCount`, `proposalCount`, `sourceToScreen`, `frameToScreen`, `commitDirect(doc)` (sets up a document without the UI), and tags the viewport `pb.test.viewport`. Why: this task is seen and tested alone without `feature/editor`; the brief says the stand-in comes from `testing`.
2. **R2. `contracts` `MarkPainter.kt`: the exact shape.** `fun draw(canvas: android.graphics.Canvas, marks: List<Mark>, sourceToCanvas: Affine)`; `fun hitTest(marks: List<Mark>, sourceToCanvas: Affine, x: Float, y: Float, tolerancePx: Float): Long?` (the id of the topmost mark hit, canvas px). KDoc: an implementation is called from the main thread and an export thread at once; `Imaging.paint` and the export call it after the picture, clipped to the output rectangle in the `Output` frame and unclipped in `Turned`, with `sourceToCanvas` the same matrix the picture was drawn under. Why: the one way a mark is drawn, for screen and file.
3. **R3. `core/model` `Mark.kt`: the fields this plan needs.** All in mark-local units (KDoc as in §2): common `id: Long` (unique in a document; new id = largest + 1), `affine: Affine` (local to source), `colour: Int` (ARGB), `strokeWidth: Float`; `Line(start: Vec2, end: Vec2)`, `Arrow(start: Vec2, end: Vec2)`; `Freehand(points: List<Vec2>)` (two or more); `Text(content: String, size: Float, backing: Backing)` with `enum class Backing { None, Outline, Box }`, the block centred on the local origin, `content` may hold `\n`. Data classes with value equality (no arrays, so `commit` of an equal document pushes nothing). `SessionCodec` writes floats so they read back bit for bit (for example `Float.toRawBits` in hex), so a restored document equals the saved one. Why: the painter, the hit-test and the undo rule depend on these exact meanings; T04 needs none of them beyond passing marks to the painter.
4. **R4. `ui/common` pickers.** `ColourRow(palette: List<Int>, selected: Int?, onPick: (Int) -> Unit)` tagging swatch i `pb.markup.colour.<i>` through a tag prefix parameter; `SizePicker(valueDp: Float, rangeDp: ClosedFloatingPointRange<Float>, presetsDp: List<Float>, onChange: (Float) -> Unit, onChangeFinished: () -> Unit, tag: String)` showing a stroke or a letter preview at the chosen size. Why: `architecture.md` §3.2 puts the pickers in `ui/common`; the palette and ranges are this task's (§10), and a release callback is needed so a picker change commits once.
5. **R5. Build (T00, `feature/markup/build.gradle.kts`):** `lifecycle-viewmodel-compose`, `lifecycle-runtime-compose`; for androidTest only: `imaging`, `testing`, Compose ui-test, androidx.test runner, core, ext.junit. Why: real `Imaging` in device cases and the debug host.

Needed from T04 (not a contract; T04's plan): its `Imaging` implementation takes the `MarkPainter` in its constructor, and the debug `Services` factory takes one as a parameter, so this task's tests and host run the real painter inside the real export.

## 12. Outcomes and retrospective

Not started.
