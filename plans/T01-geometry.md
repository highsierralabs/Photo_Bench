---
id: T01-geometry
title: Crop and straighten geometry
status: draft        # draft | ready | in-progress | blocked | done | abandoned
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
  - plans/T05-editor.md
updated: 2026-12-17
---

# T01: Crop and straighten geometry

## 1. Purpose

The maths behind ED-1 to ED-4: a crop box that stays inside a turned picture under any preset, the largest upright rectangle when straightening, turning and flipping a crop, and resize arithmetic. Pure Kotlin, proven by unit tests; the editor (T05) is its user.

Nothing here is seen directly. What T05's user will see because of it: straightening that never shows a blank corner; with no crop of their own, the largest picture that fits (the largest area under Free, the largest of the preset's shape otherwise); a crop they drew by hand kept as drawn while it fits, and shrunk about its own centre when it no longer does, never swapped for the automatic one; handles that stop at the picture's edge and slide along it; a box that keeps its preset shape while dragged; a crop that follows the picture through a quarter turn or a flip; and resize figures that are exactly the dimensions the saved file will have.

## 2. Context and orientation

- Module `core/geometry`, Kotlin JVM, no Android plugin. It depends only on `core/model` (`architecture.md` §3.2). T00 has created the module's `build.gradle.kts` (JUnit 4 on the test classpath) and the contract types in `core/model`; this task writes only `core/geometry/src/main/kotlin/**` and `core/geometry/src/test/kotlin/**`. The package is `<root>.core.geometry`, `<root>` being the package root T00 chooses (CCR-1.1; T05's plan assumes `com.highsierralabs.photobench`).
- When this task starts T00 is done: `Geometry`, `Affine`, `Vec2`, `EditDoc` and `Limits` exist in `core/model` (`architecture.md` §4) with the conventions requested in §11 below and in T05's C3 and C4, or with conventions T00 chose and wrote in their KDoc. If T00 chose differently, the KDoc wins: adapt §2.1's algebra to it and log the change; a convention alone is not a contract change.
- The user of this module is T05. Its plan (`plans/T05-editor.md` §2) lists the functions it assumes: `AspectPreset`, `CropHandle`, `dragCrop`, `straighten`, `applyPreset`, `turn`, `flip`, and resize arithmetic. §4 below provides exactly those names and shapes. T05 does its own on-screen hit-testing (`CropHitTest`) and its own angle stepping (integer tenths of a degree).
- The main source runs on Android API 29 as well as on the JVM. Use the Kotlin standard library and `kotlin.math` only: no `java.awt`, no `javax.*`, no JDK API newer than what API 29 has (no `Math.clamp`, no JDK 21 `List.removeFirst()`/`getFirst()`). Tests may use anything in the JDK, including `java.awt.geom` and `java.awt.image`.

### 2.1 Coordinate conventions (decided here; must agree with `core/model`'s `Geometry`)

