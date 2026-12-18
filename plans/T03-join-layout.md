---
id: T03-join-layout
title: Join layout and empty-space detection
status: draft        # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T00]
owns:
  - plans/T03-join-layout.md
  - core/join/src/**
reads:
  - architecture.md
  - AGENTS.md
  - core/model/**
  - contracts/**
  - ui/common/**
  - testing/**
  - docs/BRIEF.md
  - plans/T00-foundation.md
  - plans/T04-imaging.md
  - plans/T07-join-screen.md
updated: 2026-12-17
---

# T03: Join layout and empty-space detection

## 1. Purpose

The maths behind JN-1, JN-3, JN-4, JN-6, JN-7 and PF-2: from a `JoinDoc` to the canvas size and each cell's rectangles for every layout and grid mode, with trims, gap, border and the pixel cap; and finding near-uniform bands along edges that face a seam. Pure Kotlin, proven by unit tests; the join screen (T07) and the export (T04) are its users.

What T07's user will see because of it: the layouts that suit the number of pictures chosen; rows and columns that line pictures up uncropped; grids that fill, fit or pack tight; seams with handles that trim the picture on the side dragged and close the layout up; blank margins found and shown; and, when a join would pass the pixel cap, the dimensions it will be saved at. What T04 gets: integer rectangles that tile the canvas with no overlap and no one-pixel crack.

## 2. Context and orientation

- Module `core/join`, Kotlin JVM, no Android plugin, depends only on `core/model` (`architecture.md` §3.2). T00 is done: the module's `build.gradle.kts` exists with JUnit 4 for tests; `JoinDoc`, `JoinCell`, `JoinGrid`, `GridMode`, `Trim`, `FillOffset`, `JoinLayout`, `CellPlacement`, `IntRect`, `IntSize`, `RectD`, `PixelGrid`, `Pixels` and `Limits` exist in `core/model` with the shapes of `plans/T00-foundation.md` §4.2.1, §4.2.6, §4.2.7 and §4.2.11. This task writes only `core/join/src/main/kotlin/**` and `core/join/src/test/kotlin/**`. Package `com.highsierralabs.photobench.core.join`.
- The main source runs on Android API 29: Kotlin standard library and `kotlin.math` only; no `java.awt`, no `javax.*`, no JDK API newer than API 29. Tests may use `java.awt.image` and `javax.imageio` (headless).
- Pixel sizes in a `JoinDoc` are the **upright** sizes (EXIF orientation applied, as T04 decodes), and trims and source rectangles are in those upright pixels. A cell's size is `cell.source.size` (`JoinCell(id, source: SourceRef.File, trim, fill)`); the maths reads only that size, never the file.
- Who calls `layout`: T07 on its screen; T10 when it turns T07's `JoinDoc` into the editor's source, `SourceRef.Join(doc, layout(doc))` (the layout travels inside the ref, T00 D-T00-21, so `imaging` needs no layout seam); T04 draws the `JoinLayout` it is handed and never calls this module.

### 2.1 Terms and the rules decided here

- **Grid notation is rows x columns**, as the brief's "a row of 2 to 4 (1x2, 1x3, 1x4)": `2x3` is two rows of three, `3x2` three rows of two. A row of `n` is `1xn`, a column `nx1`. Cells are in reading order (row by row, left to right) and the doc's cell list is that order.
- **Which layouts are offered for `n` pictures** (JN-1, the orchestrator's decision): a row `1xn` or a column `nx1` needs exactly `n` (2 to 4); a grid `r x c` from {2x2, 2x3, 3x2, 3x3} fits `n` when `(r - 1) * c < n <= r * c`, so no row is wholly empty. Nine is the maximum. That gives: 2: `1x2, 2x1`; 3: `1x3, 3x1, 2x2`; 4: `2x2, 1x4, 4x1, 2x3`; 5: `2x3, 3x2`; 6: `2x3, 3x2`; 7, 8, 9: `3x3`. The first in each list is the default. 0, 1 and more than 9: none.
- **A short last row** (5 in a `2x3`, 7 in a `3x3`): in fill and fit modes the cells stay in their grid positions in reading order and each empty slot (at the end of the last row) is background colour; the layout lists the empty slots so T07 can draw its "+" there. In tight mode there is no empty cell: the short last row, like every row, is scaled to the full width.
- **Rows and columns are tight layouts of one row or one column**: a `1xn` scales every picture to a common height and an `nx1` to a common width, uncropped (JN-3), whatever the grid mode says. Fill, fit and tight apply to the four grids.
- **Natural size** (§5): a row takes the tallest trimmed picture's height, a column the widest one's width; a tight grid takes the narrowest content width at which no picture is shown below its own resolution; fill and fit grids take the cell size at which no picture is shown below its own resolution (below). Then the cap applies.
- **Gap and border** (JN-4) are output pixels of the joined picture. The border, when on, has the gap's width. When the cap applies, picture content shrinks and gap and border stay as set.
- **Pixel cap** (PF-2): `Limits.PIXEL_CAP` (64,000,000, §5) on `width x height` and `Limits.MAX_SIDE` on each side. The layout reports the natural size, the capped canvas and the scale applied, so T07 and T08 can say so before saving.
- **Trim** (JN-6): source pixels removed from each edge of a cell's upright picture, applied before layout, so the layout closes up. At least one source pixel always remains on each axis; a trim that would leave less is clamped when laid out (the doc is not changed by layout).
- **Fill offset** (JN-3): per cell, `x` and `y` in [-1, 1]: where the crop window sits within the slack; 0 centred, -1 left or top, +1 right or bottom. Unit-free, so it survives trims and layout changes.
- **Seam**: a boundary between two neighbouring cells, with the facing edge on each side (`CellEdge`). Two cells in one row and next to each other share a vertical seam; two cells in consecutive rows whose slots overlap horizontally share a horizontal seam over that overlap (in tight mode one picture's bottom can face several below it).
- **Empty-space detection** (JN-7, §5): along an edge, a line of pixels parallel to it is empty when at least 99% of its pixels are within the tolerance (default 12 of 255) of the edge colour; the band is the run of empty lines from the edge inward. Edge colour: the per-channel median of the outermost line. Within tolerance: every channel of A, R, G, B differs by at most the tolerance, and any two fully transparent pixels match whatever their colour.

## 3. Scope

- Owns `core/join/src/**` (main and test), and this plan.
- Read-only: `core/model/**` and the rest of the tree.
- Not here: the join screen, its gestures, reordering, add, remove, replace, the cap notice's wording (T07; T08 for the save sheet); drawing a join into pixels, decoding the reduced copy and the strips for detection (T04, through the `PixelGrid` interface below); colour-space choice for mixed sources (T04); the cap's value (`Limits`, T00).

## 4. Interfaces

Consumes from `core/model` (T00 §4.2.6, §4.2.7, §4.2.11): `JoinDoc(cells, grid, mode, gap, background, border)`, `JoinCell(id, source, trim, fill)`, `JoinGrid(rows, cols)`, `GridMode`, `Trim`, `FillOffset`, `JoinLayout(canvas, natural, scale, capped, cells, emptySlots)`, `CellPlacement(index, id, slot, dst, src)`, `IntRect`, `IntSize`, `RectD`, `Limits` (`PIXEL_CAP`, `MAX_SIDE`, `EMPTY_TOLERANCE`, `EMPTY_FRACTION`, `JOIN_MIN_CELLS`, `JOIN_MAX_CELLS`, `JOIN_MAX_GAP`), `PixelGrid`.

Provides, in `com.highsierralabs.photobench.core.join`, for T07 and T10 (T04 only draws the result), as top-level functions with the names T07's plan calls. Every function is pure and total (no exception, no NaN; an impossible input gives the nearest valid result as stated). Cells are addressed by their index in `doc.cells`; every result that names a cell also carries its stable `JoinCell.id`, which the maths never reads.

```kotlin
fun layoutsFor(n: Int): List<JoinGrid>                 // §2.1's table; first = default; empty for n < 2 or n > 9
fun isOffered(grid: JoinGrid, n: Int): Boolean
/** The layout. A count the grid does not fit is laid out in ceil(n / cols) rows (never throws); T07 should not pass one.
 *  n = 0: a canvas of max(1, 2*border) square with no cells. cap = Long.MAX_VALUE gives the natural layout (T07's "canvas"). */
