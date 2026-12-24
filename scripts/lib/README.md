# scripts/lib

Shared code of the scripts in `scripts/` (Node 24, no dependencies; T00 owns it). This page is for
one reader: whoever writes a **check that drives the installed app from outside**, a
`checks/<name>.mjs` script (T10's folder: restore after process death, PL-4, and anything else an
instrumented test cannot do because `am instrument` force-stops or restarts the package).

## How a check is called

```
node checks/<name>.mjs --on <role> --task <id> --build-root <dir>
```

- Working folder: the repository root. `--build-root` is the isolated Gradle build root of the
  caller (`.tmp/gate/b` from the gate, `.tmp/<id>/b` from `check-task <id> --device`); the app's
  debug APK is already built there. `--on` is an emulator role (`phone`, `phone2` or `phone3` from
  the gate; the task's `--on`, default `phone`, from check-task).
- Exit **0** pass, **1** fail, **3** skipped: print why on the last line (the runner repeats it as
  `QUALIFY external check <name> skipped: <that line>`). Any other exit is a fail.
- Every line it prints (stdout and stderr) is passed through as it comes. A line starting
  `QUALIFY` is repeated in the caller's summary: say there what a pass does not cover.
- Time limit: 5 minutes a check; then it is killed and failed.
- Who runs them: `node scripts/gate.mjs` (member "external checks", after the device suite, under
  the gate's lease on whichever of `phone`, `phone2` and `phone3` it put the check on) and
  `node scripts/check-task.mjs <id> --device` for a plan that owns `checks/**` (after its device cases, under the task's lease). Both run every `checks/*.mjs` at the
  folder's top level, in name order. A helper module a check imports must therefore not end in
  `.mjs` at that level: put helpers in `checks/lib/`.
- The runner is `external-checks.mjs` (`listChecks`, `runCheck`, `runChecks`).

## What a check may import

Only `scripts/lib/drive.mjs` (and Node's own modules). Its exports:

| Export | What it does |
|---|---|
| `parseCheckArgs(process.argv.slice(2))` | `{ on, task, buildRoot }`, buildRoot absolute; throws on anything else, and on a role that is not an emulator |
| `claimRole(role, task)` | Resolves the role's device and takes the task's lease (waits like `device.mjs`); returns `{ dev, release }`. Call `release()` in a `finally`. When the caller already holds the lease for that task (the gate, check-task), `release()` leaves it held |
| `shell(dev, argv)` | One `adb shell` command, checked against the emulator rules (no `reboot`, no uninstalling another package): `input tap/swipe/keyevent/text`, `am start/kill/force-stop`, `monkey`, `pidof`, `content`, `settings`... Returns `{ code, stdout, stderr }` |
| `install(dev, apk)` | `install -r -t` of one of this build's APKs (retried once); returns the APK's facts (`package`, ...) |
| `appDebugApk(buildRoot)` | `<buildRoot>/app/outputs/apk/debug/*.apk`, or null (then exit 3 saying the app was not built) |
| `packageOf(apk)` | The package an APK declares |
| `APP_PACKAGE` | `com.highsierralabs.photobench` |
| `launchApp(dev)` | Starts the app's launcher activity (`monkey -p <pkg> -c LAUNCHER 1`) |
| `backgroundAndKill(dev)` | Home, then `am kill <pkg>`: the system's process death of a backgrounded app |
| `pidOf(dev)` | The app's process id, or null when it is not running (to prove the kill happened) |
| `screenshot(dev, file)` | PNG to a file under `.tmp/` (refused elsewhere); returns `{ width, height, file }` |
| `dumpUi(dev)` | `uiautomator dump` as an XML string (Compose text appears as `text="..."` on the nodes; give elements a `testTag` and `testTagsAsResourceId` to find them as `resource-id`) |

Rules that still hold: emulators only (`real-phone` is refused), never a bare `adb`, never a
device serial, a machine name or a home path in output, screenshots under `.tmp/<task>/` only,
and uninstall nothing but this build's packages.

## Observed

- On a freshly booted emulator a "System UI isn't responding" dialog can sit over the screen
  (phone4's first boot, 2026-12-17): a check that reads the screen should look for
  `isn't responding` in `dumpUi` and press its "Wait" button (`shell(dev, ['input', 'tap', x, y])`)
  before it starts.
