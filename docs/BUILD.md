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
node tools/release-check.mjs docs/release/photo-bench-1.0.0.apk --on phone4 --task T12   # the release file's four checks; about 10 s
node tools/notices.mjs --check          # THIRD_PARTY_NOTICES.md matches the build; a few seconds
node tools/docs-check.mjs               # every link and picture in README.md and this page resolves
```

**The release file.** [`docs/release/photo-bench-1.0.0.apk`](release/photo-bench-1.0.0.apk):
3,040,047 bytes, SHA-256
`dce8155002a4d4cad30f464576b4a75e5d2a86c89c16e21f6309b4ae5d1c5d3b`, version 1.0.0
(versionCode 1), package `com.highsierralabs.photobench`. It was built by
`:app:assembleRelease` from commit `6dee13999945175e84bfbb676d984289a594f3eb` with a clean
working tree, and arrived in the repository in a later commit (a file cannot be inside the
commit it was built from). R8 shrinks it; it needed no keep rules. Building again from the
same commit gives a working, signed APK; it is not claimed byte for byte the same (a second
build in the same build folder, with every task up to date, did give the same bytes).

**Signing.** The release key is outside the repository, in a `.keystores/photo-bench`
folder in the user's home folder (`keystore.properties` there names the keystore and its
alias; the build also takes `-Ppb.keystoreProperties=<file>` or four `PHOTO_BENCH_*`
environment variables). The certificate's SHA-256 is
`f474626d0fcb12b0079d0c9e685c5408d29953e38b13c97c7f5183efc1cd596b`. **Without a backup of
that folder, no update can ever be installed over version 1.0.0**: Android accepts an
update only when it is signed with the same key, so a new key means uninstalling first.

**Installing it.** Open the APK on the phone or tablet and allow the install, or
`adb install docs/release/photo-bench-1.0.0.apk`. There is no Play Store listing.

## What was checked, and what was not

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
  12), during integration. The last release smoke runs: Filled in at the closeout.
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

**Markup**

- In phone landscape the keyboard covers most of the picture while you type a text, until
  Done.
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
- A join of nine shows a handle on every seam (about 24); on small cells some stay hidden
  until you zoom in.
- In a tight join, a row with fewer pictures is taller.

**Remove metadata**

- The file name is kept (with `_clean` added), and camera file names carry the date and time
  the photo was taken; the screen says so.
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

## Pictures in the screenshots

The stills and the moving picture were taken from the release APK on the phone emulator
(1080x2400) and the tablet emulator (2560x1600), with the status bar in Android's demo mode.
The photographs in them are public domain; the photographs themselves are not in this
repository. Two copies were changed for the screenshots: each was scaled to 4000 pixels on
its long side, and `horizon-lake` was given a made-up EXIF block (a camera name, a date and
a GPS position near the lake, all fabricated) for the Remove metadata still.

| Shown | Source | Author or institution | Licence |
|---|---|---|---|
| Lake McDonald at sunrise, Glacier National Park (straighten, crop, the moving picture, Remove metadata, the join) | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Lake_McDonald_Sunrise_4_12_16_(26171445740).jpg) | National Park Service, Glacier National Park; photo by Jacob W. Frank | Public domain, `{{PD-USGov-NPS}}`: a work of a National Park Service employee made in the course of official duties |
| The Joseph P. Kinneary U.S. Courthouse, Columbus, Ohio (markup, the save sheet) | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Exterior,_Joseph_P._Kinnerary_U.S._Courthouse,_Columbus,_Ohio_LCCN2010719605.jpg) (Library of Congress, LCCN 2010719605) | Carol M. Highsmith, Carol M. Highsmith Archive, Library of Congress | Public domain, `{{PD-Highsmith}}`: the photographer placed her photographs in the public domain |
| Arches National Park, a red rock overhang, a sandstone fin and desert scrub (the join) | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Arches_National_Park_(35303679382).jpg) | National Park Service; photo by M. Reed | Public domain, `{{PD-USGov-NPS}}` |
| Arches National Park, slickrock and balanced rocks framed by an arch (the join) | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Arches_National_Park_(35430398476).jpg) | National Park Service; photo by M. Reed | Public domain, `{{PD-USGov-NPS}}` |
| Arches National Park, a low arch glowing orange (the join) | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Arches_National_Park_(34660651503).jpg) | National Park Service; photo by M. Reed | Public domain, `{{PD-USGov-NPS}}` |

## The checklist for the phone and tablet

What to try by hand on the real phone and tablet is in
[the run log's closeout](RUN_LOG.md#closeout).

## Build cost

Filled in at the closeout.
