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
node scripts/gate.mjs                   # the whole gate, below; 16 to 18 min at 1.6.0 with three phone emulators
node scripts/check-task.mjs T04 --device --on phone3 --class com.highsierralabs.photobench.imaging.SolidLeakLargeJpegTest --arg pb.leak=1   # 1.6's release check on large JPEGs, outside the gate; about 3 min
node scripts/device-suite.mjs --avd tablet --smoke | --avd api29 --smoke | --phone   # the release smoke passes and the phone suite
node tools/release-check.mjs docs/release/photo-bench-1.6.0.apk --on phone4 --task T12   # the release file's four checks; about 10 s
node tools/release-check.mjs docs/release/photo-bench-1.5.0.apk --on phone4 --task T12   # the same for 1.5.0 (the release is read from the file name), 1.4.3 and every earlier one
node tools/release-check.mjs --selftest # the check's own parsing and judging against recorded and edited tool output
node tools/notices.mjs --check          # THIRD_PARTY_NOTICES.md matches the build; a few seconds
node tools/docs-check.mjs               # every link and picture in README.md and this page resolves
```

**The release files.** All fourteen are package `com.highsierralabs.photobench`, signed with
the same key, and each arrived in the repository in a commit after the one it was built from (a
file cannot be inside the commit it was built from). R8 shrinks them; they needed no keep
rules. Building again from the same commit gives a working, signed APK; it is not claimed
byte for byte the same. 1.6.0 was released on 2026-12-24 on the operator's word to release it locally and not push it
then; it was pushed later the same day at their word, after they had tried it themselves and reported that the
blur tool works very well (by hand; the device and what was tried were not said, and nothing was measured).

| File | Version | Size | SHA-256 | Built from |
|---|---|---:|---|---|
| [`docs/release/photo-bench-1.6.0.apk`](release/photo-bench-1.6.0.apk) (the current release) | 1.6.0, versionCode 14 | 3,631,787 bytes | `e1316b53cad07656466f767c36b04d156fff2ba0df6e936c1a29c5392ad84b70` | `c533c05`, by the gate's own release build (gate run 4). The product code is as of `49dfe6d`; the commits after `c533c05` up to the release changed tests, tools, plans and documents only |
| [`docs/release/photo-bench-1.5.0.apk`](release/photo-bench-1.5.0.apk) | 1.5.0, versionCode 13 | 3,536,703 bytes | `b637709837f6f39907c7ea17f6727245274027ece463ad54758fb460304e19a3` | `684f7c1`, by the gate's own release build |
| [`docs/release/photo-bench-1.4.3.apk`](release/photo-bench-1.4.3.apk) | 1.4.3, versionCode 12 | 3,518,263 bytes | `18bb07a14276894bdc1e5e7a41cc8789c46b1c22d1e4cca4e22a68578d88ba62` | `f05c97e`, by the gate's own release build |
| [`docs/release/photo-bench-1.4.2.apk`](release/photo-bench-1.4.2.apk) | 1.4.2, versionCode 11 | 3,501,879 bytes | `970b5c576c99fc21c4a1ecdf362614be7e6a14eccd31b6bb44462c4ee704e256` | `e3d3ef4`, by the gate's own release build |
| [`docs/release/photo-bench-1.4.1.apk`](release/photo-bench-1.4.1.apk) | 1.4.1, versionCode 10 | 3,498,223 bytes | `4a7cd022a16ba556d82ff3ed3a53dbb05ef9a8ce01f06f44d4d8e448921c6f67` | `337089e`, by the gate's own release build |
| [`docs/release/photo-bench-1.4.0.apk`](release/photo-bench-1.4.0.apk) | 1.4.0, versionCode 9 | 3,449,083 bytes | `30b0d7c3d02ac17768b98bd033ab19f7bba6c52457f0e0bc7a5675f94d7e083e` | `117ee4e`, by the gate's own release build |
| [`docs/release/photo-bench-1.3.4.apk`](release/photo-bench-1.3.4.apk) | 1.3.4, versionCode 8 | 3,286,143 bytes | `d0b47c2607ecea31120577de88bee4e11e90b5be8f59ebbc7879efdb4c0788ab` | `91a2874`, by the gate's own release build |
| [`docs/release/photo-bench-1.3.3.apk`](release/photo-bench-1.3.3.apk) | 1.3.3, versionCode 7 | 3,282,799 bytes | `2679ba487f770ab6953ba19ef475b9668cee8be8759e8c121e60733494d25c66` | `608f648`, by the gate's own release build |
| [`docs/release/photo-bench-1.3.2.apk`](release/photo-bench-1.3.2.apk) | 1.3.2, versionCode 6 | 3,282,795 bytes | `d40ca13884c81469382d0b3c9f4d112b02c4cfa93e5f38d4bef3c92bb5ab4296` | `7135795`, by the gate's own release build |
| [`docs/release/photo-bench-1.3.1.apk`](release/photo-bench-1.3.1.apk) | 1.3.1, versionCode 5 | 3,282,803 bytes | `10363d9efad14c3e38fda1cf3be67de017c57693ab6b8c60abb32176198ac440` | `3c6f996`, by the gate's own release build |
| [`docs/release/photo-bench-1.3.0.apk`](release/photo-bench-1.3.0.apk) | 1.3.0, versionCode 4 | 3,282,795 bytes | `23de32f977aa09b66976a8147a955dad30e079d60a020e96943e5930b9c5c2ad` | `2c63043d08dee4904c0d7a147988d47c416d67de`, by the gate's own release build (gate run 3) |
| [`docs/release/photo-bench-1.2.0.apk`](release/photo-bench-1.2.0.apk) | 1.2.0, versionCode 3 | 3,248,631 bytes | `0aff118f6f2fbb4048c1679e8e75a70116db597d7198e9ed1c54ed9477fda777` | `b6975534c767ad2a499185183ed34e70af569644`, by the gate's own release build (gate run 4) |
| [`docs/release/photo-bench-1.1.0.apk`](release/photo-bench-1.1.0.apk) | 1.1.0, versionCode 2 | 3,180,431 bytes | `85123ec3a5ff1e2453c1eff88855bd84a86d24c45fe81020b3107b1398aff1d8` | `0c33325e276d03fe3fcd44fb4df0f48b4d61ff72`, by the gate's own release build (`:app:assembleRelease` in its isolated build folder) |
| [`docs/release/photo-bench-1.0.0.apk`](release/photo-bench-1.0.0.apk) | 1.0.0, versionCode 1 | 3,040,047 bytes | `dce8155002a4d4cad30f464576b4a75e5d2a86c89c16e21f6309b4ae5d1c5d3b` | `6dee13999945175e84bfbb676d984289a594f3eb`, by `:app:assembleRelease` with a clean working tree (a second build in the same folder, every task up to date, gave the same bytes) |

Each installs over the ones before it as an update (1.6.0 over 1.5.0 and the rest; 1.5.0 over 1.4.3 and the rest; 1.4.3 over 1.4.2 and the rest; 1.4.2 over 1.4.1 and the rest; 1.4.1 over 1.4.0 and the rest; 1.4.0 over 1.3.4 and the rest; 1.3.4 over 1.3.3 and the rest; 1.3.3 over 1.3.2 and the rest; 1.3.2 over 1.3.1 and the rest; 1.3.1 over 1.3.0 and the rest; 1.3.0 over 1.2.0, 1.1.0 or 1.0.0;
1.2.0 over 1.1.0 or 1.0.0; 1.1.0 over 1.0.0): same package, same key, a higher
versionCode. For 1.2.0 the release task showed both on a phone emulator: 1.0.0's release
check, then 1.2.0's over it, and 1.1.0's, then 1.2.0's over it, four PASS lines each, the
first install time kept and a later update time.
For 1.3.0 the release task did the same three times on a phone emulator: 1.0.0's release
check, then 1.3.0's over it; then 1.1.0's and 1.3.0's; then 1.2.0's and 1.3.0's. Each run
printed four PASS lines, and each time 1.3.0 kept the earlier version's first install time
and got a later update time. For 1.3.1: 1.3.0's release check on a phone emulator, then
1.3.1's over it, four PASS lines each; the package then read versionCode 5 with the first
install time kept (06:26:32) and a later update time (06:26:39). 1.3.1 was not installed over
the older releases or on the tablet or Android 10 emulators. For 1.3.2: 1.3.1's release
check, then 1.3.2's over it, four PASS lines each; versionCode 6 with the first install time
kept (08:30:26) and a later update time (08:30:33). Not installed over the older releases.
For 1.3.3: 1.3.2's release check, then 1.3.3's over it, four PASS lines each; versionCode 7
with the first install time kept (10:47:20) and a later update time (10:47:27). Not installed
over the older releases. For 1.4.0: 1.3.4's release check, then 1.4.0's over it, four PASS lines
each; versionCode 9 with the first install time kept (17:01:05) and a later update time (17:01:16).
For 1.4.1: 1.4.0's release check, then 1.4.1's over it, four PASS lines each; versionCode 10 with the
first install time kept (19:01:21) and a later update time (19:01:29).
For 1.4.2: 1.4.1's release check, then 1.4.2's over it, four PASS lines each; versionCode 11 with the
first install time kept (2026-12-18 11:03:15) and a later update time (23:42:27).
For 1.4.3: 1.4.2's release check, then 1.4.3's over it, four PASS lines each; versionCode 12 with the
first install time kept (2026-12-20 09:01:26) and a later update time (09:01:46).
For 1.5.0: 1.4.3's release check, then 1.5.0's over it, four PASS lines each; versionCode 13 with the
first install time kept (2026-12-20 14:43:33) and a later update time (14:43:53).
For 1.6.0: 1.5.0's release check, then 1.6.0's over it, four PASS lines each; versionCode 14 with the
first install time kept (2026-12-24 04:54:16) and a later update time (04:54:41). Not installed over the older releases.

**Signing.** The release key is outside the repository, in a `.keystores/photo-bench`
folder in the user's home folder (`keystore.properties` there names the keystore and its
alias; the build also takes `-Ppb.keystoreProperties=<file>` or four `PHOTO_BENCH_*`
environment variables). The certificate's SHA-256 is
`f474626d0fcb12b0079d0c9e685c5408d29953e38b13c97c7f5183efc1cd596b`, for every release;
`tools/release-check.mjs` holds it and refuses an APK signed with any other. **Without a
backup of that folder, no update can ever be installed over the installed version**: Android
accepts an update only when it is signed with the same key, so a new key means uninstalling
first, and the app's sessions and settings go with it.

**Installing it.** Open the APK on the phone or tablet and allow the install, or
`adb install -r docs/release/photo-bench-1.6.0.apk`. There is no Play Store listing.

## What was checked, and what was not

Version 1.1 added five things, version 1.2 three more and version 1.3 two more. Three
behaviours were changed: a join closes up when a cut is accepted, not during the drag
(1.2); a cleared name field stays empty, and the join's X and checkmark are smaller and
sit beside the picture, with room kept for them (1.3). Everything checked for the earlier
versions below still stands for the code it covered; each version's part says what was
done for it. Versions 1.3.1 to 1.5.0 have sections of their own further down; version 1.6, which
was built with a review as 1.0 to 1.4 were, comes first here.

### Version 1.6

One addition, the blur tool (BL-1 to BL-8 in [architecture.md](../architecture.md) §1, the design in its §15). "The
orchestrator" below is the session that ran the build and repeated its workers' checks; where only a worker's own run
stands behind a figure, the line says so. Everything ran on emulators.

**The gate** (plans, dependency rules, the scripts' tests, every JVM test, the debug and release builds, the API lint, the
release manifest with no Android permission, every module's device cases, both checks that kill the app's process and restore it):

| Run | Tree | Result | Failed on |
|---|---|---|---|
| 1 | the tool in the app, before its commit `044c6cf` | FAIL, 20 min 31 s | `GalleryScaleTest#twoThousandFilesAtOneColumn`: first thumbnail after 6,217 ms, budget 6,000 |
| 2 | `cfedc61` | FAIL, 17 min 12 s | the same case on another emulator: 6,311 ms |
| 3 | `94690cc` | PASS, 17 min 33 s | nothing; but a repair in that tree was taken out afterwards, so it is not the release's gate |
| 4 | `c533c05` (the product of `49dfe6d`) | PASS, 16 min 09 s; 941 JVM tests | nothing |
| 5 | `2520be5` (the same product, with the release file and these documents) | PASS, 15 min 18 s; 941 JVM tests | nothing. The `classes.dex` in the APK this run built is byte for byte the one in the release file |
| The release's | the closeout commit, which adds only documents to `2520be5` | run after this page was written: its result is in the message of the tag `photo-bench-v1.6.0` and in the run log's closeout | |

