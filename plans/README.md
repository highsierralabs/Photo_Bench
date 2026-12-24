---
owns: [architecture.md, AGENTS.md, CLAUDE.md, docs/GOVERNANCE.md, docs/RUN_LOG.md,
       docs/BRIEF.md, .gitattributes, .gitignore, .githooks/**, plans/README.md]
---

# Plans

One plan per task of `architecture.md` §8. The frontmatter above lists the files that
belong to the run itself (RUN): only the orchestrator edits them, and their commits open
with `RUN: `. Status lives only in each plan's frontmatter.

| Plan | Delivers | Needs |
|---|---|---|
| [T00-foundation](T00-foundation.md) | The Gradle build with every module, the contracts, test fixtures, the gate, the per-task check and the device scripts | |
| [T01-geometry](T01-geometry.md) | Crop and straighten maths, resize arithmetic | T00 |
| [T02-meta](T02-meta.md) | The metadata report and the lossless stripper for JPEG, PNG and WebP | T00 |
| [T03-join-layout](T03-join-layout.md) | Join layout maths, seam trims, the cap, empty-space detection | T00 |
| [T04-imaging](T04-imaging.md) | Decode, preview, the document painter, export, the size search, saving, the session store | T00 |
| [T05-editor](T05-editor.md) | The editor screen: crop, rotate, flip, straighten, resize, undo and redo | T00, T01, T04 |
| [T06-markup](T06-markup.md) | Text, arrows, lines and freehand, on screen and in the saved file | T00, T04 |
| [T07-join-screen](T07-join-screen.md) | The join screen | T00, T03, T04 |
| [T08-save](T08-save.md) | The save sheet: format, quality, target size, the cap notice, Share | T00, T04 |
| [T09-clean](T09-clean.md) | The "Remove metadata" flow | T00, T02, T04 |
| [T10-integration](T10-integration.md) | The app: home, navigation, share targets, session restore, the release build, end-to-end tests | T01 to T09 |
| [T11-polish](T11-polish.md) | The polish pass | T10 |
| [T12-release](T12-release.md) | README, the build page, screenshots, the signed APK, notices | T11 |
| [T14-gallery](T14-gallery.md) | **(v1.4)** The gallery of one chosen folder: grid, viewer, selection | T00, T13 |
| [T13-ui-common](T13-ui-common.md) | The shared UI: theme, viewport, scaffold, pickers, icons, the stand-in editor host (cut out of T00; runs in the first wave) | T00 |
| [T15-blur](T15-blur.md) | **(v1.6)** The blur tool: freehand and shaped areas, their effects, the controls | T00, T04, T13 |

Order: `T00 -> T01, T02, T03, T04, T13 (in parallel) -> T05, T06, T07, T08, T09 (in
parallel) -> T10 -> stranger's-eyes pass -> T11 -> review round -> repairs -> confirmation -> T12`.
Version 1.4 (`architecture.md` §14.3): `T00 -> T13, T14 (in parallel) -> T10 -> gate -> stranger's pass ->
review round -> repairs -> confirmation -> T12`.
Version 1.6 (`architecture.md` §15.3): `T00 -> T04, T05, T13, T15 (in parallel; T15's last milestone after T04)
-> T10 -> gate -> stranger's pass -> T11 -> review round -> repairs -> confirmation -> the operator's checkpoint
-> T12`. Each reopened plan has a "Version 1.6 (DC-07)" milestone.

## The working loop every task shares

1. Read `AGENTS.md`, then `architecture.md` §1, §3 and §4, then your plan.
2. Work only inside your plan's `owns` paths. Scratch goes in `.tmp/<task id>/`.
3. Check with `node scripts/check-task.mjs <task id>` (JVM tests and compile for your
   module; add `--device` for your module's device tests on the shared emulator).
4. For anything a person sees: start your module's debug host on the emulator, take a
   screenshot with `node scripts/device.mjs shot`, open it and write down what you saw.
5. Keep Progress, Surprises and the Decision log in your plan current as you go.
