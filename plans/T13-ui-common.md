---
id: T13-ui-common
title: Shared UI: theme, viewport, scaffold, pickers, icons
status: draft        # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T00]
owns:
  - plans/T13-ui-common.md
  - ui/common/src/**
  - testing-ui/src/**
reads:
  - architecture.md
  - AGENTS.md
  - core/model/**
  - contracts/**
  - testing/**
  - plans/T00-foundation.md
  - plans/T05-editor.md
  - plans/T06-markup.md
  - plans/T07-join-screen.md
  - plans/T08-save.md
  - plans/T09-clean.md
updated: 2026-12-17
---

# T13: Shared UI: theme, viewport, scaffold, pickers, icons

## 1. Purpose

Nothing a user opens by itself, but every screen is made of it: the Material 3 theme in light and dark (PL-2's look), the layout that puts tools under the picture on a narrow window and beside it on a wide one (PL-1), the zoomable, pannable picture viewport that tools draw over and take one-finger drags from while two fingers always zoom (ED-2's pinch-zoom), the colour and size pickers, the one icon set, shared wording for sizes and the pixel-cap notice, the system Photo Picker adapter, and the stand-in tool host that lets a tool be seen and tested without the real editor.

## 2. Context and orientation

- **Modules:** `ui/common` (`com.highsierralabs.photobench.ui.common`, Android library, Compose) and `testing-ui` (`com.highsierralabs.photobench.testing.ui`, Android library used only from test source sets). Both build files are T00's (`plans/T00-foundation.md` §4.1): `ui/common` depends on `contracts` (and through it `core/model`), Compose foundation, material3, material3-adaptive, activity-compose; its androidTest on `testing`. `testing-ui` depends on `testing`, `contracts`, `ui/common`, lifecycle-viewmodel-compose.
- **Done before this task starts:** T00. Its contracts are frozen: `core/model` (`Affine`, `Vec2`, `IntSize`, `RectD`, `EditDoc`, `EditSession`, `Geometry`, `Limits`, `Argb`), `contracts` (`ToolHost`, `ToolSession`, `EditorTool`, `ToolFrame`, `Imaging`, `Preview`, `PicturePicker`, `Services`), `testing` (`HostActivity`, `HostExtras`, `TestPictures`, `FixtureUris`, `PixelProbe`, `Screen`, `InputInjector`, `FrameStats`), the scripts (`check-task.mjs`, `device.mjs` with `host`, `shot`, `input`). The shapes are in T00's §4.
- **Runs beside** T01, T02, T03, T04 (wave 1). No first-wave task compiles this task's code: `testing` does not depend on `ui/common`, `imaging` does not depend on it. The second wave (T05 to T09) starts only when this task is done, and builds against §4 below: it is their specification.
- **What the users of this module asked for** (folded in here): T05 C7 (viewport and its pointer rule), C8 (`toolPointerInput`), C9 (the scaffold); T06 R1 (the stand-in tool host), R4 (pickers); T07 6 (pointer sharing), 7 (wording); T08 6 (formats and the cap notice); reconcile.md (one icon set in `ui/common`; the picker must survive rotation).
- **Terms.** *Content*: what the viewport shows, in content px (the editor's output or turned frame, the join's canvas). *Fit*: the uniform scale and centring that shows the whole content inside the viewport minus a margin; zoom is relative to it (1 = fit). *Claim*: a tool overlay taking a one-finger gesture on touch-down.
- **The rule this module enforces for every screen** (T05 M1's table, T07 M1's, T06 M2's; written once here):

| Finger(s) | Becomes |
|---|---|
| Two, at any moment | Viewport zoom about the fingers' centre and pan, even if the overlay consumed the first finger's events. A claimed one-finger gesture in progress gets `onCancel` |
| One, claimed by the overlay on touch-down | The overlay's drag (after touch slop, or at once with `startImmediately`); consumed, the viewport ignores it |
| One, unclaimed, moved past slop | Viewport pan, only when zoomed in; at fit nothing moves |
| One, up before slop | A tap, delivered to the overlay whether or not it claimed |
| Fingers left after a pinch | Nothing until every finger is up |

## 3. Scope

- **Owns:** `ui/common/src/**` (main, test, androidTest with its debug host) and `testing-ui/src/**` (main, androidTest).
- **Read-only:** everything else; both build files are T00's.
- **Non-goals:**
  - Any screen of the app, any tool, any feature (T05 to T10). The ruler dial, handles, cell handles, markup UI belong to their features.
  - Painting pictures (T04's `Imaging.paint`; the viewport only hands its matrix to a draw lambda).
  - The app's wiring of the picker (T10 puts a `SystemPicturePicker` in `Services`).
  - A share adapter: `contracts`' `shareIntent` covers it (T00 §11).
  - PL-2's device case (the theme follows the system setting): T10's, on the real app. This task makes the two schemes.

## 4. Interfaces

### Consumes

T00's §4.2 (`Affine`, `Vec2`, `IntSize`, `RectD`, `EditDoc`, `EditSession`, `Limits`, `Argb`), §4.4.3 (`Imaging.paint`, `Preview`), §4.4.7 (`ToolHost`, `ToolSession`, `EditorTool`, `ToolFrame`), §4.4.8 (`PicturePicker`), §4.6 (`HostActivity`, `HostExtras`, `TestPictures`, `PixelProbe`, `Screen`, `InputInjector`).

### Provides: `ui/common` (`com.highsierralabs.photobench.ui.common`)

All composables are main-thread; pure functions are thread-safe.

**Theme** (`Theme.kt`, `res/values/themes.xml`):

```kotlin
@Composable fun PhotoBenchTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit)
val BenchLightColors: ColorScheme
val BenchDarkColors: ColorScheme
object BenchColors {
    val BackdropLight: Color; val BackdropDark: Color             // behind the picture in a viewport
    val backdrop: Color @Composable get                           // the current one
}
fun argbColor(argb: Int): Color                                   // core/model ARGB to Compose
// XML: @style/Theme.PhotoBench (parent android:Theme.Material.NoActionBar, window background as the scheme) for manifests
```

A fixed neutral scheme, no dynamic colour (D-15). Starting values: light background `#F6F6F6`, surface `#FFFFFF`, primary `#3D4752`, on-primary `#FFFFFF`, secondary `#5B6570`, outline `#8A9199`, backdrop `#E4E4E4`; dark background `#121212`, surface `#1C1C1C`, primary `#C4CBD3`, on-primary `#1D242B`, secondary `#AEB6BF`, outline `#6E757C`, backdrop `#0C0C0C`. Every on-colour pair at least 4.5:1.

**Layout** (`Layout.kt`):

```kotlin
enum class ToolPlacement { UNDER, BESIDE }
/** BESIDE when widthDp >= Limits.WIDE_MIN_WIDTH_DP and widthDp > heightDp (architecture.md §5). Pure. */
fun toolPlacement(widthDp: Float, heightDp: Float): ToolPlacement
object BenchTags { const val PICTURE = "pb.scaffold.picture"; const val CONTROLS = "pb.scaffold.controls"; const val RAIL = "pb.scaffold.rail" }

