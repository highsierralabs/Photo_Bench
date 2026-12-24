---
id: T14-gallery
title: The gallery (version 1.4)
status: done         # draft | ready | in-progress | blocked | done | abandoned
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
updated: 2026-12-24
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

As built (package `com.highsierralabs.photobench.feature.gallery`; the orchestrator's brief fixed it, T10 builds
against it):

```kotlin
class GalleryViewModel internal constructor(...) : ViewModel() {
    companion object { fun factory(): ViewModelProvider.Factory }   // application from CreationExtras, createSavedStateHandle()
}
@Composable fun GalleryScreen(viewModel: GalleryViewModel, onBack: () -> Unit, onEdit: (Uri) -> Unit,
                              onJoin: (List<Uri>) -> Unit, onClean: (List<Uri>) -> Unit, modifier: Modifier = Modifier)
object GalleryTags {   // ROOT, CHOOSE, CHANGE_FOLDER, GRID, tile(name), folder(name), VIEWER, EDIT, CLEAN, JOIN,
                       // SELECTION_CANCEL, and EXPLAIN, REASON, BACK, TITLE, SUBTITLE, PROGRESS, EMPTY, SELECTION_COUNT,
                       // JOIN_LIMIT, JOIN_HINT, number(name), VIEWER_BACK, VIEWER_TITLE, page(name)
}
```