Version 1.6 does not touch the gallery. Nearly all of the time in that case is one query of Android's own storage provider, which was
about half again slower on these emulators than when the case was written; why is not known. The case was changed before
run 3: it now judges the app's listing against a raw query made in the same run, and the first thumbnail against the
end of the listing. In run 4 the listing took 7,526 ms and the thumbnail came 141 ms after it; the old budget would have
failed that run.

**The device cases, by commitment**, on the phone emulator (Android 16). Each new case was seen to fail once on a planted fault.

| | What was read |
|---|---|
| BL-1, the tool in the row | Crop & turn, Markup, Blur and Resize in order on a picture and on a join; Blur opens its controls |
| BL-2, freehand | A scripted outline round a patch: covered on the screen and in the saved file, nothing changed outside; a tiny drag adds nothing; an outline drawn round twice is covered where it overlaps itself |
| BL-3, shapes | Each of the five placed by a tap, plain and on a turned, straightened and cropped picture: a point inside and one outside, on the screen and in the file; Length |
| BL-4, changing an area | Select, drag, Size, the rotate handle and its snap, Delete: one undo step each; the saved file has the area where it was left |
| BL-5, effects | Over a striped card, contrast in the saved file falls, and further at a higher strength; Pixelate gives flat blocks; Solid gives its colour; changing the effect changes the file |
| BL-6, the screen against the file | A cropped, straightened document with each effect, painted for the screen, as a Preview region and as the file, within a margin; after a flip and a quarter turn too. The "screen" in this case is drawn in software, not by a phone's graphics chip |
| BL-7, covered means covered | Inside a Solid, more than two pixels from its edge, every pixel of the saved PNG its colour, a later blur over it included; a mark above an area; a blur beside a Solid compared with the same picture with nothing hidden, on PNG and JPEG pages, sideways and mirrored files and a flipped and turned document; two overlapping Solids; the line of caution on the panel |
| BL-8, part of the edit | Two areas after a recreate and after a killed process, with the same file saved; a 50 MP picture with three areas saved at a peak of 331.9 MB, against 331.7 with none (the worker's figures) |

**The smoke passes**, on 2026-12-24, on a debug build of the release's code: the tablet emulator (Android 16) passed 14 cases; the
Android 10 emulator passed 13, and one was skipped because per-app dark mode needs Android 12. They cover opening, sharing, joining, saving under a
name, restoring and saved files without metadata. **None of them uses the blur tool.**

**Large JPEGs, a release check outside the gate.** Generated JPEG pages of 3072 x 4096, 3072 x 4080 and 6144 x 8160 with red, blue, and
white under black hidden by a Solid; Gaussian, Pixelate and Frosted areas beside it, painted for the screen, as a region and as a saved
PNG. All 90 rows equal, pixel for pixel, the same page with nothing hidden (the orchestrator's run on the tree of
`49dfe6d`). It fails with the Solids left out of what a blur is made from (81 rows), and with a narrower margin round them (6 rows);
those two are the worker's runs.

**The stranger's pass.** An agent used the first signed release build for about 40 minutes on an emulator, with generated pictures.
It read no source, but its session's background text had described the project, so it was not wholly a stranger. No crash. It found
**one serious defect: what a Solid hid came out beside it, through a blur that overlapped the Solid.** The orchestrator repeated it: a
patch of white margin held 1,165 pure black pixels. The fault was in the design, and three device cases had passed over it because
they looked only inside the Solid. Every blur is now made from a picture with the Solids already painted in; the same session on the
repaired app shows none of those pixels. Of its 14 other items: one was changed at once (a tap away from a selected area now lets go;
it used to place another shape); eight went to a round of polish; three were left with a reason; two are of Remove metadata,
which 1.6 does not touch. Polish also made the weakest Gaussian and Pixelate stronger, because a bold card number could still be read
at the weakest Gaussian.

**The planted faults.** Before the review an agent that wrote none of the code or the checks broke the product in eight places, one at a time,
in a copy:

| Fault | What happened |
|---|---|
| A freehand outline that overlaps itself is left open there | **Every case passed.** Closed: rows with an outline drawn round twice |
| The painter ignores an area's turn | Caught (2 imaging and 2 blur cases) |
| An oval and a bar painted with equal sides | Caught (4 and 2) |
| Every Solid painted black | Caught (2 and 1) |
| Preview's renderer leaves the areas out | Caught (3 imaging cases) |
| Solids painted in the wrong place for a blur, on a flipped or turned picture | Caught once, by accident; two variants **passed every case**. Closed: rows for sideways and mirrored files and a flipped and turned document |
| A join's file leaves the areas out | Caught (2 imaging cases) |
| Undo keeps an added area | **Every case run passed.** Closed: five JVM cases on the editor's real history |

The three gaps were closed as checks and the unbroken product passed them. That the first two groups of new rows fail on their
faults is the worker's report; the orchestrator repeated it for Undo (4 of 81 failed).

**The review.** Codex CLI, read-only; its own header named the model `gpt-6.3-astra`. Three requests, the agreed count. It
read source and ran nothing. Round 1 gave 16 findings, 8 of them marked as touching a commitment; "Limits" are under
[Known limits](#known-limits):

| # | Finding | What became of it |
|---|---|---|
| 1 | Two overlapping Solids leave the picture showing in their seam | Confirmed on a device and repaired: in a saved file each Solid is filled a second time in whole pixels |
| 2 | In a resized, straightened or joined picture, the pixels just outside a Solid carry what it hides | Confirmed. A repair that grew the Solid was built, found faulty by round 2 and taken out. A limit |
| 3 | A join's blur can differ after the window changes size | A limit |
| 4, 5 | After a resize with the shape unlocked, a new shape is stretched and its handle lags | Limits |
| 6 | A freehand outline refused after a tight crop | Repaired |
| 7 | The hollow of a U-shaped area takes a tap or a drag | Repaired for a wide hollow; a narrow one is a limit |
| 8 | A very small freehand area cannot be made smaller | Repaired so that it no longer jumps in size; what is left is a limit |
| 9 | Tapping the effect an area already has changes its colour | Repaired |
| 10 | A slider moved away and back adds an undo step | Repaired for Size; a sequence for Length is a limit |
| 11, 12, 15 | A first look at a 50 MP PNG in Preview is heavy; dragging a Solid remakes every blur; the saved session grows with many edits | Limits |
| 13, 14 | Finished blurs kept in memory after Reset; a test hook that kept the last session | Repaired |
| 16 | Two gaps in the checks: the "screen" of BL-6's case is software-drawn; the killed-process check does not undo areas one by one | Left, and said here |

Round 2, the confirmation, said to hold the release: it called 1, 6, 9, 13, 14 and 10 for Size fixed, and found new
defects in the growth that repaired finding 2, and one in finding 1's repair as the screen showed it. The growth was taken out and the second fill
kept for the saved file only. The last request confirmed both and asked for one more device check, of two Solids whose very long edges cross
at a shallow angle (below). The orchestrator judged that it does not block the release. No review followed, and the product has not changed since.

That check was then made, as a measurement with no change to the product, and the prediction held. On two Solids that overlap by a small
fraction of a pixel along a nearly upright edge 5,800 px long, 390 of 179,510 pixels inside them are not their colour, the worst 143 levels off,
the deepest 0.075 px inside (the orchestrator's run). On edges half as long it was 84 pixels, and on the long pair turned level none (the worker's).

The reviewer marked these as commitments not fully met, and they were put to the operator:
findings 2, 3, 4 and 5, what is left of 7 and 8, and the long edges. On 2026-12-24 the operator accepted all seven as limits of
1.6.0 (DC-08 in [the run log](RUN_LOG.md), D-51 in the design).

**Not checked by anyone here:**

- A real finger drawing an outline or catching the handle; a phone's frame times; a real tablet. The signed candidate, which is
  the shipped file, was handed to the operator at the checkpoint, and 1.6.0 is released on their word. What they tried was not
  recorded, so nothing here rests on it.
- TalkBack on the new controls.
- HEIC, or a real photograph, under a Solid's edge: the pages were generated, and the JPEG ones of the release check are of quality 92.
- A phone's own graphics chip compared pixel for pixel with the file.
- Whether a given strength hides a given text. No check can promise that.
- The blur tool on Android 10: no case and no look ran it there. On the tablet emulator it was only looked at, during the round of polish.
- One mistake no check would catch: the saved file's second fill used on the screen as well, which would show two Solids
  closer together than the file has them. A comment in the code guards it.

### Version 1.3

**The gate** over the final 1.3 tree (`2c63043`, the commit the APK was built from, gate
run 3) passed in 12 min 50 s. It ran 816 JVM tests and every module's device cases on the
phone emulators: app 21, testing 14 and a two-phase run, ui/common 9, join 14 (ui/common
and join each left out one benchmark for want of its argument), testing-ui 1, imaging 11,
editor 17, markup 9, save 11, clean 5. Both external restore checks passed, and the release
manifest has no `android.permission`. That is over the gate's own 10-minute budget, and
the gate says so. Three gate runs were made for 1.3 and all passed. Run 1, before the
review (`a29c6b8`), took 13 min 23 s with 797 JVM tests. Run 2, after the review's repairs
(`0218fb7`), took 13 min 28 s with 813 JVM tests and showed no repeat of the test-process
crash under "Not verified".

**What was checked for each change** (JVM tests for the pure parts, device cases on the
phone emulators, and three cases through the whole app):

- **The empty name field:** with the field cleared, its text is empty and nothing inside
  it shows the default name; the line under it names the default; Save stores the copy
  under the default name; the field stays empty over a change of format and when Android
  recreates the screen. The case failed on 1.2's code ("a node inside the field shows the
  default"). Through the whole app, a cleared name is saved under the default and read
  back.
- **The rotate handle:** in unit tests, the angle from a drag about the text's centre, the
  snap on both sides of level and at a quarter turn, a flipped and a turned picture, one
  history step and its undo, a turn back to the start that makes no step, the handle kept
  on the visible picture when zoomed in and panned, and a drag through the shared touch
  rules ending exactly at the finger's angle. On the emulator, a held drag on the handle
  turns the drawn text while the finger is still down (a red text bar read by its
  bounding box: 295 x 27 pixels, then 27 x 295), the saved file shows it turned, a drag
  ending 2 degrees short of level leaves it level, and a short drag under the touch slop
  turns it by its own angle. Through the whole app, a text turned, saved and found turned
  in the file.
- **Home:** in unit tests, Home finishes an edit in progress and hands the app a snapshot
  that holds a text typed without Done. On the emulator, Home sits right of Reset, raises
  one event and changes nothing by itself. Through the whole app, from the editor and from
  the join screen: with nothing changed it goes straight home; with an edit it asks, Keep
  editing stays and Discard goes home; from an editor reached from a join it ends the
  whole flow. The editor's top bar was measured at 320 dp wide and at 411 dp with the font
  at 1.0, 1.3 and 2.0 times (seven controls in order, none cut or overlapping; Save turns
  into an icon where its label does not fit); the join's at 320 dp too.
- **The X and the checkmark:** in unit tests, where the two go for an up-and-down and a
  side-to-side cut line, near the ends of the screen. On the emulator, with a cut waiting
  on a vertical seam the two lie side by side above the picture's top, on a horizontal one
  at its right with the X above, each within 12 dp of the picture's edge and neither over
  it, and the pictures' places on screen are the same before, during and after the drag.
  The join area keeps its layout under a right-to-left language. Through the whole app,
  both line directions.

**Deliberate faults, for 1.3.** Each executor saw each of its new device cases fail once,
on 1.2's code or on a fault planted in what the case checks. Then four faults were planted
in the app's wiring: a name field that shows the default as its text, a turn that goes the
opposite way, a Home that skips the question, and the X and checkmark drawn over the
picture. Each failed its case, and each was removed and checked gone by its file's
SHA-256.

**Devices for 1.3.** The phone emulators (Android 16) ran every device case.
On the final tree (`2c63043`) the tablet emulator and the Android 10 emulator each passed
a smoke pass of 14 cases. On Android 10 one case was skipped, because per-app dark mode
needs Android 12. The tablet's first try failed before any case ran: the 1.2.0 release
build, left installed there by the 1.2 release task, refused the debug install because
the signatures differ. That build was removed and the pass run again. The 1.3 cases are
not in the smoke set. The operator's Pixel 9 Pro XL was not attached during 1.3 (the
device list showed only emulators), and the run log records no 1.3 run on it: nothing of
1.3 has run on a real phone. The release task installed 1.3.0 over 1.0.0, 1.1.0 and 1.2.0
on a phone emulator as an update. On the tablet emulator it installed 1.3.0 over the debug
app after removing it (four PASS lines). It then removed the release build from both
emulators.

**Looked at, for 1.3.** A fourth tester who saw no code used the release build of gate run
1 on an emulator for 32 minutes with generated pictures, the four changes first. Nothing
crashed and no saved file was wrong; the four changes held in the saved files. It found
one thing broken: it read the turned text as lagging the finger by 4 to 5 degrees, so a
drag ending near level could miss the snap. A device case traced it to drags shorter than
the touch slop (8 dp), which reached the handle as a tap and turned nothing; a long drag
was not seen to lag. Short drags now turn the text when the finger lifts. Its wish for a
bigger join picture is the cost of the room kept for the X and the checkmark, which the
operator chose. What else it raised predates 1.3 or is Android's, and is under "Known
limits". The orchestrating agent looked at every task's screenshots before it was
accepted, the X and checkmark in portrait light and landscape dark among them.
The release task looked at every 1.3 still in this repository as it was taken from the
release file. On the release file it also saw Home go straight to the home screen from
an unedited picture and from an unchanged join, and ask first after an edit.

**Reviewed, for 1.3.** Codex CLI (model `gpt-6.3-astra`, as its own header reported) read
the source and the whole difference since 1.2.0, read-only, and ran no build or device.
It made 10 findings: 6 that it said left a promise unmet (Home could lose a text typed
without Done, because the app judged the screen before the text was committed; a text
turned back to where it started still counted as an edit; the rotate handle out of reach
on a zoomed and panned picture; the join's move hint left on after its time; under a
right-to-left language the join's picture sat 126 px off; at 320 dp the top bars cut Save
and Next) and 4 lesser ones (Home enabled during a drag on the picture; the stem drawn off
the outline during a move; no case pressing the join's own Home; no case seeing the turn
while the finger is down). Nine were repaired by their owners, each with a test seen to
fail first. The tenth, Home during a drag, was decided without a change: Home stays
enabled then, as every other top-bar button does.
The confirmation round read the repaired code, the short-drag repair from the tester among
them (counted as an eleventh item). It found 7 items fixed (one of them finding 7, by
decision), 4 partly fixed and 1 regression. The regression: a short wobble across the 180
degree line of the knob's left-hand place committed an edit that changed nothing visible.
That regression, with finding 3 (a turn back to the start counted as an edit), was
blocking. The one spare repair went to it, and the two partly fixed rotate items rode
along: the short-drag item, and the handle out of reach on a zoomed and panned picture.
The turn is now wrapped into one turn either way before and after the snap. The finger's
first position on the knob is kept in the case that lost it before. A last fallback keeps
the knob inside the visible picture. Each repair failed its test first. The partly fixed top-bar item (a
narrow screen with a large font) is a limit. Codex's confirmation of the spare repair
found all three fixed. It also raised three new cases, each of which needs the knob's last
fallback (a zoom and pan that hides all four places the knob can take): they are limits,
listed under "Known limits", because the product does not change after the last review.

**Not verified, for 1.3.**

- **A real phone, a real tablet, real fingers.** Every 1.3 gesture (the rotate handle, a
  join cut, Home) was driven by scripted input on emulators.
- **TalkBack.** "Rotate text", "Home" and the icon-only Save have labels, checked in the
  layout's own tree, not listened to; the rotate handle has no accessibility action.
- **The tablet, dark mode and Android 10 for the changes**, beyond the smoke passes and the
  orchestrating agent's look at the X and checkmark in dark; the 1.3 cases are not in the
  smoke set.
- **A real right-to-left language** (the direction was forced in a test host), and a large
  system font on a real phone (made by a font-scale override in a test host).
- **The rotate handle on a flipped, stretched or straightened picture on the device**
  (unit tests only), a second finger during a turn, and the handle near the left, top or
  bottom screen edge (only the right edge was driven).
- **The tester's lag.** The 4 to 5 degrees the tester read did not show with moves sent
  at 60 a second. Its own sparse shell drags were not replayed.
- **Android closing the app while Home's question is open:** the question is not brought
  back, as Back's is not.
- **One crash of the test process** (I-12 in the run log): one run of the rotate case of
  five ended "Process crashed" during its export step, after its checks on screen had
  passed; no crash line was found in the emulator's logs afterwards and the runs since
  passed. Its cause is not known.

### Version 1.2

**The gate** over the final 1.2 tree (`b697553`, the commit the APK was built from, gate
run 4): passed in 12 min 41 s with 776 JVM tests, every module's device cases on the
phone emulators (app 18, testing 14 and a two-phase run, ui/common 9 and join 12 with one
benchmark each left out for want of its argument, testing-ui 1, imaging 11, editor 15,
markup 6, save 10, clean 5), both external restore checks, and no `android.permission` in
the release manifest. That is over the gate's own 10-minute budget, and it says so. Four
gate runs were made for 1.2. The first, before the review (`631de79`), passed. The second
and third failed, each on one device case, and neither failure was let through. In run 2 a
case sampled the join's shade where a moved label now sat; the case was at fault and now
places its sample from the label's and the magnifier's positions. In run 3 the editor's
magnifier case found the sharp detail missing on a hold, and that was a real defect (see
"Reviewed", DC-03); it was repaired before run 4.

**What was checked for each addition** (JVM tests for the pure parts, device cases on the
phone emulators, and cases through the whole app):

- **The region renderer** behind Preview and the magnifier: it decodes only the part of
  each source it draws, in bands of at most 8 MP. A screen-sized region of a 50 MP picture
  took about 60 ms and 38 MB on the emulator, decoding 3.5 of its 49.9 MP; its pixels
  matched the same rectangle of the saved file (mean difference 0.00, largest 1 at full
  scale), and a shift of one pixel fails the comparison.
- **Preview:** the zoom maths (fit, the 4x limit, the point under the fingers kept there,
  pan kept to the picture, double-tap both ways, a single tap never zooming) in unit tests;
  on the emulator, through the whole app on a 24 MP checker card made in code, the page
  opens at the saved picture's shape and, after a double-tap and a pinch, shows each saved
  pixel as a 4x4 square drawn from the region renderer; Back leaves the picture and its
  undo history as they were; one back swipe closes it.
- **The magnifier:** where it goes (the default, the left edge, the top, a corner,
  landscape) in unit tests; while a scripted drag is held without lifting, the loupe is on
  screen where its placement says, with the crop line through its centre (a card whose
  columns are numbered by colour shows the edge column there), and gone after the lift; the
  same on a join's trim handles.
- **Cut, then confirm:** in unit tests, a drag changes no picture's place, a lift leaves a
  cut waiting, the checkmark gives the same join as a 1.1 trim of that amount, the X, Back
  and Undo leave the join as it was, the controls are off while a cut waits, and dragging
  back to the edge leaves nothing waiting. On the emulator, during a held drag the pictures
  stay where they were and the shaded part is darker, the X and the checkmark show above
  the handle, and after the checkmark the saved join closes up (coloured cards). A cut
  waiting when Android closes the app is not brought back, by design, and a check that
  kills and restores the app shows it. The 1.1 trim cases were changed to drag and tap the
  checkmark, and the external restore check now taps it too.

**Deliberate faults, for 1.2.** Each executor saw each of its new device cases fail once
on a fault planted in what the case checks (three planted faults for the region
renderer's case, three for the cut's). Then four faults were planted in the app's
wiring: an Imaging whose Preview draws the original instead of the edited picture, the
magnifier's line off the crop edge by its own width, a checkmark that trims the opposite
edge, and a waiting cut that survives Android closing the app. Each failed its case, and
each was removed and checked gone by its file's SHA-256.

**Devices for 1.2.** The phone emulators (Android 16) ran every device case. The tablet
emulator and the Android 10 emulator ran a smoke pass of 14 cases each on the final tree
(`b697553`): both passed; on Android 10 one case was skipped (per-app dark mode needs
Android 12). An earlier tablet pass failed because a case expected a file name that files
from earlier runs had already taken (the app numbered the name and said so, correctly);
the case now uses names unique to each run. The speed figures for the magnifier are from
the emulator, which draws in software; they are under "Known limits". The operator's Pixel
9 Pro XL was not attached when those figures were taken, nor when the release task ran
(the device list showed none), and the run log records no 1.2 run on it: nothing of 1.2
has run on a real phone. The
release task installed 1.2.0 over 1.0.0 and over 1.1.0 on a phone emulator as an update,
and over the debug app on the tablet emulator after removing it.

**Looked at, for 1.2.** A third tester who saw no code used the release build on an
emulator for 32 minutes with generated pictures, the three additions first. It found that
Preview matched the saved file, that the magnifier's line fell within about one screen
pixel of the saved crop edge, and that nothing crashed. It found two things broken (a crop
edge near the screen's left edge, dragged away from its handle, was taken by Android's
back gesture; in a filled grid an accepted cut refilled the picture, so what was cut was
not what the shade showed) and three confusions or looks (a hint left over while a cut
waits, the magnifier over the size label, the X hard to see in dark mode); all went to
their owners. The back gesture was fixed by keeping the picture in Crop & turn clear of
the screen's gesture strips (the strip plus 12 dp a side). The three confusions and looks
were fixed (the hint, the label moved away from the magnifier, an X and checkmark of fixed
high contrast). The filled grid is a limit (D-39, under "Known limits"). The
orchestrating agent looked at every task's screenshots, the magnifier's among them, before
it was accepted, and the filled grid before and after its repair. The release task looked
at every 1.2 still in this repository as it was taken from the release file.

**Reviewed, for 1.2.** Codex CLI (model `gpt-6.3-astra`, as its own header reported) read
the source and the whole difference since 1.1.0, read-only, and ran no build or device.
It made 13 findings: 9 that it said left a promise unmet (a filled grid's accepted cut
showing parts that were shaded and hiding parts that were not; a slow Add or Replace
committing under a waiting cut; a release back at the edge keeping the earlier cut; the
sharp region drawn over the screen's copy with transparency, so see-through pixels counted
twice; a capped picture's pixel grid taken from the smaller axis for both; a reversed drag
leaving the magnifier coarse; the join's magnifier not held to the cut picture; a pinch
applied finger by finger; a fit close to actual size snapped to actual size) and 4 lesser
ones (how much a region may decode, a region lost when cancelled as it finished, memory
taken on every frame, magnifier cases that would pass without the sharp detail). All 13
were taken as real and repaired by their owners, each with a test seen to fail first.

The confirmation round, on the repaired code, found 7 repairs fixed and 6 partly fixed,
and 6 regressions. One was blocking: in a filled grid the repair kept the cut line exactly
but turned the part of the picture that Fill was hiding beyond the far edge into a trim,
so switching the join to Fit later showed that part gone, though the user never cut it.
The one spare repair went to it, and it failed: with the grid's cells shaped by the
trimmed pictures, an exact Fill cut cannot be had without either showing hidden content or
changing the join's model. That is design work after the last review, so the behaviour of
the first repair was kept and written down as a limit (D-39); the operator is offered
fixed cell shapes as the next step. Everything else the confirmation raised is a limit
too, listed under "Known limits".

After that round, the third gate run's magnifier case found the sharp detail missing in
about one hold in three on the emulator (4 of 12 runs). The review count was used up, so
the question went to the operator (DC-03 in the run log), who approved one more repair and
confirmation. The cause was not timing: a region asked for from a fractional pixel
position was resampled between source pixels, and one-pixel detail averaged to grey. The
request is now snapped to the region's pixel grid; the editor's case passed 12 runs of 12
after it. Codex's confirmation of that repair found it fixed for both magnifiers, with no
regression, and one inferred softness in Preview, kept as a limit.

**Not verified, for 1.2.**

- **A real phone, a real tablet, real fingers.** Every 1.2 gesture (pinch in Preview, a
  held crop edge, a join cut) was driven by scripted input on emulators. How the
  magnifier's first appearance and the first cut's buttons feel on a real phone, whose GPU
  is not the emulator's, was not measured: it is first on the checklist.
- **Preview on large real photos** beyond the 24 MP card made in code and the emulator's
  50 MP region timing; a HEIC through the region renderer (no case opens one that way);
  a capped join's actual size on a device (unit tests only).
- **Exact Fill cuts.** In a filled grid an accepted cut does more than the shade showed
  (D-39); measured in unit cases, not judged by a person on a real photo grid.
- **The tablet, dark mode and Android 10 for the additions**, beyond the smoke passes and
  the release task's tablet stills;
  TalkBack reading Preview, the page and the cut's two buttons (labels set, not listened
  to); Android's own notice on the first full-screen page, on the operator's phone.
