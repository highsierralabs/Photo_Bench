---
id: T01-geometry
title: Crop and straighten geometry
status: done         # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T00]
owns:
  - plans/T01-geometry.md
  - core/geometry/src/**
reads:
  - architecture.md
  - AGENTS.md
  - core/model/**
  - contracts/**
  - ui/common/**
  - testing/**
  - docs/BRIEF.md
  - plans/T00-foundation.md
  - plans/T05-editor.md
updated: 2026-12-17
---

# T01: Crop and straighten geometry

## 1. Purpose

The maths behind ED-1 to ED-4: a crop box that stays inside a turned picture under any preset, the largest upright rectangle when straightening, turning and flipping a crop, and resize arithmetic. Pure Kotlin, proven by unit tests; the editor (T05) is its user.

Nothing here is seen directly. What T05's user will see because of it: straightening that never shows a blank corner; with no crop of their own, the largest picture that fits (the largest area under Free, the largest of the preset's shape otherwise); a crop they drew by hand kept as drawn while it fits, and shrunk about its own centre when it no longer does, never swapped for the automatic one; handles that stop at the picture's edge and slide along it; a box that keeps its preset shape while dragged; a crop that follows the picture through a quarter turn or a flip; and resize figures that are exactly the dimensions the saved file will have.

## 2. Context and orientation

- Module `core/geometry`, Kotlin JVM, no Android plugin. It depends only on `core/model` (`architecture.md` §3.2). T00 has created the module's `build.gradle.kts` (JUnit 4 on the test classpath) and the contract types in `core/model`; this task writes only `core/geometry/src/main/kotlin/**` and `core/geometry/src/test/kotlin/**`. The package is `com.highsierralabs.photobench.core.geometry` (T00 §4, general rules).
- When this task starts T00 is done: `Geometry`, `Affine`, `Vec2`, `RectD`, `IntSize`, `EditDoc` and `Limits` exist in `core/model` with the shapes of `plans/T00-foundation.md` §4.2.1 to §4.2.4 and §4.2.11. T00 §4.2.3 states the conventions (y down, a positive angle clockwise on screen, flip first, then quarter turns, then straighten about the turned frame's centre, then the crop, then the scale), which agree with §2.1 below; the KDoc in the file wins if the two ever differ, and M1 checks §2.1's algebra against it. All geometry in `core/model` is `Double` (T00 D-T00-12).
- The user of this module is T05. Its plan (`plans/T05-editor.md` §2) calls the functions of §4 below by these names: `AspectPreset`, `CropHandle`, `GeometryOps.dragCrop`, `straighten`, `applyPreset`, `turn`, `flip`, `resetCrop`, `snap`, and `Resize`. T05 does its own on-screen hit-testing (`CropHitTest`) and its own angle stepping (integer tenths of a degree, `Limits.STRAIGHTEN_STEP_DEG`).
- The main source runs on Android API 29 as well as on the JVM. Use the Kotlin standard library and `kotlin.math` only: no `java.awt`, no `javax.*`, no JDK API newer than what API 29 has (no `Math.clamp`, no JDK 21 `List.removeFirst()`/`getFirst()`). Tests may use anything in the JDK, including `java.awt.geom` and `java.awt.image`.

### 2.1 Coordinate conventions (decided here; must agree with `core/model`'s `Geometry`)

- Pixels, y down, x right, origin at the top-left corner of a picture. Angles in degrees; a positive angle turns the picture **clockwise as seen on screen** (in y-down coordinates the matrix `[cos -sin; sin cos]`).
- **Source frame:** the stored picture after EXIF orientation is applied (the upright decode T04 produces), size `W x H`.
- **Oriented frame:** the source flipped horizontally if `flip` is set, then turned clockwise by `quarterTurns x 90` degrees (as matrices: the flip is applied to the point first). Its size is `W' x H'` (`W'=H`, `H'=W` for odd turns): `Geometry.turnedFrameSize(source)`; the map into it is `Geometry.sourceToOriented(source)`. "Original" aspect means `W'/H'`.
- **Crop frame = the oriented frame, axis-aligned with the screen** (T05's "turned frame"). The straightened picture `R` is the rectangle `[0,W'] x [0,H']` turned by the straighten angle `theta` about its centre `O = (W'/2, H'/2)`. The crop is an upright rectangle in this frame and must lie inside `R`. Output pixel `(0,0)` is the crop's top-left. A finger's delta on screen, mapped through the inverse of the frame-to-screen matrix, is a delta in this frame (T05 does that mapping).
- `sourceToOutput = translate(-crop.left, -crop.top) . rotate(theta about O) . orient(quarterTurns, flip)`; in the contract's notation (`a then b` applies `a` first) `Geometry.sourceToOutput(source) = sourceToTurned(source) then Affine.translate(-crop.left, -crop.top)`, with `sourceToTurned = sourceToOriented then Affine.rotateDegrees(angleDeg, W'/2, H'/2)`. The output scale (resize) is `EditDoc.scaleX/scaleY`, not part of `Geometry`.
- **User operations as group algebra** (D4, the symmetries of a rectangle). With `F` = horizontal flip and `T` = one clockwise quarter turn, a geometry's orientation is `T^t . F^f`. `F . T^t = T^(-t) . F`. Turn clockwise gives `T^(t+1) . F^f`; anticlockwise `T^(t-1) . F^f`; flip horizontally (mirror the picture as it now stands, about a vertical axis) gives `F . T^t . F^f = T^(-t) . F^(f+1)`; flip vertically gives `T^2 . F . T^t . F^f = T^(2-t) . F^(f+1)`. A flip also negates `theta`. These identities are checked against T00's matrix in M1, not trusted.

### 2.2 Terms

- **Box:** the crop rectangle in the crop frame.
- **Automatic or hand-made crop:** `Geometry.cropAuto` (T00 §4.2.3, default `true`). Automatic: the crop is whatever straightening chooses (identity, after Reset, after a straighten with no hand-made crop). Hand-made: the user has dragged a handle or the box. `dragCrop` makes a crop hand-made; `straighten`, `applyPreset`, `turn` and `flip` keep the flag as it is; `resetCrop` makes it automatic.
- **The ED-4 rule (the orchestrator's reading, the one the checks test):** when the angle changes, an automatic crop becomes, under Free, the largest-area upright rectangle inside `R` (its aspect shifts a little with the angle), and under a preset, the largest rectangle of the preset's aspect; both are centred at `O`. A hand-made crop is kept exactly as it is if it still fits inside `R`; otherwise it is shrunk about its own centre, keeping its aspect, by the least that makes it fit. It is never replaced by the automatic one. Because `straighten` is called with the geometry from before the straighten gesture began, a hand-made crop shrunk at 20 degrees comes back to its drawn size when the angle returns.
- **Handle:** `CropHandle`, one of `TOP_LEFT, TOP, TOP_RIGHT, RIGHT, BOTTOM_RIGHT, BOTTOM, BOTTOM_LEFT, LEFT`, or `MOVE` (the whole box).
- **Aspect presets:** `FREE, ORIGINAL, R1_1, R4_3, R3_4, R3_2, R2_3, R16_9, R9_16` (ED-2), where `R4_3` is 4 wide by 3 tall.
- **Min side:** the smallest box side in crop-frame pixels, passed in by T05 (it converts its on-screen minimum at the current zoom); default `Limits.MIN_CROP_PX` (16.0).
- **Total:** a function is total when every input returns a valid result: never NaN, never a box outside `R`, never an exception. Non-finite deltas and angles are treated as 0. Arithmetic and storage are both `Double` (`Geometry.crop` is a `RectD`), so no rounding happens on storage. `Geometry`'s constructor `require`s a finite, non-empty crop, `quarterTurns` in 0..3 and `|angleDeg| <= Limits.STRAIGHTEN_MAX_DEG`: every function here builds a `Geometry` only from values it has already made valid.

## 3. Scope

- Owns `core/geometry/src/**` (main and test), and this plan.
- Read-only: `core/model/**` (the contract types), everything else in the tree.
- Not here: the gestures, on-screen hit-testing of handles, the viewport, zoom and pan, the straighten dial, its tenths and the grid overlay, which preset chip is selected (T05); painting and export, the stepped downscale filter (T04); join layout (T03); the pixel cap's value (`Limits`, T00).

## 4. Interfaces

Consumes, from `core/model` (`plans/T00-foundation.md` §4.2): `Geometry` (`quarterTurns`, `flip`, `angleDeg`, `crop: RectD`, `cropAuto`; `turnedFrameSize`, `sourceToOriented`, `sourceToTurned`, `sourceToOutput`, `outputSize`, `isIdentity`, `Geometry.identity`), `Affine` (`then`, `inverse`, `mapX`/`mapY`, `rotateDegrees`, `translate`), `Vec2`, `RectD`, `IntSize`, `EditDoc` (`scaleX`, `scaleY`, `outputPixelSize()` and the companion `EditDoc.outputPixelSize(base, scaleX, scaleY)`), `Limits` (`PIXEL_CAP` = 64,000,000, `MAX_SIDE` = 65,500, `MIN_CROP_PX`, `STRAIGHTEN_MAX_DEG`, `capToPixels`).

Provides, in `com.highsierralabs.photobench.core.geometry`, for T05 (and T04, which may use `Resize` to report export sizes). Every function is pure and total, holds no state, and allocates only its result (a `Geometry` copy or a small result object): no collections, boxing or lambdas on the per-frame paths.

```kotlin
enum class CropHandle { TOP_LEFT, TOP, TOP_RIGHT, RIGHT, BOTTOM_RIGHT, BOTTOM, BOTTOM_LEFT, LEFT, MOVE }

enum class AspectPreset { FREE, ORIGINAL, R1_1, R4_3, R3_4, R3_2, R2_3, R16_9, R9_16;
    fun ratio(oriented: IntSize): Double?      // null for FREE; W'/H' for ORIGINAL
    fun turned(): AspectPreset }               // 4:3 <-> 3:4, 3:2 <-> 2:3, 16:9 <-> 9:16, others unchanged

object GeometryOps {
    /** T05's crop drag. From the geometry at the start of the drag and the total delta since the finger went down (crop-frame px).
     *  The box stays inside the straightened picture, at least minSide, keeps the preset's aspect (FREE: any), MOVE translates and
     *  clamps (sliding along an edge). A reversal returns exactly to start. Result: cropAuto = false. */
    fun dragCrop(start: Geometry, sourceSize: IntSize, handle: CropHandle, totalDelta: Vec2, preset: AspectPreset,
                 minSide: Double = Limits.MIN_CROP_PX): Geometry
    /** Sets the angle (clamped to +-STRAIGHTEN_MAX_DEG) and the crop by the ED-4 rule of §2.2. Call it with the geometry from
     *  before the straighten gesture began, on every frame of the gesture and at commit. */
    fun straighten(start: Geometry, sourceSize: IntSize, angleDeg: Double, preset: AspectPreset): Geometry
    /** Automatic crop: the largest box of the preset (FREE: largest area) centred at O. Hand-made crop: the largest box of the
     *  preset's aspect inside the current crop, centred on it, then moved inside R if needed (FREE: unchanged). Keeps cropAuto. */
    fun applyPreset(g: Geometry, sourceSize: IntSize, preset: AspectPreset): Geometry
    /** The geometry and its crop carried with the picture (§2.1); theta kept on a turn, negated on a flip. Keeps cropAuto;
     *  an automatic crop is recomputed for the new frame (T05 passes preset.turned() after a turn). */
    fun turn(g: Geometry, sourceSize: IntSize, clockwise: Boolean): Geometry
    fun flip(g: Geometry, sourceSize: IntSize, horizontal: Boolean): Geometry
    /** Back to an automatic crop for the current angle and preset. */
    fun resetCrop(g: Geometry, sourceSize: IntSize, preset: AspectPreset): Geometry
    /** Whole pixels for a commit: at angle 0 edges move inward to whole pixels; otherwise width and height are floored about the
     *  centre. Still inside, sides >= 1. T05 calls it once on release, not per frame. */
    fun snap(g: Geometry, sourceSize: IntSize): Geometry
}

