---
id: T12-release
title: Release
status: done  # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T11]
owns:
  - plans/T12-release.md
  - README.md
  - docs/BUILD.md
  - docs/screenshots/**
  - docs/release/**
  - THIRD_PARTY_NOTICES.md
  - LICENSE
  - tools/**
reads:
  - architecture.md
  - AGENTS.md
  - docs/RUN_LOG.md
  - docs/BRIEF.md
  - plans/*.md
  - plans/T00-foundation.md
  - scripts/lib/manifest-check.mjs
updated: 2026-12-26
---

# T12: Release

## 1. Purpose

Someone who has never seen Photo Bench opens the repository and sees what it is, what it looks like and how to put it on a phone; the signed APK is at `docs/release/photo-bench-1.0.0.apk` and a check proves it is the release; `docs/BUILD.md` says how it was built, what was checked and what was not, every known limit; `THIRD_PARTY_NOTICES.md` lists what ships in the APK.

## 2. Context and orientation

- **When it runs:** last, alone, after T11, the review round, its repairs and the confirmation (`architecture.md` §8). The product does not change in this task. A defect found here goes back to its plan through the orchestrator (as T10 §5 "Defects found elsewhere"), and the APK is built again after the fix.
- **The model and the rules** (outside this repository; the orchestrator's brief gives their locations): the neighbouring build `Platonic_solids_viewer`'s `README.md` and `docs/BUILD.md` (the form the operator kept) and how its pictures were made (its `plans/T09-public-release.md`); the go-claude-go skill's `assets/readme-template.md` and `assets/build-doc-template.md`; the rules in the skill's `references/plans.md`, "The README and the build page". Follow them; where this plan is silent, they decide.
- **What differs here:** an Android app, not a page. The repository is private and has no site, so the way in is the APK's path and the one action that installs it. No licence has been chosen (A10). Screenshots come from the emulators with `adb exec-out screencap` through `node scripts/device.mjs shot`, never from the operator's phone or photos.
- **Inputs:** the release build (T00's `app/build.gradle.kts`, T00 M7 item 1: signed from the properties file `-Ppb.keystoreProperties=<path>` names, else `keystore.properties` in `.keystores/photo-bench/` under the user's home folder, with the keys `storeFile`, `storePassword`, `keyAlias`, `keyPassword`, else the four `PHOTO_BENCH_*` environment variables; the keystore made in T10 M7, its certificate fingerprint in T10's Progress); the gate's last output; each plan's Progress, Surprises and Outcomes; `docs/RUN_LOG.md` (reviews, the stranger's pass, the closeout section that the orchestrator writes, `## Closeout`).
- **Devices:** the phone AVD and the tablet AVD, brought up by the orchestrator (`emu.mjs` is theirs), one at a time if memory needs it; used only through `node scripts/device.mjs` (`shot`, `install`, `uninstall`, `shell`, `push`, `pull`, `rm`, T00 §4.8) under the lease as task `T12` (`--task T12`).

## 3. Scope

- **Owns:** `README.md`, `docs/BUILD.md`, `docs/screenshots/**`, `docs/release/**`, `THIRD_PARTY_NOTICES.md`, `tools/**` (`tools/release-check.mjs`, `tools/notices.mjs`, `tools/docs-check.mjs`), this plan.
- **Read-only:** everything else, the product included.
- **Non-goals:** a licence file (one README line says none has been chosen); the two "Build cost" sections beyond the line "Filled in at the closeout." (the orchestrator writes them); the operator's phone and tablet checklist (the orchestrator writes it in the run log's closeout; the build page links to it); the tag, the commit and the push (the orchestrator's); any change to the product.

## 4. Interfaces

- **Consumes:** `./gradlew :app:assembleRelease` and `:app:dependencies --configuration releaseRuntimeClasspath`; the SDK's `build-tools/36.1.0/apksigner.bat` and `aapt2.exe` and the JDK's `keytool` (found as T00's `scripts/lib/paths.mjs` finds them; nothing is copied); `node scripts/device.mjs`; `node scripts/plans-check.mjs`; `checkReleaseManifest(apkPath)`, exported by T00's `scripts/lib/manifest-check.mjs` (T00 §4.8, M7 item 3: the permissions, the SDK levels, backup off and both share targets with their labels, the same code the gate runs), which `release-check` imports and calls rather than repeating it; `ffmpeg` and `ffprobe` on the PATH.
- **Provides:**
  - `node tools/release-check.mjs <apk> [--on phone|tablet]` (default `phone`). Checks, each printed as one line `PASS <name>` or `FAIL <name>: <why>`, and the exit code 0 (all pass), 1 (a check failed) or 2 (something it needs is missing: no keystore, no `apksigner`, no device; it says which, never where):
    1. **signed with the release key:** `apksigner verify --print-certs <apk>` exits 0 and its `Signer #1 certificate SHA-256 digest` equals the keystore's certificate SHA-256 from `keytool -list -v -keystore <file> -alias <alias> -storepass:env PB_KS_PASS`, the password read from the properties file (or the environment) into the child's environment only. Prints the digest (public) and nothing of the password, the properties file or its folder's path;
    2. **version:** `aapt2 dump badging`: `package: name='com.highsierralabs.photobench'`, `versionName='1.0.0'` (the SDK levels are check 3's);
    3. **manifest: no permissions, SDK levels, backup off, both share targets:** `checkReleaseManifest(<apk>)` from `scripts/lib/manifest-check.mjs`, called, not re-implemented: no `uses-permission` naming `android.permission.*` and none outside its allow-list (AndroidX core's own `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` is expected); `minSdkVersion:'29'`, `targetSdkVersion:'36'`; `allowBackup` false and `dataExtractionRules` set (D-22); two exported components of the package with `SEND` and `SEND_MULTIPLE` filters for `image/*`, labelled "Photo Bench" and "Remove metadata". Every failure it reports is printed as a `FAIL` line; a `QUALIFY` line it prints (share targets or backup not checkable) is a `FAIL` here, since the release has both. `release-check` prints the permission lines it was given (public);
    4. *(merged into 3: the first draft's separate share-target and backup check is now part of `checkReleaseManifest`)*;
    5. **installs over itself:** on the emulator role: if an installed `com.highsierralabs.photobench` has a different signer (a debug build), it is uninstalled with `device.mjs uninstall` and that is printed; `device.mjs install` of the APK, then again (`install -r`), both succeed; `am start -W` of the launcher activity reports `Status: ok` and the process is running afterwards (`pidof`). Never on `real-phone`.
  - `node tools/notices.mjs` writes `THIRD_PARTY_NOTICES.md` from the release runtime classpath (M2); `--check` compares the file with a fresh run and exits 1 on a difference.
  - `node tools/docs-check.mjs`: every relative link and image in `README.md` and `docs/BUILD.md` resolves to a file in the tree, every `#anchor` to a heading of its target; every picture in `docs/screenshots/` is referenced; exits 1 otherwise.

## 5. Plan of work

**M1. The release APK and its check.** Goal: the file the brief asks for, proven. Work:
- Read `git status --porcelain` (read-only): nothing outside this task's paths may be modified or untracked; otherwise stop and tell the orchestrator. Record `git rev-parse HEAD`: the commit the APK is built from.
- `./gradlew :app:assembleRelease` (the JDK named first, `AGENTS.md` §1); copy the signed APK to `docs/release/photo-bench-1.0.0.apk`; record its size and SHA-256.
- Write `tools/release-check.mjs` as in §4, its own parsing (the `apksigner` and `keytool` digests, the badging line) in functions that `node tools/release-check.mjs --selftest` feeds with recorded tool output (saved from the real run into `.tmp/T12/`, never committed) and with edited copies of it: `versionName='1.0.1'`, a digest that differs from the keystore's, a package name that differs; each must give its `FAIL` line. The manifest faults (a `uses-permission: name='android.permission.INTERNET'` line, the alias's filter removed, `allowBackup` true) are `checkReleaseManifest`'s, and T00's `scripts/test/manifest-check.test.mjs` already plants them; the self-test here checks only that a failure and a `QUALIFY` line from it (a stub in the self-test) each come out as a `FAIL` line of check 3. Then on real files: the copy passes; the debug APK fails check 1 (debug key) and the unsigned build (`app-release-unsigned.apk`, from `./gradlew :app:assembleRelease -Ppb.keystoreProperties=<a path that does not exist>` with no `PHOTO_BENCH_KEY...` variable set) fails check 1 too. Run it on the copy with the phone AVD up.
- Scan the APK as the `pre-push` hook will (it scans binary files as bytes, kit 1.1; read `.githooks/pre-push` for how to run its scan on one file, read-only) for home-folder paths, the machine's name and the account name; a hit is reported by file and offset, never the text, and stops the task (the build would be leaking a path into a tracked binary).
Proof: `release-check` prints four `PASS` lines (checks 1, 2, 3 and 5) on `docs/release/photo-bench-1.0.0.apk`; the planted faults' `FAIL` lines; the scan is clean; the commit, size and SHA-256 in Progress.

**M2. Third-party notices.** Goal: what ships, by name and licence, taken from the build, not from memory. Work: `tools/notices.mjs` runs `./gradlew :app:dependencies --configuration releaseRuntimeClasspath --console=plain`, takes every resolved `group:artifact:version` (the version after `->` where Gradle shows one; `(*)` repeats and `(c)` constraints skipped), and reads each module's licence from its POM in the Gradle cache (`<GRADLE_USER_HOME or the home folder>/.gradle/caches/modules-2/files-2.1/<group>/<artifact>/<version>/*/<artifact>-<version>.pom`, `<licenses>`, following `<parent>` POMs when a POM has none). The file groups the modules by licence (expected: Apache-2.0 for AndroidX, Jetpack Compose, the Kotlin standard library, kotlinx.coroutines and their AndroidX and Google dependencies such as `listenablefuture`, `jspecify`, JetBrains annotations), says the list is the runtime classpath, which R8 shrinks (so it may name code that is not in the APK, never the reverse), and gives the Apache License 2.0 text once. A module whose licence is not Apache-2.0 or MIT, or cannot be found, stops the task and is reported: A5 allows nothing else, and it would mean a library arrived unnoticed. Compare the groups with the help screen's licence list (T10 M5); a difference is a defect for T10.
Proof: `node tools/notices.mjs --check` exits 0; the module count and the licence groups in Progress.

**M3. Screenshots.** Goal: pictures taken, not described, of the release build. Work:
- Pictures to edit: public-domain photographs (preferred: works of the U.S. federal government such as NASA images, or files marked CC0 or public domain on Wikimedia Commons), downloaded into `.tmp/T12/pictures/`, each recorded with its source address, author and licence for `docs/BUILD.md` ("Pictures in the screenshots"); and generated ones made by a scratch script (a screenshot-like picture with white margins for the join's empty-space trim). Never the operator's photos, never a picture with a person who could be identified.
- Install the release APK on the phone AVD (`release-check` step 5 leaves it installed). Push the pictures under `/data/local/tmp/photobench-t12/`, copy them into `Pictures/Samples/` with `device.mjs shell` and have them indexed (the way T10 M7 found), and open them through the app's own Photo Picker by `device.mjs shell -- input` taps found from `uiautomator dump` (the picker itself is not photographed). For a clean status bar, the system UI demo mode (`settings put global sysui_demo_allowed 1`, `am broadcast -a com.android.systemui.demo -e command enter`, clock 12:00, full battery, no notifications), turned off and `sysui_demo_allowed` set back to 0 afterwards.
- The stills (starting list; a lead and four to six that show the range, plus the controls, never six of the same): the lead, the editor on the tablet in landscape with a photo straightened (the fine grid showing) and the tools beside it; the editor on the phone with a crop box and handles; markup on the phone (text in a box, an arrow); a 2x2 join on the tablet with seam handles; the save sheet with a target size and "It will be ... at quality ..."; Remove metadata's report for a photo that carries location and camera fields (a public-domain photo's own EXIF, or one with fabricated GPS added by a scratch script, said in the caption); the home screen in dark. Each from `node scripts/device.mjs shot --on <role> --task T12 --out .tmp/T12/<name>.png`, opened and checked (no path, no notification, no device name, no state the app cannot reach), then made JPEG with `ffmpeg -i <png> -vf scale=<w>:-1 -q:v 3 docs/screenshots/<name>.jpg` (phone 540 px wide, tablet 1280 px; starting values; each under 400 kB), and the JPEG opened again.
Proof: the stills in `docs/screenshots/`, each described in Progress with its size in bytes.

**M4. The moving picture.** Goal: the app in use, at most 30 s and 10 MB. Work: on the phone AVD with the release build, a scratch script drives one short story through `device.mjs shell -- input` (open a photo, drag a crop handle, nudge the straighten, draw an arrow, add a text, open the save sheet with a target size, save) while `device.mjs shell -- screenrecord --time-limit 30 /data/local/tmp/photobench-t12/use.mp4` records; `device.mjs pull` it into `.tmp/T12/`; `ffmpeg -i use.mp4 -vf "fps=10,scale=360:-1:flags=lanczos,split[a][b];[a]palettegen=max_colors=128[p];[b][p]paletteuse" -loop 0 docs/screenshots/in-use.gif`. Read back with `ffprobe -v error -show_entries format=duration,size` (at most 30 s, at most 10,000,000 bytes) and look at two frames extracted to PNG. Too big: shorter or smaller, not left out. If `screenrecord` fails on the emulator (some graphics modes refuse it), a sequence of `device.mjs shot` stills at about 4 a second assembled with `ffmpeg -framerate 4`; if both fail, no moving picture, and Progress and the build page say so. The controls stay visible: in an editor they are what is shown (the template's "controls hidden" fits a display piece, not this; §10).
Proof: the GIF's duration and size in Progress, two frames looked at and described.

**M5. The README and the build page.** Goal: the two documents, by the templates and the rules. Work:
- **`README.md`**, a showcase (no stack, command, plan, task id or agent above "Under the hood"): the way in on one line, **"Install: open [`docs/release/photo-bench-1.0.0.apk`](docs/release/photo-bench-1.0.0.apk) on an Android phone or tablet (Android 10 or later) and allow the install when Android asks."**; one paragraph in a user's words; the lead still; the grid; "What it does" (six to ten bullets with bold openings, every number true of the release: open by picker or share, the editor's tools, markup, joins and seam trimming, saving with a size limit, Remove metadata, phone and tablet, light and dark); "How to use it" with the GIF and a table of the gestures read from the code at the release (T05, T06, T07: handle drags, pinch, pan when zoomed, long-press to reorder, tap to select, the dial and its nudges, and so on; no keys table, the app has no keyboard shortcuts unless the code shows some); the controls still; **"Your pictures and your privacy"**, saying only what a check showed: no network permission and no backup (`release-check` 3), the original never changed (OUT-1's cases), every saved file without metadata (OUT-4's cases), copies kept inside the app for at most 7 days (T04, T10); "Good to know": Android 10 or later; Ultra HDR is not kept (standard dynamic range); HEIC is cleaned as a JPEG copy (and, if T04 M8 found no HEIC to test with, that opening HEIC is unverified); what it was checked on (the emulators by name and Android version, the Pixel 9 Pro XL only as far as the phone suite ran, from the run log) and what not (other makers, the real tablet unless connected); the link to "Known limits"; "Under the hood" (one paragraph: Kotlin, Compose, AndroidX only; one description drawn twice, D-01); "Build cost" with the one line "Filled in at the closeout."; "License": "No licence has been chosen for this repository yet." and where the notices are, with "the app ships only AndroidX, Jetpack Compose and Kotlin libraries, all under the Apache License 2.0".
- **`docs/BUILD.md`**, by the build template's headings: "How it was built" (the stack table of `architecture.md` §2.1, what ships and what is test-only, JDK 21 and Node 24; the commands with times; the APK's path, size, SHA-256 and **the commit it was built from**; signing: the key is outside the repository in `%USERPROFILE%\.keystores\photo-bench\`, its certificate SHA-256, and that **without a backup of that folder no update can be installed over v1.0.0**); "What was checked, and what was not" (the gate's members, counts and time from its last run; what the device cases read: pixels of the screen and of saved files, the saved bytes with two parsers, MediaStore rows, intents; the devices: phone AVD in the gate, tablet and Android 10 AVDs in smoke passes, the Pixel 9 Pro XL in the phone suite, with what ran where from the run log; the deliberate faults, counted from the plans' Progress; looked at, not measured; not verified, from `architecture.md` §1's gaps and the plans' Outcomes; who reviewed, from the run log); "Known limits" (every limit in the plans' Outcomes and Surprises and §1's gaps, in a user's words first, T04's HEIC statement among them); "Pictures in the screenshots" (each source and licence); "The checklist for the phone and tablet": one line linking to [the run log's closeout](RUN_LOG.md#closeout), where the orchestrator writes it; "Build cost" with the one line "Filled in at the closeout.".
- `node tools/docs-check.mjs` and read both documents once more against what the checks showed: no line states what no check or look showed.
Proof: `docs-check` exits 0; every picture referenced and looked at; the two "Build cost" sections hold exactly the one line.

**M6. Acceptance and hand-off.** Goal: everything green on the final tree. Work: `node scripts/plans-check.mjs --unowned` (every new file has an owner); `node tools/release-check.mjs docs/release/photo-bench-1.0.0.apk` again; `node tools/notices.mjs --check`; `node tools/docs-check.mjs`; the `pre-push` scan, as in M1, over every file this task added; and the pictures' own metadata, read by a scratch Node script that walks the JPEG segments (no `Exif` or XMP APP1, no COM) and the GIF blocks (no comment extension; the `NETSCAPE2.0` loop block is expected). The report to the orchestrator lists the commit the APK was built from (to tag), the files to commit, the release-check output, and **the reminder for the closeout: back up the keystore folder**.
Proof: the outputs in Progress.

**M7. Version 1.1.0 (DC-01, `architecture.md` §11).** Goal: the 1.1.0 release beside 1.0.0, proven, shown and
described; the product is not changed. Work: the orchestrator's gate run 3 builds the signed APK from `9883c17`
(`.tmp/gate/b/app/outputs/apk/release/app-release.apk`); it is copied to `docs/release/photo-bench-1.1.0.apk`
(1.0.0's file stays), its size, SHA-256 and commit recorded. `tools/release-check.mjs` 1.1 knows both releases
(versionName and versionCode: 1.0.0 is 1, 1.1.0 is 2), picks one by `--release` or the file name, pins the signer to
1.0.0's certificate as well as the keystore's, and before installing an older release over a newer one uninstalls
it; its self-test gains the cases for these. The notices are checked again (`--check`). One still from phone4 for each
addition (a circle outline and filled, the editor's top bar with Reset, a join with end handles, the save sheet with a
typed name, the metadata viewer on a public-domain photo's own published metadata), one tablet still of an addition,
1.0 stills retaken only where they show something out of date. README and `docs/BUILD.md` updated: the additions as
part of the product, "What's new in 1.1" near the end of the README, BUILD.md's "What was checked, and what was not"
and "Known limits" from the run log and the plans' v1.1 Outcomes; both "Build cost" sections exactly "Filled in at
the closeout." (the orchestrator rewrites them).
Proof: `release-check` on both APKs (four PASS lines each), the self-test, `notices --check`, `docs-check`, the byte
scan over the new files, the pictures' own metadata, each still looked at.

**M8. Version 1.2.0 (DC-02, `architecture.md` §12; A10).** Goal: the 1.2.0 release beside 1.0.0 and 1.1.0, proven,
shown and described; the product is not changed. In two parts (orchestrator, 2026-12-18), because one batch of review
repairs (T07 in `feature/join`, T05 in `feature/editor`) is still running:
- **Part 1 (now):** `tools/release-check.mjs` 1.2 knows 1.2.0 (versionCode 3) as the latest, its self-test extended
  (1.2.0 passes for 1.2.0; 1.1.0 fails for 1.2.0 and the reverse; 1.2.0 with versionCode 2 fails; the file-name pick
  and "latest" include 1.2.0) and seen to fail on a copy without the 1.2.0 row. README and `docs/BUILD.md` written for
  1.2 from `docs/RUN_LOG.md` (Clock "Version 1.2 (DC-02)", Reviews, Decisions), `architecture.md` §12 and D-38 and the
  plans' v1.2 Outcomes, with placeholders where part 2 decides: the APK's size, SHA-256 and commit (`SIZE-1.2.0`,
  `SHA256-1.2.0`, `COMMIT-1.2.0` in BUILD.md's release table, and the row linked once the file exists); the install
  line and the "What's new in 1.2" link still name 1.1.0 (the file that exists), so `docs-check` passes; HTML comments
  `T12 part 2:` mark where the final gate, smoke passes and the review's confirmation go, where the new stills go, and
  the "Pictures in the screenshots" paragraph to rewrite. Both "Build cost" sections untouched. The stills plan below.
  `node tools/docs-check.mjs` exit 0.
- **Part 2 (with the final release APK):** copy it to `docs/release/photo-bench-1.2.0.apk`, record size, SHA-256 and
  the commit; `release-check` on 1.2.0 (four PASS), then 1.1.0's and 1.2.0's again over it (the update path), on the
  emulator role given; `--selftest`; `notices --check`; the stills and the GIF below; README and BUILD.md finished (the
  placeholders, the install line to 1.2.0, the final gate and review figures, the new and removed pictures, every
  `T12 part 2:` comment gone); `docs-check`; the byte scan over the new files and the APK; the pictures' own metadata;
  `plans-check --unowned`.

**The stills for 1.2** (all from the final release build; generated or public-domain pictures only, the ones in
`.tmp/T12/pictures/` with `SOURCES.md`, never the operator's photos; demo mode; phone 540 px wide, tablet 1280 px; each
opened as PNG and again as JPEG; COM dropped). Held gestures by `device.mjs shell -- input motionevent DOWN x y`, `MOVE`
steps, the shot after about 500 ms, then `UP`:

| New or retaken | Shows | Device | Picture |
|---|---|---|---|
| new `preview-phone.jpg` | Two phone screens side by side (as `reset-phone.jpg`): Preview at fit on an edited picture (cropped, marks on it), bars hidden, the close button; then zoomed to 4x actual pixels on a mark's edge, the pixels as squares | phone | courthouse, with the arrow and circles |
| new `loupe-crop-phone.jpg` | Crop & turn, a crop edge held mid-drag: the magnifier up and left of the finger, the line through its centre on the edge, the shade beyond it | phone | lake (landscape) |
| new `join-cut-phone.jpg` | A join with a cut waiting after the lift: the committed layout, the shaded part, the X and the checkmark above the handle, the other handles hidden, the controls greyed | phone | three Arches photos in a column |
| new `join-cut-tablet.jpg` (replaces `join-ends-tablet.jpg`) | Tablet landscape, a row of three, a seam handle held mid-drag: the pictures at their sizes, the shade, the magnifier on the cut line, the controls beside | tablet | three Arches photos |
| retaken `straighten-tablet.jpg` (the lead) | As in 1.1; the top bar now has Preview | tablet | lake |
| retaken `crop-phone.jpg` (the controls still) | As in 1.1; Preview in the top bar | phone | lake |
| retaken `circle-phone.jpg` | As in 1.1; Preview in the top bar | phone | courthouse |
| retaken `rename-phone.jpg` | As in 1.1; Preview in the (dimmed) top bar | phone | courthouse |
| retaken `reset-phone.jpg` | As in 1.1; Preview in the top bar | phone | lake |
| retaken `join-ends-phone.jpg` | A column with an end trim, accepted with the checkmark; title "2 pictures", Preview beside Next | phone | two Arches photos |
| retaken `in-use.gif` | The 1.1 story with the magnifier held on a crop corner and Preview opened, double-tapped and closed before the save; at most 30 s, 10 MB; shortened (no text) if needed | phone | lake |

Stale and why: every editor and join still shows the 1.1 top bar (no Preview: seen in `circle-phone.jpg`,
`rename-phone.jpg`, `join-ends-tablet.jpg`), and the join title is now "N pictures"; the join stills show trims made in 1.1, when the layout closed up
during the drag, which no longer happens (a cut waits for its checkmark). Kept: `home-dark-phone.jpg`,
`viewer-phone.jpg`, `remove-metadata-phone.jpg` (screens 1.2 did not touch). If time runs short the retakes go in this
order: the lead, `crop-phone`, the joins, the GIF, then the rest; anything not retaken is said in BUILD.md as from 1.1.0.

**M9. Version 1.3.0 (DC-04, `architecture.md` §13).** Goal: the 1.3.0 release beside 1.0.0, 1.1.0 and 1.2.0,
proven, shown and described; the product is not changed. Written 2026-12-19 before any change
(`.tmp/RUN/v13-common.md`). Two parts, as M8 (orchestrator, 2026-12-19): the product is in its confirmation round and
gate run 2.
- **Part 1 (now; no emulator, no APK built or copied):** `tools/release-check.mjs` 1.3 knows 1.3.0 (versionCode 4)
  as the latest; its self-test gains the cases (1.3.0 badging passes for 1.3.0; 1.2.0 fails for 1.3.0 and 1.3.0 for
  1.2.0, each naming both fields; 1.3.0 with versionCode 3 fails; the file-name pick and "latest" include 1.3.0;
  dumpsys reads versionCode 4) and is seen to fail on a copy without the 1.3.0 row (`.tmp/T12/rcb/`). Install logic
  unchanged: 1.3.0 over an installed 1.0.0, 1.1.0 or 1.2.0 (same signer, lower versionCode) is "installing over it",
  and an older release over 1.3.0 uninstalls it first. README and `docs/BUILD.md` drafted for 1.3 from the run log
  (Clock "Version 1.3 (DC-04)", DC-04, Reviews, I-12), `architecture.md` §13 and the plans' v1.3 Outcomes (T05 M12 and
  M13, T06 M6 and M7, T07 M13 and M14, T08 M8, T10 M12 and M13, T13 M13), with placeholders where part 2 or the
  orchestrator decides, each a token `[[PART2: ...]]` or `[[ORCH: ...]]` (grep for `[[`) or an HTML comment
  `<!-- T12 part 2: ... -->`: the APK's size, SHA-256 and commit; the final gate; the confirmation round; devices;
  the new stills; "Pictures in the screenshots"; the build cost (the orchestrator's). Links stay on files that exist
  (the install line names 1.2.0 until the 1.3.0 file is copied), so `docs-check` passes.
- **Part 2 (with the final release APK):** as M8 part 2: copy to `docs/release/photo-bench-1.3.0.apk`, size,
  SHA-256, commit; on the emulator role given, `release-check` on 1.3.0 (four PASS), then each of 1.0.0, 1.1.0 and
  1.2.0 followed by 1.3.0 over it (the update path, first install time kept); the tablet once; `--selftest`;
  `notices --check`; the stills and the GIF below; every placeholder and `T12 part 2` comment gone; `docs-check`;
  the byte scan over the new files and the APK; the pictures' own metadata; `plans-check --unowned`.

Acceptance (M9): `--selftest` all cases as expected, exit 0, and exit 1 on the copy without the 1.3.0 row;
`docs-check` exit 0 after part 1 and after part 2; four PASS lines on 1.3.0 and the three update runs (part 2); no `[[`
token or `T12 part 2` comment left after part 2; each still opened as PNG and as JPEG; byte scan clean.

**The stills for 1.3** (part 2, all from the final release build; the pictures in `.tmp/T12/pictures/` with
`SOURCES.md`: the public-domain photographs and generated ones, never the operator's photos; demo mode; phone 540 px
wide, tablet 1280 px; each opened as PNG and again as JPEG; COM dropped; the same tools as 1.2: `.tmp/T12/pb.mjs`
driving `device.mjs` share intents, the Photo Picker for joins, `input motionevent DOWN`/`MOVE`/shot after about
500 ms/`UP` for held gestures, `screenrecord` for the GIF, `ffmpeg` and `.tmp/T12/picmeta.mjs --fix`):

| New or retaken | Shows | Device | Picture |
|---|---|---|---|
| new `rotate-text-phone.jpg` | Markup, a selected text ("Main entrance", Box) turned about 20 degrees, its outline turned with it, the round handle on its stem; the top bar with Home right of Reset | phone | courthouse |
| new `join-cut-row-phone.jpg` | A row of two or three in landscape, or a 2-picture row in portrait, a seam cut waiting: the red X and green checkmark side by side just above the picture, centred on the line, nothing over the picture | phone | Arches photos |
| new `name-empty-phone.jpg` | The save sheet with the name field cleared: empty, the cursor at its start, "Left empty, it is saved as ..." under it | phone | courthouse |
| new `home-guard-phone.jpg` (only if it adds something beside the others) | Home pressed with an edit: "Discard your changes?", Discard and Keep editing | phone | lake |
| retaken `join-cut-phone.jpg` | The column of three, the bottom end cut waiting: X over the checkmark just right of the picture, centred on the line; Home in the top bar; the reserved strips | phone | three Arches photos |
| retaken `join-cut-tablet.jpg` | As in 1.2 (row of three, seam held, the magnifier), the top bar with Home | tablet | three Arches photos |
| retaken `straighten-tablet.jpg` (the lead) | As in 1.2; Home in the top bar | tablet | lake |
| retaken `crop-phone.jpg` (the controls still) | As in 1.2; Home in the top bar | phone | lake |
| retaken `circle-phone.jpg`, `loupe-crop-phone.jpg`, `reset-phone.jpg` | As in 1.2; Home in the top bar | phone | courthouse, lake |
| retaken `rename-phone.jpg` | As in 1.2 (a typed name, the size limit); Home in the dimmed top bar | phone | courthouse |
| retaken `join-ends-phone.jpg` | As in 1.2, after the checkmark; Home in the bar, the strips | phone | Arches photos |
| retaken `in-use.gif` | The 1.2 story, with a text placed and turned by its handle before Preview and the save; at most 30 s and 10 MB, the magnifier hold shortened if needed | phone | lake |

Stale and why: every editor and join still shows a top bar without Home; the join stills show the 1.2 X and checkmark
on discs over the picture and the picture at its 1.2 fit (no strips); the GIF shows the old bar. Kept:
`home-dark-phone.jpg`, `viewer-phone.jpg`, `remove-metadata-phone.jpg` (screens 1.3 did not touch),
`preview-phone.jpg` and `preview-pixels-phone.jpg` (the Preview page has no top bar; to be checked against the 1.3
build once, and retaken only if it differs). If time runs short the retakes go in this order: the lead, the two join
cuts, the rotate still, `crop-phone`, the GIF, then the rest; anything not retaken is said in BUILD.md as from 1.2.0.

### Version 1.6 (DC-07), M17: release 1.6.0, the blur tool

Written by the orchestrator with design 6 (`architecture.md` §15.3, A10, A12); the executor fills in
the detail before its first change. Two parts, because of the checkpoint.

- **While the operator tries the candidate:** the README (the blur tool in "What it does", a "What's
  new in 1.6", the caution of BL-7 under what a user would ask before trusting it, the limits a user
  meets first), `docs/BUILD.md` (what was checked and what was not for 1.6, the new known limits,
  the review, the planted faults; its "Build cost" section holds "Filled in at the closeout." until
  the orchestrator writes it), and the stills: taken from the candidate on an emulator with the
  public-domain pictures already used for the README, never the operator's; a lead still of the
  tool, one of each effect, one of the shapes; each looked at before it goes in.
- **After the operator's answer:** `docs/release/photo-bench-1.6.0.apk` (the gate's signed release
  build of the committed tree), `tools/release-check.mjs` over it and over 1.5.0 then 1.6.0 (an
  update keeps the first install time), `tools/docs-check.mjs`, `tools/notices.mjs --check`.

Proof: the four PASS lines of the release check for each file; every link and picture path in both
documents resolves; no line states what no check or look showed.

**M17 in detail** (2026-12-24, before the first change). *Part 1, while the operator tries candidate 6:*
- README: Blur in "What it does", the gesture table and the tool row's sentence; a section "Before you rely on
  a blur" (blur is not hiding; a Solid a little larger than the thing; the limits met first); "What's new in 1.6";
  "Good to know". BUILD.md: the 1.6.0 row, "Known limits" for the blur tool, "Version 1.6.0", "Pictures in the
  screenshots", "Build cost" with "Filled in at the closeout."
- What part 2 fills is marked `[[PART2: ...]]` (visible text) or `<!-- T12 part 2: ... -->`, as M9; the install
  line and links stay on 1.5.0, the newest file that exists, so `docs-check` passes. One grep:
  `grep -n "PART2\|T12 part 2" README.md docs/BUILD.md`.
- Stills on `phone4` from candidate 6, through `device.mjs` only (`.tmp/T12/s16/`), on M3's public-domain
  pictures and one generated page; the app's data is not cleared and nothing is installed. New: an outline
  being drawn and after (the lead of the tool), the four effects on one page, the five shapes, the tool in
  landscape. Retaken because the tool row or the home's wording changed: `crop`, `colours`, `loupe-crop`,
  `circle`, `rotate-text`, `resize-presets`, `reset`, `home-dark`, `home-pastel`, and the moving picture. Not
  retaken: the two tablet stills (that emulator is not this part's), the joins, the gallery, Remove metadata, the save
  sheets, Home's question, Preview.

*Part 2, after the operator's answer:* the APK, the release check over 1.5.0 then 1.6.0, every mark above.

## 6. Validation and acceptance

- `node tools/release-check.mjs docs/release/photo-bench-1.0.0.apk` prints four `PASS` lines (signature, version, manifest, install) and exits 0 with the phone AVD up; `node tools/release-check.mjs --selftest` exits 0 with each planted output caught (M1); the debug APK fails check 1.
- `node tools/notices.mjs --check` and `node tools/docs-check.mjs` exit 0.
- `node scripts/plans-check.mjs --unowned` passes.
- The `pre-push` scan finds nothing in the APK or the new files.
- Every still and the GIF were opened and described in Progress; the GIF's duration and size read back (at most 30 s, 10 MB).
- `README.md` follows the README template's sections (minus the keys table if the app has no keys), with no stack, command, plan or agent above "Under the hood"; `docs/BUILD.md` follows the build template's headings, "Known limits" and "Build cost" spelled exactly so (the README links to them).

Human checks: whether the README reads as a showcase to someone who has never seen the app (the operator); whether the stills show the app at its best; installing the APK by opening it on the phone, which the operator does (the closeout's checklist).

## 7. Idempotence and recovery

- `release-check`, `notices --check` and `docs-check` change nothing (release-check installs on an emulator only, and only this app's package). `notices` rewrites only `THIRD_PARTY_NOTICES.md`.
- Building the APK again from the same commit gives a working, signed APK; it is not claimed byte for byte the same. If the product changes after M1 (a repair), the APK, its SHA-256 and the commit are taken again and the screenshots of any changed screen retaken.
- The emulator: demo mode is turned off and `sysui_demo_allowed` set back to 0; the pushed and copied sample pictures are deleted (`device.mjs rm`, and the `Pictures/Samples/` rows through `device.mjs shell`); the release build stays installed for the stranger's or the operator's use unless the orchestrator says otherwise.
- Scratch in `.tmp/T12/`; nothing of it is tracked.

## 8. Progress

The task runs in two parts (orchestrator, 2026-12-18): the first, while the review round and its repairs run, builds
what does not depend on the final product (the three tools, the notices, the pictures to edit); the second, after
the repairs and the confirmation, does the APK copy, the screenshots, the moving picture and the two documents.

- [x] M1 The release APK and its check. **Second part done (2026-12-18, 02:47 to 02:58).**
  - `git status --porcelain`: empty. HEAD was `9282400` when the build started (02:47:34); the orchestrator
    committed `6dee139` (docs/RUN_LOG.md only, 3 lines) five seconds later. A second `:app:assembleRelease` in
    `.tmp/T12/b` at HEAD `6dee139`, status still empty: every task up to date, 6 s, the same bytes. **The APK is
    built from `6dee13999945175e84bfbb676d984289a594f3eb`** (its product inputs equal `9282400`'s).
  - `docs/release/photo-bench-1.0.0.apk`: **3,040,047 bytes, SHA-256
    `dce8155002a4d4cad30f464576b4a75e5d2a86c89c16e21f6309b4ae5d1c5d3b`** (same size as the first part's scratch
    build). First build 115 s (cold daemon).
  - `node tools/release-check.mjs docs/release/photo-bench-1.0.0.apk --on phone4 --task T12`: `PASS signed (signer
    certificate SHA-256 f474626d0fcb12b0079d0c9e685c5408d29953e38b13c97c7f5183efc1cd596b)`, `PASS version
    (com.highsierralabs.photobench 1.0.0, versionCode 1)`, `PASS manifest (no android.permission.*; minSdk 29,
    targetSdk 36; backup off; 2 share targets)`, `PASS install (installed twice on phone4; am start -W Status: ok;
    running)`; exit 0. phone4 had the first part's release build ("has the release signer: installing over it").
    The debug-APK and unsigned-build runs were not repeated: the product changed since the first part (the
    reserve repairs), but check 1 judges only the signer, which the key decides, not the code; those runs proved
    the check, and the check has not changed.
  - Byte scan (`.tmp/T12/scan.mjs`: the `pre-push` hook's patterns, plus the machine and account names as
    UTF-16LE, over the APK's bytes and over each of its 130 entries inflated): `CLEAN 131 buffers`. Its positive
    controls (a home path in a binary, the account name in UTF-16, a home path inside a deflated zip entry) each
    gave a HIT with file and offset only.
  - `node tools/notices.mjs --check`: "is current, 110 modules (Apache-2.0 110)", exit 0.
  - `tools/release-check.mjs` written as §4. Developed on a scratch signed APK built by `:app:assembleRelease` in
    the isolated root `.tmp/T12/b` (`.tmp/T12/build.mjs`, 70 s; copied to `.tmp/T12/scratch-release.apk`, 3,040,047
    bytes; from the working tree of that moment, not a commit: **not the release**). Runs, on phone4:
    - scratch release APK: `PASS signed (signer certificate SHA-256 f474626d...cd596b)` (equals T10's recorded
      fingerprint), `PASS version (com.highsierralabs.photobench 1.0.0, versionCode 1)`, the permission line
      `uses-permission: com.highsierralabs.photobench.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, `PASS manifest (no
      android.permission.*; minSdk 29, targetSdk 36; backup off; 2 share targets)`, `PASS install (installed twice on
      phone4; am start -W Status: ok; running)`; exit 0, 10 s. phone4 had an older release build: "has the release
      signer: installing over it".
    - the same with the debug build put on phone4 first: "the installed com.highsierralabs.photobench had another
      signer (553be2ca...): uninstalled", then the four PASS lines, exit 0.
    - debug APK (`.tmp/T10/b/app/outputs/apk/debug/app-debug.apk`): `FAIL signed: signer SHA-256 553be2ca... is
      not the release key's f474626d...`, version and manifest PASS, `SKIP install: not tried, an earlier check
      failed`, exit 1.
    - unsigned build (`:app:assembleRelease -Ppb.keystoreProperties=<a file that does not exist>`, no
      `PHOTO_BENCH_*` variable, same root, 29 s): `FAIL signed: apksigner verify failed (DOES NOT VERIFY)`, exit 1.
    - exit 2, each saying which and never where: `--keystore-properties` naming no file ("MISSING: the keystore
      properties file given with --keystore-properties does not exist"); `--on tablet` with no tablet up (checks
      1 to 3 PASS, then "MISSING: no tablet emulator attached and answering"); an APK that does not exist.
    - `--record` saved apksigner's, keytool's and aapt2's output to `.tmp/T12/selftest/`; `--selftest`: 11 of 11
      cases as expected, exit 0 (recorded outputs pass checks 1 and 2; a signer digest and a keystore digest that
      differ, "DOES NOT VERIFY", no Signer #1 line each give `FAIL signed`; `versionName='1.0.1'` and package
      `com.example.other` each give `FAIL version`; a stubbed `checkReleaseManifest` failure and a stubbed QUALIFY
      line each give `FAIL manifest`; a clean stub gives `PASS manifest`). Without the recorded files it exits 2.
  - Left for the second run (after the repairs): `git status --porcelain` and `git rev-parse HEAD`; a fresh
    `:app:assembleRelease` from the committed tree; copy to `docs/release/photo-bench-1.0.0.apk`, its size and
    SHA-256; `node tools/release-check.mjs docs/release/photo-bench-1.0.0.apk --on phone4 --task T12` (four PASS
    lines; re-run `--record` on it if the recorded outputs should come from the release file); the debug APK and
    unsigned build once more if the product changed; the byte scan of the APK (file and offset only).
- [x] M2 Third-party notices (2026-12-18). `node tools/notices.mjs` wrote `THIRD_PARTY_NOTICES.md`: 110 modules,
  all 110 Apache-2.0 (no MIT, nothing else, nothing missing); `node tools/notices.mjs --check`: "is current, 110
  modules (Apache-2.0 110)", exit 0, 3 s with a warm daemon. An independent count of the same Gradle output with
  grep/sed/awk (`.tmp/T12/deps.txt`) also gives 110. One licence comes from a parent POM
  (`com.google.guava:listenablefuture`). Families: AndroidX (incl. Compose, Material 3, adaptive), Kotlin stdlib,
  kotlinx.coroutines, kotlinx.serialization (core, through lifecycle), JetBrains annotations, JSpecify, Guava's
  listenablefuture, and two BOMs (compose-bom, coroutines/serialization BOMs: POM-only, no code). The licence text is
  the app's own `app/src/main/res/raw/apache_license_2_0.txt`, which equals apache.org's `LICENSE-2.0.txt` (SHA-256
  cfc7749b...3d30) except for that file's leading blank line. Help screen comparison: its one licence group (Apache
  2.0) matches; its sentence names "AndroidX, Jetpack Compose, Kotlin and kotlinx.coroutines" and not
  kotlinx.serialization, JSpecify, JetBrains annotations or listenablefuture (reported, not a licence difference).
  Re-run `--check` in the second run: a repair that adds a dependency changes the list.
- [x] M3 Screenshots. First part (2026-12-18): six public-domain photographs and one generated picture in
  `.tmp/T12/pictures/` (ignored), each opened and looked at, with `SOURCES.md` beside them (file, source address,
  author or institution, the licence template and its wording, what it shows). All from Wikimedia Commons, each
  file's own page: five `{{PD-USGov-NPS}}` (two of Lake McDonald, Glacier NP, one landscape with a level horizon and
  one portrait; three of Arches NP taken minutes apart for a join) and one `{{PD-Highsmith}}` (a courthouse in
  Columbus, Ohio, for marks); scaled to 4000 px on the long side, JPEG. The generated
  `generated-screenshot-margins.png` (1080x2400, ffmpeg `drawbox`) is a screen-like layout inside white margins for
  the trim still.
  **Second part (2026-12-18):** the release APK above on `phone4` (put there by `release-check`) and on the tablet
  emulator (`node scripts/emu.mjs up tablet`, ready in 68 s; `release-check --on tablet`: the same four PASS lines,
  "installed twice on tablet"). Pictures pushed to `/data/local/tmp/photobench-t12/`, copied into
  `/sdcard/Pictures/Samples/` and indexed with the `MEDIA_SCANNER_SCAN_FILE` broadcast (each a new MediaStore row);
  single pictures opened by a share intent (`SEND` with `-d`), the join's four through the Photo Picker. A copy of
  `horizon-lake.jpg` got a fabricated EXIF block (Make, Model, DateTime, GPS 48.53 N 113.99 W) from
  `.tmp/T12/add-exif.mjs`; the app reported "Carries: location, camera model and settings, dates and times." Demo
  mode (clock 12:00, full battery, wifi, no notifications) on both; `.tmp/T12/pb.mjs` drove everything through
  `device.mjs`. Every still opened as PNG and again as JPEG (two stacked sheets of the JPEGs); stills and sizes:
  - `straighten-tablet.jpg` (1280x800, 124,255 bytes), **the lead**: tablet landscape, Crop & turn, the straighten
    ruler mid-drag at -2.6 deg (taken during a 7 s swipe), the fine grid over the crop box, the largest upright
    rectangle inside the tilted picture, the tools in the side panel. No dialog, no notification.
  - `join-tablet.jpg` (1280x800, 189,806 bytes): "Join 4 pictures", 2x2 Fill, three Arches photos and Lake McDonald,
    gap 1.2% (55 px) in white, seam handles on every seam, the layout, Fill/Fit/Tight, gap, border and background
    controls beside it.
  - `crop-phone.jpg` (540x1200, 59,654 bytes), **the controls still**: phone, Crop & turn with two corners dragged in,
    eight handles, presets in two rows, the ruler with -0.1/+0.1, rotate, flip, Level (disabled at 0) and Reset.
  - `markup-phone.jpg` (540x1200, 90,682 bytes): the courthouse with a red arrow (size 12) to the entrance and
    "Main entrance" in white, Box backing, size 36, moved twice to sit inside the picture; Text tool, nothing selected.
  - `save-size-phone.jpg` (540x1200, 60,520 bytes): the save sheet over that picture, JPEG, "Limit file size" on,
    1 MB chosen, "It will be 992 KB (992,288 bytes) at quality 80, 4,000 x 2,294." (not saved).
  - `remove-metadata-phone.jpg` (540x1200, 51,308 bytes): Remove metadata after cleaning the located copy, details
    open: "Carries: location, camera model and settings, dates and times." / "Saved as lake-with-location_clean.jpg,
    2.87 MB (242 bytes smaller). All of it was removed." (242 bytes = the fabricated segment), Share 1 copy and Done.
  - `home-dark-phone.jpg` (540x1200, 50,422 bytes): the home screen in dark mode, the three actions at the bottom.
  - Each JPEG from `ffmpeg -vf scale=<w>:-1:flags=lanczos -q:v 3`; ffmpeg's COM segment then removed by
    `.tmp/T12/picmeta.mjs --fix` (nothing else changed; each still decodes at its size). The trim-empty-space still
    was not taken (time; the join still shows the join screen), so `generated-screenshot-margins.png` went unused.
- [x] M4 The moving picture (2026-12-18). `.tmp/T12/movie.mjs` ran the story on `phone4` while `device.mjs shell --
  screenrecord --time-limit 30 --bit-rate 8000000` recorded: share the lake photo, Crop & turn, two corners in, the
  ruler a little (-1.2 deg), Markup, an arrow, Text "Lake McDonald", Done, Save, Limit file size, 1 MB ("It will be
  961 KB (960,852 bytes) at quality 87"), Save. The first take was dropped (the text ran off the picture's right edge;
  waits on UI dumps made it end before the save). The second take's MP4: 21.7 s, 3,948,268 bytes; its last frame is
  "Writing to Pictures/Photo Bench" although the save finished (see Surprises). GIF: the MP4 from 1.55 s (before
  that, the launcher's own home screen during the app's opening animation) at 10 fps, 360 px, 128 colours, then 2.5 s
  of a screenshot taken right after of the same session's finished sheet ("Saved to Pictures/Photo Bench as
  horizon-lake_edited.jpg, 961 KB, 3,043 x 1,952"), said under the GIF in the README. Read back: **22.7 s,
  1,392,236 bytes**, 360x800, 227 frames. Looked at: a sheet of six frames (splash, the crop box, the arrow drawn,
  the size limit off, "It will be 961 KB...", the saved sheet) and earlier sheets of every second of the take.
- [x] M5 The README and the build page (2026-12-18). Both written by the templates; the README has no stack,
  command, plan or agent above "Under the hood"; no keys table (no key handling in any `src/main`); the gesture table
  read from the code (an Explore agent's file-and-line list of every pointer handler, checked against the screens
  seen here). Both "Build cost" sections hold exactly "Filled in at the closeout."; the last release smoke runs line
  under "Devices" holds the same words. The checklist link is `docs/RUN_LOG.md#closeout` in both. `node
  tools/docs-check.mjs`: "25 relative links in 2 documents, 8 pictures in docs/screenshots/; all resolve", exit 0
  (with the repository as root, so the "ignored by git" check ran too).
  First part's note on docs-check: `tools/docs-check.mjs` is written (first part): on the repository today it
  says "MISSING: README.md does not exist yet", "MISSING: docs/BUILD.md does not exist yet", exit 2. Proved on
  scratch trees from `.tmp/T12/make-docs-fixtures.mjs` with `--root`: a good tree, "10 relative links in 2
  documents, 2 pictures in docs/screenshots/; all resolve", exit 0 (links inside fenced and inline code ignored,
  reference links, `<img src>`, `#anchor` in the same file, across files and to a repeated heading's `-1` read); a
  bad tree with seven planted faults, each named (wrong letter case, an anchor that is no heading, an absolute
  link, a missing file, a `-2` repeat that does not exist, an anchor on a picture, an unreferenced picture) plus the
  consequence of the first (the real file unreferenced): 8 FAIL lines, exit 1; a tree with only README.md: exit 2.
  Not yet exercised: the "ignored by git" check, which runs only with the repository as root.
- [x] M6 Acceptance and hand-off (2026-12-18), on the final tree: `node scripts/plans-check.mjs --unowned`: OK, 14
  plans, exit 0. `node tools/release-check.mjs --selftest`: 11 of 11, exit 0. `node tools/release-check.mjs
  docs/release/photo-bench-1.0.0.apk --on phone4 --task T12`: the four PASS lines of M1 again, exit 0. `node
  tools/notices.mjs --check`: current, 110 modules (Apache-2.0 110), exit 0. `node tools/docs-check.mjs`: all 25
  links and 8 pictures resolve, exit 0. Byte scan (`.tmp/T12/scan.mjs`, the hook's patterns plus UTF-16 names) over
  README.md, docs/BUILD.md, this plan, THIRD_PARTY_NOTICES.md, the three tools, the eight pictures and the APK with
  its 130 entries inflated: `CLEAN 146 buffers (16 files)`. The pictures' own metadata (`.tmp/T12/picmeta.mjs`):
  every JPEG "(no APP or COM)" after the COM was dropped; the GIF 227 frames, one `NETSCAPE2.0` block and 227
  graphic-control blocks, no comment extension. `git status --porcelain`: only this plan modified; README.md,
  docs/BUILD.md, docs/release/ and docs/screenshots/ new.
  Cleanup: demo mode exited and `sysui_demo_allowed` 0 on both (phone4 was 0 before; the tablet had no value);
  the tablet's rotation back to auto (as found), phone4 left in portrait with rotation locked (as found) and night mode
  off (as found); the six pictures pushed to each emulator deleted from `Pictures/Samples/` (rows and files, by id and
  name: the older samples there are other tasks' and were left), this task's two saved files on phone4
  (`lake-with-location_clean.jpg`, `horizon-lake_edited.jpg`, and the first take's one) deleted, the
  `/data/local/tmp/photobench-t12*` scratch removed; the tablet emulator stopped (`emu.mjs down tablet`, 3 s);
  leases released. phone4 keeps the release build of `docs/release/photo-bench-1.0.0.apk` installed.

- [x] M7 Version 1.1.0 (2026-12-18, from 10:2x).
  - `tools/release-check.mjs` 1.1 (header's version history): releases 1.0.0 (versionCode 1) and 1.1.0 (versionCode
    2), chosen by `--release` or the file name; versionCode checked; signer pinned to 1.0.0's certificate as well as
    the keystore's; check 5 uninstalls a newer installed version before an older release. `--selftest`: 18 of 18,
    exit 0. Checks 1-2 alone (`--record`) on `photo-bench-1.0.0.apk`: PASS signed, PASS version (1.0.0, versionCode
    1); with `--release 1.1.0`: `FAIL version: versionName is 1.0.0, not 1.1.0; versionCode is 1, not 2`, exit 1.
  - Notices: `git diff photo-bench-v1.0.0 9883c17` over the build files changes only versionCode and versionName;
    `node tools/notices.mjs --check`: "is current, 110 modules (Apache-2.0 110)", exit 0 (7 s, between gates 3 and 4).
  - Update path on phone4 with gate 3's APK (`.tmp/RUN/app-release-gate3-9883c17.apk`, 3,180,431 bytes, SHA-256
    `4da726f2...95594`, built from `9883c17`): `release-check docs/release/photo-bench-1.0.0.apk --on phone4`: four PASS
    lines, "the installed ... is newer (versionCode 2 over 1; Android refuses a downgrade): uninstalled"; then
    `release-check <gate 3 APK> --release 1.1.0 --on phone4`: four PASS lines, "has the release signer (versionCode
    1): installing over it"; `dumpsys`: versionName 1.1.0, firstInstallTime 10:37:13 kept, lastUpdateTime 10:37:28.
    The same on the tablet: four PASS lines (the debug app there, another signer, was uninstalled first).
  - Stills, all from gate 3's build, each opened as PNG and again as JPEG (sizes in bytes): `circle-phone.jpg`
    91,330; `rename-phone.jpg` 64,231 (replaces `save-size-phone.jpg`); `viewer-phone.jpg` 61,446;
    `remove-metadata-phone.jpg` 75,243 (retaken: the card now has the (i)); `reset-phone.jpg` 78,663 (1086x645, two
    phone screens side by side: edited with Reset lit, then after Reset); `join-ends-phone.jpg` 129,560;
    `crop-phone.jpg` 61,548 (retaken: Reset in the top bar, "0°", "Reset crop"); `straighten-tablet.jpg` 124,525 (the
    lead, retaken: the same labels); `join-ends-tablet.jpg` 107,397 (replaces `join-tablet.jpg`: a row of three with
    end handles). Removed as out of date: `join-tablet.jpg`, `markup-phone.jpg` (no Circle kind), `save-size-phone.jpg`
    (no name field). Kept: `home-dark-phone.jpg` (the home screen did not change). The viewer and clean stills use
    `lake-mcdonald-sunrise.jpg`, the unscaled Commons original with its published Exif, IPTC and XMP (no GPS).
  - GIF retaken (`.tmp/T12/movie11.mjs`): MP4 25.9 s, 4,221,727 bytes; GIF from 2.0 s (before that: another task's
    debug host, then black) plus 2.5 s of the saved sheet shot right after in the same session (the recording again
    stopped delivering frames during the write): **26.3 s, 1,369,438 bytes**, 360x800, 263 frames; a sheet of seven
    frames looked at (splash, crop, straighten, text typed, text placed, size search, saved).
  - `.tmp/T12/picmeta.mjs`: every JPEG "(no APP or COM)" after `--fix`; the GIF one NETSCAPE2.0 block, no comment.
    Byte scan (`.tmp/T12/scan.mjs`) over README, BUILD.md, this plan, the notices, the three tools and the 11 pictures:
    `CLEAN 18 buffers (18 files)`. `docs-check`: only the two links to the 1.1.0 APK, which is not copied yet.
  - **The shipped APK** (gate run 4, GATE PASS on `0c33325` in 10 min 44 s): `.tmp/RUN/app-release-gate4-0c33325.apk`
    copied to `docs/release/photo-bench-1.1.0.apk`: **3,180,431 bytes, SHA-256
    `85123ec3a5ff1e2453c1eff88855bd84a86d24c45fe81020b3107b1398aff1d8`, built from
    `0c33325e276d03fe3fcd44fb4df0f48b4d61ff72`** (`git diff --stat 9883c17 0c33325`: product change only in
    `feature/clean`'s `HeicListing.kt`, plus tests, T09's plan and the run log; HEAD is `179412a`, run log only since).
    On phone4: `release-check docs/release/photo-bench-1.1.0.apk`: PASS signed (f474626d...cd596b, the certificate of
    1.0.0), PASS version (1.1.0, versionCode 2), PASS manifest, PASS install, exit 0; then 1.0.0's: the four PASS
    lines ("newer (versionCode 2 over 1 ...): uninstalled"), exit 0; then 1.1.0's again over it ("has the release
    signer (versionCode 1): installing over it"), four PASS, exit 0; `dumpsys`: 1.1.0, firstInstallTime 11:03:15,
    lastUpdateTime 11:03:32. `--selftest` 18 of 18. Byte scan of both APKs (133 and 130 entries inflated):
    `CLEAN 265 buffers (2 files)`. `docs-check`: 30 links, 11 pictures, all resolve, exit 0. `plans-check --unowned`: OK.
  - Smoke on `0c33325` (the orchestrator's, 11:03 to 11:10): tablet SMOKE PASS, 14 cases; api29 SMOKE PASS, 14 cases, one
    QUALIFY skip (ThemeTest#followsTheSystemDarkSetting, API 31). Written into BUILD.md's "Devices for 1.1".

- [x] M8 Version 1.2.0 (2026-12-18). **Part 2 done (21:03 to about 21:40):**
  - Gate run 4's APK (`.tmp/RUN/app-release-v12-gate4-b697553.apk`) copied to `docs/release/photo-bench-1.2.0.apk`:
    **3,248,631 bytes, SHA-256 `0aff118f6f2fbb4048c1679e8e75a70116db597d7198e9ed1c54ed9477fda777`, built from
    `b6975534c767ad2a499185183ed34e70af569644`** (HEAD at the copy; `git status` showed only this task's files and the
    orchestrator's run files modified).
  - On phone3: `release-check photo-bench-1.0.0.apk`: four PASS ("newer (versionCode 3 over 1 ...): uninstalled");
    `release-check photo-bench-1.2.0.apk`: four PASS ("has the release signer (versionCode 1): installing over it");
    dumpsys 1.2.0, firstInstallTime 21:03:16 kept, lastUpdateTime 21:03:33: **1.2.0 updates over 1.0.0**. Then
    `release-check photo-bench-1.1.0.apk`: four PASS (the newer 1.2.0 uninstalled); `release-check
    photo-bench-1.2.0.apk`: four PASS ("versionCode 2: installing over it"), firstInstallTime 21:03:47 kept,
    lastUpdateTime 21:04:00: **1.2.0 updates over 1.1.0**. Each exit 0. On the tablet: `release-check
    photo-bench-1.2.0.apk --on tablet`: four PASS (the smoke's debug app, another signer, uninstalled first).
  - `--selftest` 22 of 22; `notices --check`: current, 110 modules (Apache-2.0 110); `docs-check`: "37 relative links
    in 2 documents, 15 pictures in docs/screenshots/; all resolve", exit 0; `plans-check --unowned`: OK.
  - Stills, all from the shipped APK on phone3 and the tablet (demo mode; the Safety Center notification swiped away
    on phone3 first), each opened as PNG and again as JPEG, sizes in bytes: new `loupe-crop-phone.jpg` 64,013 (right
    crop edge held: loupe up-left of the finger, a snowy peak at 3x, centre line on the edge, shade beyond);
    `join-cut-phone.jpg` 90,617 (column of three, bottom end cut waiting: shade, X and checkmark above the handle,
    other handles hidden, controls greyed); `join-cut-tablet.jpg` 98,492 (row of three, seam held: pictures at their
    sizes, shade, loupe on the cut line, "1355 px", controls greyed; replaces `join-ends-tablet.jpg`, deleted);
    `preview-phone.jpg` 181,997 (1086x1200, two screens: Preview at fit on the marked-up courthouse; after a
    double-tap at actual size, the door's inscription readable); `preview-pixels-phone.jpg` 50,470 (540x540, a 1:1
    crop of the Preview screen at 4x on a 10% resized copy: the arrow edge in square pixels). Retaken:
    `straighten-tablet.jpg` 119,135 (the lead; ruler held at -4.7 deg, fine grid, Preview in the bar);
    `crop-phone.jpg` 56,858; `circle-phone.jpg` 91,016; `rename-phone.jpg` 56,411 ("991 KB ... quality 80");
    `reset-phone.jpg` 117,849 (1086x1200 now); `join-ends-phone.jpg` 105,471 (three in a column after the
    checkmark). Kept: home-dark, viewer, remove-metadata. `picmeta --fix`: every JPEG "(no APP or COM)" after.
  - GIF (`.tmp/T12/movie12.mjs` on phone3): MP4 27.4 s, 4,913,267 bytes; GIF from 1.8 s (before that the launcher)
    plus 2.5 s of the saved sheet shot right after (the recording ended as Save was tapped): **28.1 s, 1,504,191
    bytes**, 360x800, 281 frames, one NETSCAPE2.0 block, no comment. Frames looked at: splash, crop, the held edge
    with the magnifier, straighten -1.7 deg, the arrow, Preview at fit and at actual size, the size search, saved.
  - Byte scan (`.tmp/T12/scan.mjs`) over README, BUILD.md, this plan, the tool, the notices, the APK (134 entries
    inflated) and the 15 pictures: `CLEAN 155 buffers (21 files)`.
  - README and BUILD.md finished: install line and "What's new in 1.2" to 1.2.0; the 1.2.0 row filled and linked;
    the four new pictures in "What's new in 1.2", the tablet join as the second lead picture; captions of retaken
    stills corrected; a "Good to know" line on Fill cuts; BUILD.md's gate (run 4), the four gate runs, smoke passes,
    devices, the update path, the stranger's repairs, the confirmation, the failed reserve (D-39), DC-03 and its
    confirmation; limits: D-39 in full, the crop margin, triage-8's kept items (4, 7, 9, 10, 12 and the squash and
    HEIF regressions) and DC-03's inferred Preview softness; "Pictures in the screenshots" rewritten. No `T12 part 2`
    comment or placeholder left.
  - Cleanup: demo mode off and `sysui_demo_allowed` 0 on both; the tablet's rotation auto (as found); phone3 left
    locked in portrait (set by this task; its earlier state was not read); the samples pushed to both
    (`Pictures/T12v12/`, rows and files) and `/data/local/tmp/photobench-t12` removed; this task's one save on
    phone3 (`horizon-lake_edited.jpg`, by id) deleted; leases released ("released tablet, phone3"). Both keep the
    1.2.0 release installed.
  **Part 1 (earlier):**
  - `tools/release-check.mjs` 1.2: `RELEASES` gains `'1.2.0': '3'` (now the latest); header and version history
    updated; the self-test gains four cases (1.2.0 badging passes for 1.2.0; 1.1.0 badging fails for 1.2.0 and 1.2.0
    for 1.1.0, each naming both fields; 1.2.0 with versionCode 2 fails) and the file-name and dumpsys cases now include
    1.2.0 and versionCode 3. `node tools/release-check.mjs --selftest`: 18 of 18 before the change, **22 of 22 after,
    exit 0**. A copy without the 1.2.0 row (`.tmp/T12/rcb/`, imports pointed back at `scripts/lib`) exits 1 (it stops
    at the first 1.2.0 case with a TypeError on the unknown release, not a FAIL line: enough to show the cases depend
    on the row).
  - README: the paragraph, "What it does" (the magnifier under Crop & turn, cut then confirm under joins, a Preview
    bullet), four gesture rows (held crop handle, the seam and end handles' shade, the X and checkmark, Preview and its
    pinch and double-tap), Preview in the top-bar sentence, "Under the hood" (the region painter), the "Checked on"
    line (1.1 and 1.2 only on emulators), "What's new in 1.2" above 1.1's. Values read from the code: 4x actual
    (`PreviewDefaults.MAX_ACTUAL`), 3x and 120 dp (`Loupe.kt`), the double-tap rule (`PreviewZoom.kt`), the strings
    "Preview", "Close preview", "Apply cut", "Cancel cut".
  - BUILD.md: commands and install line to 1.2.0; the release table's 1.2.0 row with placeholders; "every release" for
    the certificate; "### Version 1.2" under "What was checked, and what was not" (gate run 1 on `631de79`, the checks
    of each addition, the planted faults, devices, the stranger's pass, review round 1's 13 findings, not verified);
    known limits for a waiting cut, the join title, Preview, the magnifier's first-draw frames (D-38), the softness line
    narrowed to the editing screens, the 1.2 stranger's left-as-they-are items.
  - `node tools/docs-check.mjs`: "32 relative links in 2 documents, 11 pictures in docs/screenshots/; all resolve",
    exit 0.
  - For part 2: the review repairs still running (T07's findings 1, 2, 6, 9, 12; the stranger's left-edge back gesture
    for T05) and the confirmation round must be read before BUILD.md's "Reviewed, for 1.2" and "Looked at" are
    finished; if a finding becomes a limit, it goes under "Known limits". Whether the phone suite ran on 1.2 before the
    release decides the README's "Checked on" line and BUILD.md's "Devices for 1.2".

- [x] M9 Version 1.3.0 (2026-12-19). **Part 2 done (00:59 to about 01:35):**
  - Gate run 3's APK (`.tmp/RUN/app-release-v13-gate3-2c63043.apk`) copied to `docs/release/photo-bench-1.3.0.apk`:
    **3,282,795 bytes, SHA-256 `23de32f977aa09b66976a8147a955dad30e079d60a020e96943e5930b9c5c2ad`** (both files, by
    `sha256sum`), **built from `2c63043d08dee4904c0d7a147988d47c416d67de`** (HEAD at the copy; `git status` showed only
    this task's files and the run log modified).
  - On `phone`: `release-check photo-bench-1.3.0.apk`: four PASS (the debug app, another signer, uninstalled first);
    then 1.0.0 (four PASS, "newer (versionCode 4 over 1 ...): uninstalled") and 1.3.0 over it ("has the release signer
    (versionCode 1): installing over it", four PASS; dumpsys firstInstallTime 01:01:15 kept, lastUpdateTime 01:01:25);
    1.1.0 then 1.3.0 (versionCode 2; first 01:01:32 kept, update 01:01:41); 1.2.0 then 1.3.0 (versionCode 3; first
    01:01:48 kept, update 01:01:57). Every run exit 0. On `tablet`: `release-check photo-bench-1.3.0.apk --on tablet`:
    four PASS (the smoke's debug app uninstalled first).
  - `--selftest` 26 of 26; `notices --check`: current, 110 modules (Apache-2.0 110); `docs-check`: "43 relative links
    in 2 documents, 19 pictures in docs/screenshots/; all resolve", exit 0; `plans-check --unowned`: OK.
  - Stills, all from the 1.3.0 file on `phone` and `tablet` (demo mode; the phone's Safety Center notification
    swiped away first), each opened as PNG and again as JPEG (three contact sheets), sizes in bytes: new
    `rotate-text-phone.jpg` 91,923 ("Main entrance", red on a box, turned about -18 degrees by a scripted drag of
    the handle, outline turned, handle on its stem); `home-guard-phone.jpg` 60,799 (Home after the text: "Discard
    your changes?", Keep editing, Discard); `name-empty-phone.jpg` 55,698 (field empty with its cursor, "Left empty,
    it is saved as building-courthouse_edited.jpg", the dimmed editor bar with Home); `join-cut-row-phone.jpg` 67,693
    (1200x540, phone landscape, a row of three, seam cut waiting: X and check side by side above the picture,
    centred on the line, x 662 and 809 about the line at 735; "3 pictures"). Retaken: `join-cut-phone.jpg` 79,238
    (column, bottom end cut: X over check right of the picture at y 1002 and 1149 about the line at 1076; no title in
    portrait; Home greyed); `join-cut-tablet.jpg` 93,225 (row of three, seam held, loupe, "1383 px"); `straighten-tablet.jpg`
    119,597 (the lead, -4.7 deg held, Undo lit, Home); `crop-phone.jpg` 57,295; `circle-phone.jpg` 91,308;
    `loupe-crop-phone.jpg` 64,403 (a snowy peak in the loupe, Undo lit); `reset-phone.jpg` 118,470 (1086x1200);
    `rename-phone.jpg` 61,883 ("987 KB (987,083 bytes) at quality 79"); `join-ends-phone.jpg` 97,499. Kept: home-dark,
    viewer, remove-metadata, preview, preview-pixels (Preview opened once on 1.3.0: the same page, no top bar).
    `picmeta --fix`: every JPEG "(no APP or COM)" after.
  - GIF (`.tmp/T12/movie13.mjs` on `phone`): MP4 24.7 s, 6,800,723 bytes; GIF from 1.4 s (before that the
    launcher) plus 2.5 s of the saved sheet shot right after (the recording ends on "Writing to Pictures/Photo
    Bench", as in 1.1 and 1.2): **25.7 s, 1,920,304 bytes**, 360x800, 257 frames, one NETSCAPE2.0 block, no comment.
    Story: crop edge held with the loupe, corner in, arrow, "Lake McDonald" typed, turned by its handle, Preview with
    a double-tap to actual size, Save with 1 MB ("It will be 965 KB ... quality 82"), saved. Frames looked at: splash,
    crop, the text typed, Preview at fit and actual size, the size search, saved. The straighten nudge of 1.2's story
    was dropped to keep it under 30 s.
  - Seen on the release file along the way: Home with nothing changed went straight home (editor and join); with an
    edit it asked; Discard went home.
  - Byte scan (`.tmp/T12/scan.mjs`) over README, BUILD.md, this plan, the tool, the notices, the APK (135 entries
    inflated) and the 19 pictures: `CLEAN 160 buffers (25 files)`. `.githooks/public-safety.sh HEAD`: exit 0 (it scans
    the committed tree only, so the new files rest on the scan above).
  - README and BUILD.md finished: install line and "What's new in 1.3" to 1.3.0, the four 1.3 phone stills in a row
    and the landscape row cut below; `join-cut-phone.jpg` moved from 1.2's section to 1.3's; the GIF's caption; the
    1.3.0 release row; the update runs; gate run 3 and all three 1.3 gate runs; smoke passes (tablet's first try
    tripped on the 1.2.0 release this task left there in 1.2); no real phone in 1.3; the confirmation round and the
    reserve; "Found by the 1.3 review and left as limits" (the knob's last fallback x2, the device case's viewport,
    Next at 325 dp 1.3x); the tester's lag not reproduced; "Pictures in the screenshots" rewritten. Left on purpose:
    the orchestrator's `[[ORCH: build cost 1.3.0]]` markers (README 1, BUILD.md 1).
  - Cleanup: demo mode off and `sysui_demo_allowed` 0 on both; phone rotation set to auto (this task set it to
    portrait; its state before was not read); tablet rotation not touched; the samples (`Pictures/T12v13/`, rows and
    files) and `/data/local/tmp/photobench-t12` removed on both; this task's one save on phone
    (`horizon-lake_edited.jpg`, id 2599) deleted; **the release build uninstalled from both** (orchestrator's
    request; `pm path` empty); leases released ("released phone, tablet").
  **Part 1 done** (no emulator touched, no APK built or copied):
  - `tools/release-check.mjs` 1.3: `RELEASES` gains `'1.3.0': '4'` (the latest); usage line, header and version
    history updated; the self-test gains four cases (1.3.0 badging passes for 1.3.0; 1.2.0 fails for 1.3.0 and 1.3.0
    for 1.2.0, each naming both fields; 1.3.0 with versionCode 3 fails), and the file-name case (now `1 2 3 4 1.3.0
    null 1`) and the dumpsys case (versionCode 4) include 1.3.0. Install logic unchanged (1.3.0 over versionCode 1
    to 3 with the release signer installs over it; an older release over 1.3.0 uninstalls first): proven on a
    device in part 2. `node tools/release-check.mjs --selftest`: **26 of 26, exit 0** (22 before). A copy without the
    1.3.0 row (`.tmp/T12/rcb13/release-check.mjs`, imports pointed back at `scripts/lib`): exit 1, a TypeError at the
    first 1.3.0 case (unknown release), as in M8.
  - README: the paragraph (text you can turn); "What it does" (the rotate handle under Mark up; Home with Undo, redo
    and Reset; the X and checkmark beside the picture and the room kept; the cleared name field); two gesture rows
    (the rotate handle, Home) and the cut row's wording; Home in the top-bar sentence and Save as an icon when
    narrow; the controls still's caption for its retake; "Good to know": the 13% smaller join picture and the title,
    the handle's missing TalkBack action, 1.3 in the "Checked on" line; "What's new in 1.3" above 1.2's; the build
    cost sentence. Strings read from the code: "Discard your changes?", "Discard", "Keep editing" (`app`), "Rotate
    text" (`feature/markup`), "Home" (`ui/common`), "Left empty, it is saved as ..." (`SaveWording.kt`); no
    `values-*` folder (no translation).
  - BUILD.md: commands and install line to 1.3.0 (code, not links); "All four"; the 1.3.0 row with placeholders,
    unlinked; the update-path sentence; "### Version 1.3" under "What was checked, and what was not" (gate run 1
    on `a29c6b8`, the checks of each change, the planted faults, devices, the fourth stranger, review round 1's 10
    findings, not verified with I-12); known limits: the rotate handle (no TalkBack action, under 2 dp a tap, under
    the slop no live turn, the snap, no handle while typing), the join title, the room kept (about 13%, the
    operator's choice), the top bars at 320 dp (45.7 dp each), RTL (predates 1.3), Home's behaviour, 1.3 on no real
    device; the 1.3 tester's left-as-they-are items; "### Version 1.3.0" under "Build cost" with "Filled in at the
    closeout." and the orchestrator's marker.
  - Placeholders left (lines with `[[`: README 1, the build-cost marker; BUILD.md 9, the 1.3.0 row, the update
    runs, the gate, devices (3), the stills looked at, the confirmation, the build-cost marker); lines with
    `T12 part 2` comments: README 6, BUILD.md 5.
  - `node tools/docs-check.mjs`: "37 relative links in 2 documents, 15 pictures in docs/screenshots/; all
    resolve", exit 0. Byte scan over README, BUILD.md, this plan and the tool: `CLEAN 4 buffers (4 files)`.
    `plans-check --unowned`: OK.
  - For part 2: the final gate and smoke passes, the confirmation round (and any limits it leaves), whether the
    phone ran anything of 1.3, then the APK, the update runs, the stills (§5 M9), every placeholder.
- [x] 2026-12-19, release 1.3.1 (the join's top bar, T07 M15), at the operator's word: `RELEASES` gains 1.3.1
  (versionCode 5) and the self-test three cases (29 of 29 as expected). `docs/release/photo-bench-1.3.1.apk` is the
  gate's release build over `3c6f996` (3,282,803 bytes). On the phone emulator 1.3.0's check, then 1.3.1's over it:
  four PASS lines each, first install time kept. README and BUILD.md name 1.3.1; docs-check 45 links and 19 pictures;
  notices current. No new stills.
- [x] 2026-12-19, release 1.3.2 (T09's dismissible notes, T07 M16's cut buttons), at the operator's word: `RELEASES`
  gains 1.3.2 (versionCode 6), the self-test three cases (32 of 32). `docs/release/photo-bench-1.3.2.apk` is the gate's
  release build over `7135795` (3,282,795 bytes). 1.3.1's check, then 1.3.2's over it: four PASS lines each, first
  install time kept. README and BUILD.md name 1.3.2. No new stills.
- [x] 2026-12-19, release 1.3.3 (T09's per-picture "Clean this picture" box, empty pictures unticked), at the
  operator's word: `RELEASES` gains 1.3.3 (versionCode 7), the self-test three cases (35 of 35).
  `docs/release/photo-bench-1.3.3.apk` is the gate's release build over `608f648` (3,282,799 bytes). 1.3.2's check,
  then 1.3.3's over it: four PASS lines each, first install time kept. README and BUILD.md name 1.3.3. No new stills.
- [x] 2026-12-19, release 1.3.4 with the repository going public (DC-05), at the operator's word: `LICENSE` (MIT,
  Copyright (c) 2026 Kris E. Granholm, the text of the operator's other public repositories) added and owned here;
  `RELEASES` gains 1.3.4 (versionCode 8), the self-test three cases (38 of 38). `docs/release/photo-bench-1.3.4.apk` is
  the gate's release build over `91a2874` (3,286,143 bytes). 1.3.3's check, then 1.3.4's over it: four PASS lines
  each, first install time kept; the release build's help screen read "Kris E. Granholm (highsierralabs)", the source
  address, the MIT line and "Version 1.3.4". README's License section now names MIT; BUILD.md records the history scan.
- [x] 2026-12-19, release 1.4.0 (DC-06, the gallery; the resize presets), at the operator's approval of design 5:
  `RELEASES` gains 1.4.0 (versionCode 9), the self-test three cases (41 of 41). `docs/release/photo-bench-1.4.0.apk` is
  the gate's release build over `117ee4e` (3,449,083 bytes). 1.3.4's check, then 1.4.0's over it: four PASS lines each,
  first install time kept. Four new stills from the release build (`gallery-phone.jpg`, `gallery-viewer-phone.jpg`,
  `gallery-select-phone.jpg`, `resize-presets-phone.jpg`, 540 px wide), the public-domain photos of
  `.tmp/T12/pictures/` in an emulator's `DCIM/Photos`, demo mode on and put back, the release build uninstalled.
  README and BUILD.md describe 1.4 and its limits.
- [x] 2026-12-19, release 1.4.1 (T14's pinch to change the gallery's columns), at the operator's word: `RELEASES`
  gains 1.4.1 (versionCode 10), the self-test three cases. `docs/release/photo-bench-1.4.1.apk` is the gate's release
  build over `337089e` (3,498,223 bytes). 1.4.0's check, then 1.4.1's over it: four PASS lines each, first install time
  kept. README and BUILD.md describe 1.4.1; no new stills (the gallery stills are of 1.4.0).
- [x] 2026-12-19, release 1.4.2 (T05's grid over the picture), at the operator's word: `RELEASES` gains 1.4.2
  (versionCode 11), the self-test three cases (47 of 47). `docs/release/photo-bench-1.4.2.apk` is the gate's release build
  over `e3d3ef4` (3,501,879 bytes). 1.4.1's check, then 1.4.2's over it: four PASS lines each, first install time kept.
  README and BUILD.md describe 1.4.2 and its limits; no new stills.
- [x] 2026-12-20, release 1.4.3 (T07's cut buttons on the cut picture's edge, bolder, and the gap's fine steps), at the
  operator's word: `RELEASES` gains 1.4.3 (versionCode 12), the self-test three cases (50 of 50).
  `docs/release/photo-bench-1.4.3.apk` is the gate's release build over `f05c97e` (3,518,263 bytes). 1.4.2's check, then
  1.4.3's over it: four PASS lines each, first install time kept. README and BUILD.md describe 1.4.3 and its limits; no new stills.
- [x] 2026-12-20, release 1.5.0 (T13's Pastel colours and T10's choice on the home), at the operator's word ("Let's update
  the readme and its screenshots. Several features have been added along with the themes since the screenshots were taken.
  Then go ahead and make 1.5.0 public."): `RELEASES` gains 1.5.0 (versionCode 13), the self-test three cases (53 of 53).
  `docs/release/photo-bench-1.5.0.apk` is the gate's release build over `684f7c1` (3,536,703 bytes, SHA-256
  `b637709837f6f39907c7ea17f6727245274027ece463ad54758fb460304e19a3`). 1.4.3's check, then 1.5.0's over it on `phone4`: four PASS
  lines each, first install time kept (14:43:33, updated 14:43:53); the package uninstalled, the emulator stopped.
  - **The pictures, retaken on the shipped file** (scratch scripts in `.tmp/T12/s15/`: `lib.mjs` drives one emulator by
    serial and finds controls by their test tags, `movie15.mjs` rehearses the story to learn where each control is and then
    replays it under `screenrecord`, `tablet.mjs`): 22 stills and the moving picture; two stills kept (the two of Preview,
    1.2.0); two new (`colours-phone.jpg`, four screenshots side by side, 1600x889; `home-pastel-phone.jpg`). Phone stills
    540 px wide, the landscape one 1200, tablet 1280, JPEG at `-q:v 3`, the comment segment removed by `picmeta.mjs --fix`
    ("OK" for all 24 and the GIF). `in-use.gif`: 31.6 s, 316 frames, 1,085,091 bytes. Every still was opened and looked at
    before its caption was written.
  - Looked at and redone: the first straighten take stood at +7.5 degrees (redone at -4.8); the first Markup arrow missed the
    entrance; the turned text's box ran off the picture's top (moved down); the first join cut sat on the join's outer edge
    and did not show 1.4.3's placement (cut the bottom right picture instead); the first walkthrough ended before the save
    (pauses shortened) and its second take saved under a numbered name left by the rehearsals (the emulator's saved copies
    removed, third take kept). The first rehearsal's swipe from the screen's left edge was taken by the system as Back.
  - The two tablet stills were first taken on the test build handed to the operator; that file is not the shipped one byte
    for byte, so both were taken again on the shipped file.
  - README: the install link; a "Colours" entry; a new "A look around" section holding the pictures, which the "What's new"
    sections no longer carry (their notes about out-of-date stills are gone with them); "What's new in 1.5". BUILD.md: the
    table row and install note, the colours' limits, "Version 1.5.0", "Pictures in the screenshots" rewritten, a credit row
    for the portrait Lake McDonald photograph (public domain, National Park Service; licence read from its Commons page on
    2026-12-18, `.tmp/T12/pictures/SOURCES.md`). `node tools/docs-check.mjs`: 69 links, 25 pictures, all resolve.
  - Emulators left as found: night mode off, demo mode off, rotation automatic, the pushed photographs and the saved copies
    removed, this build's package uninstalled; none running.

- [x] M17 Version 1.6.0. **Part 2 done (2026-12-24, from 04:53)**, after DC-08 (seven limits accepted; released locally, no push):
  - `docs/release/photo-bench-1.6.0.apk` is candidate 6 byte for byte: 3,631,787 bytes, SHA-256
    `e1316b53cad07656466f767c36b04d156fff2ba0df6e936c1a29c5392ad84b70`, built by gate 4 from `c533c05` (product as of
    `49dfe6d`; `git diff --name-only 49dfe6d HEAD` outside documents and plans: one test file, `CoverPaintTest.kt`).
  - `tools/release-check.mjs` 1.13: 1.6.0 (versionCode 14); self-test 53 of 53 before, 56 of 56 after.
  - On `phone4`: 1.6.0, then 1.5.0 (the newer uninstalled first), then 1.6.0 over it: four PASS lines each, exit 0; first install
    time kept (04:54:16), updated 04:54:41. The package was then uninstalled.
  - Smoke: "SMOKE PASS on tablet (14 cases)"; "SMOKE PASS on api29 (14 cases)", one of them skipped (per-app night mode
    needs API 31). No smoke case uses the blur tool, so it has not run on Android 10: said in both documents.
  - README names all seven limits; every PART2 mark is filled. Left for the orchestrator, `grep -n "\[\[ORCH" README.md docs/BUILD.md`:
    the release gate's row, and the 1.6.0 build cost in both documents.
- [x] M17, **Part 1 done (2026-12-24, 04:20 to 04:50)**, from candidate 6 on `phone4` (installed by the
  orchestrator; not replaced: its install and update times are unchanged). Part 2 waits for the operator's answer.
  - Stills, each opened: new `blur-freehand-phone` (two screens: an outline held mid-draw round the tower, then the
    tower pixelated, selected, its handle beside it), `blur-effects-phone` (a generated page, a made-up card number five
    times: uncovered, Gaussian, Pixelate, Frosted at 50, Solid black), `blur-shapes-phone` (five shapes in five Solid
    colours, the black bar selected and turned about 20 degrees, Size 37, Length 4.0x), `blur-landscape-phone` (the same in
    phone landscape, every row through Length in view). Retaken: `crop`, `colours`, `loupe-crop`, `circle`,
    `rotate-text` (now white with an outline), `resize-presets`, `reset`, `home-dark`, `home-pastel`. `in-use.gif`: 32.3 s, 323
    frames, 1,487,965 bytes, a new story without the gallery and the colours, with the Blur tool. COM segments dropped.
  - README and BUILD.md as the milestone's detail lists. Marks for part 2: `grep -n "PART2\|T12 part 2" README.md docs/BUILD.md`.
  - The long-edge measurement (T04, `6db7f9e`; the run log, 04:29) came in while this part ran: BUILD.md states its result, so
    no line is left open for it. If the operator does not accept a DC-08 limit, its lines in both documents change.
  - For part 2 as well: `tools/release-check.mjs` does not know 1.6.0 yet (`RELEASES` needs '1.6.0': '14' and its self-test cases).
  - `phone4` left as found: demo mode off, rotation automatic, light, Neutral, the pushed pictures and this task's saves
    removed (106 picture rows before and after), PNG again the remembered format, two system notifications dismissed, lease released.
  - `docs-check`: 76 relative links, 29 pictures, all resolve. `notices --check`: current, 110 modules. `plans-check --unowned`: OK.
    Byte scan (`scan.mjs`) over README, BUILD.md, this plan and every picture: CLEAN.

- [x] 2026-12-26, GitHub releases, at the operator's word ("I want to set up the remote Photo_Bench repo with release
  versions like we have set up the Cyberpunk_Street_Realisim", then "Yes" to the plan put to them): one release on each of
  the 14 version tags, 1.0.0 to 1.6.0, with 1.6.0 marked latest. Each holds the APK, a `SHA256SUMS.txt` and short notes
  taken from the README. No tag was made or moved, and no APK was rebuilt.
  - Before: every APK's SHA-256 was the one in `docs/BUILD.md` and that of the file in its tag (14 of 14). After: the
    digest GitHub gives for each uploaded APK was the local file's (14 of 14), two files a release, none a draft.
  - GitHub dates all 14 releases 2026-12-26; each one's notes give the version's own date.
  - README: the install line links to the latest release. `AGENTS.md` §6 says how the next version gets its release.

Failed repairs: none

## 9. Surprises and discoveries

- 2026-12-18. `check-task T10` builds the debug app only (`AGENTS.md` §3, T11); the release brief's line that it
  builds the signed release is wrong. The signed APK comes from `:app:assembleRelease` in an isolated root; with
  `scripts/lib/gradle.mjs`'s `runGradle('T12', [':app:assembleRelease'])` it took 70 s, and an unsigned rebuild in
  the same root 29 s (the unsigned build replaces `app-release.apk` in the outputs folder: copy the signed one
  first).
- 2026-12-18. The runtime classpath carries kotlinx.serialization (core 1.7.3, through lifecycle), which the help
  screen's licence sentence does not name; its licence is Apache 2.0, so nothing changes in what is allowed.
- 2026-12-18. Wikimedia Commons answered HTTP 429 after about six quick API searches; a 20 to 45 s pause between
  requests was enough. Multi-word searches find little; `haswbstatement:P6216=Q19652` (copyright status: public
  domain) in the search string filters well.
- 2026-12-18. ffmpeg's re-encode drops a photo's Exif and XMP and adds a COM segment with its encoder name; the
  pictures to edit therefore carry no metadata. None of the originals has GPS.
- 2026-12-18. The orchestrator committed `6dee139` (the run log only) five seconds after the release build started
  at `9282400`; an up-to-date rebuild at `6dee139` gave the same bytes, so the APK is named as built from `6dee139`.
  Read HEAD again after the build, not only before it.
- 2026-12-18. On the tablet emulator a "System UI isn't responding" dialog appeared over the first screenshot (as
  `AGENTS.md` §3 records for four running emulators); Wait dismissed it and it did not come back. The tablet's
  natural orientation is landscape: `user_rotation 1` turns it to portrait.
- 2026-12-18. `screenrecord` on the emulator recorded the opening animation over the launcher's home screen for its
  first 1.5 s, and stopped delivering frames about 1 s after Save was pressed, though it ran to its limit: the last
  frame is "Writing to Pictures/Photo Bench" while the save had finished (the sheet showed "Saved ..." afterwards).
  The cause is not known; the GIF shows the finished state as an appended screenshot of the same session, and says so.
- 2026-12-18. A `uiautomator dump` takes 2 to 4 s on the phone emulator: in a recorded story, tap known coordinates
  instead of finding the node each time.
- 2026-12-18. `content delete` on `content://media/external/images/media` with an id list removes the rows and their
  files; `Pictures/Samples/` on phone4 and the tablet also holds earlier tasks' samples, so a cleanup must go by id,
  not by folder.
- 2026-12-18 (v1.1). Demo mode does not hide the system's own notification icons on these emulators: a Safety
  Center "Set a screen lock" notification showed a shield in the status bar. "Clear all" in the shade removed it on
  phone4; on the tablet the row had to be swiped away first.
- 2026-12-18 (v1.1). `device.mjs release T12` releases every role the task holds (it said "released tablet, phone4"),
  and another task (T09) then used phone4 for a few minutes; this task's next command waited for that lease, and the
  screen recording started on the other task's debug host. Release a role only when done with it.
- 2026-12-18 (v1.1). The emulator's keyboard still offers word suggestions in the save sheet's name field ("entrance",
  "entrances"), as the plans' limit says some keyboards may.
- 2026-12-18. The MEDIA_SCANNER_SCAN_FILE broadcast still indexes a file copied into `/sdcard/Pictures/` on API 36:
  each copy appeared as a MediaStore row at once.

- 2026-12-18 (v1.2). `input` has no two-finger pinch, so 4x in Preview was reached by a double-tap on a copy resized
  to 400 px (fit already past 100%, so a double-tap goes to the 4x limit); a double-tap needs both taps in one shell
  (`device.mjs shell -- sh -c "input tap x y; input tap x y"`): two `device.mjs input` calls are too slow for it.
- 2026-12-18 (v1.2). Android's one-time "Viewing full screen" notice did not show when Preview first opened on
  phone3 after the reinstalls; why was not looked into.
- 2026-12-18 (v1.2). On phone3 the Safety Center "Set a screen lock" notification was not removed by "Clear all
  silent notifications"; swiping its row away was.

- 2026-12-19 (v1.3). The 1.2 release left the 1.2.0 release build installed on the tablet, and the 1.3 tablet smoke
  pass failed before its first case (the debug install refused: signatures differ) until the orchestrator removed
  it. From 1.3 on this task uninstalls the release build from every emulator it used, at its end.
- 2026-12-24 (v1.6). The save sheet remembers the format only when a save is made, not when it is chosen; the saved sessions on
  `phone4` had left PNG. A script that looks for a control for a minute can press the same control in a later run: end one
  before starting the next (a rehearsal of the moving picture did this; only this task's own saved picture was affected).
- 2026-12-19 (v1.3). A drag shorter than the touch slop (about 21 px on the phone emulator) on a crop edge shows no
  magnifier: a held "re-drag" for a still must move past the slop and back.

## 10. Decision log

All numbers are starting values the executor may move with an entry here.

- 2026-12-17. The APK is built from the committed tree, and the build page names that commit; the APK itself is committed afterwards, by the orchestrator, so the tagged commit (`docs/BRIEF.md` §7) should be the one the APK was built from, and the build page says the file arrived in the next commit. Why: a file cannot be inside the commit it was built from.
- 2026-12-17. The notices list the release runtime classpath, not the classes R8 kept. Why: the classpath is a superset that can be read and re-checked; a list of what survived shrinking has no tool here.
- 2026-12-17. Stills: phone 540 px wide, tablet 1280 px, JPEG at `-q:v 3`, each under 400 kB; the GIF at 360 px, 10 frames a second, 128 colours.
- 2026-12-17. The moving picture shows the controls. Why: the template's "controls hidden" is for a display piece; in an editor the controls are what a visitor needs to see.
- 2026-12-17. Public-domain photographs for the screenshots, with sources recorded; generated pictures where a photograph adds nothing. Why: a photo editor shown on test cards says little; the brief allows both.
- 2026-12-17 (plan aligned with T00). The permissions, SDK-level, backup and share-target checks are T00's `checkReleaseManifest`, called by `release-check` (its check 3), so the gate and the release file are judged by one piece of code; the first draft's checks 3 and 4 became that one check, and the numbers 1, 2, 3 and 5 are kept so references stay stable.
- 2026-12-17. `release-check` verifies "installs over itself" with the same file twice (`install -r`). Why: the brief's "installable over itself on later versions" depends on the key, which check 1 proves; a later version does not exist yet.
- 2026-12-18. `release-check` runs `apksigner.jar` with the JDK's `java -jar` instead of `apksigner.bat`. Why: the
  `.bat` only wraps that jar, and Node 24 will not spawn a `.bat` without a shell (paths.mjs's note); the jar from
  build-tools 36.1.0 is preferred, the highest that has one otherwise.
- 2026-12-18. `release-check` finds the keystore as the app's build file does (`--keystore-properties <file>`,
  else `keystore.properties` in the `.keystores/photo-bench` folder in the user's home, else the `PHOTO_BENCH_*`
  variables) and gives keytool the password only as `PB_KS_PASS` in keytool's own environment.
- 2026-12-18. Check 5 is not tried when check 1, 2 or 3 failed, and prints `SKIP install: not tried, an earlier
  check failed`. Why: installing a wrongly signed or wrongly versioned APK on the emulator proves nothing and
  replaces the release build there. The exit code is then 1 from the failed check.
- 2026-12-18. Check 5 reads the installed copy's signer by `pm path`, `cp` to `/data/local/tmp/photobench-t12-rc/`,
  `device.mjs pull` and apksigner (removed afterwards); every device step is a `node scripts/device.mjs` child
  process with the task's lease, never adb.
- 2026-12-18. `docs-check` also refuses a target whose letter case differs from the file on disk (GitHub is
  case-sensitive, this machine is not) and, with the repository as root, a target git ignores; `--root <dir>` runs
  it on another tree. A missing document is exit 2.
- 2026-12-18. `notices` uses the app's own licence text (`app/src/main/res/raw/apache_license_2_0.txt`), read only,
  so the notices and the help screen show one text; the two BOMs on the classpath are listed (they ship no code).
- 2026-12-18. Single pictures were opened for the stills by a share intent, the join's four through the Photo
  Picker (the picker is not photographed). Why: a share is a real way in (IN-3) and needs no picker navigation per
  still; the join needed several pictures, which `am` cannot pass as a share.
- 2026-12-18. README layout: the lead (tablet, straighten) and the join (tablet) full width, then the four phone
  stills in one row of a four-column table, then the crop still as the controls still. Why: tablet landscape and
  phone portrait stills side by side in one table make uneven cells.
- 2026-12-18. The Remove metadata still uses a copy of a public-domain photo with a fabricated EXIF block (camera,
  date, GPS near the lake), said in the build page. Why: none of the originals carries location, and the report is
  only worth showing when there is something to remove.
- 2026-12-18. The GIF ends with 2.5 s of a screenshot of the finished save, taken right after the recording in the
  same session, because the recording stopped delivering frames before it (Surprises); the caption says so.
- 2026-12-18. The screenshots' COM segment (ffmpeg's encoder name) is removed so the pictures carry no comment at
  all (M6's rule), by a segment walker that drops only COM.
- 2026-12-18 (v1.1). The stills come from gate 3's release build (`9883c17`), by the orchestrator's direction: the
  shipped APK comes from a later gate whose only change (`feature/clean`) is how a HEIC's hidden GPS is listed,
  which no still shows. BUILD.md says so.
- 2026-12-18 (v1.1). The viewer still shows a public-domain photo's own published metadata (the Commons original of
  Lake McDonald: Exif, IPTC, XMP, no GPS), not planted values: it is real "much metadata" and no one's location.
- 2026-12-18 (v1.1). Reset is shown as two phone screens side by side (edited, then after Reset), because a single
  screen shows only a lit or greyed icon.
- 2026-12-18 (v1.1). 1.0 stills replaced where they now show something out of date: the lead and the crop still
  (no Reset in the top bar, "Level" and "Reset" labels), the 2x2 join (no end handles), the markup still (no Circle
  kind), the save-size still (no name field), the clean still (no (i)); the GIF (old top bar). The home still stays.
- 2026-12-18 (v1.2). Part 1 keeps every link on files that exist (the install line and "What's new in 1.2" name
  1.1.0, the 1.2.0 table row unlinked), so `docs-check` passes before the APK is copied; part 2 switches them. Why: the
  orchestrator asked for a passing `docs-check` in part 1, and a link to a missing file is what it refuses.
- 2026-12-18 (v1.2). Preview as one still of two phone screens side by side (fit, then actual size after a
  double-tap), as Reset's in 1.1, plus the square-pixel crop below (amended in part 2: the plan's "fit and 4x" pair
  became fit and 100%, because 4x needs a pinch the scripts cannot make on a full-size picture).
- 2026-12-18 (v1.2). The square-pixel still is a 540x540 crop of the screen at its own size, not a whole screen:
  scaled to 540 px wide, 4x squares become one pixel and vanish. The caption says so.
- 2026-12-18 (v1.2). The 1.1 viewer and Remove metadata stills are kept (screens 1.2 did not touch) and BUILD.md says
  they are from 1.1.0.
- 2026-12-18 (v1.2). BUILD.md leaves out the stranger's 3x figure for double-tap on a capped picture: it could not be
  reconciled with the zoom rule here (100% of a 50 MP picture on a 1080 px screen is about 5.7x fit), so the page says
  only that double-tap goes to the saved picture's actual size.
- 2026-12-19 (v1.3). Placeholders as `[[PART2: ...]]` and `[[ORCH: ...]]` tokens plus `<!-- T12 part 2: -->`
  comments, so one grep finds every one before the release; the 1.3.0 row unlinked and the install line on 1.2.0
  until the file exists, so `docs-check` passes in part 1 (as M8).
- 2026-12-19 (v1.3). The stills use the same pictures as 1.2 (`.tmp/T12/pictures/`: public-domain photographs and
  one generated picture), never the operator's photos. `architecture.md` §13.2 says "generated pictures only"; read
  here as "no operator photo", since retaken stills on other pictures than their 1.2 versions would compare badly.
  Asked of the orchestrator in the part 1 report; if generated-only is meant, the new stills use generated cards
  and the retakes keep their photographs.
- 2026-12-18. No trim-empty-space still: the release brief's list is covered by seven stills and the GIF, and the
  time went to the GIF's second take.

- 2026-12-20 (1.5.0). The pictures moved out of the "What's new" sections into one "A look around" section near the top.
  Why: a retaken still shows today's screen, and under an old version's heading it would illustrate text about how that
  version looked. The history stays as text. Lost: a picture beside each version's notes.
- 2026-12-20 (1.5.0). The moving picture runs 31.6 s, over the 30 s this plan set for it at 1.0: the story gained the
  colours menu and the gallery and still ends with the save. Its size, 1.1 MB, is far under the 10 MB limit.
- 2026-12-20 (1.5.0). Stills mix the two colour styles on purpose (Neutral in light mode for most, Pastel for five and a
  four-way comparison), each caption saying which; the lead still stays Neutral because it is what a new install shows.

- 2026-12-24 (1.6). The Blur tool's still leads the README and the tablet stills stay at 1.5.0. Why: the tablet emulator is not
  this part's, and a first picture whose tool row lacks Blur would show the older app. The captions' section says which are older.
- 2026-12-24 (1.6). The moving picture starts in the editor: clearing the app's data or choosing another gallery folder, as 1.5's
  story did, would have broken the saved sessions on that emulator.
- 2026-12-24 (1.6). The card number in the effects still is on a generated page that says it is made up.
- 2026-12-26. The APKs stay in `docs/release/` beside the GitHub releases (the operator's choice). Why: the README, BUILD.md
  and `release-check` name those paths, and deleting the files would not make the history smaller.

## 11. Contract change requests

Both settled by T00's plan (2026-12-17). None open.

- **R-1** [confirmed (T00 §4.8): on emulators `device.mjs shell` runs anything but `pm uninstall` of another package and `reboot`, `screenrecord`, `settings put global sysui_demo_allowed`, demo-mode broadcasts, `uiautomator dump`, `input`, `content` and `cp` named; `push`/`pull`/`rm` take remote paths under `/data/local/tmp/photobench-` only] **`scripts/device.mjs shell` on emulators accepts `screenrecord`, `settings put global sysui_demo_allowed`, `am broadcast -a com.android.systemui.demo`, `uiautomator dump`, `input`, `content query` and `cp` into `/sdcard/Pictures/` (T00 §4.7 passes anything on emulators but `pm uninstall` of another package and `reboot`, so this is a confirmation, not a change).
- **R-2** [folded (T00 M7 item 3, with T10's A-4): `checkReleaseManifest(apkPath)` in `scripts/lib/manifest-check.mjs`; `release-check` calls it (§4 check 3), so the "if it is not folded" fallback below is void] **T10's request A-4** (the manifest check in the gate): `release-check` calls it on the release file when it exists, so the two cannot disagree. If it is not folded, `release-check` does the check itself as §4 says.

## 12. Outcomes and retrospective

Done, 2026-12-18. What ships: `docs/release/photo-bench-1.0.0.apk` (3,040,047 bytes, SHA-256
`dce8155002a4d4cad30f464576b4a75e5d2a86c89c16e21f6309b4ae5d1c5d3b`, built from
`6dee13999945175e84bfbb676d984289a594f3eb`, signer certificate SHA-256 `f474626d...cd596b`), proved by
`tools/release-check.mjs` (signature, version, manifest, install on phone4 and the tablet emulator);
`THIRD_PARTY_NOTICES.md` from the build (110 modules, all Apache-2.0); `README.md` and `docs/BUILD.md` by the
skill's templates, with seven stills and a 22.7 s GIF of the release build in `docs/screenshots/`; three tools in
`tools/` with their self-tests.

**For the closeout:** tag `6dee139` (the commit the APK was built from); commit README.md, docs/BUILD.md,
docs/release/, docs/screenshots/ and this plan; fill in both "Build cost" sections and the "last release smoke
runs" line under "Devices" in docs/BUILD.md; write the checklist in the run log's `## Closeout` (both documents
link there); **back up the keystore folder** (`.keystores/photo-bench` in the user's home): without it no update
installs over 1.0.0.

Not verified by this task: that the README reads as a showcase to someone new (the operator's judgement); the APK
installed by opening the file on a real phone (the operator's checklist); the debug-APK and unsigned-build failures
of check 1 on this final build (run in the first part on a scratch build; the check has not changed); that the
build is byte-reproducible from a clean checkout (only an up-to-date rebuild in the same folder gave the same
bytes); the trim-empty-space screen in a still; why `screenrecord` stopped delivering frames. What the README and
the build page say about how the app looks rests on the stills looked at here, at one phone size, one tablet size,
light (and the home screen dark); everything they say about privacy, metadata and limits is taken from the gate's
cases, the phone suite and the run log, not re-run here. The gesture table was read from the code by an Explore
agent and matched against what the screens showed; the pinch, long-press reorder and Swap rows were not tried here.

Retrospective: the first take of the GIF lost time to UI dumps inside the recording and to a text placed by its
centre; known coordinates and a shorter label fixed both. Reading HEAD after the build caught a commit made during
it.

**Version 1.1.0 (M7), 2026-12-18.** What ships: `docs/release/photo-bench-1.1.0.apk` (3,180,431 bytes, SHA-256
`85123ec3a5ff1e2453c1eff88855bd84a86d24c45fe81020b3107b1398aff1d8`, built by gate run 4 from
`0c33325e276d03fe3fcd44fb4df0f48b4d61ff72`, the same certificate as 1.0.0) beside the unchanged 1.0.0 file;
`tools/release-check.mjs` 1.1, which knows both releases and passes both on phone4, and showed 1.1.0 installing over
1.0.0 as an update; README and BUILD.md with the five additions, the 1.1 checks, reviews and limits; nine new or
retaken stills and a new GIF (26.3 s, 1,369,438 bytes). The notices did not change (110 modules, Apache-2.0).

**For the closeout:** tag `0c33325` as `photo-bench-v1.1.0` (the commit the APK was built from); commit README.md,
docs/BUILD.md, docs/release/photo-bench-1.1.0.apk, docs/screenshots/ (six new files, five changed, three deleted:
`join-tablet.jpg`, `markup-phone.jpg`, `save-size-phone.jpg`), tools/release-check.mjs and this plan; fill both
"Build cost" sections; the keystore folder still needs its backup.

Not verified by this task for 1.1: the stills and the GIF are of gate 3's build, not the shipped file (the only
product difference is how a HEIC's hidden GPS is listed); the shipped file was checked by release-check and installed
and started, not looked at screen by screen. Nothing ran on a real phone or tablet. Everything BUILD.md says about
the additions' checks, the reviews and the limits is taken from the run log, the plans' 1.1 sections (read by a
sub-agent with file and line references, which I spot-checked against the strings in the code for the labels used)
and triage-5, not re-run here. The update path was shown by `adb install -r` on an emulator, not by opening the file
on a phone.

**Version 1.2.0 (M8), 2026-12-18.** What ships: `docs/release/photo-bench-1.2.0.apk` (3,248,631 bytes, SHA-256
`0aff118f6f2fbb4048c1679e8e75a70116db597d7198e9ed1c54ed9477fda777`, built by gate run 4 from
`b6975534c767ad2a499185183ed34e70af569644`, the certificate of 1.0.0) beside the unchanged 1.0.0 and 1.1.0 files;
`tools/release-check.mjs` 1.2 (22 self-test cases), which passes all three files and showed 1.2.0 installing over
1.0.0 and over 1.1.0 as an update on phone3; README and BUILD.md with the three additions, the 1.2 checks, reviews
and limits; five new stills, six retaken, one deleted (`join-ends-tablet.jpg`), and a new GIF (28.1 s, 1,504,191
bytes). The notices did not change (110 modules, Apache-2.0).

**For the closeout:** tag `b697553` as `photo-bench-v1.2.0`; commit README.md, docs/BUILD.md,
docs/release/photo-bench-1.2.0.apk, docs/screenshots/ (five new, seven changed with the GIF, one deleted),
tools/release-check.mjs and this plan; fill both "Build cost" sections; the keystore folder still needs its backup.

**Version 1.3.0 (M9), 2026-12-19.** What ships: `docs/release/photo-bench-1.3.0.apk` (3,282,795 bytes, SHA-256
`23de32f977aa09b66976a8147a955dad30e079d60a020e96943e5930b9c5c2ad`, built by gate run 3 from
`2c63043d08dee4904c0d7a147988d47c416d67de`, the certificate of 1.0.0) beside the three earlier files;
`tools/release-check.mjs` 1.3 (26 self-test cases), which passes all four and showed 1.3.0 installing over 1.0.0,
1.1.0 and 1.2.0 as an update on `phone`; README and BUILD.md with the four changes, the 1.3 checks, reviews and
limits; four new stills, nine retaken, and a new GIF (25.7 s, 1,920,304 bytes). The notices did not change.

**For the closeout:** tag `2c63043` as `photo-bench-v1.3.0`; commit README.md, docs/BUILD.md,
docs/release/photo-bench-1.3.0.apk, docs/screenshots/ (four new, ten changed with the GIF), tools/release-check.mjs
and this plan; fill both "Build cost" places (the `[[ORCH: build cost 1.3.0]]` markers); the keystore folder still
needs its backup.

Not verified by this task for 1.3: anything on a real phone or tablet; the shipped file's screens in dark mode or on
Android 10; TalkBack. What BUILD.md says about the checks, reviews and limits is taken from the run log (the 1.3
clock lines, the Reviews table's v1.3 rows), the orchestrator's message and the plans' v1.3 Outcomes, not re-run here.

Not verified by this task for 1.2: anything on a real phone or tablet; the 4x square pixels on a full-size picture
(shown on a 400 px resized copy, since the scripts cannot pinch); the dark theme and TalkBack for the additions. What
BUILD.md says about the checks, reviews and limits is taken from the run log, triage-7 and triage-8, review-9's
output, architecture.md D-38 and D-39 and the plans' v1.2 Outcomes, not re-run here.