/**
 * Decides UNDER or BESIDE from its own incoming constraints (so a test can host it in a sized box), applies imePadding and the safe-drawing
 * insets, and sets testTagsAsResourceId on its root so UI Automator sees every test tag below it.
 * UNDER: topBar, the picture filling what is left, the rail as a row, the controls (wrap their height up to 45% of the height, then scroll).
 * BESIDE: topBar, the picture at the start, a side panel of sidePanelWidth at the end holding the rail then the controls (scrolls).
 */
@Composable fun BenchScaffold(
    topBar: @Composable () -> Unit,
    picture: @Composable BoxScope.() -> Unit,
    controls: @Composable ColumnScope.(ToolPlacement) -> Unit,
    modifier: Modifier = Modifier,
    rail: (@Composable (ToolPlacement) -> Unit)? = null,
    sidePanelWidth: Dp = 360.dp,
)
```

**Viewport** (`Viewport.kt`, `ToolPointerInput.kt`, `ViewportMath.kt`, `PointerRules.kt`):

```kotlin
@Stable class ViewportState {
    val zoom: Float                    // 1 = fit, up to the viewport's maxZoom
    val isZoomed: Boolean              // zoom > 1.01
    val contentSize: IntSize           // content px
    val viewportSize: IntSize          // px
    val contentToScreen: Affine        // snapshot-backed; content px -> viewport px
    fun fit()
    fun zoomBy(factor: Float, focus: Offset)     // clamped to 1..maxZoom per call, no accumulated overshoot
    fun panBy(delta: Offset)                     // clamped (below)
    fun screenToContent(p: Offset): Vec2
    companion object { val Saver: Saver<ViewportState, *> }   // relative zoom and the content point at the viewport centre
}
@Composable fun rememberViewportState(): ViewportState      // rememberSaveable with ViewportState.Saver

