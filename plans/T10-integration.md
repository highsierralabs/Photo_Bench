---
id: T10-integration
title: The app: wiring, share targets, restore, release build
status: done        # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T01, T02, T03, T04, T05, T06, T07, T08, T09, T13]
owns:
  - plans/T10-integration.md
  - app/src/**
  - app/proguard-rules.pro
  - checks/**
reads:
  - architecture.md
  - AGENTS.md
  - core/model/**
  - contracts/**
  - ui/common/**
  - testing/**
  - core/**
  - imaging/**
  - feature/**
  - docs/BRIEF.md
  - plans/T00-foundation.md
  - plans/T02-meta.md
  - plans/T03-join-layout.md
  - plans/T04-imaging.md
  - plans/T05-editor.md
  - plans/T06-markup.md
  - plans/T07-join-screen.md
  - plans/T08-save.md
  - plans/T09-clean.md
  - plans/T13-ui-common.md
updated: 2026-12-23
---

# T10: The app: wiring, share targets, restore, release build


## 0. Amendment by the orchestrator, 2026-12-17: how process death is checked

Read this before the rest; where a later section disagrees, this wins.

T00 found that an instrumented test cannot carry saved state across a process kill on the
API 36 emulator: `am instrument --no-restart` throws a NullPointerException in the system
whenever the target's process is not running, and a plain `am instrument` force-stops the
package first (`AGENTS.md` §3). So:

- **M1's proof 5 is dropped.** Do not spend time on `--no-restart`, and write no
  `@TwoPhase` class. The self-instrumenting fallback module is not needed either.
- **PL-4's process-death case is an external check**, a Node script that drives the
  installed debug app from outside, as a user's device would: `checks/restore.mjs`. This
  plan now owns `checks/**`. Each `checks/<name>.mjs` is run from the repository root as
  `node checks/<name>.mjs --on <role> --task <id> --build-root <dir>`; exit 0 pass, 1 fail,
  3 skipped (the last printed line says why); every line is passed through and lines
  starting `QUALIFY` are repeated in the summary; 5 minutes at most. They run in the gate
  after the device suite and in `node scripts/check-task.mjs T10 --device` after the device
  cases. A check imports only `scripts/lib/drive.mjs` (`parseCheckArgs`, `claimRole` with
  `release()` in a finally, `shell`, `install`, `appDebugApk(buildRoot)`, `packageOf`,
  `APP_PACKAGE`, `launchApp`, `backgroundAndKill`, `pidOf`, `screenshot` under `.tmp/`
  only, `dumpUi`) and Node's own modules; helpers go in `checks/lib/`, because every
  top-level `checks/*.mjs` is run as a check. Emulators only. `scripts/lib/README.md` has
  the detail. `launchApp` and `backgroundAndKill` have not been run against a real app
  yet: you are their first user; a defect in them is reported, not patched.
- **What `checks/restore.mjs` does** (one script, two passes, counted as PL-4's second
  case): install the debug APK from the build root; put a generated picture where the app
  can be given it (a share intent with a content URI the shell can grant, or the app's
  own debug-only way in if you provide one behind `BuildConfig.DEBUG`; decide and log
  it); (a) editor pass: open it, make two edits through `input` (for example a quarter
  turn and a preset crop, found by their test tags in the UI dump, which
  `BenchScaffold` exposes as resource ids), undo once, press Home, kill the process
  (`backgroundAndKill`, and prove the pid changed), relaunch from the launcher intent, and
  read back: the editor is the screen shown, undo and redo are both available, and a
  screenshot's probe of the picture matches the one taken before the kill within a
  margin; redo then works; (b) join pass: the same for a join of three pictures with one
  trim. It must be seen to fail once on a planted fault (for example the app not writing
  the session on commit).
- PL-4's first case (configuration change, `recreate()`) stays an instrumented test as
  planned.
- The clean flow restores from the session the app writes (`SessionState.clean`); T09's
  own saved-state handle keeps only what is on screen. One source of truth: the session.
- The launcher icon: an adaptive icon in `app/src/main/res` drawn from `ui/common`'s
  `pb_ic_*` glyphs on the theme's neutral background is yours to make (D-24 concerns the
  icons inside screens; the app icon is the app's own).
- The picker: `SystemPicturePicker` reports "no picker on this device" as an empty result,
  the same as a cancel; check for a picker before launching, as your plan already does.

## 1. Purpose

The parts become one app a person can install and use: a home screen with three ways in (open one picture, open several for a join, remove metadata), the Photo Picker, two share targets ("Photo Bench" and "Remove metadata"), navigation between home, editor, join, save, clean and a help screen, state that survives rotation and process death as PL-4 lists, a manifest with no network, storage or backup, the release keystore created outside the repository and a signed release build proved with it (the signing hook in `app/build.gradle.kts` is T00's), and the end-to-end device cases for IN-1 to IN-4, JN-5, ED-7, OUT-4, PL-1, PL-2, PL-4, PL-5 and PF-1's scripted pass.

## 2. Context and orientation

- **Module:** `app` (Android application), namespace and application id `com.highsierralabs.photobench`, test APK `com.highsierralabs.photobench.test` (T00 §4.1). `app/build.gradle.kts` is T00's: it depends on every module, adds `:testing-ui` (and through it `testing`) on `androidTestImplementation`, minifies the release with R8 and includes `app/proguard-rules.pro` once this task writes it, and reads the release signing (T00 M7 item 1) from the properties file `-Ppb.keystoreProperties=<path>` names, else `keystore.properties` in `.keystores/photo-bench/` under the user's home folder, with the keys `storeFile` (relative to the properties file's folder), `storePassword`, `keyAlias`, `keyPassword`; else from the four environment variables `PHOTO_BENCH_KEYSTORE_FILE`, `PHOTO_BENCH_KEYSTORE_PASSWORD`, `PHOTO_BENCH_KEY_ALIAS`, `PHOTO_BENCH_KEY_PASSWORD`; without either it builds `app-release-unsigned.apk` and logs "Photo Bench: release unsigned (no keystore found)". This task writes `app/src/**` and `app/proguard-rules.pro`, nothing else in the repository, and makes the keystore outside it (M7).
- **Done before this task starts:** T00 (build, contracts, `testing`, scripts), T13 (`ui/common`: `PhotoBenchTheme`, `@style/Theme.PhotoBench`, `BenchScaffold`, `BenchTags`, `toolPlacement`, `BenchIcons`, `SystemPicturePicker`, the `pb_*` strings; `testing-ui`), T01 to T09. What each provides, by its plan's §4:
  - T04: `ImagingFactory.create(context, markPainter, stripper): ImagingParts(imaging, mediaSaver, sessions)`; sessions in `noBackupFilesDir/sessions/<id>/`.
  - T05: `EditorSnapshot(history, toolId)` with `start(source)`, `EditorViewModel.factory(services, initial)`, `snapshot: StateFlow`, `EditorScreen(viewModel, tools, onEvent)`, `EditorEvent.Save(doc) | RemoveMetadata(source) | Back`, `editorOwnTools()`; test tags `pb.editor.*`, `pb.geometry.*`, `pb.resize.*`.
  - T06: `CanvasMarkPainter()`, `markupTool()`; tags `pb.markup.*`.
  - T07: `JoinStart.fromUris(imaging, session, uris): JoinStartResult(doc, opened, refused)`, `JoinViewModel.factory(services, initial: History<JoinDoc>)`, `history: StateFlow`, `JoinScreen(viewModel, onNext, onBack)`.
  - T08: `SavePanel(doc, onSaved, onClose)`, `saveFileName(...)`.
  - T09: `CleanInput.FromUri | FromSession`, `CleanViewModel.factory(services, inputs)` (created with a `SavedStateHandle`; `refs: StateFlow<List<SourceRef.File>>`), `CleanScreen(viewModel, onDone)`.
  - T02: `FileStripper`, `core/meta`'s implementation of `core/model`'s `MetadataStripper` (file to file, T02 §4), which this task passes to `ImagingFactory.create`. There is no inspector contract (T00 D-T00-25): T09 calls `core/meta` itself.
  - T03: `layout(doc)`, which this task calls once at JN-5 to build the editor's source `SourceRef.Join(doc, layout(doc))` (the layout travels inside the ref, T00 §4.2.4, D-T00-21).
- **Terms.** *Flow*: what one task of the activity does from its first screen to its end: an edit, a join, a clean. Each flow has its own *session* (`SessionId`, T00 §4.4.5): its copied originals and `state.json`. *Route*: one screen on the back stack (`Home`, `Editor`, `Join`, `Clean`, `About`). *Entry*: a route plus its own `ViewModelStore` and `SavedStateRegistry`. *Origin*: how the flow began (`Home`, `ShareEdit`, `ShareClean`).
- **What restore covers** (PL-4, `architecture.md` §1): after a configuration change, everything; after process death, the open picture or join, every edit, the undo history and the screen (and the editor's tool), but not a gesture in progress, text being typed, zoom and pan, or a save that was running.
- **Facts this plan leans on:** `connectedAndroidTest` is never run (`AGENTS.md` §3); `am instrument` force-stops the target package when it starts and when it finishes unless told not to `[M]` (M1 checks `--no-restart`); the share sheet's behaviour with an `activity-alias` is `[I]` (D-13, `architecture.md` §10's last risk: proved first).

## 3. Scope

- **Owns:** `app/src/main/**` (manifest, `PhotoBenchApp`, `MainActivity`, navigation, the home and help screens, wiring, resources), `app/src/androidTest/**` (end-to-end cases), `app/src/test/**` (JVM tests of the app's pure parts), `app/proguard-rules.pro`.
- **Read-only:** everything else. A defect found in another module goes back to its plan (§5 "Defects found elsewhere").
- **Non-goals:**
  - Any feature's own screen or logic (T05 to T09), the picker (T13's `SystemPicturePicker`; this task creates one and puts it in `Services`, it does not implement one), sharing (each feature builds `shareIntent` and starts it), imaging (T04).
  - The build file, the gate and the device scripts (T00): what this task needs from them is in §11.
  - PF-3's frame measurements: its three cases are T05's two and T06's one (T05 §6, T06 §6), within the budget; this task adds none (§10).
  - README, screenshots, notices, the release copy of the APK and its check (T12).
  - The keystore's backup (the operator's, reminded at the closeout).

## 4. Interfaces

### Consumes

`contracts` (T00 §4.4): `Services(imaging, mediaSaver, sessions, picker, session)` and `LocalServices`, `SessionStore`, `SessionId`, `OpenResult`, `PicturePicker.rememberLauncher(maxItems, onResult)` and `PicturePicker.NO_LIMIT`, `EditorTool`; `core/model` (T00 §4.2): `SessionState(screen, editor, join, clean, extras)`, `SessionCodec`, `History`, `EditDoc.unedited`, `SourceRef`, `Limits`; `core/join` (T03): `layout`; `core/meta` (T02): `FileStripper`; `imaging` (T04): `ImagingFactory`; `ui/common` (T13): `PhotoBenchTheme`, `@style/Theme.PhotoBench`, `BenchScaffold`, `BenchTags`, `toolPlacement`, `BenchIcons`, `SystemPicturePicker`; the features' public APIs listed in §2; `testing` and `testing-ui` in androidTest (§6).

### Provides

Nothing to another module (nothing depends on `app`). To the release (T12) and the orchestrator:

- The installed app's components: `com.highsierralabs.photobench.MainActivity` (launcher, `SEND` and `SEND_MULTIPLE` of `image/*`, label "Photo Bench") and `com.highsierralabs.photobench.RemoveMetadataAlias` (an `activity-alias` of it, the same two filters, label "Remove metadata"), both exported. The fallback, if M1 shows the alias fails: a second activity `RemoveMetadataActivity` with the same filters and label (§5 M1).
- Test tags on the app's own screens (with `testTagsAsResourceId` on each root, so UI Automator sees them): `pb.home.root`, `pb.home.openOne`, `pb.home.openSeveral`, `pb.home.removeMetadata`, `pb.home.help`, `pb.message` (any message line or snackbar), `pb.guard.discard`, `pb.guard.keep`, `pb.about.root`, `pb.save.sheet`.
- The app's state for tests: none beyond the screen and the files. No test hook ships: a debug-only check reads nothing the release does not.
- The `@Smoke` subset (§6) for `device-suite.mjs --avd tablet --smoke` and `--avd api29 --smoke`.
- The release signing keystore, created once outside the repository (M7), and its certificate's SHA-256 fingerprint, which is public and goes into Progress for T12's check.

### As built (2026-12-17)

- Components as promised: `.MainActivity` (launcher, SEND and SEND_MULTIPLE of `image/*`, label "Photo Bench",
  `windowSoftInputMode="adjustResize"`, launch mode standard) and `.RemoveMetadataAlias` (same filters, label "Remove
  metadata", icon `@mipmap/ic_clean`); no fallback activity. The manifest has one `<queries>` intent (OPEN_DOCUMENT of
  `image/*`) so the home can tell whether a picture chooser exists on Android 10.
- Test tags as promised (`AppTags` in `AppRoot.kt`), plus `pb.message.dismiss` and `pb.busy` (the progress line).
- The debug build only: the string-array extra `pb.debug.intake` (file names in the app's `files/intake/`), Surprises.
- `checks/restore.mjs` (and its helpers `checks/lib/png.mjs`, `checks/lib/ui.mjs`): about 2 minutes on the phone AVD.
- Device cases (all in `app/src/androidTest`): `ShareTest` (4), `PickerTest` (2), `JoinToEditorTest`,
  `SavedFilesCarryNothingTest` (one plus the `@PhoneSuite` one), `WysiwygTest`, `LargePassTest`, `LayoutTest`, `ThemeTest`,
  `RestoreTest`. `@Smoke`: the four of ShareTest, `PickerTest.pickOne...`, `JoinToEditorTest`, the OUT-4 case,
  `LayoutTest`, `ThemeTest`, `RestoreTest`.
- Release signing: `CN=Photo Bench`, certificate SHA-256
  `F4:74:62:6D:0F:CB:12:B0:07:9D:0C:9E:68:5C:54:08:D2:99:53:E3:8B:13:C9:7C:7F:51:83:EF:C1:CD:59:6B`.

## 5. Plan of work

**M1. The share targets and the restore mechanics, proved first.** Goal: retire the two least certain parts before building on them. Work:
- A first manifest (§5 M5 has the whole of it): `MainActivity` with the launcher filter and `SEND`/`SEND_MULTIPLE` `image/*` filters (category `DEFAULT`); `RemoveMetadataAlias` (`targetActivity = .MainActivity`, `exported = true`, its own label from `strings.xml`, the same two filters). `MainActivity` at this stage only shows which component it was started as (`intent.component?.className`) and how many URIs it received.
- Proofs on the phone AVD, through `node scripts/device.mjs` only:
  1. `device.mjs shell --on phone --task T10 -- cmd package query-activities -a android.intent.action.SEND -t image/jpeg` lists both components of this package, each with its label.
  2. A `SEND` with no component, from the shell (`am start -a android.intent.action.SEND -t image/png --eu android.intent.extra.STREAM <uri of a row the test inserted>`), shows the system's chooser or resolver with both "Photo Bench" and "Remove metadata": a screenshot opened and described; and, as an inspection, the Files app's share sheet on a pushed picture showing both (the same screenshot rule).
  3. Started as the alias, `intent.component?.className` ends `RemoveMetadataAlias`; started as the activity, it ends `MainActivity`. Logged by the stand-in and read back.
  4. A share arriving while a flow is open: open the app from the launcher, start a flow, then send a share from the shell: record which task and which instance receive it (a new instance, or `onNewIntent` on the open one), and that the open flow is intact when its task is brought back.
  5. **`am instrument --no-restart`** on the phone AVD (API 36): a scratch `@TwoPhase` class in `app/src/androidTest` (`testing`'s annotation, T00 §4.6.1) whose `phase1` starts the activity, lets it save its state and presses Home, and whose `phase2` brings the task back with the launcher intent and reads whether `onCreate` received a saved state. Run with `node scripts/device.mjs two-phase --on phone --task T10 --module app --class <the class>` (T00 §4.8: `phase1` with `--no-restart`, `input keyevent HOME`, `am kill com.highsierralabs.photobench`, `phase2` with `--no-restart`, one result). Record whether the saved state arrived.
- Fallbacks: if proof 1, 2 or 3 fails, decided here and logged: the alias becomes a second activity `RemoveMetadataActivity` (a two-line subclass of `MainActivity` that sets the origin), with the same manifest entries. **If proof 5 fails, stop and report to the orchestrator**: the fallback, a self-instrumenting test module whose process is not the app's, needs owned paths this plan does not have and is the orchestrator's decision (`architecture.md` §10). Do not create it. Record the evidence in Progress, set PL-4's process-death case aside, and carry on with the milestones that do not need it (M2, M3, M5 to M8).
Proof: each numbered proof's output or screenshot in Progress, with the decision taken.

**M2. Wiring: the application, services, flows and the home screen.** Goal: IN-1 and IN-2 through the real picker contract. Work:
- `PhotoBenchApp : Application`: builds the process's parts once: `ImagingFactory.create(this, CanvasMarkPainter(), FileStripper)` (T04, T06, T02) and one `SystemPicturePicker()` (T13). Calls `sessions.deleteOlderThan()` once at start on a background dispatcher. Each flow gets its own `Services(parts.imaging, parts.mediaSaver, parts.sessions, picker, session)` with the flow's `SessionId` (T00 §4.4.9: one per flow), provided through `LocalServices` around the flow's routes. There is no preferences, sharer or inspector service (T00 D-T00-25): T08 keeps its own settings store, the features share with `shareIntent`, T09 calls `core/meta` itself.
- `MainActivity : ComponentActivity`: `enableEdgeToEdge()`, then `setContent { PhotoBenchTheme { CompositionLocalProvider(LocalServices provides services) { AppRoot(...) } } }`. Launch mode `standard` (§10).
- `AppViewModel(savedStateHandle)` owns the back stack of entries and the current flow's `SessionId` (both in the `SavedStateHandle`), the origin, and whether the save sheet is open (a plain field: kept across rotation, dropped by process death, §10).
- `RouteEntry`: per route, a `ViewModelStoreOwner`, `SavedStateRegistryOwner`, `LifecycleOwner` and `HasDefaultViewModelProviderFactory` (so T09's `CleanViewModel` gets a `SavedStateHandle` that survives process death), its saved state kept in the activity's registry under `pb.entry.<id>`, its store cleared when the route is popped. `AppRoot` provides `LocalViewModelStoreOwner` and `LocalSavedStateRegistryOwner` per entry. Hand-written (D-12): no navigation library.
- Home: `BenchScaffold` (T13) with three large actions and a help action in the top bar, icons from `BenchIcons`: "Open a picture" (`picker.rememberLauncher(1, ...)`), "Join pictures" (`rememberLauncher(Limits.JOIN_MAX_CELLS, ...)`), "Remove metadata" (`rememberLauncher(PicturePicker.NO_LIMIT, ...)`, which `SystemPicturePicker` clamps to the system's own maximum; OUT-5 sets no number). A result of one picture from "Join pictures" opens the editor with a message ("A join needs at least two pictures; this one opened on its own"). An empty result (cancelled) does nothing. `SystemPicturePicker` reports a missing picker as an empty result too (T13 §4), so before launching the home checks that a picker exists (`ActivityResultContracts.PickVisualMedia.isPhotoPickerAvailable(context)`, or an activity resolving the fallback's intent) and otherwise shows "No picture chooser is available. Share pictures to Photo Bench from another app instead." (§10).
- Starting a flow: create a session (`sessions.create()`) and the flow's `Services`; then, in the entry's ViewModel scope: one picture: `imaging.open(uri, session)`, then push `Editor` with `EditorSnapshot.start(ref)`; several: `JoinStart.fromUris(imaging, session, uris)` (T07, which opens them in order), then push `Join` with `History.of(doc)`, or, when only one opened, `Editor` on `opened.single()` with the message above; clean: push `Clean` with T09's `CleanInput.FromUri` list (T09 opens the URIs itself in that session). While the copies are made the home shows a progress line; a 50 MP copy takes a moment.
- IN-4's message for refused inputs, from `strings.xml`: "<name> can't be opened. Photo Bench opens JPEG, PNG, WebP and HEIC pictures." (`OpenResult.Unsupported`), or "<name> can't be read." (`OpenResult.Unreadable`); several refusals in one line each; all refused: the home stays, with the messages.
Proof: device cases `PickerTest.pickOneOpensEditorWithThatPicture` and `PickerTest.pickSeveralOpensJoinInOrder`; the home at phone portrait and landscape, light and dark, screenshotted and described.

**M3. Share intents, navigation, back and the guard.** Goal: IN-3, IN-4, JN-5 and the routes between the features. Work:
- On `onCreate` with no saved state, read the launch intent: `MAIN` gives `Home`; `SEND`/`SEND_MULTIPLE` to `MainActivity` gives an edit flow (one URI) or a join flow (two to nine, in the order received: `EXTRA_STREAM` first, `ClipData` when `EXTRA_STREAM` is absent; more than nine: the first nine and the message "A join takes up to nine pictures; the first nine were used."); to the alias, a clean flow with every URI. The origin is recorded. With saved state, the intent is ignored (the flow is restored, M4). `onNewIntent` (if M1 showed a share can reach an open instance): when the open flow has unsaved changes, a dialog "Open the shared pictures? Unsaved changes to the current picture will be lost." with Discard (`pb.guard.discard`) and Keep (`pb.guard.keep`); otherwise the new flow replaces the old one at once.
- Routes and back:
  - `Editor`: `EditorScreen` with `tools = editorOwnTools()` with `markupTool()` inserted after geometry (T05 §4's order); `EditorEvent.Save(doc)` opens the save sheet (`ModalBottomSheet` holding `SavePanel(doc, onSaved, onClose)`, tagged `pb.save.sheet`); `onSaved` records the saved document for the guard; `EditorEvent.RemoveMetadata(source)` pushes `Clean` with `CleanInput.FromSession(source)` in the same session (its `onDone` pops back to the editor and does not delete the session); `EditorEvent.Back` is back.
  - `Join`: `JoinScreen`; `onNext(doc)` pushes `Editor` with `EditorSnapshot.start(SourceRef.Join(doc, layout(doc)))`, the capped layout computed here with T03's `layout` (JN-5); `onBack` is back.
  - `Clean`: `CleanScreen`; `onDone` ends the flow.
  - `About`: the help screen (M5).
  - Back from the first route of a flow ends the flow: from a home-started flow it returns to `Home`; from a share-started one it finishes the activity, so the user is back in the sending app. Back on `Home` finishes. Ending a flow deletes its session.
  - The guard: leaving an editor whose current document differs from the last saved one (or from the start, when never saved) after at least one commit, or a join with at least one commit that has not reached a save, asks "Discard your changes?" (`pb.guard.discard`, `pb.guard.keep`). Back from an editor opened from a join returns to the join, asking only about edits made in the editor; a later Next starts a new editor from the join as it then stands (§10).
- Persisting (this task is the one writer of the session file, `architecture.md` D-28; no feature and no `ToolHost.commit` writes it): whenever the editor's `snapshot`, the join's `history`, the route stack or the clean flow's `refs` changes, the flow's `SessionState` is rewritten with `sessions.write(session, state)` on a background dispatcher, latest value wins (a conflated channel): `screen` = the route stack (`home>join>editor`), `editor` = `snapshot.history`, `join` = the join's history, `clean` = `CleanViewModel.refs`, `extras` = `editor.tool` (the active tool id), `origin`, `editor.savedIndex` (where the last save was in the history, for the guard). The session lives in `noBackupFilesDir/sessions/<id>/` (D-14 as corrected).
Proof: device cases `ShareTest.*` and `JoinToEditorTest.cropAndMarkOnAJoinExportAsExpected`.

**M4. State across rotation and process death.** Goal: PL-4. Work:
- Rotation: everything lives in the `AppViewModel`, the entries' stores and the features' ViewModels; the activity reads nothing from the launch intent when a saved state exists. The save sheet stays open across rotation (its panel keeps its own state, T08 §4).
- Process death: the `SavedStateHandle` gives back the `SessionId` and the entries' ids; `sessions.read(id)` gives the `SessionState`; the routes are rebuilt from `screen`; the editor from `EditorSnapshot(state.editor, extras["editor.tool"])`; the join from `state.join`; the clean flow from its own `SavedStateHandle` (T09 §4). Not restored: the save sheet (closed), a running save, zoom and pan, a gesture, text being typed (PL-4). If the session is gone or unreadable (`read` returns null, for example after the 7-day clean-up), the app opens `Home` with "The previous session could not be restored." and starts no flow.
- The process-death case runs as a `@TwoPhase` class through T00's runner, as proved in M1 (if M1's proof 5 failed, this case waits for the orchestrator's decision; see M1).
Proof: device cases `RestoreTest.recreateKeepsEditorJoinAndSheet` and `RestoreTest.processDeathRestoresTheSession` (two phases).

**M5. Manifest, privacy, theme, edge-to-edge, help.** Goal: PL-2, PL-3 and the brief's non-goal statement. Work:
- The manifest: `<application android:name=".PhotoBenchApp" android:label="@string/app_name" android:icon="@mipmap/ic_launcher" android:roundIcon="@mipmap/ic_launcher_round" android:theme="@style/Theme.PhotoBench" android:allowBackup="false" android:fullBackupContent="false" android:dataExtractionRules="@xml/data_extraction_rules" android:enableOnBackInvokedCallback="true" android:supportsRtl="true">` (D-22: the extraction rules exclude every domain for cloud backup and device transfer); `MainActivity` with `android:windowSoftInputMode="adjustResize"`; no `uses-permission`, no provider, no service, no receiver of this app's own. An adaptive launcher icon (monochrome layer included) and a variant for the alias, so the two targets differ in the share sheet; their foregrounds use glyphs from `ui/common`'s `pb_ic_*` set (for the alias, `pb_ic_clean`) inside the app's own adaptive-icon XML, so the app draws no icon set of its own (D-24; a missing glyph is a contract change request to T13); T11 may refine both.
- The merged manifest: after a release build, `aapt2 dump permissions` and `aapt2 dump xmltree --file AndroidManifest.xml` of the APK are read (the gate runs T00's `checkReleaseManifest` from `scripts/lib/manifest-check.mjs` on it: permissions, SDK levels, backup off, both share targets with their labels, T00 M7 item 3); everything that libraries add is listed in Progress: the expected `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` of AndroidX core, the startup provider and the profile installer's receiver (whose `android.permission.DUMP` is a permission required of a caller, not one the app holds). Anything with `INTERNET`, storage or media is a stop: it would break PL-3.
- Theme and insets: `@style/Theme.PhotoBench` (T13) on the application, so the window background matches light and dark before Compose draws; `enableEdgeToEdge()` with the default system bar styles; every route inside `BenchScaffold` or with `WindowInsets.safeDrawing` padding; checked on API 29 and 36.
- `About` (from the home's help action, tagged `pb.about.root`), plain text from `strings.xml`: what the app does; **privacy**: the app has no network permission and cannot connect to the internet; it sees only the pictures you choose or share to it; originals are never changed; copies of the pictures you open are kept inside the app, not in your gallery and not backed up, until you leave the picture or for at most 7 days, so an interrupted session can be restored; every saved picture has its metadata removed (location, camera, dates, software, author, comments, thumbnails, XMP, IPTC, Content Credentials), and the colour profile is kept; **limits**: Ultra HDR is not kept: edited and cleaned Pixel photos are standard dynamic range, so they look the same in most apps but lose the extra brightness on HDR screens (`architecture.md` §1, the brief §6); HEIC pictures cannot be cleaned without re-encoding, so Remove metadata offers a JPEG copy; **open-source licences**: the libraries in the app (AndroidX, Jetpack Compose, Kotlin, kotlinx.coroutines and the AndroidX dependencies the release runtime classpath lists, read with `./gradlew :app:dependencies --configuration releaseRuntimeClasspath`), all under the Apache License 2.0, with its text from `res/raw/apache_license_2_0.txt` (the licence's own text; its source recorded in §10); the version name.
Proof: device cases `ThemeTest.followsTheSystemDarkSetting` and `LayoutTest.toolsBesideOnWideUnderOnNarrow`; screenshots of every route at phone portrait and landscape in light and dark, and the tablet in landscape and portrait (when the orchestrator has the tablet AVD up), opened and described.

**M6. What you see is what you save, metadata end to end, and the 50 MP pass.** Goal: ED-7's third case, OUT-4 on saved files through the real stripper, PF-1's scripted pass. Work: the cases of §6; nothing new in the app unless they find a defect.
Proof: `WysiwygTest`, `SavedFilesCarryNothingTest` and `LargePassTest` pass and each was seen to fail on its planted fault.

**M7. The release build.** Goal: a signed, minified release that runs. Work:
- **The keystore, once, outside the repository** (`docs/BRIEF.md` §7). A scratch Node script in `.tmp/T10/make-keystore.mjs` (never tracked) that: resolves the folder `.keystores/photo-bench/` under `os.homedir()`, creating it; **refuses if `keystore.properties` or the keystore file already exists** (it never overwrites a key); makes a password with `crypto.randomBytes(24).toString('base64url')`; writes `keystore.properties` with `storeFile=photo-bench-release.p12`, `storePassword`, `keyAlias=photo-bench`, `keyPassword` (the same value: PKCS12 keeps one password); runs the JDK's `keytool -genkeypair -keystore <folder>/photo-bench-release.p12 -storetype PKCS12 -alias photo-bench -keyalg RSA -keysize 4096 -validity 36500 -dname "CN=Photo Bench" -storepass:env PB_KS_PASS -keypass:env PB_KS_PASS` with the password only in the child's environment; then `keytool -list -v ... -storepass:env PB_KS_PASS` and prints only the line `SHA256:` of the certificate. Nothing prints the password, the folder's full path or the properties file's content; the script's output goes into Progress as "keystore created; certificate SHA-256 <fingerprint>". The key names in the properties file are the ones T00's build file reads (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`; T00 M7 item 1). The JDK is Android Studio's (`AGENTS.md` §1). This task does not touch the build file's signing hook, which is T00's.
- `app/proguard-rules.pro`: start empty but for a comment; add a rule only when a release run shows it is needed, each with the reason (the app uses no reflection; the session codec is hand-written, T00 §4.2.8).
- Release runs: `./gradlew :app:assembleRelease` (signed: `apksigner verify --print-certs` shows the fingerprint above); with `-Ppb.keystoreProperties=<a path that does not exist>` and none of the four `PHOTO_BENCH_KEY...` variables set, it builds `app-release-unsigned.apk` and prints the one "Photo Bench: release unsigned (no keystore found)" line, which is the clear behaviour when neither is present. On the phone AVD: uninstall this app's debug build (`device.mjs uninstall`, this build's own package), install the release APK (`device.mjs install`), open it from the launcher, share a generated picture into it from the shell (the executor finds a working way to give the shell's `am start` a readable URI, for example a picture pushed under `/data/local/tmp/photobench-t10/`, copied into `Pictures/` by `device.mjs shell` and scanned, with `--grant-read-uri-permission`; records what worked), crop, add a line, save, and see the saved file appear (`content query` on MediaStore through `device.mjs shell`); screenshot each step. Then reinstall the debug build.
Proof: the signed release's verification line; the unsigned run's line; the release session's screenshots, opened and described; no crash in `logcat` for the package during it.

**M8. The smoke subset on the other emulators.** Goal: PL-1 on the tablet, PL-5 on Android 10. Work: the `@Smoke` cases of §6; the orchestrator brings up the tablet and the Android 10 AVDs (`emu.mjs` is theirs) and runs `node scripts/device-suite.mjs --avd tablet --smoke` and `--avd api29 --smoke`, or tells this task to. `architecture.md` §10 asks for the Android 10 pass when this task lands, not at the release.
Proof: both suites pass, with their `QUALIFY` lines (on Android 10, `ThemeTest` skips: per-app night mode needs API 31); screenshots of home, editor and join on the tablet in both orientations and on Android 10, opened and described.

**M9. Version 1.1 (DC-01, `architecture.md` §11.2 item 3).** Written 2026-12-18 before any code. Device role `phone`
(`phone2` free as a second). Every other 1.1 part has landed (T00 M9, T02 M7, T04 M10, T05 M7, T06 v1.1, T07 M6, T08 M5,
T09 M5, T13 M7).
- **Compile and fit.** `check-task T10` first; fix in `app/` whatever no longer compiles or fits. Read beforehand: the app
  has no `when` over `Mark`; `SavePanel(doc, onSaved, onClose, modifier)` and `CleanViewModel.factory(services, inputs)`
  (default `lister = MetaLister`) keep the app's calls; the guard (`Guard.editorDirty`/`joinDirty`) compares with the
  history's first document, which is what Reset returns to, so a Reset to the start leaves nothing to ask about; restore
  hands each feature the whole persisted `History`, so `History.first` survives a process death.
- **Device cases** (app `androidTest`, new file `V11Test.kt`; generated pictures and `testing`'s fabricated metadata only):
  - `CircleThroughTheAppTest.outlineAndFilledCircleSavedAsShown` (ED-8, 3 of 3 with T06's two `MarkupCircleTest` cases):
    a grey card shared in; markup, Circle; an outline circle in one colour placed by a tap, Filled, a filled circle in
    another colour placed by a drag; the document holds the two circles (filled false and true); saved as PNG through the
    sheet; in the file, at each circle's centre and on its ring (mapped through `affine then sourceToOutput`): the outline's
    colour on its ring and the grey at its centre, the filled one's colour at its centre and half way out. Planted fault:
    the app's wiring hands imaging a painter that skips circles.
  - `RenamedSaveTest.renamedSaveIsStoredAndATakenNameNumbered` (OUT-7, 3 of 3 with T08's two): a card shared in; the
    editor's save sheet (the app's `ModalBottomSheet`); a typed name in `pb.save.name`; Save: the row's `DISPLAY_NAME` is the
    name plus `.jpg` and the result line names it; Done, Save again with the same name: the stored name is
    `<name> (1).jpg`, the result names it and `pb.save.result.taken` is shown. Planted fault: the app's Services hand the
    sheet a saver that stores under a fixed name.
  - `ViewerThroughTheAppTest.sharedToRemoveMetadataShowsPlantedValuesAndLogsNone` (OUT-8, 3 of 3 with T09's two):
    `Fixtures.viewer(JPEG|PNG|WEBP)` shared to the alias in one `SEND_MULTIPLE`; on the clean screen each (i) opens the
    viewer; the listing the real `MetaLister` gives for the same bytes misses nothing planted, and each planted field's value
    from it is on the screen (UI Automator, the list scrolled to its end); Back closes; then this process's `logcat` holds
    none of `ViewerPlanted.STRINGS`. Planted fault: the app builds the clean screen with no lister (no (i)).
- **External check** `checks/restore-v11.mjs` (new; ED-9 3 of 3 with T05's `ResetTest` and T07's join case, and PL-4's
  process-death check carried to the 1.1 document): one flow from outside, the debug intake: three cards shared, the join's
  column layout (one commit), Home, kill, relaunch: the join, Reset gives the starting picture and is then disabled, Undo
  the column layout; Next; in the editor an outline circle and a filled circle by taps, the tool closed; Home, kill,
  relaunch: the editor with both circles (probe and the session file's two `circle` entries, filled false and true), Reset
  gives the picture as the editor opened it and is then disabled, Undo the circles. A separate script, not a third pass of
  `restore.mjs`, so each stays under the runner's 5 minutes (restore.mjs took 229 s). Planted fault: the restore hands the
  features a history of the present only (Reset disabled after the relaunch).
- **The save sheet with the keyboard up, in the app** (T08's open point): on the phone AVD through the app's own sheet
  (portrait, `ModalBottomSheet`, 60% of the screen height) and side panel (landscape): the field, its message and Save
  reachable with the keyboard up; Done brings the panel back. A fault in `app/` is fixed here; one in `feature/save` is a
  defect for T08.
- **Release:** `./gradlew :app:assembleRelease`; versionName 1.1.0, versionCode 2, no `android.permission` entry
  (`aapt2 dump badging`, `checkReleaseManifest`).
- **A user's look** at the five additions through the app on the phone AVD, portrait and landscape; anything wrong or
  awkward goes to the report (polish list); only `app/` is fixed here.
- Acceptance: `check-task T10` and `check-task T10 --device --on phone` pass; each new case and the new check seen to fail
  once on its planted fault, then pass; the release facts above; screenshots opened and described.

**M10. Version 1.1 fixes and polish.** Written 2026-12-18 09:26 (start 09:25 by `date`; limit 75 minutes, so 10:40). Device role
`phone2`, shared with T06 through the lease (released the moment I stop looking). Source: the second stranger's report
(`stranger-2/REPORT.md`), items 1.6 and 2.12. Two items, nothing else in `app/` changes:
- **P [1.6] About says "The file name is kept".** Pictures chosen in the Photo Picker come with no file name (C-2: the
  picker hides it) and their copies get a dated name, so the line overstates. New `about_privacy_name`: the name is kept when
  the picture comes with one (shared in from another app), otherwise the copy gets a dated name, and the save screen lets
  you name it. Short. T09 words the same point on the Remove metadata screen in parallel ("The file name is kept when the
  picture comes with one"), so the About line uses that sense; no code reads the string except `AboutScreen`. `HelpTextTest`
  pins the old text and is updated with it. Before and after screenshots of the About screen, opened.
- **P [2.12] "Edit a picture" opens a picker that allows several pictures.** To check: what the home asks the picker for
  (`rememberLauncher(1)` -> `SystemPicturePicker` -> `PickVisualMedia` or `PickMultipleVisualMedia`), what the picker then
  shows on the AVD (the report's `shot-003.png` shows a selection counter, Preview and Done), and what happens when more than
  one is picked. If the editor flow is for one picture, ask for one; log what was found and done.
- Acceptance: `check-task T10` exits 0 (JVM tests include the updated `HelpTextTest`); About screen before and after,
  opened; the picker looked at on `phone2`.

**M11. Version 1.2 (DC-02, `architecture.md` §12.2 item 4, §12.3).** Written 2026-12-18 before any code. Device role
`phone` (`phone3` free as a second). Landed: T00 M10, T04 M11, T07 M9 and M10, T13 M9, T05 M10; T13 is working on
`ui/common` at the same time (a compile failure there: wait and retry).
- **Wiring.** Nothing is expected to change in `app/src/main`: the editor and the join compose `PreviewPage` themselves
  from `Services.imaging` (the real `AndroidImaging`, through `AppWiring`). To check in the real app's window (edge to
  edge, `enableEdgeToEdge()`): the page covers the whole screen with the bars hidden, in portrait and landscape, and the
  bars come back on Back. A fault found in `app/` is fixed here; one elsewhere is a defect for its owner.
- **Device cases** (new file `app/src/androidTest/.../V12Test.kt`; generated pictures only, made in code):
  - `EditorPreviewAndLoupeThroughTheAppTest.turnedCroppedMarkedPreviewIsSharpPastActualSize` (ED-10 and ED-11 through the
    app, merged): a 6000 x 4000 (24 MP) JPEG made in code (a 1 px black and white checker, kept in the app's cache between
    runs) shared in; geometry: a quarter turn, then a held drag of the crop's left edge: while held, the loupe is where
    `LoupePlacement` puts it for that finger, its light line at its centre, the outside of the box shaded (darker) on the
    line's outer side; after the lift no light line there; the crop committed. Markup: a line in a saturated colour. The
    Preview: the picture's rectangle has the output's aspect and the line's colour is on it (the document as saved, not the
    source); a double-tap and a pinch zoom past 100%: the checker shows as squares of 2 to 4 screen px with full contrast
    (the 2400 px base preview alone shows a flat grey there, so the squares come from the real region renderer); Back
    closes it, the bars come back, the history and the document are unchanged.
  - `JoinPreviewAndCutThroughTheAppTest.previewThenCutDropCutApplyUndoRedoSave` (ED-10 on a join, JN-9, merged): three
    cards shared (the first with a band on its right edge); Preview from the join: the three colours in order; Back: the
    join's history unchanged. A seam drag held: the left card keeps its rectangle and its cut part is darker; the lift: X and
    the checkmark on screen, Preview and Next disabled; X: the document and history unchanged; drag again, the checkmark:
    one history step, the left card's right edge trimmed, the row closed up; Undo: the untrimmed join; Redo; Next and Save
    as PNG: the saved file's width is the trimmed layout's canvas and the band's colour is gone.
  - `checks/restore-v11.mjs` gains one step (cheap: one more kill): a pending cut on the column layout (a seam swipe,
    lift, X on screen), Home, kill, relaunch: the join as committed (probe), no X or checkmark, Next enabled.
- **Planted faults** (§12.3), each failing a named case with its message, put back exactly (SHA-256 before and after):
  the app's Services hand the features an `Imaging` whose OUTPUT paint and region draw the unedited source (the preview
  shows the source); the crop loupe's focus shifted by `loupe.lineWidthPx` (in `feature/editor`'s `GeometryTool`, as the
  brief allows, restored at once); the checkmark trimming the opposite edge (in `feature/join`, same). Where a plant is not
  cheap at app level the module cases (T05, T07, T13) are named.
- **Release**: `:app:assembleRelease` builds 1.2.0, versionCode 3, no `android.permission` (`aapt2 dump badging`,
  `checkReleaseManifest`); on `phone`, this build's debug package uninstalled first, the release installed, the three
  additions looked at, screenshots portrait and landscape; then the release removed and the debug build reinstalled.
- Acceptance: `check-task T10` and `check-task T10 --device --on phone` pass; each new case and the new check step seen to
  fail once on a planted fault, then pass; the release facts; screenshots opened and described.

**M12. Version 1.3 (DC-04, `architecture.md` §13.1 "Home", §13.2 item 4, §13.3).** Written 2026-12-18 before any code.
Device role `phone` (`phone2` free as a second). Landed: T08 (b1a685a), T06 (1c5112f), T13 (1888412), T05 (952e038), T07
(f874875); T07 is moving the X and checkmark nearer the picture in `feature/join` at the same time.
- **Wiring (ED-13).** `EditorEvent.Home` and `JoinScreen(onHome = ...)` call a new `AppViewModel.home()`: the same guard as
  Back (`GuardRequest.Leave`, the same title and body strings, Discard and Keep), with the action `END_FLOW_TO_HOME`, so
  Discard (or nothing unsaved) runs `endFlow(toHome = true)`: the whole flow ends at the app's home for a home-begun and a
  share-begun flow alike, and for an editor reached from a join. Keep leaves everything as it was. Nothing moves while the
  guard is open (`home()` and `back()` return at once while it is). Process death with the guard open: as Back's (the guard
  is a plain field, dropped). Decision: the test is the whole flow's (`flowDirty()`: the editor's or the join's unsaved
  work, whichever routes are on the stack), because Home drops all of it; the body names the editor when the editor is
  dirty, else the join.
- **Device cases** (new `V13Test.kt`, generated pictures only): (1) `SaveNameAndRotateThroughTheAppTest`: a card shared in;
  markup, a long coloured text placed, selected, its rotate handle dragged a quarter turn (held gesture through the
  instrumentation); save sheet: clear the name: the field's text empty, no node in the field shows the default, the line
  under it names it; Save: the row's DISPLAY_NAME is the default plus `.jpg`; in the saved file the text's colour bounds are
  taller than wide. (2) `HomeThroughTheAppTest`: Home right of Reset in the editor's and the join's top bars; Home with
  nothing changed goes straight home; with an edit the guard; Keep stays; Discard goes home; from an editor reached from a
  join one question and the whole flow ends; a share-begun flow lands on the home. (3) `JoinCutButtonsThroughTheAppTest`:
  a vertical seam cut pending: X and check above the picture's top, side by side; a horizontal seam: right of the picture,
  X above; neither overlapping the picture (no exact positions: T07 is moving them).
- **Planted faults** (§13.3), SHA-256 before and after: the name field showing the default as text, a rotate drag the
  opposite way, a Home that skips the question (app), buttons drawn over the picture.
- **Stale checks:** `V12Test.kt` and `checks/*.mjs` updated where the new buttons' places made them stale.
- **Release:** `:app:assembleRelease` 1.3.0, versionCode 4, no `android.permission`; looked at in both orientations.
- Acceptance: `check-task T10` and `check-task T10 --device --on phone` pass (both restore checks included); each new case
  seen to fail once on its plant, then pass; the release facts; screenshots opened and described.

**M13. Version 1.3 review repairs (triage-10 findings 1 and 9).** Written 2026-12-19 before any code. Role `phone`
(`phone2` free). T05's side landed in 8f9d828 (`EditorEvent.Home(val snapshot)`, taken after `finishPending()`).
- **Finding 1 (ED-13, data loss).** `AppRoot.kt`: on `EditorEvent.Home` the app takes `e.snapshot` through
  `app.onEditorSnapshot(entry.id, e.snapshot)` before `app.home()`, so the guard judges a history that holds the committed
  draft. No other place in `app/` names `EditorEvent.Home`. Case: `HomeThroughTheAppTest` gains a section: a card shared
  in, Markup, Text, the picture tapped, a text typed, Home without Done: the guard asks; Keep stays with the text in the
  history; Home again, Discard goes home. Failing first on the plant `is EditorEvent.Home -> app.home()` (the snapshot
  dropped, what the old wiring amounted to).
- **Finding 9 (a check that passed a wrong product).** The same case's join part presses the join's own Home: unchanged,
  straight home; after a layout change it asks, Keep stays on the join (history unchanged), Discard goes home; then the
  existing editor-over-a-join part. Failing first with `onHome` removed from `JoinScreen(...)` in `AppRoot.kt`.
- Acceptance: both plants fail the case, restored by SHA-256; `check-task T10 --device --on phone` passes, both restore
  checks included.

**Defects found elsewhere.** A case that fails because of another module's code is not worked round here: no copy of its code, no cast, no local patch. The executor records it under Surprises as "Defect in Tnn: <one line>", with the failing case, what it expected and saw, the file and line in that module, and the smallest way to see it (a debug host scene or a single test); tells the orchestrator in its next report; and carries on with the milestones the defect does not block. The orchestrator reopens that plan (`in-progress`) and has its executor fix it; this task reruns the case afterwards. If the defect blocks every remaining milestone, this plan goes `blocked` with the reason in Progress.

### Version 1.6 (DC-07), M17: the blur tool in the app

Written by the orchestrator with design 6 (`architecture.md` §15.2, §15.4); the executor fills in
the detail before its first line of code. Needs T00 M16, T04 M13, T05 M14, T13 M18 and T15.

- The editor's tool list: Crop & turn, Markup, Blur (`blurTool()` from `feature/blur`), Resize.
- The help screen: the tool in its list of what the editor does, and BL-7's caution (a blur makes a
  thing hard to read; only Solid is sure to hide it).
- End-to-end cases in the app's device suite: BL-1 (Blur is in the tool row on a single picture and
  on a join, and opens); one pass through the real app that places an area, saves, and reads the
  saved file (the area is there; OUT-4's read-back passes); BL-8's restore: `recreate()` and a
  killed process with two areas come back with them and the file saved after is the same (the
  killed-process half in `checks/`, as the other restore checks are).
- The planted faults of §15.4 that live here: areas dropped when a session is read back.
- The release build (R8 still needs no rule, or say which).

Proof: `node scripts/check-task.mjs T10 --device`; the app on the emulator at phone portrait and
landscape, the tool used once by hand through `device.mjs input`, screenshots opened and described.

**The executor's detail (2026-12-23, before the first line of code).** Role `phone`.

- **Wiring.** `AppRoot.kt`: the tool list becomes `own.take(1) + markupTool() + blurTool() + own.drop(1)`. Nothing else in
  `app/src/main` should have to change: areas are part of `EditDoc`, so the session, the guard and the save carry them.
- **Help.** "What it does" names blurring; a second paragraph (`about_blur`) says what the tool does and that only Solid is
  sure to hide a thing. A JVM case (`BlurHelpTest`) holds the text and that the screen shows it.
- **Device cases** (new `V16Test.kt`, class `BlurThroughTheAppTest`, generated pictures only):
  - `blurIsInTheRowOnAPictureAndOnAJoin` (BL-1): the four tools in order, left to right, and Blur opens its controls, on
    one picture and on a join; an area placed on the join is in its document. Fault: the tool left out of the list.
  - `aSolidAreaIsInTheSavedFile` (the pass through the app; OUT-4): a PNG with every kind of metadata, a Solid square
    placed by a tap, saved as PNG: inside the outline every pixel is the colour, outside every pixel is the source's,
    `CleanCheck`. Fault: the save is handed the document without its areas.
  - `recreateKeepsTwoAreas` (BL-8, 1 of 2): a Solid and a pixelated area, the tool open, saved; `recreate()`: the same
    history and tool, the same picture on the screen, and a second save with the same pixels. Fault: areas dropped when a
    session is read back, and an activity that starts afresh from its intent.
- **The killed process** (BL-8, 2 of 2) goes into the editor part of `checks/restore-v11.mjs`, which already ends in one kill
  with marks on a join: two areas join the two circles, a save before the kill and one after are compared pixel by pixel,
  and the session file is asked for its areas. No launch and no kill is added. Fault: areas dropped when a session is
  read back (planted in `SessionMapping.fromState`, this plan's half of the read).
- A JVM round trip of a history with areas through `SessionMapping` and the codec.
- The release build: `:app:assembleRelease` in this task's own build root, its manifest read.

## 6. Validation and acceptance

Commands (each Gradle call preceded in the same shell call by `export JAVA_HOME="C:/Program Files/Android/Android Studio/jbr"`):

- `node scripts/check-task.mjs T10` exits 0 (compile, `app` JVM tests, debug and androidTest builds).
- `node scripts/check-task.mjs T10 --device` exits 0 on the phone AVD; the app's device cases together under 4 minutes (starting value; §10 says what moves if the gate goes over).
- The two-phase case: `check-task.mjs T10 --device` runs every `@TwoPhase` class through T00's `two-phase` runner after the other cases (T00 §4.8); one by itself with `node scripts/device.mjs two-phase --on phone --task T10 --module app --class <Class>`.
- `node scripts/deps-check.mjs` and `node scripts/gate.mjs` pass (the gate is the orchestrator's; this task runs it once at the end, with the orchestrator's leave).
- The release build's permission list (from the gate's check, or `aapt2 dump permissions` on the APK) holds no `android.permission.*`; `aapt2 dump xmltree --file AndroidManifest.xml` shows both share targets with `SEND` and `SEND_MULTIPLE` for `image/*`, the alias's label resolving to "Remove metadata", and `allowBackup` false.

**JVM unit tests** (outside the case count): `IntentRoutingTest` (MAIN, SEND with one, SEND_MULTIPLE with three in order, SEND_MULTIPLE with twelve, SEND with `ClipData` only, the alias with two, an intent with no stream: each gives the expected flow, URI list and message), `BackStackTest` (push, pop, end of a flow by origin, the guard's conditions, the encoded `screen` round trip), `SessionStateMappingTest` (a flow's state to `SessionState` and back, with the editor's tool and the saved index).

**Device cases** (phone AVD, in the gate unless marked; generated pictures from `testing` only, inserted as MediaStore rows with `MediaStoreFixtures.insert` (names starting `pbtest_`) and removed with `MediaStoreFixtures.deleteWithPrefix`; intents delivered by `startActivity` from the instrumentation to the installed app, with an explicit component so the system resolver is not shown; screens read with a Compose test rule attached to the started activity, `captureToImage`, UI Automator by resource id, and `SavedFiles`/`CleanCheck` on saved bytes). At most three per commitment across all plans; this task's count is given. Each was seen to fail once on its planted fault.

| Case | Commitment (count) | Does and reads | Planted fault |
|---|---|---|---|
| `PickerTest.pickOneOpensEditorWithThatPicture` (`@Smoke`) | IN-1 (1 of 1) | Espresso-Intents stubs the picker's intent (`MediaStore.ACTION_PICK_IMAGES`, the Play services backport's action or `ACTION_OPEN_DOCUMENT`, whichever the contract sends on this device) with a red-cornered test card's URI; tap `pb.home.openOne`: the editor root appears; the viewport's capture has the card's red corner colour and is not blank; a second run with a green card gives a different capture | The result handler opens the editor on the first picture of the session instead of the returned one |
| `PickerTest.pickSeveralOpensJoinInOrder` | IN-2 (1 of 1) | The stub returns three colour cards as `ClipData` in the order blue, red, green; tap `pb.home.openSeveral`: the join screen's capture has blue, red, green at the three cells' centres, left to right | The URIs are sorted by name before opening |
| `ShareTest.sendOneOpensEditor` (`@Smoke`) | IN-3 (1 of 3) | `ACTION_SEND` of one card to `MainActivity`: the editor, the card's colours in the viewport; back finishes the activity (origin share) | `SEND` is routed to the join flow |
| `ShareTest.sendMultipleOpensJoinInOrderReceived` (`@Smoke`) | IN-3 (2 of 3) | `ACTION_SEND_MULTIPLE` of four cards in an order unlike their names' order: the join's cells in that order (colour probes) | The list is reversed |
| `ShareTest.aliasOpensCleanFlow` (`@Smoke`) | IN-3 (3 of 3) | `ACTION_SEND_MULTIPLE` of two JPEGs made with `Fixtures.withMeta(bytes, FixtureFormat.JPEG, FabricatedMeta.FULL)` to `RemoveMetadataAlias`: the clean screen with each picture's report (the word for location visible), no editor on the stack (back finishes) | The alias check compares the wrong class name, so the editor opens |
| `ShareTest.unsupportedTypeShowsMessage` (`@Smoke`) | IN-4 (3 of 3, with T04's two) | `ACTION_SEND` of `Fixtures.gif()`: `pb.message` names the file and "JPEG, PNG, WebP and HEIC"; no editor opens | `OpenResult.Unsupported` handled as `Unreadable`, so the message lacks the supported types |
| `JoinToEditorTest.cropAndMarkOnAJoinExportAsExpected` (`@Smoke`) | JN-5 (1 of 1) | Share three colour cards; the default row; Next; in the editor the 1:1 preset (`pb.geometry.preset.1x1`) and a markup line drawn by a drag (`pb.markup.kind.line`); Save as PNG through the sheet; the saved file: square, size as the document says, the middle card's colour at the centre, the line's colour along the drawn path mapped to output px, `CleanCheck.assertClean` | `onNext` passes the first cell's `SourceRef.File` instead of `SourceRef.Join(doc, layout(doc))` |
| `WysiwygTest.screenAgreesWithTheSavedFile` | ED-7 (3 of 3, with T05's and T06's) | A 4000 x 3000 neutral picture shared in; through the UI: +5.0 degrees with the nudges, the 4:3 preset, then one mark of each kind in distinct colours (text in a box, arrow, line, freehand); the tool closed; capture the viewport and cut the picture's rectangle; save as PNG; reduce both to the same size: mean absolute difference under 12 of 255 per channel, and each mark colour's centroid agrees within 1% of the width | The app builds `ImagingFactory.create` with `testing`'s `FakeMarkPainter` where `CanvasMarkPainter` belongs (neither the screen nor the file shows marks, so the mark centroids are missing) |
| `SavedFilesCarryNothingTest.editorSaveAndCleanCopyCarryNothing` (`@Smoke`) | OUT-4 (2 of 3: T04's phone case, this, the next) | `Fixtures.ultraHdrLikeJpeg()` (every kind, content credentials, gain-map metadata, an EXIF thumbnail and a trailing image), shared in; saved unedited from the editor as JPEG: `CleanCheck.assertClean(savedFile, expectIcc = true)`; the same file shared to the alias and cleaned: its copy passes `CleanCheck.assertClean`, its scan equals the source's (`ContainerWalker.imageDataHash`), the source row's hash unchanged; on Android 10 the same (pending rows on API 29) | The app passes `PassThroughStripper` to `ImagingFactory.create` instead of T02's `FileStripper` |
| `SavedFilesCarryNothingTest.realPhotosThroughTheAppCarryNothing` (`@PhoneSuite`) | OUT-4 (3 of 3) | With `PhonePhotos.available` (the `photoDir` argument): each photo through `PhonePhotos.copy(context, name).use { ... }`, opened through the app's own parts (the real `FileStripper`), exported unedited and with a crop and a mark, each `EncodedFile` checked with `CleanCheck.assertClean(file, expectIcc = true)` and decoded without a gain map; nothing written to MediaStore; lines (`TestReport.line`) name the photo by `PhonePhotos.describe` only. Without photos it skips | (Dry run on the emulator with generated pictures pushed to a `photoDir`, `check-task.mjs T10 --device --phone-suite-dry-run --arg photoDir=...`) the stripper binding of the case above |
| `LayoutTest.toolsBesideOnWideUnderOnNarrow` (`@Smoke`) | PL-1 (1 of 3: T13's `ScaffoldPlacementTest`, T05's `ToolsBesideOrUnderTest`, this) | Home, editor, join, the save sheet and clean, in portrait and in landscape (`UiDevice.setOrientationNatural/Left`, restored in `@After`): the controls' bounds (`BenchTags.CONTROLS`) are under the picture's (`BenchTags.PICTURE`) in phone portrait and beside it in phone landscape and on the tablet in landscape; each capture shows the picture (not blank) | The app wraps every route in a box of a fixed portrait size (411 x 914 dp), so the scaffold never sees a wide window |
| `ThemeTest.followsTheSystemDarkSetting` (`@Smoke`, skips below API 31) | PL-2 (1 of 1) | `UiModeManager.setApplicationNightMode(MODE_NIGHT_YES)`, then `NO`, restored to `AUTO` in `@After`: the home's background pixel (away from any control) is dark (luma under 0.2) and then light (over 0.8), matching `BenchDarkColors`/`BenchLightColors` within 4 of 255 | The theme is called with `darkTheme = false` |
| `RestoreTest.recreateKeepsEditorJoinAndSheet` (`@Smoke`) | PL-4 (1 of 2) | Share two cards; in the join a gap change and a trim; Next; in the editor a turn and a line, then one undo; open the save sheet; `ActivityScenario.recreate()`: the editor shows the same document (codec text equal), undo and redo both enabled with the same depths, the same tool, the sheet still open; back to the join: its history equal; an export after recreate equals one before (pixel for pixel, PNG) | `onCreate` reads the launch intent even when a saved state exists (a fresh editor from the shared URI) |
| `RestoreTest.processDeathRestoresTheSession` (`@TwoPhase`: `phase1`, `phase2`, run by T00's `two-phase` runner) | PL-4 (2 of 2) | Phase 1: as above up to the undo, the session's `SessionState` written by the test to its own files as the expectation, Home pressed. Between: `am kill`. Phase 2: the task brought back with the launcher intent; the editor shows the expected document, history and tool; the sheet is closed; back gives the join with its history; an export equals phase 1's | The session id is kept in a plain `AppViewModel` field instead of the `SavedStateHandle` (the app comes back to Home) |
| `LargePassTest.fiftyMegapixelThroughTheApp` | PF-1 (3 of 3, with T04's gate and phone cases) | `Fixtures.large8160x6120Jpeg()` shared in: the editor shows it; a right turn, the 4:3 preset and an arrow drag; Save as JPEG 92: the saved size equals `imaging.plan(doc).size`; Save again with a 2 MB target: at most 2,000,000 bytes; back; nine copies of the large picture shared as `SEND_MULTIPLE`; the 3x3 grid; Next; Save: the size equals the join's capped canvas (`layout(doc).canvas`, at most `Limits.PIXEL_CAP` pixels); the large picture shared to the alias: its `_clean` copy exists. No out-of-memory error at any step; the app's native heap peak (`NativeHeapProbe`, every 5 ms in the instrumentation process, which is the app's) printed with `TestReport.metric` and under 900 MB above the baseline (starting value) | The join's export decodes every cell before drawing any (a peak far past the bound, or an OOM) |

**Smoke subset** (`@Smoke`, run by `device-suite.mjs --avd tablet --smoke` and `--avd api29 --smoke`): the cases marked above, which together give PL-5's end-to-end pass on Android 10 (open by share, edit, save, clean) and PL-1 on the tablet; with T04's two `@Smoke` cases.

**Not a case here:** PF-3 (T05's `Pf3EditorBench`, T06's `Pf3FreehandBench`, run by `device-suite.mjs --phone`; §10). OUT-6 (T08's case). The share sheet's look in other apps (inspection, operator's checklist).

**What must be seen** (screenshots through `node scripts/device.mjs shot`, opened and described in Progress): every route at phone portrait and landscape, light and dark; the tablet in both orientations; Android 10; the resolver with both targets (M1); the guard dialog; the restore message; the help screen; the release build's session (M7).

**Human checks:** the share sheet from Google Photos on the phone, one and several, and "Remove metadata" from it (the operator's checklist, `docs/BRIEF.md` §7); whether the two targets are easy to tell apart in the share sheet (the icons); whether the help screen's privacy and Ultra HDR lines read plainly; the real tablet (a named gap unless connected); how back and the guard feel; the release build on the phone (the operator).

## 7. Idempotence and recovery

- Every case is re-runnable: rows inserted and saved by the test package are removed in `@After` (`MediaStoreFixtures.deleteWithPrefix`), flows end and their sessions are deleted, orientation and night mode are restored in `@After`.
- The two-phase case leaves the app killed and its task in recents; phase 2 ends the flow, which deletes the session.
- The keystore script refuses to overwrite: running it twice changes nothing. If the folder must be made again, that is the operator's decision (an update could no longer be installed over a build signed with the old key).
- After M7's release session, the debug build is reinstalled; nothing else on the emulator changes.
- Never `connectedAndroidTest` or `connectedCheck`; never a bare `adb`. Scratch in `.tmp/T10/`.
- A half-done change in `app/src` affects only `app`; `node scripts/check-task.mjs T10` is the way back to green.

## 8. Progress

Evidence below is from `node scripts/check-task.mjs T10 [--device --on phone4]` and `node scripts/device.mjs ... --on phone4
--task T10` unless named otherwise. Screenshots under `.tmp/T10/` (ignored), opened with the Read tool.

- [x] 2026-12-17 M1. Built the real manifest and app straight away (not a stand-in) and ran the proofs on it.
  1. `cmd package query-activities --brief -a android.intent.action.SEND -t image/jpeg` lists
     `com.highsierralabs.photobench/.MainActivity` and `com.highsierralabs.photobench/.RemoveMetadataAlias` (and the same
     for SEND_MULTIPLE of image/png; the test APKs' `ShareReceiverActivity` beside them). Pass.
  2. An implicit SEND from the shell (`.tmp/T10/shots/chooser.png`, `chooser2.png`): the system resolver lists "Photo Bench"
     and "Photo Bench / Remove metadata" as two rows. Pass. (Both rows draw the app's crop glyph: Surprises.)
  3. Explicit SEND to MainActivity opened the editor on the red card (`send_editor.png`); to the alias, the clean screen
     for the same kind of share (`send_alias.png`); `ShareTest.aliasOpensCleanFlow` and the routing test prove the class
     name test (`IntentRouting.isAlias`). Pass: no fallback activity needed.
  4. A share while a flow is open: a new MainActivity instance stacked in the app's task each time (dumpsys: three
     records in task 124), no `onNewIntent`; Back from the top one finished it and the editor below was intact
     (`back2.png`); finished flows' sessions were deleted (one session folder left, the open one). Launch mode `standard`
     kept. `onNewIntent` still routes through the guard if a sender uses SINGLE_TOP.
  5. Dropped by §0 (process death is `checks/restore.mjs`).
- [x] 2026-12-17 M2. `PhotoBenchApp` (imaging from `ImagingFactory.create(this, CanvasMarkPainter(), FileStripper)`, one
  `SystemPicturePicker`, the process-wide `SessionWriter`, `deleteOlderThan()` at start), `MainActivity`, `AppViewModel`,
  `RouteEntry` (per-route ViewModelStore and SavedStateRegistry, saved under `pb.entries`), `AppRoot`, `HomeScreen`.
  First device run of a share stuck on "Opening…": `beginFlow` returned early because the caller had already set `busy`
  (fixed: `beginFlow` sets it). Proof: `PickerTest.pickOneOpensEditorWithThatPicture` (red then green card: viewport
  centres ffff0000, ff00ff00) and `PickerTest.pickSeveralOpensJoinInOrder` (blue, red, green as picked) pass.
- [x] 2026-12-17 M3. Intents, routes, back, the guard, persisting. JVM: `IntentRoutingTest` (7), `BackStackTest` (4),
  `SessionStateMappingTest` (4): 15/15. The guard's first version kept an index and was wrong after undo-then-edit (the JVM
  test caught it; fixed by keeping the saved documents, Decision log). Device: `ShareTest` 4/4 (one card: editor, red
  centre, back finishes; four cards sent c, b, d, a: cells green, blue, yellow, red; two JPEGs with every kind to the
  alias: clean screen, the word for location, stack `[CLEAN]`, back finishes; a GIF: "pbtest_share.gif can't be opened.
  Photo Bench opens JPEG, PNG, WebP and HEIC pictures."), `JoinToEditorTest` (saved 400 x 400 = planned, green centre,
  the line's colour at three points along the drawn path, clean).
- [x] 2026-12-17 M4. `RestoreTest.recreateKeepsEditorJoinAndSheet` passes (editor history 3 entries, tool markup, both
  equal after `recreate()`, the sheet still open, back through the guard to the join with its history). Process death:
  `node checks/restore.mjs --on phone4 --task T10 --build-root .tmp/T10/b` exit 0 in 2 min 03 s: editor pass (pid
  23751 -> none, relaunch pid 24019, editor shown, undo and redo true, probe difference 0.00 of 255, redo used up and
  changed the picture by 14.36) and join pass (a seam trim and the column layout; probe 0.00; redo changed it by 48.47).
- [x] 2026-12-17 M5. Manifest, backup off, icons, help screen, theme. `ThemeTest` (dark ff121212, light fff6f6f6) and
  `LayoutTest` (home, join, editor under in 411 x 914 dp and beside in 914 x 411 dp; clean shown turned) pass. Release
  manifest: `checkReleaseManifest` on the signed APK: `ok: true`, no failures, no QUALIFY, permissions only
  `com.highsierralabs.photobench.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, min 29, target 36, two share targets. What
  the libraries add: that permission (AndroidX core), `androidx.startup.InitializationProvider` (emoji2, lifecycle
  process, profile installer initialisers), `androidx.profileinstaller.ProfileInstallReceiver` (its `DUMP` permission is
  required of a caller), `uses-library` androidx.window extensions and sidecar (optional). No INTERNET, storage or media.
  The licence text in `res/raw/apache_license_2_0.txt` is `META-INF/LICENSE.txt` from the Kotlin Gradle plugin 2.3.21 jar
  in the Gradle cache, 11,357 bytes, SHA-256 c71d239d...0ab4 (the canonical Apache-2.0 text).
- [x] 2026-12-17 M6. `WysiwygTest` (mean absolute difference 0.44 of 255; centroids 0.0011, 0.0006, 0.0009, 0.0004 of the
  width for line, arrow, freehand, boxed text), `SavedFilesCarryNothingTest.editorSaveAndCleanCopyCarryNothing` (editor
  JPEG clean with ICC; clean copy clean, scan equal, source unchanged), `LargePassTest` (editor save 6120 x 4590 =
  planned; 2 MB target 734,170 bytes; 3 x 3 join of nine 8160 x 6120 saved 9237 x 6927 = the capped canvas; clean copy
  written; native heap peak 592 MB above the baseline) pass. The `@PhoneSuite` case dry run on phone4 with six generated
  pictures in `/data/local/tmp/photobench-t10` (MSYS_NO_PATHCONV=1): 12 `OUT4 ... clean` lines, pass. Its first version
  failed on the real phone (the orchestrator's run): `PhonePhotos.copy(...).uri` is a FixtureUris URI whose authority is the
  test APK's, not readable by the app's imaging; now it opens the copy in the app's cache as a `file://` URI and fails
  with a message on any other result.
- [x] 2026-12-17 M7. Keystore made by `.tmp/T10/make-keystore.mjs`: "keystore created; certificate SHA256:
  F4:74:62:6D:0F:CB:12:B0:07:9D:0C:9E:68:5C:54:08:D2:99:53:E3:8B:13:C9:7C:7F:51:83:EF:C1:CD:59:6B"; a second run "REFUSED:
  a keystore or its properties file already exists ...; nothing was changed". `:app:assembleRelease` (isolated, 64 s):
  `apksigner verify --print-certs`: DN CN=Photo Bench, SHA-256 digest f474626d...cd596b. With
  `-Ppb.keystoreProperties=.tmp/T10/no-such.properties`: "Photo Bench: release unsigned (no keystore found)" and
  `app-release-unsigned.apk`. R8 needed no rule. Release session on phone4 (`.tmp/T10/release-session.mjs`): debug
  uninstalled, the signed release installed, opened from the launcher (`r1_home.png`), a picture shared in with the data
  grant (`r2_editor.png`), the 1:1 preset (`r3_crop.png`), a line (`r4_line.png`), saved: "Saved to Pictures/Photo Bench
  as t10_sunset_edited.jpg, 30.8 KB, 1,000 x 1,000" (`r5_saved.png`); `content query` shows the row (1000 x 1000) under
  `Pictures/Photo Bench/`; the crash buffer has no line naming the app. Then the row was deleted, the release uninstalled
  and the debug build reinstalled.
- Looked at (Read tool) on phone4: home portrait (`.tmp/T10/look/home_portrait.png`: icon, two lines, three actions,
  all visible without scrolling after the wording was tightened), help (`about_portrait.png`: what it does, privacy,
  limits with Ultra HDR, readable), editor, geometry and markup tools, the save sheet in portrait (`save_sheet.png`: the
  footer with Save pinned) and landscape (`save_sheet_landscape.png`: a centred 640 dp sheet, Save visible), the guard
  (`guard.png`: "Discard your changes?", Keep editing, Discard), the join (`intake_join.png`), the clean screen
  (`send_alias.png`), the refusal message (`send1.png`). Landscape layouts of home, join and editor are proved by
  `LayoutTest`'s bounds; my own landscape screenshots of the home and help came out portrait (the launcher in between
  took the rotation back), so those two were not looked at turned. Dark: only through `ThemeTest`'s pixel (ff121212); no
  dark screenshot was taken (changing the emulator's system night mode is a reconfiguration).
- [x] 2026-12-17 M8. `node scripts/device-suite.mjs --avd tablet --smoke`: "SMOKE PASS on tablet (12 cases)" (the app's 10
  `@Smoke` cases and T04's two; LayoutTest: beside at 1280 x 800 dp, under at 800 x 1280 dp). `node scripts/device-suite.mjs
  --avd api29 --smoke`: "SMOKE PASS on api29 (12 cases)", with "QUALIFY skipped: ...ThemeTest#followsTheSystemDarkSetting
  (per-app night mode needs API 31)"; the share, edit, save and clean pass on Android 10 (PL-5). Both suites start and
  stop their own emulator, so no tablet or Android 10 screenshot was taken by this task.

Planted faults, each seen to fail once and then removed (`.tmp/T10/fault.py`, `.tmp/T10/faults.sh`, log
`.tmp/T10/faults.log`):

| Case | Fault | Seen |
|---|---|---|
| PickerTest.pickOne | the first picture ever picked is opened, not the returned one | "a second pick shows the green card" |
| PickerTest.pickSeveral | URIs sorted by name | order red, green, blue instead of blue, red, green |
| ShareTest.sendOne | SEND routed to the join flow | first run passed (one picture in a join opens the editor by design); the case now also asserts stack `[EDITOR]` and no message: "no message on the way" |
| ShareTest.sendMultiple | list reversed | order red, yellow, blue, green |
| ShareTest.alias | `shortClassName` compared | "the screen did not become CLEAN (it is JOIN)" |
| ShareTest.unsupported | Unsupported handled as Unreadable | "the message names the supported types" |
| JoinToEditorTest | the first cell's file handed to the editor | "the editor's source is the join" |
| WysiwygTest | a painter that draws nothing | "LINE on the screen" |
| ThemeTest | `darkTheme = false` | "dark background fff6f6f6" |
| LayoutTest | every route in a 411 x 914 dp box | "home turned: expected BESIDE but was UNDER" |
| RestoreTest | the launch intent read again on recreate | the join's history differs (a fresh flow) |
| LargePassTest | the natural, uncapped layout handed to the editor | "expected 9237x6927 but was 24480x18360" |
| checks/restore.mjs | the session not written on a commit | "after the relaunch undo false and redo false" |
| SavedFilesCarryNothingTest | a pass-through stripper | **not detected**: the case passed. Nothing upstream of the stripper writes metadata here (`Bitmap.compress` writes JFIF and ICC only; imaging drops gain maps; T09's clean calls core/meta itself), so the binding is defence in depth that no output can show on this device; recorded as not verified |

Failed repairs: none (two first-run faults fixed once each: the busy guard, the guard's index).

Fixes before review (2026-12-17, `.tmp/design/pre-review-fixes.md` A-1 to A-6, and A-7 from the orchestrator's
planted-fault pass):
- [x] A-1, the stripper binding: `AppWiring` (new) is what `PhotoBenchApp.parts` calls; it hands `ImagingFactory.create`
  T06's painter and `AppWiring.stripper`, which is `FileStripper`. Check: `StripperBindingTest.theAppBindsFileStripper`
  (records what reaches `create` through the same function). Planted a throwing stand-in stripper: it failed; removed.
- [x] A-2, the licence: a `BackHandler(enabled = showLicence)` after the screen's own, so Back closes the text and stays on
  the help screen; the text is `Licence.paragraphs` (blank-line paragraphs, unwrapped, indentation dropped) in
  `bodyMedium`, in the help screen's own scroll. Checks: `LicenceTextTest.paragraphsAreUnwrapped` (same words in the
  same order, a two-line definition as one paragraph; failed with the raw text planted) and, in `LayoutTest`, help ->
  Show the licence text -> Back: still ABOUT and the text gone, Back: HOME (failed with the handler disabled: "Back from
  the licence left the help screen (it is HOME)").
- [x] A-3, help lines: "The file name is kept. Rename the copy if the name itself gives something away." (Privacy; the
  same sentence as T09's notice) and a section "Sharing to Photo Bench": "Photo Bench offers two share targets: Photo
  Bench, to edit or join, and Remove metadata. Android groups them under one Photo Bench tile with a small arrow; Remove
  metadata is behind the arrow." Check: `HelpTextTest` (strings and their use on the screen; failed with the share line's
  `Para` removed).
- [x] A-4, a launcher tap after a share-started session. Investigated with `.tmp/T10/a4.mjs` (restore.mjs's machinery,
  `launchApp` = monkey's launcher intent, NEW_TASK | RESET_TASK_IF_NEEDED as the launcher sends) on phone3, without the
  fix: (a) app opened from the launcher, a picture shared into it, an edit, Home, kill: the launcher tap brought the
  task back with the editor on top (two MainActivity records, one task) - already right; (b) a share from outside with the
  app stopped (a task whose root is the SEND), an edit, Home, kill: the launcher tap showed **Home**, a new MainActivity
  record on top of the old one in the same task, and Back from that Home showed the restored editor below (the tester's
  report). Why: the system reuses the task by affinity, but its root intent (SEND) is not the launcher's, so a new
  instance is added on top. Fix inside the design (one activity, the alias, hand-written navigation): a MainActivity
  started with the launcher intent, with no saved state, that is not its task's root finishes at once and sets
  `PhotoBenchApp.launcherReturn`; the instance below takes it in `onResume` and `AppViewModel.onLauncherReturn()` puts a
  home route under a share-begun flow and makes its origin HOME (after the restore has rebuilt the stack, when one runs),
  so Back leads to the app's home. With the fix, (b): the launcher tap showed the editor (one record), and Back (through
  the guard) the app's home. A home-started flow (the picker) has a MAIN root and is brought back by the system as is.
  Check: `checks/restore.mjs` pass (c) "share": a share with the app stopped, an edit, kill, launcher tap: the editor, not
  the home; Back (Discard) leads to the home. With the fix disabled it failed: "share: the launcher tap showed the home,
  not the shared picture's editor (A-4)".
- [x] A-5, messages: `AppMessage(text, error)`; refusals, "nothing shared", "no picture chooser" and the failed restore
  are errors and stay until dismissed; the two join notes are information and go after 4 s (`AppMessages`, a
  `LaunchedEffect` keyed on the lines). Check: `MessageTimeoutTest` (failed with no timeout planted).
- [x] A-6, the save panel on a wide window: the editor route decides with `toolPlacement` on its own size, the same rule
  as the editor's scaffold; BESIDE: `SaveSide`, a 360 dp surface at the end over the editor's side panel, full height
  (exact height, so T08's footer stays pinned), the picture left in view, a tap on the picture closes it as a tap outside
  a sheet does, tag `pb.save.side`; UNDER: the modal sheet as before. Check: `LayoutTest` opens the panel in the editor
  in both orientations: natural: no side panel; turned: the side panel, the panel's left at or right of the picture's
  right edge and taller than 75% of the window, Back closes it. With the sheet forced it failed: "turned: the save panel
  is not in the side panel" (panel Rect(570, 190 - 1830, 1021), a centred sheet over the picture).
- [x] A-7, the undo history through the session file: `HistoryRoundTripTest` (an editor history of five documents and a
  join history of five, one undone: four past entries and one future each, through `toState`, the codec and
  `fromState`, compared entry by entry); `checks/restore.mjs` now makes three edits and one undo before the kill and,
  after the relaunch, undoes twice to the starting picture (probe difference 0.00, undo used up) and redoes twice back
  to the picture before the kill (0.00), then the third redo. `flowForTest` now goes through `toState`, the codec and
  `fromState`, as its KDoc says. Planted "keep only the last undo step (and the first redo)" in `toState`: the JVM case
  failed (the older round trip passed, as the orchestrator found) and restore.mjs failed: "editor: after the relaunch
  only one step could be undone (the history before it was lost)". Removed.
- Runs: with the five JVM faults planted `check-task T10`: `JVM 14/20 passed` (the five new cases, and the older editor
  round trip under the history fault). Restored, `node scripts/check-task.mjs T10 --device --on phone3`: `app: JVM 20/20
  passed`, `app: device 13/13 passed`, `checks/: 1 passed` ("external check restore: PASS (229 s)", editor and join:
  probe 0.00 after the relaunch, two undos to the start 0.00, two redos back 0.00; share: the editor after the launcher
  tap, Back to the home), `CHECK PASS T10` (474 s). One check fault on the way: pass (c) first pressed Back once, which
  only closed the open geometry tool; it now presses Back until the guard or the home (at most three).
- Seen on phone3 (`.tmp/T10/look/fix-*.png`, by `.tmp/T10/look.mjs`): the help screen's Privacy ends with the file-name
  sentence and a new "Sharing to Photo Bench" section reads as written; "Show the licence text" opens the licence as
  plain paragraphs in the body style ("License" shall mean ... in one paragraph, no mid-sentence breaks); Back from it
  left the help screen open with the text closed (`fix-licence-back.png`). The save panel in portrait is the bottom
  sheet over the dimmed editor; in landscape it is the side panel (bounds 1455..2400 of 2400 px, full height), the
  picture beside it undimmed, Save at the bottom of the panel (`fix-save-landscape.png`); the editor's own Save button is
  under the panel while it is open. Not looked at: the message bar timing out (A-5, JVM-checked only); dark mode.

### Repairs after review round 1

- [x] 2026-12-18 R8b, Remove metadata from the editor could leave a session that does not restore (PL-4).
  - Test: `RemoveMetadataSessionTest` (JVM, new, `app/src/test`). It drives the real `AppViewModel`: the flow state it
    cannot reach by a launch (session id, editor snapshot, stack `[home, editor]`) is put in place by reflection, a
    recording `SessionStore` sits under the real process-wide `SessionWriter`, and the state the writer wrote last is read
    back through `SessionCodec` and `SessionMapping.fromState`. Case 1
    `theSessionRightAfterRemoveMetadataRestoresToTheCleanScreenOverTheEditor`: after `onEditorRemoveMetadata(ref)` the
    state restores to routes `[home, editor, clean]`, the editor's document, `clean == [ref]`.
  - Failing on the code as it stood: `RemoveMetadataSessionTest > theSessionRightAfterRemoveMetadataRestoresToTheCleanScreenOverTheEditor FAILED`
    "the persisted session cannot be restored (a clean flow with no picture)"; `check-task T10`: `JVM 20/22 passed`.
  - Repair 1: `onEditorRemoveMetadata` sets `clean = listOf(ref)` (was `emptyList()`), `AppViewModel.kt`. With only that,
    case 1 passed and `JVM 21/22 passed`: the one remaining failure is the check beside it, below.
  - The check beside it (what the clean screen's report does to a list that starts non-empty): `CleanViewModel.refs` is a
    `StateFlow` that starts as an empty list and `AppRoot.CleanRoute` collects it from the start, so the **first report is
    `[]`** (read from the code, not seen on a device: `prepareAll` suspends in `engine.report` before it adds the ref).
    `onCleanRefs` took it for news (`[] != [ref]`), set `clean = []` and wrote the unrestorable session again, one frame
    after the push: repair 1 alone left the window open. Nothing is doubled (the list is replaced, not appended: the later
    `[ref]` equals the list); what was lost was the picture, for the length of the open. Case 2
    `theCleanScreensFirstEmptyReportThenItsRefLoseNothingAndDoubleNothing` shows it: after `onCleanRefs(id, [])` the
    persisted state restores with `clean == [ref]`, and still does after `onCleanRefs(id, [ref])`. It failed with repair 1
    alone ("after the clean screen's first (empty) report the session cannot be restored", line 91).
  - Repair 2: `onCleanRefs` ignores an empty report while `clean` is non-empty (`AppViewModel.kt`; refs only grow, and
    `clean` is emptied explicitly by `startClean`, `pop` and `clearFlowState`). It also covers a restored clean flow, whose
    first report was just as empty. A flow started from several pictures starts with `clean` empty and is unchanged.
  - Passing: `app: JVM 22/22 passed`, `CHECK PASS T10` (26 s). Device cases and `checks/restore.mjs` not run (no emulator
    role in this batch).
  - Files: `app/src/main/kotlin/com/highsierralabs/photobench/AppViewModel.kt` (the two lines above, plus the test seam
    `internal var noEntriesForTest`: `push` makes no `RouteEntry` when it is set, because a `RouteEntry` needs the main
    looper, which the JVM does not have; default false, the app never sets it),
    `app/src/test/kotlin/com/highsierralabs/photobench/RemoveMetadataSessionTest.kt` (new), this plan.
  - Failed repairs: none.

### Version 1.1 (DC-01), M9 (2026-12-18, roles phone and phone2)

- [x] M9 written into §5 before code. Compile: the first `check-task T10` (before any change) was already green,
  `app: JVM 22/22 passed`, `CHECK PASS T10` (24 s): nothing in `app/src/main` needed a change for the additions (no `when`
  over `Mark`; the save panel's and the clean screen's signatures kept the app's calls; `CleanViewModel.factory`'s default
  binds `MetaLister`).
- [x] Files: `app/src/androidTest/.../V11Test.kt` (new: `CircleThroughTheAppTest`, `RenamedSaveTest` (`@Smoke`),
  `ViewerThroughTheAppTest`), `checks/restore-v11.mjs` (new), `checks/lib/png.mjs` (`probeMaxDiff`), `ThemeAndLayoutTest.kt` (LayoutTest's
  save-panel message names what was running, Surprises), this plan. Nothing in `app/src/main` changed. Scratch: `.tmp/T10/v11/` (`look.mjs`, `plant.mjs`, `mcheck.mjs`, screenshots in `look/`).
- [x] Device cases, each by itself (`check-task T10 --device --on phone --class ...`), report lines:
  - `T10 ED-8: saved 1200x800; outline radius 80.0 px at (360, 399), filled radius 107.9 px at (864, 399): both drawn as placed`
  - `T10 OUT-7: typed "pbtest_v11 renamed 152228", stored "pbtest_v11 renamed 152228.jpg", the result names it: true` and
    `the same name again, stored "pbtest_v11 renamed 152228 (1).jpg", the result names it: true, taken line shown: true`
  - `T10 OUT-8 JPEG: 28 planted values of 29 fields in 10 groups shown, 3 blocks` (PNG 27 of 28 in 9, WEBP 23 of 24 in 8);
    `T10 OUT-8 log: 60 lines of the app's process read, planted strings found: 0 of 25`
- [x] `checks/restore-v11.mjs --on phone2`: exit 0; join: column layout, kill (pid 9141 -> none -> 9423), picture 0.0 off,
  Reset 0.0 from the start and then disabled, Undo 0.0 from the column layout; editor: two circles (session file: 2 outline
  and 1 filled entries over the history), kill (9423 -> none -> 10005), picture 0.0 off, Reset 0.0 from the picture as the
  editor opened it and then disabled, Undo 0.0 from the circles; Back through the guard to the home. First run failed on a
  check fault: the picture's box was measured before the markup tool opened, whose controls shrink the viewport, so the
  second tap fell off the picture; the box is now measured with the tool open (and the circles' colours chosen for
  contrast).
- [x] Planted faults (`.tmp/T10/v11/plant.mjs`: exact anchors, backups with SHA-256, restored `true` each time; `grep
  PLANTED app/src`: none left):

  | Case | Fault (in `app/src/main`) | Seen |
  |---|---|---|
  | CircleThroughTheAppTest | `AppWiring` hands imaging a painter that drops `Mark.Circle` | "the outline's colour on its ring at 0 degrees (0 px)" |
  | RenamedSaveTest | `servicesFor` wraps the saver to store under `pbtest_planted.<ext>` | "expected:<pbtest_[v11 renamed 766158].jpg> but was:<pbtest_[planted].jpg>" |
  | ViewerThroughTheAppTest | `CleanViewModel.factory(services, inputs, lister = null)` | "no (i) on the clean screen in 30 s: the viewer cannot be opened (is a lister bound?)" |
  | restore-v11 (editor) | restore hands the editor `History.of(present)` | "editor: after the relaunch Reset is disabled (the picture as first opened was lost)" |
  | restore-v11 (join) | restore hands the join `History.of(present)` | "join: after the relaunch Reset is disabled (the join as first laid out was lost)" |

  StripperBindingTest (JVM) stayed green under the painter fault: it names the stripper, not the painter.
- [x] The save sheet with the keyboard up, through the app (debug build, phone, `.tmp/T10/v11/look/`, all opened):
  portrait `p-sheet` (60% sheet, field "File name" with `.jpg` beside it above Save); `p-kbd` (field tapped: the sheet rises
  to the full height above the keyboard, field and Save visible); `p-kbd-refused` (typed `x:y`: red field, "A file name
  cannot hold a colon (:).", Save greyed, all above the keyboard); `p-done2` (the keyboard's check key: keyboard down, the
  sheet back at 60% with the message and the greyed Save). Landscape `l-side` (side panel, footer with the field and Save);
  `l-kbd` (keyboard up: the panel 63..394 px above it, field and message shown, Save half under the panel's edge);
  `l-kbd-scrolled` (a swipe in the panel: Save whole, greyed, keyboard still up); `l-kbd-fixed` (the colon deleted: Save
  enabled); `l-done` (check key: whole panel back, Save enabled). Everything reachable; nothing to fix in `app/`, no defect
  for T08. (A hardware Enter instead of the check key left the sheet's drag handle focused with its "Drag handle"
  tooltip, `p-done`: a key-event artifact, not a touch path.)
- [x] Release: `./gradlew :app:assembleRelease` (1 min 14 s): `app/build/outputs/apk/release/app-release.apk`, 3,142,103
  bytes. `aapt2 dump badging`: `versionCode='2' versionName='1.1.0'`, targetSdk 36; the only permission
  `com.highsierralabs.photobench.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (no `android.permission`);
  `checkReleaseManifest`: `ok: true`, no failures, no QUALIFY, min 29, target 36, two share targets. `apksigner verify
  --print-certs`: CN=Photo Bench, SHA-256 f474626d...cd596b (the 1.0 key).
- [x] `node scripts/check-task.mjs T10 --device --on phone` (second whole run; the first is in Surprises):
  `app: JVM 22/22 passed`, `app: device 16/16 passed`, `checks/: 2 passed, 0 failed, 0 skipped` (restore-v11 146 s,
  restore 230 s), `CHECK PASS T10` in 654 s. After that run `restore-v11.mjs` reads this flow's own session folder (the
  one the share created) instead of the newest one; rerun alone on phone2: exit 0, the same lines, "the session file
  holds 1 outline and 1 filled circle" before the kill and after the relaunch (marks are stored once per history).
- [x] A user's look (phone, debug build, `.tmp/T10/v11/look/`): editor top bar Back, Undo, Redo, Reset, Save, whole in
  both orientations; Reset after two circles (`p-reset`): the picture as opened, Reset greyed, Undo live; markup with
  Circle (`p-markup`, `l-after-tap`, `l-circle-selected`); join (`p-join`): end handles at both ends of the row, an end
  drag trimmed the first picture's left edge and the row closed up (`p-join-endtrim`), Reset gave the row back
  (`p-join-reset`); the clean screen (`l-clean`) with an (i) per card, the viewer (`p-viewer`, `l-viewer`). For the polish
  list (none in `app/`), in Outcomes.

### Version 1.1 fixes and polish, M10 (2026-12-18, role phone2; start 09:25 by `date`)

- [x] M10 written into §5 before code (09:26).
- [x] **P [1.6] About line.** `about_privacy_name` in `app/src/main/res/values/strings.xml` now reads: "The file name is
  kept when the picture comes with one, as when it is shared in from another app. A picture chosen in the Photo Picker
  comes with none, so its copy gets a dated name; in an edit or a join, the save screen lets you name it. Rename the copy
  if the name itself gives something away." (The old line was "The file name is kept. Rename the copy if the name itself
  gives something away."; the join's and the editor's save screens have the name field, the clean screen has none, so the
  save-screen clause names "an edit or a join".) `HelpTextTest` pinned the old text and now pins the new one. Seen to fail
  once: with the old string put back in `strings.xml` (temporarily, restored at once), `check-task T10` printed `JVM FAIL
  ...HelpTextTest#theHelpSaysTheNameIsKeptAndWhereRemoveMetadataIs`, `app: JVM 21/22 passed`; with the new string,
  `app: JVM 22/22 passed`, `CHECK PASS T10`.
- [x] **P [2.12] "Edit a picture" and several pictures: nothing to change.** What was found, on phone2 with three generated
  pictures put into its media store (removed afterwards):
  - The home asks for one: `HomeScreen` calls `picker.rememberLauncher(1)`, which `pickRequestFor(1, ...)` turns into
    `PickRequest.Single`, i.e. `ActivityResultContracts.PickVisualMedia()`. Its intent, read from the pinned
    `activity-1.13.0` bytecode (`javap -c`), is `android.provider.action.PICK_IMAGES` with the image type and the launch
    tab and accent colour extras, and no `EXTRA_PICK_IMAGES_MAX`. `dumpsys activity` on the device showed that same
    action going to the Google Photo Picker.
  - The picker of this image shows a check mark, a counter and a Done bar even for that request (`picker-edit-tap1.png`:
    one tile checked, "1", Preview, Done). A second tap does not add a picture: it moves the check to the second tile
    and the counter stays "1" (`picker-edit-tap2.png`). Done then opened the editor on that second picture
    (`editor-after-done.png`, the red card). So it is single selection with a confirm step, which is what the stranger
    saw and read as "allows several pictures".
  - For contrast, "Join pictures" on the same picker: two taps give two check marks and "2" (`picker-join-tap2.png`).
  - If a picker ever did return several for the single request, `PickVisualMedia.parseResult` hands back the first and
    `AppViewModel.onPickedOne` takes one (`uris.take(1)`).
  - Decision: no code change (the multiple form is used only for Join and Remove metadata, as designed). Changing the
    picker's confirm step is not ours: it is the system's.
- [x] Screenshots (phone2, `.tmp/T10/v11fix/`, all opened): `about-before.png` (the old line at the top of the Privacy
  text, "The file name is kept. Rename the copy if the name itself gives something away."), `about-after.png` and `about-after2.png` (the new paragraph
  whole, six lines instead of two, between the metadata paragraph and Limits; nothing cut or overlapping; the second shot is
  scrolled up a little so its first words show). The emulator lease was held by T06 for about 9 minutes, so the after shot
  waited; released at 09:40.
- [x] `node scripts/check-task.mjs T10`: `app: JVM 22/22 passed`, `CHECK PASS T10` (31 s). No device run (nothing the
  device cases cover changed: the only edit in `app/src/main` is one string).

### Version 1.2 (DC-02), M11 (2026-12-18, role phone)

- [x] M11 written into §5 before code. First `check-task T10` (before any change): `app: JVM 22/22 passed`, `CHECK PASS T10`
  (13 s): the app compiled against the v1.2 modules with no change; no wait on T13's work was needed.
- [x] **Wiring: nothing in `app/src/main` changed.** Checked: the editor and the join compose `PreviewPage` from
  `LocalServices`' imaging, which is `PhotoBenchApp.parts.imaging` (the real `AndroidImaging` through `AppWiring`); the page
  is a Dialog over `MainActivity`'s edge-to-edge window. The editor case reads the activity window's insets: status bar
  visible in the editor, hidden while the Preview is open, visible again after Back; the page's black reaches the screen's
  top and bottom rows. Landscape: by hand on the release build (below).
- [x] Files: `app/src/androidTest/.../V12Test.kt` (new: `EditorPreviewAndLoupeThroughTheAppTest`,
  `JoinPreviewAndCutThroughTheAppTest`), `checks/restore-v11.mjs` (the pending-cut step), this plan. Scratch:
  `.tmp/T10/v12/` (`look.mjs`, `plant.mjs`, screenshots in `look/`).
- [x] Device cases, each by itself (`check-task T10 --device --on phone --class ...`), report lines:
  - `T10 ED-11: finger (412, 904), loupe centre (245, 736), light line 244..246 (centre 245.0); luma outside far 63.5 near
    63.5, inside near 127.5 far 127.2`
  - `T10 ED-10: Preview at fit: picture 24..1055 x 0..2399, aspect 0.4300, output 2579x6000 aspect 0.4298, line px 15347`
  - `T10 ED-10: zoomed: 50% dark, 50% light of 200x200 px at the centre; squares 4 px across, 4 px down` (the 24 MP
    checker after a double-tap and a pinch: 4 screen px per saved px, the 4x limit; the 2400 px base preview of a 1 px
    checker is flat grey, so the squares are the real region renderer's)
  - `T10 ED-10 join: the Preview's middle row shows [ffff0000, ffffff00, ff00ff00, ff0000ff]`
  - `T10 JN-9: held: seam at 381 then 381; band ffffff00 -> ff737300, red ffff0000 -> ff730000`
  - `T10 JN-9: the checkmark: red card trim Trim(left=0, top=0, right=297, bottom=0), others [Trim(...0...), Trim(...0...)];
    canvas 1800x400 -> 1503x400; on screen [ffff0000, ff00ff00, ff0000ff]`
  - `T10 JN-9: saved 1503x400 (the trimmed layout 1503x400), band px 0, order [ffff0000, ff00ff00, ff0000ff]`
- [x] `checks/restore-v11.mjs --on phone` alone: exit 0 in 2 min 51 s; new lines "join: a cut pending after a seam swipe at
  (539, 548): the X on the screen, Next disabled", kill (pid 11490 -> none -> 11796), "after the relaunch with a cut
  pending: difference from the join as committed 0.0, cut buttons gone"; the v1.1 lines as before.
- [x] **Planted faults** (`.tmp/T10/v12/plant.mjs`: exact anchors, a SHA-256 of each file before, restored and compared,
  `equal: true` every time; `grep PLANTED app/src feature/editor/src feature/join/src`: none left). The brief allowed the
  module plants; each module file was planted for one run only and restored at once.

  | Fault (§12.3) | Where | Case | Seen |
  |---|---|---|---|
  | G1 a preview that draws the source instead of the output | `app`: `servicesFor` wraps imaging so OUTPUT paint and region draw `EditDoc.unedited(doc.source)` | editor case | "the Preview's picture does not have the output's aspect (is it the source?) expected:<0.4298> but was:<0.66>" (line px 0) |
  | G2 a loupe line off by its own width | `feature/editor` `GeometryTool`: focus + `l.lineWidthPx` | editor case | "just left of the loupe's line is not the shaded outside of the box (the line is off the crop edge)" (near outside 127.5, not 63.5) |
  | G3 a checkmark that trims the opposite edge | `feature/join` `Cut.kt` `applyTo` | join case | "the checkmark did not trim the red card's right edge, the one dragged (Trim(left=297, ...))" |
  | G4 a pending cut that survives a process death | `feature/join` `JoinViewModel` init (a cut when the history holds 3 or more) | restore-v11 | "join: after the relaunch a cut is still pending (the X or the checkmark is on the screen)" |

  The module cases cover the same three again on their own hosts (T05 `PreviewAndLoupeTest`, T07 `JoinCutTest` and
  `JoinLayoutExportTest`, T13 `PreviewPageTest`, `LoupeTest`).
- [x] Release: `./gradlew :app:assembleRelease`: `app-release.apk` 3,248,631 bytes; `aapt2 dump badging`:
  `versionCode='3' versionName='1.2.0'`, targetSdk 36, the only permission
  `com.highsierralabs.photobench.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`; `checkReleaseManifest`: `ok: true`, no failures,
  no QUALIFY, min 29, target 36, two share targets; `apksigner verify --print-certs`: CN=Photo Bench, SHA-256
  f474626d...cd596b (the 1.0 key). Built from the tree as it stood at 18:13 (T13's ui/common work in progress included).
- [x] **A v1.2 regression in `checks/restore.mjs`, fixed.** The first whole run (`check-task T10 --device --on phone`, 638 s):
  `app: JVM 22/22 passed`, `app: device 18/18 passed`, `checks/: 1 passed, 1 failed` ("restore: FAIL join: before the kill,
  undo false and redo false"). Cause: its join pass trims by a seam swipe, which since JN-9 leaves the cut pending, so the
  layout taps after it were refused while locked and nothing was committed. The pass now taps the checkmark after the swipe
  (failing with a message if none shows). Alone: exit 0 (join: probe 0.00 after the relaunch, two undos to the start 0.00,
  two redos back 0.00; share pass as before). Behaviour as designed (§12.1), the check was out of date; not a product defect.
- [x] **The release on `phone`, looked at** (debug package uninstalled first; the release installed; generated pictures put
  into Pictures/ through `/data/local/tmp/photobench-v12/` and removed afterwards; screenshots `.tmp/T10/v12/look/r-*.png`,
  all opened): a 3000 x 2000 card shared in (`r-editor`): the top bar Back, Undo, Redo, Reset, the eye, Save, whole.
  Crop & turn (`r-geom`); held left edge near the screen's left (`r-loupe-left`): the loupe on the right of the finger, above
  it, shaded left half, the light line on the edge; held bottom-right corner (`r-loupe-corner`): up and left, two lines
  meeting at the centre, the inside quadrant unshaded. Preview (`r-preview-fit`): black, no bars, the cropped picture
  across the width, the close disc top right; a scripted double-tap (`r-preview-dbl`): 100%, the 3 px grid lines crisp;
  turned to landscape with it open (`r-preview-land`): still open, at fit, full height, bars hidden; Back
  (`r-editor-land`): the editor in landscape, bars back, tools beside. Landscape, the top edge held 67 px below the
  viewport's top (`r-loupe-top-land`): the loupe below the finger, a horizontal line, shade above. Join from the Photo
  Picker, three tiles in order (`r-picker`, `r-picker-3`, `r-join`): red with its band, green, blue; held seam drag
  (`r-join-held`); the lift (`r-join-lifted`): the cut shaded, X light and checkmark dark above the handle, Preview, Next,
  Add, Trim and the layouts dimmed, Undo live; the checkmark (`r-join-applied`): band gone, row closed up, Reset live;
  landscape (`r-join-land`); the join's Preview in landscape (`r-join-preview-land`): the trimmed row on black. Crash buffer
  lines naming the app: 0. The release then uninstalled; the debug build comes back with the next device run.
- [x] **Final:** `node scripts/check-task.mjs T10 --device --on phone`: `app: JVM 22/22 passed`, `app: device 18/18
  passed`, `checks/: 2 passed, 0 failed, 0 skipped` (restore-v11 173 s, restore 237 s), `CHECK PASS T10` in 744 s.
  `plans-check --unowned`: OK; `deps-check`: OK (15 modules). Lease released.
- Failed repairs (M11): none.
- [x] 2026-12-18, after gate run 2 over 3a8ec88: `JoinPreviewAndCutThroughTheAppTest` failed "the part to cut is not darker
  during the drag (red)" (red ffff0000 -> ff3d4752). Reproduced on phone (`.tmp/T10/v12/look/g2-held.png`): the shade is
  drawn; since 65e78e8 the "296 px" label sits below the handle, on the case's fixed sample point. Not a product defect. The
  case now places its red sample from the positions: the finger's rest point (a 90 dp drag), the label's reach (centred on
  the dragged handle, at most 48 dp either side), the band's left edge read from the screen, and a row checked clear of the
  loupe through `LoupePlacement`. Passing: "finger x 129, label reach to 255, band from 349; ... band (373) ffffff00 ->
  ff737300, red (299) ffff0000 -> ff730000". Planted G5 (no shade, `drawCutShade` returns at once, SHA-256 restored equal):
  "the part to cut is not darker during the drag (band)", red ffff0000 -> ffff0000.

### Version 1.3 (DC-04), M12 (2026-12-18, roles phone and phone2; start 23:09 by `date`)

- [x] M12 written into §5 before code. Wiring: `AppViewModel.home()` (new) and the two call sites in `AppRoot.kt`
  (`EditorEvent.Home -> app.home()`, `JoinScreen(..., onHome = { app.home() })`). First `check-task T10`: `app: JVM 22/22
  passed`, `CHECK PASS T10` (11 s).
- [x] Files: `app/src/main/.../AppViewModel.kt`, `AppRoot.kt`, `app/src/androidTest/.../V13Test.kt` (new: three cases), this
  plan. Scratch: `.tmp/T10/v13/` (`plant.mjs`, `look.mjs`, screenshots in `look/`).
- [x] Device cases, each by itself (`check-task T10 --device --on phone --class ...`), report lines:
  - `SaveNameAndRotatedTextThroughTheAppTest`: `T10 ED-12: before, blue bounds 767 x 48 on the screen`; `the text at 90.00
    degrees in the output`; `after, blue bounds 48 x 715`; `T10 OUT-7: default "pbtest_v13_rotate_513558_edited"; cleared:
    text "" (showing hint false), strings in the field ["", "File name", "Left empty", "it is saved as
    pbtest_v13_rotate_513558_edited.png"]`; `saved with the field empty, stored "pbtest_v13_rotate_513558_edited.png"`;
    `T10 ED-12: saved 1600x1200, blue bounds 80 x 1200, ink centroid y 493.1, box centre 600.0` (the text was then shortened
    to seven W and seven dots so it no longer reaches the picture's edges: 533 x 48 on the screen).
  - `HomeThroughTheAppTest`: `editor: Reset Rect(401, 70 - 527, 196), Home Rect(527, 70 - 653, 196)`; `join: Reset
    Rect(540, 64 - 666, 190), Home Rect(666, 64 - 792, 190)`; unchanged share-begun editor straight to the app's home;
    edited editor: asked, Keep stayed (history equal), Discard went home (stack `[HOME]`, session ended, activity not
    finishing); editor over a join: asked once, Discard ended the whole flow at the home.
  - `JoinCutButtonsThroughTheAppTest`: `vertical seam at 339: picture Rect(63, 693 - 891, 876), X Rect(45, 546 - 171, 672),
    checkmark Rect(192, 546 - 318, 672)`; `horizontal seam at 649: picture Rect(274, 378 - 680, 1191), X Rect(701, 355 -
    827, 481), checkmark Rect(701, 502 - 827, 628)`; the cells' boxes equal before and after each cut. Run against T07's
    9e1ea2f (the X and check next to the picture).
- [x] Planted faults (`.tmp/T10/v13/plant.mjs`: one exact anchor each, SHA-256 of the file before, restored and compared,
  `equal to before: true` every time; `grep PLANTED app/src feature/*/src`: none left). Module plants as the brief allowed,
  one run each:

  | Fault (§13.3) | Where | Case | Seen |
  |---|---|---|---|
  | P1 the default shown as text in a cleared field | `feature/save` `SavePanel.kt`: the v1.2 `placeholder = { Text(n.defaultBase) }` put back | save/rotate | "a string inside the cleared field is the default name: [, File name, pbtest_v13_rotate_652298_edited, Left empty, ...]" |
  | P2 a rotate drag that turns the opposite way | `feature/markup` `MarkupInteraction.kt` `rotated`: the angle change negated | save/rotate | "the text did not turn a quarter turn clockwise, the way the finger went expected:<90.0> but was:<-90.0>" |
  | P3 a Home that skips the question | `app` `AppViewModel.home()`: `if (false && flowDirty())` | Home | "Home with an edit did not ask" |
  | P4 buttons drawn over the picture | `feature/join` `JoinCanvas.kt` `CutGlyph`: offset 100 dp down | cut buttons | "vertical: the X is not above the picture's top (X Rect(45, 808 - 171, 934), picture top 693)" |

  P4's first form (120 dp left and down) pushed the X off the screen and failed on "no X for a pending cut"; replaced by the
  form above so the failure names the overlap.
- [x] Release: `./gradlew :app:assembleRelease`: `app-release.apk` 3,266,411 bytes; `aapt2 dump badging`: `versionCode='4'
  versionName='1.3.0'`, the only permission `com.highsierralabs.photobench.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (no
  `android.permission`); `checkReleaseManifest`: `ok: true`, no failures, no QUALIFY; `apksigner verify --print-certs`:
  CN=Photo Bench, SHA-256 f474626d...cd596b (the 1.0 key).
