---
id: T05-editor
title: The editor screen
status: draft        # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T00, T01, T04]
owns:
  - plans/T05-editor.md
  - feature/editor/src/**
reads:
  - architecture.md
  - AGENTS.md
  - core/model/**
  - contracts/**
  - ui/common/**
  - testing/**
  - core/geometry/**
  - imaging/**
  - docs/BRIEF.md
  - plans/T01-geometry.md
  - plans/T04-imaging.md
  - plans/T06-markup.md
updated: 2026-12-17
---

# T05: The editor screen

## 1. Purpose

A user can open one picture (or a join) and crop it with handles, a draggable box and presets, pinch to zoom and pan, rotate and flip, straighten with a ruler, 0.1 degree nudges and a grid, resize by pixels or percentage with the result shown first, and undo and redo every step, with the tools under the picture on a phone and beside it on a wide window; what the screen shows is what the save writes (ED-1 to ED-4, ED-6, PF-3, and this task's share of ED-7 and PL-1). The screen hosts every tool through one interface (`EditorTool`), which its own two tools prove before markup (T06) plugs in.

## 2. Context and orientation

- **Module:** `feature/editor` (Android library, Compose). Package `com.highsierralabs.photobench.feature.editor` unless T00 names another; follow T00's convention. `feature/editor/build.gradle.kts` is T00's.
- **Done before this task starts** (`depends_on`):
  - **T00:** the build; `core/model` (`EditDoc`, `SourceRef`, `Geometry`, `Affine`, `Mark`, `History`, `SessionCodec`, `Limits`); `contracts` (`Imaging`, `MarkPainter`, `EditorTool`, `Services` and its composition local); `ui/common` (theme, the tools-under-or-beside scaffold, the zoomable viewport and its pointer rule, pickers); `testing` (generated pictures, fakes, pixel probes, device helpers, the stand-in tool host); `scripts` (`check-task.mjs`, `device.mjs`, `device-suite.mjs`). The exact shapes this plan relies on are in §11; T00 folds them in before it runs.
  - **T01 (`core/geometry`):** the crop and straighten maths (`architecture.md` §3.2). T01's plan had no body when this plan was written. This plan assumes the functions below and uses T01's real names, recording the mapping in the Decision log. T05 never re-implements this maths; a gap is a defect report to T01.
    - `AspectPreset`: Free, Original (the aspect of the picture after quarter turns), 1:1, 4:3, 3:4, 3:2, 2:3, 16:9, 9:16.
    - `CropHandle`: the four corners, the four edges, and Move (the whole box).
    - `dragCrop(start: Geometry, sourceSize, handle, totalDelta: Vec2 in turned-frame px, preset, minSide): Geometry`: from the geometry at the start of the drag and the total delta since the finger went down; the box stays inside the straightened picture and keeps the preset's aspect; Move translates and clamps.
    - `straighten(start, sourceSize, angleDeg, preset): Geometry`: called with the geometry from before the gesture. Sets the angle. An automatic crop (`Geometry.cropAuto`) becomes the largest upright rectangle with no blank corners (of the preset's aspect; the largest-area one under Free). A crop the user made by hand is kept exactly while it fits and is otherwise shrunk about its own centre with its own aspect; it is never replaced (`architecture.md` D-18).
    - `applyPreset(g, sourceSize, preset): Geometry`: the largest rectangle of that aspect inside the straightened picture, centred on the current crop's centre as far as it fits.
    - `turn(g, sourceSize, clockwise)`, `flip(g, sourceSize, horizontal)`: the geometry and its crop carried with the picture.
    - Resize arithmetic: from a width (aspect locked), a height (locked), a free width and height, or a percentage, to integer output dimensions and the `scaleX`, `scaleY` that `Geometry.outputSize` turns back into exactly those dimensions, with the pixel cap of `Limits` applied and reported (requested size, capped size).
  - **T04 (`imaging`):** `Imaging.open`, `loadPreview` (with the source's upright pixel size), `paint` (the only way the editor draws a picture, D-01), `export`. T04 also publishes a factory that builds real `Services` for a debug host, with the `MarkPainter` passed in (the same factory T07's plan assumes).
- **Terms.**
  - *Source px*: upright pixels of the full-resolution source (orientation applied).
  - *Turned frame*: the picture after quarter turns, flip and the straighten rotation about its centre; at angle 0 it coincides with the quarter-turned picture's pixel grid. The crop rectangle lives here (§11 C3).
  - *Output px*: the pixels of the saved file: the crop, times `scaleX`, `scaleY`.
  - *Frame*: what the viewport shows. `Output` (the result, cropped and scaled: every tool but crop) or `Turned` (the whole straightened picture, the crop box over it, the outside dimmed: the geometry tool).
  - *Proposal*: a document shown live during a gesture, not on the undo stack. *Commit*: a document pushed on the undo stack, once per completed action.
- **The design this screen sits in:** D-01 (the screen paints the document with `Imaging.paint`, the same painter the export uses), D-02 (crop, rotate, flip and straighten edit one `Geometry`), D-03 (marks carry their own matrix, so geometry changes carry them), §3.3 (propose while dragging, commit on release), PL-4 (configuration change loses nothing; after process death the app restores the history and the tool), PL-1 (§5's rule: beside the picture when the window is at least 600 dp wide and wider than tall).
- **Performance shape (PF-3):** a gesture changes only a proposal held in snapshot state and read inside the viewport's draw lambda, so a drag invalidates drawing, not composition. The picture is a preview of at most 2,048 px long side (or the window's long side, §5), drawn with one matrix; nothing full-size is touched until the save.

## 3. Scope

- **Owns:** `feature/editor/src/**`: main (screen, state holder, the geometry tool, the resize tool), test (JVM), androidTest (device cases, the debug host, the phone benchmark).
- **Read-only:** everything else, including `feature/editor/build.gradle.kts` (T00).
- **Non-goals:**
  - The maths of crop, straighten, turn, flip and resize (T01). Painting, decoding, export and encoding (T04).
  - The markup tool and the mark painter (T06). The editor hosts markup through `EditorTool` and never imports `feature/markup`.
  - The save sheet (T08): the editor raises `Save`. The clean flow (T09): the editor raises `RemoveMetadata`. Navigation, the session file and restore after process death (T10): the editor exposes its snapshot and accepts one back.
  - The end-to-end ED-7 case with every mark kind (T10) and the PL-4 recreate and kill cases (T10).
  - A sharper decode at high zoom (a region decode): not planned; see §10.

## 4. Interfaces

### Consumes

| From | What |
|---|---|
| `core/model` `EditDoc.kt`, `Geometry.kt` | `EditDoc`, `SourceRef`, `Geometry` with `outputSize`, `sourceToOutput`, and the turned-frame functions of §11 C3; `Affine` with the helpers of C4 |
| `core/model` `History.kt`, `EditSession` (C2) | The undo stack and the propose/commit value over it |
| `core/model` `SessionCodec.kt` | Encodes `History<EditDoc>` (T10 uses it; T05's unit test round-trips a snapshot through it) |
| `core/model` `Limits.kt` | Pixel cap, preview long side |
| `core/geometry` (T01) | The functions listed in §2 |
| `contracts` `EditorTool.kt` | `EditorTool`, `ToolSession`, `ToolHost`, `ToolFrame` (C1) |
| `contracts` `Imaging.kt` | `loadPreview` returning a `Preview` with `sourceSize`; `paint(canvas, doc, preview, frame, frameToCanvas)` (C5); `export` (tests) |
| `contracts` `Services.kt` | The composition local and the bundle |
| `ui/common` | Theme; `EditorScaffold` (C9); `ZoomableViewport` and `ViewportState` (C7); `Modifier.toolPointerInput` (C8) |
| `testing` | Test pictures, pixel probes, `FakeMarkPainter`, `@PhoneSuite`, the phone-photo argument helper, `FrameStats`, `InputInjector` (C10) |

### Provides (public API of `feature/editor`)

For T10, and for T06 only through `contracts`:

- `data class EditorSnapshot(val history: History<EditDoc>, val toolId: String?)`, with `companion fun start(source: SourceRef, sourceSize: IntSize): EditorSnapshot` (identity geometry, crop the whole picture, scale 1, no marks, no tool). The value T10 persists (PL-4); `toolId` is the active tool's `EditorTool.id`.
- `class EditorViewModel : ViewModel`, built by `EditorViewModel.factory(services: Services, initial: EditorSnapshot)`.
  - `val snapshot: StateFlow<EditorSnapshot>`: changes on a commit, an undo, a redo or a tool switch, never per frame. T10 writes it to the session.
  - Loads the preview through `Imaging.loadPreview` in `viewModelScope`; survives rotation with its proposal, history and preview. After process death T10 rebuilds it from a restored snapshot; the preview reloads.
- `@Composable fun EditorScreen(viewModel: EditorViewModel, tools: List<EditorTool>, onEvent: (EditorEvent) -> Unit, modifier: Modifier = Modifier)`.
  - `tools` is the rail in order. T10 passes `editorOwnTools()` with T06's `markupTool()` inserted; recommended order: geometry, markup, resize. A `toolId` in the snapshot that matches no tool is ignored.
- `sealed interface EditorEvent`: `Save(doc: EditDoc)`, `RemoveMetadata(source: SourceRef)`, `Back`. The editor calls the active session's `finishPending()` before raising `Save` or `Back`.
- `fun editorOwnTools(): List<EditorTool>`: the geometry tool (`id = "geometry"`, frame `Turned`) and the resize tool (`id = "resize"`, frame `Output`).
- Test tags (with `testTagsAsResourceId` set on the screen's root, so UI Automator sees them): `pb.editor.root`, `pb.editor.viewport`, `pb.editor.back`, `pb.editor.undo`, `pb.editor.redo`, `pb.editor.save`, `pb.editor.removeMetadata`, `pb.editor.fit`, `pb.editor.tool.<id>`; geometry: `pb.geometry.preset.<free|original|1x1|4x3|3x4|3x2|2x3|16x9|9x16>`, `pb.geometry.rotateLeft`, `pb.geometry.rotateRight`, `pb.geometry.flipH`, `pb.geometry.flipV`, `pb.geometry.dial`, `pb.geometry.angle`, `pb.geometry.nudgeMinus`, `pb.geometry.nudgePlus`, `pb.geometry.resetAngle`, `pb.geometry.reset`; resize: `pb.resize.width`, `pb.resize.height`, `pb.resize.lock`, `pb.resize.percent`, `pb.resize.result`, `pb.resize.capNotice`, `pb.resize.apply`, `pb.resize.reset`.
- The editor's own `ToolHost` follows `contracts`' rules exactly as T00's stand-in host in `testing` does (both are built on `EditSession`, C2), so a tool that works in the stand-in works here.
- **Debug host** (androidTest, launched by `node scripts/device.mjs host T05 --on phone`), intent extras (C11): `pb.picture` = `card` (default) | `neutral` | `file:<device path>`; `pb.size` = `WxH` (default `3000x2000`); `pb.tool` = a tool id; `pb.theme` = `light` | `dark` | `system`; `pb.orientation` = `portrait` | `landscape`; `pb.probe` = `true` logs one `PB_PROBE {json}` line per layout with the screen coordinates of the eight crop handles, the dial's centre and the viewport's rectangle. A "Recreate" item in the host's own bar calls `Activity.recreate()` to check a configuration change.
- **Phone benchmark** (androidTest, `@PhoneSuite`, excluded from the gate): `Pf3EditorBench` with `cropHandleDrag` and `straightenDrag`, run by the orchestrator through `node scripts/device-suite.mjs --phone` (§6).

## 5. Plan of work

**M1. Gestures on the viewport (riskiest).** Goal: in the geometry tool's `Turned` frame, handle drags, box drags, one-finger pan, two-finger pinch and pan, and taps coexist, under the rule below, on the phone emulator.

The rule, carried out by `ui/common`'s viewport and pointer helper (C7, C8); T05 supplies only the claim:

| Finger(s) | Where it lands | Becomes | What the user sees |
|---|---|---|---|
| Two at any moment | Anywhere | Pinch zoom about the fingers' centre and pan. A one-finger drag in progress is cancelled: its proposal is dropped and nothing is committed | The picture zooms; a half-dragged handle snaps back |
| One, inside a handle's 48 dp target | A corner (wins over an edge where targets overlap), then an edge | Handle drag after touch slop | The box edge follows the finger under the preset; a rule-of-thirds grid shows in the box |
| One, inside the box, not on a handle | Box interior | Box move after touch slop | The box slides, clamped inside the picture; grid shows |
| One, elsewhere | Outside the box, or any frame without a claim | Pan, only when zoomed in | The view pans; at fit nothing moves |
| One, up before slop | Anywhere | Tap: nothing in the geometry tool | |
| A finger left after a pinch | | Nothing until every finger is up | |

The work:
- `CropDragSession` (pure Kotlin): holds the geometry at the start, the handle and the start point in turned-frame px; each move maps the pointer through the inverse of `frameToScreen` (fixed during the drag, since a second finger cancels) and calls T01's `dragCrop` with the total delta. Absolute mapping means a reversal answers at once, and after the box hits a limit it stays there until the finger comes back to where the handle is, then follows again ("limit reached and left").
- `CropHitTest` (pure): from the crop's eight handle points on screen and the box's screen rectangle, the handle under a point (corners first, then edges, then Move, else none). With a box under 96 dp a side, edge targets shrink so the corners stay reachable.
- The geometry tool's overlay: dims outside the box (50% black scrim), draws the box (2 dp, white with a 1 dp dark outline), corner L-marks (24 dp, 4 dp thick) and edge bars, the grid while a drag is active; registers the claim with `toolPointerInput`; `Modifier.systemGestureExclusion` over handle targets within 32 dp of the window's left or right edge, so a handle drag from the screen edge is not taken by the back gesture.
- The viewport in the `Turned` frame: content is the turned frame's nominal box (the quarter-turned picture), fit with a 24 dp margin, so the content size does not change while a handle moves or the angle changes; the straightened picture is painted by `Imaging.paint(frame = Turned)` and its corners may extend past the box.
- A minimal editor shell (viewport, the geometry tool's overlay only, the state holder's propose/commit/cancel) in the debug host, enough to try the cases.
- On the phone emulator, the user-made cases first, through `node scripts/device.mjs input` and screenshots in `.tmp/T05/m1/`: a short drag under slop on a handle (a tap: nothing changes), a slow drag of the bottom-right corner, a reversal mid-drag, a corner dragged past the picture's edge and back, a start from the screen's left edge on the left-edge handle, a start on empty space outside the box when zoomed (pans), a box move, a handle drag cut off by a second finger and resumed with one finger after all are up, a pinch then a handle drag at 3x zoom. Write what was seen under Progress and Surprises.

Proof: `CropDragSessionTest` and `CropHitTestTest` pass (§6); the device case `GestureArbitrationTest` passes; the screenshots were opened and what they show is written in Progress. If `ui/common`'s viewport does not share pointers as C7 and C8 say, that is a defect report to T00, not a local workaround.

**M2. The editor shell and its state.** Goal: tools plug in through `EditorTool`, every commit is one undo step, and the screen fits phone and wide windows.
- `EditorStateHolder` (pure Kotlin over `EditSession<EditDoc>`): `shown`, `committed`, `propose`, `commit` (equal to the current top: clears the proposal, pushes nothing), `cancel`, `undo`, `redo`, `selectTool(id)`, `snapshot`. Before undo, redo, a tool switch, Save and Back it calls the active session's `finishPending()`. `EditorViewModel` wraps it, loads the preview, and implements `ToolHost` for the active tool, with `frameToScreen` and `sourceToScreen` (`ViewMatrices`, pure, from the viewport's content-to-screen matrix and the geometry, for both frames) held in snapshot state.
- `EditorScreen`: `ui/common`'s `EditorScaffold` with the top bar (Back, Undo, Redo, disabled at the ends, Save as a filled tonal button), the picture slot (the viewport, the picture painted from `shown` inside the draw lambda, the active session's overlay above it, a "Fit" chip when zoomed above 1.05x), the controls slot (the active session's controls), and the tool rail (one button per tool, icon and label; tapping the active one deselects it). Icons are vector drawables in this module's resources (Material's icon library is not on the classpath, §9).
- No tool active: the `Output` frame, a one-line hint in the controls area, and, when the document is unedited (`isUnedited`: identity geometry, scale 1, no marks) and the source is a single stored file, a "Remove metadata" button that raises `RemoveMetadata(source)` (OUT-5's third entry point). After an edit the button goes; undoing back to the start brings it back.
- Back with a tool active deselects it; with none it raises `Back`. A preview still loading shows a progress indicator and disables the rail.
- Frame switch: entering the geometry tool shows the `Turned` frame and fits it; leaving it shows `Output` and fits that. Rotation keeps the relative zoom and the centre point (C7).

Proof: `EditorStateHolderTest` and `ViewMatricesTest` pass; the device case `ToolsBesideOrUnderTest` passes; on the debug host, screenshots at phone portrait and landscape, light and dark, were opened and described; "Recreate" kept the tool, the history, a pending proposal and the zoom.

**M3. The geometry tool's controls.** Goal: ED-2's presets, ED-3, and ED-4.
- Controls (narrow: three rows under the picture; wide: stacked in the side panel):
  - Presets as a scrolling row of filter chips: Free, Original, 1:1, 4:3, 3:4, 3:2, 2:3, 16:9, 9:16. Choosing one commits `applyPreset` (one step); the chip stays as the tool's state (saveable), and drags obey it.
  - Straighten: a horizontal ruler dial, one tick a degree, a longer tick every 5, labels every 15, range -45.0 to +45.0, the value as text ("+3.4 deg"). Dragging the ruler proposes `straighten` at the new angle each frame and commits once on release. 8 dp of drag a degree (starting value). The angle is kept as an integer count of tenths, so nudges never drift. Buttons -0.1 and +0.1 (one step each; held down they repeat every 80 ms after 400 ms and commit once on release) and Reset angle. While the dial moves or a nudge repeats, a fine upright grid (lines every 1/8 of the box's shorter side) shows over the crop box.
  - Rotate left, Rotate right, Flip horizontal, Flip vertical: one commit each through T01's `turn` and `flip`. The view refits after a turn.
  - Reset: back to identity geometry (one step).
- Straighten follows `architecture.md` D-18 through T01's `straighten`: an automatic crop is re-fitted to the largest upright rectangle under the chosen preset; a crop made by hand is kept while it fits and shrunk about its centre when it does not, and grows back when the angle returns. The dial passes the geometry from before the gesture on every move. The user may then move the handles, which stay inside the straightened picture. "Reset crop" (T01's `resetCrop`) makes the crop automatic again.

Proof: the device cases `CropDragExportTest`, `TurnsAndFlipsExportTest` and `StraightenExportTest` pass; `StraightenDialTest` passes; screenshots of the dial mid-drag with the grid, and of a 1:1 crop on a straightened picture, opened and described.

**M4. The resize tool.** Goal: ED-1 and the cap notice.
- Frame `Output`. Controls: "From 3,000 x 2,000" (the current crop's size), Width and Height fields (number keyboard), a lock toggle (on by default), a Percent field with chips 25, 50, 75, 100, the result line ("Result: 1,000 x 667 px") shown before anything is applied, the cap notice when the requested size passes `Limits`' pixel cap (for example "Over the N MP limit: will be saved at W x H", N from `Limits`; the wording from `ui/common`'s cap-notice helper if T00 provides it, as T07's plan requests), Apply (one commit of the capped scale) and Reset (scale 1).
- `ResizeForm` (pure): the fields' text, which field was typed last, the lock; derives the result through T01's arithmetic. Invalid or empty text disables Apply and says why ("Enter a width from 1 to M", M the largest width the cap allows at the current aspect).
- The picture does not change while typing (the fit hides a uniform scale); after Apply the `Output` frame refits to the new aspect when it changed.
- A later crop keeps the scale factor, so the output size follows the crop; the "From" and "Result" lines always show the current values.

Proof: `ResizeFormTest` and the device case `ResizeExportTest` pass; a screenshot with the cap notice showing, opened and described.

**M5. What you see is what you save; undo across a session.** Goal: ED-6 and this task's share of ED-7 shown on pixels.
- The editor draws the picture only through `Imaging.paint`; this milestone proves it against the export with `ScreenMatchesExportTest` and the whole history with `UndoRedoSessionTest`.
- `EditorSnapshot` round-trips through `SessionCodec` (unit test), so T10 can restore it.

Proof: the two device cases and `EditorSnapshotCodecTest` pass.

**M6. The phone benchmark and acceptance.** Goal: PF-3 can be measured on the operator's phone by the orchestrator, and every acceptance item has run.
- `Pf3EditorBench` (`@PhoneSuite`): launches the debug host activity with `ActivityScenario` (not a Compose test rule, whose test clock drives recomposition and would falsify frame times), on the photo named by the instrumentation argument `pbPhoto` (copied into the test's cache by `testing`'s helper), or on a generated 12 MP card when the argument is absent (the dry run). It selects the geometry tool, reads the handle and dial positions from the activity, resets frame statistics, and injects a real 2 s drag through `InputInjector` at the display's refresh rate:
  - `cropHandleDrag`: the bottom-right corner inward 30% of the box, back out 20%, then in again, over 2 s.
  - `straightenDrag`: the dial from 0 to about +20 degrees and back to about -10 over 2 s.
  Then it waits for idle, reads `dumpsys gfxinfo` for the test package through `FrameStats`, checks that exactly one history entry was added and that the commit landed within 250 ms of the finger lifting, and prints one instrumentation status line: `PF3 case=<name> photo=<file name> size=<W>x<H> frames=<n> p95=<ms> max=<ms> settle=<ms>`. It asserts nothing about the frame times; `device-suite.mjs --phone` judges them against §5 (p95 at most 16.7 ms, no frame over 50 ms) and prints the verdict. It never prints anything else about the photo.
- Run it once on the emulator through `node scripts/check-task.mjs T05 --device --phone-suite-dry-run`, record the numbers in Surprises (they say nothing about the phone; they prove the bench runs).
- Run the whole acceptance list; break each device case once (§6) and record that it failed.

Proof: the dry run printed two `PF3` lines; every item of §6 has its evidence in Progress.

## 6. Validation and acceptance

- `node scripts/check-task.mjs T05` exits 0 (compile and JVM tests).
- `node scripts/check-task.mjs T05 --device` exits 0 on the phone AVD; T05's device cases together take under 90 s (starting value; generated pictures of 3000 x 2000 built once per run through `testing`'s fixture cache).
- `node scripts/check-task.mjs T05 --device --phone-suite-dry-run` prints two `PF3` lines.
- `node scripts/deps-check.mjs` passes (no dependency on `feature/markup` or another feature).

**JVM unit tests** (outside the case count; each class runs in well under a second):

- `CropDragSessionTest`: `followsTotalDeltaFromStart`, `reversalAnswersAtOnce`, `limitReachedThenLeftFollowsWhenFingerReturns`, `presetAspectKeptDuringCornerDrag`, `edgeDragUnderPresetMovesBothNeighbours` (as T01 defines), `moveClampedInsideStraightenedPicture`, `minSideRespected`, `cancelRestoresStartGeometry`.
- `CropHitTestTest`: `cornerBeatsEdge`, `edgeBeatsInterior`, `interiorIsMove`, `outsideIsUnclaimed`, `smallBoxKeepsCornersReachable`.
- `StraightenDialTest`: `dragMapsToAngleAt8dpPerDegree`, `quantisedToTenths`, `clampedAtPlusMinus45`, `tenNudgesMakeExactlyOneDegree`, `resetReturnsZero`.
- `EditorStateHolderTest`: `proposeLeavesHistory`, `commitPushesOnce`, `commitOfEqualDocPushesNothing`, `cancelDropsProposal`, `undoRedoAcrossKinds`, `finishPendingCalledBeforeUndoRedoSwitchSaveBack`, `snapshotChangesOnlyOnCommitUndoRedoSwitch`, `isUneditedAfterUndoToStart`, `unknownToolIdIgnored`.
- `ViewMatricesTest`: `outputFrameMapsCropCornersToViewport`, `turnedFrameMapsPictureCorners`, `sourceToScreenThroughTurnsFlipAngleAndScale` (each of the four turns, both flips, +7.5 degrees, a non-uniform scale), `inverseRoundTrips`.
- `ResizeFormTest`: `lockedWidthDerivesHeight`, `lockedHeightDerivesWidth`, `percentDerivesBoth`, `unlockedKeepsBoth`, `typedDimensionsSurviveOutputSize` (for many sizes, `Geometry.outputSize` after Apply equals the typed numbers), `capNoticeWhenOverCap`, `invalidTextDisablesApply`.
- `EditorSnapshotCodecTest`: `historyAndToolSurviveCodec`.

**Device cases** (instrumented, phone AVD; at most three per commitment, `architecture.md` §6). Generated pictures only. Exports go through the real `Imaging.export` as PNG and are decoded in the test; screen pixels come from Compose's `captureToImage` of `pb.editor.viewport`. Each was seen to fail once on the planted fault.

| Case | Commitment | Does and reads | Planted fault |
|---|---|---|---|
| `ResizeExportTest.typedSizesExportExactly` | ED-1 | On a 3000 x 2000 card: width 1000 locked shows height 667 and "Result: 1,000 x 667" before Apply; Apply; export is 1000 x 667. Percent 50: 1500 x 1000. Unlocked 800 x 800: export 800 x 800. A percentage derived from `Limits` so the request is at least 1.5 times over the cap: the cap notice shows the capped size from T01's arithmetic, and the committed document's `outputSize` equals it (no export at that size) | The lock is ignored: typing the width leaves the height unchanged |
| `CropDragExportTest.handleAndBoxDragsExportAsTheMathsSays` | ED-2 | Card with distinct corner colours and a 3x3 lattice of coloured dots. Preset 1:1; drag the bottom-right handle inward by a known screen delta; the expected geometry is T01's `dragCrop` from the same start, handle and delta mapped through the host's `frameToScreen`; the export is square, its size equals the expected crop within 1 px, and the top-left corner colour is still at the top-left. Then a box drag: the export's dot lattice shifted by the expected amount (dot centroids within 1% of the width) | The preset is not passed to the solver (Free is used) |
| `GestureArbitrationTest.pinchHandleAndCancelCoexist` | ED-2 | Pinch out: the viewport's zoom rises above 2 and a dot's screen centroid moves away from the centre as the matrix says. At that zoom a handle drag commits exactly one history entry. A handle drag with a second finger added mid-drag: no history entry, the box back where it was (screen probe of the box's edge). One finger outside the box pans when zoomed | The overlay claims every pointer, so pinch never reaches the viewport |
| `TurnsAndFlipsExportTest.cornersLandWhereTheyBelong` | ED-3 | Card with four corner colours and an up-arrow. Through the buttons: right once, twice, three times; left once; flip horizontal; flip vertical (each from the start, with undo between). Each export: the corner colours at the expected corners and the dimensions swapped after an odd number of turns | Rotate left and rotate right call the same direction |
| `StraightenExportTest.largestRectangleNoBlankCorners` | ED-4 | Drag the dial to about +10 degrees, then nudge to exactly +10.3 (the angle text reads "+10.3 deg"; ten nudges change the stored angle by exactly 1.0). The grid shows while dragging (screen probe of grid-line pixels inside the box during the drag, none after release). Export: size equals T01's largest rectangle within 1 px; the four corner pixels and those 2 px in are opaque card pixels (alpha 255, not the flatten colour) | The auto-crop uses the unrotated picture's bounds, leaving blank corners |
| `UndoRedoSessionTest.undoToStartRedoToEnd` | ED-6 | Through the UI: a crop drag, a preset, a turn, a flip, a straighten drag, a nudge, a resize. Each added exactly one entry. Export E. Undo to the start: the document equals the start one and the export equals the plain card's pixels; redo to the end: the document equals the end one and the export equals E pixel for pixel | A commit is pushed on every proposal frame (the count is off) |
| `ScreenMatchesExportTest.croppedStraightenedScreenAgreesWithFile` | ED-7 (T05's share) | Card with the dot lattice; crop, +7.5 degrees, a turn, a resize to 60%; no tool active (`Output` frame). Capture the viewport; cut the picture's rectangle (from `frameToScreen`); export; reduce both to the same size: mean absolute difference under 12 of 255 per channel, and every dot's centroid agrees within 1% of the width | The screen's paint call is given a geometry with the angle set to 0 |
| `ToolsBesideOrUnderTest.layoutFollowsWindowShape` | PL-1 (T05's share) | The screen inside a 411 x 914 dp box: controls' bounds are below the viewport's; inside 914 x 411 dp: controls' left edge is at or right of the viewport's right edge; at both, the viewport is not blank (picture pixels present) | The editor passes a fixed "under" layout to the scaffold |

**Phone release check (PF-3, `@PhoneSuite`, not in the gate):** `Pf3EditorBench.cropHandleDrag` and `Pf3EditorBench.straightenDrag`, run by the orchestrator with `node scripts/device-suite.mjs --phone` on a 50 MP photo; together with T06's `Pf3FreehandBench` these are PF-3's three cases. Pass: p95 at most 16.7 ms and no frame over 50 ms during each drag, one history entry per drag, settle under 250 ms. Planted fault for the dry run: a `Thread.sleep(30)` in the dial's drag callback must make `straightenDrag` print a p95 above 16.7 ms.

**What must be seen** (screenshots through `node scripts/device.mjs shot`, opened by the executor, described in Progress): the editor with no tool, the geometry tool, mid handle drag with the thirds grid, mid dial drag with the fine grid, and the resize tool with the cap notice; at phone portrait and landscape, in light and dark (`pb.theme`, `pb.orientation`); after "Recreate" in the middle of a crop proposal.

**Human checks:** how handles, box and dial feel under a real finger, and whether 8 dp a degree is right (the phone, operator's checklist); whether the preview is sharp enough to crop precisely at high zoom on a 50 MP photo; whether the grids read on light and dark photos; the editor on a real tablet (a named gap unless connected); PF-3's numbers on the phone (the orchestrator's release check).

## 7. Idempotence and recovery

- Every check is re-runnable. Device cases build their pictures in the test's own cache and delete what they export; they write nothing to MediaStore.
- The debug host and test APK install under this module's own package; reinstalling is harmless. Never uninstall another package.
- Never `connectedAndroidTest` or `connectedCheck` (`AGENTS.md` §3); device cases run only through `check-task.mjs T05 --device`.
- Scratch in `.tmp/T05/`; deleting it loses only screenshots.
- A half-done change in `feature/editor/src` breaks no sibling (D-09). `node scripts/check-task.mjs T05` is the way back to green.
- The bench pushes nothing itself; the phone photo is pushed and deleted by `device-suite.mjs --phone`. The copy in the test's cache is deleted in the bench's `@After`.

## 8. Progress

- [ ] M1 Gestures on the viewport
- [ ] M2 The editor shell and its state
- [ ] M3 The geometry tool's controls
- [ ] M4 The resize tool
- [ ] M5 What you see is what you save; undo across a session
- [ ] M6 The phone benchmark and acceptance

Failed repairs: none

## 9. Surprises and discoveries

None yet.

Known when planning (2026-12-17): `material3-android-1.4.0.pom` in the Gradle cache lists no `material-icons-core` dependency `[O]`, so `Icons.Default.*` is not available; icons are vector drawables in this module.

## 10. Decision log

All numbers are starting values the executor may move with an entry here.

- 2026-12-17. A second finger cancels a one-finger gesture (proposal dropped, nothing committed) and hands over to pinch and pan; a finger left after a pinch does nothing until all are up. Why: two fingers landing 50 ms apart must not leave a junk undo step; the same rule as T07 and T06, so the app behaves one way.
- 2026-12-17. Handle drags map absolutely from the start (total delta), not incrementally. Why: reversal answers at once, the handle stays under the finger, and after a limit the box follows again exactly when the finger is back over it.
- 2026-12-17. The geometry tool shows the `Turned` frame with the quarter-turned picture as fixed content, so the view does not jump while the angle or the box changes; the other tools show `Output`. Why: the crop box must be dragged over the whole picture; a content size that changed each frame would make the picture swim under the finger.
- 2026-12-17. Handle targets 48 dp; corner beats edge; edge targets shrink on a box under 96 dp; content fit margin 24 dp; back-gesture exclusion for handles within 32 dp of a side edge. Max zoom 8x fit.
- 2026-12-17 (revised by the orchestrator the same day, `architecture.md` D-18). Straighten re-fits an automatic crop to the largest upright rectangle: of the chosen preset's aspect, or the largest-area one under Free. A crop drawn by hand is never replaced: it is kept while it fits, and shrunk about its own centre with its own aspect when it does not. Why: ED-4 says "the largest upright rectangle", which under Free is the largest area; but throwing away a crop the user just made is a loss nobody asked for. Default preset Free. The operator may prefer the aspect kept under Free (human check).
- 2026-12-17. The dial: 8 dp a degree, the angle as integer tenths, nudges of 0.1 that repeat when held and commit once on release. Why: 0.1 degree is under 1 dp of drag, too fine for a finger; the nudges give ED-4's fine control exactly.
- 2026-12-17. Rotate, flip, preset and reset are one commit each; a held nudge is one commit.
- 2026-12-17. Resize stores the scale factors (the contract's `scaleX`, `scaleY`); a later crop keeps the factor, so the output size follows the crop, and the tool always shows the current result. The capped scale is committed, not the requested one, so the document says what will be saved.
- 2026-12-17. The editor starts with no tool active; the "Remove metadata" button shows only then, on an unedited single-file document. Why: OUT-5's entry point belongs to a picture that has not been edited; a join is never a candidate (nothing to clean losslessly).
- 2026-12-17. No region decode at high zoom. Why: ED-2's precision is in the crop's coordinates, which are exact at any zoom; a sharper picture at 8x on a 50 MP photo is a human check, and if it fails, a request to T04.
- 2026-12-17. The PF-3 bench runs the debug host under `ActivityScenario` with input injected through `UiAutomation`, not a Compose test rule. Why: the Compose test clock drives recomposition, which would make frame times meaningless `[M]`.
- 2026-12-17. Device pictures 3000 x 2000 (12 MP only in the bench's dry run). Why: the gate's ten minutes; the full-size path is PF-1's, owned by T04 and T10.

## 11. Contract change requests

State: proposed, to be folded into T00 before it runs. C1 to C11 are shared with T06 (its plan relies on them as written here and adds its own); T07's requests 6 and 9 say the same as C7 and C11.4 and should be folded as one.

1. **C1. `contracts` `EditorTool.kt`: the tool interface.**
   - `enum class ToolFrame { Output, Turned }`. `Output`: output px (crop, times scale). `Turned`: turned-frame px (C3), scale ignored, the whole straightened picture.
   - `@Stable interface ToolHost`: `val shown: EditDoc` (the proposal if any, else the committed document), `val committed: EditDoc`, `val sourceSize: IntSize` (upright source px), `val frame: ToolFrame`, `val frameToScreen: Affine` (frame px to viewport px), `val sourceToScreen: Affine` (source px to viewport px, for the frame shown), `val viewportSize: IntSize`; `fun propose(doc: EditDoc)`, `fun commit(doc: EditDoc)`, `fun cancel()`. Every `val` is backed by snapshot state, so reading it in a draw lambda invalidates drawing only. Rules, in KDoc: `propose` never touches the undo stack and may be called every frame; `commit` pushes once (a document equal to `committed` pushes nothing) and clears the proposal; `cancel` drops the proposal; the host calls `ToolSession.finishPending()` before an undo, a redo, a tool switch, a save and leaving the screen; two-pointer gestures always belong to the viewport.
   - `interface EditorTool`: `val id: String` (stable, persisted), `@get:DrawableRes val icon: Int`, `@get:StringRes val label: Int`, `val frame: ToolFrame`, `@Composable fun rememberSession(host: ToolHost): ToolSession`.
   - `@Stable interface ToolSession`: `@Composable fun Overlay(modifier: Modifier)` (fills the viewport, above the picture, receives pointer input before the viewport), `@Composable fun Controls(modifier: Modifier)`, `fun finishPending()` (commit whatever the user has half-finished, for example text being typed).
   - Why: the seam between T05 and T06 (and any later tool); both are written against it in parallel. `contracts` needs the Compose plugin for this (a build-file note for T00).
2. **C2. `core/model`: `EditSession<T>`.** An immutable value: `history: History<T>`, `proposal: T?`; `shown`, `committed`, `canUndo`, `canRedo`; `propose(v)`, `commit(v)` (no push if equal to the top), `cancel()`, `undo()` and `redo()` (both drop the proposal). Why: the editor's host and `testing`'s stand-in host must have the same semantics; one pure implementation makes that true by construction.
3. **C3. `core/model` `Geometry.kt`: the turned frame, stated.** `fun turnedFrameSize(sourceSize: IntSize): IntSize` (the quarter-turned size) and `fun sourceToTurned(sourceSize: IntSize): Affine` (quarter turns, flip, then the straighten rotation about the centre of the quarter-turned picture); KDoc stating that the crop rectangle (floats, turned-frame px) lives in this frame and that `sourceToOutput` = translate(-crop.left, -crop.top) after `sourceToTurned`, then the scale. Why: the crop tool's frame, T01's solver and the editor's matrices must agree on one definition. If T00 defines the frame differently, this request is the KDoc of whatever it defines.
4. **C4. `core/model` `Affine`: helpers and a point type.** `Vec2(x: Float, y: Float)`; `Affine.translate(x, y)`, `Affine.scale(sx, sy)`, `Affine.rotateDegrees(deg)` factories; `det`, `meanScale` (square root of the absolute determinant), `mapPoint(Vec2)`, `mapVector(Vec2)` (linear part only). Why: screen-to-frame mapping in drags, and T06's size conversion.
5. **C5. `contracts` `Imaging.kt`: preview and paint shapes.**
   - `suspend fun loadPreview(source: SourceRef, maxLongSide: Int): Preview`; `Preview` has `val sourceSize: IntSize` (upright full-resolution size) and `fun release()`.
   - `fun paint(canvas: android.graphics.Canvas, doc: EditDoc, preview: Preview, frame: ToolFrame, frameToCanvas: Affine)`: draws the picture and then the marks (through the `MarkPainter` the implementation was built with). `Output`: clipped to the output rectangle. `Turned`: the whole straightened picture, unclipped, marks included. Synchronous, main-thread safe, no bitmap allocation per call.
   - `export` accepts PNG (tests use it to avoid JPEG error).
   - Why: the crop tool must show the whole turned picture, and D-01 forbids drawing it any other way; PF-3 needs a paint call that costs one matrix draw.
6. **C6. `contracts`: `fun Affine.copyInto(m: android.graphics.Matrix)` and `fun Affine.toComposeMatrix()`.** Why: the draw lambda converts every frame; `copyInto` avoids an allocation per frame.
7. **C7. `ui/common`: `ZoomableViewport` and `ViewportState`.** `ZoomableViewport(state, contentSize: Size, modifier, margin: Dp, maxZoom: Float, draw: DrawScope.(contentToScreen: Affine) -> Unit, overlay: @Composable BoxScope.() -> Unit)`. Pointer rule: the overlay gets events first; two pointers always zoom (about their centre) and pan, even when the overlay consumed earlier one-pointer events; one-pointer pan only from events the overlay left unconsumed, and only when zoomed in; after a pinch, nothing until every pointer is up. `ViewportState` is saveable (relative zoom and the content point at the viewport's centre), refits when `contentSize` changes, keeps relative zoom and centre when the viewport size changes (rotation), exposes `zoom`, `contentToScreen` (snapshot state) and `fit()`. Why: T05, T06 (through the stand-in host) and T07 need one arbitration, not three.
8. **C8. `ui/common`: `Modifier.toolPointerInput(claim: (Offset) -> Boolean, onTap: (Offset) -> Unit, onDragStart: (Offset) -> Unit, onDrag: (position: Offset, historical: List<Offset>) -> Unit, onDragEnd: () -> Unit, onCancel: () -> Unit, startImmediately: Boolean = false)`.** One pointer only. On down it asks `claim`; claimed pointers are consumed, and the drag starts after touch slop (or at once with `startImmediately`, for freehand); a second pointer before release calls `onCancel` and stops consuming; `onTap` fires for a release before slop whether or not the pointer was claimed. Historical positions are passed through. Why: the overlay half of C7's rule, written once.
9. **C9. `ui/common`: `EditorScaffold(topBar, picture, controls, rail, modifier)`.** Decides under or beside from its own incoming constraints by §5's rule (at least 600 dp wide and wider than tall), so a test can host it in a sized box; applies `imePadding`; tags its slots `pb.scaffold.picture` and `pb.scaffold.controls`. Why: PL-1 testable without rotating the shared emulator.
10. **C10. `testing`.**
    - `TestPictures.card(w, h)`: four distinct corner colours (patches 8% of the short side), an up-arrow at the centre, a 3x3 lattice of distinct saturated dots, a fine grey grid on a mid-grey ground, no white anywhere; `TestPictures.neutral(w, h)`: a low-contrast grey gradient with no saturated colour. Both written once per run as PNG files in the test app's cache and returned as `Uri` and pixel size.
    - `PixelProbe`: `colourAt`, `matches(colour, tolerance)`, `centroidOf(bitmap, colour, tolerance, region)`, `boundsOf(...)`, `countOf(...)`, `meanAbsDiff(a, b)`, `reduceTo(bitmap, w, h)` (filtered).
    - `FakeMarkPainter` (draws nothing, hit-tests nothing).
    - `@PhoneSuite` annotation; `PhonePhoto.fromArguments(context): Uri?` (reads `pbPhoto`, copies the device file into the cache through `UiAutomation.executeShellCommand("cat ...")`, logs only its file name and pixel size, deletes the copy on `close()`).
    - `FrameStats.reset(pkg)` and `FrameStats.read(pkg)` over `dumpsys gfxinfo` (frame count, p95, max).
    - `InputInjector.drag(path: List<Offset>, durationMs: Long, rateHz: Int)`: real `MotionEvent`s through `UiAutomation.injectInputEvent`, paced in real time.
    - Why: device cases that read pixels without each module writing its own probes; the PF-3 bench in T05 and T06.
11. **C11. `scripts`.**
    1. `check-task.mjs` and the gate pass `-e notAnnotation <PhoneSuite>`.
    2. `check-task.mjs <id> --device --phone-suite-dry-run` runs only that module's `@PhoneSuite` classes on the emulator, prints their status lines, judges nothing.
    3. `device-suite.mjs --phone` pushes one 50 MP photo to `/data/local/tmp/pb-photos/`, runs `Pf3EditorBench` (T05) and `Pf3FreehandBench` (T06) with `-e pbPhoto <device path>`, collects the `PF3` lines, judges each against §5, deletes the photo, and names it by file name and pixel size only.
    4. `device.mjs input --on <role> ...` (tap, swipe, long press, a scripted path from `input motionevent`), the same as T07's request 9.
    5. `device.mjs host <task> --on <role> --extra key=value ...` passes intent extras to the debug host.
    6. A device lock: `check-task.mjs --device` waits for a lock file so two tasks never run device cases on the shared emulator at the same moment (two foreground activities would fight over the screen and the input).
12. **C12. Build (T00, `feature/editor/build.gradle.kts`):** `core/geometry`, `lifecycle-viewmodel-compose`, `lifecycle-runtime-compose`; for androidTest only: `imaging`, `testing`, Compose ui-test, androidx.test runner, core, ext.junit. Why: T01's maths, the ViewModel, real services in device cases.

## 12. Outcomes and retrospective

Not started.
