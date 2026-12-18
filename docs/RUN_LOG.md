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

## Design changes

Requests to change something under "What is agreed" in architecture.md. One row each, and
a section below the table for each.

| Id | Raised | Agreed item | What | State | Design tag after |
|---|---|---|---|---|---|

None so far.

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

## Incidents

Things that went wrong with the run itself, not with the build. Added when they happen.

| Id | When | What happened | What it cost | How it stands |
|---|---|---|---|---|
| I-03 | 2026-12-18 01:29 | The `phone2` emulator's process ended in the middle of a gate run, after five modules' device cases had passed on it; the restore check then failed with "the home did not appear" and the gate reported FAIL. No crash record was found in the emulator's log or the Windows application log; 26 GB of memory was free. Cause not known | One gate run (7 min 23 s) | The emulator was started again and the gate passed on the unchanged tree (01:38). The gate names a device that stops answering, so the failure was not read as a product fault |
| I-02 | 2026-12-17, between 16:47 and 17:04 | The prototype agent, after a failed `adb push` (Git Bash had rewritten the device path), ran a `find` over the phone's shell-visible storage to make sure no photo had landed in the wrong place. Its output listed file names from the phone's own camera folder into the agent's session. Names only: no contents, no EXIF, nothing written to any file | No data left the machine beyond the agent's own model context; no file holds the names | Later briefs say to check only the folder the task itself wrote to. The path rewriting is recorded in `AGENTS.md` (`MSYS_NO_PATHCONV`) |
| I-01 | 2026-12-17 16:48 | `sdkmanager --version`, run to confirm the command-line tools install, turned out to be a wrapper for Google's new `android` CLI, which on that first call unpacked itself into the user's `.android` folder, showed its terms notice and, by its own statement, collects usage data (commands and flags, no parameters) unless `--no-metrics` is passed. One call went out without the flag | Nothing lost. One usage record of a version query may have been sent to Google | Every later call passes `--no-metrics`; `AGENTS.md` says so. The CLI's files in `.android` are left for the operator to keep or remove |

## Resumptions

| When | By | From what state |
|---|---|---|

## Closeout

Not yet written.
