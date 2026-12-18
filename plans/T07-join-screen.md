---
id: T07-join-screen
title: The join screen
status: draft        # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T00, T03, T04]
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
  - plans/T03-join-layout.md
  - plans/T04-imaging.md
updated: 2026-12-17
---

# T07: The join screen

## 1. Purpose

A user can lay several pictures out as a row, column or grid, reorder them by dragging or tapping, add, remove and replace, set gap, background and border, trim at any seam with handles, crop one cell on all four edges, and have empty space found and removed, then carry the result into the editor (JN-1 to JN-7, PF-2's notice).

## 2. Context and orientation

- **Module:** `feature/join` (Android library, Compose). Package `com.highsierralabs.photobench.feature.join` unless T00 names another; follow T00's convention.
- **Done before this task starts** (`depends_on`):
  - **T00:** the build, `core/model` (`JoinDoc`, `JoinLayout`, `History`, `Limits`), `contracts` (`Imaging`, `PictureSource`, `Services` and its composition local, the picker contract), `ui/common` (theme, the tools-under-or-beside layout, the zoomable viewport, the colour picker), `testing` (generated pictures, fakes, device helpers), `scripts` (`check-task.mjs`, `device.mjs`).
  - **T03 (`core/join`):** which layouts fit n pictures; `JoinDoc` to `JoinLayout` for every layout and grid mode with trims, gap, border and the cap; the seam list (each seam with the cells on each side); turning a handle drag into a trim; the four-edge cell crop's limits; the fill-offset range; empty-space detection on a pixel grid and its refinement. T03's plan had no body when this plan was written: the names below (`layoutsFor`, `layout`, `seams`, `trimForDrag`, `detectBands`, `refineBand`) stand for whatever T03 publishes. The executor uses T03's real names and records the mapping in the Decision log. T07 never re-implements any of that maths; a gap in it is a defect report to T03.
  - **T04 (`imaging`):** `Imaging.open` (copies a URI into the session, reads type, size, orientation), preview loading, export of a document whose source is a `JoinDoc`, and the pixel access this plan requests (§11). T04 also publishes a factory that builds the real `Services` for a debug host (assumed; see §11 and the report).
- **Terms.** *Canvas*: the join's natural pixel space before the cap (§5 "Join natural size"). *Cell*: one picture's slot. *Seam*: a line between two neighbouring cells; it has two *sides*, and each side faces one or more cells (one in rows, columns, fill and fit grids; possibly several across a horizontal seam in tight mode). *Seam handle*: one per cell per seam side; dragging it trims that cell's edge that faces the seam. *Cell crop*: four inward handles on a selected cell, one per edge. *Band*: a strip of near-uniform colour along a seam-facing edge (JN-7).
- **The design this screen sits in:** D-04 (a join is a picture source, nothing is flattened until the save), §3.3 (each committed change is a new immutable value pushed on the undo stack), PL-4 (the app persists the join's history; this screen hands it out), PL-1 (tools under the picture on narrow windows, beside on wide ones, §5's 600 dp rule, through `ui/common`).
- **Memory (PF-1):** up to 9 pictures of 50 MP each. The screen never decodes a full-resolution picture. It holds one preview per cell, sized by §10's decision, and, only while "Trim empty space" is open, one reduced pixel grid per cell plus at most one full-resolution strip at a time.

## 3. Scope

- **Owns:** `feature/join/src/**` (main, test, androidTest, and the module's debug host).
- **Read-only:** everything else. `feature/join/build.gradle.kts` is T00's.
- **Non-goals:**
  - The layout, trim, cap and detection maths (T03).
  - Drawing the join at full resolution and the save (T04, T08). The join screen draws its own preview from previews and T03's rectangles; WYSIWYG at full resolution (ED-7) is the editor's, where the join goes next (JN-5).
  - Launching the Photo Picker (T10 implements the picker contract); routing "Next" to the editor and persisting the session (T10).
  - The editor (T05); markup (T06).
  - The JN-5 device check (from the join screen into the editor, T10).

## 4. Interfaces

### Consumes

| From | What |
|---|---|
| `core/model` `JoinDoc.kt` | `JoinDoc`, its cells (stored file, pixel size, four trims, fill offset), layout kind and counts, grid mode, gap, background, border flag; `JoinLayout` (canvas size, per-cell source and destination rectangles) |
| `core/model` `History.kt` | The undo/redo stack over `JoinDoc` |
| `core/model` `Limits.kt` | Pixel cap, default empty-space tolerance (12), the 99% coverage figure |
| `core/join` (T03) | `layoutsFor(n)`, `layout(doc)` (with the cap result), `seams(doc, layout)`, `trimForDrag(startDoc, cell, edge, deltaCanvasPx)`, cell-crop limits, fill-offset range, `detectBands(...)`, `refineBand(...)` |
| `contracts` `Imaging.kt` | `open(uri)`, `loadPreview(ref, maxLongSide)`, and the pixel access requested in §11 |
| `contracts` picker contract | Ask the app for 1 to k pictures (add, replace); see §11 for the shape this plan relies on |
| `contracts` `Services.kt` | The composition local that provides the above |
| `ui/common` | Theme, the tools layout, the zoomable viewport (with the pointer-sharing behaviour of §11), colour picker, the number and dimension formats and the cap-notice wording (§11) |

### Provides (public API of `feature/join`, for T10)

- `object JoinStart { suspend fun fromUris(imaging: Imaging, uris: List<Uri>): JoinStartResult }`.
  `JoinStartResult(doc: JoinDoc?, refused: List<RefusedInput>)`: opens each URI in order (IN-3's order), builds a `JoinDoc` with T03's default layout for the count; `doc` is null when fewer than two pictures opened. `RefusedInput(uri, reason)` where `reason` is the `Imaging.open` failure (unsupported type, unreadable) so T10 can show IN-4's message.
- `class JoinViewModel : ViewModel`, built by `JoinViewModel.factory(services: Services, initial: History<JoinDoc>)`.
  - `val history: StateFlow<History<JoinDoc>>`: every committed change, for T10 to write to the session (PL-4). It changes only on a commit (finger up, slider released, a button), never per frame.
  - Survives rotation as a ViewModel. After process death T10 rebuilds it from the restored history; previews reload.
- `@Composable fun JoinScreen(viewModel: JoinViewModel, onNext: (JoinDoc) -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier)`.
  `onNext` receives the current `JoinDoc` (the app routes it to the editor, JN-5). `onBack` is the app's.
- Nothing else is public. The gesture arbiter, reducer and handle placement are `internal`.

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
| One, up before slop and timeout | A cell | Tap: selects the cell (cell crop handles and the cell bar appear); in swap mode, swaps with the selected cell | Selection outline; or the two pictures exchange places |
| One, up before slop and timeout | Background, gap, border, outside the canvas | Tap: clears selection, leaves swap mode | Outline goes |

Overlapping targets: the nearest handle centre wins; handles are hidden on a cell side shorter than 64 dp on screen (the user zooms in to reach them).

The work:
- `GestureArbiter`: a pure Kotlin state machine over a small event type of its own (pointer id, down/move/up/cancel, position in screen px, time in ms) and a hit-test callback (handle, cell, selected-fill-cell, background). Output: one of the gesture kinds above with start, update, end and cancel. No Compose types inside, so it is unit-tested on the JVM.
- A Compose adapter: one `pointerInput` on the content that feeds the arbiter and does not consume events when two pointers are down, so the viewport (T00's) gets the pinch. If T00's viewport cannot share pointers this way, that is the §11 request, not a local workaround.
- Drag-to-trim: the trim is computed from the total delta since the finger went down, in canvas pixels of the start layout, by T03's function, so it does not drift as the layout re-flows. When the trim hits a limit (zero, or T03's minimum picture size), the start is rebased so that reversing responds at once ("limit reached and left").
- A debug host (in `src/androidTest` or the debug source set, as T00's host convention says) that shows the join screen over four generated coloured cards, with real `Services` from T04's factory.
- Try on the phone emulator, the user-made cases first, through `node scripts/device.mjs input` (§11) and screenshots: a short drag (shorter than slop: must be a tap), a slow drag (pan before the timeout; reorder after it), a reversal mid-drag on a seam handle, a start from the screen edge and from the background, a drag cut off by a second finger and then resumed with one, a trim driven to its limit and back. Record what was seen under Surprises.

Proof: `GestureArbiterTest` passes with the cases named in §6; screenshots of each case in `.tmp/T07/m1/` were opened and what they show is written in Progress.

**M2. State, reducer and history.** Goal: every action is a pure change of `JoinDoc`, committed to `History` once per gesture.
- `JoinReducer` (pure): move (cell i to place j, the ones between shift), swap, add (up to 9; appended), remove (not below 2; the Remove button is disabled at 2 with "A join needs at least two pictures"), replace in place (trims reset, fill offset centred), set layout (only from `layoutsFor(n)`), grid mode, gap, background, border, apply trims, apply bands, reset a cell's crop.
- When the count changes and the current layout no longer fits, switch to T03's default for the new count and say so in a snackbar ("Layout changed to 3x3 for 7 pictures").
- Commits: finger up, slider released (`onValueChangeFinished`), a button. In-progress values are a preview `JoinDoc` held outside the history.
- Undo and redo buttons over `History`, disabled at the ends.
- Add and replace go through the picker contract; each returned URI goes through `Imaging.open`; a refused one shows IN-4's message and the rest are added. A pending add or replace is remembered in the ViewModel so a result arriving after rotation is applied.
- Cells need a stable id for reorder animation and for adding the same picture twice (§11).

Proof: `JoinReducerTest` passes; undo of every action restores the previous `JoinDoc` value exactly.

**M3. The screen.** Goal: JN-1 to JN-4 and JN-6 visible and working.
- Preview: draws each cell's preview into its destination rectangle from `JoinLayout`, mapped to screen by the viewport's matrix; background colour in gaps and border; empty slots of a grid (when T03's fit for the count leaves one) drawn as background with a "+" that adds a picture.
- Previews: `Imaging.loadPreview` per cell at the long side chosen in §10, loaded off the main thread, cached by cell id, released on remove. While a preview loads, the cell shows its rectangle in a neutral tone.
- Controls (in the tools area from `ui/common`, under or beside per PL-1): layout chooser showing only `layoutsFor(n)` as small diagrams; grid mode (fill, fit, tight) shown for grids only; gap slider (0 to the maximum in §10, in canvas pixels, the value shown); background colour (`ui/common` picker); border switch, enabled when the gap is above zero; Add; Undo, Redo; "Trim empty space"; Next.
- Selection: a tapped cell shows its four cell-crop handles and a cell bar: Replace, Remove, Swap, Reset crop, and in fill mode a note "Drag to position". Swap enters swap mode ("Tap the picture to swap with"; Cancel); the next tap on another cell swaps them.
- Seam handles on every seam side of every cell (from T03's seam list), drawn as pills just off the seam line on their own side, so the two handles of one seam sit side by side; a label during the drag.
- Cap notice (PF-2): when T03's layout reports the canvas over the cap, a line under the preview: the wording from `ui/common` with the natural and the scaled dimensions. It updates as the layout changes.
- Next: `onNext(history.current)`.

Proof: on the debug host, screenshots at phone portrait and landscape and on a wide window (the tablet AVD only if the orchestrator has it running; otherwise a wide-window override in a test) were opened; each control was used once and the result seen; the device cases JN-1/3/4, JN-2 and JN-6 of §6 pass.

**M4. Trim empty space (JN-7).** Goal: find, preview, apply for one seam or all, undo.
- Opening the panel asks T04 for a reduced pixel grid of each cell (§11) and runs T03's detection on them at the current tolerance. Bands are drawn over the preview as hatched red strips, with a count ("Found 3 bands on 2 seams").
- Tolerance slider (0 to 64, default from `Limits`); moving it re-runs detection on the reduced grids only (fast, pure).
- "Apply to all", or tap a seam to select it and "Apply to this seam". Applying refines each band to the pixel on a full-resolution strip of that edge (§11), one strip at a time, with a progress line, then commits one history entry. Cancel leaves the doc untouched.
- Nothing found: "No empty space found at tolerance 12."
- The result is ordinary trims, so the handles of M3 still adjust it (JN-7's last clause).
- The grids are released when the panel closes.

Proof: `JoinEmptySpaceTest` passes; a screenshot of the preview over a card with a white margin shows the hatched band where the margin is.

**M5. Acceptance.** All §6 cases; each device case seen to fail on its planted fault; memory probe; the human-check list handed to the orchestrator in the report.

## 6. Validation and acceptance

- `node scripts/check-task.mjs T07` exits 0 (compile and JVM tests).
- `node scripts/check-task.mjs T07 --device` exits 0 on the phone AVD.

**JVM unit tests** (fast, outside the case count):

- `GestureArbiterTest`: `tapUnderSlopIsTap`, `shortDragUnderSlopIsTap`, `slowDragBeforeTimeoutIsPan`, `holdThenMoveIsReorder`, `handleWinsInsideTarget`, `nearestHandleWinsWhenTargetsOverlap`, `secondFingerCancelsHandleDragAndReverts`, `secondFingerCancelsReorder`, `liftAfterCancelThenOneFingerStartsFresh`, `startOnBackgroundIsPanOrDeselect`, `startAtScreenEdgeIsNotAHandleDragUnlessOnHandle`, `fillDragOnlyInsideSelectedFillCell`.
- `DragToTrimTest`: `trimFollowsTotalDelta`, `reversalReducesTrim`, `limitReachedThenReversedRespondsAtOnce`, `trimNeverBelowZero`.
- `JoinReducerTest`: each action and its undo; layout switch on count change; remove disabled at 2; add disabled at 9; replace keeps the place and resets trims.
- `HandlePlacementTest`: one handle per cell per seam side for every layout and grid mode (tight mode with several cells on one side of a horizontal seam); handles hidden below 64 dp.

**Device cases** (instrumented, phone AVD; budget per §6 of `architecture.md`, at most three per commitment). Every case uses generated pictures from `testing` and reads pixels: of the screen through Compose's `captureToImage`, or of the exported file through the real `Imaging.export`.

| Case | Commitment | Does and reads | Planted fault that must make it fail once |
|---|---|---|---|
| `JoinLayoutExportTest.coloredCardsExportInTheirRectangles` | JN-1, JN-3, JN-4 | Four cards of unlike shapes. Through the UI: checks the chooser shows exactly `layoutsFor(4)`; picks 2x2, mode fit, gap 40, a background colour, border on; Next; exports the received `JoinDoc`; probes each card's colour at its rectangle's centre, the background colour in the gap and the border, and the canvas size against `layout()` | The gap slider's value is ignored (gap always 0) |
| `JoinArrangeTest.dragAndTapSwapReorder` | JN-2 | Long-press and drag card 1 onto card 3; then tap card 2, Swap, tap card 4; screen colour probes at each cell's centre show the new order; undo twice restores the first order | The drop handler ignores the target and drops at the end |
| `JoinArrangeTest.addRemoveReplace` | JN-2 | Fake picker queued with one card: Add appends it; Remove on cell 2 removes it; Replace on cell 1 puts the queued card in place 1; screen probes after each | Replace appends instead of replacing in place |
| `JoinTrimTest.seamHandleTrimsFacingEdgeOnly` | JN-6 | Row of two cards, each with a ruled band (a distinct colour, 40 px) along every edge. Drags the left card's handle on the seam inward by more than 40 canvas px; exports: the left card's right band is gone, its left, top and bottom bands and the right card's bands are intact, and the canvas width shrank by the trim (no gap appeared). Then starts a second drag, adds a second finger mid-drag, and checks the trim reverted to the committed value | The handle trims the right card instead of the left |
| `JoinTrimTest.cellFourEdgeCrop` | JN-6 | Tap a cell, drag each of its four crop handles inward; export shows all four ruled bands of that card gone and the other card unchanged | The bottom handle writes the top trim |
| `JoinEmptySpaceTest.previewApplyUndo` | JN-7 | Row of three cards with white margins of known thickness on seam-facing edges, a noisy near-white band inside the tolerance on one, outside it on another, and a margin on an outer edge (must be left). Opens the panel: screen probe finds the hatch colour over each expected band and not over the outer margin; Apply to all; export shows the inner margins removed to the pixel and the outer one kept; undo; export shows them back | Apply does not push a history entry (undo restores nothing) |
| `JoinCapTest.noticeAndExportDimensions` | PF-2 (with PF-1's memory) | Nine generated 12 MP cards in 3x3 fill (about 108 MP natural, above the 64 MP cap of `Limits`; if the cap moves, the card size is derived from `Limits` so the canvas stays at least 1.5 times over). Reads the notice text on screen and compares its two sizes with `layout()`; exports and checks the file's dimensions equal the scaled ones. While the nine are on screen, the app's native heap is under the bound in §10 | The notice prints the natural size twice |

If the 12 MP export in `JoinCapTest` runs the emulator out of memory, that is a T04 finding (PF-1) reported with the numbers, not a reason to shrink the case.

**What must be seen** (screenshots opened by the executor, written in Progress): the join screen at phone portrait and landscape and on a wide window, in light and dark; a seam handle mid-drag; a lifted cell over a target; swap mode; the cell crop; the empty-space preview; the cap notice.

**Human checks:** how the gestures feel under a real finger (the long-press delay, handle reach on small cells, a reorder in a 3x3 on a phone); whether the hatched band preview reads clearly on light and dark pictures; whether the preview is sharp enough to trim by eye at fit zoom on 50 MP photos (the phone, operator's checklist); the empty-space preview on public-domain screenshots (the inspection named in `architecture.md` §6).

## 7. Idempotence and recovery

- Every check is re-runnable. Device cases create their pictures in the test's own cache and remove any exported file and MediaStore row they made.
- The debug host and the test APK install under the module's own package; reinstalling is harmless. Do not uninstall another package.
- Scratch in `.tmp/T07/`; deleting it loses only screenshots.
- A half-done change in `feature/join/src` affects no sibling (D-09); `check-task.mjs T07` is the way back to green.
- Never `connectedAndroidTest` or `connectedCheck` (`AGENTS.md` §3, "Devices and adb"): device cases run only through `check-task.mjs T07 --device`.
- Building a large test picture pixel by pixel is slow on the emulator (about 13 s for 50 MP, `AGENTS.md` §3): `JoinCapTest` builds its nine 12 MP cards once per run through `testing`'s fixture cache, not once per method.

## 8. Progress

- [ ] M1 Gesture arbitration on one surface
- [ ] M2 State, reducer and history
- [ ] M3 The screen
- [ ] M4 Trim empty space
- [ ] M5 Acceptance

Failed repairs: none

## 9. Surprises and discoveries

None yet.

## 10. Decision log

All numbers are starting values the executor may move with an entry here.

- 2026-12-17. Gesture rule as in M1: two fingers always zoom and cancel a one-finger gesture; handles win inside 48 dp; long-press (the platform's long-press timeout) starts a reorder; a drag before the timeout pans; a tap selects. Why: each gesture has one unambiguous start, and a cancel always reverts, so a stray second finger never leaves a half-trim.
- 2026-12-17. A tap on a cell selects it and shows its four-edge crop at once (JN-6 "a tap away"); tap-to-swap is "tap, Swap, tap". Why: a bare tap-tap swap would make every second tap that meant "select another cell" a swap. Undo covers mistakes either way; the operator may prefer the bare form (human check).
- 2026-12-17. Dragging a picture onto another moves it to that place and shifts the ones between; tap-to-swap exchanges two. Why: two ways that do the same thing would waste one; a move is what a list reorder means.
- 2026-12-17. The join screen draws its own preview from previews and T03's rectangles, not through T04's painter. Why: the rectangles are the same function the export uses, a 60 fps trim needs only `drawImage` per cell, and ED-7's painter-equality belongs to the editor the join goes to next (JN-5). Lost: one code path for preview and export on this screen.
- 2026-12-17. Preview long side per cell: 1,536 px for up to 4 pictures, 1,024 px for 5 to 9. Memory then stays near 28 MB for 9 previews (ARGB_8888). Native heap bound for `JoinCapTest`: 200 MB above the empty host.
- 2026-12-17. Handles hidden on a cell side under 64 dp on screen.
- 2026-12-17. Gap slider 0 to max(64, canvas short side / 10) canvas px, step 1.
- 2026-12-17. Detection on reduced grids of 512 px long side; refinement on a full-resolution strip whose depth is the coarse band plus two reduced pixels' worth on each side. Tolerance slider 0 to 64.
- 2026-12-17. Count limits: 2 to 9 pictures. Remove disabled at 2, Add at 9.
- 2026-12-17. When the count changes and the layout no longer fits, T03's default for the new count is chosen and a snackbar says so.

## 11. Contract change requests

State: proposed, to be folded into T00 before it runs.

1. **`core/model` `JoinDoc.kt`: a stable cell id.** `JoinDoc.Cell.id: String` (unique within the doc, kept by move, swap and replace's slot is a new id). Why: reorder animation, preview cache keys, and the same picture added twice.
2. **`core/model` `JoinLayout`: the cap result.** `JoinLayout.naturalSize` and `JoinLayout.outputSize` (after the cap) or a `capScale`, so the notice and the export agree. Why: PF-2's notice needs both sizes; if T03's result already carries them, this is void.
3. **`contracts` `Imaging.kt`: pixel access for detection.**
   - `suspend fun loadPixels(ref: SourceRef, maxLongSide: Int): Pixels`, where `Pixels(width: Int, height: Int, argb: IntArray, sourceWidth: Int, sourceHeight: Int)` is upright (orientation applied) and reduced with a filtered step.
   - `suspend fun loadRegionPixels(ref: SourceRef, uprightRect: IntRect): Pixels`, full resolution, the rectangle in upright source pixels (T04 maps it through the stored orientation; a region decoder where the format has one).
   Why: JN-7 is "found on a reduced copy and refined to the pixel on a strip of the original" (§5); previews may be hardware bitmaps that cannot be read; holding a full decode is ruled out by PF-1. `Pixels` may live in `core/model` so T03's grid interface can wrap it without Android.
4. **`contracts` picker contract.** `interface PicturePicker { suspend fun pickImages(maxItems: Int): List<Uri> }` in `Services`, implemented by T10 so that a pick started before a rotation still delivers to the surviving caller. Why: add and replace (JN-2) without the feature launching activities; the shape is needed now because §4 names no picker.
5. **`contracts` `Imaging.open` result.** Returns the stored ref with its upright pixel size, or a typed failure (`Unsupported(mimeType)`, `Unreadable`) whose message names the supported types (IN-4). Why: `JoinStart` and Add must report refusals without parsing strings.
6. **`ui/common` viewport: pointer sharing.** The zoomable viewport always takes two-pointer gestures (pinch and pan), takes one-pointer pan only from events the content left unconsumed, and gives the content its picture-to-screen matrix and a way to map screen to content coordinates. Why: M1's rule; the content must win single-finger gestures it recognises.
7. **`ui/common` wording helpers.** `Formats.dimensions(w, h)` ("8,160 x 6,120"), `Formats.megapixels(w, h)`, and `capNotice(natural: IntSize, output: IntSize): String` ("This join is 24,480 x 12,240 (300 MP). It will be saved at 11,313 x 5,656 to stay under the 64 MP limit.", the limit read from `Limits`). Why: the same notice appears here and in the save sheet (T08); one wording.
8. **`testing` fixtures.** Coloured cards of a given size and colour with a ruled band of a given colour and width on chosen edges; cards with uniform margins of given thickness on chosen edges, and noisy near-uniform bands at a given amplitude; 12 MP cards; all as content URIs with display names; a `FakePicturePicker` with a queue of URIs; a native-heap probe helper.
9. **`scripts/device.mjs input`.** `input --on phone tap x y`, `swipe x1 y1 x2 y2 ms`, `longpress x y ms`, and a scripted single-pointer path (`path x,y,t;x,y,t;...`, from `input motionevent DOWN/MOVE/UP`) for slow drags, reversals and pauses. Why: M1's user-made cases on the emulator without a bare `adb`.
10. **Build (T00, `feature/join/build.gradle.kts`):** `core/join`, `lifecycle-viewmodel-compose`, and `imaging` for the androidTest source set and debug host only. Why: T03's maths, the ViewModel, and real services in device cases.

## 12. Outcomes and retrospective

Not started.
