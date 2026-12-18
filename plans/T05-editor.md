---
id: T05-editor
title: The editor screen
status: done         # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T00, T01, T04, T13]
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
  - plans/T00-foundation.md
  - plans/T13-ui-common.md
  - plans/T01-geometry.md
  - plans/T04-imaging.md
  - plans/T06-markup.md
updated: 2026-12-17
---

# T05: The editor screen

## 1. Purpose

A user can open one picture (or a join) and crop it with handles, a draggable box and presets, pinch to zoom and pan, rotate and flip, straighten with a ruler, 0.1 degree nudges and a grid, resize by pixels or percentage with the result shown first, and undo and redo every step, with the tools under the picture on a phone and beside it on a wide window; what the screen shows is what the save writes (ED-1 to ED-4, ED-6, PF-3, and this task's share of ED-7 and PL-1). The screen hosts every tool through one interface (`EditorTool`), which its own two tools prove before markup (T06) plugs in.

## 2. Context and orientation

- **Module:** `feature/editor` (Android library, Compose). Package `com.highsierralabs.photobench.feature.editor`; test APK `com.highsierralabs.photobench.feature.editor.test` (T00 §4.1). `feature/editor/build.gradle.kts` is T00's.
- **Done before this task starts** (`depends_on`):
  - **T00:** the build; `core/model` (`EditDoc`, `SourceRef`, `Geometry`, `Affine`, `Vec2`, `RectD`, `Mark`, `History`, `EditSession`, `SessionCodec`, `Limits`); `contracts` (`Imaging`, `Preview`, `MarkPainter`, `EditorTool`, `ToolHost`, `ToolSession`, `ToolFrame`, `Services` and `LocalServices`, the matrix conversions); `testing` (generated pictures, fakes, pixel probes, device helpers, `HostActivity`); `scripts` (`check-task.mjs`, `device.mjs`, `device-suite.mjs`). The shapes are `plans/T00-foundation.md` §4.
  - **T13 (`ui/common`, `testing-ui`):** `PhotoBenchTheme`, `BenchScaffold` and `BenchTags`, `ZoomableViewport` and `ViewportState` with the one pointer rule, `Modifier.toolPointerInput`, `Formats` (with `capNotice`), the `pb_ic_*` icons listed in `BenchIcons`, the shared `pb_*` strings; `testing-ui`'s `ToolTestHost`, the stand-in host whose `ToolHost` this editor's must match. The shapes are `plans/T13-ui-common.md` §4.
  - **T01 (`core/geometry`):** the crop and straighten maths (`architecture.md` §3.2), by the names of `plans/T01-geometry.md` §4. T05 never re-implements this maths; a gap is a defect report to T01.
    - `AspectPreset`: `FREE`, `ORIGINAL` (the aspect of the picture after quarter turns), `R1_1`, `R4_3`, `R3_4`, `R3_2`, `R2_3`, `R16_9`, `R9_16`; `turned()` pairs them after a quarter turn.
    - `CropHandle`: the four corners, the four edges, and `MOVE` (the whole box).
    - `GeometryOps.dragCrop(start: Geometry, sourceSize, handle, totalDelta: Vec2 in turned-frame px, preset, minSide = Limits.MIN_CROP_PX): Geometry`: from the geometry at the start of the drag and the total delta since the finger went down; the box stays inside the straightened picture and keeps the preset's aspect; `MOVE` translates and clamps; the result has `cropAuto = false`.
    - `GeometryOps.straighten(start, sourceSize, angleDeg, preset): Geometry`: called with the geometry from before the gesture. Sets the angle. An automatic crop (`Geometry.cropAuto`) becomes the largest upright rectangle with no blank corners (of the preset's aspect; the largest-area one under Free). A crop the user made by hand is kept exactly while it fits and is otherwise shrunk about its own centre with its own aspect; it is never replaced (`architecture.md` D-18).
    - `GeometryOps.applyPreset(g, sourceSize, preset): Geometry`: on an automatic crop, the largest box of that aspect centred on the picture; on a hand-made crop, the largest box of that aspect inside the current crop, centred on it (moved inside the picture if needed); `FREE` leaves a hand-made crop alone. Keeps `cropAuto`.
    - `GeometryOps.turn(g, sourceSize, clockwise)`, `flip(g, sourceSize, horizontal)`: the geometry and its crop carried with the picture (an automatic crop recomputed for the new frame; pass `preset.turned()` after a turn).
    - `GeometryOps.resetCrop(g, sourceSize, preset)` (back to the automatic crop) and `GeometryOps.snap(g, sourceSize)` (whole pixels, called once on each commit of a crop or straighten).
    - `Resize.compute(base, request: ResizeRequest): ResizeResult` (`ByWidth`, `ByHeight`, `Exact`, `ByPercent`) and `Resize.maxAtAspect(base)`: integer output dimensions and the `scaleX`, `scaleY` that `EditDoc.outputPixelSize(base, scaleX, scaleY)` turns back into exactly those dimensions, with the pixel cap applied and reported (`requestedWidth/Height`, `capped`); `base = geometry.outputSize(sourceSize)`.
  - **T04 (`imaging`):** `Imaging.open`, `loadPreview` (a `Preview` with the source's upright pixel size), `paint` (the only way the editor draws a picture, D-01), `export`, `plan`. T04 also publishes `ImagingFactory.create(context, markPainter, stripper)`, from which a debug host builds real `Services` with the `MarkPainter` passed in (T04 §4).
- **Terms.**
  - *Source px*: upright pixels of the full-resolution source (orientation applied).
  - *Turned frame*: the picture after flip, quarter turns and the straighten rotation about its centre (T00 §4.2.3); at angle 0 it coincides with the quarter-turned picture's pixel grid, of size `Geometry.turnedFrameSize(sourceSize)`. The crop rectangle (`RectD`) lives here; `Geometry.sourceToTurned` maps source px into it.
  - *Output px*: the pixels of the saved file: the crop, times `scaleX`, `scaleY` (`EditDoc.outputPixelSize()`).
  - *Frame*: what the viewport shows. `ToolFrame.OUTPUT` (the result, cropped and scaled: every tool but crop) or `ToolFrame.TURNED` (the whole straightened picture, the crop box over it, the outside dimmed: the geometry tool).
  - *Proposal*: a document shown live during a gesture, not on the undo stack. *Commit*: a document pushed on the undo stack, once per completed action.
- **The design this screen sits in:** D-01 (the screen paints the document with `Imaging.paint`, the same painter the export uses), D-02 (crop, rotate, flip and straighten edit one `Geometry`), D-03 (marks carry their own matrix, so geometry changes carry them), §3.3 (propose while dragging, commit on release), PL-4 (configuration change loses nothing; after process death the app restores the history and the tool), PL-1 (§5's rule: beside the picture when the window is at least 600 dp wide and wider than tall).
- **Performance shape (PF-3):** a gesture changes only a proposal held in snapshot state and read inside the viewport's draw lambda, so a drag invalidates drawing, not composition. The picture is a preview of at most 2,048 px long side (or the window's long side, §5), drawn with one matrix; nothing full-size is touched until the save.

## 3. Scope

- **Owns:** `feature/editor/src/**`: main (screen, state holder, the geometry tool, the resize tool), test (JVM), androidTest (device cases, the debug host, the phone benchmark).
- **Read-only:** everything else, including `feature/editor/build.gradle.kts` (T00).
- **Non-goals:**
  - The maths of crop, straighten, turn, flip and resize (T01). Painting, decoding, export and encoding (T04).
  - The markup tool and the mark painter (T06). The editor hosts markup through `EditorTool` and never imports `feature/markup`.
  - The save sheet (T08): the editor raises `Save`. The clean flow (T09): the editor raises `RemoveMetadata`. Navigation, the session file and restore after process death (T10): the editor exposes its snapshot and accepts one back; the app writes the session file from it (`architecture.md` D-28). Neither the editor nor its `ToolHost.commit` writes a session.
  - The end-to-end ED-7 case with every mark kind (T10) and the PL-4 recreate and kill cases (T10).
  - A sharper decode at high zoom (a region decode): not planned; see §10.

## 4. Interfaces

### Consumes

| From | What |
|---|---|
| `core/model` `EditDoc.kt`, `Geometry.kt` (T00 §4.2.3, §4.2.4) | `EditDoc` (`outputPixelSize()`, `sourceToOutput()`, `isUnedited`, `EditDoc.unedited(source)`), `SourceRef`, `Geometry` with `turnedFrameSize`, `sourceToTurned`, `sourceToOutput`, `outputSize`, `cropAuto`; `Affine` (`then`, `inverse`, `mapPoint`, `mapVector`, `meanScale`), `Vec2`, `RectD` |
| `core/model` `History.kt` (T00 §4.2.9) | `History` and `EditSession`: the undo stack and the propose/commit value over it |
| `core/model` `SessionCodec.kt` (T00 §4.2.10) | `encodeEditHistory`/`decodeEditHistory` (T10 writes the session; T05's unit test round-trips a snapshot's history through it) |
| `core/model` `Limits.kt` | `PIXEL_CAP`, `PREVIEW_LONG_SIDE`, `MIN_CROP_PX`, `STRAIGHTEN_MAX_DEG`, `STRAIGHTEN_STEP_DEG`, `WIDE_MIN_WIDTH_DP` |
| `core/geometry` (T01 §4) | The functions listed in §2 |
| `contracts` `EditorTool.kt` (T00 §4.4.7) | `EditorTool`, `ToolSession`, `ToolHost`, `ToolFrame.OUTPUT` / `TURNED` |
| `contracts` `Imaging.kt` (T00 §4.4.3) | `loadPreview(source, maxLongSide)` returning a `Preview` with `sourceSize`; `paint(canvas, doc, preview, frame, frameToCanvas)`; `plan` and `export` (tests) |
| `contracts` `AndroidAffine.kt` | `Affine.copyInto(Matrix)`, `Affine.toComposeMatrix()` |
| `contracts` `Services.kt` | `Services` and `LocalServices` |
| `ui/common` (T13 §4) | `PhotoBenchTheme`; `BenchScaffold` and `BenchTags`; `ZoomableViewport`, `ViewportState`, `rememberViewportState`; `Modifier.toolPointerInput`; `Formats.dimensions`, `Formats.capNotice`; `BenchIcons` (`pb_ic_*`); the `pb_*` strings |
| `testing` (T00 §4.6), `testing-ui` (T13 §4) | `TestPictures.card`/`neutral`, `FixtureUris`, `Fixtures.large12MpJpeg()`, `PixelProbe`, `Screen`, `FakeMarkPainter`, `PassThroughStripper`, `@PhoneSuite`, `PhonePhotos`, `FrameStats`, `InputInjector`, `TestReport`, `HostActivity`, `HostExtras`; `ToolTestHost` (the stand-in, for comparison only) |

### Provides (public API of `feature/editor`)

For T10, and for T06 only through `contracts`:

- `data class EditorSnapshot(val history: History<EditDoc>, val toolId: String?)`, with `companion fun start(source: SourceRef): EditorSnapshot` (`History.of(EditDoc.unedited(source))`: identity geometry, the whole picture, scale 1, no marks, no tool; the size is `source.size`). The value T10 persists (PL-4): `history` as `SessionState.editor`, `toolId` in its extras; `toolId` is the active tool's `EditorTool.id`.
- `class EditorViewModel : ViewModel`, built by `EditorViewModel.factory(services: Services, initial: EditorSnapshot)`.
  - `val snapshot: StateFlow<EditorSnapshot>`: changes on a commit, an undo, a redo or a tool switch, never per frame. T10 writes it to the session.
  - Loads the preview through `Imaging.loadPreview` in `viewModelScope`; survives rotation with its proposal, history and preview. After process death T10 rebuilds it from a restored snapshot; the preview reloads.
- `@Composable fun EditorScreen(viewModel: EditorViewModel, tools: List<EditorTool>, onEvent: (EditorEvent) -> Unit, modifier: Modifier = Modifier)`.
  - `tools` is the rail in order. T10 passes `editorOwnTools()` with T06's `markupTool()` inserted; recommended order: geometry, markup, resize. A `toolId` in the snapshot that matches no tool is ignored.
- `sealed interface EditorEvent`: `Save(doc: EditDoc)`, `RemoveMetadata(source: SourceRef.File)`, `Back`. The editor calls the active session's `finishPending()` before raising `Save` or `Back`.
- `fun editorOwnTools(): List<EditorTool>`: the geometry tool (`id = "geometry"`, frame `ToolFrame.TURNED`, icon `BenchIcons.Crop`) and the resize tool (`id = "resize"`, frame `ToolFrame.OUTPUT`, icon `BenchIcons.Resize`).
- Test tags (with `testTagsAsResourceId` set on the screen's root, so UI Automator sees them): `pb.editor.root`, `pb.editor.viewport`, `pb.editor.back`, `pb.editor.undo`, `pb.editor.redo`, `pb.editor.save`, `pb.editor.removeMetadata`, `pb.editor.fit`, `pb.editor.tool.<id>`; geometry: `pb.geometry.preset.<free|original|1x1|4x3|3x4|3x2|2x3|16x9|9x16>`, `pb.geometry.rotateLeft`, `pb.geometry.rotateRight`, `pb.geometry.flipH`, `pb.geometry.flipV`, `pb.geometry.dial`, `pb.geometry.angle`, `pb.geometry.nudgeMinus`, `pb.geometry.nudgePlus`, `pb.geometry.resetAngle`, `pb.geometry.reset`; resize: `pb.resize.width`, `pb.resize.height`, `pb.resize.lock`, `pb.resize.percent`, `pb.resize.result`, `pb.resize.capNotice`, `pb.resize.apply`, `pb.resize.reset`.
- The editor's own `ToolHost` follows `contracts`' rules (T00 §4.4.7's KDoc) exactly as `testing-ui`'s `ToolTestHost` does (T13 §4; both are built on `EditSession`), so a tool that works in the stand-in works here.
- **Debug host** (`feature/editor/src/androidTest/kotlin/.../feature/editor/DebugHostActivity.kt`, extending `testing`'s `HostActivity`, declared exported in the androidTest manifest; launched by `node scripts/device.mjs host T05 --on phone --extra key=value ...`). Its `Content(extras)` wraps the editor in `PhotoBenchTheme` (dark from `extras.theme`) and builds real `Services` from T04's `ImagingFactory.create(context, FakeMarkPainter, PassThroughStripper)` with a session it creates. Extras, read with `extras.string(...)`: `pb.picture` = `card` (default) | `neutral` | `file:<device path>`; `pb.size` = `WxH` (default `3000x2000`); `pb.tool` = a tool id; `pb.probe` = `true` logs one `PB_PROBE {json}` line per layout with the screen coordinates of the eight crop handles, the dial's centre and the viewport's rectangle. `pb.theme` (`light` | `dark` | `system`) and `pb.orientation` (`portrait` | `landscape`) are handled by the base, which also draws the "Recreate" button (`pb.host.recreate`) that calls `Activity.recreate()`.
- **Phone benchmark** (androidTest, `@PhoneSuite`, excluded from the gate and from `check-task --device`): `Pf3EditorBench` with `cropHandleDrag` and `straightenDrag`, run by the orchestrator through `node scripts/device-suite.mjs --phone` (§6).

**As built (2026-12-17), where it differs from or adds to the above:**

- `EditorScreen(viewModel, tools, onEvent, modifier = Modifier, probe: EditorProbe? = null)`: `probe` is for the debug host and the bench (where the dial is); the app leaves it out.
- `EditorViewModel` is constructible directly (`EditorViewModel(services, initial)`) as well as through `factory`. Public besides `snapshot`: `host` (its `ToolHost`), `session`, `shown`, `committed`, `toolId`, `frame`, `preview`, `previewError`, `imaging`, `viewport` (a `ViewportState` kept in the view model, so rotation keeps zoom and centre), `viewportInWindow`, `removeMetadataSource`, `requestPreview(windowLongSidePx)` (the screen calls it), `undo()`, `redo()`, `selectTool(id)`, `prepareSave()`, `back()`.
- `editorOwnTools()` returns the objects `GeometryTool` (`ID = "geometry"`) and `ResizeTool` (`ID = "resize"`); labels are this module's strings "Crop" and "Resize".
- `EditorTags` holds the `pb.editor.*` tags (`tool(id)` for the rail). Extra tags beyond §4's list: `pb.resize.percent.<25|50|75|100>` (the percentage chips).
- `EditorEvent.Back` is a `data object`.
- The pure helpers are public for tests: `CropHitTest`, `CropDragSession`, `StraightenDial`, `ViewMatrices`, `ResizeForm`, `ResizeField`, `EditorStateHolder`.
- Debug host extras as in §4, plus `pb.scene = straightened | cropped | turned` (one committed edit to start from). `EditorHostProbe` (androidTest) gives device cases the view model, the handle positions and the dial in window px.

## 5. Plan of work

**M1. Gestures on the viewport (riskiest).** Goal: in the geometry tool's `TURNED` frame, handle drags, box drags, one-finger pan, two-finger pinch and pan, and taps coexist, under the rule below, on the phone emulator.

The rule, carried out by `ui/common`'s `ZoomableViewport` and `Modifier.toolPointerInput` (T13 §2's table, which this one applies to the geometry tool); T05 supplies only the claim:

| Finger(s) | Where it lands | Becomes | What the user sees |
|---|---|---|---|
| Two at any moment | Anywhere | Pinch zoom about the fingers' centre and pan. A one-finger drag in progress is cancelled: its proposal is dropped and nothing is committed | The picture zooms; a half-dragged handle snaps back |
| One, inside a handle's 48 dp target | A corner (wins over an edge where targets overlap), then an edge | Handle drag after touch slop | The box edge follows the finger under the preset; a rule-of-thirds grid shows in the box |
| One, inside the box, not on a handle | Box interior | Box move after touch slop | The box slides, clamped inside the picture; grid shows |
| One, elsewhere | Outside the box, or any frame without a claim | Pan, only when zoomed in | The view pans; at fit nothing moves |
| One, up before slop | Anywhere | Tap: nothing in the geometry tool | |
| A finger left after a pinch | | Nothing until every finger is up | |

The work:
- `CropDragSession` (pure Kotlin): holds the geometry at the start, the handle and the start point in turned-frame px; each move maps the pointer through the inverse of `frameToScreen` (fixed during the drag, since a second finger cancels) and calls `GeometryOps.dragCrop` with the total delta; the release commits `GeometryOps.snap` of the last result (whole pixels, T01 §4). Absolute mapping means a reversal answers at once, and after the box hits a limit it stays there until the finger comes back to where the handle is, then follows again ("limit reached and left").
- `CropHitTest` (pure): from the crop's eight handle points on screen and the box's screen rectangle, the handle under a point (corners first, then edges, then Move, else none). With a box under 96 dp a side, edge targets shrink so the corners stay reachable.
- The geometry tool's overlay: dims outside the box (50% black scrim), draws the box (2 dp, white with a 1 dp dark outline), corner L-marks (24 dp, 4 dp thick) and edge bars, the grid while a drag is active; registers the claim with `Modifier.toolPointerInput(key, claim, onTap, onDragStart, onDrag, onDragEnd, onCancel)`; `Modifier.systemGestureExclusion` over handle targets within 32 dp of the window's left or right edge, so a handle drag from the screen edge is not taken by the back gesture.
- The viewport in the `TURNED` frame: `ZoomableViewport(state, contentSize = geometry.turnedFrameSize(sourceSize), margin = 24.dp)`, so the content size does not change while a handle moves or the angle changes; the straightened picture is painted inside its `draw` lambda by `Imaging.paint(canvas, shown, preview, ToolFrame.TURNED, contentToScreen)` and its corners may extend past the box.
- A minimal editor shell (viewport, the geometry tool's overlay only, the state holder's propose/commit/cancel) in the debug host, enough to try the cases.
- On the phone emulator, the user-made cases first, through `node scripts/device.mjs input` and screenshots in `.tmp/T05/m1/`: a short drag under slop on a handle (a tap: nothing changes), a slow drag of the bottom-right corner, a reversal mid-drag, a corner dragged past the picture's edge and back, a start from the screen's left edge on the left-edge handle, a start on empty space outside the box when zoomed (pans), a box move, a handle drag cut off by a second finger and resumed with one finger after all are up, a pinch then a handle drag at 3x zoom. Write what was seen under Progress and Surprises.

Proof: `CropDragSessionTest` and `CropHitTestTest` pass (§6); the device case `GestureArbitrationTest` passes; the screenshots were opened and what they show is written in Progress. If `ui/common`'s viewport does not share pointers as T13 §2 and §4 say, that is a defect report to T13, not a local workaround.

**M2. The editor shell and its state.** Goal: tools plug in through `EditorTool`, every commit is one undo step, and the screen fits phone and wide windows.
- `EditorStateHolder` (pure Kotlin over `EditSession<EditDoc>`): `shown`, `committed`, `propose`, `commit` (equal to the current top: clears the proposal, pushes nothing), `cancel`, `undo`, `redo`, `selectTool(id)`, `snapshot`. Before undo, redo, a tool switch, Save and Back it calls the active session's `finishPending()`. `EditorViewModel` wraps it, loads the preview, and implements `ToolHost` for the active tool, with `frameToScreen` and `sourceToScreen` (`ViewMatrices`, pure, from the viewport's content-to-screen matrix and the geometry, for both frames) held in snapshot state.
- `EditorScreen`: `ui/common`'s `BenchScaffold(topBar, picture, controls, rail = ...)` with the top bar (Back, Undo, Redo, disabled at the ends, Save as a filled tonal button), the picture slot (the viewport, the picture painted from `shown` inside the draw lambda, the active session's `Overlay` as the viewport's `overlay`, a "Fit" chip calling `ViewportState.fit()` when `zoom` is above 1.05), the controls slot (the active session's `Controls`), and the tool rail (one button per tool, `EditorTool.icon` and `label`; tapping the active one deselects it). Every icon is one of `ui/common`'s `BenchIcons` (`pb_ic_*`: `Back`, `Undo`, `Redo`, `Save`, `Fit`, `Crop`, `Resize`, `RotateLeft`, `RotateRight`, `FlipHorizontal`, `FlipVertical`, `Straighten`, `Reset`, `Clean`); this module ships no icon of its own (`architecture.md` D-24), and an icon the set lacks is a contract change request to T13. Shared labels use the `pb_*` strings (`pb_undo`, `pb_redo`, `pb_back`, `pb_save`, `pb_reset`, `pb_fit`).
- No tool active: the `OUTPUT` frame, a one-line hint in the controls area, and, when the document is unedited (`isUnedited`: identity geometry, scale 1, no marks) and the source is a single stored file, a "Remove metadata" button that raises `RemoveMetadata(source)` (OUT-5's third entry point). After an edit the button goes; undoing back to the start brings it back.
- Back with a tool active deselects it; with none it raises `Back`. A preview still loading shows a progress indicator and disables the rail.
- Frame switch: entering the geometry tool shows the `TURNED` frame and fits it; leaving it shows `OUTPUT` and fits that. Rotation keeps the relative zoom and the centre point (`ViewportState` is saveable, T13 §4).

Proof: `EditorStateHolderTest` and `ViewMatricesTest` pass; the device case `ToolsBesideOrUnderTest` passes; on the debug host, screenshots at phone portrait and landscape, light and dark, were opened and described; "Recreate" kept the tool, the history, a pending proposal and the zoom.

**M3. The geometry tool's controls.** Goal: ED-2's presets, ED-3, and ED-4.
- Controls (narrow: three rows under the picture; wide: stacked in the side panel):
  - Presets as a scrolling row of filter chips: Free, Original, 1:1, 4:3, 3:4, 3:2, 2:3, 16:9, 9:16. Choosing one commits `applyPreset` (one step); the chip stays as the tool's state (saveable), and drags obey it.
  - Straighten: a horizontal ruler dial, one tick a degree, a longer tick every 5, labels every 15, range -45.0 to +45.0, the value as text ("+3.4 deg"). Dragging the ruler proposes `GeometryOps.straighten` at the new angle each frame and commits its `GeometryOps.snap` once on release. 8 dp of drag a degree (starting value). The angle is kept as an integer count of tenths, so nudges never drift. Buttons -0.1 and +0.1 (one step each; held down they repeat every 80 ms after 400 ms and commit once on release) and Reset angle. While the dial moves or a nudge repeats, a fine upright grid (lines every 1/8 of the box's shorter side) shows over the crop box.
  - Rotate left, Rotate right, Flip horizontal, Flip vertical: one commit each through `GeometryOps.turn` and `GeometryOps.flip` (a turn also turns the chosen preset with `AspectPreset.turned()`). The view refits after a turn.
  - Reset: back to `Geometry.identity(sourceSize)` (one step).
- Straighten follows `architecture.md` D-18 through `GeometryOps.straighten`: an automatic crop is re-fitted to the largest upright rectangle under the chosen preset; a crop made by hand is kept while it fits and shrunk about its centre when it does not, and grows back when the angle returns. The dial passes the geometry from before the gesture on every move. The user may then move the handles, which stay inside the straightened picture. "Reset crop" (`GeometryOps.resetCrop`) makes the crop automatic again. A preset chosen on a hand-made crop fits that aspect inside the crop (`GeometryOps.applyPreset`, §2), and never replaces it with the automatic one either.

Proof: the device cases `CropDragExportTest`, `TurnsAndFlipsExportTest` and `StraightenExportTest` pass; `StraightenDialTest` passes; screenshots of the dial mid-drag with the grid, and of a 1:1 crop on a straightened picture, opened and described.

**M4. The resize tool.** Goal: ED-1 and the cap notice.
- Frame `ToolFrame.OUTPUT`. Controls: "From 3,000 x 2,000" (the current crop's size), Width and Height fields (number keyboard), a lock toggle (on by default), a Percent field with chips 25, 50, 75, 100, the result line ("Result: 1,000 x 667 px") shown before anything is applied, the cap notice when the requested size passes `Limits.PIXEL_CAP` (`ResizeResult.capped`; the text is `Formats.capNotice(requested, capped, CapSubject.PICTURE)` from `ui/common`, the same wording the join screen and the save sheet use), Apply (one commit of the capped scale) and Reset (scale 1). Dimensions are written with `Formats.dimensions`.
- `ResizeForm` (pure): the fields' text, which field was typed last, the lock; derives the result through `Resize.compute` (and the field's limit through `Resize.maxAtAspect`). Invalid or empty text disables Apply and says why ("Enter a width from 1 to M", M the largest width the cap allows at the current aspect).
- The picture does not change while typing (the fit hides a uniform scale); after Apply the `OUTPUT` frame refits to the new aspect when it changed.
- A later crop keeps the scale factor, so the output size follows the crop; the "From" and "Result" lines always show the current values.

Proof: `ResizeFormTest` and the device case `ResizeExportTest` pass; a screenshot with the cap notice showing, opened and described.

**M5. What you see is what you save; undo across a session.** Goal: ED-6 and this task's share of ED-7 shown on pixels.
- The editor draws the picture only through `Imaging.paint`; this milestone proves it against the export with `ScreenMatchesExportTest` and the whole history with `UndoRedoSessionTest`.
- `EditorSnapshot`'s history round-trips through `SessionCodec.encodeEditHistory`/`decodeEditHistory` (unit test), so T10 can restore it.

Proof: the two device cases and `EditorSnapshotCodecTest` pass.

**M6. The phone benchmark and acceptance.** Goal: PF-3 can be measured on the operator's phone by the orchestrator, and every acceptance item has run.
- `Pf3EditorBench` (`@PhoneSuite`): launches the debug host activity with `ActivityScenario` (not a Compose test rule, whose test clock drives recomposition and would falsify frame times), on the largest photo in the folder the scripts pass as the `photoDir` argument (`PhonePhotos.largest(context)`, a copy in the test's cache, closed in `@After`), or on `Fixtures.large12MpJpeg()` when `PhonePhotos.available` is false (the dry run). It selects the geometry tool, reads the handle and dial positions from the activity, resets frame statistics (`FrameStats.reset`), and injects a real 2 s drag through `InputInjector.drag(path: List<Vec2>, durationMs, rateHz)` at the display's refresh rate:
  - `cropHandleDrag`: the bottom-right corner inward 30% of the box, back out 20%, then in again, over 2 s.
  - `straightenDrag`: the dial from 0 to about +20 degrees and back to about -10 over 2 s.
  Then it waits for idle, reads `dumpsys gfxinfo` for the test package through `FrameStats.read` (frames, median, p95, max, refresh rate), checks that exactly one history entry was added and that the commit landed within 250 ms of the finger lifting, and prints one line through `TestReport.line`, in T00 §5 M8's format: `PF3 case=<name> photo=<file name> size=<W>x<H> frames=<n> refreshHz=<f> median=<ms> p95=<ms> max=<ms> settle=<ms>`. It asserts nothing about the frame times; `device-suite.mjs --phone` judges them against `architecture.md` §5 (median within one display frame, 95th percentile within two, no frame over 50 ms, one frame = 1000 / refreshHz; settle under 250 ms) and prints the verdict. It never prints anything else about the photo.
- Run it once on the emulator through `node scripts/check-task.mjs T05 --device --phone-suite-dry-run`, record the numbers in Surprises (they say nothing about the phone; they prove the bench runs).
- Run the whole acceptance list; break each device case once (§6) and record that it failed.

Proof: the dry run printed two `PF3` lines; every item of §6 has its evidence in Progress.

## 6. Validation and acceptance

- `node scripts/check-task.mjs T05` exits 0 (compile and JVM tests).
- `node scripts/check-task.mjs T05 --device` exits 0 on the phone AVD (it takes the shared emulator's lease and leaves out `@PhoneSuite` classes); T05's device cases together take under 90 s (starting value; generated pictures of 3000 x 2000 built once per run and served through `FixtureUris`).
- `node scripts/check-task.mjs T05 --device --phone-suite-dry-run` prints two `PF3` lines.
- `node scripts/deps-check.mjs` passes (no dependency on `feature/markup` or another feature).

**JVM unit tests** (outside the case count; each class runs in well under a second):

- `CropDragSessionTest`: `followsTotalDeltaFromStart`, `reversalAnswersAtOnce`, `limitReachedThenLeftFollowsWhenFingerReturns`, `presetAspectKeptDuringCornerDrag`, `edgeDragUnderPresetMovesBothNeighbours` (as T01 defines), `moveClampedInsideStraightenedPicture`, `minSideRespected`, `cancelRestoresStartGeometry`.
- `CropHitTestTest`: `cornerBeatsEdge`, `edgeBeatsInterior`, `interiorIsMove`, `outsideIsUnclaimed`, `smallBoxKeepsCornersReachable`.
- `StraightenDialTest`: `dragMapsToAngleAt8dpPerDegree`, `quantisedToTenths`, `clampedAtPlusMinus45`, `tenNudgesMakeExactlyOneDegree`, `resetReturnsZero`.
- `EditorStateHolderTest`: `proposeLeavesHistory`, `commitPushesOnce`, `commitOfEqualDocPushesNothing`, `cancelDropsProposal`, `undoRedoAcrossKinds`, `finishPendingCalledBeforeUndoRedoSwitchSaveBack`, `snapshotChangesOnlyOnCommitUndoRedoSwitch`, `isUneditedAfterUndoToStart`, `unknownToolIdIgnored`.
- `ViewMatricesTest`: `outputFrameMapsCropCornersToViewport`, `turnedFrameMapsPictureCorners`, `sourceToScreenThroughTurnsFlipAngleAndScale` (each of the four turns, both flips, +7.5 degrees, a non-uniform scale), `inverseRoundTrips`.
- `ResizeFormTest`: `lockedWidthDerivesHeight`, `lockedHeightDerivesWidth`, `percentDerivesBoth`, `unlockedKeepsBoth`, `typedDimensionsSurviveOutputSize` (for many sizes, `EditDoc.outputPixelSize()` after Apply equals the typed numbers), `capNoticeWhenOverCap`, `invalidTextDisablesApply`.
- `EditorSnapshotCodecTest`: `historyAndToolSurviveCodec`.

**Device cases** (instrumented, phone AVD; at most three per commitment across all plans, `architecture.md` §6; this task's share is given). Generated pictures only (`TestPictures.card`, served by `FixtureUris.png`). Exports go through the real `Imaging.export(doc, ExportRequest.Quality(OutputFormat.PNG))` and are decoded with `SavedFiles.decode`; screen pixels come from Compose's `captureToImage` of `pb.editor.viewport`. Each was seen to fail once on the planted fault.

| Case | Commitment | Does and reads | Planted fault |
|---|---|---|---|
| `ResizeExportTest.typedSizesExportExactly` | ED-1 (1 of 3, with T04's `ExportSharpnessTest`) | On a 3000 x 2000 card: width 1000 locked shows height 667 and "Result: 1,000 x 667" before Apply; Apply; export is 1000 x 667. Percent 50: 1500 x 1000. Unlocked 800 x 800: export 800 x 800. A percentage derived from `Limits.PIXEL_CAP` so the request is at least 1.5 times over the cap: the cap notice shows the capped size from `Resize.compute`, and the committed document's `outputPixelSize()` equals it (no export at that size) | The lock is ignored: typing the width leaves the height unchanged |
| `CropDragExportTest.handleAndBoxDragsExportAsTheMathsSays` | ED-2 (1 of 3: this, `GestureArbitrationTest`, T13's `ViewportPinchTest`) | Card with distinct corner colours and a 3x3 lattice of coloured dots. Preset 1:1; drag the bottom-right handle inward by a known screen delta; the expected geometry is `GeometryOps.snap(GeometryOps.dragCrop(...))` from the same start, handle and delta mapped through the host's `frameToScreen`; the export is square, its size equals the expected crop within 1 px, and the top-left corner colour is still at the top-left. Then a box drag: the export's dot lattice shifted by the expected amount (dot centroids within 1% of the width) | The preset is not passed to the solver (Free is used) |
| `GestureArbitrationTest.pinchHandleAndCancelCoexist` | ED-2 (2 of 3; "pinch zooms the viewport" itself is T13's case, so this one is not a bare pinch) | `InputInjector.pinch` over the crop box (so the overlay sees the first finger): the zoom rises above 2 and no history entry is added. At that zoom a handle drag commits exactly one history entry. A handle drag with a second finger added mid-drag: no history entry, the box back where it was (screen probe of the box's edge). One finger outside the box pans when zoomed | The geometry overlay's `onCancel` commits the proposal instead of dropping it (a pinch over the box, or a second finger mid-drag, adds a history entry). (The first draft's fault, an overlay that claims every pointer, no longer fails anything: T13's viewport takes two fingers whatever the overlay consumed) |
| `TurnsAndFlipsExportTest.cornersLandWhereTheyBelong` | ED-3 (1 of 3, with T04's `ExportGeometryTest`) | Card with four corner colours and an up-arrow. Through the buttons: right once, twice, three times; left once; flip horizontal; flip vertical (each from the start, with undo between). Each export: the corner colours at the expected corners and the dimensions swapped after an odd number of turns | Rotate left and rotate right call the same direction |
| `StraightenExportTest.largestRectangleNoBlankCorners` | ED-4 (1 of 1) | Drag the dial to about +10 degrees, then nudge to exactly +10.3 (the angle text reads "+10.3 deg"; ten nudges change the stored angle by exactly 1.0). The grid shows while dragging (screen probe of grid-line pixels inside the box during the drag, none after release). Export: size equals `Inscribed.largestArea` (automatic crop, Free) within 1 px; the four corner pixels and those 2 px in are opaque card pixels (alpha 255, not the flatten colour) | The auto-crop uses the unrotated picture's bounds, leaving blank corners |
| `UndoRedoSessionTest.undoToStartRedoToEnd` | ED-6 (1 of 1) | Through the UI: a crop drag, a preset, a turn, a flip, a straighten drag, a nudge, a resize. Each added exactly one entry. Export E. Undo to the start: the document equals the start one and the export equals the plain card's pixels; redo to the end: the document equals the end one and the export equals E pixel for pixel | A commit is pushed on every proposal frame (the count is off) |
| `ScreenMatchesExportTest.croppedStraightenedScreenAgreesWithFile` | ED-7 (1 of 3: this, T06's `MarkScaleAgreementTest`, T10's `WysiwygTest`) | Card with the dot lattice; crop, +7.5 degrees, a turn, a resize to 60%; no tool active (`OUTPUT` frame). Capture the viewport; cut the picture's rectangle (from `frameToScreen`); export; reduce both to the same size: mean absolute difference under 12 of 255 per channel, and every dot's centroid agrees within 1% of the width | The screen's paint call is given a geometry with the angle set to 0 |
| `ToolsBesideOrUnderTest.layoutFollowsWindowShape` | PL-1 (1 of 3: this, T13's `ScaffoldPlacementTest`, T10's `LayoutTest`) | The editor screen with the geometry tool active inside a 411 x 914 dp box: the bounds of `BenchTags.CONTROLS` are below those of `BenchTags.PICTURE` and the geometry controls are inside the controls slot; inside 914 x 411 dp: the controls' left edge is at or right of the picture's right edge; at both, the viewport is not blank (picture pixels present) | The editor lays its tool controls out in its own column under the scaffold instead of the scaffold's `controls` slot |

**Phone release check (PF-3, `@PhoneSuite`, not in the gate):** `Pf3EditorBench.cropHandleDrag` and `Pf3EditorBench.straightenDrag`, run by the orchestrator with `node scripts/device-suite.mjs --phone` on a 50 MP photo; together with T06's `Pf3FreehandBench` these are PF-3's three cases (T10 adds none). Pass (judged by the script from the `PF3` line): the median frame within one display frame, the 95th percentile within two, no frame over 50 ms during each drag (one frame = 1000 / refreshHz: 8.3 ms at 120 Hz), one history entry per drag, settle under 250 ms. Planted fault for the dry run: a `Thread.sleep(30)` in the dial's drag callback must make `straightenDrag` print a median above one frame and a p95 above two.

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

- 2026-12-17 19:45 started (status in-progress). The main sources were written in one pass (state holder, view model, screen, geometry tool, resize tool, and the pure `CropHitTest`, `CropDragSession`, `StraightenDial`, `ViewMatrices`, `ResizeForm`), then the debug host; the first `check-task T05` compiled clean.
- [x] M1 Gestures on the viewport (2026-12-17). By hand on the phone emulator through `device.mjs input` and `shell -- input motionevent`, with `pb.probe=true` lines (window px) and screenshots in `.tmp/T05/m1/`: a tap on the bottom-right handle changed nothing (history 1); a slow 2 s drag of that corner to (700, 1000) left it at (700.9, 1001.2), one entry; a reversal (out to (400, 800), back to (900, 1150)) ended at (900.6, 1150.9); a drag past the picture's corner to (1075, 1600) and back ended under the finger at (950.5, 1200.9); a drag on empty space at fit moved nothing; a box move from the centre moved the box. From the screen edge: a start at x = 10 px on the left edge 38 dp from its middle was first taken by the back gesture (Surprises 1); after the fix, starts at x = 8 to 10 px on the left edge's middle and on the top-left corner moved them with the finger (63 -> 351 px for a 290 px drag). The second finger, the pinch and the zoomed pan need two pointers, which `adb input` cannot make: they are `GestureArbitrationTest`'s (below). `CropDragSessionTest` (8) and `CropHitTestTest` (5) pass; `GestureArbitrationTest` passes: a pinch whose first finger lands by the box's corner zoomed to 2.2 with no entry and no proposal; at that zoom a top-left drag added one entry and ended 0.4 px from the target; a drag cut off by a second finger added none, left no proposal, and the box line was on screen at the committed crop's edge; one finger outside the box panned (tx -338 -> -498) with no entry.
- [x] M2 The editor shell and its state (2026-12-17). `EditorStateHolderTest` (9) and `ViewMatricesTest` (4) pass; `ToolsBesideOrUnderTest` passes (411 x 914: controls at y 1610..1986 under the picture's 170..1472, the dial inside them; 914 x 411: controls from x 621 right of the picture's 620; 15,100 and 4,434 card-colour pixels in the picture slot). `recreate()` with the geometry tool active, zoom 2.44 and a pending proposal kept all four (`GestureArbitrationTest`'s last part: "tool=geometry zoom 2.4392827 -> 2.4392827 proposal kept=true", history equal). A gesture in progress at `recreate()` is cancelled by the system's pointer cancel, so its proposal goes, by design (PL-4 does not restore a gesture). Screenshots looked at: see "What was seen" below.
- [x] M3 The geometry tool's controls (2026-12-17). `StraightenDialTest` (5) passes. `CropDragExportTest` passes (1:1, the corner 220 x 140 px inward: committed crop (500, 0, 1933, 1433) equal to `snap(dragCrop(...))`, export 1433 x 1433, the dots within 1% of the width; a box drag 900 px left stopped at x = 0 with the red corner at the export's top left). `TurnsAndFlipsExportTest` passes (six cases, corners and sizes as listed in the test's report lines). `StraightenExportTest` passes (dial to tenths = 100, 11,167 grid pixels in the box while the finger was down, 0 after; nudges to +9.3, ten more nudges ten entries, the angle exactly 10.3 and the label "+10.3 deg"; export 2771 x 1529 against `Inscribed.largestArea` 2771.2 x 1529.1; the four corner pixels and those 2 px in opaque and not white).
- [x] M4 The resize tool (2026-12-17). `ResizeFormTest` (7) passes. `ResizeExportTest` passes (width 1000: height field "667", "Result: 1,000 x 667 px" before Apply, history unchanged until Apply, export 1000 x 667; 50%: 1500 x 1000; unlocked 800 x 800: 800 x 800; 400% (from the cap: at least 1.5 times over it): the notice "This picture is 12,000 x 8,000 (96 MP). It will be saved at 9,797 x 6,531 to stay under the 64 MP limit." and the committed size 9,797 x 6,531). A screenshot with the cap notice was opened (below).
- [x] M5 What you see is what you save; undo across a session (2026-12-17). `EditorSnapshotCodecTest` passes. `ScreenMatchesExportTest` passes (a turn, +7.5 degrees, a hand crop, 60%; no tool: mean absolute difference 0.80 of 255; every visible dot within 1% of the width on screen and in the file). `UndoRedoSessionTest` passes (crop drag, 4:3, turn, flip, dial drag, nudge, 50%: one entry each, 1 -> 8; undo to the start: the start document and the plain card's pixels, mean difference 0.0; redo to the end: the end document and `sameAs` the first export).
- [x] M6 The phone benchmark and acceptance (2026-12-17). `Pf3EditorBench` (`@PhoneSuite`) dry run on the emulator, 12 MP fixture, printed two PF3 lines (Surprises 3 has the numbers). Every device case was seen to fail on its planted fault (table below), each fault undone and the sources checked byte-equal to before (md5).
- Final checks (2026-12-17 20:29): `node scripts/check-task.mjs T05 --device --on phone`: JVM 39/39, device 8/8, CHECK PASS, 84 s with the build. `node scripts/check-task.mjs T05 --device --on phone --phone-suite-dry-run`: 2/2, two PF3 lines, CHECK PASS. `node scripts/deps-check.mjs`: OK. `node scripts/plans-check.mjs --unowned`: OK.

Planted faults (each run alone with `--class`; the case failed, then the fault was undone):

| Case | Fault planted | How it failed |
|---|---|---|
| `ResizeExportTest` | typing the width keeps the old height text (in `ResizeTool`; planted first in `ResizeForm`, where `ResizeFormTest` caught it and check-task skipped the device run) | failure on the height field |
| `CropDragExportTest` | `CropDragSession` built with `AspectPreset.FREE` | "the committed crop differs from the maths expected:<1933.0> but was:<1808.0>" |
| `GestureArbitrationTest` | `cancelDrag` commits `host.shown` | "a drag cut off by a second finger added an entry expected:<3> but was:<4>" |
| `TurnsAndFlipsExportTest` | Rotate left turns clockwise | "left x1: corner 0 is ffffff00, not ff00ff00" |
| `StraightenExportTest` | the dial keeps the crop (angle only) | "expected:<2771.245401095187> but was:<2395.0>" |
| `UndoRedoSessionTest` | a crop drag commits on every move | "crop drag did not add exactly one entry expected:<2> but was:<31>" |
| `ScreenMatchesExportTest` | the screen paints with the angle set to 0 | "screen: dot 0 x expected:<834.55> but was:<795.5>" (the mean difference alone did not catch it: the card is mostly grey) |
| `ToolsBesideOrUnderTest` | the tool's controls laid out in a column under the scaffold, the slot left empty | "411x914: the controls are not under the picture" (empty slot bounds) |
| `Pf3EditorBench.straightenDrag` (dry run) | `Thread.sleep(30)` in the dial's drag callback | median 38 -> 61 ms, p95 57 -> 101 ms (both already above one and two frames on the emulator, see Surprises 3) |

What was seen (screenshots opened, `.tmp/T05/shots/` and `.tmp/T05/m1/`):
- `notool-light-portrait.png`, `notool-light-landscape.png`, `notool-dark-portrait-edited.png`: no tool; the hint, and "Remove metadata" with its line only on the unedited picture (gone on the turned and straightened one); beside the picture in landscape. Undo enabled after an edit.
- `m1/first.png`, `handle-drag-dark-portrait.png`: the geometry tool, dark; mid handle drag the thirds grid shows in the box, the box line white with a dark edge, L-marks and edge bars, the outside dimmed.
- `geometry-dark-landscape.png`: +7.5 degrees with the automatic crop, controls in the side panel, "+7.5 deg".
- `dial-drag-light-portrait.png` then `-2.png`: mid dial drag, fine grid over a hand-made crop kept as made at +6.7 (D-18). The first version dimmed the whole viewport, the light backdrop included, with seams at the box's edges; fixed so the scrim covers only the picture outside the box (`-2`).
- `resize-dark-portrait.png`, `resize-cap-dark.png`, `resize-cap-ime-dark.png`, `resize-cap-ime-light.png`, `resize-light-landscape.png` then `-2.png`: the resize form; the cap notice; with the keyboard up. Fixed: Apply was enabled with nothing to apply, the 100% chip was not shown selected at 100, and in landscape the 100% chip was squeezed into a column of letters (the chips now scroll). With the keyboard up the debug host panned the whole window until its manifest asked for `adjustResize` (Polish notes for T10).

Failed repairs: none.

## 9. Surprises and discoveries

1. 2026-12-17 `[O]`. Handle exclusion boxes only at the eight handle points were not enough: a left-edge drag started on the left edge 38 dp from its midpoint was taken by the back gesture (the editor's BackHandler then closed the tool). The whole side edge is a target, so the exclusion now covers each side edge's target strip in three rects (all of it when the strip is at most 180 dp tall; else both corners and the middle 84 dp), inside the system's 200 dp per edge. A start outside a handle at the screen edge still goes to the back gesture, as it should.
2. 2026-12-17 `[O]`. The last position a tool sees can overshoot where the finger stopped. Android resamples batched moves to the frame time and extrapolates by the velocity; `toolPointerInput` ends a drag on the release without a move to the release position, so after a fast constant-speed lift the last `onDrag` was seen 3 px past the finger (logged: the finger stopped at (638.0, 944.5), the last `onDrag` was (634.9, 942.6)); the crop then committed 7 source px smaller than the maths for the delta, in 4 of 9 runs. A finger that slows to a stop before lifting (how people lift) gave the exact position in every run since (5 of 5 when this was written). For a user this is at most a few screen px and the box does not jump; a later task that wants the lift point exactly would need `ui/common` to report it (a possible request to T13: `onDragEnd(at)`, or a last `onDrag` at the release position when it differs).
3. 2026-12-17 `[O]`. The PF-3 dry run on the phone emulator (60 Hz, 12 MP fixture 4000 x 3000): first `cropHandleDrag` median 85 ms, p95 150, max 200; `straightenDrag` median 46, p95 69, max 81. The crop drag was the slower because each frame recomposed the whole geometry controls (they read the shown angle in composition) and moved the six back-gesture exclusion rects (one window-manager call a frame). After reading the angle through `derivedStateOf` in two small scopes (the label and the ruler's draw) and freezing the exclusion rects while a finger is down: `cropHandleDrag` median 31, p95 44, max 48, settle 6 ms; `straightenDrag` median 38, p95 57, max 65, settle 0 ms (the commit landed before the bench's first poll). The emulator says nothing about the phone; the dry run proves the bench runs and prints what `device-suite.mjs --phone` judges.
4. 2026-12-17 `[O]`. With the number keyboard up, a host activity without `windowSoftInputMode="adjustResize"` panned the whole window: the top bar and the picture went off screen above the resize fields. With `adjustResize` (set in this module's androidTest manifest for the debug host) the picture shrinks and stays in view, the fields above the keyboard. The app's activity is T10's: it needs the same (Polish notes).
5. 2026-12-17 `[O]`. The whole device suite (8 cases) runs in about 80 s on the phone emulator, inside the 90 s starting value (`check-task T05 --device` took 84 s in all, the build up to date).

Known when planning (2026-12-17): `material3-android-1.4.0.pom` in the Gradle cache lists no `material-icons-core` dependency `[O]`, so `Icons.Default.*` is not available; the icons are `ui/common`'s one hand-drawn set (`architecture.md` D-24), none in this module.

## 10. Decision log

All numbers are starting values the executor may move with an entry here.

- 2026-12-17. A second finger cancels a one-finger gesture (proposal dropped, nothing committed) and hands over to pinch and pan; a finger left after a pinch does nothing until all are up. Why: two fingers landing 50 ms apart must not leave a junk undo step; the same rule as T07 and T06, so the app behaves one way.
- 2026-12-17. Handle drags map absolutely from the start (total delta), not incrementally. Why: reversal answers at once, the handle stays under the finger, and after a limit the box follows again exactly when the finger is back over it.
- 2026-12-17. The geometry tool shows the `TURNED` frame with the quarter-turned picture as fixed content, so the view does not jump while the angle or the box changes; the other tools show `OUTPUT`. Why: the crop box must be dragged over the whole picture; a content size that changed each frame would make the picture swim under the finger.
- 2026-12-17. Handle targets 48 dp; corner beats edge; edge targets shrink on a box under 96 dp; content fit margin 24 dp; back-gesture exclusion for handles within 32 dp of a side edge. Max zoom 8x fit.
- 2026-12-17 (revised by the orchestrator the same day, `architecture.md` D-18). Straighten re-fits an automatic crop to the largest upright rectangle: of the chosen preset's aspect, or the largest-area one under Free. A crop drawn by hand is never replaced: it is kept while it fits, and shrunk about its own centre with its own aspect when it does not. Why: ED-4 says "the largest upright rectangle", which under Free is the largest area; but throwing away a crop the user just made is a loss nobody asked for. Default preset Free. The operator may prefer the aspect kept under Free (human check).
- 2026-12-17. The dial: 8 dp a degree, the angle as integer tenths, nudges of 0.1 that repeat when held and commit once on release. Why: 0.1 degree is under 1 dp of drag, too fine for a finger; the nudges give ED-4's fine control exactly.
- 2026-12-17. Rotate, flip, preset and reset are one commit each; a held nudge is one commit.
- 2026-12-17. Resize stores the scale factors (the contract's `scaleX`, `scaleY`); a later crop keeps the factor, so the output size follows the crop, and the tool always shows the current result. The capped scale is committed, not the requested one, so the document says what will be saved.
- 2026-12-17. The editor starts with no tool active; the "Remove metadata" button shows only then, on an unedited single-file document. Why: OUT-5's entry point belongs to a picture that has not been edited; a join is never a candidate (nothing to clean losslessly).
- 2026-12-17. No region decode at high zoom. Why: ED-2's precision is in the crop's coordinates, which are exact at any zoom; a sharper picture at 8x on a 50 MP photo is a human check, and if it fails, a request to T04.
- 2026-12-17. The PF-3 bench runs the debug host under `ActivityScenario` with input injected through `UiAutomation`, not a Compose test rule. Why: the Compose test clock drives recomposition, which would make frame times meaningless `[M]`.
- 2026-12-17. Device pictures 3000 x 2000 (12 MP only in the bench's dry run). Why: the gate's ten minutes; the full-size path is PF-1's, owned by T04 and T10.
- 2026-12-17 (plan aligned with T00's contracts and T13's plan). T01's real names (`GeometryOps.*`, `Resize`, `Inscribed`) replace the assumed ones, and a committed crop or straighten goes through `GeometryOps.snap`; `ToolFrame.OUTPUT`/`TURNED`; `BenchScaffold` replaces `EditorScaffold`; `ui/common`'s `pb_ic_*` icons replace this module's own; `EditorSnapshot.start(source)` takes no size (it is `source.size`); the PF-3 bench reads `photoDir` through `PhonePhotos.largest` and prints the `PF3` line with `refreshHz` and `median`, judged by the restated target (median one frame, p95 two, none over 50 ms); the debug host extends `HostActivity` and gets real services from `ImagingFactory`. ED-2 stays at two cases here (T13 holds the third, the bare pinch).

Executor's entries (2026-12-17, while building):

- The ruler follows the finger: a drag to the left turns the picture clockwise (+). 8 dp a degree kept. Why: the value under the centre mark is the one shown, as on a physical ruler; the direction is a human check on the phone.
- Hit targets: each handle's target reaches 24 dp outward and, inward, 24 dp but never more than a quarter of the box's shorter side (the plan's "edge targets shrink under 96 dp", applied to corners too, so a small box keeps a middle to move it by). Corners nearest-first, then edges.
- Back-gesture exclusion covers each side edge's whole target strip, in three rects within 180 dp a side (Surprises 1), not only the 48 dp around the eight handle points.
- Reset (`pb.geometry.reset`) commits `Geometry.identity` and sets the preset chip back to Free, so the chip never claims an aspect the crop no longer has. "Reset angle" is a text button "0 deg", disabled at 0.
- The preset chip is the geometry session's saveable state: it survives rotation and `recreate()`, and is Free again when the tool is closed and reopened. Why: `rememberSession` is the only state a tool owns; keeping it longer needs the screen to know about presets.
- Choosing a preset commits `snap(applyPreset(...))` (whole pixels, like every other crop commit); turns and flips commit `turn`/`flip` unsnapped (they carry whole pixels to whole pixels at 0 degrees, and `ensureInside` at other angles).
- A crop drag's commit is `snap` of the last proposal the tool showed, not of the lift position: nothing jumps when the finger lifts (Surprises 2 says why the two can differ by a few px).
- A dial drag or a nudge that ends at the angle it started from commits nothing (cancel).
- Selecting a tool (or closing one) drops a leftover proposal after `finishPending()`: a proposal belongs to the tool's gesture.
- The top bar's Back behaves as the system Back: with a tool active it closes the tool, with none it raises `Back`.
- Resize: `finishPending()` applies nothing; typed numbers wait for Apply, the step ED-1 shows the result for. A typed side is accepted from 1 to 1,000,000 (above the cap it is capped, with the notice); empty, zero, letters or more than that disable Apply with "Enter a width from 1 to M" (M = `Resize.maxAtAspect`'s width); a percentage from 1 to 1000. The lock is a switch with the words "Keep aspect ratio" (the icon set has no lock, and words read better than an icon here). The form is `rememberSaveable`, so typed text survives rotation; it starts again from the document when the crop or the scale changes. With the lock on, the percent field shows the percentage the typed side makes.
- The preview's long side is `max(Limits.PREVIEW_LONG_SIDE, the window's long side)`, read once at first composition.
- `EditorScreen` takes one more, optional parameter, `probe: EditorProbe? = null` (where the dial is, for the debug host and the bench); `EditorViewModel` exposes `viewport` and `viewportInWindow` for the same reason.
- Device pictures: 3000 x 2000 for the crop, straighten, resize and screen cases; 1200 x 800 for turns and flips and the undo session, which export six and three times. Why: the 90 s budget; those two cases read corners, sizes and equality, which do not need the larger card.
- Device drags are driven with an eased-out finger and a 120 ms hold before the lift (`EditorRig.drag`, `Finger`), as a finger slows before it lifts; a constant-speed lift made the crop check flaky (Surprises 2).

## 11. Contract change requests

Filed at planning (shared with T06); T00's plan and T13's plan settled all twelve (2026-12-17). Each request's fate is at its start; the text after it is the request as filed. None open.

1. **C1** [folded (T00 §4.4.7), with the enum constants `ToolFrame.OUTPUT`, `TURNED`; `contracts` applies the Compose plugin (T00 §4.1)] **`contracts` `EditorTool.kt`: the tool interface.**
   - `enum class ToolFrame { Output, Turned }`. `Output`: output px (crop, times scale). `Turned`: turned-frame px (C3), scale ignored, the whole straightened picture.
   - `@Stable interface ToolHost`: `val shown: EditDoc` (the proposal if any, else the committed document), `val committed: EditDoc`, `val sourceSize: IntSize` (upright source px), `val frame: ToolFrame`, `val frameToScreen: Affine` (frame px to viewport px), `val sourceToScreen: Affine` (source px to viewport px, for the frame shown), `val viewportSize: IntSize`; `fun propose(doc: EditDoc)`, `fun commit(doc: EditDoc)`, `fun cancel()`. Every `val` is backed by snapshot state, so reading it in a draw lambda invalidates drawing only. Rules, in KDoc: `propose` never touches the undo stack and may be called every frame; `commit` pushes once (a document equal to `committed` pushes nothing) and clears the proposal; `cancel` drops the proposal; the host calls `ToolSession.finishPending()` before an undo, a redo, a tool switch, a save and leaving the screen; two-pointer gestures always belong to the viewport.
   - `interface EditorTool`: `val id: String` (stable, persisted), `@get:DrawableRes val icon: Int`, `@get:StringRes val label: Int`, `val frame: ToolFrame`, `@Composable fun rememberSession(host: ToolHost): ToolSession`.
   - `@Stable interface ToolSession`: `@Composable fun Overlay(modifier: Modifier)` (fills the viewport, above the picture, receives pointer input before the viewport), `@Composable fun Controls(modifier: Modifier)`, `fun finishPending()` (commit whatever the user has half-finished, for example text being typed).
   - Why: the seam between T05 and T06 (and any later tool); both are written against it in parallel. `contracts` needs the Compose plugin for this (a build-file note for T00).
2. **C2** [folded (T00 §4.2.9)] **`core/model`: `EditSession<T>`.** An immutable value: `history: History<T>`, `proposal: T?`; `shown`, `committed`, `canUndo`, `canRedo`; `propose(v)`, `commit(v)` (no push if equal to the top), `cancel()`, `undo()` and `redo()` (both drop the proposal). Why: the editor's host and `testing`'s stand-in host must have the same semantics; one pure implementation makes that true by construction.
3. **C3** [folded (T00 §4.2.3): `turnedFrameSize`, `sourceToTurned` (and `sourceToOriented`); the order is flip, then quarter turns, then straighten; the crop is a `RectD` in `Double`, not floats] **`core/model` `Geometry.kt`: the turned frame, stated.** `fun turnedFrameSize(sourceSize: IntSize): IntSize` (the quarter-turned size) and `fun sourceToTurned(sourceSize: IntSize): Affine` (quarter turns, flip, then the straighten rotation about the centre of the quarter-turned picture); KDoc stating that the crop rectangle (floats, turned-frame px) lives in this frame and that `sourceToOutput` = translate(-crop.left, -crop.top) after `sourceToTurned`, then the scale. Why: the crop tool's frame, T01's solver and the editor's matrices must agree on one definition. If T00 defines the frame differently, this request is the KDoc of whatever it defines.
4. **C4** [folded (T00 §4.2.1, §4.2.2) with `Vec2(x: Double, y: Double)`; Float declined (T00 D-T00-12: every geometric value in `core/model` is `Double`); `rotateDegrees` takes an optional pivot] **`core/model` `Affine`: helpers and a point type.** `Vec2(x: Float, y: Float)`; `Affine.translate(x, y)`, `Affine.scale(sx, sy)`, `Affine.rotateDegrees(deg)` factories; `det`, `meanScale` (square root of the absolute determinant), `mapPoint(Vec2)`, `mapVector(Vec2)` (linear part only). Why: screen-to-frame mapping in drags, and T06's size conversion.
5. **C5** [folded (T00 §4.4.2, §4.4.3): `loadPreview(source, maxLongSide): Preview`, `Preview : PreparedPicture` with `sourceSize` and `release()`; `paint(canvas, doc, preview, frame, frameToCanvas)`; PNG export is `ExportRequest.Quality(OutputFormat.PNG)`] **`contracts` `Imaging.kt`: preview and paint shapes.**
   - `suspend fun loadPreview(source: SourceRef, maxLongSide: Int): Preview`; `Preview` has `val sourceSize: IntSize` (upright full-resolution size) and `fun release()`.
   - `fun paint(canvas: android.graphics.Canvas, doc: EditDoc, preview: Preview, frame: ToolFrame, frameToCanvas: Affine)`: draws the picture and then the marks (through the `MarkPainter` the implementation was built with). `Output`: clipped to the output rectangle. `Turned`: the whole straightened picture, unclipped, marks included. Synchronous, main-thread safe, no bitmap allocation per call.
   - `export` accepts PNG (tests use it to avoid JPEG error).
   - Why: the crop tool must show the whole turned picture, and D-01 forbids drawing it any other way; PF-3 needs a paint call that costs one matrix draw.
6. **C6** [folded (T00 §4.4.1)] **`contracts`: `fun Affine.copyInto(m: android.graphics.Matrix)` and `fun Affine.toComposeMatrix()`.** Why: the draw lambda converts every frame; `copyInto` avoids an allocation per frame.
7. **C7** [provided by T13 (§4 Viewport): `ZoomableViewport(state, contentSize: IntSize, modifier, margin = 24.dp, maxZoom = 8f, draw, overlay)` and the saveable `ViewportState` (`rememberViewportState()`), with the rule of T13 §2] **`ui/common`: `ZoomableViewport` and `ViewportState`.** `ZoomableViewport(state, contentSize: Size, modifier, margin: Dp, maxZoom: Float, draw: DrawScope.(contentToScreen: Affine) -> Unit, overlay: @Composable BoxScope.() -> Unit)`. Pointer rule: the overlay gets events first; two pointers always zoom (about their centre) and pan, even when the overlay consumed earlier one-pointer events; one-pointer pan only from events the overlay left unconsumed, and only when zoomed in; after a pinch, nothing until every pointer is up. `ViewportState` is saveable (relative zoom and the content point at the viewport's centre), refits when `contentSize` changes, keeps relative zoom and centre when the viewport size changes (rotation), exposes `zoom`, `contentToScreen` (snapshot state) and `fit()`. Why: T05, T06 (through the stand-in host) and T07 need one arbitration, not three.
8. **C8** [provided by T13 (§4 Viewport), with a leading `key: Any?` parameter that restarts the detector] **`ui/common`: `Modifier.toolPointerInput(claim: (Offset) -> Boolean, onTap: (Offset) -> Unit, onDragStart: (Offset) -> Unit, onDrag: (position: Offset, historical: List<Offset>) -> Unit, onDragEnd: () -> Unit, onCancel: () -> Unit, startImmediately: Boolean = false)`.** One pointer only. On down it asks `claim`; claimed pointers are consumed, and the drag starts after touch slop (or at once with `startImmediately`, for freehand); a second pointer before release calls `onCancel` and stops consuming; `onTap` fires for a release before slop whether or not the pointer was claimed. Historical positions are passed through. Why: the overlay half of C7's rule, written once.
9. **C9** [provided by T13 (§4 Layout) as `BenchScaffold(topBar, picture, controls, modifier, rail, sidePanelWidth)`, tags `BenchTags.PICTURE`, `CONTROLS`, `RAIL`; it also sets `testTagsAsResourceId`] **`ui/common`: `EditorScaffold(topBar, picture, controls, rail, modifier)`.** Decides under or beside from its own incoming constraints by §5's rule (at least 600 dp wide and wider than tall), so a test can host it in a sized box; applies `imePadding`; tags its slots `pb.scaffold.picture` and `pb.scaffold.controls`. Why: PL-1 testable without rotating the shared emulator.
10. **C10** [folded (T00 §4.6) with changes: `TestPictures.card` and `neutral` return a `Bitmap` and `FixtureUris.png(context, name, bitmap)` makes the content URI; `PhonePhoto.fromArguments` reading `pbPhoto` declined for `PhonePhotos.largest(context)` reading `photoDir` (one argument for every phone-suite class); `FrameStats.Stats` adds the median and the refresh rate; `InputInjector.drag` takes `List<Vec2>`, and `InputInjector.pinch` was added] **`testing`.**
    - `TestPictures.card(w, h)`: four distinct corner colours (patches 8% of the short side), an up-arrow at the centre, a 3x3 lattice of distinct saturated dots, a fine grey grid on a mid-grey ground, no white anywhere; `TestPictures.neutral(w, h)`: a low-contrast grey gradient with no saturated colour. Both written once per run as PNG files in the test app's cache and returned as `Uri` and pixel size.
    - `PixelProbe`: `colourAt`, `matches(colour, tolerance)`, `centroidOf(bitmap, colour, tolerance, region)`, `boundsOf(...)`, `countOf(...)`, `meanAbsDiff(a, b)`, `reduceTo(bitmap, w, h)` (filtered).
    - `FakeMarkPainter` (draws nothing, hit-tests nothing).
    - `@PhoneSuite` annotation; `PhonePhoto.fromArguments(context): Uri?` (reads `pbPhoto`, copies the device file into the cache through `UiAutomation.executeShellCommand("cat ...")`, logs only its file name and pixel size, deletes the copy on `close()`).
    - `FrameStats.reset(pkg)` and `FrameStats.read(pkg)` over `dumpsys gfxinfo` (frame count, p95, max).
    - `InputInjector.drag(path: List<Offset>, durationMs: Long, rateHz: Int)`: real `MotionEvent`s through `UiAutomation.injectInputEvent`, paced in real time.
    - Why: device cases that read pixels without each module writing its own probes; the PF-3 bench in T05 and T06.
11. **C11** [folded (T00 §4.8, M2, M3, M8), each part as noted] **`scripts`.**
    1. [folded; `@TwoPhase` is left out too] `check-task.mjs` and the gate pass `-e notAnnotation <PhoneSuite>`.
    2. [folded, with `--arg key=value` pairs; it judges pass or fail only] `check-task.mjs <id> --device --phone-suite-dry-run` runs only that module's `@PhoneSuite` classes on the emulator, prints their status lines, judges nothing.
    3. [folded as: the photo folder pushed to `/data/local/tmp/photobench-photos/`, every module's `@PhoneSuite` classes run with `-e photoDir`, each `PF3` line (with `refreshHz` and `median`) judged by the restated target, the folder removed in a `finally`] `device-suite.mjs --phone` pushes one 50 MP photo to `/data/local/tmp/pb-photos/`, runs `Pf3EditorBench` (T05) and `Pf3FreehandBench` (T06) with `-e pbPhoto <device path>`, collects the `PF3` lines, judges each against §5, deletes the photo, and names it by file name and pixel size only.
    4. [folded; it takes `--task <id>` and the lease] `device.mjs input --on <role> ...` (tap, swipe, long press, a scripted path from `input motionevent`), the same as T07's request 9.
    5. [folded] `device.mjs host <task> --on <role> --extra key=value ...` passes intent extras to the debug host.
    6. [folded as the per-role lease, held by `--task <id>` (T00 M2)] A device lock: `check-task.mjs --device` waits for a lock file so two tasks never run device cases on the shared emulator at the same moment (two foreground activities would fight over the screen and the input).
12. **C12** [folded (T00 §4.1): main `:core:geometry`, `:ui:common`, lifecycle-viewmodel-compose, lifecycle-runtime-compose; test junit, coroutines-test; androidTest `:imaging` and `:testing-ui` (which brings `testing` and the test libraries)] **Build (T00, `feature/editor/build.gradle.kts`):** `core/geometry`, `lifecycle-viewmodel-compose`, `lifecycle-runtime-compose`; for androidTest only: `imaging`, `testing`, Compose ui-test, androidx.test runner, core, ext.junit. Why: T01's maths, the ViewModel, real services in device cases.

## 12. Outcomes and retrospective

Done 2026-12-17. The editor screen, its state holder and view model, the geometry tool (crop handles and box, presets, rotate, flip, the straighten dial with nudges and the fine grid) and the resize tool are in `feature/editor/src/main`; 39 JVM tests, 8 device cases (each seen to fail on its planted fault) and the PF-3 bench (dry run on the emulator) in `src/test` and `src/androidTest`, with a debug host. No contract change was needed; no file outside this module's `src/**`, this plan and `.tmp/T05/` was written.

What went as planned: T01's solver did all the crop and straighten maths, called every frame, and T13's `toolPointerInput` and viewport shared pointers as their plans say (pinch over the box, a second finger mid-drag, pan outside the box). The screen matches the export to under 1 of 255 on average.

What changed on the way: the back-gesture exclusion had to cover the side edges' whole strips (Surprises 1); device drags slow to a stop before the lift (Surprises 2); the controls were recomposing on every crop-drag frame and the exclusion rects moved every frame until both were fixed (Surprises 3); the crop scrim now covers only the picture.

Not verified, and why:
- How handles, box and dial feel under a real finger, and whether 8 dp a degree is right: needs the phone (operator's checklist).
- PF-3 on the phone: the bench ran only as a dry run on the emulator; `device-suite.mjs --phone` is the orchestrator's.
- Two-finger cases by hand: `adb input` makes one pointer; the pinch, the second finger and the zoomed pan were checked only by `GestureArbitrationTest`'s injected events.
- The right screen edge by hand: only the left edge was tried after the fix (the code is the same for both sides).
- The tablet, wide windows other than the 914 x 411 dp box, and Android 10: not run (release checks).
- A `recreate()` while a finger is down: the system cancels the gesture and its proposal goes; checked only that a proposal with no gesture survives.
- Sharpness at high zoom on a 50 MP photo (no region decode, §10): a human check.
- Marks in the editor: `FakeMarkPainter` in the debug host draws none; ED-7 with marks is T06's and T10's.
