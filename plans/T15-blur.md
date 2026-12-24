---
id: T15-blur
title: The blur tool
status: done
depends_on: [T00, T04, T13]
owns:
  - plans/T15-blur.md
  - feature/blur/src/**
reads:
  - architecture.md
  - AGENTS.md
  - core/model/**
  - contracts/**
  - ui/common/**
  - testing/**
  - testing-ui/**
  - imaging/**
  - feature/markup/**
  - plans/T00-foundation.md
  - plans/T04-imaging.md
  - plans/T06-markup.md
  - plans/T13-ui-common.md
updated: 2026-12-24
---

# T15: The blur tool

## 1. Purpose

Version 1.6 (`architecture.md` §15, DC-07). In the editor a user opens Blur, marks an area of the
picture (a freehand outline, or a circle, oval, square, bar or star placed by a tap), and gives it an
effect: Gaussian blur, Pixelate, Frosted glass or a Solid colour. A selected area can be moved, made
larger or smaller with a slider, turned with a handle, restyled and deleted until the picture is
saved. This task builds the tool: the gestures, the outlines and handles drawn over the picture, and
the controls. It paints no pixel of the picture: the areas are painted by `imaging` (T04) from the
document this tool edits, which is why the saved file shows what the screen shows.

The commitments are BL-2 to BL-6 and the tool's part of BL-7 and BL-8 in `architecture.md` §1. Read
them first: they are what the operator approved, and they may not be weakened. The numbers in §5 are
starting values and may move with a Decision log entry here.

## 2. Context and orientation

- **The model is T00's** (`plans/T00-foundation.md`, "Version 1.6, M16"; the files are the
  authority): `Cover`, `CoverKind`, `CoverEffect` and `CoverGeometry` in `core/model`, and
  `EditDoc.covers`. An area is a value: a kind, a centre, half-extents and a turn in **source
  pixels**, a freehand outline's points, an effect. `CoverGeometry.sourceOutline(cover)` is the one
  closed outline in source pixels; `contains` is the one inside test; `freehand(...)` makes a
  freehand cover from the points a finger drew, or returns null when they enclose too little.
- **The host** is `contracts/EditorTool.kt`: `ToolHost` (`shown`, `committed`, `sourceToScreen`,
  `propose`, `commit`, `cancel`), `ToolSession` (`Overlay`, `Controls`, `finishPending`). The tool
  runs in the OUTPUT frame, as Markup does. `propose` on every frame of a gesture, `commit` once on
  release: one history step (ED-6). Two-finger gestures belong to the viewport.
- **The pattern to follow is the markup tool** (`feature/markup/src/main`, read-only to you; a
  feature may not import another feature, §3.2): `MarkupTool.kt` for how a tool object, its session,
  its saved state and its controls are put together, `MarkupInteraction.kt` for selection, moving,
  the circle's and the text mark's handles (ED-8, ED-12) and the wrap of an angle across 180
  degrees. `plans/T06-markup.md` has what that task learned. `AGENTS.md` §3 holds the Compose facts
  that bite: `toolPointerInput` and `isSyntheticCancel` in `ui/common`; a drag shorter than the touch
  slop arrives as a tap; the back gesture's edge strips; a canvas placed in physical coordinates is
  laid out LTR; `rememberSaveable` in a panel that moves between "under" and "beside" needs a key;
  a new parameter goes before a composable's lambdas.
- **Seeing it.** `testing-ui`'s `ToolTestHost` shows a tool over a picture; the module's debug host
  activity starts it (`node scripts/device.mjs host T15 --on <role>`). Until T04's 1.6 milestone is
  committed, give the host `testing`'s `FakeImaging`, which fills each area flat (T00 M16): that is
  enough for M1 to M3. M4 uses the real `imaging` (allowed in a feature's device tests and debug
  host, §3.2).
- **Icons and the colour row** come from `ui/common` (T13 M18): `BenchIcons.Blur`, the kind icons,
  `CoverPalette`, `ColourRow`. Until they land, use an existing icon as a placeholder and say so in
  Progress.

## 3. Scope

Owned: `feature/blur/src/**` and this plan. Everything else is read-only. A defect or a gap in the
model, the painter or the shared UI is written under "Contract change requests" or reported, never
worked round here.

Non-goals (A3): no brush, no soft edge, no inverse blur, no detection, no motion blur, nothing done
to marks, no reshaping of a freehand outline point by point, no stretching of Circle, Square or
Star, no see-through Solid. No painting of the picture or of an effect in this module.

## 4. Interfaces

Provides: `fun blurTool(): EditorTool` (id `"blur"`, stable and persisted), which T10 adds to the
editor's tool list. Consumes: `core/model` (`Cover*`, `EditDoc`, `Limits`), `contracts`
(`EditorTool`, `ToolHost`, `ToolSession`), `ui/common` (theme, `toolPointerInput`, `ColourRow`,
icons, layout placement). Test tags for T10's end-to-end cases are listed in this plan's "As built"
when M3 is done.

## 5. Plan of work

**M1. The gestures, on flat fills.** The riskiest part: one finger has to mean select, place, move,
turn and draw without stealing the viewport's pinch. The state machine as a plain class with JVM
tests, then the overlay in the debug host: a tap on an area selects it (topmost first: Solid areas
are above the others, D-43, then later above earlier); a tap elsewhere with a shape kind chosen
places that shape there at the default size and selects it; with Freehand chosen a drag from
anywhere but the selected area's body or handle draws an outline that follows the finger and, on
lift, closes and becomes the selected area (`CoverGeometry.freehand`; null adds nothing and says so
briefly); a drag that starts on the selected area moves it; the rotate handle turns it about its
centre, snapping to level near 0, 90, 180 and 270 degrees as ED-12 does. A system cancel drops the
proposal. Proof: the JVM tests; on the emulator the short, the slow, the reversed and the
from-the-edge case of each gesture, screenshots looked at.

**M2. The controls.** Kind (Freehand, Circle, Oval, Square, Bar, Star), Effect (Gaussian, Pixelate,
Frosted, Solid), Strength (the three effects) or the colour row (Solid), Size, Length (Oval and Bar
only), Delete, and BL-7's line of caution. With an area selected the controls show and change that
area; with none they set what the next area gets, and the last-used effect, strength and colour are
kept (BL-5). A slider proposes while it moves and commits once on release. The panel keeps one
height across its states where it can (`AGENTS.md`: the picture shifts when the controls change
height) and fits phone portrait, phone landscape (beside the picture) and the tablet. Proof:
screenshots at those sizes, light and dark; a device case per control.

**M3. State and edges.** `finishPending` commits or drops what is half done; the tool's own choices
(kind, effect, strength, colour, the selected id) survive rotation (`rememberSaveable` with keys);
Undo, Redo and Reset while an area is selected leave no selection on an area that is gone; an area
dragged off the picture stays reachable (its centre is kept inside the picture); sizes and lengths
are clamped to §5's ranges. Proof: device cases; the plan's "As built" lists the test tags.

**M4. On the real painter (after T04's 1.6 milestone is committed).** The debug host and the device
cases use `imaging`: each kind placed through the UI and exported shows in the file where the screen
showed it (BL-2, BL-3, BL-4: the probes of `architecture.md` §15.4); the frame times of an area drag
and of a Strength slide on the emulator are recorded. Each new device case is seen to fail once on a
broken copy of what it checks; the table of those faults goes in this plan.

**M5. A tap away lets go (2026-12-23, after the stranger's pass).** A first-time user tapped empty picture to let go of an
area and got a second one. With an area selected, a tap away from every area now lets go of it and places nothing,
whichever kind is chosen; with none selected it places the chosen shape, as before. A tap on an area still selects it, Done
still lets go, no drag changes. The hint for a selected area says how to let go, in the slot it has. Work: `tap` in
`BlurInteraction.kt`, one string, the JVM and device cases that placed one shape after another. Proof: JVM cases seen to
fail on the code before; `check-task` T15 on `phone2`, and T10 on `phone` (its files are not this task's); by hand: place,
tap away, tap, tap the first, a screenshot of each.

**M6. Review round 1, findings 6 to 10 and 14 (2026-12-24).** One small repair each, only after a JVM case has failed on the
tree as it was; a repair that fails is taken back, not tried again. 9: choosing the effect the selected area already has
returns early (`setEffect`). 7: the 24 dp round the centre count only where the centre is on the area or within 12 dp of
its outline (`onSelected`). 6: `CoverGeometry.freehand` is given the long side of what is in sight (`endDraw`), measured as a
new shape's size is. 8: Size's least is the area's own size where that is under 2%, kept while the tool is open so that the
slider does not jump on the lift. 10: a size or a length within 0.01% of the area's own is the area's own
(`BlurGeometry`). 14: `BlurProbe.session` is set and cleared by the session's own effect. No device case is added.

### The executor's detail (2026-12-23, before the first line of code)

Files, all in `com.highsierralabs.photobench.feature.blur`: `BlurState.kt` (the saveable values, their codec, the
last style of the process), `BlurGeometry.kt` (pure: sizes, lengths, screen angles through the host's matrix, the clip of
a drawn outline to the picture, the rotate handle's place), `BlurInteraction.kt` (the state machine over `ToolHost`, no
Compose UI in it, so JVM tests drive it with a fake host), `BlurTool.kt` (the tool, overlay and controls). The debug
host and device cases sit in `androidTest`, on `FakeImaging` for M1 to M3 and on the real `imaging` from M4.

What one finger does (the handle is asked first, then the selected area, then the rest):

| Down on | Tap | Drag |
|---|---|---|
| the rotate handle (24 dp) | nothing; a lift 2 dp or more away turns by that little drag | turns, frame by frame, one step on release |
| the selected area (its outline, 12 dp round it, 24 dp round its centre where the centre is on it or within 12 dp of it: M6) | stays selected; if another area lies on top there, that one is selected | moves |
| another area | selects it, the topmost first (`CoverGeometry.paintOrder` reversed) | Freehand: draws. A shape: the viewport's |
| anywhere else | an area is selected: lets it go, places nothing (M5). None is: a shape is placed and selected; Freehand says to draw | Freehand: draws. A shape: the viewport's |

A second finger or a system cancel drops the proposal or the half-drawn outline and leaves the selection as it was.

## 6. Validation and acceptance

- `node scripts/check-task.mjs T15` and `node scripts/check-task.mjs T15 --device --on <role>` exit 0.
- The device cases of §15.4 that belong to the tool: BL-2 (the scripted outline, and the tiny drag),
  BL-3 (the five shapes, Length), BL-4 (select, drag, Size, the handle, Delete, one step each, Undo),
  and BL-5's "changing a selected area's effect changes the file". At most three cases a
  commitment (the check budget); unit tests of pure functions are outside that count.
- Screenshots of the tool at phone portrait, phone landscape and the tablet emulator, in light and
  dark, opened and described in Progress.

Human checks: how drawing an outline, catching the rotate handle and the sliders feel under a real
finger. The operator's checkpoint (A12) is that check; nothing here stands in for it.

## 7. Idempotence and recovery

Every check can be run again. Scratch is `.tmp/T15/`. `node scripts/device.mjs release T15` gives
the emulator back; run it whenever you stop looking. A held gesture always sends its UP.

## 8. Progress

Started 2026-12-23 17:58, M4 finished 18:30 the same evening. T13's icons and palette were committed before the controls were
written, so no placeholder was ever used.

- [x] M1 the gestures (2026-12-23)
- [x] M2 the controls (2026-12-23)
- [x] M3 state and edges (2026-12-23)
- [x] M4 on the real painter (2026-12-23), after T04 M13 (`adb2ad7`)

- [x] M5 a tap away lets go (2026-12-23, 21:04 to 21:25)

- [x] M6 review round 1, findings 6 to 10 and 14 (2026-12-24, 01:49 to 01:56)

Failed repairs to any one behaviour: none.

**M6's evidence.** The new JVM cases on the tree as it was (`0f3952b`), 26/33; after the repairs 33/33. The two helpers that work
the Size slider in the test took their least from `Limits` before and take it from the panel after, as `BlurTool` does.

| Finding | Case | What it printed before | Repair |
|---|---|---|---|
| 9 | `choosingTheEffectAnAreaHasChangesNothing` | "the black area expected:<Solid(colour=-16777216)> but was:<Solid(colour=-1)>" | `BlurInteraction.setEffect` returns when the selected area has that effect |
| 7 | `aTapInTheHollowOfAnOutlineLetsGo` | "still selected expected null, but was:<1>" | `BlurInteraction.onSelected`: the centre counts only where it is on the area or within 12 dp of its outline |
| 7 | `aDragInTheHollowOfAnOutlineDrawsAnother` | "the U has not moved expected:<Cover(id=1, kind=FREEHAND, ..." | the same |
| 6 | `anOutlineIsJudgedAgainstWhatIsInSight` | "16% of the picture in sight, in a crop of 200 expected null, but was:<TOO_SMALL>" | `BlurInteraction.endDraw` passes `longSideInSight()` |
| 8 | `aSmallOutlineIsNotMadeLargerByATouchOfSizeAndCanGoBack` | "a touch that did not move expected:<40.0> but was:<80.0>" | `leastShare`, `PanelState.sizeLeast`, a `least` for `BlurGeometry.withSize` |
| 10, Size | `sizeSlidBackToWhereItBeganIsNoStep` | "0.25 expected:<... halfWidth=750.0 ...> but was:<... halfWidth=750.0000776889561" | `BlurGeometry.withSize` returns the area for its own size to within 0.01% |
| 14 | `BlurProbeTest.theSessionIsLetGoWhenItLeavesTheComposition` | "the closed editor's session is still held expected null, but was:<...BlurSession@..." | `BlurTool.rememberSession`: the session's effect sets the probe and clears it |

**Not confirmed, nothing repaired:** finding 10 for Length and Strength, and finding 9 for the area under a graded effect (its own
strength was kept already). `lengthSlidBackToWhereItBeganIsNoStep` (two kinds, six lengths, 99 sizes) and
`strengthSlidBackToWhereItBeganIsNoStep` (1 to 100) passed on the tree as it was: Length is rounded to 0.1 and Strength to a whole
number on the way back. `aTinySelectedAreaIsStillTakenByADragNearItsCentre` passed before and after: what the centre rule was for.

`check-task T15 --device --on phone2`: CHECK PASS, JVM 33/33, device 5/5, 113 s. No device case was added.
Not looked at by hand: no screenshot was taken for M6. Not run: T10's cases, the gate.

**M5's evidence.** The new JVM cases on the code before the change, 21/23: `aTapAwayFromEveryAreaLetsGoAndPlacesNothing`
"CIRCLE at Vec2(x=100.0, y=250.0) expected null, but was:<2>" (its Freehand round, which comes first, passed: Freehand let
go already); `withNoneSelectedATapAwayPlacesTheNextShape` "CIRCLE: the tap that lets go expected:<[Cover(id=1, ...". Device,
the same code: `BlurEditTest.theEffectControlsChangeTheAreaAndTheNextOne`, which now lets go by a tap before it places the
second area, "a tap away from the selected area placed another expected:<1> but was:<2>". After it:
`check-task T15 --device --on phone2` CHECK PASS, JVM 23/23, device 5/5, 100 s. `check-task T10 --device --on phone`: CHECK PASS,
JVM 29/29, device 27/27, `restore-v11` and `restore` PASS, 1,022 s; no T10 file needs a change (its cases press Done between two
placements). That app was built just before the hint got its last wording; the behaviour was the final one.
By hand on `phone2` (`.tmp/T15/m5-1-placed.png` to `m5-4-first-selected.png`): a Solid circle placed, selected, with its handle;
a tap away: the circle stays with its thin outline, no handle, the kinds are back, nothing new; the same tap again: a second
circle there, selected; a tap on the first: it is selected, the second is not. The panel and the picture keep their places
in all four. The hint, "Drag the area to move it, or its handle to turn it. Tap away to let go.", fits its two lines in
portrait and in landscape (`m5-5-land.png`, `m5-6-land-away.png`). Oval and Bar show Length in that slot, so no hint there.

**Checks (M4).** `node scripts/check-task.mjs T15 --device --on phone2`: CHECK PASS, JVM 21/21, device 5/5, about 95 s.
The JVM cases drive the state machine over the real `EditSession` (placing, drawing, the clip at the picture's edge,
selecting topmost with Solid first, moving, staying in reach, turning on a plain, a flipped and a quarter-turned picture,
the wrap at 180 degrees, the short turn, the handle always in sight, the sliders, last used, delete, undo, finishPending,
the Bundle).

**Device cases** (real `imaging`; "saved" reads the exported PNG) and the faults they were seen to fail on. Fault A was planted
in the tool. Fault B stands in for a wrong export with a right screen: `imaging` is not this task's to break, so it was
planted in the test's own `saved()` (every Solid 300 px off, every other effect turned into Gaussian 50). All restored, compared
with the originals (A) and run again: 5/5.

| Case | Checks | Fault A and what it printed | Fault B |
|---|---|---|---|
| `BlurPlaceTest.anOutlineCoversWhatItWentRound` (BL-2) | a drag round a patch, screen and saved; a tiny drag; a second finger on a half-drawn outline | a second finger ends the outline as a lift does: "a pinch added an area" | "saved, inside, eighth 3: expected FF000000, saw FF808080" |
| `BlurPlaceTest.eachShapeIsPlacedByATap` (BL-3) | five shapes, plain and on a turned, straightened, cropped picture: a probe in and out, screen and saved; Length | a new shape upright on the source, not the screen: "OVAL, geometry turned, inside" | "CIRCLE, geometry none, saved, inside" |
| `BlurEditTest.anAreaIsSelectedMovedSizedTurnedAndDeleted` (BL-4) | on a flipped picture: one step each, the snap, clockwise is clockwise, saved, Delete, Undo | the turn assumes clockwise is positive: "expected 30.0 but was 330.0" | "saved, towards its end" |
| `BlurEditTest.theEffectControlsChangeTheAreaAndTheNextOne` (BL-5, BL-7's line) | each control, one step; the next area inherits; saved contrast over stripes | what a selected area was given is not remembered: "the next area" | "Pixelate left the file as Gaussian had it" |
| `BlurEditTest.theStateOutlivesARecreateAndNoSelectionOutlivesItsArea` (BL-8's part) | recreate; recreate under a held drag; Undo and Reset | the state is not saved: kind and selection came back as the defaults | not applicable |

Contrast (standard deviation, 127.5 bare) in the saved file over black and white stripes 1/40 of the long side wide: Gaussian
50, 4.4; Pixelate 50, 80.7; Pixelate 85, 15.9.

**Looked at** (phone2, opened as pictures). Portrait light: the six kinds with icon and name, four effects, Strength,
the caution on one line, the hint; with an area selected Delete and Done take the kinds' place, Size and Length or a hint
follow, and the picture does not move. Solid: nine colours on one line. Portrait dark on a turned picture: a half-drawn
outline is a solid white line with its closing line dashed; lifted, it is dashed all round with the handle above.
Landscape light and dark: every row is in sight beside the picture without scrolling (the stand-in host has no tool rail);
the nine colours fit one line there too, because the row uses the panel's whole 360 dp; the caution wraps to two lines.
Zoomed 6 times on a bar larger than the viewport: the handle moved to the side in sight. Every effect over stripes and
over the card. Gestures by injected input: an outline begun 3 px from the left edge was drawn and cut at the picture's edge,
the back gesture did not take it; an area dragged off the left edge stopped with its centre on it; an outline flicked in
120 ms; a drag there and back, which showed "Nothing was enclosed, so nothing was added."

**Frame times** on the emulator (software GL, 12 MP card, debug build, `dumpsys gfxinfo`; median, 95th percentile):
dragging a default circle 34 and 53 ms; Strength 27 and 34; Size 38 and 53; dragging a circle 73% of the long side across
34 and 53. That is what a repaint of the picture alone costs there (26 to 38 ms, AGENTS.md), so it says nothing about PF-3 on
a phone. The first area placed after a cold start gave one frame in the 450 ms bucket and one in the 150 ms bucket: longer
than T04's 40 to 73 ms for the painter's part; the rest was not split up (first use of the selected-state controls and
code not yet compiled are likely, not shown).

**Not verified:** the tablet (that emulator was not running, and it was not this task's to start); a real finger; a phone's
frame times; TalkBack; a large font size; a 50 MP picture through this host.

### As built: test tags for T10

`pb.blur.kind.<freehand|circle|oval|square|bar|star>`, `pb.blur.effect.<gaussian|pixelate|frosted|solid>`,
`pb.blur.strength`, `pb.blur.size`, `pb.blur.length` (sliders; Length only for a selected oval or bar), `pb.blur.colour.<0..8>`
(`CoverPalette`'s order), `pb.blur.delete`, `pb.blur.done`, `pb.blur.caution`, `pb.blur.hint`, and over the picture
`pb.blur.selection` (the selected area's bounds), `pb.blur.rotateHandle` (48 dp, centred on the knob), `pb.blur.notice`. They are
`BlurTags` in `BlurTool.kt`, public. The kinds are on the panel only while nothing is selected: press Done first. Freehand
and Gaussian 50 are the start; the kind and the style last used are kept for the process, so a case that needs a certain
one must choose it. A tap needs no wait, but a drag that must be a drag has to pass 8 dp.

## 9. Surprises and discoveries

- A picture-in-place panel needs every state one height: the kinds' row and Delete/Done are one 56 dp slot, and Length's slot
  holds a hint for the kinds that have no length. `ColourRow` keeps nine colours on one line only at 360 dp of its own
  width, so it is the one row without side padding.
- A host that outlives the tool's session (a recreate) keeps its proposal. The session therefore calls `finishPending` when
  it leaves the composition: a drag is dropped, a slider's value is kept.
- Lifting after fast moves can leave a spike of a few px at the end of an outline: the last resampled move overshoots
  and the release comes back. Harmless; not smoothed.
- `Fixtures.large8160x6120Jpeg()` needs an instrumentation, so a debug host started by `device.mjs host` cannot use it.
- `device.mjs host --no-build` often printed "QUALIFY no PB_HOST ready line within 20 s" although the host was up and
  usable each time. Cause not looked into.

- A composition with no window runs in a JVM test (`BlurProbeTest`): a `Recomposer`, an applier with no nodes, and a stand-in for
  `android.os.Trace` in the test sources, since the SDK stub throws.

## 10. Decision log

- **2026-12-24 (M6). `CoverGeometry.freehand` uses its long side for two things,** the least area and the least distance between
  points (0.1%). Both are now a share of what is in sight, so an outline drawn on a crop or zoomed in keeps the points it was
  drawn with; at fit on an uncropped picture nothing changes. It is never more than the source's long side, so nothing accepted
  before is refused now.
- **2026-12-24 (M6). Size's least for a small area is remembered** for the area whose Size was moved last, not worked out from
  its size alone: else the slider would jump on the lift and the first size be out of reach. Lost when another area's Size is
  moved, an area is added or the tool is left; the least is then the area's size at that time, or 2%.
- **2026-12-24 (M6). Choosing the effect the selected area already has does not touch the last used style either.**
- **2026-12-23. A new Bar is half the picture's short side long** (an eighth across, length 4), not a quarter across:
  §5's share read literally made it as long as the whole side. The other shapes keep §5's quarter.
- **2026-12-23. A new shape's size is a share of the part of the picture in sight,** not of the whole. At fit the two are the
  same; zoomed in on a number plate, a quarter of the whole picture would fill the screen. Still at least the slider's 2%.
- **2026-12-23. A tap elsewhere places another shape even while one is selected,** as BL-3 and §15.2 are worded (Markup
  only lets go there). Several faces are then one tap each; Done lets go without placing. **Replaced by M5, below.**
- **2026-12-23 (M5). With an area selected, a tap away from every area lets go of it and places nothing;** with none selected it
  places the chosen shape. The orchestrator's change, after a first-time user got a second area while trying to let go: one
  tap must not mean two things by which kind is chosen, and an area nobody asked for, on a picture about to be shared, is
  the wrong way to err. BL-3 ("with a shape chosen, a tap on the picture places it there") is now read as the tap made with
  nothing selected, which is when the panel shows the kinds and says "Tap the picture to place the shape". Lost: several
  faces at one tap each; each further one now costs a tap more. A tap within 12 dp round the selected area still counts as on it.
- **2026-12-23. With an area selected, Delete and Done stand where the kinds were,** as in Markup. With none selected, Size
  and Length are not offered (a new shape starts at the default size); effect, strength and colour are.
- **2026-12-23. New shapes are placed upright on the screen,** whatever turn, flip or straighten the picture has; turns and the
  snap are judged on the screen as well, through the host's matrix.
- **2026-12-23. An outline is cut to the picture's edge** when it closes, so a finger may go round a corner of the picture from
  outside. What it covers does not change; its centre, for Size and the turn, is then that of the part on the picture.
- **2026-12-23. The Size and Length sliders are even by ratio,** so small sizes can be set as finely as large ones.
- **2026-12-23. The kind, like the style, is kept for the process,** beyond what BL-5 asks.

## 11. Contract change requests

None.

## 12. Outcomes and retrospective

BL-2 to BL-5 and the tool's part of BL-6 to BL-8 are built and checked as the table says, on the emulator, through injected
input. What stands open is under "Not verified" in Progress. The tool is not in the app yet: T10 adds `blurTool()` to the
editor's list.

M5 (after the stranger's pass): a tap away from every area lets go of the selected one and places nothing; evidence under Progress.
M6 (review round 1): findings 6 to 9, 10 for Size, and 14 confirmed and repaired; 10 for Length and Strength not confirmed.
Not verified for M5: a large font size (the hint is cut after two lines), a real finger, dark colours, the tablet.
