// drive 1.0: what a script that drives the installed app from outside needs (plans/T00-foundation.md, the T00 follow-up;
// T10's checks/*.mjs). Emulators only: real-phone is refused here (its allow-list has no `input` or `am kill`).
//
// A check is run as: node checks/<name>.mjs --on <role> --task <id> --build-root <dir>   (see scripts/lib/README.md)
// Exit 0 pass, 1 fail, 3 skipped (say why on the last line); every line it prints is passed through; QUALIFY lines are
// repeated in the caller's summary.

import { spawnSync } from 'node:child_process';
import { mkdirSync, writeFileSync } from 'node:fs';
import { dirname, isAbsolute, join, relative, resolve } from 'node:path';
import { ROOT, adbPath } from './paths.mjs';
import { EMULATOR_ROLES, PACKAGE_PREFIX, acquireLease, adbSync, deviceFor, keepLease, readLease, releaseLeases } from './devices.mjs';
import { apkFacts } from './instrument.mjs';
import { apksIn } from './gradle.mjs';
import { deviceShell, installApk as installChecked } from '../device.mjs';

/** The app's package name (the debug build's applicationId). */
export const APP_PACKAGE = PACKAGE_PREFIX;

const LEASE_DIR = join(ROOT, '.tmp', 'device-lease');

/**
 * The check's arguments: { on, task, buildRoot (absolute) }. Throws an Error naming what is missing. Pure apart from
 * resolving buildRoot against ROOT.
 */
export function parseCheckArgs(argv) {
  const o = {};
  for (let i = 0; i < argv.length; i++) {
    const k = argv[i];
    if (k === '--on' || k === '--task' || k === '--build-root') {
      const v = argv[++i];
      if (v === undefined || v.startsWith('--')) throw new Error(`${k} needs a value`);
      o[k === '--build-root' ? 'buildRoot' : k.slice(2)] = v;
    } else throw new Error(`unknown argument "${k}" (a check takes --on <role> --task <id> --build-root <dir>)`);
  }
  for (const k of ['on', 'task', 'buildRoot']) if (!o[k]) throw new Error(`missing --${k === 'buildRoot' ? 'build-root' : k}`);
  if (!EMULATOR_ROLES.includes(o.on)) throw new Error(`--on must be an emulator role (${EMULATOR_ROLES.join(', ')})`);
  o.buildRoot = isAbsolute(o.buildRoot) ? o.buildRoot : resolve(ROOT, o.buildRoot);
  return o;
}

/**
 * Resolves the role's device and takes task's lease on it (waiting as device.mjs does), renewing it while the check
 * runs. Returns { dev, release }. release() stops renewing and gives the lease back, unless task already held it when
 * claimRole was called (a check run by the gate or check-task under their lease): then that holder keeps it.
 */
export async function claimRole(role, task, { waitMin, log = console.log } = {}) {
  if (!EMULATOR_ROLES.includes(role)) throw new Error(`claimRole: "${role}" is not an emulator role`);
  const dev = deviceFor(role);
  const before = readLease(LEASE_DIR, role);
  const heldAlready = !!before && before.task === task && before.expires > Date.now();
  await acquireLease(role, task, { log, ...(waitMin !== undefined ? { waitMin } : {}) });
  const stop = keepLease(role, task);
  let done = false;
  const release = () => {
    if (done) return;
    done = true;
    stop();
    if (!heldAlready) releaseLeases(task);
  };
  return { dev, release };
}

/** Runs one shell command on the device (argv as for `adb shell`), checked against the emulator rules. { code, stdout, stderr }. */
export function shell(dev, argv, { timeout = 120_000 } = {}) {
  return deviceShell(dev, argv.map(String), { timeout });
}

/** Installs an APK of this build (`install -r -t`); refuses another package. Returns { package, ... } from the APK. */
export function install(dev, apk) {
  return installChecked(dev, apk, { retry: true, log: console.log });
}

/** The package an APK declares. */
export function packageOf(apk) {
  return apkFacts(apk).package;
}

/**
 * The app's debug APK in an isolated build root (`<buildRoot>/app/outputs/apk/debug/*.apk`), or null when it has not
 * been built there. buildRoot is absolute or relative to ROOT (e.g. ".tmp/gate/b").
 */
export function appDebugApk(buildRoot, moduleDir = 'app') {
  const root = isAbsolute(buildRoot) ? buildRoot : resolve(ROOT, buildRoot);
  return apksIn(join(root, moduleDir, 'outputs', 'apk', 'debug'))[0] ?? null;
}

function underTmp(p) {
  const r = relative(join(ROOT, '.tmp'), resolve(p));
  return r && !r.startsWith('..') && !isAbsolute(r);
}

/** A PNG screenshot of the device to file, which must be under .tmp/. Returns { width, height, file }. */
export function screenshot(dev, file) {
  if (!underTmp(file)) throw new Error('a screenshot goes under .tmp/');
  const r = spawnSync(adbPath(), ['-s', dev.serial, 'exec-out', 'screencap', '-p'], { maxBuffer: 256 * 1024 * 1024, timeout: 60_000 });
  const png = r.stdout;
  if (r.status !== 0 || !png || png.length < 24 || png[0] !== 0x89) throw new Error('screencap gave no PNG');
  mkdirSync(dirname(resolve(file)), { recursive: true });
  writeFileSync(file, png);
  return { width: png.readUInt32BE(16), height: png.readUInt32BE(20), file: resolve(file) };
}

/** The UI hierarchy as uiautomator's XML (a string), through a scratch file under /data/local/tmp/photobench-. */
export function dumpUi(dev) {
  const remote = `/data/local/tmp/photobench-ui-${process.pid}.xml`;
  try {
    const d = shell(dev, ['uiautomator', 'dump', remote], { timeout: 60_000 });
    if (!/dumped to/i.test(d.stdout + d.stderr)) throw new Error(`uiautomator dump failed: ${(d.stdout + d.stderr).trim().split(/\r?\n/).pop()}`);
    const c = adbSync(['-s', dev.serial, 'exec-out', 'cat', remote], { timeout: 60_000 });
    if (c.code !== 0 || !c.stdout.includes('<hierarchy')) throw new Error('could not read the UI dump');
    return c.stdout;
  } finally {
    shell(dev, ['rm', '-f', remote]);
  }
}

/** Starts the app's launcher activity (`monkey -p <pkg> -c LAUNCHER 1`, the only way that needs no activity name). */
export function launchApp(dev, pkg = APP_PACKAGE) {
  if (!(pkg === PACKAGE_PREFIX || pkg.startsWith(PACKAGE_PREFIX + '.'))) throw new Error(`refused: launch of ${pkg}`);
  return shell(dev, ['monkey', '-p', pkg, '-c', 'android.intent.category.LAUNCHER', '1']);
}

/** Home, then `am kill` of the package: the system's process death of a backgrounded app (PL-4). */
export function backgroundAndKill(dev, pkg = APP_PACKAGE) {
  if (!(pkg === PACKAGE_PREFIX || pkg.startsWith(PACKAGE_PREFIX + '.'))) throw new Error(`refused: am kill of ${pkg}`);
  shell(dev, ['input', 'keyevent', '3']);
  return shell(dev, ['am', 'kill', pkg]);
}

/** The pid of the package's process, or null when it is not running. */
export function pidOf(dev, pkg = APP_PACKAGE) {
  const r = shell(dev, ['pidof', pkg]);
  const pid = r.stdout.trim().split(/\s+/)[0];
  return pid ? Number(pid) : null;
}