- **A drag cancelled by a second finger with the magnifier up**, and Preview opened after
  Android recreates the screen from the editor (a rotation was tried on the page alone).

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

**The blur tool (1.6)**

- **Blurring is not hiding.** The weakest settings change a thing visibly, and text can stay readable; how much depends on the text
  and the strength. Only a Solid is sure to hide.
- **A Solid hides what is inside it: draw it a little larger than what it must hide.** In a file saved at the picture's own size,
  not straightened and not a join, nothing under a Solid lies outside it. When a picture is resized, straightened or joined, the pixels
  just outside a Solid's edge are an average that can include what lies just under that edge. The reach is about one and
  a half of the pixels the picture is drawn from: a pixel or two of the file when it is made smaller or straightened, more in
  proportion where a picture, or a small picture in a join, is enlarged. A join can do this without changing the file's size.
  Measured by the worker on lossless pages, saved as PNG: 28 levels of 255, half a pixel out, on a stripe reduced to 512 px; 171 levels, 1.7 px
  out, at 150%; none at the picture's own size. Calculated by the reviewer: 8.5 px beside a join's picture enlarged 32 times.
  The screen and Preview can show the same. A repair was built and taken out (D-50 in the design says why); the right one is a
  change for a later version.
- **A JPEG's own pixels beside a covered thing already carry traces of it,** whatever an app does: on generated pages, 10 to 22
  levels at 4 px from the edge with no area on the picture at all.
