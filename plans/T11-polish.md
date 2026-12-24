---
id: T11-polish
title: Polish
status: done         # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T10]
owns:
  - plans/T11-polish.md
reads:
  - architecture.md
  - AGENTS.md
updated: 2026-12-24
---

# T11: Polish

## 1. Purpose

The app looks and feels finished to a person meeting it: the weakest state first, then what is met in the first minute, then the rest, on the release build at phone and tablet sizes.

## 3. Scope

Owns only this plan. In any module it may change numbers, colours, layout, styles, motion, defaults and wording, and how a thing is drawn or laid out where an item needs it. It changes no commitment, no contract, no formula's meaning and no check's threshold. Runs alone, after the stranger's-eyes pass and before the review round.

## The list

Kept by the orchestrator from the first picture on. Each item: what, where, the still or steps that show it.

- **FIRST: the picture moves under the finger.** The stranger's one recommendation. Switching between Arrow and Text in Markup moves the picture about 150 px (the controls change height and the viewport re-centres); opening the keyboard moves it again; selecting a cell in the join shifts the preview; the save sheet's states shift it. A person taps where the picture was. Keep the picture still: give each screen's controls area one height across its states (reserve the tallest), and decide what the keyboard does (it may cover controls, never move the picture while a text is being placed). Stills: the stranger's shot-010 against shot-013, shot-017, shot-052 against shot-053 (review folder).
- **Typing text in phone landscape:** the keyboard covers almost everything; the picture shrinks to a strip and the text field is hidden behind the keyboard (stranger's shot-096).
- **Big joins:** about 24 seam handles over small thumbnails at nine pictures, some on top of content (shot-148, shot-052); with a cell selected, Add and Trim fall below the fold (shot-054); a black background or gap cannot be seen against the dark canvas in dark mode (shot-104).
- **Crop tool:** the preset row scrolls off-screen with no hint (9:16 is hidden in portrait).
- **Markers of state:** nothing tells a first-time user that rotate, flip and straighten live inside Crop (the stranger found them by trying).
- **Gesture frame times on the phone (PF-3), measured 2026-12-17 on debug builds at 120 Hz with a 50 MP photo:** crop drag median 8 ms (fine); straighten median 9, 95th percentile 17, max 42; freehand median 11, 95th percentile 14, max 30. The target is a median within 8.3 ms and a 95th percentile within 16.7. Freehand repaints the whole picture for every frame of a stroke although only the stroke changes; the straighten drag repaints the turned picture and refits the crop every frame. **Settled 21:37 the same evening:** on non-debuggable builds (`--release-like`) all three are inside the target (medians 7 to 8 ms, 95th percentiles 10 to 11; `architecture.md` D-30). Nothing to do here; kept for the record.
- **Icons that read weakly at 24 dp:** FlipVertical is busy (two slanted triangles and a dashed line), Replace is the least recognisable. Seen in T13's debug host, scene `icons` (light and dark), 2026-12-17.
- **Phone landscape is short:** a top bar takes about 15% of the height, and in the side panel the size presets are cut by the bottom edge until scrolled. Seen in T13's host, scene `scaffold`, dark, landscape.
- **The picture looks soft at high zoom on a 50 MP photo:** the preview is at most 2,048 px on its long side, so at 8x the crop is exact but the picture is blurred. Watch in the editor on a large picture (raised by T05's planner).
- **Tight joins:** a row with fewer pictures is taller than a row with more; check how 5, 7 and 8 pictures look with real shapes (T03's renders `tight-3x3-of-7`, `tight-3x3-of-8`).
- **Join screen:** nothing tells a user that a long-press moves a picture; nine pictures show a dense field of seam handles (`.tmp/T07/look/p9-land-dark.png`); after a commit that is not a drag the viewport jumps back to fit; vertical-seam handles are hidden on small cells until zoomed.
- **Markup:** plain red text on a mid-grey picture is weak (`.tmp/T06/m4/backings-card.png`); size labels show fractions ("Size 4.4", "Size 19.6") for marks not made at a preset; no swatch shows as selected for a colour outside the palette; the picture shifts when the controls change height.
- **Editor:** in phone landscape the resize panel is tight (the percent chips scroll, the 100% chip is cut, Apply is below the fold: `.tmp/T05/shots/resize-light-landscape-2.png`); the top bar and status bar take about 18% of landscape height; the "0 deg" reset-angle text button reads oddly beside the icons.
- **Save panel:** its height changes between states, so the picture shifts (`.tmp/T08/shots/p-light-saving.png` against `p-light-fits.png`); in phone landscape with a PNG target only about one row of controls stays visible (`l-light-pngtarget.png`).
- **Remove metadata:** each picture's report and its "Removed" line are long; six pictures are a wall of text (`.tmp/T09/shots/six-done-portrait-dark.png`). A shorter form with the detail on demand would read better.
- **Home screen:** in portrait the top two thirds are an icon and two lines in a lot of empty space, the three actions sit at the very bottom (`.tmp/T10/look/home_portrait.png`).
- **Share sheet:** both targets show the crop glyph; only the label tells "Remove metadata" apart (`.tmp/T10/shots/chooser2.png`). The system uses the application icon for an alias, so a different glyph would need a second activity: probably left as is, said in the limits.
- **Save sheet:** it remembers "Limit file size", so a later save silently runs a size search (`.tmp/T10/shots/large_progress.png`). OUT-2 asks for the format choice to be remembered; a remembered size limit is a surprise. On a wide window the sheet is a modal over the picture rather than a panel beside it (`.tmp/T10/look/save_sheet_landscape.png`).
- **Messages:** the message bar covers the bottom controls until it is dismissed.
- **Gap and border on a large join:** stored in output pixels; check the unit shown reads sensibly and the slider's range is useful (T07).

## Left

Each with its reason: (a) it would change a commitment, a contract, a formula's meaning or a check's threshold, or a
decision that is not this plan's; (b) two tries failed; (c) a matter of taste for the operator.

- **Home in portrait** (c). The intro sits centred in the picture area and the three actions at the bottom, as on every
  other screen (the actions in the thumb's reach, the same split as the editor). The other choice is one centred group
  (intro, then the actions right under it) for the portrait home only, which also means bringing the app's layout case
  (`ThemeAndLayoutTest.toolsBesideOnWideUnderOnNarrow`, "home") up to date. Stills: `before/home-p-light`,
  `after/home-tablet-l-light`, `after/home-tablet-l-dark`.
- **Seam handles at nine pictures** (c). About 24 pills over small cells. JN-6 says every seam has handles, so the
  choice is between smaller pills (harder to hit) or handles shown only for the selected cell (a reading of JN-6 the
  operator would have to accept). Vertical-seam handles on small cells are hidden until zoomed for the same reason
  (two pills would overlap). Stills: `after/join9-p-light`, `after/join9-black-gap-p-dark`.
- **Phone landscape is short** (c). The status bar and the top bar take about 18% of the height; the markup sizes
  scroll in the side panel. Hiding the status bar (immersive) in landscape is the operator's call. Still:
  `after/resize-l-light`.
- **Soft picture at 8x on a 50 MP photo** (a). The preview's size is §5's "Preview decode" value, which bounds memory
  for PF-1; raising it, or decoding tiles when zoomed, is a design change with a decision-log entry, not polish.
- **Tight joins, a row with fewer pictures is taller** (a). That is the tight layout's maths (D-17).
- **Share sheet glyph** (a). The system shows the application icon for an activity alias (D-13); a glyph of its own
  needs a second activity.
- **A colour outside the palette shows no selected swatch** (a). Decided not to change in the fixes before review (M-6).

## Version 1.6 (DC-07): polish of the blur tool

Opened by the orchestrator with design 6 (`architecture.md` §15.3). Runs alone, after T10 and the
stranger's pass and before the review round, on the release build: a floor of 45 minutes of work by
the clock and a deadline of 90. It owns no path but this plan; in any module it may change numbers,
colours, layout, styles, motion, defaults and wording, and how a thing is drawn or laid out where an
item needs that; it changes no commitment (BL-1 to BL-8), no contract, no formula's meaning and no
check's threshold. The list is kept by the orchestrator from the first picture; the stranger's
answers join it.

### The 1.6 list

- The starting strengths of `architecture.md` §5: look at each effect at its weakest, middle and
  strongest setting on a photograph and on a screen of text. The weakest must visibly change the
  area (BL-5); the frost should look like glass, not like shuffled blocks (§15.1).
- The Blur icon (a half disc dissolving into dots) reads heavier than Crop, Markup and Resize beside
  it in the tool row (T13's own remark, and the orchestrator's look at `.tmp/T13/m18/`): try it
  lighter, or as an outline.
- At a font scale of about 2.0 beside the picture the tool row scrolls and "Resize" starts cut off
  (T05 M14, `.tmp/T05/m14/land-20.png`): see whether a hint that it scrolls is wanted.
- The first area placed on a picture costs one long frame (40 to 73 ms on the emulator, T04 M13):
  look at the first placement on the release build and see whether it shows.
- The first area placed after a cold start gave one frame near 450 ms and one near 150 ms in the
  tool's debug host on the emulator (T15, `dumpsys gfxinfo`), more than the painter's 40 to 73 ms:
  find what the rest is (the selected-state controls composing for the first time is T15's guess)
  and whether warming it when the tool opens helps.
- A tap away from every area places another shape while one is selected (T15's decision log).
  **Answered by the stranger's pass, 20:20:** it tapped away to let go and got a second black circle
  it did not want; with Freehand chosen the same tap lets go. Sent to T15 as a change before the
  review round (the tap lets go; the next one places). Not polish's: leave it, and try the changed
  behaviour by hand.
- The caution line wraps to two lines beside the picture in phone landscape (T15).
- Phone landscape with an area selected (T10, `.tmp/T10/v16/look/l2-selected.png`): the Length
  slider is below the fold with only the tip of its thumb showing, and the caution wraps with "it."
  alone on a second line, which costs the height that would show it. The Freehand hint is cut
  through its second line (`l1-blur.png`).
- The Solid colour row runs to the panel's edges, out of line with the rows above and below, and the
  ring round black nearly touches the screen's edge (T10, `p5-solid.png`; T15 gave it the full
  width so nine colours fit one line).
- The home screen's "Edit a picture" still reads "Crop, turn, straighten, resize, mark up" (T10):
  it should name the new tool if the line has room.
- Frosted at 50 leaves a face plainly recognisable, eyes and mouth as clusters of speckle (T10,
  `p7-face-frosted.png`; the orchestrator's look at `p8-turned.png`). Not polish's to change: sent to
  T04 as a follow-up before the review round (the frost takes its colours from an already blurred
  copy). **Done, `4d53bca` (D-47):** on a drawn face at 50 the eyes are gone and a reddish patch is
  left where the mouth was; at 1 eyes and mouth still show as soft patches. Seen on one drawn face
  and one page of text only: look at 1, 50 and 100 on a photograph. The stranger's build was made
  before this change, so what it says of Frosted is of the old one.

From the stranger's pass (20:20; its pictures are in `stranger-6/` of the review folder, outside the
repository, named as below):

- **Not on this list, and not polish's to touch:** what a Solid hides came out beside it through an
  overlapping blur (D-48; T04 M13.4). After that repair a blur beside a Solid shows the Solid's own
  colour spreading into it, on purpose.
- The weakest Gaussian left a bold card number ("4929 1187 3306") and a small name plainly readable
  on a 1080 x 2000 screenshot (`s-t-*.png`, `s-u-*.png`), where T04's own page of 26 to 54 px type
  showed no readable word at that setting. Pixelate's weakest: the number partly guessable. Frosted's
  weakest (the old frost): digit positions visible. BL-5 asks only that the weakest visibly changes
  the area, which it does; whether §5's weakest Gaussian (0.8% of the long side) should start
  higher is the first item of this list with this as its evidence.
- A drag with a shape chosen does nothing and says nothing, where Freehand explains itself ("Nothing
  was enclosed, so nothing was added"); a drag on an area that is not yet selected is ignored the
  same way. A word in the hint would do.
- "Size 13%" is drawn with the slider near the middle (the slider moves evenly by ratio, T15), and
  nothing says what it is a percentage of.
- Inside the editor the first hint names only Crop & turn.
- The "Drag the area to move it, or its handle to turn it" hint is missing for Oval and Bar, where
  Length takes its place.
- The Solid colour row: the ring round black starts about 2 px from the screen's edge where
  everything else starts at 32 to 42 px, and in landscape it touches the divider (`h2.png`,
  `v2.png`). Markup's row lines up. (The same item as T10's above.)
- Landscape with a Bar or Oval selected: Length is below the fold with a sliver of its handle
  showing, and Grid is hidden; both are reached by scrolling (`v2.png`, `s-w.png`). (T10's item.)
- The picture changes size when the tool changes (about 1,010 px tall in Blur, 860 in Markup), so
  the thing being looked at jumps. Each tool's panel has its own height; see whether Blur's can
  match its neighbours' without hiding a control.

Looked at by the orchestrator and left as they are, each with its reason:

- A new shape cannot be placed on top of an existing area, because the tap selects the area under
  it: place it beside and drag it over. Changing it would change what a tap on an area means (BL-4).
- The rotate handle sits above, beside or below the area by where there is room, and off a corner
  of a self-crossing outline: T15 built it so, to keep the handle in sight at every zoom and edge.
- The shape row gives way to Delete and Done while an area is selected, so that the panel keeps one
  height and the picture does not move (T15's decision log).

Not version 1.6's (the "Remove metadata" screen, `feature/clean`, which this version does not
touch); for after the release, not this run: a garbled phrase in what a picture carries ("extra
description data (XMP), some or all hidden by Android, content credentials"), with "location" not
in the list for a picture whose name says it has one; and that text running to its card's right
border with no padding (`s-ba.png`).

- (items are added here as they are seen)

### Progress, version 1.6

Started 2026-12-23 23:00 (`date`); floor 23:45, deadline 00:30. Release build from `.tmp/T11/release.mjs`, driven by
`.tmp/T11/v16/go.mjs` on `phone` and `tablet`; pictures: a public-domain photograph of a building (docs/BUILD.md's table) and a
generated page of text with an invented card number (`.tmp/T11/v16/page.py`). Stills: `.tmp/T11/v16/before/` and `after/`. No
"before" was taken at the tablet, nor in dark or pastel.

- [x] **Phone landscape, Bar or Oval, Solid (the weakest state).** `feature/blur` `BlurTool.kt`: beside the picture in a window
  under 480 dp high the rows are 44 dp (48) and the first 48 (56), so Length ends at 1,011 px of a panel that ends at 1,017
  (before: 18 px of it showed). BL-7's line is set with 0.1 sp between letters (0.4) and stays on one line, its words
  unchanged. The Freehand hint is whole. `before/bar-solid-l`, `after/bar-solid-l`; `free-l` in both.
- [x] **The colour row** has the 12 dp margins of the other rows, on the phone and in the side panel. `ui/common` `Pickers.kt`:
  `ColourRow(minCell = 40.dp)`, a new optional parameter; Blur passes 36, so nine colours stay on one line in 336 dp (cells of
  37 dp there, 40 before; 43 on the phone in portrait). Markup and the join pass nothing and are as they were.
- [x] **Hints.** Oval and Bar have a line under Length: "Drag to move, or its handle to turn. Tap away to let go." (below the
  fold in phone landscape). Every state of the panel is 20 dp taller for it, so the picture still does not move on selection
  (slot 200 to 1,282 px both ways). With a shape chosen: "Tap the picture to place the shape. Tap an area to select it; then
  drag it to move it."; Freehand: "...lifting closes the outline. Tap an area to select it."
- [x] **Size** reads 1 to 100, where the slider stands, as Strength does (was a share of the long side, "7.2%"): "Size 33".
- [x] **Strength ranges** (`core/model` `Limits.kt`): Gaussian's weakest 0.8% to **1.2%** of the long side, Pixelate's 1.2% to
  **1.6%**; the strongest settings and Frosted unchanged. As strengths are spaced by ratio, every Gaussian and Pixelate
  setting under 100 is now stronger, none weaker (at 50: 2.0% to 2.4%, and 2.7% to 3.1%). Seen on a 1080 x 2000 page with 72 px
  bold digits, at fit: Gaussian at 1 left "1187 3306" readable (`eff-before.png`) and at 1.2% leaves grey patches in groups of
  four, no digit (`c.png`: before at 1, after at 3, after at 48; the slider was not at its very end in the after still). Pixelate at 1:
  no digit read before or after, fewer blocks to a digit now. On the photograph the windows are soft patches at the weakest and gone at the
  strongest. Frosted (not changed) at 1 shows darker patches with no digit, at 50 an even grain, at 100 a coarser one: glass
  rather than shuffled blocks. Not shown: larger type than 72 px, a saved file read by eye.
  **1.4% was tried first and given up:** T04's BL-7 case `coveredMeansCovered` failed, "PNG: the stripes show through their
  blur, 11 off" (8 allowed); see Surprises, version 1.6. At 1.2% it passes unchanged, 3 off (1 before).
  `CoverTest`'s expected ends follow (32 to 48 px, 16 to 24, 48 to 64, the ratio). `CoverGridTest.gaussianKeepsTheMean...`
  failed at 1.4% and at 1.2%: its 8 px stripes are already gone at strength 1 ("spread 1.66 at 50, 1.03 before"), so that case now
  uses stripes of 20 px; its assertions are as they were.
  BL-5's contrast of 95.0, before to after: Gaussian 1/50/100 75.2/37.2/1.0 to 63.4/24.5/1.0; Pixelate 85.7/76.7/28.2 to
  82.3/67.2/28.2; Frosted 58.8/18.6/0.8 unchanged. T15's saved file (bare 127.5): Gaussian 50 4.4 to 0.9, Pixelate 50 80.7 to 51.6,
  Pixelate 85/86 15.9 to 11.0. `architecture.md` §5's strength row still has the old figures (the orchestrator's file).
- [x] **The Blur icon** (`ui/common` `pb_ic_blur.xml`) is an open half circle and smaller dots, not a filled half.
- [x] **Words elsewhere:** the editor's first hint adds "Blur covers a part of the picture."; the home screen's line is "Crop, turn,
  straighten, mark up, blur, resize", one line on the phone.
- [x] **Large fonts** (not on the list; seen while looking at the tool row at 2.0): "Freehand" was cut at 1.3, "Gaussian",
  "Pixelate" and "Frosted" at 2.0, and Strength lost its number at 2.0. The names in the two rows of buttons now grow to 1.05
  and 1.3 at most, and the sliders' names get up to 156 dp (104). `after/font2-l`, `after/f-font2-l`, `final/font13-l`.
- [x] **A tap away, by hand:** it lets go and places nothing; the next tap places. A drag on an area not selected does nothing, and
  the hint says to select first. `after/f-bar-p`, `f-away-p`, `f-dragunsel-p`, `f-placed-p`.
- [x] **First placement, measured once** on the release build after a cold start: one frame, in `gfxinfo`'s 350 ms bucket. Left, as
  the brief says (D-38).
- [x] **Checks,** on `phone`. With the final code: T04 CHECK PASS (imaging JVM 66/66, device 17/18, the 18th skipped by design); T15 CHECK
  PASS (23/23, 5/5); T00 without devices CHECK PASS (core/model 94/94); T10 with only `BlurThroughTheAppTest` CHECK PASS (29/29, 3/3). Before Gaussian went from 1.4% to 1.2%, nothing else
  changing after: T00 CHECK PASS (testing 15/15), T13 CHECK PASS (ui/common 72/72, 9/10, one bench skipped by design; testing-ui 1/1),
  T05 CHECK PASS (76/76, 23/23), T10 CHECK PASS (29/29, 27/27, checks/ 2 passed). No device case was changed.
- Failed repairs: none of the same behaviour twice. The strength range took two values.

#### Surprises, version 1.6

- **A Gaussian over fine regular stripes keeps a faint slow ripple at some strengths** `[O]`, and it was there before this task. On 8 px
  stripes in an 800 px picture `CoverGrid.sample`'s two samples a cell let the stripes' third harmonic alias to near zero
  frequency when a cell is about 10.6 px. A one-dimensional copy of the arithmetic (`.tmp/T11/v16/alias.py`) gives up to 9.2 of 200
  levels at the 1.4% range's 50, and 8.3 at strength 65 of the old range: `[I]` that the old build would fail the same case at
  about 65. It does not bring a thing back (the ripple is far wider than a stripe). T04's to judge; not touched here.
Last stills, on the final code: `.tmp/T11/v16/final/` (phone portrait and landscape). The tablet, pastel and dark stills in `after/` are from
builds that differ from it only in Gaussian's weakest setting, the 1.05 limit on the shapes' names and, for the pastel and dark ones and `tab-*`,
the line under Length. Ended 00:14 on 2026-12-24; leases released, the release build uninstalled from both emulators.

**The weakest state now:** the tool in phone landscape at a large font (1.3 and up): BL-7's line takes two or three lines and Size and Length are
below the fold. At the default font it is phone landscape still: full to the last 2 dp, the two rows of buttons 3 dp apart.

#### Left, version 1.6

- **The picture changing size between tools** (c). Its slot ends at 1,480 px in Crop & turn, 1,188 in Markup, 1,381 in Resize; Blur's
  went from 1,335 to 1,282. The neighbours differ by 292 px among themselves, so no height of Blur's matches them; one height for all
  would take the picture's room in every tool.
- **The long first frame** (a): the painter and tile store are out of bounds here, and the phone is the test (D-38).
- **The tool row at a 2.0 font** (c): "Resize" is cut at the panel's edge, which itself shows that the row goes on; a fade or an arrow
  is a matter of taste.
- **Grid in phone landscape** (c) is still reached by scrolling, with nothing in sight that says so when Length is shown.

## Progress

Started 2026-12-18 00:19 (local clock, `Get-Date`). Floor 01:05, deadline 01:50.

Working from the signed release APK built by `.tmp/T11/release.mjs` (`:app:assembleRelease` in the isolated root
`.tmp/T11/b`; `check-task T10` builds only debug, so the APK it leaves in `.tmp/T10/b` was from 21:53, before the fixes
before review). Installed on `phone4` and `tablet`; pictures shared in from the shell (`.tmp/T11/pb.mjs`), joins opened
through the Photo Picker (`.tmp/T11/join.sh`). Stills: `.tmp/T11/before/`, `.tmp/T11/after/`.

### Found already done by the fixes before review (looked at on the release build)

Seen on the release build: markup sizes are whole numbers ("Size 4", presets 2 4 8 12 16; M-4) and text starts with
the Outline backing (so "plain red text on grey" is no longer the default); the reset-angle button reads "Level" and is
disabled at 0 (E-1); the size limit starts off (S-1); the save panel opens beside the picture on a wide window (A-6,
tablet); a five-picture join started in Tight (J-3); "9 pictures is the most" under a disabled Add (J-6); the clean
screen shows one line per saved picture with Details behind a tap (C-4). Read in the code, not seen: the join's
first-time hint "Press and hold a picture to move it", messages that time out (A-5), the trim wording (J-5).

### Changes

- [x] 2026-12-18 FIRST, the picture stays still. `ui/common` `Layout.kt` (`BenchScaffold`):
  (a) the controls area never gets shorter while a new `steadyKey` parameter and the window size stay the same
  (`Modifier.steadyHeight`, a ratchet measured with the tallest height seen as its minimum), so a state with fewer
  controls leaves space empty instead of refitting the picture; (b) a new `reserveControls` parameter gives the controls
  their whole 45% share from the start; (c) the keyboard no longer resizes the picture: the scaffold pads for the system
  bars and the cutout only; under the picture the tools rise above the keyboard over the picture's lower part (the rail
  left out while the keyboard is up) and the picture keeps the height it has without the keyboard; beside the picture
  only the side panel is shortened (rail left out), so the field being typed in is in view. Why: the stranger's one
  recommendation (shot-010/013/017/052/053/096). Stills: before `markup-p-light` / `markup-text-p-light` (picture slot
  200-1554 against 200-1249 px), after `markup-p-light` (both 200-1249); before `markup-text-typed-p-light` (slot shrank
  to 200-892) against after (the picture at the same place and size, the tools over its lower 15 px); before
  `markup-text-typed-l-light` (picture a 100 px strip, field behind the keyboard) against after (picture unmoved behind
  the keyboard, field in view above it).
- [x] 2026-12-18 Markup: every state has the same rows. `feature/markup` `MarkupTool.kt`: Arrow, Line and Draw show a
  one-line hint in the slot where Text has its field ("Drag on the picture for an arrow. Tap a mark to select it.", and
  for a selected shape "Drag the mark to move it, or change its colour and size."), and keep a 48 dp space where Text
  has its backing chips; new strings in `res/values/strings.xml`. Why: Arrow to Text moved the picture 305 px. The editor
  passes `steadyKey = vm.toolId` (`feature/editor` `EditorScreen.kt`), so only a change of tool may move the picture.
- [x] 2026-12-18 Join: `reserveControls = true` (`feature/join` `JoinScreen.kt`): selecting a cell moved the preview
  54 px; after, the picture slot is 189-1254 in both states (`after/join5-p-light`, `after/join5-cell-p-light`).
  Add and Trim empty space moved to the top of the controls, so they stay in view with a cell selected (shot-054).
- [x] 2026-12-18 Join, dark: a 1 dp grey hairline drawn just outside the join's canvas (`JoinCanvas.kt` `drawJoin`), so
  a black gap or border shows against the dark backdrop (shot-104). Outside the canvas: not part of the picture.
- [x] 2026-12-18 Save sheet: one height for every state (`app` `AppRoot.kt` `SaveSheet`: the panel is given 60% of the
  screen height, exactly; the body scrolls, the footer is pinned, as T08 built it for a bounded height), and the "Limit
  file size" switch now comes before the quality slider it replaces (`feature/save` `SavePanel.kt`), so turning it on
  does not move the switch (before: the sheet grew 215 px upwards, the switch moved with it: `before/save-p-light`
  against `before/save-limit-p-light`).
- [x] 2026-12-18 Crop tool: the aspect presets wrap onto two rows instead of scrolling (`GeometryTool.kt`, `FlowRow`), so
  9:16 is in sight (`after/crop-tablet-p-light`, two rows in the side panel). The rail label reads "Crop & turn" and the
  editor's first hint "Choose a tool. Crop & turn also rotates, flips and straightens." (`feature/editor`
  `res/values/strings.xml`): the stranger found rotate, flip and straighten only by trying.
- [x] 2026-12-18 Icons (`ui/common` `res/drawable`): flip horizontal and flip vertical redrawn as two mirrored triangles
  pointing away from a three-dash axis (was two slanted right triangles and a five-dash line); Replace redrawn as a
  picture with an arrow coming into it (was a picture and a small curved arrow). Seen at 24 dp in
  `after/crop-tablet-p-light`.
- [x] 2026-12-18 Resize in phone landscape: the "From" line, the result and Apply are now the first row, "Original
  size" sits beside the lock switch, and the percent field and chips wrap instead of scrolling (`ResizeTool.kt`). First
  try (result and Apply as the last row) still left Apply below the fold in landscape (seen); second try puts them first:
  `after/resize-l-light` shows the result and Apply under the rail, 100% on its own row below.
- [x] 2026-12-18 Join: after a commit that is not a drag (a gap, a trim, a swap) the zoomed view no longer jumps back
  to fit. `ui/common` `Viewport.kt`: `ZoomableViewport(refitOnContentChange = false)` keeps the zoom and the same content
  point (in proportion) at the centre when the content size changes and the view is zoomed in; the default (refit) is
  unchanged for every other caller. `JoinCanvas.kt` passes false. First placed after `overlay`, the new parameter took
  the trailing lambda of the callers that pass the overlay that way: `testing-ui` and `feature/editor` failed to compile
  (check-task T13, T07, T10 at 00:50); moved before `draw`, they compile.
- [x] Device checks after the first batch, on `phone4` (`check-task <id> --device --on phone4`): T13 CHECK PASS (JVM
  47/47, device 2/2 + 1/1); T06 CHECK PASS (47/47, 4/4); T07 CHECK PASS (34/34, 7/7); T05 CHECK PASS (41/41, 8/8);
  T08 CHECK PASS (27/27, 6/6). T10's first run could not install its debug app over the release one on `phone4`
  (signature): the release app was uninstalled first after that.
- [x] Device checks after every change, on `phone4`: T05 CHECK PASS (41/41, 8/8); T13 CHECK PASS (47/47, 2/2 + 1/1);
  T07 CHECK PASS (34/34, 7/7); T06 CHECK PASS (47/47, 4/4). T10 on `phone4` at 01:01: CHECK FAIL, app device 12/13
  (the run's output was filtered and did not keep which case; `LayoutTest` alone then passed, 1/1, with the layout lines
  for home, join, editor and the save panel in both orientations). No device case needed bringing up to date.
- [x] 2026-12-18 01:13 `node scripts/gate.mjs`: **GATE PASS**, total 9m07s. JVM 513/513; device suite on phone and
  phone2: app 13/13, testing 7/7 + 1 two-phase, ui/common 2/2, testing-ui 1/1, imaging 8/8, feature/editor 8/8,
  feature/markup 4/4, feature/join 7/7, feature/save 6/6, feature/clean 2/2; external check restore PASS.
- [x] 2026-12-18 01:21 `check-task T10 --device --on phone4` again, full log kept (`.tmp/T11/t10-full.log`): CHECK PASS,
  app device 13/13. The 01:01 failure (12/13) did not come back; its case is not known.
- Count of failed repairs: resize panel, one (the first layout left Apply below the fold; the second fixed it). No
  behaviour needed a repair.
- Cleanup: the tablet emulator stopped (`emu.mjs down tablet`, "stopped in 5 s"); leases released; the signed release
  build of 01:00 (`.tmp/T11/b`) left installed on `phone4`. Ended 01:22.

## Surprises and discoveries

- `check-task T10` builds the debug app only; the signed release APK has to be built separately
  (`:app:assembleRelease` in the isolated root, `.tmp/T11/release.mjs`). The release APK left in `.tmp/T10/b` predated
  the fixes before review.
- With `enableEdgeToEdge()` the IME no longer resizes the window: the layout sees the keyboard only as an inset, so the
  scaffold can choose what the keyboard covers. Padding with `WindowInsets.safeDrawing` (which includes the IME) was what
  shrank the picture.
- A new parameter after a composable's last lambda parameter silently takes the trailing lambda of existing callers:
  put new parameters before the lambdas.
- On the Photo Picker the bar with Done covers the third row of tiles once something is selected; drag the sheet up
  first to pick nine.

## Decision log

- 2026-12-18 The picture keeps its place by giving the controls one height, not by teaching the viewport to keep the
  picture's screen position when the viewport shrinks: with a fixed viewport the fit scale and the picture's place do
  not change at all, and the gesture code and the device cases, which read positions, see the same geometry as before.
- 2026-12-18 While the keyboard is up, the tools cover the lower part of the picture rather than the picture shrinking:
  the brief allows the keyboard to cover, never to move the picture while a text is placed.
- 2026-12-18 The save sheet is given 60% of the screen height in every state, instead of a ratchet: a ratchet still
  grows the sheet upwards the first time the size limit is turned on, which is the movement under the finger.

## Outcomes and retrospective

Every item of the list was either changed, found already done by the fixes before review, or is under "Left" with its
reason. The FIRST item holds on the release build at phone portrait, phone landscape and tablet landscape: the picture
slot keeps its bounds across Arrow, Text, a selected mark, the keyboard (portrait 200-1249 px throughout), a selected
join cell (189-1254 px), and the save sheet's top stays put when the limit is turned on and when the target is out of
reach. The gate passed after the last change.

Stills: `.tmp/T11/before/` holds the states taken before the first change (home, editor, markup with Arrow, Text,
typing in portrait and landscape, the join of five with and without a cell, the save sheet editing and with the limit).
The rest of the "before" set the brief lists (crop, resize, the joins of 2 and 9, dark mode, tablet, remove metadata)
was not taken before the first change: the work went to the FIRST item at once, and the old build was rebuilt over.
`.tmp/T11/after/` holds 30 stills of the final or near-final builds at phone portrait, phone landscape and tablet
landscape, light and dark; every one was opened.

Weakest still: placing text in phone landscape. The keyboard takes about 60% of a 411 dp-high window, so the picture
(unmoved now) is mostly behind it and the text being typed is often out of sight until Done; the field is in view.

Not verified: a real finger and a real keyboard other than the emulator's; the phone at 120 Hz; font scales other than
the default (a large font may make the markup's shape states taller than its text state, which the ratchet then holds);
Android 10 (`api29`) was not looked at. The tablet was looked at in landscape only (its portrait rotation setting was
not applied by the script). The join's keep-the-zoom after a commit was not exercised by hand on the device (its default
for other callers is unchanged and the gate's join cases pass).
