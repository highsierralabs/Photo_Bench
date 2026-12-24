# Run log: Photo Bench

The record of how this build was run: what was asked for, what was agreed, what changed,
and what went wrong along the way. Written only by the orchestrating agent, at the time
each thing happens. Times are read from the clock when the thing happens, never
estimated ahead: a time is written after its event, from the clock or from the event's own
record (a file's time, a commit's), and a row for something still to come stays empty.
The design is in [architecture.md](../architecture.md); the work is in
[plans/](../plans/README.md).

This build was started with the `go-claude-go` skill. An agent picking the run up reads
that skill first, then this file.

## Kickoff

| | |
|---|---|
| Started | 2026-12-17 16:36 (Pacific, UTC-8) |
| Mode | Full. Chosen by the brief (`docs/BRIEF.md`, section 2): about twenty requirements, two device classes, an interactive editor with undo |
| Main session model | Claude Fable 5.2 (`claude-fable-5-2`), orchestrator only |
| Subagent models | Opus for planning, building and anything that needs judgment; Sonnet for well-specified routine work and the stranger's-eyes pass; Haiku for mechanical lookups. Never Fable, no forks (the local notes) |
| Review count | One round on the product and one confirmation of its repairs, with one more repair and its confirmation held in reserve for a blocker; every request counted. Reviewer: Codex, model `gpt-6.3-astra` (probed 2026-12-17 16:37, answered `ok`, header `model: gpt-6.3-astra`) |
| Ceiling | None named (full mode) |
| Usage at start | Weekly meter 53%, session cost 1.39 USD, read 16:36 from this session's usage log |
| Meter | The weekly figure is the account's (every session); the cost figure is this session's and partial: whether it counts subagents is not established. The reviewer's usage is on another service and is not counted |
| Delivery | Private GitHub repository `highsierralabs/Photo_Bench`, created with `gh`, pushed at milestones; nothing public (the brief, section 2) |

**The brief, word for word:** [docs/BRIEF.md](BRIEF.md), a byte copy of the file the
operator handed to `/go-claude-go` ("Build the app specified in" that file). Its own
header asks for the copy to live there, owned by RUN.

**Opening questions.** None was asked. The brief's section 2 answers each question the
skill would ask (name, mode, delivery, governance, licence, the operator's own data,
money) and says: "Ask only what this file leaves open and the design cannot settle with a
recorded default." What it leaves open (the pixel cap, the quality floor, the process-death
case, the PF-3 target) it gives to the design to set. The test-photo folder it would have
asked about exists and holds nine files.

**Found on the machine at the start** (2026-12-17 16:36 to 16:40):

- The test-photo folder named in the brief exists with nine JPEG files, 2.1 to 6.6 MB.
- One device on `adb`: a Pixel 9 Pro XL, Android 17 (API 37). The off-limits Pixel XL is
  not connected. No tablet connected.
- SDK as the brief says: platforms 34 and 36.1, no command-line tools, one AVD
  (`Medium_Phone_API_36.1`). JDK: Android Studio's OpenJDK 21.0.9.
- `ANDROID_HOME` and `JAVA_HOME` are not visible to this session's shells (it inherited
  an older environment): full paths are used.
- 37.5 of 63.9 GB RAM free, 72 GB free on the disk, GPU memory 3.2 of 12.3 GB in use.
- `gh` is signed in with the `repo` scope.

## Design approval

| Design | Tag | Approved | The operator's words |
|---|---|---|---|
| 1 | `photo-bench-design-1` | 2026-12-17 17:12 | "Approve and build (Recommended)", the first option of the approval question, chosen without a note |

The question, word for word: "Photo Bench: approve design 1 and start the autonomous
build? The design is in C:\highsierralabs\Photo_Bench (architecture.md, AGENTS.md,
plans/). Approving creates the private GitHub repo highsierralabs/Photo_Bench, pushes the
design, and starts the build (13 tasks, Opus subagents, one Codex review round plus one
confirmation). I return only if an agreed row (A1-A11) must change. Three additions of
mine to check: C2PA content credentials are stripped as metadata; a cleaned copy of a
sideways-stored picture keeps only its EXIF orientation field so it opens upright; JUnit
4 (EPL-1.0) is used for tests only and never ships." Options: approve and build; change
something; stop here. The summary given with it listed the five design additions to the
requirements, the stack, the prototype's figures, the task order, what cannot be verified
here, the two incidents, and the agreed list A1 to A11 word for word.

No change was asked for before approving.

## Clock

One line at each unit boundary, from the clock: the time, the active minutes used so
far, the usage figure if readable. Active time is the clock since the start less the time
the whole run stood idle in the waits below.

- 16:36, run started, 0 active minutes, weekly 53%
- 16:41, repository adopted, first three commits made, 5 active minutes
- 16:46, stack pinned against platform 36.1 and an empty debug APK assembled, 10 active minutes
- 17:01, design draft, plan stubs and `AGENTS.md` written; a phone prototype (one Opus
  agent) and four Opus planners running; 25 active minutes, weekly 54%, session cost
  13.36 USD (partial)

- 17:04, the phone prototype reported: the 50 MP pipeline holds (350 MB peak, 1.0 to
  1.3 s on the phone, six such bitmaps held at once); figures in `architecture.md` §2.2.
  Its packages and the pushed photos were removed from the phone, the emulator stopped.
  28 active minutes

- 17:07, design 1 committed (`9865f02`) and put to the operator; five planners writing
  plan bodies; 31 active minutes
- 17:12, design 1 approved; 36 active minutes (the planners worked through the wait, so
  none of it is idle)

- 17:47, the five planners have reported; their contract requests are folded into T00's
  plan; T13 (shared UI) cut out of T00 (D-20); decisions D-17 to D-28 recorded; T00 set
  `ready` and its executor (Opus) started, with a second Opus agent bringing the other
  plans in line with the contracts' final names. Wave 1 is to start when T00 reports its
  M6 (contracts and test support final), while T00 finishes the gate and the release
  checks; 71 active minutes

- 18:19, the eleven other plans aligned with the contracts' final names and committed
  (`94065df`); 103 active minutes
- 18:43, T00 reported M6 (contracts and test support final, isolated parallel builds
  proven). The orchestrator's own runs: `check-task T00` 53 JVM tests and 34 script tests
  passed; `check-task T00 --device` 5 device self-tests and the two-phase run passed on
  the phone emulator. Committed as `02fd416`. 127 active minutes
- 18:50, wave 1 started: five Opus executors (T01, T02, T03, T04, T13) beside T00, which
  is finishing the gate and the release checks; 134 active minutes

- 19:02, T00 done after 74 minutes of its executor's work. Its gate passed in 2 min 05 s
  on the tree as it stood (run by the executor; the orchestrator's own gate run waits for
  the end of wave 1, since the gate compiles every module). The orchestrator's
  `check-task T00`: 53 JVM and 54 script tests passed. Not run: the gate starting and
  stopping the emulator itself, and the phone suite on the real phone. 146 active minutes

- 19:16 to 19:36, wave 1 landed, each task checked by the orchestrator's own run of its
  check and a look at what it shows, then committed: T02 (39 JVM tests; and the real
  stripper run on this PC over the operator's nine photos: 9 of 9 copies clean with
  identical scans, by a walker written before the stripper existed), T01 (43 JVM), T03
  (91 JVM, after one follow-up: the first render of a tight 3x3 of seven showed a lone
  picture filling the join, so D-17 was amended), T04 (38 JVM, 8 device cases: a 50 MP
  export peaks at 332 MB inside the real export), T13 (40 JVM, 3 device cases; icons,
  pickers and scaffold looked at). Executor times: 24, 25, 28, 37 and 45 minutes
- 19:39, **the gate passed over the committed tree** (`11575f7`): 304 JVM tests, 54
  script tests, the builds, the API lint, the release manifest check, 16 device cases
  and the two-phase run; 3 min 01 s; qualifications: no tests yet in the five feature
  modules and `app`, release unsigned (no keystore yet), share targets and backup flags
  not yet declared. Pushed. 183 active minutes, weekly meter read next

- 19:44, wave 2 started: five Opus executors (T05 on emulator `phone`, T06 on `phone2`, T07 on
  `phone3`, T08 and T09 sharing `phone4`), beside a short T00 follow-up (three fixes to
  test support, the new emulator roles, a gate slot for adb-driven checks). Weekly meter
  61% at 19:40; session cost 152 USD, partial (what it covers is not established)

- 20:27 to 20:48, wave 2 landed, each task checked by the orchestrator's own run of its
  check and a look at its screens, then committed: T07 join screen (31 JVM, 7 device), T06
  markup (43 JVM, 4 device), T05 editor (39 JVM, 8 device), T08 save panel (24 JVM, 6
  device), T09 remove metadata (23 JVM, 2 device). Executor times 42 to 63 minutes. The T00
  follow-up landed at 19:58 (three test-support fixes, emulator roles, external checks).
  A T13 follow-up is running: a drag must end at the lift position, and the system-cancel
  test must not swallow a real tap. 252 active minutes

- 20:57, the gate over the tree after wave 2: **FAIL**, on one member only: the device
  suite's `ui/common` 1 of 2, run while T13's follow-up was in the middle of editing that
  module and its test. Everything else passed: 465 JVM tests, 65 script tests, the builds,
  the API lint, the manifest check, and the device suites of testing (7 and the two-phase
  run), testing-ui (1), imaging (8), editor (8), markup (4), join (7), save (6), clean (2).
  7 min 17 s. Not pushed on this result. The gate runs again when T13's follow-up and T10
  have landed; until then T13's follow-up is checked by the per-module checks of T13 and
  its three callers
- 20:59, T10 (integration) started, one Opus executor, on emulator `phone4`. 263 active
  minutes

- 21:04, T13's follow-up landed and was committed (`0088f74`) after the orchestrator's
  own run of its check (47 JVM, 3 device) and the executor's runs of its three callers'
  device suites (editor 8, markup 4, join 7, all passing): a drag ends at the lift
  position; a system cancel is told from a release by its missing platform event
- 21:05 and 21:13, **the phone suite on the operator's Pixel 9 Pro XL** (Android 17, 120
  Hz), with the nine real test photos (pushed to the phone, removed afterwards, the test
  packages uninstalled; "photos removed from the phone: yes" both times). Debug builds.
  - OUT-4, all nine photos, unedited and edited exports: clean by both readers, no gain
    map. OUT-5, all nine: lossless clean copies pass, with the byte counts the PC run gave.
  - PF-1: no failure. A 6144x8160 photo: open 22 to 49 ms, preview 212 to 341 ms, JPEG at
    92 unedited 0.9 to 1.1 s with a 383 MB peak, edited 1.5 to 1.8 s with 333 MB, a 2 MB
    target search 3.2 to 4.0 s, PNG 14.3 s and 30.1 MB. A 3x3 join of the nine: 2.5 s,
    428 MB peak.
  - PF-3: the first run could not draw (the phone's screen was off); in the second the
    screen was on and the benches ran on a 6144x8160 photo: crop handle drag median 8 ms,
    95th percentile 10, max 25 (inside the target); straighten median 9, 95th percentile
    17, max 42 (over the target's median of 8.3 and its 95th percentile of 16.7 by a
    hair); freehand median 11, 95th percentile 14, max 30 (over the median). So the suite
    as a whole reads FAIL on the PF-3 target as restated for 120 Hz. These are debug,
    unminified builds inside the modules' debug hosts. What is done about it is in the
    decision log (D-29) and on the polish list. 283 active minutes

- 21:32, a second T00 follow-up landed (`a2a8167`): the phone benches can be built as
  non-debuggable test APKs (`--release-like`); a probe prints which kind ran
- 21:37, **PF-3 on the operator's phone with non-debuggable test APKs** (probe:
  `debuggable=false`; 120 Hz; a 6144x8160 photo): crop handle drag median 7 ms, 95th
  percentile 10, max 18; straighten median 8, 95th percentile 11, max 34; freehand median
  8, 95th percentile 10, max 28. All three inside the target of §5 (D-30). The same run's
  PF-1, OUT-4 and OUT-5 classes passed again. The suite as a whole printed FAIL because it
  also built and ran T10's unfinished phone case in `app`, which could not open a photo
  from the shell-only folder; T10 was told. The half-built debug app the suite left on the
  phone was uninstalled. 301 active minutes

- 22:02, T10 (integration) reported done after 64 minutes of its executor's work; it also
  ran the two smoke passes itself: tablet emulator 12 cases passed, Android 10 emulator
  12 cases passed with one skipped (per-app night mode needs API 31). The signing keystore
  now exists outside the repository
- 22:14, **the gate passed over the integrated tree**: 487 JVM tests, 71 script tests, the
  builds, the API lint, the release manifest check (now a full check: no permission of
  ours, backup off, both share targets), 58 device cases and the two-phase run, and the
  external check `checks/restore.mjs` (process death, editor and join). Qualifications:
  the HEIC fixture carries no EXIF; the restore check drives the debug build only; **the
  gate took 12 min 51 s, over its 10-minute budget**: it is being cut back by running the
  device suites on two emulators at once, not by dropping cases. T10 committed
  (`0c8499e`) and pushed. 338 active minutes

- 22:18, the stranger's-eyes pass started (one Opus agent, in a folder outside the
  repository, with the signed release APK on emulator `phone4` and ten generated sample
  pictures; it is given what §1 promises as text and nothing of the build)
- 22:30, T00's third follow-up landed (`ab14afc`): the gate's device work runs on two
  emulators at once. The executor's gate run: PASS in 7 min 07 s with the same counts
  (487 JVM, 58 device cases, the two-phase run, 1 external check), no over-budget line
- 22:32, the planted-fault pass started (one Opus agent that wrote none of the code or
  the checks, on a copy of the committed tree outside the repository, emulators `phone`
  and `phone2`): one fault for each of twelve output paths. 356 active minutes

- 23:04, the stranger's-eyes pass reported (47 minutes of use, 156 screenshots). Its
  verdict: the privacy promises hold (saved files carry only a colour profile; clean
  copies are byte-identical in their image data, by its own comparison), the editing
  surface has rough edges. Triage in the Reviews table. It could not try two-finger
  gestures, location wording (my samples carried no GPS block), HEIC, or a real recipient
- 23:12, three Opus agents started on the fixes before review (markup and editor; join and
  imaging; save, clean and app). The planted-fault pass is still running on its copy.
  396 active minutes

- 23:30, the join and imaging fixes landed and were committed after the orchestrator's own
  runs (join 34 JVM and 7 device; imaging 41 JVM)
- 23:33, the planted-fault pass reported: 8 of 12 faults caught, 4 passed every check
  (table under "Planted faults"). The four gaps went to their owners as one crude case
  each (three to T04, one to T10). 417 active minutes

- 23:37, the three imaging checks that close planted-fault gaps landed (`b954ead`)
- 23:45, the markup and editor fixes landed after the orchestrator's own runs (markup 47
  JVM and 4 device; editor 41 JVM and 8 device). 429 active minutes

- 00:07 (2026-12-18), the save, clean and app fixes landed (14 items, with the fourth
  planted-fault gap: the undo history across a kill)
- 00:18, **the gate passed over the tree with every fix before review**: 513 JVM tests, 82
  script tests, the builds, the API lint, the release manifest check, 58 device cases and
  the two-phase run over two emulators, and the external check (now three passes: editor,
  join, and a relaunch after a share-started session). Qualifications: the HEIC fixture
  carries no EXIF; the restore check drives the debug build only; **10 min 18 s, 18 s over
  the budget**, with the two device queues uneven (6 min 06 s and 7 min 59 s) because the
  restore check grew to 4 minutes after the split was last weighed; the gate reweighs its
  queues from this run's times, and the next run is read against the budget again.
  Committed and pushed. 462 active minutes

- 00:20, T11 (polish) started: one Opus executor, alone, from the release build on a phone
  emulator and the tablet emulator, with a floor of 45 minutes and a deadline of 90. Its
  list was kept from the first picture; the stranger's main point is first on it

- 01:22, T11 reported after 62 minutes (floor 45, deadline 90): the picture now keeps its
  place under the finger when a tool, a selection, the keyboard or the size limit changes
  the controls (shared scaffold, markup, join, save sheet); crop presets wrap; "Crop &
  turn" names where rotate, flip and straighten live; resize shows Apply in phone
  landscape; clearer flip and replace icons; a hairline round the join. The orchestrator
  opened its after-stills at phone portrait, phone landscape and tablet. Weakest state
  left, by its own account: placing text in phone landscape, where the keyboard hides
  most of the picture until Done. Left for the operator as matters of taste: where the
  home screen's actions sit in portrait, the number of seam handles on a join of nine,
  the top bar's height in phone landscape. 526 active minutes
- 01:29, the orchestrator's gate run failed: the `phone2` emulator's process ended during
  the restore check (incident I-03). Restarted, run again
- 01:38, **the gate passed over the polished tree**: 513 JVM tests, 82 script tests, the
  builds, the API lint, the release manifest check, 58 device cases and the two-phase run
  over two emulators, the external check; **7 min 40 s, inside the budget** (queues 6 min
  56 s and 6 min 33 s after the reweigh). Same two qualifications as at 00:18. Polish
  committed by owner. 542 active minutes
- 01:39, review round 1 of 2 sent to Codex on a packet copy of `56b0349` (row under
  "Reviews"). While it reads: one Opus executor started on the parts of T12 that do not
  depend on the final product (the release check, the notices, the documents' link
  check, public-domain pictures for the screenshots); the APK, the screenshots and the
  two documents wait for the confirmation round. 545 active minutes, weekly meter 71%,
  session cost 378 USD (partial)
- 01:50, round 1 back after 11 minutes, as `gpt-6.3-astra`: eleven findings. Each read
  against the code and confirmed; triage in the review folder
- 01:54, the one batch of repairs started: seven executors, one per owning plan (T02,
  T04, T06, T07, T09 on Opus; T05, T10 on Sonnet, one small item each), each to show its
  defect with a failing test before repairing it. 558 active minutes
- 01:57 to 02:08, the seven executors reported (3 to 7 minutes each), each with its
  defect shown by a failing test first; the orchestrator ran each module's check itself
  and read the two smallest diffs. Two things beyond the findings came out of the
  repairs and were taken into the batch: the app executor found that the clean screen's
  first, empty report would have reopened the window finding 8 was about (one guard
  line); the imaging executor found that the document's own map stopped a fraction of a
  pixel short of a rounded output size, for every format, so a resized picture's last
  row or column could be partly painted. That went to T00 as an approved change to
  `EditDoc.sourceToOutput()` (behaviour, not signature), with one editor test and one
  imaging device case following it
- 02:18, **the gate passed over the repaired tree** (`89d91ad`): 535 JVM tests, 82 script
  tests, the builds, the API lint, the release manifest check, 58 device cases and the
  two-phase run over two emulators, the external check; 9 min 33 s, inside the budget
  (the builds and the lint took a minute each after the change to `core/model`). The
  confirmation round (2 of 2) was sent on a packet of that commit. 582 active minutes
- 02:25, the confirmation came back after 7 minutes, as `gpt-6.3-astra`: six fixed, four
  partly, four regressions, two outside. Two are blockers by the orchestrator's reading
  (the text draft: still open on one path, and rotation now loses a pending edit; the
  odd-sided halving, if the emulator shows it). **The reserve is used**: one more repair,
  confined to those two, by the two executors that made the first (their second attempt
  at each behaviour, and the last), then confirmation 3 of 3. Everything else it found is
  a written limit. 592 active minutes
- 02:31, both reserve repairs reported, each with tests that failed first. Markup:
  `finishPending` lets an existing text's draft go, and the tool's report handler is back
  to its rule from before the first repair. Imaging: the emulator showed the reviewer's
  prediction (a 1023 px one-pixel checkerboard reduced to 256 px read mean 95.0, spread
  28.7); each halving is an exact 2x2 mean again, into a size rounded up with the edge
  repeated, and a picture is clipped to its own rectangle when drawn. Failed repairs
  now stand at one for each of the two behaviours
- 02:37, the orchestrator tried the text paths by hand on a release build on an
  emulator: type into an existing text without Done, Undo, Save: the old text is shown,
  nothing is selected, Save changes nothing and Redo is still offered; a pending edit
  survives a rotation there and back
- 02:41, **the gate passed over the tree with the reserve repairs**: 538 JVM tests, 82
  script tests, the builds, the API lint, the release manifest check, 58 device cases
  and the two-phase run, the external check; 9 min 33 s. Committed; 02:44, the last
  confirmation (3 of 3) sent on a packet of `9f6504b`. 608 active minutes
- 02:46, the last confirmation came back after 2 minutes, as `gpt-6.3-astra`: both
  reserve repairs fixed, no regression. **The review is done: three requests of the
  three agreed (one round, its confirmation, the reserve's confirmation), no blocker
  open.** The product does not change from `c85e001` on; what the rounds found and did
  not block is listed for the build page's known limits. 610 active minutes
- 02:47, T12's second part started (one Opus executor: the signed APK from the committed
  tree, the screenshots and the moving picture from it, the README and the build page),
  with the release checks beside it: the Android 10 smoke pass first
- 02:52, the Android 10 smoke pass: 12 cases passed, one skipped (per-app night mode
  needs Android 12)
- 02:54, the phone suite on the operator's Pixel 9 Pro XL with non-debuggable test
  builds, started without the photo folder named (incident I-04): on the generated 12 MP
  picture the three gestures read crop 6 / 9 / 19 ms, straighten 7 / 9 / 36, freehand 7 /
  10 / 25 (median, 95th percentile, slowest frame, at 120 Hz), all inside the target
- 02:58, the phone suite again with the nine photos: every saved file clean by both
  readers, edited and unedited, with no gain map (36 lines, all PASS); all nine cleaned
  losslessly; 50 MP figures as before (a 6144x8160 photo saved edited in 1.5 s at a 333
  MB peak, a 2 MB target found in 3.2 s, the 3x3 join in 2.4 s at 428 MB). **PF-3 on a
  50 MP photo: crop 9 / 10 / 36 and straighten 10 / 12 / 26, both over the median target
  of 8.3 ms; freehand 8 / 10 / 21, inside. The suite printed FAIL**
- 03:06, T12's second part reported after 19 minutes: the signed APK (3,040,047 bytes)
  with its four release checks passing on the phone and tablet emulators, seven stills
  and a 22.7 s moving picture from public-domain photographs, the README and the build
  page. The orchestrator read both documents and looked at five of the stills
- 03:09, a third phone-suite run after seven minutes' rest: crop 6 / 8 / 20, inside;
  **straighten 10 / 11 / 28, over the median target again**; freehand 8 / 10 / 27,
  inside; the rest as at 02:58. The suite printed FAIL on that one case. Decision D-35:
  the target stays, the verdict is reported as printed, the release is not held (the
  commitment, no visible lag, is judged met at about 100 frames a second; the product
  has had its last review round). This build's own app was then removed from the phone
- 03:15, the tablet smoke pass: 12 cases passed, after a first try that could not install
  the debug app over the release build the screenshots had left there (incident I-05)
- 03:23, **the gate passed over the release candidate** (`a6f67f7`: the product, the
  release file and both documents in place): 538 JVM tests, 82 script tests, the builds,
  the API lint, the release manifest check, 58 device cases and the two-phase run, the
  external check; 7 min 45 s. `tools/release-check.mjs` on the release file: four PASS
  lines; `docs-check` and `notices --check` pass
- 03:28, the closeout written. 652 active minutes, weekly meter 74%, session
  cost 431.50 USD (what it covers is not established)

**Installed on the machine by the run** (all inside the Android SDK folder unless said):

- 16:44, build-tools 36.0.0, downloaded by AGP itself during the first `assembleDebug`.
- 16:48, SDK command-line tools 24.0 (`cmdline-tools/latest`), from Google's repository,
  SHA-1 checked against the repository index.
- 16:48, the new `android` CLI inside those tools unpacked itself into the user's
  `.android` folder (`bin/` and `cli/`) on its first call. That is outside the SDK
  folder and was not asked for; it is left in place (see incident I-01).
- 16:55, system image `android-29/google_apis/x86_64` (1.2 GB download, 3.1 GB on disk).
- 16:57, two emulators: `PB_Tablet_API_36.1` (Pixel Tablet profile) and `PB_Phone_API_29`.
- 19:37, three more phone emulators on the same Android 16 image (`PB_Phone2_API_36.1`,
  `PB_Phone3_API_36.1`, `PB_Phone4_API_36.1`), so the five screen tasks of wave 2 do not
  queue for one screen.

**Waits on the operator.** One line each: asked at, answered at, what was asked, and
from when to when nothing of the run was working. Only that idle part comes out.

- Asked 17:08, answered 17:12: the approval of design 1. Planners were working
  throughout: no idle time.
- 2026-12-18: the release closed out at 03:36 and the run waited for the operator, as
  ended runs do. Their message came in before 06:54; the DC-01 questions were asked and
  answered by about 07:00.

### Version 1.1 (DC-01)

Times read from the clock, 2026-12-18.

- 06:54, version 1.1 starts: the operator's message read, the code looked at for what
  each request touches, four questions asked.
- By 06:57, answered (DC-01). `architecture.md` §1, §7 and §11 written for design 2.
- 07:15, T00's milestone M9 committed (`a90e88f`) after the orchestrator's own `check-task T00` (CHECK PASS, 82 script tests). 07:18, wave 2 started: T02, T04, T05, T06, T07, T08, T09 (Opus 5.5) and T13 (Sonnet 5.5) in parallel, on four phone emulators.
- 07:22 to 07:43, wave 2 checked and committed one task at a time, each after the orchestrator's own `check-task` (JVM; the executors' device runs stand as theirs) and a look at its screenshots: T13 `ae93a83`, T05 `087df7b`, T04 `e678999`, T07 `b419bcd`, T02 `7c7b73d`, T08 `8fb55c1`, T06 `bd4ab79`, T09 `00028f2`. 07:44, T10 (Opus 5.5) started on integration. 07:44, the reviewer probed again: `codex exec -m gpt-6.3-astra` answered `ok`, header `model: gpt-6.3-astra`.
- Polish list so far (from the screenshots and the executors' notes): a 3x3 join now shows 36 handles and is crowded, most of all in landscape (T07); the File name field offers word suggestions (T08); the viewer shows EXIF dates as written, `2002:03:04 05:06:07` (T02); in phone landscape the circle's Outline/Filled row is below the fold of the side panel, as the text backing row already was (T06); the Reset-all icon's arrowhead reads heavy at 24 dp (T13).
- About 08:38, T10 reported done: no change to `app/src/main` was needed. It added three device cases (`V11Test.kt`: circles through the app into a PNG, a renamed and numbered save, the viewer from the "Remove metadata" alias with 0 of 25 planted strings in logcat), `checks/restore-v11.mjs` (Reset, then Undo, after a process death, in the join and the editor), and five planted faults, each failing its case. Its whole `check-task T10 --device` passed (device 16/16, 654 s). One earlier run failed `LayoutTest` once ("turned: Back did not close the save panel"); it did not happen again in three runs, and the cause is unknown. The release APK is 1.1.0, versionCode 2, with no `android.permission`. 08:40, the orchestrator's own `check-task T10` passed (JVM 22/22), and `plans-check --unowned` is OK. Committed as `97d73e7`. The transcripts show every main-session response of the v1.1 window on `claude-opus-5-5` (the 1.0.0 run was orchestrated on `claude-fable-5-2`); an earlier line of this log that said otherwise came from the orchestrator's memory and is corrected here.
- T10 added to the polish list: the circle label is cramped in landscape (T06); in landscape with the keyboard up, Save is half hidden until the panel is scrolled (T08); the portrait save sheet has a large empty band (T08); the (i) also shows on pictures with no metadata (T09); PNG "Author" is grouped under Comments (T02). The emulator's app holds 375 leftover session folders from device cases (`finishAll` does not end flows): test residue, not a product defect.
- 08:41 to 08:53, the gate over `7332e71`: GATE PASS in 12 min 14 s (over its 10-minute budget, QUALIFY). JVM 647/647; the device suite on phone and phone2 (app 16/16, testing 8/8 plus one two-phase, ui/common 2/2, testing-ui 1/1, imaging 9/9, editor 9/9, markup 6/6, join 10/10, save 8/8, clean 4/4); `restore` and `restore-v11` passed; the release manifest has no `android.permission`.
- 08:45, the stranger's pass (Opus 5.5) started on the 1.1.0 release build, installed on phone4 over the debug build (this build's own package, uninstalled first; old test saves in its `Pictures/Photo Bench/` cleared). Brief and files in the review folder's `stranger-2/`, generated sample pictures only. 08:54, an early Android 10 smoke run started (the release check is run again on the final tree).
- 08:58, Android 10 smoke (early, on `2f0b7dd`): SMOKE PASS, 14 cases; on API 29 a renamed save numbered a taken name (`pbtest_Holiday (1).jpg`) and stored `a:b?c` as `pbtest_a_b_c.jpg`.
- About 09:23, the stranger reported (38 min by its own run time; report saved by the orchestrator as `stranger-2/REPORT.md`, its Write tool refused the file). It would keep the app, and it confirmed several things against pulled files: saves match the screen with circles, saved files hold only JFIF and ICC, clean copies leave the image data byte-identical, the size limit is met exactly, odd names are handled, and Reset, Undo and Redo survive rotation. What broke:
  - In a 3-picture column on a phone no join handle is drawn, but the hidden handles still trim. The orchestrator confirmed this from its zoomed screenshot.
  - An end handle at its limit leaves a 1-px sliver in the file and floats off the canvas (confirmed from the screenshot).
  - Adding or removing a picture resets the layout to Row.
  - The crop panel's Reset mirrors earlier text.
  - The crop view draws marks unclipped.
  - A huge circle can be made that is unseen and out of reach.
  - On the clean screen, a rename note offers no control, the summary claims more than the viewer shows, and the About text says the file name is kept, which is untrue for picker pictures (C-2).
  - Plus confusions and looks (two "Reset"s, "Level", Resize feedback, a crowded markup panel, the reorder hint, `_clean_2` against ` (1)`).
  
  Its two "with location" samples hold no GPS: location removal rests on the JVM and device cases with planted GPS, not on this pass.
