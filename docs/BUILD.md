# Photo Bench: how it was built and checked

The [README](../README.md) shows what it is and how to use it. This page holds the detail
behind it: the stack and the commands, what was checked and what was not, every known
limit, and what the build cost. The design is [architecture.md](../architecture.md); how to
work on the code is [AGENTS.md](../AGENTS.md); the work was split into the plans in
[plans/](../plans/README.md); the record of how the build was run is
[RUN_LOG.md](RUN_LOG.md).

## How it was built

Kotlin and Jetpack Compose (Material 3) on AndroidX only, built with the Gradle wrapper. No
NDK and no third-party library in the app. The versions, read back from what was installed
(the catalog is `gradle/libs.versions.toml`):

| Piece | Version | In the app? |
|---|---|---|
| Gradle wrapper | 9.3.1 | build tool |
| Android Gradle plugin | 9.1.1 (Kotlin built in) | build tool |
| Kotlin | 2.3.21 (raised from AGP's 2.2.10 by the Compose compiler plugin) | standard library ships |
| JDK | Android Studio's OpenJDK 21.0.9, bytecode target 17 | build tool |
| Platform | compileSdk 36.1, targetSdk 36, minSdk 29 (Android 10) | |
| Compose BOM | 2026.06.01 (Compose 1.11.4, Material 3 1.4.0) | ships |
| activity-compose | 1.13.0 | ships |
| lifecycle (viewmodel-compose, runtime-compose) | 2.10.0 | ships |
| core-ktx | 1.18.0 | ships |
| material3 adaptive | 1.2.0 | ships |
| androidx.exifinterface | 1.4.2 | ships |
| JUnit 4.13.2, androidx.test 1.7.0, ext.junit 1.3.0, Espresso 3.7.0, Compose ui-test, UI Automator 2.4.1 | | tests only, never in the APK |
| Node | 24 | the gate, the per-task check, the device and release scripts |

The newest AndroidX releases (Compose 1.12 and later, core 1.19, lifecycle 2.11) refuse to
compile against anything below platform 37, which is not installed; the versions above are
the newest that accept platform 36.1. The 110 modules on the release runtime classpath, all
under the Apache License 2.0, are listed in [THIRD_PARTY_NOTICES.md](../THIRD_PARTY_NOTICES.md),
which `node tools/notices.mjs` writes from Gradle's own resolution and each module's POM.

Every Gradle command needs `JAVA_HOME` set to Android Studio's `jbr` folder first
([AGENTS.md](../AGENTS.md) section 1).

```
./gradlew :app:assembleRelease          # the signed release APK; about 2 min from cold, 6 s when nothing changed
./gradlew :app:assembleDebug            # the debug APK
node scripts/check-task.mjs T05 [--device]   # one module: plans, dependency rules, its JVM tests (and device cases); 5 to 75 s
node scripts/gate.mjs                   # the whole gate, below; 7 to 10 min with two phone emulators
node scripts/device-suite.mjs --avd tablet --smoke | --avd api29 --smoke | --phone   # the release smoke passes and the phone suite
node tools/release-check.mjs docs/release/photo-bench-1.1.0.apk --on phone4 --task T12   # the release file's four checks; about 10 s
node tools/release-check.mjs docs/release/photo-bench-1.0.0.apk --on phone4 --task T12   # the same for 1.0.0 (the release is read from the file name)
node tools/release-check.mjs --selftest # the check's own parsing and judging against recorded and edited tool output
node tools/notices.mjs --check          # THIRD_PARTY_NOTICES.md matches the build; a few seconds
node tools/docs-check.mjs               # every link and picture in README.md and this page resolves
```

**The release files.** Both are package `com.highsierralabs.photobench`, signed with the
same key, and each arrived in the repository in a commit after the one it was built from (a
file cannot be inside the commit it was built from). R8 shrinks them; they needed no keep
rules. Building again from the same commit gives a working, signed APK; it is not claimed
byte for byte the same.

| File | Version | Size | SHA-256 | Built from |
|---|---|---:|---|---|
| [`docs/release/photo-bench-1.1.0.apk`](release/photo-bench-1.1.0.apk) (the current release) | 1.1.0, versionCode 2 | 3,180,431 bytes | `85123ec3a5ff1e2453c1eff88855bd84a86d24c45fe81020b3107b1398aff1d8` | `0c33325e276d03fe3fcd44fb4df0f48b4d61ff72`, by the gate's own release build (`:app:assembleRelease` in its isolated build folder) |
| [`docs/release/photo-bench-1.0.0.apk`](release/photo-bench-1.0.0.apk) | 1.0.0, versionCode 1 | 3,040,047 bytes | `dce8155002a4d4cad30f464576b4a75e5d2a86c89c16e21f6309b4ae5d1c5d3b` | `6dee13999945175e84bfbb676d984289a594f3eb`, by `:app:assembleRelease` with a clean working tree (a second build in the same folder, every task up to date, gave the same bytes) |

1.1.0 installs over 1.0.0 as an update: same package, same key, a higher versionCode.

**Signing.** The release key is outside the repository, in a `.keystores/photo-bench`
folder in the user's home folder (`keystore.properties` there names the keystore and its
alias; the build also takes `-Ppb.keystoreProperties=<file>` or four `PHOTO_BENCH_*`
environment variables). The certificate's SHA-256 is
`f474626d0fcb12b0079d0c9e685c5408d29953e38b13c97c7f5183efc1cd596b`, for both releases;
`tools/release-check.mjs` holds it and refuses an APK signed with any other. **Without a
backup of that folder, no update can ever be installed over the installed version**: Android
accepts an update only when it is signed with the same key, so a new key means uninstalling
first, and the app's sessions and settings go with it.

**Installing it.** Open the APK on the phone or tablet and allow the install, or
`adb install -r docs/release/photo-bench-1.1.0.apk`. There is no Play Store listing.

## What was checked, and what was not

Version 1.1 added five things and took nothing away, so everything checked for 1.0 below
still stands for the code it covered; this first part says what was done for 1.1.

### Version 1.1

**The gate** over the final 1.1 tree (`0c33325`, the commit the APK was built
from): passed in 10 min 44 s with 725 JVM tests, every module's device cases on two phone
emulators (app 16, testing 8 and a two-phase run, ui/common 3, testing-ui 1, imaging 9,
editor 11, markup 6, join 10, save 10, clean 5), both external restore checks, and no
`android.permission` in the release manifest. The run before it, over the tree after the
review's repairs and before the last one (`9883c17`, which the screenshots were taken
from), passed in 11 min 50 s with 722 JVM tests and the same device cases but one fewer
in clean. Both runs took longer than the gate's own 10-minute budget, and it says so.

