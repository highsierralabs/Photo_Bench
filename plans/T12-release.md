---
id: T12-release
title: Release
status: in-progress  # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T11]
owns:
  - plans/T12-release.md
  - README.md
  - docs/BUILD.md
  - docs/screenshots/**
  - docs/release/**
  - THIRD_PARTY_NOTICES.md
  - tools/**
reads:
  - architecture.md
  - AGENTS.md
  - docs/RUN_LOG.md
  - docs/BRIEF.md
  - plans/*.md
  - plans/T00-foundation.md
  - scripts/lib/manifest-check.mjs
updated: 2026-12-18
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

- [ ] M1 The release APK and its check. **First part done (2026-12-18); left for the second run below.**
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
- [ ] M3 Screenshots. First bullet done (2026-12-18): six public-domain photographs and one generated picture in
  `.tmp/T12/pictures/` (ignored), each opened and looked at, with `SOURCES.md` beside them (file, source address,
  author or institution, the licence template and its wording, what it shows). All from Wikimedia Commons, each
  file's own page: five `{{PD-USGov-NPS}}` (two of Lake McDonald, Glacier NP, one landscape with a level horizon and
  one portrait; three of Arches NP taken minutes apart for a join) and one `{{PD-Highsmith}}` (a courthouse in
  Columbus, Ohio, for marks); scaled to 4000 px on the long side, JPEG. The generated
  `generated-screenshot-margins.png` (1080x2400, ffmpeg `drawbox`) is a screen-like layout inside white margins for
  the trim still. Left: everything after the first bullet.
- [ ] M4 The moving picture
- [ ] M5 The README and the build page. `tools/docs-check.mjs` is written (first part): on the repository today it
  says "MISSING: README.md does not exist yet", "MISSING: docs/BUILD.md does not exist yet", exit 2. Proved on
  scratch trees from `.tmp/T12/make-docs-fixtures.mjs` with `--root`: a good tree, "10 relative links in 2
  documents, 2 pictures in docs/screenshots/; all resolve", exit 0 (links inside fenced and inline code ignored,
  reference links, `<img src>`, `#anchor` in the same file, across files and to a repeated heading's `-1` read); a
  bad tree with seven planted faults, each named (wrong letter case, an anchor that is no heading, an absolute
  link, a missing file, a `-2` repeat that does not exist, an anchor on a picture, an unreferenced picture) plus the
  consequence of the first (the real file unreferenced): 8 FAIL lines, exit 1; a tree with only README.md: exit 2.
  Not yet exercised: the "ignored by git" check, which runs only with the repository as root.
- [ ] M6 Acceptance and hand-off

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

## 11. Contract change requests

Both settled by T00's plan (2026-12-17). None open.

- **R-1** [confirmed (T00 §4.8): on emulators `device.mjs shell` runs anything but `pm uninstall` of another package and `reboot`, `screenrecord`, `settings put global sysui_demo_allowed`, demo-mode broadcasts, `uiautomator dump`, `input`, `content` and `cp` named; `push`/`pull`/`rm` take remote paths under `/data/local/tmp/photobench-` only] **`scripts/device.mjs shell` on emulators accepts `screenrecord`, `settings put global sysui_demo_allowed`, `am broadcast -a com.android.systemui.demo`, `uiautomator dump`, `input`, `content query` and `cp` into `/sdcard/Pictures/` (T00 §4.7 passes anything on emulators but `pm uninstall` of another package and `reboot`, so this is a confirmation, not a change).
- **R-2** [folded (T00 M7 item 3, with T10's A-4): `checkReleaseManifest(apkPath)` in `scripts/lib/manifest-check.mjs`; `release-check` calls it (§4 check 3), so the "if it is not folded" fallback below is void] **T10's request A-4** (the manifest check in the gate): `release-check` calls it on the release file when it exists, so the two cannot disagree. If it is not folded, `release-check` does the check itself as §4 says.

## 12. Outcomes and retrospective

Not started.