fun layout(doc: JoinDoc, cap: Long = Limits.PIXEL_CAP, maxSide: Int = Limits.MAX_SIDE): JoinLayout
fun cellAt(layout: JoinLayout, x: Int, y: Int): Int    // index of the cell whose slot contains the canvas point, or -1

enum class Edge { LEFT, TOP, RIGHT, BOTTOM }
data class CellEdge(val cell: Int, val edge: Edge)
/** A seam segment on the canvas, in the middle of the gap (or on the shared line when the gap is 0). a is the left or upper side. */
data class Seam(val a: CellEdge, val b: CellEdge, val x0: Int, val y0: Int, val x1: Int, val y1: Int)

fun seams(doc: JoinDoc, layout: JoinLayout): List<Seam>
fun facingEdges(doc: JoinDoc, layout: JoinLayout, cell: Int): Set<Edge>   // edges of that cell that face a seam
/** The trim for a handle drag on any edge of a cell (a seam handle or the four-edge cell crop of JN-6). delta = the signed
 *  movement since the finger went down, in canvas px of `startLayout`, along the axis normal to the edge (positive right or down).
 *  Moving the edge into its picture trims; out of it untrims, never below 0. The start layout's scale holds for the whole gesture.
 *  Returns startDoc with that one trim changed. */