- 09:24, the fix-and-polish wave started, by owner and in parallel (decided by the orchestrator: every item has a clear owner, so no separate T11 milestone). Briefs: `.tmp/RUN/v11-fix-common.md` plus one list each. On Opus 5.5: T07 (the column handles, the end-handle floor, keeping the layout family; phone), T06 (the circle radius cap and hit rules, the compact panel; phone2), T05 (the crop Reset mirroring, clipping in the crop view, names; phone3), T08 (the name field keyboard and landscape; phone4), T09 (the clean wording, numbering, the summary against the viewer; phone4), T02 (dates, PNG keys). On Sonnet 5.5: T13 (the Reset-all icon) and T10 (the About line, a single-picture picker for Edit).
- 09:37 to 09:49, the wave checked and committed one task at a time, each after the orchestrator's own `check-task` (JVM) and a look at its screenshots:
  - T13 `0629743`: the Reset-all icon at the set's weight; colour names for screen readers.
  - T07 `be4a6e7`:
    - handles shown on edges of 24 dp or more, and drawing and hit-testing read one list, so a hidden handle cannot act (the stranger's "hidden handles still trim" did not reproduce);
    - a trim floor of 10% of the side or 24 dp;
    - the layout family kept when pictures are added or removed;
    - a hint for press-and-hold.
  - T02 `f4db09d`: readable dates; PNG keys grouped by meaning; an additive `Meta.detailedReport`.
  - T10 `741ec9b`: the About line says when the name is kept. "Edit a picture" already asks the picker for one picture: the emulator's picker draws a counter but keeps one.
  - T06 `ce6bab0`: the circle radius capped on making and resizing; a tap inside a ring selects it; the nearest ring wins; new text kept on the picture; a roomier selector; the fill row above the fold.
  - T05 `c86cfd3`: Reset crop keeps marks in place with text upright; the crop view clips marks to the picture; "Reset crop", "0°", Resize feedback.
  - T08 `5023c8a`: a plain keyboard for the name; Done saves; Save beside the field while typing in landscape.
  - T09 `2d0223f`: the summary built from the same listing the viewer shows; ` (1)` numbering in a batch; honest name notices; the (i) hidden when a picture has no metadata; label beside value in a wide viewer.
  
  Each repair came with a test seen to fail first.
- Left by the wave, matters of taste for the operator:
  - the straighten dial's direction;
  - "Limit file size" off on each open (the 1.0 design);
  - the portrait save sheet's empty band, which needs the app's sheet to grow with its content (rejected by polish in 1.0);
  - the portrait markup panel, only 65 px tighter (more would make the picture jump between kinds).
  
  Open: the viewer showed an empty XMP packet where the file holds 58 characters, for a picture picked in the Photo Picker. 09:49, gate run 2 started on `2d0223f`; 09:50, an investigator (Opus 5.5, phone4) started on what the picker hands the app.
- 09:49 to 10:01, gate run 2 over `2d0223f`: GATE PASS in 11 min 54 s (over budget, QUALIFY). JVM 684/684; device app 16/16, testing 8/8 plus one two-phase, ui/common 3/3, testing-ui 1/1, imaging 9/9, editor 10/10, markup 6/6, join 10/10, save 8/8, clean 4/4; `restore` and `restore-v11` passed.
- About 10:03, review round 1 for v1.1 (the review count's round 1) sent to Codex `gpt-6.3-astra` on packet 4: `git archive` of HEAD without `docs/`, `plans/` and `.githooks/`, plus `V11.diff` (the diff since `photo-bench-v1.0.0` over code, tests and checks, 709,829 bytes). Scanned for home paths, the account name and the machine name: none. The request is `review-4.md` in the review folder. The picker investigation runs beside it; whatever it finds joins the repair batch.
- About 10:02, the picker investigation reported (`.tmp/PICK/`). The app does not get the file intact: MediaProvider zeroes every GPS value byte (17 bytes, length unchanged) in what it serves the app, by the picker and by share alike, so the 1.1.0 viewer shows "Latitude 0/0, 0/0, 0/0" (seen in its screenshot by the orchestrator). It blanked the whole 58-byte XMP packet of the stranger's sample (an undeclared `rdf:` prefix fails its parser), hence "(empty)". Camera, dates and settings arrive intact. Clean copies are not affected. Decided in the design's spirit, not as a change to what is agreed: D-37 (the viewer says that Android hides the location; no permission added). About 10:03, T02 (Opus 5.5) started on it.
- 10:10, review round 1 came back (10 findings; Reviews table). About 10:13, the repair batch started by owner: T09 (1, 2, 3 clean names; phone4), T08 (3 save names; phone4), T06 (4; phone2), T07 (5, 6; phone), T05 (10; phone3, Sonnet 5.5), and T02 (7, 8, 9, added to its redaction work). Rules: `.tmp/RUN/v11-repair-common.md`.
- 10:16 to 10:24, the repair batch checked and committed one task at a time after the orchestrator's own `check-task`: T02 `d700e12` (JVM 79/79), T05 `6f70825` (67/67; device 11/11 by its executor), T08 `ff164a8` (44/44; device 10/10), T06 `23a1959` (82/82), T09 `4d8a995` (66/66) and `9883c17` (67/67), T07 `0030389` (64/64). Each repair has a test seen to fail on the reviewed code. 10:24, gate run 3 started on `9883c17`. 10:26, the confirmation round (round 2 of the v1.1 count) sent to Codex on packet 5 (`git archive` of `390238e` without docs, plans and hooks, plus `REPAIRS.diff` since `3e91dae`, 160,908 bytes; scanned, no home path, account or machine name); request `review-5.md`.
- 10:24 to 10:36, gate run 3 over `9883c17`: GATE PASS in 11 min 50 s (over budget, QUALIFY). JVM 722/722; device app 16/16, testing 8/8 plus one two-phase, ui/common 3/3, testing-ui 1/1, imaging 9/9, editor 11/11, markup 6/6, join 10/10, save 10/10, clean 4/4; both restore checks passed.
- 10:33, the confirmation round came back (Reviews table). 10:35, the reserve repair (T09, Opus 5.5) started: D-37 on HEIC only, the second repair of that behaviour (a failure makes it a limit). T12 (Opus 5.5) had written the README, BUILD.md and the 1.1-aware release check by 10:34, waiting on an APK; 10:37 it was resumed to take the stills from gate 3's APK (`.tmp/RUN/app-release-gate3-9883c17.apk`); the shipped APK comes from gate run 4.
- About 10:50, the reserve repair committed (`0c33325`, JVM 70/70, device 5/5 by its executor and the orchestrator's own `check-task`). 10:51, the reserve's confirmation sent (packet 6) and gate run 4 started. 10:54, confirmed fixed (Reviews table). 10:52 to 11:02, gate run 4 over `0c33325`: GATE PASS in 10 min 44 s (over budget, QUALIFY); JVM 725/725; device app 16/16, testing 8/8 plus one two-phase, ui/common 3/3, testing-ui 1/1, imaging 9/9, editor 11/11, markup 6/6, join 10/10, save 10/10, clean 5/5; both restore checks passed. Its release APK is the shipped one: 3,180,431 bytes, SHA-256 `85123ec3...aff1d8`. 11:03, the tablet and Android 10 smoke started on that tree; T12 resumed to place the APK. The product is final at `0c33325`.
- T12 so far (10:24 to 10:59): `tools/release-check.mjs` knows 1.0.0 and 1.1.0 (selftest 18/18); 1.0.0 passes its four checks; gate 3's 1.1.0 installed over 1.0.0 on phone4 as an update (first install time kept); `notices --check` current, 110 modules, all Apache-2.0; nine stills and a 26.3 s GIF from gate 3's release build, generated or public-domain pictures only (the viewer still shows a Commons photo's own published metadata, no GPS); a byte scan of 18 files clean.
- The planted-fault pass for v1.1 (§11.3) is T10's: five faults in the app's wiring (a painter that skips circles, a saver with a fixed name, no lister, the editor's and the join's history cut to the present on restore), each failing its case with a specific message, each removed and checked by SHA-256.

### Version 1.2 (DC-02)

Times read from the clock, 2026-12-18.

- The 1.1.0 closeout report went out after 11:11; the run waited for the operator. Their
  message (DC-02) was read at 16:35, with the tree clean at `cc76381`. Four questions were
  asked at once and answered by 16:40.
- 16:40, version 1.2 starts. Main session `claude-opus-5-5` (the usage log's model id).
  Usage log: `cost.total_cost_usd` 616.35 USD (this session, since the 1.0 work; the 1.2
  figure is the difference at the end), weekly meter 7%. Subagents on Opus 5.5 unless a
  line says otherwise. `architecture.md` §1, §7 and §12 written for design 3.
- 16:41, design 3 committed (`630747e`) and tagged `photo-bench-design-3`. T00 (Opus 5.5)
  started alone on milestone M10; phone, phone2 and phone3 booted by 16:43.
- 16:54, T00 M10 committed (`e7f8700`) after the orchestrator's own `check-task T00`
  (CHECK PASS, 82 script tests): `Imaging.renderRegion` and `RenderedRegion` (additive,
  with a default body every existing implementer compiles through), `FakeImaging` in
  `testing`, version 1.2.0 (versionCode 3). Its executor's device run: 12/12, with
  `RegionRenderTest` seen to fail on three planted faults. It reported that
  `tools/release-check.mjs` (T12's) does not know 1.2.0 yet: for T12.
- 16:55, wave 2 started on Opus 5.5: T04 (the region renderer; phone), T13 (the preview
  page, the zoom maths, the loupe, icons; phone2), T07 part 1 (cut, then confirm; phone3).
  Briefs: `.tmp/RUN/v12-common.md` and `.tmp/RUN/v12-wave2.md`.
- 17:14 to 17:25, wave 2 checked and committed one task at a time, each after the
  orchestrator's own `check-task` (JVM; the executors' device runs stand as theirs) and a
  look at its screenshots:
  - T04 `2e25c65` (JVM 51/51; device 11/11 by its executor). The region renderer decodes
    only what it draws, in bands of at most 8 MP. On the emulator a 1080x2400 region of a
    50 MP picture took about 60 ms and +38 MB, decoding 3.5 of 49.9 MP. Region against
    export: mean 0.00, max 1 at scale 1. A one-pixel shift fails the margins.
  - T07 `ddb9570` (JVM 73/73; device 11/11): cut, then confirm; the v1.1 trim cases now
    drag and tap the checkmark. Handles show only where they can cut further. Its
    executor's held-touch run once left an injected pointer down on phone3, cleared by a
    swipe.
  - T13 `4bf904e` (JVM 63/63; device 5/5 + 1): `PreviewPage` (a full-screen dialog), zoom
    maths, the loupe with its placement, icons. Its executor found by reading that the
    contract's default `renderRegionByPainting` can lose a bitmap if cancelled as it
    returns; the real renderer overrides it, so only fakes reach it.
- Polish list: the join handle is drawn about 16 px inside the shaded edge in T07's
  screenshot (sent to T07 part 2); the background colour row has no disabled state for
  TalkBack while a cut is pending (T13).
- 17:27, wave 3 started: T05 (Preview button, loupe in the crop tool; phone) and T07
  part 2 (Preview button, loupe on the join handles; phone3). Brief
  `.tmp/RUN/v12-wave3.md`. 17:30, the reviewer probed: `codex exec -m gpt-6.3-astra`
  answered `ok`, header `model: gpt-6.3-astra`.
- 17:44, wave 3 checked and committed after the orchestrator's own `check-task` and a look
  at the loupe screenshots (line through the centre, shade on the cut side, up-left of the
  finger, to the right near the left edge):
  - T05 `3cf5f62` (JVM 67/67; device 13/13 by its executor): Preview left of Save; the
    loupe on the eight crop handles, with detail from the renderer.
  - T07 `30d6a62` (JVM 75/75; device 11/11): Preview beside Next (title shortened to
    "N pictures", spoken as "Join N pictures"); the loupe on every trim handle; the pending
    handle now on its cut line.
- T05's PF-3 bench on the emulator: crop drag median and p95 unchanged, but one frame of
  200 to 350 ms whenever the loupe shows (v1.1: max 48 ms; without the loupe 61 ms); traced
  to `drawLoupe`. Counted as a PF-3 defect ("a freeze while a tool is in use"), not
  waved off as the emulator's. 17:46, T13 resumed on it (phone2), with the Preview page's
  back gesture (T07: the first edge swipe only shows the bars) and a disabled state for
  `ColourRow`. 17:47, T10 started on integration (phone).
- About 18:10, T13 M10 committed (`39d60e3`, JVM 63/63; device 6/7 plus a bench skipped
  without its argument, by its executor). Cause of the hitch, measured with a new
  `LoupeHitchBench`: the emulator's GPU compiles a program the first time anything is
  drawn under a circular clip (clip alone 123 ms; the loupe 303 ms; no loupe 24 ms). The
  loupe is now drawn through a mask layer, and `rememberLoupe` warms those draws off screen
  when a tool opens (22 to 29 ms in its bench after the fix). That moves a one-time stall of
  280 to 400 ms on the emulator to the opening of the tool, which needs measuring. On T05's
  bench the max fell to 125 to 250 ms; the rest is the host's own scene, warmed by a new
  `primeLoupe` that T05 and T07 call next. Also in M10: one back swipe closes the Preview
  (`BEHAVIOR_DEFAULT`; the case failed before), and `ColourRow(enabled)`. About 18:12, T05
  and T07 resumed on `primeLoupe` (T07 also on `ColourRow(enabled)`), told to keep out of
  `JoinViewModel.kt`, which holds T10's planted fault G4 until T10 puts it back.
- 18:20, T07's follow-up committed (`f7b2af5`, JVM 75/75; device 11/11 plus a bench by
  its executor): `primeLoupe`, `ColourRow(enabled = false)` during a cut. Its
  `JoinLoupeBench` on phone3: a held seam drag's worst frame 24 to 35 ms after the prime;
  the first frame after the first lift in a process 198 to 265 ms (a second lift 30 to 52
  ms), probably the GPU's first draw of the two shadowed buttons; keeping them composed
  off screen did not help. Decided by the orchestrator: a limit, not chased further (one
  frame once a process, after the finger has lifted, on the emulator's software GPU; the
  operator's phone is the check), in the closeout's checklist.
- 18:45, T10 M11 committed (`361eb30`) after the orchestrator's own `check-task T10`
  (JVM 22/22; device 18/18 and both restore checks by its executor, 744 s). `V12Test.kt`:
  a 24 MP checker made in code through the app, the held loupe where `LoupePlacement`
  says, the Preview at the output's aspect and 4x4-pixel squares from the region renderer
  after a double-tap and pinch; a join cut with X, the checkmark, Undo, Redo and a saved
  PNG that closes up. `checks/restore-v11.mjs` gained a pending cut across a process
  death; `checks/restore.mjs` now taps the checkmark (JN-9 had made it stale: its first
  run failed, "undo false and redo false"). Planted faults, each failing its case and
  removed by SHA-256: an Imaging that draws the source (app), the loupe focus off by its
  line width (editor), the checkmark trimming the opposite edge (join), a pending cut that
  survives process death (join). The release builds 1.2.0, versionCode 3, 3,248,631 bytes,
  no `android.permission`; looked at on phone in both orientations.
- 18:47, T05's follow-up committed (`631de79`, JVM 67/67; device 13/13 by its executor):
  `primeLoupe` in the crop tool showed no gain on the emulator (crop drag max 150 to 200 ms
  with it, 150 without; median 21 ms; p95 36 to 113 primed, 32 to 34 unprimed); the first
  opening of Crop & turn takes one frame of 400 ms (1.4 s tap to idle), from
  `rememberLoupe`'s warm-up. Second failed repair of the loupe's first-draw cost: decided
  as limit D-38 (architecture.md §9), for the phone suite and the operator's hand.
- 18:48, gate run 1 for v1.2 started on `631de79`.
- 18:48 to 19:00, gate run 1 over `631de79`: GATE PASS in 12 min 51 s (over budget,
  QUALIFY). JVM 759/759; device app 18/18, testing 12/12 plus one two-phase, ui/common 6/7
  and join 11/12 (each one bench skipped without its argument), testing-ui 1/1, imaging
  11/11, editor 13/13, markup 6/6, save 10/10, clean 5/5; both restore checks passed; the
  release manifest has no `android.permission`. Its release APK (3,248,631 bytes, SHA-256
  `9f98e7c9...4b79b897`) is in `.tmp/RUN/app-release-v12-gate1-631de79.apk`.
- 19:02, the stranger's pass (Opus 5.5) started on that APK on phone3 (this build's own
  package uninstalled first, its old saves cleared, the ten generated sample pictures
  pushed). Brief `stranger-3/BRIEF.md` in the review folder: v1.1's brief with the three
  additions and a way to hold a finger down. The same minute, review round 1 for v1.2 (the
  review count's round 1) sent to Codex `gpt-6.3-astra` on packet 7 (`git archive` of
  `436574e` (product as of `631de79`) without docs, plans and hooks, plus `V12.diff` since
  `photo-bench-v1.1.0`, 434,218 bytes; scanned for home paths, the account and the machine
  name: none); request `review-7.md`.
- 19:08, round 1 came back with 13 findings (Reviews table; triage `triage-7.md`).
  19:09 to 19:12, the repair batch started by owner, before the stranger reports (its items join
  the batch): T04 (10, 11; phone), T13 (3, 4, 5, 7, 8, 13; phone2), T07 (1, 2, 3, 6, 9,
  12, 13; phone4, booted for it), T00 (11, 12; Sonnet 5.5). T05 (3, 13) waits for T13's
  answer to 3. Rules: `.tmp/RUN/v12-repair-common.md`.
- 19:14 to 19:33, repairs checked and committed after the orchestrator's own `check-task`:
  T00 `ed75c95` (11, 12: a region finished as its caller is cancelled is released, 11.99 MB
  held before; `draw` allocates nothing, 1,000 objects per 1,000 draws before); T04
  `385e3dc` (10: bands split in both axes, a coarser sample where one output pixel spans
  many source pixels, the fallback bounded at 16 MP or refused; the 45-degree case fell
  from 10.42 billion decoded pixels to 18.9 million, the 2400x1 case from one 50 MP band
  to 3.1 MP at sample 4; 11); T13 `1228e84` (3: the region replaces the base, 50% white
  read luma 192 before and 128 after; 4 per-axis cap; 5 newest focus wins; 7 one transform
  per event, 640 against 540 before; 8 a tap at fit no longer zooms; 13 a case that fails
  on a no-op detail draw); T05 `c4a8c8d` (3 needed no change in the editor, shown by a new
  case, 195 when composited twice and 134 now; 13 a 1-pixel-stripe card the preview cannot
  resolve, 0.00 of the flips without the detail).
- About 19:33, the stranger reported (32 min of use; report saved by the orchestrator as
  `stranger-3/REPORT.md`, its Write tool refused the file). It would keep the app: Preview
  matched the saved file, the magnifier line fell within about 1 screen pixel of the saved
  crop edge, nothing crashed. What broke: a crop edge near the screen's left edge, away
  from its handle, was taken by the Back gesture (to T05); a Fill-grid cut refilled the cell
  so what changed was not what the shade showed (Codex's finding 1, with T07). Confusions
  and looks sent to T07 in the same batch: the stale hint while a cut waits, the loupe over
  the "N px" label, the X's contrast in dark mode. Left as they are (behaviour of 1.0 and
  1.1, or Android's): double-tap goes to 100% of the saved picture, which for a capped
  50 MP picture is about 3x fit; Trim empty space trims seams only (JN-7); trims follow a
  reordered picture; `_edited` names; two Backs in the editor; a cropped picture in a row
  is scaled up to the row's height (JN-3); the Remove metadata target grouped under the
  app in the share sheet; a dark border against the Preview's black. The test packages'
  share targets it saw are the emulator's test residue, not in the release.
- 19:41, T07's repairs committed (`65e78e8`, JVM 82/82; device 12/13 plus a bench by its
  executor): 1 (Fill: the cut moves the fill window; the remaining cross-axis change is
  D-39), 2, 6, 9, 12 (the label Paint and text cached; the rest of `drawJoin` still
  allocates), 13 (a magenta-painting renderer the base cannot imitate), and the stranger's
  three (the hint, the label away from the loupe, fixed high-contrast X and checkmark).
  The orchestrator looked at the Fill before and after: the shaded squares gone, nothing
  new at the left, the card scaled up about 1.3x and the other cells' crops shifted, as
  D-39 says. About 19:42, T12 part 1 reported (release-check knows 1.2.0, selftest 22/22;
  README and BUILD.md drafted with placeholders; the stills plan), uncommitted until part 2.
- 19:48, T05's fix committed (`8696c05`, JVM 67/67; device 15/15 by its executor): the
  system allows 200 dp of exclusion a side, less than a tall crop edge, so in Crop & turn
  the fit margin is now the system gesture strip plus 12 dp (the edge moved from x 63 to
  110 on the emulator); `EdgeStripBackTest` failed first. Three single failures in its
  earlier runs passed on rerun, cause unknown. Not covered: a zoomed view that pans an edge
  into the strip. Then `3a8ec88` (RUN, D-39). 19:48, gate run 2 started on `3a8ec88`, and
  the confirmation round (round 2 of the v1.2 count) sent to Codex on packet 8 (`git
  archive` of `3a8ec88` without docs, plans and hooks, plus `REPAIRS.diff` since
  `436574e`, 195,724 bytes; scanned, no home path, account or machine name); request
  `review-8.md`.
- 19:53, the confirmation came back (Reviews table; triage `triage-8.md`). One blocker: the Fill repair writes a trim on the edge opposite the cut, so switching to Fit shows 405 px gone that the user never cut. 19:55, the reserve repair (T07, Opus 5.5, phone4) started: the Fill window carried by the cell's fill offset, never by another trim. It is the second repair of that behaviour; a failure makes it a limit. Kept as limits: the cross-axis loss of Fill (D-39, to be measured), 4, 7, 9, 10, 12 and four regressions (a mixed lift-and-move event in a pinch, a few-pixel cut after an overshoot, a coarser sample in Preview for an extreme unlocked resize, no sharp detail for a HEIF the region decoder refuses).
- About 19:58, the reserve repair stopped with no product change (T07 M12): with the cell shape following the trims, trimming only the cut edge makes the Fill window longer than the unshaded part (98.0 px in case a, 44.2 px in case b), so hidden pixels must show; exact cuts need a fixed cell shape in `core/join` and the model. Second failed repair of finding 1: a limit, D-39 rewritten with measured figures (cross-axis loss 40.5% in the reviewer's case, 11.3% in the test grid). Decided by the orchestrator: keep the committed behaviour (`65e78e8`, the far edge fixed as a trim) rather than the reviewed one (hidden content coming into view), and offer the fixed cell shape to the operator as the next step. The product is final at `3a8ec88`; gate run 2 over it was to be the release gate.
- 19:48 to 20:01, gate run 2 over `3a8ec88`: GATE FAIL in 13 min 11 s. JVM 775/775; device app 17/18, testing 14/14 plus one two-phase, ui/common 9/10 and join 12/13 (a bench each), testing-ui 1/1, imaging 11/11, editor 15/15, markup 6/6, save 10/10, clean 5/5; both restore checks passed. The failure: T10's `JoinPreviewAndCutThroughTheAppTest`, "the part to cut is not darker during the drag (red)". 20:02, T10 resumed to find whether the product stopped shading or the case samples a point the moved label or the loupe now covers.
- 20:03 to 20:09, the release smoke on `3a8ec88`: Android 10 SMOKE PASS (14 cases; dark mode skipped, needs API 31); tablet SMOKE FAIL on `MediaSaverTest`, which expected `pbtest_Holiday.jpg` while rows of that name from earlier runs were still on the tablet (the app stored `pbtest_Holiday (2).jpg` and reported it, correctly). A check that rejected the product as it is: T04 gave the case names unique to each run (`d2c60f1`; a planted saver that ignores the typed name still fails it). 20:14, tablet SMOKE PASS (14 cases).
- About 20:17, T10 found its gate case at fault, not the product: since `65e78e8` the "N px" label sits on the case's fixed sample point (its screenshot of the held drag shows the cut part shaded; seen by the orchestrator). The sample is now placed from the label's and the loupe's positions; a planted "no shade" fails it. Full `check-task T10 --device`: JVM 22/22, device 18/18, checks 2/2. Committed; 20:18, gate run 3 started. Since `3a8ec88` only device tests changed.
- 20:18 to 20:29, gate run 3 over `9448a76`: GATE FAIL in 11 min 21 s. JVM 775/775; device app 18/18, editor 14/15, the rest as in run 2; both restore checks passed. The failure: T05's `LoupeDetailTest` on phone2, "the full-resolution detail did not reach the loupe: 0.00 of the stripes' dark-light flips"; it passed in run 2 on the same product code. 20:30, T05 resumed to tell a late detail (the check's timing) from a detail that never comes (a product race), by ten or more runs under load.
- 20:35, T05 reported a product race, not a slow check: in 12 runs on phone2 (phone busy) the sharp copy reached the loupe 78 to 85 ms after the finger stopped in 8, and never (10 s) in 4; its host sent the same 36 requests in every run. That leaves ED-11 ("detail inside it is drawn from the full-resolution picture") failing about one hold in three, at the moment the user lines up the crop: a blocker. The count is used up (the reserve went to the Fill cut), no earlier gated commit is complete, so the run asks the operator (DC-03). Meanwhile T13 was resumed to find the cause and prepare a fix, held uncommitted until the answer. T05's case change (a condition wait, 10 s ceiling) is a check change.
- 20:37, DC-03 asked; by 20:38 answered: one more repair round. 20:49, T13 M12 committed (`b697553`, JVM 69/69; device by its executor): not a race. With temporary logging every run rendered, kept and drew the last region; the failing regions began at a fractional position (.52 to .64 of a pixel) at scale 1, so the renderer sampled between source pixels and 1-pixel stripes averaged to grey. `detailRect` now snaps the request outward to the region's pixel grid (`Loupe.kt` +14 -4); `DetailRectTest` failed first; T05's case 12/12 on phone2 (5 of 12 had failed in its logged runs); T07's `JoinCutTest` 2/2. The same minute: the DC-03 confirmation sent to Codex on packet 9 (`git archive` of `b697553` without docs, plans and hooks, plus `DC03.diff` since `3a8ec88`, 16,445 bytes; scanned, clean), request `review-9.md`; and gate run 4 started on `b697553`.
- 20:52, the DC-03 confirmation came back (Reviews table): fixed, no regression; one inferred Preview softness kept as a limit. The product is final at `b697553`.
- 20:49 to 21:02, gate run 4 over `b697553`: GATE PASS in 12 min 41 s (over budget, QUALIFY). JVM 776/776; device app 18/18, testing 14/14 plus one two-phase, ui/common 9/10 and join 12/13 (a bench each, skipped without its argument), testing-ui 1/1, imaging 11/11, editor 15/15, markup 6/6, save 10/10, clean 5/5; both restore checks passed. Its release APK is the shipped one: 3,248,631 bytes, SHA-256 `0aff118f...77fda777`. 21:03, the tablet and Android 10 smoke started on that tree; T12 resumed for part 2 (the APK, the stills, the release checks).
- 21:03 to 21:09, the release smoke over `b697553`: tablet SMOKE PASS (14 cases); Android 10 SMOKE PASS (14 cases, dark mode skipped, needs API 31).

### Version 1.3 (DC-04)

Times read from the clock, 2026-12-18.

- The 1.2.0 closeout report went out after 21:22; the run waited for the operator. Their
  message (DC-04) was read at 22:39, with the tree clean at `9a5f260`. Three questions were
  asked at once and answered by 22:40.
- 22:39, version 1.3 starts. Main session `claude-opus-5-5` (the usage log's model id).
  Usage log: `cost.total_cost_usd` 781.66 USD (this session since the 1.0 work; the 1.3
  figure is the difference at the end), weekly meter 12%. Subagents on Opus 5.5 unless a
  line says otherwise. `architecture.md` §1, §7 and §13 written for design 4.
- 22:41, design 4 committed (`0b09441`) and tagged `photo-bench-design-4`. 22:43, T00 M12
  (version 1.3.0, versionCode 4) done by the orchestrator, `check-task T00` CHECK PASS,
  committed (`e36fa6b`). Phone to phone4 booted by 22:45 (the boot command's own exit code
  1 came from its trailing `tail` over several files; all four were listed as devices).
- 22:44, wave 1 started on Opus 5.5: T13 (Home icon; phone4), T08 (the name field; phone2),
  T06 (the rotate handle; phone), T07 (X and checkmark, then Home; phone3). Briefs
  `.tmp/RUN/v13-common.md` and the Agent prompts.
- 22:48 to 23:07, wave 1 checked and committed one task at a time, each after the
  orchestrator's own `check-task` (JVM; the executors' device runs stand as theirs) and a
  look at its screenshots:
  - T13 `1888412` (JVM 69/69): `BenchIcons.Home`, `pb_home`. Seen: a house glyph that
    matches its neighbours in the top-bar row.
  - T08 `b1a685a` (JVM 44/44; device 11/11): the greyed placeholder removed; a new device
    case failed on the old code ("a node inside the field shows the default"). Seen: an
    empty field with "Left empty, it is saved as pbtest_small_edited.jpg" under it.
  - T05 `952e038` (JVM 68/68; device 16/16): Home right of Reset, `EditorEvent.Home`; Save's
    padding tightened so about 12 dp stays between Home and Preview at 411 dp wide. 22:48,
    T05 started on phone4 once the icon was in.
  - T06 `1c5112f` (JVM 93/93; device 7/7): the rotate handle on a 28 dp stem, snapping
    within 4 degrees; a new text being typed has none. Seen: the handle below the text when
    the top is off the picture, the text and outline turning live.
  - T07 `f874875` (JVM 87/87; device 12/13 plus the bench skip): the X red and the check
    green, no backing, 48 dp strips above and right of the viewport; Home. Seen by the
    orchestrator: the pair sits at the far edge of the strip area, well away from the
    picture (y 378 against a picture top at 737; x 1017 against a right edge at 757), and
    the portrait title is cut to "2 pict...". 23:07, T07 resumed to place the pair next to
    the picture's edge and to settle the title.
- Polish list: the editor's top bar at a large system font size (12 dp spare at 1.0);
  the rotate handle has no TalkBack action (a screen-reader user cannot turn a text);
  pictures on the join screen are about 13% smaller at fit in portrait (the reserved
  strips, the operator's choice).
- 23:08, T10 started on integration (phone, phone2).
- 23:15, T07's follow-up committed (`9e1ea2f`, JVM 91/91; device 12/13 plus the bench skip,
  by its executor): the pair 8 dp outside the picture's top or right edge (the strip only
  when the picture reaches it or its edge is off the viewport); `JoinCutTest` now requires
  each target within 12 dp of the edge and failed first on the M13 placement; the portrait
  title shows only when it fits whole (TalkBack still hears "Join N pictures"). Seen by the
  orchestrator in portrait light and landscape dark: X and check just above the row, X over
  check just right of the column.
- 23:34, T10 M12 committed (`a29c6b8`, JVM 22/22; device 21/21 and both restore checks by
  its executor, 813 s): `AppViewModel.home()` through Back's guard, whole-flow test, then
  the flow ends at home; `V13Test.kt` (three cases: the cleared name and a turned text saved
  and read back; Home through every guard path from the editor; the join's cut buttons off
  the picture for both line directions). Planted faults, each failing its case and removed
  (SHA-256 equal): the placeholder back (feature/save), the turn reversed (feature/markup),
  Home skipping the question (app), the buttons moved onto the picture (feature/join). The
  release builds 1.3.0, versionCode 4, 3,266,411 bytes, no `android.permission`; looked at on
  phone2 in both orientations. Seen by the orchestrator: Home's guard dialog over a turned
  text.
- 23:34 to 23:47, gate run 1 for v1.3 over `a29c6b8`: GATE PASS in 13 min 23 s (over
  budget, QUALIFY). JVM 797/797; device app 21/21, testing 14/14 plus one two-phase,
  ui/common 9/10 and join 12/13 (a bench each, skipped without its argument), testing-ui
  1/1, imaging 11/11, editor 16/16, markup 7/7, save 11/11, clean 5/5; both restore checks
  passed. Its release APK (3,266,411 bytes) is in `.tmp/RUN/app-release-v13-gate1-a29c6b8.apk`.
- 23:36, review round 1 for v1.3 sent to Codex on packet 10 (the Reviews table), during the
  gate; 23:45, 10 findings back (triage `triage-10.md`). The reviewer probe at 23:16
  answered `ok` with header `model: gpt-6.3-astra`.
- 23:49, the stranger's pass (Opus 5.5) started on gate run 1's APK on phone3 (this build's
  own package uninstalled first, its saves cleared, the ten generated samples already in
  `Pictures/Samples`); brief `stranger-4/BRIEF.md` (v1.2's, with the four changes as items
  15 to 18). The same minute the repair batch started: T05 (1, 6; phone4), T06 (2, 3, 8, 10;
  phone), T07 (4, 5, 6; phone2); T10 (1, 9) follows T05. Rules `.tmp/RUN/v13-repair-common.md`.
  Finding 7 decided without a change: Home stays enabled during a canvas gesture, as every
  other top-bar button does; §13.1's wording corrected.
- 00:04 to 00:08, repairs checked and committed after the orchestrator's own `check-task`
  (JVM; device runs by the executors) and a look at the screenshots:
  - T06 `78bd5cc` (JVM 98/98; device 7/7): 2 (the handle placed on the visible picture;
    the reviewer's numbers gave x -100 before), 3 (a turn back to the start makes no step;
    `expected:<2> but was:<3>` before), 8 (stem and outline from the shown mark), 10 (the
    device case checks the turn while held; a planted frozen proposal failed it). One full
    device run ended "Process crashed" in `MarkupRotateTest` during its export step; four
    runs since passed; no crash line found in the phone's crash or main log afterwards
    (I-12).
  - T07 `990cd82` (JVM 98/98; device 14/15 plus the bench skip): 4 (the hint's timer in the
    view model; cleared when a cut starts; "still there after coming back 3865 ms later"
    before), 5 (the join area laid out LTR; the RTL viewport sat 126 px right before),
    6 (`TopBarFit`: at 320 dp Next was 23.6 dp wide with its label 0 px of 77 before; now
    whole). Seen: the 320 dp bar whole. It reports, outside its paths: the Back icon is not
    mirrored in RTL and English strings show bidi punctuation under forced RTL (both
    predate 1.3: limits).
  - T05 `8f9d828` (JVM 70/70; device 17/17): 1 (`EditorEvent.Home(snapshot)`; the JVM case
    with a queued collector failed "marks=[]" before), 6 (the bar measures itself; Save
    becomes a tonal icon button with its label when the labelled one does not fit; at
    320 dp the controls share the width, 45.7 dp each; "pb.editor.save is cut to 15.2 dp"
    before). Back has no such race (shown by a JVM case). Seen: 411 dp at 2.0x font,
    every control whole.
- 00:08, T10 started on 1 (the app takes Home's snapshot) and 9 (a case that presses the
  join's Home).
- 00:20, the stranger reported (32 min; report saved by the orchestrator as
  `stranger-4/REPORT.md`, its Write tool refused the file). No crash, no wrong saved file;
  items 15 to 18 held in the saved files. What broke: the turned text lags the finger by
  about 4 to 5 degrees, so a drag ending near level can miss the snap (sent to T06, 00:21,
  in this batch). Left as they are (behaviour before 1.3, or Android's): Undo deselects;
  markup opens on Arrow; the unlabelled px bubble; Remove metadata behind the share
  sheet's arrow; the samples' location as Android serves it; seam handles over content;
  the selected-picture frame inside the picture; disabled swatches while a cut waits; a
  clipped text's outline. Its main wish, a bigger join canvas, is the cost of the reserved
  strips the operator chose ("Always reserved"): for the closeout. It found the phone's
  auto-rotate setting back on mid-session without having set it; cause not known.
- 00:27, T10 M13 committed (`7a0146c`, JVM 22/22; device 21/21 and both restore checks by
  its executor): the app takes Home's snapshot before judging (a planted old wiring failed
  "Home after typing a text without Done did not ask"); `HomeThroughTheAppTest` presses the
  join's own Home (a planted missing `onHome` failed it).
- 00:29, T06's follow-up committed (`0218fb7`, JVM 100/100; device 8/8): the stranger's lag
  did not reproduce with 60 Hz moves (a -52 degree drag left -52.00); a drag shorter than
  the touch slop arrived as a tap and turned nothing (failed first: expected -46, was -52);
  now a tap that came down on the knob and lifted 2 dp or more away turns by that angle.
  Not replayed: the stranger's own sparse shell drags.
- 00:29, gate run 2 started on `0218fb7`; 00:30, the confirmation sent to Codex (Reviews
  table); T12 part 1 started (release-check for 1.3.0, README and BUILD.md drafts, the
  stills plan), reported 00:36: selftest 26/26; drafts with marked placeholders. §13.2's
  "generated pictures only" corrected to 1.2's rule (generated or public-domain, never the
  operator's), as T12 asked.
- 00:37, the confirmation back (Reviews table; `triage-11.md`); 00:39, the reserve repair
  (T06, phone4) started.
- 00:29 to 00:43, gate run 2 over `0218fb7`: GATE PASS in 13 min 28 s (over budget,
  QUALIFY). JVM 813/813; device app 21/21, testing 14/14 plus one two-phase, ui/common 9/10
  and join 14/15 (a bench each), testing-ui 1/1, imaging 11/11, editor 17/17, markup 8/8,
  save 11/11, clean 5/5; both restore checks passed. No "Process crashed" (I-12).
- 00:46, the reserve repair committed (`2c63043`, JVM 103/103; device 9/9 by its executor):
  the turn wrapped into (-180, 180] before and after the snap; the down position kept under
  Freehand's immediate start; a last fallback clamping the knob into the visible picture.
  Each failed first on `0218fb7`'s file (JVM 100/103) and a planted no-wrap failed the new
  device case (history 2 then 3). 00:46, gate run 3 started on it and the reserve's
  confirmation sent (Reviews table); 00:52 back: the three fixed, three new limits. The
  product is final at `2c63043`.
- 00:46 to 00:59, gate run 3 over `2c63043`: GATE PASS in 12 min 50 s (over budget,
  QUALIFY). JVM 816/816; device app 21/21, testing 14/14 plus one two-phase, ui/common 9/10
  and join 14/15 (a bench each), testing-ui 1/1, imaging 11/11, editor 17/17, markup 9/9,
  save 11/11, clean 5/5; both restore checks passed. Its release APK is the shipped one:
  3,282,795 bytes, SHA-256 `23de32f9...b9c5c2ad`. Phone2 to phone4 stopped; tablet and api29
  booted; T12 resumed for part 2.
- 00:59 to 01:07, the release smoke over `2c63043`: Android 10 SMOKE PASS (14 cases, dark
  mode skipped, needs API 31). Tablet: the first run failed before any case, the debug
  install refused by the 1.2.0 release build left on the tablet by 1.2's stills (I-13);
  this build's own package uninstalled, then SMOKE PASS (14 cases).

### Version 1.6 (DC-07)

Times read from the clock (`date`), 2026-12-23. A new session, started by the operator with
`/go-claude-go` and the brief in DC-07.

- 16:46, the run starts. Main session `claude-fable-5-2`, orchestrator only (the local notes:
  no Fable subagent); subagents on Opus or Sonnet, named in each line below. The tree clean at
  `1d90c7c` (1.5.0). Usage log, this session's own file: `cost.total_cost_usd` 1.80 USD, weekly
  meter 58%. The reviewer's probe (`codex exec -m gpt-6.3-astra -s read-only`) answered `ok`,
  header `model: gpt-6.3-astra`. Lessons file read: no entries. Five emulators that are not
  Photo Bench's were running (started 07:18 to 09:26 today, another run's); left alone. The
  phone is not attached.
- 16:48, four opening questions asked in one call; answered by 16:49 (DC-07 has the words).
  No idle wait to take out.
- 16:53, a prototype of the effect tiles started (a Sonnet subagent, Node only, in
  `.tmp/PROTO-blur/`), while the orchestrator read the painter, the export and the codec.
  Its report came back by 16:57; the orchestrator opened four of its sheets.
- 17:03, design 6 committed (`42f7c7a`): `architecture.md` §1, §3 to §5, §7 to §10 and §15, a
  "Version 1.6 (DC-07)" milestone in T00, T04, T05, T10, T11, T12 and T13, the new
  `plans/T15-blur.md`; `plans-check --unowned` OK (16 plans). 17:04, the summary sent and the
  approval asked.
- 17:39, the approval read. The run stood idle from 17:04 to 17:39 (35 minutes, nothing of
  the run working): taken out of the active time. Active so far: 18 minutes.
- 17:41, the approval committed (`19d999c`) and tagged `photo-bench-design-6`. T00 M16 (the
  model, the module, version 1.6.0) started: an Opus executor, alone in the tree, to stop and
  report after 120 minutes at most. The `phone` emulator booted by the orchestrator.
- 17:44, `phone2` to `phone4` booted; free storage read on all four (1.5, 4.2, 7.0 and 6.1 GB).
- 17:58, T00's report read (its work: 17:40 to about 17:58). The orchestrator ran
  `check-task T00` (CHECK PASS; JVM 94 of 94 in `core/model`, 82 of 82 script tests), read
  `CoverGeometry.kt` and the contract's KDoc diff, and committed `7e28076`. The executor's own
  runs: `gate.mjs --no-device` GATE PASS in 4 min 18 s (889 JVM tests), the `testing` module's
  device cases 15 of 15 on `phone`. One incident inside its work, closed there: its first
  planted-fault run was void (a test file did not compile) and was run again.
- 17:59, wave 2 started, four executors at once: T04 M13 (the painter; Opus; `phone3`; 180
  minutes at most), T15 (the tool, M1 to M3 on the fake painter; Opus; `phone2`; 210), T13 M18
  (icons and the palette; Sonnet; `phone4`; 60), T05 M14 (the tool row; Sonnet; `phone`; 75).
  The briefs are in `.tmp/RUN/v16/briefs/` (ignored). Active so far: 38 minutes.
- 18:02, T13 M18 reported (its work: 17:58 to 18:02). The orchestrator ran `check-task T13`
  (CHECK PASS, JVM 72 of 72), opened the debug host's still of the five icons and the nine
  colours, and committed `b57d3a1`. T15 told by message that the icons are in.
- 18:07, T05 M14 reported (17:58 to 18:07): four tools did not fit beside the picture at the
  1.3 font ("Resize" wrapped), so the row tightens where it must and scrolls only past that.
  The orchestrator ran `check-task T05 --device --on phone` (CHECK PASS, JVM 76 of 76, device
  23 of 23, 204 s), opened two stills, and committed `9e2ed7a` at 18:10. Not verified: the
  tablet. T04 and T15 still at work.
- 18:17, T04 M13 reported (17:58 to 18:17): the painter, the tiles, the export and the region
  renderer; no contract change asked for. The orchestrator ran `check-task T04 --device --on
  phone3` (CHECK PASS, JVM 62 of 62, device 15 of 15, 66 s), read `CoverPainter.kt`, and opened
  its stills (`.tmp/T04/v16/covers.png`: the screen-painted picture beside the exported PNG, the
  same area for area, a mark above the black star; `weak.png`: no word readable at the weakest
  Gaussian and frost on its page of text). Committed `adb2ad7` at 18:19. Its figures on the
  emulator, 50 MP, debug build: a drag frame with a new tile 5 to 8 ms for an area a quarter
  of the picture across, 16 to 23 ms over the whole picture; the first area on a source 40 to
  73 ms extra, once; export peak 331.9 MB against 331.7 with no area. Eight planted faults,
  each caught (the plan's table). T15 told by message to go on to M4. Active so far: 58 minutes.
- 18:30, T15 reported M1 to M4 (17:58 to 18:30): the tool, its state machine, overlay and
  controls, 21 JVM cases and 5 device cases on the real painter, each seen to fail once on a
  planted fault. The orchestrator ran `check-task T15 --device --on phone2` (CHECK PASS, JVM 21
  of 21, device 5 of 5), opened its stills (a selected square with its handle in light, a
  freehand outline on a turned picture in dark; the caution on the panel) and read its
  decision log. Committed `ef41bb7` at 18:32; `plans-check --unowned` OK. Not verified by it:
  the tablet, a 50 MP picture through its host. Its frame times on the emulator (12 MP, debug):
  a drag 34 ms median, which is what a repaint of the picture alone costs there; the first
  area after a cold start gave one frame near 450 ms and one near 150 (on the polish list).
- 18:33, T10 M17 started (the tool in the app; Opus; alone in the tree; `phone`; 150 minutes
  at most). The whole gate has not run over the four tasks together yet: it runs when T10
  reports. Active so far: 72 minutes.
- 19:16, T10 M17 reported (18:32 to 19:16): `blurTool()` in the app's tool list, the help text
  with BL-7's caution, three device cases (`V16Test`), two JVM cases, two areas added to the
  killed-process check `restore-v11`; four planted faults each caught, the one counted here
  (areas dropped when a session is read back) by the restore check and a JVM case. Its own
  run: `check-task T10 --device --on phone` CHECK PASS (JVM 29 of 29, device 27 of 27, both
  external checks), and a release build by hand (R8 needed no rule).
- 19:17 to 19:37, **gate 1** over the tree with T10's work in it (`.tmp/RUN/v16/gate-1.log`):
  **GATE FAIL**, 20 min 31 s. Passed: plans-check, deps-check and 82 script tests, 920 JVM
  tests, the builds, the API lint, the release manifest (no Android permission), both
  external checks, and every device case of 1.6 (app 27 of 27, feature/blur 5 of 5, imaging
  15 of 15, feature/editor with the four-tool row, testing 15 of 15). Failed: one case in
  `feature/gallery`, which 1.6 does not touch: `GalleryScaleTest#twoThousandFilesAtOneColumn`,
  "first thumbnail after 6217 ms (budget 6000)" on `phone2` (I-17). The gate's own QUALIFY
  lines: three benches and three stress cases skipped by design, the HEIC fixture without
  EXIF, the two restore checks on the debug build only, "over budget: 20m31s > 10m00s".
  The gallery module's device cases are being run again alone on `phone2`.
- 19:38, the orchestrator opened T10's stills (`.tmp/T10/v16/look/`: the tool in the real
  editor in portrait and landscape, a Solid bar and a frosted outline) and committed `044c6cf`.
  Two things from them: **Frosted at 50 leaves a face plainly recognisable** (sent to T04
  as M13.3, before the review round), and several layout items for the polish list (`304b8f3`).
- 19:40, three things started at once. **The stranger's pass** (an Opus subagent, in
  `stranger-6/` of the review folder, outside the repository; brief `BRIEF.md` there): the
  gate's signed release build of that tree, copied as `photo-bench-1.6.0-candidate-1.apk`
  (3,614,863 bytes, SHA-256 `14ba21cd...7d20e71`), installed on `phone4` as 1.6.0
  (versionCode 14) with ten generated pictures in `Pictures/Samples`; about 50 minutes of
  use, sessions to be left as scripts. **T04 M13.3** (the frost takes its colours from a
  softened copy; Opus; `phone3`; 60 minutes at most). **T00 M17** (a third phone emulator
  for the gate's device work, since 20 min 31 s is over A11's 20; Sonnet; no emulator; 60
  minutes at most). Active so far: 2 h 19 min.
- 19:41, T00 M17 reported (19:40 to 19:41, 115 s of work): the gate wants `phone`, `phone2`
  and `phone3`; each absent extra gets its own QUALIFY line. The orchestrator ran the scripts'
  tests (85 of 85), read the gate's changed lines, and committed `40a13de`. Not verified by
  anyone: the gate with three devices; the planned 11 minutes a queue is worked out from
  times measured on two. Left as it is: the gate still prints "over budget" against §5's 10
  minutes, not A11's 20.
- 19:45, the gallery module's device cases run again alone on `phone2`: CHECK PASS T14, JVM 35
  of 35, device 26 of 29 (this module's usual three opt-in cases not run; this run's own skip
  lines were filtered out by the orchestrator's command, so that reading rests on the plan's
  earlier "18/21 (3 opt-in cases skipped)" and on gate 1's log). **The case that failed gate
  1 passed by 51 ms:** `twoThousandFilesAtOneColumn`, first thumbnail 5,949 ms against 6,000
  (listing 5,790 ms). The orchestrator first reported 5,294 ms to the operator, which is the
  other case, `twoThousandFiles`; corrected in the next message. T14's plan has the same case
  at 4,032, 4,305, 4,424, 3,340 and 3,705 ms in 1.4's runs: it is 1.5 to 2 s slower today,
  with no file under `feature/gallery` changed since `photo-bench-v1.5.0` (`git diff
  --name-only`: none). I-17 has the two causes not yet told apart.
- 19:45, T04 M13.3 reported (19:40 to 19:45): the frost scatters a copy softened by 0.75 of
  its reach (the brief had suggested a third to a half; 0.5 still showed eye patches). Not
  committed yet: the orchestrator's own `check-task T04 --device --on phone3` is running. Its
  stills opened (`.tmp/T04/v163/frost-paint.png`, `frost-pair.png`): at 50 no eyes, a reddish
  patch where the mouth was, the text one grey patch; at 1 eyes and mouth still show as soft
  patches; Gaussian 50 beside it shows more. One drawn face and one page of text, no
  photograph. The stranger's candidate was built before this change.
- 19:47, the orchestrator's `check-task T04 --device --on phone3`: CHECK PASS, JVM 64 of 64,
  device 15 of 15, 66 s, the same three lines as the executor's. Committed `4d53bca`. The
  first try at that commit was refused by the `commit-msg` hook: the subject said "T04
  M13.3:", and the id rule takes a whole milestone number; committed as "T04 M13:". Nothing
  was lost. `architecture.md` brought up to what was built: D-47 (the frost's softened copy,
  with what was and was not seen), §5 and §15.2's frost wording, and §5's tile row, which
  still said 2,048 px where T04 M13 had built 1,024 (left stale by the orchestrator at
  `adb2ad7`). Not shown by any of this: Frosted on a photograph; whether a whole-picture
  frost drag got slower.
- 19:47, the gallery module's device cases started on `phone3` (the most free storage), to
  tell I-17's two causes apart. Active so far: 2 h 26 min.
- 19:48, `architecture.md` §5's row for a new shape's size brought up to T15's build
  (`fed0d7c`). `git diff photo-bench-design-6 -- architecture.md` then: two rows of §5, D-47,
  and the frost's lines in §15.2; no row of §7.
- 19:51, the gallery cases on `phone3` (5.0 GB free): CHECK PASS T14, device 26 of 29, the
  three not run named in this run's own output (`GalleryGridStressTest`,
  `GalleryResumeThreadTest`, `GalleryThreadRaceTest`, each "run only on request").
  `twoThousandFilesAtOneColumn`: listing 4,880 ms, first thumbnail 5,016. `twoThousandFiles`:
  3,749 and 3,896.
- 19:52, **a correction to the 19:45 entry above.** It set the one-column case against
  "4,032, 4,305, 4,424, 3,340 and 3,705 ms in 1.4's runs". Those are not that case: 4,305 /
  4,424 / 3,340 are 1.4.0's "square" runs, before the column levels existed (the case was
  added in `c9ddf66`, 2026-12-19). Its own baseline is the table in T14's plan: first
  thumbnail 3,523 / 3,706 / 3,493 ms at one column and 3,608 / 3,405 / 3,572 at the start
  level. The conclusion stood (it is slower today) but had been drawn from the wrong
  numbers; the orchestrator had also, in between, told the operator it was not confirmed.
  Which emulator the baseline was taken on was not read. The `phone3` run did not tell the
  two causes apart as intended: the PC's load also fell between the `phone2` run (an
  executor building and testing beside it) and the `phone3` run (the stranger only).
  `phone2` is being run again under that lighter load.
- 19:57, that `phone2` run read (it ended 19:56; 4.0 GB free): CHECK PASS T14, device 26 of 29.
  First thumbnail, one run a cell, budget 6,000 ms:

  | Case | `phone2`, an executor busy beside it (19:45) | `phone2`, the stranger only (19:56) | `phone3`, the stranger only (19:51) | T14's table, 2026-12-19, three runs |
  |---|---|---|---|---|
  | `twoThousandFilesAtOneColumn` | 5,949 | 5,335 | 5,016 | 3,493 to 3,706 |
  | `twoThousandFiles` (start level) | 5,294 | 4,056 | 3,896 | 3,405 to 3,608 |

  What it supports: the PC's load is the larger effect (0.6 to 1.2 s on `phone2` between its
  two runs); the two emulators differ by 0.16 to 0.32 s under one load, which is inside the
  baseline's own spread of about 0.2 s, so `phone2`'s state is not shown to matter. What it
  does not: why the one-column case is still about 1.5 s over its baseline at the lighter
  load while the start level is 0.3 to 0.5 s over. (This entry first went on "no run was made
  on a PC as quiet as the baseline's (nine emulators were booted throughout)". That count was
  never taken after 16:46 and at 22:29 it was four: see the correction at 22:32. How busy the
  PC was for these runs, against the baseline's, is not known.) Expected: the case fails the next gate,
  which runs three queues where gate 1 ran two. The budget is not raised; the next gate's
  figure goes to T14 with this table. GL-7 as agreed (§1) holds no number: the 6 s is §14.4's
  starting budget. Active so far: 2 h 36 min.
- 20:20, **the stranger's pass reported** (its own times 19:39 to 20:20; about 40 minutes of
  use; no crash). One thing broke, and it is serious: **what a Solid area hides comes out
  beside it, through a blur that overlaps the Solid.** Its other items (seven things that
  confused it, six that looked wrong or unfinished, and that the weakest Gaussian leaves a
  card number plainly readable) are not triaged yet. What it checked and found right: Solid
  interiors one colour in PNG, nothing changed outside an area, Solid above a later blur, an
  arrow above a Solid, areas following turn, flip, straighten, crop and resize, four Undos,
  four Redos and Reset pixel-identical, no metadata parts in the saved files it listed. It
  left four session scripts (`session-1.sh` to `session-4.sh` in `stranger-6/`, with its
  helpers `pb.mjs` and `img.mjs`); `session-3.sh` is the overlap.
  **What it saw of how the app was made:** no source and no design file; but, in its words,
  "My session's own background text described the project in general terms (that it is an
  Android app written in Kotlin, its version history, the choices behind this tool)". So it
  was not a stranger to the design's choices; where that text came from was not looked into.
  Left on `phone4`: about 25 saved pictures in `Pictures/Photo Bench`, a read grant on
  `Pictures/Samples`, auto-rotate off.
