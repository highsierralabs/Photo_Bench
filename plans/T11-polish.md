---
id: T11-polish
title: Polish
status: draft        # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T10]
owns:
  - plans/T11-polish.md
reads:
  - architecture.md
  - AGENTS.md
updated: 2026-12-17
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