**What was checked for each addition** (JVM tests for the pure parts, device cases on the
phone emulators, and three cases through the whole app):

- **Circles:** placed by a tap and by a drag, resized by the handle (the radius changes, the
  line width does not), restyled outline and filled, moved, deleted and undone; a circle in
  the saved file where the screen shows it, compared pixel for pixel; circles kept through
  a saved session; circles saved through the whole app into a PNG.
- **Reset:** after edits of every kind it gives the picture as opened, or the join as first
  laid out, in one step; Undo after it gives the edits back; it is disabled at the start and
  right after a Reset; and it still works after Android kills and restores the app, in the
  editor and in a join (`checks/restore-v11.mjs`, on the debug build).
- **End handles:** which edges get one, for a row, a column and a grid, and none facing an
  empty slot (unit tests); a drag on a row's right end and on a column's bottom end trims
  only that edge and the saved join closes up (device cases with coloured cards); when a
  handle is shown, how far it can trim (never below 10% of the side or 24 dp) and that a
  hidden handle cannot act.
- **Rename:** the name rules (unit tests); a renamed save is stored under that name, and a
  second save of the same name is numbered and the result line says so (on Android 16, and
  in an early smoke pass on Android 10, before the review's repairs: there a taken name came
  back as `name (1)`).
- **The metadata viewer:** the lister over made-up JPEG, PNG and WebP files finds every
  planted value in its group and formats it; the viewer opens from the (i) and shows the
  planted values (28 values in 10 groups for the JPEG); and none of 25 planted strings
  appears in Android's log while it is used. The location hiding described under "Known
  limits" was seen on the emulator in the copies Android hands the app (pulled and read
  byte by byte), and unit tests built on those bytes check what the viewer says about it.
  One weak spot, found by the last review: the device case for a partly hidden HEIC XMP
  packet would also pass if the "[hidden by Android]" markers were missing from the text
  shown; the unit test checks the exact text.

**Deliberate faults, for 1.1.** Each executor saw each of its new cases fail once on a fault
planted in what the case checks. Then five faults were planted in the app's wiring, one on
each new output path (a painter that skips circles, a saver with a fixed name, no lister,
and the editor's and the join's history cut to the present on a restore): each failed its
case with its own message, and each was removed and checked gone by its file's SHA-256.

**Devices for 1.1.** The phone emulators (Android 16) ran every device case. The tablet
emulator and the Android 10 emulator ran a smoke pass of 14 cases each on the final tree
(`0c33325`): both passed; on Android 10 one case was skipped (per-app dark mode needs
Android 12). **The operator's Pixel 9 Pro XL was
not attached at any time during version 1.1** (the device list showed none when 1.1 started
and again after the review's repairs): nothing of 1.1 has run on a real phone, neither the
device cases nor the phone suite, so the 1.0 figures below for the phone (real photos,
50 MP, the speed of dragging) were not taken again. The phone suite is on the operator's
checklist. The release task installed the 1.1.0 build over 1.0.0 on a phone emulator as an
update (1.0.0's release check, then 1.1.0's over it: four PASS lines each, the install
time of 1.0.0 kept and an update time after it).

**Looked at, for 1.1.** A second tester who saw no code used the 1.1.0 release build on an
emulator for about 38 minutes with generated pictures, the five additions first; it
reported 9 things broken, 13 confusions and 6 looks. Two were confirmed from its
screenshots (join handles missing in a three-picture column on a phone, and an end handle
at its limit leaving a sliver a pixel wide); everything it raised went to the part's owner
and was repaired or polished, except the matters of taste under "Known limits". The
orchestrating agent looked at every task's screenshots before it was accepted. The
pictures in the README were looked at by the release task before they went in.

**Reviewed, for 1.1.** Codex CLI (model `gpt-6.3-astra`, as its own header reported) read
the source and the whole difference since 1.0.0, read-only, and ran no build or device. It
made 10 findings: 6 that it said left a promise unmet (a HEIC's coordinates reaching
Android's log through ExifInterface's own warning; a HEIC listing missing some GPS fields;
names the saver would rewrite reported as clashes, and `_clean` lost on long names; a
circle's handle out of reach after a crop; an end handle shown with no room to move; handles
off screen using up the back-gesture allowance) and 4 lesser ones. All 10 were taken as real
and repaired in one batch, each with a test seen to fail on the reviewed code. The
confirmation round, on the repaired code, found 5 repairs fixed, 5 partly fixed and the
location hiding (D-37) partly handled, 4 regressions and 2 findings outside the repairs. One
was blocking: on a HEIC, Android's own reader turns a zeroed GPS value into 0/1 rather than
0/0, so a HEIC whose location Android hid still showed coordinates of zero. It was repaired
once more, with the two smaller cases beside it (a GPS satellites text of "0/0" taken as
hidden, and a HEIC XMP packet of zero bytes not treated as hidden). A last confirmation of
that repair alone found it fixed: a zeroed GPS block is shown as hidden, a real 0/1 and a
written "0/0" stay as they are, and a wholly or partly blanked XMP packet is shown as
hidden. It also found three new cases in how a HEIC's XMP is shown, which are kept as
limits, because the product does not change after the last review. Everything else from
those rounds is a limit too, listed under "Known limits".

**Not verified, for 1.1.**

- **A real phone, a real tablet, real fingers.** Every 1.1 gesture (placing and resizing a
  circle, the end handles, Reset) was driven by scripted input on emulators; how they feel
  under a finger, two fingers during a circle resize, and the handles near a screen edge
  under a real back swipe were not tried.
- **The tablet and dark mode for the additions** beyond the tablet smoke pass and the
  release task's tablet still; TalkBack reading Reset, the circle controls and the viewer.
- **The viewer on real photos.** It was run on made-up files and on the emulator's copies,
  and the release task opened it once on a published camera photo (the Lake McDonald
  original, shared in on the emulator), looked at but not checked value by value; it was
  not run on the operator's photos, not on a camera photo through the photo picker on a phone, not on a HEIC with real EXIF
  or real GPS, and not on a PNG or WebP as Android serves it. Whether Android ever leaves a
  location value unhidden for an app without the location permission was not established.
- **A typed name after Android kills the app** (it is not kept, by design, and that was not
  driven); the name field's byte-limit message on screen (it cannot be typed with the test
  input); the operator's keyboard and whether it hides suggestions.
