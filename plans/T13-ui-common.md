---
id: T13-ui-common
title: Shared UI: theme, viewport, scaffold, pickers, icons
status: done                # draft | ready | in-progress | blocked | done | abandoned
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
updated: 2026-12-23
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

### As built (2026-12-17): where the files differ from the shapes above

The files are the authority; every name and signature above exists as written, with these differences and additions:

1. `toolPointerInput`: `onDragStart` gets the **down** position and is followed at once by a first `onDrag` at the position that crossed slop. Every claimed gesture ends in exactly one of `onTap`, `onDragEnd`, `onCancel`: a second finger sends `onCancel` also when the claimed drag had not started yet; with `startImmediately` a release before slop sends `onCancel` then `onTap` (its `onDragStart` already went), never `onDragEnd`. A pointer the system takes (the back gesture) sends `onCancel`, never `onTap` or `onDragEnd` (§9). The callbacks are always the latest passed (it is `composed` with `rememberUpdatedState`); a change of `key` or `startImmediately` restarts it, with `onCancel` for a drag in progress. **Since the follow-up (2026-12-17):** a started drag that ends by a release gets a last `onDrag` at the release position (with the release's historical points) when it differs from the last position delivered, then `onDragEnd`, so a drag always ends where the finger lifted; a cancel (second finger, system) gets no such move. `ToolPointerRules.up` takes an optional third argument, `historical: List<Vec2> = emptyList()`.
2. New public `fun PointerInputChange.isSyntheticCancel(event: PointerEvent): Boolean` and `fun PointerInputChange.isSyntheticCancel(): Boolean` (in `ToolPointerInput.kt`): true for the release Compose 1.11 synthesises when the system cancels a pointer. A feature with its own `pointerInput` (T07's arbiter) should treat such an up as a cancel, read before it consumes the change. **Since the follow-up:** the form with the event is the strong one (a release with no platform `MotionEvent` behind it, consumed on arrival, repeating the previous time and position; §9); `toolPointerInput` uses it. The form without the event also requires the release to be consumed on arrival, so a same-millisecond tap (adb's `input tap`) or a lift at the last move's time and position that nothing consumed before the caller is a release; its remaining limit is in §9.
3. `ViewportState` also has `val centre: Vec2` (content px at the viewport's centre) and a public no-argument constructor; `ViewportGestureRules` has `val pointerCount`, `ToolPointerRules` has `val isIdle`. After a pinch, a finger left down does nothing, but a second finger landing again pinches again ("two, at any moment").
4. `pickRequestFor` never asks for fewer than 2 in `Multiple`; `keepFirst` is generic: `internal fun <T> keepFirst(uris: List<T>, maxItems: Int): List<T>` (so its JVM test needs no `android.net.Uri`). `SystemPicturePicker.systemMaxItems()` (internal) reads the system's limit (100 on the API 36 emulator).
5. `Formats.megapixels`: whole numbers from 10 MP up, one decimal below: 12,300,000 px is "12 MP", not "12.3 MP" (the rule as written wins over that example; T08's "4,000 x 3,000 (12 MP)" agrees). `bytes(1)` and `bytesExact(1)` say "1 byte". Added `Formats.megapixels(size: IntSize)`.
6. Theme: `object BenchPalette` (`Light`, `Dark`: every role as an ARGB `Int`, the source of both schemes); `BenchColors.isDark` (`@Composable`); every Material 3 colour role is set (no baseline purple left). `@style/Theme.PhotoBench` has a light parent (`android:Theme.Material.Light.NoActionBar`, dark status and navigation bar icons) in `values/` and `android:Theme.Material.NoActionBar` in `values-night/`, each with the scheme's background as window background.
7. `BenchScaffold` draws the tools (rail and controls) on `surfaceContainerLow`, with a hairline `outlineVariant` divider from the picture; the whole on `background`.
8. `ColourRow` puts every swatch on one line when each gets at least 40 dp of width (cells then 40 to 56 dp wide, 48 dp tall), else wraps at 48 dp; the selected swatch has a ring and a check mark; each swatch is a radio button to accessibility, named by its colour (v1.1: "Red, 3 of 8, selected"; was "Colour 3 of 8, selected").
9. `SizePicker` tags: `"<tag>.slider"`, `"<tag>.preset.<i>"`, `"<tag>.preview"`. The preview card is mid grey (lighter in light, darker in dark), so white and black marks both show. The label reads "Size 4" (no unit shown).
10. `BenchIcons.all: List<Pair<String, Int>>` (name and drawable, for the icons scene). Extra shared strings: `pb_colour_swatch` (v1.1: "%1$s, %2$d of %3$d"), `pb_colour_selected`, `pb_size_label`, and the swatch names `pb_colour_*` (v1.1).
11. `testing-ui`: `ToolTestHostState` also has `val viewport: ViewportState` (held in the ViewModel with the rest, so zoom survives `recreate()`), `val session` (read-only from outside), and `companion fun sourceToFrame(doc, frame)` and `frameSize(doc, frame)`. `commitCount` counts calls of `host.commit` (pushing or not); `proposalCount` calls of `host.propose`. New `object MultiTouch { fun dragThenSecondFinger(a, aMid, b, aEnd, bEnd, firstMs, secondMs, rateHz = 60) }`: a one-finger drag cut off by a second finger, real MotionEvents (testing's `InputInjector` has no such gesture); T05's and T06's "second finger mid-drag" cases can use it.

### Version 1.2 (M9): the Preview page and the loupe, for their hosts (T05, T07 part 2)

All in `com.highsierralabs.photobench.ui.common`; the files' KDoc is the authority.

**Preview button and page (ED-10).**

```kotlin
// In the top bar: IconButton(onClick = { vm.openPreview() }) { Icon(painterResource(BenchIcons.Preview), stringResource(R.string.pb_preview)) }
// Hold the flag in the view model, NOT in SavedStateHandle or rememberSaveable (rotation keeps it open at fit; process death forgets it).
if (vm.previewOpen) PreviewPage(doc = shownDoc, imaging = services.imaging, preview = vm.preview) { vm.closePreview() }
```
`@Composable fun PreviewPage(doc: EditDoc, imaging: Imaging, preview: Preview? = null, contentDescription: String? = null, onClose: () -> Unit)`. A full-screen Dialog: compose it anywhere in the screen's tree; Back and its close button call `onClose`; it hides the system bars and shows them again when it leaves composition. `doc`: the editor's shown (committed) document; for the join, the `EditDoc` whose source is the `SourceRef.Join` of the join as it stands (no pending cut, JN-9). `preview`: the screen's own Preview if it has one (the page never releases it); null lets the page load and release its own. Read-only: it touches no session or history. Tags `PreviewTags.PAGE` ("pb.preview"), `PreviewTags.CLOSE` ("pb.preview.close"); the close button's label is "Close preview". Strings: `R.string.pb_preview` ("Preview"), `pb_close_preview`, `pb_preview_picture`. While JN-9 has a cut pending, T07 disables its Preview button (not the page's job).

**Icons.** `BenchIcons.Preview` (an eye), `BenchIcons.Accept` (= `Check`), `BenchIcons.Drop` (= `Close`); labels `R.string.pb_apply_cut` ("Apply cut"), `R.string.pb_cancel_cut` ("Cancel cut").

**Priming (M10, PF-3).** In the same draw, while no finger is down: `primeLoupe(loupe, scene)` with the very scene lambda given to `drawLoupe` (once per loupe it draws the loupe over that scene off screen, so the first drag's frame does not compile GPU programs; later calls cost nothing).

**Colour row disabled (M10).** `ColourRow(palette, selected, onPick, modifier, tagPrefix, enabled = false)`: no taps, disabled to TalkBack, drawn at 38%.

**Loupe (ED-11).** In the overlay's draw phase, while a crop or trim handle is dragged:

```kotlin
val loupe = rememberLoupe()                          // 120 dp, 3x, centre 90 dp from the finger (LoupeDefaults)
val detail = rememberLoupeDetail(services.imaging)   // optional sharper copy
// onDrag: remember the finger (overlay px) and, optionally,
detail.request(committedDoc, frame, focusInFrame, frameToScreen.meanScale, loupe, hostScale = previewLongSide.toDouble() / doc.sourceSize.longSide / sourceToFrame.meanScale)
// onDragEnd / onCancel: finger = null; detail.clear()
Canvas(Modifier.fillMaxSize()) {                    // the overlay canvas inside ZoomableViewport (its own px)
    drawPictureAndShade()                            // what the screen draws
    drawHandles()
    finger?.let { f ->
        drawLoupe(loupe, f, focus = focusOnScreen, line = LoupeLine.Vertical, insets = LoupeInsets.Zero,
                  detail = { detail.draw(this, frameToScreen) }) { drawPictureAndShade() }   // scene: no handles
    }
}
```
`fun DrawScope.drawLoupe(loupe, finger: Offset, focus: Offset, line: LoupeLine, insets: LoupeInsets = Zero, detail: (DrawScope.() -> Unit)? = null, scene: DrawScope.() -> Unit): Offset` (returns the centre). Every position is in the DrawScope's own px; the placement keeps the loupe inside that scope's size less `insets` (inside `BenchScaffold`'s viewport the insets are zero; pass any part covered by something drawn over the canvas). `focus` is the point of the crop line at the finger: for a left or right edge `(edgeX, finger.y)`, for a top or bottom edge `(finger.x, edgeY)`, for a corner the corner. `line`: `LoupeLine.Vertical` (left or right edge), `Horizontal` (top or bottom), `Corner(towardX, towardY)` with the directions the corner's two edges run (the crop's top-left corner is `Corner(+1, +1)`, bottom-right `Corner(-1, -1)`). `scene` draws, in the same coordinates, what the screen shows there without handles; it is drawn scaled 3x about `focus`, so it must not depend on the canvas's size. No allocation in `drawLoupe`; keep the scene lambda's own work to what the screen already draws. A seam handle on the join is an edge (`Vertical` for a seam between pictures side by side). `LoupePlacement.centre(...)` is the pure placement if a host needs the centre without drawing. Tests: the loupe's light line is pure white (`Loupe.LINE_LIGHT`) over a dark edge (`Loupe.LINE_DARK`), `loupe.lineWidthPx` and `lineEdgePx` give their widths.

### Version 1.5 (M15): the pastel style, for the app (T10)

```kotlin
class BenchRoles(val primary: Int, ..., val surfaceContainerHighest: Int, val backdrop: Int)   // 36 ARGB ints, one scheme
object BenchPalette { val Light; val Dark; val PastelLight; val PastelDark }                    // BenchRoles each
enum class ColourStyle { NEUTRAL, PASTEL; fun roles(dark: Boolean): BenchRoles }
fun benchColorScheme(style: ColourStyle, dark: Boolean): ColorScheme
val BenchPastelLightColors: ColorScheme; val BenchPastelDarkColors: ColorScheme
object BenchColors { val style: ColourStyle @Composable get }                                    // the enclosing theme's
@Composable fun PhotoBenchTheme(darkTheme: Boolean = isSystemInDarkTheme(), style: ColourStyle = BenchColors.style, content: @Composable () -> Unit)
// testing-ui
fun hostStyle(extras: HostExtras): ColourStyle                                                   // pb.style=pastel, else NEUTRAL
```

`BenchPalette.Light` and `.Dark` were objects of `const val`s and are now `BenchRoles` values with the same names and the same 36 numbers each: `BenchPalette.Dark.backdrop` reads as before. A `PhotoBenchTheme` with no `style` takes the enclosing theme's, so a screen that forces dark for one page (the gallery's viewer) keeps the user's choice; outside any theme it is neutral. `BenchColors.backdrop` is the chosen style's, and both styles have the same one. Storing the choice and offering it are T10's.

### Debug host of this task

`ui/common/src/androidTest/.../ui/common/DebugHostActivity.kt` (extends `testing`'s `HostActivity`), started with `node scripts/device.mjs host T13 --module ui/common --on phone --extra pb.scene=<scene> [--extra pb.theme=dark]`. Scenes: `viewport` (the test card in a `ZoomableViewport` with a demo overlay that claims drags starting inside a marked square and moves a marker; logs `PB_PROBE {zoom, contentToScreen, marker}`), `scaffold` (a card in `BenchScaffold` with a rail of five icons and pickers as controls), `pickers`, `icons` (every `BenchIcons` entry with its name), `formats` (sample lines), `theme` (surfaces, text and buttons of both schemes).

As built, also: `picker` ("Pick 1", "Pick many", "No limit" through `SystemPicturePicker`; logs `PB_PICKER result <which> n=<count>`, never a URI); the `viewport` scene takes `pb.immediate=true` (startImmediately), `pb.zoom=<z>` (start zoomed) and has a Turn button that flips the activity's requested orientation (a rotation without touching the emulator's settings); its probe line is `PB_PROBE {"zoom","centre","viewport","contentToScreen","marker"}` plus `PB_PROBE event down|start|end|tap|cancel`, and (since the follow-up) `PB_PROBE event release platform=<bool> consumed=<bool> sameTime=<bool>` for every release, read in the Initial pass by a watcher that consumes nothing. `testing-ui` has its own debug host (`... host T13 --module testing-ui`): `ToolTestHost` with a test crop tool over a generated card.

## 5. Plan of work

The viewport first: a finger drives it, and five screens depend on its rule.

**M1. The rules, pure, user-made cases first.** Goal: §2's rule exact before any Compose code. Work: `ViewportMath`, `ViewportGestureRules`, `ToolPointerRules`, `toolPlacement`, `pickRequestFor`. Proof: the JVM tests of §6 pass (`ViewportMathTest`, `ViewportGestureRulesTest`, `ToolPointerRulesTest`, `ToolPlacementTest`, `PickRequestTest`), each seen to fail once on a planted fault (a pinch that ignores consumed events; a claimed tap that also ends a drag).

**M2. The viewport and `toolPointerInput` in Compose.** Goal: the rules on a real screen. Work: `ViewportState` and its `Saver`; `ZoomableViewport` (one `pointerInput` with `awaitEachGesture` on the parent, reading `isConsumed` in the Main pass after the overlay has had the event, feeding `ViewportGestureRules`; the draw lambda reads `contentToScreen` so a gesture invalidates drawing, not composition); `Modifier.toolPointerInput` over `ToolPointerRules` (historical points from `PointerInputChange.historical`); the debug host's `viewport` scene. On the phone emulator, the user-made cases first, through `node scripts/device.mjs input --task T13` and screenshots in `.tmp/T13/m2/`: a tap on the marked square (marker unchanged, the tap logged); a 3 px drag on it (moves with no slop... only after slop unless `startImmediately`: the scene has both variants); a slow drag (`path` with 200 points over 4 s); a reversal mid-drag; a drag starting at the screen's left edge (does the back gesture take it? recorded); a drag from empty space at fit (nothing moves) and when zoomed (pans); a pinch (`InputInjector.pinch` through the device case, since `input` has one finger) past `maxZoom` and back; a claimed drag cut off by a second finger and resumed after all fingers are up; rotation with zoom 3 (zoom and centre kept: `recreate` through the host's button and `pb.orientation`). Proof: the device case `ViewportPinchTest.pinchZoomsAndOverlayKeepsOneFinger` passes; the screenshots opened and what they show written in Progress.

**M3. Theme, scaffold.** Goal: PL-1's shared layout and the look. Work: `PhotoBenchTheme`, the two schemes, `Theme.PhotoBench`, `BenchScaffold` with IME padding and insets, the `scaffold` and `theme` scenes. Proof: `ThemeContrastTest` and the device case `ScaffoldPlacementTest.underOnNarrowBesideOnWide` pass; screenshots of `scaffold` at phone portrait and landscape, light and dark, and on the tablet AVD in landscape if the orchestrator has it running (else the sized-box case stands in), opened and described.

**M4. Pickers, wording, icons, the Photo Picker adapter.** Goal: the rest of `ui/common`. Work: `ColourRow`, `SizePicker`, `Formats`, the icon set and `BenchIcons`, the shared strings, `SystemPicturePicker`. Proof: `FormatsTest` passes; the `pickers`, `icons` and `formats` scenes screenshotted and described (each icon recognisable at 24 dp; swatches ringed when selected; the size preview grows with the value). `SystemPicturePicker` is launched once by hand from a host scene `picker` (tap "Pick 1" and "Pick many": the system picker opens; cancelling returns an empty list, logged; after a rotation with the picker open, the result still reaches the scene); its real results are T10's IN-1 and IN-2 cases.

**M5. `testing-ui`.** Goal: a tool can be seen and tested alone. Work: `HostTheme`, `ToolTestHostState`, `rememberToolTestHostState` (a `ViewModel` keyed by `key`), `ToolTestHost`; in `testing-ui/src/androidTest` a tiny test tool (claims drags, proposes a crop moved by the drag, commits on release) and a minimal `BitmapImaging` that paints a `Preview` of a generated card (T04's real `Imaging` is not a dependency here). Proof: the device case `ToolTestHostTest.proposeCommitCancelUndoAndRecreate` passes.

**M6. Acceptance.** Every §6 item run; each device case seen to fail once on its planted fault; evidence in Progress.

**M7. Version 1.1 (DC-01): three icons.** Goal: the icons the 1.1 screens name, nothing else (this task owns icons only in 1.1). Work, in this order because T06 waits for the first two:
1. `BenchIcons.Circle` (an outline ring: the markup tool chip for ED-8) and `BenchIcons.CircleFilled` (a filled disc: the fill toggle). Same 24 dp grid, 2 dp round strokes, black, tinted by `Icon`; the ring has the radius of the Info icon's ring, the disc the same outer edge (fill plus the same 2 dp stroke), so the pair swaps without a visual jump.
2. `BenchIcons.ResetAll` (ED-9: back to the picture as opened, beside Undo and Redo). It must read differently from Undo, Redo and the existing `Reset` (the crop tool's "reset crop": a ring open at the left with an arrowhead at its upper-left end). Design: a counter-clockwise ring closing round on itself, gap at the top, arrowhead at the end pointing across the gap, and a filled dot at the centre (the "restore" idiom).
3. Each is a `res/drawable/pb_ic_*.xml`, a `val` in `BenchIcons` and a pair in `BenchIcons.all` (the icons scene lists `all`, so it shows them; no test lists the icons by hand: grep for `BenchIcons.all` and the names finds only that scene). The three drawables follow `gen-icons.mjs`' output format exactly; the generator in `.tmp/T13` (untracked) gets the three entries too.
Acceptance: `node scripts/check-task.mjs T13` exits 0; the three icons looked at once at 24 dp, light and dark, in the icons scene on `phone3`, next to Undo, Redo and Reset, and described below. No device case: the icons add no behaviour.

**M8. Version 1.1 fixes and polish** (`.tmp/RUN/v11-fix-common.md`, started 2026-12-18 09:25 local). The list, two polish items, no repairs:
1. **P: `ResetAll` reads heavy at 24 dp** (the arrowhead is too big for the set; stranger-2's wave). Redraw `pb_ic_reset_all.xml` to the weight of Undo and Redo, keeping it clearly different from Undo (and from Reset). Method: look at it in the editor's top bar at 24 dp on the device first (before), draw the new one by hand, and look again (after). Only this one file is written for the icon: the untracked generator `.tmp/T13/gen-icons.mjs` is NOT run (incident I-07, Surprises 2026-12-18); its `reset_all` entry gets the same new path afterwards so a later run cannot undo it.
2. **P [2.11]: the colour swatches' labels** read "Colour 3 of 8" and nothing says which colour. The label is made in `ColourRow` (`Pickers.kt`) from the shared string `pb_colour_swatch`, so it is this plan's. Give each swatch its colour's name: "Red, 3 of 8", "Red, 3 of 8, selected". Names for `MarkPalette` and `BackgroundPalette`; a colour with no name keeps "Colour". The names are string resources of `ui/common`; no signature changes.
Acceptance: `node scripts/check-task.mjs T13` exits 0; a JVM case that fails on a swatch's label without its name and passes with it; the icon looked at before and after in the editor's top bar at 24 dp (phone3, light and dark).

**M9. Version 1.2 (DC-02): the Preview page, the zoom maths, the loupe, three icons** (`.tmp/RUN/v12-common.md`, `.tmp/RUN/v12-wave2.md` "T13"; `architecture.md` §12.1 "Preview" and "Magnifier", ED-10, ED-11). Emulator role `phone2`. Siblings at the same time: T04 (the real region renderer), T07 (cut then confirm). This task builds and tests against `testing`'s `FakeImaging` (the contract's default `renderRegion`), never against `imaging`. Hosts later: T05 (the editor's Preview button, the loupe in the crop tool), T07 part 2 (the join's Preview button, the loupe on its trim handles).

Work, in `ui/common/src/**` (and nothing in `testing-ui` unless a host needs it):
1. **Zoom maths** (`PreviewZoom.kt`, pure): `data class ZoomView(scale, centre)` (screen px per content unit; the content point at the viewport's centre) and `class PreviewZoom(content, viewport, actualScale = 1.0, maxActual = 4.0)`: `fitScale` (whole content inside the viewport, no margin), `maxScale = max(fitScale, maxActual * actualScale)` (four screen px per saved px; if fit is already beyond that, fit), `fit()`, `clamp(v)` (scale in fit..max; per axis centred when the content is no larger than the viewport there, else no backdrop beyond either edge), `zoomAbout(v, factor, focus)` (the content point under focus stays under it as far as the clamp allows), `panBy(v, dx, dy)`, `doubleTap(v, at)` (above fit -> fit; at fit -> 100% at the tapped point, the point kept under the finger; when fit is already 100% or more, to the maximum instead), `contentToScreen(v)`, `regionFor(v)` (the visible part of the content snapped outward to the saved picture's pixel grid, and the region scale min(v.scale, actualScale)). `class DoubleTapRule(slopPx, doubleTapSlopPx, timeoutMs)`: pure double-tap detection over down/move/up with times. JVM: `PreviewZoomTest`.
2. **The preview page** (`PreviewPage.kt`): `@Composable fun PreviewPage(doc, imaging, preview: Preview? = null, contentDescription: String? = null, onClose: () -> Unit)`, full screen in a `Dialog` (so it covers whatever screen hosts it, Back is `onClose`, and the screen under it is out of TalkBack's reach). `actualScale` from `imaging.plan(doc)` (the saved size over `outputPixelSize`, so a capped join's 4x is four screen px per saved px). Draws black, then `imaging.paint(OUTPUT)` of the preview under the zoom, then the region; after the view has not changed for `PreviewDefaults.SETTLE_MS` (120) it asks `imaging.renderRegion(doc, OUTPUT, regionFor(view))` (collectLatest: a newer view cancels an older request), swaps the result in and releases the old one; draws it unfiltered when the view's scale is past the saved picture's own (pixels as squares). Gestures: `ViewportGestureRules` (two fingers zoom and pan, one finger pans when zoomed) plus `DoubleTapRule`; a system cancel resets both. A close button (48 dp, top end corner inside the safe-drawing insets, white glyph on a dark translucent disc so it reads on any picture, labelled "Close preview"); the picture has a content description. System bars hidden on the page's window and the activity's while open, shown again on leaving composition. A change of the viewport's size (rotation) or of the document goes back to fit. Nothing saveable: the host keeps "open" in its view model (not in saved state), so a rotation reopens it at fit and process death forgets it. The page loads its own preview (`loadPreview(doc.source, max(Limits.PREVIEW_LONG_SIDE, window long side))`) when none is given and releases it on leaving; a given one is the caller's. An internal `PreviewDebug` lets this module's androidTest read the view.
3. **The loupe**: `LoupePlacement.centre(width, height, finger, insets, diameterPx, offsetPx): Offset` (pure: the centre `offsetPx` from the finger on the up-left diagonal; to the right of the finger when the loupe would pass the left inset, below it when it would pass the top inset; then clamped fully inside the area; centred on an axis the area is too small for). `Loupe` (`rememberLoupe(diameter = 120.dp, magnification = 3f, offset = 90.dp)`: pre-allocated path and paints) and `DrawScope.drawLoupe(loupe, finger, focus, line, insets, scene, detail): Offset` (clip to the circle, the backdrop, the scene and the detail scaled by the magnification about the focus so the focus lands at the centre, then the line or lines through the centre, light on a dark edge, then a ring; no allocation per frame; returns the centre). `LoupeLine` = `Horizontal`, `Vertical`, `Corner(towardX, towardY)`. `LoupeDetail` (`rememberLoupeDetail(imaging)`): an optional sharper copy around the focus through `renderRegion`, at most every `LoupeDefaults.DETAIL_REFRESH_MS` (100), the newest request wins, released on `clear()` and on leaving; skipped when the host's own copy is already sharp enough. JVM: `LoupePlacementTest`.
4. **Icons**: `BenchIcons.Preview` (new `pb_ic_preview.xml`, an eye at the set's weight); accept and drop are the existing `Check` and `Close`, named again as `BenchIcons.Accept` and `BenchIcons.Drop` so the join's cut controls say what they mean; monochrome (tinted by `Icon`, so nothing rests on red and green) and labelled by shared strings `pb_preview`, `pb_close_preview`, `pb_preview_picture`, `pb_apply_cut`, `pb_cancel_cut`.
5. **Debug host scenes** (ui/common's androidTest): `preview` (`pb.doc=edited|checker`, `pb.open=true`: a Preview button and the page over `FakeImaging`) and `loupe` (a card whose columns are numbered by colour in a viewport, a vertical and a horizontal crop line; dragging a line or their crossing shows the loupe while the finger is down; `PB_PROBE loupe ...` lines).

Decisions now (starting values, may move with a Decision log entry): settle 120 ms; 4x of the saved picture; loupe 120 dp, 3x, centre 90 dp from the finger on the 45 degree up-left diagonal; detail refresh 100 ms; the page is a Dialog; the loupe is drawn by the host inside its own canvas (so "the window" for placement is that canvas, with the insets of whatever covers it).

Acceptance (M9):
- `node scripts/check-task.mjs T13` exits 0 with the new JVM cases: `PreviewZoomTest` (fit both ways; the 4x limit and fit beyond it; the focal point kept under the fingers; pan clamped, centred when smaller; double-tap to 100% at the point and back to fit, and to the maximum when fit is 100% or more; rotation back at fit; the region request snapped and capped; `DoubleTapRule`: two quick taps, too slow, too far, a drag, a second finger) and `LoupePlacementTest` (default up-left; the left edge -> right; the top inset -> below; the top-left corner; the right and bottom edges clamped; landscape with a side inset; always inside).
- `node scripts/check-task.mjs T13 --device --on phone2` exits 0 with two new device cases, each seen to fail once on its planted fault (§12.3: "a preview that draws the source instead of the output", "a loupe line off by its own width from the edge"):
  - `PreviewPageTest.fitAgreesWithOutputSquaresAt4xBackCloses`: an edited picture (a turn and a crop) at fit agrees with the output painted and reduced to the screen; the system bars hidden while open; a region was asked for the visible rectangle at the capped scale; on a 1 px checker, double-tap goes to 100% and again back to fit, a pinch stops at 4x and the screen shows each pixel as a 4 x 4 square; Back calls onClose, the page is gone, the bars come back.
  - `LoupeTest.heldDragShowsTheEdgeColumnAtTheCentre`: a held drag of the vertical line (down, moves, no lift): the loupe up and left of the finger, its centre line on the edge (the light line's centre at the loupe's centre; the columns either side of it are the card's columns either side of the edge, magnified 3x); after the lift it is gone.
- Screenshots on `phone2` (portrait and landscape, light and dark where the page has a theme), opened and described: the preview page at fit and at 4x, the close button over a light and a dark picture; the loupe held (down, moves, shot, up) away from the edges, near the left edge (right side) and near the top (below), and on a corner.
- Gestures tried on the page and the loupe: short, slow, reversed, from the edge.
- `node scripts/deps-check.mjs` passes; no build file changes.

**M10. Version 1.2 follow-up** (the coordinator's message after T05 and T07 wired M9; `phone2`). Three items:
1. **Loupe hitch (PF-3, blocker).** T05's `Pf3EditorBench.cropHandleDrag`: max frame 300 to 350 ms with the loupe (61 ms without; v1.1 48 ms), median and p95 unchanged, so one long frame, probably the first. Work: a bench in ui/common's androidTest (`LoupeHitchBench`, run with `device.mjs instrument --class`, one cold process per variant, the shader cache cleared first) that drags the loupe scene's line for 1 s and reads every frame's `FrameMetrics.TOTAL_DURATION`, with variants that draw only parts of the loupe (clip, scene under the clip, lines, ring) to find which draw costs the long frame; then the fix in `Loupe.kt` (and `rememberLoupe`), measured before and after. Acceptance: no frame of a loupe drag more than about 50 ms over the same drag without a loupe, on the emulator; the bench's case seen to fail on the old code.
2. **Preview Back.** One back gesture closes the page with the bars hidden. Check the behaviour set (`BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE` against the default) on the emulator with an edge swipe; if the platform does not allow it, record what was tried.
3. **`ColourRow(enabled = true)`**, a new parameter before the lambda-free tail (callers compile unchanged): disabled swatches are not clickable, say "disabled" to accessibility (semantics `disabled()`), and are drawn at 38% (Material's disabled alpha). `ColourLabelTest` extended: fails first on the code without the parameter's semantics.
Acceptance: `node scripts/check-task.mjs T13 --device --on phone2` exits 0; lease released.

**M11. Version 1.2 review repairs** (`.tmp/RUN/v12-repair-common.md`; triage-7 findings 3, 4, 5, 7, 8 and T13's part of 13; `phone2`; at most 60 min). Each finding reproduced first as a test that fails on the code as it is, then fixed:
- **3 (ED-10, ED-7).** The sharp region replaces the base where it covers it (no second composite of translucent pixels): a new public `RegionPainter.draw(canvas, region, frameToCanvas, filter, backdropArgb)` fills the region's rectangle with the opaque backdrop, then draws the region, under the same map; `PreviewPage` uses it, and `LoupeDetail.draw(scope, frameToScreen)` (same signature, so hosts compile unchanged) does the same with the backdrop of the loupe last given to `request`. Device: a translucent picture in Preview reads 50% white over black, not 75%.
- **4.** Per-axis saved-pixel grid: `PreviewZoom(..., actualX, actualY)` and `PreviewZoom.forSaved(content, viewport, saved)`; `regionFor` snaps x to 1/actualX and y to 1/actualY. JVM.
- **5 (ED-11).** `LoupeDetail`: the newest focus always ends with a matching region; a render that would not cover the newest focus is cancelled, and a result that does not cover it is dropped when the held one does (or a new request made). Device (gated fake renderer, no UI).
- **7.** One transform per pointer event: `PreviewGesture` (pure, extracted from `PreviewPage`) applies `ViewportGestureRules.moveAll`'s single `Pinch(from, to, factor)` through `PreviewZoom.pinch`. JVM.
- **8.** `snap` puts fit first and runs only after a gesture that pinched; a tap or a double-tap is never snapped. JVM.
- **13 (T13's part).** `LoupeTest` with a detail picture unlike the base (translucent blue over the card): fails when `LoupeDetail.draw` is a no-op, and when it composites over the base.
Acceptance: the new JVM and device cases fail first, then pass; `node scripts/check-task.mjs T13 --device --on phone2` exits 0; lease released.

**M12. LoupeDetail: the newest focus's region sometimes never shown (held fix)** (the coordinator's message: T05's device case `LoupeDetailTest#detailReachesTheLoupeOnceOverTranslucentPixels` failed 4 of 12 runs on `phone2`, no sharp copy 10 s after the finger stopped, no "detail failed" line). Work: find the cause with temporary logging in `LoupeDetail` over T05's case, run read-only; a JVM test with a gated fake renderer that fails on the code as it is; the fix in `Loupe.kt`; the logging removed; T05's case 10 or more times on `phone2` with no failure. First held (the review count used up); then approved by the operator as one more repair round (DC-03): it ships once it passes, one confirmation request reads this diff.

**M13. Version 1.3 (DC-04): the Home icon** (`.tmp/RUN/v13-common.md`; `architecture.md` §13.1 "Home", ED-13; emulator role `phone4`). Hosts later: T05 (the editor's top bar) and T07 (the join's), a Home button right of Reset.
Work: `BenchIcons.Home` (new `res/drawable/pb_ic_home.xml`, a house outline: a roof chevron, walls and a small door, on the 24 grid with 2 dp round strokes, black, tinted by `Icon`, written by hand, not through the untracked generator, I-07), its pair at the end of `BenchIcons.all`; the string `pb_home` ("Home") next to `pb_reset`. In the debug host's icons scene the rebuilt editor top-bar row gets Home after ResetAll, so it is seen where T05 puts it. Nothing else in `ui/common`; nothing in `testing-ui`.
Decisions: names fixed by the brief (`BenchIcons.Home`, `R.string.pb_home`). Weight aimed near the set's (Undo 92 dp squared of stroke area, Reset 97, ResetAll 98, by `.tmp/T13/m8/proto.py`'s method). No device or JVM case: an icon adds no behaviour and no test lists the icons by hand (only the icons scene reads `all`).
Acceptance: `node scripts/check-task.mjs T13` exits 0; the icon looked at on `phone4` in the icons scene at 24 dp, light and dark, in portrait and landscape, beside Back, Undo, Redo and ResetAll, and described in Progress.

### Version 1.6 (DC-07), M18: icons and the Solid colour row, for the blur tool (T15)

Written by the orchestrator with design 6 (`architecture.md` §15.2). In `ui/common`, drawn like the
others in the hand-drawn set (D-24; no icon library, A5): `BenchIcons.Blur` (the tool), and the kind
icons Oval, Square, Bar and Star (Freehand and Circle exist). `CoverPalette`: black first, then
white, mid grey and the six colours of `MarkPalette`, every one opaque, each with a name
`colourNameRes` can give (TalkBack reads it). Draw the icons by editing the vector files by hand:
do not run an icon generator over the folder (incident I-07). Proof: `node scripts/check-task.mjs
T13`; the five icons shown in the module's debug host at light and dark, neutral and pastel, the
screenshot opened and described; `ColourRow` with `CoverPalette` shows black selected first.

**M18 detail (executor, written before code, 2026-12-23).**

- Five new files by hand in `ui/common/src/main/res/drawable/`, no existing one touched: `pb_ic_blur.xml`
  (a disc dissolving into dots: the left half solid, the right half dots that shrink outward),
  `pb_ic_oval.xml` (ellipse 19 x 12), `pb_ic_square.xml` (16 x 16, corners as `LayoutGrid`'s), `pb_ic_bar.xml`
  (18 x 6), `pb_ic_star.xml` (five points, first straight up, inner radius 0.5 as `Limits.COVER_STAR_INNER_RADIUS`).
  2 dp strokes, round caps and joins, 24 viewport.
- `Icons.kt`: `BenchIcons.Blur`, `Oval`, `Square`, `Bar`, `Star`, and their pairs at the end of `all`.
- `Pickers.kt`: `CoverPalette` = black, white, mid grey, then `MarkPalette.drop(2)`. All have names already
  (`colourNameRes`), so no new string.
- Debug host: a `blur` scene (the tool row, the kind row, `ColourRow(CoverPalette)` with black selected) and
  `pb.style=pastel` for this module's host. JVM case for the palette (order, opaque, distinct, named).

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

- [x] M1 The rules, pure, user-made cases first (2026-12-17). `PointerRules.kt` (`ViewportGestureRules`, `ToolPointerRules`), `ViewportMath.kt`, `Placement.kt` (`toolPlacement`, `BenchTags`), `PickRequest.kt`; also `Formats.kt` (pure, M4) early. `check-task T13`: `ui/common: JVM 38/38 passed`, `CHECK PASS T13`. Planted faults, both at once: the viewport's pinch skipping consumed moves (`Mode.PINCH -> if (consumed) emptyList()`), and a claimed tap also sending End: `JVM FAIL ...ToolPointerRulesTest#tapBeforeSlopDeliveredClaimedOrNot`, `#claimedTapDoesNotEndADrag`, `ViewportGestureRulesTest#twoFingersZoomEvenIfFirstWasConsumed`, `JVM 35/38`; both undone, 38/38 again.
- [x] M2 The viewport and `toolPointerInput` in Compose (2026-12-17). Built `Viewport.kt` (`ViewportState`, `Saver`, `rememberViewportState`, `ZoomableViewport`), `ToolPointerInput.kt`, the debug host's `viewport` scene (`pb.immediate`, `pb.zoom`, a Turn button that flips `requestedOrientation`). Tried on the phone emulator (`device.mjs input --task T13`, logs `PB_PROBE`, screenshots `.tmp/T13/m2/`):
  - `fit.png`: the card fitted width-wise with 24 dp margins (`contentToScreen` scale 0.795, tx 63), centred; marker and its square left of the arrow. Light backdrop E4E4E4 round it.
  - tap on the square: `down 420,1068 claimed=true`, `tap 420,1068`, marker unchanged. A 3 px swipe: `tap 423,1068` (under slop, no drag).
  - drag 200 x 132 px from the square: marker 450,400 -> 703,567 content px (the drag over 0.795), `end`; picture unchanged. Slow 200-point path (16 s: `input motionevent` is slow): `start`, 187 probe lines, marker followed, `end`. Reversal (40 points out, 40 back): marker x rose to 728 then fell back step by step.
  - drag from empty space at fit: `down ... claimed=false`, no zoom or pan line. Zoomed 3 (`zoom3.png`): an empty-space swipe of -300 px panned (`tx -891 -> -1185.75`, y unchanged because the card fits vertically at 3); swiped back to -895.5.
  - from the left screen edge, on the claim square, zoomed: the system back gesture took it and finished the activity (`after-edge.png` shows the launcher). The app saw a down then a release at the last position, so the first adapter reported `tap 19,1068`. Fixed (see §9): now `cancel`. A swipe from the edge on empty space delivered nothing at all.
  - Turn with zoom 3 after a pan (`before-turn.png` -> `turned.png`): `zoom 3.0000`, `centre [723.3,400.0]`, viewport `2400x817`; the same content point at the centre.
  - `pb.immediate=true`, a 3 px swipe on the square: `start 420,1068`, `cancel`, `tap 423,1068` (no `end`). Mid-drag (`input motionevent DOWN`, two MOVEs, shot, UP; `mid-drag.png`): the marker and its square under the finger at 620,1468 while it is still down; `end` on release.
  - `viewport-dark-landscape-zoom2.png`: dark backdrop 0C0C0C beside the card; at zoom 2 in landscape the card is centred across (it still fits the width) and free up and down.
  - Device case `ViewportPinchTest.pinchZoomsAndOverlayKeepsOneFinger`: `T13 pinch zoom=2.509 expected=2.500`, `T13 cut-off drag zoom 2.509 -> 5.674 marker (450.0,501.7) -> (450.0,501.7)`, passed. Two test-side corrections on the way (not repairs of product behaviour): case (d) first started at x=41, inside the back-gesture edge, and the system took it (zoom unchanged); (c) now pans right and (d) asserts it starts at least 120 px from the edges. Planted fault (the viewport adapter skipping every change the overlay consumed, `if (c.isConsumed) continue`): `AssertionError: pinch zoom 1.0 is not within 10% of 2.5`, `device 0/1`; undone, passed again. (The same fault in the pure rules is caught first by the JVM test, which stops check-task before the device; so it was planted in the adapter.)
- [x] M3 Theme, scaffold (2026-12-17). `Theme.kt` (`BenchPalette`, `BenchLightColors`, `BenchDarkColors`, `BenchColors`, `PhotoBenchTheme`, `argbColor`), `res/values{,-night}/themes.xml`, `Layout.kt` (`BenchScaffold`). `ThemeContrastTest` (every on-pair, each container under `onSurface`, `onSurfaceVariant` and `primary`, at least 4.5:1; surfaces within 12 per channel of grey) passes: `JVM 40/40`. Device case `ScaffoldPlacementTest.underOnNarrowBesideOnWide` (boxes drawn scaled by a graphics layer so 1280 x 800 dp fits the phone): `411x914 ... under=true`, `914x411 ... beside=true`, `599x400 ... under=true`, `1280x800 ... beside=true`, card colour at each picture centre; passed. Planted fault (placement from `LocalConfiguration`'s screen size): `914x411: the controls are not beside the picture`, `device 0/1`; undone, passed. First run of the case failed on the unchanged product (`FFFAFAFA` at the picture centre: the screenshot came before the frame reached the screen); a 500 ms wait before the capture fixed the check. Screenshots `.tmp/T13/m3/`: `scaffold-light-portrait.png` (top bar, card, rail of five tools with Markup selected on secondaryContainer, colours, size picker; first version wrapped the eighth colour onto a line of its own and showed white status-bar icons on the light background: both fixed, `scaffold-light-portrait-2.png` has one line of eight and dark status icons), `scaffold-light-landscape.png` (tools in a 360 dp side panel to the right, the rail as a row at its top, the controls scroll), `scaffold-dark-portrait.png` and `.tmp/T13/m4/scaffold-dark-landscape.png` (dark surfaces 1C1C1C/1A1A1A, backdrop 0C0C0C, eight colours on one line in the panel). The tablet AVD was not running; the sized boxes stand in.
- [x] M4 Pickers, wording, icons, the Photo Picker adapter (2026-12-17). `Pickers.kt` (`MarkPalette`, `BackgroundPalette`, `ColourRow`, `SizePreview`, `SizePicker`), `Formats.kt`, 34 icons `res/drawable/pb_ic_*.xml` written by `.tmp/T13/gen-icons.mjs` (paths drawn on a 24 grid for this module), `Icons.kt` (`BenchIcons`), `res/values/strings.xml`, `SystemPicturePicker.kt`. `FormatsTest` and `PickRequestTest` pass (in the 40). Screenshots `.tmp/T13/m4/`: `icons-light.png`, `icons-dark.png` (all 34 at 24 dp, tinted onSurface; each reads as what it names; the weakest are FlipVertical, whose two slanted triangles look busy at this size, and Replace, a picture with a small turning arrow), `pickers-light.png`, `pickers-dark.png` (selected swatches ringed and checked, white and black discs outlined; background palette wraps 7 + 4), `pickers-large.png` (after the 16 and 72 presets: the stroke and the "Aa" preview grow with the value; the letter box was then widened with the size), `formats-light.png`, `formats-dark.png` ("999 bytes", "1.00 KB", "500 KB", "1.94 MB", "12.3 MB", "1,941,233 bytes", "8,160 x 6,120 (50 MP)", "4,000 x 3,000 (12 MP)", "600 x 500 (0.3 MP)", the join notice "... 24,480 x 12,240 (300 MP). It will be saved at 11,313 x 5,656 to stay under the 64 MP limit."), `theme-light.png`, `theme-dark.png` (neutral greys, no purple anywhere but the host's own Recreate button). Picker by hand (`picker-scene.png`, `picker-open-1.png`, `picker-open-many.png`): "System maximum: 100"; Pick 1 and Pick many each opened the system Photo Picker (the emulator's library is empty: "No photos yet"); Back returned `PB_PICKER result one n=0`, `result many n=0`.
- [x] M5 `testing-ui` (2026-12-17). `ToolTestHost.kt` (`HostTheme`, `ToolTestTags`, `ToolTestHostState`, `rememberToolTestHostState`, `ToolTestHost`), `MultiTouch.kt`; androidTest: `TestTools.kt` (`BitmapPreview`, `BitmapImaging`, `TestCropTool`), its own `DebugHostActivity`, `ToolTestHostTest`. Device case `ToolTestHostTest.proposeCommitCancelUndoAndRecreate`: `T13 tool host drag: proposals=32 commits=1 history=2 whileDragging=1`, dot moved by the drag, a cut-off drag committed nothing, a tap added no entry, Undo through its button (found by resource id, so `testTagsAsResourceId` works) restored the initial document, `recreate()` kept the history and a proposal; passed first time. Planted fault (commit pushes even when equal): `an unchanged commit added a history entry expected:<2> but was:<3>`; undone, passed. Screenshots `.tmp/T13/m5/host-light-portrait.png` (Undo and Redo greyed, the cropped card in the OUTPUT frame, the tool's line in the controls), `host-dark-landscape.png` (controls in the side panel).
- [x] M6 Acceptance (2026-12-17). `node scripts/check-task.mjs T13 --device`: `ui/common: JVM 40/40 passed`, `ui/common: device 2/2 passed`, `testing-ui: device 1/1 passed`, `CHECK PASS T13`, 33 s in all (the three device cases under the 60 s starting value). `node scripts/deps-check.mjs`: `OK: 15 modules follow R1 to R8`. No `PLANTED` line left in either module (grep). Lease released.

Failed repairs: none (to product behaviour). Check-side corrections: three (the scaffold case's capture timing, the pinch case's edge distance, its second-finger span).

- [x] Follow-up (2026-12-17, after T05, T06 and T07 built on this module). Two findings in `toolPointerInput`:
  - **A drag ends where the finger lifted.** T05 saw the last `onDrag` 3 px past a fast lift (Android resamples moves to the frame time; the release is not resampled), so a crop committed 7 source px off in 4 of 9 runs. `ToolPointerRules.up` now sends `Drag(release, release's historical)` then `End` when the release differs from the last position delivered; cancels send no move. JVM: `ToolPointerRulesTest.releaseEndsTheDragWhereTheFingerLifted` (move overshoots to 203, release at 200: the last position delivered is 200; same with startImmediately; a release at the last position sends only End; unclaimed sends nothing) and `cancelDeliversNoFinalMove`. Device: case (b) of `ViewportPinchTest` now injects its own drag (`TwoFingers.dragLiftingAt`: moves stop at +180 px, the release comes at +200) and asserts the marker moved by the release: `T13 lift drag marker dy=100.63 expected=100.63 (content px)`. Planted fault (the adapter dropping the release's Drag): `AssertionError: the drag did not end at the release position expected:<100.41> but was:<91.76>`, `ui/common: device 0/1`; undone.
  - **The system-cancel test no longer swallows real input.** Read again from the pinned `ui-android` 1.11.4 classes (`.tmp/T13/aar`, `javap -c -p`): `onCancelPointerInput` builds `new PointerEvent(List)` (no `InternalPointerEvent`, so `PointerEvent.getMotionEvent()` returns null), each change `PointerInputChange(id, old.uptime, old.position, pressed=false, old.pressure, previousUptime=old.uptime, previousPosition=old.position, previousPressed=old.pressed, isInitiallyConsumed=old.pressed, old.type, ...)`. Every event from the platform is built in `HitPathTracker`'s `Node` as `PointerEvent(changes, internalPointerEvent)`, whose `motionEvent` is the `MotionEvent`; `AndroidComposeView.sendMotionEvent` sets it to null only after `PointerInputEventProcessor.process` returns, and `awaitPointerEventScope` code runs synchronously inside the dispatch. `getMotionEvent()` is public (no `$ui` mangling, no opt-in annotation). New rule: a release, no platform event, consumed on arrival, same time and position as before. `toolPointerInput` uses `isSyntheticCancel(event)`. JVM: `SyntheticCancelTest` (5 cases: the cancel shape, a same-millisecond tap, a same-timestamp lift, the other shapes, and Compose's own `PointerInputChange`/`PointerEvent` built as `onCancelPointerInput` builds them). Planted fault (the old shape-only rule) together with the drag fault above: `JVM FAIL ...SyntheticCancelTest#sameTimestampLiftIsARelease`, `#sameMillisecondTapIsARelease`, `#composeObjectsInTheCancelShape`, `...ToolPointerRulesTest#releaseEndsTheDragWhereTheFingerLifted`, `ui/common: JVM 43/47`; undone, 47/47.
  - On the phone emulator, the debug host's `viewport` scene (`.tmp/T13/followup/`): `device.mjs input tap 420 1268` on the claim square, twice: `down 420,1068 claimed=true`, `release platform=true consumed=false sameTime=true`, `tap 420,1068` (before: read as a cancel, T06 §9, T07 §9). A 300 ms swipe from the square: `start`, `release platform=true consumed=false sameTime=false`, `end`, and the marker's last line is the release (`marker [701.6,651.6]` = 450 + 200 / 0.795; the move before it was 700.7). At zoom 3, a swipe from x=5 over the claim square: `down 5,1068 claimed=true`, `start 5,1068`, `cancel`, `release platform=false consumed=true sameTime=true`; the back gesture finished the activity (`after-edge.png`: the launcher). No `tap`, no `end`.
  - `node scripts/check-task.mjs T13 --device --on phone`: `ui/common: JVM 47/47 passed`, `ui/common: device 2/2 passed`, `testing-ui: device 1/1 passed`, `CHECK PASS T13`, 57 s.
  - Callers' device suites, run read-only after the change: `check-task T05 --device --on phone`: `feature/editor: JVM 39/39 passed`, `device 8/8 passed`, `CHECK PASS T05` (127 s); `check-task T06 --device --on phone2`: `feature/markup: JVM 43/43 passed`, `device 4/4 passed`, `CHECK PASS T06` (70 s); `check-task T07 --device --on phone3`: `feature/join: JVM 31/31 passed`, `device 7/7 passed`, `CHECK PASS T07` (101 s). What the callers can now see: the editor's crop overlay and straighten dial get one more `dragTo`/`dialTo` at the lift before `endDrag`/`endTurn` (the crop commits at the release, T05's request); markup's `ix.drag` gets the release before `dragEnd` (a shape's end, a stroke's last point, a move's delta at the lift; a shape that the last move brings under its minimum length becomes a tap, as `dragEnd` already does); `input tap` now reaches tools as a tap (T06's `swipe x y x y 80` workaround still works). Join uses its own arbiter, already ending at the release (`End(at)`); its call `c.isSyntheticCancel()` compiles unchanged and now needs the release consumed on arrival, which nothing below it does, so its `input tap` works too: no change needed; `c.isSyntheticCancel(event)` would be the stronger form (one line in its own paths, its choice).
  - Failed repairs: none.

- [x] M7 Version 1.1 (DC-01): three icons (2026-12-18). `pb_ic_circle.xml` (ring r 9, the Info ring), `pb_ic_circle_filled.xml` (disc r 10: the ring's outer edge), `pb_ic_reset_all.xml` (counter-clockwise ring r 8 from upper-left round to upper-right, 300 degrees, `M8,5.07 A8,8 0 1 0 16,5.07`; an arrowhead of two 4-long arms at the end, `M17.04,8.93 L16,5.07 L19.86,4.03`; a dot r 2.2 at the centre). `BenchIcons.Circle`, `CircleFilled`, `ResetAll`, each with a KDoc line, and their pairs at the end of `BenchIcons.all` (37 icons now). `grep` of the tree for `BenchIcons.all`, `"Clean"` and `pb_ic_clean` finds no test that lists the icons by hand: only the icons scene reads `all`. `node scripts/check-task.mjs T13` after the change: `ui/common: JVM 47/47 passed`, `testing-ui: JVM 0/0` (no JVM tests, as before), `CHECK PASS T13`, 8 s. The first two were on disk and compiling within about 15 minutes of the brief (T06's wait). Looked at once, on `phone3`, icons scene (`node scripts/device.mjs host T13 --module ui/common --on phone3 --extra pb.scene=icons [--extra pb.theme=dark]`, then `shot`; `.tmp/T13/m7/icons-light.png`, `icons-dark.png`, and `zoom-light.png`, `zoom-dark.png`, which cut Undo, Redo, Reset, ResetAll, Info, Circle, CircleFilled out at 3x): at 24 dp the Circle is a clean ring the size of Info's; CircleFilled a solid disc of the same footprint (they swap without a jump); ResetAll reads as a counter-clockwise "restore" ring with a dot in it, the head at the upper right pointing across the gap at the top; beside Undo (a hooked arrow pointing left), Redo (its mirror) and Reset (a ring open at the left, head at its upper left, no dot) it is told apart by the dot and the position of the gap. In the dark scheme the same shapes tint to the light on-surface grey. What was weaker: the ResetAll's arrowhead is small and its inner arm sits close against the ring's last stretch, so the head reads a little heavy at 24 dp; a stranger may take the icon for "refresh" before "reset" (the dot is what says "back to a stored state"), and its tooltip or label (the feature's `contentDescription`) carries the rest. Not drawn at 48 dp or on a real screen (the emulator's 1080 x 2400 at 2.75 density stands in). Lease released.

- [x] M8 Version 1.1 fixes and polish (2026-12-18; started 09:25 local, finished 09:37, about 12 minutes of the 75; `phone3`, task T13). Files written: `ui/common/src/main/res/drawable/pb_ic_reset_all.xml`, `ui/common/src/main/res/values/strings.xml`, `ui/common/src/main/kotlin/.../ui/common/Pickers.kt`, `ui/common/src/androidTest/kotlin/.../ui/common/OtherScenes.kt` (the icons scene), new `ui/common/src/androidTest/kotlin/.../ui/common/ColourLabelTest.kt`, this plan; and, untracked, `.tmp/T13/gen-icons.mjs` (its `reset_all` entry only; the generator was not run), `.tmp/T13/m8/*` (shots and the prototype renderer). `git status` over `ui/common`, `testing-ui` and this plan lists exactly those tracked files, no other drawable.
  - **P: ResetAll weight.** Before (`.tmp/T13/m8/before-light.png`, `before-light-zoom.png`): the icons scene now has a row that rebuilds the editor's top bar (52 dp row, 48 dp `IconButton`s, default 24 dp `Icon`s: Back, Undo, Redo, ResetAll, as `EditorScreen`'s `TopBar` builds it; the editor's own screen was not hosted, because its debug host installs under T05's package on the shared emulator). At 24 dp the ResetAll read as a dark clump beside the two open arrows: the 4.4 dp dot, a ring of r 8 and a head whose inner arm ran back along the ring's last stretch. Measured on a prototype renderer that boxes the 24 grid down to 66 px (24 dp at the emulator's 2.75; `.tmp/T13/m8/proto.py`, which reproduced the device picture): stroke area in dp squared, Undo 92.4, Redo 92.5, Reset 96.8, old ResetAll 120.6 (30% over Undo). New: ring r 7.5 about (12, 11.75), 280 degrees (gap 80 degrees at the top, from upper left round to upper right), arrowhead of two 3.4 arms at 90 degrees, dot r 1.5: 98.1 (6% over Undo, level with Reset). After (`after-light.png`, `after-light-zoom.png`, `after-dark.png`, `after-dark-zoom.png`, all opened): a lighter ring with a clean open arrowhead at the upper right pointing across the gap and a small dot; it sits with Back, Undo and Redo at the same weight; told from Undo by the closed ring and the dot, from Reset (open at the left, head upper left, no dot) by the gap at the top and the dot. Dark scheme the same shape in light grey. The dark "before" was not shot (the old drawable was gone by then; the light one shows the fault). Not on a real screen.
  - **P [2.11]: swatch labels.** Made in `ui/common` (`ColourRow` in `Pickers.kt`), so this plan's. `colourNameRes(argb)` maps the eleven colours of `MarkPalette` and `BackgroundPalette` to string resources (White, Black, Grey, Paper white, Dark navy, Red, Orange, Yellow, Green, Blue, Pink); `pb_colour_swatch` is now "%1$s, %2$d of %3$d" (it had no user outside `ColourRow`: grep of the tree), a colour with no name says "Colour" (`pb_colour_unnamed`). Result: "Red, 3 of 8", "Red, 3 of 8, selected". No signature changed. New device case `ColourLabelTest.swatchesAreAnnouncedByColourName` (semantics tree: all 8 mark labels with "selected" on the third, all 11 background labels, an unnamed colour, names distinct). Seen to fail on the code as it was (before `Pickers.kt` changed): `T13 colour label mark 0: Colour 1 of 8`, `FAIL failure: ...ColourLabelTest#swatchesAreAnnouncedByColourName`, `ui/common: device 0/1`. After: the printed labels `... Dark navy, 5 of 11 ... Pink, 11 of 11`, passed.
  - `node scripts/check-task.mjs T13 --device --on phone3`: `ui/common: JVM 47/47 passed`, `testing-ui: JVM 0/0 passed`, `ui/common: device 3/3 passed`, `testing-ui: device 1/1 passed`, `CHECK PASS T13`, 45 s. Lease released.
  - Failed repairs: none. Incident (mine): I started a second copy of the label case while T05 held `phone3`, so it sat in the lease queue; I stopped it (the first run had already shown the failure). A run with `--class` of a `ui/common` test also makes `testing-ui`'s device run report 0/1 (the class does not exist there), so only the unfiltered run is a verdict.

- [x] M9 Version 1.2 (DC-02) (2026-12-18; milestone written before code; `phone2`, task T13; built and tested against `testing`'s `FakeImaging`, T04's renderer not used). Files: main `PreviewZoom.kt` (`ZoomView`, `PreviewZoom`, `DoubleTapRule`, `PreviewDefaults`), `PreviewPage.kt` (`PreviewPage`, `PreviewTags`, internal `PreviewDebug`), `LoupePlacement.kt` (`LoupeInsets`, `LoupePlacement`), `Loupe.kt` (`LoupeDefaults`, `LoupeLine`, `Loupe`, `rememberLoupe`, `DrawScope.drawLoupe`, `LoupeDetail`, `rememberLoupeDetail`), `res/drawable/pb_ic_preview.xml`, `Icons.kt` (`Preview`, `Accept`, `Drop`, three more in `all`), `strings.xml` (five strings); test `PreviewZoomTest` (9), `LoupePlacementTest` (7); androidTest `V12Scenes.kt` (scenes `preview`, `loupe`), `V12Input.kt`, `PreviewPageTest`, `LoupeTest`, `DebugHostActivity.kt` (two scenes). Nothing in `testing-ui`.
  - `node scripts/check-task.mjs T13 --device --on phone2`: `ui/common: JVM 63/63 passed`, `testing-ui: JVM 0/0 passed`, `ui/common: device 5/5 passed`, `testing-ui: device 1/1 passed`, `CHECK PASS T13`, 45 s. `deps-check`: `OK: 15 modules follow R1 to R8`; `plans-check --unowned`: OK. No `PLANTED` left (grep). Lease released (`no lease held`).
  - Device report lines: `T13 preview region call: OUTPUT RectD(left=0.0, top=0.0, right=600.0, bottom=950.0) scale=1.0 (fit 1.8)`; `T13 preview fit: 1080x1710 at (0,345), 4 of 204271 sampled px differ by more than 64`; `T13 preview 4x row 0..2: 248 runs, lengths [4], 0 grey px`; `T13 preview after rotation: open=true viewport=2400x1080 view=ZoomView(scale=0.54, ...)` (fit); `T13 loupe light line centre 371.0, loupe centre 371.3`; columns either side of the line and at 0.3 and 0.6 of the radius all the card's (`column 19, expected 19` ...).
  - **Planted faults** (copies in `.tmp/T13/m9/plant/`, restored, `sha256sum -c` OK each time): (1) the page painting and rendering `EditDoc.unedited(doc.source)` (the source instead of the output) and (2) the loupe's vertical line drawn `lineEdgePx` (its own width) right of the centre, together: `the preview at fit is not the output: 50842 of 204271 px differ`, `the loupe's line is not at its centre (the crop edge) expected:<369.88> but was:<380.0>`, `ui/common: device 3/5`, `CHECK FAIL T13`. (3) The region always drawn filtered: first passed (a filtered 4x draw thresholded at mid grey also gives runs of 4); the case now also counts greys: `row 0: 1000 px are grey: the pixels are drawn filtered, not as squares`, `device 0/1`; restored, `0 grey px`, passed.
  - One repair to behaviour: the pinch case first failed on the product (`the pinch did not stop at 4x: ZoomView(scale=3.98469...)`): touch resampling overshoots a pinch's last move, so a pinch held at the limit ended 0.4% below it and the squares were uneven. Added `PreviewZoom.snap` (within 2% of the maximum, 100% or fit at the last lift: exactly that) and its JVM case; passed after. Failed repairs: none.
  - **Seen on `phone2`** (`.tmp/T13/m9/`, all opened): `preview-edited-fit2.png` (the turned and cropped card, 600 x 950 at 1.8, centred with black above and below, no status or navigation bar, the close button top right: a dark translucent disc with a light rim and a white X); `preview-edited-fit.png` (the first open on this package: the system's "Viewing full screen ... Got it" notice over the top, dimming the screen); `preview-edited-landscape.png` (height-bound and centred across, the close button in the corner); `preview-checker-4x.png` and `-zoom.png` (crisp 4 x 4 squares, the close button legible over the checker); `preview-checker-4x-panned.png` (after a pan the new view is crisp again: runs of 4 in three rows); `preview-light-zoom-close.png` (the close button over a near-white picture: grey disc, white X, reads); `preview-after-back.png` (after Back: the scene, "closed 1 times", status and navigation bars back; the Preview, Drop and Accept icons at 24 dp in a row); `preview-scene-dark-crop.png` (the same icons in the dark scheme); `loupe-held.png` and `-zoom.png` (held drag: the loupe up and left of the finger, the light line with dark edges through its centre on the edge, columns magnified 3x, the ring); `loupe-after-lift.png` (gone); `loupe-left-top.png` (finger near the left edge: the loupe on the finger's right; finger near the top: below and right); `loupe-land-corner.png` (landscape, dark: a corner, two lines from the centre right and down; a small light tick past the corner, fixed by starting each line half its own width back); `loupe-reversed-crop.png`.
  - **Gestures tried.** Page (card at 100%): a 3 px swipe changes nothing; a slow 4.5 s path pans; out and back by the same path leaves the screen byte-identical to before; a swipe from x = 3 shows the system bars for a moment and leaves the page open (no back; immersive, transient bars), the back key closes it. Double-tap (instrumented): to 100%, back to fit, to 100% again. Loupe: a tap on the line shows nothing and changes nothing; a reversed held drag (out 116 px and back) keeps the loupe on the line and ends 2 px from the start; near the left edge and the top as above. Not tried: a pinch by hand (scripted only), anything on a real touch panel.
- [x] M10 Version 1.2 follow-up (2026-12-18; milestone written before code; `phone2`). Files: main `Loupe.kt` (drawing rewritten, `LoupeWarmUp`, `primeLoupe`), `PreviewPage.kt` (bar behaviour), `Pickers.kt` (`enabled`); androidTest `LoupeHitchBench.kt` (new), `V12Scenes.kt` (bench variants), `PreviewPageTest.kt` (edge-swipe Back, then the back key), `ColourLabelTest.kt` (a second case), `OtherScenes.kt` (a disabled row in the pickers scene), `LoupeTest.kt` (a cast).
  - **1. The loupe's long frame.** `LoupeHitchBench` (one 1 s held drag of the loupe scene's line in a fresh process, every frame's FrameMetrics; `device.mjs instrument --class ...LoupeHitchBench --arg pb.bench=<variant>`): no loupe max 23.6 ms; M9's loupe 303.4 ms (frame 1 `issue 207.2` ms: GPU programs compiled on first use); its parts alone: circular clipPath plus fill 122.8, clip plus scene 184.4 (three long frames), the stroked ring 55.5, the lines 23.2. A layer cut by a mask bitmap without a warm-up: 250.9. Cause: every kind of draw first made under the circular clip (and in the loupe's layer) needs a new GPU program, compiled on the RenderThread in that frame. Fix: the scene drawn into a layer (no circular clip), the corners cut by a mask bitmap (DST_OUT), the ring a bitmap; `rememberLoupe` has the loupe's draws and a common set of host draws (bitmaps with and without mip maps, FILTER and FILTER|AA, straight and turned, under no clip, a rectangle, a turned quadrilateral, a cut-out rectangle; translucent rectangles and paths) drawn once off screen by a HardwareRenderer into an ImageReader (one RenderThread and GPU context per process, so the programs are then compiled): `warm-up 278..395 ms` at the tool's opening. After: `real` max 21.9 to 29.1 ms (with LoupeDetail), an editor-like scene 22.3, a 2048 x 1536 mip-mapped preview drawn FILTER|AA 29.1, a detail decoded by BitmapRegionDecoder from a 12 MP JPEG 22.5, the drag 8 s after opening 34.6; without the warm-up 245.0. The asserting variants (`real`, `t05`, `t05prime`, `heavy`: max <= 80 ms) seen to fail on M9's Loupe.kt (`a loupe drag frame took 309.653178 ms (limit 80.0)`), then pass.
  - **T05's `Pf3EditorBench.cropHandleDrag`** (run read-only, `check-task T05 --device --phone-suite-dry-run --on phone2 --class ...#cropHandleDrag`): before 300 to 350 (T05's figure), after 250, 200, 150, 150, 125, 200 ms max (median 21, p95 34, unchanged). Not to v1.1's level. framestats polled during the run: the drag's first frame still has one RenderThread stall (`issue 69 ms`, `swap 47 ms`), the next two wait on it; the issue part is what an unwarmed program costs, so T05's scene draws something inside the loupe's layer that the common set does not cover (not identified from outside its code). For that `DrawScope.primeLoupe(loupe, scene)` (new): the host calls it in its draw while no finger is down; the first call draws the loupe over the host's own scene off screen. Verified here with the common warm-up switched off: an editor-like scene primed, max 29.9 ms; unprimed 239.5 (`primed 276 ms`). T05 must add one call to see it on its screen (its file): in `GeometryTool`'s overlay draw, when `loupeHandle == null`, `loupe?.let { primeLoupe(it, loupeScene) }`; T07 the same with its scene.
  - An experiment not kept: delaying LoupeDetail's first render 250 ms (T05 max 133, 133, 150, 150: no clear change).
  - **2. Preview Back.** `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE` -> `BEHAVIOR_DEFAULT`. `PreviewPageTest` (d) now closes the page with one injected edge swipe (x 1 -> 450 in 250 ms): failed on the old behaviour (`one back gesture did not close the page`), passes now; the bars are still hidden while open ((a) passes), the back key still closes it (added at the end of (b)).
  - **3. `ColourRow(enabled = true)`**, the last parameter: `selectable(enabled = ...)` (disabled to accessibility, no tap) and alpha 0.38. `ColourLabelTest.aDisabledRowIsDisabledAndPicksNothing` failed with the parameter present but unwired (`swatch 0 is not disabled to accessibility`), passes wired (`8 swatches disabled, a tap picked nothing`; enabled again, a tap picks). Seen: `.tmp/T13/m10/pickers-crop.png` (the disabled row faint, its selected swatch's ring and check faint too), `loupe-held-zoom.png` (the loupe looks as in M9: round, ring, line).
  - `node scripts/check-task.mjs T13 --device --on phone2`: `ui/common: JVM 63/63 passed`, `ui/common: device 6/7 passed` (the seventh is the bench, skipped without its argument), `testing-ui: device 1/1 passed`, `CHECK PASS T13`. Leases released. Failed repairs: none.
- [x] M11 Version 1.2 review repairs (2026-12-18; milestone written before code; `phone2`). Files: main `RegionPainter.kt` (new), `PreviewGesture.kt` (new, the page's pointer handling taken out of `PreviewPage` so a JVM test drives it), `PreviewPage.kt`, `PreviewZoom.kt`, `PointerRules.kt`, `Loupe.kt` (`LoupeDetail`), `Viewport.kt` (one `when` branch); test `PreviewGestureTest.kt` (new, 4), `PreviewZoomTest.kt` (+1); androidTest `LoupeTest.kt` (+2), `PreviewPageTest.kt` (+1), `V12Scenes.kt` (`translucent` doc, `blue50` detail). Each test first run on the code as it was (the gesture handling extracted unchanged first), then on the fix:
  - **3.** `PreviewPageTest.aTranslucentPictureIsCompositedOnce` (50% white, region shown): before `50% white reads luma 192`, after luma `[128, 128, 128]`. `LoupeTest.heldDragShowsTheDetailInPlaceOfTheBase` (detail blue at 50% over the opaque card): before `(65, 77, 192)` (blue over the card), after `(114,114,242)` against (114,114,241). Fix: `RegionPainter` fills the region's bitmap quad (same matrix composition as `RenderedRegion.draw`) with the opaque backdrop, then draws the region; Preview uses it over black, `LoupeDetail.draw` over the loupe's backdrop.
  - **13.** The same loupe case with `LoupeDetail.draw` planted as a no-op: `the loupe shows (130, 155, 128)` (the card), fails; restored, passes.
  - **4.** `PreviewZoomTest.aCappedPictureSnapsEachAxisToItsOwnSavedGrid` (18000x6000 capped to 13856x4618): before `left edge 17624.51 is not on the saved grid (13566.9583 saved px)`; after, every edge on its axis's grid. `PreviewZoom.forSaved` gives `actualX`, `actualY`; `regionFor` snaps each axis to its own; 100% and 4x stay on the smaller (as before).
  - **7.** `PreviewGestureTest.aSymmetricSpreadKeepsThePointBetweenTheFingers`: before `centre moved on screen expected 540 but was 640.0000029802321` (the reviewer's figure); `aPureTranslationAt4xKeepsTheZoom`: before `expected 4.0 but was 3.33`. Fix: `ViewportGestureRules.moveAll` (all moved pointers, then one `Action.Pinch(from, to, factor)`), applied once by `PreviewZoom.pinch`.
  - **8.** `aTapNeverZoomsAndDoubleTapReturnsToAnExactFit` (1102x800, fit 0.980): before `a single tap zoomed the picture ... was scale=1.0`; `aPinchEndingNearBothFitAnd100PercentEndsAtFit`: before `snap moved an exact fit`. Fix: `snap` tries fit first and leaves an exact target alone; `PreviewGesture` snaps only after a gesture that pinched.
  - **5.** `LoupeTest.reversingWhileARegionRendersEndsWithTheNewestFocusCovered` (no UI; a fake renderer whose second call waits on a gate): before, the held region was B `RectD(left=320.0, ...)`, not covering A; after, `RectD(left=100.0, ...)` (B cancelled). Fix: `LoupeDetail` keeps the newest need; a render that would not cover it is cancelled by a newer request; a finished one that misses it is dropped when the held one covers it, else followed by a request for it; one render at a time, at most one start per 100 ms.
  - Seen: `.tmp/T13/m11-translucent.png` (portrait, the 50% white picture at fit: one even mid grey over black, no brighter or darker line at its edges). Landscape not taken.
  - `node scripts/check-task.mjs T13 --device --on phone2`: `ui/common: JVM 68/68 passed`, `ui/common: device 9/10 passed` (the tenth the bench, skipped without its argument), `testing-ui: device 1/1 passed`, `CHECK PASS T13`, 61 s. Leases released. Failed repairs: none.
- [x] M12 LoupeDetail: no detail in 4 of 12 runs (2026-12-18; approved DC-03). **Not a race.** Temporary `PB_LOUPE` logging in `LoupeDetail` over T05's case on `phone2` (12 runs, 5 failed): in every run, failing or not, the last request's region was rendered, taken (`take madeCovers=true`) and drawn (`draw 431..724 released=false`), never released. What differed was the region's content: its middle row's green spanned `176..194`, `168..203`, `185..185` in failing runs and `159..211`, `141..229`, `150..220` in passing ones, and the failing runs' rectangles started at x `404.598`, `412.636`, `380.522` (fractions .52 to .64) against `.319`, `.824`, `.808` passing. Cause: the region was asked for at focus +- 2 reach, a fractional position, at scale 1, so the renderer resampled the picture between its pixels and T05's 1 px stripes came out flat grey near half a pixel. Fix (`Loupe.kt`, +14 -4): `detailRect` snaps the asked rectangle outward to the region's pixel grid (multiples of 1 / scale), used at both places `LoupeDetail` builds a request; nothing else changed. Test `DetailRectTest` (JVM, new) failed with the old formula (`edge 404.29799999999994 of RectD(...) is off the 1/1.0 grid`), passes. Logging removed (grep: no `DBG`). T05's `LoupeDetailTest#detailReachesTheLoupeOnceOverTranslucentPixels` on `phone2`: 12 of 12 passed (arrival 76 to 92 ms after the finger stopped). T07's `JoinCutTest` (the other user of `LoupeDetail`) on `phone2`: 2/2 passed. `node scripts/check-task.mjs T13 --device --on phone2`: `ui/common: JVM 69/69 passed`, `ui/common: device 9/10 passed` (the bench, skipped by design), `testing-ui: device 1/1 passed`, `CHECK PASS T13`. Leases released.

- [x] M13 Version 1.3 (DC-04): the Home icon (2026-12-18; milestone written before code; `phone4`, task T13). Files: new `ui/common/src/main/res/drawable/pb_ic_home.xml` (roof `M4.5,11.5 L12,5 L19.5,11.5`, walls `M7,10 V19 H17 V10`, door `M10.25,19 V15 H13.75 V19`; 2 dp round strokes, black, written by hand, generator not run); `Icons.kt` (`BenchIcons.Home` with KDoc, `"Home" to Home` at the end of `all`: 41 icons); `strings.xml` (`pb_home` = "Home", after `pb_reset`); androidTest `OtherScenes.kt` (the icons scene's rebuilt editor top-bar row now ends with Home). Nothing in `testing-ui`. Weight by `.tmp/T13/m8/proto.py`'s method (`.tmp/T13/m13/house.py`, untracked): Undo 92.4, Reset 96.8 dp squared; chosen house 118.2; without the door 99.3; door 2.5 wide 114.2 (its opening closed up at 24 dp).
  - `node scripts/check-task.mjs T13`: `ui/common: JVM 69/69 passed`, `testing-ui: JVM 0/0 passed`, `CHECK PASS T13`, 33 s. No device run: no device case changed or added, and none lists the icons.
  - Seen on `phone4` (`device.mjs host T13 --module ui/common --on phone4 --extra pb.scene=icons [--extra pb.theme=dark | --extra pb.orientation=landscape]`, then `shot`; `.tmp/T13/m13/icons-light.png`, `icons-dark.png`, `icons-light-landscape.png`, `zoom-light.png`, `zoom-dark.png`, all opened): in the top-bar row Back, Undo, Redo, ResetAll, Home at 24 dp in 48 dp buttons, the house a pitched roof with overhanging eaves, straight walls and a small door at the bottom centre; it reads as a house at once, a little more ink than its neighbours and a slightly narrower footprint (15 against Undo's 16 units), not heavy enough to stand out in the row. The door's opening is about 1.5 dp at this size, so it reads as a small door block rather than an outline. Dark scheme: the same shape in the light on-surface grey. Landscape: the same row and the grid's last line ends with Home; in portrait its grid label sits under the navigation handle (the scene does not scroll there), the landscape grid shows the icon. Lease released (`released phone4`).
  - Failed repairs: none.

- [x] **2026-12-19, M14, version 1.4 (DC-06):** two icons, drawn like the rest (24 dp, 2 px round strokes): `BenchIcons.Gallery` (a picture frame with a hill and a sun, for the home screen's "Open gallery") and `BenchIcons.Folder` (for the gallery's folder tiles and "Change folder"), added to `BenchIcons.all`. `check-task T13`: JVM 69/69. Looked at in the icons scene on the phone emulator (`.tmp/T13/icons-14.png`): 43 icons, the two new ones last, the same weight and size as their neighbours.

- [x] **2026-12-20, M15, version 1.5 (the operator's request: "a built in optional color theme ... a pair of light and dark themes that use pastels for the current design"; not a redesign):** `Theme.kt` (`BenchRoles`, the two pastel palettes, `ColourStyle`, `benchColorScheme`, `BenchColors.style`, the theme's `style` parameter before its content lambda), `ThemeContrastTest` (all four schemes; three more pairs: `inversePrimary` on `inverseSurface`, `primary` and `onSurfaceVariant` on `background`; new `pastelHasColourButNotBehindThePicture` and `rolesOfAStyle`), `testing-ui`'s `HostTheme` and `hostStyle` (`pb.style=pastel`). The colours were worked out with a scratch tool in OKLCH (`.tmp/T13/pastel/palette.mjs`, not tracked), which also checks the 39 contrast pairs: worst 5.17 in the light scheme, 5.51 in the dark one.
  - The neutral scheme is unchanged: a script compared the 36 roles of `Light` and of `Dark` in the new file with the file as it was, "identical" for both, and the pastel palettes with the tool's output, "identical" for both.
  - `node scripts/check-task.mjs T13`: `ui/common: JVM 71/71 passed`, `CHECK PASS T13`. Planted faults, both at once: the light pastel primary made pale (`9A8FD0`) and the dark pastel backdrop tinted (`0C0B14`): `JVM FAIL ...ThemeContrastTest#everyOnColourPairAtLeast4_5` and `#pastelHasColourButNotBehindThePicture`, `JVM 69/71`; restored (md5 equal).
  - Seen in the app's debug build on the phone emulator, with the Pastel choice made on its home (`.tmp/T13/pastel/shots/`, sheets opened; three generated pictures, no photo): home, the colours menu, help, the editor with no tool, Crop & turn, Markup, Resize, the save sheet, a three-picture join and Remove metadata, each in dark and in light, portrait; the home with its menu, Crop & turn and the join in landscape; the gallery's grid and a selection through T14's debug host (`pb.style=pastel`), dark and light. Light: off-white surfaces with a faint lavender cast, lavender home tiles, switches, slider thumbs, text buttons and the save sheet's Save; mint Save, chosen tool, chosen chips, the fine-step pills, slider tracks, folder tiles; the backdrop behind the picture the neutral grey. Dark: the same roles on near-black surfaces with a faint violet cast. Peach is nowhere: no screen uses a tertiary role.
  - One change after looking: in the first dark scheme the containers (lightness 0.38 to 0.40) read as a heavy forest green beside the lavender; raised to 0.45 and 0.46 with paler on-colours (6.2 to 6.7 to 1). Failed repairs: none.
  - The gate over the working tree, third run: `GATE PASS`, 14m55s, `JVM unit tests: 867/867 passed`, every module's device cases (app 24/24), both external checks. The first two runs failed, neither on a colour: the app's run reached its time limit (T10's plan, T00 D-T00-60), then one imaging case could not write a file on an emulator with 6% of its storage free (the run log, I-16).
  - Not done: the tablet, Android 10, a real phone, TalkBack, a cold start watched for a flash of the neutral window background (see the Decision log).
- [x] **2026-12-23, M18, version 1.6 (DC-07), 17:58 to 18:03.** Five vector files written by hand (`pb_ic_blur`, `_oval`,
  `_square`, `_bar`, `_star`; no generator, no existing icon touched); `BenchIcons.Blur`, `Oval`, `Square`, `Bar`,
  `Star` (46 icons in `all`); `CoverPalette` in `Pickers.kt`; a `blur` host scene and `pb.style=pastel` for this host;
  `CoverPaletteTest`. `node scripts/check-task.mjs T13`: `ui/common: JVM 72/72 passed`, `testing-ui: JVM 0/0`,
  `CHECK PASS T13`, 36 s. Looked at on `phone4` (`.tmp/T13/m18/blur-{light,dark}-{neutral,pastel}.png`,
  `blur-landscape.png` light neutral): each icon is distinct at 24 dp and the outlines match `Freehand` and `Circle`
  in weight; Blur (half disc and two columns of shrinking dots) reads beside Crop, Markup and Resize, and is visibly
  heavier than them because of the filled half; `ColourRow(CoverPalette)` shows black first, ringed and checked, nine
  in one line in both orientations, white and black visible in light and dark. The pastel shots differ from the
  neutral ones only faintly in this scene (background tint). Lease released. No failed repairs. No device case was
  added or run (no behaviour changed; `ColourRow` is untouched).

## 9. Surprises and discoveries

- 2026-12-18 (M10). **On the emulator a GPU program costs 50 to 200 ms the first time it is used**, in the frame that uses it (FrameMetrics' COMMAND_ISSUE), and the next frames wait for it. A circular clip makes a new program of every kind of draw under it. Every HardwareRenderer in a process shares the one RenderThread and GPU context, so drawing a RenderNode once into an ImageReader compiles programs for the screen. FrameMetrics' TOTAL_DURATION counts from the intended vsync, so frames queued behind a long one read long too. `dumpsys gfxinfo <pkg> framestats`, polled while another task's bench runs, gives per-frame phases without touching its code.
- 2026-12-18 (M10). With `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE` the first side-edge swipe only shows the bars; with `BEHAVIOR_DEFAULT` it goes back (API 36 emulator, gesture navigation).
- 2026-12-18 (M9). **The first time a package hides the system bars, Android shows "Viewing full screen ... Got it"** over the top 625 px and dims the rest, until tapped (seen on `phone2` for the test package). The app will show it once on the operator's phone. `PreviewPageTest` dismisses it through UI Automator when it is there, so the case also passes on an emulator that never saw it (the gate's `phone`).
- 2026-12-18 (M9). **A pinch held at a clamp ends below it**: touch resampling extrapolates the last move past the final position, so the last factor is below 1 (3.985x after a spread to 4x). `PreviewZoom.snap` fixes it at the lift. The editor's `ZoomableViewport` (8x) has the same effect, harmless there.
- 2026-12-18 (M9). **A filtered draw at exactly 4x passes a thresholded run-length test**: every screen pixel is still more than half its own texel. A check for "pixels as squares" must also count greys.
- 2026-12-18 (M9). **In immersive mode an edge swipe shows the bars for a moment and does not go back**; the back key (and the system's back gesture after the bars show) does. Recorded, not changed.
- 2026-12-18 (M9). **Not mine, for T00 (reported, not edited):** `renderRegionByPainting` builds the region inside `withContext(Dispatchers.Default)`; if the caller is cancelled just as the block returns, `withContext` throws and the bitmap it made is neither returned nor recycled (only the GC frees it). Rare (a newer view in the same few ms); T04's override should recycle on that path. Read in the code (`withContext`'s prompt cancellation), not seen.

- 2026-12-18 (M8). **The ResetAll's weight was measurable.** A box-filter renderer of the drawable's paths at the device's pixel size gave the stroke area per icon in a minute, and its picture matched the device's; it let three candidates be compared against Undo, Redo and Reset before any build. Kept in `.tmp/T13/m8/proto.py` (untracked). Incident I-07 did not repeat: `gen-icons.mjs` was not run; the one drawable was written directly and the generator's entry for it updated to match.

- 2026-12-18. **`.tmp/T13/gen-icons.mjs` was stale for three icons.** T11 redrew `pb_ic_flip_horizontal.xml`, `pb_ic_flip_vertical.xml` and `pb_ic_replace.xml` by hand, so the generator's entries for them no longer matched the drawables; running it to add the three new icons overwrote those three. Restored from the committed text (`git diff` over `ui/common` showed it; after the repair `git status` shows nothing modified there but `Icons.kt`), and the generator's entries for those three now hold the committed paths (the replace entry also says its comment line differs, so a rerun would change that one line). The generator is not tracked: anyone adding an icon later should write the XML by hand or check `git status` after a run.

- 2026-12-17. **A pointer the system takes arrives as a release.** Compose 1.11.4 turns ACTION_CANCEL (the back gesture taking an edge drag, seen on the emulator) into a synthetic event in which every pointer is up, at the same position and time as the event before (`SuspendingPointerInputModifierNodeImpl.onCancelPointerInput`, read with `javap` from the pinned `ui-android` AAR). A detector that does not check reports a tap or a drag end, so a tool would commit or place something when the user went back. `toolPointerInput` treats an up whose time and position equal the previous ones as a system cancel (`isSyntheticCancel`): `onCancel`, never `onTap` or `onDragEnd`. A feature's own `pointerInput` (T07's arbiter) needs the same check; `isSyntheticCancel` is public in `ui/common` for that.
  - **Follow-up, 2026-12-17: the first test was too wide.** "An up at the previous time and position" also matches adb's `input tap` (down and up in one millisecond at one place) and could match a real lift reported at the last move's time, so a tool lost such taps (T06, T07 found it). What really tells the synthetic release apart, from the 1.11.4 bytecode: it is a `PointerEvent` with no platform event (`PointerEvent.motionEvent == null`; every platform-made event carries its `MotionEvent` while it is dispatched) and its changes are consumed on arrival (`isInitiallyConsumed = old.pressed`). Seen on the emulator: `input tap`'s release `platform=true consumed=false sameTime=true`; the back gesture's `platform=false consumed=true sameTime=true`. `isSyntheticCancel(event)` uses all four facts; `isSyntheticCancel()` (no event) uses the last three.
  - **What can still be wrong.** With the event: nothing known at the pinned version; it rests on two Compose internals (a platform event keeps its `MotionEvent` until the dispatch returns; the cancel builds an event without one), so a Compose upgrade must re-check them (the `SyntheticCancelTest` Compose-objects case and the scene's `release platform=...` line show it). Read `event.motionEvent` inside the dispatch, never after a later suspension: after `process` returns it is null for every event, and the rule then falls back on the other three facts. Without the event: a real release that another handler consumed before the caller (a child in the Main pass, an ancestor in the Initial pass) and that repeats the previous time and position is read as a cancel: the gesture is dropped, never wrongly committed. Neither form was tried on a real touch panel: a check for the operator's phone (a quick tap and a slow lift on a tool still arrive as a tap and an end).
  - **On a cancel each pointer-input node gets its own synthetic event, innermost first**: the scene's outer Initial-pass watcher logged the release after the inner tool had already sent `cancel`. So the synthetic release does not follow the Initial-Main-Final order across nodes; consumption by another node cannot be relied on to mark it (its own `isInitiallyConsumed` does).
- 2026-12-17. **The last move can overshoot a fast lift** (T05 §9): Android resamples moves to the frame time; the release carries the real position. `toolPointerInput` now ends every released drag at the release position.
- 2026-12-17. **`input motionevent` is slow:** a 200-point `device.mjs input path` took about 16 s, not 4 s, so the "slow drag" case is slower than written. `device.mjs shell -- input motionevent DOWN|MOVE|UP x y` works one event at a time, which lets a screenshot be taken mid-drag.
- 2026-12-17. **A screenshot right after `waitForIdle` can predate the frame**: the first scaffold case read `FAFAFA` (the bare window) at the picture's centre. Wait about 500 ms after idle before `Screen.capture()`.
- 2026-12-17. **The debug host's window theme follows the system, not `pb.theme`**: with `pb.theme=dark` on a light system the status-bar icons stay dark (`icons-dark.png`). Only the host shows this; the app follows the system for both.
- 2026-12-17. **The left screen edge belongs to the back gesture.** On the phone emulator (gesture navigation) a drag starting within about 20 dp of the left edge goes back and finishes the activity, even when the overlay claimed the pointer. A feature that puts a handle near the edge needs `Modifier.systemGestureExclusion` over it (T05 plans this). The device case keeps its two-finger case away from the edges.
- 2026-12-23 (M18). Nine colours do not fit one line of `ColourRow` under 360 dp of width (it wraps below 40 dp a
  swatch; read from the code, not seen). The 360 dp side panel with 16 dp padding a side gives 328 dp, so T15 should
  expect two lines of 48 dp there, and on a 360 dp phone. The 411 dp emulator shows one line.
- 2026-12-23 (M18). `phone4` showed "System UI isn't responding" over the first four shots; dismissed with Wait and
  retaken (AGENTS.md, T00).

## 10. Decision log

- 2026-12-18 (executor, M13). Home is a house with a door (118 dp squared of stroke, about 20% over Reset and ResetAll), not the doorless outline (99, level with the set). Why: without the door the shape is a pentagon that can read as "up" or a tag; the door is what makes it a house at 24 dp, and on the device it does not look heavy beside Back, Undo, Redo and ResetAll. Rejected: a 2.5-wide door (its opening closes at 24 dp).

- 2026-12-18 (executor, M12). The loupe's detail rectangle is snapped to the region's pixel grid in `LoupeDetail`, not in the renderer: the renderer renders what it is asked at the position asked (contract), and the Preview page already snaps its own requests the same way (`PreviewZoom.regionFor`). No gated fake renderer: the failure was the rectangle's position, which a pure function shows.

- 2026-12-18 (executor, M11). The region replaces the base by filling its quad with the opaque backdrop and drawing it there, not by clipping the base out: the fill and the bitmap share one matrix, so they cover the same pixels (no seam, no overlap), and no new clip kind enters the loupe's layer (PF-3). It assumes only the backdrop lies under the base where the region is, true in Preview (black), the loupe (its backdrop) and both hosts' loupe scenes. `LoupeDetail.draw` keeps its signature (hosts compile unchanged) and takes the backdrop from the loupe given to `request`.
- 2026-12-18 (executor, M11). Only the Preview page gets one transform per event; the editor's `ZoomableViewport` (ED-2) keeps per-change steps: the finding names Preview, and changing ED-2's viewport now is outside the repair. `ViewportGestureRules.move` is unchanged for it.
- 2026-12-18 (executor, M11). A capped picture: grid per axis, but one region scale and one 100% (the smaller axis), since `renderRegion` takes one scale; across a screen at 4x the other axis drifts by under 0.1 saved px.

- 2026-12-18 (executor, M10). The loupe is a layer cut by a mask bitmap, not a circular clip, plus an off-screen warm-up at `rememberLoupe`, plus `primeLoupe` for a host's exact scene. Why: measured (Progress M10); a clip makes every host draw under it a new program, while in the layer they are the host's own draws, and the few new ones are known in advance. The warm-up's cost moves to the tool's opening (278 to 395 ms on the emulator, on the RenderThread, so the screen's frames wait that long once). Rejected: Compose `Modifier.magnifier` (copies the screen, handles included, no detail), an alpha-0 draw in the real window (culled), a software bitmap of the scene (a hardware bitmap cannot be drawn there; CPU cost each frame).
- 2026-12-18 (executor, M10). Bars hidden with `BEHAVIOR_DEFAULT`: one back gesture closes the page (API 31 and up as seen; API 29 and 30 map it to "show bars by swipe", not tried).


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
- 2026-12-17 (executor). A one-finger pan past slop moves the content by the whole move since the down, so the point under the finger stays under it (a 21 px jump at slop; T05's crop drags map absolute positions the same way).
- 2026-12-17 (executor). After a pinch a finger left down does nothing, but a second finger landing again pinches again: the row "two, at any moment" wins over "fingers left after a pinch" when two are down again.
- 2026-12-17 (executor). Every claimed gesture ends in exactly one of tap, end, cancel (a second finger cancels a claim whose drag had not started; startImmediately plus a release before slop is cancel then tap), so a tool never has a half-open state to clean up.
- 2026-12-17 (executor). A system cancel is recognised by an up that repeats the previous event's time and position (§9), and becomes onCancel. Lost: nothing known; a real release in the same millisecond at the same position as the previous event would be read as a cancel (the gesture is dropped, never wrongly committed).
- 2026-12-17 (executor, follow-up). Superseding the entry above: a system cancel is a release with no platform `MotionEvent`, consumed on arrival, at the previous time and position (`isSyntheticCancel(event)`); the form without the event keeps the last three. Why: the old shape test read adb's `input tap` and could read a real same-timestamp lift as a cancel; the platform event is the signal Compose itself leaves (§9). Kept both forms so T07's call compiles unchanged and gets the narrower test.
- 2026-12-17 (executor, follow-up). A released drag gets a last `onDrag` at the release position when it differs from the last one delivered (T05's request), rather than a new `onDragEnd(at)`: additive, every caller's signatures stay. A release beyond slop whose moves all stayed within it is still a tap (with startImmediately: cancel then tap), as before: "up before slop" is judged on the moves.
- 2026-12-17 (executor). `Formats.megapixels`: whole from 10 MP up, as the rule says; the "12.3 MP" example in §4 contradicted it and T08 already writes "(12 MP)".
- 2026-12-17 (executor). Every Material 3 colour role is set in both schemes, from ARGB ints in `BenchPalette` that the contrast test reads; error roles stay red. Starting values as §4 gave them, with on-colours, containers and the surface ladder added (light F7F7F8 to E4E5E7, dark 0E0E0E to 333333).
- 2026-12-17 (executor). `Theme.PhotoBench` light uses the light platform parent with dark system-bar icons (the window draws edge to edge at target 36); the night variant uses the dark parent. §4 named only the dark parent.
- 2026-12-17 (executor). `ColourRow` keeps a palette on one line when each swatch gets 40 dp or more, else wraps at 48 dp (the first version wrapped the eighth mark colour alone onto a second line on the phone). Swatch height stays 48 dp.
- 2026-12-17 (executor). The scaffold case draws each box through a scaling graphics layer, so a 1280 x 800 dp box can be checked on the phone without the tablet AVD; layout still measures at the box's size and semantics bounds include the layer.
- 2026-12-17 (executor). `ToolTestHostState` holds its `ViewportState` (not `rememberSaveable`), since the state object itself lives in a ViewModel.
- 2026-12-17 (executor). `MultiTouch` (a drag cut off by a second finger) lives in `testing-ui`'s main source, so the second wave's device cases can use it; `ui/common`'s androidTest keeps an identical private copy (`TwoFingers`), since `ui/common` cannot depend on `testing-ui`.

- 2026-12-18 (executor, M7). Circle is the Info ring (r 9) and CircleFilled a disc of r 10 (the ring's outer edge), not a smaller one, so the tool chip and its fill toggle swap without the shape jumping. Why: ED-8's chip and its toggle sit in the same place.
- 2026-12-18 (executor, M7). ResetAll is a ring with a dot, its gap at the top and its head at the upper right, not the existing Reset plus a dot. Why: Reset's ring is open at the left with the head at its upper left; the same ring with a dot added would differ from it by the dot alone, and the two sit in different places in the app but are read by the same people. Rejected: two chasing arrows (reads as sync, next to Swap and Replace); a filled triangular head (no other icon has one).
- 2026-12-18 (executor, M7). No device case and no JVM case for the three icons: they add no behaviour, and no test lists the icons. The proof is that the module compiles with the three resources and that the icons scene shows them.
- 2026-12-18 (executor, M8). ResetAll keeps M7's idea (a counter-clockwise ring with a gap at the top, a head across the gap, a dot) and drops its weight: r 8 to 7.5, 300 to 280 degrees, arms 4 to 3.4, dot r 2.2 to 1.5, centre (12, 11.75) so the ring's visual centre sits level with its neighbours. Why: stroke area 120.6 dp squared against 92.4 for Undo; now 98.1. Rejected: shrinking only the head (the dot and the ring carried most of the excess), a smaller ring (r 7 comes too close to Reset's, whose ring is r 7). Written by hand into the one drawable, not through the generator (incident I-07).
- 2026-12-18 (executor, M8). Swatch names are string resources keyed by exact ARGB value for the two palettes, "Colour" for any other colour; `pb_colour_swatch` takes the name as its first argument. Why: the palettes are fixed lists; a nearest-name guess for an arbitrary colour would sometimes be wrong and say so confidently. Names: "Grey" for 808080, "Paper white" for F5F0E6 and "Dark navy" for 1A1A2E, chosen to be understood without seeing the swatch (the palettes' own words "mid grey", "paper", "ink blue" are not names a screen reader's user would know). A device case, not a JVM case, because the label is a resource string read from the semantics tree.

- 2026-12-18 (executor, M9). The Preview page is a full-screen `Dialog`, not a composable the host lays over its screen. Why: a host opens it from anywhere in its tree; it takes every pointer and keeps the screen below from TalkBack; Back is its dismiss; the bars it hides on its own window come back when it goes. Its window is set to match the screen, no dim, cutout mode ALWAYS (SHORT_EDGES on API 29); the bars are also hidden on the activity's window, both shown again on dispose.
- 2026-12-18 (executor, M9). 100% and 4x are counted in the saved picture's pixels (`imaging.plan(doc).size` over `outputPixelSize`), so a capped join's 4x is four screen px per saved px; the region scale is capped at the same, and the region rectangle snapped outward to that pixel grid so unfiltered pixels land on the saved picture's.
- 2026-12-18 (executor, M9). The region is asked for after the view has been still 120 ms, also at fit (so fit is as sharp as the export reduced), and kept until a newer one replaces it; a replaced or stale (other document) region is released. A double-tap at fit when fit is already 100% or more goes to the maximum. At the last lift a scale within 2% of the maximum, 100% or fit snaps to it (Surprises). Past 100% the region is drawn unfiltered (so at fit of a small picture, 1.8x on the phone, it is drawn as uneven 1 or 2 px squares: what "pixels as squares" means there).
- 2026-12-18 (executor, M9). The loupe is drawn by the host inside its own canvas (`DrawScope.drawLoupe`), placed in that canvas's area less given insets, not in a window of its own. Why: the scene lambda is in the host's screen coordinates and the loupe must cost nothing new per frame. Centre 90 dp from the finger on the 45 degree up-left diagonal; light line 1.5 dp white on a 4 dp edge of black at 70%; ring the same pair. Rejected: a straight-up offset (covers the line above the finger on a horizontal edge), a coloured line (no colour reads on every picture).
- 2026-12-18 (executor, M9). Accept and Drop are the existing Check and Close drawables under new names, not new drawings: the same glyphs already read as apply and cancel across the app, and a second checkmark would be a near-copy. Colour-blind safety comes from their being monochrome glyphs with labels, never green against red.
- 2026-12-18 (executor, M9). `LoupeDetail` (the sharper copy) is in `ui/common` so T05 and T07 share one throttle (100 ms, `LoupeDefaults.DETAIL_REFRESH_MS`, as T00's M10 note asked) and one release rule. Exercised in the loupe scene over FakeImaging (`LoupeTest`: `T13 loupe detail: 2 region call(s), held=true, ... scale=1.0` for a 12-step drag: the throttle and the "already covered" check held it to two; the scale capped at the frame's own pixels); whether it makes the loupe visibly sharper is for T05 or T07 to see against T04's renderer (FakeImaging's preview is already full resolution).

- 2026-12-20 (M15). **The pastel style is the neutral design with colour, and the neutral style stays the default.** D-15's reason (a neutral frame does not tint the judgment of a picture) is kept where it bites: the backdrop behind a picture is the neutral scheme's own grey in both pastel schemes, and a JVM case holds it there. The surfaces round it take only a faint tint: the background and `surfaceContainerHigh`, which the case checks, have a channel spread of 7 to 11 of 255 (the case allows 4 to 16); the most tinted surface, `surfaceVariant`, has 15. Lost: a pastel style in which the picture's surround is coloured too.
- 2026-12-20 (M15). **Three hues by role, in OKLCH:** lavender (hue 290) for the primary roles, mint (165) for the secondary ones, peach (55) for the tertiary ones; the error roles are the neutral scheme's red. Light: accents at lightness 0.45 to 0.47 (chroma 0.075 to 0.11) with white on them, containers at 0.895 to 0.915 (chroma 0.055 to 0.065). Dark: accents at 0.83 to 0.86 (chroma 0.07 to 0.085), containers at 0.45 to 0.46. Every surface, outline and on-surface colour keeps the lightness of the neutral scheme's colour for that role and takes chroma 0.004 to 0.03 at hue 290, so the tonal steps between surfaces are the neutral design's. Which component uses which role is not changed (the request was not a redesign), so mint is what a user sees most (tonal buttons, chosen chips, slider tracks) and peach is not used yet. A first choice, looked at on the emulator and not compared with other hues: the operator's eye on the phone decides.
- 2026-12-20 (M15). **`BenchPalette.Light` and `.Dark` became `BenchRoles` values** so one contrast case and one scheme builder serve four palettes; the names other modules' tests read (`BenchPalette.Dark.background`, `.backdrop`) still compile. The schemes are built by `copy` over Material's baseline scheme with every role the app set before; the values of the neutral schemes are the same.
- 2026-12-20 (M15). **The window theme (`themes.xml`) stays neutral.** Its background shows before Compose draws; it differs from the pastel background by at most 7 of 255 in one channel (F6F6F6 against F6F5FD, 121212 against 121118). Not watched on a cold start; if a flash is ever seen, the activity can set the window's background from the chosen roles.
- 2026-12-23 (M18). Blur is a disc dissolving into dots, not a drop: a drop reads as water or a colour picker,
  the half disc with dots shows sharp turning into broken up. Its filled half makes it the heaviest icon of the tool
  row. Only this one was drawn; no drop was compared on screen.

## 11. Contract change requests

None. Everything this task needs from `core/model`, `contracts` and `testing` is in T00's §4 as frozen (the `InputInjector.pinch`, `HostExtras.theme`, `Screen`, `PixelProbe` and `EditSession` it uses were folded into T00's plan for this task). Optional, not needed by this task: a two-finger "drag then second finger" in `testing`'s `InputInjector` would let the copy in `ui/common`'s androidTest go; `testing-ui`'s `MultiTouch` serves the second wave meanwhile.

## 12. Outcomes and retrospective

Done 2026-12-17, in about 45 minutes of wall time from start to the final check (well inside the 3 h aim).

- Delivered: §4's whole interface for `ui/common` and `testing-ui`, with the differences listed under "As built"; the one pointer rule as two pure state machines (21 JVM cases) and thin Compose adapters; 34 icons; three device cases, each seen to fail on its planted fault; every scene looked at in phone portrait and landscape, light and dark.
- The riskiest part held: overlay-first pointer sharing through the Main pass works on the emulator as designed. What the design did not foresee was the system cancel arriving as a release (§9), now handled in `toolPointerInput` and exposed for features with their own detectors.
- Not verified: the tablet AVD (not running; the scaled sized-box case stands in for 1280 x 800); a result from the system Photo Picker arriving after a rotation with the picker open (rotating needs the emulator's settings, which this task may not change; the launcher is `rememberLauncherForActivityResult`, which is built for it, but that is inferred, not seen); picking real pictures (the emulator's library is empty; real results are T10's IN-1 and IN-2); API 29's fallback picker and `keepFirst` on it (only the JVM test); the feel of pinch and pan under a real finger (operator's checklist); the icons' recognisability to a stranger (human check; FlipVertical and Replace are the weakest); the theme beside real photos (human check); `isSyntheticCancel` on a real touch panel (since the follow-up it is proved on the emulator with adb's same-millisecond tap and the back gesture; a quick tap and a slow lift on the operator's phone are a human check); lint `NewApi` on `SystemPicturePicker` (guarded by SDK and extension checks; lint not run on this module by check-task).
- Follow-up (2026-12-17, about 40 minutes): released drags now end at the release position; the system-cancel test now reads the absence of a platform event and the release's consumption, so adb's `input tap` reaches a tool as a tap. Both changes additive; proofs in Progress.
- Version 1.1 (M7, 2026-12-18, about 30 minutes): three icons, `BenchIcons.Circle`, `CircleFilled` and `ResetAll`, as in Progress; `check-task T13` `CHECK PASS` (JVM 47/47); looked at once in the icons scene on `phone3`, light and dark. Not verified: the icons on a real screen or at other sizes; ResetAll's recognition by a stranger (human check; "refresh" is the likely misreading, the label carries the rest); the markup chip and the editor's and join screen's Reset buttons themselves (T06, T05 and T07 draw them). One incident: the stale generator overwrote three icons, restored (Surprises).
- Version 1.1 fixes and polish (M8, 2026-12-18, about 12 minutes): `ResetAll` redrawn to the weight of Undo and Redo (stroke area 98.1 against 92.4 and 92.5, from 120.6), looked at before and after in a rebuild of the editor's top bar in the icons scene, light and dark; swatch labels now say the colour ("Red, 3 of 8, selected"), with `ColourLabelTest` seen to fail on the old label and pass on the new; `CHECK PASS T13` (JVM 47/47, device 3/3 and 1/1). Left: nothing. Not verified: the icon on a real screen, in the editor's own top bar (its debug host installs under T05's package), or at other sizes; the labels read by TalkBack itself (the case reads the semantics tree, which is what TalkBack reads).
- Version 1.2 (M9, 2026-12-18, about 1 h 45 min): the Preview page (a Dialog over `Imaging.paint` and `renderRegion`), its zoom maths (`PreviewZoom`, `DoubleTapRule`, 9 JVM cases), the loupe (`LoupePlacement`, 7 JVM cases; `drawLoupe`; `LoupeDetail`), `BenchIcons.Preview`, `Accept`, `Drop` and five strings; two device cases, each seen to fail on its planted fault; `CHECK PASS T13` (JVM 63/63, device 5/5 and 1/1). The hosts' API is in §4 "Version 1.2". Not verified: T04's real region renderer (all against FakeImaging, whose base preview is already full resolution, so "detail sharp at every zoom" for a 50 MP photo is T05's, T07's and T10's to see); the page over a join; a capped picture on a device (`actualScale` below 1: JVM only); the loupe in the real crop tool and on a join seam; a pinch and the loupe under a real finger; TalkBack reading the page (labels set, not listened to); the tablet; API 29 (the cutout mode and bar hiding there go through WindowCompat, not run); the system's full-screen notice on the operator's phone (expected once).
- Version 1.2 review repairs (M11, 2026-12-18, about 55 min): findings 3, 4, 5, 7, 8 and T13's part of 13 repaired, each first seen to fail (Progress M11); 5 JVM and 3 device cases added; `CHECK PASS T13`. Hosts: no call changes; `LoupeDetail.draw(this, m)` now replaces the picture below it, so it must be called right after the picture and before the shade, inside the picture's clip; `RegionPainter` for any other place a host draws a `RenderedRegion` over its own picture. Not verified: the hosts' loupes (T05, T07) with the change; the real renderer (FakeImaging only); landscape screenshot; the editor viewport's pinch (not changed); a real finger.
- Version 1.2 follow-up (M10, 2026-12-18): the loupe's first-frame stall measured and removed in this module's bench (303 -> 22 ms, the same as no loupe); on T05's screen it is down from 300-350 to 125-250 ms and needs T05's one-line `primeLoupe` call to go further (verified with an editor-like scene here, not on T05's screen). Preview closes with one back gesture; `ColourRow` has `enabled`. Not verified: the warm-up and priming on a real phone (the compile cost there is unknown) and on API 29 and 30; `BEHAVIOR_DEFAULT` on API 29 and 30.
- Version 1.3 (M13, 2026-12-18, about 15 minutes): `BenchIcons.Home` (a house outline with a door) and `R.string.pb_home` ("Home"), for T05's and T07's Home buttons right of Reset; `CHECK PASS T13` (JVM 69/69); looked at on `phone4` in the icons scene's top-bar row, light, dark and landscape. Not verified: the icon in the editor's or the join's own top bar (T05, T07 place it); a real screen; a stranger's reading (human check).
- For the next tasks: read "As built" above before writing against §4; use `isSyntheticCancel(event)` in any own `pointerInput` (read before you consume the change); keep handles off the left edge or exclude it from system gestures; wait about 500 ms after idle before a screenshot.
- Version 1.6 (M18, 2026-12-23): `BenchIcons.Blur`, `Oval`, `Square`, `Bar`, `Star` and `CoverPalette`, for T15.
  Not verified: the icons in the real tool row (T15), the colour row in the 360 dp side panel, TalkBack, a real screen.
