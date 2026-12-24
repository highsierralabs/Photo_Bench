---
id: T15-blur
title: The blur tool
status: draft        # draft | ready | in-progress | blocked | done | abandoned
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
updated: 2026-12-23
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

- [ ] M1 the gestures
- [ ] M2 the controls
- [ ] M3 state and edges
- [ ] M4 on the real painter

Failed repairs to any one behaviour: none yet.

## 9. Surprises and discoveries

## 10. Decision log

## 11. Contract change requests

## 12. Outcomes and retrospective
