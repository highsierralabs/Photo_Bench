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

- **Icons that read weakly at 24 dp:** FlipVertical is busy (two slanted triangles and a dashed line), Replace is the least recognisable. Seen in T13's debug host, scene `icons` (light and dark), 2026-12-17.
- **Phone landscape is short:** a top bar takes about 15% of the height, and in the side panel the size presets are cut by the bottom edge until scrolled. Seen in T13's host, scene `scaffold`, dark, landscape.
- **The picture looks soft at high zoom on a 50 MP photo:** the preview is at most 2,048 px on its long side, so at 8x the crop is exact but the picture is blurred. Watch in the editor on a large picture (raised by T05's planner).
- **Tight joins:** a row with fewer pictures is taller than a row with more; check how 5, 7 and 8 pictures look with real shapes (T03's renders `tight-3x3-of-7`, `tight-3x3-of-8`).
- **Gap and border on a large join:** stored in output pixels; check the unit shown reads sensibly and the slider's range is useful (T07).
