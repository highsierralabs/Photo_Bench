---
id: T07-join-screen
title: The join screen
status: done                # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T00, T03, T04, T13]
owns:
  - plans/T07-join-screen.md
  - feature/join/src/**
reads:
  - architecture.md
  - AGENTS.md
  - docs/BRIEF.md
  - core/model/**
  - contracts/**
  - ui/common/**
  - testing/**
  - core/join/**
  - imaging/**
  - plans/T00-foundation.md
  - plans/T13-ui-common.md
  - plans/T03-join-layout.md
  - plans/T04-imaging.md
updated: 2026-12-20
---

# T07: The join screen

## 1. Purpose

A user can lay several pictures out as a row, column or grid, reorder them by dragging or tapping, add, remove and replace, set gap, background and border, trim at any seam with handles, crop one cell on all four edges, and have empty space found and removed, then carry the result into the editor (JN-1 to JN-7, PF-2's notice).

## 2. Context and orientation

- **Module:** `feature/join` (Android library, Compose). Package `com.highsierralabs.photobench.feature.join`; test APK `com.highsierralabs.photobench.feature.join.test` (T00 §4.1).
- **Done before this task starts** (`depends_on`):
  - **T00:** the build, `core/model` (`JoinDoc`, `JoinCell`, `JoinGrid`, `GridMode`, `Trim`, `FillOffset`, `JoinLayout`, `CellPlacement`, `Pixels`, `History`, `EditDoc`, `SourceRef`, `Limits`), `contracts` (`Imaging`, `OpenResult`, `Services` and `LocalServices`, `PicturePicker`), `testing` (generated pictures, fakes, device helpers, `HostActivity`), `scripts` (`check-task.mjs`, `device.mjs`). The shapes are `plans/T00-foundation.md` §4.
  - **T13 (`ui/common`):** `PhotoBenchTheme`, `BenchScaffold` (tools under or beside), `ZoomableViewport` and `ViewportState` with the one pointer rule, `ColourRow` with `BackgroundPalette`, `Formats` (`dimensions`, `megapixels`, `capNotice`), `BenchIcons` (`pb_ic_*`), the `pb_*` strings, and `SystemPicturePicker`, the `PicturePicker` T10 puts in `Services`. The shapes are `plans/T13-ui-common.md` §4.
  - **T03 (`core/join`):** by the names of `plans/T03-join-layout.md` §4: `layoutsFor(n)` (first = default) and `isOffered`; `layout(doc, cap)` (`cap = Long.MAX_VALUE` for the natural layout) and `cellAt`; `seams(doc, layout)` and `facingEdges`; `trimForDrag(startDoc, cell, edge, deltaCanvasPx, startLayout)`, `trimLimits` (the four-edge cell crop's limits), `fillForDrag`; `detectBands`, `bandToOriginal`, `refineWindow`, `widenWindow`, `refineBand`. T07 never re-implements any of that maths; a gap in it is a defect report to T03.
  - **T04 (`imaging`):** `Imaging.open(uri, session)` (copies a URI into the flow's session, reads type, size, orientation), `loadPreview`, export of a document whose source is a `SourceRef.Join`, and `loadPixels`/`loadRegionPixels` for detection. T04 also publishes `ImagingFactory.create(context, markPainter, stripper)`, from which a debug host builds real `Services` (T04 §4).
- **Terms.** *Canvas*: the join's natural pixel space before the cap (§5 "Join natural size"): the layout `layout(doc, cap = Long.MAX_VALUE)` (T03 §4), which the screen shows and drags in, passing it to `trimForDrag` and `fillForDrag` as `startLayout`. The capped `layout(doc)` gives the cap notice (`natural` against `canvas`) and is what the editor and the export receive. *Cell*: one picture's slot. *Seam*: a line between two neighbouring cells; it has two *sides*, and each side faces one or more cells (one in rows, columns, fill and fit grids; possibly several across a horizontal seam in tight mode). *Seam handle*: one per cell per seam side; dragging it trims that cell's edge that faces the seam. *Cell crop*: four inward handles on a selected cell, one per edge. *Band*: a strip of near-uniform colour along a seam-facing edge (JN-7).
- **The design this screen sits in:** D-04 (a join is a picture source, nothing is flattened until the save), §3.3 (each committed change is a new immutable value pushed on the undo stack), PL-4 (the app persists the join's history; this screen hands it out and writes no session, D-28), D-17 (the layouts offered for a count, empty slots), D-26 (tap-to-swap is tap a cell, Swap, tap another), PL-1 (tools under the picture on narrow windows, beside on wide ones, §5's 600 dp rule, through `ui/common`).
- **Memory (PF-1):** up to 9 pictures of 50 MP each. The screen never decodes a full-resolution picture. It holds one preview per cell, sized by §10's decision, and, only while "Trim empty space" is open, one reduced pixel grid per cell plus at most one full-resolution strip at a time.

## 3. Scope

- **Owns:** `feature/join/src/**` (main, test, androidTest, and the module's debug host).
- **Read-only:** everything else. `feature/join/build.gradle.kts` is T00's.
- **Non-goals:**
  - The layout, trim, cap and detection maths (T03).
  - Drawing the join at full resolution and the save (T04, T08). The join screen draws its own preview from previews and T03's rectangles; WYSIWYG at full resolution (ED-7) is the editor's, where the join goes next (JN-5).
  - The picker's implementation (T13's `SystemPicturePicker`, put in `Services` by T10): this screen only calls `services.picker.rememberLauncher`. Routing "Next" to the editor, building its `SourceRef.Join(doc, layout(doc))`, and persisting the session (T10).
  - The editor (T05); markup (T06).
  - The JN-5 device check (from the join screen into the editor, T10).

## 4. Interfaces

### Consumes

| From | What |
|---|---|
| `core/model` `JoinDoc.kt` (T00 §4.2.6) | `JoinDoc(cells, grid: JoinGrid(rows, cols), mode: GridMode, gap /* output px */, background /* ARGB */, border)`, `JoinCell(id, source: SourceRef.File, trim: Trim, fill: FillOffset)`; `JoinLayout(canvas, natural, scale, capped, cells: List<CellPlacement>, emptySlots)`, `CellPlacement(index, id, slot, dst, src)` |
| `core/model` `PixelGrid.kt` (T00 §4.2.7) | `Pixels(width, height, argb, sourceSize)`, a `PixelGrid` |
| `core/model` `History.kt` | `History<JoinDoc>`: the undo/redo stack (`present`, `push`, `undo`, `redo`, `canUndo`, `canRedo`) |
| `core/model` `Limits.kt` | `PIXEL_CAP`, `EMPTY_TOLERANCE` (12), `EMPTY_FRACTION` (0.99), `JOIN_MIN_CELLS` (2), `JOIN_MAX_CELLS` (9), `JOIN_MAX_GAP` (1,000) |
| `core/join` (T03 §4) | The functions listed in §2 |
| `contracts` `Imaging.kt` (T00 §4.4.3) | `open(uri, session): OpenResult` (`Opened(ref, bytes)`, `Unsupported(mimeType, detected, deviceCannotDecode)`, `Unreadable(reason)`), `loadPreview(ref, maxLongSide)`, `loadPixels(ref: SourceRef.File, maxLongSide)`, `loadRegionPixels(ref: SourceRef.File, uprightRect)`, `export` (device cases) |
| `contracts` `PicturePicker.kt` (T00 §4.4.8) | `services.picker.rememberLauncher(maxItems, onResult): PickerLauncher`, composable, surviving rotation (T13's `SystemPicturePicker` in the app; `testing`'s `FakePicturePicker` in tests) |
| `contracts` `Services.kt` | `LocalServices`: `imaging`, `picker`, `session` (the flow's session, which `open` copies into) |
| `ui/common` (T13 §4) | `PhotoBenchTheme`; `BenchScaffold`; `ZoomableViewport` (the content is the join's canvas; the screen's gesture adapter is its `overlay`) and `ViewportState` (`contentToScreen`, `screenToContent`); `ColourRow` with `BackgroundPalette`; `Formats.dimensions`, `Formats.megapixels`, `Formats.capNotice(natural, output, CapSubject.JOIN)`; `BenchIcons` (`Add`, `Remove`, `Replace`, `Swap`, `Trim`, `Undo`, `Redo`, `Reset`, `LayoutRow`, `LayoutColumn`, `LayoutGrid`, `Palette`, `Close`, `Check`) |

### Provides (public API of `feature/join`, for T10)

- `object JoinStart { suspend fun fromUris(imaging: Imaging, session: SessionId, uris: List<Uri>): JoinStartResult }`.
  `JoinStartResult(doc: JoinDoc?, opened: List<SourceRef.File>, refused: List<RefusedInput>)`: opens each URI with `imaging.open(uri, session)` in order (IN-3's order), at most `Limits.JOIN_MAX_CELLS`, builds a `JoinDoc` with `layoutsFor(n).first()`, a new stable id per cell, the defaults of `JoinDoc` (fill, gap 0, white, no border); `doc` is null when fewer than two pictures opened (`opened` then holds the one that did, so T10 can open it in the editor). `RefusedInput(uri, result: OpenResult)` with the `Unsupported` or `Unreadable` result, so T10 can show IN-4's message.
- `class JoinViewModel : ViewModel`, built by `JoinViewModel.factory(services: Services, initial: History<JoinDoc>)`.
  - `val history: StateFlow<History<JoinDoc>>`: every committed change, for T10 to write to the session (PL-4; the app is the one writer, `architecture.md` D-28). It changes only on a commit (finger up, slider released, a button), never per frame.
  - Survives rotation as a ViewModel. After process death T10 rebuilds it from the restored history; previews reload.
- `@Composable fun JoinScreen(viewModel: JoinViewModel, onNext: (JoinDoc) -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier)`.
  `onNext` receives the current `JoinDoc` (`history.value.present`); the app turns it into `SourceRef.Join(doc, layout(doc))` for the editor (JN-5). `onBack` is the app's.
- Nothing else is public. The gesture arbiter, reducer and handle placement are `internal`.

### As built (2026-12-17)

As promised above, with these details: `JoinStart.fromUris` gives ids "c1".."cn" and, since the fixes before review,
grid mode Tight when the first layout has empty slots (J-3; signature unchanged); `RefusedInput` and `JoinStartResult`
are data classes in package `com.highsierralabs.photobench.feature.join`. `JoinViewModel.factory(services, initial)` returns
a `ViewModelProvider.Factory`; use it with `viewModel(factory = ...)`. The screen reads `services.picker` from the
`Services` given to the factory (not from `LocalServices`). `JoinScreen` puts its own top bar (Back, Undo, Redo, Next; since v1.1 also Reset) in
`BenchScaffold`. The debug host lives in `feature/join/src/androidTest` (scenes `cards` with `pb.count` and
`pb.kind=card|colour`, `ruled`, `margins`, `large`; `pb.picker=system`).

## 5. Plan of work

**M1. Gesture arbitration on one surface (riskiest).** Goal: reorder drags, seam-handle drags, cell-crop drags, fill-offset drags, viewport pinch and pan, and taps coexist on the viewport without stealing from each other, under the rule below.

The rule (starting values in §10):

| Finger(s) | Where it lands | Becomes | What the user sees |
|---|---|---|---|
| Two at any moment | Anywhere | Viewport pinch and pan. Any one-finger gesture in progress is cancelled and its preview reverts to the value at its start | The join zooms; a half-dragged handle or lifted cell snaps back |
| One, lands inside a handle's touch target (48 dp) | Seam handle or cell-crop handle | Handle drag, as soon as touch slop is passed | Handle highlights, the facing edge trims live, the layout closes up, a label shows the trim in pixels |
| One, held still for the long-press timeout | A cell (not a handle) | Reorder: the cell lifts and follows the finger | Cell lifts (shadow, 90% size); the cell under the finger is outlined; release there moves the picture to that place; release elsewhere returns it |
| One, moves past slop before the timeout | Inside the selected cell, grid mode fill | Fill-offset drag | The picture slides inside its cell; it stops at the range's end |
| One, moves past slop before the timeout | Anywhere else | Viewport pan (only when zoomed in; at fit nothing moves) | The view pans; at fit, a hint "Press and hold a picture to move it" shows once per screen visit |
| One, up before slop and timeout | A cell | Tap: selects the cell (cell crop handles and the cell bar appear); in swap mode (entered by the cell bar's Swap, D-26), swaps that cell with the selected one | Selection outline; or the two pictures exchange places |
| One, up before slop and timeout | Background, gap, border, outside the canvas | Tap: clears selection, leaves swap mode | Outline goes |

Overlapping targets: the nearest handle centre wins; handles are hidden on a cell side shorter than 64 dp on screen (the user zooms in to reach them).

The work:
- `GestureArbiter`: a pure Kotlin state machine over a small event type of its own (pointer id, down/move/up/cancel, position in screen px, time in ms) and a hit-test callback (handle, cell, selected-fill-cell, background). Output: one of the gesture kinds above with start, update, end and cancel. No Compose types inside, so it is unit-tested on the JVM.
- A Compose adapter: one `pointerInput` in `ZoomableViewport`'s `overlay` slot that feeds the arbiter and consumes only the one-finger events of a gesture it claimed (a handle, a reorder, a fill drag). T13's viewport takes every two-finger gesture whatever the overlay consumed, pans on one finger only from events left unconsumed, and gives the overlay `contentToScreen` and `screenToContent` (T13 §2, §4). The long-press reorder is this screen's own (`toolPointerInput` has no long press), so the adapter is not `toolPointerInput`. If T13's viewport does not share pointers this way, that is a defect report to T13, not a local workaround.
- Drag-to-trim: the trim is computed from the total delta since the finger went down, in canvas pixels of the start layout, by `trimForDrag(startDoc, cell, edge, deltaCanvasPx, startLayout)`, so it does not drift as the layout re-flows. When the trim hits a limit (zero, or `trimLimits`), the start is rebased (the clamped doc becomes the new start and the delta resets, T03 §4) so that reversing responds at once ("limit reached and left").
- A debug host (`feature/join/src/androidTest/kotlin/.../feature/join/DebugHostActivity.kt`, extending `testing`'s `HostActivity`, T00 §4.1's convention) that shows the join screen in `PhotoBenchTheme` over four generated coloured cards (`TestPictures.colourCard` through `FixtureUris`), with real `Services` from `ImagingFactory.create(context, FakeMarkPainter, PassThroughStripper)`, a session it creates and a `FakePicturePicker` queued with more cards (or `SystemPicturePicker` with `--extra pb.picker=system`). Started with `node scripts/device.mjs host T07 --on phone --extra key=value ...`.
- Try on the phone emulator, the user-made cases first, through `node scripts/device.mjs input --on phone --task T07 ...` (tap, swipe, long press, a scripted path) and screenshots: a short drag (shorter than slop: must be a tap), a slow drag (pan before the timeout; reorder after it), a reversal mid-drag on a seam handle, a start from the screen edge and from the background, a drag cut off by a second finger and then resumed with one, a trim driven to its limit and back. Record what was seen under Surprises.

Proof: `GestureArbiterTest` passes with the cases named in §6; screenshots of each case in `.tmp/T07/m1/` were opened and what they show is written in Progress.

**M2. State, reducer and history.** Goal: every action is a pure change of `JoinDoc`, committed to `History` once per gesture.
- `JoinReducer` (pure): move (cell i to place j, the ones between shift), swap, add (up to `Limits.JOIN_MAX_CELLS`; appended, each with a new id), remove (not below `Limits.JOIN_MIN_CELLS`; the Remove button is disabled at 2 with "A join needs at least two pictures"), replace in place (a new id, trims reset, fill offset centred), set layout (only from `layoutsFor(n)`), grid mode, gap, background, border, apply trims, apply bands, reset a cell's crop.
- When the count changes and the current layout no longer fits (`isOffered` false), switch to `layoutsFor(n).first()` and say so in a snackbar ("Layout changed to 3x3 for 7 pictures"). The offered layouts are `architecture.md` §5's table (D-17).
- Commits: finger up, slider released (`onValueChangeFinished`), a button. In-progress values are a preview `JoinDoc` held outside the history.
- Undo and redo buttons over `History`, disabled at the ends.
- Add and replace go through `services.picker.rememberLauncher(maxItems, onResult)` (Add: `maxItems = JOIN_MAX_CELLS - n`, at least 1; Replace: 1); each returned URI goes through `imaging.open(uri, services.session)`; a refused one (`Unsupported` or `Unreadable`) shows IN-4's message in T10's wording ("<name> can't be opened. Photo Bench opens JPEG, PNG, WebP and HEIC pictures." or "<name> can't be read.") and the rest are added. A pending add or replace (which cell) is remembered in the ViewModel, so a result that arrives after a rotation, through the recomposed callback, is still applied to it.
- Cells carry `JoinCell.id`, stable across move and swap, for reorder animation, preview cache keys and adding the same picture twice.

Proof: `JoinReducerTest` passes; undo of every action restores the previous `JoinDoc` value exactly.

**M3. The screen.** Goal: JN-1 to JN-4 and JN-6 visible and working.
- Preview: draws each cell's preview (its `CellPlacement.src` window) into its `dst` rectangle from `JoinLayout`, mapped to screen by the viewport's `contentToScreen`; background colour in gaps and border; `JoinLayout.emptySlots` (the short last row of a fill or fit grid, D-17; tight mode has none) drawn as background with a "+" that adds a picture.
- Previews: `Imaging.loadPreview` per cell at the long side chosen in §10, loaded off the main thread, cached by cell id, released on remove. While a preview loads, the cell shows its rectangle in a neutral tone.
- Controls (in `BenchScaffold`'s controls slot, under or beside per PL-1): layout chooser showing only `layoutsFor(n)` as small diagrams drawn from each `JoinGrid` (a row, a column or a grid of boxes; drawn in code, not icon resources); grid mode (fill, fit, tight) shown for grids only; gap slider (§10: stored in output pixels of the saved join, `JoinDoc.gap`, 0 to the maximum in §10, and shown as a share of the join's short side with the pixels beside it, "Gap 1.2% (96 px)", so it reads on a 20,000 px join); background colour (`ColourRow(BackgroundPalette, ...)`); border switch, enabled when the gap is above zero; Add; Undo, Redo; "Trim empty space"; Next. Every icon is one of `ui/common`'s `BenchIcons`; this module ships none (`architecture.md` D-24), and an icon the set lacks is a contract change request to T13.
- Selection: a tapped cell shows its four cell-crop handles and a cell bar: Replace, Remove, Swap, Reset crop, and in fill mode a note "Drag to position". Swap enters swap mode ("Tap the picture to swap with"; Cancel); the next tap on another cell swaps them (tap a cell, Swap, tap another: `architecture.md` D-26).
- Seam handles on every seam side of every cell (from T03's seam list), drawn as pills just off the seam line on their own side, so the two handles of one seam sit side by side; a label during the drag.
- Cap notice (PF-2): when `layout(doc).capped`, a line under the preview: `Formats.capNotice(layout.natural, layout.canvas, CapSubject.JOIN)`. It updates as the layout changes.
- Next: `onNext(history.value.present)`.

Proof: on the debug host, screenshots at phone portrait and landscape and on a wide window (the tablet AVD only if the orchestrator has it running; otherwise a wide-window override in a test) were opened; each control was used once and the result seen; the device cases JN-1/3/4, JN-2 and JN-6 of §6 pass.

**M4. Trim empty space (JN-7).** Goal: find, preview, apply for one seam or all, undo.
- Opening the panel asks T04 for a reduced pixel grid of each cell (`imaging.loadPixels(cell.source, 512)`, factor `f = pixels.width / pixels.sourceSize.width`) and runs `detectBands(grid, region, facingEdges(doc, layout, cell), tolerance)` on them, the region being the cell's trimmed rectangle scaled by `f`. Bands are shown over the preview (`bandToOriginal`) as hatched red strips, with a count ("Found 3 bands on 2 seams").
- Tolerance slider (0 to 64, default `Limits.EMPTY_TOLERANCE`); moving it re-runs detection on the reduced grids only (fast, pure).
- "Apply to all", or tap a seam to select it and "Apply to this seam". Applying refines each band to the pixel, one strip at a time, with a progress line: the strip is `refineWindow(region, edge, coarseBand, f)` in original pixels, read with `imaging.loadRegionPixels(cell.source, window)` and measured with `refineBand(strip, edge, tolerance)`; while `reachedEnd` and the window is shorter than the region, `widenWindow` and refine again (T03 §4, M5). Then one history entry is committed. Cancel leaves the doc untouched.
- Nothing found: "No empty space found at tolerance 12."
- The result is ordinary trims, so the handles of M3 still adjust it (JN-7's last clause).
- The grids are released when the panel closes.

Proof: `JoinEmptySpaceTest` passes; a screenshot of the preview over a card with a white margin shows the hatched band where the margin is.

**M5. Acceptance.** All §6 cases; each device case seen to fail on its planted fault; memory probe; the human-check list handed to the orchestrator in the report.

**M6. Version 1.1 (DC-01): JN-8 outer-end handles and ED-9 Reset (`architecture.md` §1, §11.1, §11.3).** Written
2026-12-18 before any code. Device role `phone3`.

- **JN-8, `HandleKind.END`** in `HandlePlacement.place`. Which edges: an edge of a cell is *outer* when its slot lies on
  the content's outer boundary (the min left, min top, max right, max bottom over every slot of the layout, the empty
  slots included); read from `JoinLayout` only, never `index / cols` (AGENTS.md). A row (`grid.rows == 1`) keeps only the
  outer LEFT and RIGHT (the left edge of its first picture and the right edge of its last); a column (`grid.cols == 1`)
  only TOP and BOTTOM; any other grid every outer edge of its border cells, in all three modes. An edge that faces an empty
  slot (fill or fit with a short last row) is not outer and gets no handle (JN-8 names outer edges; it stays reachable by
  the cell crop). Position as a seam handle's: on the picture's own edge (its `dst`, so in fit mode the letterboxed
  picture's edge, not the slot's; in fill mode `dst == slot`), at the middle of that edge, `INSET_DP` inside, so it sits
  inside the picture and never on the border or gap. Same hide rule (edge shorter than 64 dp on screen), same 48 dp target,
  the nearest centre wins. No selection needed; the selected cell's four crop handles replace all of its own handles
  (seam and end). A drag goes through the existing `TrimDrag` (T03's `trimForDrag`) exactly as a seam handle; no new
  layout maths. Drawn like a seam handle.
- **Back-gesture exclusion** (AGENTS.md "What the second wave learned"): a pure `HandlePlacement.exclusions(handles,
  leftEdge, rightEdge, zone, half, cap)` gives, for each handle whose target comes within the system-gesture zone of the
  window's left or right edge, a strip from that screen edge to the far side of its target, 48 dp tall; END and CROP
  handles first, then SEAM, until a side holds 180 dp. A handle away from both edges needs none. The window edges come
  from the overlay's position in the root; the zone from `WindowInsets.systemGestures`.
- **ED-9, Reset** in the top bar beside Undo and Redo: icon `BenchIcons.ResetAll` (T13, M-v1.1), content description
  "Reset", tag `JoinTags.RESET_ALL = "join.reset"` (the cell bar's "Reset crop" keeps `join.cell.reset` and
  `BenchIcons.Reset`). `JoinViewModel.reset()` = cancel any gesture, then `setHistory(historyState.reset())` (T00 M9's
  `History.reset()`: one step, Undo takes it back, the future cleared). Enabled when `historyState.canReset && panel ==
  null` (so also off while measuring, which happens only with the panel open); asks nothing.
- **Pictures and files under Reset.** Read: nothing in `feature/join`, `imaging` or `app` deletes a stored file when a
  picture is removed or replaced; files go only with their whole session (`SessionStore.delete`, `deleteOlderThan`). Undo
  of a remove works by the history holding the older doc, whose cells still name their keys; Reset does the same, and the
  previews reload through `syncPreviews` (keyed by the file key). Nothing to change; a JVM case checks the previews asked for.
- **After process death:** the app persists the whole `History` (past, present, future; `SessionCodec.encodeJoinHistory`,
  `History.restore`) and builds the ViewModel from it (`AppRoot.JoinRoute`), so `first` is still the join as first laid
  out. A JVM case round-trips a history through the codec and resets it.

Acceptance (M6):

- JVM `HandlePlacementTest`: END placement for a row of 3, a column of 3, 2x2 and 3x3 (fill, fit, tight), with no cell
  selected and with one selected (its END handles gone, its four CROP handles there); a 7 in 3x3 fill leaves the edges
  facing empty slots without one; END handles sit inside their picture's dst; the old seam count unchanged.
  `exclusions`: strips reach the screen edge, none for a handle in the middle, at most 180 dp a side, END kept before SEAM.
- JVM `DragToTrimTest`: a drag on an END handle changes only that edge's trim, of that cell.
- JVM `JoinResetTest`: Reset after move, trim, add, remove, replace, gap, layout gives the first doc; Undo gives the edited
  one back; Redo gives the reset again; disabled at the start, while the panel is open, and after Reset; a restored
  history (codec round trip) resets to the first value.
- Device `JoinEndHandleTest.rowRightEndTrimsOnlyThatEdge` and `.columnBottomEndTrimsOnlyThatEdge` (ruled cards): the drag
  removes only that edge's band in the export, the canvas shrinks by the trim, no gap opens. `JoinEndHandleTest.
  resetThenUndo`: after a trim and a swap, Reset gives the first doc (screen probes of the order), Undo the edited one.
  Each seen to fail once on a planted fault.
- `node scripts/check-task.mjs T07 --device --on phone3` passes.
- Screenshots (phone portrait and landscape, opened): a row of 3, a column of 3, a 3x3, handles shown.

**M7. Version 1.1 fixes and polish (stranger report 2, 2026-12-18).** Written before code; started 09:25 (clock). Role
`phone`. Report: `stranger-2/REPORT.md` items 1.1, 1.8, 1.2, 3.3, 2.8 (2.7 is JN-6 by design, left).

- **R1 [1.1] handles hidden on small pictures.** Cause: `HandlePlacement.place` drops a handle on an edge shorter than 64
  dp on screen; a column of three 1080x2000 pictures on a phone is about 57 dp wide, so every TOP/BOTTOM handle (ends,
  seams, crop) went. Fix: a handle is shown when its edge is at least `MIN_EDGE_DP` (24) on screen and the picture is at
  least `MIN_DEPTH_DP` (16) deep across it; its pill's length follows the edge (`pillLengthDp`, a quarter of it, 14 to 28 dp). Draw and hit
  test read the one list (`GestureController.handles()` is what `drawJoin` draws: one function), so a handle that is not
  drawn is never active. Where a handle still has no room, the hint line says "Zoom in to reach the handles of small
  pictures" (`JoinViewModel.handlesDropped`). Test: `SmallPicturesTest` (JVM): the column of three at a phone's 1080 px,
  density 2.625, shows TOP end, BOTTOM end and the four seam handles; a selected picture shows four crop handles; the
  hit test finds nothing where no handle is drawn.
- **R2 [1.8] an end handle leaves a 1 px sliver.** Fix in `TrimDrag`: a handle drag keeps at least
  `KEEP_SHARE` (10%) of the picture's side and at least the source px that make `KEEP_DP` (24 dp) on screen at the
  drag's start; a trim already past that floor is never pushed back. The doc decides screen and file alike. Test:
  `TrimFloorTest` (JVM): the row of three 1080x2000 dragged to the end keeps >= 108 px of the first picture and its
  handles stay inside its picture on the canvas.
- **R3 [1.2] the layout family on a count change.** `JoinReducer.fitGrid`: when the grid is not offered for the new count,
  the same family first (a column stays a column, a row a row, a grid the first grid offered), else `layoutsFor(n).first()`.
  Test: `JoinReducerTest.countChangeKeepsTheFamily`.
- **P [3.3]** handles at the edge they trim: `INSET_DP` 12 -> 6 (the pill's outer side about 2.5 dp from the edge).
- **P 3x3 crowding:** pills shorter on shorter edges (`pillLengthDp`), at the edge; seam pills thinner (5.5 dp) than end
  and crop pills (7 dp). Before/after screenshots of a 3x3 in landscape.
- **P [2.8]** a hint line under Add and Trim, "Tap a picture to crop it. Press and hold to move it.", while nothing is
  selected; the cell bar's note ends "Press and hold a picture to move it."; the pan hint stays as it was.

**M8. Version 1.1 review repairs (review round 1, findings 5 and 6, 2026-12-18).** Written before code; started 10:14
(clock). Role `phone`. Rules: `.tmp/RUN/v11-repair-common.md`; findings in the review's `### 5.` and `### 6.`.