- [x] **The release on `phone2`, looked at** (`.tmp/T10/v13/look/r-*.png`, all opened; debug package uninstalled first,
  generated pictures through `/data/local/tmp/photobench-v13/`, removed afterwards with the release): editor portrait
  (`r-editor`): Back, Undo, Redo, Reset, Home, the eye, Save, whole; landscape (`r-editor-land`): Home right of Reset, Save
  at the end. A white "Photo Bench 1.3" placed, tapped (`r-selected2`): dashed outline, the knob on a stem above its top
  edge's middle; a held drag right and down (`r-rot-held`): the text turned about 65 degrees clockwise with the finger, the
  knob on the turned stem, the part off the picture clipped; `r-rot-done` the same after the lift. Home with that edit
  (`r-home-guard`): "Discard your changes?", "Your changes have not been saved.", Keep editing, Discard; Keep left the
  editor as it was. The save side panel in landscape with the field cleared (`r-save-cleared-land`, keyboard up, and
  `r-save-cleared-land2`): an empty outlined "File name" field, ".jpg" beside it, "Left empty, it is saved as
  pbv13_b_green_edited.jpg" under it, Save enabled. Home, Discard: the app's home in landscape (`r-home-land`). Join from
  the Photo Picker (`r-picker`, `r-join`): Home right of Reset, Next at the end. A seam drag held (`r-join-held`), then
  pending (`r-join-pending`): the cut part shaded, a red X and a green check side by side in the free band above the
  picture, centred on the cut line, Home, Preview and Next dimmed; turned to landscape with it pending
  (`r-join-pending-land`): the same above the picture, the title "3 pictures" back. Column layout (`r-join-col`), a
  horizontal seam pending (`r-join-col-pending`): X above the check right of the picture, level with the cut part. Home
  from the join after the column layout (`r-join-home-guard`): "The changes to this join have not been saved."; Discard:
  the home. Crash buffer lines naming the app: 0.