/**
 * Draws background, then draw(contentToScreen) inside the viewport's bounds (clipped), then overlay above it.
 * The overlay receives pointer events first (it is a child); the viewport applies §2's rule on what the overlay left.
 * State: a change of contentSize refits; a change of the viewport's size (rotation, IME) keeps the relative zoom and the content point at
 * the centre; pan is clamped so that, when zoomed, no more than `margin` of backdrop shows beyond any content edge; at fit the content is centred.
 */
@Composable fun ZoomableViewport(
    state: ViewportState,
    contentSize: IntSize,
    modifier: Modifier = Modifier,
    margin: Dp = 24.dp,
    maxZoom: Float = 8f,
    draw: DrawScope.(contentToScreen: Affine) -> Unit,
    overlay: @Composable BoxScope.() -> Unit = {},
)

/**
 * The overlay half of the rule, for one pointer. On down it asks claim(position); a claimed pointer is consumed from then on. The drag
 * starts after touch slop (or at the down, with startImmediately, for freehand); onDrag gets the position and the historical positions
 * since the last call. A second pointer before release calls onCancel and stops consuming (the viewport then pinches). A release before
 * slop calls onTap whether or not the pointer was claimed (a claimed tap does not also call onDragEnd). key restarts the detector.
 */
fun Modifier.toolPointerInput(
    key: Any?,
    claim: (Offset) -> Boolean,
    onTap: (Offset) -> Unit,
    onDragStart: (Offset) -> Unit,
    onDrag: (position: Offset, historical: List<Offset>) -> Unit,
    onDragEnd: () -> Unit,
    onCancel: () -> Unit,
    startImmediately: Boolean = false,
): Modifier

/** Pure maths, unit-tested on the JVM. */
object ViewportMath {
    fun fit(content: IntSize, viewport: IntSize, marginPx: Float): Affine
    fun matrix(content: IntSize, viewport: IntSize, marginPx: Float, zoom: Float, centre: Vec2): Affine   // centre in content px
    fun clampCentre(content: IntSize, viewport: IntSize, marginPx: Float, zoom: Float, centre: Vec2): Vec2
    fun zoomAbout(zoom: Float, centre: Vec2, factor: Float, focusScreen: Vec2, content: IntSize, viewport: IntSize,
                  marginPx: Float, maxZoom: Float): Pair<Float, Vec2>
}
/** §2's rule as pure state machines over pointer events (id, position, consumed-by-overlay, time); the composables are thin adapters. */
class ViewportGestureRules(touchSlopPx: Float) {
    sealed interface Action { data class Pan(val dx: Float, val dy: Float) : Action; data class Zoom(val factor: Float, val focus: Vec2) : Action }
    fun down(id: Long, at: Vec2, consumed: Boolean): List<Action>
    fun move(id: Long, at: Vec2, consumed: Boolean, zoomed: Boolean): List<Action>
    fun up(id: Long): List<Action>
    fun cancelAll()
}
class ToolPointerRules(touchSlopPx: Float, startImmediately: Boolean) {
    sealed interface Event { data class Start(val at: Vec2) : Event; data class Drag(val at: Vec2, val historical: List<Vec2>) : Event
                             data object End : Event; data class Tap(val at: Vec2) : Event; data object Cancel : Event }
    fun down(id: Long, at: Vec2, claimed: Boolean): List<Event>
    fun move(id: Long, at: Vec2, historical: List<Vec2>): List<Event>
    fun up(id: Long, at: Vec2): List<Event>
    fun systemCancel(): List<Event>
    val consuming: Boolean
}
```

**Pickers** (`Pickers.kt`, T06 R4):

```kotlin
val MarkPalette: List<Int>        // white, black, #E53935, #FB8C00, #FDD835, #43A047, #1E88E5, #D81B60 (T06 §10)
val BackgroundPalette: List<Int>  // white, black, #808080, #F5F0E6, #1A1A2E, and MarkPalette's six colours
/** One swatch per colour (48 dp target), the selected one ringed; swatch i tagged "<tagPrefix><i>". */
@Composable fun ColourRow(palette: List<Int>, selected: Int?, onPick: (Int) -> Unit, modifier: Modifier = Modifier, tagPrefix: String = "pb.colour.")
enum class SizePreview { STROKE, LETTER }
/** A slider over rangeDp, preset chips, and a preview of a stroke or a letter at the chosen size; onChange while dragging, onChangeFinished on release or a chip. */
@Composable fun SizePicker(valueDp: Float, rangeDp: ClosedFloatingPointRange<Float>, presetsDp: List<Float>, onChange: (Float) -> Unit,
                           onChangeFinished: () -> Unit, modifier: Modifier = Modifier, tag: String = "pb.size",
                           preview: SizePreview = SizePreview.STROKE, colour: Int = Argb.BLACK)
