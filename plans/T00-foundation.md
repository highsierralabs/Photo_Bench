---
id: T00-foundation
title: Foundation: the build, the contracts, the tooling
status: done                       # draft | ready | in-progress | blocked | done | abandoned
depends_on: []
owns:
  - plans/T00-foundation.md
  - settings.gradle.kts
  - build.gradle.kts
  - gradle.properties
  - gradlew
  - gradlew.bat
  - gradle/**
  - app/build.gradle.kts
  - imaging/build.gradle.kts
  - contracts/**
  - testing/**
  - core/model/**
  - ui/common/build.gradle.kts
  - testing-ui/build.gradle.kts
  - core/geometry/build.gradle.kts
  - core/meta/build.gradle.kts
  - core/join/build.gradle.kts
  - feature/editor/build.gradle.kts
  - feature/markup/build.gradle.kts
  - feature/join/build.gradle.kts
  - feature/save/build.gradle.kts
  - feature/clean/build.gradle.kts
  - feature/gallery/build.gradle.kts
  - feature/blur/build.gradle.kts
  - scripts/**
reads:
  - architecture.md
  - AGENTS.md
  - docs/BRIEF.md
  - docs/GOVERNANCE.md
  - plans/README.md
  - plans/*.md
  - .gitignore
  - .gitattributes
updated: 2026-12-23
---

# T00: Foundation: the build, the contracts, the tooling

## 1. Purpose

Nothing a user sees yet. After this task every other task has a module to build in, frozen contracts to build against, generated test pictures and fixtures, a debug host to see its screen alone on an emulator, a per-task check that runs beside its siblings without disturbing them, the device scripts, and the gate.

T00 runs alone and first. When it is done the contracts freeze and the first wave starts (T01, T02, T03, T04 and T13, the shared UI), then the second (T05 to T09), each from its plan and the contract files alone. This plan is the specification of the contract files: §4 gives their Kotlin shape, units, coordinate conventions, nullability and threading, merged from the requests of every other plan (§11 says where each went and lists every name that differs from what a plan assumed).

## 2. Context and orientation

### What exists when T00 starts `[O]`

- Root `settings.gradle.kts` (only `:app`), `build.gradle.kts` (four plugins `apply false`), `gradle.properties` (`-Xmx3g`, caching off, AndroidX, non-transitive R), the wrapper (Gradle 9.3.1), `gradle/libs.versions.toml` with the pinned stack (`architecture.md` §2.1).
- `app/build.gradle.kts` (application, Compose, compileSdk 36.1 in the `release(36) { minorApiLevel = 1 }` form, min 29, target 36, Java 17) and a stub `app/src/main/AndroidManifest.xml`. Everything under `app/src/` belongs to T10.
- `scripts/plans-check.mjs` 1.0 with exported functions (`readPlans`, `readRun`, `findPlan`, `ownsMatcher`, `owners`, `listFiles`, `checkPlans`).
- `local.properties` (ignored) with `sdk.dir`; it holds a home path, never copied.
- AVDs `Medium_Phone_API_36.1` (booted before), `PB_Tablet_API_36.1` and `PB_Phone_API_29` (never booted).
- `AGENTS.md` §1 and §3: name the JDK in the same shell call; AGP 9 has Kotlin built in; do not raise a version; never `connectedAndroidTest` or `connectedCheck`; `MSYS_NO_PATHCONV=1` for adb paths typed in Git Bash; a decoded Pixel photo carries a gain map (`setGainmap(null)`); bitmaps are native memory; `canvas.setBitmap(null)` before the next big allocation; the 50 MP pipeline runs on the 2 GB emulator, whose Java heap limit is 192 MB; building an 8160x6120 test picture takes about 13 s there; never `./gradlew --stop` (only the orchestrator, between waves).
- This PC: 64 GB of RAM, 24 logical processors `[O]`.

### Terms

- **Module dir / Gradle path.** `feature/editor` is the folder, `:feature:editor` the Gradle path (§4.1).
- **Source px, turned frame, output px:** §4.2.3.
- **Isolated run.** A Gradle invocation with `-Ppb.buildRoot=.tmp/<id>/b` and its own project cache dir, so every module's outputs land under `.tmp/<id>/b/<module dir>/` (M1).
- **Role.** A device named by what it is (`phone`, `tablet`, `api29`, `real-phone`), never by serial (M2).
- **Lease.** The per-role lock that lets one task at a time drive an emulator's screen (M2).
- **Debug host.** An activity declared in a module's androidTest manifest, in that module's test APK, showing the module's screens over generated pictures (§4.1, §4.6.9).
- **Phone suite.** Device tests annotated `@PhoneSuite`, run only by `node scripts/device-suite.mjs --phone`.
- **Two-phase case.** A test class annotated `@TwoPhase`, run as `phase1`, then Home and `am kill`, then `phase2` (PL-4's process death, M2).
- **Qualification line.** A line starting `QUALIFY` in a script's output: what a pass does not cover.

### Who does what around T00

- **T13** (wave 1) writes `ui/common/src/**` and `testing-ui/src/**` against T13's plan; T00 writes only their build files. `testing` does **not** depend on `ui/common`, so nothing a first-wave task compiles includes T13's half-written code.
- **T04** implements `Imaging`, `MediaSaver`, `SessionStore` and publishes its own factory (`ImagingFactory`, T04 §4). **T10** builds `Services` per flow from it and **writes the session file**, from the state flows the editor (T05) and the join screen (T07) expose; no contract function writes the session as a side effect.
- **T00's own device tests and host proof** live in `testing/src/androidTest/` with a bare `MaterialTheme`.

### Size

About 13 to 14 hours (D-T00-20). Everything the first wave needs (M1 to M6) comes before the gate and the device suite (M7, M8). The orchestrator may start the first wave after M6 while T00 finishes M7 and M8: those touch only `app/build.gradle.kts`, the catalog's lint plugin entry and `scripts/`, which no first-wave task compiles.

## 3. Scope

Owned and written by T00:

- The root build files, `gradle/**`, every module's `build.gradle.kts` (those of `ui/common` and `testing-ui` included).
- `core/model/**` (main, test, and the `testFixtures` source set), `contracts/**`, `testing/**`.
- `scripts/**`: `gate.mjs`, `check-task.mjs`, `deps-check.mjs`, `device.mjs`, `emu.mjs`, `device-suite.mjs`, the shared `scripts/lib/*.mjs` (among them `manifest-check.mjs`, which T12's release check calls), tests in `scripts/test/`. `plans-check.mjs` stays as it is unless a proof needs a change.

Read-only: `app/src/**` (T10), `ui/common/src/**` and `testing-ui/src/**` (T13), every other module's `src/`, RUN's files.

T00 creates **no file under another task's `src/`**.

Non-goals:

- The shared UI (T13). Features, imaging, geometry, layout and metadata code (T01 to T09). Navigation, home screen, share targets, manifest entries, the keystore (T10; T00 writes only the build's hook that reads it).
- No HEIC fixture: Android has no HEIC encoder reachable without a library outside the catalog (D-T00-17); T04 M8 makes one honest attempt. (Superseded in the follow-up: T04 found a platform-only route, and `Fixtures.heic()` uses it, D-T00-41.)
- No version raised. Catalog additions are only those M1 names (Kotlin's own or AGP's own, at versions this build already resolves).

## 4. Interfaces

T00 consumes only the pinned stack. Everything below is what T00 **provides**; each contract file has its own subsection. A folded request is marked with its plan and number, e.g. `(T05 C1)`.

General rules for every contract file:

- Package root `com.highsierralabs.photobench` (T01 CCR-1.1); a module's package is the root plus its dir with dots (`testing-ui` is `com.highsierralabs.photobench.testing.ui`). Sources under `src/main/kotlin/<package path>/`.
- `core/model` has no Android type and depends only on the Kotlin standard library (and `java.io.File` in one seam). Its main source runs on API 29: no JDK API newer than API 29 (lint checks it, M7).
- Value types are immutable data classes with value equality. A type that holds an array is a plain class.
- **No whole file in a `ByteArray` in any contract** (the orchestrator's decision: a 50 MP PNG is 30 to 67 MB against a 192 MB Java heap). Files travel as `java.io.File`, `InputStream`, `OutputStream`, `EncodedFile`.
- Numbers: `Int` for pixel sizes and integer rectangles; `Double` for geometry, matrices, points, stroke widths and text sizes in `core/model` (D-T00-12). Colours are ARGB `Int` (`0xAARRGGBB`, sRGB, not premultiplied). Enum constants are UPPER_CASE.
- **Threading.** A contract `suspend` function is main-safe: callers may call it from `Dispatchers.Main`; it moves its own work to `Dispatchers.IO` or `Dispatchers.Default` and is cancellable (cancelled, it throws `CancellationException` and leaves no partial file and no pending MediaStore row). A non-`suspend` function's KDoc says which threads may call it. A contract function throws only what its KDoc names.

### 4.1 Modules: the facts later plans need

`...` is `com.highsierralabs.photobench`.

| Module dir | Gradle path | Kind | Namespace | Test APK package | Main dependencies (exactly) | Test-only dependencies |
|---|---|---|---|---|---|---|
| `core/model` | `:core:model` | Kotlin JVM + `java-test-fixtures` + `com.android.lint` | `...core.model` | none | none | junit |
| `core/geometry` | `:core:geometry` | Kotlin JVM + lint | `...core.geometry` | none | `api(:core:model)` | junit, `testFixtures(:core:model)` |
| `core/meta` | `:core:meta` | Kotlin JVM + lint | `...core.meta` | none | `api(:core:model)` | junit, `testFixtures(:core:model)`; test JVM 256 MB heap, headless (T02 CCR-2.3) |
| `core/join` | `:core:join` | Kotlin JVM + lint | `...core.join` | none | `api(:core:model)` | junit, `testFixtures(:core:model)` |
| `contracts` | `:contracts` | Android library, Compose | `...contracts` | `...contracts.test` | `api(:core:model)`, `api` Compose runtime and ui, core-ktx, activity-compose, coroutines-android | junit |
| `testing` | `:testing` | Android library, Compose | `...testing` | `...testing.test` | `api(:contracts)`, `api(testFixtures(:core:model))`, exifinterface, Compose foundation and material3 (bare host chrome); `api` of junit, androidx.test runner, core, rules, ext.junit, espresso-core, espresso-intents, uiautomator, Compose ui-test-junit4, coroutines-test | itself |
| `ui/common` | `:ui:common` | Android library, Compose | `...ui.common` | `...ui.common.test` | `api(:contracts)`, Compose foundation, material3, material3-adaptive, activity-compose | junit; androidTest `:testing` |
| `testing-ui` | `:testing-ui` | Android library, Compose | `...testing.ui` | `...testing.ui.test` | `api(:testing)`, `api(:ui:common)`, lifecycle-viewmodel-compose | itself |
| `imaging` | `:imaging` | Android library, Compose (host only) | `...imaging` | `...imaging.test` | `api(:contracts)`, core-ktx, exifinterface, coroutines-android | junit, coroutines-test; androidTest `:testing`, Compose material3 |
| `feature/editor` | `:feature:editor` | Android library, Compose | `...feature.editor` | `...feature.editor.test` | `:core:geometry`, `:ui:common`, lifecycle-viewmodel-compose, lifecycle-runtime-compose | junit, coroutines-test; androidTest `:imaging`, `:testing-ui` |
| `feature/markup` | `:feature:markup` | Android library, Compose | `...feature.markup` | `...feature.markup.test` | `:ui:common`, lifecycle-viewmodel-compose, lifecycle-runtime-compose | as editor |
| `feature/join` | `:feature:join` | Android library, Compose | `...feature.join` | `...feature.join.test` | `:core:join`, `:ui:common`, lifecycle-viewmodel-compose | as editor |
| `feature/save` | `:feature:save` | Android library, Compose | `...feature.save` | `...feature.save.test` | `:ui:common`, lifecycle-viewmodel-compose | as editor |
| `feature/clean` | `:feature:clean` | Android library, Compose | `...feature.clean` | `...feature.clean.test` | `:core:meta`, `:ui:common`, exifinterface, lifecycle-viewmodel-compose, lifecycle-viewmodel-savedstate | as editor |
| `app` | `:app` | Android application | `com.highsierralabs.photobench` | `com.highsierralabs.photobench.test` | every module above except `testing` and `testing-ui` | `:testing-ui` on androidTest |

Notes:

- `:ui:common` brings `:contracts` and `:core:model` through `api`.
- **`imaging` depends on no `core/*` module but `core/model`, on no `ui/common`, and features use `imaging` only on androidTest** (T04, T05 C12, T06 R5, T07 10, T08 8, T09 9). `imaging` reaches the stripper through `MetadataStripper` (§4.2.8) and the mark painter through `MarkPainter` (§4.4.6); a join's rectangles travel inside `SourceRef.Join` (§4.2.4). So no wave-1 task compiles another wave-1 task's half-written code.
- Every Android library: `androidTestImplementation(platform(libs.androidx.compose.bom))` and `androidTestImplementation(libs.androidx.compose.ui.test.manifest)`. `testing` re-exports the test libraries, so a module's androidTest needs only `:testing` or `:testing-ui` (and `:imaging` where listed).
- Catalog additions (M1): `kotlinx-coroutines-android` and `kotlinx-coroutines-test` at the version the Compose BOM resolves (expected 1.9.0; reconcile.md); `espresso-intents` is already there; the plugin alias `android-lint = { id = "com.android.lint", version.ref = "agp" }`.
- Test runner `androidx.test.runner.AndroidJUnitRunner`; Kotlin `jvmTarget` 17; no toolchain.
- **Debug host convention.** `<module>/src/androidTest/kotlin/<package path>/DebugHostActivity.kt`, class `<namespace>.DebugHostActivity`, extending `com.highsierralabs.photobench.testing.host.HostActivity` (§4.6.9), declared in `<module>/src/androidTest/AndroidManifest.xml` by its full class name with `android:exported="true"`. `node scripts/device.mjs host <task> --on phone [--module <dir>] [--extra key=value ...]` builds the module's test APK in the task's isolated run, installs it and starts `<test APK package>/<namespace>.DebugHostActivity` with each `--extra` as a string extra. Real services for a host come from T04's `ImagingFactory`. (If M2's proof fails, M2's fallback replaces this paragraph before freeze.)
- APKs of an isolated run: `.tmp/<id>/b/<module dir>/outputs/apk/androidTest/debug/*.apk`, `.tmp/<id>/b/app/outputs/apk/{debug,release}/*.apk`.

### 4.2 `core/model` (Kotlin JVM)

Package `com.highsierralabs.photobench.core.model`.

#### 4.2.1 `Primitives.kt` (T01 CCR-1.3, T05 C4)

```kotlin
data class IntSize(val width: Int, val height: Int) {   // init: both >= 0
    val pixels: Long; val isEmpty: Boolean; val longSide: Int
    fun swapped(): IntSize
}
data class IntRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {   // half-open
    val width: Int; val height: Int; val isEmpty: Boolean
    fun toRectD(): RectD
    companion object { fun of(size: IntSize): IntRect }
}
data class Vec2(val x: Double, val y: Double) {
    operator fun plus(o: Vec2): Vec2; operator fun minus(o: Vec2): Vec2; operator fun times(k: Double): Vec2
    val length: Double
    companion object { val ZERO: Vec2 }
}
/** Half-open [left, right) x [top, bottom). */
data class RectD(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    val width: Double; val height: Double; val centerX: Double; val centerY: Double; val isEmpty: Boolean
    fun contains(x: Double, y: Double): Boolean
    fun intersect(o: RectD): RectD?
    fun translate(dx: Double, dy: Double): RectD
    companion object { fun of(size: IntSize): RectD }
}
object Argb {
    fun of(a: Int, r: Int, g: Int, b: Int): Int
    fun alpha(c: Int): Int; fun red(c: Int): Int; fun green(c: Int): Int; fun blue(c: Int): Int
    const val WHITE: Int = -1; const val BLACK: Int = -16777216
}
```

#### 4.2.2 `Affine.kt` (T05 C4, T01 CCR-1.3)

```kotlin
/** x' = sx*x + kx*y + tx ; y' = ky*x + sy*y + ty. Field order is android.graphics.Matrix's (MSCALE_X, MSKEW_X, MTRANS_X, MSKEW_Y, MSCALE_Y, MTRANS_Y). */
data class Affine(val sx: Double, val kx: Double, val tx: Double, val ky: Double, val sy: Double, val ty: Double) {
    /** First this, then next: (a then b).mapPoint(p) == b.mapPoint(a.mapPoint(p)). */
    infix fun then(next: Affine): Affine
    fun inverse(): Affine?                         // null when |det| < 1e-12
    val det: Double
    val meanScale: Double                          // sqrt(|det|)
    fun mapPoint(p: Vec2): Vec2
    fun mapVector(v: Vec2): Vec2                   // linear part only
    fun mapX(x: Double, y: Double): Double         // allocation-free
    fun mapY(x: Double, y: Double): Double
    fun mapRect(r: RectD): RectD                   // bounding box of the four mapped corners
    fun approxEquals(o: Affine, eps: Double = 1e-9): Boolean
    companion object {
        val IDENTITY: Affine
        fun translate(dx: Double, dy: Double): Affine
        fun scale(sx: Double, sy: Double = sx): Affine
        fun rotateDegrees(degrees: Double, px: Double = 0.0, py: Double = 0.0): Affine   // clockwise on screen for > 0
        fun mirrorX(width: Double): Affine         // (x, y) -> (width - x, y)
        fun rectToRect(from: RectD, to: RectD): Affine
    }
}
```

#### 4.2.3 `Geometry.kt`: the conventions, stated once (T01 CCR-1.2, T05 C3)

These agree with T01 §2.1 and T05 §2; T01 M1 checks its algebra against this file, and this file wins.

- Every space is y-down pixels, origin top left. **A positive angle turns the picture clockwise as seen on screen** (in y-down coordinates the matrix `[[cos, -sin], [sin, cos]]`).
- **Source px:** the stored picture after EXIF orientation, size `W x H` (`SourceRef.size`).
- **Flip, then quarter turns** (one horizontal-flip flag covers all eight orientations): (1) flip, if set: `(x, y) -> (W - x, y)`; (2) `k = quarterTurns` clockwise turns into the **turned frame**, size `W' x H'` (`H x W` when `k` is odd): `k=1`: `(x, y) -> (H - y, x)`; `k=2`: `(x, y) -> (W - x, H - y)`; `k=3`: `(x, y) -> (y, W - x)`. This map is `sourceToOriented`. T01 calls the frame "oriented", T05 "turned": the same coordinates.
- **Straighten:** the picture turns by `angleDeg` about the turned frame's centre `O = (W'/2, H'/2)`; the frame's coordinates stay put. `sourceToTurned = sourceToOriented then rotateDegrees(angleDeg, W'/2, H'/2)`. The straightened picture is `[0, W'] x [0, H']` turned about `O`; its corners may leave the frame.
- **Crop:** an upright (screen-aligned) rectangle in turned-frame px. Keeping it inside the straightened picture is T01's job, not an invariant of this type. `sourceToOutput = sourceToTurned then translate(-crop.left, -crop.top)`.
- **Scale** lives in `EditDoc` (`scaleX`, `scaleY`), after `sourceToOutput`.
- **User operations** are T01's: a rotate carries the crop; a user flip changes `flip` and `quarterTurns` by T01 §2.1's identities and **negates `angleDeg`**; `cropAuto` says whether the crop is the automatic one (D-18).

```kotlin
data class Geometry(
    val quarterTurns: Int,           // 0..3 clockwise; init: require
    val flip: Boolean,               // horizontal, in source px, applied before the turns
    val angleDeg: Double,            // init: require finite and |angleDeg| <= Limits.STRAIGHTEN_MAX_DEG
    val crop: RectD,                 // turned-frame px; init: require finite and non-empty
    val cropAuto: Boolean = true,    // the automatic crop of ED-4 until the user drags it
) {
    fun turnedFrameSize(source: IntSize): IntSize
    fun sourceToOriented(source: IntSize): Affine      // flip, turns
    fun sourceToTurned(source: IntSize): Affine        // flip, turns, straighten
    fun sourceToOutput(source: IntSize): Affine        // ... then minus the crop's top left
    /** IntSize(max(1, round(crop.width)), max(1, round(crop.height))); T01 snaps committed crops to whole pixels. */
    fun outputSize(source: IntSize): IntSize
    fun isIdentity(source: IntSize): Boolean
    companion object { fun identity(source: IntSize): Geometry }   // no turn, no flip, 0 degrees, the whole turned frame, cropAuto
}
```

#### 4.2.4 `EditDoc.kt` and `SourceRef` (T01 CCR-1.5, T04 C-4, T08 4, T09 2)

```kotlin
data class EditDoc(
    val source: SourceRef,
    val geometry: Geometry,
    val scaleX: Double = 1.0,                 // > 0, output px per geometry-output px
    val scaleY: Double = 1.0,                 // equal to scaleX while the aspect is locked
    val marks: List<Mark> = emptyList(),      // drawing order: later on top
) {
    val sourceSize: IntSize                    // source.size
    /** The one formula for the shown and the saved size, before the pixel cap. */
    fun outputPixelSize(): IntSize             // = outputPixelSize(geometry.outputSize(sourceSize), scaleX, scaleY)
    fun sourceToOutput(): Affine               // geometry.sourceToOutput(sourceSize) then scale(scaleX, scaleY)
    val isUnedited: Boolean                    // geometry.isIdentity, scales 1, no marks
    fun nextMarkId(): Long                     // 1 + the largest id, 1 when none
    companion object {
        /** IntSize(max(1, round(base.width * scaleX)), max(1, round(base.height * scaleY))). For T01's resize arithmetic. */
        fun outputPixelSize(base: IntSize, scaleX: Double, scaleY: Double): IntSize
        fun unedited(source: SourceRef): EditDoc   // Geometry.identity(source.size), scales 1, no marks
    }
}

sealed interface SourceRef {
    val size: IntSize                          // upright source px

    data class File(
        /** '/'-separated path of the copy relative to SessionStore.root, e.g. "s-20261217-0001/src-01.jpg". Imaging resolves it there;
         *  no other module builds paths from it. */
        val key: String,
        val format: PictureFormat,
        override val size: IntSize,            // upright (orientation applied)
        val orientation: Int,                  // EXIF 1..8, 1 when absent
        val displayName: String?,              // as the sender gave it; null when unknown
        val mimeType: String,                  // as sniffed, e.g. "image/jpeg"
    ) : SourceRef

    /** A join as a picture (D-04). layout is core/join's capped layout of doc, computed by whoever makes the ref (the app, from T07's doc). */
    data class Join(val doc: JoinDoc, val layout: JoinLayout) : SourceRef { override val size: IntSize }   // layout.canvas
}
```

#### 4.2.5 `Mark.kt` (T06 R3)

A mark is drawn in **mark-local units** and placed by `affine`, which maps them to source px (D-03). Stroke width, text size and points are mark-local, so the canvas matrix scales them on screen and in the export. T06 §2 defines the placement. `affine` must be invertible and may contain rotation and reflection (a later flip mirrors a mark as if painted in, D-03).

```kotlin
enum class Backing { NONE, OUTLINE, BOX }
sealed interface Mark {
    val id: Long; val affine: Affine; val colour: Int; val strokeWidth: Double     // strokeWidth > 0, mark-local; Text: unused (1.0)
    data class Line(override val id: Long, override val affine: Affine, override val colour: Int,
                    override val strokeWidth: Double, val start: Vec2, val end: Vec2) : Mark
    data class Arrow(override val id: Long, override val affine: Affine, override val colour: Int,
                     override val strokeWidth: Double, val start: Vec2, val end: Vec2) : Mark   // head at end
    data class Freehand(override val id: Long, override val affine: Affine, override val colour: Int,
                        override val strokeWidth: Double, val points: List<Vec2>) : Mark       // two or more
    data class Text(override val id: Long, override val affine: Affine, override val colour: Int,
                    override val strokeWidth: Double, val content: String, val size: Double, val backing: Backing) : Mark
                    // block centred on the local origin; content may hold '\n'
    // v1.1 (M9): data class Circle(id, affine, colour, strokeWidth, val radius: Double, val filled: Boolean) : Mark
}
```

#### 4.2.6 `JoinDoc.kt` (T03 CCR-3.1, CCR-3.2; T07 1, 2)

```kotlin
data class Trim(val left: Int = 0, val top: Int = 0, val right: Int = 0, val bottom: Int = 0)   // source px removed per edge
data class FillOffset(val x: Double = 0.0, val y: Double = 0.0)   // each in [-1, 1]; 0 centred; -1 left/top
data class JoinGrid(val rows: Int, val cols: Int)                  // rows x columns: 1xn a row, nx1 a column
enum class GridMode { FILL, FIT, TIGHT }
data class JoinCell(
    val id: String,                  // stable, unique in the doc; kept by move and swap; a replaced picture gets a new id
    val source: SourceRef.File,      // its size is the cell's upright size
    val trim: Trim = Trim(),
    val fill: FillOffset = FillOffset(),
)
data class JoinDoc(
    val cells: List<JoinCell>,       // reading order
    val grid: JoinGrid,
    val mode: GridMode = GridMode.FILL,
    val gap: Int = 0,                // output px, 0..Limits.JOIN_MAX_GAP
    val background: Int = Argb.WHITE,
    val border: Boolean = false,     // outer border of gap width
)
data class CellPlacement(
    val index: Int, val id: String,
    val slot: IntRect,               // the cell's box in the grid, canvas px
    val dst: IntRect,                // where the picture is drawn, canvas px; equals slot except in fit mode
    val src: RectD,                  // the cell's upright source px after trim and the fill window
)
data class JoinLayout(
    val canvas: IntSize,             // after the cap: the size the join is saved at
    val natural: IntSize,            // before the cap
    val scale: Double,               // content scale applied by the cap, (0, 1]
    val capped: Boolean,
    val cells: List<CellPlacement>,
    val emptySlots: List<IntRect>,   // background slots of a short last row (fill and fit)
)
```

#### 4.2.7 `PixelGrid.kt` (T03 CCR-3.4, T07 3, T04 C-2)

```kotlin
/** ARGB pixels read a line at a time. Not thread-safe. */
interface PixelGrid {
    val width: Int; val height: Int
    fun readRow(y: Int, x0: Int, length: Int, out: IntArray)
    fun readColumn(x: Int, y0: Int, length: Int, out: IntArray)
}
/** Upright pixels; sourceSize is the full-resolution upright size (reduction factor = width / sourceSize.width). */
class Pixels(override val width: Int, override val height: Int, val argb: IntArray, val sourceSize: IntSize) : PixelGrid
```

#### 4.2.8 `MetaReport.kt` and the stripper seam (T02 CCR-2.1, T09 1, T04 C-1, C-5)

```kotlin
enum class PictureFormat(val mimeType: String) {
    JPEG("image/jpeg"), PNG("image/png"), WEBP("image/webp"), HEIF("image/heif"), OTHER("application/octet-stream");
    companion object {
        /** The one sniff rule (T02 M5 and T04 M2 call it). From the first 32 bytes: JPEG FF D8 FF; the PNG signature; RIFF....WEBP;
         *  an ftyp box at bytes 4..7: AVIF first (major brand avif or avis, or any compatible brand avif/avis with no HEIF brand) is OTHER,
         *  else HEIF when the major or any compatible brand is heic, heix, hevc, hevx, heim, heis, mif1 or msf1; anything else OTHER. */
        fun sniff(header: ByteArray): PictureFormat
    }
}
enum class MetaKind { LOCATION, CAMERA, DATES, THUMBNAIL, SOFTWARE, AUTHOR, COMMENTS, XMP, IPTC,
                      CONTENT_CREDENTIALS, HDR_GAIN_MAP, OTHER_EMBEDDED, ORIENTATION, OTHER }