/** Lower-level helpers, public for tests and for T05's overlay (for example to draw the automatic box while dialling). */
object Inscribed {
    // Boxes are core/model's RectD (Double, turned-frame px).
    fun ofAspect(w: Double, h: Double, angleDeg: Double, ratio: Double, cx: Double, cy: Double): RectD   // centred at (cx, cy), exact
    fun largestOfAspect(w: Double, h: Double, angleDeg: Double, ratio: Double): RectD                     // centred at O
    fun largestArea(w: Double, h: Double, angleDeg: Double): RectD                                         // any aspect, centred at O
    fun shrinkToFit(w: Double, h: Double, angleDeg: Double, box: RectD): RectD   // kept centre and aspect, least shrink; box itself if it fits
}

sealed interface ResizeRequest {
    data class ByWidth(val width: Int) : ResizeRequest                  // aspect locked
    data class ByHeight(val height: Int) : ResizeRequest                // aspect locked
    data class Exact(val width: Int, val height: Int) : ResizeRequest   // aspect unlocked
    data class ByPercent(val percent: Double) : ResizeRequest
}
data class ResizeResult(val width: Int, val height: Int, val scaleX: Double, val scaleY: Double,
                        val requestedWidth: Int, val requestedHeight: Int, val capped: Boolean)