```

**Wording** (`Formats.kt`, T07 7, T08 6). English, digits grouped with commas whatever the device locale (screens and tests read the same text):

```kotlin
enum class CapSubject { PICTURE, JOIN }
object Formats {
    fun bytes(n: Long): String               // decimal (1 KB = 1000): "999 bytes", "500 KB", "1.94 MB", "12.3 MB" (three significant digits)
    fun bytesExact(n: Long): String          // "1,941,233 bytes"
    fun dimensions(width: Int, height: Int): String; fun dimensions(size: IntSize): String   // "8,160 x 6,120"
    fun megapixels(width: Int, height: Int): String   // "50 MP" (10 and up: whole), "12.3 MP", "0.3 MP"
    /** "This join is 24,480 x 12,240 (300 MP). It will be saved at 11,313 x 5,656 to stay under the 64 MP limit."; the limit from Limits. */
    fun capNotice(natural: IntSize, output: IntSize, subject: CapSubject = CapSubject.PICTURE): String
}
```

**Icons and strings** (`res/drawable/pb_ic_*.xml`, `res/values/strings.xml`, `Icons.kt`): one vector icon set for every module (reconcile.md), 24 x 24 dp, drawn for this module (no icon library: material-icons is not on the classpath at the pinned versions, T05 §9; no copied path data). `object BenchIcons` lists them as `@DrawableRes` ints: `Undo, Redo, Back, Close, Check, More, Fit, Reset, Info, Crop, RotateLeft, RotateRight, FlipHorizontal, FlipVertical, Straighten, Resize, Markup, Text, Arrow, Line, Freehand, Delete, Share, Save, Add, Remove, Replace, Swap, LayoutRow, LayoutColumn, LayoutGrid, Trim, Palette, Clean`. `EditorTool.icon` takes one of these. Shared strings `pb_undo`, `pb_redo`, `pb_back`, `pb_cancel`, `pb_apply`, `pb_done`, `pb_save`, `pb_share`, `pb_delete`, `pb_close`, `pb_reset`, `pb_fit`; a feature refers to them as `com.highsierralabs.photobench.ui.common.R.string.pb_undo`. Feature-specific strings stay in the feature.

**Picker** (`SystemPicturePicker.kt`, T07 4, T10 A-5):

```kotlin
/**
 * The real PicturePicker (contracts §4.4.8). rememberLauncher uses rememberLauncherForActivityResult with PickVisualMedia (maxItems 1) or
 * PickMultipleVisualMedia (2 or more), images only, so a result that arrives after a rotation reaches the recomposed callback. maxItems
 * above what the system picker allows (MediaStore.getPickImagesMaxLimit() where the Photo Picker exists) is clamped to it; NO_LIMIT asks
 * for that maximum. On a fallback picker (API 29 without the Photo Picker) that ignores the limit, results beyond maxItems are dropped,
 * keeping the first ones. A launcher that finds no picker activity reports it through onResult(emptyList()) and logs it; T10 shows its
 * message. Stateless: T10 creates one and puts it in Services.
 */