- **Where two Solids overlap by a pixel or more,** the saved file shows none of the picture between them, while the screen and Preview can
  show a faint seam the file does not have.
- **Two Solids that overlap by less than about a sixth of a pixel along a very long, nearly upright edge** can leave a thin line of the
  picture between them in the file (measured on edges 5,800 px long; the figures are under
  [Version 1.6](#version-16)). Let two Solids overlap by an amount you can see.
- **A join of large JPEGs** was not measured for what a blur beside a Solid carries (a level or two of 255 at most, inferred).
- **A faint, slow ripple** can show in a Gaussian over fine, regular, high-contrast stripes: a few levels of 255 at some strengths,
  sized by arithmetic and not on a photograph.
- **A shape placed after a resize with the shape unlocked** is stretched as the picture was, and its rotate handle lags
  the finger: areas live on the picture, as marks do.
- **A join's blur can differ slightly** between two saves if the window's size changed in between.
- **Dragging a Solid with several blurred areas on the picture is slower,** because each blur is made again.
- **A freehand outline that crosses itself has no hole,** except where two of its loops, drawn in opposite directions, overlap: that part
  is left uncovered. The screen shows it as the file has it.
- **A tap in the hollow of a narrow outline** keeps that area selected instead of letting go.
- **A freehand area drawn very small** (under 2% of the picture's long side) cannot be made smaller than it was drawn,
  and after other edits not smaller than that 2%.
- Moving Length away and back can still add an undo step in one sequence (found by arithmetic).
- The first look in Preview at a 50 MP PNG or WebP with an area decodes the whole picture. The saved session grows quickly when the first
  of many areas is edited many times; no failure was found.
- There are no soft edges; an area cannot be reshaped point by point; areas are edited only while Blur is open; marks
  stay sharp above every area. The join screen and the gallery have no blur of their own.
- With a large system font the hint under the controls is cut after two lines, and at a font scale of about 2.0 the tool row scrolls.
- On the emulator (50 MP, debug build; the worker's figures) a drag frame that remakes a blur costs 5 to 8 ms for an ordinary area and 16 to 23 ms
  for one over the whole picture. A phone's times are not known.
- Not tried on a real phone or tablet by this build.

**The colours (1.5)**

- **Pastel changes colours only.** Which control wears which colour role is as before, so mint
  (the secondary roles) is what shows most: Save, the chosen tool, chosen chips, the fine-step
  buttons, slider tracks, the gallery's folder tiles. Lavender (the primary roles) is on the home
  tiles, switches, slider thumbs, text buttons and filled buttons. The third pastel, peach, is
  defined and shows nowhere: no screen uses a tertiary role.
- **The grey behind a picture is the Neutral one in both styles** (D-40), and the error colours
  stay red. The panels and bars take a faint lavender cast (at most 15 of 255 between a surface's
  channels).
- **Light or dark still follows the system.** There is no "always dark" or "always light" choice.
- **The choice is on the home screen only,** not inside the editor or the join, and it is kept in
  the app's own preferences: with backup off it does not move to a new phone, and clearing the
  app's storage returns it to Neutral.
- **The first moment of a start shows the Neutral background** (Android draws the window before
  the app does); it differs from Pastel's by at most 7 of 255 in one channel. Not seen as a flash;
  not looked for on a slow phone.
- **The hues are a first choice,** worked out in OKLCH with every text pair at 4.5 to 1 or better
  (worst 5.17), looked at on the emulator and, by hand, by the operator. No other set was compared.
- **Not tried in Pastel:** TalkBack on the colours menu (each choice is a radio button with a
  selected state; not listened to), the tablet beyond one still, Android 10.

**The editor's grid (1.4.2)**

- The Grid row sits under every tool's panel; in phone landscape it is a short scroll down the
  side panel. The grid is drawn over the picture only: the Preview and the saved file never show it.
- With None chosen, a crop drag shows the last pattern picked (3 x 3 until one is picked).
  Straightening still shows its own fine grid, not the chosen one.
- Golden is the golden-ratio grid (lines at 0.382 and 0.618 each way), not a spiral.
- Tried only by injected touches on the emulator: not with real fingers, TalkBack, the tablet,
  Android 10 or a large font.

**The gallery (1.4)**

- Listing a folder is slow on Android 11 and later: 2,000 pictures took 2.3 to 4.1 s on the
  Android 16 emulator (about 60 ms on Android 10). The list is kept in memory while the app runs
  and read again quietly when the gallery is opened or the app comes back to the front; files
  added while the gallery is in front appear at the next return. Speed on a real phone is not known.
- One folder and its subfolders, opened one at a time; a selection is within one folder
  (opening a subfolder ends it). No video, no delete, move, rename or Share of an original;
  pictures only in a cloud service do not appear. Newest first by the file's modified time, not
  the date the photo was taken.
- The viewer zooms to 3x of a screen-size picture (for actual pixels, Edit and Preview). Zoomed
  in, a swipe does not page.
- (1.4.1) The grid's size is changed by a pinch only: TalkBack cannot change it. In full frame a
  tile is square until its thumbnail arrives, then takes its picture's shape once. Where the 1.4.0
  grid was three across (a phone about 411 dp wide), the gallery opens full frame. A two-finger drag
  on the grid does not scroll. Pinched only by injected touches on the emulator, not by real fingers.
- A selection of more than 500 pictures is not restored after Android closes the app in the
  background. A clean flow of a very large batch (about 2,000 pictures) can still pass Android's
  1 MB saved-state limit, and it keeps every card's preview in memory (about 1.4 GB for 2,000
  ordinary photos, calculated, not measured).
- Found by the confirmation review and not repaired (none blocks the release): a file replaced
  while the app is in the background and the viewer zoomed in can leave the viewer unable to
  page (an unreadable replacement) or showing black (a very different shape) until it is closed;
  for a moment after such a replacement the old picture can still show; a refresh that lands
  during a drag can leave the viewer on another picture; the thumbnail fallback's area bound can
  be passed by an extreme shape (1 x 1,000,000 px); with a hardware keyboard, the selection can be
  cancelled while a picture from it is being copied in.

**Resize (1.4)**

- An untouched resize panel on a picture already over 64 MP says its size before the cap (the
  save sheet still says it will be capped). In phone landscape the cap notice sits below the
  presets, a short scroll down, so it can be missed before Apply. At a 320 dp width and the
  largest font the preset labels can still be cut.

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
- In Crop & turn the picture sits further in from the screen's sides (Android's gesture
  strip plus 12 dp), so that a crop edge is never under the back gesture: about 35 px less
  picture a side on a phone in portrait. A picture zoomed and panned so that an edge lies in
  that strip was not tried.
- **The text's rotate handle.** It has no TalkBack action, so a screen-reader user cannot
  turn a text (the handle is labelled "Rotate text"). A text being typed has no handle until
  Done. A drag on the handle of less than 2 dp is a tap and turns nothing, so a finger's
  jitter does not tilt the text; a drag shorter than the touch slop (8 dp) shows no turn
  while the finger is down and turns the text when it lifts. The angle snaps to level or a
  quarter turn within 4 degrees either side, so an angle less than 4 degrees off level
  cannot be set by the handle. The handle sits above the text and moves to another side when that
  place is off the visible picture.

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
- **A cut waiting for its checkmark.** While it waits, everything else on the join screen
  is off (layout, gap, colours, border, adding, removing, replacing, swapping, moving,
  Trim empty space, Redo, Reset, Next and Preview) and the other handles are hidden; tap
  the X or the checkmark first. A waiting cut stays through a turn of the device but is
  dropped if Android closes the app; an accepted one comes back by Undo or Reset, not by
  dragging back out.
- On the join screen the title reads "N pictures" (spoken "Join N pictures"), so that
  Preview and Home fit in the top bar; on a phone in portrait it does not fit whole and is
  not shown at all (TalkBack still says "Join N pictures").
- **The X and the checkmark over the picture's edge** (1.3.2, the operator's compromise
  after the stranger's wish for a bigger join picture). Their 48 dp targets are centred on
  the cut picture's own top edge (an up-and-down cut line) or right edge (a side-to-side one;
  since 1.4.3: before, the whole join's, so in a grid they sat on its outer edge). On an
  inner edge of a grid both halves are over pictures; at
  fit the outer half fills the viewport's 24 dp margin, and 1.3's strips are gone. Zoomed
  in with the edge near or past the screen's edge, they are pushed inside and cover more of
  the picture. The glyphs have no backing, so over a red or green part of a photo they can
  be faint (seen with the red X over a pure red test border); since 1.4.3 their strokes are
  about 4.1 dp, not 2.3, which was looked at on the test cards only. From 1.3.0 to 1.3.1 the
  screen kept a strip free above the join and one at its right, and the picture was about
  13% smaller at fit than in 1.2.
- **The gap's -1 px and +1 px** (1.4.3) step one output px, repeating every 80 ms while held,
  with no speeding up: on a large join the slider is the way to a big gap. Tried by injected
  touches and adb holds on the emulator, not by a finger.
- **A cut in a filled grid** (architecture.md D-39). The checkmark keeps the cut line where
  the shade ended and shows no shaded or hidden pixel, but the grid's cell shape is worked
  out from every picture's trimmed size, so after a cut the cut picture is scaled to the
  new shape and loses part of its unshaded area across the other axis (measured: 40.5% of
  the height for four 1000 x 1000 pictures cut 500 px from the right, 11.3% in the test
  grid, under 1% in two other cases), and the other cells' framing moves. To keep the line,
  the part of the picture Fill was hiding beyond the far edge also becomes a trim (405 px of
  a 2000 px picture in one case), which shows only if the join is later switched to Fit,
  Tight, a row or a column. Fit, Tight, rows and columns cut exactly. Undo brings the cut
  back. Exact Fill cuts need cell shapes that do not follow the trims, a design change
  offered to the operator.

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
- The picture looks soft when zoomed far in on the editing screens: they show a reduced
  copy, while the saved file is made from the original. Preview shows the original's own
  pixels.
- **Preview** shows the picture as it is on screen at that moment, a text you are still
  typing included, and changes nothing. Turning the device keeps it open but back at the
  whole picture; it is gone if Android closes the app. Double-tap goes to the saved
  picture's actual size, not to a fixed zoom, so how far it goes depends on the picture's
  size. The system bars hide while it is open; a swipe
  from the top or bottom shows them, and one back swipe from a side closes it.
- **The magnifier's first appearance.** On the emulator, whose graphics are drawn in
  software, the first time the magnifier is drawn costs one long frame: the first opening
  of Crop & turn in a session about 400 ms, a crop-handle drag a worst frame of 150 to
  200 ms (against 48 ms in 1.1; the median frame 21 ms), and the first lift of a join cut
  one frame of 200 to 265 ms. Held join-handle drags stayed at 24 to 35 ms at worst. Two
  repairs did not remove it, so it is left as a limit (architecture.md D-38). On a real
  phone the graphics chip is expected to prepare those drawings once and Android to keep
  them across launches, so the stall would be rarer or gone; that was not measured, and it
  is first on the checklist.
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
- Nothing of versions 1.1, 1.2 and 1.3 has run on a real phone or a real tablet (see
  "Devices for 1.1", "Devices for 1.2" and "Devices for 1.3").
- **The top bars on a narrow screen.** The editor's bar holds seven controls (Back, Undo,
  Redo, Reset, Home, Preview, Save). Where Save's label does not fit (a narrow screen, a
  large system font) Save shows as its icon alone, labelled "Save" for TalkBack; at 320 dp
  wide the seven share the width at 45.7 dp each, under the 48 dp that Android's
  guidelines ask of a touch target. The join's bar at 320 dp uses 44 dp slots and a short
  Next. At 325 dp with the font at 1.3 times, the short Next can lose a few pixels of its
  label. That was worked out by the last review, not seen. All of these were measured in a
  test host with the width and the font scale set, not on a real small phone.