- [x] **Stale cases and checks: none.** `V12Test.kt` and `checks/restore.mjs`, `checks/restore-v11.mjs` find the buttons by
  tag and read the picture's place from the screen; all passed unchanged on the v1.3 build (below), so nothing was edited.
- [x] **Final:** `node scripts/check-task.mjs T10 --device --on phone`: `app: JVM 22/22 passed`, `app: device 21/21 passed`,
  `checks/: 2 passed, 0 failed, 0 skipped` (restore-v11 171 s, restore 235 s), `CHECK PASS T10` in 813 s.
  `plans-check --unowned`: OK; `deps-check`: OK (15 modules). Lease released. Failed repairs (M12): none.

### Version 1.3 review repairs, M13 (2026-12-19, role phone)

- [x] M13 written into §5 before code. Files: `app/src/main/.../AppRoot.kt` (the editor's Home takes `e.snapshot` through
  `app.onEditorSnapshot(entry.id, e.snapshot)`, then `app.home()`), `app/src/androidTest/.../V13Test.kt`
  (`HomeThroughTheAppTest` grows: a typed text without Done; the join's own Home, unchanged and changed), this plan.
  `EditorEvent.Home` is named nowhere else in `app/` (grep over `app/src`). Scratch: `.tmp/T10/v13r/` (`plant.mjs`, logs).
- [x] **Finding 1, failing first** (plant Q1: `app.home()` alone, `e.snapshot` dropped, what the old wiring amounted to;
  `check-task T10 --device --on phone --class ...HomeThroughTheAppTest`): `AssertionError: Home after typing a text without
  Done did not ask (the draft was lost)`, `app: device 0/1 passed`. Restored: SHA-256 88b99de5... equal to before: true.
- [x] **Finding 9, failing first** (plant Q2: `onHome` removed from `JoinScreen(...)` in `AppRoot.kt`): `AssertionError:
  timed out waiting for the home (unchanged join, its own Home)`, `app: device 0/1 passed`. In the same run, with the
  repair in place, the finding-1 section passed: `T10 ED-13: typed text, Home: asked; Keep: texts in the history ["Home
  draft"]`; `typed text without Done: Home asked, Keep stayed with it, Discard went home`. Restored: SHA-256 equal to
  before: true; `grep PLANTED app/src`: none.
- [x] **Final:** `node scripts/check-task.mjs T10 --device --on phone`: `app: JVM 22/22 passed`, `app: device 21/21 passed`
  (the Home case: `join's own Home: unchanged went home; changed asked, Keep stayed (history equal), Discard went home`
  and the typed-text lines above), `checks/: 2 passed, 0 failed, 0 skipped` (restore-v11 173 s, restore 238 s), `CHECK
  PASS T10`. `plans-check --unowned`: OK; `deps-check`: OK (15 modules). Lease released. No new screenshots: the change is
  wiring and a check; the guard over the editor was looked at in M12. Failed repairs (M13): none.
- [x] **2026-12-19, for 1.3.2 (T07 M16, the operator's request):** the gate over `0e6a3f0` failed one case,
  `JoinCutButtonsThroughTheAppTest#cutButtonsSitOffThePicture`, which asked for 1.3's rule (the buttons off the picture).
  Renamed `cutButtonsSitOnThePicturesEdge`; it now asks for each target's centre within 1 dp of the picture's top edge
  (vertical seam) or right edge (horizontal), side by side or X above as before, the cells unmoved. `check-task T10
  --device --on phone --class ...JoinCutButtonsThroughTheAppTest`: "device 1/1 passed", "CHECK PASS T10"; "vertical seam
  at 381: picture Rect(63, 616 - 1017, 827), X Rect(87, 553 - 213, 679), checkmark Rect(234, 553 - 360, 679)";
  "horizontal seam at 565: picture Rect(306, 252 - 774, 1191), X Rect(712, 271 - 838, 397), checkmark Rect(712, 418 - 838,
  544)". Failed repairs: none.
- [x] **2026-12-19, for 1.3.4 (the operator's request, with going public under MIT):** the help screen gains a "Made by"
  section above "Open-source licences": "Kris E. Granholm (highsierralabs)", "Source code:
  github.com/highsierralabs/Photo_Bench" and "Photo Bench is free software under the MIT License.", all plain text (the
  operator's choice: no link, the app opens nothing outside itself), with "Show the MIT License" opening the text of
  `res/raw/mit_license.txt`, byte for byte the repository's `LICENSE` (T12), as unwrapped paragraphs; Back from it returns
  to the help screen. Tags `pb.about.madeBy`, `pb.about.appLicenceToggle`, `pb.about.appLicence`.
  Tests: JVM `MadeByTest` (the three strings and their use; the app's copy equals `../LICENSE`); the device case
  `LayoutTest#toolsBesideOnWideUnderOnNarrow` now also opens the MIT text and checks Back. `check-task T10`: JVM 24/24;
  the device case 1/1. Planted faults, restored: the app's copy with another holder failed the JVM case; a toggle that does
  nothing failed the device case ("nothing tagged pb.about.appLicence on the screen"). Looked at on the phone emulator
  (`.tmp/T10/about-made.png`, `about-mit.png`): the section and the MIT text read as intended. One slip, mine: the first
  look installed the APK built while the toggle fault was planted, and the toggle did nothing; rebuilt from the restored
  source, it works. Failed repairs: none.

- [x] **2026-12-19, version 1.4 (DC-06, architecture.md §14.2 Navigation):** `Route.GALLERY` (not a flow: `BackStack.isBase`; `flowRoutes` leaves it out), `BackAction.END_FLOW_TO_GALLERY` (Back from a flow's first screen begun in the gallery ends the flow and shows the gallery; Remove metadata's Done too), `endFlow(keepGallery)`; Home (ED-13) still keeps the home screen only; a failed open from the gallery stays in it; a restore keeps the gallery under a restored flow. `openGallery`, `onGalleryEdit`, `onGalleryJoin` (2 to 9), `onGalleryClean` go through the Photo Picker's intake. The home's "Open gallery" (`AppTags.OPEN_GALLERY`, `BenchIcons.Gallery`) above "Edit a picture"; on a window under 480 dp high (phone landscape) the four rows are compact, the sub-line one line (the last one ends in an ellipsis there), so all four fit without a scroll. `GalleryRoute` shows the busy line over the gallery while a picture is copied in. The help text's `about_privacy_sees` names the gallery's one folder, read only, nothing kept but its address. Tests: JVM `AppLogicTest.backByOrigin` (the gallery cases); device `GalleryThroughTheAppTest` (the real folder picker driven to a folder seeded under DCIM; Edit, a join of three in the order picked, "pbtest_g3, g1, g2", and Remove metadata above the gallery; Back returns to it; Home goes home) and `HomeFourWaysInTest` (four rows in order, whole, portrait and landscape). Planted faults, restored and rebuilt: a base that drops the gallery ("expected [HOME, GALLERY, EDITOR] but was [HOME, EDITOR]"); no compact rows ("a button is cut off (landscape): heights [180, 180, 180, 147]"). `check-task T10 --device --on phone`: JVM 24/24, device 22/22 before the home case, and the home case 1/1 after. Screenshots `.tmp/T10/home-14.png`, `home-14-land2.png`. Not done here: a real process kill with the gallery open (T14 covered an emulated one), Android 10 through the app.

- [x] **2026-12-19, version 1.4, review round 1 (Codex Astra):** (4) a flow that cannot be restored (an empty clean flow, a session that fails to read) left a fresh home and dropped the gallery under it: the restore now keeps the stack's base routes with their saved state (`BackStack.keepBase`); JVM cases in `BackStackTest.backByOrigin`, failed once with a keep-the-home-only fault (23/24). The open of an unreadable file from the gallery still goes to the clean flow's card for it, as from the picker (by design, OUT-5). (10) while a picture from the gallery is copied in, a cover over the gallery takes every touch and Back does nothing (`AppTags.GALLERY_BUSY`), so the selection or the viewer it was opened from stays; read in the code, not driven on a device (the copy of small test cards is too quick to press Back during it). Checks: (C2) `GalleryThroughTheAppTest` now requires the viewer to come back after the editor; (C3) it waits for the real clean flow to hold the three pictures, in the order picked ("clean flow took [pbtest_g3.png, pbtest_g1.png, pbtest_g2.png]"). Device 1/1 on phone3 (after removing this app's stale release build there, I-13).

- [x] **2026-12-20, version 1.5, the colours choice (the operator's request for an optional pastel theme; the palettes are T13's M15):** a palette button on the home's bar, before the help button (`pb.home.colours`), opens a menu of two choices with radio marks, "Neutral: Greys, light or dark" and "Pastel: Lavender and mint, light or dark" (`pb.home.colours.neutral`, `.pastel`). A choice applies at once to every screen and closes the menu; light or dark still follows the system (PL-2). Files: new `ColourStyleStore.kt` (`ColourStyles.word`/`parse`, the store over the preferences file `pb_app_view`, key `colours`, words `neutral` and `pastel`); `PhotoBenchApp` (`colourStyle`, Compose state for the process, read in `onCreate`; `chooseColours`); `MainActivity` (`PhotoBenchTheme(style = pb.colourStyle)`); `HomeScreen` (`ColoursButton`, `ColoursChoice`); `AppTags`; five strings.
  - Tests: JVM `ColourStylesTest` (the stored words are fixed; each style comes back from its word; nothing stored or an unknown word is neutral). Device `ThemeTest#thePastelChoiceColoursTheAppAndIsKept`, in dark and then in light: neutral with nothing chosen; after Pastel the home's background and a home tile are the pastel scheme's (each within 4 of 255; the styles differ by 6 or 7 in the background's blue and by far more in the tile), after Neutral the greys are back; in dark only (they do not depend on it), the preference holds `pastel`, the help screen's background is pastel and a new start of the activity is pastel. `ThemeTest` now resets the choice before and after each case.
  - `node scripts/check-task.mjs T10 --device --on phone --class com.highsierralabs.photobench.ThemeTest`: `app: JVM 27/27 passed`, `app: device 2/2 passed`, `CHECK PASS T10`; the report lines read `dark, Pastel chosen: background ff121118 tile ff554c84`, `light, Pastel chosen: background fff6f5fd tile ffdbd7ff`, and the neutral values before and after.
  - Planted fault, restored (md5 equal) and rebuilt: the activity's theme not given the choice: `failure ThemeTest#thePastelChoiceColoursTheAppAndIsKept`, "dark, Pastel chosen: the background ff121212 is not PASTEL's ff121118".
  - By hand on the phone emulator (the debug build): Pastel chosen on the home, the app force-stopped and started again: the home came up pastel, so a new process reads the choice before its first screen. The screens looked at are listed in T13's M15. The menu fits in phone landscape, over the first two home rows.
  - **The gate failed once on this change, and why.** First run: the app's device run printed 23 passes, then "FAIL no result for ...WysiwygTest#screenAgreesWithTheSavedFile (crash?)", "FAIL timed out", `GATE FAIL`. Not a defect in that case (alone: 1/1 in 56 s): the app's run had reached the 8-minute limit on one module's device run and the new case put it over. The limit is now 12 minutes (T00, D-T00-60) and the new case was trimmed (the stored word, the help screen and the new start once, not twice). `check-task T10 --device --on phone` after both: `app: device 24/24 passed`, `checks/: 2 passed`, `CHECK PASS T10`, the run about 484 s.
  - Not done: the tablet, Android 10, a real phone, TalkBack on the menu (each choice has the radio-button role and a selected state; not listened to). Failed repairs: none.

### Version 1.6 (DC-07), M17: the blur tool in the app (2026-12-23, role phone; start 18:32 by `date`)

- [x] The tree with T00 M16, T13 M18, T05 M14, T04 M13 and T15 together: `check-task T10` passed before any change here.
- [x] Wiring: `blurTool()` between Markup and Resize (`AppRoot.kt`). Nothing else in the app's logic changed.
- [x] Help: "What it does" says "blurs or covers parts of it" and has a paragraph on the tool with BL-7's caution.
- [x] Cases: `V16Test.kt` (three), `BlurHelpTest` and a round trip of areas in `SessionStateMappingTest` (JVM), two areas and
  two saves in the editor part of `checks/restore-v11.mjs` (`checks/lib/ui.mjs` also reads `checked`).
- [x] The whole `node scripts/check-task.mjs T10 --device --on phone`, 18:54 to 19:11: `app: JVM 29/29 passed`, `app: device
  27/27 passed`, `checks/: 2 passed`, `CHECK PASS T10`, 1022 s. Report lines: the tools' centres at x 185, 444, 681, 917 on a
  picture and on a join; `48400 px inside, 0 not the colour; 1027330 px outside, 0 changed`; after `recreate()` and after
  the kill, the second file differs from the first by at most 0 of 255.
- Time: `restore-v11` 216 s (171 to 176 s in the kept gate logs), under the runner's 300 s; `restore` 246 s, unchanged.
- [x] Release build: `:app:assembleRelease` builds 1.6.0 signed (3,614,863 bytes); R8 needed no rule, `proguard-rules.pro` is
  unchanged; `checkReleaseManifest`: ok, no failure, no Android permission. Installed on `phone` (the debug package uninstalled
  first, the release after): the picture saved by hand below shared in, a pixelated circle and a Solid bar placed and saved;
  the file read back shows both where the screen did, and no crash was logged.

Planted faults (each put back, SHA-256 equal to before, and the whole run above is after them):

| Fault | Where | What failed, and what it printed |
|---|---|---|
| Blur left out of the tool list | `AppRoot.kt` | `blurIsInTheRowOnAPictureAndOnAJoin`: nothing tagged as the Blur tool on the screen |
| The save handed the document without its areas | `AppRoot.kt` | `aSolidAreaIsInTheSavedFile`: "pixels inside the area that are not its colour expected:<0> but was:<48400>" |
| **Areas dropped when a session is read back** (the one for the orchestrator's count) | `SessionMapping.fromState` | `restore-v11`: "the picture differs from the one before by 63.8", "FAIL editor: the marks and areas after the relaunch are not the ones before the kill"; also `theAreasOfAnEditorFlowRoundTripThroughTheCodec` (JVM) |
| The activity starts afresh from its intent after `recreate()` | `MainActivity.kt`, `AppViewModel.kt` | `recreateKeepsTwoAreas`: "areas after recreate expected:<2> but was:<0>" |

**Looked at** (the debug app on `phone`, a generated 1200 x 900 picture with a face and a plate of bars, driven through
`device.mjs input`; stills in `.tmp/T10/v16/look/`). Portrait: the row reads Crop & turn, Markup, Blur, Resize on one line.
A Bar placed by a tap came up selected with its handle and a Gaussian blur; dragged onto the plate the bars could not be
told apart; Solid turned it black, the picture did not move between these states. A drag round the face closed into an
outline; Frosted scattered it into grains, the eyes and mouth still in place as speckle; the handle dragged round turned
it 60 degrees or so with the outline, and the grain stayed on the face. Preview showed the same two areas with no outline. Landscape:
the panel sits beside the picture, the four tools in sight; both areas came through the rotation; with an area selected
Size is the last row in sight and Length is below the fold (the panel scrolls). The save sheet, open in landscape, was
still open in portrait; it saved a 1,200 x 900 PNG. Help, portrait and landscape: both paragraphs read plainly at the top.

Not verified: a real finger, the phone, the tablet, Android 10 (the new cases are not `@Smoke`), TalkBack; dark and pastel
in the app (T15 looked at dark in its host). Failed repairs: none.

## 9. Surprises and discoveries

- 2026-12-23 (M17). `AppViewModel.flowForTest` goes through `SessionMapping.fromState`, so a fault there shows in every device case
  that asks it for the document, before any restore; the check that fails for the restore itself is the killed process.
- 2026-12-23 (M17). In `checks/` every `tap(id)` costs a UI dump of some seconds. The first form of the new steps took
  `restore-v11` to 249 s of its 300; using one dump for several taps where the panel keeps its places brought it to 216 s.
- 2026-12-18 (M12). `UiObject2.setText("")` on the save sheet's name field left the default in it (the field kept its text);
  the case clears it as a person does instead: a tap, the cursor to the end, one Delete per character `[O]`.
- 2026-12-18 (M12). UI Automator sees the save field as one node whose strings are its text, the label "File name" and the
  line under it (split at ", "); with a placeholder planted, the default appears there as its own string. So "no node in the
  field shows the default" is checkable from outside Compose, without a compose rule (which would stall the app's effects,
  M9) `[O]`.
- 2026-12-18 (M12). `device.mjs release T10` released the `phone` lease of my own whole run still going on that role, as
  well as `phone2` (AGENTS.md: it releases every lease of the task). Use one task id per role when two run at once.

- 2026-12-18 (M11). On the join screen the loupe sits over the upper half of the row while a seam is held (the finger at
  the row's middle, the loupe up and left): a check that reads the cards during a held drag must read the lower part. The
  seam pills sit on the row's middle, so the seam is read off it too `[O]`.
- 2026-12-18 (M11). `feature/join/.../JoinViewModel.kt` has CRLF line endings in the working tree (the other join files LF);
  `.gitattributes` normalises it on commit, so harmless; a planting script with LF anchors missed it once `[O]`.
- 2026-12-18 (M11). `E2E.resumed()` cannot be called inside `E2E.onMain` (nested `runOnMainSync` throws) `[O]`.

- 2026-12-17. **The shell cannot hand the app a readable picture for a multiple share.** `am start --grant-read-uri-permission`
  grants only the intent's data and ClipData; `am` has no ClipData option and no Uri-list extra, and the URI inside
  `EXTRA_STREAM` gets no grant (a SEND of `content://media/...` with only `--eu` gave "This picture can't be read."). A
  single share works with the URI given as data too (`-d <uri> --eu android.intent.extra.STREAM <uri>`, as `.tmp/T10/dev.mjs`
  does). For checks that drive the app from outside there is now a debug-only way in: `app/src/debug/.../DebugIntake.kt`
  reads the string-array extra `pb.debug.intake` (names of files the check wrote into the app's `files/intake/` with
  `run-as`) and adds them as `file://` URIs to the share's stream; the release source set has a no-op twin, so the
  release APK has no such path `[O]`.
- 2026-12-17. **A share started with NEW_TASK lands in the app's own task** (same affinity) as a new MainActivity on top
  of what is there (M1 proof 4: three instances stacked in one task: editor, clean, join); `onNewIntent` is not called with
  launch mode `standard`. Back from the top share finishes it and shows the flow below, intact `[O]`. Consequence for
  restore: a task whose root is a SEND is not brought back by the launcher intent (its root does not match MAIN); the
  process-death check therefore opens the app from the launcher first and then shares into it, as a user would `[O]`.
- 2026-12-17. The system's resolver (an implicit SEND from the shell) lists "Photo Bench" and, below it, "Photo Bench /
  Remove metadata"; both rows showed the crop glyph, so the resolver drew the application icon, not the alias's
  `android:icon` `[O]`. The share sheet inside other apps is the operator's check.
- 2026-12-17. `JoinTags` (T07) is `internal`: the app's device cases use its strings (`join.viewport`, `join.next`,
  `join.layout.RxC`), copied into `JoinT` in `app/src/androidTest`. Not a defect; a note for T07's §4.
- 2026-12-17. `painterResource` cannot draw an adaptive-icon mipmap (it supports vectors and bitmaps only): the home draws its
  icon from the same glyph and colour instead `[M]`, avoided before it could crash.
- 2026-12-17. In app instrumentation the test code runs in the app's process and uid, so `MediaStoreFixtures.insert` rows
  are the app's own and readable without any grant; `FixtureUris` (a provider in the test APK) was not needed `[O]`.

- 2026-12-17 (fixes before review). **A launcher tap after a share from outside adds a new instance on top** (A-4): a
  share started with NEW_TASK while the app is not running makes a task whose root is the SEND; the launcher intent
  (monkey's, as the launcher sends it: NEW_TASK | RESET_TASK_IF_NEEDED) finds that task by affinity but its root intent
  does not match, so the system starts a new MainActivity on top of it (Home over the restored editor) `[O]`. The app now
  finishes such an instance and rebases the flow below onto the home.
- 2026-12-17 (fixes before review). In the editor the first Back closes an open tool; only the next one reaches the
  guard. A check that backs out of the editor must press Back until the guard or the home appears `[O]`.

- 2026-12-18 (M9). Pictures given through the debug intake (`file://` URIs) have no display name: the clean screen calls
  them "Picture 1", "Picture 2", and the save sheet's default name is the date stamp (`Photo_20261218_075402_edited`).
  Real shares and picks carry names; only screenshots taken through the intake show this `[O]`.
- 2026-12-18 (M9). A tap inside a large outline circle with nothing selected places a new circle there (T06's rule: the
  inside of a ring is not a hit); to select a ring, tap the ring `[O]`.
- 2026-12-18 (M9). **An unexplained LayoutTest failure, once.** The first whole `check-task T10 --device --on phone`
  run failed `LayoutTest` at "turned: Back did not close the save panel" (15/16, both checks passed). Not reproduced in
  three later runs: LayoutTest alone, LayoutTest straight after LargePassTest (whose target-size save is the last
  setting the panel remembers), and the whole run again (16/16). Cause unknown; candidates are a running estimate (T08:
  Back stops it first) or a raised keyboard at the moment of Back. The case's message now says, before Back, whether an
  estimate or a save was running and whether the keyboard was up, so a repeat names its cause. The assertion is
  unchanged.
- 2026-12-18 (M9). The phone AVD's app holds 375 session folders: the app's device cases end with `E2E.finishAll()`,
  which finishes activities without ending their flows, so their sessions stay until the app's 7-day clean-up. Harmless
  (the app's own no-backup folder, generated pictures only) but untidy; a later change could delete the sessions a case
  made in `E2E.cleanUp` `[O]`. The session file stores marks once per history (`markLists` with `base`/`add`), so a
  history of two documents holds each circle once `[O]`.
- 2026-12-18 (M9). `input keyevent 66` (a hardware Enter) on the name field clears the focus in non-touch mode and the
  sheet's drag handle takes it, showing a "Drag handle" tooltip; the keyboard's own check key does not `[O]`.

## 10. Decision log

- 2026-12-18 (M12). **Home asks with the whole flow's test** (`flowDirty()`: the editor's unsaved work or the join's,
  whichever routes are on the stack), the same `Guard` functions as Back, because Home ends all of it; Back from an editor
  over a join asks only about the editor because it returns to the join. One question, then `endFlow(toHome = true)`. The
  body says "Your changes have not been saved." when the editor has the unsaved work, else the join's line. No new string.
- 2026-12-18 (M12). **Three merged cases, not more**: the name field and the rotate handle share one editor and one save
  (`SaveNameAndRotatedTextThroughTheAppTest`); Home in both bars and every guard path in one flow sequence
  (`HomeThroughTheAppTest`); both cut directions in one join (`JoinCutButtonsThroughTheAppTest`). The cut buttons' check
  asserts only JN-9's relations (above the top side by side; right of the right edge with X above; no overlap), not
  places, because T07 was moving them.
- 2026-12-18 (M12). The rotation's direction is read in the saved file from the text's ink: seven W then seven dots, so a
  clockwise quarter turn puts the heavy end at the top (a tall box alone cannot tell +90 from -90).

- 2026-12-18 (M11). **Two merged app cases, not four.** The editor case holds ED-10 (an edited picture's Preview, zoom
  past 100%, Back) and ED-11 (the held crop edge, the loupe, the lift) on one 24 MP picture; the join case holds ED-10 on a
  join and the whole of JN-9 (held drag, X, checkmark, Undo, Redo, saved file). Why: the gate's budget; one setup each.
- 2026-12-18 (M11). The 24 MP picture is a 1 px black and white checker JPEG made in code (6000 x 4000, quality 95, kept in
  the app's cache between runs): a perfect checker is one DCT coefficient per block, so the file is small and exact, and
  any scaled-down decode (the base preview) is flat grey, so squares on the zoomed screen can only come from the region
  renderer. The loupe is read on screen against `LoupePlacement.centre` (public, pure) for the injected finger: the editor's
  own loupe probe is internal to `feature/editor`.
- 2026-12-18 (M11). Redo after Undo before Next: the brief's sequence ends "Undo (back to untrimmed), then Next and save:
  the saved file closes up as the trim says", which needs the trim back; Redo is the user's way to get it.
- 2026-12-18 (M11). The pending-cut restore step is in `restore-v11.mjs` (one more kill, 2 min 51 s in all, under the
  runner's 5 minutes), not a new script.
- 2026-12-18 (M11). Planted faults G2 to G4 went into `feature/editor` and `feature/join` for one run each, as the brief
  allowed, with SHA-256 restore; G1 is the app's own wiring.

- 2026-12-18 (M10). **P 2.12: "Edit a picture" already asks the picker for one picture; no change.** The plan's M2 chose
  `rememberLauncher(1)` (a single pick) on purpose and nothing in this log chose otherwise. The picker's check mark,
  counter and Done bar are its own confirm step: a second tap moves the check, the counter stays at 1 (seen on phone2).
  Evidence in Progress (M10).
- 2026-12-18 (M10). **P 1.6: the About line names the cases** (shared in with a name; Photo Picker without one; the save
  screen of an edit or a join lets you name the copy) and keeps its old last sentence, so the privacy advice is not lost.
  It does not promise a rename control on the clean screen (stranger 1.7 is T09's), which is why the save-screen clause
  says "an edit or a join". T09 words the clean screen's notice with the same sense ("kept when the picture comes with
  one").

- 2026-12-18 (M9). **ED-9's case is the external check** `checks/restore-v11.mjs`: Reset then Undo through the app in the
  join and in the editor, both after a process death, in one flow. It counts as ED-9's third case (with T05's and T07's)
  and carries PL-4's process-death check to the 1.1 document (circles, the history's first value). A separate script,
  because `restore.mjs` already takes about 229 s of the runner's 5 minutes.
- 2026-12-18 (M9). `ViewerThroughTheAppTest` reads the screen through an empty compose rule: the viewer's rows merge label
  and value into one semantics node, which UI Automator does not split. Under that rule the app's compositions advance in
  the rule's waits, so the case drives the clean screen with the rule's actions only.
- 2026-12-18 (M9). `RenamedSaveTest` is `@Smoke`: §11.3 asks for OUT-7 on the Android 10 AVD too (MediaStore numbering
  differs by API; T04's saver numbers taken names). The ED-8 and OUT-8 cases are not (WebP lossless fixtures decode from
  API 30 only).
- 2026-12-18 (M9). The planted faults are in `app/src/main` (the app's wiring, services, clean-screen binding and restore),
  never in another plan's paths.

All numbers are starting values the executor may move with an entry here.

- 2026-12-17. Launch mode `standard`, one session per flow. Why: a share from another app opens on top of that app and back returns to it, as a share target should; a flow already open in the app's own task stays untouched in its own session. M1's proof 4 confirms or changes this; if a share reaches an open instance, `onNewIntent` asks before replacing unsaved work.
- 2026-12-17. The alias tells the activity which target was chosen by `intent.component.className`; the fallback is a second activity. Why: D-13, proved first (M1).
- 2026-12-17. Navigation hand-written (D-12) with an entry per route that owns its `ViewModelStore` and `SavedStateRegistry`. Why: T09's `CleanViewModel` takes a `SavedStateHandle`, and popping a route must free its ViewModels (previews are megabytes); the activity's single store can do neither.
- 2026-12-17. The app writes the session from the features' state flows (T05's `snapshot`, T07's `history`, T09's `refs`), latest value wins. Why: one writer; the features do not know sessions (T05 §3). This is `architecture.md` D-28, and `ToolHost`'s KDoc (T00 §4.4.7) says persisting is not the host's job.
- 2026-12-17. After process death the save sheet is closed; after rotation it stays open. Why: PL-4 does not restore a running save; a sheet without its estimate would be a half-state.
- 2026-12-17. Back from an editor opened from a join returns to the join; a later Next starts a fresh editor. Why: marks are placed on the join's canvas pixels, which change with the join; carrying them over could misplace them. The guard asks before edits are dropped.
- 2026-12-17 (revised when the plan was aligned with T00). The clean flow from the home asks the picker for `PicturePicker.NO_LIMIT`, which `SystemPicturePicker` clamps to the system's own maximum. Why: OUT-5 sets no number; request A-5 was folded.
- 2026-12-17. No PF-3 case in the app. Why: the budget's three cases for PF-3 are T05's two and T06's one, measured in their debug hosts on the same editor code and painter; a fourth would break the budget. The orchestrator confirmed it: T10 adds none.
- 2026-12-17. If M1's proof 5 (`--no-restart` keeps the saved state across `am kill`) fails, this task stops and reports; it does not build the self-instrumenting fallback. Why: that module needs owned paths this plan does not have; adding them is the orchestrator's decision (`architecture.md` §10).
- 2026-12-17 (plan aligned with T00's contracts and T13's plan). `Services` is one per flow, `Services(imaging, mediaSaver, sessions, picker, session)`, with no preferences, sharer or inspector service; the stripper bound to `ImagingFactory` is T02's `FileStripper`; `EditDoc.unedited`, `Limits.JOIN_MAX_CELLS`, `BenchTags.CONTROLS`, `FakeMarkPainter`, `@PhoneSuite`, `PhonePhotos`, `Fixtures.large8160x6120Jpeg()`, `MediaStoreFixtures.deleteWithPrefix`, `CleanCheck.assertClean(file, ...)`, `ContainerWalker.imageDataHash` replace the assumed names; the join's source for the editor is built here with T03's `layout`; the signing hook and the manifest check are T00's, and this task only makes the keystore and proves the signed build.
- 2026-12-17. The 50 MP pass is in the gate. If the gate passes ten minutes, it moves to the release checks (run by `device-suite.mjs --avd phone` as a named check) and the gate keeps T04's 50 MP case; logged when it happens.
- 2026-12-17. Keystore: PKCS12, RSA 4096, validity 36,500 days, `CN=Photo Bench` and nothing else in the name, one random password for store and key. Why: an update must install over v1.0.0 for as long as the app is used (`docs/BRIEF.md` §7); no personal detail in a certificate that is inside every APK.
- 2026-12-17. The Apache License 2.0 text in the help screen comes from a copy shipped inside one of the dependencies in the Gradle cache (a `META-INF` licence file) if one carries the full text, else from apache.org; the source is recorded here when done. Why: the APK is handed on, and Apache-2.0 asks that a copy of the licence go with it.
- 2026-12-17. Device cases for the app under 4 minutes on the phone AVD.
- 2026-12-17 (executor). **The debug-only way in for external checks** (Surprises): `pb.debug.intake` in the debug source
  set only, read by `MainActivity.launchOf` and routed exactly like `EXTRA_STREAM`; the release source set's twin returns
  nothing. Why: §0 allows it; the shell cannot grant a URI inside a multiple share.
- 2026-12-17 (executor). **The guard keeps the saved documents themselves**, not an index into the history: saved at
  b, undone to a, then a new edit c, an index would point at c and call it saved (the first JVM test caught it). The
  session file still keeps `editor.savedIndex` / `join.savedIndex` (index of the saved document in the history, absent
  when it is gone), from which restore takes the document back.
- 2026-12-17 (executor). **The session writer is process-wide** (`SessionWriter` in `PhotoBenchApp`, on an IO scope that a
  finishing activity does not cancel): writes and deletes in order, the latest write per session wins, nothing is written
  to a session after its delete.
- 2026-12-17 (executor). **Restore uses the SavedStateHandle's stack** (entry ids and routes, kept by the AppViewModel)
  and the session file for every document; the two must agree on the flow's routes, else Home with "The previous session
  could not be restored." and the session is deleted. Clean is restored with `CleanInput.FromSession` of
  `SessionState.clean` (§0: one source of truth), and its entry's own registry also comes back, so its results return
  when the list is the same length.
- 2026-12-17 (executor). Messages (refusals, the join notes, the restore note) are one bar at the bottom of every screen
  (`pb.message`), kept until dismissed or a new flow starts. Why: a refusal of a share must still be readable on the home
  it falls back to; the join notes must be readable on the editor that opens.
- 2026-12-17 (executor). Home in `BenchScaffold`: the picture slot holds the icon, a line on what the app does and the
  share hint; the controls slot the three actions, so on a wide window they sit beside it (PL-1 holds for the home too).
- 2026-12-17 (executor). PL-4's recreate case compares the session codec text of the editor and join histories before and
  after (`SessionCodec.encodeEditHistory`), not an export pixel for pixel: equal documents export equally by D-01, and the
  text equality is the stronger and cheaper statement. ED-7's case straightens by +1.0 degree (ten nudges) rather than
  +5.0 (fifty taps) to keep the case inside its time; the agreement it checks does not depend on the angle.

- 2026-12-17 (fixes before review). Messages: refusals, "nothing shared", "no picture chooser" and the failed restore are
  errors (they stay); the two join notes are information (about 4 s). A-5 does not list them; this is the reading that
  keeps every refusal readable on the home it falls back to.
- 2026-12-17 (fixes before review). A-6: the side save panel is drawn by the app over the editor's side panel (same
  width, 360 dp, same rule for when) rather than inside it: the editor's scaffold is T05's and has no slot for it. A tap
  on the picture closes it; the picture cannot be edited while it is open, as under the sheet.
- 2026-12-23 (M17). **BL-8's killed process is an addition to `restore-v11.mjs`,** not a third script: it already kills an editor
  with marks on a join, so the areas cost about 42 s and no launch or kill. The two saved files are compared pixel by pixel
  within 2 levels.
- 2026-12-23 (M17). **The help says a little more than the tool's line:** "A blur makes a thing hard to read, but it may still
  be made out. Only Solid is sure to hide it."
- 2026-12-17 (fixes before review). A-4: a launcher-started instance that is not its task's root gives way to the task
  below; a flow begun by a share is shown, after such a return, as begun at the home (a home route under it, origin
  HOME). Inside the design: one activity, the alias, hand-written navigation; no launch mode or affinity change.

- 2026-12-20 (v1.5). **The colours choice sits on the home's bar, as a palette button with a two-line menu,** not on the help screen and not on a settings screen: the app has no settings screen, the help screen is reading matter, and one button keeps the choice one tap from the first screen. It is not offered inside the editor or the join. Lost: changing colours without leaving a picture.
- 2026-12-20 (v1.5). **The choice is the style only; light or dark still follows the system** (PL-2 as agreed), so "Pastel" means the pastel pair. No "always dark" switch was asked for.
- 2026-12-20 (v1.5). **The choice lives in the Application as Compose state,** read from the preferences in `onCreate`, so every open instance of the activity (a share stacks a second one) changes together and the first frame already wears it. It is not in a session or a saved state: it belongs to the phone, not to a flow. With backup off (D-22) it does not travel to another phone.

## 11. Contract change requests

Filed at planning; T00's plan settled all five (2026-12-17). Each request's fate is at its start. None open; A-3 is moot
(§0: process death is `checks/restore.mjs`). The executor filed none.

Noted for T00 (not a request, nothing blocked): `FixtureUris` builds its authority from `context.packageName`, which in the
app's own instrumentation is the app's package, while the provider is declared in the test APK under
`<testpackage>.pbtest`; so `PhonePhotos.copy(...).uri` is not openable from the app's imaging (the real-phone run's
`OpenResult.Unreadable`). The app's case opens the copied file instead.

- **A-1** [folded (T00 M7 item 1): the four keys, `-Ppb.keystoreProperties=<path>`, the four `PHOTO_BENCH_*` variables, `dependenciesInfo` off, the "release unsigned" line] **`app/build.gradle.kts` (T00 M8 item 1): the key names and an override.** The properties file holds `storeFile` (a file name relative to the properties file's folder), `storePassword`, `keyAlias`, `keyPassword`; the environment form is T00's four `PHOTO_BENCH_*` variables. A Gradle property `-Ppb.keystoreProperties=<path>` replaces the default location (pointing it at a missing file proves the unsigned path without moving the operator's keystore). The release type also sets `dependenciesInfo { includeInApk = false }` (no Play upload, so no dependency block in the signature). Why: M7 writes the file the build reads; the two must agree on names; the unsigned behaviour must be testable.
- **A-2** [folded (T00 §4.6.1 `@TwoPhase`; §4.8 `instrument --no-restart` and `two-phase`; `check-task --device` and the gate run `@TwoPhase` classes through it); whether `--no-restart` keeps saved state on API 36 is this plan's M1 proof 5] **`scripts`: two-phase device cases.** `device.mjs instrument ... --no-restart` passes `--no-restart` to `am instrument`; `check-task.mjs --device` and the gate run a class annotated `@TwoPhase` (a new annotation in `testing`) apart from the others: `#phase1` with `--no-restart`, then `input keyevent HOME` and `am kill <target package>`, then `#phase2` with `--no-restart`, reporting the pair as one case. Why: PL-4's process-death check, which `am instrument`'s own force-stop would otherwise wipe out `[M]`. M1 proves the flag on the phone AVD first.
- **A-3** [declined by T00 (T00 §11 "Declined or changed": it needs owned paths T00 does not have); the orchestrator's decision only if M1's proof 5 fails, and then this task stops and reports rather than creating it] **If A-2 fails in M1 (orchestrator's decision):** a self-instrumenting test module `e2e` (`com.android.test` plugin, `targetProjectPath = ":app"`, UI Automator only), owned by this plan as `e2e/src/**`, whose test process is not the app's and can kill the app between two steps. It also allows a later PF-3 run on a release-like build.
- **A-4** [folded (T00 M7 item 3) as `checkReleaseManifest(apkPath)` in `scripts/lib/manifest-check.mjs`, a gate member, also called by T12's `tools/release-check.mjs`; it also checks `dataExtractionRules` and the SDK levels] **The gate: the manifest check.** Beside the permission check (T00 M8 item 5), the release APK's `aapt2 dump xmltree --file AndroidManifest.xml` and `dump resources`: two exported components of this package with `SEND` and `SEND_MULTIPLE` filters for `image/*`, one labelled "Photo Bench" and one "Remove metadata"; `allowBackup` false. Why: IN-3's "the built APK's manifest lists both targets with their labels" (`architecture.md` §6) and D-22 belong in the gate; T12's release check calls the same code on the release file.
- **A-5** [folded (T00 §4.4.8 `PicturePicker.NO_LIMIT`; T13 §4 `SystemPicturePicker` clamps to the system's maximum and keeps the first results on a fallback picker that ignores the limit)] **`contracts` `PicturePicker.rememberLauncher` (T00 §4.4.8) and T13's `SystemPicturePicker`:** allow `maxItems` above `JOIN_MAX_PICTURES` (up to the system's `MediaStore.getPickImagesMaxLimit()`; on the `ACTION_OPEN_DOCUMENT` fallback, unlimited) for the clean flow. Why: OUT-5 cleans "one picture or several" with no limit of nine.
- **Noted for T02 and T00, not a request** [settled: the contract is `MetadataStripper.strip(input: File, output: File, policy)` (T00 §4.2.8), T02 implements it as `FileStripper` (T02 §4), and there is no `MetadataInspector` (T00 D-T00-25)]: T00 §4.2.6 defines `MetadataStripper.strip(ByteArray, policy)` and `MetadataInspector.inspect(ByteArray)`; T02 §4 publishes `Meta.strip(ByteSource, OutputStream, mode)` and `Meta.report`. This task adapts whichever exists; T04's request C-1 asks for the streaming form in the contract.

## 12. Outcomes and retrospective

### Version 1.6 (M17, 2026-12-23)

The blur tool is in the app, between Markup and Resize, on a picture and on a join; the help names it with BL-7's caution.
A Solid area placed in the app is in the saved file exactly, and nothing outside it changed; two areas survive a
`recreate()` and a killed process, and save the same pixels. R8 needed no rule. What was not verified is at the end of M17's Progress.

### Version 1.3 review repairs (M13, 2026-12-19)

Findings 1 and 9 repaired. The editor's Home now hands the app the snapshot T05 takes after `finishPending()`, so a text
typed without Done is judged unsaved: the guard asks, Keep stays with it. The Home case presses the join's own Home
(unchanged, changed with Keep and Discard), so an unwired `onHome` fails it. Each seen failing on its plant, then passing.
Not verified: on the phone hardware (emulator only); no new screenshots.

### Version 1.3 (M12, 2026-12-18)

Built: Home (ED-13) wired from the editor and the join through the app's guard (`AppViewModel.home()`: the whole flow's
unsaved-changes test, Back's question, then `endFlow(toHome = true)`, also for share-begun flows and an editor over a
join); three end-to-end cases in `V13Test.kt` (the cleared name field and a rotated text saved turned; Home in both bars
with every guard path; the cut buttons off the picture for a vertical and a horizontal seam). Each failed once on its
§13.3 plant (three of four planted in other modules for one run each, restored byte for byte by SHA-256) and passed after.
No existing case or check was stale. Release 1.3.0 / versionCode 4, signed with the 1.0 key, no `android.permission`.

Not verified: the real phone and a real finger on the rotate handle (injected drags only); Home and the cut buttons on the
tablet and Android 10 (the new cases are not `@Smoke`); dark theme for the red X and green check; TalkBack on the rotate
handle and Home; process death with the guard open (by design the same as Back's: the guard is not restored).

### Version 1.2 (M11, 2026-12-18)

Built: two end-to-end device cases (`V12Test.kt`: the editor's Preview past 100% on a 24 MP picture with the crop loupe;
the join's Preview and cut, X, checkmark, Undo, Redo and the saved file) and a pending-cut step in `restore-v11.mjs`;
`restore.mjs`'s join pass updated for JN-9. Nothing in `app/src/main` changed: the features compose the Preview themselves
from the app's real imaging, and the page behaves in the app's edge-to-edge window (bars hidden and back, both
orientations, a rotation keeps it open at fit). Each new case and the new step failed once on a planted fault (four, one per
§12.3 path plus the restore) and passed after it was removed. The release is 1.2.0 / versionCode 3, signed with the 1.0
key, no `android.permission`.

Not verified: a real finger and the phone (the loupe's long first frame, T05 Surprises 8, is a phone question); a pinch by
hand (the case's pinch is injected; the shell has one pointer); dark theme; the tablet and Android 10 for the new cases (the
v1.2 cases are not `@Smoke`); TalkBack on the Preview; the release build made while T13 was still changing `ui/common`
(the orchestrator's gate build is the one that counts).

### Version 1.1 fixes and polish (M10, 2026-12-18)

Done: P 1.6 (the About line says what really happens to a file name; `HelpTextTest` updated and seen to fail on the old
string) and P 2.12 (checked: the single request is what is sent and the picker keeps one selection, so nothing was
changed). One string and one test line changed in `app/`. Left: nothing. Not verified: the About line on a real phone; the
Photo Picker's behaviour on other picker versions (this emulator's Google Photo Picker only; on the Android 10 fallback
document picker "Edit a picture" is a plain single pick, inferred and not run). Defects outside `app/`: none. Started 09:25, finished 09:40 by
`date`.

### Version 1.1 (M9, 2026-12-18)

Built: three end-to-end device cases (`V11Test.kt`: ED-8 circle saved as shown, OUT-7 renamed and numbered save
(`@Smoke`), OUT-8 viewer from a share to "Remove metadata" with a log check) and the external check
`checks/restore-v11.mjs` (ED-9 Reset and Undo in the join and the editor after a process death, with circles in the
restored document). Nothing in `app/src/main` needed changing. Each new case and both halves of the check failed once on
a planted fault in `app/src/main` and passed after it was removed. The release APK is 1.1.0 / versionCode 2, 3,142,103
bytes, signed with the 1.0 key, no `android.permission` entry.

For the polish list (seen through the app on the phone AVD; none is in `app/`):
- Markup in phone landscape (T06): the Circle's Outline/Filled row is below the side panel's fold; it takes a scroll to
  reach (`l-after-tap`, `l-markup-scrolled`). The "Circle" label touches its segment's right edge in the 360 dp panel.
- Save panel in phone landscape with the keyboard up (T08): about 126 dp are left above the keyboard; Save is half under
  the panel's edge until the panel is scrolled (it works, as T08 designed; a user may not think to scroll).
- Save sheet in portrait (T08/T11): the 60% sheet leaves a large empty band between the size line and the footer when
  the size limit is off.
- Clean screen (T09): the (i) is shown on a picture whose report says "Carries no metadata"; its viewer says only "No
  metadata found."
- Viewer (T02): a PNG `tEXt` "Author" is listed under "Comments and descriptions", not with the owner fields.

Not verified: Android 10 and the tablet for the new cases (the smoke runs are the orchestrator's); dark theme with the
new controls; the real phone; a real keyboard typing into the field inside a device case (the cases set the text through
accessibility; the keyboard was used by hand for the screenshots).

Built: the app module (application, activity and alias, hand-written navigation with per-route stores, home, help, the
guard, the save sheet, messages, the one session writer, restore after rotation and process death, manifest with no
permission and backup off, adaptive icons from `ui/common` glyphs, the licence text), the release keystore outside the
repository and a signed, minified release, 15 JVM tests, 13 device cases plus one `@PhoneSuite` case, and
`checks/restore.mjs`. `node scripts/check-task.mjs T10 --device --on phone4`: JVM 15/15, device 13/13, checks/ 1 passed,
CHECK PASS in 331 s (device cases about 3 min 30 s, the external check 120 s).

Not verified, and why:
- The stripper binding through an output: no upstream step writes metadata on this device, so a pass-through stripper
  is invisible to every device case (planted, not detected; Progress table). Since the fixes before review the binding
  is named by a JVM case (`StripperBindingTest`, through `AppWiring`, the function `PhotoBenchApp` calls).
- The share sheet inside other apps (only the system resolver was seen; it shows the app icon for both rows); the
  operator's Google Photos check.
- Dark-mode screenshots; the home and help screens turned (proved by bounds, not looked at).
- The tablet and Android 10 beyond the smoke subset: both smoke passes are green, but no screenshot was looked at there.
- `@PhoneSuite` on real photos: dry run on generated pictures only; the real phone is the orchestrator's.
- The 2 MB target in the 50 MP case saved 734,170 bytes (under the target), its "next quality would not fit" is T08's.
- ED-7 at +1.0 degree, not +5.0 (Decision log).
- The guard on a share arriving at an open instance (`onNewIntent`): never reached with launch mode standard on API 36;
  the code path is not exercised by any case.