- 20:21 to 20:23, **the orchestrator confirmed the finding by its own run** of `session-3.sh`
  on `phone4`, on the installed candidate 1 (the release build of `044c6cf`; the frost of
  before M13.3), after reading the script whole (one serial, taps, swipes and saves; it
  prints the same patch of the original first, as its control) and opening the stranger's
  `s-leak.png`. A 65 x 70 px patch of margin beside a Solid square that covers a black stripe:
  original 4,550 of 4,550 white; saved with a Frosted area overlapping, 3,125 white, 1,165 of
  0,0,0, 175 of 40,40,40, 85 of 199,199,199; with Gaussian, 242 colours (the six most common
  greys of 188 to 203; the line was cut at 200 characters, so the count still white was not
  read); with Pixelate, 2,800 white, 925 of 71,71,71, 825 of 66,66,66. Inside the Solid,
  12,800 of 12,800 its colour. The stranger's figures, exactly. Not tested: the tree as it
  is now (the softened frost); whether anything covered can be read back from the leak.
- 20:25, **the fault is in design 6, not in an executor's work** (D-48 in `architecture.md`
  has it): D-42 makes a tile from the picture alone and D-43 put Solids on top so that no
  blur shows through one; nobody, the orchestrator first, followed the same fact outward
  past the Solid's edge, and four briefs said the order was not to be reopened. It blocks
  the release (BL-7's meaning; the tool's own line). Judged inside the design: A2f's order is
  kept, so no design change request. **T04 M13.4 started** (Opus; alone in the tree;
  `phone3`; 120 minutes at most; brief `.tmp/RUN/v16/briefs/T04-solid-leak.md`): every tile
  from a picture with the document's Solids painted in; a tile never to outlive a change to a
  Solid (the store's key today is the source, a basis and the one area: `CoverTiles.kt`); a
  Solid's edge in the reduced copy taking its colour entirely; the Solids never painted into
  the kept copy. A case for each, to fail first. First repair to this behaviour. Polish, the
  gate and the review round wait for it. Active so far: 3 h 04 min.
- 20:28, the stranger's other fourteen items triaged from its report (`4758370`, the 1.6 list
  in `plans/T11-polish.md` has each with its evidence). One goes to its owner as a change
  before the review round: **a tap on the picture away from every area, with an area
  selected, placed another shape** (it wanted to let go and got a black circle it had not
  asked for; with Freehand chosen the same tap lets go). T15 had built that on purpose from
  BL-3's wording; the orchestrator, who wrote the wording, changes the reading: that tap lets
  go, the next one places. Brief written (`.tmp/RUN/v16/briefs/T15-tapaway.md`); **not
  started**: T15's device cases compile the painter T04 is rewriting, so it runs when T04
  reports. Other plans' checks that place two areas were looked at by `grep`, not read whole:
  `checks/restore-v11.mjs` taps Done between its two (line 300); `V16Test` taps Done at two
  places and picks a kind for each shape, which needs nothing selected; whether every second
  placement there follows a Done was not established, and T15's brief has it run T10's check
  and report, not edit. Eight items to the polish list (one of them filed there as two lines); three looked at and left with a reason
  each; two are of the "Remove metadata" screen, which 1.6 does not touch (`git diff
  --name-only photo-bench-v1.5.0 HEAD -- feature/clean`: none), and are for after the release.
  The weakest Gaussian leaving a bold card number readable on the stranger's screenshot is on
  the polish list as evidence about §5's starting value; BL-5 asks for a visible change,
  which there is.
- 20:50, **T04 M13.4 reported** (its work 20:25 to 20:50): `SolidPaint.kt` paints the
  document's Solids into a copy of the reduced picture before a tile is made (whole pixels,
  every pixel an edge comes near, and 2 more outward; the kept copy never written); a tile's
  key holds every Solid of the document; the painter throws on a tile made with other Solids.
  Three new cases, each failed first. What the orchestrator checked, and what each shows:
  - *Its logs* (`.tmp/T04/v164/`). `before.log`: on the unchanged tree the new leak case
    failed on a wrong picture, not a build error, through all three paths (so the screen and
    Preview leaked as well as the file): in the PNG, pixels beside the Solid darker than its
    colour allows were 103,052 of 123,996 under Frosted, 48,062 of 218,227 under Pixelate,
    91,162 of 228,702 under Gaussian. **The three BL-7 cases of design 6 passed on that same
    leaking tree:** they tested the inside of a Solid and never the blur beside it. The
    stale-tile fault's log: built, then failed with the screen, a region and the file 95 to 255
    levels from a fresh render after a Solid was moved, resized, turned, recoloured or deleted.
  - *Its own run,* ended 20:53: `check-task T04 --device --on phone3` CHECK PASS, JVM 66 of 66,
    device 17 of 17, both new cases passing by name. Committed `7aab08e` at 20:54.
  - *Its still* (`solids-portrait.png`): beside three pale green Solids there is green
    speckle, blocks and glow, nothing dark, paint and export alike. The still cannot show by
    itself that anything dark lies under the Solids; the case's figures do.
  - *`SolidPaint.kt` read whole* for its structure; its edge arithmetic was not certified by
    reading. Seen there: the leak never needed an overlap, only a blur within reach of what a
    Solid hides; the repair covers both.
- 20:54 to 20:56, a release build of `7aab08e` made by `:app:assembleRelease` (its log holds
  no key detail) and kept as `photo-bench-1.6.0-candidate-2.apk` in `stranger-6/` (3,614,863
  bytes, SHA-256 `f10e10f7...ce25fb`). **It is the same size to the byte as candidate 1**; the
  hashes differ and so does the code inside (`classes.dex` 3,230,700 bytes against 3,225,688),
  so it is another build of the same length. Installed over candidate 1 on `phone4` without
  uninstalling ("Success"; the update time moved from 19:39 to 20:56), which needs the same
  signature.
- 20:59 to 21:01, **the stranger's `session-3.sh` run on candidate 2**, and its saved files
  measured with a script of the orchestrator's own (`orch-mix.mjs` in `stranger-6/`: for each
  pixel of a rectangle, whether it can be a mix of white and the Solid's colour). The script
  was tried first on three cases with known answers and gave each exactly: the original's
  patch (4,550 white); candidate 1's Frosted save, set aside in `cand1/` before the rerun
  (1,165 pure black); and a band of that save whose colours were already listed (white 2,693,
  mix 22, other 885, pure black 775, neutral 867). On the stranger's patch, candidate 1 against
  candidate 2: pure black 1,165 to 0; neutral greys 1,425 to 0; under Pixelate the 1,750 dark
  grey pixels are now one colour, `77,161,235`, which is 79% of the Solid's blue and 21% white;
  under Gaussian every pixel is within 12 levels of a white-blue mix; under Frosted 460 of
  4,550 are further off than that, the darkest `80,157,218`.
  **What the session can and cannot show.** It leaves every effect at strength 99, and its
  picture has black that is not under the Solid (a strip above it, y 200 to 248, 102 px from
  the patch; a wedge under its lower left corner, about 60 px wide and 60 tall, hard against
  the bottom of the margin) and, in that strip above, green and light blue (each read from the
  original's own pixels at 21:05, after the orchestrator had first written them from the
  stranger's contact sheet). At 99 all
  three effects reach that far, so a build with no leak still darkens the margin there. Over
  the whole margin beside the Solid, in seven row bands from its top to its bottom, pixels off
  a white-blue mix: Pixelate (over 3 levels) 463 / 0 / 0 / 0 / 0 / 0 / 444; Gaussian (over 6)
  3,105 / 2,719 / 1,743 / 388 / 0 / 6 / 633; Frosted (over 12) 1,106 / 880 / 660 / 320 / 50 /
  200 / 338. The deviation is at the two ends, beside the visible black, and gone in the
  middle, where only the black under the Solid is near and where candidate 1 held about 775
  pure black pixels a band. Shown: in the app, through its own save, what is under the Solid no
  longer feeds Pixelate or Gaussian there. Not shown: that the two ends hold no leak (honest
  and leaked darkening look alike there); that Frosted's small residue in the middle band is
  honest. **An error on the way:** the orchestrator first told the operator that Frosted's
  count by band was even (740 / 625 / 725 / 635), "the uncomfortable pattern". That was the
  count over 3 levels, which nearly every pixel of a soft blur exceeds; over 12 levels the same
  patch reads 235 / 135 / 65 / 25. Corrected in the next message.
- 21:04, two things started together. **T04, the leak case widened** (Opus; `phone3`; 45
  minutes at most; test files only, nothing under `imaging/src/main`; brief
  `T04-leak-coverage.md`): JPEG pages at long sides of about 900, 1,600, 2,400 and 4,000 px
  and two qualities, and strengths 1, 50 and 100. Why: the first proof's pages were PNG, the
  photographs this tool is for are JPEG, and `SolidPaint.GROW`'s own comment rests on a JPEG
  block being under 2 reduced pixels, which holds for a large photograph and not for a small
  one; and the leak case's strengths were not printed. The brief's first draft had that
  arithmetic wrong and left out the unreduced size, the likeliest to show it; caught on a
  re-read before it was sent. **T15 M5, a tap away lets go** (Opus; `phone2`, and `phone` for
  T10's check; 60 minutes at most). They share nothing but the processor: T15 compiles
  `imaging`'s main code, which T04 may not touch. Not built: an in-app control for the two ends
  (the Solid's rectangle painted into the picture file, the same blur with no Solid); the
  controlled case is the place to settle it. Active so far: 3 h 43 min.
- 21:25, **T15 M5 reported** (its clock 21:04 to 21:25): with an area selected, a tap away from
  every area lets go and places nothing. What the orchestrator checked: the product change,
  five lines in one branch of `tap()`, traced case by case against the old code (the one
  change is the one ordered; Freehand with nothing selected and a tap off the picture now
  calls the let-go where it did nothing, read as harmless and not separately tested); the
  test changes line by line (six lines added to the device case, none removed; the JVM block
  that asserted the old behaviour removed, and its one assertion that still holds, a tap off
  the picture only lets go, covered again by the new case for all six kinds; nothing
  loosened); two of its six stills; its own run, ended 21:27: `check-task T15 --device --on
  phone2` CHECK PASS, JVM 23 of 23, device 5 of 5. Committed `218474d`. **Not checked by the
  orchestrator:** T10's cases on the final code (T15 ran `check-task T10 --device --on phone`,
  CHECK PASS, on a build with the earlier wording of the hint; the gate runs them again);
  the dark theme, the tablet, large fonts (where the hint is cut after two lines and "Tap
  away to let go" is the part that goes: for the polish list).
- 21:26, **T04's widened leak case reported** (its clock 21:04 to 21:26; test files only, and
  `git status` showed nothing under `imaging/src/main`). Its figures: 162 rows in the one
  case (a PNG page at strengths 1, 50 and 100 with coloured and with white Solids; eight JPEG
  pages of 900, 1,600, 2,400 and 4,000 px at quality 92 and 50, strength 100); as built, no
  row with a pixel over the limit; with the Solids left out of the base, every row fails.
  **What it found about the mechanism, which the orchestrator's brief had backwards:** a JPEG
  up to 2,048 px is decoded whole and halved exactly, so a reduced pixel is made only of its
  own square and the growth is not needed there; the growth is needed where the decoder
  itself reduces, which the brief's four sizes reached only once (the 4,000 px page on the
  screen's path, at a half: with the growth at 0, up to 13,523 px differ from the clean page,
  none darker; with it, 2 to 4, which it did not trace). **Its own list of what was not
  verified:** a JPEG over 4,096 px, where the export and a region render also use a
  decoder-reduced base ("Most phone photos fall here"); hidden content in colour; a real
  photograph; a join of JPEGs; a JPEG stored on its side; HEIC; WebP; the phone.
  What the orchestrator checked: its logs (the final run passes; the fault run built and
  failed, with JPEG rows among the failing output, not counted to 162); **`leakAgainst` read
  whole** (`CoverPaintTest.kt`): it compares the render with a control where what is hidden
  has been replaced by the Solid's colour; a row passes when more than 5,000 px were compared,
  none is darker than the control by more than 2 levels, and, on an exact row, none differs at
  all; the third printed count ("below the colour by the page's ringing", 1 in one row) is of
  the control alone and is not part of the verdict. **A limit seen there:** the one row that
  is not exact, the decoder-reduced one, counts only pixels that are *darker*; hidden content
  lighter than the Solid (white under black, and black is the default) would brighten and
  pass. The orchestrator's own run, ended 21:30: `check-task T04 --device --on phone3` CHECK
  PASS, JVM 66 of 66, device 17 of 17, 186 s (the per-row counts quoted above are from T04's
  log; the orchestrator's filter kept the verdict lines). Committed `0c89d7f` at 21:31.
  `imaging`'s device run has gone from 66 s to 104 s to 186 s today.
- 21:31, **the Solid leak is not closed.** Closed: PNG pages at three strengths and JPEG pages
  up to 4,000 px, by a case that fails without the repair; and the gross leak in the app.
  Open: JPEGs the size of the operator's photographs (3072 x 4080 and 6144 x 8160) on the
  save and Preview paths; hidden content that is coloured or lighter than the Solid. A third
  visit to T04 is ordered (brief `T04-large-jpeg.md`): a measurement, not a pass to be
  reached, kept out of the gate, with differences reported in both directions and in each
  channel, with the growth at 0, 2 and 4, and beside the trace the file itself carries in its
  visible pixels (a JPEG's own blocks mix what is hidden into what is seen beside it, whatever
  an app does). Active so far: 4 h 10 min.
- Between 21:31 and 21:32 (no clock was read at the launch; those are the readings either side), T04's large-JPEG measurement started (Opus; alone in the tree; `phone3`; test files
  only; 60 minutes at most; the brief gives the order that matters if the time runs out,
  first a 3072 x 4080 JPEG with hidden content in a saturated colour through the export).
- 21:32 to 21:33, **candidate 3**: a release build of `6f2aa38` (nothing uncommitted; the
  product code last changed in `218474d`, `7aab08e`, `4d53bca`), kept in `stranger-6/` as
  `photo-bench-1.6.0-candidate-3.apk` (3,614,883 bytes, SHA-256 `bc8df8d4...9a53e`); its
  resources hold the new hint "Tap away to let go" and candidate 2's do not. Installed over
  candidate 2 on `phone4` (the update time moved from 20:56 to 21:33). An intermediate build,
  not the candidate for the operator: polish, and possibly the measurement, change the
  product again. (The build command also printed "main code at: 7e28076", from a path
  pattern of the orchestrator's that did not match the nested modules; that line is wrong
  and was not used.)
- 21:34 to 21:42, **the stranger's four sessions run on candidate 3** (`cand3-sessions.log` in
  `stranger-6/`; twelve saves, no error text, though what the driver prints on a missed tap
  was guessed at, not known).
  - *Session 1* (a freehand Solid): inside, 14,400 of 14,400 black; the changed pixels in the
    expected box [752,870,880,1127]; no text or Exif part.
  - *Session 2* (a Gaussian bar): placed 272 x 68 on screen; moved by (+60, +100); turned;
    back to level in the same box; snapped to 90 degrees, 68 x 272; the file's changed box
    [591,927,726,1467] is that last box by the script's own rule. Its check is where pixels
    changed, not what the blur holds.
  - *Session 3* (a Solid and an overlapping blur): its three files are pixel for pixel those
    of candidate 2 (`img.mjs diff`: 0 each), so the figures measured on candidate 2's files, saved by 21:01,
    hold for candidate 3.
  - *Session 4* (a Solid square through Rotate right, a flip, a 4:3 crop, 50%, four Undos, four
    Redos, Reset): the three history files differ from the expected ones by 0 px; after the
    crop and resize one square of 134 px. After the turn the count of exactly yellow pixels
    fell from 269 x 270 to 269 x 269, which the orchestrator first called a lost row. The edge
    pixels say otherwise: before, the square is 270 x 270 with a blended pixel on its left and
    right edges; after, the column in question is there at `250,215,52` against `253,216,53`
    and the far side has about 1% of it: the edges lie within a few hundredths of a pixel of
    an exact turn. Whether that is new was not established (no output of this session from
    candidate 1 was kept).
  **A claim corrected:** before reading them the orchestrator told the operator that session 4
  "exercises exactly" the leak repair's caching. It places a Solid alone, and a Solid has no
  tile. Of the four, only session 3 touches the repair, and it is one arrangement that does
  not change.
- 21:43 to 21:45, **a fifth session, the orchestrator's own** (`session-5.sh` in `stranger-6/`,
  `cand3-session5.log`): a blue Solid over the black block, a Gaussian circle at strength 99
  over its left edge, saved; the Solid dragged (+300, +500) on screen, which is 595 and 991 px
  in the file, beyond the blur's reach, saved; Undo, saved; Redo, saved. Why: nothing in the
  four moves a Solid beside a blur and saves, which is where a tile kept past a change to a
  Solid would show. The first design of it (only that Undo gives the first file back and Redo
  the second) was dropped as the test that matters, because a blur that ignored the Solids
  would put the same stale tile in all four files and both would still be equal; it is kept
  as a check of the history alone. The check that matters reads the file after the move, in a
  rectangle inside the circle and inside the Solid's old place ([95,330,150,430], 5,500 px):
  before the move, 5,500 of 5,500 a mix of white and the Solid's blue (the control); **after,
  0**, at a tolerance of 12 levels and again at 40; over the whole strip [90,250,190,514], 0
  of 26,400 (the 5,192 pure black there lie in the strip's corners, top and bottom, outside
  the circle, where the uncovered picture is black: read from the band counts, not from the
  circle's measured outline). What is there instead is grey with a green cast (commonest
  `143,154,143`), blue within a level of red: the green block beside the black one is
  uncovered too and within reach; the orchestrator had predicted neutral grey and forgotten
  it. Undo and Redo: 0 px each. And the first save is pixel for pixel session 3's Gaussian
  save, which reached the same arrangement after the circle had been Frosted and saved.
  **Not shown by session 5:** that its check catches a stale tile in an app that has the
  fault (none was built; T04's painter-level case was shown that with the old key planted);
  a Solid resized, turned, recoloured or deleted, and the other two effects, in the app.
  Active so far: 4 h 26 min.
- 22:19, **T04's large-JPEG measurement reported** (its clock 21:32 to 22:19; test files only,
  and `git status` showed nothing under `imaging/src/main`). A new opt-in class,
  `SolidLeakLargeJpegTest` (`--arg pb.leak=1`; skipped with a QUALIFY line otherwise), which
  measures and prints and asserts nothing, and `leakAgainst` made to count a difference of
  more than 2 levels in either direction. Its figures, 218 rows in `plans/T04-imaging.md`:
  at a growth of 2, no pixel of an area beside a Solid more than 1 level from the page with
  nothing hidden, in any channel or direction; at 3072 x 4080 and 6144 x 8160 every row
  exactly equal; **one shape short of exact, a JPEG 3072 x 4096**, which the decoder halves
  (base pixel 4 source px, a 4:2:0 colour block 16); a growth of 4 giving 0 in every row it
  ran; with the Solids left out, hidden red +93 / -157 and white under black +251; the file's
  own visible pixels, with no area, 10 to 22 levels off at 4 px from the edge.
  **It corrected the orchestrator's brief a third time on which sizes the decoder reduces:**
  a 3072 x 4080 JPEG is decoded whole (2048 / 4080 is just over a half), so the size the brief
  called the likeliest was not at risk; the tight one is a long side of exactly 4,096.
  It did not recommend for or against a larger growth.
