---
id: T10-integration
title: The app: wiring, share targets, restore, release build
status: draft        # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T01, T02, T03, T04, T05, T06, T07, T08, T09]
owns:
  - plans/T10-integration.md
  - app/src/**
  - app/proguard-rules.pro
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
  - plans/T04-imaging.md
  - plans/T05-editor.md
  - plans/T06-markup.md
  - plans/T07-join-screen.md
  - plans/T08-save.md
  - plans/T09-clean.md
  - plans/T13-ui-common.md
updated: 2026-12-17
---

# T10: The app: wiring, share targets, restore, release build

## 1. Purpose

The parts become one app a person can install and use: a home screen with three ways in (open one picture, open several for a join, remove metadata), the Photo Picker, two share targets ("Photo Bench" and "Remove metadata"), navigation between home, editor, join, save, clean and a help screen, state that survives rotation and process death as PL-4 lists, a manifest with no network, storage or backup, the release build signed from a keystore outside the repository, and the end-to-end device cases for IN-1 to IN-4, JN-5, ED-7, OUT-4, PL-1, PL-2, PL-4, PL-5 and PF-1's scripted pass.

## 2. Context and orientation

- **Module:** `app` (Android application), namespace and application id `com.highsierralabs.photobench`, test APK `com.highsierralabs.photobench.test` (T00 §4.1). `app/build.gradle.kts` is T00's: it depends on every module, adds `testing` on `androidTestImplementation`, minifies the release with R8 and includes `app/proguard-rules.pro` once this task writes it, and reads the release signing from the environment or from `keystore.properties` under the user's home folder in `.keystores/photo-bench/` (T00 M8 item 1). This task writes `app/src/**` and `app/proguard-rules.pro`, nothing else in the repository.
- **Done before this task starts:** T00 (build, contracts, `testing`, scripts), T13 (`ui/common`: `PhotoBenchTheme`, `@style/Theme.PhotoBench`, `BenchScaffold`, `toolPlacement`, `BenchIcons`, `SystemPicturePicker`, `SystemSharer`), T01 to T09. What each provides, by its plan's §4 (use the names the finished code has; where a name differs, log the mapping in §10):
  - T04: `ImagingFactory.create(context, markPainter, stripper): ImagingParts(imaging, mediaSaver, sessions)`; sessions in `noBackupFilesDir/sessions/`.
  - T05: `EditorSnapshot(history, toolId)` with `start(...)`, `EditorViewModel.factory(services, initial)`, `snapshot: StateFlow`, `EditorScreen(viewModel, tools, onEvent)`, `EditorEvent.Save(doc) | RemoveMetadata(source) | Back`, `editorOwnTools()`; test tags `pb.editor.*`, `pb.geometry.*`, `pb.resize.*`.
  - T06: `CanvasMarkPainter()`, `markupTool()`; tags `pb.markup.*`.
  - T07: `JoinStart.fromUris(...)`, `JoinViewModel.factory(services, initial: History<JoinDoc>)`, `history: StateFlow`, `JoinScreen(viewModel, onNext, onBack)`.
  - T08: `SavePanel(doc, onSaved, onClose)`, `saveFileName(...)`.
  - T09: `CleanInput.FromUri | FromSession`, `CleanViewModel.factory(services, inputs)` (created with a `SavedStateHandle`), `CleanScreen(viewModel, onDone)`.
  - T02: `Meta.strip`, `Meta.report` (T02 §4), adapted here to `core/model`'s `MetadataStripper` and `MetadataInspector` (T00 §4.2.6) unless T02's code already implements them.
  - T03: the layout function the join screen calls; this task does not call it (the layout travels inside `SourceRef.Join`, T00 §4.2.2).
- **Terms.** *Flow*: what one task of the activity does from its first screen to its end: an edit, a join, a clean. Each flow has its own *session* (`SessionId`, T00 §4.4.5): its copied originals and `state.json`. *Route*: one screen on the back stack (`Home`, `Editor`, `Join`, `Clean`, `About`). *Entry*: a route plus its own `ViewModelStore` and `SavedStateRegistry`. *Origin*: how the flow began (`Home`, `ShareEdit`, `ShareClean`).
- **What restore covers** (PL-4, `architecture.md` §1): after a configuration change, everything; after process death, the open picture or join, every edit, the undo history and the screen (and the editor's tool), but not a gesture in progress, text being typed, zoom and pan, or a save that was running.
- **Facts this plan leans on:** `connectedAndroidTest` is never run (`AGENTS.md` §3); `am instrument` force-stops the target package when it starts and when it finishes unless told not to `[M]` (M1 checks `--no-restart`); the share sheet's behaviour with an `activity-alias` is `[I]` (D-13, `architecture.md` §10's last risk: proved first).

## 3. Scope

- **Owns:** `app/src/main/**` (manifest, `PhotoBenchApp`, `MainActivity`, navigation, the home and help screens, wiring, resources), `app/src/androidTest/**` (end-to-end cases), `app/src/test/**` (JVM tests of the app's pure parts), `app/proguard-rules.pro`.
- **Read-only:** everything else. A defect found in another module goes back to its plan (§5 "Defects found elsewhere").
- **Non-goals:**
  - Any feature's own screen or logic (T05 to T09), the picker and share adapters (T13), imaging (T04).
  - The build file, the gate and the device scripts (T00): what this task needs from them is in §11.
  - PF-3's frame measurements: its three cases are T05's two and T06's one (T05 §6, T06 §6), within the budget; this task adds none (§10).
  - README, screenshots, notices, the release copy of the APK and its check (T12).
  - The keystore's backup (the operator's, reminded at the closeout).

## 4. Interfaces

### Consumes

`contracts` (T00 §4.4): `Services` and `LocalServices`, `SessionStore`, `SessionId`, `PicturePicker.rememberLauncher(maxItems, onResult)`, `Sharer`, `AndroidPreferences`, `EditorTool`; `core/model` (T00 §4.2): `SessionState(screen, editor, join, clean, extras)`, `SessionCodec`, `History`, `EditDoc.initial`, `SourceRef`, `Limits`; `ui/common` (T13): theme, `BenchScaffold`, `toolPlacement`, `BenchIcons`, `SystemPicturePicker`, `SystemSharer`; the features' public APIs listed in §2; `testing` in androidTest (§6).

### Provides

Nothing to another module (nothing depends on `app`). To the release (T12) and the orchestrator:

- The installed app's components: `com.highsierralabs.photobench.MainActivity` (launcher, `SEND` and `SEND_MULTIPLE` of `image/*`, label "Photo Bench") and `com.highsierralabs.photobench.RemoveMetadataAlias` (an `activity-alias` of it, the same two filters, label "Remove metadata"), both exported. The fallback, if M1 shows the alias fails: a second activity `RemoveMetadataActivity` with the same filters and label (§5 M1).
- Test tags on the app's own screens (with `testTagsAsResourceId` on each root, so UI Automator sees them): `pb.home.root`, `pb.home.openOne`, `pb.home.openSeveral`, `pb.home.removeMetadata`, `pb.home.help`, `pb.message` (any message line or snackbar), `pb.guard.discard`, `pb.guard.keep`, `pb.about.root`, `pb.save.sheet`.
- The app's state for tests: none beyond the screen and the files. No test hook ships: a debug-only check reads nothing the release does not.
- The `@Smoke` subset (§6) for `device-suite.mjs --avd tablet --smoke` and `--avd api29 --smoke`.
- The release signing keystore, created once outside the repository (M7), and its certificate's SHA-256 fingerprint, which is public and goes into Progress for T12's check.

## 5. Plan of work

**M1. The share targets and the restore mechanics, proved first.** Goal: retire the two least certain parts before building on them. Work:
- A first manifest (§5 M5 has the whole of it): `MainActivity` with the launcher filter and `SEND`/`SEND_MULTIPLE` `image/*` filters (category `DEFAULT`); `RemoveMetadataAlias` (`targetActivity = .MainActivity`, `exported = true`, its own label from `strings.xml`, the same two filters). `MainActivity` at this stage only shows which component it was started as (`intent.component?.className`) and how many URIs it received.
- Proofs on the phone AVD, through `node scripts/device.mjs` only:
  1. `device.mjs shell --on phone --task T10 -- cmd package query-activities -a android.intent.action.SEND -t image/jpeg` lists both components of this package, each with its label.
  2. A `SEND` with no component, from the shell (`am start -a android.intent.action.SEND -t image/png --eu android.intent.extra.STREAM <uri of a row the test inserted>`), shows the system's chooser or resolver with both "Photo Bench" and "Remove metadata": a screenshot opened and described; and, as an inspection, the Files app's share sheet on a pushed picture showing both (the same screenshot rule).
  3. Started as the alias, `intent.component?.className` ends `RemoveMetadataAlias`; started as the activity, it ends `MainActivity`. Logged by the stand-in and read back.
  4. A share arriving while a flow is open: open the app from the launcher, start a flow, then send a share from the shell: record which task and which instance receive it (a new instance, or `onNewIntent` on the open one), and that the open flow is intact when its task is brought back.
  5. **`am instrument --no-restart`** on the phone AVD (API 36): a scratch two-method test where method 1 starts the activity and presses Home, then `am kill com.highsierralabs.photobench`, then method 2 brings the task back with the launcher intent and reads whether `onCreate` received a saved state. Run with `device.mjs instrument ... -e class ...#phase1` and `#phase2`, each with `--no-restart` (§11 A-2). Record whether the saved state arrived.
- Fallbacks, decided here and logged: if proof 1, 2 or 3 fails, the alias becomes a second activity `RemoveMetadataActivity` (a two-line subclass of `MainActivity` that sets the origin), with the same manifest entries. If proof 5 fails, PL-4's process-death case becomes the self-instrumenting module of §11 A-3 (the orchestrator's call, since it adds owned paths), and until then PL-4's process death is checked by `RestoreTest`'s in-process form only, said so in Outcomes.
Proof: each numbered proof's output or screenshot in Progress, with the decision taken.

**M2. Wiring: the application, services, flows and the home screen.** Goal: IN-1 and IN-2 through the real picker contract. Work:
- `PhotoBenchApp : Application`: builds the process's parts once: `ImagingFactory.create(this, CanvasMarkPainter(), stripper)` where `stripper` and `inspector` are T02's implementations of `MetadataStripper` and `MetadataInspector` (or a ten-line adapter over `Meta.strip(ByteSource.of(bytes), out, StripMode.EXPORT)` and `Meta.report`, mapping `Failed` to `UnsupportedPictureException`); `AndroidPreferences(this)`; `SystemPicturePicker()`; `SystemSharer()`. Calls `sessions.deleteOlderThan()` once at start on a background dispatcher. One `Services` value for the process (T00 §4.4.9).
- `MainActivity : ComponentActivity`: `enableEdgeToEdge()`, then `setContent { PhotoBenchTheme { CompositionLocalProvider(LocalServices provides services) { AppRoot(...) } } }`. Launch mode `standard` (§10).
- `AppViewModel(savedStateHandle)` owns the back stack of entries and the current flow's `SessionId` (both in the `SavedStateHandle`), the origin, and whether the save sheet is open (a plain field: kept across rotation, dropped by process death, §10).
- `RouteEntry`: per route, a `ViewModelStoreOwner`, `SavedStateRegistryOwner`, `LifecycleOwner` and `HasDefaultViewModelProviderFactory` (so T09's `CleanViewModel` gets a `SavedStateHandle` that survives process death), its saved state kept in the activity's registry under `pb.entry.<id>`, its store cleared when the route is popped. `AppRoot` provides `LocalViewModelStoreOwner` and `LocalSavedStateRegistryOwner` per entry. Hand-written (D-12): no navigation library.
- Home: `BenchScaffold` (T13) with three large actions and a help action in the top bar: "Open a picture" (`picker.rememberLauncher(1)`), "Join pictures" (`rememberLauncher(Limits.JOIN_MAX_PICTURES)`), "Remove metadata" (`rememberLauncher(Limits.JOIN_MAX_PICTURES)`, §10 and §11 A-5). A result of one picture from "Join pictures" opens the editor with a message ("A join needs at least two pictures; this one opened on its own"). An empty result (cancelled) does nothing. A launcher that throws because no picker exists (`ActivityNotFoundException`, a device without the system picker or Documents UI) shows "No picture chooser is available. Share pictures to Photo Bench from another app instead." (§10).
- Starting a flow: create a session; open each URI with `services.imaging.open(uri, session)` in the entry's ViewModel scope, in order; refused inputs are collected; then push `Editor` (one opened picture: `EditorSnapshot.start(...)` on `EditDoc.initial(ref)`), `Join` (two to nine: T07's `JoinStart`), or `Clean` (T09's `CleanInput.FromUri` list, which opens the URIs itself in that session). While the copies are made the home shows a progress line; a 50 MP copy takes a moment.
- IN-4's message for refused inputs, from `strings.xml`: "<name> can't be opened. Photo Bench opens JPEG, PNG, WebP and HEIC pictures." (`Unsupported`), or "<name> can't be read." (`Failed`); several refusals in one line each; all refused: the home stays, with the messages.
Proof: device cases `PickerTest.pickOneOpensEditorWithThatPicture` and `PickerTest.pickSeveralOpensJoinInOrder`; the home at phone portrait and landscape, light and dark, screenshotted and described.

**M3. Share intents, navigation, back and the guard.** Goal: IN-3, IN-4, JN-5 and the routes between the features. Work:
- On `onCreate` with no saved state, read the launch intent: `MAIN` gives `Home`; `SEND`/`SEND_MULTIPLE` to `MainActivity` gives an edit flow (one URI) or a join flow (two to nine, in the order received: `EXTRA_STREAM` first, `ClipData` when `EXTRA_STREAM` is absent; more than nine: the first nine and the message "A join takes up to nine pictures; the first nine were used."); to the alias, a clean flow with every URI. The origin is recorded. With saved state, the intent is ignored (the flow is restored, M4). `onNewIntent` (if M1 showed a share can reach an open instance): when the open flow has unsaved changes, a dialog "Open the shared pictures? Unsaved changes to the current picture will be lost." with Discard (`pb.guard.discard`) and Keep (`pb.guard.keep`); otherwise the new flow replaces the old one at once.
- Routes and back:
  - `Editor`: `EditorScreen` with `tools = editorOwnTools()` with `markupTool()` inserted after geometry (T05 §4's order); `EditorEvent.Save(doc)` opens the save sheet (`ModalBottomSheet` holding `SavePanel(doc, onSaved, onClose)`, tagged `pb.save.sheet`); `onSaved` records the saved document for the guard; `EditorEvent.RemoveMetadata(source)` pushes `Clean` with `CleanInput.FromSession(source)` in the same session (its `onDone` pops back to the editor and does not delete the session); `EditorEvent.Back` is back.
  - `Join`: `JoinScreen`; `onNext(doc)` pushes `Editor` with a document whose source is the `SourceRef.Join` the join screen hands over (JN-5); `onBack` is back.
  - `Clean`: `CleanScreen`; `onDone` ends the flow.
  - `About`: the help screen (M5).
  - Back from the first route of a flow ends the flow: from a home-started flow it returns to `Home`; from a share-started one it finishes the activity, so the user is back in the sending app. Back on `Home` finishes. Ending a flow deletes its session.
  - The guard: leaving an editor whose current document differs from the last saved one (or from the start, when never saved) after at least one commit, or a join with at least one commit that has not reached a save, asks "Discard your changes?" (`pb.guard.discard`, `pb.guard.keep`). Back from an editor opened from a join returns to the join, asking only about edits made in the editor; a later Next starts a new editor from the join as it then stands (§10).
- Persisting: whenever the editor's `snapshot`, the join's `history`, the route stack or the clean list changes, the flow's `SessionState` is rewritten with `sessions.write` on a background dispatcher, latest value wins (a conflated channel): `screen` = the route stack (`home>join>editor`), `editor` = the editor's history, `join` = the join's history, `clean` = the clean flow's refs, `extras` = `editor.tool` (the active tool id), `origin`, `editor.savedIndex` (where the last save was in the history, for the guard).
Proof: device cases `ShareTest.*` and `JoinToEditorTest.cropAndMarkOnAJoinExportAsExpected`.

**M4. State across rotation and process death.** Goal: PL-4. Work:
- Rotation: everything lives in the `AppViewModel`, the entries' stores and the features' ViewModels; the activity reads nothing from the launch intent when a saved state exists. The save sheet stays open across rotation (its panel keeps its own state, T08 §4).
- Process death: the `SavedStateHandle` gives back the `SessionId` and the entries' ids; `sessions.read(id)` gives the `SessionState`; the routes are rebuilt from `screen`; the editor from `EditorSnapshot(state.editor, extras["editor.tool"])`; the join from `state.join`; the clean flow from its own `SavedStateHandle` (T09 §4). Not restored: the save sheet (closed), a running save, zoom and pan, a gesture, text being typed (PL-4). If the session is gone or unreadable (`read` returns null, for example after the 7-day clean-up), the app opens `Home` with "The previous session could not be restored." and starts no flow.
- Two-phase case support as proved in M1 (or the in-process form, if M1's proof 5 failed).
Proof: device cases `RestoreTest.recreateKeepsEditorJoinAndSheet` and `RestoreTest.processDeathRestoresTheSession` (two phases).

**M5. Manifest, privacy, theme, edge-to-edge, help.** Goal: PL-2, PL-3 and the brief's non-goal statement. Work:
- The manifest: `<application android:name=".PhotoBenchApp" android:label="@string/app_name" android:icon="@mipmap/ic_launcher" android:roundIcon="@mipmap/ic_launcher_round" android:theme="@style/Theme.PhotoBench" android:allowBackup="false" android:fullBackupContent="false" android:dataExtractionRules="@xml/data_extraction_rules" android:enableOnBackInvokedCallback="true" android:supportsRtl="true">` (D-22: the extraction rules exclude every domain for cloud backup and device transfer); `MainActivity` with `android:windowSoftInputMode="adjustResize"`; no `uses-permission`, no provider, no service, no receiver of this app's own. An adaptive launcher icon (vector foreground, monochrome layer) and a variant for the alias (a "clean" glyph), so the two targets differ in the share sheet; T11 may refine both.
- The merged manifest: after a release build, `aapt2 dump permissions` and `aapt2 dump xmltree --file AndroidManifest.xml` of the APK are read (the gate's permission check does the first, T00 M8 item 5); everything that libraries add is listed in Progress: the expected `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` of AndroidX core, the startup provider and the profile installer's receiver (whose `android.permission.DUMP` is a permission required of a caller, not one the app holds). Anything with `INTERNET`, storage or media is a stop: it would break PL-3.
- Theme and insets: `@style/Theme.PhotoBench` (T13) on the application, so the window background matches light and dark before Compose draws; `enableEdgeToEdge()` with the default system bar styles; every route inside `BenchScaffold` or with `WindowInsets.safeDrawing` padding; checked on API 29 and 36.
- `About` (from the home's help action, tagged `pb.about.root`), plain text from `strings.xml`: what the app does; **privacy**: the app has no network permission and cannot connect to the internet; it sees only the pictures you choose or share to it; originals are never changed; copies of the pictures you open are kept inside the app, not in your gallery and not backed up, until you leave the picture or for at most 7 days, so an interrupted session can be restored; every saved picture has its metadata removed (location, camera, dates, software, author, comments, thumbnails, XMP, IPTC, Content Credentials), and the colour profile is kept; **limits**: Ultra HDR is not kept: edited and cleaned Pixel photos are standard dynamic range, so they look the same in most apps but lose the extra brightness on HDR screens (`architecture.md` §1, the brief §6); HEIC pictures cannot be cleaned without re-encoding, so Remove metadata offers a JPEG copy; **open-source licences**: the libraries in the app (AndroidX, Jetpack Compose, Kotlin, kotlinx.coroutines and the AndroidX dependencies the release runtime classpath lists, read with `./gradlew :app:dependencies --configuration releaseRuntimeClasspath`), all under the Apache License 2.0, with its text from `res/raw/apache_license_2_0.txt` (the licence's own text; its source recorded in §10); the version name.
Proof: device cases `ThemeTest.followsTheSystemDarkSetting` and `LayoutTest.toolsBesideOnWideUnderOnNarrow`; screenshots of every route at phone portrait and landscape in light and dark, and the tablet in landscape and portrait (when the orchestrator has the tablet AVD up), opened and described.

**M6. What you see is what you save, metadata end to end, and the 50 MP pass.** Goal: ED-7's third case, OUT-4 on saved files through the real stripper, PF-1's scripted pass. Work: the cases of §6; nothing new in the app unless they find a defect.
Proof: `WysiwygTest`, `SavedFilesCarryNothingTest` and `LargePassTest` pass and each was seen to fail on its planted fault.

**M7. The release build.** Goal: a signed, minified release that runs. Work:
- **The keystore, once, outside the repository** (`docs/BRIEF.md` §7). A scratch Node script in `.tmp/T10/make-keystore.mjs` (never tracked) that: resolves the folder `.keystores/photo-bench/` under `os.homedir()`, creating it; **refuses if `keystore.properties` or the keystore file already exists** (it never overwrites a key); makes a password with `crypto.randomBytes(24).toString('base64url')`; writes `keystore.properties` with `storeFile=photo-bench-release.p12`, `storePassword`, `keyAlias=photo-bench`, `keyPassword` (the same value: PKCS12 keeps one password); runs the JDK's `keytool -genkeypair -keystore <folder>/photo-bench-release.p12 -storetype PKCS12 -alias photo-bench -keyalg RSA -keysize 4096 -validity 36500 -dname "CN=Photo Bench" -storepass:env PB_KS_PASS -keypass:env PB_KS_PASS` with the password only in the child's environment; then `keytool -list -v ... -storepass:env PB_KS_PASS` and prints only the line `SHA256:` of the certificate. Nothing prints the password, the folder's full path or the properties file's content; the script's output goes into Progress as "keystore created; certificate SHA-256 <fingerprint>". The key names in the properties file are the ones T00's build file reads (§11 A-1). The JDK is Android Studio's (`AGENTS.md` §1).
- `app/proguard-rules.pro`: start empty but for a comment; add a rule only when a release run shows it is needed, each with the reason (the app uses no reflection; the session codec is hand-written, T00 §4.2.8).
- Release runs: `./gradlew :app:assembleRelease` (signed: `apksigner verify --print-certs` shows the fingerprint above); with the properties file hidden from the build by T00's override (§11 A-1), it builds `app-release-unsigned.apk` and prints the one "release unsigned" line, which is the clear behaviour when neither is present. On the phone AVD: uninstall this app's debug build (`device.mjs uninstall`, this build's own package), install the release APK (`device.mjs install`), open it from the launcher, share a generated picture into it from the shell (the executor finds a working way to give the shell's `am start` a readable URI, for example a picture pushed under `/data/local/tmp/photobench-t10/`, copied into `Pictures/` by `device.mjs shell` and scanned, with `--grant-read-uri-permission`; records what worked), crop, add a line, save, and see the saved file appear (`content query` on MediaStore through `device.mjs shell`); screenshot each step. Then reinstall the debug build.
Proof: the signed release's verification line; the unsigned run's line; the release session's screenshots, opened and described; no crash in `logcat` for the package during it.

**M8. The smoke subset on the other emulators.** Goal: PL-1 on the tablet, PL-5 on Android 10. Work: the `@Smoke` cases of §6; the orchestrator brings up the tablet and the Android 10 AVDs (`emu.mjs` is theirs) and runs `node scripts/device-suite.mjs --avd tablet --smoke` and `--avd api29 --smoke`, or tells this task to. `architecture.md` §10 asks for the Android 10 pass when this task lands, not at the release.
Proof: both suites pass, with their `QUALIFY` lines (on Android 10, `ThemeTest` skips: per-app night mode needs API 31); screenshots of home, editor and join on the tablet in both orientations and on Android 10, opened and described.

**Defects found elsewhere.** A case that fails because of another module's code is not worked round here: no copy of its code, no cast, no local patch. The executor records it under Surprises as "Defect in Tnn: <one line>", with the failing case, what it expected and saw, the file and line in that module, and the smallest way to see it (a debug host scene or a single test); tells the orchestrator in its next report; and carries on with the milestones the defect does not block. The orchestrator reopens that plan (`in-progress`) and has its executor fix it; this task reruns the case afterwards. If the defect blocks every remaining milestone, this plan goes `blocked` with the reason in Progress.

## 6. Validation and acceptance

Commands (each Gradle call preceded in the same shell call by `export JAVA_HOME="C:/Program Files/Android/Android Studio/jbr"`):

- `node scripts/check-task.mjs T10` exits 0 (compile, `app` JVM tests, debug and androidTest builds).
- `node scripts/check-task.mjs T10 --device` exits 0 on the phone AVD; the app's device cases together under 4 minutes (starting value; §10 says what moves if the gate goes over).
- The two-phase case run as §11 A-2 provides (or by its scratch commands in M1 until then).
- `node scripts/deps-check.mjs` and `node scripts/gate.mjs` pass (the gate is the orchestrator's; this task runs it once at the end, with the orchestrator's leave).
- The release build's permission list (from the gate's check, or `aapt2 dump permissions` on the APK) holds no `android.permission.*`; `aapt2 dump xmltree --file AndroidManifest.xml` shows both share targets with `SEND` and `SEND_MULTIPLE` for `image/*`, the alias's label resolving to "Remove metadata", and `allowBackup` false.

**JVM unit tests** (outside the case count): `IntentRoutingTest` (MAIN, SEND with one, SEND_MULTIPLE with three in order, SEND_MULTIPLE with twelve, SEND with `ClipData` only, the alias with two, an intent with no stream: each gives the expected flow, URI list and message), `BackStackTest` (push, pop, end of a flow by origin, the guard's conditions, the encoded `screen` round trip), `SessionStateMappingTest` (a flow's state to `SessionState` and back, with the editor's tool and the saved index).

**Device cases** (phone AVD, in the gate unless marked; generated pictures from `testing` only, inserted as MediaStore rows with `MediaStoreFixtures.insert` and removed with `deleteOwned`; intents delivered by `startActivity` from the instrumentation to the installed app, with an explicit component so the system resolver is not shown; screens read with a Compose test rule attached to the started activity, `captureToImage`, UI Automator by resource id, and `SavedFiles`/`CleanCheck` on saved bytes). At most three per commitment across all plans; this task's count is given. Each was seen to fail once on its planted fault.

| Case | Commitment (count) | Does and reads | Planted fault |
|---|---|---|---|
| `PickerTest.pickOneOpensEditorWithThatPicture` (`@Smoke`) | IN-1 (1 of 1) | Espresso-Intents stubs the picker's intent (`MediaStore.ACTION_PICK_IMAGES`, the Play services backport's action or `ACTION_OPEN_DOCUMENT`, whichever the contract sends on this device) with a red-cornered test card's URI; tap `pb.home.openOne`: the editor root appears; the viewport's capture has the card's red corner colour and is not blank; a second run with a green card gives a different capture | The result handler opens the editor on the first picture of the session instead of the returned one |
| `PickerTest.pickSeveralOpensJoinInOrder` | IN-2 (1 of 1) | The stub returns three colour cards as `ClipData` in the order blue, red, green; tap `pb.home.openSeveral`: the join screen's capture has blue, red, green at the three cells' centres, left to right | The URIs are sorted by name before opening |
| `ShareTest.sendOneOpensEditor` (`@Smoke`) | IN-3 (1 of 3) | `ACTION_SEND` of one card to `MainActivity`: the editor, the card's colours in the viewport; back finishes the activity (origin share) | `SEND` is routed to the join flow |
| `ShareTest.sendMultipleOpensJoinInOrderReceived` (`@Smoke`) | IN-3 (2 of 3) | `ACTION_SEND_MULTIPLE` of four cards in an order unlike their names' order: the join's cells in that order (colour probes) | The list is reversed |
| `ShareTest.aliasOpensCleanFlow` (`@Smoke`) | IN-3 (3 of 3) | `ACTION_SEND_MULTIPLE` of two JPEGs with `Fixtures.withMeta(FULL)` to `RemoveMetadataAlias`: the clean screen with each picture's report (the word for location visible), no editor on the stack (back finishes) | The alias check compares the wrong class name, so the editor opens |
| `ShareTest.unsupportedTypeShowsMessage` (`@Smoke`) | IN-4 (3 of 3, with T04's two) | `ACTION_SEND` of a GIF made in the test: `pb.message` names the file and "JPEG, PNG, WebP and HEIC"; no editor opens | `Unsupported` handled as `Failed`, so the message lacks the supported types |
| `JoinToEditorTest.cropAndMarkOnAJoinExportAsExpected` (`@Smoke`) | JN-5 (1 of 1) | Share three colour cards; the default row; Next; in the editor the 1:1 preset (`pb.geometry.preset.1x1`) and a markup line drawn by a drag (`pb.markup.kind.line`); Save as PNG through the sheet; the saved file: square, size as the document says, the middle card's colour at the centre, the line's colour along the drawn path mapped to output px, `CleanCheck.assertClean` | `onNext` passes the first cell's `SourceRef.File` instead of the join |
| `WysiwygTest.screenAgreesWithTheSavedFile` | ED-7 (3 of 3, with T05's and T06's) | A 4000 x 3000 neutral picture shared in; through the UI: +5.0 degrees with the nudges, the 4:3 preset, then one mark of each kind in distinct colours (text in a box, arrow, line, freehand); the tool closed; capture the viewport and cut the picture's rectangle; save as PNG; reduce both to the same size: mean absolute difference under 12 of 255 per channel, and each mark colour's centroid agrees within 1% of the width | The app builds the export side's `Imaging` with `NoMarksPainter` (the screen shows marks, the file does not) |
| `SavedFilesCarryNothingTest.editorSaveAndCleanCopyCarryNothing` (`@Smoke`) | OUT-4 (2 of 3, with T04's phone case) | A JPEG with `Fixtures.withMeta(FULL, contentCredentials, gainMapMetadata)` and a trailing image, shared in; saved unedited from the editor as JPEG: `CleanCheck.assertClean(expectIcc = true)`; the same file shared to the alias and cleaned: its copy passes `CleanCheck.assertClean`, its scan equals the source's (`ContainerWalker.jpegScan`), the source row's hash unchanged; on Android 10 the same (pending rows on API 29) | The app binds `PassThroughStripper` instead of T02's stripper |
| `SavedFilesCarryNothingTest.realPhotosThroughTheAppCarryNothing` (`@PhoneOnly`) | OUT-4 (3 of 3) | With `TestPhotos.available`: each photo copied to the cache, opened through the app's own `Services` (the real stripper), exported unedited and with a crop and a mark, the bytes checked with `CleanCheck.assertClean(expectIcc = true)` and decoded without a gain map; nothing written to MediaStore; lines name the photo by `TestPhotos.describe` only. Without photos it skips | (Dry run on the emulator with generated pictures pushed to a `photoDir`) the stripper binding of the case above |
| `LayoutTest.toolsBesideOnWideUnderOnNarrow` (`@Smoke`) | PL-1 (2 of 3, with T05's one) | Home, editor, join, the save sheet and clean, in portrait and in landscape (`UiDevice.setOrientationNatural/Left`, restored in `@After`): the tools' bounds (`BenchTags.TOOLS`) are under the picture's (`BenchTags.PICTURE`) in phone portrait and beside it in phone landscape and on the tablet in landscape; each capture shows the picture (not blank) | The app passes a fixed portrait window size to the scaffold |
| `ThemeTest.followsTheSystemDarkSetting` (`@Smoke`, skips below API 31) | PL-2 (1 of 1) | `UiModeManager.setApplicationNightMode(MODE_NIGHT_YES)`, then `NO`, restored to `AUTO` in `@After`: the home's background pixel (away from any control) is dark (luma under 0.2) and then light (over 0.8), matching `BenchDarkColors`/`BenchLightColors` within 4 of 255 | The theme is called with `darkTheme = false` |
| `RestoreTest.recreateKeepsEditorJoinAndSheet` (`@Smoke`) | PL-4 (1 of 2) | Share two cards; in the join a gap change and a trim; Next; in the editor a turn and a line, then one undo; open the save sheet; `ActivityScenario.recreate()`: the editor shows the same document (codec text equal), undo and redo both enabled with the same depths, the same tool, the sheet still open; back to the join: its history equal; an export after recreate equals one before (pixel for pixel, PNG) | `onCreate` reads the launch intent even when a saved state exists (a fresh editor from the shared URI) |
| `RestoreTest.processDeathRestoresTheSession` (two phases, §11 A-2) | PL-4 (2 of 2) | Phase 1: as above up to the undo, the session's `SessionState` written by the test to its own files as the expectation, Home pressed. Between: `am kill`. Phase 2: the task brought back with the launcher intent; the editor shows the expected document, history and tool; the sheet is closed; back gives the join with its history; an export equals phase 1's | The session id is kept in a plain `AppViewModel` field instead of the `SavedStateHandle` (the app comes back to Home) |
| `LargePassTest.fiftyMegapixelThroughTheApp` | PF-1 (3 of 3, with T04's two) | `Fixtures.large(FIFTY_MP)` shared in: the editor shows it; a right turn, the 4:3 preset and an arrow drag; Save as JPEG 92: the saved size equals the document's; Save again with a 2 MB target: at most 2,000,000 bytes; back; nine copies of the large picture shared as `SEND_MULTIPLE`; the 3x3 grid; Next; Save: the size is under the cap (`Limits.fitUnderCap`); the large picture shared to the alias: its `_clean` copy exists. No out-of-memory error at any step; the app's native heap peak (sampled every 5 ms in the instrumentation process, which is the app's) printed with `TestReport.metric` and under 900 MB above the baseline (starting value) | The join's export decodes every cell before drawing any (a peak far past the bound, or an OOM) |

**Smoke subset** (`@Smoke`, run by `device-suite.mjs --avd tablet --smoke` and `--avd api29 --smoke`): the cases marked above, which together give PL-5's end-to-end pass on Android 10 (open by share, edit, save, clean) and PL-1 on the tablet; with T04's two `@Smoke` cases.

**Not a case here:** PF-3 (T05's `Pf3EditorBench`, T06's `Pf3FreehandBench`, run by `device-suite.mjs --phone`; §10). OUT-6 (T08's case). The share sheet's look in other apps (inspection, operator's checklist).

**What must be seen** (screenshots through `node scripts/device.mjs shot`, opened and described in Progress): every route at phone portrait and landscape, light and dark; the tablet in both orientations; Android 10; the resolver with both targets (M1); the guard dialog; the restore message; the help screen; the release build's session (M7).

**Human checks:** the share sheet from Google Photos on the phone, one and several, and "Remove metadata" from it (the operator's checklist, `docs/BRIEF.md` §7); whether the two targets are easy to tell apart in the share sheet (the icons); whether the help screen's privacy and Ultra HDR lines read plainly; the real tablet (a named gap unless connected); how back and the guard feel; the release build on the phone (the operator).

## 7. Idempotence and recovery

- Every case is re-runnable: rows inserted and saved by the test package are removed in `@After` (`MediaStoreFixtures.deleteOwned`), flows end and their sessions are deleted, orientation and night mode are restored in `@After`.
- The two-phase case leaves the app killed and its task in recents; phase 2 ends the flow, which deletes the session.
- The keystore script refuses to overwrite: running it twice changes nothing. If the folder must be made again, that is the operator's decision (an update could no longer be installed over a build signed with the old key).
- After M7's release session, the debug build is reinstalled; nothing else on the emulator changes.
- Never `connectedAndroidTest` or `connectedCheck`; never a bare `adb`. Scratch in `.tmp/T10/`.
- A half-done change in `app/src` affects only `app`; `node scripts/check-task.mjs T10` is the way back to green.

## 8. Progress

- [ ] M1 The share targets and the restore mechanics, proved first
- [ ] M2 Wiring: the application, services, flows and the home screen
- [ ] M3 Share intents, navigation, back and the guard
- [ ] M4 State across rotation and process death
- [ ] M5 Manifest, privacy, theme, edge-to-edge, help
- [ ] M6 What you see is what you save, metadata end to end, and the 50 MP pass
- [ ] M7 The release build
- [ ] M8 The smoke subset on the other emulators

Failed repairs: none

## 9. Surprises and discoveries

None yet.

## 10. Decision log

All numbers are starting values the executor may move with an entry here.

- 2026-12-17. Launch mode `standard`, one session per flow. Why: a share from another app opens on top of that app and back returns to it, as a share target should; a flow already open in the app's own task stays untouched in its own session. M1's proof 4 confirms or changes this; if a share reaches an open instance, `onNewIntent` asks before replacing unsaved work.
- 2026-12-17. The alias tells the activity which target was chosen by `intent.component.className`; the fallback is a second activity. Why: D-13, proved first (M1).
- 2026-12-17. Navigation hand-written (D-12) with an entry per route that owns its `ViewModelStore` and `SavedStateRegistry`. Why: T09's `CleanViewModel` takes a `SavedStateHandle`, and popping a route must free its ViewModels (previews are megabytes); the activity's single store can do neither.
- 2026-12-17. The app writes the session from the features' state flows (T05's `snapshot`, T07's `history`), latest value wins. Why: one writer; the features do not know sessions (T05 §3). T00's KDoc of `EditorToolHost.commit` says "write the session": that is met through this path, reported to the orchestrator.
- 2026-12-17. After process death the save sheet is closed; after rotation it stays open. Why: PL-4 does not restore a running save; a sheet without its estimate would be a half-state.
- 2026-12-17. Back from an editor opened from a join returns to the join; a later Next starts a fresh editor. Why: marks are placed on the join's canvas pixels, which change with the join; carrying them over could misplace them. The guard asks before edits are dropped.
- 2026-12-17. The clean flow from the home picks at most nine pictures, through the contract's `maxItems`. Why: T00 §4.4.8 caps `maxItems` at `JOIN_MAX_PICTURES`; OUT-5 sets no number. Request A-5 lifts it; until then nine.
- 2026-12-17. No PF-3 case in the app. Why: the budget's three cases for PF-3 are T05's two and T06's one, measured in their debug hosts on the same editor code and painter; a fourth would break the budget. If the orchestrator wants the app's own chrome counted, one of those three moves here (T06 §10 offers it).
- 2026-12-17. The 50 MP pass is in the gate. If the gate passes ten minutes, it moves to the release checks (run by `device-suite.mjs --avd phone` as a named check) and the gate keeps T04's 50 MP case; logged when it happens.
- 2026-12-17. Keystore: PKCS12, RSA 4096, validity 36,500 days, `CN=Photo Bench` and nothing else in the name, one random password for store and key. Why: an update must install over v1.0.0 for as long as the app is used (`docs/BRIEF.md` §7); no personal detail in a certificate that is inside every APK.
- 2026-12-17. The Apache License 2.0 text in the help screen comes from a copy shipped inside one of the dependencies in the Gradle cache (a `META-INF` licence file) if one carries the full text, else from apache.org; the source is recorded here when done. Why: the APK is handed on, and Apache-2.0 asks that a copy of the licence go with it.
- 2026-12-17. Device cases for the app under 4 minutes on the phone AVD.

## 11. Contract change requests

State: proposed, to be folded into T00 before it runs (A-1, A-2, A-4, A-5) or decided by the orchestrator (A-3).

- **A-1. `app/build.gradle.kts` (T00 M8 item 1): the key names and an override.** The properties file holds `storeFile` (a file name relative to the properties file's folder), `storePassword`, `keyAlias`, `keyPassword`; the environment form is T00's four `PHOTO_BENCH_*` variables. A Gradle property `-Ppb.keystoreProperties=<path>` replaces the default location (pointing it at a missing file proves the unsigned path without moving the operator's keystore). The release type also sets `dependenciesInfo { includeInApk = false }` (no Play upload, so no dependency block in the signature). Why: M7 writes the file the build reads; the two must agree on names; the unsigned behaviour must be testable.
- **A-2. `scripts`: two-phase device cases.** `device.mjs instrument ... --no-restart` passes `--no-restart` to `am instrument`; `check-task.mjs --device` and the gate run a class annotated `@TwoPhase` (a new annotation in `testing`) apart from the others: `#phase1` with `--no-restart`, then `input keyevent HOME` and `am kill <target package>`, then `#phase2` with `--no-restart`, reporting the pair as one case. Why: PL-4's process-death check, which `am instrument`'s own force-stop would otherwise wipe out `[M]`. M1 proves the flag on the phone AVD first.
- **A-3. If A-2 fails in M1 (orchestrator's decision):** a self-instrumenting test module `e2e` (`com.android.test` plugin, `targetProjectPath = ":app"`, UI Automator only), owned by this plan as `e2e/src/**`, whose test process is not the app's and can kill the app between two steps. It also allows a later PF-3 run on a release-like build.
- **A-4. The gate: the manifest check.** Beside the permission check (T00 M8 item 5), the release APK's `aapt2 dump xmltree --file AndroidManifest.xml` and `dump resources`: two exported components of this package with `SEND` and `SEND_MULTIPLE` filters for `image/*`, one labelled "Photo Bench" and one "Remove metadata"; `allowBackup` false. Why: IN-3's "the built APK's manifest lists both targets with their labels" (`architecture.md` §6) and D-22 belong in the gate; T12's release check calls the same code on the release file.
- **A-5. `contracts` `PicturePicker.rememberLauncher` (T00 §4.4.8) and T13's `SystemPicturePicker`:** allow `maxItems` above `JOIN_MAX_PICTURES` (up to the system's `MediaStore.getPickImagesMaxLimit()`; on the `ACTION_OPEN_DOCUMENT` fallback, unlimited) for the clean flow. Why: OUT-5 cleans "one picture or several" with no limit of nine.
- **Noted for T02 and T00, not a request:** T00 §4.2.6 defines `MetadataStripper.strip(ByteArray, policy)` and `MetadataInspector.inspect(ByteArray)`; T02 §4 publishes `Meta.strip(ByteSource, OutputStream, mode)` and `Meta.report`. This task adapts whichever exists; T04's request C-1 asks for the streaming form in the contract.

## 12. Outcomes and retrospective

Not started.