- Pixels, y down, x right, origin at the top-left corner of a picture. Angles in degrees; a positive angle turns the picture **clockwise as seen on screen** (in y-down coordinates the matrix `[cos -sin; sin cos]`).
- **Source frame:** the stored picture after EXIF orientation is applied (the upright decode T04 produces), size `W x H`.
- **Oriented frame:** the source flipped horizontally if `flip` is set, then turned clockwise by `quarterTurns x 90` degrees (as matrices: the flip is applied to the point first). Its size is `W' x H'` (`W'=H`, `H'=W` for odd turns). "Original" aspect means `W'/H'`. T05's plan calls this size the turned frame's nominal box (`turnedFrameSize`).
- **Crop frame = the oriented frame, axis-aligned with the screen** (T05's "turned frame"). The straightened picture `R` is the rectangle `[0,W'] x [0,H']` turned by the straighten angle `theta` about its centre `O = (W'/2, H'/2)`. The crop is an upright rectangle in this frame and must lie inside `R`. Output pixel `(0,0)` is the crop's top-left. A finger's delta on screen, mapped through the inverse of the frame-to-screen matrix, is a delta in this frame (T05 does that mapping).
- `sourceToOutput = translate(-crop.left, -crop.top) . rotate(theta about O) . orient(quarterTurns, flip)`. The output scale (resize) is `EditDoc.scaleX/scaleY`, not part of `Geometry`.
- **User operations as group algebra** (D4, the symmetries of a rectangle). With `F` = horizontal flip and `T` = one clockwise quarter turn, a geometry's orientation is `T^t . F^f`. `F . T^t = T^(-t) . F`. Turn clockwise gives `T^(t+1) . F^f`; anticlockwise `T^(t-1) . F^f`; flip horizontally (mirror the picture as it now stands, about a vertical axis) gives `F . T^t . F^f = T^(-t) . F^(f+1)`; flip vertically gives `T^2 . F . T^t . F^f = T^(2-t) . F^(f+1)`. A flip also negates `theta`. These identities are checked against T00's matrix in M1, not trusted.

### 2.2 Terms

- **Box:** the crop rectangle in the crop frame.
- **Automatic or hand-made crop:** `Geometry.cropAuto` (CCR-1.2). Automatic: the crop is whatever straightening chooses (identity, after Reset, after a straighten with no hand-made crop). Hand-made: the user has dragged a handle or the box. `dragCrop` makes a crop hand-made; `straighten`, `applyPreset`, `turn` and `flip` keep the flag as it is; `resetCrop` makes it automatic.
- **The ED-4 rule (the orchestrator's reading, the one the checks test):** when the angle changes, an automatic crop becomes, under Free, the largest-area upright rectangle inside `R` (its aspect shifts a little with the angle), and under a preset, the largest rectangle of the preset's aspect; both are centred at `O`. A hand-made crop is kept exactly as it is if it still fits inside `R`; otherwise it is shrunk about its own centre, keeping its aspect, by the least that makes it fit. It is never replaced by the automatic one. Because `straighten` is called with the geometry from before the straighten gesture began, a hand-made crop shrunk at 20 degrees comes back to its drawn size when the angle returns.
- **Handle:** `CropHandle`, one of `TOP_LEFT, TOP, TOP_RIGHT, RIGHT, BOTTOM_RIGHT, BOTTOM, BOTTOM_LEFT, LEFT`, or `MOVE` (the whole box).
- **Aspect presets:** `FREE, ORIGINAL, R1_1, R4_3, R3_4, R3_2, R2_3, R16_9, R9_16` (ED-2), where `R4_3` is 4 wide by 3 tall.
- **Min side:** the smallest box side in crop-frame pixels, passed in by T05 (it converts its on-screen minimum at the current zoom); default `Limits.MIN_CROP_PX` (CCR-1.4).
- **Total:** a function is total when every input returns a valid result: never NaN, never a box outside `R`, never an exception. Non-finite deltas and angles are treated as 0. Internal arithmetic is `Double`; if `Geometry` stores the crop as `Float` (T05's C3 says floats), each edge is rounded inward when stored (`nextUp` for left and top, `nextDown` for right and bottom), so containment holds after storage too.

## 3. Scope

- Owns `core/geometry/src/**` (main and test), and this plan.
- Read-only: `core/model/**` (the contract types), everything else in the tree.
- Not here: the gestures, on-screen hit-testing of handles, the viewport, zoom and pan, the straighten dial, its tenths and the grid overlay, which preset chip is selected (T05); painting and export, the stepped downscale filter (T04); join layout (T03); the pixel cap's value (`Limits`, T00).

## 4. Interfaces

Consumes, from `core/model` (`architecture.md` §4): `Geometry` (`quarterTurns`, `flip`, `angleDeg`, `crop`, `cropAuto`; `orientedSize`, `outputSize`, `sourceToOutput`), `Affine`, `Vec2`, the crop rectangle type, `IntSize`, `EditDoc` (`scaleX`, `scaleY`, `outputPixelSize`), `Limits` (`PIXEL_CAP` = 64,000,000 per §5, `MAX_SIDE`, `MIN_CROP_PX`, `STRAIGHTEN_MAX_DEG`). The exact asks are §11.

Provides, in `<root>.core.geometry`, for T05 (and T04, which may use `Resize` to report export sizes). Every function is pure and total, holds no state, and allocates only its result (a `Geometry` copy or a small result object): no collections, boxing or lambdas on the per-frame paths.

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
    fun ofAspect(w: Double, h: Double, angleDeg: Double, ratio: Double, cx: Double, cy: Double): Rect4   // centred at (cx, cy), exact
    fun largestOfAspect(w: Double, h: Double, angleDeg: Double, ratio: Double): Rect4                     // centred at O
    fun largestArea(w: Double, h: Double, angleDeg: Double): Rect4                                         // any aspect, centred at O
    fun shrinkToFit(w: Double, h: Double, angleDeg: Double, box: Rect4): Rect4   // kept centre and aspect, least shrink; box itself if it fits
}
data class Rect4(val left: Double, val top: Double, val right: Double, val bottom: Double)   // internal-precision box

sealed interface ResizeRequest {
    data class ByWidth(val width: Int) : ResizeRequest                  // aspect locked
    data class ByHeight(val height: Int) : ResizeRequest                // aspect locked
    data class Exact(val width: Int, val height: Int) : ResizeRequest   // aspect unlocked
    data class ByPercent(val percent: Double) : ResizeRequest
}
data class ResizeResult(val width: Int, val height: Int, val scaleX: Double, val scaleY: Double,
                        val requestedWidth: Int, val requestedHeight: Int, val capped: Boolean)
object Resize {
    /** base = the picture's size before scaling (Geometry.outputSize). The scales satisfy EditDoc.outputPixelSize == (width, height)
     *  exactly. capped = the pixel cap or MAX_SIDE reduced the request; requestedWidth/Height keep what was asked. */
    fun compute(base: IntSize, request: ResizeRequest, cap: Long = Limits.PIXEL_CAP, maxSide: Int = Limits.MAX_SIDE): ResizeResult
    /** The largest width and height the cap allows at base's aspect, for T05's "Enter a width from 1 to M". */
    fun maxAtAspect(base: IntSize, cap: Long = Limits.PIXEL_CAP, maxSide: Int = Limits.MAX_SIDE): IntSize
}
```

Names may change during M1 if T00's types make another name more natural; the shapes may not narrow, and any change is written here and in the Decision log so T05 can follow its own mapping rule (its §2).

## 5. Plan of work

**M1. Conventions pinned against T00's matrix; turn and flip.** Goal: §2.1 holds for the `Geometry` T00 actually wrote, before anything is built on it. Work: the frame `R` from a `Geometry` and a source size; `turn` and `flip` (orientation by the D4 identities of §2.1; crop carried: clockwise `[l,t,r,b] -> [H'-b, l, H'-t, r]` in the new frame, anticlockwise `[t, W'-r, b, W'-l]`, horizontal flip `[W'-r, t, W'-l, b]` with `theta -> -theta`, vertical flip `[l, H'-b, r, H'-t]` with `theta -> -theta`). Proof: `TurnsTest` — for 2,000 seeded random geometries (all 8 orientations, angles in [-45, 45], random valid hand-made crops, odd and even source sizes): every source point maps under the new `sourceToOutput` to the old output point turned (`(x,y) -> (outH - y, x)` for clockwise) or mirrored (`(outW - x, y)`), within 1e-6 px (1e-3 px if the crop is stored as `Float`); four clockwise turns and two flips of each kind return the starting geometry exactly; `outputSize` swaps on a turn and is kept on a flip; `cropAuto` is kept. If T00's flip/turn order is the other one (T05's C3 words it "quarter turns, flip"), fix the algebra here and record it.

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

**M5. Resize arithmetic and the cap.** Goal: ED-1's figures and PF-2's limit for a resize. Work: `ByWidth`: `h = max(1, round(width x H0 / W0))`; `ByHeight` likewise; `Exact`: as given; `ByPercent`: `w = max(1, round(W0 x p / 100))`, `h` likewise (`p <= 0` or non-finite: 100). Inputs below 1 become 1. Cap: if `w x h > cap` or a side exceeds `maxSide`, scale both by `k = min(sqrt(cap / (w x h)), maxSide / w, maxSide / h)`, floor each side, and for locked aspect recompute the dependent side from the other and step down by one until under the cap; `capped = true`, and `requestedWidth/Height` keep what was asked. Scales are `width / W0`, `height / H0`. `maxAtAspect`: the same cap applied to a request far above it. Proof: `ResizeTest` — 8160x6120 by width 4000 gives 4000x3000; 3000x2000 at 33.3% gives 999x666; 1x1 at 1% gives 1x1; 101x37 by height 1 gives 3x1; `Exact` 100x5000 keeps both; a 9000x9000 request (81 MP) is capped under `cap` with `capped = true` and the aspect within 1 px; 70000x10 hits `maxSide`; `maxAtAspect` of 3000x2000 is under the cap and one more pixel of width would pass it; for 5,000 seeded cases `EditDoc.outputPixelSize` with the returned scales equals `(width, height)` exactly (T05's `typedDimensionsSurviveOutputSize` relies on this) and `width x height <= cap`.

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

- [ ] M1 Conventions pinned against T00's matrix; turn and flip
- [ ] M2 The largest upright rectangles, exact
- [ ] M3 `dragCrop`, user cases first
- [ ] M4 `straighten`, `applyPreset`, `resetCrop`, `snap`
- [ ] M5 Resize arithmetic and the cap
- [ ] M6 Speed and totality sweep

Failed repairs: none

## 9. Surprises and discoveries

None yet.

## 10. Decision log

- 2026-12-17: ED-4 is read as the orchestrator decided (§2.2): automatic crops are the largest area under Free and the largest of the preset's aspect otherwise; a hand-made crop is kept while it fits, else shrunk about its own centre with its aspect, never replaced. Reason: the orchestrator's decision, which the checks test. This needs a flag in `Geometry` (CCR-1.2, `cropAuto`). Note for T05: its Decision log entry of 2026-12-17 ("A crop drawn by hand before straightening is replaced") is superseded by this rule.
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
- 2026-12-17: Starting values the executor may move with an entry here: `MIN_CROP_PX` 16 (in `Limits`), 1e-6 px containment tolerance (inward rounding when stored as `Float`), the speed tripwire of 2 s per million calls, percentage input clamped to (0, 1000].

## 11. Contract change requests

To be folded into T00 before it runs. All additive. T05's C3 (the turned frame stated) and C4 (`Vec2`, `Affine` helpers) cover part of the same ground and should be folded together with these.

- **CCR-1.1 (`core/model`, all modules):** T00 names the package root (`<root>`) in its plan, so core modules' packages are `<root>.core.geometry`, `<root>.core.meta`, `<root>.core.join`.
- **CCR-1.2 (`core/model`, `Geometry.kt`):** fields `quarterTurns: Int` (0..3, clockwise), `flip: Boolean` (horizontal, applied before the turns), `angleDeg: Double` (positive = clockwise on screen, about the oriented picture's centre), `crop` (a rectangle in the oriented frame, source-pixel units, §2.1; `Double` preferred, `Float` acceptable as T05's C3 says), and **`cropAuto: Boolean`** (true when the crop is the automatic one of ED-4, false once the user has dragged it; default true). `orientedSize(source): IntSize` (T05's `turnedFrameSize`); `outputSize(source)` = `IntSize(max(1, round(crop.width)), max(1, round(crop.height)))`; `sourceToOutput(source)` as in §2.1; `Geometry.identity(source)` with the full-frame crop and `cropAuto = true`. KDoc states every convention. The session codec stores `cropAuto`. Why: ED-4's rule depends on whether a crop is hand-made, and T01's algebra, T04's painter and T06's mark matrices must all read the same frame.
- **CCR-1.3 (`core/model`, value types):** `IntSize(width, height: Int)`; `IntRect(left, top, right, bottom: Int)` (T03 uses it); a `Double` rectangle `RectD(left, top, right, bottom)` with `width`, `height`, `centerX`, `centerY` if the crop is `Double`; `Vec2` as T05's C4; `Affine` with allocation-free `mapX(x, y)` and `mapY(x, y)`. Why: per-frame use in T05 without allocating a point per call.
- **CCR-1.4 (`core/model`, `Limits.kt`):** `PIXEL_CAP: Long = 64_000_000` (§5), `MAX_SIDE: Int = 65_500` (the largest side a JPEG can hold [M: libjpeg's limit]), `MIN_CROP_PX: Double = 16.0`, `STRAIGHTEN_MAX_DEG: Double = 45.0`.
- **CCR-1.5 (`core/model`, `EditDoc.kt`):** one function `outputPixelSize(source: IntSize): IntSize` = `(max(1, round(geometry.outputSize.width x scaleX)), max(1, round(geometry.outputSize.height x scaleY)))`, used by T04's export and by T05's figures. Why: the resize figures shown and the saved file's dimensions must come from one formula. (T05's plan says "`Geometry.outputSize` turns back into exactly those dimensions"; `Geometry` holds no scale, so it is this function.)

## 12. Outcomes and retrospective

Not started.