class SystemPicturePicker : PicturePicker {
    @Composable override fun rememberLauncher(maxItems: Int, onResult: (List<android.net.Uri>) -> Unit): PickerLauncher
}
internal sealed interface PickRequest { data object Single : PickRequest; data class Multiple(val max: Int) : PickRequest }
/** 1 -> Single; >= 2 -> Multiple(min(maxItems, systemMax)); < 1 -> IllegalArgumentException. Pure. */
internal fun pickRequestFor(maxItems: Int, systemMax: Int): PickRequest
internal fun keepFirst(uris: List<android.net.Uri>, maxItems: Int): List<android.net.Uri>
```

### Provides: `testing-ui` (`com.highsierralabs.photobench.testing.ui`)

```kotlin
/** PhotoBenchTheme with darkTheme from extras.theme (light, dark, or the system). */
@Composable fun HostTheme(extras: HostExtras, content: @Composable () -> Unit)

/**
 * The stand-in tool host (T06 R1): implements ToolHost over EditSession<EditDoc> by the rules of contracts' ToolHost KDoc, exactly as the
 * editor (T05) does. Snapshot-backed. Keep it in a ViewModel (rememberToolTestHostState) so it survives recreate().
 */
class ToolTestHostState(initial: EditDoc, val preview: Preview, val imaging: Imaging) {
    val host: ToolHost
    val session: EditSession<EditDoc>
    val historySize: Int; val commitCount: Int; val proposalCount: Int
    val sourceToScreen: Affine; val frameToScreen: Affine
    fun commitDirect(doc: EditDoc)               // set up a document without the UI (one history entry)
    fun undo(); fun redo()                       // both call the active session's finishPending() first
}
@Composable fun rememberToolTestHostState(key: String = "pb.toolTestHost", create: () -> ToolTestHostState): ToolTestHostState

/**
 * BenchScaffold with a minimal top bar (Undo tagged pb.test.undo, Redo pb.test.redo), a ZoomableViewport (tagged pb.test.viewport) whose
 * content is the tool's frame (OUTPUT: shown.outputPixelSize(); TURNED: geometry.turnedFrameSize(sourceSize)) painted with
 * imaging.paint(canvas, shown, preview, tool.frame, contentToScreen), the session's Overlay inside the viewport and its Controls in the
 * controls slot. frameToScreen = the viewport's contentToScreen; sourceToScreen = the frame's source map (OUTPUT: shown.sourceToOutput();
 * TURNED: shown.geometry.sourceToTurned(sourceSize)) then contentToScreen.
 */
