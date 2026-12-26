# AGENTS.md: how to work on Photo Bench

Photo Bench is a personal Android image editor (Kotlin, Jetpack Compose, AndroidX only):
open pictures, edit or join them, save copies with no metadata, share them. The design
lives in `architecture.md` and is not repeated here. Before a first change read its §1
(what is promised), §3 (the ideas and the module rules) and §4 (the contracts), then the
row of §8 for your task. The brief the operator wrote is `docs/BRIEF.md`.

Evidence tags: `[O]` observed in this build on this machine; `[W]` from a source listed
at the end; `[I]` inferred, not tested; `[M]` from memory.

## 1. Start here

### Commands

Every Gradle command needs the JDK named first, in the same shell call (the session's
shells do not have `JAVA_HOME`) `[O]`:

```
export JAVA_HOME="C:/Program Files/Android/Android Studio/jbr"     # OpenJDK 21.0.9
./gradlew :app:assembleDebug                                        # works today on the empty app  [O]
./gradlew buildEnvironment                                          # what the plugins resolved to  [O]
node scripts/plans-check.mjs --unowned                              # every plan parses; every file has one owner  [O]
```

`adb` and the emulator are not on this session's `PATH`. Go through the scripts below
once T00 has built them; until then the full paths are
`$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe` and
`$LOCALAPPDATA/Android/Sdk/emulator/emulator.exe` `[O]`.

Built by T00 and run by the orchestrator on 2026-12-17 `[O]` (the scripts find the JDK
and the SDK themselves and talk to one device by role, never by serial):

```
node scripts/check-task.mjs T05               # your module only: plans, deps-check, one isolated Gradle run in
                                              #   .tmp/T05/b, JVM tests; prints CHECK PASS or CHECK FAIL
node scripts/check-task.mjs T05 --device [--class pkg.Class[#method]] [--on phone]
                                              # plus your module's device tests on the shared emulator (takes the
                                              #   lease, then releases it); @PhoneSuite classes are left out
node scripts/check-task.mjs T05 --device --phone-suite-dry-run [--arg key=value]   # only the @PhoneSuite classes, on the emulator
node scripts/deps-check.mjs                   # the module dependency rules of architecture.md §3.2
node --test "scripts/test/*.test.mjs"         # the scripts' own tests (Node 24 rejects the bare folder form)
node scripts/device.mjs list                  # the devices by role: phone, tablet, api29 (emulators), real-phone
node scripts/device.mjs host T05 --on phone [--extra pb.scene=x --extra pb.orientation=landscape] [--no-build]
                                              # build your test APK, install it, start <testpkg>/<namespace>.DebugHostActivity
node scripts/device.mjs shot --on phone --task T05 --out .tmp/T05/x.png      # a screenshot to look at (under .tmp/)
node scripts/device.mjs input --on phone --task T05 tap X Y | swipe X1 Y1 X2 Y2 MS | longpress X Y MS | path "x,y,t;x,y,t"
node scripts/device.mjs release T05           # give the emulator's lease back when you stop using it
node scripts/emu.mjs up|down|status phone|tablet|api29      # the orchestrator's, not a task's
./gradlew :core:model:test --tests "*.GeometryTest"          # one JVM test class (JAVA_HOME as above)
```

- **The lease.** Every `device.mjs` command that drives or installs takes the emulator for its
  `--task` and holds it for 10 minutes after that task's last command; another task waits
  (up to 20 minutes), printing who holds it. Always pass your own task id, use one id for a
  whole sequence (host, input, shot), and run `device.mjs release <id>` as soon as you are
  done looking, or your siblings wait on you.
- The orchestrator's: `node scripts/gate.mjs [--no-device]` (the gate: plans-check, deps-check
  and the scripts' tests, every JVM test, debug and release builds, the API lint, the release
  manifest check, the device suite on the phone emulator; 2 min 05 s on the empty tree) and
  `node scripts/device-suite.mjs --avd tablet --smoke | --avd api29 --smoke | --phone` (the
  release checks). Both compile every module, so they fail while a sibling is mid-write: they
  are run between waves, never by a task.
- In Git Bash, set `MSYS_NO_PATHCONV=1` before a command that names a device path
  (`/data/local/tmp/...`, `/sdcard/...`), for the Node scripts too: Git Bash rewrites such
  arguments into Windows paths before Node sees them.

### Who edits this file

The orchestrator. An agent that learns something the next agent needs writes it under
Surprises in its plan and says so in its report; the orchestrator carries it here.

### Source of truth, highest first

1. The operator's instruction in the session.
2. `architecture.md` for the design; the contract files in `core/model` and `contracts`
   for interfaces. If the two disagree, stop and report it.
3. The installed libraries' own source and behaviour at the pinned versions, over any
   snippet from memory or the web.
4. This file.
5. Your plan.

### Never

- Write a path your plan does not own (its frontmatter `owns`). Report a defect elsewhere.
- Write code for a task that has no plan.
- Change a `build.gradle.kts`, the version catalog, `settings.gradle.kts`, `core/model`,
  `contracts`, `testing` or `scripts` from any task but T00, or `ui/common` and
  `testing-ui` from any task but T13. After those tasks a change there is a contract
  change request in your plan.
- Add a library. The app ships AndroidX, Compose and Kotlin's own libraries only
  (`architecture.md` §7, A5): a need for anything else is the operator's decision.
- Run a git command that writes (`add`, `commit`, `stash`, `reset`, `restore`,
  `checkout`, `clean`). The orchestrator commits.
- Run `adb` without `-s`, or against a device that `scripts/device.mjs list` does not
  name. An old Pixel XL is sometimes plugged into this PC: it is off limits. On the
  operator's Pixel 9 Pro XL: install only this build's packages, never uninstall or change
  another app, never change a setting.
- Write a device serial, this machine's name, the account name or a home-folder path into
  a tracked file. If a check must look for one, describe it in words and report the file
  and line of a hit, never the text.
- Touch the operator's test photos except through `scripts/device-suite.mjs --phone`.
  They never enter this folder (not even `.tmp/`), a tracked file, a screenshot kept in
  the tree, or a report; logs name them by file name and pixel size only and never print
  an EXIF value. Do not open them, or a screenshot that shows them, with an image viewer
  or the Read tool.
- Add the `INTERNET` permission, a storage permission, or any code path that opens a
  network connection.
- Leave an emulator or a test run going, or run `./gradlew --stop`: it kills every
  Gradle daemon, your siblings' included. The isolated daemons end by themselves when
  idle; only the orchestrator stops daemons, between waves.

### This machine

- Windows 10, PowerShell 5.1 and Git Bash. In the Bash tool use forward slashes. Heredocs
  mangle backslashes and quotes here: write scripts and source files with the Write tool,
  then run them.