- **Reset while a text is being typed or a crop handle is held, on a device** (read in the
  code and unit-tested, not driven).

### Version 1.0

**The gate** (`node scripts/gate.mjs`), on the tree after the last repair (2026-12-18): the
plans check (every file has one owner) and the module dependency rules, 82 tests of the
scripts themselves, 538 JVM tests, the debug and release builds, Android lint for API
levels (including the pure Kotlin modules, through a separate small build), the release
manifest check, 58 device cases and a two-phase case on two phone emulators, and the
external check that kills and restores the app three ways (an editor, a join, and a
relaunch after a share). It passed in 9 min 33 s, inside its 10-minute budget. Two
qualifications stand in every run: the HEIC test picture carries no EXIF (nothing here can
write metadata into a HEIC), and the restore check drives the debug build.

**What the checks read.** The device cases read pixels: the screen as captured, and the
saved files decoded again and compared with what was on screen (marks in the same place,
crops and turns). They read the saved bytes with two parsers that were written separately
(the app's own and an independent segment walker or Android's ExifInterface) to show no
metadata is left; the MediaStore rows, to show every save is a new row in
`Pictures/Photo Bench` and the source's hash is unchanged; and the intents, to show what
a share sends and to whom. The JVM tests cover the pure parts: the geometry, the join
layouts and the empty-space finder, the metadata stripper over JPEG, PNG and WebP, the
size search, undo, and saving and restoring a session. `tools/release-check.mjs` checks the
release file itself: its signature against the release key, its version, its manifest (no
`android.permission` of any kind, SDK levels, backup off, both share targets) and that it
installs over itself and starts. It printed four PASS lines on the file above.

**Devices.**

- **Phone emulators** (four, Android 16, 1080x2400): every device case, in the gate.
- **Tablet emulator** (Pixel Tablet profile, Android 16) and **Android 10 emulator**: a smoke
  pass of 12 cases each (on Android 10, one case skipped: per-app dark mode needs Android
  12), during integration, and again on the released tree on 2026-12-18: both passed, 12 cases
  each (the same one skipped on Android 10).
- **The operator's Pixel 9 Pro XL** (Android 17, 120 Hz), with nine real photos, in the phone
  suite (test builds, not the release APK): every saved file clean by both readers, for all
  nine photos unedited and edited; all nine cleaned losslessly with identical image data;
  50 MP photos opened, previewed and saved with no failure (a 6144x8160 photo saved in 1.5
  to 1.8 s edited, peak 333 to 383 MB; a 3x3 join of all nine in 2.5 s, peak 428 MB); and
  the speed of dragging on non-debuggable builds, against a target of a median frame within
  one display frame (8.3 ms at 120 Hz), the 95th percentile within two and no frame over
  50 ms. On the released tree, on a 6144x8160 photo, in two runs: freehand drawing inside
  (median 8 ms both times); a crop handle 9 ms in one run and 6 ms in the other; **the
  straighten ruler 10 ms in both, over the target** (95th percentile 11 to 12 ms, no frame
  over 36 ms in any case). On a 12 MP picture all three are inside (6 to 7 ms). The same
  straighten case read 8 ms the evening before on an earlier tree; whether the last tasks
  cost it 2 ms or the reading sits on the edge of a one-millisecond bucket was not
  established. The emulators say nothing about speed: they draw in software.