- **Right-to-left languages** (from before 1.3, seen with the direction forced in a test
  host): the Back arrow is not mirrored, and the English text shows its punctuation on the
  wrong side. The app has no translation; the join area keeps its left-to-right layout.
- **Home** asks only when something is not saved, with Back's question; it stays enabled
  while a finger is on the picture, as every other top-bar button does. "Home" is the
  app's own home screen, not Android's.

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

**Found by the 1.2 review and left as limits**

None changes a saved file; each was read in the code by the reviewer, and the last one is
inferred, not shown.

- Preview of a picture that is both capped at 64 MP and resized with its shape unlocked is
  drawn at the smaller of its two scales, so one axis can look a little softer at the
  closest zoom; the pixel grid itself is right.
- A pinch in Preview during which one finger lifts in the same event as the other moves can
  jump the zoom for a moment (1.2x in the reviewer's example).
- On the join screen, a drag that overshoots outward and is let go at the edge can leave a
  cut of a few pixels waiting; the X and the checkmark show with the amount, and X drops it.
- When Android's region decoder refuses a file, a join's estimate of how much it will
  decode instead can be under the real figure; no device here refused a file. A HEIF the
  region decoder refuses gets no sharp detail in Preview or the magnifier, which then keep
  the screen's copy.
- A picture squashed hard by an unlocked resize gets a coarser sample in Preview than in
  the saved file.
- The join screen's drawing still makes a few small objects every frame (handles, lists);
  held join drags measured 24 to 35 ms at worst on the emulator.
- **Preview below or at exactly actual size** (inferred by the last confirmation, not seen):
  the region asked for is placed on the saved picture's pixels even below 100%, so a
  half-pixel offset in an enlarged copy can soften one-pixel detail again; at exactly
  100%, a placement between screen pixels is a little soft. Below 100% one-pixel detail
  cannot show anyway.

**Found by the 1.3 review and left as limits**

None changes a saved file. The first three need the rotate knob's last fallback, which
comes only after a zoom and a pan that hide all four places the knob can take. Each was
read in the code by the reviewer; none was seen in use.

- Once the knob has taken that fallback and the text was turned from there, the knob can
  stay near the text's centre at Fit. After the text is made smaller, a drag on its body
  then turns it instead of moving it. Zooming in again, or Undo, gets out of it.
- That fallback knob can sit on the text's centre, where a move of 2 dp turns the text
  180 degrees.
- The device case for a wobble across the left knob's 180-degree line assumes the phone
  emulator's screen size (a test limit, not the app's).
- At 325 dp with the font at 1.3 times, the join's short Next can lose a few pixels of
  its label (worked out, not seen; also under "Everywhere").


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
- From 1.2's tester, left as they are (behaviour of 1.0 and 1.1, or Android's): Trim empty
  space trims at the seams only; trims follow a picture that is moved; two Backs leave the
  editor; a cropped picture in a row is scaled up to the row's height; the Remove metadata
  target is grouped under the app in Android's share sheet; a dark border is hard to see
  against Preview's black.
- From 1.3's tester, left as they are (behaviour before 1.3, or Android's): Undo clears
  the selection; Markup opens on Arrow; the size bubble on a join handle has no label;
  Remove metadata sits behind the share sheet's arrow; Android's own handling of the
  sample pictures' location; seam handles drawn over the pictures; the selected picture's
  frame drawn inside the picture; colour swatches greyed out while a cut waits; the outline
  of a text partly cropped away. Its wish for a bigger join picture is the cost of the room
  kept for the X and the checkmark.

## Version 1.3.1

