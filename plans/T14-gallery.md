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
  reported each run; they passed with margin on the phone AVD, so the case keeps the budgets as limits.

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
