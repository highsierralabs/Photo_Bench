# Repository governance

This repository follows the git governance baseline, version 1.1
(https://github.com/highsierralabs/Git_Governance/blob/main/BASELINE.md). Its thirteen
rules and its rules for parallel work apply as written. This page records the settings
it leaves open and anything this repository adds. A repository that runs parallel work
on task branches adds three rows: worktree location, task branch names, and whether
task branches are pushed.

| Setting | Value |
|---|---|
| Branch cycle | Direct commits on `main` |
| Who commits, and when | Only when the operator asks, since the release (tag `photo-bench-v1.0.0`, 2026-12-18). Until then the orchestrating agent of the go-claude-go run committed each finished unit on its own, at the operator's standing request; that request ended with the release. For version 1.1 (DC-01) the operator asked again on 2026-12-18: the orchestrator committed each finished unit and pushed at the 1.1.0 release (tag `photo-bench-v1.1.0`), and that request ended there. For version 1.2 (DC-02) the operator asked again the same afternoon: the orchestrator committed each finished unit and pushed at the 1.2.0 release (tag `photo-bench-v1.2.0`), and that request ended there. For version 1.3 (DC-04) the operator asked again the same evening: the orchestrator committed each finished unit and pushed at the 1.3.0 release (tag `photo-bench-v1.3.0`), and that request ended there. On 2026-12-19 the operator asked for one more change and said yes to releasing and pushing it as 1.3.1 (tag `photo-bench-v1.3.1`), and later the same day for two more as 1.3.2 (tag `photo-bench-v1.3.2`), then for one more as 1.3.3 (tag `photo-bench-v1.3.3`), and with going public for 1.3.4 (tag `photo-bench-v1.3.4`). For version 1.4 (DC-06) the operator's approval of design 5 was a standing request to commit each finished unit and push at the 1.4.0 release (tag `photo-bench-v1.4.0`); it ended there. 1.4.1 (tag `photo-bench-v1.4.1`), 1.4.2 (tag `photo-bench-v1.4.2`), 1.4.3 (tag `photo-bench-v1.4.3`) and 1.5.0 (tag `photo-bench-v1.5.0`, the Pastel colours) were released and pushed at the operator's word. For version 1.6 (DC-07) the operator's approval of design 6 on 2026-12-23 was a standing request to commit each finished unit, with nothing pushed before their answer at a checkpoint; at the checkpoint on 2026-12-24 (DC-08) they asked for the release locally, with no push (tag `photo-bench-v1.6.0`, local), and that request ended there. Commits are again on request only, and the commits and tags of 1.6 stay unpushed until the operator asks |
| Commit unit | One finished plan milestone or task |
| Id scheme | The subject opens with what the commit belongs to: `T05: ` or `T05 M2: ` for a plan's work, `RUN: ` for the run's own files (the design, the brief, the run log, the governance files; listed in `plans/README.md`). Enforced by `commit-msg` |
| Attribution | Off |
| Tag scheme | `photo-bench-design-<n>` for the approved design and each approved revision of it; `photo-bench-vX.Y.Z` for releases. Annotated, never moved |
| Line endings | LF-normalized (`* text=auto eol=lf`); pictures, the release APK and the Gradle wrapper jar marked binary |
| Gate command | `node scripts/gate.mjs` (built by T00), with `node scripts/plans-check.mjs --unowned` as its first member. Before T00 has built the gate: `node scripts/plans-check.mjs --unowned` alone |
| Who pushes, and when | During the first build, the orchestrator, to the repository `highsierralabs/Photo_Bench` (private until 2026-12-19, public since, DC-05), at milestones and at the release, as the brief settled in advance (`docs/BRIEF.md`, section 2). After the release: only when the operator asks |
| A push publishes | Yes: the repository is public under the MIT License since 2026-12-19 (DC-05); before that it was treated as yes, so the tree stayed fit to publish |
| Gate-then-amend | Off |
| Parallel work | Shared tree. Each plan's `owns` list is its set of paths; the orchestrator holds RUN's |

## Hooks

The hooks live in `.githooks/` and are switched on once per clone:

    git config core.hooksPath .githooks

They validate only. They never stage, write or commit.

## Additions

- Every change goes through the plan that owns its path (`plans/`, one owner per path,
  checked by `node scripts/plans-check.mjs --unowned`).
- The design in `architecture.md` changes only as its "What is agreed" section says.
- The operator's test photos are never copied into this folder, committed or pushed, and
  nothing taken from them (EXIF values, thumbnails, screenshots that show them) goes into
  a tracked file (`docs/BRIEF.md`, section 5).
- The signing keystore and its passwords live outside the repository and are never
  tracked (`docs/BRIEF.md`, section 7).
- No device serial is written into a tracked file (baseline rule 12); a check that needs
  one reads it from `adb` at run time.