fun trimForDrag(startDoc: JoinDoc, cell: Int, edge: Edge, deltaCanvasPx: Double,
                startLayout: JoinLayout = layout(startDoc)): JoinDoc
/** The cell crop's limits: the largest trim each edge can take with the other three as they are (1 source px remains). */
fun trimLimits(doc: JoinDoc, cell: Int): Trim
/** Fill mode: the content follows the finger; returns startDoc with that cell's fill offset changed, clamped to FillOffset's [-1, 1]. */
fun fillForDrag(startDoc: JoinDoc, cell: Int, dx: Double, dy: Double, startLayout: JoinLayout = layout(startDoc)): JoinDoc

// PixelGrid (core/model, T00 §4.2.7): a picture's pixels read a line at a time, ARGB ints, not thread-safe:
//   val width: Int; val height: Int
//   fun readRow(y: Int, x0: Int, length: Int, out: IntArray); fun readColumn(x: Int, y0: Int, length: Int, out: IntArray)
// Pixels(width, height, argb, sourceSize: IntSize) implements it. T07 gets one from Imaging.loadPixels(ref, maxLongSide) (reduced,
// factor = width / sourceSize.width) and one per strip from Imaging.loadRegionPixels(ref, uprightRect) (full resolution);
// tests implement PixelGrid over IntArrays.

data class Bands(val left: Int, val top: Int, val right: Int, val bottom: Int, val uniformX: Boolean, val uniformY: Boolean)
data class Refined(val band: Int, val reachedEnd: Boolean)   // reachedEnd: every line of the strip was empty

/** Bands to trim inside `region` (grid pixels), examining only `edges`. Reads lines from each edge inward and stops at the
 *  first non-empty one. If an axis has no non-empty line, or its two bands would leave less than max(1, 1% of the side),
 *  both bands on it are 0 and uniformX/Y is true (a blank picture is not trimmed away). */
fun detectBands(grid: PixelGrid, region: IntRect, edges: Set<Edge>,
                tolerance: Int = Limits.EMPTY_TOLERANCE, fraction: Double = Limits.EMPTY_FRACTION): Bands
/** The coarse band on a reduced copy (factor f = reduced / original on that axis) shown as original pixels, for the preview. */
fun bandToOriginal(coarseBand: Int, factor: Double): Int
/** The strip of the original to decode to refine one edge (original pixels): from the region's edge inward,
 *  depth min(side, ceil((coarseBand + 1) / f) + 1), the region's full length along the edge. */
fun refineWindow(region: IntRect, edge: Edge, coarseBand: Int, factor: Double): IntRect
/** The same strip with its depth doubled, capped at the region. */
fun widenWindow(region: IntRect, edge: Edge, window: IntRect): IntRect
/** The exact band inside a decoded strip whose outer side is the region's edge, with the reference colour from the strip's
 *  outermost line. If reachedEnd and the window is shorter than the region, the caller widens and calls again; if the
 *  window already spans the region, the axis is blank and the band is 0. */
fun refineBand(strip: PixelGrid, edge: Edge,
               tolerance: Int = Limits.EMPTY_TOLERANCE, fraction: Double = Limits.EMPTY_FRACTION): Refined