- **F5 a shown handle with no range.** A handle showed on a picture 16 dp deep, but the drag's floor keeps 24 dp (or 10%),
  so a picture between those got a visible, active handle that trims nothing (a row of one 400x1000 and three 1800x1000
  at a 312 dp fit: the first picture 21.5 dp wide). Fix: **a handle shows only when it can move**: its trim is above 0
  (it can untrim), or the drag's floor at this zoom (`TrimDrag.floorLimit` with the same screen share the drag will get)
  lies above its trim. One computation for both. A handle that the screen floor blocks is counted in `dropped`, so the
  "Zoom in to reach the handles of small pictures" hint shows and zooming in does reach it; a handle that has no range at
  any zoom (an untrimmed edge of a picture already at its 10% floor from the other side) is left out and not counted.
  Test `HandleRangeTest` (JVM): every shown handle in the reviewer's row trims when dragged inward; the hidden one is
  counted and appears, with range, at 2x zoom.
- **F6 exclusion spent off screen.** `HandlePlacement.exclusions` spent 48 dp a handle in cell order, off-screen handles
  included. Fix: only handles whose target overlaps the viewport and lies within the edge zone count, nearest the edge
  first (seam handles after end and crop handles at an equal distance), and each strip is clipped to the viewport and
  charged by its clipped height. `EdgeExclusions` passes the viewport's size. Test `ExclusionBudgetTest` (JVM): the
  reviewer's zoomed, panned 3x3; the visible bottom-left handle gets a strip.
- `node scripts/check-task.mjs T07 --device --on phone` passes.

**M9. Version 1.2 (DC-02), part 1: cut, then confirm (JN-9; `architecture.md` §1 JN-9 and the v1.2 notes on JN-6 and
JN-8, §12.1 "Cut, then confirm", §12.3).** Written 2026-12-18 before any code. Role `phone3`. Brief:
`.tmp/RUN/v12-wave2.md` "T07 ... part 1". `feature/join/src/**` only; no change to `core/join`. Part 2 (the Preview
button, the loupe on the join handles) comes after T13 lands.

- **The pending cut** (new file `Cut.kt`, pure): `PendingCut(cellId, cell, edge, kind, base, trim, anchor, lengthDp)`:
  the edge's trim as committed (`base`) and after the cut (`trim`), `amount = trim - base`; `anchor` is the handle's point
  on the edge as it stands, in canvas px of the committed layout (so it survives rotation, zoom and pan); `kind` and
  `lengthDp` say how to draw it. `CutDrag(committed, cell, edge, layout, keepCanvasPx, startTrim)`: the drag in canvas px
  of the committed layout through T03's `trimForDrag` (the existing trim path), clamped to `[base, floor]` where the floor
  is v1.1's (`TrimDrag.floorLimit`, 10% or 24 dp at the drag's start; never below a re-drag's start), and rebased at both
  ends as `TrimDrag` is, so a reversal answers at once. `PendingCut.applyTo(doc)`: the committed doc with that one trim set
  (what `trimForDrag` returns for that amount; asserted equal to a v1.1 `TrimDrag` of the same delta). `CutGeometry`
  (pure): the source-to-canvas scale of the cell on the edge's axis (dst over src of the committed layout, the scale
  `trimForDrag` uses); `shade` (the cell's dst from the edge inward by amount x scale, canvas px); `handle` (the pending
  handle on screen: the cut line at the anchor's height, `INSET_DP` inside); `buttons` (the X and checkmark pair's top-left
  in viewport px: centred over the handle, above it, below when it would pass the top, moved sideways and kept inside the
  viewport); `focus` (for part 2's loupe: the point of the cut line level with the finger).
- **The view model holds it** (`JoinViewModel.cut`, `cutDrag`; not in `history`, so it survives rotation and is gone after
  process death): `beginCut`, `dragCut(totalDelta)`, `endCut` (nothing pending when the amount is 0), the drag's cancel
  (a second finger or a system cancel: back to the cut as it was before this drag, none for a first drag), `applyCut` (one
  `commit`, one history step; dropped instead if the committed trim no longer equals `base`), `dropCut` (X, Back, Undo:
  Undo drops the cut only, it does not also undo the step before). `locked` (a `derivedStateOf`, so the screen does not
  recompose per finger move): true while a cut is pending or being dragged.
- **While locked** the actions that change the join or leave the screen are refused in the view model and disabled on
  screen: layout, grid mode, gap, colour, border, Add, Trim empty space, the cell bar (Replace, Remove, Swap, Reset crop,
  Done), reorder, fill drag, taps on cells and empty slots, Redo, Reset, Next (and Preview, part 2: `canPreview`). Undo and
  Back stay enabled and drop the cut. Pinch and pan of the view stay (they change nothing). Handles: only the pending one is
  drawn and hit (`shownHandles` returns it alone: one list for both, as R1).
- **The canvas** draws the committed layout during the drag (no cell moves or resizes; `Display` loses the v1.1 live
  layout and `liveToStart`'s frame), the pending part shaded black at 55% alpha from the cell's edge to the cut line, the
  handle on the cut line under the finger (in every mode, since the layout no longer reflows). The "N px" label shows the
  cut's amount during the drag. On lift, an X ("Cancel cut", `BenchIcons.Close`) and a checkmark ("Apply cut",
  `BenchIcons.Check`) at 48 dp, 16 dp apart, above the handle, in the overlay; T13's accept and drop icons replace these
  in part 2 when they land. Tags `join.cut.cancel`, `join.cut.apply`. The checkmark keeps the zoom across its commit (the
  v1.1 rule for a trim made zoomed in, now taken at the checkmark).
- **Show rule** (v1.1 F5, "a handle shows only when it can move"): under JN-9 a drag never untrims, so a trimmed edge no
  longer has range by being trimmed; a handle shows when the floor at this zoom lies above its trim. One at its floor is
  left out (counted for the zoom hint when a closer zoom gives room).
- **Part 2 seam:** `JoinViewModel.cutFinger` (viewport px of the finger during a cut drag), `CutGeometry.focus`, the line
  kind from the cut's edge, and `canPreview`; the overlay marks where the loupe goes, the top bar where Preview goes.

Acceptance (M9):

- JVM `CutTest` (architecture.md §12.3 JN-9): a drag changes no cell rectangle (`display` and `layoutOf(shown)` equal the
  committed layout through the drag) and changes nothing in `history`; lift leaves a pending cut; the checkmark gives the
  same doc as a v1.1 `TrimDrag` of that amount, as one step; X, Back and Undo leave the doc and history unchanged; the
  disabled controls (every guarded action is a no-op while pending, and the flags the screen reads say so); dragging back
  to the edge leaves nothing pending; a drag never goes outward of the edge as it stands nor past the floor; a re-drag of
  the pending cut starts from it, and a second finger on it returns it to where it was; `buttons` placement (default,
  left edge, right edge, top, a small viewport); the shade and the pending handle.
- JVM: `HandleRangeTest`, `JoinResetTest` updated for the new rule (same intent: a shown handle can move; Reset during a
  gesture), every other existing test unchanged and passing.
- Device `JoinCutTest.cutThenConfirm` (ruled cards; one case for the brief's list): during a held drag the cells' screen
  rectangles equal those before it and the pending part is darker on screen than before, the rest unchanged; after lift the
  X and the checkmark are on screen above the handle; X leaves the doc and history unchanged; a second cut and the
  checkmark: the doc equals the v1.1 trim of that amount, the export closes up (the band gone, the canvas narrower, the
  pictures touching); Undo gives the untrimmed join. Planted fault (§12.3): the checkmark trims the opposite edge.
- Device `JoinTrimTest`, `JoinEndHandleTest` (and `resetThenUndo`'s trim) now drag, then tap the checkmark; their
  intent and assertions otherwise kept.
- `node scripts/check-task.mjs T07 --device --on phone3` passes. Screenshots on phone3, portrait and landscape: a held
  drag with its shade (held pointer through `device.mjs input`), the X and checkmark after lift, near an edge and the top.
  Gesture cases: short, slow, reversed (back to the edge: nothing pending), from the edge.

**M10. Version 1.2 (DC-02), part 2: Preview and the loupe (ED-10, ED-11).** Written 2026-12-18 before code, after T13's
M9 (`4bf904e`; its host API in `plans/T13-ui-common.md` "Version 1.2 (M9) ... for their hosts"). Role `phone3`. Brief:
`.tmp/RUN/v12-wave3.md` "T07 part 2".

- **Preview (ED-10).** `JoinViewModel.previewOpen` (view model only: a rotation keeps it open at fit, process death forgets
  it), `openPreview`, `closePreview`, `joinEditDoc()` = `EditDoc.unedited(SourceRef.Join(committed, layoutOf(committed)))`
  (what JN-5 hands the editor; cached per committed doc; never the pending cut). `canPreview` (from M9) also needs a
  laid-out canvas. A Preview button (`BenchIcons.Preview`, `pb_preview`, tag `join.preview`) in the top bar; the page is
  T13's `PreviewPage(joinEditDoc(), imaging, preview = null)` (a join has no single screen preview; the page loads and
  releases its own). The top bar's layout on a phone in portrait: looked at, decided, logged.
- **The loupe (ED-11)** on every trim handle while it is dragged (`vm.cutDrag != null`): drawn in the viewport's draw
  phase after the join, `drawLoupe(loupe, finger = vm.cutFinger, focus = CutGeometry.focus(...), line = Vertical for LEFT
  and RIGHT, Horizontal for TOP and BOTTOM)`; the scene is the canvas as drawn without the screen's chrome (background
  and pictures, no handles, labels, selection or buttons); the detail lambda draws the sharper region and then the shade,
  so the shade shows over the detail too. Detail: `rememberLoupeDetail(imaging)`, `request(joinEditDoc(), OUTPUT,
  focus in canvas px, screen px per canvas px, loupe, hostScale)` on each move, `hostScale` = the cell's preview px per
  canvas px (`min(1, previewSide / source long side) / CutGeometry.scale`), so nothing is asked when the preview is sharp
  enough; `clear()` on the lift and on a cancel.
- **The pending handle on the line it cuts** (brief item 3): in M9 the pending pill sat `INSET_DP` (6 dp, 16 px on the
  phone) inside the part that stays, so the pill and the shade's edge did not line up. Decision: the pending handle's
  centre is on the cut line (no inset); the committed handles keep their inset (they sit on a picture's edge, by its
  border or seam). The drag's delta is unchanged (the cut follows the finger's travel).
- **Icons**: the X and checkmark use `BenchIcons.Drop` and `BenchIcons.Accept` with `pb_cancel_cut` and `pb_apply_cut`.

Acceptance (M10):

- JVM: `CutTest` updated (the pending handle on the line); `PreviewStateTest` (new): Preview off while a cut is pending,
  the panel is open or Apply measures; open and close leave doc and history unchanged; `joinEditDoc` is the committed
  join's source with identity geometry, never the pending cut; `CutGeometry.focusInCanvas` (the loupe's focus in canvas
  px) and the loupe line kind.