One change, asked for by the operator after trying 1.3.0 on the phone: the join screen's
top bar puts Back, Undo, Redo, Reset and Home together on the left, as the editor's does,
with the title (when it fits whole) in the gap and Preview and Next on the right. No
behaviour changed. Checked: the join module's device case for the bar, rewritten for the new
order, passed at 411 dp, 320 dp and a 1.3x font on a phone emulator; a screenshot of the
join's debug host showed the new order; the whole gate passed over `3c6f996` (816 JVM
tests, every module's device cases, both restore checks; 13 min 56 s); the release checks
above. Not done: no review round, no stranger's pass, no smoke pass on the tablet or
Android 10, no new stills (the join stills show 1.3.0's bar), nothing on a real device.
The work took about 30 minutes; its cost was not measured separately.

## Version 1.3.2

Two changes, asked for by the operator after 1.3.1. The Ultra HDR note and the file-name
note at the top of Remove metadata each have an X (48 dp, TalkBack "Dismiss this note"); a
dismissed note is remembered in the app's private preferences (`clean_notices`; backup is
off) and is not shown again; clearing the app's storage brings both back. The file-name
note's three wordings count as one note. And the join's X and checkmark sit centred on the
picture's edge, halfway over it, with 1.3's free strips removed: on the phone emulator in
portrait a row of two test cards spans 62 to 1018 px at fit, against 62 to 892 px in 1.3.1.

Checked: the clean module's device case for the notes (shown, dismissed, absent in a
second and third flow from the app's own factory), and its JVM case; each failed once on
a planted fault (the store not written; the factory binding a store that forgets). The
join's placement cases, rewritten (the targets' centres on the edge within 1 dp), in the
JVM and on the device, portrait, landscape and RTL; screenshots of both screens, with real
taps on a note's X and on the checkmark's half over the picture. The whole gate passed over
`7135795` (12 min 38 s; the first run, over 0e6a3f0, failed one app case written for 1.3's rule, since rewritten); the release checks above. Not done: a review round, a stranger's
pass, a smoke pass on the tablet or Android 10, new stills, TalkBack, a real device.

## Version 1.3.3

One change, asked for by the operator after 1.3.2: with more than one picture open, Remove
metadata lets the user leave a picture out. Each JPEG, PNG and WebP card shows a "Clean this
picture" box under its report once the picture is read; a card left out reads dimmed, and
the Clean button counts only ticked pictures. Then, at the operator's word, a picture with
nothing to remove (its card says "Carries no metadata" or "Carries nothing to remove", the
second when only a kept orientation is there) starts unticked. The user's own ticks and
unticks win over that, and are kept across rotation and process death, following their
picture when the restored list is shorter. A HEIC card has no second box: its "Make a JPEG
copy" box, off by default, already chooses. Skipped and saved cards have none, and a single
picture has none and is cleaned as before. The Ultra HDR and file-name notes count only
ticked pictures.

Checked: the clean module's JVM cases (five new) and device cases (two new, one changed: the
plain JPEG among four starts unticked and is ticked before Clean), each new kind failing once
on a planted fault (the choice ignored by Clean; the box's tap always ticking; the default
ignored), and screenshots of the debug host in portrait and landscape with a real tap on a box.
The whole gate passed over `608f648` (14 min 06 s, 819 JVM tests, every module's device cases,
both restore checks); the release checks above. Not done: a review round, a
stranger's pass, a smoke pass on the tablet or Android 10, new stills, TalkBack, a real device.

## Version 1.3.4 and the public repository

At the operator's word (DC-05 in the run log), the repository went public on GitHub under
the MIT License (`LICENSE`, Copyright (c) 2026 Kris E. Granholm), and the app's help screen
gained a "Made by" section: "Kris E. Granholm (highsierralabs)", "Source code:
github.com/highsierralabs/Photo_Bench" and "Photo Bench is free software under the MIT
License.", plain text with no link (the operator's choice), and the MIT text behind a Show
button; the app's copy of that text is checked against `LICENSE` byte for byte.

Before the visibility changed, every version of every file in the history (every blob reachable
from any ref) and every commit and tag message was scanned for this machine's name, the account
name, home-folder paths, the tailnet name, the keystore's two passwords, private keys, tokens,
decimal GPS pairs and Pixel photo file names. The only hits were the keystore password
property names (read from a file outside the repository, never a value) and one made-up Pixel
file name in tests; none of the operator's nine test photos' names or date stamps appears. The
commit identity is the noreply address throughout, and no commit carries AI attribution.

