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
