---
id: T14-gallery
title: The gallery (version 1.4)
status: draft        # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T00, T13]
owns:
  - plans/T14-gallery.md
  - feature/gallery/src/**
reads:
  - architecture.md
  - AGENTS.md
  - core/model/**
  - contracts/**
  - ui/common/**
  - testing/**
  - testing-ui/**
  - imaging/**
  - plans/T00-foundation.md
  - plans/T13-ui-common.md
  - plans/T10-integration.md
updated: 2026-12-19
---

# T14: The gallery

## 1. Purpose

A gallery of one folder the user chooses (`architecture.md` §1, GL-1 to GL-8; design in §14):
thumbnails of the folder's pictures and folder tiles for its subfolders, a full-screen viewer,
and a selection, handing pictures to the app's flows as content URIs. Read-only, through
Android's folder picker and a persisted read grant, with no Android permission (PL-3). Asked
for by the operator on 2026-12-19 (DC-06 in `docs/RUN_LOG.md`).

## 2. Context and orientation

- Read `architecture.md` §14 first: the prototype's measurements (§14.1) set the shape of the
  listing. Listing 2,000 files took 2.3 to 3.9 s on the Android 16 emulator and about 60 ms on
  Android 10; thumbnails and opening a file were cheap on both.
- The prototype's code is in `.tmp/proto/GalleryProtoTest.kt` (ignored): how the system folder
  picker is driven with UiAutomator on both Android versions (button texts differ), how the grant
  is taken and how children and thumbnails are read. Use it as a reference, not as code to copy
  blindly.
- The module follows the feature rules of §3.2: `core/model`, `contracts`, `ui/common`; never
  another feature. `imaging` and `testing` only in device tests and the debug host.
- The app (T10) owns the home button, the route, its restore and the wiring to the flows. This
  plan exposes a screen and a view model with callbacks; it never starts a flow itself.

## 3. Scope

In: the folder store (tree URI in private preferences, grant taken and released, checked on
open); the first-run explanation and "Change folder"; the listing with its filter, order and
in-memory cache; thumbnails with a bounded memory cache; the grid with folder tiles; the
full-screen viewer with swipe and zoom; the selection with Join and Remove metadata; saved
state for GL-8; the debug host with a seeded folder; JVM and device tests for GL-2 to GL-8.

Out: the home button, routes, the intake and the flows (T10); icons (T13); video, delete, move,
rename, Share of an original, other sort orders, a search, a disk cache (§1 non-goals, A3).

## 4. Interfaces

Proposed (the executor may refine inside the module; nothing outside it depends on more):

```kotlin
// feature/gallery
class GalleryViewModel : ViewModel   // factory(services, onEdit, onJoin, onClean) or callbacks on the screen
@Composable fun GalleryScreen(viewModel: GalleryViewModel, onBack: () -> Unit,
                              onEdit: (Uri) -> Unit, onJoin: (List<Uri>) -> Unit, onClean: (List<Uri>) -> Unit,
                              modifier: Modifier = Modifier)
object GalleryTags { /* test tags, for this module's tests and T10's */ }
```

## 5. Plan of work

- **M1** The folder store and the listing (pure parts JVM-tested: the filter, the order, the
  folder path below the chosen folder, the cache's replace-only-when-changed).
- **M2** The grid, thumbnails and folder tiles, the first-run explanation and Change folder,
  on the debug host with a seeded folder (2,000 files for the timing case).
- **M3** The viewer.
- **M4** The selection.
- **M5** Saved state (GL-8), the planted faults of §14.4, screenshots in portrait and landscape
  on phone and tablet, light and dark.

## 6. Validation and acceptance

`architecture.md` §14.4, rows GL-2 to GL-8, by this module's JVM and device cases (GL-1 and the
flows' ends are T10's). `node scripts/check-task.mjs T14 --device --on phone`, and the picker
cases on the Android 10 emulator too. Human checks: the grid and viewer looked at in screenshots
at phone and tablet sizes; the speed on the operator's phone goes on the closeout checklist.

## 7. Idempotence and recovery

Device cases seed their own folders with unique names under `Pictures/` and delete them, and
release every grant they took, in `@After`; none depends on files left by an earlier run.

## 8. Progress

- [ ] 2026-12-19: plan written with design 5, awaiting the operator's approval (DC-06).

## 9. Surprises and discoveries

## 10. Decision log

## 11. Contract change requests

## 12. Outcomes and retrospective