**Deliberate faults.** Each executor saw each of its own device cases fail once on a fault
planted in what the case checks, then undid it (the plans' Progress sections list them).
One exception: the app's "saved files carry nothing" case passed with a do-nothing
stripper wired in, because nothing upstream of the stripper writes metadata on these
devices; a JVM test now names the binding. Then an agent that wrote none of the code or the
checks planted twelve faults, one on each output path, in a copy of the tree: eight were
caught, and four passed every check (a reduction one halving short, the save folder's name
changed, a join cell drawn into the wrong rectangle, an undo history cut to one step); each
of the four now has a case that catches it.

**Looked at, not measured.** The screens were looked at on the release build at phone
portrait and landscape and on the tablet, light and dark, by the polish task and by the
build's orchestrating agent; the pictures in the README were looked at by the release task
before they went in. Whether colours look the same after saving is judged by eye beyond a
pixel comparison of a round trip. Left on purpose as matters of taste: the home screen's
actions sit at the bottom in portrait; a join of nine shows a handle on every seam (about
24); the top bar keeps its full height in phone landscape.

**Not verified.**

- **A real tablet.** The operator's tablet was never connected; a Pixel Tablet emulator
  stood in for it, so how the app looks and feels on that tablet is unknown.
- **Android 11 to 15, and phones from other makers.** The emulators run Android 10 and 16;
  the phone runs Android 17.
- **Real fingers.** Every gesture was driven by scripted input. Two-finger gestures and how
  any gesture feels under a finger were not tried by hand.
- **HEIC from a real camera.** Opening, previewing and saving were tested on one HEIC the
  emulator made with its own encoder. A camera HEIC, rotation stored inside a HEIC, a
  device that cannot decode HEIF, and a HEIC's metadata report on a device were not.
- **Sharing into real apps, and real upload limits.** A share was read by a test receiver,
  not by another app; no site's upload limit was tried.
- **The release APK's own speed.** Drag speed was measured on non-debuggable test builds on
  the phone, not on the minified release APK.
- **Smaller gaps:** a PNG or WebP over 100 MP; Android 10 beyond the smoke pass; other font
  sizes and TalkBack; the system picker after a rotation; a cancel that lands just as a
  save is published.

**Reviewed, and looked at by others.** The code was reviewed by Codex CLI (model
`gpt-6.3-astra`, as its own header reported) in three requests, each on a copy of the
source, tests and design, read-only; it ran no build and no device. The first round looked
for defects and made 11 findings, all confirmed by reading the code: 9 were repaired in one
batch, 2 kept as limits. The confirmation round found 6 repairs fixed, 4 partly fixed, 4
regressions caused by the repairs and 2 things outside them; two of those were blocking (a
text draft that Undo could bring back, and halving a picture with an odd side) and were
repaired once more, and the third request confirmed both fixed with no regression, adding
2 more findings outside the repairs. Counted once: 11 defects there from the start, 9
repaired; 2 repairs that were incomplete or broke something beside them, repaired a second
time; and 1 further defect of the same family found during the repairs and repaired (a
resized picture's last row or column partly painted when the size rounded up). Everything
not repaired is in "Known limits". Before the review, a tester who saw no code used the
signed release build on an emulator for 47 minutes with generated pictures; 28 of its
items were repaired.

## Known limits

**Saving and file size**

- The size limit is found by trying at most seven qualities. On a picture whose file size
  does not rise steadily with quality, it can settle on a lower quality than the highest
  that would fit, or offer a smaller picture where an untried quality would have fitted.
  This was seen only on nearly flat made-up pictures. The file is never over the limit, and
  the size and quality shown are those saved.
- Sizes are decimal: 1 KB is 1,000 bytes.
- Saved pictures are capped at 64 megapixels; a join or resize that would pass it is scaled
  to fit, and the save sheet says so first.
- Ultra HDR is not kept: edited and cleaned Pixel photos are standard dynamic range.
- If Android closes the app in the background after a save, the editor, the edits, the
  undo history and the saved file come back, but the finished save sheet with its Share
  button does not.
- A save cancelled at the last moment can leave a file in the app's own cache; it is
  emptied the next time the app starts.
- **File names.** The save sheet refuses `/ \ : * ? " < > |`, control characters, a name
  that starts or ends with a dot, more than 120 characters and more than 200 bytes (a
  letter outside A to Z takes 2 to 4 bytes); Save stays off until the name is fixed, and an
  empty field saves under the default name. A name already in `Pictures/Photo Bench` is
  never overwritten: the copy becomes `name (1)`, and the result line names what was stored.
  A name you are typing is kept through a turn of the device but not if Android closes the
  app. Typing `.jpg` yourself is not removed by the sheet; the saver puts the format's own
  suffix in its place.
- In phone landscape with the keyboard up, the save panel shows the name and Save in one
  row, and you may have to scroll it to see the rest.
- Some keyboards may still offer word suggestions in the name field, though the app asks
  for none.

**Markup**

- In phone landscape the keyboard covers most of the picture while you type a text, until
  Done.
- **Circles.** A circle cannot be made larger than the part of the picture on screen, and
  its handle cannot shrink it below a small minimum. A circle cropped wholly away is gone
  from the screen and from the file, as any mark is. A later flip, turn or unlocked resize
  treats a circle as paint: an unlocked resize stretches it into an oval. Where two rings
  cross, a tap picks the nearer ring, then the smaller; with Text chosen, a tap inside a
  ring starts a text instead of selecting the ring.
- "Reset crop" in Crop & turn brings earlier text back upright and unmirrored where it was;
  lines, arrows, freehand and circles stay as they are on the picture.
- **Reset** (the editor's and the join's) asks nothing first: one Undo brings the edits
  back, and Redo is cleared, as after any new step. The tool you have open stays open, and
  in Crop & turn the shape chip is not set back to Free. A picture flipped twice counts as
  unedited, so Reset is off although Undo has two steps.
- Two things at once: pressing Save in the instant after dragging a text can save its old
  position; pressing Undo with another finger while the size slider is still held puts back
  what was undone when the slider is let go.
- A stroke started at the very left or right edge of the screen, outside the strip the app
  can keep from Android's back gesture, goes back instead of drawing.

**Joins**

- "Trim empty space" in Fill mode offers a blank margin only if part of it is visible in
  the cell. At the very edge of what is visible (a band a pixel or two wide) its first
  estimate can be wrong either way: a margin with one visible column may not be offered,
  and one that turns out wholly hidden may still be trimmed.
- Cancelling "Apply" while it is still measuring and applying again at once can let Next
  through before the second trim lands; a picture still being added when Apply is pressed
  can be dropped by the trim (Undo brings the join back). "This join" is offered for a seam
  with no blank margin and then does nothing.
- In Fill mode a seam handle moves less than the finger.
- In a tight join, a row with fewer pictures is taller.
- **End handles.** A row has them at its left and right ends, a column at its top and
  bottom, a grid on every outer edge; an edge that faces an empty slot (a short last row)
  has none, so use that picture's own crop. A handle shows only where the edge is at least
  24 dp long on screen and the picture at least 16 dp deep, and only where it can still
  move; otherwise the screen says "Zoom in to reach the handles of small pictures". A trim
  always keeps at least 10% of the picture's side or 24 dp on screen, whichever is more.
  After an edge is dragged to that floor at fit, the picture's opposite handle hides until
  you zoom in. In Fill mode an end handle, like a seam handle, moves less than the finger.
- A 3x3 join on a phone shows four handles a picture, 36 in all, crowded most of all in
  landscape; where touch targets overlap the nearest wins, so a drag near a narrow picture
  can trim its neighbour.
- Reset in a join is off while a trim panel is measuring or applying.

**Remove metadata**

- The file name is kept (with `_clean` added) when the picture comes with one, and camera
  file names carry the date and time the photo was taken; the screen says so. A picture
  chosen in the photo picker comes without a name and gets a dated one. There is no name
  field here (the save sheet's is for edits and joins); copies in one run that would share
  a name are numbered ` (1)`, ` (2)`.
- **Android hides a picture's location from the app** (architecture.md D-37). Android gives
  an app without the location permission a copy of the picture with every GPS value set to
  zero, through the photo picker and through a share alike, and it blanks an XMP packet it
  cannot parse, or only its GPS parts. Photo Bench asks for no such permission (asking would
  add a runtime permission against its no-permission promise; whether it would even lift
  the hiding for picker pictures was not checked). So the viewer shows "Location: In the
  file, but Android hid it from this app" instead of coordinates, says "Hidden by Android"
  or "Partly hidden by Android" for a blanked packet, and shows real coordinates only when
  Android passes them on. Clean copies are not affected: the location is removed either way.
- **The viewer** shows what the app can read and lists, by name and size only, what it
  does not decode (content credentials, an Ultra HDR gain map, maker notes, a thumbnail,
  unknown data). Values longer than 500 characters are cut, an XMP packet at 20,000; at
  most 2,000 fields and 200 blocks are listed, and a damaged or cut file says it could not
  be read to the end. A HEIC is read only through Android's own reader, and the viewer says
  that a HEIC may carry more. Values cannot be selected or copied.
- HEIC cannot be cleaned without re-encoding: the app offers a JPEG copy at quality 95
  instead. A HEIC wider or taller than the app allows is reduced, and the notice names the
  64 MP limit as the reason.
- If Android closes the app, restores it, and closes it again while the restored batch is
  still being read, the later pictures' "saved" state can be lost; the clean copies
  themselves are in the gallery.
- Animated WebP: every frame's image data is kept and anything else inside a frame is
  dropped. That was tested on the PC only; no device case decodes an animated WebP after a
  clean.

**Everywhere**

- Straightening a 50 MP photo runs a little slower than the build's own target: a median
  of 10 ms a frame on the Pixel 9 Pro XL against 8.3 ms (one frame at 120 Hz). That is
  about 100 frames a second, with no frame over 36 ms; whether it feels right under a
  finger has not been tried ("What was checked", above).
- The picture looks soft when zoomed far in: the screen shows a reduced copy, while the
  saved file is made from the original.
- Both share targets show the same icon in Android's share sheet; their labels tell them
  apart.
- A colour chosen outside the palette shows no selected swatch.
- The app's own licence line names the main libraries; [THIRD_PARTY_NOTICES.md](../THIRD_PARTY_NOTICES.md)
  lists all 110 modules.
- A PNG or WebP over 100 megapixels is reduced by skipping pixels, which can alias; not
  tried on a real file of that size.
- No test photo was stored sideways, so turning a photo by its EXIF orientation was checked
  on generated files only. Wide-gamut (Display P3) colour was checked only with a picture
  made in code.
- Nothing of version 1.1 has run on a real phone or a real tablet (see "Devices for 1.1").

**Found by the 1.1 review and left as limits**

Each needs an unusual file, a crafted file or a zoomed and panned layout; none was seen in
ordinary use.

- In a HEIC, a GPS version field that cannot be printed shows as control characters.
- A HEIC's XMP written in UTF-16 is marked "Partly hidden by Android" although Android hid
  nothing.
- In a HEIC's partly blanked XMP, text inside a CDATA section that looks like the start or
  end of an XMP packet is left out of what the viewer shows.
- A crafted HEIC with about 16 MB of XMP made of alternating zero bytes is expanded to about
  168 million characters while its card is prepared, which can run the app out of memory on
  the Remove metadata screen. The original file is never written. Not tried on a device.
- An outlined circle cropped so that only the edge of its stroke shows, with its centre line
  wholly outside the crop, has no handle; in one such crop an inward drag can make the
  circle larger, up to the minimum size.
- The "Zoom in to reach the handles of small pictures" line can count a handle that no zoom
  up to 8x makes usable (a very thin picture in a row, such as 50 x 1000 pixels).
- In a zoomed and panned grid with a picture at the screen's edge, the strips kept from the
  back gesture are counted roughly (a round touch target as a square), and a visible top
  handle can be left without its strip.
- Compressed XMP in a PNG past the viewer's field limit is still unpacked, up to about
  32 MiB of work; a cut-off PNG whose only readable XMP text is blank is called empty on the
  card.
- In a crafted JPEG, overlapping pieces of extended XMP can make the packet look complete.
- An XMP packet written in UTF-16 (JPEG's XMP is UTF-8 by its specification) is called
  "partly hidden"; an XMP packet made wholly of zero bytes (as Android leaves one it hid)
  and kept only in the TIFF XMP field is not named on the card.
- With ExifInterface's debug logging switched on through a developer property over adb,
  Android's own reader writes every value of a HEIC it reads to the log. Ordinary use does
  not set that property, and the 1.0 HEIC report used the same reader.
- A picture whose own name starts with a dot after a space (such as `. .a.jpg`) gets a
  default name that starts with a dot: the name field refuses it, and an emptied field falls
  back to it.

**Matters of taste, left for the operator**

Each was looked at and left as it is on purpose; any of them is a small change if wanted.

- The straighten ruler's direction (which way a drag tilts the picture).
- "Limit file size" starts off each time the save sheet opens (the size is not carried from
  one picture to the next; the format and quality are).
- In portrait the save sheet leaves an empty band under its controls; closing it would need
  the sheet to grow with its content.
- The portrait markup panel is only a little tighter than in 1.0; more would make the
  picture jump between mark kinds.
- From 1.0: the home screen's actions sit at the bottom in portrait; the top bar keeps its
  full height in phone landscape.

## Pictures in the screenshots

The stills and the moving picture are of version 1.1.0, taken on the phone emulator
(1080x2400) and the tablet emulator (2560x1600) with the status bar in Android's demo mode,
from the signed release build of gate run 3 (commit `9883c17`). The shipped file was built
later from a tree whose only change is how a HEIC's hidden location is listed, which no still
shows. The home screen still is from 1.0.0; that screen did not change. The photographs in
them are public domain; the photographs themselves are not in this repository. The copies
were scaled to 4000 pixels on their long side, which also dropped their metadata. The
metadata viewer and the Remove metadata stills show the Lake McDonald photograph as
downloaded, unscaled, with the metadata it was published with on Wikimedia Commons (camera,
lens, dates, settings and serial numbers, the photographer's credit, editing history; it
holds no location). Nothing in them is made up and no real person's location is shown.

| Shown | Source | Author or institution | Licence |
|---|---|---|---|
| Lake McDonald at sunrise, Glacier National Park (straighten, crop and Reset, the moving picture, the metadata viewer and Remove metadata) | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Lake_McDonald_Sunrise_4_12_16_(26171445740).jpg) | National Park Service, Glacier National Park; photo by Jacob W. Frank | Public domain, `{{PD-USGov-NPS}}`: a work of a National Park Service employee made in the course of official duties |
| The Joseph P. Kinneary U.S. Courthouse, Columbus, Ohio (circles and markup, the save sheet with a name) | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Exterior,_Joseph_P._Kinnerary_U.S._Courthouse,_Columbus,_Ohio_LCCN2010719605.jpg) (Library of Congress, LCCN 2010719605) | Carol M. Highsmith, Carol M. Highsmith Archive, Library of Congress | Public domain, `{{PD-Highsmith}}`: the photographer placed her photographs in the public domain |
| Arches National Park, a red rock overhang, a sandstone fin and desert scrub (the joins) | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Arches_National_Park_(35303679382).jpg) | National Park Service; photo by M. Reed | Public domain, `{{PD-USGov-NPS}}` |
| Arches National Park, slickrock and balanced rocks framed by an arch (the joins) | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Arches_National_Park_(35430398476).jpg) | National Park Service; photo by M. Reed | Public domain, `{{PD-USGov-NPS}}` |
| Arches National Park, a low arch glowing orange (the joins) | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Arches_National_Park_(34660651503).jpg) | National Park Service; photo by M. Reed | Public domain, `{{PD-USGov-NPS}}` |