- 22:20 to 22:26, **the orchestrator's own runs** on `phone3` (`.tmp/RUN/v16/`:
  `t04-large-own-run.log`, `t04-4096-own-run.log`), after reading the 4,096 px rows of T04's
  `table.md`, the eight changed lines of `leakAgainst` (a tightening; the margin of 2 is
  unchanged; its lighter half not yet seen to fail) and how the new class is switched on:
  - *The ordinary cases* (from 22:20:52, 189 s): CHECK PASS, JVM 66 of 66, device 17 of 18, the
    eighteenth being the opt-in class, skipped by name.
  - *The opt-in class on its default page, 3072 x 4080* (22:24:01 to 22:24:59; "decoded at
    1/1"; its "pass" means only that it ran): against the page with what is hidden painted
    out, **all 20 rows 0 px different** (red, white, black and blue hidden; the painted base,
    Gaussian 100 and Pixelate 50, the screen's paint and the export). Against a page that
    never had the patch: at most 1 level in a finished area (red and blue; 0 for white and
    black). The floor as T04 gave it (red 95 / 18 / 14 / 12 / 7 at 2, 4, 8, 16 px and beyond).
  - *The same on 3072 x 4096* (22:25:45 to 22:26:42; "decoded at 1/2"), predicted from T04's
    table beforehand and **reproduced to the pixel count**: the painted base 952 px off (red
    hidden) and 568 (blue), by at most 2 levels, none by more, out to 21 px; a Gaussian 100,
    204 px on the screen and 865 of 884,452 in the export, by 1 level in the hidden colour's
    own channel, out to 37 px; Pixelate 50, and white or black hidden, 0 (by count in the log: 14 of its 20 rows exact, 6 not, and on neither page a pixel off by more than 2). Against the page
    that never had the patch: **blue, 0 px** (so its 1 level against the painted-out page is
    that control's, two ways of halving, and not hidden blue); red, 1 level in the blue
    channel in 3,522 and 14,528 px. Whether red's 1 level against the painted-out page is
    hidden red was not settled, by T04 or here.
  Not reproduced by the orchestrator: the 6144 x 8160 rows; Frosted; a region; a page stored
  sideways; the growth at 0 or 4 (those need a changed copy). The orchestrator ran the default
  page first, which was the one where everything is 0, and the page the decision rests on
  second. Committed `f035fa9` at 22:27.
- **Decided: the growth becomes 4** (D-49 in `architecture.md`); the orchestrator told the operator so on reading the report, between the clock readings 22:20:10 and 22:20:52, and ordered it once its own runs had reproduced the figures. Between 22:27:18 and
  22:27:50 (no clock read at the launch itself), **T04 M13.5 started** (Opus; alone in the tree;
  `phone3`; main and test paths; 60 minutes at most; brief `T04-grow4.md`): the constant and
  its comment; the opt-in class made a release check that asserts, on at least 3072 x 4096,
  3072 x 4080 and 6144 x 8160, with hidden red, blue and white under black; seen to fail with
  the Solids left out, in both directions, and with the growth back at 2; the lighter half of
  `leakAgainst` seen to fail once. Not a repair after a failed one. Polish, the gate and the
  review round still wait. Active so far: 5 h 06 min.
- 22:32 (the clock read 22:32:26), **a correction that reaches back to 19:37: the count of
  emulators on this PC was measured once, at 16:46, and then carried forward for six hours as
  if it were being read.** At 22:29, taking the unit boundary's readings, the orchestrator
  counted the emulator processes: 4, all this run's (`device.mjs list` names `phone` to
  `phone4` and prints none of the five "refused: unknown AVD" lines it printed at 16:46; `adb
  devices` counts 4; free memory 24.8 GB against 18.0 at 16:47). The other run's five are
  gone. **When they went is not known:** five were attached at 16:46 and none at 22:29, and
  nothing in between was looked at (this run's logs print no device list, so their silence
  shows nothing). An attempt to date it from the ports this run's emulators hold was made and
  told to the operator ("at most two of the five were attached at 17:40") and is withdrawn:
  `scripts/emu.mjs` starts each role on a fixed port (`ROLE_PORT` in `scripts/lib/devices.mjs`),
  so the ports say nothing of what else was running.
  What rested on the count, and how each stands:
  - I-17's "Nine emulators were running on the PC at the time" (19:37): not measured; between
    four and nine. Its row is corrected.
  - The 19:57 entry's "no run was made on a PC as quiet as the baseline's (nine emulators
    were booted throughout)": not known either way; corrected there. The runs of 19:51 and
    19:56 may have been made on a PC no busier than the baseline's.
  - What was measured then still stands as measured: on `phone2` the one-column case read
    5,949 ms with one of this run's executors building and testing beside it and 5,335 with
    only the stranger at work, one run each.
  - What was said to the operator at 20:28 ("the five emulators from the other run ... load
    every timing check here"; "Closing them would probably make this case pass again") had
    no measurement behind it, and they may already have been closed. Withdrawn in the
    message to the operator that followed the 22:29 readings.
  - So the one-column case being about 1.5 s slower than the 3,493 to 3,706 ms of 2026-12-19,
    on gallery source that has not changed, is **not explained**: the account that leaned on
    other emulators is gone, and no other has been tested. It may be the emulators' own state
    after four more days of test runs, the PC, or something in what the gallery's test APK
    links that 1.5 or 1.6 changed; none of these was looked into.
  Readings at that boundary (22:29:45): `cost.total_cost_usd` 104.85 (this session with its
  subagents; 1.80 at the start), weekly meter 62% (58% at the start), API time 152 minutes.
  Free storage: `phone` 1.1 GB (81% used; it was 1.5 GB at 17:44), `phone2` 4.0, `phone4` 3.9;
  `phone` is to have this build's own packages removed before the gate (I-16).
  Active so far: 5 h 11 min.
- 22:34 to 22:35 (the command's own clock), while T04 worked on `phone3`: **`phone` cleared of
  this build's packages.** Seven packages there had this publisher's name, every one
  `com.highsierralabs.photobench...` (the app, its test package, and those of `feature/blur`,
  `feature/editor`, `feature/markup`, `feature/save` and `testing`); each uninstalled through
  `device.mjs`; none left. Free storage went from 1.1 GB to 1.4 GB (81% used to 75%), not the
  "over 1 GB" of I-16's note, whose thirteen packages had three days' data. What fills the
  rest is not this build's: `Pictures` holds 44 K, `Android/data` 108 K; the data partition is
  5.8 GB where the other emulators have 10. Nothing more was removed. Gate 1 began with about
  1.3 GB free there and every device case on `phone` passed.
  The polish brief (`.tmp/RUN/v16/briefs/T11.md`, written 19:42) rewritten for what has
  happened since: how a blur is made and kept, `SolidPaint.GROW`, the frost's softening and
  what a tap means are named as not polish's; no change may make an effect hide less; no device
  case added; where to start (phone landscape with a Bar or Oval selected and Solid chosen,
  the one of the stranger's three weakest states still open). I-17 has a lead added (the
  one-column case's listing alone is slower than the start level's in each of today's runs).
  Active so far: 5 h 14 min.
- 22:59 (the clock read 22:59:18): **T04 M13.5 committed, `ff1daa5`: the growth is 4 and the
  large-JPEG class is a release check.** T04 reported at 22:52 (its clock: 22:27 to 22:52).
  The product change is one constant and its comment (`SolidPaint.GROW` 2.0 to 4.0; read in
  the diff: nothing else under `imaging/src/main`).
  By the orchestrator's own runs on `phone3`, over T04's tree before the commit:
  - `check-task T04 --device --on phone3` (22:52:18 to 22:55:26): JVM 66/66, device 17/18
    with the opt-in class skipped by name on its QUALIFY line, CHECK PASS.
  - The release set (`--class ...SolidLeakLargeJpegTest --arg pb.leak=1`, to 22:58:35): 90
    rows against "seen", 33 lines each for 3072x4096, 3072x4080 and 6144x8160; **90 of 90
    read "0 of ... differ"**; "LEAK 0 of 90 rows differ from "seen"; took 178 s"; device 1/1;
    CHECK PASS. The six rows that differed at a growth of 2 by the orchestrator's run of
    22:20 to 22:26 (3072x4096: the painted base, red 952 px and blue 568; Gaussian 100, 204 px in
    paint and 865 in the export) read 0 of 786,432, 0 of 215,845 and 0 of 884,452.
  - `plans-check --unowned`: OK.
  From T04's logs (`.tmp/T04/v167/`, read for their verdict lines, not rerun): the new check
  fails with the growth back at 2 ("6 of 90 rows are not the page with nothing hidden"), with
  no Solid in any base (81 of 90), with `painted` painting nothing (9 of 9 base rows); the JVM
  case fails at 2; the lighter half of `leakAgainst` fails on white under a dark Solid.
  Reported by T04 and not reproduced: the sideways 3072x4096 page (0 in 36 rows), the rest of
  the 6144x8160 rows at 4, peak memory at the 50 MP export 331.9 MB as before, drag frames
  beside a Solid unchanged within their spread.
  **Left unshown, T04's inferred gap:** a join of large JPEGs. A cell its decoder reduces can
  carry a colour block up to 4 base px, and the join's two filtered draws each reach 1 px
  more, so 4 may fall short there by a level or two in a blur beside a Solid. Not measured.
  It goes to the known limits and to the list for the operator; it is not made a blocker: on
  the single page the same shortfall was 1 to 2 levels, against 10 to 22 that the file's own
  visible pixels carry.
  `architecture.md` brought up to it (D-49 "Built", §15.2 "four more outward", §15.4 names the
  release check and what it leaves unshown) and `AGENTS.md` (the growth; the gate's three
  queues). `git diff photo-bench-design-6 -- architecture.md`: 0 rows of §7, 0 BL rows.
  The drafted review request (`review-16.md`, outside the repository, not sent) now describes
  the mechanism as built. Next: polish, alone. Active so far: 5 h 38 min.
- 23:03 (the clock read 23:03:35): two agents started, both Opus.
  - **Polish (T11)**, begun between the readings 23:00:27 and 23:02:45, alone in the tree at
    `d12bfc2`, on `phone` and on `tablet` (booted by the orchestrator at 23:00, ready in 32 s;
    free memory 25.9 GB and four emulator processes before it). Floor 45 min, deadline 90.
  - **The planted-fault pass**, begun between 23:02:45 and 23:03:35, by an agent that wrote
    none of the code or the checks, **in a copy** (`git archive d12bfc2` into
    `.tmp/RUN/v16/ft/tree`, ignored), on `phone2` only, so that it does not wait for polish
    and cannot touch the tree polish works in. Eight faults, one at a time, in product code:
    a freehand area not filled; an area's turn ignored by the painter; Length ignored; every
    Solid black; `renderRegion` without the areas; the Solids painted into a tile's source at
    the unflipped place; a join's export without the areas; Undo keeping an added area. Of
    §15.4's eight, the authors planted six themselves (T04 five, T10 one: their plans); the
    first two here are the two nobody planted in the painter, and the other six are paths
    added or changed since or not broken by anyone but their author. It repairs nothing: a
    fault every case passes comes back as a finding. Why now and not after polish: it tests
    the checks, which polish may not loosen, and the copy is of the committed tree.
  Active so far: 5 h 42 min.
- 00:26 on 2026-12-24 (the clock read 00:26:35): **polish committed, seven commits `fa2a252`
  to `5157ad1`, one per owner; the planted-fault pass in; two check repairs started.**
  - **Polish (T11)** reported at 00:14 (its clock: 23:00:47 to 00:14, 73 min). What it
    changed, by its report and read by the orchestrator in the diff: the panel's rows tighter
    beside the picture in a window under 480 dp high, so that in phone landscape with a Bar
    and Solid every row through Length is in view (seen by the orchestrator on its still
    `final/bar-solid-l.png`: tools, Delete and Done, the four effects, nine colours inside the
    margins, the caution on one line, Size, Length); the colour row's margins (`ColourRow`
    takes an optional narrowest cell, 40 dp unless asked; Blur asks 36); hints for Oval and
    Bar and "Tap an area to select it"; Size shown as 1 to 100; **the weakest Gaussian from
    0.8% to 1.2% of the long side and the weakest Pixelate from 1.2% to 1.6%** (`Limits`;
    the strongest ends and Frosted unchanged; by the formula no setting hides less); the Blur
    icon an outline; the editor's first hint and the home screen name blur; button names stop
    growing at a font scale of 1.05 and 1.3 so that none is cut.
    Seen by the orchestrator on its stills of the release build: at Gaussian 3 on the page
    with a 72 px card number the covered digits are grey smudges and none can be read
    (`final/page-g1.png`; the still is at strength 3, not 1); at Gaussian 48 a smooth grey
    (`final/page-g50.png`); the first view with the new hint (`final/first-p.png`).
    The orchestrator's own run of every module it touched, on `phone3`, 00:14:57 to 00:25:51
    (`.tmp/RUN/v16/polish-own.log`): T00 JVM 94/94; T13 JVM 72/72, device 9/10 (one bench
    skipped by design) and 1/1; T04 JVM 66/66, device 17/18 (the opt-in class skipped by
    name); T15 JVM 23/23, device 5/5; T05 JVM 76/76, device 23/23; T10's
    `BlurThroughTheAppTest` JVM 29/29, device 3/3; each CHECK PASS. Not run by the
    orchestrator: T10's other 24 device cases (polish ran them, 27/27, before its last change
    to `Limits`); the whole gate.
    **A check's input was changed after it failed, and it is accepted:**
    `CoverGridTest.gaussianKeepsTheMeanAndSpreadsMoreWithStrength` took 8 px stripes; at the
    new weakest strength those are flat already (sigma 9.6 px on its 800 px picture), so
    "spreads more with strength" had nothing left to tell apart, and it now takes 20 px
    stripes. Its assertions are untouched.
    **What that failure showed, and what is done about it: nothing in the product.** The
    message was "spread 1.656 at 50, 1.034 before": at strength 50 a Gaussian over 8 px
    stripes of 20 and 220 keeps a ripple of about 1.7 levels' spread. Polish traced it to
    `CoverGrid.sample` taking two samples a cell, so that a fine regular pattern aliases into a
    slow one, up to 9.2 of 200 levels by a one-dimensional copy of the arithmetic, and infers
    it was there before polish (not run on the old build). T04's BL-7 case reads it too ("the
    stripes show through their blur": 1 off before, 3 of 8 allowed now, 11 at a trial of
    1.4%, which is why polish settled on 1.2%). Left as a known limit: the ripple is far
    wider than a stripe and carries no shape of what is covered (inferred from the arithmetic,
    not measured on a picture); it needs full-contrast stripes at an exact pitch; and the
    stills of text under Gaussian show none. On the list for the operator.
    Polish's own incidents, minor: about 4 min lost to its own lease; a scripted swipe sent
    the app Home and it stopped one check it had just started; one run void for a class name
    that does not exist. Left by it, with reasons: the picture's size changing between tools,
    the tool row at a font scale of 2.0, and Grid below the fold in phone landscape (taste);
    the long first frame (measured once on the release build: one frame in the 350 ms
    bucket; the painter is not polish's).
  - **The planted-fault pass** reported at 00:18 (its clock: 23:03:35 to 00:18:31, 75 min),
    all in its copy on `phone2`; the copy unchanged passed T04, T15 and T10 first; all 245
    `src/main` files equal to the originals by hash at the end and a last T04 run green. Six
    faults caught, **two passed every case run, and one was caught only by an accident**; the
    table is under "Planted faults". It saw no defect in the unchanged product. Its figure for
    T10's whole device run alone on `phone2`: 1,133 s, with polish and the orchestrator's
    checks loading the PC; if the gate's is near that, the 20 minutes do not hold.
  - **The gaps are closed as checks, not left as limits**, because each is a way a statement
    this release makes could be false unseen: started at 00:26, in parallel, T04 M13.6 (Opus,
    `phone3`: rows in two existing cases for a freehand outline that winds twice, and for a
    Solid beside a blur on a sideways file, a mirrored file and a flipped and turned
    document; no new case, the device run to stay within about 10 s) and T05 M14.2 (Sonnet,
    no emulator: JVM cases driving the real `EditorStateHolder` with areas through Undo, Redo
    and Reset). Each new row must fail on its fault, planted in a scratch copy only. No
    product file changes in either.
  `architecture.md` §5 brought up to the new weakest strengths; 0 agreed rows changed.
  Active so far: 7 h 05 min.
- 01:19 (the clock read 01:19:29): **the three gaps closed and committed; gate 2 failed on
  the gallery's timing case alone; candidate 4 taken from it.**
  - **T05 M14.2, `8bea1e4`** (Sonnet; reported 00:28): `AreaHistoryTest`, five JVM cases
    driving the real `EditorStateHolder` with areas through Undo, Redo and Reset. Its report
    held three Gradle runs in about 90 seconds, so the orchestrator ran the evidence again:
    with fault 8 planted in the pass's copy, `check-task T05` there read "JVM 77/81", CHECK
    FAIL (four assertion errors in `AreaHistoryTest`); restored (the copy's holder equal to the
    real one by hash); the real tree "JVM 81/81", CHECK PASS; nothing changed under
    `feature/editor/src/main`.
  - **T04 M13.6, `cfedc61`** (Opus; its clock 00:26 to 00:53): rows in two existing cases of
    `CoverPaintTest`, no new case. A freehand loop drawn round twice: as a Solid, by paint,
    region and PNG, "0 of 54952 px wound twice are not its colour"; as Gaussian 50 over
    see-through stripes, worst 3 off of 8 allowed. Beside a Solid, 36 rows: files stored with
    EXIF orientation 6, 5 and 2 and an upright file under a flip and a quarter turn, three
    effects by paint, region and PNG, all 0. By the orchestrator's own run on `phone3`
    (00:53:32 to 00:56:58): JVM 66/66, device 17/18 (the opt-in class skipped by name), CHECK
    PASS, 206 s (189 s at M13.5, 205 and 222 s in the pass's unplanted runs on `phone2`);
    the 3 Solid loop rows and the 36 turned rows are in the log.
    **From T04's report, not rerun:** the new rows fail on faults 1 (all 6 loop rows:
    "54952 of 54952 px wound twice are not its colour"), 6b (the 27 stored-orientation rows)
    and 6c (the 9 flipped-and-turned rows).
    **Rerun by the orchestrator, because T04 reworked two helpers the older rows use**
    (`beside` and `look` now work in the output's frame): the original leak (no Solid in any
    base) planted in T04's scratch copy, `CoverPaintTest` alone on `phone3`: device 3/5, CHECK
    FAIL, 198 "beside a Solid" rows non-zero (the first: "a file, Frosted, PNG: 104040 of
    123996 px darker than its colour, the worst by 223"). The copy restored, equal by hash.
    A first try at this was void: the copy had no SDK location and Gradle stopped in 2 s.
  - **Gate 2** (`.tmp/RUN/v16/gate-2.log`), over `cfedc61` with nothing uncommitted, 01:00:18
    to 01:17:30, the first with three queues and devices: **GATE FAIL, 17 min 12 s.** Passed:
    plans-check, deps-check and 85/85 script tests, 931/931 JVM, the builds, API lint, the
    release manifest (no Android permission), app 27/27, testing 15/15, ui/common 9/10,
    imaging 17/18, editor 23/23, markup 9/9, join 16/17, save 11/11, clean 8/8, blur 5/5
    (each short count is a case skipped by name on a QUALIFY line), both restore checks.
    Queues: `phone` 13 min 57 s (app, ui/common, imaging), `phone2` 11 min 42 s, `phone3`
    12 min 39 s. **Failed: `GalleryScaleTest#twoThousandFilesAtOneColumn`, "first thumbnail
    after 6311 ms (budget 6000)"**, on `phone3` this time (gate 1: 6,217 on `phone2`):
    listing 6,157 ms, seeding 45,429 ms (45,752 in gate 1; 30,395 in the plan's run of
    1.4.0), quiet re-read 4,751; the start-level case passed at 5,641 (listing 5,504). Five
    emulator processes were running, all this run's (counted at 01:00:11); `phone` began at
    1.4 GB free. I-17 stands as expected, on a second emulator.
  - **T14 started at 01:18** (Opus, `phone3`; brief `.tmp/RUN/v16/briefs/T14-gallery-timing.md`):
    the case is to judge the app's share. The app lists a folder with one query of the
    system's provider, which is nearly all of the time (6,157 of 6,311 ms), and the test's own
    seeding was 1.5 times slower in both gates. So: the app's listing against a raw query the
    test times in the same run; the first thumbnail within a short time of the listing's end;
    the absolute time printed and held only to a loose ceiling; the second open's 300 ms and
    everything else as they are; seen to fail on a slowed listing and a held-back thumbnail,
    in a scratch copy. GL-7 as agreed holds no number (§14.4's 6 s is a starting budget), so
    nothing agreed moves. No product file changes.
  - **Candidate 4** is the release APK gate 2 built from `cfedc61`
    (`.tmp/gate/b/app/outputs/apk/release/app-release.apk`, 01:01:51), copied outside the
    repository: 3,631,787 bytes, SHA-256 `c842266e...03e2e6af`, 1.6.0 (14), no Android
    permission, the same signing certificate as candidate 3 and as the released 1.5.0 (read
    with `apksigner`). (A first copy was of `app/build/...`, which was candidate 3's own file
    from 21:33; seen by its hash and removed.) Installed over candidate 3 on `phone4`; the five
    saved sessions are running on it. They tap the picture at fixed screen places and polish
    moved the picture's slot, so some of their fixed rectangles may no longer fit: to be
    read, not assumed.
  Active so far: 7 h 58 min.
- 01:31 (the clock read 01:31:16): **the saved sessions on candidate 4, and review round 1 sent.**
  - **Sessions 1 to 5 on candidate 4** (`phone4`, 01:19:21 to 01:29:09; the log is
    `cand4-sessions.log` beside the sessions, outside the repository; candidate 3's saved
    pictures were first put in a folder of their own). Polish moved the picture's slot, so
    a tap at a fixed screen place now lands about 15 to 50 file px from where it did, as
    foreseen. Held as written: session 2 (place, move by 60 and 100, turn, level, snap to 90;
    only the bar changed in the file), session 4 (the square follows a quarter turn, a flip, a
    crop and 50%; four Undos, four Redos and Reset each give a file equal to the one before,
    0 px differing), session 5 (before the move every one of 5,500 px where the Solid stood
    is a mix of white and its blue; after it none is, at the rule's tolerance; Undo and Redo
    0 px differing). **Read again with rectangles moved to where the areas now land,** by
    the orchestrator: session 1, inside the freehand area 5,000 of 5,000 px black (12,347 of
    12,350 in a wider one whose edge it crosses), no text or Exif chunk; session 3, inside
    the Solid 64,516 of 64,516 px its blue; in the white margin left of it (13,462 px, white
    in the original) **no pure black and no neutral grey in any of seven bands for Frosted,
    Gaussian or Pixelate** (candidate 1 had 1,165 pure black there). Its colours do leave the
    straight line from white to the Solid's blue: Pixelate in the top and bottom bands only
    (578 px), Gaussian and Frosted more, falling off from the top band downward (Gaussian at
    a tolerance of 8: 1,961 / 1,676 / 585 / 0 / 0 / 0 / 0). The original has black, green and
    blue patches in sight just above the Solid and others beside and below it, and the
    strength here is 99, so that is what a blur of what can be seen would give (inferred:
    the app cannot show the same picture with nothing hidden; the painter's rows and the
    release set do, and read 0).
  - **Review round 1 sent at 01:30:47** to Codex Astra, read-only, over packet 16 (`95bab54`;
    T14's uncommitted change to the gallery's test is not in it). Its header: "model:
    gpt-6.3-astra", "sandbox: read-only". The Reviews table has the row, open.
  Active so far: 8 h 10 min.
- 01:49 (the clock read 01:49:22): **review round 1 back and triaged; the one batch of
  repairs started.** Codex Astra answered at 01:44:27 (13 min 40 s; "model: gpt-6.3-astra",
  read-only, 340,735 tokens by its own count). It read source and ran nothing; its figures
  are arithmetic. 16 numbered findings, 8 marked COMMITMENT and 8 LESSER; it "would hold the
  release for the first two", both about Solids. The table is in `triage-16.md` beside the
  request; the Reviews row has the counts. In short:
  - **To confirm on a device and repair once**, each by a row or case that fails first:
    T04 M13.7 (Opus, `phone`): 1, two overlapping Solids each antialiased by itself leave
    about 6% of the picture in the pixels of their seam (read by the orchestrator in
    `CoverPainter.drawSolid`: so it is); 2, a picture resampled under a Solid's edge carries
    an average of what is hidden into the pixel or two outside it (to be measured first, on
    the reviewer's page and others, reduced, enlarged, straightened, on the screen and in a
    region; repaired only if one contained change makes it exact everywhere, else taken back
    and put before the operator with the table); 13, the tile store not trimmed after Reset.
    T15 M6 (Opus, `phone2`): 9, tapping the effect an area already has gives it the
    remembered colour; 7, the hollow of a U-shaped area keeps it selected and takes the next
    drag (read in `onSelected`: the centre counts whatever is there); 6, a freehand outline
    refused after a tight crop; 8, a freehand area under the slider's floor cannot shrink;
    10, Size slid away and back adds a step; 14, the probe keeps the last session reachable.
    6 and 8 only if contained in the tool's own files (`core/model` is not T15's).
  - **Marked COMMITMENT by the reviewer and not repaired: for the operator at the
    checkpoint**, since a limit on something agreed is theirs to accept: 3, a join's blur can
    differ after the window's size changes between two saves (its reduced copy is made
    through the window-sized preview); 4 and 5, a shape placed after an unlocked resize
    starts stretched and its rotate handle lags the finger (areas live on the picture, as
    marks do: the shipped limits already say an unlocked resize treats a mark's circle as
    paint and that the handle on a stretched picture was not checked on a device).
  - **LESSER, recorded as limits:** 11 (a cold region render of a 50 MP PNG decodes it
    whole, as the editor's own preview of such a file does), 12 (dragging a Solid rebuilds
    every graded tile: D-48's price, known), 15 (the session file grows fast when the first
    of many areas is edited many times), 16 (BL-6's device comparison draws its "screen" in
    software; `restore-v11` does not undo the areas one by one: the codec's JVM case
    `areasRoundTripBitForBit` holds a history where areas come, change and go, read just now).
  Each repair is one try: a repair that does not reach its check is taken back and
  reported. T14 is still at the gallery's case on `phone3`. Three agents are in the tree,
  on paths no two share. Active so far: 8 h 28 min.
- 02:04 (the clock read 02:03:56): **the blur tool's repairs and the gallery's case
  committed; T04 still at its three findings.**
  - **T15 M6, `9d4c399`** (Opus; its clock 01:49 to 01:56). Confirmed by a failing JVM case
    each and repaired at the first try: 9 (`setEffect` returns when the area has that effect
    already), 7 (the centre of the selected area counts only where it is on the area or
    close to its outline), 6 (a drawn outline is judged against the long side of what is in
    sight, capped at the source's), 8 (the Size slider's least is the area's own size when
    that is under the usual floor), 10 for Size (a size within 0.01% of the area's own is
    the area as it is), 14 (the probe is cleared when its session leaves). **Not confirmed,
    nothing changed:** 10 for Length and Strength (their values are rounded on the way
    back; the cases passed on the old code).
    Because it reported six repairs in seven minutes, the orchestrator saw the "before" for
    itself: a fresh copy of `6eecb8b` with the new test files over the unrepaired code (the
    one helper line that names the new field put back as T15's first version had it):
    "JVM 26/33 passed", CHECK FAIL, seven assertion errors in the new cases. On the real
    tree: JVM 33/33, device 5/5, CHECK PASS, 101 s (`.tmp/RUN/v16/m6-own.log`). The product
    diff read: `BlurInteraction.kt`, `BlurGeometry.kt`, `BlurTool.kt`; nothing outside
    `feature/blur`. Left by T15 and accepted: a tap at the centre of a small hollow outline
    still keeps it selected; the smaller least is remembered only for the area whose Size
    moved last. Not seen on a screen by anyone: the Size slider on a tiny freehand area.
  - **T14, `afdfdea`** (Opus; its clock 01:18 to 01:57): I-17's row has what the case now
    judges and the orchestrator's run (CHECK PASS, JVM 35/35, device 26/29 with three
    opt-in cases skipped by name, 299 s). It adds about 18 s to the module in the gate, by
    T14's figure. `architecture.md` §14.4's row for GL-7 says the new measure; GL-7 as
    agreed (§1) is as it was: 0 agreed rows changed.
  Active so far: 8 h 43 min.
- 02:12 (the clock read 02:12:51): **T04 M13.7 reported: findings 1 and 2 confirmed on the device, their
  one repair missed its check and was taken back; 13 repaired. A corrected repair ordered,
  the second and the last.** T04's clock: 01:49 to 02:11.
  - **Finding 1, confirmed.** On the tree as it was, rows asking that every pixel whose
    centre is inside either of two overlapping Solids hold only their colours: 33 of 36
    failed; the reviewer's pair at 513 px, "331 of 13158 px inside show the page, the worst
    127"; a turned pair at full size 491 px, worst 122. (That rule is the brief's and is
    wider than the finding: it also counts each Solid's own antialiased edge pixels, which is
    where most of those pixels and the 127 are. The seam alone was not counted apart.)
  - **Finding 2, confirmed.** Against the same page with nothing hidden, lossless pages with
    black hard against the inside of a Solid's edge: the reviewer's stripe reduced to 512 px,
    72 px differ, the worst by 28 levels, 0.5 px outside the outline; at 0.37, 2,078 px, 80
    levels, 1.26 px; enlarged to 150%, 15,880 px, 96 levels, 2.64 px; straightened at full
    size, 8,074 px, 87 levels, 1.53 px; a join, 5,671 px, 105 levels, 1.61 px; on the screen
    up to 3.18 px outside (4.63 on a join). At a scale of exactly 1 too (4,369 px, 67 levels,
    0.63 px): T04's test page was itself drawn antialiased, so its black lay a little past
    the outline; those rows were a little stricter than the finding.
  - **The attempt** (each Solid in whole pixels first, then smooth, both grown by the reach of
    the resampling): "device 3/5 passed", CHECK FAIL. It brought most rows to 1 level in a
    few dozen px and the reviewer's stripe to 0 on all eight paths, but an existing line of
    `coveredMeansCovered` then read 1 level off where 0 is allowed, and the case stopped
    before finding 1's rows ran. Taken back; the tree was left without it and without its
    rows, so no case in the tree holds either finding yet. T04's causes, inferred: a bare
    `Paint()` is antialiased from Android 12, so the "whole pixel" pass was smooth; a smooth
    pass over pixels already in the colour can move them a level, so the whole-pixel pass
    belongs last; the test page's own antialiasing.
  - **Finding 13, confirmed and repaired:** "the tile store holds 20 tiles for 20 areas and
    20 after Reset, of at most 16"; `CoverTiles.forPaint` now trims on its two early
    returns; 16 after. Its check is a row in an existing device case (the store needs
    Android bitmaps). T04's runs with that alone in the tree: JVM 66/66, device 17/18,
    CHECK PASS, 210 s; the release set 0 of 90. Not yet run by the orchestrator, and not
    committed: T04 is in those files again.
  - **Decided by the orchestrator: one corrected repair, then no more.** The first try was
    close and its misses have named causes; BL-7's own words are not met at a seam; and the
    rule of D-48 is "never". The order (sent to the same agent, which keeps what it
    learned): the whole-pixel pass not antialiased and drawn last; test pages drawn without
    antialiasing; finding 1's and finding 2's rows on lossless pages exact by paint, region
    and PNG; a join worked out or left printed and not judged; JPEG pages the decoder
    reduces printed and not judged (a lossy file's own visible pixels already carry what is
    beside them: 10 to 22 levels at 4 px with no area, M13.5); the existing cases pass
    untouched; two stills of a Solid's edge before and after; the new rows seen to fail with
    the pass taken out. If it misses again it is taken back and both findings go to the
    operator as limits with the tables: the brief's "one try" was the orchestrator's own
    caution, and this build's rule is that two failed repairs to one behaviour end the
    patching.
  Active so far: 8 h 52 min.
- 02:39 (the clock read 02:39:44): **the corrected repair reached every check, and the
  orchestrator narrowed it: its own order was wrong on one point.** T04's clock for the
  second repair: 02:13 to 02:38.
  - **What T04 reported** (its runs): with each Solid drawn smooth and then in whole pixels,
    not antialiased, last, both grown by the reach of the resampling on every path, all 59
    judged rows equal the page with nothing hidden, px for px, joins included (finding 1:
    18 of 18 failed before, worst 139, none after; finding 2, PNG: the stripe 72 px / 28
    levels before, 0 after; 150%: 10,828 / 171, 0 after; straightened: 6,187 / 152, 0
    after; a join: 4,925 / 114, 0 after). JPEG pages the decoder reduces, printed and not
    judged: 4 levels 4.46 px outside at 0.5 (107 before). Full device run CHECK PASS, 221 s;
    the release set 0 of 90; `screenRegionAndFileAgree` untouched and passing. Planted, in a
    scratch copy: without the whole-pixel pass, or without the growth, the rows fail.
  - **What T04 flagged, and the orchestrator saw on its stills** (`.tmp/T04/v170/`:
    `fit-pair.png`, `after-edge.png`): on the screen at fit a Solid is now 4 to 5 screen
    px larger than its outline on every side, with rounded corners and a stair on slanting
    edges, because the screen's preview is mip-mapped and the reach allows for that; the
    file at scale 1 does not grow at all.
  - **Why that cannot stand.** The screen would show as covered about 10 source px round
    the edge (more on a larger photograph) that the saved file leaves in sight. For a tool
    that hides things the screen must never show more hidden than the file holds. The
    orchestrator's order had said "on every path", the screen named among them: that was the
    mistake. A fringe of averaged pixels on the screen is shared with nobody; the file is
    what leaves the phone. BL-6's device case did not catch it (it compares by mean and
    95th percentile).
  - **The narrowing, ordered at once** (the same agent; not a third repair of a failed
    one: the repair passed, and this takes part of it off): both passes stay everywhere, so
    finding 1's rule holds on every path; **the growth applies only when painting for an
    export.** The screen and a region draw a Solid at its outline, as before tonight.
    Finding 2's rows are judged for the saved PNG and printed for paint and region. One new
    judged row for the direction: a Solid on the screen or in a region reaches no more than
    1 px past its outline, and the file's is never smaller than theirs. If BL-6's case
    then fails with its thresholds as they are, T04 stops and reports.
  What this leaves, to be said in the limits: on the screen and in Preview, the pixel or two
  beside a Solid on a resampled picture can hold an average that includes what is under its
  edge; in the saved file it cannot (lossless sources: exact; a JPEG's own pixels beside a
  covered thing already carry it, whatever an app does); and the file's Solid can be up to
  about two output px larger than the screen showed. Active so far: 9 h 19 min.
- 03:16 (the clock read 03:16:14): **the Solid repair committed, `3e7a2ca`; gate 3 running; the
  confirmation round sent.**
  - **T04 M13.7 as committed** (its clock for the narrowing 02:40 to 03:00, and 03:00 to
    03:07 for a limit): a Solid is drawn smooth and then in whole pixels, not antialiased,
    last, on every path (finding 1); when painting for an export (`paintDoc(..., forFile =
    true)`, from `Exporter` alone) both passes also go outward by the reach of the
    picture's resampling (finding 2, for the saved file); the screen and a region draw it at
    its outline, as before tonight; `CoverTiles.forPaint` trims on its early returns
    (finding 13). Seven files under `imaging/src/main`.
  - **By the orchestrator's own runs.** On `phone`, 03:07:23 to 03:11:32: JVM 66/66,
    device 17/18 (the opt-in class skipped by name), CHECK PASS, 249 s (another run was
    building beside it; T04's own: 230 s; 206 s before tonight). In that log: 18 seam
    rows; 44 rows "under a Solid's edge", every PNG row "0 of ... px differ"; the stripe
    reduced to 512 px: the saved PNG 0 of 262,144, the region 72 px by up to 28 levels,
    printed "(not judged: not shared)"; "how far a Solid is drawn": on the screen and in a
    region 0.00 to 0.80 px past its outline, the file up to 2.92, "0 px more covered than in
    the file" on every page. The release set to 03:14:49: "LEAK 0 of 90 rows differ from
    "seen"", CHECK PASS. **Planted by the orchestrator** on `phone2`, in a fresh copy
    with the repaired `imaging` and the export painting without the growth: JVM 66/66,
    device 4/5, CHECK FAIL, "the stripe to 512, PNG: 72 of 262144 px differ (0 inside), the
    worst by 28, up to 0.50 px outside", and the rows at 0.37, 0.5, 0.2, 1.5 and 0.6 by 0.35
    likewise. Seen on T04's stills (`.tmp/T04/v171/fit-pair.png`): at fit the Solid is in
    the same place and of the same size as before tonight, a slanting edge stepping a
    little harder.
    From T04's report, not rerun: the opt-in table (`--arg pb.edges=1`) 96 judged rows,
    CHECK PASS; with the growth back on every path the new direction row fails ("4.33 px
    past its outline ... 5844 px more covered than in the file"); with the whole-pixel pass
    out, finding 1's rows fail (13 of 18, "837 of 222841 px inside show the page").
  - **A limit set and then moved the same night, said plainly:** the new row first allowed
    a Solid on the screen 1 px past its outline, the orchestrator's round guess; the painter
    from before tonight reaches 1.04 on a join shown at 0.3 (T04's measurement), and the
    fault the row exists for reaches 4.33; it is 1.25, with those figures beside it in the
    case. No older threshold was touched.
  - **What ships as limits from finding 2:** on the screen and in Preview the pixel beside
    a Solid on a resampled picture can hold an average of what is under its edge (not
    shared); a JPEG its decoder reduces was measured at up to 4 levels, 4.5 px outside, and
    is not judged, since such a file's own pixels beside a covered thing carry it without
    any area (10 to 22 levels at 4 px, M13.5); HEIC and a real photograph were not
    measured; in a resampled file a Solid reaches up to about three output px past its
    outline where it reached under one.
  - **Gate 3** started at 03:15 over `94690cc` with nothing uncommitted (running).
  - **Review round 2 of 2, the confirmation, sent at 03:15:23** to Codex Astra over packet
    17; its header: "model: gpt-6.3-astra", "sandbox: read-only". The Reviews table has the
    row, open; round 1's row has what was fixed in which commit.
  Active so far: 9 h 55 min.
- 03:29 (the clock read 03:29:15): **the confirmation says hold; the growth is taken out; finding 2
  becomes a limit for the operator.** Codex Astra answered at 03:26:14 (10 min 51 s;
  "model: gpt-6.3-astra", read-only; 254,876 tokens by its own count; source only).
  - **What it confirmed:** 1, 6, 9, 13, 14 and 10 for Size FIXED; every export path paints
    with `forFile = true` (quality, byte target, pixel cap, join, cancel and retry, Remove
    metadata: traced, none omits it); the limits on 3, 4, 5, 11, 12, 15 and 16 honest as
    stated.
  - **What it found in the growth** (finding 2's repair, the second of two): a join gives
    every Solid its farthest cell's reach, so beside a 64 px picture enlarged 32 times the
    Solids over a 2048 px one grow about 48 px in the file, one overwriting another that the
    screen shows apart (R1); the join's reach is worked out from the nominal reduction and
    can be under the truth for an odd-sized PNG over 100 MP; the stroke that carries the
    growth follows the whole path, so an outline that retraces a segment gets a painted line
    (R3); and the orchestrator's "about three output px" was wrong in general (15 px at
    1000%). **And in finding 1's repair on the screen:** two Solids two source px apart, seen
    at a quarter, each take a whole screen pixel and the gap the file keeps disappears from
    the screen (R2): the unsafe direction again, by another road.
  - **Decided by the orchestrator, not patched a third time.** Finding 2 has had two
    repairs (the first missed and was taken back; the second was narrowed by the
    orchestrator) and the confirmation found three defects in the second, two of them
    marked COMMITMENT; one review request is left. So the growth and everything that
    carries it come out; the whole-pixel pass stays **for the saved file only**, as a plain
    fill with no stroke (finding 1, which the reviewer calls FIXED; R2 and R3 gone with
    it); the screen and a region draw a Solid exactly as before tonight; finding 13's trim
    stays; the two rows that could accept a wrong result are repaired (R5). **Finding 2 goes
    to the operator as a limit**: in a saved file that was resized, straightened or joined,
    the pixel or two just outside a Solid's edge can hold an average that includes what lies
    just under that edge (T04's table on lossless pages: up to 171 levels, 1.7 px out, at
    150%; 28 levels, half a pixel, on the reviewer's own example); a file saved at its full
    size, unturned or by quarter turns, has none. A repair that is right for joins and large
    enlargements paints the Solids into each picture before it is resampled: a design change
    for a later version. Ordered from the same T04 agent between 03:26:14 and 03:28:31.
  - **To the operator as limits, marked COMMITMENT by the reviewer:** 2 (above); 3 (a
    join's blur after its reduced copy is rebuilt at another window size); 4 and 5 (a shape
    placed after an unlocked resize; its handle); 7's remainder (a tap in the hollow of a
    narrow outline keeps it selected); 8's remainder and R4 (a freehand area drawn under the
    Size slider's floor cannot go below its first size, and loses even that after other
    edits). LESSER, recorded: 10 for Length (a sequence that still adds a step), 11, 12, 15,
    16, and R6 (the gallery case times its thumbnail from when a watcher notices the
    listing's end, so its 750 ms can be understated).
  - **The saved sessions on candidate 5** (gate 3's release build of `94690cc`, the tree
    with the growth; 3,631,787 bytes, SHA-256 `f858519e...9c639829`; `phone4`, 03:17:47 to
    03:27:45): as on candidate 4 in every check (the yellow square is 270 by 270 px where it
    was 269 by 270: the whole-pixel pass). Superseded: a candidate 6 follows the removal.
  - Gate 3 is still running over `94690cc`; its result will be recorded, and a gate over the
    tree after the removal is the one that counts.
  Active so far: 10 h 08 min.
- 04:04 (the clock read 04:04:09): **gate 3 passed; the growth is out and committed, `49dfe6d`;
  gate 4 and the reserve request are running.**
  - **Gate 3** (`.tmp/RUN/v16/gate-3.log`), over `94690cc` with nothing uncommitted,
    03:15:13 to 03:32:46: **GATE PASS, 17 min 33 s**, the first whole gate to pass on 1.6.
    941/941 JVM; every device module; both restore checks; queues 12 min 57 s, 12 min 45 s
    and 15 min 22 s (`phone3`: imaging, save, clean, gallery). The gallery case under the
    gate's load: listing 6,533 ms against 7,399 allowed (raw 5,461 and 5,416), the first
    thumbnail 76 ms after the listing; the whole time, 6,668 ms, would have failed the old
    budget. It is the tree with the growth, so it is not the release's gate.
  - **T04 M13.7, final, `49dfe6d`** (its clock 03:28 to 03:55). Against `9dc7212`, the
    commit before tonight's repair, `imaging/src/main` differs in four files (read by the
    orchestrator in the diff): `CoverPainter.drawSolid(..., forFile)` fills every Solid
    smooth and, for a file only, every Solid again not antialiased, no stroke, nothing
    grown; `AndroidImaging` and `Exporter` carry the flag, true from the export alone;
    `CoverTiles` trims. `Bitmaps.kt`, `Sources.kt` and `RegionDecode.kt` are as they were.
    **By the orchestrator's own runs** on `phone` (03:55 to 04:02:54): JVM 66/66, device
    17/18 (the opt-in class skipped by name), CHECK PASS, 248 s with another run beside it
    (T04's own: 230 s); the six judged seam rows for the saved PNG "0 of ... px inside are
    not a Solid's colour"; the same pair by paint and by region printed "(not judged)":
    331 of 13,158 px, worst 127, as before tonight; the release set "LEAK 0 of 90 rows
    differ from "seen"", CHECK PASS. **Planted by the orchestrator** on `phone2`, a fresh
    copy with the tree's `imaging` and the file's second fill removed: device 4/5, CHECK
    FAIL, "two Solids over each other by half a px, black, 2048 px, PNG: 512 of 209408 px
    inside are not a Solid's colour, the worst 16 off" (the reviewer's predicted 16) and
    four more rows up to 139 off.
    From T04's report, not rerun: the opt-in table passes; finding 2's table is back to
    the reach it had before any repair (the stripe 72 px / 28 levels / 0.50 px out; 150%:
    7,482 / 171 / 1.73; a join 2,736 / 114 / 1.37; a file at its own size 0), with fewer
    pixels than before because the second fill clears those inside the outline; the fill
    misses 0 to 35 pixels a page whose centres are within about 0.02 px of an outline.
  - **Said plainly: no check holds R2's mistake.** T04 gave the whole-pixel fill to the
    screen and the region too, in a scratch copy, and every row passed with every scale on:
    the direction row compares coverage at the file's own scale and, elsewhere, only how far
    past its outline a Solid is drawn, which a fill does not move. It is held by the comment
    in `drawSolid` and by `AGENTS.md`. A check for it would compare a zoomed-out screen
    with the file reduced to the same size, tolerance and all; not written tonight.
  - `architecture.md`: D-50 (the file's second fill; the growth built and taken out; the
    limit) and a sentence in §15.2; 0 agreed rows changed. `AGENTS.md`: the two entries
    that described the growth rewritten to what is in the tree (`c533c05`).
  - **Gate 4** started at 04:03 over `c533c05` with nothing uncommitted (running): the
    one that counts for the candidate.
  - **The reserve request, the third and last of the agreed count, sent at 04:03:20** to
    Codex Astra over packet 18; its header: "model: gpt-6.3-astra", "sandbox: read-only".
  Active so far: 10 h 43 min.
- 04:11 (the clock read 04:11:55): **the reserve request answered; the review count is used up, 3 of
  3; the product does not change from here.** Codex Astra, 04:03:20 to 04:10:15 ("model:
  gpt-6.3-astra", read-only; 148,027 tokens by its own count; source only).
  - **Confirmed:** the growth is gone from every final rendering path (the separate
    four-pixel growth in a tile's source, D-49, is as it was); finding 1 is fixed for the
    original seam, the turned and two-colour pairs, on every export path; the screen and a
    region draw a Solid as at `95bab54`; both of R5's rows are corrected.
  - **One new finding, marked COMMITMENT (BL-7), by arithmetic and not run:** two
    freehand Solids with edges 5,800 px long that cross at a very shallow angle; near the
    crossing a pixel whose centre is 0.0526 px inside both is, by Skia's edge arithmetic,
    missed by both whole-pixel fills (their boundaries land at 2009.4678 and 2009.5166 for
    a centre at 2009.5); the rim of 1/16 px that went out with the growth had covered it.
    It asks to "hold release for one focused device check".
    **Judged by the orchestrator not to block**, and named as such: there is no
    reproduction; it is not ordinary use (two outlines whose long edges cross within a
    tenth of a pixel); and what it would show is one pixel, lying within a twentieth of a
    pixel of both edges at the tip of a wedge where the page really is uncovered, holding
    about a fifth of the page. The statement is narrowed instead: in a saved file a pixel
    inside a Solid by more than a small fraction of a pixel holds only a Solid's colour.
    **The device check it asks for is being made** (T04, a row in the existing case, no
    product file): the fact goes to the operator in place of the prediction, whatever it
    is. The rim is not put back: that is a product change after the last round.
  - **Finding 2's limit was worded too narrowly by the orchestrator** ("the pixel or two
    outside"): beside a join's cell enlarged 32 times the reviewer calculates about 23% of
    a hidden column still present 8.5 px outside, and a file of unchanged size is still
    resampled when a join enlarges or reduces a cell. Corrected in `architecture.md` D-50,
    `AGENTS.md` and the release documents' brief: the fringe is about one and a half of
    the pixels the picture is drawn from, which is a pixel or two of the file when a
    picture is reduced or straightened and more, in proportion, when a picture or a join's
    cell is enlarged.
  - **Marked COMMITMENT by the reviewer and to be released as limits only if the operator
    accepts them** (each goes by name into the checkpoint's question and the closeout):
    finding 2 (the fringe beside a Solid in a resampled file); 3 (a join's blur after its
    reduced copy is rebuilt at another window size); 4 and 5 (a shape placed after an
    unlocked resize, and its handle); what is left of 7 (a tap in the hollow of a narrow
    outline); what is left of 8, with R4 (a freehand area drawn under the Size slider's
    floor); and the reserve's long-edge pixel.
  Active so far: 10 h 51 min.
- 04:19 (the clock read 04:19:39): **gate 4 passed over the product as it will be handed to the
  operator; candidate 6; its sessions hold.**
  - **Gate 4** (`.tmp/RUN/v16/gate-4.log`), over `c533c05` with nothing uncommitted (the
    product is `49dfe6d`'s; the commits since are the run's own documents), 04:03:12 to
    04:19:21: **GATE PASS, 16 min 09 s.** plans-check, deps-check and 85/85 script tests;
    941/941 JVM; the builds; API lint; the release manifest with no Android permission;
    app 27/27, testing 15/15, ui/common 9/10, testing-ui 1/1, imaging 17/18, editor 23/23,
    markup 9/9, join 16/17, save 11/11, clean 8/8, gallery 26/29, blur (each short count a
    case skipped by name on a QUALIFY line); both restore checks. Queues 13 min 52 s, 13 min
    58 s and 13 min 57 s. The gallery case: listing 7,526 ms at one column against a raw
    query of 6,833 and 5,363 (the slowest yet: under the old budget this run failed), the
    thumbnail 141 ms after the listing.
  - **Candidate 6** is that gate's release APK
    (`.tmp/gate/b/app/outputs/apk/release/app-release.apk`, 04:04:52), copied outside the
    repository: 3,631,787 bytes (the same length as candidates 4 and 5; `classes.dex`
    3,236,096 against 3,235,108 and 3,238,956), SHA-256
    `e1316b53cad07656466f767c36b04d156fff2ba0df6e936c1a29c5392ad84b70`, 1.6.0 (14), no
    Android permission, the signing certificate of the released 1.5.0 (`apksigner`).
    Installed over candidate 5 on `phone4` (an update, signatures matching).
  - **The saved sessions on candidate 6** (`phone4`, 04:08:04 to 04:18:04,
    `cand6-sessions.log`): session 2 and session 4 as written (place, move, turn, snap;
    the square through a turn, a flip, a crop and 50%; Undo, Redo and Reset each 0 px
    differing); session 5 (5,500 of 5,500 px a mix of white and the Solid's blue before the
    move, none after; Undo and Redo 0); sessions 1 and 3 read at the areas' places as for
    candidate 4 (5,000 of 5,000 px black inside the freehand area; 64,516 of 64,516 the
    Solid's blue; the margin beside it with no pure black and no neutral grey in any band,
    the same counts as on candidate 4). Against candidate 4's saved files, px for px: the
    file with a blurred bar and no Solid, 0 differ; the file after Reset, 0; every file with
    a Solid differs only inside the Solid's own box (539 px round a square of 270: its
    edge, filled in whole pixels now).
  Waiting on T04's measurement of the reserve's long-edge case; then the checkpoint.
  Active so far: 10 h 59 min.
- 04:29 (the clock read 04:29:25): **the reserve's long-edge case measured: its prediction holds.**
  T04 (its clock 04:11 to 04:25), a row in `coveredMeansCovered`, `6db7f9e`; no product
  file changed. **By the orchestrator's own run** on `phone3` (to 04:28:58; JVM 66/66,
  device 17/18 with the opt-in class skipped by name, CHECK PASS, 239 s): "two Solids along
  an edge 5,800 px long, nearly upright, PNG: 390 of 179510 px inside are not their colour,
  140 of them more than 1/32 px in, the worst 143 off, the deepest 0.0750 px in". From T04's
  report, not rerun: pixel (2009, 5590) is (71,71,71) where the model has its centre 0.0526
  px inside both areas; a pair half as long, 84 px, deepest 0.0362; the long pair turned a
  quarter (nearly level), none.
  - **What it means, in plain terms:** along a very long, nearly upright edge the
    whole-pixel fill follows the outline only to within about eight hundredths of a pixel,
    so where two Solids overlap by less than about a sixth of a pixel a thin line of the
    picture still shows between them in the file. Two Solids that overlap by a pixel or
    more, which is what a person can see and intend, are closed (the six judged rows).
  - **Still judged not to block**, now with a reproduction: it is not ordinary use (an
    overlap nobody can see or make on purpose), and BL-7's words are met wherever a pixel
    is inside a Solid by more than that fraction. It is **named, with the reviewer's mark
    and its figures, among the limits put before the operator**, not folded into a list.
    The row is judged only for a pixel deeper than a quarter of a pixel; the squares' limit
    of 1/32 px was not moved.
  - The figure "about 0.02 px" in `AGENTS.md` and D-50 is corrected to say that it
    depends on the edge (0.075 px here). **The comment on `CoverPainter.drawSolid` still
    says 0.02:** `imaging/src/main` is closed since the last round, and a comment is left
    wrong, with this note, sooner than the reviewed source is touched.
  - T12 started at 04:20 (Opus, `phone4`): the README, `docs/BUILD.md` and the stills for
    1.6, from candidate 6; no release file in this part.
  Active so far: 11 h 09 min.
- 04:51 (the clock read 04:51:59): **the checkpoint answered; DC-08 agreed; T12's first part
  committed.** The question went out after the clock reading 04:30:16
  (candidate 6 sent to the operator as a file first); the answer was in when the
  orchestrator next read the clock, 04:51:15: **idle from 04:30 to 04:51, about 20
  minutes, not counted as active** (T12 worked through it). The operator: "Accept all as
  limits (Recommended)" and "Release locally, no push" (DC-08's section has both questions
  word for word). Applied: `architecture.md` A3 names the seven limits, D-51 records the
  decision; the design is tagged `photo-bench-design-7`.
  **T12, first part, `bc108e5`** (Opus; its clock 04:20 to 04:50): the README (the blur
  tool in "What it does", "Before you rely on a blur", "What's new in 1.6"),
  `docs/BUILD.md` (what was checked and what was not for 1.6, every limit), four new stills
  and ten retaken, a new moving picture. By the orchestrator: `docs-check` "77 relative
  links in 2 documents, 29 pictures ...; all resolve", `notices --check` current,
  `plans-check --unowned` OK; the two stills opened (`blur-effects-phone.jpg`: a made-up
  card number plain and under each effect; `blur-freehand-phone.jpg`: an outline round a
  tower, then pixelated and selected): generated or public-domain pictures, nothing
  private in them. From T12's report, not rerun: its byte scan of both documents and every
  picture for this machine's and the account's names, clean. Left for its second part: the
  release file and its figures, the gate's line, the operator's word, the smoke passes, and
  the README naming all seven limits (it names three).
  Active so far: 11 h 10 min.
- 05:21 (the clock read 05:21:41): **the release file made and checked; gate 5 passed; the closeout
  written.**
  - **T12, second part, `2520be5`** (Opus, the same agent; its clock 04:53 to 05:01):
    `docs/release/photo-bench-1.6.0.apk` is candidate 6 byte for byte (by the
    orchestrator: 3,631,787 bytes, SHA-256 `e1316b53...2ad84b70`, `binary` in git's
    attributes); `tools/release-check.mjs` knows 1.6.0; the README names all seven limits;
    the documents' marked lines filled. **By the orchestrator's own run** on `phone4`:
    the release check's four PASS lines (signed with the certificate of 1.0.0; 1.6.0,
    versionCode 14; no `android.permission.*`; installed twice, started), and the tool's
    self-test "56 of 56 cases as expected". **From T12's report**, its log files' verdict
    lines seen and the runs not repeated: 1.6.0 over 1.5.0 as an update, the first install
    time kept; "SMOKE PASS on tablet (14 cases)"; "SMOKE PASS on api29 (14 cases)", one of
    them skipped by name (per-app night mode needs API 31). **A gap T12 named:** no smoke
    case uses the blur tool, so it has not run on Android 10, and on the tablet emulator
    it was only looked at, in polish. The `api29` emulator was booted by the orchestrator
    at 04:52 for this.
  - **Gate 5** (`.tmp/RUN/v16/gate-5.log`), over `2520be5` with nothing uncommitted,
    05:04:28 to 05:19:46: **GATE PASS, 15 min 18 s.** 941/941 JVM; 85/85 script tests; the
    builds; API lint; the release manifest with no Android permission; every device module
    (app 27/27, imaging 17/18, blur 5/5, gallery 26/29, the rest as in gate 4; each short
    count a case skipped by name); both restore checks. The APK that run built has a
    `classes.dex` byte for byte the release file's (SHA-256 of both `6cc8a6e3...`); the
    two APKs differ as whole files, as two signings do.
  - The release gate's row and the build cost written into `docs/BUILD.md` and the README
    (`a0f0e1b`); the governance profile's "Who commits" brought up to 1.6; the closeout
    below. A gate over the closeout commit follows, then the tag. Nothing is pushed.
  Active so far: 11 h 40 min.

## Design changes

Requests to change something under "What is agreed" in architecture.md. One row each, and
a section below the table for each.

| Id | Raised | Agreed item | What | State | Design tag after |
|---|---|---|---|---|---|
| DC-01 | 2026-12-18, by the operator | A2 (new rows ED-8, ED-9, JN-8, OUT-7, OUT-8, as A2b), A3 (circles are no longer a non-goal), A10 (a 1.1.0 release file), A11 (a review count of its own for 1.1) | Version 1.1: five additions asked for after the operator's hand check of 1.0.0 | Approved 2026-12-18, between 06:54 and 06:57 | `photo-bench-design-2` |
| DC-02 | 2026-12-18, by the operator | A2 (new rows ED-10, ED-11, JN-9, as A2c, and a note on JN-6 and JN-8: a join trim closes up when accepted, not during the drag), A10 (a 1.2.0 release file), A11 (a review count of its own for 1.2) | Version 1.2: preview, crop magnifier, cut-then-confirm on the join screen | Approved 2026-12-18, between 16:35 and 16:40 | `photo-bench-design-3` |
| DC-03 | 2026-12-18 20:36, by the run | A11 (the review count for 1.2, used up), or A2c (ED-11's detail) | The loupe's sharp detail sometimes never arrives while the finger is held still (4 of 12 device runs); the count is used up | Approved 2026-12-18, asked 20:37, answered by 20:38: one more repair and confirmation for this race (A11 amended) | (no new design tag: the count, not the design, changed) |
| DC-04 | 2026-12-18, by the operator | A2 (OUT-7 and JN-9 carry v1.3 notes; new rows ED-12, ED-13, as A2d), A10 (a 1.3.0 release file), A11 (a review count of its own for 1.3) | Version 1.3: an empty name field that stays empty, a rotate handle on text, Home, a smaller X and checkmark off the join picture | Approved 2026-12-18, between 22:39 and 22:40 | `photo-bench-design-4` |
| DC-05 | 2026-12-19, by the operator | A10 (delivery: private, nothing public, no licence file) | The repository public under the MIT License, the help screen naming its maker | Agreed and done: public since 2026-12-19, version 1.3.4 | none (no design change beyond A10) |
| DC-06 | 2026-12-19, by the operator | A1 (a seventh heading), A2e (new rows GL-1 to GL-8), A3 (the gallery's limits), A10 (a 1.4.0 release file), A11 (a review count of its own for 1.4) | Version 1.4: a read-only gallery of one folder the user chooses, through the folder picker, no permission | Approved 2026-12-19 12:51 | `photo-bench-design-5` |
| DC-07 | 2026-12-23, by the operator | A1 (an eighth heading), A2f (new rows BL-1 to BL-8), A3 (the blur tool's limits), A10 (a 1.6.0 release file, pushed after the checkpoint), A11 (a review count of its own for 1.6), A12 (the checkpoint) | Version 1.6: a blur tool in the editor: freehand or shaped areas, blurred, pixelated, frosted or covered in a solid colour | Approved 2026-12-23, asked 17:04, answered by 17:39 | `photo-bench-design-6` |
| DC-08 | 2026-12-24 04:30, by the run | A2f: BL-7 (as D-48 reads it, and its own words along one kind of edge), BL-6 and BL-8 (a join), BL-3 and BL-4 (after an unlocked resize; a hollow outline; a very small area) | Seven findings the reviewer marked as commitments not fully met are left unrepaired after the one batch of repairs and the reserve; the review count for 1.6 is used up (3 of 3). Asked: accept them as written limits of 1.6.0, or have the one that touches hiding repaired first under a new count | Agreed 04:51: "Accept all as limits (Recommended)". Applied: A3 names the seven; D-51 | `photo-bench-design-7` |

### DC-07: version 1.6, the blur tool

Raised by the operator on 2026-12-23 as the brief of a `/go-claude-go` run, word for word:

> Photo_Bench: Add a blur tool to the Edit a picture. The user should be able to either
> freehand select an area of the picture or select from a few shapes: circle, oval, square,
> bar, or star with the ablility to use a slider to make the shapes larger or smaller and a
> handle to rotate the shapes. Give the user a few blur filter options (gaussian, pixelated,
> ect. and be able to select their strength), including solid black (and a choice of solid
> colors).

Four opening questions (AskUserQuestion, one call, 16:48), the recommended option first; the
answers, word for word:

1. *Run size.* "How should the run be sized? Version 1.4 (the gallery) ran in full: a design
   you approve, then build, a stranger's-eyes pass, one Codex Astra review round plus a
   confirmation of its repairs (one more held for a blocker), no time ceiling. 1.4.2 and 1.5.0
   ran light: gate and planted faults only, no review round." Options: "Full, as 1.4
   (Recommended)" (a guess: 6 to 10 hours); "Light, as 1.4.2" (a guess: 3 to 5 hours).
   Answer: **"Full, as 1.4 (Recommended)"**.
2. *Delivery.* "How is it delivered? The repository is public, so a push publishes. Real
   fingers on a real phone (drawing a freehand outline, the rotate handle) cannot be judged on
   the emulator here." Options: "Checkpoint, then push (Recommended)" (commits of each finished
   unit locally; a signed 1.6.0 candidate APK handed over before the tag; tag and push to the
   public repository after the operator's OK); "Push at the release, as 1.4"; "Local only until
   you say". Answer: **"Checkpoint, then push (Recommended)"**. That is the operator's
   standing request, for version 1.6 only, that the orchestrator commit each finished unit; it
   ends with the 1.6.0 release. The push waits for their OK at the checkpoint.
3. *Freehand.* "What should 'freehand select an area' be?" Options: "Lasso (Recommended)"
   (draw an outline, it closes itself on lift, everything inside is blurred or covered);
   "Brush"; "Both". Answer: **"Lasso (Recommended)"**.
4. *Effects.* "Which effects should a selected area offer? Each has a strength slider except
   Solid. Solid is black by default with a row of colours to choose from." Options: "Gaussian,
   Pixelate, Solid (Recommended)"; "Add Frosted glass"; "Add Frosted and Motion". Answer:
   **"Add Frosted glass"**.

Not asked, so the cautious default holds: no use of the operator's own photos beyond the
phone suite's existing terms (A9); no new library (A5); no permission (PL-3). The mode: full
(A11), by answer 1, because the tool changes the document model, the session file and the
full-resolution export, and a cover that fails to cover in the saved file is the worst defect
this app could have.

Before the design: a prototype of the effect tiles (architecture.md §15.1; Node, in the ignored
`.tmp/PROTO-blur/`, a Sonnet subagent, about three minutes of its work). The orchestrator opened
four of its sheets: the tile approach holds; the weakest strengths it tried left text readable
and the ranges of §5 start higher; frost gets a fine grain.

**The summary put to the operator with design 6** (sent as a message, then the question):

- *What you get.* A fourth tool in the editor, Blur. Mark an area by drawing round it with a
  finger (it closes itself when you lift) or by tapping to place a circle, oval, square, bar or
  star. Give it Gaussian blur, Pixelate, Frosted glass (each with a Strength slider) or a Solid
  colour (black first, eight more). Tap an area to select it; drag to move, a Size slider, a
  rotate handle, Delete; change its effect at any time. Undo, Redo, Reset, Preview and Save all
  know about areas, and the saved file shows what the screen shows. BL-1 to BL-8 in
  architecture.md §1 are the wording.
- *Decisions made in the design that you may want a say in.* (1) Oval and Bar get a second
  slider, Length; Circle, Square and Star keep their proportions. (2) A freehand area can also
  be moved, resized and turned, but its outline cannot be reshaped: draw it again. (3) Solid
  areas are always drawn above blurred ones, and marks (text, arrows) above every area, so a
  blur made later can never bring back what a Solid hid, and a label can sit on a cover; a mark
  is not hidden by covering it. (4) The tool says in one line that a blur makes a thing hard to
  read and that only Solid is sure to hide it. (5) Strength is relative to the picture's size,
  so 50 looks the same on a screenshot and on a 50 MP photo; the weakest settings are stronger
  than the prototype's first try, which left text readable. (6) The tool row reads Crop & turn,
  Markup, Blur, Resize. (7) Areas are edited only while Blur is open.
- *Left out.* A brush, soft edges, "blur everything but this", face or text detection, motion
  blur, blurring marks, see-through Solid colours, blur on the join screen or in the gallery.
- *How it is built.* No new library and no permission. A new module, `feature/blur`. An area is
  part of the edit description (A6); its effect is worked out once on a small grid and that one
  result is drawn on the screen, in Preview and into the file, so the file cannot differ and a
  50 MP photo costs no more than a small one (D-42).
- *Tasks.* T00 (the model, the module, version 1.6.0) alone; then T04 (the painter), T13
  (icons), T05 (the tool row) and T15 (the tool) in parallel; T10 (the app); the gate; a
  stranger's pass; polish; one Codex Astra review round, one batch of repairs, one
  confirmation (one more held for a blocker); the signed candidate to you; T12 (README, stills,
  the release).
- *Checked, and not.* Checked on the emulators: every commitment by reading the saved file's
  pixels (§15.4), eight planted faults, the 50 MP picture, restore after a killed process. Not
  checkable here: a real finger and the phone's frame times (your checkpoint, A12), a real
  tablet, TalkBack, and whether a given strength hides a given text.
- *Delivery.* Commits of each finished unit, local only. A signed 1.6.0 candidate APK for your
  phone before the tag. The tag and the push to the public repository after your OK.
- *I will come back to you only if one of these has to change* (the new or changed rows of §7):
  A1 (an eighth heading: a blur tool in the editor); A2f (BL-1 to BL-8 as worded, with the three
  design additions: Length for Oval and Bar, the drawing order, the line of caution); A3 (the
  blur tool's limits above stay limits); A10 (1.6.0 signed with the same key, committed locally,
  pushed only after the checkpoint); A11 (full mode; one round, one confirmation, one reserve,
  by Codex Astra; no ceiling; the gate held under 20 minutes: it has run 15 to 19 since 1.4,
  over the 10 of §5); A12 (the checkpoint on your phone before the tag and the push).
- *A guess, not a measurement:* six to ten hours to the candidate.

Approval, 2026-12-23, asked 17:04 and answered by 17:39 (the clock read on the answer's arrival):
the question "Photo Bench 1.6 blur tool, design 6 (architecture.md section 15, BL-1 to BL-8 in
section 1, plans/T15-blur.md, commit 42f7c7a): approve it? Approving starts the build: I commit
each finished unit locally, hand you a signed 1.6.0 candidate APK to try on your phone, and tag
and push to the public repo only after your OK." with the options "Approve and build
(Recommended)", "Change something", "Stop here"; the answer: **"Approve and build
(Recommended)"**. That is the operator's standing request, for version 1.6 only, that the
orchestrator commit each finished unit; the tag and the push wait for their OK at the
checkpoint (A12), and the request ends with the 1.6.0 release.

### DC-06: version 1.4, the gallery

Raised by the operator after 1.3.4 went public, word for word:

> I think what this app needs next is its own gallery option. That's the only place left I'm
> jumping in between this and Google photos. Just above where the Edit a picture is, it should
> have Open Gallery. The first time the user opens a gallery, it should ask them for a default
> folder. They should be able to change the default later on if they want to. Would that
> require asking a permission under Android?

The orchestrator answered the question: no permission with Android's folder picker (a
persisted read grant on the chosen folder), or the photos permission, which is faster but
breaks PL-3; recommended the folder picker, read-only, with "Change folder", and a short design
first. Asked "Should I write that design using the folder picker with no permission, read-only,
with a 'Change folder' option in the gallery?", the operator answered: "Yes".

Before the design: a prototype on the phone and Android 10 emulators (architecture.md §14.1):
the picker driven, the grant kept after a forced stop, listing 2,002 files 2.3 to 3.9 s on
Android 16 and about 60 ms on Android 10, thumbnails and opening cheap. Its seeded files and
grants were removed afterwards on both emulators.

Decisions in the design that the operator may want a say in (also in the approval summary):
subfolders shown as folder tiles inside the chosen folder; newest first by the file's modified
time (not the date taken); no Share of an original from the gallery; the viewer zooms to 3x of
a screen-size picture, not to actual pixels; the listing kept in memory only.

Approval, 2026-12-19 12:51: the question "Photo Bench 1.4 gallery design (architecture.md §14,
plans/T14-gallery.md): approve it? Approving starts the build: I commit each finished unit and
push to the public repo at the 1.4.0 release, as for 1.3." with the options "Approve and build
(Recommended)", "Change something", "Stop here"; the answer: "Approve and build (Recommended)".
That is the operator's standing request, for version 1.4 only, that the orchestrator commit at
each finished unit and push at the 1.4.0 release; it ends with that release.

During the build the operator added a request, word for word: "You can work this in here or
after this build. On the resize screen, we have the options of 25% through 100%. I would also
like additional options just below that of 125% to 200%." ED-1 already allows any percentage,
so it was taken into 1.4 as implementation, not a design change (T05). On the first try they
sent a screenshot with: "The 125% to 200% should be snug against the row above it. Both rows
should fit beside the 100% box on the left." The second layout does that (T05's plan).

### DC-05: public under the MIT License

Raised by the operator after trying 1.3.3, word for word: "Works as expected. I want to take
the repo public. MIT license, add my highsierralabs information to the About Photo Bench page
in the app." Two questions (AskUserQuestion), recommended option first; the answers, word for
word:

| Question | Options offered | Answer |
|---|---|---|
| Photo Bench's About page: what should the new highsierralabs section show? | Name + repo, plain text (Recommended); Same, links tappable; highsierralabs only | "Name + repo, plain text (Recommended)" |
| Who is the copyright holder in Photo Bench's MIT LICENSE file? | Kris E. Granholm (Recommended); highsierralabs | "Kris E. Granholm (Recommended)" |

The operator's message is their approval of the change to A10 and their request to release
and push it. Before the visibility changed, the whole history was scanned (docs/BUILD.md,
"Version 1.3.4 and the public repository"): no identifier of this machine, no password value,
no test photo's name; the commit identity is the noreply address throughout.

### DC-04: version 1.3

Raised by the operator, not by the run, after they tried 1.2.0 by hand. Their message,
word for word:

> Everything works as expected. Next round of feedback: When you go to save a file if you
> blank out the file name the cursor goes all the way back to the left but the file name
> still appears in the box until you start typing. It already says below it what the file
> name will be renamed to if left empty. When the user clears it it should remain blank.
>
> I markup when selected the text should have a handle (like the circle has when
> selected) that lets the text angle be changed.
>
> At the top to the right of the reset button add a home button that goes directly to the
> home screen (asking first if you want to discard the changes).
>
> On the join page the X and checkmark are a bit big. Especially with the solid circle
> backing them. They should be a simple red X and green checkmark. They should also not
> cover the image being edited. They should appear above the image (x beside the
> checkmark) when selecting a vertical seam and to the side of the image (x above the
> checkmark) when selecting a horizontal seam.

The orchestrator put three questions (AskUserQuestion), recommended option first; the
answers, word for word:

| Question | Options offered | Answer |
|---|---|---|
| How should I run it? | Build, commit, push (Recommended); Design first, then build; Build, local commits only | "Build, commit, push (Recommended)" |
| The rotate handle on selected text: how should it turn the text? | Rotate, snapping level (Recommended); Rotate freely; Rotate and resize | "Rotate, snapping level (Recommended)" |
| Where should the space for the join's X and checkmark come from? | Always reserved (Recommended); Made during a cut | "Always reserved (Recommended)" |

The first answer is the operator's approval of the design change and their standing
request, for version 1.3 only, that the orchestrator commit at each finished unit and
push to the private remote at the release. It ends with the 1.3.0 release. The third
question's text named the sides: above for a vertical seam, at the right for a horizontal
one. Read by the orchestrator, recorded in `architecture.md` §13: "the home screen" is the
app's own; Home asks only when something is unsaved, with Back's question; "a vertical
seam" covers every vertical cut line (ends and a selected picture's left and right edges
too). "Everything works as expected" is their hand check of 1.2.0 on their phone: by hand,
nothing measured, and which of the closeout checklist's items they tried is not known.

### DC-03: the loupe detail race, with the count used up

Raised by the run at 20:36. What is agreed: A11 gives version 1.2 one round, one confirmation and one reserve, and all three are spent (the reserve on the Fill cut, which failed and is D-39). What was found after them, on the device: T05's `LoupeDetailTest` holds a crop drag still on a 6000x4000 picture of 1-pixel stripes; in 12 runs on phone2 the full-resolution copy reached the loupe within 85 ms in 8 and never (10 s) in 4. The host's requests were the same in every run. ED-11 promises that detail. No earlier gated commit is complete (gate run 1's tree had the round-1 findings open).

Ways forward, as put to the operator:

1. **One more repair and confirmation for this race (recommended).** T13 is finding the cause now; the fix, its test and T05's case run ten times go to Codex as a confirmation, then the gate and the release. About 45 to 60 minutes more; one more review request.
2. **Release as is, with the race as a limit.** ED-11 then holds as "sharp detail most of the time; if it stays coarse, move the finger a little". The tree as gated in run 3 plus the release work.
3. **Stop without a release.** Everything is committed; no 1.2.0 tag, no APK in `docs/release/`, nothing pushed.

Blocked meanwhile: the release (T12 part 2), the tag and the push. Not blocked: the search for the cause, the cost figures, the closeout draft.

The operator's answer, word for word: "One more repair round (Recommended)". A11 now gives version 1.2 one more repair and confirmation for this race only.

### DC-02: version 1.2

Raised by the operator, not by the run, after they tried 1.1.0 by hand. Their message,
word for word:

> The changes are working well. What it needs next is a preview option when you are
> editing or joining photos. Preview would bring the image full-screen and allow the the
> user to freely pinch and zoom around the image to inspect it.
>
> When cropping an image it is a bit difficult to see on my phone exactly where the edge
> of the crop is. What I think we need to add is a magnified view of the line where the
> crop is lined up at. I'm imagining the magnifying glass tracking with the user's finger
> on the screen and have it be to the upper left side of their finger and it will flip to
> the right side if they get close to the left edge of the screen. The magnifying glass
> should have the line through the center of it showing exactly where the crop is aligned
> to.
>
> In the join pictures when you drag the edge, currently the picture resizes as you drag,
> the pictures should remain their sizes but as you drag that puts a shadow over the image
> showing what is getting cut off below it. When you do drag an edge and leave it in a
> spot on the image, above it should be an X (where you can reset that cut) and a
> checkmark where you can accept the cut and then the images join together.

The orchestrator put four questions (AskUserQuestion), recommended option first; the
answers, word for word:

| Question | Options offered | Answer |
|---|---|---|
| How should I run it? | Build, commit, push (Recommended); Design first, then build; Build, local commits only | "Build, commit, push (Recommended)" |
| Once a join cut is accepted, how do you get some of it back? | Undo or Reset (Recommended); Drag back out | "Undo or Reset (Recommended)" |
| Where should the crop magnifier appear? | Editor crop and join trims (Recommended); Editor crop only | "Editor crop and join trims (Recommended)" |
| Preview: how far should zoom go? | To 4x actual pixels (Recommended); To actual pixels (100%) | "To 4x actual pixels (Recommended)" |

The first answer is the operator's approval of the design change and their standing
request, for version 1.2 only, that the orchestrator commit at each finished unit and
push to the private remote at the release. It ends with the 1.2.0 release. The first
question's text named the change to JN-6. "Reset that cut" is read as dropping the
pending cut (the X); an accepted cut comes back by Undo or Reset, as the second answer
says. What was not asked got the default written in `architecture.md` §12. The operator's
"The changes are working well" is their hand check of 1.1.0 on their phone: by hand,
nothing measured, and which of the closeout checklist's items they tried is not known.

### DC-01: version 1.1

Raised by the operator, not by the run, after they tried 1.0.0 by hand. Their message,
word for word:

> 3. Try by hand, everything works, entering text in landscape does cover up most of the
> picture (I would stick to portrait mode when adding text to a picture), I have not
> tested the trim empty space, tablet or heic yet.
>
> General feedback:
> When saving a file you should get the option to rename the file.
>
> When joining pictures you have the sliders in between the two pictures, you should also
> have sliders at the ends of the pictures (left and right sides or top and bottom
> depending on orientation).
>
> They markup section should also have a circle you can place and drag to resize.
>
> We have the undo and redo buttons I would also like a reset button which Returns the
> image to its first loaded state. Basically an undo everything button.
>
> The remove metadata tab should also have a metadata viewer option where you can view the
> actual metadata that is saved in a picture. An (i) next to the pictures file name.

The orchestrator put four questions (AskUserQuestion), recommended option first; the
answers, word for word:

| Question | Options offered | Answer |
|---|---|---|
| How should I run it? | Build, commit, push (Recommended); Build, don't commit; Design first | "Build, commit, push (Recommended)" |
| Reset button: how should it behave? | Undoable step (Recommended); Confirm, then wipe | "Undoable step (Recommended)" |
| Metadata viewer: how much should it show? | Every field, grouped (Recommended); Key fields only | "Every field, grouped (Recommended)" |
| Markup circle: what shape options? | Circle only (Recommended); Circle and oval; Circle, optional fill | "Circle, optional fill" |

The first answer is the operator's approval of the design change and their standing
request, for version 1.1 only, that the orchestrator commit at each finished unit and
push to the private remote at the release, as during 1.0. It ends with the 1.1.0 release.
Rename on save is read as the save sheet's name only: the `_clean` naming of OUT-5 is a
commitment and is not changed. What was not asked got the default written in
`architecture.md` §11.

### DC-08: seven findings marked unmet, to be released as limits or not

Raised by the run on 2026-12-24 at 04:30 (the clock read 04:30:16), with the checkpoint (A12). The review
count agreed for 1.6 (A11: one round, its confirmation, one reserve) is used up; the product
is the one in candidate 6 (`49dfe6d`; gate 4 passed over it) and does not change without
the operator's word. The reviewer (Codex CLI, `gpt-6.3-astra` by its own header, three
requests, source only) marked each of these as leaving a commitment unmet. The run judges
none of them to block a release; a limit on something agreed is the operator's to accept.

| # | Agreed row | What a user would meet | Evidence | Why not repaired |
|---|---|---|---|---|
| 1 | BL-7, as D-48 reads it (review finding 2) | In a saved file that was resized, straightened or joined, the pixels just outside a Solid's edge are an average that can include what lies just under that edge: a pixel or two when a picture is reduced or straightened, more in proportion beside an enlarged picture or an enlarged cell of a join. A single picture saved at its own size, not straightened, has none. Draw a Solid a little larger than what it must hide | Measured by T04 on lossless pages, saved PNG: 72 px by up to 28 levels, half a pixel out, on the reviewer's stripe reduced to 512 px; 7,482 px, 171 levels, 1.73 px out, at 150%; a join 2,736 px, 114 levels, 1.37 px. By the reviewer's arithmetic, 8.5 px out beside a cell enlarged 32 times. A reduced JPEG measured at 107 levels beside the edge | Two repairs were built. The second made single pictures exact and was taken out after the confirmation found three defects in it (D-50). The right repair paints the Solids into each picture before it is resampled: a design change |
| 2 | BL-7 (the reserve round's finding) | Where two Solids overlap by less than about a sixth of a pixel along a very long, nearly upright edge, a thin line of the picture can show between them in the file. Two Solids that overlap by a pixel or more are closed | Measured (T04's row, and the orchestrator's run of it): 390 of 179,510 seam px, up to 143 levels, the deepest 0.075 px inside, on a pair 5,800 px long; 84 px on one half as long; none on the pair turned level | Found by the last request the count allowed; a 1/16 px rim that covered it went out with the growth |
| 3 | BL-6, BL-8 (finding 3) | A join's blur, pixelate or frost can come out slightly different if the join's reduced copy is rebuilt at another window size (split screen, a resized window) between two saves | The reviewer's arithmetic (a grey of 128 against 166 on a made-up stripe pattern); not run | A change to how a join is flattened; late; the screen and the file agree within one session |
| 4 | BL-3 (finding 4) | A Circle, Square or Star placed after a resize with the shape unlocked starts stretched as the picture was | The reviewer's arithmetic (106 by 212 px); the shipped limits already say this of a mark's circle | Areas live on the picture, as marks do (D-03); a true repair holds an area in the output's frame |
| 5 | BL-4 (finding 5) | After such a resize the rotate handle lags the finger | The reviewer's arithmetic (about 31 degrees at a 2:1 stretch) | The same cause |
| 6 | BL-2, BL-4 (what is left of finding 7) | A tap in the hollow of a narrow U-shaped outline (under 48 dp across) leaves it selected; a drag there does draw | Read from the code by T15 and by the reviewer; the large U of the finding is repaired and tested | The small-area touch target that this would cut into is what makes a tiny area selectable |
| 7 | BL-4 (what is left of finding 8, and R4) | A freehand area drawn smaller than the Size slider's floor (2% of the long side) cannot be made smaller than it was drawn, and after other edits not smaller than the floor | T15's case for the repaired part; the remainder read from the code | The slider's floor is `Limits`', not the tool's; before the repair any touch enlarged such an area for good |

Ways forward, with what each costs:

1. **Accept all seven as written limits of 1.6.0** (recommended). They go by name into the
   README's caution and `docs/BUILD.md`. Nothing more is built; the release follows the
   operator's own try of candidate 6.
2. **Have number 1 repaired before the release** (the one that touches what a Solid hides):
   a design change (Solids painted into each picture before it is resampled), a new review
   count of two requests, new candidates. A guess, nothing measured: four to six hours more.
   The other six still ship as limits.
3. **Hold 1.6** until the operator has read the record. Nothing is tagged or pushed.

Blocked meanwhile: the release file, the tag and the push. Not blocked: T12's documents and
stills (running), written with all seven as limits and marked for change.

**Asked at 04:30 with the checkpoint, in one call of two questions; answered by 04:51** (the
clock read 04:30:16 before the question and 04:51:15 after the answer). Before it the
candidate was sent to the operator in the conversation and its path given. Word for word:

| Question | Options offered | Answer |
|---|---|---|
| "Photo Bench 1.6.0 (the Blur tool): the reviewer marked seven things as promises not fully met, and its three review requests are used up. The one that touches hiding: in a resized, straightened or joined file, the pixels just outside a Solid's edge can hold an average of what lies just under that edge (a full-size single picture has none). The other six are edge cases (a seam under a sixth of a pixel wide between two Solids; a join's blur after a window resize; shapes and the rotate handle after an unlocked resize; a tap in a narrow hollow outline; a very small freehand area). How should 1.6.0 treat them?" | Accept all as limits (Recommended); Repair the Solid fringe first; Hold 1.6 for now | "Accept all as limits (Recommended)" |
| "Photo Bench 1.6.0 candidate 6 is at [the path in the build's scratch folder] and was sent to you in this conversation; it installs over 1.5.0. After trying the Blur tool on your phone (freehand, shapes, move, Size, Length, the rotate handle, each effect, Solid colours, Undo, save and look at the file): what next? Answer this once you have tried it." | Release: tag and push; Release locally, no push; Change something first | "Release locally, no push" |

What the answers settle: the seven are limits of 1.6.0 (A3 amended; D-51); the release is
made and tagged locally and **nothing is pushed** until the operator asks. What they do not
say: what the operator tried on the phone, or whether anything was noticed; the second
question asked for an answer after a try and none of its options or notes reports one, so
the documents say the candidate was handed over and released on the operator's word, not
that a particular thing was tried.

## Reviews

One row per request to the reviewer, opened when the request is sent and filled in when
it comes back. "Model as reported" is read from the reviewing tool's own output. "Round"
is numbered against the agreed count; a stranger's-eyes pass has a row too, marked as
testing.

| Round | When | What was reviewed | Reviewer | Model as reported | Findings | Confirmed | Fixed in |
|---|---|---|---|---|---|---|---|
| Testing, not a round: the stranger's-eyes pass | 2026-12-17 22:18 to 23:04 | The signed release APK (built from `0c8499e` by the gate) on an emulator, with ten generated pictures; the tester was given what §1 promises as text and worked in a folder outside the repository | A Claude subagent (Opus) driving the emulator through adb | n/a | 9 things it called broken, 14 confusions, 8 looks, by its own count. It saw no source or design; it did see test package names in the emulator's share sheet (left by earlier test runs) | Reproduced by the orchestrator on the release build: 2 of the 9 dismissed (the straighten grid does show during a real drag; an unlocked resize is shown after Apply). 28 items went to their owners as fixes before review (the list is in the review folder), the look-and-layout items to the polish list | The "fixes before review" commits of T04 to T10 |
| 1 of 2 (defect-seeking) | 2026-12-18 01:39 to 01:50 | A packet copy of `56b0349` outside the repository: the product, its tests, the scripts and checks, the build files, `architecture.md` and `AGENTS.md`; no `docs/`, no `plans/`, no triage, no earlier findings. The two design files carry the structure notes on the operator's test photos (marker names, pixel sizes and size ranges; no EXIF value, no file name, no picture) | Codex CLI, read-only sandbox | gpt-6.3-astra (the tool's header) | 11: ten it marked as leaving a commitment unmet, one lesser. It ran no build and no device test; it built two WebP and JPEG cases in memory | All 11 confirmed by the orchestrator reading the code. Blocking by the orchestrator's call: 1 (WebP frames copied whole, a comment inside a frame survives a clean), 2 (Save puts back a text that Undo removed), 4 (an odd-sided PNG or WebP loses its last row or column when halved), 7 (Next during a trim's measuring takes the untrimmed join). Not blocking, repaired in the same batch because cheap: 5, 6, 8, 10, 11. Limits, not repaired: 3 (the size search bisects, so on a picture whose JPEG size does not rise with quality it can settle below the highest fitting quality; shown only on near-flat synthetic pictures; never over the target) and 9 (a finished save sheet is not restored after process death) | The "Review repair" commits of T00, T02, T04, T05, T06, T07, T09 and T10 (`dccf98c..89d91ad`): findings 1, 2, 4, 5, 6, 7, 8, 10 and 11 |
| 2 of 2 (confirmation) | 2026-12-18 02:18 to 02:25 | A packet copy of `89d91ad`, with the request naming each finding, what was done for it and the changed files; asked two things only: is each fixed, did a repair break something beside it. By design it saw round 1's findings and the two decisions not to repair | Codex CLI, read-only sandbox | gpt-6.3-astra (the tool's header) | Six repairs fixed (1, 4, 5, 8b, 10, 11); four partly (2, 6, 7, 8a); four regressions (one lesser); two things outside the repairs (one lesser). It ran no build and no test | Blocking, confirmed by the orchestrator reading the code: finding 2 still open on another path (type without Done, Undo, Save), and the repair made rotation drop a pending edit of an existing text (one behaviour, an incomplete repair that also broke something beside it). Blocking if it shows on the emulator: the odd-sided halving now aliases one-pixel detail. Not blocking, written down as limits: the three other "partly" verdicts (each needs a built input or two events inside one decode), regressions 3 and 4, and both outside findings | The "Reserve repair" commits of T06 and T04 (`c85e001` and the one before it) |
| 3 of 3 (the reserve's confirmation) | 2026-12-18 02:44 to 02:46 | A packet copy of `9f6504b`, with the request naming the two behaviours repaired again (the text draft; halving an odd side), what was done and the changed files; asked the same two things of those two only, and told that the rest of round 2 is recorded as limits. By design it saw rounds 1 and 2 | Codex CLI, read-only sandbox | gpt-6.3-astra (the tool's header) | Both repairs fixed; no regression found from them. Outside the repairs, two more orderings in the markup code, neither shown to be new and neither shown to happen through ordinary input, by its own statement: a Save in the one frame after a text is dragged and before the move is reported commits the old position; an Undo pressed while the size slider is still held puts back what was undone when the slider is let go | Not blocking: each needs a second action inside one frame or a second finger. Written down as limits | No change: after the last round the product does not change |
| Testing, not a round: the second stranger's-eyes pass (v1.1) | 2026-12-18 08:45 to about 09:23 | The signed 1.1.0 release APK (built by the gate from `7332e71`) on phone4, with ten generated pictures; told what the app promises, the five additions first; worked in `stranger-2/` outside the repository | A Claude subagent (Opus 5.5) driving the emulator through adb | n/a | 9 it called broken, 13 confusions, 6 looks. It saw no source or design; it saw test package names in the share sheet and the planted fixture strings | Confirmed by the orchestrator from its screenshots: the column handles and the end-handle sliver. Everything went to its owner in the fix-and-polish wave; its "hidden handles still trim" did not reproduce for T07; its empty-XMP observation led to the picker investigation (D-37) | `0629743..2d0223f` |
| v1.1 round 1 of 2 (defect-seeking) | 2026-12-18 10:01 to 10:10 | Packet 4: `git archive` of `3e91dae` (product as of `2d0223f`) without docs, plans and hooks, plus `V11.diff` since `photo-bench-v1.0.0`; request `review-4.md` (the five additions and what they may break) | Codex CLI, read-only sandbox | gpt-6.3-astra (the tool's header) | 10: six it marked COMMITMENT (HEIC coordinates reach logcat through ExifInterface's own warning; HEIC listing omits GPSDest* and refs; names the saver rewrites reported as clashes, `_clean` lost on long names; a circle handle unreachable after a crop; a visible end handle with no range; off-screen handles spend the back-gesture allowance), four lesser (an unfinished inflate reads complete; inflate work unbounded past the field cap; extended XMP joined out of order; a stale Resize line after Reset). It built nothing and ran no test | All 10 read against the code by the orchestrator and taken as real (`triage-4.md` in the review folder). Blocking: 1. All ten repaired in the one batch, because each is small | T02 `d700e12` (7, 8, 9 and D-37), T05 `6f70825` (10), T08 `ff164a8` (3), T06 `23a1959` (4), T09 `4d8a995` (1, 2, 3) and `9883c17` (D-37 for HEIC), T07 `0030389` (5, 6) |
| v1.1 round 2 of 2 (confirmation) | 2026-12-18 10:25 to 10:33 | Packet 5: `git archive` of `390238e` without docs, plans and hooks, plus `REPAIRS.diff` since `3e91dae`; request `review-5.md` names each finding, its repair and tests, and the D-37 change; asked only: fixed? broke something beside it? | Codex CLI, read-only sandbox | gpt-6.3-astra (the tool's header) | Fixed 1, 3, 5, 7, 10; partly 2, 4, 6, 8, 9; D-37 partly; four regressions; two outside the repairs (both predating 1.1). It built nothing and ran no test; it read ExifInterface 1.4.2 bytecode | Blocking, by the orchestrator's call: D-37 on HEIC (ExifInterface turns a zero denominator into 0/1, so a redacted HEIC shows zero coordinates; the test's fake used a form that never occurs), with its siblings (an ASCII "0/0" taken as hidden; HEIC XMP NULs not routed through core/meta). Everything else written down as limits (`triage-5.md`) | The reserve repair, T09 `0c33325` |
| v1.1 reserve (its confirmation) | 2026-12-18 10:51 to 10:54 | Packet 6: `git archive` of `0c33325` without docs, plans and hooks, plus `RESERVE.diff` since `390238e` (the HEIC listing and its tests only); request `review-6.md` asks the two questions of that change only, and says the rest of the confirmation is recorded as limits | Codex CLI, read-only sandbox | gpt-6.3-astra (the tool's header) | D-37 on HEIC fixed (a zeroed block hidden, a real 0/1 kept, an ASCII "0/0" kept, blanked and partly blanked XMP shown as hidden). Three new HEIC XMP regressions, from the code: a UTF-16 packet called partly hidden; CDATA text that looks like a wrapper dropped from a partly hidden packet; a crafted 16 MB packet of alternating NULs expanded to about 168 million characters while a card is prepared (out of memory not tested). A test caveat: the device case's partly-hidden assertion is weaker than the JVM one | Not blocking: each needs a crafted HEIC, and the original is never written. Written down as limits | No change: after the last round the product does not change |
| v1.2 round 1 of 2 (defect-seeking) | 2026-12-18 19:02 to 19:08 | Packet 7: `git archive` of `436574e` (product as of `631de79`) without docs, plans and hooks, plus `V12.diff` since `photo-bench-v1.1.0`; request `review-7.md` (the three additions and what they may break) | Codex CLI, `codex exec -m gpt-6.3-astra -s read-only` | gpt-6.3-astra (header of `review-7.out`) | 13: 9 COMMITMENT (JN-9 x3, ED-10 x4, ED-11 x2), 4 LESSER (region memory bound, a region lost on cancel, allocation in draw paths, loupe cases that pass without detail) | All 13 taken as real pending a failing test (`triage-7.md`) | The v1.2 repair batch |
| v1.2 round 2 of 2 (confirmation) | 2026-12-18 19:48 to 19:53 | Packet 8: `git archive` of `3a8ec88` without docs, plans and hooks, plus `REPAIRS.diff` since `436574e`; request `review-8.md` names each finding, its repair and tests, D-39 and the stranger fixes | Codex CLI, `codex exec -m gpt-6.3-astra -s read-only` | gpt-6.3-astra (header of `review-8.out`) | 7 FIXED, 6 PARTLY; 6 regressions, all marked COMMITMENT | One blocker: a Fill cut also trims the opposite edge for good (with a 1.45 px exposure); the rest kept as limits (`triage-8.md`) | The reserve repair (T07) |
| v1.2 DC-03 confirmation (the operator's added round) | 2026-12-18 20:49 to 20:52 | Packet 9: `git archive` of `b697553`, plus `DC03.diff` since `3a8ec88` (the loupe snap; test and check changes); request `review-9.md` | Codex CLI, `codex exec -m gpt-6.3-astra -s read-only` | gpt-6.3-astra (header of `review-9.out`) | FIXED for both loupes; no regression; one inferred exposure in Preview (half-pixel filtering of an upscaled picture below or at exactly 100%) | Kept as a limit: below 100% one-pixel detail cannot show anyway; at 100% a fractional placement is a little soft | None: the product is final at `b697553` |
| v1.3 round 1 of 2 (defect-seeking) | 2026-12-18 23:36 to 23:45 | Packet 10: `git archive` of `a29c6b8` without docs, plans and hooks, plus `V13.diff` since `photo-bench-v1.2.0` (131,419 bytes; scanned for home paths, the account and the machine name: none); request `review-10.md` (the four changes and what they may break) | Codex CLI, `codex exec -m gpt-6.3-astra -s read-only` | gpt-6.3-astra (header of `review-10.out`) | 10: 6 COMMITMENT (ED-13 x2, ED-12, JN-9 x2, PL-1), 4 LESSER (Home enabled during a gesture, the stem off the outline during a move, no case presses the join's Home, no case sees the turn while held). It built nothing and ran no test | 9 to repair, 1 a decision (7; `triage-10.md`) | The v1.3 repair batch |
| v1.3 round 2 of 2 (confirmation) | 2026-12-19 00:30 to 00:37 | Packet 11: `git archive` of `0218fb7` without docs, plans and hooks, plus `REPAIRS.diff` since `a29c6b8` (127,861 bytes) and its round-1 findings as `FINDINGS.md`; scanned, clean; request `review-11.md` names each repair and the stranger's short-turn fix | Codex CLI, `codex exec -m gpt-6.3-astra -s read-only` | gpt-6.3-astra (header of `review-11.out`) | 7 FIXED (1, 4, 5, 7 by decision, 8, 9, 10), 4 PARTLY (2, 3, 6, 11); one regression (a short wobble across the left knob's 180-degree line commits an invisible edit) | One blocker: 3 with the regression; 11 and, if simple, 2 ride with it in the reserve repair (T06); 6 a limit (`triage-11.md`) | The reserve repair (T06) |
| v1.3 reserve (its confirmation) | 2026-12-19 00:47 to 00:52 | Packet 12: `git archive` of `2c63043` without docs, plans and hooks, plus `RESERVE.diff` since `0218fb7` (18,694 bytes) and the confirmation's text as `CONFIRMATION.md`; scanned, clean; request `review-12.md` asks about 3 (with the regression), 11 and 2 only | Codex CLI, `codex exec -m gpt-6.3-astra -s read-only` | gpt-6.3-astra (header of `review-12.out`) | 3, 11 and 2 FIXED. Three new: the clamped fallback knob, once turned at a high zoom, stays near the text's centre at Fit, so after shrinking the text a drag on its body turns it instead of moving it (COMMITMENT ED-5 as marked; 8x zoom, a pan that hides every knob line, a turn, Fit, a smaller size); the fallback knob can sit on the centre (a 2 dp move turns 180 degrees; LESSER); the new device case assumes the phone's viewport | Not blocking, by the orchestrator's call: each needs the fallback, which needs a zoom and pan that hides all four knob lines; zooming in again or Undo gets out of it. Written down as limits | None: after the last round the product does not change; final at `2c63043` |
| Testing, not a round: the stranger's pass (v1.4) | 2026-12-19 14:18 to about 14:45 | The signed 1.4.0 release APK (built by the gate from `3634563`) on phone2, with ten generated pictures in `DCIM/StrangerTrip`; told what 1.4 adds | An Opus 5.5 subagent, as a first-time user | (Claude, testing) | 3 defects (subfolder ends a selection; the cap notice moved the presets in landscape; rotation dropped a chosen preset), 9 confusions, 4 looks | 2 of the 3 defects (the first is the design) and 4 confusions taken | `786af33`, `57bac5c`, `79bc540` |
| v1.4 round 1 of 2 (defect-seeking) | 2026-12-19 14:17 to 14:55 | Packet 13: `git archive` of `3634563` without docs and plans, plus `V14.diff` since `photo-bench-v1.3.4`; request `review-13.md` | Codex CLI, `-s read-only` | `gpt-6.3-astra` | 13 findings (6 COMMITMENT) and 5 weak checks | 11 fixed or partly, 2 recorded as limits (`triage-13.md`) | `92b5fa7`, `7a3ff28`, `79bc540` |
| v1.4 round 2 of 2 (confirmation) | 2026-12-19 15:00 to about 15:20 | Packet 14: `git archive` of `c2b2b64`, plus `REPAIRS.diff` since `3634563` and the round-1 findings as `FINDINGS.md`; request `review-14.md` | Codex CLI, `-s read-only` | `gpt-6.3-astra` | 6 FIXED, 5 PARTLY, 2 limits honest; 5 regressions (3 COMMITMENT by a rare path, 2 LESSER) | None judged to block the release: recorded as known limits in `docs/BUILD.md` | (not repaired) |
| v1.4 reserve (the blocker's confirmation) | 2026-12-19 16:40 to about 16:55 | Packet 15: `git archive` of `117ee4e`, plus `BLOCKER.diff` since `c2b2b64` (the gate crash, I-15); request `review-15.md` | Codex CLI, `-s read-only` | `gpt-6.3-astra` | FIXED; no remaining path; no regression; one LESSER in an opt-in test; the released app judged unaffected | Accepted | `18cc726` |
| Testing, not a round: the stranger's pass (v1.6) | 2026-12-23 19:40 to 20:20 | The gate's signed release build of `044c6cf` (`photo-bench-1.6.0-candidate-1.apk`, SHA-256 `14ba21cd...7d20e71`) on phone4, with ten generated pictures in `Pictures/Samples`; told what the app promises, the blur tool (BL-1 to BL-8 as text) first; worked in `stranger-6/` outside the repository; asked to leave its sessions as scripts | An Opus subagent, as a first-time user; not wholly a stranger: its session's background text described the project and "the choices behind this tool" (it read no source) | (Claude, testing) | 1 defect (what a Solid hides comes out beside it through an overlapping blur); 7 things that confused it; 6 that looked wrong or unfinished; the weakest Gaussian leaves a card number readable. Four session scripts left | The defect, by the orchestrator's own run of `session-3.sh` at 20:22 (the figures matched exactly). The other 14 not yet triaged | The defect: T04 M13.4 `7aab08e` (D-48), then the margin at 4, `ff1daa5` (D-49). The tap that placed an unasked shape: T15 M5 `218474d`. Eight items to polish, T11 (`fa2a252` to `5157ad1`); three left with reasons; two of the untouched Remove metadata screen, for after the release (this row first read "not yet built" and "open": brought up to date at the closeout) |
| v1.6 round 1 of 2 (defect-seeking) | 2026-12-24 01:30:47 to 01:44:27 | Packet 16: `git archive` of `95bab54` without docs, plans and hooks (624 files), plus `V16.diff` since `photo-bench-v1.5.0` (462,006 bytes); scanned for this machine's name, the account name, home paths, tailnet names and passwords: none (generic emulator names in one script test only); request `review-16.md` | Codex CLI, `-s read-only` | `gpt-6.3-astra` (its own header; reasoning effort xhigh) | 16 numbered: 8 marked COMMITMENT (two overlapping Solids leave the picture in their seam; a resampled picture carries what a Solid hides just outside its edge; a join's blur after a window resize; a Circle stretched, and the handle lagging, after an unlocked resize; a freehand outline refused after a tight crop; the hollow of a U-shaped area taking a drag; a small freehand area that cannot shrink), 8 LESSER (two of them gaps in the checks). It read source only and ran nothing | Not yet on a device. Triage (`triage-16.md`, 01:45 to 01:50): 9 to confirm by a failing check and repair once (1, 2, 6, 7, 8, 9, 10, 13, 14); 3 marked COMMITMENT to put before the operator as limits (3, 4, 5); 4 LESSER recorded as limits (11, 12, 15, 16) | T15 M6 `9d4c399` (6, 7, 8, 9, 14, and 10 for Size; 10 for Length and Strength not confirmed); T04 M13.7 `3e7a2ca` (1, 13, and 2 for the saved file) |
| v1.6 round 2 of 2 (confirmation) | 2026-12-24 03:15:23 to 03:26:14 | Packet 17: `git archive` of `94690cc` without docs, plans and hooks (627 files), plus `REPAIRS.diff` since `95bab54` (76,584 bytes, 16 files) and round 1's report as `FINDINGS.md`; scanned for this machine's name, the account name, home paths, tailnet names and passwords: none; request `review-17.md` names each repair, its test and each stated limit, and asks whether any path saves a file without the growth | Codex CLI, `-s read-only` | `gpt-6.3-astra` (its own header; reasoning effort xhigh) | "I would hold the release." Of round 1's sixteen: FIXED 1, 6, 9, 13, 14 and 10 for Size; PARTLY 2, 7, 8; NOT FIXED and honest as limits 3, 4, 5, 11, 12, 15, 16. In the repairs: a join's reach under the truth (COMMITMENT); R1, every Solid in a join grown by its farthest cell's reach, about 48 px beside a small picture (COMMITMENT); R2, the whole-pixel pass closing a real gap on the screen (COMMITMENT); R3, the growth's stroke painting a retraced outline (COMMITMENT); R4, a small area's least forgotten (COMMITMENT); R5 and R6, three checks that can accept a wrong result (LESSER). Every export path paints for a file: none omits it. Source only; nothing run | Not on a device. Triage (`triage-17.md`): the growth is taken out, not patched a third time (it removes the join findings, R1 and R3); R2 and R5 to repair; finding 2, 7's and 8's remainders and R4 to the operator as limits; R6 a verification limit | T04 M13.7 `49dfe6d` (the growth out, which removes the join findings, R1 and R3; the whole-pixel fill in a file only, R2; the two rows, R5) |
| v1.6 reserve (the confirmation of what was done about round 2), 3 of 3 | 2026-12-24 04:03:20 to 04:10:15 | Packet 18: `git archive` of `c533c05` without docs, plans and hooks (627 files), plus `RESERVE.diff` since `94690cc` (32,499 bytes, 6 files, all under `imaging`) and round 2's report as `CONFIRMATION.md`; scanned as before: none; request `review-18.md` asks whether the growth is wholly gone, whether finding 1 holds in the saved file on every export path, for regressions from this change only, and whether the limit stated for finding 2 is honest | Codex CLI, `-s read-only` | `gpt-6.3-astra` (its own header; reasoning effort xhigh) | "I would hold release for one focused device check." The growth: gone from every final rendering path. Finding 1: fixed for the original seam, the turned and two-colour variants and every export path, subject to the rasterizer's rounding; the screen and a region as at `95bab54`; both R5 rows corrected. **New, marked COMMITMENT (BL-7), a calculation:** two freehand Solids whose long edges (5,800 px) cross at a very shallow angle; a pixel whose centre is 0.0526 px inside both is missed by both whole-pixel fills, which the removed 1/16 px rim had covered. Finding 2's limit: honest in mechanism and figures, too narrow as worded ("a pixel or two"): about 8.5 px outside beside a join's cell enlarged 32 times; an unchanged output size does not exclude resampling. Source only; nothing run | Judged by the orchestrator not to block (the Clock, 04:11): no reproduction, not ordinary use, a pixel within a twentieth of a pixel of both edges at the tip of a real gap. Being measured on a device by T04 as a row, no product change. The wording of finding 2's limit corrected in the documents | The count is used up: the product does not change. Marked unmet, released as limits if the operator accepts them: listed in the Clock entry and at the checkpoint |

## Planted faults

The orchestrator's pass before the review round: one fault for each of twelve output
paths, planted by an agent (Opus) that wrote none of the code or the checks, in a copy of
commit `52a5835` outside the repository; the unchanged copy passed everything first (438
JVM tests, 48 device cases, the external check). 2026-12-17, 22:32 to 23:33. The table is
kept here, in the run's own record, because the checks belong to five plans.

| # | Commitment and path | Fault | What happened | Leaves unshown |
|---|---|---|---|---|
| 1 | ED-7, ED-2: the exported crop | Export painted in the turned frame | Caught by 8 device cases in imaging, editor, markup and app | |
| 2 | ED-7, ED-5: marks in the file | Mark matrix composed in the wrong order | Caught by 4 markup device cases and the app's | A fault that moved marks only in the export would be quieter; the screen-against-file cases would still read it |
| 3 | ED-1: sharpness of a large reduction | One halving fewer | **Every case passed** (at exactly 8x the last step averages exactly) | Closed by reductions that are not a power of two (T04, "Planted-fault gaps") |
| 4 | OUT-3: never over the target | Fit tested in whole KiB | Caught by 3 JVM cases; the device cases passed | The device cases' targets are not within a KiB of the limit |
| 5 | OUT-1: saved into `Pictures/Photo Bench/` | The folder constant changed | **Every case passed** (each compared with the constant under test) | Closed by comparing with the literal text (T04) |
| 6 | OUT-4: every file stripped | Stripper keeps the comment segment | Caught by 5 JVM cases in core/meta; device cases passed | No device case sends a commented JPEG through the real stripper; accepted |
| 7 | OUT-5: the clean copy | A sideways picture cleaned as an export (orientation lost) | Caught by the clean flow's device case | It reads the strip's own summary, not the copy's EXIF |
| 8 | JN-3: a join cell in its rectangle | Cells mapped to the whole slot, not the letterbox | **Every case passed** (one-colour cards) | Closed by a card with distinct corners in a letterboxed cell (T04) |
| 9 | JN-6, JN-7: trim from the right edge | Left and right swapped | Caught by 2 JVM and 2 device cases | |
| 10 | IN-4: a sideways picture opens upright | Orientation 6 given 8's matrix | Caught by 2 JVM cases and the open device case | |
| 11 | PL-4: undo history after a kill | Only the last undo step kept | **Every case passed** (one undo step in each) | Closed by a JVM round trip of a longer history and two edits in `checks/restore.mjs` (T10) |
| 12 | OUT-6, IN-3: the share's grant | ClipData repeats the first URI | Caught by one device case of the contract code; the clean flow's case passed | The clean flow's case counts ClipData items only |

Earlier, T10's executor planted a pass-through stripper in the app's wiring and every case
passed (nothing upstream writes metadata on these devices): closed by a JVM case that
names the binding. Each executor also saw every one of its device cases fail once on a
fault of its own (their plans' Progress sections list them).

### Version 1.6 (DC-07)

The pass for the blur tool's paths: an agent (Opus) that wrote none of the code or the
checks, in a copy of commit `d12bfc2` inside the ignored scratch folder, on `phone2`;
2026-12-23 23:03 to 2026-12-24 00:18. The unchanged copy passed T04 (JVM 66/66, device
17/18 with the opt-in class skipped), T15 (23/23, 5/5) and T10 (29/29, 27/27, both external
checks) first. Each fault alone; T04's and T15's checks run for each of 1 to 7; for 7 and 8
the app's `BlurThroughTheAppTest` only (3 cases), and `restore-v11` for 8. Of §15.4's eight,
the authors had planted six themselves before this (T04 five, T10 one: their plans).

| # | Commitment and path | Fault | What happened | Leaves unshown |
|---|---|---|---|---|
| 1 | BL-2, BL-7: a freehand area | The painter fills a freehand outline by the even-odd rule | **Every case passed** (no painted outline overlaps itself; on a simple loop both rules agree) | Being closed: a twice-wound outline in `coveredMeansCovered` (T04 M13.6) |
| 2 | BL-4: a turned shape | The painter ignores an area's angle | Caught by 2 imaging and 2 blur device cases | |
| 3 | BL-3: Length | An oval and a bar painted with equal sides | Caught by 4 imaging and 2 blur device cases | |
| 4 | BL-5: a Solid's colour | Every Solid painted black | Caught by 2 imaging cases and 1 blur case | |
| 5 | BL-6, ED-7: Preview and the loupe | `renderRegion` leaves the areas out | Caught by 3 imaging cases; the blur tool's cases passed | No case of the tool or the app reads a Preview region with an area |
| 6 | BL-7 on a flipped or turned picture | The Solids painted into a tile's source through the document's flip and turns | Caught by one imaging case, **by accident** (a tile kept from another document of the same case). The same mistake with the wrong map in the store's key (6c), and one where the map ignores a file's stored orientation (6b): **every case of `CoverPaintTest` passed** (the rows beside a Solid use upright, unedited pictures) | Being closed: rows for a sideways file, a mirrored file and a flipped and turned document (T04 M13.6). No leak was measured under 6, 6b or 6c: the product has no such path as it stands |
| 7 | BL-1, BL-7 on a join | A join's export leaves the areas out | Caught by 2 imaging cases; the app's three cases passed (its join case places an area and never saves it) | The app's other 24 cases were not run on it; `restore-v11` saves a join with areas but compares before with after only |
| 8 | ED-6, BL-4: Undo with areas | In the editor's holder, the step Undo returns to keeps an added area | **Every case run passed** (no app case undoes an added area; the tool's Undo cases use a stand-in host) | Being closed: JVM cases driving the real `EditorStateHolder` (T05 M14.2). Not run on it: the app's other 24 cases, T04, T15 |

## Decisions made for the operator

Calls that did not touch what was agreed but that the operator might still have wanted a
say in. One line each, with where the reasoning is.

| Date | Decision | Where it is recorded |
|---|---|---|
| 2026-12-17 | No opening question was asked: the brief settles them | Kickoff, above |
| 2026-12-17 | Join layouts for 5, 7 and 8 pictures, which no listed layout fits exactly: grids with an empty slot (background colour), or a short last row scaled up in tight mode | `architecture.md` D-17 |
| 2026-12-17 | Straightening never replaces a crop made by hand: it is kept while it fits, else shrunk about its centre | `architecture.md` D-18 |
| 2026-12-17 | The approved exception "a cleaned copy of a picture stored sideways keeps its orientation field" is read as any orientation other than upright (upside-down and mirrored too) | `architecture.md` D-19 |
| 2026-12-17 | Marks behave as paint on the picture: a later flip mirrors text, an unlocked resize stretches marks | `architecture.md` D-25 |
| 2026-12-17 | Tap-to-swap is tap a cell, Swap, tap another, because a plain tap selects a cell for its crop | `architecture.md` D-26 |
| 2026-12-17 | Android backup is switched off for the app, so session files and preferences never reach a cloud backup | `architecture.md` D-22 |
| 2026-12-17 | The foundation task was cut in two (T13 takes the shared UI) to shorten the serial start | `architecture.md` D-20 |
| 2026-12-17 | PF-3 is judged on non-debuggable builds; the target itself did not move | `architecture.md` D-29, D-30 |
| 2026-12-17 | Mark sizes are units of the picture (whole numbers, 1/400 of its long side): a stroke drawn zoomed in looks thicker on screen than one drawn at fit | `architecture.md` D-31 |
| 2026-12-17 | A join with empty slots starts in tight mode; a picture the Photo Picker delivers without a name is saved as `Photo_<date>_<time>`; the size limit is not remembered between pictures | `architecture.md` D-32 |
| 2026-12-17 | The file name is kept on clean copies and edits (OUT-5 asks for it), and camera file names carry the date and time of the picture: the app now says so, and it is a known limit | `plans/T09-clean.md`, fixes before review |
| 2026-12-18 | Two review findings are kept as limits and not repaired: the size search can settle below the highest fitting quality on a picture whose JPEG size does not rise with quality (never over the target; shown only on near-flat synthetic pictures), and a finished save sheet is not restored after process death (the editor and the saved file are) | `architecture.md` D-34 |
| 2026-12-18 | The resize arithmetic now fills the rounded output size exactly, and a quarter turn after an unlocked resize turns the resized picture instead of squeezing it | `architecture.md` D-33 |
| 2026-12-18 | Three matters of taste left as they are after polish, for the operator to change if wanted: the home screen's actions sit at the bottom in portrait; a join of nine shows a handle on every seam (about 24); the top bar keeps its full height in phone landscape | `plans/T11-polish.md`, "Left" |
| 2026-12-18 | Version 1.1's stranger findings were repaired and polished by each module's own owner in one parallel wave, instead of a T11 milestone, because every item had a clear owner | Clock, "Version 1.1" |
| 2026-12-18 | "Reset crop" sets earlier text upright, an exception to D-25 for the reset only | `architecture.md` D-36 |
| 2026-12-18 | The metadata viewer says that Android hides a picture's location (and blanks some XMP) instead of showing zeros. The app does not ask for ACCESS_MEDIA_LOCATION, which would add a runtime permission against PL-3 | `architecture.md` D-37 |
| 2026-12-18 | The release was not held for one missed target: straightening a 50 MP photo on the phone ran at a median of 10 ms a frame against the design's 8.3 ms, in both final runs. The target was not moved; the phone suite's FAIL line for that case is reported as printed | `architecture.md` D-35; "Closeout" below |
| 2026-12-18 (v1.2) | The Preview shows the document as it is shown at that moment, a proposal included (only text being typed can be one), and commits nothing | `plans/T05-editor.md` M10 |
| 2026-12-18 (v1.2) | On the join screen the title reads "N pictures" (spoken "Join N pictures") so that Preview fits in the top bar; the pending handle sits on its cut line | `plans/T07-join-screen.md` M10 |
| 2026-12-18 (v1.2) | In a Fill grid a cut keeps its line and shows nothing hidden, at the price of fixing the window's far edge as a trim and losing part of the picture across the other axis; kept instead of the reviewed behaviour, where hidden content came into view. Exact Fill cuts (cell shapes that do not follow trims) are offered as the next step | `architecture.md` D-39 |
| 2026-12-18 (v1.2) | In Crop & turn the picture sits further in from the screen's sides (the system gesture strip plus 12 dp), so its crop edges are out of the Back gesture's reach; about 35 px less picture a side on a phone in portrait | `plans/T05-editor.md` M11 |
| 2026-12-18 (v1.2) | The loupe's one-off first-draw frames (up to 400 ms when Crop & turn first opens, 150 to 265 ms on a first drag or lift) are left as a limit after two repairs; measured on the emulator only | `architecture.md` D-38 |
| 2026-12-18 (v1.3) | Home asks only when something is unsaved, with Back's question, and ends the whole flow (an editor opened from a join too); "the home screen" read as the app's own | `architecture.md` §13.1; `plans/T10-integration.md` M12 |
| 2026-12-18 (v1.3) | The X and checkmark sit 8 dp outside the picture's top or right edge, not at the far side of the reserved strip; the strips are 48 dp, so at fit the join's picture is about 13% smaller in portrait (the operator chose "Always reserved") | `plans/T07-join-screen.md` M13 |
| 2026-12-18 (v1.3) | On a phone in portrait the join's title "N pictures" is left out when it does not fit whole (TalkBack still hears "Join N pictures") | `plans/T07-join-screen.md` M13 |
| 2026-12-18 (v1.3) | A text being typed has no rotate handle; it gets one once committed | `plans/T06-markup.md` M7 |
| 2026-12-19 (v1.3) | Home stays enabled during a canvas gesture, as every other top-bar button does (review finding 7) | `architecture.md` §13.1 |
| 2026-12-19 (v1.3) | At narrow widths or large fonts the editor's Save becomes an icon button (labelled for TalkBack) and the join's Next a compact button; at 320 dp each editor control gets 45.7 dp, under Material's 48 | `plans/T05-editor.md` M13, `plans/T07-join-screen.md` M14 |
| 2026-12-19 (v1.3) | The reserve confirmation's three new findings (the fallback rotate knob after a high-zoom turn; a knob on the text's centre; a device case that assumes the phone's viewport) kept as limits, not repaired: each needs a zoom and pan that hides all four knob lines | `triage-11.md`, the Reviews table |
| 2026-12-19 (v1.3) | The stranger's other items (Undo deselects, markup opens on Arrow, the px bubble, Remove metadata behind the share sheet's arrow, handles over content) left as they are: behaviour before 1.3 | 00:20 line in the clock |

### Version 1.6 (DC-07)

Calls inside design 6 that the operator might have wanted a say in, as they are made (those of
the design itself are in DC-07's summary, which they approved).

- A freehand outline is filled by the non-zero winding rule, so an outline that crosses itself has
  no hole, with one exception: where two overlapping loops of one outline run in opposite
  directions, that overlap is left uncovered (T00, S-27). The screen shows it as the file has it
  (BL-6), and the area can be drawn again. Covering it would need the outer boundary of a
  self-crossing polygon worked out; kept as a known limit instead.
- A strength on a picture whose long side is under 200 px is worked out as for 200, so the
  weakest Pixelate still does something on a tiny picture (T00, D-T00).
- A new Bar starts about half the picture's short side long, not the whole short side that §5's
  two numbers multiplied to (T15's number, logged there).
- A new shape's size is a share of the part of the picture in sight, not of the whole picture:
  at fit they are the same, and zoomed in on a number plate the shape does not fill the screen
  (T15).
- A tap on the picture away from every area places another shape even while one is selected
  (BL-3 as worded; Markup only lets go there); Done lets go without placing. With an area
  selected, Delete and Done stand where the kinds were, and Size and Length are offered only
  then (T15).
- New shapes are placed upright on the screen whatever turn or flip the picture has; a freehand
  outline is cut to the picture's edge when it closes; the kind last used is kept while the app
  runs (T15).
- The reduced copy a tile is made from is at most 1,024 px on its long side, not §5's 2,048
  (T04's decision log): the finest grid still has more than one of its pixels a cell, and the
  copy stays about 4 MB. A join's copy is always exactly 1,024 px, because its preview's size
  depends on the screen and two sizes gave pixelate blocks up to 25 levels apart.
- A full tile is built on every frame of a drag, never a coarse one: the painter is not told
  when a drag ends, so a coarse tile could stay on screen and differ from the file. On the
  emulator a frost over a whole 50 MP picture then takes 20 to 23 ms a frame, which would miss
  frames at 120 Hz; ordinary areas take 5 to 8 ms (T04).
- A blurred area on a picture with see-through parts replaces what is under it, the see-through
  parts included, so nothing of the original shows through the blur (T04; the design had not
  named the case).
- **The Solid leak (D-48) was treated as a repair inside design 6, not as a change to what
  was agreed, and no question was put.** A blur overlapping a Solid showed, beside the Solid,
  colour from under it; the cause was the orchestrator's own design (D-42, D-43). The repair
  ordered (every blur worked out from a picture with the Solids painted in) keeps A2f's order,
  Solid above the other effects and marks above all, and makes BL-7 true in its meaning. It was
  held to block the release although BL-7's sentences are each met to the letter. If the
  operator reads A2f's order as having promised something this changes, that is theirs to say.
- With an area selected, a tap on the picture away from every area lets go and places nothing;
  the next tap places (changed from T15's first build after the stranger's pass; BL-3 is read as
  being about the tap that places). Built in `218474d`. Its cost, as T15 put it: covering
  several faces now takes one more tap for each further face; and, by its report (the
  figure was not checked by the orchestrator), a tap within 12 dp of the selected area still
  counts as on it and does not let go.
- The frost takes its colours from a copy softened by 0.75 of its reach (D-47), more than the
  third to a half first suggested, on T04's look at one drawn face.
- **The margin round a Solid, in the picture a blur is made from, is raised from 2 reduced
  pixels to 4 (D-49).** Not the repair of something visible. At a margin of 2 the operator's
  two photograph sizes (3072 x 4080, 6144 x 8160) were exact; on a JPEG exactly 4,096 px long,
  with a saturated colour hidden, a Gaussian at full strength differed from the same picture
  with nothing hidden by 1 level of 255 in up to 865 of 884,452 pixels, and whether that level
  was hidden colour was settled for blue (it was not) and left open for red. The file's own
  visible pixels beside a covered thing carry 10 to 22 levels of it whatever an app does.
  Raised all the same, because the rule is that a blur never carries what a Solid hides, a
  margin of 4 measured exactly 0, an exact rule is one a release check can hold, and nothing a
  user would see changes. Ordered before any review round, so it spends none. If the operator
  would rather not have had a product change for this, it is one constant to put back.
  Built as `ff1daa5`; the release set of 90 rows read 0 in every one by the orchestrator's run.
- **A join of large JPEGs was not measured for the same margin.** T04 infers that a blur
  beside a Solid on a join whose pictures the decoder reduces could still carry a level or two
  of a hidden saturated colour, as the single 4,096 px page did at a margin of 2. Left as a
  known limit and not chased: the Solid itself hides exactly, and a level or two is far under
  what the file's visible pixels carry. The reviewer is pointed at this path.
- **The weakest Gaussian and the weakest Pixelate were made stronger in polish** (a blur
  radius of 1.2% of the long side where it was 0.8%; blocks of 1.6% where 1.2%), because at
  the old weakest Gaussian a bold 72 px card number could still be read. The slider's other
  end is where it was. Cost: the lightest touch of blur is less light.
- **A faint slow ripple can show in a Gaussian over fine, regular, high-contrast stripes**
  (a few levels of 255 at some strengths; found by polish from a test's output, sized by
  arithmetic and not on a photograph). Left as a known limit and not repaired before the
  review: it shows nothing of what is covered, and the repair is in the code every blur runs
  through, late in the run.
- **Size reads 1 to 100** (the slider's place) where it read a percentage of the picture
  that explained nothing to the stranger; the home screen and the editor's first hint name
  blur; the colour swatches in the Blur panel are 36 dp wide where they must be to fit.
- **Three gaps the planted-fault pass found are being closed as checks before the review**
  (a twice-wound freehand outline; a Solid beside a blur on a sideways, mirrored or turned
  picture; Undo of an added area through the real editor history), at a cost of about half
  an hour, and not written down as limits.

## Incidents

Things that went wrong with the run itself, not with the build. Added when they happen.

| Id | When | What happened | What it cost | How it stands |
|---|---|---|---|---|
| I-19 | 2026-12-24, 05:59 | The push the operator asked for was refused by the pre-push hook: the remote's `main` had a commit this machine never had (`ae26193`, a one-word README edit made on GitHub by the operator's account on 2026-12-23 13:34, before the run began at 16:46). The run read `git status` at its start, which compares with the last fetched state, and made no fetch, so it never saw it; and the run log had already been given a line saying the push was done | About ten minutes; one merge commit in the history; a line in the record written before its fact and corrected | Closed: fetched, merged (`1419785`), the operator's word kept in the new install line; the hook did what it is for and was not bypassed. For the next run on a repository that has a remote: `git fetch` (it changes nothing but the record of the remote) before the first commit, and again before promising a push; and no line of the record says a thing was done until it is |
| I-18 | 2026-12-24, 02:12 to 03:55 | A repair was ordered too widely and then removed. For review finding 2 the orchestrator ordered a Solid grown by the resampling's reach "on every path", the screen named among them. On the screen that made a Solid 4 to 5 px larger than the file's, the unsafe direction for a tool that hides (flagged by T04, seen on its stills); narrowed to the file; the confirmation round then found three defects in the growth (a join's reach applied to every Solid, a reach under the truth for one decode, a stroke along a retraced outline) and one in the whole-pixel fill on the screen; the growth was taken out | About 1 h 45 min of T04's work and the orchestrator's checks; gate 3 run over a tree that was then changed (17 min 33 s); two of the three review requests spent largely on a repair that does not ship; the finding itself ships as a limit (DC-08) | Closed: the product keeps the whole-pixel fill in a saved file only (`49dfe6d`); D-50 and `AGENTS.md` say why. For the next run: an order names the paths that matter and says which must not change; a repair that enlarges or moves what the user sees is compared on the screen against the file before it is accepted |
| I-17 | 2026-12-23, 19:37 | The first whole gate over the 1.6 tree failed on `GalleryScaleTest#twoThousandFilesAtOneColumn` (feature/gallery, which 1.6 does not touch): "first thumbnail after 6217 ms (budget 6000)" on `phone2`. The gate's two queues were both full. (This row first said nine emulators were running on the PC at the time, this run's four and another run's five. That was not measured: five of another run's were attached at 16:46 and none at 22:29, and when they went is not known.) | One gate run that did not end green; a rerun of the gallery module alone | Closed as a check at 04:19 on 2026-12-24 (gates 3 and 4 passed with the case judging the app's share; in gate 4 its whole time was 7,737 ms, which the old budget would have failed); the cause of the slower provider is not known. As first written: Open. Alone on `phone2` at 19:45 the case passed by 51 ms (5,949 of 6,000; listing 5,790). Against its own baseline (T14's plan, the table of 2026-12-19, three runs when the case was added: first thumbnail 3,493 to 3,706 ms at one column, 3,405 to 3,608 at the start level) it is slower today on source that has not changed: at one column 5,016 ms on `phone3` and 5,949 on `phone2`, each alone; at the start level 3,896 and 5,294. It is likely to fail again in a whole gate on whichever emulator it runs (T00 M17's plan puts it on `phone3`, and three queues load the PC more than two). (An earlier wording of this row compared it with 1.4.0's 3,340 to 4,424 ms, which were a third configuration; corrected 19:52.) Three more runs (the Clock, 19:57, has the table): the load on the PC is the larger effect (0.6 to 1.2 s); the two emulators differ by 0.16 to 0.32 s under one load, inside the spread of the baseline, so the state of `phone2` is not shown to matter; about 1.5 s at one column is unexplained. ("The load on the PC" here is this run's own work beside the case: one run with an executor busy, one without. Any account of the slowdown by other emulators on the PC is withdrawn, 22:32.) A lead for whoever takes it up, an observation and not a diagnosis: in each of today's three runs the listing of 2,000 files alone took longer in the one-column case than in the start-level case on the same emulator in the same run (4,880 against 3,749 ms on `phone3`; 5,222 against 3,886 and 5,790 against 5,149 on `phone2`), where the table of 2026-12-19 has the two within about 200 ms of each other (3,408 to 3,608 against 3,290 to 3,499); the one-column case's lines are printed first in each run; a listing should not depend on the width of a tile. A second lead, read at 23:04 (the clock: 23:04:23) from the test's source and gate 1's log: both cases share one folder seeded once for the class, and the one-column case runs first, straight after 2,000 files were written; and the seeding itself, which is the test's own writing through the system's provider and none of the gallery's code, took 45,752 ms in gate 1 against 30,395 ms in the plan's run of 1.4.0, about 1.5 times, close to the listing's own ratio (6,072 against 3,424 to 3,608 ms at one column; 4,792 against 3,290 to 3,499 at the start level). So the emulator's storage or provider was slower in that gate run for everything, the gallery's read included (inferred from one run under the gate's load; the reruns' seeding times were not kept). The budget is not raised to pass: it was met with margin when it was set. **2026-12-24, 02:03: the case repaired as a check (T14, `afdfdea`), after gate 2 failed on it again on another emulator (6,311 ms on `phone3`).** It now judges the app's share: its listing against the slower of two raw queries of the same children that the test makes in the same run (at most 130% plus 300 ms), and the first thumbnail at most 750 ms after the listing ended; the whole time is printed and held only to a 15 s ceiling. By the orchestrator's run of the module on `phone3`: listing 5,639 ms against 6,982 allowed at one column (raw 5,140 and 4,220), 4,329 against 5,593 at the start level, thumbnails 69 and 93 ms after the listing; CHECK PASS. From T14's report, not rerun: it fails on one extra query a child (16,009 ms over 6,919), on the folder read twice (9,831 over 7,187) and on a thumbnail held back a second. **Why the emulators' provider is half again slower than on 2026-12-19 is still not known**; the case no longer depends on it, and a provider that slows only during the app's own listing could still fail it. Closed as a check once a whole gate passes; the cause stays open |
| I-16 | 2026-12-20, about 13:27 | The second gate over the colours change (version 1.5) failed on `OpenTest#heicOpensPreviewsAndExports` (imaging, which the change does not touch): "expected Encoded, got Failed(message=The picture could not be written (IOException).)". The `phone` emulator had 6% of its data partition free (388 MB of 5.8 GB), and its log held "DeviceStorageMonitorService: Failed to free 622811544 on storage device at /data" at that minute. This build's own 13 packages (the debug app and the modules' test packages) had been installed over themselves for three days and kept their data: uninstalling them freed 1.3 GB on `phone` and 1.8 GB on `phone2`. The case passed alone before the clean-up (2/2) | One gate run of 16 minutes. The first gate of that change had failed for another reason, the app's device run reaching its 8-minute limit (`plans/T00-foundation.md`, D-T00-60) | Closed: both emulators cleaned, the third gate passed (14m55s). The link between the low storage and the one failed write is by time and by the message, not shown by a repeat. `AGENTS.md` says to uninstall this build's packages from an emulator when its free space is low |
| I-15 | 2026-12-19, 15:33 | The third 1.4 gate failed once with a process crash in `GalleryScaleTest#twoThousandFiles` on phone2 (a Compose pausable-composition error while the 2,000-file grid reused a tile). It passed alone right after; the orchestrator had cleared phone2's log before that rerun, so the exception's root cause was lost | A crash in the test process: handled as a blocker (the reserve repair round). T14 reproduced it under load with a full chain ("calling recordModificationsOf and applyChanges concurrently is not supported"): a thumbnail and viewer decode resumed the composition's coroutine on a worker, and under compose-ui-test the Recomposer then ran there | Closed: `onWorker` hands results back on the main thread; off-main resumptions in the stress case 1,522 of 3,193 before, 0 after; 0 failures in 14 loaded runs after against 2 in 15 before. That the released app was unaffected is inferred (its dispatcher posts to the main thread), not tested |
| I-14 | 2026-12-19, 15:15 | The second 1.4 gate failed on `MarkupPlaceTest#eachKindPlacedThroughTheUi` on phone2 ("nothing tagged pb.markup.done"), in a module 1.4 did not touch. It failed again alone on phone2 and passed on phone; after a cold restart of phone2 it passed. The stranger's session had just used phone2 (keyboard input, rotation, dark mode, all put back); what state it left is not known | One gate run (15 min 37 s) and three short runs | Closed: phone2 restarted; the next gate passed the case. A stranger's emulator is restarted before the next gate |
| I-13 | 2026-12-19, 01:04 | The tablet smoke failed before its first case: the 1.2.0 release build installed for 1.2's stills (2026-12-18 21:14) was still on the tablet, and the debug build cannot install over it (signatures differ) | One rerun, about 8 minutes | Closed: the package uninstalled; T12 told to leave no release build installed after its stills |
| I-12 | 2026-12-18, about 23:55 | One of T06's full device runs ended "Process crashed" in `MarkupRotateTest` during the export step after its held check passed; four runs since passed; no crash line found in the phone's crash buffer or main log afterwards | One rerun | Open: watched in the gate runs; cause not known |
| I-11 | 2026-12-18, about 18:15 | T05's follow-up and T10 both wanted `phone`; T05 waited about 5 minutes for T10's lease | Five minutes of one executor | Closed; the lease works as designed |
| I-10 | 2026-12-18, about 17:10 | T07's held-touch run failed with a pointer still down on phone3 (an injected DOWN with no UP); the next runs' first injection was refused | A few reruns | Closed: a shell swipe cleared it, and `JoinCutTest` now always lifts the finger. For `AGENTS.md` |
| I-09 | 2026-12-18, about 10:58 | T12, stopping the tablet, ran `device.mjs release T12`, which released its phone4 lease as well; T09 then took phone4 for a few minutes, and the first 2 s of T12's screen recording showed another task's debug host | Those frames were cut from the GIF; a few minutes of waiting | Closed; the behaviour is now in `AGENTS.md` |
| I-08 | 2026-12-18, about 09:35 | T02 made a backup with a wrong relative path, which landed in `core/.tmp/` (inside the module, untracked) for about a minute | None: moved to `.tmp/T02/bak`, the stray folder deleted, `git status` clean there | Closed |
| I-07 | 2026-12-18, about 07:20 | T13's executor re-ran its own untracked icon generator, which still held old paths for three icons, and overwrote `pb_ic_flip_horizontal.xml`, `pb_ic_flip_vertical.xml` and `pb_ic_replace.xml` (redrawn by hand in T11) | A few minutes | It restored them from the committed text; the orchestrator checked all three equal to HEAD (`git diff --quiet`), and the tree had no uncommitted change to them before, so nothing was lost |
| I-06 | 2026-12-17 and 18 | Two commits put a plan file under a `RUN:` subject with run files (`2a13987` and `b6e4df5`, the status line of `plans/T11-polish.md` and `plans/T12-release.md`), against the rule that a plan's paths are committed under its id. Found by the orchestrator reading its own log | Nothing but the record: the history is pushed and is not rewritten | Left as it is. The plans' later commits carry their ids |
| I-05 | 2026-12-18 03:11 | The tablet smoke pass failed at its first step: the release build, installed on the tablet emulator for the screenshots, has another signer than the debug app the pass installs | One run (about a minute) | The release build was removed from that emulator and the pass run again: 12 cases passed. `AGENTS.md` already said a debug build does not install over a release build |
| I-04 | 2026-12-18 02:54 | The orchestrator started the phone suite without naming the photo folder, so the real-photo cases were skipped (the suite said so in its first line) and the frame-time cases ran on the generated 12 MP picture | One run (four minutes); it left a useful reading, the three gestures on a 12 MP picture | Run again with the folder named, twice. The photos were pushed, used and removed by the suite each time |
| I-03 | 2026-12-18 01:29 | The `phone2` emulator's process ended in the middle of a gate run, after five modules' device cases had passed on it; the restore check then failed with "the home did not appear" and the gate reported FAIL. No crash record was found in the emulator's log or the Windows application log; 26 GB of memory was free. Cause not known | One gate run (7 min 23 s) | The emulator was started again and the gate passed on the unchanged tree (01:38). The gate names a device that stops answering, so the failure was not read as a product fault |
| I-02 | 2026-12-17, between 16:47 and 17:04 | The prototype agent, after a failed `adb push` (Git Bash had rewritten the device path), ran a `find` over the phone's shell-visible storage to make sure no photo had landed in the wrong place. Its output listed file names from the phone's own camera folder into the agent's session. Names only: no contents, no EXIF, nothing written to any file | No data left the machine beyond the agent's own model context; no file holds the names | Later briefs say to check only the folder the task itself wrote to. The path rewriting is recorded in `AGENTS.md` (`MSYS_NO_PATHCONV`) |
| I-01 | 2026-12-17 16:48 | `sdkmanager --version`, run to confirm the command-line tools install, turned out to be a wrapper for Google's new `android` CLI, which on that first call unpacked itself into the user's `.android` folder, showed its terms notice and, by its own statement, collects usage data (commands and flags, no parameters) unless `--no-metrics` is passed. One call went out without the flag | Nothing lost. One usage record of a version query may have been sent to Google | Every later call passes `--no-metrics`; `AGENTS.md` says so. The CLI's files in `.android` are left for the operator to keep or remove |

## Resumptions

| When | By | From what state |
|---|---|---|
| 2026-12-18 06:54 | The orchestrator (Claude Fable 5.2, orchestrator only; the same session, after a context compaction) | Released 1.0.0 (`e491212`, tag `photo-bench-v1.0.0`), tree clean. The operator asked for five additions; DC-01 opens version 1.1 |

## Closeout

**The run ended complete, with one target of the design's own missed and reported.** Every
commitment of `architecture.md` §1 is met and shown, or is one the approved design names
as not verifiable here, with this to be said first: on the operator's phone the straighten
drag on a 50 MP photo ran at a median of 10 ms a frame in both final runs, over the §5
target of 8.3 ms, so the phone suite printed FAIL for that case (D-35). The commitment
behind it (PF-3: no visible lag, no freeze) is judged met; the judgment is the
orchestrator's, and the operator's finger on a 50 MP photo is the check that counts.

| | |
|---|---|
| How the run ended | Complete. No design change was asked for; no blocker is open; the review the agreement calls for is done. One release check carries a FAIL line: the phone suite's PF-3 straighten case, by 1.7 ms on the median (D-35) |
| Closeout written | 2026-12-18 03:28, from the clock as this row is written. The release comes after this commit: the tag and the push carry their own times |
| Active time | 652 minutes from 16:36 on 2026-12-17; no ceiling was set. The one wait on the operator (four minutes, the design approval) was worked through, so nothing comes out |
| Review | 3 requests of the 3 agreed (one round, its confirmation, the reserve's confirmation), all by Codex CLI on `gpt-6.3-astra` as its own header reported. Findings counted once: 11 defects there from the start (9 repaired, 2 kept as limits, D-34); 2 repairs that were incomplete or broke something beside them, repaired a second time and confirmed; 1 further defect found by an executor during the repairs and repaired (D-33); no fault in a check. Rounds 2 and 3 added 9 lesser findings and limits that were not repaired (three "partly" verdicts, two regressions, four outside the repairs); all are in `docs/BUILD.md`, "Known limits". Before the review: the stranger's pass (28 items repaired) and 12 planted faults (8 caught, 4 gaps closed) |
| Release tag | `photo-bench-v1.0.0` |
| Gate | `node scripts/gate.mjs`: PASS over the release candidate `a6f67f7` at 03:23 (538 JVM tests, 82 script tests, builds, API lint, release manifest, 58 device cases and the two-phase run on two emulators, the external restore check; 7 min 45 s; qualifications: the HEIC fixture carries no EXIF, the restore check drives the debug build). It runs again over the closeout commit before the tag, and the closing report gives that result |
| Release checks | `node tools/release-check.mjs docs/release/photo-bench-1.0.0.apk`: four PASS lines (signature, version, manifest, installs over itself) on the candidate. `node scripts/device-suite.mjs --avd tablet --smoke`: PASS, 12 cases. `--avd api29 --smoke`: PASS, 12 cases, one skipped. `--phone --release-like` with the nine photos, twice: OUT-4, OUT-5 and PF-1 pass; **PF-3 FAIL on the straighten case both times** (median 10 ms against 8.3), crop over once (9 ms) and inside once (6 ms), freehand inside both times. The smoke passes and the phone suite ran between 02:47 and 03:15 on trees whose product files are those of the candidate (no product path differs from `9282400` on); they are not run again before the tag |
| Usage at finish | Weekly meter 74% (53% at the start), read from Claude Code's usage log at 2026-12-18 03:28. Session cost 431.50 USD on the same meter; what it covers is not established |
| Build cost | 10 h 52 min elapsed, all active; 3,949 API responses; 4,833,891 output tokens; 431.50 USD metered (coverage not established); taken at 2026-12-18 03:28. The tables are in `docs/BUILD.md`, "Build cost" |
| Tools installed on the machine | In the Android SDK folder: build-tools 36.0.0 (fetched by the Android Gradle plugin), command-line tools 24.0, the system image `android-29/google_apis/x86_64`. Emulators made: `PB_Tablet_API_36.1`, `PB_Phone_API_29`, `PB_Phone2_API_36.1`, `PB_Phone3_API_36.1`, `PB_Phone4_API_36.1` (the gate needs `Medium_Phone_API_36.1`, which was there before, and `PB_Phone2`; the two smoke passes need the tablet and the Android 10 one; `PB_Phone3` and `PB_Phone4` are spare). Outside the SDK: Google's `android` CLI unpacked itself into the user's `.android` folder (I-01); the keystore folder `.keystores/photo-bench` in the user's home; Gradle's caches. Nothing was added to `PATH` and no setting of the machine was changed |

**Design drift** (`git diff photo-bench-design-1 -- architecture.md`, 75 lines added, 34
removed): no design change request was raised, and no requirement of §1 or row of §7
changed. What moved: the module map gained `testing-ui` and the shared-UI task T13 (D-20,
D-21); §4's contract table was rewritten to the contracts' final names at
reconciliation; the verification rows of OUT-5, OUT-6 and PL-3 were made more exact; the
session folder moved from the cache to the no-backup files directory (D-14); decisions
D-17 to D-35 were added. Starting values that moved: none of §5's targets (PF-3's was
kept twice, D-29 and D-35); the gate was split over two emulators to stay inside its ten
minutes.

**Verified, and how.**

- Every requirement with a device row in §6, by the gate's 58 device cases on Android 16
  phone emulators (exported pixels, saved bytes read by two parsers, MediaStore rows, the
  intents sent), and by 538 JVM tests for the pure parts.
- OUT-4 and OUT-5 on the operator's nine real photos, on the phone: every saved file
  clean, edited and unedited; every lossless clean byte-identical in its image data.
- PF-1 on the phone: 50 MP photos through open, preview, export, a target-size save and a
  3x3 join, with peaks of 333 to 428 MB and no failure.
- PF-3 on the phone, non-debuggable test builds: the figures above.
- PL-3 on the release file: no `android.permission` entry, backup off.
- PL-4: `recreate()` in device cases; a killed process three ways by
  `checks/restore.mjs` (debug build).
- The release file: signed with the release key, version 1.0.0, installs over itself and
  starts, on a phone and a tablet emulator.
- Tablet layout and Android 10: a smoke pass of 12 cases each.
- By the orchestrator's own eyes on the release build on an emulator: the home, editor,
  markup, join, save and clean screens at phone size; the text paths the review repaired
  (type, Undo, Save; a pending edit through a rotation).

**Not verified, and why.**

- The operator's real tablet (never attached); Android 11 to 15; other makers' phones.
- A real finger: every gesture was scripted. Two-finger gestures were not driven at all.
- The release APK's own frame times (the benches run in test hosts).
- A HEIC from a camera, and a HEIC's metadata report on a device (nothing here writes
  metadata into a HEIC).
- A share read by another real app; a real site's upload limit.
- An animated WebP decoded on a device after a clean (JVM bytes only).
- The restore check on the release build (it needs the debug build's extra way in).

**Unfinished or uncertain.** Each with what would settle it.

- **Straighten on a 50 MP photo, 10 ms a frame against 8.3.** Whether it is a real cost of
  the last tasks (the case read 8 ms on the evening of the 17th) or a reading on the edge
  of a one-millisecond bucket was not established. The operator's hand settles whether it
  matters; a profile of that drag on the phone would settle where the time goes. A repair
  is a product change and needs a review round the agreement no longer holds.
- **The limits the review left** (eight groups in `docs/BUILD.md`), of which the two most
  likely to be met are the size search on unusual pictures and the trim panel's timing
  cases. Each would be a small task with its own check.
- **Polish matters of taste** left as they are: where the home screen's actions sit in
  portrait, the number of seam handles on a join of nine, the top bar's height in phone
  landscape. Weakest state: placing text in phone landscape.

**Waiting on the operator.**

1. **Back up the keystore folder** (`.keystores/photo-bench` in your home folder: the
   keystore and its passwords file). Without it no update can be installed over 1.0.0.
2. **Install it:** open `docs/release/photo-bench-1.0.0.apk` on the phone and the tablet
   (the test builds were removed from the phone; nothing of Photo Bench is on it now).
3. **Try by hand, in this order:**
   - straighten a 50 MP photo with a finger: does the picture keep up? (the one missed
     target); then drag a crop handle and draw freehand on the same photo;
   - every tool on a 50 MP photo: crop presets, a quarter turn, flip, resize, text, arrow;
   - pinch to zoom and move with two fingers, in the editor and in a join (never driven
     by a script);
   - a short tap and a slow lift on a text and on a seam handle (real-finger feel);
   - share one photo, then several, from Google Photos to Photo Bench; share to "Remove
     metadata" from the share sheet;
   - a join of screenshots with the seams trimmed by hand, then "Trim empty space";
   - a save under a size limit, then upload it where a real limit applies;
   - text in phone landscape (the keyboard covers most of the picture);
   - on the tablet: both orientations, the tools beside the picture;
   - a HEIC photo if you have one.
4. **Decisions made for you**, listed above under that heading: say which you want changed.
5. **A licence**, if the repository is ever to be shown to anyone: none has been chosen.
6. **The workspace's `CLAUDE.md`:** a row for Photo Bench is proposed in the closing
   report; it was not edited.
7. **Housekeeping, yours to decide:** the spare emulators `PB_Phone3_API_36.1` and
   `PB_Phone4_API_36.1` can be deleted in Android
   Studio's device manager; Google's `android` CLI files in the `.android` folder (I-01);
   the review files outside the repository, in the go-claude-go reviews folder under
   `photo-bench`.

### Version 1.1.0 (DC-01)

**Version 1.1 ended complete, with limits recorded and none open that blocks it.** All five
additions are built, each verified on emulators by the checks in `architecture.md` §11.3.
The review the agreement gives 1.1 has run: one round, its confirmation and the reserve.
The reserve's blocker (D-37 on HEIC) is confirmed fixed. Nothing of 1.1 has run on the
operator's phone or tablet: the phone was not attached at any time during 1.1.

| | |
|---|---|
| How it ended | Complete. One design change, DC-01 (the operator's request itself), applied and tagged `photo-bench-design-2`; no further change to what is agreed. No blocker open |
| Closeout written | 2026-12-18 11:13, from the clock. The tag and the push come after this commit |
| Active time | 259 minutes from 06:54. The operator answered within the first three minutes while work went on, so nothing comes out. No ceiling |
| Review | 3 requests of the 3 agreed for 1.1 (round 1, its confirmation, the reserve's confirmation), all by Codex CLI on `gpt-6.3-astra` as its header reported. Round 1: 10 findings (6 COMMITMENT, 4 LESSER), all repaired in one batch. Confirmation: 5 fixed, 5 partly, 4 regressions, 2 outside the repairs (both predating 1.1); one blocker (D-37 on HEIC), repaired once more and confirmed fixed; the rest written down as limits, as are the reserve's three new HEIC XMP regressions (crafted files only). Before the review: a stranger's pass (9 broken, 13 confusions, 6 looks; all to their owners) and the picker investigation (D-37) |
| Release tag | `photo-bench-v1.1.0` |
| Gate | `node scripts/gate.mjs`: PASS over the product's final commit `0c33325` (gate run 4, 10:52 to 11:02): 725 JVM tests, 82 script tests, builds, API lint, release manifest, 79 device cases and the two-phase run on two emulators, both restore checks; 10 min 44 s, over its 10-minute budget (QUALIFY). It runs again over the closeout commit before the tag, and the closing report gives that result |
| Release checks | `node tools/release-check.mjs docs/release/photo-bench-1.1.0.apk --on phone4`: four PASS lines (the 1.0.0 certificate, 1.1.0 and versionCode 2, no `android.permission`, installs and starts), and again installed over 1.0.0 as an update (first install time kept). 1.0.0's own check still passes. `device-suite.mjs --avd tablet --smoke`: PASS, 14 cases. `--avd api29 --smoke`: PASS, 14 cases, one skipped (per-app night mode needs API 31). Both ran over `0c33325`, 11:03 to 11:10. The phone suite did not run: no phone attached |
| The APK | `docs/release/photo-bench-1.1.0.apk`, 3,180,431 bytes, SHA-256 `85123ec3a5ff1e2453c1eff88855bd84a86d24c45fe81020b3107b1398aff1d8`, built by gate run 4 from `0c33325`, signed with the 1.0.0 key. The 1.0.0 file stays beside it |
| Usage at finish | Session meter 612.28 USD at 11:11 (431.50 at the 1.0.0 closeout; not read at 06:54), so 180.78 USD since then, main session and subagents; weekly meter 6% (reset since the 1.0.0 closeout) |
| Build cost | 4 h 17 min active to the cost section; 2,477 API responses; 1,884,513 output tokens; 30 subagents (25 Opus 5.5, 4 Sonnet 5.5, 1 Haiku 5.5 started by an executor). Tables in `docs/BUILD.md`, "Build cost" |
| Installed | Nothing new on the machine for 1.1 |

**Design drift** (`git diff photo-bench-design-2 -- architecture.md`, 2 lines added):
D-36 ("Reset crop" sets earlier text upright, an exception to D-25 for the reset only) and
D-37 (the viewer shows what Android gives the app and says when it hid the location or the
XMP; no permission added). No requirement or row of §7 changed after design 2. Starting
values that moved: the join's handle rules (shown from 24 dp edges, only when a drag can
move them; a trim floor of 10% or 24 dp), the circle's radius cap, the save name's byte
limit (200 UTF-8 bytes, the saver's own).

**Verified, and how** (emulators; [O] unless said).

- ED-8: circles placed, resized, restyled, saved; the PNG's ring, fill and centre pixels
  read back through the app (`V11Test`); circles in the session file across process death
  (`checks/restore-v11.mjs`); the stranger's pulled files matched the screen.
- ED-9: Reset and Undo after Reset in the editor and the join, after a process death
  (`restore-v11`); after rotation (the stranger).
- JN-8: end handles on rows and columns, the trim floor in the file, handles on small
  pictures (JVM and device cases; the stranger's column case confirmed fixed by a still).
- OUT-7: a typed name stored as typed, a taken one numbered ` (1)` and said so, on Android
  16 and Android 10 (smoke); names the saver would rewrite refused (a device case against
  the saver's own rule).
- OUT-8: the viewer from the "Remove metadata" share target, every planted value shown,
  none of 25 planted strings in logcat; hostile files bounded (JVM: cycles, a 64 MiB
  deflate bomb, 10,000 compressed chunks, 8,000 mutations); what Android hides said so
  (JVM on bytes that reproduce MediaProvider's, checked against bytes pulled from the
  emulator).
- The release APK: signature, version, no permission, installs over 1.0.0 as an update.

**Not verified, and why.**

- Anything of 1.1 on the operator's phone or tablet (not attached).
- A real finger, and two-finger gestures with the new handles (scripted single pointer).
- A HEIC carrying EXIF or XMP on a device (nothing here writes metadata into a HEIC).
- Whether ACCESS_MEDIA_LOCATION would lift the picker's redaction (D-37; not tried).
- TalkBack reading the new labels (the semantics tree was read instead).

**Unfinished or uncertain.**

- The limits the 1.1 review left (12 items in `docs/BUILD.md`, "Found by the 1.1 review
  and left as limits"), of which the one most likely to matter is that a crafted HEIC with
  a huge XMP packet can run the Remove metadata screen out of memory. Each is a small task
  with its own test.
- Matters of taste left for the operator: the straighten dial's direction; "Limit file
  size" off on each open; the portrait save sheet's empty band; the portrait markup panel.
- Polish notes not acted on: on a fresh editor the disabled Redo icon can look darker than
  the disabled Undo; the emulator keyboard still shows suggestions on its symbols page.

**Waiting on the operator (1.1).**

1. **Back up the keystore folder** (`.keystores/photo-bench` in your home folder). 1.1.0 is
   signed with the same key as 1.0.0; without it no later update installs over these.
2. **Install it:** open `docs/release/photo-bench-1.1.0.apk` on the phone and the tablet.
   It installs over 1.0.0 as an update (seen on an emulator), keeping the app's data.
3. **Try by hand** (nothing of 1.1 has met a real device):
   - a circle: tap, drag out, resize by its handle, Outline and Filled, then save and look
     at the file; a circle after a crop that leaves only an arc;
   - Reset after many edits, then Undo; Reset on the join screen;
   - a join of three screenshots in a row and in a column: the end handles at both ends,
     dragged in a little and as far as they go;
   - Save with a typed name, then the same name again (it should say a number was added),
     and a name ending in a dot (refused);
   - Remove metadata on one of your own photos with location, then its (i): the location
     should read "In the file, but Android hid it from this app"; the cleaned copy still
     has none;
   - the 1.0 list above still stands (50 MP straighten first).
4. **Decisions made for you** (above, under that heading; the 1.1 ones are dated
   2026-12-18 and name D-36 and D-37). If you want the real coordinates in the viewer,
   that needs ACCESS_MEDIA_LOCATION, a runtime permission against PL-3: yours to decide.
5. **Housekeeping:** the review files for 1.1 are in the go-claude-go reviews folder under
   `photo-bench` (`review-4` to `review-6`, `stranger-2`, triage files); the emulators'
   leftover session folders from device runs (test residue).

### Version 1.2.0 (DC-02, DC-03)

**Version 1.2 ended complete, with limits recorded and none open that blocks it.** All three
additions are built and each is verified on emulators by the checks in `architecture.md`
§12.3. The review the agreement gives 1.2 has run: one round, its confirmation, the reserve
(a repair that failed, kept as limit D-39), and the one more repair and confirmation the
operator added in DC-03, confirmed fixed. Nothing of 1.2 has run on the operator's phone or
tablet: neither was attached during 1.2.

| | |
|---|---|
| How it ended | Complete. Two design changes: DC-02 (the operator's request itself, tagged `photo-bench-design-3`) and DC-03 (one more repair round, asked by the run after the count was spent and approved by the operator; A11 amended). No blocker open |
| Closeout written | 2026-12-18 21:23, from the clock. The gate over the closeout commit, the tag and the push come after this commit |
| Active time | 287 minutes from 16:35 to the cost section. The operator's answers came while work went on (16:40; DC-03 in about a minute at 20:37), so nothing comes out. No ceiling |
| Review | 3 requests to Codex CLI on `gpt-6.3-astra` as its header reported, plus the operator's added one: round 1 (13 findings: 9 COMMITMENT, 4 LESSER), the confirmation (7 fixed, 6 partly, 6 regressions; one blocker), the reserve (no request: the repair stopped with no product change), the DC-03 confirmation (fixed, no regression, one inferred Preview softness kept as a limit). Before the review: a stranger's pass (2 broken, 7 confusions, 4 looks) |
| Release tag | `photo-bench-v1.2.0` |
| Gate | `node scripts/gate.mjs`: PASS over the product's final commit `b697553` (gate run 4, 20:49 to 21:02): 776 JVM tests, 82 script tests, builds, API lint, release manifest, 79 device cases and the two-phase run on two emulators, both restore checks; 12 min 41 s, over its 10-minute budget (QUALIFY). Runs 2 and 3 failed on two checks that rejected the product as it was (a sample point under a moved label; a name left by earlier runs), both fixed as checks, and on one real defect (DC-03). It runs again over the closeout commit before the tag |
| Release checks | `node tools/release-check.mjs` on 1.0.0, 1.1.0 and 1.2.0: four PASS lines each; 1.2.0 installs over 1.0.0 and over 1.1.0 as an update (first install time kept), on phone3, and passes on the tablet. `device-suite.mjs --avd tablet --smoke`: PASS, 14 cases; `--avd api29 --smoke`: PASS, 14 cases, one skipped (per-app night mode needs API 31); both over `b697553`, 21:03 to 21:09. `notices --check` current; `docs-check` clean; a byte scan of the new files and the APK clean. The phone suite did not run: no phone attached |
| The APK | `docs/release/photo-bench-1.2.0.apk`, 3,248,631 bytes, SHA-256 `0aff118f6f2fbb4048c1679e8e75a70116db597d7198e9ed1c54ed9477fda777`, built by gate run 4 from `b697553`, signed with the 1.0.0 key. The 1.0.0 and 1.1.0 files stay beside it |
| Usage at finish | Session meter 778.74 USD at 21:22 against 616.35 at 16:40, so 162.39 USD for 1.2, main session and subagents; weekly meter 12% (7% at the start) |
| Build cost | 4 h 47 min active; 1,647 API responses; 1,416,988 output tokens; 12 subagents (11 Opus 5.5, 1 Sonnet 5.5), several resumed for later work. Tables in `docs/BUILD.md`, "Build cost" |
| Installed | Nothing new on the machine for 1.2 |

**Design drift** (`git diff photo-bench-design-3 -- architecture.md`): D-38 (the loupe's
first-draw frames on the emulator, a limit after two repairs), D-39 (Fill cuts: the line
kept, the far edge fixed as a trim, the cross-axis loss measured; a limit after two
repairs), and A11 amended by DC-03. No requirement changed after design 3. Starting values
that moved: the Preview's double-tap goes to 100% of the saved picture and a tap at fit
never zooms; Crop & turn's fit margin is the system gesture strip plus 12 dp; the join's
handles show only where they can cut further; the pending handle sits on its cut line.

**Verified, and how** (emulators; [O] unless said).

- ED-10: the Preview at fit agrees with the export (the output's aspect, mean difference
  0.69 of 255), at 4x a 1-pixel checker shows 4x4 squares drawn by the region renderer, a
  join's Preview shows its cards, gap and border; Back leaves the document and history
  unchanged; one back swipe closes it; a translucent picture is composited once; regions
  match the export (mean 0.00 at scale 1); a 50 MP region decodes 3.5 of 49.9 MP.
- ED-11: the loupe up and left of the finger, to the right near the left edge, below near
  the top; its line on the crop edge (the stranger measured within about 1 screen pixel
  of the saved file); the sharp copy on screen in 12 of 12 held drags after DC-03; on
  every join handle, clamped to the cut cell.
- JN-9: during a held drag the cells keep their places and the cut part is shaded; X,
  Back and Undo drop it; the checkmark applies it as one step; the saved PNG closes up;
  a pending cut survives a recreate and is gone after a process death
  (`checks/restore-v11.mjs`); nothing else changes the join while a cut waits.
- The release APK: signature, version 1.2.0 (3), no permission, updates over 1.0.0 and 1.1.0.

**Not verified, and why.**

- Anything of 1.2 on the operator's phone or tablet (not attached), and PF-3 there: the
  loupe's first-draw frames are emulator figures (D-38).
- Pinch with real fingers: the scripted input has one pointer, so 4x was reached by
  double-tap plus a scripted pinch in device cases, never by a hand.
- A HEIF the region decoder refuses (no device here refused one).
- TalkBack on the new buttons (the semantics tree was read instead).

**Unfinished or uncertain.**

- The limits the 1.2 review left (`docs/BUILD.md`, the 1.2 limits; `triage-8.md`): Fill
  cuts (D-39) above all; a mixed lift-and-move event can jolt a pinch; an outward overshoot
  then a release at the edge can leave a few-pixel cut waiting (X drops it); Preview of a
  capped unlocked resize is a little soft on one axis at the closest zoom; `drawJoin`
  still allocates per frame.
- What I would do next: exact Fill cuts with cell shapes that stay put through a cut (an
  optional `JoinDoc.cellAspect`, written in T07's plan §11), a design change of its own.

**Waiting on the operator (1.2).**

1. **Back up the keystore folder** (`.keystores/photo-bench` in your home folder): 1.2.0 is
   signed with the same key as 1.0.0 and 1.1.0.
2. **Install it:** `docs/release/photo-bench-1.2.0.apk` on the phone and the tablet; it
   updates over 1.1.0 (seen on an emulator), keeping the app's data.
3. **Try by hand:**
   - Preview from the editor and the join: pinch to the closest zoom on a 50 MP photo
     (are pixels sharp squares?), double-tap in and out, Back;
   - the magnifier on every crop edge and corner, held still on fine detail (does it sharpen
     within a moment?), near the left edge and the top; on the join's handles;
   - opening Crop & turn the first time after a start, and the first cut's lift: any
     hitch you can see (D-38's emulator figures were 400 ms and about 250 ms once);
   - a join cut in a row, X, a cut and the checkmark, Undo; then a Fill grid cut, to judge
     D-39 for yourself.
4. **Decisions made for you** (above, dated 2026-12-18 (v1.2)): D-39 above all; tell me if
   you want the exact Fill cut as a next version.
5. **Housekeeping:** the review files for 1.2 are in the go-claude-go reviews folder under
   `photo-bench` (`review-7` to `review-9`, `stranger-3`, `triage-7`, `triage-8`).

### Version 1.3.0 (DC-04)

**Version 1.3 ended complete, with limits recorded and none open that blocks it.** All four
changes are built and each is verified on emulators by the checks in `architecture.md`
§13.3. The review the agreement gives 1.3 has run in full: one round, its confirmation and
the reserve with its confirmation. Nothing of 1.3 has run on the operator's phone or tablet:
neither was attached.

| | |
|---|---|
| How it ended | Complete. One design change, DC-04 (the operator's request itself, tagged `photo-bench-design-4`). No blocker open |
| Closeout written | 2026-12-19 01:24, from the clock. The gate over the closeout commit, the tag and the push come after this commit |
| Active time | 164 minutes from 22:39 to the cost section. The operator's answers came by 22:40, while work went on. No ceiling |
| Review | 3 requests to Codex CLI on `gpt-6.3-astra` as its header reported: round 1 (10 findings: 6 COMMITMENT, 4 LESSER; the worst, Home losing a typed text), the confirmation (7 fixed, 4 partly, 1 regression; one blocker, an invisible edit from a turn across 180 degrees), the reserve's confirmation (its three fixed; three new edge cases of the fallback knob kept as limits). Beside round 1: a stranger's pass (no crash, no wrong file; one defect, a short drag on the handle did nothing) |
| Release tag | `photo-bench-v1.3.0` |
| Gate | `node scripts/gate.mjs`: PASS over the product's final commit `2c63043` (gate run 3, 00:46 to 00:59): 816 JVM tests, 82 script tests, builds, API lint, release manifest, 85 device cases and the two-phase run on two emulators, both restore checks; 12 min 50 s, over its 10-minute budget (QUALIFY). Runs 1 and 2 passed too. It runs again over the closeout commit before the tag |
| Release checks | `node tools/release-check.mjs` on 1.3.0: four PASS lines; 1.3.0 installs over 1.0.0, 1.1.0 and 1.2.0 as an update (first install time kept), on phone, and passes on the tablet. `device-suite.mjs --avd tablet --smoke`: PASS, 14 cases (after I-13); `--avd api29 --smoke`: PASS, 14 cases, one skipped (per-app night mode needs API 31); both over `2c63043`. `notices --check` current (110 modules); `docs-check` 43 links and 19 pictures; a byte scan of the new files and the APK clean. The phone suite did not run: no phone attached |
| The APK | `docs/release/photo-bench-1.3.0.apk`, 3,282,795 bytes, SHA-256 `23de32f977aa09b66976a8147a955dad30e079d60a020e96943e5930b9c5c2ad`, built by gate run 3 from `2c63043`, signed with the 1.0.0 key. The earlier files stay beside it |
| Usage at finish | Session meter 870.07 USD at 01:23 against 781.66 at 22:39, so 88.41 USD for 1.3, main session and subagents; weekly meter 16% (12% at the start) |
| Build cost | 2 h 44 min active; 1,108 API responses; 731,968 output tokens; 12 subagents, all Opus 5.5, several resumed for later work. Tables in `docs/BUILD.md`, "Build cost" |
| Installed | Nothing new on the machine for 1.3 |

**Design drift** (`git diff photo-bench-design-4 -- architecture.md`): §13.1's Home no
longer disabled by a canvas gesture (review finding 7, decided); §13.2's stills rule set
back to 1.2's (generated or public-domain). No requirement changed after design 4.
Starting values that moved: the reserved strips 48 dp (56 proposed), the X and checkmark
8 dp from the picture's edge, the rotate knob on a 28 dp stem, the snap at 4 degrees as
proposed, a short turn from 2 dp of movement.

**Verified, and how** (emulators; [O] unless said).

- OUT-7: a cleared field has no text and no node showing the default inside it, through a
  format change and a recreate; the line under it names the default; Save stores it (device
  cases in feature/save and the app; the stranger the same through a rotation and retyping).
- ED-12: a held drag turns the drawn text while the finger is down; a quarter turn ends at
  90.00 degrees and saves turned (the saved bounds tall); the snap at 0, 90 and 270; a turn
  back to the start, or across 180 degrees, makes no history step; a short drag turns by
  its angle; the knob reachable when zoomed and panned (JVM with the reviewer's numbers).
- ED-13: Home right of Reset in both bars; with nothing unsaved it goes home, with an edit
  it asks, Keep stays, Discard goes home; a typed text without Done counts as unsaved;
  from an editor over a join it ends the whole flow; the join's own Home the same.
- JN-9 (v1.3): with a cut pending the X and checkmark lie above the picture side by side
  for a vertical line and right of it, X above, for a horizontal one, within 12 dp of the
  edge, never over it; the cells do not move; RTL keeps the same places; the move hint
  never covers them.
- The release APK: signature, version 1.3.0 (4), no permission, updates over 1.0.0, 1.1.0
  and 1.2.0.

**Not verified, and why.**

- Anything of 1.3 on the operator's phone or tablet (not attached).
- A real finger on the rotate handle: the stranger's 4 to 5 degree lag did not reproduce
  with 60 Hz scripted moves, and its own sparse shell drags were not replayed.
- TalkBack: the rotate handle has a label but no action (a screen-reader user cannot turn
  a text); the icon-only Save's label was read from the semantics tree only.
- A real RTL locale (the host forced the direction); a real 320 dp device or system font
  setting (a host box and a density override stood in).
- I-12: the one "Process crashed" in a device run; it did not recur in three gate runs.

**Unfinished or uncertain.**

- The limits listed in `docs/BUILD.md` for 1.3: the join's picture about 13% smaller at
  fit in portrait (the reserved strips); the fallback rotate knob's three edge cases after a
  high-zoom pan; the compact Next at 325 dp with a 1.3x font (calculated); the RTL Back icon
  and bidi punctuation (before 1.3).
- What I would do next: a smaller cost for the reserved strips (for example, only the top
  strip, with the horizontal-line pair placed above the picture's top-right corner instead
  of at its right), if the smaller join picture bothers you on the phone; exact Fill cuts
  (D-39), still open from 1.2.

**Waiting on the operator (1.3).**

1. **Back up the keystore folder** (`.keystores/photo-bench` in your home folder): 1.3.0 is
   signed with the same key as the earlier releases.
2. **Install it:** `docs/release/photo-bench-1.3.0.apk`; it updates over 1.2.0 (seen on an
   emulator), keeping the app's data.
3. **Try by hand:** clear the save name and see it stay empty; select a text, turn it by its
   handle (slowly and quickly, near level, a small nudge), save and look at the file; Home
   from the editor and the join, with and without changes, and after typing a text without
   Done; a join cut on a side-by-side seam and on a stacked one, in portrait and landscape:
   are the X and checkmark easy to hit, and is the smaller join picture acceptable?
4. **Decisions made for you** (above, dated (v1.3)).
5. **Housekeeping:** the review files for 1.3 are in the go-claude-go reviews folder under
   `photo-bench` (`review-10` to `review-12`, `stranger-4`, `triage-10`, `triage-11`).

### Version 1.3.1 (2026-12-19)

The operator, after 1.3.0 on the phone: "The changes work but the navigation icons on the
join page are split with the back icon on the left and the rest of the icons on the right.
They should all be together on the left." Then, asked whether to release it as 1.3.1 and
push: "Yes".

- Change (T07 M15, `f0051d1`): Back, Undo, Redo, Reset, Home together on the left of the
  join's bar, as in the editor; Preview and Next stay on the right (the editor's order; the
  operator's words name "the navigation icons", and Next is a labelled button, so it stays
  at the right end: a decision made for the operator). Version 1.3.1, versionCode 5
  (`3c6f996`).
- Checks: `check-task T07 --device` (the bar's case rewritten for the new order, then
  PASS); a screenshot of the debug host; the gate over `3c6f996`, PASS in 13 min 56 s; the
  release checks for 1.3.0 then 1.3.1 over it on the phone emulator, four PASS lines each,
  first install time kept; `release-check --selftest` 29 of 29.
- Not done: review, stranger's pass, tablet and Android 10 smoke, new stills, a real device.
- Released as `docs/release/photo-bench-1.3.1.apk` (3,282,803 bytes, SHA-256
  `10363d9efad14c3e38fda1cf3be67de017c57693ab6b8c60abb32176198ac440`), tag
  `photo-bench-v1.3.1`, pushed at the operator's word. Commits are again on request only.

### Version 1.3.2 (2026-12-19)

The operator, after 1.3.1, confirmed the keystore backed up (two copies, checked here by
SHA-256 against the original), then asked for two changes:

1. "I want to be able to dismiss the (i) panels that appear at the top of the remove
   metadata page. They should be shown to the user and if the user dismisses them they do
   not reappear after that."
2. "Earlier, the stranger's eyes complaint about the join page was it wanted more room. I
   think i have a compromise. The X and checkmark look good, but they are too far outside
   the image. They should be lined up o they are halfway overlapping the edge of the image.
   That would give back the buffer space around the outside."

Asked whether to release both as 1.3.2 and push: "Yes".

- Notes (T09, `4e13f68`): an X on each note; dismissal kept in private preferences across
  flows. Decisions made for the operator: the file-name note's three wordings are one note;
  no in-app way to bring the notes back (clearing the app's storage does).
- Cut buttons (T07 M16, `9477bcc`): centred on the picture's edge; 1.3's strips removed,
  which reverses the "Always reserved" layout of DC-04 at the operator's word. Decisions made
  for the operator: zoomed in near the screen's edge the pair covers more of the picture;
  the glyphs stay plain (no outline), though the red X was seen faint over a red border.
- Version 1.3.2, versionCode 6 (`0e6a3f0`). The first gate over it failed one app case that asked for
  1.3's rule (buttons off the picture), rewritten for the new one (T10, `7135795`). Gate over `7135795`: PASS (12 min 38 s; the first run, over 0e6a3f0, failed one app case written for 1.3's rule, since rewritten).
  Release checks for 1.3.1 then 1.3.2 over it, four PASS lines each, first install time kept;
  `release-check --selftest` 32 of 32.
- Not done: review, stranger's pass, tablet and Android 10 smoke, new stills, a real device.
- Released as `docs/release/photo-bench-1.3.2.apk` (3,282,795 bytes, SHA-256
  `d40ca13884c81469382d0b3c9f4d112b02c4cfa93e5f38d4bef3c92bb5ab4296`), tag `photo-bench-v1.3.2`, pushed at the operator's word.

### Version 1.3.3 (2026-12-19)

The operator, after 1.3.2: "One more small fix to the metadata page. If the user selects
more than one image, after the images load and their metadata information is displayed, the
user should be able to deselect an image from the list if it doesn't contain metadata or
they don't want to erase the metadata for that selected image."

Shown the change, with every picture starting ticked as a decision made for them, the
operator answered: "Make the pictures with nothing to remove start unticked." Asked whether
to release both as 1.3.3 and push: "Yes".

- The box (T09, `7a23c2a`): "Clean this picture" on each JPEG, PNG and WebP card once read,
  when more than one picture is open; a picture with nothing to remove ("Carries no
  metadata" or "Carries nothing to remove") starts unticked; the user's choices win and are
  kept across process death. Decisions made for the operator: a HEIC card gets no second box
  (its "Make a JPEG copy" box, off by default, already chooses); a single picture has no
  box and is cleaned as before; the notes count only ticked pictures.
- Version 1.3.3, versionCode 7 (`608f648`). Gate over it: PASS (14 min 06 s, 819 JVM tests,
  every module's device cases, both restore checks). Release checks for 1.3.2 then 1.3.3
  over it, four PASS lines each, first install time kept; `release-check --selftest` 35 of 35.
- Not done: review, stranger's pass, tablet and Android 10 smoke, new stills, TalkBack, a
  real device.
- Released as `docs/release/photo-bench-1.3.3.apk` (3,282,799 bytes, SHA-256
  `2679ba487f770ab6953ba19ef475b9668cee8be8759e8c121e60733494d25c66`), tag `photo-bench-v1.3.3`, pushed at the operator's word.

### Version 1.3.4 and going public (2026-12-19, DC-05)

- About (T10, `7a1cce8`): a "Made by" section, plain text: "Kris E. Granholm (highsierralabs)", "Source code:
  github.com/highsierralabs/Photo_Bench", "Photo Bench is free software under the MIT License.", and the MIT text behind
  a Show button, checked equal to `LICENSE`. `LICENSE` (T12, `67dc355`). Version 1.3.4, versionCode 8 (`91a2874`).
- Gate over `91a2874`: PASS (13 min 31 s, 821 JVM tests, every module's device cases, both restore checks). Release
  checks for 1.3.3 then 1.3.4 over it, four PASS lines each, first install time kept; `release-check --selftest` 38 of 38.
- Incident, minor: the first look at the help screen installed an APK built while a planted fault (a toggle that did
  nothing) was in place; it looked broken until rebuilt from the restored source. Cost about 5 minutes; nothing shipped
  from it (the gate and the release file were built later from the committed tree).
- Decision made for the operator: `main` protected against force-push and deletion on GitHub when it went public, as
  for their other public repositories.
- Not done: review, stranger's pass, tablet and Android 10 smoke, TalkBack, a real device.
- Released as `docs/release/photo-bench-1.3.4.apk` (3,286,143 bytes, SHA-256
  `d0b47c2607ecea31120577de88bee4e11e90b5be8f59ebbc7879efdb4c0788ab`), tag `photo-bench-v1.3.4`, pushed; the repository
  made public at the operator's word.

### Version 1.4.0, the gallery (2026-12-19, DC-06)

- Design 5 approved 12:51 (tag `photo-bench-design-5`); the prototype's numbers are in architecture.md §14.1.
- Built: T00 `89c490e` (the module, 1.4.0); T13 `60e860c` (icons); T14 `0e8c490` (by an executor, Opus 5.5); T10
  `132be63`; T05 `4a641cc`, `60b3bf9` (the presets the operator added, and the layout from their screenshot note).
- Gate 1 over `3634563`: PASS. Review round 1 and the stranger's pass in parallel (the design had the stranger first;
  the repairs of both went to one confirmation). Repairs: T05 `92b5fa7`, `786af33`; T10 `7a3ff28`, `57bac5c`; T14
  `79bc540`. Gate 2 over `c2b2b64`: FAIL on an untouched markup case (I-14); gate 3: FAIL, a crash (I-15); the crash
  fixed in `18cc726` and confirmed in the reserve round; gate 4 over `117ee4e`: PASS (15 min 40 s, 843 JVM tests).
- Decisions made for the operator: subfolders are folder tiles; newest first by the file's modified time; no Share of an
  original; the viewer zooms to 3x of a screen-size picture; the listing in memory only; the selection kept after a flow
  and ended by opening a subfolder; a saved selection capped at 500; the presets' touch height 40 dp so the rows sit snug;
  in phone landscape the cap notice below the presets; on a short window (phone landscape) the home's rows compact, the
  last sub-line ending in an ellipsis; the confirmation round's partial fixes and regressions not repaired (none blocks;
  listed in docs/BUILD.md's Known limits) rather than changed without review.
- Design drift since design 4 (`git diff photo-bench-design-4 -- architecture.md`): DC-05 (A10: public, MIT) and DC-06
  (§14, GL-1 to GL-8, A1, A2e, A3, A10, A11). No starting value moved except as §14 states.
- Not done: the tablet emulator, the Android 10 smoke pass through the app (the gallery's picker and restart cases ran on
  Android 10), TalkBack, a real device.
- Released as `docs/release/photo-bench-1.4.0.apk` (3,449,083 bytes, SHA-256
  `30b0d7c3d02ac17768b98bd033ab19f7bba6c52457f0e0bc7a5675f94d7e083e`), tag `photo-bench-v1.4.0`, pushed at the release, as
  approved. The standing request to commit and push for 1.4 ends here.

### Version 1.4.1 (2026-12-19)

The operator, after 1.4.0: "Resize looks good. The gallery thumbnails are a bit small for my preference. I would like
to be able to pinch zoom in the gallery to adjust how many columns the pictures use. A bonus would be if the thumbnails
were full frame and in portrait or landscape when zoomed in to three or fewer columns." Shown the change, with one
decision named (the start is the 1.4.0 grid, so a phone that showed three across opens full frame), and asked whether to
release it as 1.4.1 and push: "Yes".

- T14 `c9ddf66` (a fresh executor, Opus 5.5): seven tile-width levels, a pinch step at 1.25x / 0.8x of the span, the
  anchor, the level in `pb_gallery_view`, full frame (staggered, each tile its picture's shape) at three columns or
  fewer. Version 1.4.1, versionCode 10 (`337089e`). Gate over it: PASS (16 min 06 s, 857 JVM tests). Release checks
  for 1.4.0 then 1.4.1 over it, four PASS lines each, first install time kept; `release-check --selftest` 44 of 44.
- Decisions made for the operator: the levels and thresholds; the start at the 1.4.0 grid; a two-finger drag does not
  scroll; TalkBack cannot change the size (no new control).
- Not done: a review round, real fingers, the tablet, Android 10, TalkBack, a real device; no new stills.
- Released as `docs/release/photo-bench-1.4.1.apk` (3,498,223 bytes, SHA-256
  `4a7cd022a16ba556d82ff3ed3a53dbb05ef9a8ce01f06f44d4d8e448921c6f67`), tag `photo-bench-v1.4.1`, pushed at the operator's word.

### Version 1.4.2 (2026-12-19)

The operator, after 1.4.1: "In the edit a picture add an option to have a grid overlay enabled that would show a 3 x 3,
4 x 4, Golden ratio, or no grid over the image. Always apply the grid when positioning inside a crop (the current
behavior, but with the users chosen grid) the user gets the option to enable/disable it in the editing pane. The grid
should not be visible in the full screen preview." Shown the change, with its decisions named, and asked whether to
release it as 1.4.2 and push: "Yes".

- T05 `1e3c522` (the orchestrator): `EditorGrid.kt` (the patterns, the setting in `pb_editor_view`, the Grid row), the
  grid over the picture in the editor's viewport for the output frame, the crop box in the chosen pattern; `GridOverlayTest`
  and `EditorGridTest`; two planted faults each failed the device case. Version 1.4.2, versionCode 11 (`e3d3ef4`). Gate
  over it: PASS (17 min 02 s, 862 JVM tests). Release checks for 1.4.1 then 1.4.2 over it, four PASS lines each, first
  install time kept; `release-check --selftest` 47 of 47.
- Decisions made for the operator: the Grid row under every panel, not a top-bar button (an eighth control would likely
  push Save to its icon form; inferred, not built); off at first; None keeps the last pattern for crop drags (3 x 3 at
  first); straightening keeps its fine grid; Golden is the phi grid, not a spiral; in phone landscape the row is a short
  scroll down the side panel.
- Not done: a review round, real fingers, the tablet, Android 10, TalkBack, a large font, a real device; no new stills.
- Released as `docs/release/photo-bench-1.4.2.apk` (3,501,879 bytes, SHA-256
  `970b5c576c99fc21c4a1ecdf362614be7e6a14eccd31b6bb44462c4ee704e256`), tag `photo-bench-v1.4.2`, pushed at the operator's word.

### Version 1.5.0 (2026-12-20)

The operator, after 1.4.3: "The X and checkmark are much easier to see now. I was thinking about the theme. I works fine in
dark mode but it's a little too monochromatic. I'd like to try a built in optional color theme for the app. Not a ui redesign,
but a pair of light and dark themes that use pastels for the current design." Built, shown on the emulator, and asked whether
to release; the operator first asked for a signed test build ("Build a signed 1.5.0 APK locally for me to test out."), then:
"The pastels look good. Let's update the readme and its screenshots. Several features have been added along with the themes
since the screenshots were taken. Then go ahead and make 1.5.0 public."

- T13 `8e6c95d` (the orchestrator): `BenchRoles`, the two pastel palettes beside the two neutral ones, `ColourStyle`, the
  theme's `style` parameter; `ThemeContrastTest` over all four. T14 `cc68938`: the gallery's debug host takes `pb.style`. T10
  `5445cd1`: the palette button and menu on the home, the choice kept; `ThemeTest#thePastelChoiceColoursTheAppAndIsKept`,
  `ColourStylesTest`. Three planted faults each failed a case. T00 `c2989e6`: one module's device run may take 12 minutes;
  `684f7c1`: version 1.5.0, versionCode 13. `architecture.md` D-40.
- Gates: four runs. Over the working tree: FAIL (the app's device run cut off at its 8-minute limit; T00's fix), FAIL
  (I-16, an emulator's storage), PASS (14 min 55 s). Over `684f7c1`: PASS (16 min 30 s, 867 JVM tests, every module's device
  cases, both restore checks). Release checks for 1.4.3 then 1.5.0 over it, four PASS lines each, first install time kept;
  `release-check --selftest` 53 of 53.
- The test build: `:app:assembleRelease` from the working tree, signed with the release key, checked as 1.5.0 over 1.4.3 on
  `phone4`, sent to the operator; not the shipped file byte for byte (same size, another hash).
- The pictures: 22 stills and the moving picture retaken on the shipped file, two stills kept, two new; the README gains
  "A look around" and "What's new in 1.5" (`plans/T12-release.md`).
- Decisions made for the operator: the grey behind a picture and the error red are the same in both styles; three hues by
  role (lavender, mint, peach), so mint shows most and peach nowhere yet; the choice is a palette button on the home, not
  in the editor; no "always dark"; the dark scheme's fills lightened after a first look; the window's first-moment
  background left neutral; the README's pictures gathered in one section and the walkthrough let run to 31.6 s.
- Not done: a review round, the tablet and Android 10 smoke passes, TalkBack on the menu, a real tablet. The operator's
  look at the test build was by hand; which device was not said.
- Released as `docs/release/photo-bench-1.5.0.apk` (3,536,703 bytes, SHA-256
  `b637709837f6f39907c7ea17f6727245274027ece463ad54758fb460304e19a3`), tag `photo-bench-v1.5.0`, pushed at the operator's word.

### Version 1.4.3 (2026-12-20)

The operator, after 1.4.2, in three messages: "When joining pictures in a n x n grid the X and checkmark sit on the outer
edge of the joined image. They should appear along the edge of image in the grid being edited."; then "Looking at the
screenshots the X and checkmark may get lost in a busy image. They are a bit thin. Let's try making them
bolder/thicker."; then "The gap adjustment on the join screen is a bit fiddley. It needs fine adjustment controls like
straighten in the crop panel. Also the n.n% (nnpx) goes from one line to using two lines when the gap is 10px+." Shown
each change, and asked whether to release the three as 1.4.3 and push: "Yes".

- T07 `d7c1e25` (the orchestrator): the cut buttons placed on the cut cell's picture, not the whole join; the glyphs drawn
  in `feature/join` at 3.5 units (about 4.1 dp); the gap's value on the Gap line and `GapNudge` (-1 px, +1 px) beside the
  slider. New device cases `JoinCutTest#inAGridTheButtonsSitOnTheCutPicturesEdge` and `JoinGapNudgeTest`; three planted
  faults each failed one, after a fourth (the old 96 dp box at the default font) passed and the test was widened to the
  1.3 font. Version 1.4.3, versionCode 12 (`f05c97e`). Gate over it: PASS (19 min 22 s, 862 JVM tests). Release checks
  for 1.4.2 then 1.4.3 over it, four PASS lines each, first install time kept; `release-check --selftest` 50 of 50.
- Decisions made for the operator: the cut picture's edge in every layout, not only grids; the bolder glyphs only on the
  cut buttons (the shared Close and Check unchanged), still no outline or backing; one output px a gap step, no speeding
  up while held; the value above the slider.
- Not done: a review round, real fingers, the tablet, Android 10, TalkBack, the dark theme, a real device; no new stills.
- Released as `docs/release/photo-bench-1.4.3.apk` (3,518,263 bytes, SHA-256
  `18bb07a14276894bdc1e5e7a41cc8789c46b1c22d1e4cca4e22a68578d88ba62`), tag `photo-bench-v1.4.3`, pushed at the operator's word.

### Version 1.6.0, the blur tool (2026-12-23 and 24, DC-07, DC-08)

**Version 1.6 ended complete with limits the operator approved.** The blur tool is built
and every row BL-1 to BL-8 is shown on emulators by the checks of `architecture.md` §15.4,
except where one of seven limits applies. **Those seven are findings the reviewer marked
as leaving a commitment unmet; the operator accepted each as a limit of 1.6.0 (DC-08) and
they are named first here, not folded into a list:**

| # | Marked unmet, released as a limit | The reviewer's case, in a line | Why it was not repaired |
|---|---|---|---|
| 1 | BL-7 as D-48 reads it: in a file that was resized, straightened or joined, the pixels just outside a Solid's edge can hold an average of what lies just under that edge | A white 4320 px page with a black stripe two columns inside a white Solid's edge, reduced to 512 px: the column beside the Solid reads about 225 for 255 (measured: 72 px, up to 28 levels) | Two repairs built; the second was taken out after the confirmation found three defects in it (D-50, I-18). The right repair is a design change |
| 2 | BL-7: two Solids that overlap by less than about a sixth of a pixel along a very long, nearly upright edge can show a thin line of the picture between them | Two freehand Solids with edges 5,800 px long crossing at a shallow angle; pixel (2009, 5590), 0.05 px inside both (measured: 390 px, up to 143 levels) | Found by the last request the count allowed; no repair without a round |
| 3 | BL-6, BL-8: a join's blur can differ if its reduced copy is rebuilt at another window size between two saves | Two striped 2048 px pictures joined, Pixelate at 1, saved at a window of 2560 px and again at 2048 (by arithmetic: grey 166 against 128) | A change to how a join is flattened |
| 4 | BL-3: a shape placed after an unlocked resize starts stretched | A 1200 px square resized to 600 by 1200, then a Circle: about 106 by 212 px | Areas live on the picture, as marks do |
| 5 | BL-4: after such a resize the rotate handle lags the finger | The same picture, a Bar turned 45 degrees: the handle about 31 degrees behind | The same cause |
| 6 | BL-2, BL-4: a tap in the hollow of a narrow U-shaped outline leaves it selected | A U 40 dp wide with 4 dp arms, tapped in its middle | The small-area touch target it would cut into |
| 7 | BL-4: a freehand area drawn under the Size slider's floor cannot be made smaller than it was drawn, nor, after other edits, smaller than the floor | A 40 px outline on a 4000 px picture, enlarged, another area drawn, then Size moved fully left: 80 px | The floor is the model's, not the tool's |

Nothing of 1.6 has been checked by this run on a real phone or tablet. The signed candidate
was handed to the operator at the checkpoint (A12); their answer released it; what they
tried is not recorded.

| | |
|---|---|
| How it ended | Complete with limits the operator approved. Two design changes: DC-07 (the request, design 6, `photo-bench-design-6`) and DC-08 (the seven limits, `photo-bench-design-7`). No blocker open |
| Closeout written | 2026-12-24 05:21, from the clock. A gate over the closeout commit and the tag come after this commit. **Nothing is pushed:** the operator chose "Release locally, no push" |
| Active time | 11 h 40 min, from 16:46 on 2026-12-23. Not counted: 35 minutes waiting for the design's approval and 21 minutes at the checkpoint. No ceiling was named. The opening guess ("six to ten hours to the candidate") was passed: the candidate the operator was handed came at 11 h 09 min |
| Review | 3 requests of the 3 agreed, all to Codex CLI, `-s read-only`, each answered by `gpt-6.3-astra` as its own header reported; source only, nothing run by it. Round 1: 16 findings (8 COMMITMENT, 8 LESSER). The confirmation: "I would hold the release"; 6 fixed, 3 partly, 7 unchanged and honest as limits; 5 new marked COMMITMENT: 3 in one repair (the growth round a Solid), which was then taken out; 1 in the seam repair's pass on the screen, then narrowed to the file; 1 a remainder in the blur tool. The reserve: the removal clean, finding 1 fixed, one new finding by arithmetic, which a device measurement then confirmed. No round was by another reviewer. Before the rounds, as testing: a first-time user's pass (Opus) that found the Solid leak, and a planted-fault pass (Opus) of eight faults, two of which every case passed |
| Findings, counted once | There from the start: the Solid leak through a blur (the stranger; repaired, D-48, D-49); 16 from round 1, of which 9 were confirmed on a device or in the JVM: 8 repaired (1, 6, 9, 13, 14 and 10 for Size fully; 7 and 8 partly) and 1 measured and left (2); 7 were left unrun as limits (3, 4, 5, 11, 12, 15, 16). Regressions a repair introduced: 4 (the join's reach twice, the stroke, the screen's closed gap), all removed with their repair or by narrowing it; 1 more (the long edge) uncovered by the removal and left. Repairs judged incomplete: 2 (7, 8). Faults in checks: 3 found by the reviewer (two rows repaired, the gallery's watcher left), 3 by the planted-fault pass (closed) |
| Release tag | `photo-bench-v1.6.0`, local |
| Gate | `node scripts/gate.mjs`: PASS over `2520be5` (gate 5, 05:04 to 05:19, 15 min 18 s): 941 JVM tests, 85 script tests, builds, API lint, the release manifest, every device module on three emulators, both restore checks. Before it: gate 1 FAIL and gate 2 FAIL on the gallery's timing case alone (I-17), gate 3 PASS over a tree later changed, gate 4 PASS over the product. The gate over the closeout commit: in the tag's message |
| Release checks | `tools/release-check.mjs` on 1.6.0: four PASS lines (the orchestrator's run); 1.6.0 over 1.5.0 as an update with the first install time kept, and the smoke passes on the tablet and Android 10 emulators, 14 cases each with one skipped by name on Android 10 (T12's runs). The large-JPEG release set (`--arg pb.leak=1`): 0 of 90 rows differ, on the product's code (the orchestrator's run at 04:02). The phone suite: not run; no phone was attached |
| The APK | `docs/release/photo-bench-1.6.0.apk`, 3,631,787 bytes, SHA-256 `e1316b53cad07656466f767c36b04d156fff2ba0df6e936c1a29c5392ad84b70`, built by gate 4 from `c533c05` (product code as of `49dfe6d`), signed with the 1.0.0 key; it is candidate 6, the file the operator was handed. The commits since changed one test file, plans and documents |
| Usage at finish | Session meter 208.32 USD at 05:20 against 1.80 at 16:46, so 206.52 USD for 1.6, main session and subagents; weekly meter 65% (58% at the start); API time 264 minutes. Token counts were not read |
| Build cost | 11 h 40 min active; 23 subagents (18 Opus, 5 Sonnet), 8 resumptions; the orchestrator on `claude-fable-5-2` wrote no product code. Tables in `docs/BUILD.md`, "Build cost" |
| Installed | Nothing new on the machine. Emulators this run started and left running: `phone`, `phone2`, `phone3`, `phone4`, `tablet`, `api29` (stop with `node scripts/emu.mjs down <role>`) |

**Design drift** (`git diff photo-bench-design-6 -- architecture.md`): by DC-08, A3 names
the seven limits. Decisions added after the approval: D-47 (the frost takes its colours from
a softened copy), D-48 (every blur is made from a picture with the Solids painted in; D-42
and D-43 marked incomplete), D-49 (their margin 4, not 2), D-50 (a Solid filled twice in a
saved file; the growth built and taken out), D-51 (the release with limits, locally).
Starting values that moved: the tile's source 1,024 px (2,048 proposed); the weakest
Gaussian 1.2% of the long side (0.8%) and the weakest Pixelate 1.6% (1.2%); a new shape's
size as a share of what is in sight; §14.4's measure for GL-7 (the app's share of the
time, where a fixed 6 s stood). No BL row changed.

**Verified, and how** (emulators; by the orchestrator's own runs unless said).

- BL-1 to BL-5, BL-8: the gate's device cases in `feature/blur` (5), `app` (3 of its 27)
  and `imaging` (5 of its 17), each seen to fail once on a planted fault by its author; a
  planted-fault pass by an agent that wrote none of it; the saved sessions on candidate 6.
- BL-6: screen, region and file compared within a margin on a cropped, straightened,
  flipped and turned document and a join; a Solid on the screen never more covered than in
  the file at the file's own scale.
- BL-7: inside a Solid the saved PNG is its colour exactly (to within the limits above at
  an edge); nothing a Solid hides comes out through a blur beside it: 198 rows in the gate
  (PNG at three strengths, JPEG pages, sideways, mirrored and turned pictures), every one
  reading 0 px in gate 5's log, and 90 on phone-sized JPEGs as a release check, each equal
  to the same page with nothing hidden.
- The older tools: the whole gate, five times; the release check; the smoke passes.

**Not verified.** A real finger, a real phone's frame times, a real tablet; TalkBack on the
new controls; the blur tool on Android 10; HEIC and a real photograph under a Solid's edge;
a join of large JPEGs beside a Solid; a GPU canvas compared pixel for pixel (the device
comparison draws in software); the Size slider on a very small freehand area on a screen;
whether a given strength makes a given text unreadable (the tool says only Solid is sure).

**Decisions made for the operator** are listed above under that heading (version 1.6): the
ones most worth a look are that the Solid leak was repaired inside design 6 without a
question; that the weakest Gaussian and Pixelate were made stronger in polish; that a
faint ripple in a Gaussian over fine stripes ships as a limit; and that a repair of the
fringe was built and then taken out rather than patched a third time.

**Incidents:** I-17 (the gallery's timing case failed two gates on a slower emulator
provider; closed as a check, the cause not found; an account of it by other emulators was
wrong and is withdrawn) and I-18 (a repair ordered too widely and removed; about 1 h 45 min
and most of two review requests).

**Unfinished or uncertain, and what would come next.** The fringe beside a Solid in a
resampled file (limit 1) is the one worth a version of its own: Solids painted into each
picture before it is resampled, as D-48 does for a blur's source. The comment on
`CoverPainter.drawSolid` still says "0.02 px" where a long edge measured 0.075. No check
holds the whole-pixel fill off the screen (it is held by a comment and `AGENTS.md`). A
smoke case that uses the blur tool on Android 10 and the tablet. The two findings of the
stranger's pass on the Remove metadata screen. Why the emulators' storage provider is half
again slower than on 2026-12-19.

**Waiting on the operator:** the push (the tag, the 1.6 commits and the design tags 6 and 7
are local); the row for Photo Bench in the workspace's notes, proposed in the closing
report and not edited by the run.

#### After the release of 1.6.0

- 2026-12-24 05:58 (the clock read 05:58:33), the operator, word for word: "I've been testing, and the blur tool
  works very well. Go ahead and push to main." So: the operator tried 1.6.0 by hand and reports that
  the blur tool works very well (which device, which pictures and what was tried are not said; nothing
  was measured), and asks for the push. No product change, no new version, seen by no round
  because nothing of the product moved. (This entry first said "Done at their word: `main` pushed":
  written before the push was made, and the push was then refused. Corrected at 06:00.)
- 06:00 (the clock read 06:00:56): **the first push was refused, rightly, by the repository's own
  hook**: "pre-push REJECT: refs/heads/main would not fast-forward". GitHub's `main` held one commit
  this machine had never fetched: `ae26193`, "Update README.md", made on GitHub by the operator's
  account on 2026-12-23 at 13:34, three hours before this run began. It changes one word of the
  README's install line ("allow the install scan when Android asks"), the line 1.6 rewrote. The run
  read `git status` at its start and never fetched, so it built 94 commits beside it (incident
  I-19). Nothing was forced and no hook was bypassed. Fetched; merged with a merge commit, `1419785`
  (the tags stay where they are; pushed history is not rewritten and neither are the local commits);
  the one conflict resolved by keeping the 1.6.0 install line with the operator's word in it:
  "... and allow the install scan when Android asks." `docs-check`: 80 links, 29 pictures, all
  resolve.
  The tag `photo-bench-v1.6.0` stays on `de402cf`, over which the whole gate passed (05:22 to
  05:37). On top of it, documents only: the build page's sentence on delivery (`1555bdd`), this
  record (`9f90b5e` and the commit that holds this line), and the merge. Over `9f90b5e`
  `node scripts/gate.mjs --no-device` passed (05:58:41 to 05:59:32, 51 s: 941 JVM tests, 85 script
  tests, the builds, API lint, the release manifest; the emulators had been stopped). It is run
  again over the commit that is pushed; that result and the push's own are in the session's closing
  report, since a line here cannot hold what happens after its commit. To be pushed with `main`: the
  tags `photo-bench-v1.6.0`, `photo-bench-design-6` and `photo-bench-design-7` (annotated,
  reachable from `main`; a release's push has carried its tags since 1.0). The "Waiting on the
  operator" line above is
  answered as to the push; the row in the workspace's notes is still proposed, not written.