- `core.autocrlf=true` machine-wide; `.gitattributes` pins LF (CRLF for `*.bat`) and marks
  pictures, `*.jar` and `*.apk` binary.
- `local.properties` (ignored) holds `sdk.dir`. It contains a home path: never copy it
  into a tracked file.
- SDK: platforms android-34 and android-36.1, build-tools 34.0.0, 36.0.0 and 36.1.0,
  system images android-36.1 (`google_apis_playstore`) and android-29 (`google_apis`),
  command-line tools 24.0 `[O]`. `sdkmanager` prints that it is deprecated in favour of
  the `android` CLI beside it; that CLI sends usage metrics unless called with
  `--no-metrics`: always pass it `[O]`.
- Emulators: `Medium_Phone_API_36.1` (1080x2400, 2 GB; role `phone`), three more of the
  same (`PB_Phone2_API_36.1` to `PB_Phone4_API_36.1`; roles `phone2` to `phone4`),
  `PB_Tablet_API_36.1` (Pixel Tablet, 2560x1600; `tablet`), `PB_Phone_API_29` (Android 10;
  `api29`) `[O]`. Your brief says which role is yours.
- Scratch goes in `.tmp/<task id>/` (ignored).

## 2. How this run is governed

Version 1.0.0 was released on 2026-12-18 and the autonomous run that built it has ended:
from here on, commit and push only when the operator asks, and read "the orchestrator"
below as whoever the operator has put in charge of a change. **Version 1.1** (DC-01,
`architecture.md` §11) was built the same way, at the operator's request of 2026-12-18,
and released as 1.1.0 the same day; that request ended with that release. **Version 1.2**
(DC-02, `architecture.md` §12) was built the same way, at the operator's request of
the afternoon of 2026-12-18, and released as 1.2.0 the same evening; that request ended
with that release. **Version 1.3** (DC-04, `architecture.md` §13) was built the same way, at
the operator's request of the evening of 2026-12-18, and released as 1.3.0 early on 2026-12-19; that request
ended with that release, and commits and pushes are again made only when the operator asks. **Version 1.3.1** (the join's
top bar regrouped, `plans/T07-join-screen.md` M15) was released and pushed at the operator's word the same morning, and **1.3.2** (dismissible notes on
Remove metadata, T09; the cut's X and checkmark on the picture's edge with 1.3's strips removed, T07 M16) after it, then **1.3.3**
(a "Clean this picture" box per picture on Remove metadata, empty ones unticked, T09), and **1.3.4** (the help
screen's "Made by" section and MIT License, T10) when the repository went public under the MIT License (DC-05). **Version 1.4**
(DC-06, `architecture.md` §14, the gallery) was built the same way at the operator's approval of design 5 the same day and
released as 1.4.0; that request ended with that release; **1.4.1** (pinch to change the gallery's columns, T14) and
**1.4.2** (a grid over the picture in the editor, T05), **1.4.3** (the join's cut buttons and gap steps, T07) and
**1.5.0** (an optional Pastel colour style beside the neutral one, T13, chosen on the home screen, T10; D-40) followed
at the operator's word. **Version 1.6** (DC-07, `architecture.md` §15, the blur tool) is a go-claude-go run
started by the operator on 2026-12-23: once design 6 is approved the orchestrator commits each finished unit,
nothing is pushed until the operator has tried the candidate (A12), and that request ends with the 1.6.0
release. On that run the main session only orchestrates: every executor is a subagent. What follows is how the
build was governed; its rules about what is agreed still hold.

This build was run autonomously by an orchestrator under the `go-claude-go` skill. The
rows under "What is agreed" in `architecture.md` (§7) change only with the operator's
approval. An agent that finds one of them has to change records the evidence in its plan,
sets the plan `blocked`, and reports to the orchestrator first thing; it does not decide
it. Everything else (how a part is built, the numbers in §5, approaches) is decided by
the agent and logged in its plan's Decision log. The requirements in §1 are commitments:
a number in §5 may move, a commitment may not be weakened. The run's record is
`docs/RUN_LOG.md`, written only by the orchestrator.

## 3. The stack as observed here

### Gradle and the Android plugin

- AGP 9.1.1 on Gradle 9.3.1. Kotlin is built into AGP 9: there is **no**
  `org.jetbrains.kotlin.android` plugin to apply. A Compose module applies
  `org.jetbrains.kotlin.plugin.compose` (which also raises Kotlin from AGP's 2.2.10 to
  2.3.21); a pure module applies `org.jetbrains.kotlin.jvm` `[O]`.
- `compileSdk` for a minor platform is written
  `compileSdk { version = release(36) { minorApiLevel = 1 } }` `[O]`.
- **Do not raise a library version.** Compose 1.12 and later, core 1.19 and later and
  lifecycle 2.11 and later refuse to compile against platform 36.1 ("requires ... version
  37 or later"). The catalog holds the newest versions that accept it: Compose BOM
  2026.06.01 (Compose 1.11.4, Material 3 1.4.0), core-ktx 1.18.0, lifecycle 2.10.0,
  activity-compose 1.13.0, material3-adaptive 1.2.0 `[O]`.
- A first `assembleDebug` made AGP download build-tools 36.0.0 by itself `[O]`.

### Stale advice

| Advice you may remember | Reality at the pinned versions |
|---|---|
| Apply `kotlin-android` (`org.jetbrains.kotlin.android`) | Not with AGP 9: Kotlin support is built in `[O]` |
| `composeOptions { kotlinCompilerExtensionVersion = ... }` | Gone since Kotlin 2.0: the Compose compiler is the `kotlin.plugin.compose` Gradle plugin `[M]` |
| `compileSdk = 36` | Platform 36.1 needs the `release(36) { minorApiLevel = 1 }` form `[O]` |
| `kotlinOptions { jvmTarget = "17" }` | `kotlin { compilerOptions { jvmTarget = JvmTarget.JVM_17 } }` `[M]` |
| Request `READ_MEDIA_IMAGES` or `WRITE_EXTERNAL_STORAGE` | Neither is needed or allowed here: the Photo Picker and MediaStore inserts into `Pictures/` need no permission from API 29 `[M]` |

### Devices and adb `[O]` (the prototype, 2026-12-17)

- **Never run `connectedAndroidTest` or `connectedCheck`.** They install on and run on
  every attached device, which can include the off-limits Pixel XL. Build the APKs
  (`assembleDebug`, `assembleDebugAndroidTest`), then install and run on one named target
  with `adb -s` and `am instrument`; the scripts do this.
- In Git Bash, `adb` arguments that look like absolute paths (`/data/local/tmp/x`,
  `/sdcard/...`) are rewritten into Windows paths unless `MSYS_NO_PATHCONV=1` is set: a
  push then fails with `secure_mkdirs() failed`. The Node scripts are not affected
  (they spawn `adb` directly); a hand-typed command is.
- On API 36 `am instrument --no-restart` throws a NullPointerException in the system
  whenever the target's process is not running, and a plain `am instrument` force-stops the
  package first: an instrumented test cannot carry saved state across a process kill.
  `device.mjs two-phase` proves the order of its steps, not a surviving state `[O: T00]`.
- A test APK with no `src/androidTest` has no runner and crashes: the scripts skip such
  modules with a `QUALIFY` line `[O: T00]`.
- Library test APKs target API 36, so a debug host draws edge to edge; the host's Recreate
  button covers the top-end corner of its content `[O: T00]`.
- App-level lint with `checkDependencies` does not look into the Kotlin JVM modules: the
  gate lints `core/*` through a small separate build (`scripts/lib/lint-core.mjs`), which
  caught a planted `removeFirst()` (API 35) `[O: T00]`.
- The tablet emulator's first boot took 89 s, the Android 10 one 28 s `[O: T00]`.
- The phone emulator takes about 75 s from a cold start to `sys.boot_completed`. After
  `adb emu kill` two `emulator.exe -kill` helpers linger for about 20 s and exit.
- `am instrument -w -r -e class <pkg>.<Class>#<method> <testpkg>/androidx.test.runner.AndroidJUnitRunner`
  runs one method; `-e <key> <value>` passes an argument the test reads from
  `InstrumentationRegistry.getArguments()`.
- On the API 36.1 emulator `Build.VERSION.SDK_INT` is 36 and the release string is "16".
  The phone is Android 17 (SDK 37), above `compileSdk`; nothing misbehaved.

### Bitmaps, memory and encoding `[O]` (the prototype; figures in `architecture.md` §2.2)

- Bitmap pixels are native memory: about 190 MB for each 50 MP bitmap. The Java heap
  limit and `largeHeap` do not matter; do not set `largeHeap`.
- **A decoded Pixel photo carries a gain map** (`bitmap.hasGainmap()`, API 34 and up),
  and `Bitmap.compress` then writes an Ultra HDR file with the platform's own EXIF and
  XMP. Call `setGainmap(null)` right after every decode (guarded by API level); drawing
  into a fresh bitmap also drops it. Sampled decodes decode a gain map too.
- `Bitmap.compress(JPEG)` always writes JFIF and an ICC profile and nothing of the
  source's metadata. PNG gets `iCCP` or `sRGB`.
- A bitmap that a `Canvas` drew into is not freed by `recycle()` until a garbage
  collection: call `canvas.setBitmap(null)` when done, before the next large allocation.
- The operator's photos decode as sRGB, not Display P3. `BitmapFactory` does not apply
  EXIF orientation `[M]`: the app reads it and turns the picture itself.
- A 50 MP JPEG encode takes 0.33 to 0.85 s on the phone; PNG takes 13 to 17 s. Building
  an 8160x6120 test picture pixel by pixel takes about 13 s on the emulator (1 s on the
  phone): make it once in a run and keep it on the device.
- `inSampleSize` decodes of a 50 MP JPEG: 140 ms at 2, 105 ms at 4, 85 ms at 8 (phone).

### What the first wave learned `[O]` (2026-12-17)

- `RectD` and `Geometry` are data classes whose `equals` tells -0.0 from +0.0.
  `ceil(-1e-7)` is -0.0 and made `Geometry.isIdentity` (so `EditDoc.isUnedited`) false
  until T01 wrote +0.0 from its clamps: take care with `ceil` and negation `[O: T01]`.
- The pure modules compile against JDK 21 and run on Android 10. No `java.awt`,
  `javax.imageio`, `java.nio.file`, `List.removeFirst/getFirst/removeLast` or
  `Math.clamp` in a `core/*` main source set; the gate's lint catches them, and
  `scripts/lib/lint-core.mjs` takes a `srcRoot` if you want to lint a copy `[O: T01]`.
- The JPEG encoder keeps its own copy of the picture (about 0.73 x the output's bytes): a
  capped export peaks near 1.75 x the output plus one cell. Measured inside the real export
  on the emulator: a 50 MP JPEG with a turn and a crop, 332 MB peak and 1.4 s; a 3x3 join
  at the cap, 428 MB; a PNG export keeps the Java heap under 6 MB `[O: T04]`.
- A HEIC can be made on the emulator: `findEncoderForFormat` returns null, but the codec
  `c2.android.hevc.encoder` named outright works with `MediaMuxer`'s HEIF output `[O: T04]`.
- PNG and WebP sampled decodes skip pixels; the export decodes them whole and halves in
  steps. A PNG or WebP over 100 MP is sampled by the decoder: a known limit `[O: T04]`.
- `MediaStore` queries do not return pending rows unless asked to (API 30 and up): a "no
  row left behind" check must ask for them `[O: T04]`.
- In Compose 1.11.4 a pointer the system takes (the back gesture on an edge drag) arrives
  as a synthetic release at the last position, not as a cancel:
  `PointerInputChange.isSyntheticCancel()` in `ui/common` tells them apart, and
  `toolPointerInput` already does. The left and right screen edges belong to the back
  gesture: put `Modifier.systemGestureExclusion` over handles near them `[O: T13]`.
- `input motionevent` paths are slow (200 points take about 16 s). A screenshot taken
  the moment Compose is idle can predate the frame: wait about 500 ms `[O: T13]`.
- A join layout's rows depend on the grid mode (tight mode spreads pictures evenly over
  the rows): read rows and slots from `JoinLayout`, never `index / cols` `[O: T03]`.
- `check-task` skips the device run when a JVM test fails `[O: T04]`.
- `Fixtures.heic()` in `testing` returns a real HEIC where the device can make one (the
  emulators can), with no EXIF, XMP or rotation in it: nothing here writes metadata into
  HEIF, so a HEIC's metadata report cannot be device-tested `[O: T00]`.
- With four emulators running, one showed a "System UI isn't responding" dialog once;
  tests passed under it but screenshots and UI dumps showed it. If a screenshot shows a
  system dialog, dismiss it (tap Wait) and take it again `[O: T00]`.
- Checks that drive the installed app from outside (a process kill, a relaunch) are Node
  scripts in `checks/`, run by the gate after the device suite; `scripts/lib/README.md`
  says how they are called and what they may import `[O: T00]`.
- Executors' `check-task` runs took 5 to 75 s; the whole gate 3 min 01 s with the
  emulator running (304 JVM tests, 16 device cases) `[O]`.

### What the second wave learned `[O]` (2026-12-17)

- **Telling a system cancel from a release.** Compose 1.11.4 delivers a pointer the system
  takes as a synthetic release built without a platform event
  (`PointerEvent.motionEvent` is null), consumed on arrival, at the previous time and
  position; every real event carries its `MotionEvent` until the dispatch returns (read
  from the pinned AAR's bytecode and seen on the emulator). Use
  `change.isSyntheticCancel(event)` from `ui/common`, inside the dispatch and before
  consuming; `toolPointerInput` does. The first version went by time and position alone
  and swallowed `input tap` (down and up in one millisecond); since the follow-up a
  scripted tap reaches a tool as a tap. A Compose upgrade must re-check both facts
  `[O: T13]`.
- A claimed drag now delivers the lift position before it ends: touch resampling can make
  the last reported move overshoot a fast lift by a few pixels `[O: T05, T13]`.
- The system lets a window exclude at most 200 dp per side from the back gesture. Cover
  each handle's whole edge strip, kept within 180 dp, not small boxes at the handle points;
  an edge stroke outside the excluded band still triggers back `[O: T05, T06]`.
- Reading the shown document in composition, or moving exclusion rectangles every frame,
  made a crop drag slow (median 85 ms a frame on the emulator, 31 ms after the fix): read
  it in the draw phase `[O: T05]`.
- An activity with text fields needs `android:windowSoftInputMode="adjustResize"`, or the
  keyboard pans the whole window and pushes the top bar and picture off screen `[O: T05]`.
- `--` inside an XML comment in a manifest fails the build with an opaque
  "property 'functionalTest'" error `[O: T05]`.
- Under `createEmptyComposeRule` a host's `LaunchedEffect` advances only when the test
  calls `rule.waitForIdle()`; `advanceUntilIdle()` does not run `backgroundScope` work;
  `Fixtures.large12MpJpeg()` hangs when called on a host's main thread `[O: T07, T08]`.
- `MediaStoreSaver` returns URIs on the volume `external_primary`, `MediaStoreFixtures`
  on `external`: one row, two unequal Uris. Compare row ids `[O: T08]`.
- `BenchScaffold`'s controls slot scrolls with unbounded height: a panel with a pinned
  footer (the save panel) must be given a bounded height by its host `[O: T08]`.
- When the controls change height the viewport keeps its centre, so the picture shifts by
  half the change in portrait; keep a tool's controls one height across its states where
  you can `[O: T06, T08]`.
- On the emulator a gesture's frame costs 26 to 38 ms because the picture is repainted
  every frame at 60 Hz in software GL: the emulator says nothing about PF-3 `[O: T05, T06]`.
- A second task holding a shared emulator's lease cost its sibling about 40 minutes of
  waiting: release the lease the moment you stop looking `[O: T09]`.
- A dry run of a `@PhoneSuite` class passed vacuously once because Git Bash rewrote the
  `photoDir` path and the class skipped: set `MSYS_NO_PATHCONV=1` and read the output for
  the lines you expect, not only the verdict `[O: T09]`.

### What integration learned `[O: T10]` (2026-12-17)

- `am start --grant-read-uri-permission` grants only the intent's data and ClipData, and
  `am` cannot pass ClipData or a list of URIs: a URI that is only in `EXTRA_STREAM` gets
  no grant. A single share from the shell works when the URI is also given as `-d`.
- A share started with NEW_TASK lands in the app's own task, and a task whose root is a
  SEND is not brought back by the launcher intent: `checks/restore.mjs` opens the app from
  the launcher first and then shares into it. A share while a flow is open stacks a new
  activity instance (standard launch mode); Back returns to the earlier flow intact.
- The debug build has one extra way in, the string-array extra `pb.debug.intake` (files a
  check writes into the app's `files/intake/` with `run-as`); it lives in
  `app/src/debug`, and `app/src/release` has a no-op twin, so the release has no such path.
- In the app's own instrumentation `FixtureUris` builds the wrong authority (the provider
  is declared under the test APK's package): open `PhonePhotos`' or a cache copy as a
  `file://` URI instead. `MediaStoreFixtures` rows belong to the app there and need no grant.
- `painterResource` cannot draw adaptive-icon mipmaps.
- The system resolver shows the application's icon for an activity alias, not the alias's
  own icon: both share targets show the same glyph and differ by their labels.
- A pass-through stripper planted in the app's wiring passed every case: nothing upstream
  of the stripper writes metadata on these devices (`Bitmap.compress` writes only JFIF and
  ICC, imaging drops gain maps). That the app binds `FileStripper` rests on a JVM case
  that names the binding (added before the review) and on reading the code.
- The phone suite builds and runs the app's `@PhoneSuite` case too and leaves the debug
  app installed on the phone; the orchestrator removes it after a run.
- The release APK is 3.0 MB; R8 needed no rules. The whole gate takes 12 min 51 s on one
  emulator with every module's device cases (T00's third follow-up splits them over two;
  since 1.6, T00 M17, over three: `phone`, `phone2`, `phone3`).

### What polish learned `[O: T11]` (2026-12-18)

- With `enableEdgeToEdge()` the keyboard does not resize the window: a layout sees it only
  as an inset. `BenchScaffold` pads for the system bars and the cutout, never the keyboard
  (padding with `WindowInsets.safeDrawing`, which includes it, shrank the picture), and
  keeps its controls' height while `steadyKey` and the window size stay the same.
- A parameter added after a composable's last lambda parameter silently takes existing
  callers' trailing lambdas: put new parameters before the lambdas.
- `check-task T10` builds the debug app only. The signed release APK comes from the gate's
  release build or `:app:assembleRelease`; one left in a task's `.tmp` folder can be stale.
- A debug build does not install over a release build (different signatures): uninstall
  this build's own package first.
- On the Photo Picker the bar with Done covers the third row of tiles once something is
  selected: drag the sheet up to pick nine.

### What version 1.1 learned `[O]` (2026-12-18)

- **Android redacts what it serves the app.** Without ACCESS_MEDIA_LOCATION, MediaProvider
  zeroes every GPS value byte in the bytes the app reads, through the Photo Picker and a
  share of a MediaStore URI alike, length unchanged. It blanks a whole XMP packet with NULs
  when its parser fails (an undeclared `rdf:` prefix did it), else only `exif:GPS*` elements
  (not attributes). The shell's `content read` and the file itself are not redacted: a
  check that reads bytes from the shell does not see what the app sees. Seen by pulling
  the session copy with `run-as` (`.tmp/PICK/`). D-37 says how the viewer handles it.
- **ExifInterface 1.4.2 logs values.** `getLatLong()` logs raw coordinates and refs with
  `Log.w` on a conversion failure; `getAttribute("GPSTimeStamp")` logs an array that is not
  three rationals; the constructor logs every attribute when `log.tag.ExifInterface` is
  DEBUG at class load. `getAttributeBytes` returns stored bytes and logs nothing. Its
  `Rational` turns a zero denominator into 0/1, so a zeroed rational reads `0/1` as a
  string: decide "zeroed" on the stored bytes. Read from the AAR's bytecode with `javap`
  `[O: T09, review]`.
- `device.mjs release <id>` releases every lease that task holds, on every role `[O: T12]`.
- The emulator's Photo Picker draws a counter and a Done bar even for a single pick
  (`PickVisualMedia`); a second tap moves the check `[O: T10]`.
- Compose's `KeyboardOptions` cannot set the no-suggestions flag; an
  `InterceptPlatformTextInput` wrapper adds `TYPE_TEXT_FLAG_NO_SUGGESTIONS`. The emulator's
  keyboard showed suggestions on its symbols page all the same `[O: T08]`.
- MediaStore on API 36 numbers a clashing DISPLAY_NAME itself as `name (1).ext`, case
  insensitive; on API 29 the saver's own numbering was seen to do the same in the smoke
  pass `[O: T04, smoke]`.
- The app holds hundreds of leftover session folders on an emulator after many device
  runs: the cases' `finishAll` does not end flows. Test residue, not a product defect
  `[O: T10]`.

### What version 1.2 learned `[O]` (2026-12-18)

- **The region renderer** (`Imaging.renderRegion`, T04) decodes only what it draws, in
  rectangles bounded in both axes (8 MP a band), with a coarser sample where one output
  pixel spans many source pixels; when the region decoder refuses a file the fallback runs
  only under 16 MP, else it throws `RegionRefused` and the caller keeps its screen copy. A
  screen-sized region of a 50 MP picture: about 60 ms and +38 MB on the emulator.
- **Ask for regions on the pixel grid.** A region requested from a fractional position at
  scale 1 is resampled between source pixels, and 1-pixel detail averages to grey near a
  half-pixel offset: the loupe snaps its request outward to multiples of 1/scale
  (`detailRect`), the Preview to the saved picture's grid per axis.
- **Draw a region in place of the base,** not over it: with alpha, translucent pixels were
  composited twice. `RegionPainter` (ui/common) paints an opaque backdrop, then the region.
- **The first draw under a circular clip compiles GPU programs.** On the emulator's
  software GPU that cost 120 to 300 ms once a process; the loupe draws through a mask layer
  and `rememberLoupe`/`primeLoupe` warm it, which moves about 400 ms to the first opening of
  Crop & turn. The phone's GPU was not measured (D-38).
- **Held gestures:** `input motionevent DOWN`, `MOVE`..., screenshot, `UP`. A run that dies
  between DOWN and UP leaves the pointer down and the next injection is refused; a shell
  swipe clears it. Always send the UP (I-10). `device.mjs input path` always lifts.
- The system allows 200 dp of back-gesture exclusion a side, less than a tall crop edge:
  Crop & turn keeps its fit margin at the gesture strip plus 12 dp instead.
- `BEHAVIOR_DEFAULT` for hidden system bars lets one edge swipe go Back; the swipe-to-show
  behaviour needed two.
- The first full-screen page of a package shows Android's one-time "Viewing full screen ...
  Got it" sheet, which takes the next Back key: device cases tap it away.
- A device case must not sample pixels at fixed coordinates where moving labels or the
  loupe can land; place samples from their positions. And a case must not depend on files
  left by earlier runs (unique names per run).

### What version 1.3 learned `[O]` (2026-12-18 and 19)

- **An event that leaves a screen must carry the state it was judged on.** The editor's
  snapshot reaches the app through a `StateFlow` collector that runs after the click that
  raised the event: Home judged the flow clean before a just-committed text arrived.
  `EditorEvent.Home` carries its snapshot; Save carries its document for the same reason.
- **Angles from atan2 wrap.** A drag across +-180 degrees about the centre gives a raw
  difference near 360; wrap it into (-180, 180] before snapping and before a "no change"
  test, or a net zero turn rebuilds the affine and enters history (-0.0 becomes +0.0).
- **A drag shorter than the touch slop arrives as a tap** in `ToolPointerRules`, and under
  an immediate-start mode (Freehand) as a cancel then a tap: keep the down position
  yourself when a small movement means something.
- A timer started by a composable dies with it when the screen is left; a flag it was to
  clear lives on in the view model. Run such timers in the view model.
- `Modifier.padding(end=)` and `offset` follow the layout direction; the manifest enables
  RTL. A canvas placed in physical coordinates must be laid out LTR.
- A top bar that measures copies of itself (to choose a compact form) gives a test
  duplicate tags unless the copies carry none. `hasVisualOverflow` misreads text that is
  narrower than its maximum width: compare the width the text needs with the width it got.
- A release build left on an emulator after taking stills makes the next suite's debug
  install fail (signatures differ, I-13): uninstall it when done.
- A subagent's Write tool may refuse a report file; the orchestrator saves the report.

### Pictures and metadata, from the operator's nine test photos `[O]`

(Structure only: marker names and counts. No EXIF value is recorded anywhere.)

- Pixel 9 Pro photos are baseline JPEG (SOF0, one scan), 3072x4080 or 6144x8160 (50.1
  MP, more than 8160x6120), all stored upright (orientation 1).
- Segments before the scan: `Exif` (APP1), XMP and extended XMP (APP1), `JP` (APP11, the
  JUMBF box that holds C2PA content credentials, about 5 KB, 20 KB in an edited photo),
  `ICC_PROFILE` (APP2, 612 bytes), `MPF` (APP2), `urn:iso:std:iso:ts:21496:-1` (APP2,
  gain-map metadata, in the edited photo), sometimes `JFIF` after the APP1s.
- After the primary image's EOI comes a second JPEG, the gain map (8 KB to 262 KB),
  which itself carries XMP and sometimes EXIF.
- Keeping only SOI, `JFIF`, `ICC_PROFILE`, `Adobe` (APP14), the tables, the frame, the
  scan and EOI left every scan byte-identical and removed 91 KB to 357 KB a file
  (`.tmp/meta/probe.mjs`, a Node prototype).
- A three-letter signature such as `MPF` turns up by chance inside 6 MB of scan data (two
  of nine files): a check for leftovers must walk the segments, not search the bytes.

### What version 1.4 learned `[O]` (2026-12-19)

- **The system folder picker** (`ACTION_OPEN_DOCUMENT_TREE`) is `com.google.android.documentsui` on Android 16
  ("Use this folder", then "Allow") and `com.android.documentsui` on Android 10 ("Allow access to ...", then "Allow");
  UiAutomator drives both. Its Back climbs the picker's own folders before it closes. With a big folder, wait for the
  folder's name on the picker before pressing the button, and take the grant before the activity closes: once, with 2,000
  files, `takePersistableUriPermission` said "No persistable permission grants found" `[O: T14]`.
- **A persisted tree grant survives a forced stop** (a new `am instrument` run) and outlives the folder: a deleted folder
  keeps its grant, only the listing fails `[O: T14]`.
- **Listing a folder through the storage provider is slow on Android 11 and later**: 2,000 files took 2.3 to 4.1 s on the
  Android 16 emulator, about 60 ms on Android 10, the same code; it is one blocking query, so no count can be shown while it
  runs. Thumbnails (`getDocumentThumbnail`) and opening a file are cheap on both. MediaStore answers the same folder in
  12 ms but, with no permission, only for the app's own rows `[O: prototype, T14]`.
- `ImageDecoder` applies EXIF orientation and reports the turned size; the provider's thumbnails came upright (Android 16
  only checked) `[O: T14]`.
- A test tag on a `Text` inside a `combinedClickable` tile is found by a Compose test only with `useUnmergedTree`;
  UiAutomator finds the tile's own tag `[O: T14, T10]`.
- In the app's device cases, `E2E.app()` already runs on the main thread: never call it inside `E2E.onMain { }` `[O: T10]`.
- Compose Foundation 1.11.4's `rememberPagerState` saves only the page number: after the list changes a restored pager opens
  another item; a pager's key lambda that reads a list captured at composition can index past its end after a big change
  (it crashed). Read the list through `rememberUpdatedState` and guard the index `[O: T14]`.
- A child coroutine on `Dispatchers.Unconfined` waiting in `awaitCancellation` cancels a blocking call's `CancellationSignal`
  at once; `Job.invokeOnCompletion` runs only when the job completes `[O: T14, review]`.
- Releasing a persisted grant with the read flag alone leaves its write half persisted: release each flag `[O: T14]`.
- `requestScrollToItem` called before a new column count is composed is used up by a measure at the old count: call it in
  a `SideEffect` of the new composition. A lazy item cut off at the grid's edge reports clipped `boundsInWindow`: count
  columns from whole tiles. Provider thumbnails come back with the long side near the size asked, sampled in whole steps
  (266x400 for a 384 request on 800x1200) `[O: T14, 1.4.1]`.
- Under a compose test rule a hold's `delay` loop runs on the rule's clock, which stands still while the test thread sleeps:
  advance `rule.mainClock` during the hold. A press-and-repeat button that worked by hand stepped once in a test that
  slept 1.5 s `[O: T07, 1.4.3]`.
- **An emulator fills up with this build's own test data.** Test packages are installed over themselves and keep their
  data: after three days the 13 packages held 1.3 GB on `phone` (6% free) and a gate case failed with "The picture could not
  be written (IOException)". Before a gate, read `adb -s <emulator> shell df -h /data`; when it is low, uninstall this
  build's packages (`pm list packages | grep photobench`) from that emulator: the scripts install them again `[O: v1.5, I-16]`.
- One module's device run is cut off after 12 minutes (`scripts/lib/instrument.mjs`); a cut-off run reads "no result for
  <the next case> (crash?)" and "timed out", which looks like a crash in that case and is not. The app's run takes about
  8 minutes `[O: v1.5]`.
- `rememberSaveable` state is keyed by its place in the composition: a panel that moves between "under" and "beside" on a
  rotation loses it unless given an explicit `key` `[O: T05]`.
- Material's `FilterChip` keeps 8 dp inside its edges; four columns of "200%" did not fit the editor's side panel in
  phone landscape. `LocalMinimumInteractiveComponentSize` sets the touch height of a group `[O: T05]`.

### What version 1.6 learned `[O]` (2026-12-23)

- **The blur tool's areas** are `EditDoc.covers` (`core/model/Cover.kt`), not marks; `imaging` paints them between the
  picture and the marks. `CoverGeometry` is the one outline, inside test, paint order and strength map: nobody builds a
  second. `sourceOutline` and `contains` allocate on every call: keep an outline by its `Cover` value `[O: T00]`.
- **Inside is non-zero winding.** A freehand outline that crosses itself has no hole, except where two overlapping loops
  run in opposite directions and cancel. A figure of eight's shoelace area is zero: measure by winding `[O: T00]`.
- **A tile never comes from what happens to be decoded.** Each source is reduced once to a base of at most 1,024 px (a
  join's always exactly 1,024, because a join's preview size depends on the screen); tiles are keyed by the source, the
  area's whole value and (since M13.4) every Solid's whole value. The export and `renderRegion` make sure of every tile
  before their own decode and throw on a missing or mismatched one instead of skipping an area: that exception is a
  defect to report `[O: T04]`.
- **What a Solid hides must not feed a blur.** A tile made from the picture alone carried what was under a Solid out past
  its edge, into any blur within reach (the first 1.6 build: 1,165 pure black pixels in a white margin). Since M13.4 the
  Solids are painted into a copy of the base before a tile is made: whole reduced pixels, every one an outline comes
  near and four more outward (`SolidPaint.GROW`; two left 1 to 2 levels on a JPEG 4,096 px long, which its decoder
  halves: D-49), never a soft edge (a blended edge pixel is the leak again, one pixel wide), and never into
  the kept base (`SolidPaint.kt`). Anything new that samples the picture for an effect must sample that painted copy
  `[O: T04, the stranger's pass]`.
- **A check written from a design shares the design's blind spot.** BL-7's three cases tested the inside of a Solid and
  passed on the tree that leaked beside it. When a rule says "X hides Y", write the case for where Y could come out, not
  only for where X is. And a still of a cover cannot show what is under it: the case's figures on the unrepaired tree do
  `[O: T04 M13.4]`.
- **Measuring a blur beside something hidden:** a count of pixels over a small threshold saturates in a soft blur and
  shows no gradient; count at the size of deviation that matters, by band, and know what else dark is visible within the
  blur's reach before calling darkening a leak. At strength 99 on a 2,000 px picture every effect reaches about 100 px
  `[O: the orchestrator, 2026-12-23]`.
- A blur of a see-through picture is itself see-through, so drawn over the picture it would leave the original visible:
  such a tile replaces what is under it (`PorterDuff.Mode.SRC`), and the canvas must then hold the picture alone `[O: T04]`.
- An extra dispatcher hop on the caller's side of `renderRegion` broke its cancel-and-bound case: keep the tile step
  inside its own dispatcher block `[O: T04]`.
- On the emulator (50 MP, debug) a drag frame with a new tile costs 5 to 8 ms for an ordinary area and 16 to 23 ms for one
  over the whole picture; the first area on a source costs 40 to 73 ms more, once; the first area after a cold start in
  the tool's host gave one frame near 450 ms `[O: T04, T15]`.
- A host that outlives a tool's session (a recreate) keeps its proposal: a session calls `finishPending` when it leaves
  the composition `[O: T15]`.
- A panel that must not move the picture needs every state one height: reserve a slot for a row that only some states
  have. `ColourRow` holds nine colours on one line only at 360 dp of its own width `[O: T15, T13]`.
- On a flipped picture a clockwise turn on screen is a negative change to a source-space angle: derive a turn through
  the host's matrices `[O: T00, T15]`.
- `Fixtures.large8160x6120Jpeg()` needs an instrumentation: a debug host started by `device.mjs host` cannot use it.
  `device.mjs host --no-build` often prints "QUALIFY no PB_HOST ready line within 20 s" although the host is up `[O: T15]`.
- Four tools did not fit the tool row beside the picture at a 1.3 font: the row tightens where it must and scrolls only
  past that; at about 2.0 it scrolls `[O: T05]`.
- A fault planted for a test that then does not compile shows nothing: read why a planted run failed before counting it
  `[O: T00]`.
- **A scratch copy of the tree** (`git archive <commit> | tar -x` into `.tmp/<task>/...`) builds only with the SDK
  location: copy `local.properties` into it or export `ANDROID_HOME`; without it Gradle stops in 2 s and `check-task`
  prints "JVM 0/0 passed", CHECK FAIL, which is not a planted fault caught. A copy's leases are its own: two trees do not
  see each other's hold on an emulator, so give each copy an emulator nobody else has `[O: the orchestrator, 2026-12-24]`.
- **The gate builds into `.tmp/gate/b/`.** Its signed release APK is `.tmp/gate/b/app/outputs/apk/release/app-release.apk`;
  `app/build/outputs/...` is whatever a hand-run `:app:assembleRelease` left, and can be hours old. Tell them apart by
  hash and time before calling a file "the gate's build" `[O: the orchestrator, 2026-12-24]`.
- **What the planted-fault pass of 1.6 found** (the run log has its table): cases that paint simple outlines cannot tell
  the even-odd rule from non-zero (a loop drawn round twice can); rows that test "beside a Solid" on upright, unedited
  pictures say nothing of where a Solid is painted on a file stored sideways or mirrored, or under a flip and a turn; a
  tool's Undo cases that run against a stand-in host do not test the editor's own history (`AreaHistoryTest` does). A
  fault caught only because a tile was shared between two documents of one case is caught by accident
  `[O: the planted-fault agent, T04, T05]`.
- **A Gaussian over fine, regular, high-contrast stripes can keep a faint slow ripple** at some strengths:
  `CoverGrid.sample` takes two samples a cell, and a pattern near the cell's pitch aliases (about 1.7 levels' spread at
  strength 50 on 8 px stripes of an 800 px picture; up to 9 of 200 by a one-dimensional copy of the arithmetic). A known
  limit of 1.6, not repaired. It is also why BL-7's "the stripes show through their blur" reads 3 of 8 allowed: a
  strength range moved again can push that case over without anything showing through `[O: T11; sized by arithmetic]`.
- **The weakest strengths were raised in polish** (Gaussian 1.2% of the long side, Pixelate 1.6%): a case whose input
  is finer than the weakest blur's reach can no longer tell strengths apart (`CoverGridTest` now uses 20 px stripes)
  `[O: T11]`.
- **Scripted sessions that tap the picture at fixed screen places** break when a panel's height changes: the picture's
  slot moves and every tap lands elsewhere in the file. Read their results by where the areas landed, not by the
  rectangles written before the change `[O: the orchestrator, 2026-12-24]`.
- **A bare `Paint()` is anti-aliased from Android 12 and not before.** Say `isAntiAlias` outright wherever it matters: a
  "whole pixel" pass drawn with a bare `Paint()` was smooth, and a test page drawn with one put its black a little past
  the outline it was meant to stop at `[O: T04 M13.7; the default is from the platform source, not measured across versions]`.
- **In a saved file a Solid is filled twice: smooth, then in whole pixels (not anti-aliased), last; on the screen and in
  a region once, smooth** (`CoverPainter.drawSolid(..., forFile)`, true from `Exporter` alone; review round 1, finding 1).
  One anti-aliased fill each left the picture showing in the pixels where two Solids overlap slightly (16 levels at the
  reviewer's seam, more on a turned pair); in the file a pixel whose centre is inside any Solid by more than a small
  fraction of a pixel now holds a Solid's colour exactly. **How small depends on the edge:** 0.02 px on the shapes first
  measured; up to 0.075 px along an edge 5,800 px long and nearly upright (the canvas steps along an edge in fixed point,
  and the error grows with its length; a nearly level edge of that length showed none). So two Solids that overlap by
  less than about a sixth of a pixel along such an edge still show a line of the picture between them (390 px, up to 143
  levels, on the reserve round's pair). The comment on `drawSolid` still says 0.02: it was written before that
  measurement and `imaging/src/main` was closed by then. **Not on the screen:** seen at a quarter, two Solids two source px apart each took a
  whole screen pixel and the gap the file keeps vanished from the screen (the confirmation round, R2). The screen may show
  less covered than the file holds, never more. **No check holds that for the whole-pixel fill** (T04 planted it on the
  screen and every row passed: the direction row compares at the file's own scale): it is held by this note and by the
  comment in the painter `[O: T04 M13.7; the reviewer]`.
- **A known limit of 1.6, not repaired: resampling carries what is under a Solid's edge into the pixels just outside it**
  (about one and a half of the pixels the picture is drawn from: a pixel or two of a reduced or straightened file, more in
  proportion beside an enlarged picture or an enlarged cell of a join; an unchanged output size does not mean no resampling).
  A picture reduced, enlarged, straightened or joined is resampled before the Solid is painted (measured on lossless
  pages, saved PNG: 28 levels half a pixel out on a stripe reduced to 512 px; 171 levels, 1.7 px out, at 150%; a file at
  its own size, unturned, none). **Growing the Solid by the resampling's reach was built and taken out again:** it made
  the saved PNG exact on single pictures, but in a join it gave every Solid the farthest cell's reach (about 48 px beside
  a small picture enlarged 32 times), its stroke painted a line along an outline that retraces itself, and on the
  screen (mip-mapped preview) it made a Solid 4 to 5 px larger than the file's. The repair that is right paints the
  Solids into each picture before it is resampled, cell by cell: a design change with its own review, not a patch
  `[O: T04 M13.7; the reviewer's finding 2 and R1, R3]`.
- **Orders to an executor name the paths that matter, not "every path"**, and a behaviour that has had two repairs is
  reconsidered, not patched a third time: the order that put the growth on the screen was the orchestrator's; the
  executor flagged the look and was right; the confirmation round then found three more defects in the growth
  `[O: 2026-12-24]`.
- The app's whole device run alone took 1,133 s on one emulator while two other agents were building and testing; in
  the gate's three queues the longest queue (app, ui/common, imaging) took 13 min 57 s `[O: 2026-12-24]`.

## 4. Plan files

### When a plan is required

- Every task in `architecture.md` §8 has a plan, written before its first line of code.
- After that, any change that spans several files, has more than one reasonable approach,
  or touches a contract, ownership or the gate gets a plan (a new one or a revision).
- Skip it only for a small fix inside a module you own that an existing check proves; note
  the fix under Progress in that module's plan.

### Where plans live

`plans/T##-slug.md`; `plans/README.md` is the index, holds RUN's `owns` list and the
working loop every task shares. Plans are never moved, renamed or deleted.

### What a plan contains

A plan is self-contained (an agent with only the plan, this file, `architecture.md` and
the contracts can do the task) and living (kept current as the work goes). Frontmatter:

```yaml
---
id: T05-editor
title: The editor screen
status: ready        # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T00, T01, T04]
owns:
  - plans/T05-editor.md
  - feature/editor/src/**
reads:
  - architecture.md
updated: 2026-12-17
---
```

Headings, in order: Purpose; Context and orientation; Scope; Interfaces; Plan of work
(milestones `M1`...); Validation and acceptance (ending with human checks); Idempotence
and recovery; Progress (dated checkboxes, and the count of failed repairs to any
behaviour); Surprises and discoveries; Decision log; Contract change requests; Outcomes
and retrospective. A short task leaves out headings it has nothing to say under.

### Status

| Status | Meaning |
|---|---|
| `draft` | Being written. No code yet |
| `ready` | Checked by the orchestrator against `architecture.md` and the contracts. May be executed |
| `in-progress` | Being executed. A `done` plan returns here if a defect is found in its paths |
| `blocked` | Waiting on a contract change, a dependency, or a decision that is the operator's. The reason is in Progress |
| `done` | Acceptance has run, evidence is in the plan, Outcomes is written |
| `abandoned` | Stopped on purpose, with the reason in Outcomes |

Status lives only in the plan's frontmatter. Bump `updated` with every change.

### Keeping a plan alive

Update Progress at every stop. Log surprises and decisions when they happen. If the plan
and the disk disagree, the disk wins and the plan is corrected. Once `ready`, run it
through; stop and report only for: a contract change you cannot work without; a change to
what is agreed; two failed repairs to the same behaviour (do not try a third of the same
kind); or the time your brief gave you running out.

### Deviations

- **Small course change:** amend the plan and add a Decision log entry.
- **Contract change needed:** do not widen a type locally or route round it with a cast.
  File it under "Contract change requests" with the exact additive diff, set `blocked` if
  you cannot go on, and tell the orchestrator. T00's plan makes the edit.
- **A change to what is agreed:** do not decide it. Record the evidence, set `blocked`,
  report.
- **Defect in another task's paths:** do not edit it. Record it with evidence and report.
- **Acceptance:** never loosen a threshold to get a pass without a Decision log entry. A
  check is never relaxed to make the gate pass.

### Parallel tasks

1. Disjoint `owns` lists (`node scripts/plans-check.mjs` fails otherwise).
2. Shared files have one owner: T00 owns the build files, the catalog, the contracts, the
   test support and the scripts; T13 owns the shared UI; the orchestrator owns RUN's files.
3. Contracts freeze before parallel work starts.
4. One executor per plan, and only the executor writes to that plan.
5. The emulator is the orchestrator's: it is already running when your brief says to use
   it. Your module's device tests and debug host install under your module's own package
   name, so they do not disturb a sibling's. Do not start, stop, wipe or reconfigure an
   emulator, and do not uninstall a package that is not your module's.
6. Use `node scripts/check-task.mjs <id>` while siblings run; the whole gate is the
   orchestrator's.
7. No git command that writes.

### On completion

Run the acceptance list and paste short evidence into the plan; write Outcomes, including
what was not verified; set `status: done`; bump `updated`. Do not extend scope quietly.

## 5. Definition of done

Before a task is reported done, each from a run the agent made itself:

- The plan's acceptance list passes, with the evidence in the plan.
- `node scripts/check-task.mjs <id>` exits 0 (with `--device` where the plan has device
  cases).
- For anything a person sees: the agent started the module's debug host (or the app) on
  the emulator, took screenshots at a phone size, in portrait and landscape, opened them
  and wrote down what it saw. For a gesture: the short, the slow, the reversed and the
  from-the-edge cases were tried, not only one clean drag.
- Each new device case was seen to fail once on a deliberately broken copy of what it
  checks.
- The report lists what ran and the result, what was looked at and seen, and what was not
  verified.

Never claim a check you did not run. A check proves only what it tested.

## 6. Git

- Branch `main`, direct commits. Subjects open with the plan's id (`T05: ` or `T05 M2: `)
  or `RUN: `; ASCII only, at most 72 characters; no AI attribution (the hook refuses it).
- Commit and push only when the operator asks (since the release, 2026-12-18); by path,
  never `git add -A`. In parallel work only the committing agent writes to git.
- The remote is `highsierralabs/Photo_Bench`, **public under the MIT License since 2026-12-19**
  (DC-05): a push publishes, and is the operator's to ask for. `main` is protected against
  force-push and deletion. The `pre-push`
  hook scans every tracked file, binary ones as bytes, for home paths, machine names and
  credentials: treat every tracked file as if it were published.
- **Every version has a GitHub release** (since 2026-12-26, at the operator's word), on its tag `photo-bench-vX.Y.Z`,
  titled `Photo Bench X.Y.Z`: short notes, the APK from `docs/release/` and a `SHA256SUMS.txt`. The APK stays tracked
  too. A new version gets one after its tag is pushed; it publishes, so it is the operator's to ask for:
  `gh release create photo-bench-vX.Y.Z <apk> <SHA256SUMS.txt> --verify-tag --title "Photo Bench X.Y.Z" --notes-file <notes> --latest`.
  Then compare the uploaded file's digest (`gh release view <tag> --json assets`) with `docs/BUILD.md`, and put the new
  version in the README's install line, which links to the latest release.
- Hooks: `git config core.hooksPath .githooks` in a fresh clone.
- Not tracked: `.gradle/`, every `build/`, `.kotlin/`, `local.properties`,
  `local.test.properties`, `.idea/`, `.tmp/`, keystores.
- The rest: `docs/GOVERNANCE.md`.

## 7. Sources

Read for this build, 2026-12-17:

- Google's Maven index (`dl.google.com/dl/android/maven2/.../maven-metadata.xml`) and
  Maven Central for the version lists; the Compose BOM POMs for what each BOM maps to.
- Google's SDK repository index (`dl.google.com/android/repository/repository2-3.xml`)
  for the command-line tools package and its checksum.
- The Gradle builds and the two prototypes named above, on this machine.