## The checklist for the phone and tablet

What to try by hand on the real phone and tablet is in
[the run log's closeout](RUN_LOG.md#closeout).

## Build cost

### Version 1.1.0

Figures as of 2026-12-18 11:11, when this section was written: the last gate run over the closeout
commit, the tag and the push are not in them.

| | |
|---|---|
| Started | 2026-12-18 06:54, when the operator's request for version 1.1 was read (run log, "Version 1.1 (DC-01)") |
| Active time | 4 h 17 min from the request to this section, all active. The operator answered four questions by 06:57, while the code was being read; nothing after that |
| The operator's part | One message with five requests, and four answers; nothing after them |
| Models | `claude-opus-5-5` orchestrating (the design change, the briefs, every check of a report, the commits, the triage of the reviews) and for 25 subagents; `claude-sonnet-5-5` for 4; `claude-haiku-5-5` for 1, started by an executor. Reviewed by Codex CLI on `gpt-6.3-astra` in 3 requests (on the operator's OpenAI subscription, in no figure here) |
| API responses | 2,477 |
| Output tokens | 1,884,513 |
| Input tokens | 5,088 uncached, 8,210,194 written to cache, 509,154,552 read from cache |
| Metered cost | $180.78: the session meter read $612.28 at 2026-12-18 11:11 and $431.50 at the 1.0.0 closeout (03:28); it was not read when 1.1 started, so the figure also holds the 1.0.0 closing report and anything else between 03:28 and 06:54. The meter counts the main session and its subagents |
| Weekly meter | 6% at this section (it was reset after the 1.0.0 closeout's 74%) |

**By stage**, from the run log's clock lines:

| Stage | Minutes | What it covers |
|---|---:|---|
| The design change | 21 | The request read, four questions, design 2 written and tagged, the foundation's new contracts (06:54 to 07:15) |
| The parallel tasks | 25 | Eight executors on the five additions, each task checked and committed (07:18 to 07:43) |
| Integration | 56 | The app wired and checked end to end, five planted faults (07:44 to 08:40) |
| Gate and the stranger's pass | 43 | A gate run; 38 minutes of use of the release build by a tester who saw no code (08:41 to 09:24) |
| Repairs and polish from the stranger | 25 | Eight owners in parallel, each checked and committed (09:24 to 09:49) |
| The picker investigation, a gate, review round 1 | 23 | What Android hands the app (D-37); 9 minutes of review (09:49 to 10:12) |
| Review repairs | 12 | Six owners, ten findings (10:12 to 10:24) |
| Confirmation, the reserve and its confirmation | 38 | Two more requests to the reviewer, one repair, two gate runs (10:24 to 11:02) |
| Release and closeout | 9 | The APK, stills, release checks, two smoke passes, this page (11:02 on) |

**By agent**, from Claude Code's own transcripts between 06:54 and 11:11, each API response
counted once:

| Agent | Model | API responses | Input (uncached) | Output | Cache writes | Cache reads | First to last response |
|---|---|---:|---:|---:|---:|---:|---:|
| Main session | `claude-opus-5-5` | 257 | 582 | 160,176 | 528,463 | 61,949,270 | 257 min |
| Subagent: T00 v1.1 foundation | `claude-opus-5-5` | 65 | 130 | 107,145 | 359,236 | 17,664,177 | 18 min |
| Subagent: T13 v1.1 icons | `claude-sonnet-5-5` | 28 | 56 | 25,744 | 157,287 | 3,610,951 | 4 min |
| Subagent: T02 v1.1 metadata lister | `claude-opus-5-5` | 41 | 82 | 109,835 | 273,843 | 8,590,092 | 17 min |
| Subagent: T04 v1.1 imaging fixes | `claude-opus-5-5` | 36 | 74 | 46,081 | 183,440 | 5,540,463 | 11 min |
| Subagent: T05 v1.1 editor Reset | `claude-opus-5-5` | 59 | 118 | 35,083 | 198,544 | 9,767,902 | 11 min |
| Subagent: T06 v1.1 circle markup | `claude-opus-5-5` | 84 | 172 | 89,028 | 298,232 | 19,470,227 | 21 min |
| Subagent: T07 v1.1 join ends, Reset | `claude-opus-5-5` | 74 | 148 | 58,959 | 292,785 | 16,225,689 | 17 min |
| Subagent: T08 v1.1 rename on save | `claude-opus-5-5` | 78 | 156 | 61,263 | 265,090 | 15,647,086 | 19 min |
| Subagent: T09 v1.1 metadata viewer | `claude-opus-5-5` | 102 | 216 | 93,714 | 319,055 | 24,940,853 | 25 min |
| Subagent: Android 10 MediaProvider naming | `claude-haiku-5-5` | 7 | 14 | 15,276 | 136,566 | 388,851 | 2 min |
| Subagent: T10 v1.1 integration | `claude-opus-5-5` | 149 | 298 | 94,169 | 390,639 | 44,821,243 | 55 min |
| Subagent: Stranger's pass on v1.1 | `claude-opus-5-5` | 290 | 580 | 95,895 | 249,806 | 49,827,224 | 38 min |
| Subagent: T07 v1.1 fixes and polish | `claude-opus-5-5` | 70 | 140 | 54,503 | 302,968 | 15,473,337 | 15 min |
| Subagent: T06 v1.1 fixes and polish | `claude-opus-5-5` | 63 | 126 | 60,896 | 247,306 | 11,936,662 | 16 min |
| Subagent: T05 v1.1 fixes and polish | `claude-opus-5-5` | 73 | 146 | 55,524 | 271,881 | 15,467,624 | 19 min |
| Subagent: T08 v1.1 polish | `claude-opus-5-5` | 78 | 158 | 50,386 | 239,780 | 14,248,253 | 22 min |
| Subagent: T09 v1.1 fixes and polish | `claude-opus-5-5` | 104 | 216 | 67,462 | 264,642 | 20,726,765 | 24 min |
| Subagent: T02 v1.1 polish of the lister | `claude-opus-5-5` | 68 | 136 | 65,197 | 263,298 | 14,379,433 | 15 min |
| Subagent: T13 v1.1 icon polish | `claude-sonnet-5-5` | 52 | 106 | 40,369 | 189,252 | 7,627,061 | 12 min |
| Subagent: T10 v1.1 About wording | `claude-sonnet-5-5` | 69 | 138 | 33,492 | 212,430 | 10,945,318 | 15 min |
| Subagent: Photo Picker metadata check | `claude-opus-5-5` | 79 | 160 | 36,711 | 164,827 | 10,535,740 | 13 min |
| Subagent: T02 repair: redacted GPS and XMP | `claude-opus-5-5` | 58 | 120 | 66,102 | 238,889 | 10,481,983 | 14 min |
| Subagent: T09 review repairs 1-3 | `claude-opus-5-5` | 61 | 126 | 54,914 | 184,793 | 9,030,439 | 12 min |
| Subagent: T08 review repair 3 | `claude-opus-5-5` | 42 | 84 | 26,939 | 143,537 | 5,097,517 | 8 min |
| Subagent: T06 review repair 4 | `claude-opus-5-5` | 45 | 90 | 35,585 | 198,434 | 7,424,110 | 10 min |
| Subagent: T07 review repairs 5-6 | `claude-opus-5-5` | 58 | 116 | 43,419 | 196,435 | 8,929,646 | 11 min |
| Subagent: T05 review repair 10 | `claude-sonnet-5-5` | 26 | 52 | 20,948 | 176,995 | 3,599,756 | 7 min |
| Subagent: T12 release 1.1.0 | `claude-opus-5-5` | 174 | 370 | 102,686 | 812,446 | 50,537,560 | 44 min |
| Subagent: Extract v1.1 limits from plans | `claude-opus-5-5` | 25 | 52 | 24,340 | 242,118 | 3,915,184 | 4 min |
| Subagent: T09 reserve repair: HEIC redaction | `claude-opus-5-5` | 62 | 126 | 52,672 | 207,177 | 10,354,136 | 16 min |
| **All agents** | `claude-opus-5-5` | 2,295 | 4,722 | 1,748,684 | 7,337,664 | 482,982,615 | |
| **All agents** | `claude-sonnet-5-5` | 175 | 352 | 120,553 | 735,964 | 25,783,086 | |
| **All agents** | `claude-haiku-5-5` | 7 | 14 | 15,276 | 136,566 | 388,851 | |
| **The run** | all models | 2,477 | 5,088 | 1,884,513 | 8,210,194 | 509,154,552 | |

### Version 1.0.0

Figures as of 2026-12-18 03:26, when this section was written: the last gate run over the
closeout commit, the tag and the push are not in them.

| | |
|---|---|
| Started | 2026-12-17 16:36, from the run log |
| Elapsed | 10 h 50 min from the brief to this section |
| Active time | 650 minutes: the operator's one wait (the design approval, four minutes) was worked through, so nothing comes out. No ceiling was set |
| The operator's part | The brief; no opening question (the brief settled them); the design approved at 17:12 after four minutes; nothing after it |
| Models | `claude-fable-5-2` orchestrating (the design, the briefs, every check of a report, the commits, the triage of the review); `claude-opus-5-5` for the planners, the executors, the stranger's pass, the planted-fault pass, polish and the release task; `claude-sonnet-5-5` for two one-item repairs |
| API responses | 3,949 |
| Output tokens | 4,833,891 |
| Input tokens | 8,178 uncached, 16,441,633 written to cache, 1,147,136,456 read from cache |
| Metered cost | $431.50, read from Claude Code's session meter (its usage log) at 2026-12-18 03:26 |
| What the meter covers | Not established: whether it holds the subagents' usage as well as the main session's was not determined |
| Weekly meter | 53% at the start, 74% at the closeout |

**By stage**, from the run log's progress lines, by the clock:

| Stage | Minutes | What it covers |
|---|---:|---|
| Opening set and design | 36 | The machine and the stack looked at, a prototype on the phone, the design written and approved (16:36 to 17:12) |
| Plans and reconciliation | 35 | Five planners writing the plan bodies; their contract requests folded into the foundation plan |
| Foundation | 63 | The build files, the contracts, the test support, the scripts, up to the point the parallel tasks could start (its tail ran beside them) |
| The parallel tasks | 129 | Two waves of five executors, each task checked and committed, the gate after each wave |
| Integration and its checks | 79 | The app module, the first runs on the real phone, the frame-time benches rebuilt as non-debuggable builds, the gate |
| The stranger's pass, the planted faults and their repairs | 122 | 47 minutes of use by a tester who saw no code; twelve planted faults; 28 items and four check gaps repaired; the gate split over two emulators |
| Polish | 79 | One executor for 62 minutes, then the gate (one run lost to an emulator that stopped) |
| Review rounds and repairs | 68 | Three requests to the reviewer (11, 7 and 2 minutes), nine repairs, two repaired again, three gate runs |
| Release and closeout | 39 | The release tools' second part, the APK, pictures and documents, the smoke passes, three runs of the phone suite, the gate over the candidate, this page |

**By agent**, from Claude Code's own transcripts, each API response counted once:

| Agent | Model | API responses | Input (uncached) | Output | Cache writes | Cache reads | First to last response |
|---|---|---:|---:|---:|---:|---:|---:|
| Main session | `claude-fable-5-2` | 425 | 992 | 475,320 | 1,254,818 | 190,334,151 | 648 min |
| Subagent: PF-1 phone memory prototype | `claude-opus-5-5` | 40 | 82 | 68,844 | 167,968 | 4,584,524 | 17 min |
| Subagent: Plan T01 T02 T03 core | `claude-opus-5-5` | 33 | 70 | 145,707 | 392,333 | 6,679,667 | 23 min |
| Subagent: Plan T05 T06 editor markup | `claude-opus-5-5` | 20 | 40 | 102,230 | 307,262 | 2,758,349 | 17 min |
| Subagent: Plan T07 T08 T09 screens | `claude-opus-5-5` | 17 | 34 | 78,785 | 269,735 | 2,133,395 | 13 min |
| Subagent: Plan T00 foundation | `claude-opus-5-5` | 32 | 70 | 302,541 | 1,840,877 | 8,419,555 | 45 min |
| Subagent: Plan T04 T10 T12 | `claude-opus-5-5` | 37 | 76 | 184,505 | 575,610 | 8,686,799 | 30 min |
| Subagent: Execute T00 foundation | `claude-opus-5-5` | 177 | 362 | 342,844 | 562,144 | 65,303,588 | 74 min |
| Subagent: Align plans with final contracts | `claude-opus-5-5` | 98 | 198 | 203,043 | 549,685 | 37,728,144 | 31 min |
| Subagent: Execute T01 geometry | `claude-opus-5-5` | 46 | 92 | 137,757 | 251,046 | 8,851,438 | 25 min |
| Subagent: Execute T02 meta | `claude-opus-5-5` | 57 | 114 | 144,507 | 287,023 | 12,608,045 | 24 min |
| Subagent: Execute T03 join layout | `claude-opus-5-5` | 78 | 164 | 129,609 | 284,919 | 15,222,750 | 29 min |
| Subagent: Execute T04 imaging | `claude-opus-5-5` | 113 | 226 | 167,388 | 375,694 | 29,991,871 | 37 min |
| Subagent: Execute T13 shared UI | `claude-opus-5-5` | 141 | 282 | 178,988 | 435,569 | 41,009,327 | 45 min |
| Subagent: T00 follow-up fixes | `claude-opus-5-5` | 84 | 170 | 72,627 | 300,624 | 17,866,614 | 17 min |
| Subagent: Execute T05 editor | `claude-opus-5-5` | 133 | 268 | 182,856 | 487,207 | 46,053,741 | 46 min |
| Subagent: Execute T06 markup | `claude-opus-5-5` | 133 | 266 | 170,388 | 449,206 | 43,814,933 | 43 min |
| Subagent: Execute T07 join screen | `claude-opus-5-5` | 109 | 222 | 155,199 | 431,766 | 34,183,598 | 42 min |
| Subagent: Execute T08 save sheet | `claude-opus-5-5` | 148 | 298 | 151,976 | 474,789 | 48,015,908 | 56 min |
| Subagent: Execute T09 clean flow | `claude-opus-5-5` | 130 | 264 | 119,289 | 345,726 | 33,464,833 | 63 min |
| Subagent: T13 follow-up: drag end position | `claude-opus-5-5` | 65 | 132 | 56,911 | 200,091 | 10,796,207 | 15 min |
| Subagent: Execute T10 integration | `claude-opus-5-5` | 166 | 338 | 185,360 | 512,681 | 58,180,964 | 64 min |
| Subagent: T00 follow-up: non-debuggable benches | `claude-opus-5-5` | 47 | 96 | 40,182 | 217,344 | 8,724,849 | 11 min |
| Subagent: Stranger's-eyes pass on release build | `claude-opus-5-5` | 323 | 658 | 101,630 | 595,232 | 113,875,515 | 49 min |
| Subagent: T00 follow-up: gate under budget | `claude-opus-5-5` | 47 | 98 | 40,329 | 182,708 | 6,688,318 | 14 min |
| Subagent: Planted-fault pass on a copy | `claude-opus-5-5` | 160 | 322 | 84,929 | 326,465 | 39,654,017 | 61 min |
| Subagent: Fixes: markup and editor | `claude-opus-5-5` | 127 | 260 | 97,070 | 361,320 | 32,075,746 | 31 min |
| Subagent: Fixes: join and imaging | `claude-opus-5-5` | 115 | 234 | 81,279 | 359,105 | 28,614,790 | 25 min |
| Subagent: Fixes: save, clean and app | `claude-opus-5-5` | 159 | 330 | 125,130 | 479,991 | 53,407,876 | 57 min |
| Subagent: Execute T11 polish | `claude-opus-5-5` | 217 | 448 | 110,100 | 419,637 | 59,865,894 | 62 min |
| Subagent: T12 part A: release tools | `claude-opus-5-5` | 55 | 110 | 65,243 | 229,600 | 9,121,351 | 16 min |
| Subagent: T02 repair R1 WebP frames | `claude-opus-5-5` | 23 | 46 | 19,092 | 123,420 | 2,577,527 | 4 min |
| Subagent: T06 repair R2 stale text draft | `claude-opus-5-5` | 36 | 74 | 27,040 | 282,164 | 4,299,801 | 36 min |
| Subagent: T04 repairs R4 R11 imaging | `claude-opus-5-5` | 51 | 106 | 53,135 | 527,681 | 7,579,455 | 40 min |
| Subagent: T05 repair R5 turn after resize | `claude-sonnet-5-5` | 22 | 46 | 18,029 | 298,210 | 2,461,623 | 14 min |
| Subagent: T07 repairs R6 R7 join | `claude-opus-5-5` | 32 | 64 | 29,468 | 147,195 | 4,133,079 | 5 min |
| Subagent: T09 repairs R8a R10 clean | `claude-opus-5-5` | 35 | 70 | 27,013 | 150,151 | 4,734,809 | 5 min |
| Subagent: T10 repair R8b clean session | `claude-sonnet-5-5` | 27 | 54 | 40,247 | 196,370 | 4,040,255 | 7 min |
| Subagent: T00 repair R4b exact output map | `claude-opus-5-5` | 23 | 46 | 18,919 | 127,405 | 2,518,241 | 4 min |
| Subagent: T12 part B: APK, pictures, documents | `claude-opus-5-5` | 135 | 288 | 77,204 | 363,415 | 32,942,458 | 19 min |
| Subagent: Extract limits from plans | `claude-opus-5-5` | 15 | 32 | 9,539 | 153,613 | 1,462,130 | 2 min |
| Subagent: Read gestures from code | `claude-opus-5-5` | 17 | 36 | 11,639 | 143,834 | 1,670,321 | 2 min |
| **All agents** | `claude-fable-5-2` | 425 | 992 | 475,320 | 1,254,818 | 190,334,151 | |
| **All agents** | `claude-opus-5-5` | 3,474 | 7,086 | 4,300,295 | 14,692,235 | 950,300,427 | |
| **All agents** | `claude-sonnet-5-5` | 49 | 100 | 58,276 | 494,580 | 6,501,878 | |
| **The run** | all models | 3,949 | 8,178 | 4,833,891 | 16,441,633 | 1,147,136,456 | |

**How to read these.**

- The last column is each agent's first response to its last. Agents ran side by side, and
  several were called back later (their rows span the gap), so the spans overlap and do
  not add up to the build's time: the times above are the run log's.
- "The run" counts the main session and every subagent. Two of the subagents (the last
  two rows above the totals) were started by the release executor itself, to read the
  plans and the code for the two documents.
- The reviewer is not in these figures: Codex CLI is another service, and its three
  requests ran on its own account (it reported 336,574 tokens for the first).
- Not counted either: the machine's own work (the gate and check runs, four to six
  emulators), and the operator's time writing the brief.
- The metered cost is what Claude Code's meter showed at API prices. On a subscription it
  is an estimate of what the same usage would cost through the API, not a charge.