@Composable fun ToolTestHost(tool: EditorTool, state: ToolTestHostState, modifier: Modifier = Modifier)
object ToolTestTags { const val VIEWPORT = "pb.test.viewport"; const val UNDO = "pb.test.undo"; const val REDO = "pb.test.redo" }
```

### Debug host of this task

`ui/common/src/androidTest/.../ui/common/DebugHostActivity.kt` (extends `testing`'s `HostActivity`), started with `node scripts/device.mjs host T13 --module ui/common --on phone --extra pb.scene=<scene> [--extra pb.theme=dark]`. Scenes: `viewport` (the test card in a `ZoomableViewport` with a demo overlay that claims drags starting inside a marked square and moves a marker; logs `PB_PROBE {zoom, contentToScreen, marker}`), `scaffold` (a card in `BenchScaffold` with a rail of five icons and pickers as controls), `pickers`, `icons` (every `BenchIcons` entry with its name), `formats` (sample lines), `theme` (surfaces, text and buttons of both schemes).

## 5. Plan of work

The viewport first: a finger drives it, and five screens depend on its rule.

**M1. The rules, pure, user-made cases first.** Goal: §2's rule exact before any Compose code. Work: `ViewportMath`, `ViewportGestureRules`, `ToolPointerRules`, `toolPlacement`, `pickRequestFor`. Proof: the JVM tests of §6 pass (`ViewportMathTest`, `ViewportGestureRulesTest`, `ToolPointerRulesTest`, `ToolPlacementTest`, `PickRequestTest`), each seen to fail once on a planted fault (a pinch that ignores consumed events; a claimed tap that also ends a drag).

**M2. The viewport and `toolPointerInput` in Compose.** Goal: the rules on a real screen. Work: `ViewportState` and its `Saver`; `ZoomableViewport` (one `pointerInput` with `awaitEachGesture` on the parent, reading `isConsumed` in the Main pass after the overlay has had the event, feeding `ViewportGestureRules`; the draw lambda reads `contentToScreen` so a gesture invalidates drawing, not composition); `Modifier.toolPointerInput` over `ToolPointerRules` (historical points from `PointerInputChange.historical`); the debug host's `viewport` scene. On the phone emulator, the user-made cases first, through `node scripts/device.mjs input --task T13` and screenshots in `.tmp/T13/m2/`: a tap on the marked square (marker unchanged, the tap logged); a 3 px drag on it (moves with no slop... only after slop unless `startImmediately`: the scene has both variants); a slow drag (`path` with 200 points over 4 s); a reversal mid-drag; a drag starting at the screen's left edge (does the back gesture take it? recorded); a drag from empty space at fit (nothing moves) and when zoomed (pans); a pinch (`InputInjector.pinch` through the device case, since `input` has one finger) past `maxZoom` and back; a claimed drag cut off by a second finger and resumed after all fingers are up; rotation with zoom 3 (zoom and centre kept: `recreate` through the host's button and `pb.orientation`). Proof: the device case `ViewportPinchTest.pinchZoomsAndOverlayKeepsOneFinger` passes; the screenshots opened and what they show written in Progress.

**M3. Theme, scaffold.** Goal: PL-1's shared layout and the look. Work: `PhotoBenchTheme`, the two schemes, `Theme.PhotoBench`, `BenchScaffold` with IME padding and insets, the `scaffold` and `theme` scenes. Proof: `ThemeContrastTest` and the device case `ScaffoldPlacementTest.underOnNarrowBesideOnWide` pass; screenshots of `scaffold` at phone portrait and landscape, light and dark, and on the tablet AVD in landscape if the orchestrator has it running (else the sized-box case stands in), opened and described.

**M4. Pickers, wording, icons, the Photo Picker adapter.** Goal: the rest of `ui/common`. Work: `ColourRow`, `SizePicker`, `Formats`, the icon set and `BenchIcons`, the shared strings, `SystemPicturePicker`. Proof: `FormatsTest` passes; the `pickers`, `icons` and `formats` scenes screenshotted and described (each icon recognisable at 24 dp; swatches ringed when selected; the size preview grows with the value). `SystemPicturePicker` is launched once by hand from a host scene `picker` (tap "Pick 1" and "Pick many": the system picker opens; cancelling returns an empty list, logged; after a rotation with the picker open, the result still reaches the scene); its real results are T10's IN-1 and IN-2 cases.

**M5. `testing-ui`.** Goal: a tool can be seen and tested alone. Work: `HostTheme`, `ToolTestHostState`, `rememberToolTestHostState` (a `ViewModel` keyed by `key`), `ToolTestHost`; in `testing-ui/src/androidTest` a tiny test tool (claims drags, proposes a crop moved by the drag, commits on release) and a minimal `BitmapImaging` that paints a `Preview` of a generated card (T04's real `Imaging` is not a dependency here). Proof: the device case `ToolTestHostTest.proposeCommitCancelUndoAndRecreate` passes.

**M6. Acceptance.** Every §6 item run; each device case seen to fail once on its planted fault; evidence in Progress.

## 6. Validation and acceptance

- `node scripts/check-task.mjs T13` exits 0 (both modules: compile and JVM tests).
- `node scripts/check-task.mjs T13 --device` exits 0 on the phone AVD; the three device cases together under 60 s (starting value).
- `node scripts/deps-check.mjs` passes (this task changes no build file).

**JVM unit tests** (outside the case count; `ui/common`'s `testDebugUnitTest`):

- `ViewportMathTest`: `fitCentresWithMargin` (landscape content in a portrait viewport and the reverse), `zoomAboutKeepsFocusPointFixed`, `zoomClampedAtOneAndMax`, `noOvershootDebtAtMax` (spread past max, then pinch: zooms out at once), `panClampedAtMargin`, `centredAtFit`, `rotationKeepsRelativeZoomAndCentre` (viewport 1080x2400 to 2400x1080).
- `ViewportGestureRulesTest`, the cases a user makes first: `oneFingerUnzoomedDoesNothing`, `oneFingerZoomedPansAfterSlop`, `shortMoveUnderSlopIsNoPan`, `slowPanIsSumOfMoves`, `reversalPansBack`, `consumedOneFingerIsIgnored`, `twoFingersZoomEvenIfFirstWasConsumed`, `pinchFocusIsFingersCentre`, `twoFingerPanMovesWithCentroid`, `fingerLeftAfterPinchDoesNothingUntilAllUp`, `newGestureAfterAllUpWorks`.
- `ToolPointerRulesTest`: `unclaimedDownProducesNothingButTap`, `claimedDragStartsAfterSlop`, `startImmediatelyStartsAtDown`, `historicalPointsPassedThrough`, `secondPointerCancelsAndStopsConsuming`, `tapBeforeSlopDeliveredClaimedOrNot`, `claimedTapDoesNotEndADrag`, `reversalKeepsOrder`, `systemCancelCancels`, `noRestartUntilAllUp`.
- `ToolPlacementTest`: 411x914 under; 914x411 beside; 599x400 under; 600x400 beside; 600x600 under; 1280x800 beside; 800x1280 under.
- `FormatsTest`: `bytes` at 999, 1,000, 500,000, 1,941,233, 12,345,678, 0; `bytesExact`; `dimensions` 8160x6120; `megapixels` 50,135,040 px, 12,300,000, 300,000; `capNotice` for both subjects with the limit from `Limits`; the same text under a German default locale.
- `PickRequestTest`: 1, 2, 9 and `NO_LIMIT` against a system maximum of 100; 0 refused; `keepFirst` of 12 URIs to 9 keeps the first 9 in order.
- `ThemeContrastTest`: every on-colour pair of both schemes at least 4.5:1 (computed from the ARGB constants by the WCAG formula in the test).

**Device cases** (phone AVD; `architecture.md` §6's budget; generated pictures only; each seen to fail once on its planted fault):

| Case | Commitment (count with other plans) | Does and reads | Planted fault |
|---|---|---|---|
| `ViewportPinchTest.pinchZoomsAndOverlayKeepsOneFinger` (ui/common) | ED-2 "pinch zooms the viewport" (1 of 3, with T05's `CropDragExportTest` and `GestureArbitrationTest`; T05 need not repeat a bare pinch) | On the `viewport` scene: (a) `InputInjector.pinch` spread about the card's centre: the screen pixel at the red corner patch's former centre is no longer red, a dot's centroid moved away from the centre by the zoom ratio within 10%, the logged zoom within 10% of the spread ratio; (b) a one-finger drag starting in the claim square moves the marker by the drag (marker pixels found at the new place) and leaves the picture where it was (dot centroid unchanged); (c) a one-finger drag outside the square pans (dot centroid moved by the drag); (d) a claimed drag with a second finger added: the marker is back where it started and the view zoomed | The viewport ignores every pointer the overlay consumed, even with two down: (d) leaves the zoom at its value and (a) fails when started over the square |
| `ScaffoldPlacementTest.underOnNarrowBesideOnWide` (ui/common) | PL-1 (1 of 3, with T05's `ToolsBesideOrUnderTest` and T10's screenshot case) | `BenchScaffold` with a colour card as the picture and a controls column, hosted in boxes of 411x914, 914x411, 599x400 and 1280x800 dp: the bounds of `pb.scaffold.controls` are below `pb.scaffold.picture` on the narrow ones and to the right of it on the wide ones; in each, a screen pixel at the picture slot's centre is the card's colour (the picture is drawn, not covered) | The scaffold reads the screen's configuration instead of its own constraints (every box gets the same placement) |
| `ToolTestHostTest.proposeCommitCancelUndoAndRecreate` (testing-ui) | None: the stand-in host T06 relies on | With the test tool: a drag proposes on every move (`proposalCount` rises, `historySize` stays 1) and commits once on release (`commitCount` 1, `historySize` 2; the card's corner colour at its new screen place); a drag with a second finger commits nothing; Undo restores the initial document (`session.committed` equals it); `recreate()` keeps the history and a pending proposal | `commit` pushes even when the document equals the committed one, so a tap adds a history entry |

**What must be seen** (screenshots through `node scripts/device.mjs shot --task T13`, opened and described in Progress): `viewport` at fit and zoomed, mid claimed drag; `scaffold` at phone portrait and landscape, light and dark; `pickers`, `icons`, `formats`, `theme` in light and dark.

**Human checks:** the theme's neutrality beside real photos (it must not tint them); each icon recognisable to a stranger at 24 dp; pinch and pan feel under a real finger on the phone (operator's checklist); whether the back-gesture edge takes drags meant for content near the screen edge (recorded in M2; features add `systemGestureExclusion` where they need it).

## 7. Idempotence and recovery

- Every check is re-runnable; the device cases write nothing outside the test package.
- A half-done change in `ui/common/src` breaks only `ui/common`, `testing-ui` and the second-wave modules, which have not started; `node scripts/check-task.mjs T13` is the way back to green. No first-wave task compiles these modules.
- Debug hosts and test APKs install under this task's packages (`...ui.common.test`, `...testing.ui.test`); never uninstall another.
- Never `connectedAndroidTest`, never `./gradlew --stop`. Scratch in `.tmp/T13/`.

## 8. Progress

- [ ] M1 The rules, pure, user-made cases first
- [ ] M2 The viewport and `toolPointerInput` in Compose
- [ ] M3 Theme, scaffold
- [ ] M4 Pickers, wording, icons, the Photo Picker adapter
- [ ] M5 `testing-ui`
- [ ] M6 Acceptance

Failed repairs: none

## 9. Surprises and discoveries

None yet.

## 10. Decision log

All numbers are starting values the executor may move with an entry here.

- 2026-12-17. One pointer rule for every screen (§2), carried by `ZoomableViewport` and `toolPointerInput`, with pure state machines underneath. Why: T05, T06 and T07 each asked for the same rule; written once, tested on the JVM, it cannot drift between screens.
- 2026-12-17. The overlay is a child of the viewport and gets events first; the viewport reads consumption in the Main pass. Why: Compose delivers the Main pass child first, so the viewport can honour a claim without a side channel.
- 2026-12-17. Zoom relative to fit, 1 to 8 (T05's figure); margin 24 dp; pan clamped so at most the margin of backdrop shows beyond a content edge. No fling, no double-tap (a double-tap detector delays every single tap, and markup selects by tap).
- 2026-12-17. The viewport's state is saveable (relative zoom and centre), more than PL-4 promises; it costs nothing and T05 asked for it across rotation.
- 2026-12-17. `BenchScaffold` decides from its own constraints, not the window. Why: PL-1 can be tested in a sized box without rotating the shared emulator (T05 C9). Side panel 360 dp; tools under take at most 45% of the height.
- 2026-12-17. Formats in English with comma grouping whatever the locale. Why: the app is English-only; tests and screens read the same text.
- 2026-12-17. Icons drawn for this module as vector drawables; no icon library and no copied path data (the pinned Material 3 brings no icons; adding one is a library).
- 2026-12-17. No `SystemSharer`: `contracts`' `shareIntent` (T00) is enough; a screen calls `startActivity` itself.
- 2026-12-17. `SystemPicturePicker` is a composable launcher over `rememberLauncherForActivityResult`, so a result after rotation reaches the recomposed callback (T07 4, reconcile.md); `maxItems` has no cap of nine (T10 A-5): the system's own maximum clamps it.
- 2026-12-17. The stand-in host's device case uses a minimal `BitmapImaging` in `testing-ui`'s androidTest. Why: `testing-ui` may not depend on `imaging`, which T04 writes at the same time.
- 2026-12-17. Size: about 8 hours (M1 1.5, M2 2.5, M3 1, M4 1.5, M5 1, M6 0.5), more than one executor's target; if the orchestrator wants it shorter, M4's icons and `Formats` can be split off (they block only wave 2's look, not its build).

## 11. Contract change requests

None. Everything this task needs from `core/model`, `contracts` and `testing` is in T00's §4 as frozen (the `InputInjector.pinch`, `HostExtras.theme`, `Screen`, `PixelProbe` and `EditSession` it uses were folded into T00's plan for this task).

## 12. Outcomes and retrospective

Not started.