enum class CleanBlocker { NOT_LOSSLESS, TRUNCATED, MALFORMED, UNSUPPORTED_FEATURE }

/** Kinds only, never a metadata value. Public constructor (T09 builds the HEIC one from ExifInterface). */
data class MetaReport(
    val format: PictureFormat,
    val kinds: Set<MetaKind>,          // what the file carries (ORIENTATION when it is not 1)
    val orientation: Int,              // 1..8, 1 when absent
    val colourProfile: Boolean,        // ICC (or PNG iCCP/sRGB, WebP ICCP): kept, not metadata
    val metadataBytes: Long,           // what a strip would remove
    val cleanable: Boolean,            // a lossless clean is possible
    val blocker: CleanBlocker?,        // why not, when !cleanable
) {
    /** What a lossless clean keeps: ORIENTATION when cleanable and orientation is 2..8 (D-19), else empty. */
    val kept: Set<MetaKind>
}

enum class StripPolicy { EXPORT, CLEAN_COPY }   // EXPORT: the app's own encodes, nothing added; CLEAN_COPY: OUT-5, orientation 2..8 kept alone
sealed interface StripResult {
    data class Stripped(val format: PictureFormat, val removed: Set<MetaKind>, val keptOrientation: Int?, val bytesOut: Long) : StripResult
    data class Refused(val blocker: CleanBlocker, val detail: String) : StripResult   // detail names an offset or a segment, never a value
}
/** Streams input to output (T02 §2.2: two passes, nothing written before the input is known good). Worker thread; never writes more bytes
 *  than it reads under EXPORT. The last step of every export (D-05). T02's core/meta implements it (or T10 adapts Meta.strip); imaging
 *  receives it from T04's factory. On Refused the output file is deleted by the stripper. */
fun interface MetadataStripper { fun strip(input: java.io.File, output: java.io.File, policy: StripPolicy): StripResult }
```

#### 4.2.9 `History.kt` and `EditSession` (T05 C2)

No depth limit: ED-6 says "every edit in the session" (D-T00-10).

```kotlin
class History<T : Any> private constructor(val past: List<T>, val present: T, val future: List<T>) {
    val canUndo: Boolean; val canRedo: Boolean; val size: Int
    fun push(next: T): History<T>                 // this when next == present; clears the future
    fun undo(): History<T>; fun redo(): History<T> // this at the ends
    fun replacePresent(value: T): History<T>      // no undo step
    val first: T; val canReset: Boolean; fun reset(): History<T>   // v1.1 (M9, ED-9): reset() = push(first)
    override fun equals(other: Any?): Boolean; override fun hashCode(): Int
    companion object {
        fun <T : Any> of(initial: T): History<T>
        fun <T : Any> restore(past: List<T>, present: T, future: List<T>): History<T>
    }
}
/** A history plus a live proposal: the semantics of ToolHost (§4.4.7) as one pure value. */
data class EditSession<T : Any>(val history: History<T>, val proposal: T? = null) {
    val shown: T; val committed: T; val canUndo: Boolean; val canRedo: Boolean
    fun propose(value: T): EditSession<T>
    fun commit(value: T): EditSession<T>           // push unless equal to committed; proposal dropped
    fun cancel(): EditSession<T>
    fun undo(): EditSession<T>; fun redo(): EditSession<T>   // proposal dropped
    companion object { fun <T : Any> of(initial: T): EditSession<T> }
}
```

#### 4.2.10 `SessionCodec.kt` (T06 R3, T09 3, T10)

```kotlin
class SessionFormatException(message: String, cause: Throwable? = null) : Exception(message, cause)
/** What T10 writes for a flow (SessionStore.write). screen and extras are T10's. */
data class SessionState(
    val screen: String,
    val editor: History<EditDoc>? = null,
    val join: History<JoinDoc>? = null,
    val clean: List<SourceRef.File> = emptyList(),
    val extras: Map<String, String> = emptyMap(),
)
object SessionCodec {
    const val VERSION: Int = 1
    fun encode(state: SessionState): String;            fun decode(text: String): SessionState
    fun encodeEditDoc(doc: EditDoc): String;            fun decodeEditDoc(text: String): EditDoc
    fun encodeJoinDoc(doc: JoinDoc): String;            fun decodeJoinDoc(text: String): JoinDoc
    fun encodeEditHistory(h: History<EditDoc>): String; fun decodeEditHistory(text: String): History<EditDoc>
    fun encodeJoinHistory(h: History<JoinDoc>): String; fun decodeJoinHistory(text: String): History<JoinDoc>
    fun encodeSourceRef(ref: SourceRef): String;        fun decodeSourceRef(text: String): SourceRef
    // decode* throw SessionFormatException and nothing else; encode* throw IllegalArgumentException on NaN or infinity
}
```

Format: JSON written and read by a small hand-written writer and reader in this package (`internal`, D-12). Top level `{"format":"photobench-session","version":1,...}`. Doubles written with `Double.toString()` and read with `toDouble()`: bit for bit, so a restored document equals the saved one (T06 R3). Strings JSON-escaped. Unknown fields ignored; a missing field, a wrong type, another `format` or a higher `version` is a `SessionFormatException` naming the field. A mark that appears in many states is written once in a table and referred to by index, so a long session grows linearly. `cropAuto` and a join ref's layout are stored.

#### 4.2.10a `MetaListing.kt` (v1.1, M9)

`MetaGroup`, `BlockKind`, `MetaField`, `MetaBlock`, `MetaListing`, `MetadataLister`: the shapes in §5 M9 item 4; the file's KDoc holds the key and group rules. Test fixtures for it: `ViewerFixtures` and `ViewerPlanted` in §4.3's folder, `Fixtures.viewer(format)` in `testing`.

#### 4.2.11 `Limits.kt` (T01 CCR-1.4, T03 CCR-3.3, T04)

```kotlin
object Limits {
    const val PIXEL_CAP: Long = 64_000_000
    const val MAX_SIDE: Int = 65_500                    // the largest JPEG side [M: libjpeg]
    const val MIN_CROP_PX: Double = 16.0
    const val STRAIGHTEN_MAX_DEG: Double = 45.0
    const val STRAIGHTEN_STEP_DEG: Double = 0.1
    const val DEFAULT_QUALITY: Int = 92
    const val QUALITY_FLOOR: Int = 40
    const val QUALITY_MAX: Int = 100
    const val DOWNSCALE_OFFER_QUALITY: Int = 80
    const val HEIC_COPY_QUALITY: Int = 95
    const val PREVIEW_LONG_SIDE: Int = 2048             // or the window's long side, whichever is larger
    const val EMPTY_TOLERANCE: Int = 12
    const val EMPTY_FRACTION: Double = 0.99
    const val JOIN_MIN_CELLS: Int = 2
    const val JOIN_MAX_CELLS: Int = 9
    const val JOIN_MAX_GAP: Int = 1_000
    const val WIDE_MIN_WIDTH_DP: Int = 600
    const val SESSION_MAX_AGE_DAYS: Int = 7
    val TARGET_PRESETS_BYTES: List<Long> = listOf(500_000, 1_000_000, 2_000_000, 5_000_000, 10_000_000)   // 1 KB = 1000 bytes
    const val SAVE_RELATIVE_PATH: String = "Pictures/Photo Bench/"
    const val CLEAN_SUFFIX: String = "_clean"
    const val TEST_NAME_PREFIX: String = "pbtest_"     // every fixture and every file saved from one in a test
    /** The one cap formula for a single picture: k = min(1, sqrt(cap / pixels), maxSide / width, maxSide / height); each side floored, >= 1.
     *  (A join is capped by T03's layout, which keeps gaps.) */
    fun capToPixels(size: IntSize, cap: Long = PIXEL_CAP, maxSide: Int = MAX_SIDE): IntSize
}
```

### 4.3 `core/model` test fixtures (`core/model/src/testFixtures/kotlin/.../core/model/fixtures/`)

Pure Kotlin, usable from JVM tests (`testImplementation(testFixtures(project(":core:model")))`) and, re-exported by `testing`, from device tests. Never on a main configuration (`deps-check` R6). It shares no code with `core/meta` (T02) and is written without it. Fabricated values only (a made-up location, camera "TestCam T-1", dates in 2001, planted marker strings such as `PB-SECRET-GPS` so a test can check that no value leaks).

```kotlin
data class FabricatedMeta(
    val exif: Boolean = true, val gps: Boolean = true, val camera: Boolean = true, val dates: Boolean = true,
    val software: Boolean = true, val author: Boolean = true, val thumbnail: Boolean = true, val orientation: Int? = null,
    val xmp: Boolean = true, val extendedXmp: Boolean = false, val iptc: Boolean = true, val comment: Boolean = true,
    val contentCredentials: Boolean = false,   // APP11 "JP" JUMBF box with a "c2pa" label
    val gainMapMetadata: Boolean = false,      // APP2 MPF and ISO 21496-1
) {
    val expectedKinds: Set<MetaKind>
    fun expectedKindsFor(format: PictureFormat): Set<MetaKind>   // WEBP: no IPTC or COMMENTS; HDR_GAIN_MAP only through hdrgm: in XMP (D-T00-43)
    companion object { val FULL: FabricatedMeta; val ULTRA_HDR_LIKE: FabricatedMeta; val NONE: FabricatedMeta }
}
object JpegFixtures {
    fun withMeta(jpeg: ByteArray, meta: FabricatedMeta, thumbnailJpeg: ByteArray? = null): ByteArray   // after SOI, Pixel order
    fun appendAfterEoi(jpeg: ByteArray, trailing: ByteArray): ByteArray
    fun truncated(jpeg: ByteArray, keep: Int): ByteArray
}
object PngFixtures {
    fun chunk(type: String, data: ByteArray): ByteArray
    fun withMeta(png: ByteArray, meta: FabricatedMeta): ByteArray          // eXIf, iTXt (XMP), tEXt, zTXt, tIME before IDAT
}
object WebpFixtures {
    fun container(imageChunk: ByteArray, width: Int, height: Int, meta: FabricatedMeta, icc: ByteArray? = null): ByteArray   // VP8X + chunks
    fun imageChunkOf(webp: ByteArray): ByteArray
}
object GifFixtures { fun tiny(): ByteArray }
/** The independent reader of OUT-4's checks. Walks segments and chunks; never searches bytes for a signature. Reads a File in a stream
 *  (a 25 MB photo is not loaded whole) or a small ByteArray. */
object ContainerWalker {
    data class Part(val name: String, val offset: Long, val length: Long, val ident: String?)
    data class Walk(val format: PictureFormat, val parts: List<Part>, val primaryEoiOffset: Long?, val trailingBytes: Long, val problems: List<String>)
    fun walk(file: java.io.File): Walk;                    fun walk(bytes: ByteArray): Walk
    /** What a clean file may not hold (empty = clean): EXIF (or more than orientation when allowOrientation), XMP, extended XMP, APP13, COM,
     *  MPF, APP11, ISO 21496-1, any APPn but JFIF/ICC_PROFILE/Adobe, a JFIF or EXIF thumbnail, bytes after the primary EOI; PNG eXIf, tEXt,
     *  zTXt, iTXt, tIME, caBX, gmAP, gdAT; WebP EXIF, XMP, unknown chunks. */
    fun findings(file: java.io.File, allowOrientation: Boolean = false): List<String>
    fun findings(bytes: ByteArray, allowOrientation: Boolean = false): List<String>
    fun hasIcc(file: java.io.File): Boolean
    /** JPEG: SHA-256 of the bytes from the first SOS to the primary EOI; PNG: of the IDAT data; WebP: of the VP8/VP8L payload. */
    fun imageDataHash(file: java.io.File): String
}
```

### 4.4 `contracts` (Android library)

Package `com.highsierralabs.photobench.contracts`. Interfaces and small types; three small pieces of code: the matrix conversions, `shareIntent`, `EncodedFile`.

#### 4.4.1 `AndroidAffine.kt` (T05 C6)

```kotlin
fun Affine.copyInto(m: android.graphics.Matrix)          // no allocation
fun Affine.toMatrix(): android.graphics.Matrix
fun android.graphics.Matrix.toAffine(): Affine
fun Affine.toComposeMatrix(): androidx.compose.ui.graphics.Matrix
fun RectD.toRectF(): android.graphics.RectF
```

#### 4.4.2 `PictureSource.kt` (T05 C5, T04)

```kotlin
enum class Purpose { PREVIEW, EXPORT }
interface PreparedPicture {
    val sourceSize: IntSize                                        // upright full-resolution size
    /** Any thread that owns the canvas; no allocation per call. */
    fun draw(canvas: android.graphics.Canvas, sourceToCanvas: Affine)
    fun release()                                                  // frees its bitmaps; draw after release draws nothing
}
interface Preview : PreparedPicture                                // for the screen (mip-mapped, gain map dropped)
interface PictureSource {
    val size: IntSize
    suspend fun prepare(scale: Double, purpose: Purpose): PreparedPicture   // scale = output px per source px
}
```

#### 4.4.3 `Imaging.kt` (T04; T05 C5; T07 3, 5; T08 1, 2; T09 4)

One instance for the process (from T04's factory); `open` copies into the given session's folder.

```kotlin
sealed interface OpenResult {
    data class Opened(val ref: SourceRef.File, val bytes: Long) : OpenResult        // ref carries name, MIME, upright size, orientation
    data class Unsupported(val mimeType: String?, val detected: PictureFormat, val deviceCannotDecode: Boolean) : OpenResult
    data class Unreadable(val reason: String) : OpenResult       // reason names no metadata value
}
enum class OutputFormat(val mimeType: String, val extension: String) { JPEG("image/jpeg", "jpg"), PNG("image/png", "png") }
sealed interface ExportRequest {
    data class Quality(val format: OutputFormat, val quality: Int = Limits.DEFAULT_QUALITY) : ExportRequest   // quality: JPEG only
    data class JpegTarget(val maxBytes: Long) : ExportRequest
    data class PngTarget(val maxBytes: Long) : ExportRequest     // the downscaled PNG that fits (reconcile.md)
}
/** An encoded, already stripped file in the app's private export cache. */
class EncodedFile(val file: java.io.File, val format: OutputFormat, val size: IntSize, val quality: Int?) {
    val bytes: Long                                              // the file's length
    fun delete(): Boolean
}
sealed interface ExportResult {
    data class Encoded(val file: EncodedFile) : ExportResult     // bytes measured after stripping, and these very bytes are saved (D-06)
    data class Unreachable(val floorBytes: Long, val offer: Encoded?) : ExportResult   // offer: the downscale at DOWNSCALE_OFFER_QUALITY that fits
    data class Failed(val message: String) : ExportResult
}
enum class ExportPhase { DECODING, DRAWING, ENCODING, SEARCHING, WRITING }
data class ExportProgress(val phase: ExportPhase, val fraction: Float, val step: Int = 0, val of: Int = 0,
                          val lastQuality: Int? = null, val lastBytes: Long? = null)
data class OutputPlan(val size: IntSize, val uncapped: IntSize, val capped: Boolean)

interface Imaging {
    suspend fun open(uri: android.net.Uri, session: SessionId): OpenResult
    fun openInput(ref: SourceRef.File): java.io.InputStream          // the stored copy, unchanged; not on main; caller closes
    suspend fun source(ref: SourceRef): PictureSource
    suspend fun loadPreview(source: SourceRef, maxLongSide: Int): Preview
    /**
     * Main thread or any thread owning the canvas; no I/O, no bitmap allocation per call. The picture, then the marks through the
     * MarkPainter the implementation was built with, under one source-to-canvas matrix. OUTPUT: doc.sourceToOutput() then frameToCanvas,
     * clipped to the output rectangle. TURNED: doc.geometry.sourceToTurned(sourceSize) then frameToCanvas, unclipped.
     */
    fun paint(canvas: android.graphics.Canvas, doc: EditDoc, preview: Preview, frame: ToolFrame, frameToCanvas: Affine)
    fun plan(doc: EditDoc): OutputPlan                               // pure, the export's own sizes; any thread
    /** onProgress may be called from any thread. Cancelling deletes partial files. Held results are the caller's to delete. */
    suspend fun export(doc: EditDoc, request: ExportRequest, onProgress: (ExportProgress) -> Unit = {}): ExportResult
    suspend fun loadPixels(ref: SourceRef.File, maxLongSide: Int): Pixels            // upright, reduced with a filtered step
    suspend fun loadRegionPixels(ref: SourceRef.File, uprightRect: IntRect): Pixels  // full resolution
}
```

#### 4.4.4 `MediaSaver.kt` (T04 C-1, T08 3, T09 5)

```kotlin
data class SavedPicture(val uri: android.net.Uri, val displayName: String, val bytes: Long, val size: IntSize?, val mimeType: String)
class SaveException(message: String, cause: Throwable? = null) : Exception(message, cause)
interface MediaSaver {
    /** A new pending row under Limits.SAVE_RELATIVE_PATH, written, published. displayName is a wish: never overwrites; returns the name
     *  MediaStore stored. The row is removed on any failure or cancellation. @throws SaveException */
    suspend fun save(file: EncodedFile, displayName: String): SavedPicture
    /** The same, streaming: write fills the row; a throw or a cancellation inside write removes the row. */
    suspend fun saveStream(displayName: String, mimeType: String, size: IntSize?, write: suspend (java.io.OutputStream) -> Unit): SavedPicture
}
```

#### 4.4.5 `SessionStore.kt` (T04, T10)

```kotlin
@JvmInline value class SessionId(val value: String)               // [a-z0-9-]+, also the folder name
/** Sessions live in noBackupFilesDir/sessions/<id>/ (the orchestrator's decision: the system may clear the cache, which would break PL-4). */
interface SessionStore {
    val root: java.io.File                                         // what SourceRef.File.key is relative to
    suspend fun create(): SessionId                                // the folder exists afterwards
    fun folder(id: SessionId): java.io.File                        // any thread; no I/O
    suspend fun write(id: SessionId, state: SessionState)          // atomic; T10 is the one writer
    suspend fun read(id: SessionId): SessionState?                 // null when missing or unreadable (the reason logged, never the content)
    suspend fun latest(): SessionId?
    suspend fun delete(id: SessionId)                              // the state and every copied original
    suspend fun deleteOlderThan(maxAgeDays: Int = Limits.SESSION_MAX_AGE_DAYS): Int   // and the export cache; how many sessions went
}
```

#### 4.4.6 `MarkPainter.kt` (T06 R2)

```kotlin
interface MarkPainter {
    /** Called from the main thread and an export thread at once: re-entrant. What it draws is what is saved (no selection decoration).
     *  Imaging calls it after the picture, under the same source-to-canvas matrix. */
    fun draw(canvas: android.graphics.Canvas, marks: List<Mark>, sourceToCanvas: Affine)
    /** The id of the topmost mark (last in the list first) within tolerancePx of (x, y), canvas px; null if none. */
    fun hitTest(marks: List<Mark>, sourceToCanvas: Affine, x: Float, y: Float, tolerancePx: Float): Long?
}
```

#### 4.4.7 `EditorTool.kt` (T05 C1, the fuller statement)

```kotlin
enum class ToolFrame { OUTPUT, TURNED }   // OUTPUT: output px (crop, times scale). TURNED: turned-frame px, scale ignored, the whole straightened picture
/**
 * Implemented by the editor (T05) and by testing-ui's ToolTestHost (T13), both over EditSession, so a tool that works in one works in the
 * other. Every val is snapshot-backed (read in a draw lambda it invalidates drawing only). Main thread only. propose never touches the
 * undo stack and may be called every frame; commit pushes once (a doc equal to committed pushes nothing) and drops the proposal; cancel
 * drops the proposal; the host calls ToolSession.finishPending() before an undo, a redo, a tool switch, a save and leaving the screen;
 * two-pointer gestures always belong to the viewport (ui/common, T13). Persisting the history is not the host's job here (T10 does it).
 */