- `onBack` is called only by Back (system Back or the top bar's arrow) at the chosen folder with no viewer and no
  selection open; the screen's own `BackHandler` closes the viewer, then the selection, then climbs one folder.
- The URIs are `DocumentsContract.buildDocumentUriUsingTree(tree, childId)`, opened with the persisted read grant;
  `onJoin` gets 2 to 9 in the order picked, `onClean` any number in the order picked (or the viewer's one picture).
- The screen keeps the selection after handing it to Join or Remove metadata, so Back from the flow returns to the
  gallery as the user left it (§14.2 "where the user was").
- Inside the module: `GallerySource` (strings in, so the view model is JVM-tested with a fake; the real one is
  `AndroidGallerySource`), `FolderStore` (`PrefsFolderStore`, file `pb_gallery`, one key `tree`), `GalleryModel.kt`
  (the pure rules), `GalleryImages` (thumbnails and screen-size decodes), `GalleryProbe` (timings the device cases read).
- Since 1.4.1 (§13): `GalleryZoom.kt` (the levels, the pinch step rule, the full-frame switch, `AspectMemory`), `ViewStore`
  (`PrefsViewStore`, a second file `pb_gallery_view`, one int key `tile_dp`), `GalleryViewModel.tileDp` / `setTileDp`. The
  public interface above is unchanged.

## 5. Plan of work

- **M1** The folder store and the listing (pure parts JVM-tested: the filter, the order, the
  folder path below the chosen folder, the cache's replace-only-when-changed).
- **M2** The grid, thumbnails and folder tiles, the first-run explanation and Change folder,
  on the debug host with a seeded folder (2,000 files for the timing case).
- **M3** The viewer.
- **M4** The selection.
- **M5** Saved state (GL-8), the planted faults of §14.4, screenshots in portrait and landscape
  on phone and tablet, light and dark.
- **M6** (1.4.1) Pinch to change the grid's columns, the level remembered, full frame at three columns or fewer (§13).

## 6. Validation and acceptance

`architecture.md` §14.4, rows GL-2 to GL-8, by this module's JVM and device cases (GL-1 and the
flows' ends are T10's). `node scripts/check-task.mjs T14 --device --on phone`, and the picker
cases on the Android 10 emulator too. Human checks: the grid and viewer looked at in screenshots
at phone and tablet sizes; the speed on the operator's phone goes on the closeout checklist.

## 7. Idempotence and recovery

Device cases seed their own folders with unique names under `Pictures/` and delete them, and
release every grant they took, in `@After`; none depends on files left by an earlier run.

## 8. Progress

- [x] 2026-12-19: plan written with design 5, approved by the operator (tag photo-bench-design-5).
- [x] 2026-12-19: executor started; public interface fixed by the orchestrator's brief (factory(), GalleryScreen with
  onBack/onEdit/onJoin/onClean, GalleryTags).
- [x] 2026-12-19 M1: `GalleryModel.kt` (filter, order, FolderPath, Selection, ListingCache, ByteLru), `GallerySource.kt`
  (source, store), `GalleryViewModel.kt`; JVM 18/18 on the first build.
- [x] 2026-12-19 M2-M4: `GalleryScreen.kt` (explanation, grid with folder tiles, progress line, viewer, selection),
  `GalleryImages.kt`, strings; the debug host, test support and five device classes.
- [x] 2026-12-19 M5: GL-8 cases (recreate, emulated kill), the four planted faults, screenshots.
- [x] 2026-12-19: after the screenshots, the viewer's bars no longer cover the picture (they did in landscape) and on
  a wide, short window the viewer's and the selection's buttons move into the top bar; the full device run repeated
  on the final code.
- Failed repairs to one behaviour: 0. Device cases that failed on their first run and were fixed in the test: the DCIM
  case (one Back only climbed the picker's folders), the selection-number lookups (merged tree), the 2,000-file grant
  (see Surprises).
- [x] 2026-12-19 R13 (committed state 0e8c490): review 13 (1.4 round 1) findings 1, 2, 3, 5, 7, 8, 9, 11, 13 and checks
  C1, C4, and the stranger's pass A, B, C repaired (§8.1). Each new or strengthened case was run once against the old
  behaviour and seen to fail, then the fix; nothing planted is left (`grep PLANTED` empty) and the APK was rebuilt.
  Failed repairs: 0.

### 8.1 Review 13 and the stranger's pass (2026-12-19)

| # | Fix | Case | On the old behaviour |
|---|---|---|---|
| 1 | The viewer's `PagerState` is not saveable (`remember { PagerState(...) }`); its first page is the view model's open id | GalleryStateTest#aRestoredViewerReopensTheSamePictureAfterTheFolderChanged (B open in A,B,C; emulated kill; X added; restore) | FAIL: came back on A |
| 2 | The page's decode is keyed on the entry's modified time and MIME type too | GalleryReviewTest#a (file overwritten with 360x480 pixels while open, quiet re-read) | FAIL: decode stayed 480x360 |
| 3 | After a new listing the pager goes to the open id's index; its page count, keys and pages read the latest list | GalleryReviewTest#z (200 newer files while p12 open) | FAIL: crash, ArrayIndexOutOfBounds (length 12, index 12) in the pager's key lookup, worse than the reviewer's page switch |
| 5 | At most 500 selected ids (`SAVED_SELECTION_MAX`) go into saved state; more saves none | JVM theSavedSelectionIsCappedAt500 | FAIL |
| 7 | A cover decode is held to 4x the box's area (`COVER_MAX_AREA`), a thin strip for extreme aspect ratios | JVM theThumbnailFallbackIsBoundedInPixels; device GalleryReviewTest#d (300x20000 PNG for 256 px: 62x4180, 1,012 KB) | FAIL (JVM); device 256x17067, 17,067 KB |
| 8 | `documentUri` returns null with no folder; Edit, Remove metadata and the selection's buttons hand out nothing then | JVM aStaleActionAfterTheFolderIsLostIsIgnored | FAIL (IllegalStateException) |
| 9 | The CancellationSignal is cancelled by an Unconfined watcher child the moment the tile's coroutine is cancelled | GalleryReviewTest#e (a provider call blocked up to 10 s) | FAIL: not cancelled within 2 s; now 0 ms |
| 11 | A pointer node over the whole viewer, so no touch reaches the grid under it | GalleryReviewTest#b (tap at Change folder's place with the viewer open) | FAIL: the picker opened |
| 13 | The number badge grows with its text (min 28 dp, pill shape, one line) | GalleryReviewTest#c (font scale 2, badge "10") | FAIL: 2 lines, needs 79.5 px, got 68; now 1 line, 80 px |
| C1 | Grant checks require read without write (`persistedReadTrees`) and no grant of any kind beyond the chosen folder (`persistedAnyTrees`) | GalleryPickerTest, GalleryRestartTest | Planted: grant taken read+write: FAIL "persisted, read only expected [tree] but was []" |
| C4 | The zoom case counts the card's red corner pixels in what the page draws: 7,055 at fit, 0 pinched, 7,055 back, 0 double-tapped | GalleryBrowseTest#b | Planted: layer scale fixed at 1: FAIL "pinch did not scale the drawn picture" (7,055) |
| A | The quiet re-read now runs on every ON_RESUME (it ran on ON_START) | GalleryReviewTest#f (files added while the activity is stopped; grid, and an open viewer kept on its picture) | Passed before the change (ON_START already did it); planted: no re-read on return: FAIL |
| B | The explanation says subfolders "appear as folders you can open"; the subtitle gives pictures and folders, in a subfolder after its path ("<folder> / Trip · 2 pictures") | GalleryBrowseTest#a | Old subtitle: FAIL "6 pictures" for "6 pictures · 2 folders" |
| C | A selected tile is dimmed (32% black), framed white with a dark edge, and badged white with a dark number, the same in both themes | GalleryReviewTest#g (dark and light: white frame 0.00 -> 1.00 of the edge, centre luminance 181 -> 122) | Old marks: FAIL "no white frame" in dark |

`node scripts/check-task.mjs T14 --device --on phone` after the repairs: CHECK PASS in 159 s; JVM 21/21; device 18/18;
two-phase PASS. GL-7 in that run: first listing 3,898 ms, first thumbnail 4,032 ms (budget 6,000), second open 74 ms
(budget 300). Not re-run on Android 10 (api29 stopped): the strengthened grant assertions in GalleryPickerTest and
GalleryRestartTest. Looked at: the explanation's new wording (light), three selected tiles in dark and in light (dimmed,
white frames, white numbered badges, readable on light and dark pictures), ten selected with a "10" badge.

### Acceptance evidence (2026-12-19, final code)

`node scripts/check-task.mjs T14 --device --on phone`: CHECK PASS in 119 s; JVM 18/18; device 9/9; two-phase 1 class
PASS. Report lines:

```
GL3 order on screen: Many, Trip, pbtest_f.heic, pbtest_a.jpg, pbtest_c.webp, pbtest_b.png, pbtest_d_sideways.jpg, pbtest_e_big.jpg
GL3 kept 6 pictures and 2 folders, dropped GIF and text; Trip opened; Back climbed to <folder> and then left (onBack once)
GL4 viewer: big 4000x3000 decoded 1080x810 on a 1080x2400 screen; sideways (stored 400x600, orientation 6) decoded 600x400
GL5 join handed out m01, m05, m03 in the order picked
GL5 ten selected: Join off with "A join takes at most nine pictures; 10 are selected. ..."; Remove metadata handed out 10 in the order picked; nine: Join on
GL6 21 seeded files: bytes and modified times unchanged after the cases
GL2 picker package=com.google.android.documentsui shown=true opensAtDcim=true
GL2 change folder: grants before=1 after=1; first released=true
GL2 released grant -> explanation with reason; deleted folder -> explanation with reason
GL7 seeded 2000 files in 30395 ms
GL7 first open: listing 2000 children in 3189 ms; first thumbnail drawn 3340 ms after the screen was set (budget 6000 ms); progress line shown, Back during the read left=true
GL7 second open, same process: first tile 79 ms, first thumbnail 79 ms (budget 300 ms), progress line=false; quiet re-read 3530 ms
GL7 thumbnail cache 109 thumbnails, 32700 KB of 32768 KB
GL7 picture files in the package's storage after browsing: 0
GL8 subfolder Sub with pbtest_u1.jpg full screen: back after recreate and after a killed process (parcelled state, memory emptied)
GL8 selection s4, s1, s3 back after nothing / recreate / a killed process
GL2 restart phase2: the gallery opened on <folder> without asking (phase1 pid 26180, phase2 pid 26260, grants 1)
```

GL-7 over three full runs on the phone AVD: first listing 4,141 / 3,507 / 3,189 ms, first thumbnail 4,305 / 4,424 /
3,340 ms (budget 6,000); second open's first thumbnail 97 / 100 / 79 ms (budget 300). Within both budgets each time.

Android 10 AVD: `check-task T14 --device --on api29 --class ...GalleryPickerTest` CHECK PASS 2/2 (picker
`com.android.documentsui`, opens at DCIM, change folder releases the first grant, released grant and deleted folder
explain again); `device.mjs two-phase --on api29 ... GalleryRestartTest` PASS.

Planted faults (each restored and the APK rebuilt before anything else was looked at; `pm clear` of the module's test
package afterwards removed the fault-4 files):

| Fault | Caught by |
|---|---|
| 1a. grant taken but not persisted (`takePersistableUriPermission` removed) | two-phase GalleryRestartTest FAIL at phase1 (the view model refuses a folder with no persisted grant, so the grid never came); the change-folder case FAIL |
| 1b. as 1a, and the grant check always true (relying on the picker's transient grant) | two-phase FAIL at phase1's `persistedUriPermissions` check; GalleryPickerTest#chooseKeepChangeReleaseAndLose FAIL "the grant is persisted, read only expected:<[tree]> but was:<[]>" |
| 2. filter drops PNG | GalleryBrowseTest#a FAIL (no tile pbtest_b.png); JVM GalleryRulesTest FAIL |
| 3. Join in tile order | GalleryBrowseTest#c FAIL (m05, m03, m01 handed out for m01, m05, m03 picked); JVM GalleryViewModelTest FAIL |
| 4. thumbnails written to the cache folder | GalleryScaleTest FAIL "thumbnails or pictures written to the app's storage: [.../cache/thumb_....jpg, ...]" |

Looked at (debug host, generated pictures in `Pictures/pbtest_gal_look`, `.tmp/T14/*.png`): first run (light): icon,
title, two paragraphs, "Choose a folder"; the system picker opened at the seeded folder, "Use this folder", the Allow
dialog; the grid (light, portrait): Screenshots and Trip folder tiles first, then the HEIC, the upright sideways card,
the PNG, the WebP and 24 numbered JPEGs newest first, no GIF; "28 pictures" under the folder name; viewer (portrait,
light and dark): name, date and "2 of 28" over black, the picture between the bars, Edit and Remove metadata; a swipe
showed "3 of 28"; selection (portrait, light): "3 selected" with X, badges 1, 2, 3 in the order tapped, empty circles
on the others, Join and Remove metadata under the grid; landscape dark: eight columns, the viewer with its buttons in
the top bar and the picture between the bars, ten selected with Join greyed and the nine-pictures line in the top bar;
a subfolder's subtitle "pbtest_gal_look / Screenshots". The host's own Recreate button covers the top-end corner, and
with it most of "Change folder" (its bounds, 363 x 126 px, read from a UI dump).

### 8.2 The gate's crash on phone2 (2026-12-19, after 79bc540)

The gate failed once in GalleryScaleTest on phone2 with `ComposePausableCompositionException: Failed to execute op number 1`
(a grid tile's LayoutNode being reused), "Process crashed"; its Caused-by was lost.

- **Reproduced from a full trace.** A loaded run of the opt-in GalleryGridStressTest on phone failed with
  `ComposeRuntimeError: ... calling recordModificationsOf and applyChanges concurrently is not supported`. The stack is on a
  `LimitedDispatcher$Worker` thread, our thumbnail dispatcher: `DispatchedCoroutine.afterResume` -> compose-ui-test's
  `FrameDeferringContinuationInterceptor` / `ApplyingContinuationInterceptor` -> `Snapshot.sendApplyNotifications` ->
  the Recomposer's `recordComposerModifications`, on the worker, while the main thread applied changes. A loaded module run
  also failed once with `Detected multithreaded access to SnapshotStateObserver` (main thread drawing, another thread
  observing). Both, and the gate's crash, are one cause: a composition's coroutine (a tile's thumbnail effect, a viewer
  page's decode) resumed from a worker thread by `withContext(worker)`; under compose-ui-test that resumption sends the
  snapshot apply notifications and can run the Recomposer on the worker. In the app the composition's dispatcher posts every
  resumption to the main thread (not observed failing there; inferred).
- **Not the cause:** the test thread's off-main semantics reads (`GalleryThreadRaceTest`, `pb.race=offmain`, 5 runs under
  load, 138 to 217 reads a run: 0 failures), so the test reads were left as they are.
- **Mechanism shown without the gallery** (`GalleryResumeThreadTest`, opt-in `pb.resume=direct|hop`, phone2): `direct`
  (`withContext(worker)`): 279 effect resumptions off the main thread in 20 s, FAIL; `hop` ([onWorker]): 0, PASS.
- **Fix:** `onWorker(dispatcher) { }` (`Threads.kt`) runs the work on the worker and returns the result on the main thread;
  the thumbnail load and the viewer's decode use it. `GalleryProbe.effectResumed()` counts the screen's effect resumptions
  and those off the main thread.
- **Counts.** Gallery stress case (`pb.stress=1`, phone2), effect resumptions off the main thread: before the fix 1,522 of
  3,193 and 1,615 of 3,230 (FAIL on its new assertion, 2 of 2); after 0 of 1,121 and 0 of 1,120 (PASS, 2 of 2). Failures
  before the fix: gate 1 crash; plain module runs on phone2 0 of 6; module runs with both emulators busy 1 of 4; stress
  runs under load 1 of 11. After the fix, both emulators busy: module runs on phone2 4 of 4 passed, stress runs on phone
  10 of 10 passed (each asserting 0 off-main resumptions). `check-task T14 --device --on phone2`: CHECK PASS in 172 s,
  JVM 21/21, device 18/21 (3 opt-in cases skipped), two-phase PASS; GL-7 first thumbnail 3,705 ms, second open 70 ms.
- Opt-in, kept in the tree: GalleryGridStressTest (`--arg pb.stress=1`), GalleryThreadRaceTest (`pb.race`),
  GalleryResumeThreadTest (`pb.resume`). The scripts used are in `.tmp/T14/crash/` (ignored).

- [x] 2026-12-20 (v1.5, look only): the debug host takes `pb.style=pastel` (`testing-ui`'s `hostStyle`), so the gallery can be
  seen in the pastel colours T13 added. Nothing in `src/main` changed: the screen reads the theme's roles as before. Seen on
  the phone emulator, dark and light (`.tmp/T13/pastel/shots/sheet-gallery.png`): folder tiles mint, Join lavender, Remove
  metadata mint, the selection's white edge and numbers as in the neutral style.

## 9. Surprises and discoveries

- **Under compose-ui-test a composition coroutine resumed from a worker runs Compose on that worker.** `withContext(worker)`
  in a LaunchedEffect or produceState finishes on the worker, and the test's continuation interceptors then send the snapshot
  apply notifications and can resume the Recomposer there, racing the main thread: intermittent
  `recordModificationsOf and applyChanges concurrently`, `multithreaded access to SnapshotStateObserver` and
  `ComposePausableCompositionException` failures under load. Return to the main thread before resuming a composition's
  coroutine (`onWorker`). The Compose test framework's own lookups run on the UI thread; off-main semantics reads did not
  reproduce it `[O: T14]`.

- **Back in the system folder picker climbs its folders first** (the picker opened at DCIM needed two Backs to close
  on Android 16). A case that backs out of the picker presses Back until the documents UI is gone. `[O]`
- **A folder of 2,000 files: the picker's grant could not be persisted once** ("No persistable permission grants found
  for UID ... and Uri ..."). Fixed in the test helper by waiting for the folder's name in the picker before "Use this
  folder" and by taking the grant before the helper's activity closes; which of the two mattered was not isolated. `[O]`
- **A persisted grant outlives the folder.** After the chosen folder was deleted (`rm -r`), `persistedUriPermissions`
  still held it; only the listing fails. The gallery says the folder "can no longer be read ... moved, renamed or
  deleted" (FOLDER_GONE), not that access was removed. Both emulators. `[O]`
- **ImageDecoder applies EXIF orientation and reports the turned size** in `OnHeaderDecodedListener` (a JPEG stored
  400x600 with orientation 6 decoded 600x400 on the phone AVD), and `getDocumentThumbnail` returned upright thumbnails
  for it (screenshot). Not checked on Android 10, nor for PNG/WebP/HEIC orientation. `[O]`
- **A listing is one blocking query**: the provider hands back all 2,000 rows at once after 3.2 to 4.1 s (phone AVD), so
  no count is known while it runs; the progress line says "Reading the folder..." without a count. `[O]`
- **The thumbnail cache's 32 MB holds about 109 tiles** at the phone's tile size (rounded up to 64 px steps), about five
  screens of a three-column grid. `[O]`
- Seeding 2,000 small JPEGs through MediaStore (insert and write, no pending row) took 30 to 37 s on the phone AVD. The
  shell's `touch -m -t` sets a MediaStore-made file's modified time under `Pictures/` on Android 16, and the documents
  provider reports it. `[O]`
- A test tag on a `Text` inside a `combinedClickable` tile is merged into the tile: find it with `useUnmergedTree`. `[O]`
- **`am instrument` cannot carry an activity's saved state across a real kill** (AGENTS.md §3), so GL-8's killed process
  is emulated: `callActivityOnSaveInstanceState` into a Bundle, through a Parcel, the activity finished (view models
  cleared), the gallery's memory emptied, and a new debug-host activity created with that bundle
  (`DebugHostActivity.onCreate` passes `HostRestore.pending` to `super.onCreate`). The real kill of the app's process
  with the gallery route open is T10's (`checks/restore.mjs`). `[O]`
- `Pictures/pbproto` (the prototype's folder) is still on the phone and Android 10 emulators; not this module's to
  remove (its rows belonged to the clean module's test package).

## 10. Decision log

- **D-T14-1** The view model talks to the system through `GallerySource` in strings (URIs as text), so all of its rules
  (grant taken and released, explanation reasons, cache, saved state) are JVM-tested with a fake; the Android parts are
  thin and device-tested.
- **D-T14-2** The gallery browses only with a *persisted* read grant (`persistedUriPermissions`), checked at every open
  and on every return to the screen (ON_START); a folder chosen but not persisted is reported at once, not after the
  next restart.
- **D-T14-3** Choosing the same folder again keeps its grant; another folder releases the old one (and forgets its
  cached listings). A refused `takePersistableUriPermission` shows the explanation with its own line and changes
  nothing stored.
- **D-T14-4** A subfolder that cannot be read (gone since it was opened, or since the state was saved) falls back to its
  parent, as far up as the chosen folder; the chosen folder unreadable shows the explanation with FOLDER_GONE (grant
  held) or GRANT_GONE (grant gone). "The app's storage cleared" removes the stored address too and looks like a first
  run: there is nothing left to name.
- **D-T14-5** Thumbnails: the provider's `getDocumentThumbnail` when the child has FLAG_SUPPORTS_THUMBNAIL, else (or
  when it fails) a sampled `ImageDecoder` decode in memory; a type label when both fail. At most four loads at once
  (`Dispatchers.IO.limitedParallelism(4)`); a tile leaving the screen cancels its load and the provider call through a
  CancellationSignal. The request size is the tile's, rounded up to 64 px.
- **D-T14-6** The viewer decodes with `ImageDecoder` to fit the page (never enlarged), software allocator, gain map
  dropped; neighbours preloaded by `beyondViewportPageCount = 1`. At fit, one finger belongs to the pager; when zoomed
  (double-tap to 2.5x, pinch to 3x of fit) the pager's scroll is off and one finger pans.
- **D-T14-7** The viewer's bars sit above and below the picture, not over it; on a wide, short window (landscape phone,
  width at least 600 dp and wider than tall) the viewer's buttons and the selection's Join/Remove metadata and its note
  move into the top bar, so the picture and the grid keep the height.
- **D-T14-8** Selection: a long press starts it or toggles; taps toggle while it is on; a folder tile opens the folder
  and ends it; Back ends it before climbing. With one selected a hint says Join needs two; with more than nine the line
  says why Join is off.
- **D-T14-9** The selection is kept after handing it to Join or Remove metadata (the user returns to the gallery as it
  was). T10 may clear it if the operator wants otherwise: `GalleryViewModel` has no public method for it yet.
- **D-T14-10** GL-7's timings are asserted against the starting budgets (6 s, 300 ms) in the device case, with the numbers
  reported each run; they passed with margin on the phone AVD, so the case keeps the budgets as limits. (The 6 s was replaced on 2026-12-24: D-T14-30.)

- **D-T14-11** (R13 #1, #3) The viewer's page is the view model's: a plain `PagerState`, not the saveable one, starts
  at the open id's index, and every new listing sends it back to that index. GL-8 keeps the document, not a page number.
- **D-T14-12** (R13 #2) A page's decode restarts when the file's modified time or type changes; the old picture stays on
  screen until the new decode lands (no spinner flash on rotation or refresh).
- **D-T14-13** (R13 #5) Limit: a selection of more than 500 pictures is kept while the app runs but not restored after
  process death (the saved state would approach the binder's 1 MB). Starting value; the clean flow's own references for
  very large batches are T09's design (orchestrator's triage).
- **D-T14-14** (R13 #7) A cover decode (the thumbnail fallback) is held to 4x the tile's area: 4 MB at 512 px.
- **D-T14-15** (R13 #8) A stale action (the folder lost in the frame before) is dropped silently: the explanation that
  replaces the gallery already says why.
- **D-T14-16** (R13 #13, stranger C) Selection marks are drawn over the picture in fixed white and near-black, not the
  theme's greys, so they read the same on any picture in light and dark; the badge grows with its text.
- **D-T14-17** (stranger A) The quiet re-read runs on ON_RESUME. Limit: files added while the gallery stays in front (no
  lifecycle event: a file pushed from a computer, an app beside it in split screen) appear only at the next return or
  folder change. Seeing them live would need a ContentObserver on a children cursor kept open, which the storage
  provider supports only while that cursor lives (a second listing walk per folder, 2 to 4 s per 2,000 files on Android
  16) and which was not tried: the operator's choice whether it is worth it.
- **D-T14-18** (stranger B) The subtitle counts folders too ("0 pictures · 1 folder" for a camera folder that holds
  only a subfolder), so an empty-looking chosen folder says where its pictures are.

## 11. Contract change requests

None. No dependency was added (the module's build file is T00's as written).

## 12. Outcomes and retrospective

Done: GL-2 to GL-8 for the module, with 18 JVM cases, 9 device cases and one two-phase class on the phone AVD, the
picker cases and the two-phase class on the Android 10 AVD, the four planted faults caught, and screenshots looked at.

Not verified:
- **Tablet size**: no tablet emulator was running and the phone emulator was not reconfigured (AGENTS.md §4.5); the
  layout was seen at 412 x 915 dp portrait and 915 x 412 dp landscape only. The grid is adaptive (104 dp minimum tiles).
- **A real process kill with the gallery open in the app** (emulated here, D above); T10's `checks/restore.mjs` is the
  place for it.
- The browse, viewer, selection, state and 2,000-file cases on Android 10 (the plan runs only the picker cases there);
  EXIF orientation of PNG, WebP and HEIC in the viewer; TalkBack itself (labels, long-click action and selected state
  are set, but no screen-reader pass was made); gestures under a real finger (scripted swipe, double-tap and pinch only;
  no slow, reversed or from-the-edge drags were tried in the viewer); the speed on the operator's phone (closeout list).
- The reason screens (grant gone, folder gone) were checked by their text in the device cases, not in a screenshot.

## 13. Pinch to change columns (1.4.1)

### 13.1 Request and scope

The operator, 2026-12-19, after 1.4.0: "The gallery thumbnails are a bit small for my preference. I would like to be able to
pinch zoom in the gallery to adjust how many columns the pictures use. A bonus would be if the thumbnails were full frame
and in portrait or landscape when zoomed in to three or fewer columns." The orchestrator fixed the shape (pinch steps the
column count live, levels as tile widths, the level stored in its own preferences file, full frame at three columns or
fewer in a staggered grid, an in-memory aspect map, sharp thumbnails at big tiles under the same 32 MB bound, TalkBack
noted as a limit with no new controls). Paths: `feature/gallery/src/**` and this plan only. No dependency, no contract
change, no other module touched.

**M6** (this section): `GalleryZoom.kt` (new: levels, step rule, full-frame switch, aspect memory, thumbnail sizing),
`GallerySource.kt` (`ViewStore`, `PrefsViewStore`), `GalleryViewModel.kt` (`tileDp`, `setTileDp`, `GalleryMemory.aspects`,
probe fields), `GalleryImages.kt` (one cache entry a picture, full-frame requests, the shrink), `GalleryScreen.kt` (the grid,
the pinch, the anchor, tiles, folder tiles); tests `GalleryZoomTest` (new), `GalleryViewModelTest` (+1), `GalleryPinchTest`
(new, 7 cases), `GalleryBrowseTest`, `GalleryScaleTest`, `GalleryTestSupport`, `DebugHostActivity` (`pb.tileDp`).

### 13.2 As built

- **Levels** (`GridLevels.TILE_DP`): minimum tile widths 62, 74, 92, 104, 120, 160, 240 dp, laid out with 1.4.0's own
  formula (`GridCells.Adaptive`: (available + gap) / (tile + gap) columns, 4 dp gaps and padding), as `GridCells.Fixed(n)`
  or `StaggeredGridCells.Fixed(n)`. 104 dp is the starting level, so an unstored level is exactly the 1.4.0 grid. A step
  goes to the next level whose column count at the current width differs (so no step is dead): on the phone AVD in
  portrait (411 dp) 6, 5, 4, 3, 2, 1 columns; on a 448 dp phone the same six; on a 360 dp phone 5 to 1; in the AVD's
  landscape (2,400 px across the grid) the same levels give 13, 11, 9, 8, 7, 5 and 3 columns (computed from the formula;
  8 and 3 seen in screenshots).
- **Pinch**: a `pointerInput` on a box around the grid, on the Initial pass. From the moment a second finger is down,
  every change is consumed until all fingers are up: the grid does not scroll and no tile sees a tap or long press. A step
  each time the fingers' mean distance from their centre crosses 1.25x (spread: bigger tiles) or 0.8x (pinch in) of where
  the last step happened; several thresholds in one event give several steps; at an end the reference follows the span, so
  turning back responds at once; a finger coming or going re-measures. One finger is never touched.
- **Anchor**: the visible item under the fingers' centre (else the nearest) keeps the same fraction of its height under the
  centre at its new size (`anchoredTop`); the scroll request is made in a `SideEffect` of the composition at the new level,
  before it is measured. A rotation that crosses three columns opens the new layout at the old first visible item.
- **Full frame** (three columns or fewer): `LazyVerticalStaggeredGrid`; a tile's aspect is the picture's (width / height of
  its upright thumbnail), 1:1 until a thumbnail was seen, held to 1:3 .. 3:1 with the whole picture drawn (`ContentScale.Fit`)
  inside. The aspect is kept in `GalleryMemory.aspects` (document id + modified time, 20,000 entries, memory only). Above
  three columns: `LazyVerticalGrid` with square crops as in 1.4.0.
- **Folder tiles**: square in the square grid; in full frame square up to 140 dp tall, a 140 dp band beyond (one column, and
  three columns in landscape). Under 96 dp (five and six columns) a 24 dp icon and one line of `labelMedium`.
- **Thumbnails**: one cache entry a picture (`uri@modified`) holding the bitmap, the tile width it was asked for and whether
  for full frame; the one held is shown at once at any level and replaced when a sharper one lands. A full-frame tile asks the
  provider for the long side at the tile's width when the aspect is known, else the tile width, and asks once more when the
  answer is narrower than 90% of the tile and was sampled down. A thumbnail whose shown side (full frame: width; crop: short
  side) is over 1.25x the tile is scaled to the tile before it is kept. The 32 MB bound and `onWorker` are unchanged.
- **Stored**: `pb_gallery_view`, one int `tile_dp`, written at every step; read when the view model is made (a stored value
  off the list maps to the nearest level). Not in the saved state. `pb_gallery` still holds only `tree`.

### 13.3 Progress

- [x] 2026-12-19: pure rules and the view model's level, JVM 35/35 (GalleryZoomTest 13, GalleryViewModelTest 14, GalleryRulesTest 8).
- [x] 2026-12-19: the grid, pinch and full frame; first device run of GalleryPinchTest 1/5. Two were test errors (columns
  counted from tiles cut by the grid's edge; tiles off screen after an anchored step clicked without scrolling), one was
  the code: the anchor was lost (see 13.5). Fixed: whole tiles only; scroll before click; the anchor applied after the new
  level composes.
- [x] 2026-12-19: screenshots showed two defects, both fixed and given checks: a folder's name squeezed to 5 px at six
  columns; folder squares of 300 dp filling the window in landscape at the biggest level. Then the shrink of oversized
  thumbnails (case g).
- [x] 2026-12-19: planted faults (13.6), each restored and the APK rebuilt and the case rerun before looking further
  (`grep PLANTED` empty).
- [x] 2026-12-19: final code: `node scripts/check-task.mjs T14` CHECK PASS (JVM 35/35, 4 s); `--device --on phone` CHECK PASS
  (13.6). Lease released.
- Failed repairs to one behaviour: 0.

### 13.4 Decision log

- **D-T14-19** Levels are minimum tile widths with 1.4.0's Adaptive formula, 104 dp the start, seven levels so that both a
  411 dp and a 448 dp phone get 1 to 6 columns; a step skips a level that keeps the count. Stored as the dp value, not an
  index, so a later list keeps the user's choice near where it was.
- **D-T14-20** (for the operator) On the phone AVD (411 dp) the 1.4.0 grid is three columns, so the starting level is already
  full frame there: the brief's two rules (start at the 1.4.0 grid; full frame at three or fewer) meet at the default, and the
  rule as written was followed (columns decide). On a phone about 448 dp wide the start is four square columns and the first
  spread gives three, full frame, as the operator described ("when zoomed in to three or fewer"). The Pixel 9 Pro XL's width
  in dp at its default display size is not known here `[M: about 448]`; if the operator wants the default to stay square
  everywhere, full frame can be tied to levels above the start instead (one line in `GridLevels.fullFrame`'s caller).
- **D-T14-21** Step thresholds 1.25 / 0.8 of the span at the last step, several steps per event, the reference following the
  span at an end. A two-finger drag (span unchanged) neither steps nor scrolls: a limit, accepted for a clean pinch.
- **D-T14-22** The pinch watches the Initial pass and consumes from the second finger on, rather than sharing events with
  the lazy grid's scroll and the tiles' gesture detectors (both cancel on consumed changes): no scroll, tap or long press
  can leak from a pinch, and one finger is left exactly as in 1.4.0.
- **D-T14-23** Two lazy layouts (a square grid above three columns, a staggered one at three or fewer) with their own
  states, rather than one staggered grid for all: the square levels keep 1.4.0's rows (and the order case's reading order).
- **D-T14-24** A full-frame tile is the picture's aspect within 1:3 .. 3:1 (a long screenshot or panorama would otherwise
  make a tile many screens tall); beyond that the whole picture is letterboxed in the tile. 1:1 until known; a known
  aspect is remembered for the life of the process.
- **D-T14-25** Folder tiles: square in the square grid (rows), at most 140 dp tall in full frame; compact under 96 dp.
- **D-T14-26** Thumbnail requests: provider thumbnails come with the long side at about the size asked, sampled in whole
  steps (266x400 for 384 from an 800x1200, 400x600 for 576, 1024x1360 for 1088 from a 3072x4080), so a full-frame portrait
  asks for its long side, or asks again once; square crops ask as 1.4.0 did (their short side can be under the tile, as in
  1.4.0). Oversized results (over 1.25x on the shown side) are scaled down before they are kept: a 3072x4080 portrait at
  one column with its aspect known came 1536x2040 (12 MB) and is kept at 1088x1445 (6 MB).
- **D-T14-27** The level is not in the saved state: the preferences outlive a process death, and a restored screen reading
  them gets the same level.
- **D-T14-28** TalkBack cannot pinch, and no control was added (the brief): a TalkBack user stays at the stored level.
- **D-T14-29** Tests: `GalleryBrowseTest#a` (the order on screen, rows then columns) runs at four columns, since the
  staggered layout does not place tiles in rows; each case of that class starts from the starting level. `GalleryDevice.reset`
  forgets `pb_gallery_view`, `clearMemory` the aspects. `GalleryScaleTest` runs at the starting level and at one column.

### 13.5 Surprises

- **`requestScrollToItem` asked before the new level is composed is lost.** It made the grid remeasure at once at the old
  column count, which took the request, normalised it to that layout's first line, and the next measure at the new count kept
  that line: the item under the fingers ended where it would have without an anchor (seen: off screen). Asking in a
  `SideEffect` of the composition at the new level, before its measure, holds it (now 1801..2057 for a pinch at y 1811 on
  an item that was 1743..1946) `[O]`.
- **A lazy item cut by the grid's top edge reports `boundsInWindow` clipped, with its left edge moved** (left 0 instead of 11
  for a tile in the first column): a case that counts columns from left edges must take whole tiles only `[O]`.
- **Provider thumbnails** keep the long side at about the size asked and sample by whole steps (D-T14-26) `[O]`.
- The `pointerInput(Unit)` gesture kept running across the recompositions its own steps caused (two steps live in one
  gesture, then two back) `[O]`.

### 13.6 Validation evidence (2026-12-19, phone AVD, portrait unless said)

`node scripts/check-task.mjs T14 --device --on phone` on the final code: CHECK PASS in 203 s; JVM 35/35; device 26/29 (the
three opt-in cases skipped); two-phase GalleryRestartTest PASS. Two earlier full runs on the code before the shrink (case g
not yet written): CHECK PASS in 198 s and 200 s, device 25/28. `node scripts/check-task.mjs T14` (no device): see 13.3.
Report lines of the new cases (final run, or the run before it where the final run printed the same):

```
PINCH start (nothing stored): 3 columns, stored {}
PINCH one step at a time: in [3, 4, 5, 6, 6]; out [5, 4, 3, 2, 1, 1]
PINCH one long pinch in from 1 column: 6 columns; stored {tile_dp=62}
PINCH focal: ...p07.jpg under the fingers at y=1811 (its box 1743..1946), 5 -> 4 columns: now 1801..2057
PINCH full frame: 1 col (240 dp): portrait tile 0.666, landscape tile 1.500
PINCH full frame: 2 col (160 dp): portrait tile 0.667, landscape tile 1.501
PINCH full frame: 3 col (104 dp): portrait tile 0.667, landscape tile 1.507
PINCH full frame: 4 col (92 dp): portrait tile 1.000, landscape tile 1.000
PINCH full frame: 6 col (62 dp): portrait tile 1.000, landscape tile 1.000; folder tile 168x168, its name 97..139 inside
PINCH full frame: 1 col: folder tile 1059x368; 2 col: 524x368; 3 col: 346x346
PINCH after level changes: viewer opened on pbtest_portrait.jpg at 2 columns and on p01 at 5; long press and taps selected in order (1, 2, then 3 after a pinch); Sub opened
PINCH level after recreate 1 columns, after a new activity and empty memory 1; pb_gallery_view={tile_dp=240}; pb_gallery keys [tree]
PINCH live and reversed: 3 columns, 1 with the fingers still down after spreading 1.6x, 3 after turning back in the same gesture, 3 lifted; slow 3 s spread 2; short 1.1x out 2, in 2; held still 1.5 s: selection=false
PINCH big portrait at 1 column: first 1024x1360 for 1088 px; aspect known 1088x1445 for 1088 px
```

GL-7 (2,000 files, budgets 6,000 ms and 300 ms), three runs each (the third on the final code):

| Level | First listing | First thumbnail, first open | Second open, first thumbnail | Cache after browsing |
|---|---|---|---|---|
| Start (3 columns, full frame) | 3,499 / 3,290 / 3,448 ms | 3,608 / 3,405 / 3,572 ms | 66 / 62 / 90 ms | 109 thumbnails, 32,700 KB |
| One column | 3,424 / 3,608 / 3,408 ms | 3,523 / 3,706 / 3,493 ms | 43 / 75 / 60 ms | 23 thumbnails, 6,900 KB |

(1.4.0, square, three runs: first thumbnail 4,305 / 4,424 / 3,340 ms, second open 97 / 100 / 79 ms.) The 2,000 seeded files
are 320x240, so their thumbnails cannot grow past that at one column: the case shows the budgets hold, not the cache's
behaviour with camera photos at big tiles (case g covers one such picture). Stress case (`--arg pb.stress=1`, now on the
staggered default): PASS, 30 rounds, 1,807 effect resumptions, 0 off the main thread.

Planted faults, each run against its case, then restored, rebuilt and the case run again:

| Fault | Caught by |
|---|---|
| Pinch ignored (steps counted, never applied) | GalleryPinchTest a (`[3, 3, 3, 3]` for `[4, 5, 6, 6]`), b, d, e, f |
| Full frame never applied | c: "1 columns: the portrait picture's tile (2:3) expected 0.667 but was 1.0" |
| Level not stored (`writeTileDp` a no-op) | e: "restart expected 1 but was 3", `pb_gallery_view={}` |
| Anchor never requested | b: "the picture under the fingers left the screen" |
| Folder label not compact | c: "6 columns: the folder's name is not inside its tile" (5 px tall) |
| Folder tiles always square | c: "1 columns: folder tile 1059.0 px, over 368.5" (the JVM case caught it first when planted in `GalleryZoom.kt`) |
| No shrink of oversized thumbnails | g: "kept bigger than its tile shows: 1536x2040 for 1088" |

Looked at (debug host, generated pictures in `Pictures/pbtest_gal_look`, `.tmp/T14/v141-*.png`, `pb.tileDp` to set the
level since the shell cannot pinch): the start in light portrait (three staggered columns: square folder tiles, the HEIC
and cards in their own shapes with all four corner marks, the numbered photos 3:4 and 4:3); one column (folder bands, whole
pictures full width); two columns light, and dark with three selected (white frames, badges 1, 2, 3 on portrait and
landscape tiles, Join and Remove metadata under the grid); six columns (square crops, folder icons with "Screens..." and
"Trip"); dark at the start; landscape at the start (eight square columns, as 1.4.0) and at the biggest level (three
full-frame columns, 140 dp folder bands). The host's Recreate button still covers Change folder (§8).

### 13.7 Outcomes

Done: pinch steps 1 to 6 columns live on a phone in portrait, the level survives a recreate and a new process in its own
file, full frame at three columns or fewer, the item under the fingers stays there, taps, long press, selection, viewer and
folders work at every level tried, GL-7 within its budgets at the start and at one column, seven planted faults caught.

Not verified / limits:
- **The default on a 411 dp screen is full frame** (D-T14-20): the operator's choice whether to keep it.
- **Not on the operator's phone**: neither the column counts at its width nor the feel of the pinch under real fingers
  (all pinches here were injected, straight and horizontal; no rotation of the fingers, no pinch starting on an edge where
  the back gesture lies).
- **TalkBack cannot pinch** (D-T14-28); no screen-reader pass was made.
- Not run: Android 10 (no case of this change was run there), tablet size, the opt-in race and resume-thread cases.
- A two-finger drag does not scroll (D-T14-21). A picture's tile changes height once when its first thumbnail lands in full
  frame (1:1 placeholder), as the brief allowed; scrolling back keeps the learned shape.
- Square crops keep 1.4.0's sizing (a portrait's short side can be under the tile and is upscaled in the crop).
- For AGENTS.md: the two `[O]` items of 13.5 about lazy layouts (`requestScrollToItem` timing, clipped `boundsInWindow`).

## 14. The 2,000-file case judges the app's share (version 1.6, incident I-17; a check only)

### 14.1 Purpose and plan

`GalleryScaleTest` held the first open's first thumbnail to 6,000 ms, and failed two whole gates on 2026-12-23 and 24 (6,217 and
6,311 ms) with no file under `feature/gallery` changed: nearly all of that time is one query of the system's documents
provider, which was slower in those runs, as was the test's own seeding. Milestone **M14**, in the existing case, no new method:

1. The test times a raw query of the same children, same columns, every row read, in the same run (measured both before the
   screen is set and after the first thumbnail, then the placement chosen).
2. The app's listing is held to a factor of the raw time plus a constant (start: 1.3 times plus 300 ms; set by measurement).
3. The first thumbnail is held to 500 ms after the listing (start; set by measurement).
4. The absolute time is printed and held only to 15 s, with a message that the device is unfit.
5. Everything else the case asserts stays, the second open's 300 ms included. No file under `src/main` changes.

Proof: two faults planted in a scratch copy under `.tmp/T14/` fail the two new assertions; the real tree passes three times in
a row; `check-task T14 --device` passes.

### 14.2 Progress

- [x] 2026-12-24 01:18: started on `phone3`; the case first instrumented with both raw timings, the old budget still in place.
- [x] 2026-12-24 01:23: two instrumented runs (14.4, runs 1 and 2). Both failed the old 6,000 ms budget at one column (6,745 and
  6,674 ms). The new assertions written from them.
- [x] 2026-12-24 01:26: a first run with the assertions passed (run 3); then three faults in the scratch copy
  `.tmp/T14/v16/copy/`, each caught (14.5); then three runs of the real tree passed (runs 4 to 6).
- [x] 2026-12-24 01:45: the thumbnail's budget moved from 500 to 750 ms (D-T14-32), the thumbnail fault run again and the real tree
  run three more times on the final code (runs 7 to 9).
- Failed repairs to one behaviour: 0.

### 14.3 Decision log

- **D-T14-30** The 6,000 ms budget on the first open's first thumbnail is gone. In its place: the app's listing at most 130% of the
  raw query plus 300 ms; the first thumbnail at most 750 ms after the listing ended; the whole at most 15 s, checked after those
  two, so its message ("this device is unfit for the case") is only read when the app's own share was in order.
- **D-T14-31** The raw query is timed **twice**, before the screen is set and after the first thumbnail, and the slower one
  judges. The first listings after the seeding are slow and later ones faster: in the case that runs first (one column) the raw
  query took 4,680 to 5,445 ms before and 4,069 to 4,987 ms after, so the one after alone would have failed the unchanged
  app in runs 4 and 5 (5,941 ms against 5,867 allowed; 5,921 against 5,589). 130% plus 300 ms is kept as the brief started it: over runs 1 to 9 the app's
  listing was 0.89 to 1.12 times the slower raw time, and the smallest room was 1,130 ms; a listing queried twice fails by
  2,569 ms or more. The cost is about 9 s a case.
- **D-T14-32** The first thumbnail's budget is 750 ms, not the brief's starting 500: when the class runs alone its first case
  is the process's first composition, and the thumbnail then came 270 to 390 ms after the listing (73 to 98 ms in a whole module
  run). 500 left 110 ms on this emulator on a day it was not at its slowest. A thumbnail held back by one second came at
  1,151 to 1,306 ms, still well over 750.
- **D-T14-33** The probe holds how long the listing took, not when it ended, and `src/main` was not to change: a thread of the
  test's own watches the probe once a millisecond. The end it notes can be late by that much or by a scheduling delay, which
  makes the thumbnail's figure smaller, never larger. The whole time minus the listing was tried first and does not serve:
  it includes the composition before the listing starts (about 0.9 s in a cold process).

### 14.4 The runs (2026-12-24, `phone3`, ms)

| Run | Case | Seeding | Raw before / after | Listing (allowed) | First thumbnail, whole | After the listing | Second open |
|---|---|---|---|---|---|---|---|
| 1 (class, old budget) | one column | 47,098 | 5,255 / 4,129 | 5,503 (7,131) | 6,745 | not read | 98 |
| 1 (class, old budget) | start | 47,098 | 4,188 / 4,050 | 3,715 (5,744) | 3,913 | not read | 110 |
| 2 (class, old budget) | one column | 45,129 | 5,000 / 4,476 | 5,460 (6,800) | 6,674 | not read | 100 |
| 2 (class, old budget) | start | 45,129 | 4,102 / 4,212 | 3,951 (5,775) | 4,160 | not read | 96 |
| 3 (class) | one column | 45,377 | 4,895 / 4,354 | 4,537 (6,663) | 5,662 | 304 | 116 |
| 3 (class) | start | 45,377 | 3,989 / 4,237 | 4,147 (5,808) | 4,362 | 166 | 100 |
| 4 (module) | one column | 40,747 | 5,312 / 4,283 | 5,941 (7,205) | 6,100 | 98 | 51 |
| 4 (module) | start | 40,747 | 3,884 / 4,191 | 4,077 (5,748) | 4,213 | 85 | 65 |
| 5 (class) | one column | 44,030 | 5,392 / 4,069 | 5,921 (7,309) | 7,176 | 305 | 89 |
| 5 (class) | start | 44,030 | 3,850 / 4,133 | 4,091 (5,672) | 4,300 | 163 | 127 |
| 6 (class) | one column | 41,945 | 5,445 / 4,987 | 6,047 (7,378) | 7,346 | 390 | 92 |
| 6 (class) | start | 41,945 | 4,078 / 4,281 | 4,201 (5,865) | 4,404 | 151 | 109 |
| 7 (module, final) | one column | 42,229 | 4,680 / 4,335 | 5,254 (6,384) | 5,379 | 73 | 54 |
| 7 (module, final) | start | 42,229 | 3,826 / 3,949 | 3,754 (5,433) | 3,876 | 79 | 68 |
| 8 (class, final) | one column | 47,768 | 5,034 / 4,103 | 4,610 (6,844) | 5,839 | 279 | 106 |
| 8 (class, final) | start | 47,768 | 5,116 / 4,353 | 5,548 (6,950) | 5,816 | 205 | 130 |
| 9 (class, final) | one column | 50,208 | 5,056 / 4,425 | 4,996 (6,872) | 6,246 | 385 | 93 |
| 9 (class, final) | start | 50,208 | 4,493 / 4,392 | 4,239 (6,140) | 4,460 | 172 | 115 |

"Class" is `--class ...GalleryScaleTest` alone, "module" the whole of `check-task T14 --device`. One column runs first.

### 14.5 Seen to fail (scratch copy; the real `src/main` was not touched)

| Fault | One column | Start level |
|---|---|---|
| One extra provider query a child in `list` | "the app's listing took 16009 ms, over 6919 ms (130% of the raw query's 5092 ms plus 300)" | "... took 15971 ms, over 5652 ms (130% of the raw query's 4117 ms plus 300)" |
| The children queried and read twice | "... took 9831 ms, over 7187 ms (130% of the raw query's 5298 ms plus 300)" | "... took 8023 ms, over 5454 ms (130% of the raw query's 3965 ms plus 300)" |
| The thumbnail held back 1 s, budget 500 | "first thumbnail 1306 ms after the listing ended (budget 500)" | "... 1151 ms ... (budget 500)" |
| The same, budget 750 (final) | "first thumbnail 1299 ms after the listing ended (budget 750)" | "... 1156 ms ... (budget 750)" |

### 14.6 Surprises

- **The one-column case is the slower one because it runs first, not because of its column count** `[I]`: the raw query, which
  knows nothing of columns, shows the same difference between the two cases in eight of the nine runs (not in run 8).

### 14.7 Outcomes

Done. Final code: `check-task T14 --device --on phone3` CHECK PASS (JVM 35/35, device 26/29, the three opt-in cases not run,
two-phase 1 class), then the class alone twice, CHECK PASS both. Run 7's one-column case would have passed the old budget;
runs 4, 5, 6 and 9 would have failed it with nothing changed in the app.

Not verified: the case under the gate's load (three emulators at once) or on any emulator but `phone3`; the ceiling's message,
which no run reached. Limits: a provider that slows down only during the app's own listing would still fail the case; and a
listing slower by 20 to 50% (the room left in these runs) can pass it. The time
between setting the screen and the listing's start (about 0.05 s warm, 0.8 to 1 s in a cold process) is held only by the 15 s
ceiling.