```

T07's "limit reached and left" (its M1: rebase the start when a trim hits 0 or its limit, so a reversal answers at once) is done by T07 with these functions: when `trimForDrag` returns a clamped trim, T07 makes that doc its new start and resets its delta. `trimForDrag` itself is absolute (from the start and the total delta), so without a rebase the edge waits until the finger returns past the limit.

T07 turns `Bands` into trims (adding to the current trim of that cell, so the result can still be trimmed by hand and undone as one `JoinDoc` value). T04 draws each `CellPlacement`: background over the canvas, then `src` (upright source pixels, fractional) into `dst` (integer canvas pixels).

## 5. Plan of work

**M1. The tight engine: rows, columns and tight grids, crack-free.** Goal: the riskiest part, integer rectangles from real-valued scaling with no overlap, no crack and an exact right edge. Work: for each row `j` with pictures of trimmed size `(w_i, h_i)`, the aspect sum `S_j = sum(w_i / h_i)`; for a content width `Wc` (canvas width minus twice the border), row height `H_j = (Wc - (m_j - 1) * gap) / S_j`. Natural `Wc` = the largest over rows of `(m_j - 1) * gap + S_j * max(h_i in row j)`, rounded to the nearest pixel (no picture below its own resolution; for `1xn` this is the tallest picture's height, for `nx1` the widest picture's width). Placement: within a row, x edges by cumulative rounding of the exact positions (`left_k = border + k*gap + round(X_k)`), the last right edge forced to `border + Wc`; then any cell narrower than 1 px takes 1 px from its widest neighbour in the row. Row tops and bottoms likewise from cumulative heights. `src` = the trimmed rectangle. Proof: `RowColumnLayoutTest` — two pictures 4000x3000 and 3000x4000 in `1x2` give height 4000 and widths 5333 and 3000 (canvas 8333x4000, under the cap); `3x1` of 100x50, 50x100, 70x70 gives width 100 and heights 50, 200, 100; known small cases with gap 3 and border on. `TightGridTest`: a `2x2` of unlike shapes: every row ends at the same right edge, no picture distorted by more than 1 px, rows not aligned in columns (as JN-3 says). `LayoutCoverageTest`: for each case, an `IntArray` of the canvas counts how many `dst` rectangles cover each pixel: no count above 1; with gap 0 every pixel of the content area is covered exactly once; with gap > 0 the uncovered pixels are exactly the gap lines and the border. `LayoutRenderTest`: the same cases drawn with a distinct colour per cell into a `BufferedImage` and written under the module's build folder (`build/layouts/*.png`) for the executor to look at; the test reads the image back and checks each cell's colour fills its `dst` and appears nowhere else.

**M2. Fill and fit grids, short rows, the offered list.** Goal: JN-1's list and JN-3's other two modes. Work: `layoutsFor`/`isOffered` per §2.1. Cell aspect `A` = the geometric mean of the trimmed aspects (a starting value). Fill: cell height `Ch = max_i min(w_i / A, h_i)` (each picture covers the cell at a scale of at least 1), `Cw = round(A * Ch)`, picture scale `max(Cw / w, Ch / h)`, `src` = the window of size `(Cw, Ch) / scale` placed in the slack by the fill offset (`left = trimLeft + slackX * (1 + offset.x) / 2`). Fit: `Ch = max_i max(w_i / A, h_i)`, scale `min(Cw / w, Ch / h)`, `dst` centred in the slot by rounding, `src` = the trimmed rectangle. Slots at `border + k * (Cw + gap)`, `border + j * (Ch + gap)` for every grid position; cells fill them in reading order and the remaining slots of a short last row go into `JoinLayout.emptySlots` (background). Proof: `OfferedLayoutsTest` (the whole table of §2.1, 0 to 12 pictures, and `isOffered` false for 4 in `3x2`, 6 in `3x3`, 3 in `1x4`). `FillGridTest`: `src` inside the trimmed rectangle, `src` aspect equals the slot's within 1e-9, offsets -1, 0, +1 put the window at the left, centre, right of the slack; a picture already of the cell's aspect has no slack and ignores the offset. `FitGridTest`: `dst` inside its slot, touching it on at least one axis, aspect within 1 px of the picture's. `PartialGridTest`: 4 and 5 in `2x3`, 5 in `3x2`, 3 in `2x2`, 7 and 8 in `3x3`, in fill and fit: cells in reading order at their grid positions, every slot the common size, the empty slots listed at the end of the last row and covered by no `dst`, the canvas the full grid's size; in tight mode no empty slot and the short last row spans the full width; coverage as in M1.

**M3. Trims, gap, border, the cap, extreme shapes.** Goal: JN-4, JN-6's closing up, PF-2, and totality. Work: trims applied before everything, clamped to leave 1 px; gap clamped to [0, `Limits.JOIN_MAX_GAP`]; the cap: if the natural canvas passes `cap` pixels or `maxSide` on a side, search (bisection over the integer content width for tight, over the integer cell height for fill and fit) for the largest content that fits with gap and border kept; `scale` = the smallest ratio of a cell's capped `dst` to its natural `dst`; `capped = true`; `natural` kept. If even 1-px pictures with the set gap and border pass the cap, the gap is reduced until they fit and the layout says so through `capped` (a starting rule, logged when it is reached). Proof: `TrimLayoutTest` — trimming the right edge of cell 0 in a `1x3` by `t` source pixels reduces its `dst` width by `t * scale` (within 1 px), moves cells 1 and 2 left by the same, and leaves the canvas narrower by it (the layout closes up); trimming the top of the tallest picture lowers the common height; a four-edge trim gives exactly the trimmed rectangle as `src`. `GapBorderTest`: gap 0 (default), 1, 17; border on and off; canvas sizes stated by hand for small cases. `CapTest`: nine 8160x6120 pictures in `3x3` fill are capped under 64,000,000 pixels with `capped = true`, `natural` 24480x18360, the scale reported and every `dst` scaled by it within 1 px; a `1x4` of 20000x500 panoramas (80000x500, 40 MP, under the pixel cap) passes `maxSide` and is capped by side; a small cap (10,000) in a test gives a valid layout. `ExtremeShapesTest`: 1x1 pictures; 1x10000 next to 10000x1 in a row, a column and every grid mode; 1-px-wide trimmed remains; every `dst` at least 1x1, no overlap, canvas within the cap. `LayoutPropertyTest`: 5,000 seeded random docs (2 to 9 cells, sizes 1 to 9000 on each side, aspects to 1:200, random trims, offsets, gaps 0 to 50, border on or off, every offered grid and mode, caps from 10,000 to 64,000,000): coverage at most 1, `dst` inside the canvas, `src` inside the trimmed rectangle, canvas within cap and `maxSide`, `scale` in (0, 1], deterministic (the same doc gives the same layout).

**M4. The seam model and the drags, user cases first.** Goal: JN-6's handles and JN-3's per-cell crop position, as T07 will drive them. Work: `seams` (vertical seams between consecutive cells of a row; horizontal seams between cells of consecutive rows over each overlap of their slots; segment in the middle of the gap; an empty slot is not a cell and makes no seam); `facingEdges`; `trimForDrag` (the delta into the picture: `-delta` for a RIGHT or BOTTOM edge, `+delta` for LEFT or TOP; divided by the start layout's scale on that axis for that cell, rounded, added to the start trim, clamped to [0, `trimLimits`]); `trimLimits`; `fillForDrag` (offset change `-2 * d / (slack * scale)` on each axis with slack, clamped to [-1, 1]); `cellAt`. Proof: `SeamModelTest` — counts and pairs for every offered layout (a `1x3` has 2 vertical seams; a `2x2` fill has 2 vertical and 2 horizontal; 3 in a `2x2` fill has 1 vertical and 1 horizontal seam, and the top-right cell's bottom faces the empty slot, not a seam; a tight `2x2` whose rows do not line up gives the overlapping pairs; in tight mode a short last row faces every cell above it that it overlaps); outer edges face no seam; every result carries the cells' ids. `SeamDragTest`, each for a row, a column and a tight grid: a short drag (3 px) trims `round(3 / scale)` source px; a slow drag (the same 200 px in 100 steps, each computed from the start) equals one step; a reversal (in 150 and back to 0) returns the start trim; a drag outward from an untrimmed edge leaves trim 0; a drag past the limit stops 1 px short of the opposite trim and follows the finger again when it comes back; restarting from the clamped doc with a zero delta (T07's rebase) and reversing answers at once; a drag on side `a` never changes side `b`'s trim; the four-edge cell crop on a cell with no seam on an edge trims that edge the same way; with `startLayout` the natural layout (`cap = Long.MAX_VALUE`) and with the capped layout, the same finger movement on screen gives the same trim when the screen scale is accounted for. `FillDragTest`: dragging right moves the window left; the limits -1 and +1 hold; no slack, no change.

**M5. Empty-space detection and its refinement.** Goal: JN-7's finding of bands, exact to the pixel on the original. Work: `detectBands` per §2.1 (one `IntArray` line buffer reused; lines read from the edge inward, stopping at the first non-empty); `bandToOriginal` (`round(band / factor)`); `refineWindow`; `widenWindow`; `refineBand` (detect on the strip from its outer side inward, with the reference colour taken from the original's own outermost line). The caller's loop is: window, decode, refine, and while `reachedEnd` and the window is shorter than the region, widen and refine again. Coarse uncertainty: one reduced pixel mixes `1 / f` original lines, so a coarse band `b` places the true edge within `[b / f - 1/f - 1, (b + 1) / f + 1]`; the first window reaches past that, and the lines nearer the edge are re-read at full resolution too, because a hairline averaged away in the reduced copy is content in the original. A coarse band of 0 still gets a window of `ceil(1 / f) + 1` lines, so a border thinner than one reduced pixel is found. Proof: `EmptySpaceTest` — plain white margins of 0, 1, 37 px on each edge; letterbox bars (black top and bottom of a 1920x1080 frame) found on TOP and BOTTOM in a column layout's facing edges; a noisy band (seeded noise of amplitude 8, inside tolerance 12) found, and of amplitude 20 not found; exactly 1% of a line off-colour still empty, 1% plus one pixel not; a picture with no margin gives 0; a margin on an edge that faces no seam is not examined (the edges passed come from `facingEdges` of a `1x2`: the left cell's left margin is left alone); a gradient margin stops where it leaves the tolerance of the outermost line's colour; a blank picture gives 0 and `uniformX/Y`; a picture whose left half is white and right half black, examined on both edges, gives 0 and `uniformX`; transparent margins with differing RGB are found; 1x1 and 1xN grids. `RefinementTest`: for 2,000 seeded cases (original up to 2400x1080, margins 0 to 300 px, a hairline at a random depth in some, reduced copies made in the test by box averaging at factors 1/2 to 1/16): the window-refine-widen loop gives exactly what `detectBands` gives on the original for that edge, every time; for plain and noisy (inside tolerance) margins without a gradient the first window suffices (no widening); a 2-px border at factor 1/8 (coarse band 0) is found. `DetectionSpeedTest`: a 1080x2400 grid, four edges, margins of 120 px: under 30 ms on this PC (a starting value; a tripwire).

## 6. Validation and acceptance

Commands (each Gradle call preceded, in the same shell call, by `export JAVA_HOME="C:/Program Files/Android/Android Studio/jbr"`):

- `node scripts/check-task.mjs T03` exits 0.
- `./gradlew :core:join:test --tests "*.RowColumnLayoutTest"`, and likewise `TightGridTest`, `LayoutCoverageTest`, `LayoutRenderTest`, `OfferedLayoutsTest`, `FillGridTest`, `FitGridTest`, `PartialGridTest`, `TrimLayoutTest`, `GapBorderTest`, `CapTest`, `ExtremeShapesTest`, `LayoutPropertyTest`, `SeamModelTest`, `SeamDragTest`, `FillDragTest`, `EmptySpaceTest`, `RefinementTest`, `DetectionSpeedTest`: each passes. The module's suite finishes in under 60 s.
- A search of `core/join/src/main` for `java.awt` and `javax.` finds nothing.
- The executor opens the images `LayoutRenderTest` wrote (a `1x3` of unlike shapes, a `2x3` fill with 5 pictures, a tight `3x3` with 7, a fit `2x2` with gap 12 and border, a capped `3x3`) and writes in Progress what each shows: cells where the maths says, background only in gaps, border, letterbox and empty slots, nothing overlapping, no crack.

Device cases: none in this task. The device checks of JN-1, JN-3, JN-4, JN-6, JN-7 and PF-2 in `architecture.md` §6 (coloured cards exported with each colour in its rectangle, a seam drag on a ruled card, bands shown and removed, the cap notice) belong to T07 and T04 and use this module. What the user will see is read here as rendered layout images and coverage counts.

Human checks: the images above, by the executor. Whether an empty slot at the end of a short last row looks right (T07 draws a "+" there), and whether the offered layouts and the default suit real pictures, are judged on the join screen in T07 and in the orchestrator's inspection.

## 7. Idempotence and recovery

Pure and seeded; re-runs give identical results. Only the module's build folder is written (`.tmp/T03/build` through `check-task`, including `build/layouts/`); delete it to start clean. A failing random case prints its seed and the doc in a readable form so it can be pinned as a named case.

## 8. Progress

- [ ] M1 The tight engine: rows, columns and tight grids, crack-free
- [ ] M2 Fill and fit grids, short rows, the offered list
- [ ] M3 Trims, gap, border, the cap, extreme shapes
- [ ] M4 The seam model and the drags, user cases first
- [ ] M5 Empty-space detection and its refinement

Failed repairs: none

## 9. Surprises and discoveries

None yet.

## 10. Decision log

- 2026-12-17: A grid fits `n` when `(rows - 1) * cols < n <= rows * cols`; rows and columns need exactly `n`; nine at most. In fill and fit an empty slot is background at its grid position; in tight mode the short last row is scaled to the full width. Reason: the orchestrator's decision (JN-1), shared with T07. It replaces this plan's first rule (fewer empty slots than the shorter side, short row centred).
- 2026-12-17: Function names follow T07's plan (`layoutsFor`, `layout`, `seams`, `trimForDrag`, `detectBands`, `refineBand`), so T07 needs no mapping. `trimForDrag` takes a scalar delta along the edge's normal and an optional start layout (default: the capped layout of the start doc), so T07 may work in the natural canvas or the capped one.
- 2026-12-17: Rows and columns are computed as tight layouts of one row or one column. Reason: the tight rule for one row is exactly "common height, uncropped", and for one column exactly "common width"; one engine, one set of rounding rules.
- 2026-12-17: Positions are rounded cumulatively and the last edge is forced, rather than rounding each width. Reason: no crack and no overlap by construction; distortion at most 1 px per cell.
- 2026-12-17: Natural size for grids: no picture is shown below its own resolution (fill: the cell each picture covers at scale 1; fit: the cell each fits at scale 1; tight: the narrowest width at which every row's tallest picture keeps its height). Reason: §5 states the rule only for rows and columns; this extends its reason ("no detail is thrown away before the cap") to grids. The cap then usually decides the size.
- 2026-12-17: Fill and fit cell aspect = the geometric mean of the trimmed aspects. Reason: a neutral middle between landscape and portrait pictures; a starting value, and T07 may ask for a choice later through a contract change.
- 2026-12-17: Gap and border are output pixels and are not scaled by the cap. Reason: the user sets them as a width in the saved picture.
- 2026-12-17: Fill offsets are unit-free in [-1, 1]. Reason: they stay meaningful when trims, the layout or the cap change.
- 2026-12-17: Drags are computed from the gesture's start doc and start layout with the total delta. Reason: slow equals fast, a reversal returns exactly, and the mapping does not shift while the layout recloses under the finger.
- 2026-12-17: Refinement re-reads every line from the edge at full resolution (lazily, stopping at the first non-empty line), bounded by the coarse result plus its uncertainty. Reason: averaging in the reduced copy can hide a hairline; the result must equal full-resolution detection, which `RefinementTest` checks exactly.
- 2026-12-17: A blank axis (no non-empty line, or bands that would meet) is not trimmed and is flagged. Reason: removing a whole picture is never what "trim empty space" means.
- 2026-12-17 (plan aligned with T00's contracts): a cell is `JoinCell(id, source: SourceRef.File, trim, fill)` and its size is `source.size` (the first draft had a `StoredFileRef` and a separate size); `Pixels` carries `sourceSize: IntSize`; T07's pixel access is `Imaging.loadPixels` and `loadRegionPixels`. The layout travels to the editor and the export inside `SourceRef.Join(doc, layout)`, computed by T10 with `layout(doc)`.
- 2026-12-17: Starting values the executor may move with an entry here: tolerance 12 and 99% (from §5), the reference colour as the per-channel median of the outermost line, the 1% minimum kept on a blank axis, `JOIN_MAX_GAP` 1,000 px, the 1-px minimum remaining after a trim, the speed tripwire of 30 ms.

## 11. Contract change requests

Filed at planning; all five were folded into T00's plan (2026-12-17), with T07's requests 1 to 3. Each request's fate is at its start. None open. (T01's CCR-1.1, CCR-1.3 and CCR-1.4, also folded, cover the package root, `IntRect`, `IntSize`, `RectD`, `PIXEL_CAP` and `MAX_SIDE`.)

- **CCR-3.1** [folded (T00 §4.2.6) as `JoinCell(id, source: SourceRef.File, trim, fill)`: the `file: StoredFileRef` and `size` fields became one `source`, whose `size` is the upright size] **(`core/model`, `JoinDoc.kt`):** `JoinCell(id: String /* stable, unique within the doc, kept by move and swap; a replaced picture gets a new id */, file: StoredFileRef, size: IntSize /* upright, orientation applied */, trim: Trim, fill: FillOffset)` (the id is T07's request 1, the same field); `Trim(left, top, right, bottom: Int)` in upright source pixels, default 0; `FillOffset(x: Double, y: Double)` in [-1, 1], default 0; `JoinGrid(rows: Int, cols: Int)` (rows x columns; `1xn` is a row, `nx1` a column); `enum class GridMode { FILL, FIT, TIGHT }`; `JoinDoc(cells: List<JoinCell>, grid: JoinGrid, mode: GridMode, gap: Int, background: Int /* ARGB */, border: Boolean)`, gap default 0 (JN-4). Why: §4 names the fields without units or meaning; T03, T04 and T07 must agree on them, and the session codec must store them.
- **CCR-3.2** [folded (T00 §4.2.6), as asked; T07's request 2 with it] **(`core/model`, `JoinDoc.kt`, the result):** `JoinLayout(canvas: IntSize /* after the cap: the output size */, natural: IntSize, scale: Double, capped: Boolean, cells: List<CellPlacement>, emptySlots: List<IntRect>)` and `CellPlacement(index: Int, id: String, slot: IntRect, dst: IntRect, src: RectD)`; `slot` is the cell's box in the grid (equal to `dst` except in fit mode); `emptySlots` are the background slots of a short last row in fill and fit. This is T07's request 2 (natural size, output size, scale): fold as one. Why: PF-2's notice needs the natural size and the scale; fit mode's letterbox and T07's hit-testing need the slot; T07 draws a "+" in an empty slot; fill's sub-pixel crop window needs a fractional source rectangle.
- **CCR-3.3** [folded (T00 §4.2.11), with `JOIN_MIN_CELLS = 2` beside it] **(`core/model`, `Limits.kt`):** `EMPTY_TOLERANCE: Int = 12`, `EMPTY_FRACTION: Double = 0.99` (§5), `JOIN_MAX_GAP: Int = 1_000`, `JOIN_MAX_CELLS: Int = 9`. Why: one place for §5's starting values and the join's bounds.
- **CCR-3.4** [folded (T00 §4.2.7) as `PixelGrid` and `Pixels(width, height, argb, sourceSize: IntSize)` (one size field instead of `sourceWidth`, `sourceHeight`)] **(`core/model`, new `PixelGrid.kt`):** the interface `PixelGrid { val width: Int; val height: Int; fun readRow(y: Int, x0: Int, length: Int, out: IntArray); fun readColumn(x: Int, y0: Int, length: Int, out: IntArray) }`, ARGB ints; plus T07's `Pixels(width, height, argb: IntArray, sourceWidth, sourceHeight)` in the same file, implementing `PixelGrid`. Why: `contracts` (CCR-3.5) must name it, and §3.2 lets `contracts` depend on `core/model` only, not on `core/join`.
- **CCR-3.5** [folded (T00 §4.4.3) as `Imaging.loadPixels(ref: SourceRef.File, maxLongSide): Pixels` and `loadRegionPixels(ref: SourceRef.File, uprightRect: IntRect): Pixels`; the factor on each axis is `width / sourceSize.width` and `height / sourceSize.height`] **(`contracts`, `Imaging.kt`):** T07's request 3, as T07 words it (`loadPixels(ref, maxLongSide): Pixels`, upright and reduced with a filtered step; `loadRegionPixels(ref, uprightRect): Pixels` at full resolution); fold the two as one. The reduction factor on each axis is `width / sourceWidth` and `height / sourceHeight`, which is what `bandToOriginal` and `refineWindow` take. Why: JN-7's coarse-then-refine needs both, and §4's `Imaging` row lists neither.

## 12. Outcomes and retrospective

Not started.