@androidx.compose.runtime.Stable
interface ToolHost {
    val shown: EditDoc; val committed: EditDoc
    val sourceSize: IntSize
    val frame: ToolFrame
    val frameToScreen: Affine            // frame px -> viewport px
    val sourceToScreen: Affine           // source px -> viewport px, for the frame shown
    val viewportSize: IntSize
    fun propose(doc: EditDoc); fun commit(doc: EditDoc); fun cancel()
}
@androidx.compose.runtime.Stable
interface ToolSession {
    @androidx.compose.runtime.Composable fun Overlay(modifier: androidx.compose.ui.Modifier)   // above the picture; pointer input before the viewport
    @androidx.compose.runtime.Composable fun Controls(modifier: androidx.compose.ui.Modifier)
    fun finishPending()                  // commit what is half-finished (text being typed)
}
interface EditorTool {
    val id: String                       // stable, persisted
    @get:androidx.annotation.DrawableRes val icon: Int     // ui/common's icon set (T13)
    @get:androidx.annotation.StringRes val label: Int
    val frame: ToolFrame
    @androidx.compose.runtime.Composable fun rememberSession(host: ToolHost): ToolSession
}
```

#### 4.4.8 `PicturePicker.kt` and `Share.kt` (T07 4, T10 A-5, T08 5, T09 6)

```kotlin
fun interface PickerLauncher { fun launch() }
interface PicturePicker {
    /**
     * A launcher bound to this composition. maxItems 1: one picture; 2 or more: several, clamped to what the system picker allows
     * (NO_LIMIT asks for that maximum; the clean flow uses it, the join asks for Limits.JOIN_MAX_CELLS). onResult gets content URIs in the
     * order picked (empty when cancelled), on the main thread, also when the result arrives after a rotation. Implemented by ui/common's
     * SystemPicturePicker (T13).
     */
    @androidx.compose.runtime.Composable fun rememberLauncher(maxItems: Int, onResult: (List<android.net.Uri>) -> Unit): PickerLauncher
    companion object { const val NO_LIMIT: Int = Int.MAX_VALUE }
}
/** The chooser: ACTION_SEND for one, ACTION_SEND_MULTIPLE for several; EXTRA_STREAM, ClipData of every URI, FLAG_GRANT_READ_URI_PERMISSION. */
fun shareIntent(uris: List<android.net.Uri>, mimeType: String): android.content.Intent
```

#### 4.4.9 `Services.kt`

```kotlin
/** One per flow: T10 makes it from T04's ImagingFactory parts with the flow's session; a debug host does the same with a session it creates. */
data class Services(
    val imaging: Imaging,
    val mediaSaver: MediaSaver,
    val sessions: SessionStore,
    val picker: PicturePicker,
    val session: SessionId,              // the flow's session: Imaging.open(uri, services.session)
)
val LocalServices: androidx.compose.runtime.ProvidableCompositionLocal<Services>   // staticCompositionLocalOf { error(...) }
```

Editor tools are not services: T10 passes them to the editor. The stripper and the mark painter are given to T04's factory, not to features.

### 4.5 `ui/common`: what T13 provides

Specified in `plans/T13-ui-common.md` §4: `PhotoBenchTheme`, `toolPlacement`, `BenchScaffold`, `ZoomableViewport`, `ViewportState`, `Modifier.toolPointerInput`, `ColourRow`, `SizePicker`, `Formats` (with `capNotice`), the `pb_ic_*` icons and `BenchIcons`, the `pb_*` strings, `SystemPicturePicker`. T00 writes only the build file.

### 4.6 `testing` (Android library; test source sets only)

Package `com.highsierralabs.photobench.testing`. No dependency on `ui/common`. Everything that reads or writes a test file goes through here.

#### 4.6.1 Annotations, arguments, reports

```kotlin
@Retention(RUNTIME) @Target(CLASS, FUNCTION) annotation class PhoneSuite   // only device-suite --phone runs it
@Retention(RUNTIME) @Target(CLASS, FUNCTION) annotation class Smoke        // the release smoke pass on tablet and api29
/** A class with methods phase1 and phase2: the scripts run phase1, then Home and am kill of the target package, then phase2 (T10 A-2). */
@Retention(RUNTIME) @Target(CLASS) annotation class TwoPhase
object TestArgs { fun string(key: String): String? }
object TestReport {
    fun line(text: String)                                   // a status line printed verbatim ("PF3 case=...", "PF1 ...", "OUT4 ...")
    fun metric(name: String, value: Double, unit: String)    // printed as "METRIC name=value unit"
}
```

#### 4.6.2 Pictures (T05 C10, T07 8, T08 7, T04, T03)

```kotlin
object TestPictures {
    /** Four corner patches (8% of the short side): TL red, TR green, BR blue, BL yellow; an up-arrow at the centre; a 3x3 lattice of distinct
     *  saturated dots; a fine grey grid on mid grey; no white anywhere. */
    fun card(width: Int, height: Int): Bitmap
    val CARD_CORNERS: Map<String, Int>; val CARD_DOTS: List<Int>
    fun neutral(width: Int, height: Int): Bitmap                       // low-contrast grey gradient
    fun colourCard(width: Int, height: Int, colour: Int): Bitmap
    fun ruledCard(width: Int, height: Int, fill: Int, bandColour: Int, bandPx: Int, edges: Set<String>): Bitmap   // "left","top","right","bottom"
    fun withMargins(content: Bitmap, margins: Trim, colour: Int, noiseAmplitude: Int = 0, seed: Long = 1): Bitmap
    fun letterboxed(content: Bitmap, barPx: Int, vertical: Boolean, colour: Int = Argb.BLACK): Bitmap
    fun noise(width: Int, height: Int, seed: Long = 1): Bitmap          // JPEG at 92 is several MB at 6 MP
    fun checkerboard(size: Int): Bitmap                                 // 1 px black and white squares
    fun alphaCard(width: Int, height: Int): Bitmap                      // right half alpha 0
    fun p3Card(width: Int, height: Int): Bitmap                         // Display P3
    fun orientedCard(width: Int, height: Int, orientation: Int): Bitmap // stored pixels pre-turned: applying n shows the card upright
}
```

#### 4.6.3 Files, URIs and the device cache (T04, T07 8, T08 7, T09 7, T02 CCR-2.4)

```kotlin
enum class FixtureFormat { JPEG, PNG, WEBP }
object Fixtures {
    fun encode(bitmap: Bitmap, format: FixtureFormat, quality: Int = 90): ByteArray     // gain map dropped; WEBP lossless; small pictures only
    fun withMeta(bytes: ByteArray, format: FixtureFormat, meta: FabricatedMeta = FabricatedMeta.FULL): ByteArray
    fun orientedJpeg(orientation: Int, width: Int = 600, height: Int = 400): ByteArray
    fun orientedPng(orientation: Int, width: Int = 600, height: Int = 400): ByteArray    // eXIf
    fun orientedWebp(orientation: Int, width: Int = 600, height: Int = 400): ByteArray   // EXIF chunk
    fun ultraHdrLikeJpeg(orientation: Int = 1): ByteArray   // ULTRA_HDR_LIKE meta, EXIF thumbnail, a trailing gain-map-like JPEG with its own XMP and EXIF
    fun pngWithEverything(): ByteArray; fun webpWithEverything(): ByteArray
    fun plainJpeg(): ByteArray; fun truncatedJpeg(): ByteArray; fun gif(): ByteArray; fun avifHeaderFile(): ByteArray
    fun heic(): ByteArray?; fun heic(width: Int, height: Int): ByteArray?   // the card as a real HEIC made on the device (D-T00-41); null where it cannot
    val heicUnavailableReason: String                                     // why the last heic() was null, or how it made its file
    /** Built once per device and fixture version under /data/local/tmp/photobench-fixtures-v1/ (shared by every test package; API 31+;
     *  below 31 in the test package's cache); returns a copy in the caller's cache. */
    fun largeJpeg(size: IntSize): java.io.File
    fun large8160x6120Jpeg(): java.io.File; fun large12MpJpeg(): java.io.File            // 4000 x 3000
}
data class FixtureUri(val uri: Uri, val displayName: String, val mimeType: String, val size: IntSize)
object FixtureUris {
    /** content:// from testing's provider (authority "<test package>.pbtest"), DISPLAY_NAME = Limits.TEST_NAME_PREFIX + name; no MediaStore row. */
    fun of(context: Context, name: String, bytes: ByteArray, mimeType: String): FixtureUri
    fun ofFile(context: Context, name: String, file: java.io.File, mimeType: String): FixtureUri
    fun png(context: Context, name: String, bitmap: Bitmap): FixtureUri
    fun clear(context: Context)
}
object MediaStoreFixtures {
    fun insert(context: Context, bytes: ByteArray, name: String, mimeType: String, relativePath: String = "Pictures/PhotoBenchTest/"): Uri
    fun rowsWithPrefix(context: Context, relativePath: String = Limits.SAVE_RELATIVE_PATH): List<Uri>   // pending rows included (D-T00-42)
    fun deleteWithPrefix(context: Context)           // every row this package owns whose name starts with the prefix, pending ones included
}
```

#### 4.6.4 Reading results (T05 C10, T04, T09 7)

```kotlin
object PixelProbe {
    fun colourAt(b: Bitmap, x: Int, y: Int): Int
    fun matches(a: Int, b: Int, tolerance: Int): Boolean
    fun centroidOf(b: Bitmap, colour: Int, tolerance: Int, region: IntRect? = null): Vec2?
    fun boundsOf(b: Bitmap, colour: Int, tolerance: Int, region: IntRect? = null): IntRect?
    fun countOf(b: Bitmap, colour: Int, tolerance: Int, region: IntRect? = null): Int
    fun meanAbsDiff(a: Bitmap, b: Bitmap): Double
    fun reduceTo(b: Bitmap, width: Int, height: Int): Bitmap
    data class Stats(val mean: Double, val sd: Double)
    fun greyStats(b: Bitmap, region: IntRect? = null): Stats
}
object SavedFiles {
    fun copyToCache(context: Context, uri: Uri): java.io.File      // streamed
    fun decode(file: java.io.File, maxLongSide: Int? = null): Bitmap   // ARGB_8888, orientation NOT applied, gain map removed (API 34+)
    fun sizeOf(file: java.io.File): IntSize
    fun sha256(file: java.io.File): String
}
object CleanCheck {
    /** Both independent readers: ContainerWalker.findings and AndroidX ExifInterface (every tag it knows absent; orientation alone when allowed). */
    fun findings(file: java.io.File, allowOrientation: Boolean = false): List<String>
    fun assertClean(file: java.io.File, expectIcc: Boolean?, allowOrientation: Boolean = false)   // AssertionError naming kinds, never values
}
object Screen { fun capture(): Bitmap }                 // UiAutomation.takeScreenshot()
```

#### 4.6.5 Device and timing helpers (T05 C10, T04, T07 8)

```kotlin
object NativeHeapProbe { fun start(periodMs: Long = 5): Session; class Session { val baseline: Long; val peak: Long; fun stop() } }
object FrameStats {
    fun reset(packageName: String)
    data class Stats(val frames: Int, val medianMs: Double, val p95Ms: Double, val maxMs: Double, val refreshHz: Double)
    fun read(packageName: String): Stats
}
object InputInjector {
    fun drag(path: List<Vec2>, durationMs: Long, rateHz: Int)     // real MotionEvents through UiAutomation, paced in real time
    fun pinch(center: Vec2, fromSpanPx: Double, toSpanPx: Double, durationMs: Long, rateHz: Int = 60)
}
object DeviceShell {
    fun run(command: String): String                   // the shell user
    fun copyFile(path: String, to: java.io.File)       // "cat <path>", streamed
    fun writeFile(path: String, from: java.io.File)    // API 31+; else UnsupportedOperationException
}
```

#### 4.6.6 The operator's photos, for `@PhoneSuite` classes (T04 M9, T05, T06, T09 M4)

The scripts pass one argument, `photoDir` (a device folder under `/data/local/tmp/`); every phone-suite class reads only through this object, which logs file name and pixel size only.

```kotlin
object PhonePhotos {
    val dir: String?; val available: Boolean
    fun names(): List<String>
    fun describe(name: String): String                 // "name WxH"
    fun copy(context: Context, name: String): PhonePhoto   // a copy in the test package's cache; close() deletes it
    fun largest(context: Context): PhonePhoto?         // the one with the most pixels, for the PF-3 benches
}
class PhonePhoto(val uri: Uri, val file: java.io.File, val name: String, val size: IntSize) : java.io.Closeable
```

#### 4.6.7 Fakes (T04, T05 C10, T07 8, T09 7)

```kotlin
object FakeMarkPainter : MarkPainter                     // draws nothing, hits nothing
object PassThroughStripper : MetadataStripper            // copies input to output, Stripped with no kinds
class RecordingStripper(private val inner: MetadataStripper = PassThroughStripper) : MetadataStripper { val calls: List<StripPolicy> }
class FakePicturePicker(results: List<List<Uri>>) : PicturePicker { val requests: List<Int> }   // launch() delivers the next queued result
class FileMediaSaver(dir: java.io.File) : MediaSaver { val saved: List<SavedPicture> }          // into dir, file:// URIs, never overwrites
```

#### 4.6.8 Share receiver (T08 7, T09 7)

`ShareReceiverActivity` in `testing`'s manifest (merged into each test APK only), exported, filtering `ACTION_SEND` and `ACTION_SEND_MULTIPLE` for `image/*`; started, it reads every URI it was given and publishes `Received(uris, sha256s, mimeType)` in a companion `StateFlow`. It shares the test package's user id, so it does not prove a grant across apps (an inspection, reconcile.md).

#### 4.6.9 Debug host base (M2, M6)

```kotlin
abstract class HostActivity : androidx.activity.ComponentActivity() {
    /** Wrap it in your module's theme yourself (ui/common's PhotoBenchTheme, or testing-ui's HostTheme). */
    @androidx.compose.runtime.Composable abstract fun Content(extras: HostExtras)
}
class HostExtras(intent: android.content.Intent) {
    fun string(key: String): String?                    // any "pb.*" extra the module defines
    val theme: String                                   // "pb.theme": light | dark | system (default)
    val orientation: String?                            // "pb.orientation": portrait | landscape; applied by the base
}
```

The base adds a small "Recreate" button in a corner (bare Material 3, tagged `pb.host.recreate`) and logs `PB_HOST ready` when first drawn.

### 4.7 `testing-ui`: what T13 provides

`HostTheme`, `ToolTestHost`, `ToolTestHostState`, `rememberToolTestHostState`, `ToolTestTags` (T06 R1), specified in T13's plan. T00 writes only the build file.

### 4.8 `scripts/` (Node 24, no dependencies)

Shared code in `scripts/lib/` (its `README.md` is for writers of `checks/*.mjs`): `drive.mjs` and `external-checks.mjs` (the follow-up, D-T00-44), `paths.mjs`, `gradle.mjs`, `devices.mjs`, `instrument.mjs`, `modules.mjs`, `manifest-check.mjs` (exported `checkReleaseManifest(apkPath)`, also called by T12's `tools/release-check.mjs`, T12 R-2). Exit codes: 0 pass, 1 fail, 2 bad usage; `device-suite.mjs` also 3 for "skipped, saying why".

| Command | What it does |
|---|---|
| `node scripts/check-task.mjs <id> [--device] [--class <Class[#method]>] [--on <role>]` | M3 |
| `node scripts/check-task.mjs <id> --device --phone-suite-dry-run [--arg key=value ...]` | Only the module's `@PhoneSuite` classes, on the emulator, with the arguments; prints their lines; judges pass/fail only (T05 C11.2, T04) |
| `node scripts/deps-check.mjs [--selftest]` | M3 |
| `node scripts/device.mjs list` | Role, model, Android version, state; refused ones "refused: <why>", no serial |
| `node scripts/device.mjs shot --on <role> --task <id> --out <file>` | PNG; under `.tmp/` for an emulator; outside the repository for `real-phone` |
| `node scripts/device.mjs host <id> --on <role> [--module <dir>] [--extra key=value ...]` | Build, install, start the debug host (T05 C11.5) |
| `node scripts/device.mjs input --on <role> --task <id> tap <x> <y>` / `swipe <x1> <y1> <x2> <y2> <ms>` / `longpress <x> <y> <ms>` / `path "<x>,<y>,<t>;..."` | Screen px; `path` replays one finger with `input motionevent` at the given ms offsets (T05 C11.4, T07 9) |
| `node scripts/device.mjs install\|uninstall --on <role> --task <id> <apk\|package>` | Only packages starting `com.highsierralabs.photobench` |
| `node scripts/device.mjs shell --on <role> --task <id> -- <args...>` | Emulators: anything but `pm uninstall` of another package and `reboot` (so `screenrecord`, `settings put global sysui_demo_allowed`, demo-mode broadcasts, `uiautomator dump`, `input`, `content`, `cp`: T10, T12 R-1); `real-phone`: the allow-list of M2 |
| `node scripts/device.mjs push\|pull\|rm --on <role> --task <id> <paths>` | Remote paths only under `/data/local/tmp/photobench-`; `pull` refused on `real-phone` |
| `node scripts/device.mjs instrument --on <role> --task <id> --module <dir> [--class ...] [--annotation ...] [--not-annotation ...] [--arg key=value ...] [--no-restart]` | Install and run a module's test APK; exit 1 on any failed or crashed case; `--no-restart` passed to `am instrument` (T10 A-2) |
| `node scripts/device.mjs two-phase --on <role> --task <id> --module <dir> --class <Class>` | `phase1` with `--no-restart`, `input keyevent HOME`, `am kill <target package>`, `phase2` with `--no-restart`; one result |
| `node scripts/device.mjs release <id>` | Give back the task's leases |
| `node scripts/emu.mjs up\|down\|status <role> [--window]` | M2; roles phone, phone2, phone3, phone4, tablet, api29 (ports 5554, 5560, 5562, 5564, 5556, 5558; D-T00-45) |
| `node scripts/gate.mjs [--no-device]` | M7; member "external checks" after the device suite (D-T00-44) |
| `node scripts/device-suite.mjs --avd tablet --smoke \| --avd api29 --smoke \| --phone` | M8 |

`check-task --device` and the gate run each module with `-e notAnnotation com.highsierralabs.photobench.testing.PhoneSuite,com.highsierralabs.photobench.testing.TwoPhase`, then each `@TwoPhase` class (found with `-e annotation ...TwoPhase -e log true`) through `two-phase`.

## 5. Plan of work

Milestones in order of risk, everything the first wave needs first (M1 to M6). Every Gradle command is run with the JDK named in the same call until M3's scripts do it. Never `connectedAndroidTest`, never `./gradlew --stop`.

**M1. The module skeleton, isolated parallel builds, the catalog additions.** Goal: all fifteen modules configure and build, and two Gradle runs at once in this tree neither collide nor queue.

Work:

1. `settings.gradle.kts`: the fourteen paths of §4.1 beside `:app`.
2. Catalog: `kotlinx-coroutines-android` and `kotlinx-coroutines-test` at the version `./gradlew :app:dependencyInsight --dependency kotlinx-coroutines-core --configuration debugRuntimeClasspath` reports (expected 1.9.0; another one is used with a decision-log entry); the `android-lint` plugin alias. Nothing else.
3. Root `build.gradle.kts` (D-T00-02): `allprojects`: when `pb.buildRoot` is set, `layout.buildDirectory` = `<pb.buildRoot>/<module dir>` (root: `_root`); a distinct `group` per parent path (`:core:join` and `:feature:join` share a leaf name). `subprojects`: `plugins.withId("com.android.library")` / `("com.android.application")` set compileSdk (the minor form), minSdk 29, Java 17, the runner; `withId("org.jetbrains.kotlin.jvm")` sets Java 17, `jvmTarget` 17 and `java.awt.headless=true` for every `Test` task; an explicit Kotlin module name `photobench-<path with dashes>` where the compiler options expose it.
4. One build file per module: plugins, `namespace`, `buildFeatures.compose`, the dependencies of §4.1 one per line (`implementation(project(":x"))`, `api(project(":x"))`). `core/model` also `java-test-fixtures`; the four core modules `com.android.lint`; `core/meta`'s test task `maxHeapSize = "256m"`.
5. `app/build.gradle.kts`: the module dependencies and `androidTestImplementation(project(":testing-ui"))`; the release hook waits for M7.
6. `gradle.properties`: keep `-Xmx3g`; add `org.gradle.parallel=true`.
7. To prove the skeleton: one Kotlin file each in `core/model` (`Limits.kt`), its `testFixtures`, `contracts` and `testing`, and one JVM test in `core/model`.

Proof steps (key lines under Progress):

- a. `./gradlew help` configures fifteen projects. `./gradlew :feature:editor:assembleDebug :core:geometry:build :feature:editor:assembleDebugAndroidTest :ui:common:assembleDebug :testing-ui:assembleDebug`: **does an Android library and a Kotlin JVM module with no `src/` at all build?** If a library needs a manifest: the root block points it at `gradle/empty-manifest/AndroidManifest.xml` only when `src/main/AndroidManifest.xml` does not exist. If a JVM module fails: the same "only when absent" switch for its source folder. If `assembleDebugAndroidTest` makes no APK for a module without androidTest sources, the scripts report it as "no device tests".
- b. `testing` compiles against a class from `api(testFixtures(project(":core:model")))`. Fallback: add `core/model/src/testFixtures/kotlin` as an extra test source folder where needed (T00 owns those build files); `deps-check` is told.
- c. `./gradlew :app:assembleDebug` packs `core:join` and `feature:join` without a duplicate class, coordinate or `META-INF/*.kotlin_module`.
- d. **Isolation.** Two runs started within a second of each other from two shells:
  - A: `./gradlew -Ppb.buildRoot=.tmp/TA/b --project-cache-dir .tmp/TA/gc -Pkotlin.project.persistent.dir=.tmp/TA/kotlin "-Dorg.gradle.jvmargs=-Xmx2g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8" -Dorg.gradle.daemon.idletimeout=600000 -Pkotlin.compiler.execution.strategy=in-process --max-workers=4 :testing:assembleDebugAndroidTest :core:model:test`
  - B: the same with `TB` and `:contracts:assembleDebug :testing:assembleDebug`.
  - Pass when: both `BUILD SUCCESSFUL`; outputs only under `.tmp/TA/b` and `.tmp/TB/b`; no module folder gained `build/`, and the root `.gradle/` and `.kotlin/` were not written (listings before and after); with `--info`, neither waited more than a few seconds on "Waiting to acquire"; the pair's wall time under 1.5 times the longer alone; `./gradlew --status` (read only) shows two busy daemons during and two idle after, gone ten minutes later; a second A run is incremental; the pair's peak memory recorded (five at once must stay under about 25 GB).
  - **Decision rule:** all pass: isolated runs. Any fails and two different fixes do not cure it: the fallback, a lock file `.tmp/gradle.lock` (holder and start time, stale after 30 minutes) around a plain run, printing "waiting for the Gradle lock held by T06 since 14:02". Logged and in the handoff.
- e. The longest path under `.tmp/TB/b`; over 240 characters: shorten and record.

**M2. One device at a time, by role; the debug host; two-phase runs; the new AVDs.** Goal: scripts that reach only the devices they may, an instrumented test run on one named target, a host started by `am start` and photographed, the two-phase runner, and the two new AVDs booted once.

Work:

1. `scripts/lib/paths.mjs`: JDK from `JAVA_HOME`, else `C:/Program Files/Android/Android Studio/jbr`; SDK from `ANDROID_HOME`, `ANDROID_SDK_ROOT`, `sdk.dir` in `local.properties` (unescaped), else `%LOCALAPPDATA%/Android/Sdk`; aapt2 from the highest `build-tools/*`. Nothing found is written anywhere. Gradle through `cmd.exe /d /s /c gradlew.bat ...` (Node 24 refuses a `.bat` without a shell).
2. `scripts/lib/devices.mjs`:
   - `adb devices -l` gives serials, states, `model:`. An `emulator-*` serial is asked `emu avd name`: `Medium_Phone_API_36.1` = `phone`, `PB_Tablet_API_36.1` = `tablet`, `PB_Phone_API_29` = `api29`; any other AVD refused.
   - A physical device is `real-phone` only when its `model:` is exactly `Pixel_9_Pro_XL`; then one `getprop ro.product.model` confirms "Pixel 9 Pro XL". **Nothing is run on any other physical device**: `Pixel_XL`, unauthorized, offline or modelless are refused from the `adb devices -l` line alone ("refused: old Pixel XL (off limits)" / "refused: unknown device", no serial).
   - Serials stay in memory; every call is `adb -s`; no output, file or log carries a physical serial.
   - **Lease** (reconcile.md, T05 C11.6): screen-driving or installing commands need `--task <id>` (or `PB_TASK`) and hold `.tmp/device-lease/<role>.json` (task, pid, expiry): 10 minutes, renewed by each command of that task; another task waits ("phone is held by T06 until 14:12"), polling every 5 s, up to `--wait` minutes (default 20), then exits 1; a dead, expired holder is taken over with a `QUALIFY` line.
   - `real-phone` shell allow-list: `am instrument`, `am start|force-stop` of a `com.highsierralabs.photobench` package, `screencap`, `dumpsys gfxinfo|meminfo|display` (of such a package or none), `getprop`, `ls|rm -rf|mkdir -p` under `/data/local/tmp/photobench-`. Everything else refused with the reason.
3. `scripts/lib/instrument.mjs`: `install -r -t`; `am instrument -w -r` with `-e class`, `annotation`, `notAnnotation`, `--arg` pairs, and `--no-restart` when asked; parse `INSTRUMENTATION_STATUS: class=/test=/stack=`, codes `1` start, `0` pass, `-1` error, `-2` failure, `-3` ignored, `-4` assumption failure, `INSTRUMENTATION_RESULT: shortMsg=`, `INSTRUMENTATION_CODE:`, `INSTRUMENTATION_FAILED`, and `TestReport` lines (printed verbatim). Fail on an error, a failure, a crash, a missing final code or a timeout (8 minutes a module; killed). Ignored and assumption-failed cases print `QUALIFY skipped: Class#method (reason)`; zero cases `QUALIFY no device tests`. `am instrument` exits 0 whatever happened: the parse is the verdict. The two-phase runner: list `@TwoPhase` classes (`-e annotation ... -e log true`); for each, `phase1` with `--no-restart`; `input keyevent 3`; `am kill <target package>` (read from the test APK's instrumentation `targetPackage` with `aapt2 dump xmltree`); `phase2` with `--no-restart`; one result for the pair. Whether `--no-restart` keeps saved state on API 36 is T10 M1's proof; T00 proves only that the commands run in order.
4. `scripts/emu.mjs`: `up <role>` starts `emulator.exe -avd <name> -port <p> -no-snapshot-save -no-boot-anim -no-audio -gpu auto` (`-no-window` unless `--window`), ports phone 5554, tablet 5556, api29 5558, detached; records `.tmp/emu/<role>.json`; waits for `sys.boot_completed` and a responsive `pm path android` (6 minutes on a first boot, else 3); sets the animation scales to 0 (emulators only). Already running: says so, records nothing. `down` stops only what it recorded and waits up to 60 s for the emulator and its `-kill` helpers (about 20 s). `status` per role.
5. `scripts/device.mjs` with the subcommands of §4.8; `host` takes `--module testing` until M3.
6. In `testing`: `src/androidTest/AndroidManifest.xml` declaring `com.highsierralabs.photobench.testing.DebugHostActivity` (exported), a first `HostActivity`, `HostSmokeTest.hostShowsTheCard`, and a scratch `@TwoPhase` class `TwoPhaseSmokeTest` (phase1 writes a marker file in the test package's files dir; phase2 checks it exists and that the process id changed).

Proof:

- `node --test "scripts/test/*.test.mjs"` passes `devices.test.mjs` (recorded `adb devices -l` lines: `Pixel_XL` refused with no command issued, `Pixel_9_Pro_XL` accepted, unauthorized refused, unknown AVD refused, two emulators resolved; the lease waits, renews, takes over a dead holder) and `instrument.test.mjs` (hand-written transcripts: all pass; a failure; a crash; no final code; ignored and assumption cases; status lines; the two-phase sequence).
- Phone AVD running: `node scripts/device.mjs instrument --on phone --task T00 --module testing` reports the cases passed; a broken expected colour makes it exit 1; `two-phase ... --class ...TwoPhaseSmokeTest` passes.
- **Host:** `node scripts/device.mjs host T00 --module testing --on phone --extra pb.scene=card`, then `shot ... --out .tmp/T00/host-card.png`; opened and described. If `am start` is refused: (1) check `android:exported` in the merged test manifest with `aapt2 dump xmltree`; (2) declare the host in the module's `src/debug/` (manifest and Kotlin) instead, still the module's own `src/`, merged into the app's debug build but never release; (3) stop and report.
- `emu.mjs up tablet`, `shot`, `down tablet`, and the same for `api29`: first boots succeed; times and what the screenshots show recorded; no emulator process left.

**M3. The per-task check, the dependency rules, the rest of device.mjs.** Goal: `check-task` and `deps-check` as every executor will use them.

Work:

1. `scripts/lib/modules.mjs`: module dirs from `settings.gradle.kts`; kind from the plugins; a plan's modules are the dirs for which its `ownsMatcher` accepts `<dir>/src/main/kotlin/x.kt` (T05 to `feature/editor`, T10 to `app`, T13 to `ui/common` and `testing-ui`, T00 to `core/model`, `contracts`, `testing`; T11 and T12 to none).
2. `scripts/lib/gradle.mjs`: M1's isolated settings (or the lock fallback); `--console=plain`; the JDK in the child's environment; results from `.tmp/<id>/b/<module>/test-results/**/TEST-*.xml`.
3. `scripts/check-task.mjs`: (1) the plan set parses, the plan's status printed; (2) `deps-check`; (3) one Gradle run: JVM `:m:test`; Android library `:m:testDebugUnitTest :m:assembleDebug :m:assembleDebugAndroidTest`; app the same plus its debug APK; (4) with `--device`: each Android module of the plan through `instrument` on the role (default `phone`) under the lease, excluding `PhoneSuite` and `TwoPhase`, then its `@TwoPhase` classes through `two-phase`; with `--phone-suite-dry-run`, only its `@PhoneSuite` classes with the `--arg` pairs; (5) for T00 also `node --test "scripts/test/*.test.mjs"`; (6) the summary: per module JVM and device counts, every `QUALIFY` again, the time; exit 0 only when nothing failed. A plan with no module runs (1) and (2).
4. `scripts/deps-check.mjs` parses each build file. Rules, each failure with file and line:
   - R1 `core/*`: no Android application or library plugin (`com.android.lint` allowed); main configurations name no project but `:core:model`.
   - R2 `contracts`: only `:core:model`. R3 `ui/common`: only `:contracts`/`:core:model` on main; `:testing` on androidTest only.
   - R4 `imaging`: only `:contracts`/`:core:model` on main. `feature/*`: main only `core/*`, `:contracts`, `:ui:common`; androidTest may add `:imaging`, `:testing`, `:testing-ui`; never another feature.
   - R5 nothing depends on `:app`.
   - R6 `:testing`, `:testing-ui` and `testFixtures(...)` only on test configurations, except inside `testing` (`api(testFixtures(:core:model))`) and `testing-ui` (`api(:testing)`); `testing`'s projects only `:core:model`, `:contracts`; `testing-ui`'s only `:testing`, `:contracts`, `:ui:common`.
   - R7 every external dependency is a `libs.` alias; every catalog library's group starts with `androidx.` or `org.jetbrains.kotlinx` or is `junit`; `junit` and `kotlinx-coroutines-test` only on test configurations or in `testing`.
   - R8 no string coordinate in a build file.
   - `--selftest`: each rule over a planted bad build file in a temporary folder.
5. `device.mjs host <id>` by task; `device.mjs input` (§4.8).

Proof: `node --test "scripts/test/*.test.mjs"` passes `modules.test.mjs` and `deps-check.test.mjs`; `deps-check` passes and `--selftest` catches all eight; `check-task T00` exits 0; `check-task T05` on the empty module exits 0 with "QUALIFY no JVM tests" and "QUALIFY no device tests"; `check-task T11` prints "no module"; a planted feature-on-feature edge in a scratch copy fails `deps-check`, then is restored; `device.mjs input --on phone --task T00 path "100,1000,0;300,1000,400;150,1000,800"` drives the host's `card` scene with `pb.touches=true` and a screenshot shows the touches.

**M4. `core/model` in full.** Goal: §4.2 and §4.3 with JVM tests.

Work: the files of §4.2 and §4.3. Tests:

- `AffineTest`: `then` order; `inverse` and the singular case; `mapRect` of a rotated rectangle; `rotateDegrees(90)` sends (1, 0) to (0, 1); `mapX`/`mapY` equal `mapPoint`; `meanScale`.
- `GeometryTest`: for a 400 x 300 source, all eight turn and flip combinations map the four source corners to hand-written turned-frame corners (literals, not computed by the code); `turnedFrameSize`; `identity` maps the source onto the output; 10 degrees on a square maps the centre to itself and (W', H'/2) to the hand-computed point; crop translation; `outputSize` rounds 199.5 to 200 and 199.49 to 199, never below 1; the constructor refuses 4 turns and 50 degrees; `cropAuto` defaults to true.
- `EditDocTest`: `outputPixelSize` (member and companion agree); `sourceToOutput`; `isUnedited`; `nextMarkId`; `unedited`; `SourceRef.Join.size` equals its layout's canvas.
- `HistoryTest`, `EditSessionTest`: push, undo to start, redo to end, push after undo clears the future, an equal push is a no-op, `replacePresent`; propose leaves the history, commit pushes once, an equal commit pushes nothing, cancel, undo and redo drop the proposal.
- `SessionCodecTest`: round trips (every mark kind; text with `"`, `\`, a newline and an emoji; a join ref with its layout; a 200-state history sharing marks, encoded length growing linearly; 0.1 and 1e-300 bit for bit; `cropAuto` false; each `SourceRef` alone); failures (truncated, another format, version 2, a missing field, a wrong type) each a `SessionFormatException`; 500 random corruptions never another exception.
- `LimitsTest`: `capToPixels` keeps the aspect within a pixel, ends at or under the cap, leaves 6144 x 8160 alone, brings 70000 x 10 to `MAX_SIDE`.
- `MetaReportTest`: `kept` for orientation 1, 6 and 3, cleanable or not.
- `PictureFormatTest`: each format's first bytes, each HEIF brand as major and as compatible, `avif` major, `mif1` major with `avif` compatible and no HEIF brand (OTHER), `mif1` with `heic` compatible (HEIF), GIF, 4 bytes of garbage.
- `PixelsTest`: `readRow`/`readColumn` on a 3 x 2 array.
- `FixturesTest`: JPEGs (baseline and progressive) and a PNG made with `javax.imageio`, a WebP container round an opaque payload, each with `FabricatedMeta.FULL`: `ContainerWalker.findings` lists every kind injected; the plain JPEG has none; the image-data hash is identical before and after injection; ImageIO still decodes the injected JPEG and PNG; a JPEG whose scan contains `MPF` and `Exif` bytes by construction has no findings; a trailing image is reported; `allowOrientation` accepts orientation alone and refuses orientation plus a date; the `File` and `ByteArray` forms agree; `expectedKinds` of each preset.

Proof: `node scripts/check-task.mjs T00` runs these; each class seen to fail once on a planted fault (swap `k = 1` and `k = 3` in `sourceToOriented`; let `push` keep the future; drop the escaping of `"`; make the walker search bytes for `MPF`), then restored.

**M5. `contracts`.** Goal: §4.4 compiled. Work: the files of §4.4; `shareIntent`, `EncodedFile` and the matrix conversions are the only code. `ContractsSmokeTest` in `testing/src/androidTest`: an `Affine` through `copyInto` and back equals itself; `shareIntent` of two URIs is a chooser whose inner intent is `ACTION_SEND_MULTIPLE` with both in `ClipData` and the read flag. Proof: `:contracts:assembleDebug`, `deps-check`, and the fakes of M6 compiling against every interface.

**M6. `testing`.** Goal: §4.6. **The first wave may start after this milestone.**

Work:

1. Everything in §4.6. Decoding helpers call `setGainmap(null)` on API 34 and up; `CleanCheck` uses `ContainerWalker` and ExifInterface only and reads files in streams; the fixture provider (authority from `${applicationId}` in `testing`'s manifest) serves files from the caller's cache with `DISPLAY_NAME` and `SIZE`; `Fixtures.large*` build once under `/data/local/tmp/photobench-fixtures-v1/` with the version and size in the name; `HostActivity` finished (extras, orientation, Recreate, bare Material 3).
2. Device tests in `testing/src/androidTest/` (§6): `FixturesDeviceTest.dirtyFilesAreFlaggedByBothReaders`, `FixturesDeviceTest.orientedFixturesStoreTheCardTurned`, `LargeFixtureTest.fiftyMegapixelFixtureIsMadeOnceAndShared`, with `HostSmokeTest`, `TwoPhaseSmokeTest` and `ContractsSmokeTest`.

Proof: `node scripts/check-task.mjs T00 --device` passes on the phone AVD; each device case seen to fail once on a broken copy; the host's `card`, `dirty-files` and `orientations` scenes screenshotted and described.

**M7. The release build, the API lint, the gate, the walking skeleton.** Goal: `gate.mjs` green on a tree whose feature modules are empty.

Work:

1. `app/build.gradle.kts` release (T10 A-1): `isMinifyEnabled = true`, `isShrinkResources = true`, `proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))` plus `app/proguard-rules.pro` only if it exists; `dependenciesInfo { includeInApk = false; includeInBundle = false }`. Signing: the properties file is the one `-Ppb.keystoreProperties=<path>` names, else `keystore.properties` in `.keystores/photo-bench/` under the folder `System.getProperty("user.home")` returns at configuration time (never written as text); its keys are `storeFile` (relative to the properties file's folder), `storePassword`, `keyAlias`, `keyPassword`. Without the file, the four environment variables `PHOTO_BENCH_KEYSTORE_FILE`, `PHOTO_BENCH_KEYSTORE_PASSWORD`, `PHOTO_BENCH_KEY_ALIAS`, `PHOTO_BENCH_KEY_PASSWORD`. Without either, no signing config: AGP writes `app-release-unsigned.apk` and Gradle logs "Photo Bench: release unsigned (no keystore found)", which the gate repeats as a `QUALIFY` line. T10 only creates the keystore.
2. API lint (reconcile.md): `app` gets `lint { checkOnly += "NewApi"; checkDependencies = true; abortOnError = true }`, so `:app:lintRelease` checks every module's main sources, the core modules included, against minSdk 29. Proof: plant `arrayListOf(1).removeFirst()` in `core/model` main (against JDK 21 it binds to `java.util.List.removeFirst`, API 35, the trap T01 §2 names); lint fails; remove it. Under 90 s on the tree: a gate member; else `device-suite.mjs --lint`, a release check (decision-log entry).
3. `scripts/lib/manifest-check.mjs`, `checkReleaseManifest(apk)` over `aapt2 dump permissions`, `dump badging`, `dump xmltree --file AndroidManifest.xml` and `dump resources` (T10 A-4, orchestrator item 8): fail on any `uses-permission` starting `android.permission.` and on any other not in the allow-list (`com.highsierralabs.photobench.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`); `minSdkVersion:'29'`, `targetSdkVersion:'36'`; `allowBackup` false and `dataExtractionRules` set; two exported components of this package with `SEND` and `SEND_MULTIPLE` for `image/*`, labels resolving to "Photo Bench" and "Remove metadata". While the merged manifest has no component with a `SEND` filter (before T10), the backup and share-target items are `QUALIFY` lines, not failures; once any `SEND` filter exists they are checked in full.
4. `scripts/gate.mjs`, members in the order of `architecture.md` §6, each with its time: (1) `plans-check --unowned`; (2) `deps-check` and `node --test "scripts/test/*.test.mjs"`; (3) every JVM unit test in one isolated run (`.tmp/gate/b`), `--continue`, a `QUALIFY no JVM tests in :x` per module without any; (4) debug and release builds and every `assembleDebugAndroidTest`; (5) the API lint, if a member; (6) `checkReleaseManifest` on the release APK; (7) the device suite on the phone AVD: `emu.mjs up phone` when not running (remembered), the lease as task `gate`, each Android module's test APK (the app's with its APK) excluding `PhoneSuite` and `TwoPhase`, then the `@TwoPhase` classes through `two-phase`, then `emu.mjs down phone` if the gate started it; no emulator answering fails the step, `--no-device` skips it with a `QUALIFY` line. End: every `QUALIFY` again, the status lines, the total time, `QUALIFY over budget: 11m20s > 10m` when over; `GATE PASS` or `GATE FAIL`. No test is retried; a failed install is retried once with `QUALIFY retry: ...`.
5. Walking skeleton: the gate with the phone AVD running on the tree as it stands must pass with `core:model` JVM tests run, `testing`'s device cases run, debug and release built, the manifest check clean but for its `QUALIFY` lines, and `QUALIFY` lines for every empty module and the unsigned release; then once with the emulator stopped (the gate starts and stops it), timed.

Proof: both gate summaries in Progress; `node --test "scripts/test/*.test.mjs"` passes `manifest-check.test.mjs` (recorded `aapt2` output with and without share targets, with a stray `android.permission.INTERNET`).

**M8. The release checks and the handoff.** Goal: `device-suite.mjs` and the handoff.

Work:

1. `scripts/device-suite.mjs`:
   - `--avd tablet --smoke` and `--avd api29 --smoke`: `emu.mjs up` if needed, build in `.tmp/suite/b`, run every module's tests with `--annotation ...Smoke --not-annotation ...PhoneSuite`, then `down` what it started. On `api29` a case needing API 31 assumes and is reported skipped.
   - `--phone`: resolve `real-phone`; absent: "SKIPPED phone suite: no Pixel 9 Pro XL attached", exit 3. The photo folder from `PHOTO_BENCH_TEST_PHOTOS`, else `photos.dir` in `local.test.properties`; absent or empty: run the `@PhoneSuite` classes without `photoDir` (they skip their photo cases), `QUALIFY no test photo folder`. Otherwise: remove any leftover `/data/local/tmp/photobench-photos/`; push each `.jpg`, `.jpeg`, `.png`, `.webp`, `.heic` at the folder's top level, logging "name WxH" (from the container header, nothing else); run every module's `@PhoneSuite` classes with `-e photoDir /data/local/tmp/photobench-photos`; print the `PF1` and `OUT4` lines as written; judge each `PF3` line (`PF3 case=<n> photo=<name> size=<W>x<H> frames=<n> refreshHz=<f> median=<ms> p95=<ms> max=<ms> settle=<ms>`) against `architecture.md` §5 as restated in reconcile.md: median at most one display frame, 95th percentile at most two, no frame over 50 ms (one frame = 1000 / refreshHz), settle under 250 ms; print `PF3 <case> PASS|FAIL (...)`. In a `finally` (also on Ctrl-C): remove the folder, check with `ls` that it is gone, uninstall the `*.test` packages the suite installed, print "photos removed from the phone: yes". Never `pull` from the phone; never a screenshot there.
2. The handoff (§6, last block).

Proof: `--avd tablet --smoke` and `--avd api29 --smoke` run (with no `@Smoke` cases yet: `QUALIFY no smoke tests`); `--phone` run once with the phone absent exits 3 saying so (if the phone is attached, the orchestrator decides, A8; T00 does not run it on its own); `pf3-judge.test.mjs` (lines at 60 and 120 Hz, a missing field, p95 just over two frames).

**M9. Version 1.1 (DC-01, `architecture.md` §11.2 item 1).** T00 alone, before T02, T05, T06, T07, T08, T09 and T13 start. Everything is additive: no existing name, signature or fixture byte changes. Goal: the contract pieces the five additions need, fixtures for the metadata viewer, version 1.1.0.

Work, with the exact shapes (package `com.highsierralabs.photobench.core.model` unless named):

1. **`Mark.Circle`** in `Mark.kt` (ED-8):
   ```kotlin
   /** Centred on the local origin. The ring is drawn on the circle of radius with strokeWidth (its outer edge at radius + strokeWidth / 2);
    *  filled: the whole disc out to that outer edge in colour (Paint.Style.FILL_AND_STROKE), so turning fill on or off keeps the size.
    *  Resizing changes radius, never affine (the stroke keeps its width). radius finite and > 0, mark-local. */
   data class Circle(override val id: Long, override val affine: Affine, override val colour: Int,
                     override val strokeWidth: Double, val radius: Double, val filled: Boolean) : Mark
   ```
2. **Session codec:** a circle is written `{"type":"circle",<id, affine, colour, strokeWidth as every mark>,"radius":<double>,"filled":<bool>}`; `VERSION` stays 1 (a 1.0 session has no circle and decodes unchanged; a 1.1 session with a circle is unreadable by 1.0, which never meets one: sessions are per installation). Tests: a circle (filled and not, odd doubles) round-trips bit for bit, alone, in a list with the other kinds and in a history; a session string written by 1.0 (a literal in the test, every 1.0 mark kind) decodes to the expected value; a circle missing `radius` or `filled`, or with radius 0, is a `SessionFormatException`.
3. **`History`** (ED-9), additive:
   ```kotlin
   val first: T              // past.first(), or present when past is empty: the value the history was opened with
   val canReset: Boolean     // first != present
   fun reset(): History<T>   // push(first): one undoable step, the future cleared as by any push; this when !canReset
   // EditSession<T>:
   val canReset: Boolean     // history.canReset
   fun reset(): EditSession<T>   // EditSession(history.reset(), null): the proposal dropped
   ```
4. **The metadata listing** (OUT-8), new file `MetaListing.kt`, separate from `MetaReport` (which stays kinds only):
   ```kotlin
   enum class MetaGroup { LOCATION, CAMERA, DATES, CAPTURE, IDENTITY, SOFTWARE, EXIF_OTHER, IPTC, COMMENTS, XMP }   // display order
   enum class BlockKind { CONTENT_CREDENTIALS, GAIN_MAP, MAKER_NOTES, THUMBNAIL, UNKNOWN }
   data class MetaField(val group: MetaGroup, val key: String, val label: String, val value: String)   // toString: group, key, label only
   data class MetaBlock(val kind: BlockKind, val name: String, val bytes: Long)                        // present only, never decoded
   data class MetaListing(val format: PictureFormat, val fields: List<MetaField>, val blocks: List<MetaBlock>, val complete: Boolean = true) {
       val groups: List<MetaGroup>            // groups with at least one field, in display order
       fun fieldsIn(group: MetaGroup): List<MetaField>   // in the lister's (file) order
       val isEmpty: Boolean
       // toString: format, counts and complete only
       companion object { fun empty(format: PictureFormat): MetaListing }
   }
   fun interface MetadataLister { fun list(open: () -> java.io.InputStream, format: PictureFormat): MetaListing }
   ```
   The KDoc in the file states the key rules and the group of every tag the fixtures plant (below). **The seam (decided, D-T00-49):** no `Services` member. `feature/clean` reads the stored copy through `ByteSource { imaging.openInput(ref) }` today and depends on `:core:meta` directly, so the lister takes a stream opener (no file path is built from a key), and T09 receives a `MetadataLister` as a parameter of its own (its factory or view model; T09's call). **What T02 implements:** `object MetaLister : MetadataLister` in package `com.highsierralabs.photobench.core.meta` (module `core/meta`), `override fun list(open: () -> java.io.InputStream, format: PictureFormat): MetaListing`: blocking, a worker thread; calls `open` as often as it needs and closes every stream it opens; JPEG, PNG and WEBP walked; HEIF and OTHER give `MetaListing.empty(format)` (T09 reads HEIC through ExifInterface); damaged or truncated content never throws, it returns what was read with `complete = false`; only an `IOException` from the stream passes out; no value is logged, stored or copied. Until T02 lands T09 passes a fake (`FixedMetadataLister`, item 5); the binding to `MetaLister` is made by T09 once T02 has landed, or by T10's wiring.
5. **Viewer fixtures** in `core/model`'s testFixtures (pure, so T02's JVM tests and, through `testing`, T09's device tests use the same): `ViewerFixtures.jpeg(base, thumbnailJpeg?)`, `.png(base)`, `.webp(imageChunk, width, height)` each return a `ViewerFile(format, bytes, fields: List<PlantedField>, blocks: List<PlantedBlock>)` with `missingFrom(listing): List<String>`; the planted values are constants in `ViewerPlanted` (every string starts `PB-VIEW-`, `ViewerPlanted.STRINGS` lists them for a log check); `ViewerPlanted.listing(file)` is a listing that carries exactly the planted values (what a fake lister returns); `FixedMetadataLister`. In `testing`: `Fixtures.viewer(format: FixtureFormat): ViewerFile` (the 600x400 card, a real JPEG thumbnail in the JPEG). The EXIF writer of `Payloads` is reused (its private entry helpers made internal, its bytes unchanged).
6. **Version:** `app/build.gradle.kts` `versionCode = 2`, `versionName = "1.1.0"`.
7. **The breakage list:** every `when` over `Mark` (and `is Mark.`) outside T00's paths, by file and line, in Progress and the report; none edited.

Acceptance (M9):

- `node scripts/check-task.mjs T00`: `CHECK PASS`, with the new cases in `HistoryTest`, `SessionCodecTest`, `MetaListingTest`, `ViewerFixturesTest`.
- `node scripts/plans-check.mjs --unowned`: OK.
- At least one new test seen to fail on a deliberately broken copy (the codec dropping `filled`), then pass; recorded here.
- `ViewerFixturesTest` reads every planted value back with a TIFF/IPTC/PNG/WebP reader written in the test (not the writer's code), and the image data of each base is unchanged (ContainerWalker's hash); ImageIO still decodes the JPEG and PNG.
- No planted value appears in `toString()` of a `MetaField` or a `MetaListing`.
- Added during the work: `ViewerFixturesDeviceTest` (`node scripts/check-task.mjs T00 --device --on phone`): `Fixtures.viewer(format)` decodes at 600x400 on the phone emulator and AndroidX ExifInterface reads every planted EXIF value from each format; seen to fail once.

**M10. Version 1.2 (DC-02, `architecture.md` §12.2 item 1).** T00 alone, before T04, T13 and T07 start. Everything is additive: no existing name, signature or fixture byte changes. Goal: the region renderer's contract (§12.1 "One region renderer"), a fake of it in `testing`, version 1.2.0.

Work, with the exact shapes (package `com.highsierralabs.photobench.contracts`):

1. **`Imaging.renderRegion`** (ED-10, ED-11), a new member with a default body:
   ```kotlin
   suspend fun renderRegion(doc: EditDoc, frame: ToolFrame, frameRect: RectD, scale: Double): RenderedRegion =
       renderRegionByPainting(doc, frame, frameRect, scale)
   ```
   `frame` and its units as `paint` takes them (OUTPUT: output px, clipped to `0,0 .. doc.outputPixelSize()`; TURNED: turned-frame px, unclipped, marks drawn in both); `scale` = bitmap px per frame unit (1 in OUTPUT = the saved picture's own pixels). KDoc: main-safe and cancellable (a cancelled call frees what it made; the caller cancels an older request when it sends a newer one); the picture and the marks drawn by the same painter as `paint` and the export (D-01); where the frame has nothing, transparent; the real implementation (T04) decodes only the part of each source the rectangle needs (a `BitmapRegionDecoder` region with a sample size, per cell for a join) and never a whole 50 MP source at full size; peak memory one result bitmap (at most `RenderedRegion.MAX_SIDE` a side) plus the decoded source region(s).
2. **`RenderedRegion`**, new file `RenderedRegion.kt`: `class RenderedRegion(bitmap: Bitmap, val frame: ToolFrame, val frameRect: RectD, val scale: Double)` with `bitmap`, `size`, `bitmapToFrame`, `frameToBitmap`, `isReleased`, `draw(canvas, frameToCanvas, filter)` (no allocation per call; `filter = false` draws pixels as squares past actual size), `release()` (any thread; a draw after it draws nothing); companion `MAX_SIDE = 4096`, `layout(frameRect, scale): RegionLayout` (the bitmap's size, `ceil(side * scale)` at least 1; the scale lowered, never raised, so both sides fit `MAX_SIDE`; the frame rectangle the bitmap covers, from the request's top-left corner, at least the request). `data class RegionLayout(size, scale, frameRect)` with `frameToBitmap`. T04's implementation uses `layout` so its result and the default agree to the pixel.
3. **The default body** `suspend fun Imaging.renderRegionByPainting(...)` (public, in `RenderedRegion.kt`): `layout`, then `loadPreview(doc.source, long side the scale needs, capped at the source's)`, then a fresh bitmap painted through this instance's `paint` under `layout.frameToBitmap` on `Dispatchers.Default`, the preview released. Correct pixels by the same painter, but **not memory-bounded** (it decodes the whole source at the needed sample): it exists so the fakes in other modules' tests (feature/join's `GridImaging`, feature/save's `GatedImaging`, testing-ui's `BitmapImaging`, feature/clean's proxy) and T04's `AndroidImaging` keep compiling unchanged. T04 overrides it in `AndroidImaging` (its acceptance, not T00's).
4. **The fake** in `testing`: `class FakeImaging(pictures: (SourceRef) -> Bitmap, markPainter: MarkPainter = FakeMarkPainter)`: `loadPreview` (a `FakePreview` drawing the picture stretched over the source's upright size; records `previewRequests`), `paint` (the same order and clip as `AndroidImaging.paintDoc`: the picture, then the marks, under one source-to-canvas matrix), `plan`, and `renderRegion` through Imaging's default (so the same `paint`), recording `regionCalls` and `cancelledRegions`, held on `regionGate` when one is set; everything else throws `UnsupportedOperationException`. There is no shared fake `Imaging` in `testing` before this (each module has its own): T13, T05 and T07 may use this one in their device tests.
5. **Version:** `app/build.gradle.kts` `versionCode = 3`, `versionName = "1.2.0"`.
6. **Constants:** none in `core/model`. The design's starting values (settle 120 ms, 4x, loupe 120 dp, 3x, 90 dp, refresh 100 ms, 48 dp targets) each belong to one owner (T13's `ui/common`, T07): if T05 and T07 both need the loupe's refresh period, it is a `ui/common` constant (T13). `RenderedRegion.MAX_SIDE` is the renderer's own bound, in the contract.
7. **Scripts:** none needed now. Outside T00: `tools/release-check.mjs` `RELEASES` has no `'1.2.0': '3'` (T12's, at the release).

Acceptance (M10):

- `node scripts/check-task.mjs T00`: `CHECK PASS`.
- `node scripts/check-task.mjs T00 --device --on phone`: `CHECK PASS`, with a new case `RegionRenderTest` in `testing/src/androidTest`: `layout` (sizes, the covered rectangle, the scale lowered to fit `MAX_SIDE`, refusals); through `FakeImaging`, a region of a turned, cropped and scaled document (OUTPUT) and of the TURNED frame has the pixels of the same rectangle of the whole frame painted by `paint`; `draw` under a frame-to-canvas map puts them back where `paint` does, unfiltered at 4x as 4x4 squares; outside the output rectangle transparent; `release` then `draw` draws nothing; a call cancelled while held on `regionGate` is recorded and leaves no result. Seen to fail once on a broken copy, then pass.
- The whole tree compiles: `./gradlew assembleDebug assembleDebugAndroidTest` (JAVA_HOME set) in an isolated build root, so no implementer outside T00's paths broke.
- `node scripts/plans-check.mjs --unowned`: OK.

**M11. Version 1.2 review repairs (2026-12-18).** Codex's review of the 1.2 change (`triage-7.md`, findings 11 and 12) names two defects in `RenderedRegion.kt`. Additive: no name, signature or other module's view changes (one new private field). Both found first as a failing device case in `RegionRenderTest`, then repaired.

1. **Finding 11, the default body.** `renderRegionByPainting` made the region inside `withContext(Dispatchers.Default)`. A caller cancelled after the block finished and before it resumed gets `CancellationException` and `withContext` drops the value, so nobody released the bitmap. Repair: the block records the region in a local the moment it exists, the caller clears it when it holds the region, and a `catch` releases whatever is still recorded. T04 repairs `AndroidImaging.renderBands` itself.
2. **Finding 12, `draw`.** `(bitmapToFrame then frameToCanvas)` built an `Affine` per call, against the KDoc's "no allocation per call". Repair: the same composition, in doubles, written straight into a scratch `FloatArray(9)` held under `draw`'s own lock, then `Matrix.setValues`. The pixels are the same (the existing `draw` case, unchanged, still passes).

Acceptance (M11): `node scripts/check-task.mjs T00` passes; `--device --on phone2` passes with two new cases in `RegionRenderTest`, each seen to fail on the code as it was.

**M12. Version 1.3 (DC-04, `architecture.md` §13.2 item 1).** Version 1.3.0, versionCode 4, in `app/build.gradle.kts`. No contract, fixture or script change: the four v1.3 changes need none (a mark's affine already holds a rotation; Home is a feature event and a callback, each in its own module). Done by the orchestrator, who owns no other T00 path for this. `tools/release-check.mjs` (T12's) learns 1.3.0 at the release.

Acceptance (M12): `node scripts/check-task.mjs T00` passes.

### Version 1.6 (DC-07), M16: the blur tool's model, module and version

Written by the orchestrator with design 6 (`architecture.md` §15); the executor fills in the detail
before its first line of code and keeps Progress under it. T00 runs alone; the contracts freeze
again when it is done, and T04, T05, T13 and T15 then build against them.

**The model (`core/model`, pure Kotlin, value equality, KDoc on each).**

- `Cover.kt`:
  - `enum class CoverKind { FREEHAND, CIRCLE, OVAL, SQUARE, BAR, STAR }`
  - `sealed interface CoverEffect` with `Gaussian(strength: Int)`, `Pixelate(strength: Int)`,
    `Frosted(strength: Int)` (strength required in 1..100) and `Solid(colour: Int)` (ARGB; alpha
    required to be 255: a Solid is never see-through, A3).
  - `data class Cover(id: Long, kind: CoverKind, centre: Vec2, halfWidth: Double, halfHeight: Double,
    angle: Double, outline: List<Vec2>, effect: CoverEffect)`. `centre`, `halfWidth` and `halfHeight`
    are in upright source px (finite, the half-extents > 0); `angle` is in degrees, clockwise on
    screen about `centre`, kept in (-180, 180]; `outline` is empty except for FREEHAND, where it is
    three or more points in the unit frame (the box of the half-extents is -1..1 on both axes). The
    local frame: unit frame, scaled by the half-extents, turned by `angle`, moved to `centre`.
    CIRCLE and SQUARE and STAR keep `halfWidth == halfHeight` (required in `init`); OVAL and BAR
    have `halfWidth >= halfHeight` (the long side along local x).
- `CoverGeometry.kt` (an object of pure functions):
  - `unitToSource(cover): Affine`.
  - `sourceOutline(cover): List<Vec2>`: the one closed outline in source px. An ellipse is sampled
    so that no chord is more than 0.25 source px from the curve (at least 32 and at most 720
    points); a star has five points, the first straight up at angle 0, inner radius 0.5 of the
    outer (a `Limits` constant); a freehand outline is its points. The painter fills it, the tool
    draws and hit-tests it: nobody builds a second outline.
  - `contains(cover, p: Vec2): Boolean` by the **non-zero winding** rule (so a freehand outline
    that crosses itself has no hole; the painter fills with the same rule) and
    `bounds(cover): RectD`.
  - `freehand(id, sourcePoints: List<Vec2>, effect): Cover?`: thins the finger's points (drops a
    point closer than a `Limits` distance to the one kept before it), takes the bounding box's
    centre and half-extents, normalises; null when fewer than three points are left or the enclosed
    area is under a `Limits` minimum.
  - `scale(effect, sourceLongSide: Int): CoverScale`, with `CoverScale(cellPx, sigmaCells,
    reachCells, drawSmooth)` or the like: the one map from a strength to picture pixels, even by
    ratio over §5's ranges. T04 may ask for another shape of this type; it is T00's file.
- `EditDoc`: `val covers: List<Cover> = emptyList()` after `marks` (the order made);
  `nextCoverId()`; `isUnedited` also needs `covers.isEmpty()`.
- `Limits`: §5's v1.6 rows as constants (the strength ranges as fractions of the long side, the
  default strength 50, the default and the range of a size and of a length, the star's inner radius,
  the freehand thinning distance and minimum area, the tile's most cells a side (512), the tile
  store's size, the rotate snap of ED-12 if it is not already here).
- `SessionCodec`: areas written as marks are: every distinct `Cover` once in a top-level `covers`
  array, every distinct list once in `coverLists`, a document's `covers` an index. All three are
  optional when reading (a session written before 1.6 has none: an empty list). `VERSION` stays 1
  (D-45). Doubles round-trip exactly, as the rest does.

**Contracts (`contracts`).** No signature changes. KDoc only: `Imaging.paint` and `renderRegion`
say that the areas are painted between the picture and the marks (blurred, pixelated and frosted
ones in list order, then Solid ones, D-43), and that a tile may be built on the call that first
paints an area or a changed one (the words "no bitmap allocation per call" no longer hold for that
call).

**Test support (`testing`).** `FakeImaging.paint` fills each area's `sourceOutline` between the
picture and the marks, in the same order: a Solid in its colour, any other in opaque mid grey. It is
a stand-in so that T15 can be seen before T04 lands; its KDoc says so.

**The module.** `feature/blur` (`:feature:blur`, namespace
`com.highsierralabs.photobench.feature.blur`), set up as `feature/markup` is: `settings.gradle.kts`,
`feature/blur/build.gradle.kts` (add it to this plan's `owns`), a manifest, the debug host wiring the
other features have, `app/build.gradle.kts` depending on it, `scripts/deps-check.mjs`, the scripts'
module list and its test (seventeen modules), a weight in `scripts/lib/device-queues.mjs`,
`check-task T15`. `T15` owns `feature/blur/src/**`: create only what the build needs there to
configure (an empty source set is enough) and leave the rest to T15.

**The version.** `versionName` 1.6.0, `versionCode` 14.

**Proof.** JVM tests in `core/model`: each kind's outline (a point between two arms of the star is
outside, an arm's tip inside; an oval's ends; a turned bar), `contains` against a brute-force count
on a self-crossing outline, `freehand` (three collinear points and a tiny scribble are null), the
strength map's ends and its evenness, the codec round trip with areas and a pre-1.6 session text
read back with none, `isUnedited`. `node scripts/check-task.mjs T00` and `node --test
"scripts/test/*.test.mjs"` pass; `node scripts/gate.mjs --no-device` passes over the tree (the empty
`feature/blur` module builds; every other module still compiles against the changed `EditDoc`).

**M16 in detail (the executor's, written before the code, 2026-12-23).** The signatures settled on, where
the stub above left them open or this differs from it (the files are the authority once written):

```kotlin
enum class CoverKind { FREEHAND, CIRCLE, OVAL, SQUARE, BAR, STAR }

sealed interface CoverEffect {
    sealed interface Graded : CoverEffect { val strength: Int }        // the three that have a strength
    data class Gaussian(override val strength: Int) : Graded
    data class Pixelate(override val strength: Int) : Graded
    data class Frosted(override val strength: Int) : Graded
    data class Solid(val colour: Int) : CoverEffect
}

data class Cover(val id: Long, val kind: CoverKind, val centre: Vec2, val halfWidth: Double, val halfHeight: Double,
    val angle: Double, val outline: List<Vec2>, val effect: CoverEffect)   // exactly the stub's fields and order

data class CoverScale(val cellPx: Double, val sigmaPx: Double, val reachPx: Double, val drawSmooth: Boolean)

object CoverGeometry {
    fun localToSource(cover: Cover): Affine          // turn and move only: 1 local unit is 1 source px (T04's grid frame)
    fun unitToSource(cover: Cover): Affine           // the half-extents' scale, then localToSource
    fun sourceOutline(cover: Cover): List<Vec2>
    fun bounds(cover: Cover): RectD
    fun contains(cover: Cover, p: Vec2): Boolean
    fun freehand(id: Long, sourcePoints: List<Vec2>, sourceLongSide: Int, effect: CoverEffect): Cover?
    fun scale(effect: CoverEffect.Graded, sourceLongSide: Int): CoverScale
    fun paintOrder(covers: List<Cover>): List<Cover> // D-43, once, for the painter, the fake and the hit test
    fun wrapDegrees(degrees: Double): Double         // into (-180, 180], never -0.0
}
```

`EditDoc` gains `covers` after `marks` and `nextCoverId()`. The codec's new fields are left out of a session with
no area, so such a session is byte for byte what 1.5 wrote. `feature/blur` gets a build file and no `src` at all (M1
showed that a module configures and builds without one). Tests: `CoverTest` (the types and the geometry), additions to
`EditDocTest`, `SessionCodecTest` and `LimitsTest`, one device case for the fake painter in `RegionRenderTest`.

### Version 1.6 (DC-07), M17: a third queue for the gate

The gate over the 1.6 tree took 20 min 31 s (`.tmp/RUN/v16/gate-1.log`: device suite 17 min 27 s on two full
queues), over the under-20-minutes of `architecture.md` §7 A11. No case is dropped: the device work is spread
over a third phone emulator.

- `scripts/lib/device-queues.mjs`: `GATE_ROLES` = `phone`, `phone2`, `phone3` (the gate's wanted roles, in one
  place) and a pure `absenceLines(wanted, missing)`: one QUALIFY line for each absent role, naming it, the reason
  and how many queues ran; nothing when every role was had or when none was (the failed members say why then).
  `planQueues` is unchanged: it already splits three by longest item first onto the lightest queue.
- `scripts/gate.mjs`: wants `GATE_ROLES` (`--serial`: `phone` alone). `phone3` is taken, leased, started and
  stopped by the same code as `phone2`: `phone` is waited for 20 minutes, every other role 1 minute.
- Comments, usage text and `scripts/lib/README.md` brought up to date.
- Proof: `node --test "scripts/test/*.test.mjs"` with new three-role cases; `node scripts/check-task.mjs T00`; a
  dry print of the three queues from `.tmp/gate/times.json` (`.tmp/T00/v16/plan3.mjs`). No emulator, no whole gate
  (the orchestrator's, after the siblings are done).

## 6. Validation and acceptance

Commands, each must exit 0:

- `node scripts/plans-check.mjs --unowned`; `node scripts/deps-check.mjs`; `node scripts/deps-check.mjs --selftest`.
- `node --test "scripts/test/*.test.mjs"` (`devices`, `instrument`, `modules`, `deps-check`, `gate-report`, `manifest-check`, `pf3-judge`).
- `node scripts/check-task.mjs T00` (JVM: `AffineTest`, `GeometryTest`, `EditDocTest`, `HistoryTest`, `EditSessionTest`, `SessionCodecTest`, `LimitsTest`, `MetaReportTest`, `PictureFormatTest`, `PixelsTest`, `FixturesTest`).
- `node scripts/check-task.mjs T00 --device` on the phone AVD.
- `node scripts/check-task.mjs T05` on the empty `feature/editor`: exit 0 with the two `QUALIFY` lines.
- `node scripts/gate.mjs`: `GATE PASS`, under ten minutes on this tree.
- `./gradlew :core:model:test --tests "*.GeometryTest"` runs one class.

Device cases. All are **self-tests of the test tooling** (orchestrator item 9): they prove the tools other plans' cases rely on, and use no commitment's count. Each seen to fail once on a broken copy, then restored.

| Case | Self-test of | Reads | Break to see it fail |
|---|---|---|---|
| `FixturesDeviceTest.dirtyFilesAreFlaggedByBothReaders`: the clean-file checker rejects `Fixtures.ultraHdrLikeJpeg()`, `pngWithEverything()`, `webpWithEverything()` for every kind each carries, and accepts `plainJpeg()` and the files before injection | `CleanCheck` and `ContainerWalker` | File bytes through ExifInterface and the walker | Make `CleanCheck` ignore ExifInterface's GPS tags and skip `APP13` |
| `FixturesDeviceTest.orientedFixturesStoreTheCardTurned`: for 1..8, the stored pixels decoded without orientation have the corner colours where that orientation puts them; the tag reads back as n | the orientation fixtures | Decoded pixels | Write the tag but store the card upright for orientation 6 |
| `LargeFixtureTest.fiftyMegapixelFixtureIsMadeOnceAndShared`: the 8160 x 6120 file has that size, a second call returns the shared copy without rebuilding | `Fixtures.largeJpeg` | File and header | A random part in the shared file name |
| `HostSmokeTest.hostShowsTheCard` | the host path | Screen pixels | Draw the card's red corner blue |
| `TwoPhaseSmokeTest` | the two-phase runner | A marker file and the process id | Skip the `am kill` step (phase2 sees the same process) |
| `ContractsSmokeTest.affineAndShareIntent` | the contract code | Values | Leave out `FLAG_GRANT_READ_URI_PERMISSION` |

What must be visible: the host's scenes (M2, M6) at phone portrait and landscape, opened and described in Progress.

The handoff to the orchestrator (end of Progress and in the report): every command of `AGENTS.md` §1 run once with its exit code and last lines (`./gradlew :app:assembleDebug`, `./gradlew buildEnvironment`, `node scripts/plans-check.mjs --unowned`, `node scripts/gate.mjs`, `node scripts/check-task.mjs T05` and `--device`, `node scripts/deps-check.mjs`, `node scripts/emu.mjs up|down|status phone`, `node scripts/device.mjs list`, `shot`, `host T00 --module testing`, `input`, `two-phase`, `node scripts/device-suite.mjs --avd tablet --smoke`, `--avd api29 --smoke`, `--phone`, `./gradlew :core:geometry:test --tests "*.CropSolverTest"` (no such class: what Gradle says)); the isolation verdict with times and memory; the host path that worked; M1's Gradle facts; the lint verdict and time; every place §4 changed during the work.

Human checks: the host scenes look as described; the tablet and Android 10 emulators boot to a screen that is not black.

## 7. Idempotence and recovery

- Every script may be re-run. Isolated outputs are under `.tmp/<id>/`; deleting the folder resets a task's build; `.tmp/gate/`, `.tmp/suite/`, `.tmp/emu/`, `.tmp/device-lease/` likewise.
- **Never `./gradlew --stop`**; isolated daemons end after ten idle minutes; only the orchestrator stops daemons, between waves.
- A lease left by a crashed script expires in ten minutes; `node scripts/device.mjs release <id>` frees it.
- `emu.mjs down` stops only what `emu.mjs up` started.
- Device fixtures: `node scripts/device.mjs rm --on phone --task T00 /data/local/tmp/photobench-fixtures-v1`; the next test rebuilds them.
- Test files carry the `pbtest_` prefix; `MediaStoreFixtures.deleteWithPrefix` in setup and teardown; uninstalling a test package removes the rows it owns (API 30 and up).
- The phone suite cleans up in `finally` and removes leftovers at its start.

## 8. Progress

- [x] M1 The module skeleton, isolated parallel builds, the catalog additions (2026-12-17)
  - Catalog: `kotlinx-coroutines-android`, `kotlinx-coroutines-test` at 1.9.0 (`:app:dependencyInsight` printed `kotlinx-coroutines-core:1.9.0`, "By conflict resolution: between versions 1.9.0 and 1.8.1"); plugin alias `android-lint`. Nothing else.
  - a. `./gradlew help`: BUILD SUCCESSFUL, `projects` lists the fifteen modules (plus the implicit containers `:core`, `:feature`, `:ui`). `:feature:editor:assembleDebug :core:geometry:build :feature:editor:assembleDebugAndroidTest :ui:common:assembleDebug :testing-ui:assembleDebug` with **no `src/` at all**: BUILD SUCCESSFUL in 37s, 176 tasks. No empty-manifest switch needed; an androidTest APK is made even with no androidTest sources.
  - b. `testing` main compiles against `GifFixtures` from `api(testFixtures(project(":core:model")))`: BUILD SUCCESSFUL. No fallback.
  - c. `:app:assembleDebug` packs all fifteen: BUILD SUCCESSFUL, `checkDebugDuplicateClasses` passed; the APK holds no `*.kotlin_module` at all; `:core:join` is `com.highsierralabs.photobench.core:join`, `:feature:join` `com.highsierralabs.photobench.feature:join`.
  - d. Isolation (`.tmp/T00/iso.mjs`, scratch): A alone 27.5 s (cold daemon), B alone 7.1 s; **the pair, started 0.3 s apart, A 13.4 s and B 25.8 s, both BUILD SUCCESSFUL** (wall 25.8 s < 1.5 x 27.5 s); `--info` logs: 0 "Waiting to acquire" lines in either; outputs only in `.tmp/TA/b/{contracts,core,testing}` and `.tmp/TB/b/...`; no module folder gained `build/`; newest mtime under root `.gradle/` and `.kotlin/` unchanged; `--status` 6 s in: two BUSY daemons, after: the same two IDLE; second A run "73 actionable tasks: 73 up-to-date" in 4.5 s. Peak working set of the isolated daemons 3.1 GB for the pair (so five at once about 8 GB). **Verdict: isolated runs; no lock fallback.**
  - e. Longest path under `.tmp/TA/b`: 337 characters (an AGP `.transforms` global-synthetics file); builds pass because Windows long paths are enabled here (`LongPathsEnabled` = 1) and Java handles them. Not shortened: the length is AGP's own naming and the default `build/` layout is within 8 characters of it.
- [x] M2 One device at a time, by role; the debug host; two-phase runs; the new AVDs (2026-12-17)
  - `node --test "scripts/test/*.test.mjs"`: devices (old Pixel XL refused with no command sent, Pixel 9 Pro XL accepted and confirmed by one getprop, unauthorized/offline/modelless refused, unknown AVD refused, two emulators resolved, `list` sends nothing to a physical device, the allow-lists, the lease waits/renews/takes over/gives up) and instrument (pass, failure, error, crash, no final code, timeout, failed start, ignored and assumption, zero cases, status lines, the two-phase order, a stop after a failed phase1): all pass.
  - Phone AVD: `node scripts/emu.mjs up phone` ready in 36 s. `node scripts/device.mjs instrument --on phone --task T00 --module testing --not-annotation ...PhoneSuite,...TwoPhase`: `pass HostSmokeTest#hostShowsTheCard`, exit 0 (the comma list for notAnnotation works). Planted fault (the card's red corner drawn blue): `failure ... the tl corner colour is not on the screen`, exit 1; restored (`cmp` equal).
  - `two-phase ... --class TwoPhaseSmokeTest`: phase1 pid 4774, Home, `am kill`, phase2 pid 4933: PASS, exit 0. **Without `--no-restart`**: see Surprises (S-2) and D-T00-28.
  - Host: `device.mjs host T00 --module testing --on phone --extra pb.scene=card` printed `PB_HOST ready`; `shot` gave `.tmp/T00/host-card.png` 1080x2400. Opened: the card fitted across the width on black, red TL, green TR, blue BR, yellow BL patches, the 3x3 dots (the centre one under the dark up-arrow), the fine grey grid; the "Recreate" button top right; status and navigation bars drawn over the black (edge to edge). The first path (am start of the androidTest-declared activity) worked: no fallback.
  - `emu.mjs up tablet`: ready in 89 s (boot_completed at 37 s); shot 2560x1600 opened: a dark launcher/lock wallpaper with a light blob at the centre, not black. `down tablet` 7 s. `up api29`: ready in 28 s; shot 1080x2400 opened: the Android 10 home screen (date, Messages, Chrome, search bar). `down api29` 5 s.
- [x] M3 The per-task check, the dependency rules, the rest of device.mjs (2026-12-17)
  - `node scripts/deps-check.mjs`: `OK: 15 modules follow R1 to R8`, exit 0. `--selftest`: R1..R8 each "caught" (R1 core names :core:meta; R2 contracts names :core:meta; R3 ui/common names :imaging; R4 a feature names another feature; R5 depends on :app; R6 testFixtures on implementation; R7 catalog group com.squareup.okhttp3; R8 string coordinate), `SELFTEST OK`, exit 0. The planted feature-on-feature edge is the R4 plant, made in a temporary copy (the tree is never edited).
  - `check-task T11`: "T11-polish: no module", `CHECK PASS`. `check-task T05 --device` on the empty `feature/editor`: `QUALIFY no JVM tests in :feature:editor`, `QUALIFY no device tests in :feature:editor`, `CHECK PASS`, exit 0 (193 s, of which about 150 s waiting on T00's own phone lease: "waiting: phone is held by T00 until 18:30" until `device.mjs release T00`; the lease works).
  - `check-task T00`: `core/model: JVM 53/53 passed` (11 classes), scripts' tests pass, `CHECK PASS`.
  - Input: host `card` with `pb.touches=true`, then `input ... path "100,1000,0;300,1000,400;150,1000,800"`, a swipe and a tap; `.tmp/T00/host-touches.png` opened: white dots at x 100, 300 and 150 on y 1000 (the path's DOWN, MOVE, MOVE/UP), a dotted line for the swipe, one dot at the tap. `node --test "scripts/test/*.test.mjs"`: 34/34 pass, with `modules.test.mjs` (dirs, kinds, test packages, T05 -> feature/editor, T10 -> app, T13 -> ui/common and testing-ui, T00 -> core/model, contracts, testing, T12 -> none) and `deps-check.test.mjs` (parsers, the real tree clean, the eight plants caught).
- [x] M4 `core/model` in full, with its test fixtures (2026-12-17)
  - Files of §4.2 and §4.3; `check-task T00`: AffineTest 7, GeometryTest 7, EditDocTest 4, HistoryTest 5, EditSessionTest 2, SessionCodecTest 9, LimitsTest 5, MetaReportTest 1, PictureFormatTest 3, PixelsTest 1, FixturesTest 9: 53/53 passed.
  - Planted faults (`.tmp/T00/plant.mjs`, each restored and compared equal): k=1 and k=3 swapped -> `GeometryTest > allEightTurnsAndFlipsMapTheCornersByHand FAILED`; push keeps the future -> `HistoryTest > pushAfterUndoClearsTheFuture FAILED`; `"` not escaped -> `SessionCodecTest > joinDocAndJoinRefRoundTrip FAILED` (and two more); the walker searching the scan for MPF -> `FixturesTest > signatureBytesInsideTheScanAreNotFindings FAILED`.
- [x] M5 `contracts` (2026-12-17): the files of §4.4 compile (`:contracts:assembleDebug` in every check-task run); `deps-check` OK; the fakes of M6 implement MarkPainter, MetadataStripper, PicturePicker and MediaSaver and compile. `ContractsSmokeTest.affineAndShareIntent` passes on the phone AVD; with `FLAG_GRANT_READ_URI_PERMISSION` left out of `shareIntent` it fails ("read grant"), restored.
- [x] M6 `testing` (the first wave may start after this) (2026-12-17)
  - `node scripts/check-task.mjs T00 --device` on the phone AVD: `CHECK PASS T00` in 16 s: `testing: device 5/5 passed, two-phase 1 class(es)` (ContractsSmokeTest, FixturesDeviceTest x2, HostSmokeTest, LargeFixtureTest; TwoPhaseSmokeTest PASS), `QUALIFY no device tests in :contracts (no src/androidTest)`. Report lines: `FIXTURES uhdr=29 full=31 png=29 webp=23 findings`, `LARGE 8160x6120 bytes=857534 firstBuilt=true secondMs=17` (first run; `firstBuilt=false` after).
  - Planted faults (`.tmp/T00/plant-device.mjs`, each restored): CleanCheck ignoring GPS tags and the walker skipping APP13 -> dirtyFiles fails (`no finding with "exif: GPSLatitude present"`); orientation 6 stored upright -> `stored size of 6 expected:<400x600> but was:<600x400>`; a random part in the shared name -> `the second call rebuilt the picture` (the two stray shared files it left were removed, folder listed: only `large-v1-8160x6120.jpg`); no read grant -> ContractsSmokeTest fails. HostSmokeTest: M2. TwoPhaseSmokeTest with the `am kill` step skipped (by hand): phase2 still passed (pid 7387 -> 7424), so this case does not see the kill: S-12.
  - Scenes, phone AVD, opened: `dirty-files` portrait (`.tmp/T00/host-dirty-files-portrait.png`): "plain JPEG (42073 bytes): clean", then for the Ultra HDR-like JPEG 29 findings (walker: EXIF, EXIF thumbnail, XMP, extended XMP, APP11, MPF, ISO 21496-1, 1584 bytes after the EOI; exif: BodySerialNumber ... GPSLatitude ... Xmp, thumbnail), the same for the full JPEG with APP13 and COM, scrolling on; the Recreate button covers the end of the title. `orientations` portrait: the eight stored cards in a 2 x 4 grid, each with red and green where the table in FixturesDeviceTest says (6: red bottom left, green top left; 8: red top right, green bottom right), 5 to 8 stored tall. `card` landscape (2400x1080): the card fills the height, centred, black bars left and right, Recreate top right. `orientations` landscape: taken, not opened.
- [x] M7 The release build, the API lint, the gate, the walking skeleton (2026-12-17)
  - `app/build.gradle.kts`: release minified and shrunk with R8, `proguard-rules.pro` only if it exists, `dependenciesInfo` off, signing from `-Ppb.keystoreProperties`, the home folder's `.keystores/photo-bench/keystore.properties`, or the four `PHOTO_BENCH_*` variables; none found here: Gradle logs `Photo Bench: release unsigned (no keystore found)` and AGP writes `app-release-unsigned.apk`. `lint { checkOnly += "NewApi"; checkDependencies = true; abortOnError = true }`.
  - **Lint, first repair failed:** with `arrayListOf(1).removeFirst()` planted in `core/model` main (in a copy of the build, `.tmp/T00/lintcopy.mjs`, never in the shared tree), `:app:lintRelease` passed ("No issues found"): NewApi does not run on the Kotlin JVM core modules even through `checkDependencies` (S-15). The same line in `contracts` failed it (`Call requires API level 35 (current min is 29): java.util.ArrayList#removeFirst [NewApi]`). Second approach, `scripts/lib/lint-core.mjs` (D-T00-39): a generated Gradle build under `.tmp/<id>/lint-core/` with one Android library whose sources are the real core folders: the planted copy fails (`LintPlant.kt:3: Error: Call requires API level 35 ... [NewApi]`, exit 1, 36 s), the real tree passes (exit 0, 19 s). Failed repairs to this behaviour: 1 (the plan's app-level lint), then the working one.
  - `scripts/lib/manifest-check.mjs` on the release APK: ok, permissions only `com.highsierralabs.photobench.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, min 29, target 36, the backup and share-target items as QUALIFY lines (no SEND filter yet). `manifest-check.test.mjs` (with and without share targets, a stray INTERNET, an unknown permission, backup on, wrong sdk levels, labels through the resource table): pass.
  - **Walking skeleton, the gate with the phone AVD running** (`node scripts/gate.mjs`, 18:56): `GATE PASS` in 2m05s: plans-check 1 s; deps-check and 45/45 script tests 1 s; JVM 53/53 9 s; builds 54 s; lint (app 23 s, core 24 s) 46 s; manifest 0 s; device suite 14 s (`testing 5/5 +1 two-phase`); QUALIFY lines for every module without JVM tests or device tests, the unsigned release and the three manifest items. Lint is under 90 s, so it is a gate member.
  - The second gate run with the emulator stopped (the gate starting and stopping it) was **not run**: the orchestrator asked for the phone AVD to stay up for wave 1. `emu.mjs up` from the gate is the same code M2 proved.
- [x] M8 The release checks and the handoff (2026-12-17)
  - `node scripts/device-suite.mjs --avd tablet --smoke` (whole tree): the tablet booted (34 s), then the build failed in `core/meta` (T02's half-written `Plan.kt`: `Unresolved reference 'TiffInfo'`), `SMOKE FAIL`, tablet stopped: a whole-tree build is not possible while wave 1 writes (S-17). Added `--module <dir>` (D-T00-40). `--avd tablet --smoke --module testing`: `QUALIFY no smoke tests`, `SMOKE PASS on tablet (0 cases)`, exit 0, tablet stopped in 5 s. `--avd api29 --smoke --module testing`: ready in 23 s, `SMOKE PASS on api29 (0 cases)`, stopped in 4 s.
  - `--phone`: **not run**, because the Pixel 9 Pro XL is attached and the run would act on it (the orchestrator's to start). Proved by `pf3-judge.test.mjs` with a fake device: absent phone -> `SKIPPED phone suite: no Pixel 9 Pro XL attached`, exit 3, no command sent; with a photo folder: leftovers removed first, photos pushed and logged "name WxH" from the header only, `photoDir` passed, a PF3 line judged (median 9.0 at 120 Hz -> FAIL), the folder removed and checked gone, the test package uninstalled, never a pull or a screenshot. PF3 judge: 60 and 120 Hz, p95 just over two frames, max over 50, settle at 250, a missing field.
  - Handoff: §6's last block is below, under 12.

- [x] Follow-up (2026-12-17, after wave 1's findings; set back to in-progress and done again the same day)
  - **1. Roles phone2, phone3, phone4.** `scripts/lib/devices.mjs` 1.1: AVDs `PB_Phone2_API_36.1`, `PB_Phone3_API_36.1`, `PB_Phone4_API_36.1` map to `phone2`..`phone4`, ports 5560, 5562, 5564, new export `PHONE_ROLES`; `EMULATOR_ROLES` and `ROLES` include them, so `emu.mjs`, the lease, `device.mjs --on` and `check-task --on` take them; help text in `emu.mjs`, `device.mjs`, `check-task.mjs`. `devices.test.mjs`: two new cases (six emulator lines resolve to phone, tablet, api29, phone2, phone3, phone4; `deviceFor('phone3')`; ports distinct; leases per role). `emu.mjs up phone2|phone3|phone4` started 5 s apart, all first boots: ready in 93 s, 93 s, 108 s (boot_completed 37, 37, 50 s after adb saw each). `device.mjs list`: phone, phone2, phone3, phone4 at Android 16. On phone2: `host T00 --module testing --extra pb.scene=card`, `PB_HOST ready`; `.tmp/T00/phone2-host-card.png` opened: the card right (corner patches, the 3x3 dots, the arrow, the grid, Recreate top right). phone3 and phone4 answer `getprop sys.boot_completed` = 1. All four phones left running (recorded by `emu.mjs`). Message sent to the main session.
  - **2. WebP gain-map expectation.** `FabricatedMeta.expectedKindsFor(WEBP)` now has `HDR_GAIN_MAP` when `gainMapMetadata` and an XMP chunk is written (`xmp || extendedXmp`), as `WebpFixtures.container` really writes `hdrgm:` into the XMP packet; KDocs of both corrected. `FixturesTest.webpExpectationMatchesWhatTheContainerCarries` reads the chunks of nine variants back (XMP chunk, `hdrgm:` in it, C2PA chunk) and compares them with the expectation; with the new line taken out it fails (`JVM FAIL ...webpExpectationMatchesWhatTheContainerCarries`, and `presetsExpectedKinds`), restored. `check-task T02`: `core/meta: JVM 39/39 passed`, `CHECK PASS T02` (its own table adds `HDR_GAIN_MAP` to the expectation, which is now a no-op).
  - **3. Pending rows.** `MediaStoreFixtures.rowsWithPrefix` and `deleteWithPrefix` (same signatures) query with `QUERY_ARG_MATCH_PENDING = MATCH_INCLUDE` (and the selection in the Bundle) on API 30 and up, `MediaStore.setIncludePending` on 29; the delete passes the same argument. New device case `FixturesDeviceTest.pendingRowsAreSeenAndDeleted` (a pending `pbtest_` row under `Pictures/PhotoBenchTest/` is seen, then removed): passes on phone4; with the query argument taken out it fails (`rowsWithPrefix does not see the pending row content://media/external/images/media/20 (saw [])`), restored.
  - **4. HEIC fixture.** `testing`'s internal `HeicFixture` (after T04's `HeicMaker`, which is unchanged): one frame of the card through `c2.android.hevc.encoder` named outright (then `findEncoderForFormat`, then any HEVC encoder), muxed by `MediaMuxer(MUXER_OUTPUT_HEIF)` with the track typed `image/vnd.android.heic`. `Fixtures.heic()` (640x480) and the new overload `heic(width, height)` return the bytes, or null with `heicUnavailableReason` (now a computed `val`, no longer `const`) saying why. New device case `FixturesDeviceTest.heicFixtureIsARealHeic`: `PictureFormat.sniff` says HEIF, BitmapFactory decodes 640x480, red at the top left; report line `HEIC fixture: made 640x480 with c2.android.hevc.encoder and MediaMuxer HEIF`. With the encoded width made 16 px short it fails (`expected:<640x480> but was:<624x480>`), restored. (A first planted fault, the MPEG-4 muxer output in place of HEIF, did not fail it: S-19.)
  - **5. External checks.** `scripts/lib/drive.mjs` (parseCheckArgs, claimRole, shell, install, appDebugApk, packageOf, APP_PACKAGE, launchApp, backgroundAndKill, pidOf, screenshot, dumpUi), `scripts/lib/external-checks.mjs` (listChecks, runCheck, runChecks), `scripts/lib/README.md`. `gate.mjs` 1.1: the phone AVD and the gate's lease held across the device suite and the new member "external checks (checks/*.mjs)", `--build-root .tmp/gate/b`, 5 min each, `QUALIFY no external checks` when none; `--no-device` skips both with QUALIFY lines. `check-task --device` runs them after the device cases for a plan that owns `checks/**`, with `.tmp/<id>/b`. `external-checks.test.mjs`: pass, fail, skip with its reason, QUALIFY passed through, a timeout killed at 1.5 s, exit 7 a fail, an absent and an empty folder, the argument parser, `appDebugApk`, a plan owning `checks/**` gains no module. A scratch check (`.tmp/T00/checks/drive-smoke.mjs`) run through `runChecks` on phone4: installed the testing test APK, `am start`, `pidOf`, a 1080x2400 screenshot, a UI dump with the Recreate button found: PASS; the lease was taken and given back when none was held, and left held when T00 held it before (`run 2 ok=true; lease after: T00`). `plans-check --unowned` passes with `checks/` absent (`OK`).
  - **6. Small corrections.** The plan's proof lines use `node --test "scripts/test/*.test.mjs"` (S-3); `check-task.mjs`'s head names the form. `device-suite --smoke` builds only the modules whose androidTest sources hold `@Smoke` (the others listed as not built) and names the failed module(s) of a failed build (`failedModules`, from "> Task :x:y FAILED" and `e: file:///...` lines); `device-suite.test.mjs` covers both. `node scripts/device-suite.mjs --avd tablet --smoke` on the whole tree: tablet ready in 38 s; "not built (no @Smoke case in src/androidTest): app, contracts, testing, ui/common, testing-ui, feature/editor, feature/markup, feature/join, feature/save, feature/clean"; imaging built and run: `MediaSaverTest#newRowsNeverCollideAndTheSourceIsUntouched` and `OpenTest#formatsAndOrientationsOpenUpright` pass; `SMOKE PASS on tablet (2 cases)`, exit 0; tablet stopped in 3 s.
  - Final checks: `node scripts/check-task.mjs T00`: `core/model: JVM 54/54 passed`, `scripts: 65/65 script tests passed`, `CHECK PASS T00`. `node scripts/check-task.mjs T00 --device --on phone4`: `testing: device 7/7 passed, two-phase 1 class(es)`, `CHECK PASS T00` in 27 s (`LARGE ... firstBuilt=true`: phone4 built its own 50 MP fixture). The whole gate was not run (siblings mid-write).

- [x] Follow-up 2 (2026-12-17: the PF-3 benches on non-debuggable code; set back to in-progress and done again the same day; emulator phone3; T10 building `app` at the same time)
  - **Why.** The phone's PF-3 numbers (crop median 8 ms, straighten 9 ms with p95 17, freehand 11 ms at 120 Hz) came from the modules' debug test APKs, which are debuggable. Before product code is optimised, the same benches must be runnable on non-debuggable code.
  - **1. The property.** Root `build.gradle.kts`: `val pbBenchRelease = providers.gradleProperty("pb.benchRelease").orNull == "true"`, and in the `plugins.withId("com.android.library")` block `if (pbBenchRelease) { testBuildType = "release"; buildTypes.getByName("release") { signingConfig = signingConfigs.getByName("debug") } }` (D-T00-46). First tried in a copy of the tree (`.tmp/T00/fu2/copy`, since removed): `:testing:assembleReleaseAndroidTest` built in 40 s; `aapt2 dump xmltree` of the APK shows no `debuggable` attribute; `apksigner verify --print-certs`: `CN=Android Debug`. Then the file was written in the tree in one copy (md5 equal to the tried one). The first route worked: no `bench` build type was needed. The library build type has no `isDebuggable` in AGP 9.1.1 (`javap` of `LibraryBuildType`: only `signingConfig`, via `LibraryVariantDimension`); the release type is non-debuggable as it is, and not minified.
  - **Default unchanged.** `check-task T00` straight after: `130 actionable tasks: 5 executed, 125 up-to-date`, `CHECK PASS T00`. Dry-run task graphs (`.tmp/T00/fu2/graph.mjs`, Gradle `-m`): without the property `:feature:editor:assembleDebugAndroidTest` plans `compileDebugAndroidTestKotlin` ... `packageDebugAndroidTest`, and `assembleReleaseAndroidTest` is "not found in project ':feature:editor'"; with it the reverse.
  - **2. The scripts.** `scripts/lib/gradle.mjs` 1.1: flavours `DEBUG` (the default, every argument as before) and `RELEASE_LIKE` (`-Ppb.benchRelease=true`, build root `.tmp/<id>/r`, project cache `gc-r`, Kotlin folder `kotlin-r`), `androidTestTask`, `testVariantOf` (libraries switch, the app keeps debug), `androidTestApk(id, dir, flavour, kind)`. `check-task.mjs <id> --device --phone-suite-dry-run --release-like` (refused without the dry run): builds only the test APKs, runs no JVM tests (a QUALIFY line), prints `release-like: non-debuggable test APKs` and the APK it installs. `device-suite.mjs --phone --release-like`: the same line, `.tmp/suite/r`, PF3 judged as before; a QUALIFY line when the app's own test APK is among them (it stays debug). New `scripts/test/release-like.test.mjs` (6 cases: the default arguments byte for byte, the release-like ones, the tasks, the phone suite passing the flavour on with a fake device). `node --test "scripts/test/*.test.mjs"`: 71/71.
  - **3. The probe.** `testing/src/androidTest/.../BuildFlavourProbe.kt` (`@PhoneSuite`, additive, androidTest only): prints `PROBE debuggable=<flag>` from `FLAG_DEBUGGABLE` of the test package's `ApplicationInfo` (a library's test APK is its own target, so it is the benches' process). On phone3: `check-task T00 --device --phone-suite-dry-run` -> `PROBE debuggable=true`; with `--release-like` -> `PROBE debuggable=false` (APK `.tmp/T00/r/testing/outputs/apk/androidTest/release/testing-release-androidTest.apk`). Also `aapt2 dump badging`: `application-debuggable` present in the debug test APKs of editor and markup, absent in their release-like ones.
  - **4. The benches on phone3** (12 MP fixture, 60 Hz, software GL; two runs each, alternating debug and release-like; files in `.tmp/T00/fu2/`):

    | Case | debug median (run 1, 2) | release-like median | debug p95 | release-like p95 |
    |---|---|---|---|---|
    | cropHandleDrag | 22, 32 | 21, 19 | 48, 48 | 31, 32 |
    | straightenDrag | 34, 34 | 23, 29 | 65, 53 | 34, 42 |
    | freehand | 24, 21 | 21, 28 | 36, 36 | 34, 42 |

    Means of two: crop median 27 -> 20 ms (0.74), p95 48 -> 31.5 (0.66); straighten median 34 -> 26 (0.76), p95 59 -> 38 (0.64); freehand median 22.5 -> 24.5 (1.09), p95 36 -> 38 (1.06). All runs `CHECK PASS`; every case passed (history entry added, 111 and 115 points kept).
  - Final: `check-task T00` -> `CHECK PASS T00` (JVM 54/54, scripts 71/71). Lease released (`no lease held`).

- [x] Follow-up 3 (2026-12-17: the gate over its ten-minute budget, 12m51s in `.tmp/RUN/gate-3.txt`, device suite 8m46s + restore 2m03s serially on phone; set back to in-progress and done again the same day; phone and phone2 used by the gate, phone4 left alone for another agent)
  - **1. Two devices.** `gate.mjs` 1.2: the device suite and the external checks are one device phase over `phone` and `phone2` (each started and stopped by the gate only if it was not running; the gate's lease on each, `phone2` waited for 1 min at most). Items: each Android module with `src/androidTest` (its test APK, then its `@TwoPhase` classes on the same device) and each `checks/*.mjs`. New `scripts/lib/device-queues.mjs`: `planQueues` (two devices: the exact best split over all subsets, longest queue smallest; more: longest first; one: all in the old order), weights `DEFAULT_WEIGHTS` overridden by `.tmp/gate/times.json` (`readWeights`; `writeTimes` stores every passing item's seconds after each run), `runQueues` (the queues at once, items one after another on their device, each item's output held and printed as one block with a `[role]` header), `qualifyLines` (in item order, so the summary does not depend on which device finished first), `deviceSuiteNote`, `checksNote`, `deviceMembers`, `queueLines`. A failed item is followed by `getprop sys.boot_completed` on its device; no answer: `FAIL <role> stopped answering during <item>: the rest of its queue is not run`, and each item left on it `FAIL <item> not run: ...` (failed, never dropped). With only one device: `QUALIFY one emulator only: device suite ran serially`; `--serial` forces phone alone. `summarize` takes info lines (the queues). `external-checks.mjs`: `closingLine` and `checkName` exported (`runChecks` unchanged in behaviour). `device.mjs`: `installApkAsync`, used by `runModuleTests`, so an install on one device does not hold up the other (same rules, retry and errors). `check-task` unchanged.
  - **2. Unit tests.** `scripts/test/device-queues.test.mjs`, 11 cases: balanced two-device split (every item once, order kept, longest queue within the smallest item of half), one very long item alone, one device, three devices, the times file (override, broken file, only passing items written), balanced fake run (results in item order with their device, whole blocks), QUALIFY order independent of finish order, a failure on phone2 (run and gate fail, phone2's queue still finishes), a device that vanishes (its item fails, the rest of its queue `not-run` with lines, nothing more sent to it, checks member failed), one device (old member names, serial times), summary info lines. `node --test "scripts/test/*.test.mjs"`: 82/82.
  - **3. Proof.** `node scripts/gate.mjs` on the tree as it stood (output `.tmp/T00/gate-parallel.txt`, exit 0): plan `phone: app, feature/save, restore (about 6m13s)`, `phone2: testing, ui/common, testing-ui, imaging, feature/editor, feature/markup, feature/join, feature/clean (about 6m10s)` (the first, estimated weights). Summary: `JVM unit tests: 487/487 passed`; `device suite on the phone AVDs (phone, phone2): app 13/13 [phone], testing 7/7 +1 two-phase [phone2], ui/common 2/2 [phone2], testing-ui 1/1 [phone2], imaging 8/8 [phone2], feature/editor 8/8 [phone2], feature/markup 4/4 [phone2], feature/join 7/7 [phone2], feature/save 6/6 [phone], feature/clean 2/2 [phone2]` (6m16s); `external checks: 1 passed, 0 failed, 0 skipped (restore [phone]), beside the device suite` (2m02s); `queue phone (6m16s)`, `queue phone2 (4m30s)`; the six QUALIFY lines of gate-3 and no `QUALIFY over budget`; `total 7m07s`, `GATE PASS`. The builds and lint were up to date in `.tmp/gate/b` (6 s and 7 s against 53 s and 39 s in gate-3): a cold build would add about 80 s.
  - **4. Measured times** (s, each with the other emulator busy): app 214.6, testing 15.5, ui/common 18.0, testing-ui 13.8, imaging 28.7, feature/editor 79.2, feature/markup 47.1, feature/join 54.1, feature/save 39.4, feature/clean 13.8, restore 122.0; sum 646 s against 649 s serially in gate-3 (so running two at once did not slow the items noticeably). `DEFAULT_WEIGHTS` set to these. With them the next split is 323 s a side (`phone: app, testing, feature/editor, feature/clean`; `phone2`: the rest and restore), about 5m25s for the device phase: inferred, not run.

### Repairs after review round 1 (2026-12-18)

- [x] **R4b (`core/model`, ED-7): a resized picture's last row or column was only partly painted.** CCR-R4b in §11, approved by the orchestrator.
  - **Test, first.** `core/model/src/test/.../EditDocTest.kt`, three new cases. `resizedPictureFillsTheRoundedOutput`: the crop's corners, mapped through `EditDoc.sourceToOutput()`, land on (0,0) and `outputPixelSize()` within 1e-9, for 1023x1023 at 0.25 (out 256x256), base 1001x777 at 0.5 x 0.3333 (out 501x259), and a flipped quarter turn with a 677x993 crop at 0.37 x 0.61 (out 250x606, rounding down). `fractionalCropFillsTheRoundedOutput`: the same for crops whose sides are not whole (199.5 x 10.4 at 1; 400.6 x 300.3 at 0.5; 899.8 x 658.5 at 2.5 degrees and 0.3333). `unscaledMapIsTheGeometrysOwn`: with factors 1 and a whole crop (identity, a flipped turn with a crop, a plain turn) the map equals `geometry.sourceToOutput` with eps 0 (`approxEquals(.., 0.0)`, so a signed zero does not count); 1000x800 at 0.5 x 0.25 equals `geometry.sourceToOutput then scale(0.5, 0.25)`.
  - **Failing** (`check-task T00` on the code as it stood: `core/model: JVM 55/57 passed`, `CHECK FAIL T00`): `1023x1023 crop RectD(left=0.0, top=0.0, right=1023.0, bottom=1023.0) at 0.25 x 0.25: out 256x256, corners Vec2(x=0.0, y=0.0) .. Vec2(x=255.75, y=255.75) expected:<256.0> but was:<255.75>` and `1001x777 crop RectD(left=0.25, top=0.0, right=199.75, bottom=10.4) at 1.0 x 1.0: out 200x10, corners Vec2(x=0.0, y=0.0) .. Vec2(x=199.5, y=10.4) expected:<200.0> but was:<199.5>`.
  - **Change.** `EditDoc.sourceToOutput()` = `geometry.sourceToOutput(sourceSize) then Affine.scale(out.width / crop.width, out.height / crop.height)`, out = `outputPixelSize()`, crop = `geometry.crop` (D-T00-48: the crop's own sides, not `geometry.outputSize`, so a fractional crop is covered too). Signature, `outputPixelSize`, `Geometry`, the session codec and every type unchanged. KDoc rewritten; `Geometry.kt`'s header line on where scale lives says the two may differ by a fractional crop side's rounding.
  - **Passing**: `core/model: JVM 57/57 passed`, `CHECK PASS T00` (scripts 82/82). The existing `sourceToOutputScalesAfterTheCrop` (a 200x200 crop at 2 x 3, whole products) passes unchanged: no T00 test pinned the old unrounded product.
  - **The crop question.** `Geometry.sourceToOutput` puts the crop at 0,0 .. crop.width x crop.height unrounded while `Geometry.outputSize` rounds, so a fractional crop had the same defect (the second failing line shows it at factors 1); the new map covers it. Committed crops are whole-sided in the editor as read: `GeometryOps.snap` (`core/geometry/.../GeometryOps.kt` around line 174: whole edges at 0 degrees, whole sides about the centre at other angles, unsnapped only when no whole box fits, a picture under about 1.5 px) is called on every crop-drag release (`feature/editor/.../CropGestures.kt` line 91), straighten end, reset angle and preset (`GeometryTool.kt` lines 246, 261, 269); turn and flip (`GeometryTool.kt` 279, 284) carry the crop by integer-frame mirrors, which keep whole sides; `ensureInside` there could shrink it only if `fitsCS` failed on a mirrored crop (inferred not to happen, not tested). Proposed (uncommitted) geometry during a drag or a straighten is not snapped and is painted on screen through this map.
  - **Siblings.** `check-task T01`: `core/geometry: JVM 43/43 passed`, `CHECK PASS T01`. `check-task T05`: `feature/editor: JVM 47/48 passed`, `CHECK FAIL T05`: `EditorStateTest#sourceToScreenThroughTurnsFlipAngleAndScale`, line 213, `assertEquals(40.0 + (1500.0 - crop.left) * 0.5 * 0.3, o.x, 1e-6)`: `expected:<250.67473240455652> but was:<250.74999999999994>`. The test straightens without a snap and pins the raw factor 0.5; from the two numbers (inferred, not printed) the crop is about 2808.996 px wide, so the scale is now 1405 / 2808.996, about 0.500179. With `base.width` as the denominator (the brief's form) it would fail too (1405 / 2809, about 250.749). Not edited (T05's).
  - Files: `core/model/src/main/kotlin/com/highsierralabs/photobench/core/model/EditDoc.kt`, `core/model/src/main/kotlin/com/highsierralabs/photobench/core/model/Geometry.kt` (KDoc only), `core/model/src/test/kotlin/com/highsierralabs/photobench/core/model/EditDocTest.kt`, this plan.

Failed repairs: none

### Version 1.1 (DC-01), M9 (2026-12-18)

- [x] M9 written into §5 before code (2026-12-18), then executed the same day, alone (no sibling running).
  - Files: `core/model` main `Mark.kt` (Circle), `SessionCodec.kt` (circle type, KDoc), `History.kt` (first, canReset, reset; EditSession canReset, reset), new `MetaListing.kt`; testFixtures new `ViewerFixtures.kt` (ViewerPlanted, PlantedField, PlantedBlock, ViewerFile, FixedMetadataLister, ViewerFixtures), `Bytes.kt` (Payloads' entry helpers, `ifdSize`, `writeIfd` private to internal; `jumbfC2pa(marker = Planted.C2PA)`), `JpegFixtures.segment`, `PngFixtures.deflate`, `WebpFixtures.chunk`/`containsChunk` private to internal; tests `HistoryTest` (+2), `SessionCodecTest` (+3), new `MetaListingTest` (3), new `ViewerFixturesTest` (7); `testing` `Fixtures.viewer(format)`, new device case `ViewerFixturesDeviceTest`; `app/build.gradle.kts` versionCode 2, versionName "1.1.0".
  - `node scripts/check-task.mjs T00`: `core/model: JVM 72/72 passed` (13 classes: HistoryTest 6, EditSessionTest 3, SessionCodecTest 12, MetaListingTest 3, ViewerFixturesTest 7, the rest as before), `scripts: 82/82`, `CHECK PASS T00`. The existing FixturesTest (10) passes unchanged, so the visibility changes moved no fixture byte.
  - `node scripts/check-task.mjs T00 --device --on phone`: `testing: device 8/8 passed, two-phase 1 class(es)`, `CHECK PASS T00` in 20 s; report lines `VIEWER JPEG 48564 bytes, 28 planted fields, 3 blocks: read back`, `VIEWER PNG 4551 bytes, 27 planted fields, 2 blocks`, `VIEWER WEBP 2112 bytes, 23 planted fields, 2 blocks`. AndroidX ExifInterface reads every planted EXIF value (strings, ISO, ColorSpace, ExposureTime, FNumber, FocalLength, lat/long, altitude, thumbnail) from all three; each decodes at 600x400. Lease released (`no lease held`).
  - `node scripts/plans-check.mjs --unowned`: OK.
  - **Planted faults** (`.tmp/T00/v11/plant.py`: patch in place, run, restore, SHA-256 equal each time, `restored True`):
    - the codec dropping `filled` (written without it, read as false): `CHECK FAIL T00`, `SessionCodecTest#circlesRoundTripBitForBit` and `#aBadCircleIsASessionFormatException` FAILED (`JVM 70/72`); restored: `CHECK PASS T00`, 72/72.
    - the fixture writing GPSLongitudeRef "E": `ViewerFixturesTest` jpeg, png and webp cases FAILED (`JVM 69/72`).
    - `History.reset` as `replacePresent(first)` (no step): `HistoryTest#resetPushesTheFirstValueAsOneUndoableStep`, `EditSessionTest#resetDropsTheProposalAndPushesTheFirstValue` FAILED.
    - the device case: `Fixtures.viewer(JPEG)` without its real thumbnail: `failure ViewerFixturesDeviceTest#...` with `AssertionError: the JPEG's thumbnail is a real picture`, `CHECK FAIL T00`. (A fixture-writer plant cannot reach the device case: check-task skips the device run when a JVM test fails, AGENTS.md §3.)
  - **What the circle breaks outside T00's paths** (compiled in `.tmp/T00/dep`, an isolated build root: `:feature:markup:compileDebugKotlin` and `:imaging:compileDebugAndroidTestKotlin` FAILED, `'when' expression must be exhaustive. Add the 'is Circle' branch`):
    - T06 `feature/markup/src/main/.../CanvasMarkPainter.kt:45` (draw: a circle would not be painted), `MarkGeometry.kt:113` (bounds), `MarkHitTest.kt:36` (hits), `MarkupInteraction.kt:569` (withAffine), `:576` (recolour), `:583` (withWidth).
    - T06 `feature/markup/src/androidTest/.../MarkupExportTest.kt:24` (probePoint; exhaustive, by reading: not compiled because main failed first).
    - T04 `imaging/src/androidTest/.../TestSupport.kt:40` (BoxMarkPainter.localBox).
    - Compile but treat a circle as "not text" or a default: T06 `MarkupInteraction.kt` lines 148, 193, 383, 440, 449, 462, 467, 477, 482, 502 (`is Mark.Text` tests: the stroke-width path, which is right for a circle) and `MarkupEditTest.kt:60` (`mid`, an `else` branch). T06's own `MarkKind` enum has no CIRCLE yet (T06's addition). `app` has no `when` over Mark (only `EndToEndTest.kt:186`, a cast to `Mark.Line`); `app` does not compile until feature/markup does. No other module names a Mark subtype.

Failed repairs (M9): none.

### Version 1.2 (DC-02), M10 (2026-12-18)

- [x] M10 written into §5 before code (2026-12-18), then executed the same day, alone (no sibling running).
  - Files: `contracts` main `Imaging.kt` (member `renderRegion` with a default body, KDoc; import `RectD`), new `RenderedRegion.kt` (`RegionLayout`, `RenderedRegion`, `renderRegionByPainting`); `testing` main new `FakeImaging.kt` (`FakePreview`, `FakeImaging`), androidTest new `RegionRenderTest.kt` (4 cases); `app/build.gradle.kts` versionCode 3, versionName "1.2.0". No other file; no existing name, signature or fixture byte changed.
  - `node scripts/check-task.mjs T00`: `core/model: JVM 72/72 passed`, `scripts: 82/82 script tests passed`, `CHECK PASS T00` (32 s).
  - `node scripts/check-task.mjs T00 --device --on phone`: `testing: device 12/12 passed, two-phase 1 class(es)`, `CHECK PASS T00`. Report lines: `REGION OUTPUT 1x: 60x80, 0 px off by more than 2, worst 1`; `REGION OUTPUT over the edge: 20x20, 0 px off ..., worst 0`; `REGION OUTPUT 2x: 120x160, 0 px off ..., worst 1`; `REGION TURNED: 200x200, 2 px off by more than 2, worst 255` (allowed 8, S-24); `REGION drawn at 1x: 60x80, 0 px off ..., worst 0`. Lease: `no lease held` afterwards.
  - **First run failed on the test, not the code:** the TURNED reference was painted from the frame's origin, but TURNED is unclipped and the 2.5 degree picture's top-left corner pokes above the frame (near (13, -8)); the reference is now painted 20 px in. Then 2 of 40,000 px differed on that unsmoothed edge (S-24): `allowedOff = 8` for TURNED only, every OUTPUT comparison at 0.
  - **Planted faults** (`.tmp/T00/v12/plant.py`: patch `RenderedRegion.kt` in place, run `check-task T00 --device --on phone --class ...RegionRenderTest`, restore, SHA-256 equal each time, `restored True`):
    - the default painting without the frame rectangle's translation (`Affine.scale(layout.scale)` for `layout.frameToBitmap`): `regionHasThePixelsPaintGivesThatRectangle` FAILED (`OUTPUT 1x: 2763 px off by more than 2`) and `drawPuts...` FAILED (`drawn at 1x: 2798 px off`), `CHECK FAIL T00`, exit 1.
    - `draw` always filtered: `drawPutsTheRegionWherePaintPutsItAndReleaseStopsIt` FAILED (`4x squares: worst channel difference 86`).
    - `release` that neither forgets nor recycles the bitmap: `drawPuts...` FAILED (`assertTrue(region.isReleased)`).
  - **The whole tree compiles** (`.tmp/T00/v12/whole.mjs`: `assembleDebug assembleDebugAndroidTest compileDebugUnitTestKotlin compileTestKotlin --continue` in the isolated root `.tmp/T00v12/b`): `BUILD SUCCESSFUL in 48s`, then a second run listing the compile tasks of all 15 modules (main, androidTest and JVM test source sets): `706 actionable tasks`, exit 0. So no implementer of `Imaging` broke.
  - **Implementers of `Imaging` outside T00's paths, none edited, all compile through the default body:** T04 `imaging/src/main/.../AndroidImaging.kt:59` (must override `renderRegion`: T04's work in 1.2); T07 `feature/join/src/test/.../TestPictures.kt:63` (`GridImaging`) and `JoinResetTest.kt:35` (`Imaging by GridImaging`); T08 `feature/save/src/test/.../Fakes.kt:52` (`GatedImaging`); T13 `testing-ui/src/androidTest/.../TestTools.kt:60` (`BitmapImaging`; its `loadPreview` throws, so the default throws there too); T09 `feature/clean/src/test/.../CleanViewerStateTest.kt:54` (a `java.lang.reflect.Proxy`). Without the default body the first five would fail to compile.
  - `node scripts/plans-check.mjs --unowned`: OK.

Failed repairs (M10): none.

### Version 1.2 review repairs, M11 (2026-12-18)

- [x] Both findings reproduced as device cases first, seen to fail, repaired, seen to pass (plan status `in-progress` for the repairs, back to `done`). Files: `contracts/src/main/.../RenderedRegion.kt` (`draw`, `renderRegionByPainting`, one KDoc sentence), `testing/src/androidTest/.../RegionRenderTest.kt` (two cases and a hand-stepped dispatcher). No other file.
  - **Finding 11** `RegionRenderTest#aRegionFinishedAsItsCallerIsCancelledIsReleased`: the caller runs on a dispatcher the test steps by hand (`ManualDispatcher`), so the cancel lands between the block's end and the caller's resume; the probe is `Debug.getNativeHeapAllocatedSize()` (a 1500 x 2000 region is 12 MB of native memory). Before the repair: `AssertionError: the finished region was not released: 11993264 of 11993072 bytes still held`, `CHECK FAIL T00`. After: `held 12007008 bytes with the region finished and undelivered`, `7,408 bytes still held after the cancelled caller ended` (second run 5,696), pass. The test also asserts the probe sees the bitmap (at least 90 % of its bytes) before the cancel.
  - **Finding 12** `RegionRenderTest#drawAllocatesNothingPerCall`: `Debug.getThreadAllocCount()` over 1,000 draws (500 filtered, 500 not), after a calibration that the probe counts a loop of 1,000 `Affine.then` calls (`1000 allocations`). Before: `AssertionError: 1,000 draws allocated 1000 objects`. After: `0 allocations over 1,000 draws`, pass.
  - `node scripts/check-task.mjs T00`: `core/model: JVM 72/72 passed`, `scripts: 82/82 script tests passed`, `CHECK PASS T00`. `--device --on phone2 --class ...RegionRenderTest`: `testing: device 6/6 passed`, `CHECK PASS T00`; the whole `--device --on phone2`: `testing: device 14/14 passed, two-phase 1 class(es)`, `CHECK PASS T00`; `no lease held` afterwards.
  - Outside T00's paths: nothing edited. A JVM test of either finding cannot be written (`Bitmap`, `Matrix` and `Debug` are stubs under `testDebugUnitTest`).

Failed repairs (M11): none.

### Version 1.3 (DC-04), M12 (2026-12-18)

- [x] `app/build.gradle.kts` versionCode 4, versionName "1.3.0" (the orchestrator). `node scripts/check-task.mjs T00`: `scripts: 82/82 script tests passed`, `CHECK PASS T00`.

- [x] **2026-12-19, version 1.4 (DC-06, architecture.md §14.3 step 1):** the `feature/gallery` module for T14 (`settings.gradle.kts`, `feature/gallery/build.gradle.kts` on the feature rules: `:ui:common`, lifecycle view model and saved state; `imaging` and `testing-ui` in device tests only), `:app` depends on it, version 1.4.0 (versionCode 9). `scripts/test/modules.test.mjs` counts sixteen modules; `device-queues.mjs` gives the module a starting weight. `deps-check`: "16 modules follow R1 to R8"; the scripts' tests 82/82; `:feature:gallery:assembleDebug :app:assembleDebug` built.

- [x] **2026-12-20, version 1.5 (the colours choice, T13 M15 and T10):** `scripts/lib/instrument.mjs`: `TIMEOUT_MS`, the limit on one module's device run, 8 to 12 minutes (D-T00-60). Found by the gate: with T10's new colours case the app's run printed 23 passes and then "FAIL no result for ...WysiwygTest#screenAgreesWithTheSavedFile (crash?)", "FAIL timed out"; the case passes alone (`check-task T10 --device --on phone --class ...WysiwygTest`: 1/1, 56 s). With the new limit the app's whole run passed, `app: device 24/24 passed`, in about 484 s for install and run (`check-task T10 --device --on phone`: 903 s, less the two external checks' 172 s and 236 s and an 11 s build): the old limit was 480 s. `node --test "scripts/test/*.test.mjs"`: 82/82.

### Version 1.6 (DC-07), M16 (2026-12-23)

- [x] The model: `Cover.kt`, `CoverGeometry.kt`, `EditDoc.covers`, the `COVER_*` constants in `Limits`, the codec's three optional fields.
  - `./gradlew :core:model:test`: BUILD SUCCESSFUL (94 tests, 16 of them in the new `CoverTest`).
  - Ten faults planted one at a time in `core/model` (`.tmp/T00/v16/plant.mjs`, scratch), each caught: even-odd inside; only positive winding counted; the turn ignored; strengths spaced linearly; a coarser ellipse (0.5 px); no thinning; Solid painted first; `isUnedited` without areas; areas dropped when read; the empty tables written ("10/10 caught"). The first run of that script proved nothing (a test file did not compile, so every fault "failed" the build): fixed and run again.
- [x] Contracts: KDoc only, on `Imaging.paint` and `renderRegion`. No signature changed.
- [x] `FakeImaging` fills each area flat; one device case, `RegionRenderTest#theFakePaintsAreasFlatBetweenThePictureAndTheMarks`, seen to fail on three faults: list order instead of paint order ("a Solid made first is above a blurred area made later"), an even-odd fill ("no hole in a self-crossing outline"), areas over the marks ("the mark is above the area").
- [x] The module `feature/blur`: `settings.gradle.kts`, its build file, `:app` depends on it, a weight in `device-queues.mjs`, `modules.test.mjs` counts seventeen. No file under `feature/blur/src`. `scripts/deps-check.mjs` needed no edit (it reads the modules from the settings): "OK: 17 modules follow R1 to R8".
- [x] Version 1.6.0, versionCode 14.
- [x] Proof, 2026-12-23:
  - `node scripts/check-task.mjs T00 --device --on phone` (69 s): "core/model: JVM 94/94 passed", "testing: device 15/15 passed, two-phase 1 class(es)", "scripts: 82/82 script tests passed", "CHECK PASS T00".
  - `node --test "scripts/test/*.test.mjs"`: "tests 82", "pass 82", "fail 0".
  - `node scripts/check-task.mjs T15` (38 s, on the module with no `src`): "feature/blur: JVM 0/0 passed", "CHECK PASS T15".
  - `node scripts/gate.mjs --no-device`:

```
== gate summary
  pass  (    0s)  plans-check --unowned: OK
  pass  (    2s)  deps-check and the scripts' tests: R1 to R8 OK; 82/82 script tests passed (deps-check, device-queues, device-suite, devices, externa
  pass  (   51s)  JVM unit tests: 889/889 passed
  pass  ( 1m55s)  debug, release and test APK builds: 15 tasks
  pass  ( 1m29s)  API lint (NewApi, minSdk 29): app clean (50s), core modules clean (39s)
  pass  (    0s)  release manifest: permissions: com.highsierralabs.photobench.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION; min 29, target 36
  QUALIFY no JVM tests in :contracts
  QUALIFY no JVM tests in :testing
  QUALIFY no JVM tests in :testing-ui
  QUALIFY no JVM tests in :feature:blur
  QUALIFY device suite skipped (--no-device)
  QUALIFY external checks skipped (--no-device)
  total 4m18s
GATE PASS
```

### Version 1.6 (DC-07), M17 (2026-12-23)

- [x] `GATE_ROLES` and `absenceLines` (`device-queues.mjs` 1.1); `gate.mjs` 1.3 wants three roles and takes,
  leases, starts and stops `phone3` by the code `phone2` already used; comments, `scripts/lib/README.md`, one
  comment in `device.mjs`.
- [x] Proof, no emulator used:
  - `node --test "scripts/test/*.test.mjs"`: "tests 85", "pass 85", "fail 0" (three new: the three-queue split
    with the 1.6 times, the QUALIFY lines for one and two absent extras, the report's three queue lines).
  - `node scripts/check-task.mjs T00`: "core/model: JVM 94/94 passed", "scripts: 85/85 script tests passed",
    "CHECK PASS T00".
  - `node .tmp/T00/v16/plan3.mjs` over `.tmp/gate/times.json`, 14 items: two queues 16m44s and 16m44s; three
    queues phone 11m07s (app, ui/common, imaging), phone2 11m11s (testing, testing-ui, feature/editor,
    feature/markup, feature/blur, restore), phone3 11m10s (feature/join, feature/save, feature/clean,
    feature/gallery, restore-v11).
- Not verified: the gate with devices (the orchestrator's). The 11 minutes are planned from times measured
  with two queues; three emulators at once on this PC may run each item slower.

Failed repairs to any one behaviour: none.

## 9. Surprises and discoveries

All `[O]`, 2026-12-17.

- **S-1** This session's shells set `NoDefaultCurrentDirectoryInExePath=1`: `cmd.exe /c gradlew.bat` does not find the wrapper in the current folder ("'gradlew.bat' is not recognized"). The scripts name it by full path (`scripts/lib/paths.mjs` `gradleCommand`).
- **S-2** On the API 36 emulator `am instrument --no-restart` fails with `NullPointerException ... ProcessRecord.setActiveInstrumentation(...) on a null object reference` whenever the target's process is not running, which after `am kill` (and after any finished instrumentation) it never is. The two-phase runner therefore runs both phases without `--no-restart` by default (D-T00-28; `device.mjs two-phase --no-restart` still passes it). **T10 M1 must find another way to keep a task's saved state across the kill** (for example start the activity with `am start` before attaching), since a plain `am instrument` force-stops the package first ("Force stopping ... start instr" in logcat).
- **S-3** Node 24: `node --test scripts/test/` fails with `Cannot find module '...\scripts\test'`. Use `node --test "scripts/test/*.test.mjs"`; check-task and the gate pass the file list themselves.
- **S-4** Git Bash rewrites path-like arguments to Node scripts too: `device.mjs shell ... -- ls /data/local/tmp/x` arrived as `C:/Program Files/Git/data/local/tmp/x`. Type `export MSYS_NO_PATHCONV=1` before a command that names a device path.
- **S-5** AndroidX ExifInterface on a JPEG with no EXIF reports `LightSource` and `Orientation` as "0" (its compatibility defaults) and derives `ImageWidth`/`ImageLength` from the frame. CleanCheck ignores those four when their value is "0" (D-T00-34).
- **S-6** A library's test APK with no androidTest sources and no `:testing` dependency holds no test runner: `am instrument` reports `Process crashed` (`ClassNotFoundException: androidx.test.runner.AndroidJUnitRunner`, seen for `contracts`). check-task skips the device run of a module without `src/androidTest` with a QUALIFY line (D-T00-32).
- **S-7** `UiAutomation.executeShellRwCommand` is not in the public SDK (Unresolved reference at compileSdk 36.1), so nothing can be fed to a shell command's stdin; `DeviceShell.writeFile` goes through the test package's external files folder and `cp` (D-T00-33).
- **S-8** Paths: the longest file under an isolated build root is 337 characters (an AGP `.transforms` file). It builds because Windows long paths are enabled here.
- **S-9** A task's device commands hold the role's lease for 10 minutes after its last command, so a sibling waits ("waiting: phone is held by T00 until 18:30"). check-task gives its leases back at its end; after a `device.mjs` session, run `node scripts/device.mjs release <id>`.
- **S-10** Library test APKs target SDK 36 (aapt2 badging), so a debug host is drawn edge to edge, behind the status and navigation bars.
- **S-11** The large fixtures are the test card (flat colours): the 8160x6120 JPEG is 857,534 bytes, not a photo's 25 MB. Good for memory (PF-1), not for size searches: use `TestPictures.noise` for those.
- **S-12** TwoPhaseSmokeTest cannot see whether `am kill` acted: every instrumentation run ends its process, so phase2 always gets a new pid. It proves the order and the separate processes only.
- **S-13** The host's Recreate button sits over the top end corner of the content (it covered the end of a scene title).
- **S-14** `assembleDebugAndroidTest` makes an APK for a module with no androidTest sources (M1 a).
- **S-15** Lint's NewApi does not run on the Kotlin JVM core modules, not even through the app's `checkDependencies` with `com.android.lint` applied to them: a planted API 35 call passed `:app:lintRelease`. The pure modules are linted by `scripts/lib/lint-core.mjs` instead (D-T00-39).
- **S-16** `./gradlew --status` at 18:59 listed one isolated daemon "STOPPED (after running out of JVM Metaspace)" (`-XX:MaxMetaspaceSize=1g`, D-T00-04). Gradle retired it itself; no build was seen failing from it. If a build ever fails with a Metaspace error, raise the figure in `scripts/lib/gradle.mjs`. The M1 isolated daemons (17:58) were gone by then.
- **S-17** While wave 1 writes, a build of every module can fail on a sibling's half-written code (`core/meta` at 18:58); the per-task check builds only the task's modules (and what they depend on), and `device-suite --smoke` takes `--module`. A `check-task T05` at 19:00 failed once in its Gradle step and passed on the next two runs (the failing lines were not kept; most likely a dependency being written at that moment).

- **S-18** A freshly booted phone emulator (phone4, its first boot beside three others) showed a "System UI isn't responding" dialog over the screen a few minutes later. Instrumented cases still passed under it; a screenshot and a UI dump showed the dialog. Pressing its Wait button (found in `dumpUi`) cleared it. Screen tasks and external checks that read the screen should look for it first (`scripts/lib/README.md`).
- **S-19** `MediaMuxer` with `MUXER_OUTPUT_MPEG_4` and a track typed `image/vnd.android.heic` also wrote a file that `PictureFormat.sniff` called HEIF and BitmapFactory decoded at 640x480 (its brands not read): a planted "wrong container" fault does not break the HEIC case; a wrong size does.
- **S-20** Each new phone emulator builds its own copy of the shared 50 MP fixture on its first `LargeFixtureTest` (about 13 s; `firstBuilt=true` on phone4).
- **S-21** (Follow-up 2) With `testBuildType = "release"` a library has no `assembleDebugAndroidTest` task at all (Gradle: "not found in project"), so a release-like run must name `assembleReleaseAndroidTest`; the APK lands in `outputs/apk/androidTest/release/`. A library's release type is non-debuggable without any setting (AGP 9.1.1's `LibraryBuildType` has no `isDebuggable`); only signing had to be added. On the emulator two runs of one bench differ by up to 10 ms in the median (crop debug 22 then 32), so one run says little; the freehand case showed no difference there, the crop and straighten cases about a quarter less median and a third less p95.

- **S-22** (2026-12-18, M9) A Python edit passed through a Bash heredoc (`<<'EOF'`) kept `'\\n'` as two characters; `open(p, 'w', newline='\\n')` then raised "illegal newline value" after truncating the scratch file it was to rewrite (`.tmp/T00/v11/plant.py`, rewritten with the Write tool; no tracked file touched). Write scripts with the Write tool (AGENTS.md "This machine").
- **S-23** (M9) Adding a `Mark` subtype is a compile error, not a silent gap, wherever a `when` over `Mark` has no `else` (Kotlin 2.3 requires exhaustive `when` on a sealed subject, statements included): the compiler lists every site T06 and T04 must extend (Progress, M9).
- **S-24** (2026-12-18, M10) The same straightened picture painted through the same map into a 200x200 bitmap and into a 440x640 one (translated the same) differed in 2 of 40,000 px, on the rotated picture's unsmoothed edge, 0 against fully opaque: Skia's edge rasterisation is not exactly independent of the target bitmap. Compare regions with an allowance for a few edge pixels when the frame is straightened; whole-pixel translations of axis-aligned content (every OUTPUT case here) matched within 1 a channel. T04's renderer-against-export comparison should expect the same at a straightened edge.
- **S-25** (M10) `TURNED` is unclipped: at any straighten angle the picture's corners leave the turned frame (negative coordinates included), so a TURNED region near the frame's edge holds picture outside `0,0 .. turnedFrameSize`.

- **S-26** (2026-12-23, M16) The signed (shoelace) area of a figure of eight is zero, and one of any outline can be negative: `CoverGeometry.freehand` measures the area inside by the non-zero rule, row by row. Anyone who computes an outline's area or direction elsewhere meets the same trap.
- **S-27** (M16) The non-zero rule leaves one kind of gap: where two loops of one freehand outline overlap while running in opposite directions they cancel, and that overlap is outside. The painter, the tool and `contains` agree on it (one rule), so the screen shows it. Not an ordinary lasso.
- **S-28** (M16) A freehand area carries its points through every change: each distinct value (a move, a size, a strength) is written whole in the session, at most about 40 characters a point `[I]`. The thinning step bounds it: an outline as long as three quarters of the long side is at most 750 points, about 30 KB a history step `[I]`. Marks behave the same. If T10 sees slow session writes, tabling the outlines is a codec-only change.

## 10. Decision log

All 2026-12-17, at planning. Numbers are starting values the executor may move with an entry here.

- **D-T00-01** Isolation first (M1), device plumbing second (M2): what every parallel task leans on, and the least certain.
- **D-T00-02** Shared configuration in the root build file's `subprojects` block with `plugins.withId`, not `buildSrc`: the plugins are on the root classpath already; module files stay short and hold what `deps-check` reads. Fallback: the values in each file.
- **D-T00-03** Build root `.tmp/<id>/b`, shorter Windows paths than §8's `.tmp/<id>/build`.
- **D-T00-04** Isolated runs: `-Xmx2g -XX:MaxMetaspaceSize=1g`, idle timeout 10 minutes, Kotlin in-process, `--max-workers=4`.
- **D-T00-05** APKs built with Gradle, run with `adb -s` and `am instrument` (`AGENTS.md` §3).
- **D-T00-06** A per-role device lease: siblings' cases and screenshots on one emulator would take the screen from each other.
- **D-T00-07** The real phone is recognised from the `adb devices -l` line before anything runs on any physical device.
- **D-T00-08** Files beyond `architecture.md` §4's list: `Primitives.kt`, `Affine.kt`, `PixelGrid.kt`; in `contracts`, `AndroidAffine.kt`, `PicturePicker.kt`, `Share.kt`.
- **D-T00-09** Seams instead of Gradle edges: `imaging` has none to `core/meta`, `core/join` or `ui/common`; features use `imaging` on androidTest only; `testing` has none to `ui/common`.
- **D-T00-10** `History` has no depth limit; the codec writes each distinct mark once.
- **D-T00-11** Where plans asked for the same thing by different names, one name (the table in §11). For the shapes that T04 and T10 (implementer and integrator) and the orchestrator now share with the first draft of this plan (`SourceRef.File` with `key`, `SourceRef.Join(doc, layout)`, `SessionStore` over `SessionState`, the composable picker launcher), those names; for the tool seam, T05's C1; for geometry, T01's fields; for metadata, T02's report; for joins, T03's types; for marks, T06's; `@PhoneSuite` (most plans) and `photoDir` (one argument for every phone-suite class).
- **D-T00-12** `Double` for everything geometric in `core/model`, marks included (T05 C4 and T06 R3 asked Float): T01 computes in Double, the codec round-trips Double exactly, nothing converts inside the model.
- **D-T00-13** Grid notation rows x columns (`JoinGrid(rows, cols)`), as T03 and reconcile.md decided.
- **D-T00-14** 1 KB = 1000 bytes.
- **D-T00-15** `Geometry.outputSize` rounds (T01 CCR-1.2); T01 snaps committed crops to whole pixels.
- **D-T00-16** T00's own device tests and host in `testing/src/androidTest` with a bare Material 3 theme.
- **D-T00-17** (superseded by D-T00-41) No HEIC fixture: `Bitmap.compress` has no HEIC and `androidx.heifwriter` is not in the catalog. `Fixtures.heic()` returns null with its reason; T04 M8 tries once, and a working recipe can come into `testing` later.
- **D-T00-18** Release minified with R8 from the start; `proguard-rules.pro` once T10 writes it; unsigned without a keystore, said by the gate.
- **D-T00-19** The gate in its own build root (`.tmp/gate/b`).
- **D-T00-20** Size: about 13 to 14 hours (M1 2, M2 2.5, M3 1.5, M4 2, M5 0.5, M6 2.5, M7 1.5, M8 1); the first wave can start after M6 (about 11 hours in).
- **D-T00-21** A join ref carries its layout (`SourceRef.Join(doc, layout)`), so `imaging` needs no layout seam; T04 and T10 both assume it. The session file holds the layout too.
- **D-T00-22** Large fixtures made once per device under `/data/local/tmp/photobench-fixtures-v1/`, shared by every test package.
- **D-T00-23** Fixtures served by a provider in `testing` (no MediaStore row); `MediaStoreFixtures` only where a real MediaStore source is the point.
- **D-T00-24** The manifest check reports backup flags and share targets as `QUALIFY` until the merged manifest has a `SEND` filter, then checks them in full, so the walking skeleton is green honestly.
- **D-T00-25** No `Preferences`, `Sharer`, `MetadataInspector` or `JoinLayouter` contract: T08 keeps its own settings store; `shareIntent` covers sharing; T09 uses `core/meta` directly; the join's layout travels in the ref.
- **D-T00-26** No whole file in a `ByteArray` in any contract (the orchestrator's decision): the stripper is `File` to `File`, exports are `EncodedFile`s, saving takes a file or a stream, `openInput` replaces reading the original into memory, and `testing`'s readers take files.
- **D-T00-27** One `Imaging` for the process with `open(uri, session)`; `Services` carries the flow's `session`, so a feature opens into the flow's session without knowing where it lives.

During execution, 2026-12-17:

- **D-T00-28** The two-phase runner runs phase1 and phase2 without `--no-restart` by default (S-2); `--no-restart` is an option. The plan's "with `--no-restart`" cannot work on API 36.
- **D-T00-29** `device.mjs list` sends nothing to a physical device (the orchestrator's brief: list only reads `adb devices -l`): the Pixel 9 Pro XL gets its role from the `model:` field and its Android version is shown "(not read)"; the one `getprop ro.product.model` confirmation runs only before a command that acts on it.
- **D-T00-30** No `compose-runtime` catalog entry (M1 allows only three additions): `contracts` takes `api(libs.androidx.compose.ui)`, which carries the runtime.
- **D-T00-31** api versus implementation in §4.1's lists: `contracts` exposes everything it lists as `api` (and the Compose BOM as `api(platform(...))`); `ui/common` exposes foundation, material3, adaptive and activity-compose as `api`, since the features list no Material dependency of their own; `testing` keeps exifinterface, foundation and material3 as `implementation`.
- **D-T00-32** check-task (and the gate) skip the device run of a module that has no `src/androidTest`, with `QUALIFY no device tests in :x (no src/androidTest)` (S-6).
- **D-T00-33** `DeviceShell.writeFile` copies through the test package's external files folder with `cp` (S-7).
- **D-T00-34** CleanCheck ignores ExifInterface's defaulted "0" values of ImageWidth, ImageLength, Orientation and LightSource (S-5); the walker still reports any EXIF block.
- **D-T00-35** Fixture details: `FabricatedMeta.FULL` sets every flag (extended XMP, content credentials and gain-map metadata included); `ULTRA_HDR_LIKE` is EXIF (camera, dates, GPS, software, thumbnail) plus XMP, extended XMP, C2PA and gain-map data; the EXIF sub-IFD is written only with dates or camera, so an orientation-only EXIF holds orientation alone; WebP has no carrier for IPTC, comments or gain-map data (`expectedKindsFor(WEBP)`). Planted markers are in `Planted`.
- **D-T00-36** `PictureFormat.sniff`: in the AVIF rule "no HEIF brand" means none of heic, heix, hevc, hevx, heim, heis; the generic mif1/msf1 do not count against AVIF (the plan's own test case, mif1 major with avif compatible, is OTHER).
- **D-T00-37** The large fixtures are the card at size (S-11), quality 92.
- **D-T00-39** The pure modules' API lint is `scripts/lib/lint-core.mjs` (a generated Android-library build under `.tmp/<id>/lint-core/` over the real `core/*/src/main/kotlin`), run by the gate after `:app:lintRelease`. A lint-only module in `settings.gradle.kts` was tried in a copy and works too, but after M6 T00 changes only `scripts/**`, `app/build.gradle.kts` and its plan.
- **D-T00-40** `device-suite.mjs --avd <role> --smoke` takes `--module <dir>` (repeatable) to build and run only those modules (S-17).
- **D-T00-38** `device.mjs host`, `instrument` and `two-phase` build the module's test APK in the task's isolated run first (`--no-build` skips it); `host`, `instrument` and `two-phase` without `--module` use the plan's only Android module.

- **D-T00-41** (follow-up) `Fixtures.heic()` makes a real HEIC on the device (T04's route, `c2.android.hevc.encoder` named outright), replacing D-T00-17's null; `heicUnavailableReason` becomes a computed `val` (the last call's reason). HEIC image (tiled) encoders are not tried. The file carries no EXIF or XMP: `MediaMuxer` writes none, and nothing in the catalog writes EXIF into a HEIF.
- **D-T00-42** (follow-up) `MediaStoreFixtures` always includes pending rows (no flag): a "no row left behind" check is what it is for.
- **D-T00-43** (follow-up) `expectedKindsFor(WEBP)` follows the bytes `WebpFixtures.container` writes, checked by a test that reads them back; the fixture is not changed.
- **D-T00-44** (follow-up) External checks: `checks/<name>.mjs --on --task --build-root`, exit 0/1/3, lines passed through, 5 minutes each; they import only `scripts/lib/drive.mjs`; run by the gate after the device suite under its lease and by `check-task --device` for a plan owning `checks/**`. Emulators only. A lease already held by the caller's task is left held by a check's `release()`. The gate now holds the phone lease across both device members.
- **D-T00-46** (follow-up 2) Non-debuggable benches through `-Ppb.benchRelease=true`: every Android library gets `testBuildType = "release"` with the release type signed by the debug key; the app is left alone (its release is R8-minified and T10's). The scripts' `--release-like` passes it in a build root of its own (`.tmp/<id>/r`) and builds only test APKs; JVM tests are not run in that mode. Unset, the build and the scripts are as before (proved by the default arguments test and the task graph).
- **D-T00-47** (follow-up 3) The gate's device work runs on two phone AVDs at once (phone, phone2), each module's test APK (with its two-phase classes) and each external check on one device, split exactly by last measured times; one device or `--serial` gives the old serial order. A device that stops answering fails the rest of its queue item by item. With two devices the device suite's time in the summary is the phase's wall time and the checks' line says they ran beside it.
- **D-T00-48** (2026-12-18, R4b) `EditDoc.sourceToOutput()` scales by `out / crop` side, not `out / geometry.outputSize` (the brief's form): the two are equal for a whole-sided crop (every committed crop but snap's tiny-picture fallback), and only the first also lands a fractional crop (a proposal during a drag, a restored or hand-built document) exactly on the output rectangle. Exactly `scale(1, 1)` when both factors are 1 and the crop's sides are whole doubles.
- **D-T00-49** (2026-12-18, M9) The lister seam is `fun interface MetadataLister { fun list(open: () -> InputStream, format: PictureFormat): MetaListing }` in `core/model`, with no `Services` member: `feature/clean` already depends on `:core:meta` and reads the stored copy through `imaging.openInput(ref)` (a key is never turned into a path outside imaging), and a `Services` member would touch every flow's construction for one screen. T02 implements `object MetaLister`; T09 takes a `MetadataLister` parameter and builds against `FixedMetadataLister` until T02 lands.
- **D-T00-50** (M9) `SessionCodec.VERSION` stays 1 with the circle added: every 1.0 session decodes unchanged (proved with a 1.0 string literal, which 1.1 also re-encodes byte for byte), and a downgrade never meets a 1.1 session (sessions live in the installation's own no-backup storage).
- **D-T00-51** (M9) Beyond the brief's suggested shape: `MetaField.key` (a stable identifier, so tests and the viewer do not depend on wording), `BlockKind` in `MetaBlock`, `MetaListing.complete` (a damaged file still lists what was read), `groups`/`fieldsIn`/`empty`. `toString` of `MetaField` prints group, key and label (a key is a tag name or a PNG keyword, never a value); `MetaBlock`'s default `toString` is kept (kind, a plain name, a size). The group of every tag the fixtures plant is fixed in `MetaListing.kt`'s KDoc, so T02's lister and T09's viewer and their tests agree.
- **D-T00-52** (M9) The viewer fixtures are separate from `FabricatedMeta` (new values with the `PB-VIEW-` prefix) so no existing fixture byte or expected kind changes under T02's and T09's 1.0 tests; they reuse the EXIF writer (`Payloads`), the segment, chunk and deflate helpers by making those internal. Expectations are predicates (`PlantedField.text/number/date/named`), since formatting is T02's: a number matches with a fraction a/b read as a number and U+2212 as a minus; a date with `-` or `:` and a space or `T`.
- **D-T00-53** (M9) `History.first`, `canReset`, `reset()` (and the same on `EditSession`): ED-9's Reset is `push(first)`, so its one undo step, its disabled state and its clearing of the future are the history's own and tested once here.
- **D-T00-54** (2026-12-18, M10) The region renderer is `suspend fun renderRegion(doc: EditDoc, frame: ToolFrame, frameRect: RectD, scale: Double): RenderedRegion` on `Imaging` (the design's starting name and parameters kept). `scale` is bitmap px per frame unit, so the caller states resolution in the frame it already draws in (Preview: OUTPUT, 1 = the saved picture's pixels; the loupe: the host's frame); no screen size or density enters the contract.
- **D-T00-55** (M10) The result is a concrete class, `RenderedRegion` (like `EncodedFile`), not an interface: its geometry (`RegionLayout`: size, scale, covered frame rectangle) and its `draw` (bitmap-to-frame then frame-to-canvas, filtered or nearest, nothing after `release`) are the same for every implementation and for the callers' tests, so they are written once in the contract and tested once here (RegionRenderTest). An implementation only fills a bitmap of `RenderedRegion.layout(frameRect, scale)`'s size.
- **D-T00-56** (M10) The bitmap covers at least the request, from its top-left corner (sides `ceil(side * scale)`), and is not clipped to the frame: what lies outside the picture is transparent, so the caller's request and the result agree simply and the loupe at a picture's edge shows what the screen shows there. The only bound is `MAX_SIDE = 4096` a side (64 MiB ARGB_8888, under GPU texture limits), met by lowering the scale (never raising it); a screen-sized request never meets it.
- **D-T00-57** (M10) `renderRegion` has a default body, `renderRegionByPainting` (preview at the needed long side, then the instance's own `paint`), rather than none or one that throws: with no body, five implementers outside T00's paths (Progress, M10) stop compiling; a throwing body would compile but make every fake and, until T04 lands, the real `AndroidImaging` fail at run time for T13's and T07's work in the same wave. The default's pixels are right by construction (the same `paint`); its memory is not bounded, which the KDoc says, and T04's override is what meets §12.1. `FakeImaging` uses the default, which is how the default is tested.
- **D-T00-58** (M10) No new constants in `core/model`: every starting value §12.1 names has one owner (T13's Preview and loupe, T07's targets). If both hosts end up throttling the loupe's region refresh themselves, the 100 ms belongs in `ui/common` (T13), which both already use.
- **D-T00-59** (2026-12-18, M11) `draw` composes `bitmapToFrame then frameToCanvas` by hand into a per-instance `FloatArray(9)` rather than through `copyInto` and `Matrix.preConcat`: composing in doubles keeps the pixels the same as before the repair (a float concat of a large translation would not), and the scratch is safe because the whole draw runs under the instance's lock. The default body keeps the undelivered region in a captured local, not a `NonCancellable` hand-over, so a caller that is cancelled is not held up by it and the region is released on the spot.
- **D-T00-45** (follow-up) `device-suite --avd` accepts only `tablet` and `api29` (it refused `phone` before; the new phones likewise). `--smoke` builds only modules with `@Smoke` sources: a sibling's half-written module without smoke cases no longer stops the release smoke pass.

- **D-T00-60** (2026-12-20, v1.5) One module's device run may take 12 minutes, not 8. The limit guards against a hung `am instrument`; it is not a budget (the gate's budget line is separate and already reads "over budget"). The app's suite grew with every version to 24 cases and reached the 8 minutes on the emulator: the run was cut off before its last case reported. Splitting the app's suite over two runs was the other way; it would double the install and start-up for the same cases. Lost: a hung run is noticed four minutes later.

2026-12-23, M16 (version 1.6):

- **D-T00-61** `freehand` takes `sourceLongSide` (the stub had none): the thinning step (0.1% of the long side) and the least area (a square of 0.5%) are shares of the picture, as every other size of the tool is (D-31, D-44); a distance in bare source px would thin a small picture to nothing. The least area is small so that an outline drawn zoomed in still counts.
- **D-T00-62** `CoverScale` is in source px (`cellPx`, `sigmaPx`, `reachPx`), not in cells: when a tile's cells grow past 512 a side, a sigma or a reach in cells would silently change the look. Gaussian cells are half a sigma, as the prototype's were.
- **D-T00-63** `CoverEffect.Graded`, a sealed interface over the three effects with a strength: `scale` takes it, so asking for a Solid's scale does not compile, and the strength slider has one type to ask for.
- **D-T00-64** `CoverGeometry.paintOrder` (D-43) and `localToSource` (the frame of T04's grid) added beside the stub's functions: the painter, the fake and the hit test would each have written them. `wrapDegrees` because `Cover` refuses an angle outside (-180, 180].
- **D-T00-65** Two floors in `scale`: a long side under 200 px counts as 200 and a cell is at least 1 px. Without them the weakest Pixelate on a picture of 80 px or less is a 1 px block, which changes nothing (BL-5).
- **D-T00-66** A shape's size is `2 * halfHeight` (the short side of an Oval or a Bar), so Length changes the long side only, as §15.4 checks. A consequence of §5's values read literally: a new Bar is as long as the picture's short side (a quarter of it, times 4). T15 may move either number.
- **D-T00-67** An ellipse of more than 26,000 px half-extent exceeds the 0.25 px chord error at 720 points (0.32 px at 33,000): the stub's two bounds conflict there and the point count wins.
- **D-T00-68** The area fields are left out of a session with no area, so it is written byte for byte as 1.5 wrote it, and a 1.0 text still re-encodes to itself.

## 11. Contract change requests

T00 writes the contracts and files none. This section records where every request of the other plans went, what was declined, and every name a plan assumed that differs from the contract.

### Placed

| Plan, request | Where |
|---|---|
| T01 CCR-1.1 | §4 general rules: root `com.highsierralabs.photobench` |
| T01 CCR-1.2, T05 C3 | §4.2.3: conventions agree with T01 §2.1 |
| T01 CCR-1.3, T05 C4 | §4.2.1, §4.2.2 (Double) |
| T01 CCR-1.4, T03 CCR-3.3 | §4.2.11 |
| T01 CCR-1.5 | §4.2.4: member and companion `outputPixelSize` |
| T02 CCR-2.1, T09 1 | §4.2.8: `kept` computed |
| T02 CCR-2.2, T04 C-1, T08 3, T09 5 | §4.4.4: `save(file)`, `saveStream(..., write)` |
| T02 CCR-2.3 | §4.1, M1 |
| T02 CCR-2.4, T09 7 | §4.6.3 |
| T03 CCR-3.1, 3.2, T07 1, 2 | §4.2.6 |
| T03 CCR-3.4, T07 3, T04 C-2 | §4.2.7, §4.4.3 |
| T04 C-1 (stripper, encoded files) | §4.2.8, §4.4.3, §4.4.4 |
| T04 C-3, T08 1, 2 | §4.4.3: `plan`, `ExportRequest`, `ExportProgress`, `PngTarget` |
| T04 C-4 | §4.2.4: `key` relative to `SessionStore.root` |
| T04 C-5 | §4.2.8: one sniff rule |
| T05 C1 | §4.4.7 |
| T05 C2 | §4.2.9 |
| T05 C5 | §4.4.2, §4.4.3 |
| T05 C6 | §4.4.1 |
| T05 C7, C8, C9, T06 R4, T07 6, 7, T08 6 | T13 §4 |
| T05 C10, T07 8, T08 7 | §4.6 |
| T05 C11, T07 9, T09 8, T12 R-1 | §4.8, M2, M3, M8 |
| T05 C12, T06 R5, T07 10, T08 8, T09 9 | §4.1 |
| T06 R1 | T13 §4 (`testing-ui`) |
| T06 R2 | §4.4.6 |
| T06 R3 | §4.2.5, §4.2.10 |
| T07 4, T10 A-5 | §4.4.8: no cap of nine, `NO_LIMIT` |
| T07 5, T09 4 | §4.4.3: `OpenResult`, `openInput` |
| T08 4 | §4.2.4: `displayName` |
| T08 5, T09 6 | §4.4.8: `shareIntent` |
| T09 2, 3 | §4.2.4, §4.2.10 |
| T10 A-1 | M7 item 1 |
| T10 A-2 | §4.6.1 `@TwoPhase`, §4.8 `--no-restart`, `two-phase`, M2 |
| T10 A-4, T12 R-2 | M7 item 3, `manifest-check.mjs` |
| reconcile.md: coroutines-test, lint NewApi, lease, `--stop`, sessions in `noBackupFilesDir` | M1, M7, M2, §7, §4.4.5 |

### Declined or changed

- **T10 A-3** (an `e2e` test module) is the orchestrator's decision if `--no-restart` fails in T10 M1; it needs owned paths T00 does not have.
- **T02 CCR-2.2's `write: (OutputStream) -> Boolean` returning `Uri?`:** one form, `saveStream(..., write: suspend (OutputStream) -> Unit): SavedPicture`, a throw abandons the row. T02 does not call `MediaSaver`.
- **Float (T05 C4, T06 R3):** Double (D-T00-12).
- **`Preferences`/`AndroidPreferences`, `Sharer`/`SystemSharer`, `MetadataInspector`, `JoinLayouter`** (the first draft's, assumed by T10 and T04's earlier text): not in the contracts (D-T00-25). T10 binds the stripper to T04's factory and nothing else.
- **T05 C10's card "returned as a Uri and pixel size":** `TestPictures.card` returns a `Bitmap`; `FixtureUris.png(context, name, bitmap)` makes the `FixtureUri`.
- **T05 C10's `PhonePhoto.fromArguments` reading `pbPhoto`:** `PhonePhotos.largest(context)` reading `photoDir`.

### After the review

- **CCR-R4b** (approved by the orchestrator on 2026-12-18, review round 1): the behaviour of `EditDoc.sourceToOutput()` changes, its signature does not. Before: `geometry.sourceToOutput(sourceSize) then Affine.scale(scaleX, scaleY)`. After: `geometry.sourceToOutput(sourceSize) then Affine.scale(out.width / crop.width, out.height / crop.height)` with `out = outputPixelSize()`, `crop = geometry.crop` (D-T00-48), so the picture lands exactly on `0,0 .. outputPixelSize()` (ED-7). Equal to the old map whenever the crop is whole-sided and base x factor is whole. Evidence in §8, "Repairs after review round 1".

### Names a plan assumed and the contract's actual name

| Plan | Assumed | Contract's actual name |
|---|---|---|
| T01 | `Geometry.orientedSize(source)` | `turnedFrameSize(source)` (and `sourceToOriented` for the unstraightened map) |
| T01 | `EditDoc.outputPixelSize(source: IntSize)` | `EditDoc.outputPixelSize()` and `EditDoc.outputPixelSize(base, scaleX, scaleY)` |
| T01, T05 | `Vec2` and the crop as Float | `Vec2(x: Double, y: Double)`, `RectD` |
| T02 | `Meta.sniff` rule of its own | may call `PictureFormat.sniff`; its own rule needs one line: AVIF is checked first and covers a compatible `avif` brand with no HEIF brand (T02 M5 says only "AVIF (`avif`) is OTHER") |
| T03 | `JoinCell(id, file: StoredFileRef, size: IntSize, trim, fill)` | `JoinCell(id, source: SourceRef.File, trim, fill)`; size is `source.size` |
| T03 | `Imaging.reducedGrid`, `originalStrip` | `Imaging.loadPixels`, `loadRegionPixels` |
| T03 | `Pixels(width, height, argb, sourceWidth, sourceHeight)` (from T07) | `Pixels(width, height, argb, sourceSize: IntSize)` |
| T04 | `ImagingFactory.create(...)` returning `ImagingParts(imaging, mediaSaver, sessions)` | T04's own API, kept; `Services` adds `picker` and `session` (§4.4.9) |
| T04, T10 | `Imaging.open(uri, session)` → `Opened(SourceRef.File)`, `Unsupported(mimeType)`, `Failed(reason)` | `Opened(ref, bytes)`, `Unsupported(mimeType, detected, deviceCannotDecode)`, `Unreadable(reason)` |
| T04 | `Imaging.readOriginal(ref): ByteArray` | `Imaging.openInput(ref): InputStream` |
| T04 | `PictureSource.preview(maxLongSide)`, `drawInto(canvas, sourceToCanvas)`, `Preview.sourceToBitmap` | `Imaging.loadPreview(source, maxLongSide)`; `PictureSource.prepare(scale, purpose): PreparedPicture` with `draw(canvas, sourceToCanvas)`; `Preview : PreparedPicture` |
| T04 | `Imaging.paint(canvas, doc, preview, outputToCanvas)` and `paintFrame(canvas, doc, preview, frameToCanvas, withMarks)` | one `paint(canvas, doc, preview, frame: ToolFrame, frameToCanvas)` (TURNED draws marks too) |
| T04 | `ExportRequest(format, quality, targetBytes)`; `Encoded(bytes, ...)`, `TargetUnreachable(targetBytes, bytesAtFloor, offer: DownscaleOffer)`; progress as a `Float` | `ExportRequest.Quality/JpegTarget/PngTarget`; `Encoded(file: EncodedFile)`; `Unreachable(floorBytes, offer: Encoded?)`; `ExportProgress` |
| T04, T08 | `OutputPlan(width, height, uncappedWidth, uncappedHeight, capped)` | `OutputPlan(size, uncapped, capped)` |
| T04 | `MediaSaver.save(bytes, displayName, mimeType)` | `save(file: EncodedFile, displayName)`, `saveStream(displayName, mimeType, size, write)` |
| T04 | `MetadataStripper.strip(bytes, StripPolicy.EXPORT)` | `strip(input: File, output: File, policy): StripResult` |
| T04 | `SessionStore` codec inside `write`, `read` null on failure | as assumed, plus `root` |
| T04 | `doc.outputSize()`, `geometry.sourceToFrame`, `Limits.fitUnderCap`, `capScale`, `PREVIEW_LONG_SIDE_MIN` | `doc.outputPixelSize()`, `geometry.sourceToTurned(size)`, `Limits.capToPixels(size)`, `PREVIEW_LONG_SIDE` |
| T04 | `SourceRef.Join(doc, layout)` with `layout.canvasSize`, `naturalSize` | `SourceRef.Join(doc, layout)` with `layout.canvas`, `natural` |
| T04, T10 | `@PhoneOnly`, `TestPhotos` (`copyToCache`, `deleteCopies`, `describe`, `available`) | `@PhoneSuite`, `PhonePhotos` (`copy(...)`: a `Closeable PhonePhoto`; `describe`, `available`, `largest`) |
| T04, T10 | `Fixtures.large(FIFTY_MP)` | `Fixtures.large8160x6120Jpeg()` (and `largeJpeg(size)`) |
| T04 | `TestPictures.testCard(1200, 800)`, `CORNERS`, `colorCard`, `checkerboard(4096, 4096, 1)` | `TestPictures.card(w, h)`, `CARD_CORNERS`, `colourCard`, `checkerboard(4096)` |
| T04 | `SavedFiles.pixel`, `SavedFiles.lumaStats`, byte-array readers | `PixelProbe.colourAt`, `PixelProbe.greyStats`; `SavedFiles` and `CleanCheck` take files |
| T04, T10 | `MediaStoreFixtures.savedUnder`, `deleteOwned` | `rowsWithPrefix`, `deleteWithPrefix` |
| T04 | `HostActivity.services()` | `HostActivity.Content(extras)`; the host builds its `Services` from `ImagingFactory` |
| T04, T05, T06 | `ToolFrame.Output`, `ToolFrame.Turned` | `ToolFrame.OUTPUT`, `ToolFrame.TURNED` |
| T05, T06 | `EditorScaffold(topBar, picture, controls, rail, modifier)` | `BenchScaffold(...)` (T13) |
| T05 | `EditorSnapshot.start(source, sourceSize)` | `sourceSize` is `source.size` (T05 may keep its own signature) |
| T05 | Icons as drawables in `feature/editor` | ui/common's `pb_ic_*` set |
| T05, T06 | `PhonePhoto.fromArguments(context)`, argument `pbPhoto` | `PhonePhotos.largest(context)`, argument `photoDir` |
| T05, T06 | `PF3 ... p95=<ms> max=<ms> settle=<ms>`, judged p95 <= 16.7 ms | `PF3 case=<n> photo=<name> size=<W>x<H> frames=<n> refreshHz=<f> median=<ms> p95=<ms> max=<ms> settle=<ms>`, judged median <= 1 frame, p95 <= 2 frames, max <= 50 ms |
| T06 | `strokeWidth: Float`, `Text.size: Float`, `Backing { None, Outline, Box }` | Double; `Backing { NONE, OUTLINE, BOX }` |
| T06 | `ToolTestHost` in `testing` | in `testing-ui` (T13) |
| T07 | `JoinDoc.Cell.id`; `JoinLayout.naturalSize`, `outputSize` | `JoinCell.id`; `JoinLayout.natural`, `canvas` |
| T07 | `PicturePicker.pickImages(maxItems)` (suspend), implemented by T10 | `PicturePicker.rememberLauncher(maxItems, onResult)`, implemented by T13's `SystemPicturePicker`; a pending add or replace kept in the ViewModel still applies |
| T07, T09 | `Imaging.open(uri)` | `Imaging.open(uri, services.session)` |
| T08 | `SaveFormat` | `OutputFormat` |
| T08 | `MediaSaver.save(file, displayName, mimeType, width, height)`; `SavedPicture(..., width, height, ...)`; `Encoded(file, format, quality, width, height, bytes)` | `save(file, displayName)` (format and size are in `EncodedFile`); `SavedPicture(..., size: IntSize?, ...)`; `Encoded(file: EncodedFile)` |
| T08 | `EncodedFile.delete()` on a type it owns | `EncodedFile` is a `contracts` class with `delete()` |
| T09 | `MetaReport` format `UNKNOWN` | `PictureFormat.OTHER` |
| T09 | `EditDoc.unedited(source, sourceSize)` | `EditDoc.unedited(source)` |
| T09 | `saveStream(displayName, mimeType, width, height, write)` | `saveStream(displayName, mimeType, size: IntSize?, write)` |
| T09 | `MetaReader.report(InputStream)`, `MetaStripper.strip(input, output)` (assumed of T02) | T02's `Meta.report(ByteSource)`, `Meta.strip(ByteSource, OutputStream, StripMode)` |
| T10 | `PicturePicker.rememberLauncher`, `Sharer`, `AndroidPreferences`, `MetadataInspector`, `SystemSharer` in `Services` | `Services(imaging, mediaSaver, sessions, picker, session)`; sharing through `shareIntent` |
| T10 | `EditDoc.initial(ref)` | `EditDoc.unedited(ref)` |
| T10 | `BenchTags.TOOLS`, `BenchTags.PICTURE` | `BenchTags.CONTROLS`, `BenchTags.PICTURE` (T13) |
| T10 | `NoMarksPainter` | `FakeMarkPainter` |
| T10 | `Limits.JOIN_MAX_PICTURES`, `Limits.fitUnderCap` | `Limits.JOIN_MAX_CELLS`, `Limits.capToPixels` |
| T10 | `CleanCheck.assertClean(bytes, ...)` | `CleanCheck.assertClean(file, ...)` |
| all | `@PhoneOnly` | `@PhoneSuite` (`com.highsierralabs.photobench.testing.PhoneSuite`) |

## 12. Outcomes and retrospective

Done 2026-12-17, in about 2 h 45 min of work. All of §6's commands exit 0 (below); two items were not run: the gate with the emulator stopped (the orchestrator kept the phone AVD up for wave 1) and `device-suite --phone` (the real phone is attached; the run is the orchestrator's, A8).

### Handoff (§6): each command once, exit code and last lines

| Command | Exit | Last lines |
|---|---|---|
| `./gradlew :app:assembleDebug` | 0 | `BUILD SUCCESSFUL in 15s` (plain build: writes the modules' own `build/`) |
| `./gradlew buildEnvironment` | 0 | `com.android.tools.build:gradle:9.1.1`, `kotlin-gradle-plugin:2.2.10 -> 2.3.21` |
| `node scripts/plans-check.mjs --unowned` | 0 | 14 plans, `OK` |
| `node scripts/gate.mjs` | 0 | `total 2m05s`, `GATE PASS` (phone AVD running) |
| `node scripts/check-task.mjs T05` / `--device` | 0 / 0 | `QUALIFY no JVM tests in :feature:editor`, `QUALIFY no device tests in :feature:editor (no src/androidTest)`, `CHECK PASS T05` (one earlier run failed in Gradle, S-17) |
| `node scripts/check-task.mjs T00` / `--device` | 0 / 0 | `core/model: JVM 53/53`, `testing: device 5/5 passed, two-phase 1 class(es)`, `CHECK PASS T00` |
| `node scripts/deps-check.mjs` / `--selftest` | 0 / 0 | `OK: 15 modules follow R1 to R8` / `SELFTEST OK: all eight rules caught their plant` |
| `node --test "scripts/test/*.test.mjs"` | 0 | 45 tests (with pf3-judge: 54 by the end): devices, instrument, modules, deps-check, gate-report, manifest-check, pf3-judge |
| `node scripts/emu.mjs up phone` / `status phone` | 0 / 0 | `phone: already running; nothing recorded` / `phone running Android 16 (started by emu.mjs)`; `down phone` not run (kept up for wave 1); `down` proved on tablet and api29 |
| `node scripts/device.mjs list` | 0 | `real-phone Pixel 9 Pro XL Android (not read) device`, `phone Medium_Phone_API_36.1 (emulator) Android 16 device` |
| `device.mjs shot` / `host T00 --module testing` / `input` / `two-phase` | 0 each | see M2, M3, M6 |
| `node scripts/device-suite.mjs --avd tablet --smoke` | 1 | whole tree: T02's in-progress `core/meta` did not compile (S-17); with `--module testing`: `QUALIFY no smoke tests`, `SMOKE PASS on tablet (0 cases)`, exit 0 |
| `node scripts/device-suite.mjs --avd api29 --smoke --module testing` | 0 | `SMOKE PASS on api29 (0 cases)` |
| `node scripts/device-suite.mjs --phone` | not run | unit-tested only (M8) |
| `./gradlew :core:geometry:test --tests "*.CropSolverTest"` | 0 | `:core:geometry:test NO-SOURCE`, `BUILD SUCCESSFUL in 3s`: with no test sources Gradle does not complain about the filter |
| `./gradlew :core:model:test --tests "*.GeometryTest"` | 0 | one class ran (`TEST-...GeometryTest.xml` only), `BUILD SUCCESSFUL in 3s` |

- Isolation verdict: isolated runs (M1 d: pair wall 25.8 s against 27.5 s for the longer alone, no lock waits, peak 3.1 GB for two). No lock fallback.
- Host path: the module's androidTest-declared, exported `DebugHostActivity`, started with `am start -W -S -n <testpkg>/<namespace>.DebugHostActivity --es ...`; worked first time.
- M1 Gradle facts: an empty module builds without a manifest or `src/`; `assembleDebugAndroidTest` makes an APK even with no androidTest sources; testFixtures through `api(testFixtures(...))` work; no duplicate classes or `.kotlin_module` in the app.
- Lint: `:app:lintRelease` 23 s plus `lint-core` 19 to 36 s; a gate member. The app-level lint alone does not cover the core modules (S-15).
- Gate time: 2m05s on this tree with the emulator running.

### Where the files differ from §4

- §4.1 `contracts`: core-ktx, activity-compose, coroutines-android and Compose ui all `api`, plus `api(platform(bom))`; no compose-runtime alias (D-T00-30, D-T00-31). `ui/common`: foundation, material3, adaptive, activity-compose `api`. `testing`: exifinterface, foundation, material3 `implementation`.
- §4.2: init validation on Mark, Trim, FillOffset, JoinGrid, JoinDoc (gap range, unique ids), EditDoc (scales), SourceRef.File (orientation); `History.toString`.
- §4.2.8 `PictureFormat.sniff`: the AVIF rule's "HEIF brand" means the HEVC brands only (D-T00-36).
- §4.3: added `Planted`, `FabricatedMeta.expectedKindsFor(format)`, `ContainerWalker.imageDataHash(bytes)`; `hasIcc` also counts PNG sRGB; presets per D-T00-35; findings strings name kinds and offsets.
- §4.4.5 `SessionId` requires `[a-z0-9-]+`; `EncodedFile.toString`.
- §4.6: `TestPictures` colour constants and `letterboxed(vertical = true)` = bars above and below; `TestReport.KEY`/`STATUS_CODE` (lines travel as instrumentation status `pb.report`); `HostActivity.RECREATE_TAG`/`LOG_TAG`, `HostExtras` in `...testing.host`; `Fixtures.LARGE_VERSION`, `SHARED_DIR`, `lastLargeWasBuilt`, large fixtures are the card (S-11), WebP lossless needs API 30; `DeviceShell.copyHead`, `writeFile` through the external files folder (D-T00-33); `PhonePhotos.sizeOf(context, name)`; `PhonePhoto` has a private extra constructor parameter with a default; `CleanCheck` findings start `walker:` or `exif:` and ignore defaulted "0" values (D-T00-34); `FixtureProvider` is the provider; `FixtureUris` authority is `<context.packageName>.pbtest` (the app's own instrumentation is not covered); `ShareReceiverActivity.Received`, `received`, `reset()`.
- §4.8: two-phase without `--no-restart` by default (D-T00-28); `list` sends nothing to the real phone (D-T00-29); `input` refused on real-phone; `host`/`instrument`/`two-phase` build first, `--no-build` skips (D-T00-38); `device-suite --smoke --module` (D-T00-40); the core lint is `scripts/lib/lint-core.mjs` (D-T00-39); `node --test` needs the file glob (S-3).

### Not verified

- `device-suite --phone` on the phone; the gate run that starts and stops the emulator itself; any `@Smoke` or `@PhoneSuite` case (none exist yet); `FixtureUris`, `MediaStoreFixtures`, `SavedFiles.copyToCache`, `NativeHeapProbe`, `FrameStats`, `InputInjector`, `PhonePhotos`, the fakes and `ShareReceiverActivity` have no device case of their own in T00 (they compile; their first users are T04 to T10); whether `--no-restart` can work at all on API 36 (S-2, T10's); a signed release (no keystore yet).

### Follow-up (2026-12-17)

Items 1 to 6 done (Progress, "Follow-up"). Not verified: the gate's new member and `check-task`'s `checks/**` branch were not run live (no `checks/` exists yet, and the whole gate was not to be run while siblings write); the runner and the library were, through `runChecks` with a scratch check on phone4. `launchApp` and `backgroundAndKill` were not run (no app APK in T00's build root). `failedModules` is unit-tested only. `Fixtures.heic()` was run on phone4 (API 36) only, not on api29, the tablet or the real phone. `deleteWithPrefix`'s API 29 path (`setIncludePending`) was not run.

### Follow-up 2 (2026-12-17)

Done: the property, `--release-like` for `check-task` and `device-suite --phone`, `BuildFlavourProbe`, and the four PF3 comparisons on phone3 (Progress, "Follow-up 2"). Not verified: `device-suite.mjs --phone --release-like` was not run (the real phone is the orchestrator's; unit-tested with a fake device only); a release-like build of every module at once (only testing, contracts, feature/editor and feature/markup were built release-like); whether the debug signing config is needed at all (not tried without it); what the ratio is on the phone (the emulator's frames are dominated by software GL, so its ratio is no forecast for the Pixel); two runs per case only.

### Follow-up 3 (2026-12-17)

Done: the gate's device phase on phone and phone2 at once (Progress, "Follow-up 3"); one run `GATE PASS` in 7m07s with gate-3's counts and QUALIFY lines and no over-budget line. Not verified: the `--serial` path and the one-emulator fallback were not run live (unit-tested with fake runners; the serial path is the same runner with one queue); a device that vanishes was tested with fakes only; the gate starting and stopping phone2 itself was not exercised (phone2 was already running); the balanced split from the measured times (inferred 323 s a side) was not run; the 7m07s ran on up-to-date builds, and a cold build would add about 80 s.

### Version 1.1, M9 (2026-12-18)

Done: `Mark.Circle` with its codec (1.0 sessions decode and re-encode byte for byte), `History.first`/`canReset`/`reset` and the `EditSession` pair, the listing types and the `MetadataLister` seam (`MetaListing.kt`), the viewer fixtures with their expectations and a fake lister, `Fixtures.viewer(format)`, version 1.1.0 (versionCode 2). Acceptance as listed in §5 M9, evidence under Progress. What T02 must implement: `object MetaLister : MetadataLister` in `com.highsierralabs.photobench.core.meta`, `list(open: () -> InputStream, format: PictureFormat): MetaListing`, by the rules in `MetaListing.kt` (§5 M9 item 4); its tests can assert `ViewerFixtures.*(...).missingFrom(listing)` is empty. T09: a `MetadataLister` parameter, `FixedMetadataLister(ViewerPlanted.listing(Fixtures.viewer(format)))` until T02 lands, and `ViewerPlanted.STRINGS` for its logcat case.

Not verified: that the KDoc's group mapping covers every tag a real camera writes (it names the planted ones and the common rest; T02 decides the remainder within the rule "every other EXIF field is EXIF_OTHER"); ExifInterface's reading of the fixtures' XMP, IPTC and PNG text (not asserted on the device; the JVM readers cover them); the fixtures on api29 or the tablet (WebP lossless needs API 30: on api29 `Fixtures.viewer(WEBP)` gets a lossy WebP, by `Fixtures.encode`'s rule, not run); the gate (the orchestrator's). The feature modules do not compile until T06 and T04 add the circle branches listed in Progress.

### Version 1.2, M10 (2026-12-18)

Done: `Imaging.renderRegion` with its KDoc and a default body, `RenderedRegion` and `RegionLayout` with `layout`, `draw`, `release` and `MAX_SIDE`, `renderRegionByPainting`, `FakeImaging` and `FakePreview` in `testing`, `RegionRenderTest` (4 device cases, each seen to fail on a planted fault), version 1.2.0 (versionCode 3). Acceptance as listed in §5 M10, evidence under Progress. What T04 must do: override `renderRegion` in `AndroidImaging` with region decodes (a `BitmapRegionDecoder` region at a sample size, per cell for a join), filling a bitmap of `RenderedRegion.layout(frameRect, scale)`'s size through `paintDoc` under `layout.frameToBitmap`, returning `RenderedRegion(bitmap, frame, layout.frameRect, layout.scale)`. T13, T05, T07: `FakeImaging({ bitmap }, painter)` in device tests; `regionCalls`, `cancelledRegions` and `regionGate` to test that a newer request replaces an older.

Not verified: the default body against the real `AndroidImaging` (not run on it; `FakeImaging` exercises the same code with an in-memory preview); a join source through `FakeImaging` (it treats a `SourceRef.Join` like any source; no case); `MAX_SIDE` lowering inside a render (only `layout` is tested; no 4096 px bitmap was rendered); `draw` on a hardware-accelerated canvas (the cases draw into software bitmaps; Compose draws through a hardware canvas, where an unfiltered draw is expected but not seen to give squares); `release` racing a draw on another thread (serialised by a lock, not tested); the JVM unit tests of the modules whose fakes gained the default (compiled, not run); api29 and the tablet; the gate (the orchestrator's). `tools/release-check.mjs` (T12's) still lists releases up to 1.1.0 only.

### Version 1.2 review repairs, M11 (2026-12-18)

Done: findings 11 and 12 (Progress, M11). Not verified: the real renderer's own cancellation gap (T04's `AndroidImaging.renderBands`, not this contract); `draw` on a hardware-accelerated canvas still not seen (the cases draw into software bitmaps); the native-heap probe on the tablet or api29 (phone2 only); the allocation count of the whole Compose draw that calls `draw` (only `draw` itself is counted).

### Version 1.6, M16 (2026-12-23)

Done: what the milestone lists (Progress, M16). Not verified: `feature/blur` holds nothing yet, so its debug host and device run are T15's to prove; the freehand step and least area under a real finger (T15, A12); whether §5's strengths look right, which only T04's painter can show; `contains` and `sourceOutline` were not timed (they allocate a list a call: a caller that draws every frame keeps the outline by the area's value); the whole gate with devices.

### Retrospective

The plan's riskiest assumption, isolated parallel builds, held at once. What cost time was the platform's small surprises (S-1, S-2, S-5, S-6, S-15), each found by running the real thing on the real emulator rather than by reading.