Checked: the app's JVM case for the strings and the licence copy, and its device case that
opens the MIT text and goes Back, each failing once on a planted fault; screenshots of the
help screen on the phone emulator. The whole gate passed over `91a2874` (13 min 31 s, 821 JVM
tests, every module's device cases, both restore checks); the release checks above. Not done:
a review round, a stranger's pass, a smoke pass on the tablet or Android 10, TalkBack, a real
device.

## Version 1.4.0 (DC-06, the gallery)

Asked for by the operator after 1.3.4 went public ("I think what this app needs next is its own
gallery option"), with the folder picker chosen over a photos permission, so PL-3 still holds.
Design 5 (`architecture.md` §14, tag `photo-bench-design-5`) was written after a prototype on
the phone and Android 10 emulators that drove the real folder picker, kept the grant across a
forced stop, and measured listing (2,002 files: 2.3 to 3.9 s on Android 16, about 60 ms on
Android 10), thumbnails and opening. Approved 12:51. Built by T00 (the module, 1.4.0), T13 (two
icons), T14 (the gallery, by an executor), T10 (the home button, the route, the flows above the
gallery, the help text) and T05 (the resize presets the operator added during the build, and the
layout they asked for on seeing the first try).

Checked: each module's JVM and device cases, among them the real folder picker driven by
UiAutomator on Android 16 and Android 10, a grant kept across a forced stop, 2,000 files against
the speed budgets (first thumbnail 3.6 to 4.6 s against 6 s; a second open 70 to 107 ms against
300 ms), restores after an emulated kill, and the app's end-to-end case from the home screen
through the picker to Edit, a join in the order picked and Remove metadata, with Back and Home.
Each new kind of case failed once on a planted fault. Review round 1 (Codex Astra,
`gpt-6.3-astra`, on the diff since `photo-bench-v1.3.4`) reported 13 findings and 5 weak checks;
a stranger's pass on the release build reported 3 defects (two in Resize) and what confused it.
Repairs, then the confirmation round: 6 fixed, 5 partly (left as limits above), 2 limits, and
5 lesser regressions (limits above). The third gate then crashed once in the 2,000-file case:
thumbnail and viewer decodes resumed the composition's coroutine on a worker, which under the
test harness ran the Recomposer off the main thread (incident I-15); fixed by handing results
back on the main thread, confirmed by Codex Astra in the reserve round ("FIXED"; it found the
released app unaffected). The whole gate passed over `117ee4e` (15 min 40 s, 843 JVM tests, every
module's device cases, both restore checks); the release checks above. Not done: the tablet
emulator, the Android 10 smoke pass through the app, TalkBack, a real device.

## Version 1.4.1 (pinch to change the gallery's columns)

Asked for by the operator after 1.4.0: "The gallery thumbnails are a bit small for my preference.
I would like to be able to pinch zoom in the gallery to adjust how many columns the pictures use. A
bonus would be if the thumbnails were full frame and in portrait or landscape when zoomed in to three
or fewer columns." Inside GL-3 (no requirement changed), built by T14's executor: seven tile-width
levels (62 to 240 dp; 104 dp, the 1.4.0 grid, the start), a step each time the fingers' span passes
1.25x or 0.8x of where the last step happened, the picture under the fingers kept under them, the
level in its own private preferences file (`pb_gallery_view`); at three columns or fewer a staggered
grid in which each tile takes its picture's upright shape (held to 1:3 to 3:1), learned from its
thumbnail and kept in memory only; bigger tiles ask for bigger thumbnails within the same 32 MB bound.

Checked: the module's JVM cases (35) and device cases, among them injected two-finger pinches that
step 3, 4, 5, 6 one way and 5, 4, 3, 2, 1 the other and stop at the ends, the anchor, the tiles'
shapes (portrait 0.666 to 0.667, landscape 1.500 to 1.507 at one to three columns; 1.000 above), the
level kept across a recreate and a new activity, no selection or viewer from a pinch, and the 2,000-
file budgets at the start and at one column; seven planted faults each failed a case. Screenshots at
one, two, three and six columns, landscape and dark. The whole gate passed over `337089e` (16 min 06 s, 857 JVM tests, every module's device cases,
both restore checks); the release checks above. Not done: a review round (a change inside one module,
released at the operator's word as the 1.3.x changes were), real fingers, the tablet, Android 10,
TalkBack, a real device.

## Version 1.4.2 (a grid over the picture in the editor)

Asked for by the operator after 1.4.1: "In the edit a picture add an option to have a grid overlay
enabled that would show a 3 x 3, 4 x 4, Golden ratio, or no grid over the image. Always apply the grid
when positioning inside a crop (the current behavior, but with the users chosen grid) the user gets the
option to enable/disable it in the editing pane. The grid should not be visible in the full screen
preview." Inside T05 (no requirement changed): a Grid row (None, 3 x 3, 4 x 4, Golden) under every
tool's panel and under the editor with no tool, one setting in its own private preferences file
(`pb_editor_view`), off at first; the chosen grid is drawn over the picture by the editor's viewport and
in the crop box always, during a drag whatever the setting; the Preview and the saved file are drawn
without it. Golden is lines at 1 - 1/phi and 1/phi each way.

Checked: the module's JVM cases (76, 5 new) and its device cases (22), among them `GridOverlayTest`,
which reads the screen's pixels along each line's place: 4 x 4 drawn and golden not, none in the
Preview, none after None, none in the crop at rest with None, 4 x 4 during a held crop drag and not
thirds, Golden in the crop, the choice kept in a new editor; two planted faults (a crop drag always in
thirds, no grid over the picture) each failed it. Screenshots on the emulator in portrait and landscape,
with no tool, Crop & turn and Resize, and the app's Mark up and Preview. The whole gate passed over
`e3d3ef4` (17 min 02 s, 862 JVM tests, every module's device cases, both restore checks); the release
checks above. Not done: a review round (a change inside one module, released at the operator's word as
1.4.1 was), real fingers, the tablet, Android 10, TalkBack, a large font, a real device.

## Version 1.4.3 (the join's cut buttons and gap)

Asked for by the operator after 1.4.2, in three messages: "When joining pictures in a n x n grid the X and checkmark sit
on the outer edge of the joined image. They should appear along the edge of image in the grid being edited."; "Looking at
the screenshots the X and checkmark may get lost in a busy image. They are a bit thin. Let's try making them
bolder/thicker."; "The gap adjustment on the join screen is a bit fiddley. It needs fine adjustment controls like
straighten in the crop panel. Also the n.n% (nnpx) goes from one line to using two lines when the gap is 10px+." Inside
T07 (no requirement changed): the X and the checkmark are placed on the cut picture's own edge in every layout; they are
drawn in `feature/join` with 3.5-unit strokes on the icons' 24-unit grid (about 4.1 dp, the shared icons' 2.3), the shared
icons unchanged; the gap's value moved to the Gap line, one line always, with a -1 px and a +1 px either side of the
slider (one output px a press, every 80 ms after 400 ms while held, one undo step a press or hold).

Checked: the module's JVM cases (95) and device cases (16 of 17, the bench skipped by its assumption), among them two new
ones. `JoinCutTest#inAGridTheButtonsSitOnTheCutPicturesEdge`: in a 2 x 2 grid each target's centre within 1 dp of the cut
picture's top or right edge, which lay 401 and 477 px inside the join's; with the 1.4.2 placement it failed. `JoinGapNudgeTest`:
taps, a hold, the ends, and the value one line at 411 dp, at the 1.3 font and at 320 dp with the 1.3 font; with the old 96
dp box it failed at the 1.3 font, and with a hold committing every step it failed on the undo count. T10's
`JoinCutButtonsThroughTheAppTest` passed. Screenshots on the emulator of a 3 x 3 grid's two cuts, thin and bold, and the gap
row in portrait and landscape. The whole gate passed over `f05c97e` (19 min 22 s, 862 JVM tests, every module's device
cases, both restore checks); the release checks above. Not done: a review round (a change inside one module, released at
the operator's word as 1.4.2 was), real fingers, the tablet, Android 10, TalkBack, the dark theme, a real device.

## Version 1.5.0 (the Pastel colours)

Asked for by the operator after 1.4.3: "I was thinking about the theme. I works fine in dark mode but it's a little too
monochromatic. I'd like to try a built in optional color theme for the app. Not a ui redesign, but a pair of light and dark
themes that use pastels for the current design." The theme is a starting value of the design (`architecture.md` §5), not one
of its agreed rows; the change is recorded there as D-40. In `ui/common` (T13): the four schemes as `BenchRoles` values, the
two pastel ones worked out in OKLCH (lavender, mint and peach by role; every surface at the Neutral scheme's own lightness
with a faint tint; the backdrop and the error roles unchanged), `ColourStyle`, and a `style` parameter on the theme that a
nested theme inherits. In the app (T10): the palette button and its menu on the home screen, the choice held as state for
the whole process and kept in the app's preferences. The Neutral schemes' 36 values each were compared with the file as it
was, by script: identical.

Checked: `ThemeContrastTest` (JVM) holds every text pair of all four schemes at 4.5 to 1 or better, the pastel backdrop equal
to the Neutral one, the accents plainly coloured and of different hues; with a paler primary and a tinted backdrop planted,
two of its cases failed. `ThemeTest#thePastelChoiceColoursTheAppAndIsKept` (device): in dark and in light, the home's
background and a home tile read from the screen are Neutral's, then Pastel's after the choice, then Neutral's again; in dark
also the stored word, the help screen and a new start of the activity; with the choice not passed to the theme it failed.
`ColourStylesTest` (JVM) holds the stored words. By hand on the emulator: the debug build's screens in Pastel, dark and
light, portrait, three in landscape, the gallery through its debug host; the release build after a forced stop came back in
Pastel. The operator tried a signed test build of the same source by hand and found the pastels good.

The whole gate passed over `684f7c1` (16 min 30 s, 867 JVM tests, every module's device cases, both restore checks); the
release checks above. Two earlier gate runs over the change failed, neither on a colour: the app's device run had reached
its 8-minute limit and the new case put it over (the limit is now 12 minutes, `plans/T00-foundation.md` D-T00-60), and one
imaging case could not write a file on an emulator whose storage was 94% full with this build's own test data (the run log,
I-16). The shipped file is not the test build byte for byte (3,536,703 bytes both; the hashes differ): two builds of one
source differ here, as every release note above assumes by naming the gate's build.

Not done: a review round (colours and one menu, released at the operator's word as 1.4.1 to 1.4.3 were), the tablet and
Android 10 smoke passes, TalkBack, a real tablet.

## Pictures in the screenshots

**For 1.6**, taken on 2026-12-24 on a phone emulator (Android 16, 1080x2400) from the shipped 1.6.0 file itself, byte for byte
(it was the sixth release candidate when they were taken): four new stills (an outline drawn with the Blur tool, two screens side by side; its four effects on one page; its five shapes; the same picture on
its side), nine retaken because the tool row or the home screen's wording changed (Crop & turn, the four colour schemes, the magnifier, the
circles, the turned text, Resize, Reset and the two home screens) and the moving picture: one scripted run on the courthouse photograph, played 1.3 times
as fast as recorded, 32.3 s, 1,487,965 bytes, 360 px wide.
The card number on the page of effects is made up and the page was generated for the picture; the other
photographs are the public-domain ones below. Outlines, taps and turns are scripted touch input. The rest of the pictures are
of 1.5.0 or, for the two of Preview, 1.2.0; the tablet still of straightening therefore shows the tool row without Blur.
What follows describes the 1.5.0 set as it was taken.

Every still but two, and the moving picture, were of the shipped 1.5.0 file itself (`docs/release/photo-bench-1.5.0.apk`),
retaken on 2026-12-20: 22 stills on the phone emulator (1080x2400) and the tablet emulator (2560x1600), with the status bar
in Android's demo mode. The two Preview stills are from 1.2.0 (the Preview page has not changed; it was not opened again as
a still, though the moving picture passes through it). The colours: Neutral in light mode unless a caption says otherwise;
the join on the tablet and the home screen with its menu are Pastel in dark mode, the two save sheets and the metadata viewer
Pastel in light mode, and `colours-phone.jpg` is four screenshots side by side (Neutral light and dark, Pastel light and
dark). The moving picture starts in Neutral and changes to Pastel in its second step.

The pictures were opened through the app's own gallery, from a folder on the emulator holding seven of the photographs
below (two are the same lake photograph, one scaled and one as downloaded), or shared in singly. The magnifier, the
straighten ruler and the join seam were held down by scripted touch input while the picture was taken; the rotate handle
was turned by a scripted drag; the pinch that changes the gallery's columns cannot be scripted here and is not shown. The
moving picture of 1.5.0, since replaced, was one scripted run of 31.6 s (1,085,091 bytes, 360 px wide, 10 frames a second, 128 colours); its last 2.2 s
are a still of the same session, because the recorder stops at the last change on the screen. The square-pixel still is a
part of the Preview screen at its own size, on a copy of the courthouse photo resized in the app to 400 pixels wide, so that
a double-tap reaches the 4x limit (the emulator's scripted input has no two-finger pinch).
The photographs in
them are public domain; the photographs themselves are not in this repository. The copies
were scaled to 4000 pixels on their long side, which also dropped their metadata (the scaling tool left a comment in each,
which is what Remove metadata reports for them). The
metadata viewer and the Remove metadata stills show the Lake McDonald photograph as
downloaded, unscaled, with the metadata it was published with on Wikimedia Commons (camera,
lens, dates, settings and serial numbers, the photographer's credit, editing history; it
holds no location). Nothing in them is made up and no real person's location is shown.

| Shown | Source | Author or institution | Licence |
|---|---|---|---|
| Lake McDonald at sunrise, Glacier National Park (straighten, crop and Reset, the magnifier, Resize, the four colour schemes, the blur tool's shapes, the two save sheets, the gallery, the metadata viewer and Remove metadata) | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Lake_McDonald_Sunrise_4_12_16_(26171445740).jpg) | National Park Service, Glacier National Park; photo by Jacob W. Frank | Public domain, `{{PD-USGov-NPS}}`: a work of a National Park Service employee made in the course of official duties |
| The Joseph P. Kinneary U.S. Courthouse, Columbus, Ohio (circles and markup, the turned text, the blur tool's outline, the moving picture, Home's question, the gallery and its viewer, Remove metadata, Preview) | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Exterior,_Joseph_P._Kinnerary_U.S._Courthouse,_Columbus,_Ohio_LCCN2010719605.jpg) (Library of Congress, LCCN 2010719605) | Carol M. Highsmith, Carol M. Highsmith Archive, Library of Congress | Public domain, `{{PD-Highsmith}}`: the photographer placed her photographs in the public domain |
| Arches National Park, a red rock overhang, a sandstone fin and desert scrub (the joins, the gallery, Remove metadata) | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Arches_National_Park_(35303679382).jpg) | National Park Service; photo by M. Reed | Public domain, `{{PD-USGov-NPS}}` |
| Arches National Park, slickrock and balanced rocks framed by an arch (the joins) | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Arches_National_Park_(35430398476).jpg) | National Park Service; photo by M. Reed | Public domain, `{{PD-USGov-NPS}}` |
| Arches National Park, a low arch glowing orange (the joins) | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Arches_National_Park_(34660651503).jpg) | National Park Service; photo by M. Reed | Public domain, `{{PD-USGov-NPS}}` |
| Lake McDonald under heavy cloud, Glacier National Park, in portrait format (new in the 1.5.0 pictures: the gallery, and the fourth picture of the phone joins) | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Lake_McDonald_Sunrise_4_3_16_(3)_(25709238604).jpg) | National Park Service, Glacier National Park; photo by Jacob W. Frank | Public domain, `{{PD-USGov-NPS}}` |

## The checklist for the phone and tablet

What to try by hand on the real phone and tablet is in
[the run log's closeout](RUN_LOG.md#closeout).

## Build cost

### Version 1.6.0

Figures as of 2026-12-24 05:20, when this section was written: the last gate run over the closeout
commit and the tag are not in them. Nothing was pushed.

| | |
|---|---|
| Started | 2026-12-23 16:46, when the operator's request for a blur tool was read (run log, "Version 1.6 (DC-07)") |
| Active time | 11 h 39 min. Not counted: 35 minutes waiting for the design's approval (17:04 to 17:39) and 21 minutes at the checkpoint (04:30 to 04:51) |
| The operator's part | The request; four opening answers; the approval of design 6; at the checkpoint, two answers (the seven limits accepted; release locally, no push) |
| Models | `claude-fable-5-2` orchestrating (the design, the briefs, every check of a report, the commits, the triage of the reviews): it wrote no product code. 23 subagents, 18 on Opus and 5 on Sonnet (the Agent tool's names; their exact versions were not read), several resumed for follow-ups (8 resumptions). Reviewed by Codex CLI on `gpt-6.3-astra`, as its own header reported, in 3 requests (on the operator's OpenAI subscription, not in the figures below) |
| API time | 264 minutes, the session meter's own figure |
| Tokens and API responses | Not read: the usage file this session writes holds the meter's cost and time, no token counts |
| Metered cost | $206.52: the session meter read $208.32 at 05:20 and $1.80 at 16:46, when 1.6 started. The meter counts the main session and its subagents. It is Claude Code's estimate at API prices on a subscription, not a bill |
| Weekly meter | 65% at this section (58% at the start) |

**By stage**, from the run log's clock lines:

| Stage | Minutes | What it covers |
|---|---:|---|
| The questions, a prototype and design 6 | 18 | The request read, four questions, the tile approach tried in a throwaway script, the design written (16:46 to 17:04) |
| The build | 98 | The model, the painter, the tool, the editor's row, the app (17:39 to 19:17) |
| The first gate, the stranger's pass and the Solid leak | 192 | Gate 1; a first-time user's pass that found what a Solid hides coming out through a blur beside it; its repair, and the measurements on large JPEGs (19:17 to 22:29) |
| Polish, the planted faults and their gaps | 151 | The margin at 4, polish, eight faults planted by an agent that wrote none of the code, three gaps closed as checks (22:29 to 01:00) |
| Review round 1 and its repairs | 135 | Gate 2, the gallery's timing case, the review's 16 findings, one batch of repairs (01:00 to 03:15) |
| The confirmation, a repair taken out, the reserve | 75 | The growth round a Solid removed after the confirmation, gates 3 and 4, the reserve request, the long-edge measurement, the limits put to the operator (03:15 to 04:30) |
| The release | 30 | The operator's answers applied, the release file and its checks, gate 5, these documents (04:51 to 05:20) |

About a third of the time went to one question, what a Solid lets out beside itself: the leak the stranger's pass
found (repaired), and the fringe the reviewer found (a repair built, narrowed, then taken out: the run log's
incident I-18). Work whose only output is checks was a large share throughout; it was not timed apart.

### Version 1.3.0

Figures as of 2026-12-19 01:23, when this section was written: the last gate run over the closeout
commit, the tag and the push are not in them.

| | |
|---|---|
| Started | 2026-12-18 22:39, when the operator's request for version 1.3 was read (run log, "Version 1.3 (DC-04)") |
| Active time | 2 h 44 min from the request to this section, all active. The operator answered three questions by 22:40, while work went on |
| The operator's part | One message with four requests and three answers |
| Models | `claude-opus-5-5` orchestrating (the design change, the briefs, every check of a report, the commits, the triage of the reviews) and for all 12 subagents. Several subagents were resumed for later work, so a row can span its follow-ups. Reviewed by Codex CLI on `gpt-6.3-astra` in 3 requests (on the operator's OpenAI subscription, in no figure here) |
| API responses | 1,108 |
| Output tokens | 731,968 |
| Input tokens | 2,292 uncached, 4,562,914 written to cache, 251,008,015 read from cache |
| Metered cost | $88.41: the session meter read $870.07 at 2026-12-19 01:23 and $781.66 at 22:39, when 1.3 started. The meter counts the main session and its subagents |
| Weekly meter | 16% at this section (12% at the start of 1.3) |

**By stage**, from the run log's clock lines:

| Stage | Minutes | What it covers |
|---|---:|---|
| The design change and the foundation | 5 | The request read, three questions, design 4 written and tagged, the version (22:39 to 22:44) |
| The parallel tasks | 31 | The name field, the rotate handle, the Home icon and buttons, the X and checkmark and their follow-up (22:44 to 23:15) |
| Integration | 19 | Home wired through the guard, the end-to-end cases, planted faults, the release build (23:15 to 23:34) |
| Gate, review round 1, the stranger's pass starting | 15 | A gate run with the review beside it (23:34 to 23:49) |
| Review and stranger repairs | 40 | Four owners, nine findings and the stranger's short-drag defect (23:49 to 00:29) |
| Confirmation, the reserve, two gate runs | 30 | The confirmation, the reserve repair and its confirmation (00:29 to 00:59) |
| Release and closeout | 24 | The smoke passes, the APK, stills, release checks, this page (00:59 on) |

**By agent**, from Claude Code's own transcripts between 22:39 and 01:23, each API response
counted once:

| Agent | Model | API responses | Input (uncached) | Output | Cache writes | Cache reads | First to last response |
|---|---|---:|---:|---:|---:|---:|---:|
| Main session | `claude-opus-5-5` | 164 | 374 | 85,218 | 246,361 | 44,257,526 | 164 min |
| Subagent: T13: Home icon (v1.3) | `claude-opus-5-5` | 23 | 46 | 13,072 | 161,179 | 3,107,234 | 4 min |
| Subagent: T08: empty name field (v1.3) | `claude-opus-5-5` | 34 | 68 | 17,355 | 186,936 | 5,006,533 | 6 min |
| Subagent: T06: text rotate handle (v1.3) | `claude-opus-5-5` | 58 | 116 | 53,119 | 281,955 | 12,344,347 | 14 min |
| Subagent: T07: join X/check off picture (v1.3) | `claude-opus-5-5` | 92 | 190 | 75,973 | 353,870 | 24,763,138 | 30 min |
| Subagent: T05: editor Home button (v1.3) | `claude-opus-5-5` | 28 | 56 | 21,459 | 179,887 | 4,187,719 | 9 min |
| Subagent: T10: v1.3 integration | `claude-opus-5-5` | 91 | 186 | 58,971 | 668,116 | 21,977,350 | 26 min |
| Subagent: Stranger's pass on 1.3.0 | `claude-opus-5-5` | 167 | 334 | 77,685 | 251,675 | 25,820,396 | 32 min |
| Subagent: T05 repairs v1.3 (1, 6) | `claude-opus-5-5` | 73 | 146 | 62,990 | 253,728 | 14,253,570 | 19 min |
| Subagent: T06 repairs v1.3 (2,3,8,10) | `claude-opus-5-5` | 110 | 228 | 96,790 | 813,841 | 23,296,901 | 57 min |
| Subagent: T07 repairs v1.3 (4,5,6) | `claude-opus-5-5` | 63 | 126 | 63,371 | 249,473 | 11,734,699 | 17 min |
| Subagent: T10 repairs v1.3 (1, 9) | `claude-opus-5-5` | 25 | 52 | 14,859 | 215,306 | 2,496,542 | 18 min |
| Subagent: T12 part 1: release prep 1.3 | `claude-opus-5-5` | 180 | 370 | 91,106 | 700,587 | 57,762,060 | 52 min |
| **All agents** | `claude-opus-5-5` | 1,108 | 2,292 | 731,968 | 4,562,914 | 251,008,015 | |
| **The run** | all models | 1,108 | 2,292 | 731,968 | 4,562,914 | 251,008,015 | |

### Version 1.2.0

Figures as of 2026-12-18 21:22, when this section was written: the last gate run over the closeout
commit, the tag and the push are not in them.

| | |
|---|---|
| Started | 2026-12-18 16:35, when the operator's request for version 1.2 was read (run log, "Version 1.2 (DC-02)") |
| Active time | 4 h 47 min from the request to this section, all active. The operator answered four questions by 16:40 and one more (DC-03) in about a minute at 20:37, while work went on |
| The operator's part | One message with three requests, four answers, and one answer to DC-03 (one more repair round) |
| Models | `claude-opus-5-5` orchestrating (the design change, the briefs, every check of a report, the commits, the triage of the reviews) and for 11 subagents; `claude-sonnet-5-5` for 1. Several subagents were resumed for later work, so a row can span hours. Reviewed by Codex CLI on `gpt-6.3-astra` in 3 requests (on the operator's OpenAI subscription, in no figure here) |
| API responses | 1,647 |
| Output tokens | 1,416,988 |
| Input tokens | 3,414 uncached, 9,028,235 written to cache, 452,807,308 read from cache |
| Metered cost | $162.39: the session meter read $778.74 at 2026-12-18 21:22 and $616.35 at 16:40, when 1.2 started. The meter counts the main session and its subagents |
| Weekly meter | 12% at this section (7% at the start of 1.2) |

**By stage**, from the run log's clock lines:

| Stage | Minutes | What it covers |
|---|---:|---|
| The design change and the foundation | 19 | The request read, four questions, design 3 written and tagged, the region renderer's contract (16:35 to 16:54) |
| The parallel tasks | 53 | The region renderer, the Preview page and loupe, cut then confirm; then the hosts' Preview buttons and loupes (16:55 to 17:48) |
| The loupe's first frames and integration | 60 | Two repairs of a first-draw stall (D-38); the app's end-to-end cases and planted faults (17:46 to 18:47) |
| Gate and the stranger's pass, review round 1 | 22 | A gate run; 32 minutes of use by a tester who saw no code, with the review running beside it (18:47 to 19:09) |
| Review and stranger repairs | 39 | Five owners in parallel, 13 findings and the stranger's items (19:09 to 19:48) |
| Confirmation, the reserve, two gate runs | 47 | The confirmation, a reserve repair that failed (D-39), a flaky check traced to a product defect (19:48 to 20:35) |
| DC-03 | 27 | The operator's added round: the cause found, the fix, its confirmation, the release gate (20:35 to 21:02) |
| Release and closeout | 20 | The smoke passes, the APK, stills, release checks, this page (21:02 on) |

**By agent**, from Claude Code's own transcripts between 16:35 and 21:22, each API response
counted once:

| Agent | Model | API responses | Input (uncached) | Output | Cache writes | Cache reads | First to last response |
|---|---|---:|---:|---:|---:|---:|---:|
| Main session | `claude-opus-5-5` | 208 | 492 | 122,619 | 437,342 | 61,114,963 | 287 min |
| Subagent: T00 v1.2 foundation | `claude-opus-5-5` | 39 | 78 | 56,086 | 232,669 | 7,063,312 | 13 min |
| Subagent: T04 v1.2 region renderer | `claude-opus-5-5` | 55 | 110 | 87,571 | 261,843 | 11,725,576 | 19 min |
| Subagent: T13 v1.2 preview and loupe | `claude-opus-5-5` | 189 | 382 | 259,138 | 1,419,323 | 69,798,112 | 234 min |
| Subagent: T07 v1.2 cut and confirm | `claude-opus-5-5` | 162 | 326 | 186,897 | 1,069,933 | 60,409,246 | 85 min |
| Subagent: T05 v1.2 preview and loupe | `claude-opus-5-5` | 153 | 326 | 123,463 | 2,233,051 | 47,175,221 | 190 min |
| Subagent: T10 v1.2 integration | `claude-opus-5-5` | 152 | 308 | 105,264 | 871,316 | 50,462,739 | 153 min |
| Subagent: Stranger's pass on 1.2.0 | `claude-opus-5-5` | 259 | 518 | 96,114 | 246,257 | 41,803,235 | 34 min |
| Subagent: T04 v1.2 review repairs | `claude-opus-5-5` | 67 | 136 | 71,479 | 489,017 | 13,772,064 | 61 min |
| Subagent: T13 v1.2 review repairs | `claude-opus-5-5` | 55 | 110 | 66,626 | 235,050 | 10,213,339 | 16 min |
| Subagent: T07 v1.2 review repairs | `claude-opus-5-5` | 130 | 262 | 136,178 | 764,253 | 34,237,679 | 48 min |
| Subagent: T00 v1.2 review repairs | `claude-sonnet-5-5` | 21 | 42 | 27,434 | 166,850 | 2,655,084 | 4 min |
| Subagent: T12 v1.2 release, docs part | `claude-opus-5-5` | 157 | 324 | 78,119 | 601,331 | 42,376,738 | 105 min |
| **All agents** | `claude-opus-5-5` | 1,626 | 3,372 | 1,389,554 | 8,861,385 | 450,152,224 | |
| **All agents** | `claude-sonnet-5-5` | 21 | 42 | 27,434 | 166,850 | 2,655,084 | |
| **The run** | all models | 1,647 | 3,414 | 1,416,988 | 9,028,235 | 452,807,308 | |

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