- Device, merged: `JoinLayoutExportTest` also opens Preview after Next: the page shows the joined picture (each card's
  colour at its centre, the background in the column gap and the border, the fit computed from the page's size) and Back
  (the key) closes it with the doc and history unchanged; `JoinCutTest`'s held drag also reads the loupe: up and left of
  the finger, its light line at the loupe's centre, the unshaded picture just left of it and the shaded part just right
  (the cut line at its centre), gone after the lift. Planted faults: Preview showing the source of the first cell instead
  of the join; the loupe's focus off by its line's width.
- `node scripts/check-task.mjs T07 --device --on phone3` passes. Screenshots, portrait and landscape: the top bar with
  Preview, the preview page, a held drag with the loupe (near the left edge and near the top too).

M10 follow-up (2026-12-18, after T13's `39d60e3`; `JoinViewModel.kt` not touched, by the coordinator's instruction):
- **Prime the loupe's scene** (`primeLoupe(loupe, scene)`, PF-3): `CutLoupeScene` calls it from the viewport's draw phase
  while no cut is dragged, with its own scene lambda, once every committed picture's preview has loaded (so the programs for
  the pictures' bitmaps are the ones compiled); nothing after the first call.
- **`ColourRow(enabled = !locked)`** replaces the alpha dimming (the view model's refusal stays).
- **Timing:** a bench `JoinLoupeBench` (androidTest, skipped without `pb.bench`, so check-task does not run it): the
  shader cache files emptied, the ruled scene, a 1 s held seam drag, every frame's FrameMetrics; run before and after the
  prime through `device.mjs instrument`; the numbers go in Progress. Acceptance: check-task with `--device` passes.

**M11. Version 1.2 review repairs** (2026-12-18, `status: in-progress`). Review round 1 of v1.2
(`review-7.out`, triage `triage-7.md`), findings 1, 2, 6, 9, 12 (JoinCanvas), 3 (join loupe) and 13 (join loupe case).
Rules: `.tmp/RUN/v12-repair-common.md`. Role `phone4`. Each finding: a test that fails on the code as it was, then the fix.

- **1 (JN-9, JN-6): a Fill grid's cut keeps exactly the unshaded part.** In a Fill grid the shade starts at the visible
  edge of the cell's fill window, but the checkmark trimmed the source edge and the window re-centred. Fix (in
  `feature/join`, no change to `core/join`): for a Fill grid, `PendingCut.applyTo` computes the new trims and fill offset
  from the window: the unshaded window U; a trimmed rectangle T that holds U, has its cut edge on the cut line (the shaded
  part and the margin past it gone), and spends the picture's other hidden margins so that the grid's cell aspect (T03's
  geometric mean) becomes U's; then the fill offset that puts the window on U. Where the margins are not enough, the
  window is the largest that fits inside U, flush with the cut line. Fit and Tight: the plain trim (already exact). The
  drag in Fill is also capped at the window (amount at most the window's extent less the floor's keep), so the shade
  never passes the cell.
- **2 (JN-9): no pick commits under a pending cut.** `opening` while Add or Replace opens its pictures: `beginCut`
  refuses; the pick's commit is refused while a cut is pending. JVM, with a suspended opener.
- **6 (ED-11): the join loupe's focus stays in the cut's cell**: `CutGeometry.focus` and `focusInCanvas` clamp the
  coordinate along the edge to the cell's picture rectangle.
- **9 (JN-9): the release position updates the cut** (`GestureController.end` applies the End's position first).
- **12 (PF-3): no allocation per frame** in the loupe's scene and detail paths and the cut label (a cached Paint and text).
- **3 (ED-10, ED-7)**: the join loupe draws its detail through T13's `LoupeDetail.draw`; it uses whatever T13's repair
  gives (done last).
- **13**: a device case that fails when the loupe's sharper detail never reaches the screen: a picture large enough that
  the detail is asked for, read at the loupe's centre.

Acceptance (M11): the new JVM tests fail on the old code and pass; `node scripts/check-task.mjs T07 --device --on phone4`
passes; the new device case fails once with `LoupeDetail.draw` skipped in the join (planted), then passes.

**M13. Version 1.3 (DC-04): the X and the checkmark off the picture (JN-9 v1.3 note, `architecture.md` §13.1), then
Home (ED-13).** Written 2026-12-18 before any code. Role `phone3`. Rules: `.tmp/RUN/v13-common.md`.

Part 1, the X and the checkmark:
- **Always reserved strips.** `JoinViewport` becomes an area (a Box on the viewport's backdrop colour) holding the
  `ZoomableViewport` padded by a strip at the top and one at the end (`CUT_STRIP_DP`, starting value 48 dp: the buttons'
  touch target; with the viewport's own 24 dp fit margin the free space above and right of the picture at fit is 72 dp,
  more than §13.1's 56). The strips are outside the viewport, which clips the picture, so the picture never enters them
  at any zoom or pan, and nothing moves when a cut starts (they are there with or without one).
- **Plain glyphs.** `IconButton` (48 dp target, no container, no shadow, no ring) around a 28 dp `Icon`: `BenchIcons.Drop`
  tinted red, `BenchIcons.Accept` tinted green, by theme (light backdrop E4E4E4: red C62828, green 2E7D32; dark backdrop
  0C0C0C: red EF5350, green 66BB6A; every pair above 4:1 contrast against its backdrop, computed). Tags and TalkBack
  labels kept (`join.cut.cancel`, `join.cut.apply`, `pb_cancel_cut`, `pb_apply_cut`).
- **Placement** (pure, `CutButtonPlacement.place`): a vertical cut line (LEFT or RIGHT edge): X then checkmark side by
  side in the top strip, centred on the line's x, clamped inside the area; a horizontal line (TOP or BOTTOM): X over the
  checkmark in the right strip, centred on the line's y, clamped. In area px; the line from the pending handle
  (`CutGeometry.handle`, on the line) plus the viewport's offset in the area. The handles do not move.
- **Checks.** JVM `CutButtonPlacementTest` (vertical, horizontal, near both ends of each axis, landscape, an area
  narrower than the pair, a sweep that never overlaps the viewport); `CutTest`'s old `buttons` case removed with
  `CutGeometry.buttons`. Device: `JoinCutTest.cutThenConfirm` extended (no new case): on the row's seam the pair lies above
  every picture's top, side by side, X first, centred on the line; then a column of the same two cards, a held drag on the
  seam (cell 0 BOTTOM): the pair at the right of every picture, X above, centred on the line; neither overlaps a picture;
  the cells' screen rectangles equal before, during and after the drag, in both. Planted fault: the pair drawn by the v1.2
  rule (above the handle, inside the viewport).

Part 2, Home (after T13's `BenchIcons.Home`): a Home button right of Reset in the top bar (`BenchIcons.Home`,
`R.string.pb_home`, tag `join.home`), `JoinScreen(..., onBack, onHome: () -> Unit = {}, modifier)`; enabled when
`!vm.locked` and no gesture holds the screen (as Next and Reset); it calls `onHome` only (the question is T10's).

Acceptance (M13): the JVM cases pass; `node scripts/check-task.mjs T07 --device --on phone3` passes; the extended device
case seen to fail once on the planted fault; screenshots on phone3 of a pending cut on a vertical and a horizontal seam,
portrait and landscape, light and dark, opened and described.

**M13 addendum (orchestrator's follow-up after `f874875`, 2026-12-18).** Written before code. Role `phone3`.
- **The pair next to the picture.** In M13 the pair sat at the area's far edge (p-vert: y 378 against the picture's top at
  737; p-horiz: x 1017 against its right at 757). Now `CutButtonPlacement.place` also takes the joined picture's screen
  rectangle clipped to the viewport (area px; null when none of it shows) and a gap (`CUT_PICTURE_GAP_DP`, starting value
  8 dp): a vertical line puts the targets' bottom that gap above the picture's top, a horizontal one their left that gap
  right of its right; clamped so they never overlap the picture and never leave the area. When the picture reaches the
  strip (or its top or right edge is off the viewport, so the clipped rectangle's edge is the viewport's), the pair falls
  into the strip as in M13. Along the line: centred on it and clamped, as in M13. The strips stay.
- **Checks.** JVM `CutButtonPlacementTest`: the picture well inside the area (the pair 8 dp off its edge), filling it up to
  the strip (the pair in the strip), zoomed with the edge off screen (the strip), no picture shown, and the M13 sweep that
  never overlaps. Device `JoinCutTest.cutThenConfirm`: the targets' near edge within 12 dp of the picture's edge (above
  for the row's seam, right for the column's), seen to fail once on the M13 placement before the change.
- **The portrait title.** "2 pict..." looks broken. Decision: the title shows only when "N pictures" fits whole in its slot
  (measured with the bar's text style); otherwise the slot stays empty. TalkBack still hears "Join N pictures" either way.

**M14. Version 1.3 review repairs (findings 4, 5, 6 of `triage-10.md`).** Written 2026-12-18 before any code. Role
`phone2`. Rules: `.tmp/RUN/v13-repair-common.md`. Each finding first reproduced by a case that fails on the code as it is.
- **4, the move hint outlives its timer.** Its clearing coroutine ran in the viewport's composition scope, so leaving the
  screen within 2.5 s cancelled it and the retained view model kept `showHint` true. Repair: the timer moves into the view
  model (`flashMoveHint`, `viewModelScope`), so leaving the screen cannot cancel it; `beginCut` clears the hint; the screen
  draws it only while no cut holds the screen (`showHint && !locked`).
- **5, RTL.** The area's strip used `padding(end)` and the buttons a direction-aware `offset` with physical coordinates
  (as do the edge exclusions inside the viewport). Repair: the join's area (viewport, strips, buttons, exclusions) is laid
  out LTR whatever the screen's direction: the picture has no reading direction, and the placement maths is physical.
- **6, PL-1, the join's top bar at 320 dp or a large font.** Six 48 dp icon buttons leave 24 dp for Next at 320 dp. Seven
  48 dp targets cannot fit 312 dp at all, so the bar adapts by measurement: when the labelled Next (Material's text button,
  as now) does not fit beside six 48 dp icons, Next becomes a compact text button (its label measured, 4 dp padding, at
  least 48 dp) and the icon buttons share what is left, down to a 40 dp floor; below that Next is an arrow icon labelled
  "Next" for TalkBack. At the normal 411 dp the bar is as before.
- **Checks.** Device, one new class `JoinRepairTest` (two cases, the host gains `JoinHostProbe` switches: away, RTL,
  width, font scale): `hintNeverOutlivesItsTimerAndRtlCut` (the hint gone after leaving within 2.5 s and coming back; gone
  as soon as a cut starts; then in RTL the viewport's strip at the physical right and the pair placed as in LTR for a
  row's and a column's seam) and `topBarFitsNarrowWidths` (320 dp, 411 dp at font scale 1.3, normal width: every target
  inside the bar, at least 40 dp, Next at least 48 dp with its label whole or labelled for TalkBack; at the normal width
  the same sizes as the old code). JVM: `HintTimerTest` (the hint clears after its time with no screen; a cut clears it),
  `TopBarFitTest` (the pure rule).

## 6. Validation and acceptance

- `node scripts/check-task.mjs T07` exits 0 (compile and JVM tests).
- `node scripts/check-task.mjs T07 --device` exits 0 on the phone AVD (it takes the shared emulator's lease).

**JVM unit tests** (fast, outside the case count):

- `GestureArbiterTest`: `tapUnderSlopIsTap`, `shortDragUnderSlopIsTap`, `slowDragBeforeTimeoutIsPan`, `holdThenMoveIsReorder`, `handleWinsInsideTarget`, `nearestHandleWinsWhenTargetsOverlap`, `secondFingerCancelsHandleDragAndReverts`, `secondFingerCancelsReorder`, `liftAfterCancelThenOneFingerStartsFresh`, `startOnBackgroundIsPanOrDeselect`, `startAtScreenEdgeIsNotAHandleDragUnlessOnHandle`, `fillDragOnlyInsideSelectedFillCell`.
- `DragToTrimTest`: `trimFollowsTotalDelta`, `reversalReducesTrim`, `limitReachedThenReversedRespondsAtOnce`, `trimNeverBelowZero`.
- `JoinReducerTest`: each action and its undo; layout switch on count change; remove disabled at 2; add disabled at 9; replace keeps the place and resets trims.
- `JoinWordsTest` (added before review): `emptySpacePanelSaysWhatAPersonSees` (J-5), `aMessageIsShownOnce` (J-4);
  `JoinReducerTest.layoutWithEmptySlotsStartsTight` (J-3).
- `HandlePlacementTest`: one handle per cell per seam side for every layout and grid mode (tight mode with several cells on one side of a horizontal seam); handles hidden below 64 dp.

**Device cases** (instrumented, phone AVD; budget per §6 of `architecture.md`, at most three per commitment across all plans; this task's share is given). Every case uses generated pictures from `testing` (`TestPictures.colourCard`, `ruledCard`, `withMargins`, `Fixtures.large12MpJpeg()`, served through `FixtureUris`), the debug host's real `Services` with a `FakePicturePicker` (T00 §4.6.7), and reads pixels: of the screen through Compose's `captureToImage`, or of the exported file through the real `imaging.export(EditDoc.unedited(SourceRef.Join(doc, layout(doc))), ExportRequest.Quality(OutputFormat.PNG))`, decoded with `SavedFiles.decode`.

| Case | Commitment | Does and reads | Planted fault that must make it fail once |
|---|---|---|---|
| `JoinLayoutExportTest.coloredCardsExportInTheirRectangles` | JN-1, JN-3, JN-4 (1 of 3, with T04's `JoinSourceTest`) | Four cards of unlike shapes. Through the UI: checks the chooser shows exactly `layoutsFor(4)`; picks 2x2, mode fit, gap 40, a background colour, border on; Next; exports the received `JoinDoc`; probes each card's colour at its rectangle's centre, the background colour in the gap and the border, and the canvas size against `layout()` | The gap slider's value is ignored (gap always 0) |
| `JoinArrangeTest.dragAndTapSwapReorder` | JN-2 (1 of 2) | Long-press and drag card 1 onto card 3; then tap card 2, Swap, tap card 4; screen colour probes at each cell's centre show the new order; undo twice restores the first order | The drop handler ignores the target and drops at the end |
| `JoinArrangeTest.addRemoveReplace` | JN-2 (2 of 2) | `FakePicturePicker` queued with one card for Add and one for Replace (its `requests` record the `maxItems` asked): Add appends it; Remove on cell 2 removes it; Replace on cell 1 puts the queued card in place 1; screen probes after each | Replace appends instead of replacing in place |
| `JoinTrimTest.seamHandleTrimsFacingEdgeOnly` | JN-6 (1 of 2) | Row of two `TestPictures.ruledCard`s, each with a ruled band (a distinct colour, 40 px) along every edge. Drags the left card's handle on the seam inward by more than 40 canvas px; exports: the left card's right band is gone, its left, top and bottom bands and the right card's bands are intact, and the canvas width shrank by the trim (no gap appeared). Then starts a second drag, adds a second finger mid-drag, and checks the trim reverted to the committed value | The handle trims the right card instead of the left |
| `JoinTrimTest.cellFourEdgeCrop` | JN-6 (2 of 2) | Tap a cell, drag each of its four crop handles inward; export shows all four ruled bands of that card gone and the other card unchanged | The bottom handle writes the top trim |
| `JoinEmptySpaceTest.previewApplyUndo` | JN-7 (1 of 1) | Row of three cards made with `TestPictures.withMargins` (white margins of known thickness on seam-facing edges, a noisy near-white band of `noiseAmplitude` inside the tolerance on one, outside it on another), and a margin on an outer edge (must be left). Opens the panel: screen probe finds the hatch colour over each expected band and not over the outer margin; Apply to all; export shows the inner margins removed to the pixel and the outer one kept; undo; export shows them back | Apply does not push a history entry (undo restores nothing) |
| `JoinCapTest.noticeAndExportDimensions` | PF-2 (1 of 3, with T08's `SavePanelCapTest`; PF-1's memory as a side reading, not one of PF-1's cases) | Nine generated 12 MP cards (`Fixtures.large12MpJpeg()`, 4000 x 3000) in 3x3 fill (about 108 MP natural, above `Limits.PIXEL_CAP`; if the cap moves, the card size is derived from `Limits` with `Fixtures.largeJpeg(size)` so the canvas stays at least 1.5 times over). Reads the notice text on screen and compares its two sizes with `layout(doc).natural` and `.canvas`; exports and checks the file's dimensions equal the canvas. While the nine are on screen, the native heap (`NativeHeapProbe`) is under the bound in §10 | The notice prints the natural size twice |

If the 12 MP export in `JoinCapTest` runs the emulator out of memory, that is a T04 finding (PF-1) reported with the numbers, not a reason to shrink the case.

**What must be seen** (screenshots opened by the executor, written in Progress): the join screen at phone portrait and landscape and on a wide window, in light and dark; a seam handle mid-drag; a lifted cell over a target; swap mode; the cell crop; the empty-space preview; the cap notice.

**Human checks:** how the gestures feel under a real finger (the long-press delay, handle reach on small cells, a reorder in a 3x3 on a phone); whether the hatched band preview reads clearly on light and dark pictures; whether the preview is sharp enough to trim by eye at fit zoom on 50 MP photos (the phone, operator's checklist); the empty-space preview on public-domain screenshots (the inspection named in `architecture.md` §6).

## 7. Idempotence and recovery

- Every check is re-runnable. Device cases create their pictures in the test's own cache and remove any exported file and MediaStore row they made.
- The debug host and the test APK install under the module's own package; reinstalling is harmless. Do not uninstall another package.
- Scratch in `.tmp/T07/`; deleting it loses only screenshots.
- A half-done change in `feature/join/src` affects no sibling (D-09); `check-task.mjs T07` is the way back to green.
- Never `connectedAndroidTest` or `connectedCheck` (`AGENTS.md` §3, "Devices and adb"): device cases run only through `check-task.mjs T07 --device`.
- Building a large test picture pixel by pixel is slow on the emulator (about 13 s for 50 MP, `AGENTS.md` §3): `JoinCapTest` uses `Fixtures.large12MpJpeg()`, which `testing` builds once per device and copies into the test's cache.

## 8. Progress

- [x] M1 Gesture arbitration on one surface (2026-12-17). `GestureArbiter` (pure) + one `pointerInput` in the viewport's
  overlay (`JoinCanvas.kt`); `GestureArbiterTest` 12/12. Tried on phone3 through the debug host (screenshots in
  `.tmp/T07/m1/`): a long press then a drag of cell 1 onto cell 4 moved it to place 4 and the ones between shifted
  (`reorder.png`); a seam handle dragged left 158 screen px trimmed the left picture's right edge, label "199 px" over the
  dark (active) pill mid-drag, the layout closed up and refit at release (`seam-mid.png`, `seam-after.png`); a 60 ms press
  selected a cell: outline, four crop handles, cell bar (`select.png`); a crop handle 40 px from the left screen edge
  dragged inward trimmed the left edge and the activity stayed open (`edge-crop.png`). `input tap` did nothing: see
  Surprises.
- [x] M2 State, reducer and history (2026-12-17). `JoinReducer` (pure), `JoinViewModel` (history as `StateFlow`, a proposal
  outside it, commit on finger up / slider release / button); `JoinReducerTest` 10/10, `DragToTrimTest` 5/5,
  `HandlePlacementTest` 4/4. `check-task T07`: JVM 31/31, CHECK PASS.
- [x] M3 The screen (2026-12-17). Device cases `JoinLayoutExportTest`, `JoinArrangeTest` (2), `JoinTrimTest` (2),
  `JoinCapTest` pass (see M5). Looked at on phone3 (screenshots in `.tmp/T07/look/`, opened): 5 pictures in 2x3 fill,
  portrait, light (`p5-portrait.png`: the empty sixth slot is background with a "+", the selected-cell outline); 9 in 3x3,
  landscape, dark (`p9-land-dark.png`: tools beside the picture, every seam handled); 2 in a row, portrait, dark
  (`p2-dark.png`); swap mode (`swap.png`: handles hidden, "Tap the picture to swap with" and Cancel); a lifted cell
  mid-reorder (`lift.png`: 90% size with a shadow over the outlined target, a pale placeholder where it was); the cap
  notice under a 3x3 of 12 MP cards, landscape (`cap-land.png`: "This join is 12,000 x 9,000 (108 MP). It will be saved at
  9,237 x 6,927 ..."). Also `m1/*.png`. A trim made while zoomed in keeps the zoom across its commit (checked in
  `JoinTrimTest`, 1.109 kept; 0.876 = fit with the keeping disabled).
- [x] M4 Trim empty space (2026-12-17). `JoinEmptySpaceTest` passes. Looked at: `look/panel.png` (hatched strips on the
  three inner margins, none on the outer white margin or the too-noisy one, "Found 3 bands on 2 seams."),
  `look/panel-seam.png` (a tapped seam drawn as a dark line, "This seam" enabled).
- [x] M5 Acceptance (2026-12-17). Final `node scripts/check-task.mjs T07 --device --on phone3`: JVM 31/31, device 7/7,
  CHECK PASS (57 s). Each device case seen to fail on its planted fault, all seven planted at once in one run, then
  restored from copies (`grep PLANT` finds nothing):
  `JoinLayoutExportTest`: "the gap set on the slider expected:<40> but was:<0>" (gap ignored);
  `dragAndTapSwapReorder`: "after the drag of card 1 onto place 3: place 2: ffffff00, expected ffff0000" (drop at the end);
  `addRemoveReplace`: "timed out waiting for: the replacement's preview" (Replace appended, place 1 never changed);
  `seamHandleTrimsFacingEdgeOnly`: "the left card's right edge is trimmed ...: Trim(0, 0, 0, 0)" (the right card trimmed);
  `cellFourEdgeCrop`: "the TOP crop trimmed more than the 40 px band: Trim(left=70, top=13, right=58, bottom=0)" (bottom
  writes top); `previewApplyUndo`: "undo restores the doc before Apply" failed with the trims still in (no history entry);
  `noticeAndExportDimensions`: the notice text did not match (natural printed twice). Memory side reading: native heap
  with nine 12 MP previews on screen 104 to 115 MB above the start (bound 200 MB).

- [x] **Fixes before review (2026-12-17)**, from `.tmp/design/pre-review-fixes.md` (J-1 to J-7). Each new or changed
  check was seen to fail once with the fix taken out (planted copies, restored from `.tmp/T07/fix/orig/` and
  `.tmp/T04/f1/`; `grep PLANTED` finds nothing in `feature/join/src` or `imaging/src`):
  - **J-1, Replace asks for one picture.** No change: the screen already asks `rememberLauncher(1)` for Replace (the
    device case `addRemoveReplace` asserts the picker was asked for `[5, 1]`), and `ui/common` maps 1 to the
    single-picture `PickVisualMedia`. Seen on phone3 with the host's real picker (`pb.picker=system`): tap a cell,
    Replace; the system picker's own log line read `PhotopickerConfiguration(... action=android.provider.action.PICK_IMAGES,
    callingPackage=...feature.join.test, ... selectionLimit=1 ...)` (`sys-replace.png`; phone3's library is empty, so a
    pick itself was not tried). No check added (the behaviour was already checked).
  - **J-2, Done shows the check icon.** `CellBar`: `BenchIcons.Close` -> `BenchIcons.Check`. Look only: `sys-selected.png`
    shows the tick over "Done" beside Replace, Remove, Swap, Reset crop.
  - **J-3, a layout with empty slots starts tight.** `JoinReducer.defaultMode(grid, n)` (tight when fill would leave
    empty slots, else fill), used by `JoinStart.fromUris`; `JoinReducer.modeAfter(before, after)` applied by
    `setLayout`, `add` and `remove` (through `fitGrid(doc, before)`): a change of grid or count that opens empty slots
    gives tight, one that fills them turns a tight back to fill, anything else keeps the user's mode. Nothing touches
    the mode when a doc is loaded, so a restored session keeps its saved mode. Check: `JoinReducerTest.
    layoutWithEmptySlotsStartsTight` (JVM; also asserts a 7-picture 3x3 fill doc keeps fill through every action that
    does not change grid or count). Failed with `defaultMode` planted as always fill ("5 pictures in 2 x 3 expected:<TIGHT>
    but was:<FILL>") and, separately, with `modeAfter` planted as a no-op ("expected:<TIGHT> but was:<FILL>").
  - **J-4, a message shows once.** `MessageSlot` (new, pure): `say` bumps an id, the screen's effect `take`s the
    message, which empties the slot; replaces `message`/`messageId` in the ViewModel. Check: `JoinWordsTest.
    aMessageIsShownOnce` (JVM). Failed with `take` planted to read without emptying ("expected null, but was:<Layout
    changed to 2 x 3 for 5 pictures>"). Seen on phone3: Add on four pictures showed "Layout changed to 2 x 3 for 5
    pictures" (`j4-after-add.png`); after the host's Recreate (screen composed again over the same ViewModel, as when
    coming back from the editor) no message (`j4-after-recreate.png`).
  - **J-5, Trim empty space in plain words.** Summary "Blank margins found at 2 joins." / "No blank margins found at
    sensitivity 12."; the slider "Sensitivity 12"; "Tap a join to trim only that one." / "One join chosen."; the button
    "This join"; one line "Only margins between pictures are trimmed, not the outer edges."; the progress "Measuring
    margin 2 of 5"; "Looking for blank margins..."; "No blank margins left to trim after a closer look.". Checks:
    `JoinWordsTest.emptySpacePanelSaysWhatAPersonSees` (JVM), and the device case `JoinEmptySpaceTest.previewApplyUndo`
    now asserts the new summary. The JVM case failed with the old words planted ("expected:<[Blank margins found at 2
    join]s.> but was:<[Found 3 bands on 2 seam]s.>"). Seen: `panel.png`.
  - **J-6, Add at nine says why.** `JoinReducer.addLimitNote` ("9 pictures is the most"), shown under the Add row while
    Add is disabled. Check: `JoinReducerTest.addDisabledAtNine` extended (JVM); failed with the note planted as null
    ("expected:<9 pictures is the most> but was:<null>"). Seen: `p9-add-note.png` (after scrolling the controls).
  - **J-7, the join screen and the save sheet print the same size.** The join screen's notice already prints
    `layout.natural` and `layout.canvas`; the save sheet's numbers are `imaging.plan`'s, fixed by T04 F-1. Check:
    the device case `JoinCapTest.noticeAndExportDimensions` now adds a 40 px gap with a border to the nine 12 MP cards
    and asserts the notice equals `Formats.capNotice(plan.uncapped, plan.size)` of `imaging.plan(EditDoc.unedited(
    SourceRef.Join(doc, layout(doc))))`. With T04's old formula planted it failed: "the save sheet's notice says what
    the join screen says expected:<This join is 12,[160 x 9,160 (111] MP)...> but was:<This join is 12,[212 x 9,212
    (112] MP)...>"; with F-1 it passes ("natural 12160x9160, saved 9208x6946; notice matches imaging.plan").
  - Looked at on phone3 (`.tmp/T07/fix/`, all opened): 2, 5, 7 and 9 pictures in portrait and landscape
    (`p<n>-<orientation>.png`). 5 (2x3) and 7 (3x3) start in Tight with no blank cell: 3 + 2 rows and 3 + 2 + 2 rows,
    every picture uncropped, the Tight chip lit; 2 (a row) and 9 (3x3) start as before (row; Fill). In landscape the
    tools sit beside the picture; at nine the Add row and its note are below the fold of the scrolling controls in both
    orientations (seen after a scroll).
  - Final: `node scripts/check-task.mjs T07 --device --on phone3`: "feature/join: JVM 34/34 passed", "feature/join:
    device 7/7 passed", "CHECK PASS T07" (62 s).

Failed repairs: none. (Two device-harness faults were found and fixed in the checks, not the product: the cap scene built
its 12 MP file on the main thread through UiAutomation's shell and hung the run, and the waits did not idle the Compose
test rule, so the host's LaunchedEffect never ran; see Surprises.)

### Repairs after review round 1 (2026-12-18, `.tmp/design/review-repairs.md`)

- [x] **R6, fill mode trims a margin nobody can see (JN-7).** Test: `HiddenMarginTest` (JVM, new): a 2x2 fill join whose
  first picture is 400x100 grey noise with a white margin from x = 300; the layout's `src` for that cell ends at or before
  x = 300 (asserted as a precondition). `aMarginOutsideTheFillWindowIsNotOfferedNorApplied` asserts no RIGHT band for
  cell 0, the "No blank margins found" summary and an untouched trim after refine + `JoinReducer.applyBands`.
  Failing on the code as it stood: `java.lang.AssertionError: a band no one can see is offered: [FoundBand(cell=0,
  edge=RIGHT, coarse=100, factor=1.0, sourcePx=100)]` (HiddenMarginTest.kt:46). Passing after:
  `<testcase name="aMarginOutsideTheFillWindowIsNotOfferedNorApplied" ... time="0.006"/>`. A guard,
  `aPartlyVisibleMarginStaysAsItWas` (margin from x = 200, which the window reaches into), passed before and after: the
  band is offered whole (200 px) and applied whole. Change: `EmptySpaceFinder.detect` drops a band whose source strip
  (`FoundBand.sourceStrip`) does not intersect the cell's `CellPlacement.src` (the same test `drawBands` uses for the
  hatch, in source px), so count, summary, hatch and Apply all go by the same list. In fit and tight modes, and rows and
  columns, `src` is the whole trimmed source and nothing changes; JN-7's device scene is a row. File:
  `feature/join/src/main/kotlin/.../EmptySpace.kt`.
- [x] **R7, Next while "Apply" is still measuring (JN-5, JN-7).** Chosen: Next is disabled and does nothing while the
  refinement runs (the simpler of the two). The other actions that change the join are already out of reach while the
  panel is open (undo and redo disabled, the main controls and handles replaced by the panel, canvas taps choose a seam).
  Test: `ApplyThenNextTest.nextWaitsForTheTrim` (JVM, new; `Dispatchers.setMain(UnconfinedTestDispatcher())`, a real
  `JoinViewModel` over a `GridImaging` fake whose `loadRegionPixels` waits on a barrier): a 1x2 row with a 100 px white
  right margin on the first picture; open the panel, Apply to all, Next before the barrier opens. Failing on the code as
  it stood (with Next first routed through a new `vm.next` that did exactly what the screen did, `onNext(history.value.
  present)`): `java.lang.AssertionError: Next handed over a join while Apply was measuring: trims [[Trim(left=0, top=0,
  right=0, bottom=0), Trim(left=0, top=0, right=0, bottom=0)]]` (ApplyThenNextTest.kt:56). Passing after:
  `<testcase name="nextWaitsForTheTrim" ... time="0.25"/>`; after the barrier the commit has `trim.right = 100` and Next
  then hands over that committed join. Change: `JoinViewModel.applying` (state, set before the refinement's launch,
  cleared in its `finally` and in `closePanel`), `JoinViewModel.next(onNext)` returns at once while applying; the screen's
  Next button calls `vm.next` and is `enabled = !vm.applying`. Files: `JoinViewModel.kt`, `JoinScreen.kt`. Test support:
  `feature/join/src/test/.../TestPictures.kt` (noise pictures, strip crop, `GridImaging`, `testServices`).
- Check: `node scripts/check-task.mjs T07`: "feature/join: JVM 37/37 passed", "CHECK PASS T07" (6 s). Not run by me:
  the module's device cases (the orchestrator's, no emulator role in this call). Not looked at on a device: Next's
  disabled look during "Measuring margin k of n".
- Failed repairs this round: none.

### Version 1.1 (DC-01), M6 (2026-12-18)

- [x] M6 written into §5 before code, then built. Files: `Handles.kt` (`HandleKind.END`, `outerEdges`, `exclusions`),
  `JoinCanvas.kt` (`EdgeExclusions` now edge strips from `HandlePlacement.exclusions`, window edges from the overlay's
  root coordinates, zone from `WindowInsets.systemGestures`), `JoinViewModel.kt` (`reset`, `canReset`), `JoinScreen.kt`
  (Reset in the top bar, `JoinTags.RESET_ALL`); tests `EndHandlesTest` (10, new), `JoinResetTest` (4, new),
  `HandlePlacementTest` (the seam count counts SEAM handles), device `JoinEndHandleTest` (3, new).
- `node scripts/check-task.mjs T07 --device --on phone3`: "feature/join: JVM 51/51 passed", "feature/join: device 10/10
  passed", "CHECK PASS T07" (99 s). Report lines: "JN-8: the row's right end handle trimmed the last card's right edge by
  91 px; only that band left the export; canvas 1200 -> 1109"; "JN-8: the column's bottom end handle trimmed the last
  card's bottom edge by 90 px; ... canvas 800 -> 710"; "JN/ED-9: after a trim, a swap and a remove, Reset showed the four
  cards in their first order (one step); Undo showed the edited three".
- **Planted faults** (copies in `.tmp/T07/v11/orig/`, restored, `grep PLANTED` finds nothing):
  - an end handle trims the opposite edge of its picture (`GestureController.start`): `rowRightEndTrimsOnlyThatEdge`
    "the right card's right edge is trimmed by more than its 40 px band: Trim(left=0, top=0, right=0, bottom=0)",
    `columnBottomEndTrimsOnlyThatEdge` "the lower card's bottom edge is trimmed ...: Trim(0, 0, 0, 0)", `resetThenUndo`
    "the trim went in"; device 0/3.
  - Reset as `replacePresent(first)` (no step): `JoinResetTest#resetGivesTheFirstJoinAndUndoTakesItBack` failed (JVM
    50/51, so check-task skipped the device run); with that JVM file moved aside for one run, `resetThenUndo` failed:
    "one step expected:<4> but was:<3>".
  - outer edges by index arithmetic (`index % cols`, `index / cols`): `EndHandlesTest#anEdgeFacingAnEmptySlotIsNotAnEnd`
    failed (the 7-in-3x3 tight rows 3, 2, 2).
- **Looked at on phone3** (`.tmp/T07/v11/`, all opened), the cards scene: `row3-portrait.png` and `row3-landscape.png`
  (six pills: the first picture's left end, four seam handles, the last picture's right end; Reset greyed beside Undo and
  Redo); `col3-portrait.png` and `col3-landscape.png` (top end of the first, bottom end of the last, four seam handles;
  after a layout change Reset is enabled); `grid9-portrait.png` and `grid9-landscape.png` (3x3 fill: 36 handles, four
  pills in every cell, 12 of them end handles); `after-reset.png` (Reset on the column brought the row back, Reset
  greyed again, Undo enabled).
- **Gesture cases** on the row's left end handle (screen px, `device.mjs input`): short (a 6 px, 150 ms swipe) was a tap
  and selected the picture, whose four crop handles replaced its end handle (`g-short.png`); slow (65 px over 1.7 s)
  trimmed its left edge and the row closed up (`g-slow.png`); reversed (out 155 px, back 100) left the smaller trim
  (`g-reversed.png`); from the edge (x = 6 at the handle's height, outside its 24 dp target) moved nothing and the host
  stayed open (`g-edge.png`). The same swipe at a height with no handle (y = 1150) took the system back and closed the
  host (`g-edge-outside.png`): injected swipes reach the back gesture here, so the strip at the handle's height is what
  held it off.
- Failed repairs (M6): none.

### Version 1.1 fixes and polish, M7 (2026-12-18, 09:25 to 09:40 by the clock)

- [x] **R1 [1.1] handles on small pictures.** Reproduced first on `phone` with the old code and a new host scene
  `pb.scene=tall` (three 1080 x 2000 cards), Column: no handle at all (`.tmp/T07/v11fix/shots/before-col3.png`). The
  report's "dragging where they would be still trims" was **not reproduced**: two slow drags at the hidden top end and first
  seam changed nothing (`before-col3-dragtop.png`, `before-col3-dragseam.png`); in the code the draw and the hit test
  already used the same `HandlePlacement.place` call. Now they share one function by construction (`shownHandles`).
  Test `SmallPicturesTest` (new, 4 cases). Failing on the code as it stood: `aColumnOfThreeShowsItsEndAndSeamHandlesOnAPhone`
  "the column's two ends expected:<[(0, TOP), (2, BOTTOM)]> but was:<[]>", `inLandscapeToo` "expected:<2> but was:<0>".
  Passing after. Files: `Handles.kt` (rule, `dropped`, `pillLengthDp`, `JoinHandle.lengthPx`), `JoinCanvas.kt`
  (`shownHandles`, `handlesOn`, pills drawn at their length), `JoinViewModel.kt` (`handlesDropped`), `JoinScreen.kt`
  (the zoom hint, `JoinTags.ZOOM_HINT`). Updated for the new rule: `HandlePlacementTest.handlesHiddenWithoutRoom` (was
  `handlesHiddenBelow64dp`), `EndHandlesTest.endHandlesHideOnShortSides` (300 -> 100 px).
- [x] **R2 [1.8] the end trim's floor.** `TrimDrag` keeps max(10% of the side, the px that make 24 dp on screen at the
  drag's start); `GestureController.start` passes the screen share. Test `TrimFloorTest` (new, 3 cases). Failing on the
  code as it stood: "kept 1 px of the 1080" and (guard) "expected:<1070> but was:<1079>". Passing after.
  `DragToTrimTest.limitReachedThenReversedRespondsAtOnce` moved from 1199 to 1080 (the floor). Seen on `phone`: the
  column's bottom end dragged 930 px up stopped with the last picture about 33 dp tall, both its handles on it, on the
  canvas (`after-col3-bottomfloor.png`).
- [x] **R3 [1.2] the layout family.** `JoinReducer.fitGrid` with `family`. Test `JoinReducerTest.countChangeKeepsTheFamily`
  (new). Failing on the code as it stood: "a column of 3 less one is a column of 2 expected:<JoinGrid(rows=2, cols=1)>
  but was:<JoinGrid(rows=1, cols=2)>". `removeDisabledAtTwo`'s last line moved from Row of 3 to 2 x 2 (a grid stays a
  grid). Seen on `phone`: Remove in the column of three gave a column of two, no message (`after-col-remove.png`).
- [x] **P [3.3] at the edge**, **P 3x3**, **P [2.8] the hint.** Before (old code, opened): `before-grid4.png` (pills
  12 dp in, over the content), `before-grid9-land.png` (36 pills of 28 dp, four per cell nearly meeting). After:
  `after-grid4.png` (pills against their edges, the two of a seam either side of the seam line), `after2-grid9-land.png`
  (the same 36, about 19 dp long on 77 dp cells, the middle of every cell clear), `after-col3.png` and
  `after2-col3-land.png` (the column of three: top end, four seam, bottom end, portrait and landscape),
  `after2-row3-land.png`; the hint line "Tap a picture to crop it. Press and hold to move it." under Add in all of them,
  and the cell bar's note in `after-col3-short.png`. No device case pinned the old look.
- [x] Gesture cases on the column's handles (`phone`): short (6 px, 150 ms on the top end) selected the picture and its
  four crop handles, top and bottom included (`after-col3-short.png`); slow (60 px over 1.7 s) trimmed its top
  (`after-col3-slowtop.png`); reversed (down 270 px and back 100 on the bottom end) left the smaller untrim
  (`after-col3-reversed.png`); from the edge (x = 30 at the 2x2's left end handle) took the handle and trimmed, the host
  stayed open (`after2-grid4-edge.png`).
- [x] `node scripts/check-task.mjs T07 --device --on phone`: "feature/join: JVM 59/59 passed", "feature/join: device 10/10
  passed", "CHECK PASS T07" (84 s).
- Failed repairs (M7): none.

### Version 1.1 review repairs, M8 (2026-12-18, 10:14 to 10:25 by the clock)

- [x] **F5 shown handle with no range.** Test `HandleRangeTest` (new, 3 cases), failing on the code as it stood:
  `everyShownHandleCanTrim...` "selected null: JoinHandle(kind=SEAM, cell=0, edge=RIGHT, ...) is shown but cannot trim"
  (the reviewer's row at a 312 dp fit, density 2.625: the first picture 21.5 dp wide); `aTrimmedEdgeStaysShown...`
  "expected:<[LEFT]> but was:<[RIGHT, LEFT]>"; `aHandleWithNoRangeAtAnyZoom...` "left end with no range: [...END, cell=0,
  edge=LEFT...]". Passing after. Files: `Handles.kt` (`keepCanvasPx`, `range`, the show rule in `candidates`),
  `JoinCanvas.kt` (`GestureController.start` takes the floor's share from `keepCanvasPx`). Updated for the new rule:
  `TrimFloorTest.theFloorAlsoKeepsWhatTheScreenShows` (after the drag to the floor the right handle is left out and
  counted, and is back at 2x; it asserted LEFT and RIGHT shown), `HandlePlacementTest.handlesHiddenWithoutRoom` (the
  sliver's left edge, under its 10% floor, is neither shown nor counted: dropped 3, was ">= 4"; at 40 dp RIGHT shows, LEFT
  not). Seen on `phone` with a new host scene `pb.scene=narrow` (one 300x1000 and three 1800x1000 cards), Row: portrait
  `.tmp/T07/m8/narrow-row.png` (first picture about 19 dp wide, no handle on it, "Zoom in to reach the handles of small
  pictures" shown); a slow drag from where its left handle was (`narrow-drag.png`) left it as it was (the stroke fell
  inside the second picture's left seam target, 22 dp away, which trimmed that picture: the nearest-target rule as
  before); landscape `narrow-land-row.png` (first picture about 27 dp: both handles, no hint), a slow drag from x = 78 on
  its left handle at the screen's left edge trimmed it to the floor and the host stayed open (`narrow-land-trim.png`).
- [x] **F6 exclusion spent off screen.** Test `ExclusionBudgetTest` (new, 2 cases), failing on the code as it stood:
  `aVisibleHandleAtTheEdgeIsExcludedBeforeOffScreenOnes` "the visible bottom-left handle at Vec2(x=6.0, y=305.0) has a
  strip: [RectD(left=0.0, top=-59.0, ...), RectD(left=0.0, top=-138.0, ...), ...]" (the reviewer's zoomed, panned 3x3);
  `nearestTheEdgeFirst` AssertionError. Passing after. Files: `Handles.kt` (`exclusions` takes the viewport, counts
  handles whose target overlaps it, nearest the edge first, clips and charges each strip by its visible height),
  `JoinCanvas.kt` (`EdgeExclusions` passes the viewport's size). The old run also made a strip of negative width for an
  off-screen handle past the right edge (left 378, right 360); gone with the same filter.
- [x] `node scripts/check-task.mjs T07 --device --on phone`: "feature/join: JVM 64/64 passed", "feature/join: device 10/10
  passed", "CHECK PASS T07" (82 s). Lease released.
- Not verified: that the system's back gesture is actually kept off the visible handle in the reviewer's zoomed and panned
  3x3 (scripted input has one pointer, so the pinch to that zoom was not made); the strips are checked on the JVM only.
- Failed repairs (M8): none.

### Version 1.2 (DC-02), M9 part 1 (2026-12-18)

- [x] M9 written into §5 before code (2026-12-18).
- [x] Built. Files: `Cut.kt` (new: `PendingCut`, `CutDrag`, `CutGeometry`, `withTrim`, `inward`), `JoinViewModel.kt` (`cut`,
  `cutDrag`, `cutFinger`, `locked`, `cutWaiting`, `beginCut`/`dragCut`/`endCut`/`applyCut`/`dropCut`, `back`, `canUndo`,
  `canRedo`, `canNext`, `canPreview`, `beginFill`; every join-changing action refused while locked; `trimDrag` and the
  live-layout `Display` gone), `JoinCanvas.kt` (the controller drives the cut; the shade; only the pending handle drawn and
  hit; `CutButtons`; `applyCut` keeps the zoom; taps and reorder off while locked), `JoinScreen.kt` (`BackHandler`, Back,
  Undo, Redo, Reset, Next, every control disabled while locked; tags `join.cut.cancel` / `join.cut.apply`), `Handles.kt`
  (show rule: no untrim range), `Drags.kt` (KDoc only). Tests: `CutTest` (new, 9), device `JoinCutTest` (new, 1); updated
  `HandleRangeTest`, `JoinResetTest`, `HandlePlacementTest.handlesHiddenWithoutRoom`,
  `TrimFloorTest.theFloorAlsoKeepsWhatTheScreenShows` (the v1.1 untrim rule), device `JoinTrimTest` (both cases) and
  `JoinEndHandleTest` (the three) now drag, then tap the checkmark (`JoinHost.applyCut`, a real touch on the node).
- [x] `node scripts/check-task.mjs T07 --device --on phone3` (final code): "feature/join: JVM 73/73 passed",
  "feature/join: device 11/11 passed", "CHECK PASS T07" (95 s). Report lines: "JN-9: during a held drag of 121 px the two
  cells kept their screen rectangles and the part to cut went from ff808080 to ff3a3a3a; after the lift X at (344, 682) and
  the checkmark at (512, 682), above the handle at (428, 813)"; "JN-9: the X left the doc and history unchanged; a cut of
  91 px and the checkmark gave the trim of that amount, canvas 1200 -> 1109, the left card's right band gone from the
  export; Undo gave the untrimmed join". The v1.1 cases report as before (91 px trims, canvas 1200 -> 1109, 800 -> 709).
- [x] **Planted faults** (copies in `.tmp/T07/v12/orig/`, restored; `grep PLANTED feature/join/src` finds nothing):
  - the checkmark trims the opposite edge (§12.3's fault, in `GestureController.applyCut`): device 5/11; `cutThenConfirm`
    "the checkmark gives the trim of that amount on that edge expected:<...Trim(left=0, top=0, right=91, ...)> but
    was:<...Trim(left=91, top=0, right=0, ...)>", and every v1.1 trim case failed with the opposite edge trimmed.
  - the layout closes up during the drag (`display` drawing the cut applied): JVM `CutTest#aDragChangesNoCellAndNothing
    InTheHistory` failed (so check-task skipped the device run); with `CutTest` moved aside for one run, `cutThenConfirm`
    "cell 0 on screen during the held drag: RectD(left=63.0, top=654.0, right=540.0, bottom=972.0), now RectD(left=63.0,
    top=636.17, right=486.51, bottom=989.83)".
  - no shade drawn: `cutThenConfirm` "the part to cut is darker: ff808080 -> ff808080".
- [x] **Looked at on phone3** (`.tmp/T07/v12/`, all opened), the ruled scene: `p-start.png` (row of two, six handles);
  `p-held.png` (held pointer, `device.mjs input path` with a 8 s dwell and a `shot` during it: the left card kept its size
  and place, black shade from the seam to the handle under the finger, label "181 px", every other handle gone, Add, Trim
  empty space, layouts, gap, border and colours dimmed, Undo live, Redo, Reset and Next off); `p-lifted.png` (X light and
  checkmark dark, side by side above the handle, overlapping the picture's top band, inside the viewport); `p-applied.png`
  (the checkmark: band gone, the row closed up and refit, Reset enabled); `col.png`, `g-top.png` (a column's top end
  handle 78 px under the viewport's top: the pair went below the handle); `l-start.png`, `l-held.png`, `l-lifted.png`
  (landscape, tools beside: the same shade, label and pair). Not looked at: dark theme.
- [x] **Gesture cases** (`device.mjs input`, screen px): short (6 px, 150 ms on the left end handle) was a tap and selected
  the picture, four crop handles (`g-short.png`); slow (the top crop handle 80 px over 1.7 s): shade at the top, the cell bar
  (Replace, Remove, Swap, Reset crop, Done) dimmed (`g-slow.png`), then the X: the picture as it was, still selected
  (`g-x.png`); reversed (the right end handle in 150 px and back past its edge): nothing pending, no buttons, the doc
  unchanged (`g-reversed.png`); from the edge (x = 30 at the left end handle's height): the handle took it, the host stayed
  open, the pair moved right to stay inside (`g-edge.png`); then a system back swipe from the right edge dropped the cut and
  the host stayed (`g-sysback.png`); a pending cut survived the host's Recreate (`g-recreate.png`).
- Failed repairs (M9): none.

### Version 1.2 (DC-02), M10 part 2 (2026-12-18)

- [x] M10 written into §5 before code. Built: `Cut.kt` (the pending handle centred on its cut line; `isVertical`,
  `focusInCanvas`, `hostScale`), `JoinViewModel.kt` (`previewOpen`, `openPreview`, `closePreview`, `joinEditDoc`,
  `canPreview` also needs a laid-out canvas, `beginCut` refused while Preview is open, `lastLoupeCentre` for tests),
  `JoinCanvas.kt` (`CutLoupeScene`: the loupe in the viewport's draw phase, scene and detail lambdas made once;
  `drawJoinPictures`, `drawCutShade` factored out of `drawJoin`; detail requested on each move, cleared on the lift and a
  cancel; the X and checkmark on `BenchIcons.Drop` / `Accept` with `pb_cancel_cut` / `pb_apply_cut`), `JoinScreen.kt`
  (Preview button `join.preview` beside Next, `PreviewPage` while `previewOpen`, title "N pictures"). Tests: `CutTest`
  (the handle on the line, focus in canvas px, host scale), `PreviewStateTest` (new, 2); device `JoinCutTest` (the loupe
  during the held drag and gone after) and `JoinLayoutExportTest` (Preview after Next) extended.
- [x] `node scripts/check-task.mjs T07 --device --on phone3` (final code): "feature/join: JVM 75/75 passed",
  "feature/join: device 11/11 passed", "CHECK PASS T07" (99 s). Report lines: "ED-11: the loupe at (261, 331) up and left
  of the finger at (428, 498): ff808080 | ffffffff | ff3a3a3a across its line; gone after the lift"; "ED-10: the join's
  Preview at fit (0.429 screen px per px) showed the four cards in their places, the gap and the border in ff808080"; JN-9
  now "X at (360, 682) and the checkmark at (528, 682), above the handle at (444, 813)" (the handle 16 px right of part 1's,
  on the line).
- [x] **Planted faults** (copies in `.tmp/T07/v12/orig10/`, restored; `grep PLANTED feature/join/src` finds nothing), one
  run, device 9/11: Preview of the first cell's source instead of the join: `coloredCardsExportInTheirRectangles`
  "Preview: card 1 at its centre: ffff0000, expected ff00ff00"; the loupe's focus off by its line's dark width
  (`loupe.lineEdgePx`): `cutThenConfirm` "left of the loupe's line: the picture that stays: ff3a3a3a, expected ff808080".
- [x] **Looked at on phone3** (`.tmp/T07/v12/`, opened): `pv-bar.png` (portrait top bar with the eye: the old title cut to
  "Join 4 pictur..."; after the change "2 pictures" whole, `lp-held.png`); `pv-page.png` (the first Preview of this package:
  Android's "Viewing full screen" note over the page, dimming it to half, see Surprises), `pv-page2.png` (the page at fit,
  four cards centred on black, close button top end); `lp-held.png` (held seam drag: the loupe up and left of the finger,
  grey | white line | shade, the pill on the shade's edge, the eye greyed); `lp-lifted.png` (after the lift: pill on the
  edge, X and checkmark above); `lp-left.png` (the left end handle: the loupe moved to the right of the finger);
  `lp-top.png` (a column's top end handle: the loupe below the finger, a horizontal line on the cut's edge);
  `lp-land.png` (landscape seam drag, the loupe up and left, kept inside the viewport); `pv-land.png` (landscape page at
  fit); `pv-land-back.png` (a back swipe from the page's edge only brought the system bars back; see Surprises).
- Not looked at: the dark theme; the loupe's sharper detail on a large picture (the ruled cards are 600 x 400, so the
  preview is full resolution and `hostScale` asks for nothing: the detail path compiled and was called, never drawn
  anything visible).
- Failed repairs (M10): none.
- [x] **M10 follow-up** (after T13's `39d60e3`; `JoinViewModel.kt` not touched). `CutLoupeScene.prime` calls
  `primeLoupe(loupe, scene)` once, while no cut is dragged and once every preview is loaded; `ColourRow(enabled = on)`
  replaces the alpha dimming. New `JoinLoupeBench` (androidTest, skipped without `pb.bench`; FrameMetrics over a 1 s held
  seam drag, ruled scene, `pb.drags=2` for a second drag in the same process). Runs on phone3 through
  `device.mjs instrument`:
  - before the prime, worst frame during the drag: 154, 36, 23, 33 and 36 ms in five runs. Only the first run was cold;
    no shader cache file exists in the package's `code_cache` (0 cleared), so the warmth carries between processes outside
    the app, probably on the emulator's host GPU.
  - after the prime: 34, 24 and 35 ms in three runs. The cold first run could not be reproduced, so the prime's effect on
    the loupe is **not shown** on this emulator (no long loupe frame either way once warm).
  - **the long frame is after the lift**: the first frame after the X and checkmark appear took 251, 265, 198, 222 and
    199 ms before the prime and 219, 223 and 219 ms after. It is first-time only: the second lift in the same process took
    52 ms. Keeping the pair composed (parked far off screen) from the start did not help (202 and 218 ms; second lift 30
    and 35 ms), so it is not their composition; likely the GPU's first draw of the pair (two shadowed filled icon buttons).
    The experiment was reverted. Not fixed: reported.
- [x] `node scripts/check-task.mjs T07 --device --on phone3`: "feature/join: JVM 75/75 passed", device 11 passed and the
  bench skipped by its assumption (QUALIFY), "CHECK PASS T07" (101 s).

### Version 1.2 review repairs, M11 (2026-12-18, 19:10 to 19:41 by the clock)

- [x] M11 written into §5 before code. Built: `Cut.kt` (`FillCut`: a Fill grid's cut sets trims and fill offset from the
  window; `FillCut.dragLimit` caps a Fill drag at the window less the floor's keep; `CutGeometry.focus` and `focusInCanvas`
  clamp along the edge to the cut's picture), `JoinViewModel.kt` (`opening` while a pick opens: `beginCut` refuses; a pick
  landing under a pending cut is refused with "Apply or cancel the cut first"; `onPickedWith` takes the opener;
  `display` cached per layout; `lastLoupeCentre` from two volatile doubles), `JoinCanvas.kt` (the End's position applied
  before `endCut`; the loupe scene, shade, pictures and label drawn from the new `SceneFrame.kt` and a cached Paint and
  `CutLabelText`; stranger S2: the label on the side of the handle away from the loupe; S3: X near-black and checkmark
  deep blue, white icons and a 2 dp white ring, in either theme), `JoinScreen.kt` (S1: the hint line says "Apply or drop
  the cut (Undo or Back also drops it)." while a cut is pending). Tests: new `CutReviewTest` (5), `SceneFrameTest` (2);
  `CutTest`'s Fill row of the v1.1-equality case moved to Tight; device `JoinCutTest#theLoupeShowsItsSharperCopy` (new
  `lines` scene and `pb.detail=marked` host renderer).
- [x] **Failing first** (on the code as it was: originals in `.tmp/T07/m11/orig/`, VM guards switched off), JVM 75/80:
  1 `aFillCutKeepsExactlyTheUnshadedPart` "the cut line stays the window's right edge: RectD(left=321.0, ..., right=1479.0)
  for RectD(left=405.5, ..., right=1394.5)" (the reviewer's numbers); its sibling `aFillDragStopsInsideTheWindow` "at most
  90% of the 1189 px window: 1800"; 2 `aSlowPickNeverCommitsUnderACut` "no cut while Replace opens"; 6
  `theLoupeFocusStaysInTheCutCell` "expected:<420.0> but was:<100000.0>"; 9 `aLiftBackAtTheEdgeLeavesNothingPending`
  "expected null, but was:<PendingCut(... trim=71 ...)>". 12: `SceneFrameTest.aDragFrameAllocatesNothing` measures the
  old path in the same run (more than 100,000 bytes per 10,000 frames) and the new one (under 2,048). After the fixes JVM
  82/82.
- [x] **13, failing once**: planted `if (false) detail.draw(...)` in `CutLoupeScene`: "the loupe shows the sharper copy:
  ... ffffffff just left of its line after 5184 ms ...: expected ffff00ff"; restored: "ffff00ff ... after 92 ms". A first
  try that read resolution (1-px checks, then 2-px lines) could not tell the two copies apart on screen (the coarse copy
  aliases), so the host's renderer marks its regions instead (Surprises).
- [x] `node scripts/check-task.mjs T07 --device --on phone4`: "feature/join: JVM 82/82 passed", "device 12/13 passed" and
  the bench skipped by its assumption, "CHECK PASS T07" (105 s).
- [x] **Looked at on phone4** (`.tmp/T07/m11/`, opened): `fill-pending.png` / `fill-applied.png` (2x2 Fill, the top-left
  card's right seam cut: after the checkmark its magenta, green and brown squares are gone and nothing new shows at its
  left; its top and bottom red frame bands went too, the grid's aspect limit below); `clamp-held.png` (a held drag down into
  the lower-left card: the loupe shows the cut cell's bottom corner, not the other card); `dark-held.png` (dark theme row:
  "117 px" below the handle, the loupe above, clear); `dark-wait.png` (the X near-black and the checkmark blue, white rings,
  the new hint line); `land-held.png`, `land-wait.png` (landscape, the same); `lines.png` (the detail case's scene).
- Not verified: the Fill rule on a real photo pair from Files (the stranger's steps) on the phone; S3 on very light pictures
  in a screenshot (reasoned: the dark fills read on light, the white ring on dark); allocation in the parts of `drawJoin`
  this repair left (below).
- Failed repairs (M11): none.

### Reserve repair after the confirmation round, M12 (2026-12-18, 19:54 to 20:05): stopped, a limit

- Regressions (a) and (b) of `review-8.out`. Measured (`.tmp/T07/m12/measure.txt`): with only the cut edge trimmed (at
  the cut line) the grid's new cell aspect makes the cut picture's window longer than its unshaded part along the cut, by
  98.0 px in (a) (2000x1000 + three 1000x1000, 200 px off the right) and 44.2 px in (b) (1200x4000 + three 1500x3000,
  200 px off the bottom). A fill offset only moves that window, so hidden pixels must show at the far edge whatever it is.
  (a)'s rule (no trim but the cut edge) and JN-9's (no hidden pixel) cannot both hold inside `feature/join`; by the brief,
  stopped, `Cut.kt` left as committed (`65e78e8`), no code changed. Needs: the Fill cell aspect not following a cut
  (§11's `cellAspect` note), a `core/join` and model change.
- D-39 figures, M11 rule: four 1000x1000, 500 px off the right: the window keeps 594.5 of the unshaded 1000 px height,
  40.5% lost (the reviewer's figure); the host's 2x2 (1200x800, 600x900, 800x800, 1000x500), 200 px off the first card's
  right: 709.7 of 800, 11.3% lost; (a): 0.8%; (b): 0.0% across, but its far edge moves 1.45 px (rounding).
- `node scripts/check-task.mjs T07 --device --on phone4`: JVM 82/82, device 12/13 and the bench skipped, CHECK PASS T07.

### Version 1.3 (DC-04), M13 (2026-12-18)

- [x] M13 written into §5 before code. Built: `Cut.kt` (`CutButtonPlacement.place`, pure; `CutGeometry.buttons` gone),
  `JoinCanvas.kt` (`JoinViewport` is an area on the backdrop holding the viewport padded by `CUT_STRIP_DP` at the top and
  end; `CutButtons` composed in the area, outside the viewport: two `IconButton`s, 48 dp, 28 dp glyphs, red Drop and green
  Accept by theme; the controller hoisted out of the overlay), `JoinViewModel.kt` (`canHome`, `home`), `JoinScreen.kt`
  (`onHome: () -> Unit = {}` after `onBack`, before `modifier`; Home right of Reset, `BenchIcons.Home`, `pb_home`, tag
  `join.home`). Tests: `CutButtonPlacementTest` (new, 5), `JoinHomeTest` (new, 1), `CutTest`'s buttons case removed; device
  `JoinCutTest.cutThenConfirm` extended (vertical and horizontal seams), `JoinTrimTest.seamHandleTrimsFacingEdgeOnly`
  updated (made stale by the smaller fit: Surprises).
- [x] `node scripts/check-task.mjs T07 --device --on phone3` (final code): "feature/join: JVM 87/87 passed", "feature/join:
  device 12/13 passed" and the bench skipped by its assumption, "CHECK PASS T07" (107 s). Report lines: "JN-9: ... after
  the lift X at (321, 378) and the checkmark at (468, 378), above the picture's top at 738, centred on the line at x 394";
  "JN-9 (v1.3): on the column's seam X at (1017, 719) above the checkmark at (1017, 866), right of the picture's right at
  756, centred on the line at y 792; the cells unmoved before, during and after the drag".
- [x] **Planted faults** (copies in `.tmp/T07/v13/orig/`, restored with `cmp` equal; `grep PLANTED feature/join/src` finds
  nothing): the pair drawn by the v1.2 rule (above the handle, inside the viewport) in `CutButtons`: `cutThenConfirm`
  "X is above the picture's top at 738.0: Rect.fromLTRB(258.0, 687.0, 384.0, 813.0)"; `canHome` ignoring the cut:
  `JoinHomeTest` failed at line 51 ("off during the drag").
- [x] **Looked at on phone3** (`.tmp/T07/v13/`, all opened), the ruled scene: `p-start.png` (portrait light: the row at fit
  ends at x 892 with backdrop to its right and above; Home right of Reset; the title cut to "2 pict..."); `p-vert.png` (a
  pending seam cut: a plain red X and green checkmark side by side in the top strip, centred on the line at x about 396,
  about 360 px above the picture; the picture where it was; Home, Reset, Next and Preview greyed); `p-col.png` (column at
  fit, centred in the viewport, so 63 px left of the screen's centre); `p-horiz.png` (its seam cut: X over the checkmark at
  the far right, centred on the line); `l-start.png`, `l-vert.png`, `l-col.png`, `l-horiz.png` (landscape dark, tools
  beside: the lighter red and green read on the near-black backdrop; the vertical pair above the picture, the horizontal
  pair at the right of the viewport beside the side panel; the column is smaller than before, height-limited).
- [x] **Gesture cases** (landscape dark, `device.mjs input`): slow (each cut above, 0.8 to 1 s); reversed (the row's right
  end handle in 147 px and back 70: the shade came back to the smaller cut, the pair above the picture on its line,
  `g-rev-right.png`); from the edge (x = 40 on the left end handle: it took the stroke, the host stayed open, the pair
  centred on the line at x 183, `g-edge-left.png`); short: no change of code on the press path (a tap still selects, run by
  `JoinTrimTest.cellFourEdgeCrop` and `JoinArrangeTest`). The top and right end handles are inside the picture, at least
  the viewport's 24 dp margin from either strip, so no button can cover or be mistaken for one (and while a cut waits only
  its own handle shows).
- Failed repairs (M13): none.
- [x] **M13 addendum** (orchestrator's follow-up after `f874875`). `Cut.kt`: `CutButtonPlacement.place` takes the picture's
  clipped screen rectangle and a pad (8 dp, `CUT_PICTURE_GAP_DP`); `JoinCanvas.kt` passes the drawn canvas mapped to the
  screen and clipped to the viewport; `JoinScreen.kt`: the title is measured (`rememberTextMeasurer`) and shown only when
  it fits whole, under `clearAndSetSemantics { contentDescription = "Join N pictures" }`, tag `join.title`. Tests:
  `CutButtonPlacementTest` +4 (picture well inside, reaching the strip, zoomed with the edge off screen and none shown, a
  no-overlap sweep with pictures); `JoinCutTest.cutThenConfirm` now also asserts each target within 12 dp of the picture's
  edge. **Failing first**, on the M13 code: "X is within 12 dp above the picture's top at 738.0: Rect.fromLTRB(258.0,
  315.0, 384.0, 441.0)". A JVM case I wrote with the wrong size (`s + 30` leaves room for the pair) failed and was resized
  to `s + 10`; the code was right.
- [x] `node scripts/check-task.mjs T07 --device --on phone3`: "JVM 91/91 passed", "device 12/13 passed" (the bench skipped),
  "CHECK PASS T07" (107 s). Report lines: "X at (321, 654) and the checkmark at (468, 654), above the picture's top at 738"
  (targets' bottom 717, 21 px = 8 dp off); "on the column's seam X at (840, 719) above the checkmark at (840, 866), right of
  the picture's right at 756" (targets' left 777).
- [x] **Looked at on phone3** (`.tmp/T07/v13b/`, opened): `p-vert.png` (portrait light: the red X and green checkmark side by
  side just above the row's top edge, centred on the cut line; the title slot empty, Back then Undo); `p-horiz.png` (the
  column: X over the checkmark just right of its right edge, centred on the line); `l-vert.png`, `l-horiz.png` (landscape
  dark: the same, next to the picture; the title "2 pictures" whole).

### Version 1.3 review repairs, M14 (2026-12-18 to 19)

- [x] M14 written into §5 before code. Built: `JoinViewModel.kt` (`flashMoveHint` with its timer in `viewModelScope`,
  `MOVE_HINT_MS`, `showHint` set only here, cleared by `beginCut`), `JoinCanvas.kt` (the composition-scope timer and
  `GestureController.onHint` gone; the area under `LocalLayoutDirection provides Ltr`), `JoinScreen.kt` (the hint drawn only
  while `!locked`; the top bar measured through the new pure `TopBarFit.kt`). Tests: JVM `HintTimerTest` (2),
  `TopBarFitTest` (5); device `JoinRepairTest` (2 cases); the host gains `JoinHostProbe.away`, `rtl`, `widthDp`,
  `fontScale` (and `pb.rtl`, `pb.width`, `pb.fontScale` extras for screenshots).
- [x] **Failing first**, the new device cases on the code as it stood (`.tmp/T07/m14-fail2.txt`, `m14-fail4.txt`):
  4: "the move hint is still there after leaving the screen and coming back 3865 ms later (showHint true)"; "the move hint
  shows while the cut is made (837 ms after the hint)" and "... over the X and checkmark" (in that run the flag left over
  from the first step was still true, so these two do not show the in-timer case on its own). 5: "the viewport in RTL is at
  Rect.fromLTRB(126.0, 441.0, 1080.0, 1311.0), in LTR at Rect.fromLTRB(0.0, 441.0, 954.0, 1311.0) (the strip moved)"; "RTL
  row: X ... is not left of the checkmark"; "the pair 676.0..655.0 is not centred on the line at x 540.9"; "RTL column: X
  Rect.fromLTRB(177.0, 656.0, 303.0, 782.0) is not just right of the picture's right at 882.0". 6: "320 dp: join.next is
  23.6 dp wide; 320 dp: Next's label does not fit: 0 px of 77 px in a 62 px button, 4 lines". At 411 dp and at 411 dp with
  font 1.3 the old bar passed (Next 57.9 and 64.4 dp, labels whole): only 320 dp failed on the join.
- [x] **Passing** (`.tmp/T07/m14-pass1.txt`): "JN-9 hint (M14): after leaving and coming back 3883 ms later shown false;
  during a cut made at once shown false, while it waits shown false (867 ms after the hint)"; "JN-9 RTL (M14): the viewport
  where it is in LTR (Rect.fromLTRB(0.0, 441.0, 954.0, 1311.0)); row: X at (341, 654), checkmark at (488, 654), line at x
  415; column: X at (840, 719), checkmark at (840, 866), right of the picture's right at 756"; "PL-1 join top bar (M14):
  411 dp: buttons at 8.4/113.5/161.5/209.5/257.5/305.5/349.3 dp, Next 57.9 dp wide (label 29.3 dp); 320 dp: buttons at
  6.1/50.7/94.5/138.3/182.1/225.9/267.8 dp, Next 48.0 dp wide (label 29.3 dp); 411 dp at font 1.3: buttons at
  8.4/107.0/155.0/203.0/251.0/299.0/342.9 dp, Next 64.4 dp wide (label 40.0 dp)": at 411 dp, with and without 1.3, every
  position equals the old code's.
- [x] `node scripts/check-task.mjs T07 --device --on phone2`: "feature/join: JVM 98/98 passed", "feature/join: device
  14/15 passed" and the bench skipped by its assumption (QUALIFY), "CHECK PASS T07".
- [x] **Looked at on phone2** (`.tmp/T07/m14/`, all opened): `p-320.png` (320 dp: Back, Undo, Redo, Reset, Home, Preview
  and "Next" whole in one row, nothing cut); `p-font13.png` (411 dp, font 1.3: the bar as before, "Next" larger, the
  title slot empty); `p-rtl.png` (RTL: the bar mirrored, Next at the left; the picture area as in LTR, the free strip at the
  right); `p-rtl-cut.png` (RTL, a seam cut: the shade, red X then green checkmark just above the picture, centred on the
  line); `l-start.png`, `l-hint.png`, `l-cut.png` (landscape dark: the move hint pill at the top of the viewport after a
  swipe, then a seam cut made at once: the hint gone, the pair above the picture where the pill had been).
- Not tried for M14: the short, slow, reversed and from-the-edge gesture cases (no gesture code changed; the swipe that
  shows the hint and the seam drag were run as above).
- Failed repairs (M14): none.

### M15 (2026-12-19, version 1.3.1, the operator's request after 1.3.0)

The operator, from the phone: "the navigation icons on the join page are split with the back icon on the left and the
rest of the icons on the right. They should all be together on the left."

- [x] `JoinTopBar`: Back, Undo, Redo, Reset and Home side by side on the left, as in the editor's bar; the title (shown
  only when it fits whole) takes the flexible gap, 8 dp after Home; Preview and Next stay on the right. No behaviour
  changed, and `TopBarFit` is unchanged (the same seven items, the same widths).
- [x] `JoinRepairTest.topBarFitsNarrowWidths` encoded the old order (48 dp steps from Undo to Preview). It now asks for
  48 dp steps from Back to Home, Back within 12 dp of the left, at least 48 dp between Home and Preview, Next within
  12 dp after Preview and of the right edge. The first full run on the new layout failed that case as written (the old
  48 dp step from Home to Preview); the old layout fails the new gap rule (Home to Preview was 8 dp), not run.
- [x] `node scripts/check-task.mjs T07 --device --on phone`, whole module first: "JVM 98/98 passed", "device 13/15
  passed", the bench skipped by its assumption and that one case failing; after the test's update,
  `--class ...JoinRepairTest`: "device 2/2 passed", "CHECK PASS T07", with "411 dp: buttons at
  8.4/56.4/104.4/152.4/200.4/305.5/349.3 dp, Next 57.9 dp wide; 320 dp: buttons at 6.1/49.9/93.7/137.5/181.3/225.9/267.8
  dp, Next 48.0 dp wide; 411 dp at font 1.3: buttons at 8.4/56.4/104.4/152.4/200.4/299.0/342.9 dp, Next 64.4 dp wide".
- [x] **Looked at on phone** (`.tmp/T07/bar-v131.png`, the debug host, portrait): Back, Undo, Redo, Reset, Home together
  at the left, a gap, the eye and "Next" at the right; the picture area as before.
- Not tried for M15: landscape, RTL and the tablet (the layout code is the same Row in each; the RTL case ran in the
  whole-module run above and passed).
- Failed repairs (M15): none.

### M16 (2026-12-19, for 1.3.2, the operator's request after 1.3.1)

The operator: "Earlier, the stranger's eyes complaint about the join page was it wanted more room. I think i have a
compromise. The X and checkmark look good, but they are too far outside the image. They should be lined up o they are
halfway overlapping the edge of the image. That would give back the buffer space around the outside."

- [x] The viewport loses 1.3's two 48 dp strips (top and right): the picture at fit has the viewport's own 24 dp margin
  again, as before 1.3. `CUT_STRIP_DP` and `CUT_PICTURE_GAP_DP` are gone.
- [x] `CutButtonPlacement.place` (no strip, no pad): the targets' centres on the clipped picture's top edge (vertical cut
  line) or right edge (horizontal), centred on the line, kept inside the viewport. At fit the outer half of a 48 dp target
  is exactly the 24 dp margin. Zoomed in with the edge nearer the viewport's edge than half a target, or off screen, the
  pair is pushed inside and covers more of the picture (a decision made for the operator: no room is kept for it any more).
- [x] Tests: `CutButtonPlacementTest` rewritten (6 cases: centred on each edge; at fit the outer half fills the margin;
  pushed inside near or past the area's edge and with no picture; inside at every line in landscape; a small area).
  `JoinCutTest` and `JoinRepairTest` (RTL) now ask for each target's centre on the picture's edge within 1 dp, in
  place of "outside the picture, within 12 dp"; `assertOverNoPicture` removed.
- [x] `check-task T07 --device --on phone`: "JVM 95/95 passed", "device 14/15 passed" (the bench skipped by its
  assumption), "CHECK PASS T07"; "after the lift X at (371, 654) and the checkmark at (518, 654), on the picture's top at
  654, centred on the line at x 445"; "on the column's seam X at (866, 642) above the checkmark at (866, 789), on the
  picture's right at 866"; RTL "the viewport ... (0.0, 315.0, 1080.0, 1311.0)", the same placements.
- [x] **Looked at on phone** (`.tmp/T07/cut133-*.png`, all opened): portrait row at fit, the picture 62..1018 px wide
  (1.3: 62..892); a seam cut: the red X and green checkmark centred on the picture's top edge, either side of the line; a
  column, the picture from y 377 (the viewport now starts at y 315, 126 px higher than in 1.3); its seam cut: the pair on the right edge, X above; landscape, a seam
  cut: the pair on the top edge; a real tap on the checkmark's lower half (over the picture) applied the cut.
- Seen: on this fixture's pure red border the red X is harder to see than on the backdrop; on a red or green photo the
  glyph over the picture could be too. Not changed (the operator asked for plain glyphs without a backing in 1.3).
- Not run: the old placement against the new device assertions (they ask for the centre on the edge, which 1.3's 8 dp
  gap cannot meet); the tablet; zoomed-in placement on a device (JVM cases only).
- Failed repairs (M16): none.

- [x] 2026-12-20, version 1.4.3, **the X and checkmark on the cut picture's own edge** (the operator: "When joining
  pictures in a n x n grid the X and checkmark sit on the outer edge of the joined image. They should appear along the
  edge of image in the grid being edited."). `CutButtons` passes `CutButtonPlacement` the cut cell's picture on screen,
  clipped to the viewport, in place of the whole join; `CutButtonPlacement` itself is unchanged (its rules: top edge
  side by side for a vertical line, right edge with X above for a horizontal one, centred on the line, kept in the area).
  In a row or a column of equal pictures the place is the same as 1.3.2's.
- [x] Test: `JoinCutTest#inAGridTheButtonsSitOnTheCutPicturesEdge`, four cards in a 2 x 2 grid: a bottom-row vertical
  seam cut and a left-column horizontal seam cut, each target's centre within 1 dp of the cut picture's top (or right)
  edge, which is more than 48 dp inside the join's. Passed: "vertical cut on cell 2 RIGHT: X at (437, 813), checkmark at
  (584, 813); the cell's top 813, the join's 412; horizontal cut on cell 0 BOTTOM: X at (540, 709), checkmark at (540,
  856); the cell's right 540, the join's 1017". Planted fault (the 1.4.2 `JoinCanvas.kt`): "X centred on the cut
  picture's top at 813.0, not the join's 411.7 ... but was:<412.0>", CHECK FAIL; restored, md5 equal.
- [x] `check-task T07 --device --on phone`: "JVM 95/95 passed", "device 15/16 passed" (the bench skipped by its
  assumption), "CHECK PASS T07". The app's `JoinCutButtonsThroughTheAppTest` (T10, a row and a column of three): CHECK PASS T10.
- [x] **Looked at on phone** (`.tmp/T07/gridcut/*.png`, all opened): the debug host's 3 x 3 grid, a cut on the middle
  picture's right seam: the pair on the middle picture's top edge, over the picture above; on its bottom seam: on its
  right edge, X above. Seen: in a grid both halves of the pair are over pictures, and the green checkmark is hard to make
  out on the grey test card (no backing, as the operator chose in 1.3).
- [x] Then, from the screenshots (the operator: "the X and checkmark may get lost in a busy image. They are a bit thin.
  Let's try making them bolder/thicker."): `CutGlyph` draws the X and the checkmark itself, the same strokes on the same
  24-unit grid as `pb_ic_close` and `pb_ic_check`, with a 3.5-unit stroke (about 4.1 dp at 28 dp) in place of the icons'
  2 (2.3 dp); same colours, same 28 dp glyph in its 48 dp target. The shared icons (Close, Check elsewhere) are unchanged.
  Looked at (`.tmp/T07/gridcut/compare.png`, opened): the 3 x 3 grid's two cuts, thin against bold. `check-task T07
  --device --on phone`: "JVM 95/95 passed", "device 15/16 passed", "CHECK PASS T07"; T10's
  `JoinCutButtonsThroughTheAppTest`: CHECK PASS T10. A uiautomator dump with a cut waiting: "Cancel cut" and "Apply cut"
  on the glyphs inside `join.cut.cancel` and `join.cut.apply`.
- Not run: the tablet, landscape, zoomed in on a device, the dark theme, TalkBack itself, a real phone.
- Failed repairs: none.

- [x] 2026-12-20, version 1.4.3, **the gap's fine steps and its value on one line** (the operator: "The gap adjustment on
  the join screen is a bit fiddley. It needs fine adjustment controls like straighten in the crop panel. Also the n.n%
  (nnpx) goes from one line to using two lines when the gap is 10px+."). The value moved to the "Gap" line, one line
  always (`maxLines = 1`, no wrap; it was a 96 dp box beside the slider). Under it `-1 px`, the slider, `+1 px`
  (`GapNudge`: a 56 x 40 dp pill as straighten's; one output px on press, again every 80 ms after 400 ms while held,
  shown as it goes and committed once on release; off at 0 and at the largest gap, and while a cut waits). Tags
  `join.gap.minus`, `join.gap.plus`.
- [x] Test: `JoinGapNudgeTest`, real touches: "-1 px off at 0; +1 px x3 -> 3 px (3 undo steps); -1 px -> 2; held 1.5 s
  -> 20 px (shown 20 while held, 1 undo step); at the largest 160 px +1 px off; 411 dp: the value 42 px high (a line
  42) ...; 411 dp at font 1.3: the value 55 px high (a line 55) ...; 320 dp at font 1.3: ... right 422 of 840; slider 195
  dp". Planted faults, each failed: the 96 dp box back ("411 dp at font 1.3: the value at 160 px is one line: 110.0 px
  high, a line is 54.6"); a hold committing every step ("one undo step for the hold expected:<5> but was:<21>");
  restored, md5 equal. `check-task T07 --device --on phone`: "JVM 95/95 passed", "device 16/17 passed" (the bench
  skipped), "CHECK PASS T07".
- [x] **Looked at on phone** (`.tmp/T07/gap/*.png`, opened): portrait, the row under Fill / Fit / Tight, an adb hold of
  1.2 s on +1 px gave 11 px; landscape's side panel, the same row whole, a 1.5 s hold gave 15 px.
- Seen: at the default font the old 96 dp box held even "(160 px)" on one line on the emulator; it wrapped at the 1.3 font
  (the operator's phone presumably has a larger font or display size: inferred, not known).
- Not run: the tablet, TalkBack, a real phone, a join large enough for a gap of 1,000 px.
- Failed repairs: none.

## 9. Surprises and discoveries

- 2026-12-18 (M14). Material 3 1.4's `IconButton` reports 40 dp semantics bounds inside its 48 dp layout slot (the
  minimum interactive size is padding outside the node): measure a bar's slots by the buttons' spacing, not their bounds.
  A `Text`'s `GetTextLayoutResult` reported `hasVisualOverflow` true for a label that fitted whole; compare its width with
  `multiParagraph.intrinsics.maxIntrinsicWidth` instead.
- 2026-12-18 (M14). A swipe for the move hint that starts within a handle's reach begins a cut instead: `JoinRepairTest`
  swipes 20 dp up and down through a cell's middle.

- 2026-12-17. `device.mjs input tap` does nothing on this screen: adb's `input tap` sends DOWN and UP in the same
  millisecond at the same place, which is exactly what `ui/common`'s `isSyntheticCancel()` takes for a system cancel
  (the back gesture). The overlay therefore treats it as a cancel, as `toolPointerInput` would. A 60 ms press
  (`input swipe x y x y 60`) is a tap. A finger's down and up are never in the same millisecond, so this matters for
  scripts only; the device cases tap with a 60 ms press (`Touch.tap`). Reported to the orchestrator for T13 and
  `AGENTS.md`. `[O]`
- 2026-12-17. In fill mode the dragged seam handle does not stay under the finger: a fill grid's slots share one aspect
  (the geometric mean of the trimmed pictures, T03), so trimming one picture by 199 source px narrowed every slot a
  little and moved its edge by about a quarter of the finger's travel; the label shows the trim in px. Rows, columns and
  tight grids follow the finger (the live layout is anchored at the dragged picture's opposite edge, `liveToStart`). `[O]`
- 2026-12-17. Under `createEmptyComposeRule`, a host's `LaunchedEffect` runs on the rule's test dispatcher and only moves
  when the test idles the rule (`rule.waitForIdle()`); a wait loop that only sleeps sees "Making pictures..." forever.
  `viewModelScope` (Dispatchers.Main) is not affected. `JoinHost` idles the rule in its waits. `[O]`
- 2026-12-17. `Fixtures.large12MpJpeg()` must be called from the test thread before the host starts: called from the host's
  main thread (it runs shell commands through UiAutomation) it hung the run. It also needs instrumentation, so a host
  started by hand makes its own 12 MP card instead. `[O]`
- 2026-12-17. In a 3x3 of 4:3 pictures on a phone at fit, cells are about 76 x 57 dp, so the vertical seams' handles are
  hidden (under 64 dp) until the user zooms in; the horizontal ones show. As the plan's rule says; noted for the human
  check. `[O]`
- 2026-12-18 (v1.1). A 3x3 of the host's near-square cards on a phone shows all 36 handles (24 seam, 12 end), four pills in
  every cell: in portrait the cells are about 116 dp, in landscape about 77 dp, and the pills of one cell nearly meet
  there. The hide rule goes by the length of the edge a handle sits on, not the cell's other side, so in a column whose
  first picture is short (46 dp tall in landscape) its top end and seam pills sit 22 dp apart and their 48 dp targets
  overlap (the nearest centre wins), as two seam handles of a short picture already did in 1.0. `[O]`
- 2026-12-18 (v1.1). A swipe injected by `input swipe` from the screen's left edge takes the system back gesture on
  phone3 (it closed the debug host and showed a sibling's host left under it); the same swipe inside a handle's excluded
  strip did not. `[O]`

- 2026-12-18 (v1.1 fixes). The stranger's "hidden handles still trim" did not reproduce on `phone` (two drags at the
  hidden handles' places did nothing); likely an inference from screenshots of pictures that carry their own white
  margins. The hide rule was the real defect. `[O]`
- 2026-12-18 (v1.2). **An injected pointer left down blocks the next stream.** A device case that failed an assertion
  while `Touch.down` held a finger left that pointer down; the next runs' first `injectInputEvent` was refused
  ("injectInputEvent refused", twice). A shell swipe through `device.mjs input` cleared it. `JoinCutTest` now lifts in a
  `finally`. Worth carrying to AGENTS.md for any held-pointer case. `[O]`
- 2026-12-18 (v1.2). With the layout held still during a cut, the handle follows the finger in fill mode too (the v1.1
  surprise of a seam handle moving less than the finger in fill mode is gone during the drag; at the checkmark the fill
  window reflows as before). `[I]`, fill mode not looked at on screen.
- 2026-12-18 (v1.2). A background `device.mjs input path` and a `device.mjs shot` under the same task id run side by side
  (the lease is per task): that is how the held-pointer screenshots were taken. `[O]`
- 2026-12-18 (v1.2 part 2). **The first immersive page of a package shows Android's "Viewing full screen" note**, which
  dims the whole screen to half until "Got it" (a `uiAutomation` screenshot of the Preview read ff7f0000 for ff0000). A
  device case reads the page node (`captureToImage`) instead. It will show to a user once, on first Preview. `[O]`
- 2026-12-18 (v1.2 part 2). On the Preview page (immersive, transient bars by swipe) the first back swipe from an edge
  only brings the system bars back; Back then needs a second swipe (the key Back closes it at once). T13's page, as the
  platform does it; for the human check. `[O]`

- 2026-12-18 (M11): in a Fill grid every cell shares one aspect, T03's geometric mean of the trimmed aspects, so a cut
  changes every cell's window and the cut cell's window cannot always equal its unshaded part. M11 gets every case to "no
  shaded and no hidden pixel shows, flush with the cut line" and to the whole unshaded part where the picture's hidden
  margins allow; otherwise the window is the largest inside it (in the host's 2x2 a 1200x800 card lost its top and bottom
  frame bands, about 3% of its height each). Exact in every case would need the cell aspect to stop following the trims,
  a change in `core/join` and the model (not made; see Contract change requests).
- 2026-12-18 (M11): resolution cannot tell the loupe's detail from its coarse copy on screen here: 1-px checks and 2-px
  lines both alias in the 1,536-px previews (a 2-px line every 24 px came out darker from the coarse copy, luma 9, than
  from the detail, 58). The device case marks the host renderer's regions magenta instead.
- 2026-12-18 (M11): phone4 showed Android's one-time "Viewing full screen" note over the first Preview, and the Back key
  went to it, so `JoinLayoutExportTest` timed out on "the preview closed" until the note was dismissed by hand (Got it).
  Emulator state, not the code; a fresh emulator meets it again.
- 2026-12-18 (M11): several files under `feature/join/src` were CRLF in the working tree (HEAD has LF); M11 wrote them LF.
  `git status` lists Drags.kt, DragToTrimTest.kt, EndHandlesTest.kt and HandlePlacementTest.kt as modified with no content diff.
- 2026-12-18 (v1.3). **The smaller fit made a v1.2 device drag fall under touch slop.** `JoinTrimTest`'s zoomed drag of 20
  canvas px came to about 19 screen px at the new fit (the touch slop is 21 px here), so it was a tap and no cut waited;
  now 40 canvas px, with the pinch's second finger kept inside the viewport and the zoom asserted. A scripted drag sized in
  canvas px depends on the fit: size it past slop. `[O]`

## 10. Decision log

All numbers are starting values the executor may move with an entry here.

- 2026-12-17. Gesture rule as in M1: two fingers always zoom and cancel a one-finger gesture; handles win inside 48 dp; long-press (the platform's long-press timeout) starts a reorder; a drag before the timeout pans; a tap selects. Why: each gesture has one unambiguous start, and a cancel always reverts, so a stray second finger never leaves a half-trim.
- 2026-12-17. A tap on a cell selects it and shows its four-edge crop at once (JN-6 "a tap away"); tap-to-swap is "tap, Swap, tap". Why: a bare tap-tap swap would make every second tap that meant "select another cell" a swap. Undo covers mistakes either way. The design adopted it (`architecture.md` D-26) and it is among the decisions put to the operator.
- 2026-12-17. Dragging a picture onto another moves it to that place and shifts the ones between; tap-to-swap exchanges two. Why: two ways that do the same thing would waste one; a move is what a list reorder means.
- 2026-12-17. The join screen draws its own preview from previews and T03's rectangles, not through T04's painter. Why: the rectangles are the same function the export uses, a 60 fps trim needs only `drawImage` per cell, and ED-7's painter-equality belongs to the editor the join goes to next (JN-5). Lost: one code path for preview and export on this screen.
- 2026-12-17. Preview long side per cell: 1,536 px for up to 4 pictures, 1,024 px for 5 to 9. Memory then stays near 28 MB for 9 previews (ARGB_8888). Native heap bound for `JoinCapTest`: 200 MB above the empty host.
- 2026-12-17. Handles hidden on a cell side under 64 dp on screen.
- 2026-12-17 (revised when the plan was aligned with T00 and `architecture.md` §5). Gap and border are stored in output pixels of the saved join (`JoinDoc.gap`, the cap does not scale them, T03 §2.1), from 0 to min(`Limits.JOIN_MAX_GAP`, max(64, the capped canvas's short side / 10)), step 1 px. They are shown as a percentage of the join's short side to one decimal, with the pixels beside it ("Gap 1.2% (96 px)"). Why: §5 asks for a unit that reads on a large join; 40 px means nothing on a 20,000 px join, a share of its side does. (The first draft showed canvas pixels only.)
- 2026-12-17. Detection on reduced grids of 512 px long side; refinement on full-resolution strips from T03's `refineWindow`, widened with `widenWindow` while a band reaches the strip's end (the first draft set its own depth: the coarse band plus two reduced pixels a side; T03's window carries the same uncertainty bound and is checked against full-resolution detection by `RefinementTest`). Tolerance slider 0 to 64.
- 2026-12-17. Count limits: `Limits.JOIN_MIN_CELLS` to `JOIN_MAX_CELLS` (2 to 9 pictures). Remove disabled at 2, Add at 9.
- 2026-12-17. When the count changes and the layout no longer fits, `layoutsFor(n).first()` is chosen and a snackbar says so.
- 2026-12-17 (plan aligned with T00's contracts and T13's plan). T03's real names replace the assumed ones; `JoinStart.fromUris` takes the flow's `SessionId` (because `Imaging.open` copies into a session) and also returns the pictures it opened, so T10 can open a single one in the editor without opening it twice; the picker is `PicturePicker.rememberLauncher` (implemented by T13, not T10); icons are `ui/common`'s `pb_ic_*`; the cap notice is `Formats.capNotice(..., CapSubject.JOIN)`; the debug host extends `HostActivity` and gets real services from `ImagingFactory`.

- 2026-12-17 (executor). **The screen's canvas is the capped layout `layout(doc)`, not the natural one.** T03's note (wave-1
  notes) says a picture trimmed to a sliver makes the natural canvas explode and must not be used as a screen space; the
  capped layout is bounded, is exactly what is saved (WYSIWYG for gap and border, which are output px), and is
  `trimForDrag`'s own default `startLayout`. The cap notice still compares `natural` with `canvas`.
- 2026-12-17 (executor). **During a handle drag the viewport keeps the start layout's frame** (its content size), because
  `ZoomableViewport` refits whenever its content size changes; the live layout is drawn into that frame by
  `liveToStart`: the cap's content scale undone and the dragged picture's opposite edge held still, so the dragged edge
  follows the finger. At finger up the doc commits and the viewport refits to the new canvas (zoom returns to fit). Lost:
  a zoom kept across a trim commit; see Outcomes.
- 2026-12-17 (executor). Hit test order on a down: handles (nearest centre within 24 dp), then the cell under the finger
  (from the frame layout's slots, `cellAt`), else background. A plain cell is not consumed on its down, so the viewport
  can pan when zoomed; a handle and the selected fill cell are consumed at once; a long press (the platform's
  `longPressTimeoutMillis`, via `withTimeoutOrNull` in the pointer loop) turns any cell into a reorder and consumes from
  then on. Handles are hidden in swap mode, while a cell is lifted and while the empty-space panel is open. The selected
  cell's seam handles give way to its four crop handles (they trim the same edges). Every handle has a 48 dp
  `systemGestureExclusion` box.
- 2026-12-17 (executor). Seam handles sit on the picture's facing edge (its `dst`), 12 dp inside, at the middle of the
  stretch the seam covers; in fit mode that is the picture's edge, not the slot's, since the picture is what is trimmed.
- 2026-12-17 (executor). Reorder drops only onto a cell (an empty slot or the background returns the picture). A tap on
  an empty slot opens Add. "Reset crop" clears the trims and centres the fill offset. Swap keeps the selection on the
  picture that moved.
- 2026-12-17 (executor). Preview cache keyed by the stored file's key (`SourceRef.File.key`), not the cell id, so an id
  reused after an undo never shows another picture; previews not in the committed doc are released at each commit, undo
  and redo, and reload when an undo brings a picture back.
- 2026-12-17 (executor). After "Apply" the panel closes and the result is committed as one entry; the main controls (with
  Undo) come back. Detection grids are released when the panel closes. Text is English in code (as `Formats` is); no
  string resources in this module.
- 2026-12-17 (executor). Cell ids: `JoinStart` gives "c1".."cn"; a new cell (Add, Replace) gets "c" + one more than the
  largest number in use.
- 2026-12-17 (fixes before review, J-3). **The default grid mode is Tight when the chosen layout has empty slots** (5 in a
  2x3; 7 or 8 in a 3x3; 4 in a 2x3), Fill otherwise. Why (the orchestrator's list): a count that does not fill its grid
  started in Fill with blank cells (7 pictures: a 3x3 with two white cells, a third of the saved picture white); Tight
  has no empty cell. The user can still choose Fill or Fit and gets the empty slots then. Rule for later changes
  (`JoinReducer.modeAfter`): a change of grid or count that opens empty slots (or a new grid that has them) sets Tight;
  one that fills them turns a Tight back to Fill (Tight was the empty-slot default); otherwise the user's choice stays
  (7 to 8 in a 3x3 keeps a chosen Fill). A doc saved before this change keeps the mode it was saved with: the mode is set
  only by JoinStart and by these actions, never when a history is restored (asserted in
  `layoutWithEmptySlotsStartsTight`). `JoinDoc`'s own default (`core/model`) stays Fill; it is not this task's.
- 2026-12-17 (fixes before review, J-4). Messages are taken, not read: shown once when they happen. A message whose
  snackbar was cut short by leaving the screen is not shown again.
- 2026-12-17 (fixes before review, J-5). The screen calls a seam "a join" and a band "a blank margin"; the tolerance
  slider is "Sensitivity" (the number is unchanged: higher finds more). The code keeps T03's names.
- 2026-12-18 (v1.1, JN-8). **Which edges are ends:** an edge whose slot lies on the outer boundary of all the layout's
  slots, empty ones included; rows keep LEFT and RIGHT only, columns TOP and BOTTOM only (JN-8's words), grids every
  outer edge. An edge facing an empty slot (fill or fit, a short last row) gets none: it is not an outer edge, and the cell
  crop still reaches it. Why: JN-8 lists outer edges, and slots are what the layout says, whatever the mode spreads.
- 2026-12-18 (v1.1, JN-8). **Where an end handle sits, by mode:** as a seam handle for the same kind of edge, on the
  picture's own `dst` edge, 12 dp inside, at its middle: in fit mode the letterboxed picture's edge, not the slot's (the
  picture is what is trimmed); in fill mode `dst` is the slot; with a gap and border the handle stays on the picture,
  never on the border. The drag is the seam handle's `TrimDrag` (T03's `trimForDrag`), so in fill mode an end handle,
  like a seam handle there, moves less than the finger (the shared cell aspect, Surprises 2026-12-17); rows, columns and
  tight grids follow the finger. Drawn as a seam handle (the lighter pill); the selected cell's crop handles stay white.
- 2026-12-18 (v1.1). **Back-gesture exclusion as edge strips** (AGENTS.md): only handles whose 48 dp target comes within
  the system-gesture inset of the window's left or right edge get one, a strip from that edge to past the target, 48 dp
  tall; end and crop handles before seam handles until 180 dp a side. The 1.0 boxes for handles away from the edges did
  nothing and are gone. With three-button navigation (inset 0) none is made.
- 2026-12-18 (v1.1, ED-9). **Reset:** `JoinViewModel.reset()` cancels a gesture in progress and pushes `History.first`
  (`History.reset()`, T00 M9); enabled when `canReset && panel == null && !applying`; asks nothing; a selection of a
  picture that is in the first join stays. Icon `BenchIcons.ResetAll`, content description "Reset", tag `join.reset`.
  No file work: removed and replaced pictures' stored files stay in the session until the whole session goes, so Reset,
  like an undo of a remove, finds them, and their previews reload (keyed by file key).
- 2026-12-18 (v1.1, ED-9). **After process death** the first value is still the join as first laid out: the app stores
  and restores the whole history (`SessionCodec.encodeJoinHistory` / `decodeJoinHistory`, `History.restore`, read in
  `app/.../AppViewModel.kt` and `AppRoot.JoinRoute`), checked by `JoinResetTest.aRestoredHistoryStillResetsToTheJoinAsFirstLaidOut`
  (the codec round trip; the app's own restore path is T10's to run). Nothing to report to T10 or T00.

- 2026-12-18 (v1.1 fixes, R1; replaces "handles hidden on a cell side under 64 dp"). **A handle shows, and is active,
  on an edge at least 24 dp long on screen and a picture at least 16 dp deep across it.** Its pill is a quarter of the
  edge, 14 to 28 dp. A handle with no room is neither drawn nor hit, and the screen says "Zoom in to reach the handles of
  small pictures". Why: a column of three phone screenshots is 57 dp wide on a phone (35 dp in landscape) and lost every
  handle; 24 dp is the shortest edge that holds a 14 dp pill with room at both ends, and 16 dp of depth keeps the
  pill (7 dp, 6 dp in) inside the picture. Touch targets stay 48 dp, nearest centre wins.
- 2026-12-18 (v1.1 fixes, P 3.3). **Handles hug their edge: centre 6 dp inside (was 12 dp).** The two of a seam sit 12
  dp apart, so the seam line itself divides their targets: touch the side to trim. Not staggered along the seam (that
  would make the dividing line slant).
- 2026-12-18 (v1.1 fixes, R2). **A handle drag keeps max(10% of the picture's side, the source px that make 24 dp on
  screen at the drag's start).** Seam, end and crop handles alike (a seam drag made the same sliver). A trim already past
  it ("Trim empty space", an older doc) stays and can only be undone outward. Removing a picture stays Remove's job.
  "Trim empty space" keeps its own 1 px rule (a margin is what it trims). In the stranger's row of three at fit that
  floor is about 200 px of 1,080.
- 2026-12-18 (v1.1 fixes, R3; replaces "When the count changes and the layout no longer fits, `layoutsFor(n).first()`").
  **A count change keeps the layout's family:** a column stays a column, a row a row, a grid becomes the first grid
  offered for the new count; only when the family has no layout for it (a column of 4 plus one, a 2x2 of 3 less one) is
  it `layoutsFor(n).first()`. A row or column that only grew or shrank shows no message; a new grid or a new family
  does. Why: the user chose the family; the old rule was the default-layout rule reused, not a choice made on purpose.
- 2026-12-18 (v1.1 fixes, P 2.8). The reorder hint as a standing line under Add and Trim while nothing is selected, and
  at the end of the cell bar's note; the once-a-visit pan hint stays.
- 2026-12-18 (v1.1 review repairs, F5; adds to R1's rule). **A handle shows only when it can move.** Besides 24 dp of
  edge and 16 dp of depth, a handle needs range: a trimmed edge always has it (it can untrim); an untrimmed one only when
  the drag's floor at this zoom (`TrimDrag.floorLimit` with `HandlePlacement.keepCanvasPx`, the very share
  `GestureController.start` passes) lies above 0. Chosen over lowering the floor: the floor is R2's promise that a drag
  never leaves a sliver the screen cannot show, and a show rule computed from the floor itself cannot drift from it. A
  handle that only a closer zoom gives range is counted for "Zoom in to reach the handles of small pictures", which is
  then true; one with no range at any zoom (an untrimmed edge of a picture at its 10% floor) is neither shown nor
  counted, since zooming would not help. Lost: after an edge is dragged to the floor its picture's opposite handle goes
  until the user zooms in (the hint says so).
- 2026-12-18 (v1.1 review repairs, F6; replaces "end and crop handles before seam handles until 180 dp a side"). **The
  exclusion allowance goes to handles on screen, nearest the edge first:** only handles whose 48 dp target overlaps the
  viewport and comes within the gesture inset count; each side's are served by distance to the window edge (end and crop
  before seam at an equal distance), each strip clipped to the viewport's height and charged that height, until 180 dp.

- 2026-12-18 (v1.2, JN-9). **The cut lives in the view model as an edge's target trim plus an anchor**, not as a doc:
  the checkmark sets that one trim (`PendingCut.applyTo`), which is exactly what `trimForDrag` returns for the amount
  (JVM-checked against a v1.1 `TrimDrag`), so "through the existing trim path" holds without a second history entry or a
  proposal. A cut whose base no longer matches the committed trim is dropped, not applied.
- 2026-12-18 (v1.2, JN-9). **Locked from the drag's start, not only after the lift**: the cut exists (with nothing cut)
  as soon as a handle is taken, so the other handles and the controls go at once. Undo with a cut pending drops the cut
  only (the step before stays); Back (the top bar's and the system's, `BackHandler` composed inside the screen, so it
  wins over the app's) drops it and stays. Pinch and pan stay; taps on the canvas do nothing while locked.
- 2026-12-18 (v1.2, JN-9). **A re-drag starts from the pending cut**; a second finger or a system cancel returns it to
  where it was before that drag (none for a first drag), as v1.1's cancel reverted to the committed value.
- 2026-12-18 (v1.2, JN-9). **The X and checkmark stay inside the viewport** (the brief says "inside the canvas"; on a phone
  a row's canvas can be shorter than the pair is tall plus its gap from the handle, so the viewport is the bound that is
  always possible). 48 dp each, 16 dp apart, 12 dp above the pill's end; below the handle when above would pass the
  viewport's top. X tonal (light), checkmark filled (primary), both with a shadow. Icons: `BenchIcons.Close` and
  `BenchIcons.Check` until T13's accept and drop icons land (part 2).
- 2026-12-18 (v1.2, JN-9). **The drag label shows the cut's amount** ("181 px", source px cut), not the edge's total trim.
- 2026-12-18 (v1.2, JN-9; changes v1.1 F5's "a trimmed edge always has range"). **A handle shows only when it can cut
  further** at this zoom; a trimmed edge no longer shows to untrim (a drag never untrims). Lost: an edge dragged to its
  floor loses its handle until the user zooms in (the hint says so) or undoes.
- 2026-12-18 (v1.2). `ColourRow` (ui/common) has no enabled state: the screen dims it with alpha 0.38 and the view model
  refuses the pick; TalkBack does not hear it as disabled. Not a blocker; noted for T13 (an `enabled` parameter).
- 2026-12-18 (v1.2). `liveToStart` is no longer used by the screen; kept with its JVM test (Drags.kt KDoc says so).
- 2026-12-18 (v1.2 part 2, brief item 3). **The pending handle sits on the line it cuts** (no inset; in part 1 it sat 6 dp,
  16 px on the phone, inside the part that stays, so the pill and the shade's edge disagreed). The committed handles keep
  their inset (on a picture's edge, by a seam or the border). The drag's delta is unchanged: the cut follows the finger's
  travel, the pill and the shade's edge move together, and the finger sits about 6 dp inside the line, which the loupe shows.
  At the drag's start the pill steps 6 dp out onto the edge.
- 2026-12-18 (v1.2 part 2). **Preview in the top bar beside Next; the title is "N pictures"** (it was "Join N pictures",
  cut to "Join 4 pictur..." once seven items share a phone's portrait bar). TalkBack still reads "Join N pictures". The eye
  is off while a cut is pending, the panel is open, Apply measures, or nothing is laid out.
- 2026-12-18 (v1.2 part 2). **Preview gets no preview of the screen's**: a join has one per picture, not one of the whole;
  the page loads its own of the `SourceRef.Join` and releases it.
- 2026-12-18 (v1.2 part 2). **The loupe's scene is the background and pictures only**; the shade is drawn in its detail
  lambda after the sharper region, so the shade shows over the detail too. It is drawn in the viewport's draw phase after
  the join, so it covers the "N px" label when they meet (seen in `lp-held.png`); the label is chrome and the loupe shows
  the cut, so left as is.

- 2026-12-18 (M11, finding 1): in a Fill grid the checkmark no longer equals the v1.1 trim of that amount (architecture.md
  §12.3's acceptance line said so); it keeps the window's unshaded part as described in M11, which is what JN-9 promises.
  Fit and Tight are unchanged (the plain trim is exact there). `CutTest`'s v1.1-equality case keeps a row, a 2x2 Tight and
  a 2x2 Fit.
- 2026-12-18 (M11, finding 1): when the window cannot be all of U, it keeps U's whole extent along the cut (the line the
  user placed and the far edge) and loses across it, centred; the other way round only in the rare case the margins run
  out along the cut.
- 2026-12-18 (M11, finding 12): fixed the paths the review named (the loupe's scene and detail lambdas, the shade, the
  cut label's Paint and text, the per-frame `Display` and the loupe-centre point) and the pictures and selection in
  `drawJoin`; left as they were in v1.1: the handle list (`shownHandles`, with its `JoinHandle`s), the empty-slot "+", the
  lifted cell and the bands of the "Trim empty space" panel.
- 2026-12-18 (M11, finding 2): no handle hides while a pick opens; a drag on one is simply refused (opening takes well under
  a second here).
- 2026-12-18 (M11, finding 3): nothing to change here: the join's loupe draws its detail through T13's
  `LoupeDetail.draw`, which since T13's `1228e84` fills the region's rectangle with the loupe's backdrop and then draws the
  region, so the region replaces the base.

- 2026-12-18 (v1.3, JN-9). **The free strips are outside the viewport, 48 dp each** (§13.1's starting value was 56 dp of
  free strip). The viewport clips the picture, so a strip outside it stays free at every zoom and pan, which a strip inside
  the viewport's own fit margin would not (zoomed in, the picture fills the margin, and a cut can be made zoomed in). 48 dp
  holds the targets exactly; with the viewport's 24 dp fit margin the picture at fit has 72 dp free above and at its right
  (56 dp of strip would have made 80). The strips are painted the viewport's backdrop, so the area reads as one. Lost: the
  picture at fit is smaller (a row of two in portrait about 13% narrower; a column in landscape about 22% shorter) and sits
  off the screen's centre by half a strip.
- 2026-12-18 (v1.3, JN-9). **Red and green by theme**, on the backdrop the buttons now sit on (E4E4E4 light, 0C0C0C dark):
  light C62828 and 2E7D32 (contrast 4.4:1 and 4.0:1), dark EF5350 and 66BB6A (5.6:1, 8.3:1), computed from WCAG relative
  luminance. A plain `IconButton` (no container, only its press ripple), 48 dp, glyph 28 dp, the two 8 dp apart.
- 2026-12-18 (v1.3, JN-9). **The line comes from the pending handle** (`CutGeometry.handle`, centred on the cut line), so
  the pair follows a zoom or pan while it waits; clamped inside the area at its ends (a row's end, a column's end).
- 2026-12-18 (v1.3, ED-13). **Home is enabled as Next is** (`!applying && !locked`); it only calls `onHome`, default `{}`
  so `app/` compiles until T10 wires it. Placed right of Reset, before Preview and Next.

- 2026-12-18 (M13 addendum, JN-9). **The pair goes next to the picture, 8 dp off its screen edge** (the operator's "above
  the image" and "to the side"), as the orchestrator asked after seeing M13's pair at the area's far edge. "The picture" is
  the whole joined canvas (background, gap and border included) on screen, clipped to the viewport; when it reaches the
  strip or its edge is off screen, the strip. The strips stay, so nothing moves when a cut starts.
- 2026-12-18 (M13 addendum). **The top bar's title shows only when it fits whole**, else the slot stays empty (on a phone in
  portrait, with eight items). Chosen over a shorter form: "2" alone says nothing, and the count is on the screen anyway.
  TalkBack hears "Join N pictures" in both cases (`clearAndSetSemantics` on the slot).

- 2026-12-18 (M14, finding 4). **The hint's timer lives in the view model**, not the screen: it ends after 2.5 s whether
  or not the screen is composed, so coming back never finds a stale hint; a cut clears it, and the screen does not draw it
  while a cut holds the screen. Chosen over clearing it on leave (a `DisposableEffect`), which would also work but leaves
  the timer's lifetime tied to the composition.
- 2026-12-18 (M14, finding 5). **The join's area is laid out LTR in every language** (the reviewer's third option): the
  picture has no reading direction, the placement maths, the strips and the edge exclusions are physical, and one provider
  fixes all three. The top bar and the controls stay in the screen's direction.
- 2026-12-18 (M14, finding 6). **Seven 48 dp targets cannot fit 312 dp**, so at 320 dp the icon buttons share the room
  (44 dp slots around their 40 dp buttons, through `LocalMinimumInteractiveComponentSize`) and Next becomes a compact text
  button (label plus 4 dp a side, at least 48 dp), label shown. Floor 40 dp (the buttons themselves); below it Next is the
  Back arrow mirrored, labelled "Next" (not reached at 320 dp below about a 2.5x font). At 411 dp, with the normal or the
  1.3x font, the bar is exactly as before. Chosen over an overflow menu or a second row, which would move Home off its
  place right of Reset or change the bar's height.

- 2026-12-20 (1.4.3). **The X and checkmark take the cut picture's edge, in every layout**, not only in a grid: in a row
  or a column of pictures of one height (or width) it is the same place as the join's edge; where the pictures differ (a
  row at Fit, with a border) it is the cut picture's own edge. One rule, the one the operator named, chosen over
  keeping the join's edge for a row and a column. No backing was added for the pair over pictures (the operator's 1.3 choice).
- 2026-12-20 (1.4.3). **The bolder glyphs are drawn in `feature/join`**, not by thickening `pb_ic_close` and `pb_ic_check`
  in ui/common (T13's), which are also the app's Close and Check: a change asked for the cut buttons stays on them. 3.5
  units is a first choice, looked at and not compared with other weights. Still no outline or backing.

- 2026-12-20 (1.4.3). **The gap's fine step is one output px**, the smallest the doc holds, with straighten's press and
  repeat timing; the slider stays for large moves. No acceleration while held (at 12.5 px a second a hold from 0 to the
  largest gap of 1,000 px would take 80 s; the slider is the way there). `GapNudge` is the join's own copy of the
  editor's private `NudgeButton` (T05's), not a shared ui/common part: two users, and moving it would touch T05 and T13.
  The value went above the slider rather than keeping a wider box beside it, so the slider keeps its width at every font.

## 11. Contract change requests

Filed at planning; T00's plan and T13's plan settled all ten (2026-12-17). Each request's fate is at its start. None open.

1. [folded as `JoinCell.id: String` (T00 §4.2.6): a replaced picture gets a new id] **`core/model` `JoinDoc.kt`: a stable cell id.** `JoinDoc.Cell.id: String` (unique within the doc, kept by move, swap and replace's slot is a new id). Why: reorder animation, preview cache keys, and the same picture added twice.
2. [folded as `JoinLayout.natural`, `canvas` (after the cap), `scale` and `capped` (T00 §4.2.6, with T03's CCR-3.2)] **`core/model` `JoinLayout`: the cap result.** `JoinLayout.naturalSize` and `JoinLayout.outputSize` (after the cap) or a `capScale`, so the notice and the export agree. Why: PF-2's notice needs both sizes; if T03's result already carries them, this is void.
3. [folded (T00 §4.4.3, §4.2.7) on `SourceRef.File` refs, with `Pixels(width, height, argb, sourceSize: IntSize)` in `core/model`] **`contracts` `Imaging.kt`: pixel access for detection.**
   - `suspend fun loadPixels(ref: SourceRef, maxLongSide: Int): Pixels`, where `Pixels(width: Int, height: Int, argb: IntArray, sourceWidth: Int, sourceHeight: Int)` is upright (orientation applied) and reduced with a filtered step.
   - `suspend fun loadRegionPixels(ref: SourceRef, uprightRect: IntRect): Pixels`, full resolution, the rectangle in upright source pixels (T04 maps it through the stored orientation; a region decoder where the format has one).
   Why: JN-7 is "found on a reduced copy and refined to the pixel on a strip of the original" (§5); previews may be hardware bitmaps that cannot be read; holding a full decode is ruled out by PF-1. `Pixels` may live in `core/model` so T03's grid interface can wrap it without Android.
4. [folded as `PicturePicker.rememberLauncher(maxItems, onResult): PickerLauncher` (T00 §4.4.8), a composable launcher rather than a suspend call, in `Services.picker`, implemented by T13's `SystemPicturePicker` (not T10); a pending add or replace kept in the ViewModel still applies] **`contracts` picker contract.** `interface PicturePicker { suspend fun pickImages(maxItems: Int): List<Uri> }` in `Services`, implemented by T10 so that a pick started before a rotation still delivers to the surviving caller. Why: add and replace (JN-2) without the feature launching activities; the shape is needed now because §4 names no picker.
5. [folded as `OpenResult.Opened(ref, bytes)`, `Unsupported(mimeType, detected, deviceCannotDecode)`, `Unreadable(reason)` (T00 §4.4.3), called as `open(uri, services.session)`; the message naming the supported types is the screen's own string, worded as T10's] **`contracts` `Imaging.open` result.** Returns the stored ref with its upright pixel size, or a typed failure (`Unsupported(mimeType)`, `Unreadable`) whose message names the supported types (IN-4). Why: `JoinStart` and Add must report refusals without parsing strings.
6. [provided by T13 (§2's rule; §4 `ZoomableViewport`, `ViewportState.contentToScreen`, `screenToContent`)] **`ui/common` viewport: pointer sharing.** The zoomable viewport always takes two-pointer gestures (pinch and pan), takes one-pointer pan only from events the content left unconsumed, and gives the content its picture-to-screen matrix and a way to map screen to content coordinates. Why: M1's rule; the content must win single-finger gestures it recognises.
7. [provided by T13 (§4 Wording) as `Formats.dimensions`, `Formats.megapixels`, `Formats.capNotice(natural, output, subject: CapSubject)`] **`ui/common` wording helpers.** `Formats.dimensions(w, h)` ("8,160 x 6,120"), `Formats.megapixels(w, h)`, and `capNotice(natural: IntSize, output: IntSize): String` ("This join is 24,480 x 12,240 (300 MP). It will be saved at 11,313 x 5,656 to stay under the 64 MP limit.", the limit read from `Limits`). Why: the same notice appears here and in the save sheet (T08); one wording.
8. [folded (T00 §4.6.2, §4.6.3, §4.6.5, §4.6.7): `TestPictures.colourCard`, `ruledCard`, `withMargins(content, margins, colour, noiseAmplitude)`, `Fixtures.large12MpJpeg()`, `FixtureUris`, `FakePicturePicker(results)`, `NativeHeapProbe`] **`testing` fixtures.** Coloured cards of a given size and colour with a ruled band of a given colour and width on chosen edges; cards with uniform margins of given thickness on chosen edges, and noisy near-uniform bands at a given amplitude; 12 MP cards; all as content URIs with display names; a `FakePicturePicker` with a queue of URIs; a native-heap probe helper.
9. [folded (T00 §4.8), with `--task <id>` and the lease] **`scripts/device.mjs input`.** `input --on phone tap x y`, `swipe x1 y1 x2 y2 ms`, `longpress x y ms`, and a scripted single-pointer path (`path x,y,t;x,y,t;...`, from `input motionevent DOWN/MOVE/UP`) for slow drags, reversals and pauses. Why: M1's user-made cases on the emulator without a bare `adb`.
10. [folded (T00 §4.1): main `:core:join`, `:ui:common`, lifecycle-viewmodel-compose; androidTest `:imaging` and `:testing-ui`] **Build (T00, `feature/join/build.gradle.kts`):** `core/join`, `lifecycle-viewmodel-compose`, and `imaging` for the androidTest source set and debug host only. Why: T03's maths, the ViewModel, and real services in device cases.

- 2026-12-18 (M11, finding 1, not filed as needed: recorded for the operator and T03). An exact Fill cut in every case
  needs the grid's cell aspect not to follow a cut: for example an optional `JoinDoc.cellAspect: Double?` (null = T03's
  geometric mean as now), set by the checkmark to the unshaded part's aspect and cleared by a layout or mode change, used
  by `core/join`'s `GridEngine` instead of its mean. That changes the other cells' windows on a cut no more than today,
  but it is a model and `core/join` change and so T00's and T03's, and the JN-6 meaning of "joins up" in Fill is the
  operator's.

## 12. Outcomes and retrospective

M14 (v1.3 review repairs, findings 4, 5, 6, 2026-12-18 to 19): the move hint ends on its own timer even when the screen is
left, and never shows while a cut holds the screen; the join's area is laid out LTR, so in an RTL language the strip is at
the right and the X and checkmark sit as in LTR; the top bar fits 320 dp (44 dp slots, a compact labelled Next) and is
unchanged at 411 dp with the normal and the 1.3x font. Each repair's device check failed on the code before M14 (the
in-timer half of 4 only together with the stale flag). `check-task T07 --device --on phone2`: JVM 98/98, device 14/15 plus
the bench skipped. Not verified: a real RTL locale (the host forces the direction; English strings then read with RTL
punctuation, outside the join's area and not this task's); TalkBack on the compact and icon Next; the icon mode on screen
(JVM only); the tablet; the editor's bar (T05's).

Version 1.3 (M13, JN-9 v1.3 note and ED-13 on the join, 2026-12-18): a pending cut's X and checkmark are a plain red X and
green checkmark in strips kept free above and at the right of the join at all times (outside the viewport, so never over
the picture at any zoom); side by side above for a vertical line, X above at the right for a horizontal one, centred on
the line. A Home button sits right of Reset (`onHome`, default `{}`), off while a cut holds the screen. `check-task T07
--device --on phone3`: JVM 87/87, device 12/13 plus the bench skipped; the extended device case and the Home JVM case
each failed on their planted faults. Not verified: a real finger; TalkBack reading the glyphs and Home; the tablet; a cut
made zoomed in on screen (the strip is outside the clip by construction); Home through the app (T10's wiring). Left as
known: the portrait top bar cuts the title to "2 pict..." with eight items (TalkBack hears the whole title).

M13 addendum (2026-12-18): the pair now sits 8 dp off the picture's top or right edge on screen (clipped to the viewport),
falling into the strip only when the picture reaches it or its edge is off screen; the portrait title shows only when it
fits whole (empty slot on a phone in portrait, "2 pictures" in landscape). `check-task T07 --device --on phone3`: JVM
91/91, device 12/13 plus the bench skipped; the stricter device assertion failed on the M13 placement first. Not
verified: the zoomed fallback on screen (JVM only); TalkBack on the empty title slot.

Version 1.2 part 2 (M10, ED-10 and ED-11 on the join, 2026-12-18): a Preview button beside Next opens T13's page on the
committed join (never the pending cut), and Back leaves the join and history unchanged. T13's loupe shows on every trim
handle while it is dragged, with the cut line at its centre, and moves right near the left edge and below near the top.
The pending handle now sits on the line it cuts. `check-task T07 --device --on phone3`: JVM 75/75, device 11/11; both new
checks failed on their planted faults. Not verified:
- the loupe's sharper detail on a large picture (not drawn on the small test cards);
- the dark theme;
- a real finger;
- TalkBack on the eye and the page;
- the tablet.

Version 1.2 part 1 (M9, JN-9, 2026-12-18): cut, then confirm. A trim handle's drag (seam, end, or the selected picture's
four) now leaves the committed layout on screen, shades the part to cut and lifts into an X and a checkmark above the
handle; the checkmark is one history step through the trim path, and the X, Back and Undo drop the cut. While a cut is
pending, the join's controls are disabled and only its own handle shows. `check-task T07 --device --on phone3`: JVM 73/73,
device 11/11; the new device case failed on each of three planted faults. Not verified: the dark theme; fill and fit modes
on screen (JVM covers fit); a real finger; TalkBack reading the two buttons; a real rotation (only the host's Recreate, the
same view model); process death (the cut is not in `history`, so it cannot be persisted: by construction, not run).
**Part 2 seam:** the overlay comment in `JoinViewport` (the loupe: `vm.cutDrag != null`, `vm.cutFinger`,
`CutGeometry.focus`, line kind from the cut's edge), the top bar comment in `JoinScreen` (Preview, `vm.canPreview`), and
`CutButtons`' icons (swap in T13's accept and drop).

Version 1.1 review repairs (M8, 2026-12-18, 10:14 to 10:25 by the clock): findings 5 and 6 repaired, each with a JVM test
seen to fail on the code as it stood (`HandleRangeTest`, `ExclusionBudgetTest`). A handle now shows only when a drag can
move it, by the drag's own floor, and the zoom hint counts only handles a closer zoom would reach; the back-gesture
allowance goes to on-screen handles nearest the edge. `check-task T07 --device --on phone`: JVM 64/64, device 10/10. The
zoom hint was seen on screen this time (`pb.scene=narrow`, Row, portrait). Not verified: the real back gesture against
the strips in the reviewer's zoomed, panned 3x3 (one-pointer scripted input cannot pinch there); a real finger. Left as
known: after an edge is dragged to the floor at fit, the picture's opposite handle hides until the user zooms in.

Version 1.1 fixes (M7, 2026-12-18, 09:25 to 09:41 by the clock): R1, R2, R3 repaired, each with a JVM test seen to fail on the old
code; P 3.3, the 3x3 and P 2.8 done with before and after screenshots. `check-task T07 --device --on phone`: JVM 59/59,
device 10/10. Not verified: the zoom hint on screen (no fit layout here drops a handle; the count is JVM-tested); the
report's "hidden handles still trim" (not reproduced); a real finger on the 14 to 19 dp pills; the dark theme with the
new pills; the release build. Left: [2.7] (JN-6, by design); 36 handles in a 3x3 remain (each is a trim a user may
need), only smaller and at the edges.

Done 2026-12-17, in about 3.5 hours. Every milestone is built and checked: the one-surface gesture rule (pure arbiter, 12
unit cases, tried on the emulator), the reducer and history, the screen with all of M3's controls, "Trim empty space"
with preview, tolerance, one seam or all, refinement on full-resolution strips and one undo step, and the cap notice.
`check-task T07 --device`: JVM 31/31, device 7/7; each device case seen to fail on its planted fault.

Not verified, and why:
- How the gestures feel under a real finger (long-press delay, handle reach on small cells, a 3x3 reorder on a phone): the
  emulator takes scripted input only. Human check.
- The back gesture on a real edge swipe: `input motionevent` and UiAutomation injection may not go through the system
  gesture navigation the way a finger does, so the `systemGestureExclusion` boxes are untested against a real back swipe
  (a crop handle 40 px from the edge dragged inward worked and the activity stayed open).
- A tablet or a wide window other than phone landscape (which is already "beside"): the tablet AVD is not this task's.
- The real system picker (`pb.picker=system`): wired, not opened; the cases use `FakePicturePicker`.
- A result arriving after a rotation for Replace: `pendingReplace` lives in the ViewModel, but no check rotates mid-pick.
- Process death: T10 builds the ViewModel from the restored history (D-28); not exercised here.
- The empty-space preview on real screenshots and on dark pictures (human check, `architecture.md` §6).
- PF-3 frame times: not measured (the phone suite's).

Fixes before review (2026-12-17): J-1 to J-7 done or shown already true (Progress). Not verified there: a Replace pick
on the real system picker with a picture in the library (phone3 has none; the picker's own log showed
`selectionLimit=1`); the J-4 replay through the app's real navigation to the editor and back (seen through the host's
Recreate, which composes the screen again over the same ViewModel, the same mechanism); a restored session from the app
(the JVM case covers that nothing changes the mode on load).

Left as known limits: in fill mode a seam handle moves less than the finger (T03's shared cell aspect; the label shows
the trim); a commit that changes the canvas refits the viewport unless a handle drag began zoomed in (layout buttons,
gap, undo refit to fit).

Version 1.1 (M6, 2026-12-18): JN-8's end handles (`HandleKind.END` on every outer edge the layout's slots give, rows
and columns at their two ends only, no selection needed, trimmed through the seam handles' own drag) and ED-9's Reset in
the join top bar (one history step, Undo takes it back). `check-task T07 --device --on phone3`: JVM 51/51, device
10/10; each new device case seen to fail on its planted fault. Not verified: a real finger on the end handles and a real
back swipe (scripted input only, though an injected edge swipe did take the back gesture outside a strip and not inside
one); a tablet or a wide window; Reset through the app's own process-death restore (the codec round trip is checked here,
the app's path is T10's); the dark theme with the end handles (not looked at). Left as known: a 3x3 on a phone shows 36
handles, four in every cell, crowded in landscape; in fill mode an end handle, like a seam handle, moves less than the
finger.

**M11 (v1.2 review repairs, 2026-12-18).** Findings 1, 2, 6, 9, 12 (named paths), 13 repaired with tests that failed first;
3 needed nothing here after T13's repair; stranger S1 to S3 done and looked at. A Fill cut never shows a shaded or hidden
pixel and is flush with its line; it is all of the unshaded part only where the picture's margins allow, because Fill's
common cell aspect follows the trims (recorded above for the operator). Not verified: the stranger's own Files photos on
the phone; the remaining v1.1 allocations in `drawJoin`.