object Resize {
    /** base = the picture's size before scaling (Geometry.outputSize(sourceSize)). The scales satisfy
     *  EditDoc.outputPixelSize(base, scaleX, scaleY) == IntSize(width, height) exactly. capped = the pixel cap or MAX_SIDE reduced the request; requestedWidth/Height keep what was asked. */
    fun compute(base: IntSize, request: ResizeRequest, cap: Long = Limits.PIXEL_CAP, maxSide: Int = Limits.MAX_SIDE): ResizeResult
    /** The largest width and height the cap allows at base's aspect, for T05's "Enter a width from 1 to M". */
    fun maxAtAspect(base: IntSize, cap: Long = Limits.PIXEL_CAP, maxSide: Int = Limits.MAX_SIDE): IntSize
}
```

These names are fixed: T05's plan calls them as written. A change found necessary in M1 is written here and in the Decision log and reported, so T05's plan can be amended to match; the shapes may not narrow.

**As built (2026-12-17):** every name and signature above exists as written. Three additions, none narrowing: `Inscribed.TOLERANCE_PX` (1e-7 px, the containment tolerance every function uses), `Inscribed.fits(w, h, angleDeg, box): Boolean` (whether a box lies inside R; for T05's overlay or its own checks), and a defaulted last parameter `minSide: Double = Limits.MIN_CROP_PX` on `Inscribed.shrinkToFit`. Semantics worth knowing in T05: under a fixed preset, `dragCrop` first fits a start crop of another aspect to the preset (largest box of that aspect inside it, about its centre); the min side used is `min(minSide, the start box's own side)` per axis, so a crop drawn at another zoom never jumps; with the aspect locked `Resize` returns `scaleX == scaleY`; `Resize.maxAtAspect` returns the largest uncapped width for `ByWidth` and the largest uncapped height for `ByHeight`, each found separately.

## 5. Plan of work

**M1. Conventions pinned against T00's matrix; turn and flip.** Goal: §2.1 holds for the `Geometry` T00 actually wrote, before anything is built on it. Work: the frame `R` from a `Geometry` and a source size; `turn` and `flip` (orientation by the D4 identities of §2.1; crop carried: clockwise `[l,t,r,b] -> [H'-b, l, H'-t, r]` in the new frame, anticlockwise `[t, W'-r, b, W'-l]`, horizontal flip `[W'-r, t, W'-l, b]` with `theta -> -theta`, vertical flip `[l, H'-b, r, H'-t]` with `theta -> -theta`). Proof: `TurnsTest` — for 2,000 seeded random geometries (all 8 orientations, angles in [-45, 45], random valid hand-made crops, odd and even source sizes): every source point maps under the new `sourceToOutput` to the old output point turned (`(x,y) -> (outH - y, x)` for clockwise) or mirrored (`(outW - x, y)`), within 1e-6 px; four clockwise turns and two flips of each kind return the starting geometry exactly; `outputSize` swaps on a turn and is kept on a flip; `cropAuto` is kept. T00 §4.2.3 puts the flip first, as §2.1 does; if the file's matrices disagree with §2.1 all the same, the file wins: fix the algebra here, record it, and report it (T04's painter and T06's marks read the same matrices).

**M2. The largest upright rectangles, exact.** Goal: ED-4's automatic crop under Free and under a preset, and the shrink of a hand-made crop. Work:
- `ofAspect`: a box of half-width `s/2` and half-height `s/(2a)` centred at `c`; each corner, taken into `R`'s own frame (rotate by `-theta` about `O`), has coordinates linear in `s`, each bounded by `+-W'/2` and `+-H'/2`; `s` is the minimum of the sixteen bounds (skip a coefficient below 1e-12 in magnitude), clamped at 0. `largestOfAspect` = `ofAspect` at `O` (a box that fits at `c` also fits at `2O - c` by symmetry, so by convexity at `O`).
- `largestArea` (any aspect): with `a = |theta|`, long side `L`, short side `S` of `R`: if `S <= 2 sin a cos a L` or `|sin a - cos a| < 1e-10` (half-constrained), `x = S/2` and the box is `x / sin a` wide by `x / cos a` tall when `W' >= H'`, `x / cos a` wide by `x / sin a` tall otherwise; otherwise (fully constrained) width `(W' cos a - H' sin a) / cos 2a`, height `(H' cos a - W' sin a) / cos 2a`; `theta = 0` falls in the second branch and gives the whole frame. Centred at `O` by the same symmetry argument. [M: the closed form is the standard result; the brute-force test below is what makes it trusted.]
- `shrinkToFit`: if `box` fits, `box`; else `ofAspect` at the box's centre with the box's aspect, capped at the box's size. If the centre itself lies outside `R` (possible only for a hand-made crop near a corner at a large angle), no box can keep that centre: move the centre along the segment toward `O` (bisection) to the first point where a box of min side fits, and log this as the one case where "about its own centre" cannot hold.
Proof: `InscribedRectTest` — (a) `ofAspect` against a brute-force search written independently in the test (corner containment by cross products against `R`'s four vertices; bisection of `s` to 1e-9 relative over 3,000 seeded cases of `W', H'` from 1 to 9,000, angles in [-45, 45] plus 0, +-45 and 89.9, aspects from the presets plus 1:100 and 100:1, centres in and out of `R`): the closed form fits, `s x (1 + 1e-6)` does not, the brute-force maximum agrees within 1e-6 relative; (b) `largestArea` against a brute force over aspect (the area of `largestOfAspect` on a log grid of 20,000 aspects from 1:200 to 200:1, refined by golden-section search around the best): the closed form's area is at least the best found minus 1e-6 relative, and its box fits; (c) known values: `theta = 0` gives the full frame for `ORIGINAL` and for `largestArea`; a square at 45 degrees gives side `W'/sqrt(2)` for both. `ShrinkToFitTest`: a box that fits is returned unchanged (bit for bit); one that does not keeps its centre and aspect (1e-9 relative) and touches `R`; a centre outside `R` moves toward `O` and the result is at least min side. `NoBlankCornersRenderTest`: for a 400x300 and a 301x199 picture at 0.1, 7.3, -30 and 45 degrees, draw a solid white picture turned by `theta` about its centre onto black with `java.awt` (antialiasing off), cut the `largestArea` box and a `largestOfAspect` 16:9 box (snapped), and read their pixels: no black pixel more than 1 px inside either box's border.

**M3. `dragCrop`, user cases first.** Goal: ED-2's handles and box drag, under free aspect and every preset, never leaving `R`, never below min side. Work, all computed from `start` plus the total delta:
- `MOVE`: the centres at which a box of that size fits form an upright rectangle in `R`'s own frame (intersection of four translates of `R`); clamp the target centre to it in that frame and turn back (the nearest valid centre, so the box slides along an edge).
- Fixed aspect, any handle: the box is `anchor + s x direction` with the anchor the opposite corner (corner handle) or the midpoint of the opposite edge (edge handle; the other axis grows symmetrically about the start box's centre line, so both neighbouring edges move, as T05's `edgeDragUnderPresetMovesBothNeighbours` expects). Every corner is linear in `s`, so the largest `s` inside `R` is a closed form like M2. Target `s` is the pointer's projection onto the box's diagonal for a corner, the moved coordinate for an edge. Clamp `s` to `[sMin, sMax]`, `sMin` making both sides at least min side.
- Free aspect, edge handle: one coordinate moves; its largest value keeping both moving corners in `R` is the nearer of the two crossings of `R` along those lines; clamp between min side and that.
- Free aspect, corner handle: go as far as possible along the straight segment from the start corner to the target (largest `t` in [0,1], linear in `t`), then from there as far as possible along the remaining x delta alone, then the remaining y delta alone. Feasible by construction, slides along an edge, equals a per-axis clamp when `theta = 0`.
- `ORIGINAL` uses `W'/H'`; a hand-made crop's aspect is not imposed under `FREE`.
- A handle dragged past the opposite one stops at min side; the box never flips over. If min side cannot fit (a picture smaller than it), min side becomes what fits. If `start`'s crop is not inside `R` (a caller's mistake), it is first replaced by `shrinkToFit`.
- Result `cropAuto = false`, angle and orientation unchanged.
Proof: `DragCropTest`, the cases a user makes, each for `FREE`, `R4_3` and `R9_16`, at `theta = 0` and `theta = 12.5`: a short drag (2 px) of each of the nine handles moves exactly that much when room allows; a slow drag (the same 400 px path in 200 steps, each from `start`) gives the same final box as one step; a reversal (out 300 px and back to 0) returns `start`'s crop exactly; a drag that starts at the frame's edge pushing outward leaves the box unchanged; a drag past the edge and back follows the finger again as soon as it is back within reach; a corner dragged diagonally past an edge slides along it (the free coordinate keeps moving); a handle dragged through its opposite stops at min side; a fixed-aspect drag keeps `w/h` within 1e-9 relative throughout; `MOVE` into a corner of a turned frame stops with the box touching two sides. `DragCropPropertyTest`: 20,000 seeded random (frame, start, handle, delta, preset, min side) cases: result inside `R`, sides at least min side (or the largest possible), aspect kept when fixed, the anchor corner or edge unmoved for handle drags, no NaN, `cropAuto = false`; deltas of NaN and +-Infinity give `start`'s crop.

**M4. `straighten`, `applyPreset`, `resetCrop`, `snap`.** Goal: ED-4's rule of §2.2 exactly, and ED-2's preset change. Work: `straighten` (clamp the angle; automatic crop: `largestArea` under `FREE`, `largestOfAspect` under a preset; hand-made crop: `shrinkToFit` of `start`'s crop in the new `R`); `applyPreset`, `resetCrop` and `snap` per §4. Proof: `StraightenTest` — (a) automatic, `FREE`: sweeping 0 -> 45 -> -45 -> 0 in 0.1 degree steps from `start` = identity gives `largestArea` at every angle (its aspect changes with the angle) and the full frame at 0; (b) automatic, `R16_9` and `R1_1`: `largestOfAspect` at every angle; (c) hand-made: a crop drawn well inside the picture is returned bit for bit unchanged at 0.1, 2 and 5 degrees while it fits, and from the first angle where it does not, is the least shrink about its own centre with its own aspect (never the automatic box, never larger than drawn), and back at the drawn size when the angle returns to where it fitted; (d) a hand-made crop whose centre the turn cuts away moves toward `O` and stays at least min side; (e) angles beyond +-45 clamp to `STRAIGHTEN_MAX_DEG`; 0.1 degree steps change an automatic box (the fine control has an effect); `cropAuto` is kept in every case. `PresetTest`: every preset on an automatic crop gives `largestOfAspect` at `O`; on a hand-made crop, that ratio within 1 px after snap, centred on the crop where it fits, inside `R`; `FREE` leaves a hand-made crop alone; `turned()` pairs; `ORIGINAL` follows `W'/H'` after a turn. `SnapTest`: at `theta = 0` a snapped box has whole-pixel edges and is inside; at other angles whole-pixel sides, inside; `Geometry.outputSize` of a snapped crop equals its sides. `ResetCropTest`: a hand-made crop reset is the automatic one and `cropAuto = true`.

**M5. Resize arithmetic and the cap.** Goal: ED-1's figures and PF-2's limit for a resize. Work: `ByWidth`: `h = max(1, round(width x H0 / W0))`; `ByHeight` likewise; `Exact`: as given; `ByPercent`: `w = max(1, round(W0 x p / 100))`, `h` likewise (`p <= 0` or non-finite: 100). Inputs below 1 become 1. Cap: if `w x h > cap` or a side exceeds `maxSide`, apply the contract's one formula for a single picture, `Limits.capToPixels(IntSize(w, h), cap, maxSide)` (`k = min(1, sqrt(cap / (w x h)), maxSide / w, maxSide / h)`, each side floored, at least 1; T04's export uses the same function, so a capped resize is not capped again), and for locked aspect recompute the dependent side from the other and step down by one until under the cap; `capped = true`, and `requestedWidth/Height` keep what was asked. Scales are `width / W0`, `height / H0`. `maxAtAspect`: the same cap applied to a request far above it. Proof: `ResizeTest` — 8160x6120 by width 4000 gives 4000x3000; 3000x2000 at 33.3% gives 999x666; 1x1 at 1% gives 1x1; 101x37 by height 1 gives 3x1; `Exact` 100x5000 keeps both; a 9000x9000 request (81 MP) is capped under `cap` with `capped = true` and the aspect within 1 px; 70000x10 hits `maxSide`; `maxAtAspect` of 3000x2000 is under the cap and one more pixel of width would pass it; for 5,000 seeded cases `EditDoc.outputPixelSize(base, scaleX, scaleY)` with the returned scales equals `IntSize(width, height)` exactly (T05's `typedDimensionsSurviveOutputSize` relies on this) and `width x height <= cap`.

**M6. Speed and totality sweep.** Goal: the editor can call these on every frame (PF-3) with no surprise. Work: tidy allocations. Proof: `SpeedTest` — 1,000,000 `dragCrop` calls (mixed handles and presets, `theta = 12.5`) and 1,000,000 `straighten` calls finish in under 2 s each on this PC after a warm-up of 100,000 (a starting value; a regression tripwire, not PF-3's measurement, which is T05's on the phone). `TotalityTest`: frames of 1x1, 1x10000 and 10000x1 at 0 and +-45 degrees; zero-size, inverted and NaN crops; min side larger than the picture; NaN angles: every public function returns a finite crop inside `R`.

## 6. Validation and acceptance

Commands (each Gradle call preceded, in the same shell call, by `export JAVA_HOME="C:/Program Files/Android/Android Studio/jbr"`):

- `node scripts/check-task.mjs T01` exits 0 (compile and every JVM test of `core/geometry`).
- `./gradlew :core:geometry:test --tests "*.TurnsTest"`, and likewise `InscribedRectTest`, `ShrinkToFitTest`, `NoBlankCornersRenderTest`, `DragCropTest`, `DragCropPropertyTest`, `StraightenTest`, `PresetTest`, `SnapTest`, `ResetCropTest`, `ResizeTest`, `SpeedTest`, `TotalityTest`: each passes. The whole module's tests finish in under 30 s.
- A search of `core/geometry/src/main` for `java.awt`, `javax.` and `Math.clamp` finds nothing.
- `node scripts/deps-check.mjs` passes (this task changes no build file).

Device cases: none. The device checks for ED-1, ED-2 and ED-4 in `architecture.md` §6 (a handle drag and a straighten drag change the exported pixels as the maths says; an export with the stated dimensions) belong to T05, which uses this module. What the user sees is read here only as a picture rendered in the JVM (`NoBlankCornersRenderTest`).

Human checks: none in this task. How a drag feels, whether the slide along an edge reads as natural, and whether a hand-made crop that shrinks with the angle is what the operator expects are judged in T05 on the emulator and the phone.

## 7. Idempotence and recovery

Every test is pure and seeded; re-running gives the same result. Nothing is written outside the module's build folder (`.tmp/T01/build` when run through `check-task`). To start clean, delete that folder. A failing random case prints its seed and inputs so it can be pinned as a named case.

## 8. Progress

- [x] 2026-12-17 M1 Conventions pinned against T00's matrix; turn and flip. `TurnsTest` (4 cases): 2,000 seeded geometries (all 8 orientations, angles in [-45, 45] with 0 and +-45 weighted, auto and hand-made crops, sources 1..3001 px) x 6 source points each: the new `sourceToOutput` (core/model's own matrix) equals the old output turned or mirrored within 1e-6 px for all four operations; 4 turns and 2 flips return the start (1e-9; exactly for whole-pixel crops at 0 degrees); `outputSize` swaps on a turn, kept on a flip; `cropAuto` kept; the orientation follows §2.1's identities. §2.1's algebra agreed with the file's matrices on the first run: no correction needed.
- [x] 2026-12-17 M2 The largest upright rectangles, exact. `InscribedRectTest` (4): 3,000 `ofAspect` cases against a bisection written in the test (containment by cross products against R's vertices from `Affine.rotateDegrees`, frames 1..9,000, angles incl. 0, +-45, 89.9, aspects incl. 1:100 and 100:1, centres in and out of R; more than 50 outside): fits within 1e-6 px, grown by 1e-6 does not, agrees with the brute force within 1e-6 relative; `largestArea` against 20,001 log-spaced aspects plus golden-section refinement over 80 frame/angle cases: area >= the best minus 1e-6 relative; known values (full frame at 0, `W/sqrt 2` for a square at 45). `ShrinkToFitTest` (4): fitting box returned as the same instance; non-fitting keeps centre and aspect (1e-9) and is the least shrink; centre outside R moves toward O on the segment, >= min side; centre near the edge moves rather than fall under min side. `NoBlankCornersRenderTest` (2): 400x300 and 301x199 at 0.1, 7.3, -30, 45 under Free and 16:9, snapped: 0 black pixels inside; the checker counts > 100 black pixels for a full-frame crop at 7.3.
- [x] 2026-12-17 M3 `dragCrop`, user cases first. `DragCropTest` (9), each for FREE, 4:3, 9:16 at 0 and 12.5 degrees and all nine handles: a 2 px drag moves exactly that (1e-9), in and out; slow (200 steps) equals one step; reversal returns the start crop exactly; pushing further outward changes nothing (exactly), and a new drag from the edge straight out of it changes nothing (1e-6); past the edge and back follows again; a free corner past an edge slides (bottom moved > 30 px over an 80 px finger sweep at 12.5; exact per-axis at 0); through the opposite stops at min side 16; fixed aspect kept within 1e-9; MOVE into each corner of the turned frame touches two sides. `DragCropPropertyTest`: 20,000 seeded cases: inside R (1e-6), sides >= min(minSide, start side), aspect kept, anchor coordinates bit-identical, no NaN, `cropAuto = false`; NaN and +-Inf deltas give the start crop.
- [x] 2026-12-17 M4 `StraightenTest` (5): Free sweep 0 -> 45 -> -45 -> 0 in tenths equals `largestArea` at every angle, the identity at 0; 16:9, 1:1 and Original equal `largestOfAspect`; a hand-made off-centre crop is the same instance at 0.1, 2 and 5 degrees and wherever it fits, the least shrink about its own centre where it does not, never the automatic box, the drawn crop again at 1 degree; a crop whose centre the turn cuts away moves toward O, >= 16; clamps to +-45, NaN and +Inf to 0; every tenth from 0 to 45 changes the automatic box. `PresetTest` (3), `SnapTest` (2), `ResetCropTest` (1): as §5 M4.
- [x] 2026-12-17 M5 `ResizeTest` (4): the figures of §5 M5 (4000x3000, 999x666, 1x1, 3x1, 100x5000); 9000x9000 capped under 64 MP with `capped` and the request kept; 70000x10 gives 65500x9; `maxAtAspect` of six bases is uncapped and one more pixel is capped; 5,000 seeded cases: `EditDoc.outputPixelSize(base, scaleX, scaleY) == IntSize(width, height)` exactly, under the cap and `MAX_SIDE`, locked scales equal.
- [x] 2026-12-17 M6 `SpeedTest`: 1,000,000 `dragCrop` in 0.200 s, 1,000,000 `straighten` in 0.082 s (8160x6120, 12.5 degrees, mixed handles and presets; tripwire 2 s). `TotalityTest` (3): 1x1, 1x10000, 10000x1, 2x3, 400x300 in four turns at 0, +-45, 0.1, NaN, +Inf, 1000 degrees, starts incl. a 1e-9 px crop and a crop far outside the frame, every operation x preset x handle x 6 deltas x 4 min sides (incl. 1e6, -5, NaN): finite, non-empty, inside R, no exception; `Inscribed` with NaN/Inf/negative frames and ratios returns finite boxes; an empty source returns the geometry as given.
- [x] 2026-12-17 Planted faults (`.tmp/T01/mutate.sh`, each restored afterwards): ten mutations of the main sources (largestArea branch, the half-extent formula, the clockwise crop map, the flip's angle, the free-corner projection, shrinkToFit, straighten's cropAuto branch, resize rounding, the fixed-edge neighbour growth, snap's direction) each failed at least one test class; the restored sources were diffed equal to the backup.
- [x] 2026-12-17 API 29: a search of `core/geometry/src/main` for `java.awt`, `javax.`, `Math.clamp`, `removeFirst`, `removeLast`, `getFirst`, `getLast`, `java.nio`, `java.util` finds nothing; T00's NewApi lint (`scripts/lib/lint-core.mjs`, minSdk 29) run on a copy holding only core/model and core/geometry (`.tmp/T01/lint-own.mjs`) passed (exit 0, 41 s), and failed on the same copy with a planted `arrayListOf(1, 2).removeFirst()` ("Call requires API level 35").
- [x] 2026-12-17 Acceptance: `node scripts/check-task.mjs T01`: `core/geometry: JVM 43/43 passed`, `CHECK PASS T01` (32 s with a fresh daemon; the tests themselves about 4 s). `node scripts/deps-check.mjs`: `OK: 15 modules follow R1 to R8`.

Failed repairs: none. One repair, which passed: the free-corner drag (see Surprises, first item).

## 9. Surprises and discoveries

- 2026-12-17: The first free-corner drag (the point of P nearest the finger) failed `aCornerDraggedPastAnEdgeSlidesAlongIt`: with the finger 5,000 px to the right at 12.5 degrees the bottom-right corner went up to min side, because R's rightmost point is its turned top-right vertex and a far finger's nearest point is dominated by x. Clamping the finger to the upright ranges first (the per-axis clamp, which is the whole answer at 0 degrees) and then taking the nearest point of P fixed it; the corner now keeps the finger's height and slides along the slanted edge.
- 2026-12-17: `RectD` and `Geometry` are data classes, whose `equals` tells -0.0 from +0.0. `ceil(-1e-7)` is -0.0, so a snapped crop at the left edge first came out as `left = -0.0` and was not equal to the start after four turns; `Geometry.isIdentity` (`crop == RectD.of(source)`) would also have been false. Every edge clamp here now writes +0.0, and a flip of 0 degrees gives +0.0. T05 and T04 should not build crops from `ceil` or negation without the same care.
- 2026-12-17: §2.1's identities agreed with T00's matrices on the first run (M1); nothing to report to T04 or T06.
- 2026-12-17: T00's lint-core helper takes a `srcRoot`: a task can lint its own core module against minSdk 29 from a copy under `.tmp/<id>/` without compiling its siblings' half-written modules (`.tmp/T01/lint-own.mjs` is the example).

## 10. Decision log

- 2026-12-17: ED-4 is read as the orchestrator decided (§2.2): automatic crops are the largest area under Free and the largest of the preset's aspect otherwise; a hand-made crop is kept while it fits, else shrunk about its own centre with its aspect, never replaced. Reason: the orchestrator's decision, which the checks test. This needs a flag in `Geometry` (`cropAuto`, `architecture.md` D-18, folded in T00 §4.2.3). T05's plan was corrected to the same rule.
- 2026-12-17: `straighten` takes the geometry from before the gesture, like `dragCrop`. Reason: a hand-made crop shrunk at a large angle returns to its drawn size when the angle comes back, and slow equals fast.
- 2026-12-17: The one exception to "about its own centre": a hand-made crop whose centre lies outside the turned picture moves toward the picture's centre. Reason: no box keeps a centre that is outside the picture; the function must stay total.
- 2026-12-17: The crop lives in the oriented frame, screen-aligned, and the straighten turns the picture under it about the oriented centre. Reason: crop handles then move with the finger on both axes at any angle, and the largest rectangles are properties of that frame alone. Matches T05's "turned frame".
- 2026-12-17: Flip is applied before the quarter turns; a user flip negates the angle. Reason: one flag suffices for all eight orientations, and the identities of §2.1 make a flip of the picture "as it now stands" exact. Checked against T00's matrix in M1, which wins if it differs.
- 2026-12-17: Drags are computed from the gesture's start geometry and the total delta, never incrementally. Reason: a slow drag equals a fast one, a reversal returns exactly, no error accumulates. T05's `CropDragSession` already works this way.
- 2026-12-17: Free-aspect corner drags use segment-then-axis sliding. Reason: one closed-form primitive (largest parameter on a linear path) serves every case; exact for an unturned picture, feasible by construction for a turned one.
- 2026-12-17: A handle dragged through its opposite stops at min side; the box never inverts.
- 2026-12-17: Snapping to whole pixels is a separate call at commit, not per frame. Aspect error after snap at most 1 px.
- 2026-12-17: Resize rounds half up, floors when the cap applies, and returns the scales that reproduce the shown integer dimensions through one model function.
- 2026-12-17: On-screen hit-testing of handles is not provided here; T05 plans its own `CropHitTest` in screen space, where touch targets are defined.
- 2026-12-17: Starting values the executor may move with an entry here: `MIN_CROP_PX` 16 (in `Limits`), 1e-6 px containment tolerance, the speed tripwire of 2 s per million calls, percentage input clamped to (0, 1000].
- 2026-12-17 (executor): Free-aspect corner drags are no longer segment-then-axis. The finger is clamped to the upright ranges the other two moving corners and min side allow, then the corner goes to the nearest point of the feasible set P (R intersected with those ranges), found exactly by checking the point, its projections onto P's eight edge lines and their intersections. Reason: segment-then-axis gets stuck when the remaining axis points into a slanted edge (no slide), and a pure nearest point lets a far finger drag the corner to R's extreme vertex (Surprises). The chosen rule is a per-axis clamp at 0 degrees, exact for a reachable finger, slides along a slanted edge, and is closed form with no allocation.
- 2026-12-17 (executor): `shrinkToFit`'s move toward O is a closed form, not a bisection: along the segment the largest width is linear in the parameter, so the least move is solved directly. It also moves (rather than shrinks) when shrinking about the centre would leave the short side under min(min side, the box's own short side): a hand-made crop near an edge at a large angle would otherwise become a sliver. `shrinkToFit` gained a defaulted `minSide` parameter for this.
- 2026-12-17 (executor): In `dragCrop` the min side is `min(minSide, start side)` per axis. Reason: T05's min side follows the zoom, so a crop drawn at another zoom can be smaller than today's; a 2 px drag must not make it jump.
- 2026-12-17 (executor): Under a fixed preset, a start crop of another aspect is first replaced by the largest box of the preset's aspect inside it, about its centre (what `applyPreset` does to a hand-made crop). Reason: the anchor rules assume the aspect; T05 normally passes a crop already of that aspect.
- 2026-12-17 (executor): `turn` carries an automatic crop instead of recomputing it: a quarter turn maps R onto the new R and O onto O', so the carried box is the automatic box of the new frame for `preset.turned()` (checked in `PresetTest`), and `turn` needs no preset parameter.
- 2026-12-17 (executor): "Four turns and two flips return the start exactly" holds bit for bit for whole-pixel crops at 0 degrees (every committed crop there); otherwise within 1e-9 px, because `H - (H - b)` is not always `b` in floating point.
- 2026-12-17 (executor): `snap` at 0 degrees treats an edge within 1e-6 px of a whole pixel as on it; at other angles it floors `side + 1e-7`, then plain `side` if that overshoots R. When no box of whole sides fits (a picture under about 1.5 px across at a large angle) it returns the crop unsnapped; `outputSize` still reports 1 px.
- 2026-12-17 (executor): Containment tolerance in the module is 1e-7 px (`Inscribed.TOLERANCE_PX`); the tests check 1e-6 px, as planned.
- 2026-12-17 (executor): Resize with the aspect locked returns `scaleX == scaleY` (as `EditDoc`'s KDoc says) and derives the other side with the model's own expression `max(1, round(side * scale))`, so the shown figure and `outputPixelSize` cannot differ even at a half. A capped percentage steps down its longer side. If no locked size fits the longest side (an extreme aspect), the capped size is returned unlocked. Base sides under 1 count as 1.
- 2026-12-17 (executor): Totality choices: an empty source size returns the geometry as given (there is no R); a non-finite angle, +Inf included, is 0, as §2.2 says; a non-finite or empty box given to `shrinkToFit` gives `largestArea`; `applyPreset` on a hand-made crop does not enforce min side (the result is the largest box of the aspect inside the user's own crop, as specified).
- 2026-12-17 (plan aligned with T00's contracts): the frame size is `Geometry.turnedFrameSize` (this plan's first draft said `orientedSize`); the crop is `RectD` in `Double`, so the inward rounding on storage the draft planned for a `Float` crop is gone; `Inscribed` returns `RectD` instead of a module-local `Rect4`; the resize cap goes through `Limits.capToPixels`, the formula T04's export also uses; `EditDoc.outputPixelSize(base, scaleX, scaleY)` is the one resize formula.

## 11. Contract change requests

Filed at planning; all five were folded into T00's plan (2026-12-17), with T05's C3 and C4. Each request's fate is at its start. None open.

- **CCR-1.1** [folded (T00 §4, general rules): the root is `com.highsierralabs.photobench`] **(`core/model`, all modules):** T00 names the package root (`<root>`) in its plan, so core modules' packages are `<root>.core.geometry`, `<root>.core.meta`, `<root>.core.join`.
- **CCR-1.2** [folded (T00 §4.2.3), with `orientedSize` as `turnedFrameSize` plus `sourceToOriented` and `sourceToTurned`; the crop is `RectD` in `Double`; `cropAuto` defaults to true and the codec stores it] **(`core/model`, `Geometry.kt`):** fields `quarterTurns: Int` (0..3, clockwise), `flip: Boolean` (horizontal, applied before the turns), `angleDeg: Double` (positive = clockwise on screen, about the oriented picture's centre), `crop` (a rectangle in the oriented frame, source-pixel units, §2.1; `Double` preferred, `Float` acceptable as T05's C3 says), and **`cropAuto: Boolean`** (true when the crop is the automatic one of ED-4, false once the user has dragged it; default true). `orientedSize(source): IntSize` (T05's `turnedFrameSize`); `outputSize(source)` = `IntSize(max(1, round(crop.width)), max(1, round(crop.height)))`; `sourceToOutput(source)` as in §2.1; `Geometry.identity(source)` with the full-frame crop and `cropAuto = true`. KDoc states every convention. The session codec stores `cropAuto`. Why: ED-4's rule depends on whether a crop is hand-made, and T01's algebra, T04's painter and T06's mark matrices must all read the same frame.
- **CCR-1.3** [folded (T00 §4.2.1, §4.2.2): `IntSize`, `IntRect`, `RectD`, `Vec2` in `Double`, `Affine.mapX`/`mapY`] **(`core/model`, value types):** `IntSize(width, height: Int)`; `IntRect(left, top, right, bottom: Int)` (T03 uses it); a `Double` rectangle `RectD(left, top, right, bottom)` with `width`, `height`, `centerX`, `centerY` if the crop is `Double`; `Vec2` as T05's C4; `Affine` with allocation-free `mapX(x, y)` and `mapY(x, y)`. Why: per-frame use in T05 without allocating a point per call.
- **CCR-1.4** [folded (T00 §4.2.11), with `STRAIGHTEN_STEP_DEG` and `capToPixels` added] **(`core/model`, `Limits.kt`):** `PIXEL_CAP: Long = 64_000_000` (§5), `MAX_SIDE: Int = 65_500` (the largest side a JPEG can hold [M: libjpeg's limit]), `MIN_CROP_PX: Double = 16.0`, `STRAIGHTEN_MAX_DEG: Double = 45.0`.
- **CCR-1.5** [folded as `EditDoc.outputPixelSize()` (member, no argument: the source size is in `doc.source`) and the companion `EditDoc.outputPixelSize(base, scaleX, scaleY)` that `Resize` uses (T00 §4.2.4)] **(`core/model`, `EditDoc.kt`):** one function `outputPixelSize(source: IntSize): IntSize` = `(max(1, round(geometry.outputSize.width x scaleX)), max(1, round(geometry.outputSize.height x scaleY)))`, used by T04's export and by T05's figures. Why: the resize figures shown and the saved file's dimensions must come from one formula. (T05's plan says "`Geometry.outputSize` turns back into exactly those dimensions"; `Geometry` holds no scale, so it is this function.)

## 12. Outcomes and retrospective

2026-12-17, done. `core/geometry` holds `Presets.kt` (`CropHandle`, `AspectPreset`), `Inscribed.kt`, `GeometryOps.kt` and `Resize.kt`, with the interface of §4 plus the three additions written there; 13 test classes, 43 tests, about 4 s. Every acceptance item of §6 passed (evidence in Progress). Ten planted faults were each caught.

What was not verified:
- Nothing ran on Android. API 29 compatibility rests on the NewApi lint of a source copy and a text search, not on execution on the API 29 emulator (the plan has no device case).
- The speed figures are this PC's JVM; PF-3 on the phone is T05's measurement.
- How the drags feel (the slide along a slanted edge, the min-side stop, the hand-made shrink) is T05's to judge on the emulator and the phone.
- The `largestArea` brute force searches over aspects through this module's own `largestOfAspect`, which is itself checked against an independent bisection; the two checks are not fully independent of each other.
- The free-corner rule is exact for its own definition (clamp, then nearest point); whether a user would rather keep the finger's height exactly at a slanted edge is a feel question left to T05.

Retrospective: M1's group algebra held against T00's matrices first time. The one real design change was the free-corner drag, found by the user-case test written first. The -0.0 equality trap is the thing most likely to bite another module.
