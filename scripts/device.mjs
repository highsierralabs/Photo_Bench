// device 1.0: everything a task does on a device, by role, under a lease (plans/T00-foundation.md §4.8, M2, M3).
//
// USAGE (roles: phone, phone2, phone3, phone4, tablet, api29, real-phone; --task <id> or PB_TASK for every command but list and release):
//   node scripts/device.mjs list
//   node scripts/device.mjs shot --on <role> --task <id> --out <file.png>
//   node scripts/device.mjs host <id> --on <role> [--module <dir>] [--extra key=value ...] [--no-build]
//   node scripts/device.mjs input --on <role> --task <id> tap <x> <y> | swipe <x1> <y1> <x2> <y2> <ms>
//                                 | longpress <x> <y> <ms> | path "<x>,<y>,<t>;..."
//   node scripts/device.mjs install|uninstall --on <role> --task <id> <apk|package>
//   node scripts/device.mjs shell --on <role> --task <id> -- <args...>
//   node scripts/device.mjs push|pull --on <role> --task <id> <from> <to>    (remote paths under /data/local/tmp/photobench-)
//   node scripts/device.mjs rm --on <role> --task <id> <remote path>
//   node scripts/device.mjs instrument --on <role> --task <id> --module <dir> [--class C[#m]] [--annotation A]
//                                 [--not-annotation A[,B]] [--arg key=value ...] [--no-restart] [--no-build]
//   node scripts/device.mjs two-phase --on <role> --task <id> --module <dir> --class <Class> [--no-restart] [--no-build]
//   node scripts/device.mjs release <id>
// Exit 0 pass, 1 fail, 2 bad usage. No output carries a device serial.

import { spawnSync } from 'node:child_process';
import { existsSync, mkdirSync, writeFileSync } from 'node:fs';
import { dirname, isAbsolute, relative, resolve } from 'node:path';
import { realpathSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { ROOT, adbPath, aapt2Path } from './lib/paths.mjs';
import {
  PACKAGE_PREFIX, REMOTE_PREFIX, ROLES, acquireLease, adbSync, describe, deviceFor, keepLease, ownPackage, releaseLeases,
  resolveDevices, shellAllowed, underPrefix,
} from './lib/devices.mjs';
import { ANN, adbAsync, apkFacts, instrumentArgs, parseInstrument, twoPhase } from './lib/instrument.mjs';
import { androidTestApk, apksIn, moduleBuildDir, rel, runGradle } from './lib/gradle.mjs';
import { planModules, readModules } from './lib/modules.mjs';

export class Usage extends Error {}

/** Parses "--flag value", repeated "--extra/--arg k=v", boolean flags, and "--" rest. */
export function parseArgs(argv) {
  const o = { _: [], extra: [], arg: [], rest: null };
  const bools = new Set(['--no-restart', '--no-build', '--window', '--device', '--phone-suite-dry-run', '--no-device', '--smoke', '--phone', '--selftest', '--release-like']);
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a === '--') { o.rest = argv.slice(i + 1); break; }
    if (bools.has(a)) { o[a.slice(2)] = true; continue; }
    if (a === '--extra' || a === '--arg') {
      const v = argv[++i];
      if (!v || !v.includes('=')) throw new Usage(`${a} needs key=value`);
      o[a.slice(2)].push([v.slice(0, v.indexOf('=')), v.slice(v.indexOf('=') + 1)]);
      continue;
    }
    if (a.startsWith('--')) {
      const v = argv[++i];
      if (v === undefined) throw new Usage(`${a} needs a value`);
      o[a.slice(2)] = v;
      continue;
    }
    o._.push(a);
  }
  return o;
}

/** Quotes one argument for the device's sh. */
export function shq(a) {
  const s = String(a);
  return /^[A-Za-z0-9_@%+=:,./#-]+$/.test(s) ? s : `'${s.replace(/'/g, `'\\''`)}'`;
}

function taskOf(o) {
  const t = o.task ?? process.env.PB_TASK;
  if (!t) throw new Usage('this command needs --task <id> (or PB_TASK)');
  return t;
}

function roleOf(o) {
  if (!o.on || !ROLES.includes(o.on)) throw new Usage(`--on <role> is one of ${ROLES.join(', ')}`);
  return o.on;
}

/** Resolves the role's device and takes the task's lease on it. Returns { dev, stop }. */
export async function claim(role, task, { waitMin } = {}) {
  const dev = deviceFor(role);
  await acquireLease(role, task, waitMin !== undefined ? { waitMin } : {});
  const stop = keepLease(role, task);
  return { dev, stop };
}

const adbS = (dev, args, opts) => adbSync(['-s', dev.serial, ...args], opts);
const shellLine = (argv) => argv.map(shq).join(' ');

/** Runs a shell command on the device after checking it against the role's rules. */
export function deviceShell(dev, argv, opts) {
  const ok = shellAllowed(dev.role, argv);
  if (!ok.ok) throw new Error(`refused on ${dev.role}: ${ok.reason}`);
  return adbS(dev, ['shell', shellLine(argv)], opts);
}

function insideRepo(p) {
  const r = relative(ROOT, resolve(p));
  return !r.startsWith('..') && !isAbsolute(r);
}

// ---------------------------------------------------------------- commands

export function cmdList() {
  const devices = resolveDevices({ confirm: false });
  if (devices.length === 0) console.log('no devices attached');
  for (const d of devices) console.log(describe(d));
  return 0;
}

export async function cmdShot(o) {
  const role = roleOf(o); const task = taskOf(o);
  if (!o.out) throw new Usage('shot needs --out <file.png>');
  if (role === 'real-phone' && insideRepo(o.out)) throw new Usage('a real-phone screenshot goes outside the repository');
  if (role !== 'real-phone' && !rel(resolve(o.out)).startsWith('.tmp/')) throw new Usage('an emulator screenshot goes under .tmp/');
  const { dev, stop } = await claim(role, task);
  try {
    const ok = shellAllowed(dev.role, ['screencap', '-p']);
    if (!ok.ok) throw new Error(ok.reason);
    const r = spawnSync(adbPath(), ['-s', dev.serial, 'exec-out', 'screencap', '-p'], { maxBuffer: 256 * 1024 * 1024, timeout: 60_000 });
    const png = r.stdout;
    if (r.status !== 0 || !png || png.length < 8 || png[0] !== 0x89) throw new Error('screencap gave no PNG');
    mkdirSync(dirname(resolve(o.out)), { recursive: true });
    writeFileSync(o.out, png);
    const w = png.readUInt32BE(16), h = png.readUInt32BE(20);
    console.log(`shot: ${role} ${w}x${h} -> ${role === 'real-phone' ? '(outside the repository)' : rel(resolve(o.out))}`);
    return 0;
  } finally { stop(); }
}

/** Builds a module's test APK (and the app's APK for app) in the task's isolated run. Returns { apk, appApk }. */
export async function buildTestApk(task, module, { log = console.log } = {}) {
  const tasks = [`${module.path}:assembleDebugAndroidTest`];
  if (module.kind === 'application') tasks.push(`${module.path}:assembleDebug`);
  log(`building ${tasks.join(' ')} in .tmp/${task}/b`);
  const g = await runGradle(task, tasks, { quiet: true });
  if (g.code !== 0) {
    const tail = g.out.split(/\r?\n/).filter((l) => /error|e: |wrong|FAILED|failed/i.test(l)).slice(0, 30);
    for (const l of tail) log(`  gradle| ${l}`);
    throw new Error(`Gradle failed building ${module.dir}'s test APK`);
  }
  const apk = androidTestApk(task, module.dir);
  if (!apk) throw new Error(`no test APK for ${module.dir}`);
  const appApk = module.kind === 'application' ? apksIn(`${moduleBuildDir(task, module.dir)}/outputs/apk/debug`)[0] : null;
  return { apk, appApk };
}

export function installApk(dev, apk, { retry = false, log = console.log } = {}) {
  const facts = apkFacts(apk);
  if (!ownPackage(facts.package)) throw new Error(`refused: ${facts.package} is not one of this build's packages`);
  let r = adbS(dev, ['install', '-r', '-t', apk], { timeout: 180_000 });
  if (!/Success/.test(r.stdout) && retry) {
    log(`QUALIFY retry: install of ${facts.package} (${(r.stdout + r.stderr).trim().split(/\r?\n/).pop()})`);
    r = adbS(dev, ['install', '-r', '-t', apk], { timeout: 180_000 });
  }
  if (!/Success/.test(r.stdout)) throw new Error(`install of ${facts.package} failed: ${(r.stdout + r.stderr).trim().split(/\r?\n/).pop()}`);
  return facts;
}

/**
 * installApk without blocking Node while adb copies the APK (the gate installs on several devices at once). Same rules,
 * same retry, same errors.
 */
export async function installApkAsync(dev, apk, { retry = false, log = console.log } = {}) {
  const facts = apkFacts(apk);
  if (!ownPackage(facts.package)) throw new Error(`refused: ${facts.package} is not one of this build's packages`);
  const once = () => adbAsync(['-s', dev.serial, 'install', '-r', '-t', apk], { timeout: 180_000 });
  let r = await once();
  if (!/Success/.test(r.out) && retry) {
    log(`QUALIFY retry: install of ${facts.package} (${r.out.trim().split(/\r?\n/).pop()})`);
    r = await once();
  }
  if (!/Success/.test(r.out)) throw new Error(`install of ${facts.package} failed: ${r.timedOut ? 'timed out' : r.out.trim().split(/\r?\n/).pop()}`);
  return facts;
}

function moduleByDir(dir) {
  const m = readModules().find((x) => x.dir === dir);
  if (!m) throw new Usage(`no module "${dir}"`);
  if (m.kind !== 'library' && m.kind !== 'application') throw new Usage(`${dir} is not an Android module`);
  return m;
}

/** The module a task's host or tests run from: --module, else the plan's only Android module. */
function moduleFor(task, o) {
  if (o.module) return moduleByDir(o.module);
  const { plan, modules } = planModules(task);
  if (!plan) throw new Usage(`no plan for ${task}; pass --module <dir>`);
  const android = modules.filter((m) => m.kind === 'library' || m.kind === 'application');
  if (android.length !== 1) throw new Usage(`${task} has ${android.length} Android modules (${android.map((m) => m.dir).join(', ') || 'none'}); pass --module <dir>`);
  return android[0];
}

export async function cmdHost(o) {
  const task = o._[1];
  if (!task) throw new Usage('host needs the task id: host <id> --on <role>');
  const role = roleOf(o);
  const module = moduleFor(task, o);
  const { apk } = o['no-build'] ? { apk: androidTestApk(task, module.dir) } : await buildTestApk(task, module);
  if (!apk) throw new Error('no test APK built yet');
  const { dev, stop } = await claim(role, task);
  try {
    const facts = installApk(dev, apk, { retry: true });
    const component = `${facts.package}/${module.namespace}.DebugHostActivity`;
    const readyBefore = countReady(dev);
    const argv = ['am', 'start', '-W', '-S', '-n', component];
    for (const [k, v] of o.extra) argv.push('--es', k, v);
    const r = deviceShell(dev, argv, { timeout: 60_000 });
    if (/Error|Exception/.test(r.stdout + r.stderr)) {
      console.log((r.stdout + r.stderr).trim());
      throw new Error(`am start of ${component} failed`);
    }
    const t0 = Date.now();
    while (Date.now() - t0 < 20_000 && countReady(dev) <= readyBefore) await new Promise((res) => setTimeout(res, 500));
    const ready = countReady(dev) > readyBefore;
    console.log(`host: ${component} started on ${role}${ready ? '; PB_HOST ready' : '; QUALIFY no "PB_HOST ready" line within 20 s'}`);
    return 0;
  } finally { stop(); }
}

function countReady(dev) {
  const r = adbS(dev, ['logcat', '-d', '-s', 'PB_HOST:I'], { timeout: 20_000 });
  return (r.stdout.match(/PB_HOST\s*:\s*ready/g) ?? []).length;
}

/** The shell command for an input gesture. Pure. Returns { argv?, script?, qualify? }. */
export function inputCommand(words) {
  const [kind, ...n] = words;
  const num = (x) => {
    const v = Number(x);
    if (!Number.isFinite(v)) throw new Usage(`"${x}" is not a number`);
    return Math.round(v);
  };
  if (kind === 'tap' && n.length === 2) return { argv: ['input', 'tap', num(n[0]), num(n[1])] };
  if (kind === 'swipe' && n.length === 5) return { argv: ['input', 'swipe', ...n.map(num)] };
  if (kind === 'longpress' && n.length === 3) return { argv: ['input', 'swipe', num(n[0]), num(n[1]), num(n[0]), num(n[1]), num(n[2])] };
  if (kind === 'path' && n.length === 1) {
    const pts = n[0].split(';').filter(Boolean).map((p) => p.split(',').map(num));
    if (pts.length < 2 || pts.some((p) => p.length !== 3)) throw new Usage('path needs two or more "x,y,t" points');
    for (let i = 1; i < pts.length; i++) if (pts[i][2] < pts[i - 1][2]) throw new Usage('path times must not go backwards');
    const parts = [];
    pts.forEach(([x, y, t], i) => {
      if (i > 0) {
        const gap = (t - pts[i - 1][2]) / 1000;
        if (gap > 0) parts.push(`sleep ${gap.toFixed(3)}`);
      }
      parts.push(`input motionevent ${i === 0 ? 'DOWN' : 'MOVE'} ${x} ${y}`);
    });
    const [lx, ly] = pts[pts.length - 1];
    parts.push(`input motionevent UP ${lx} ${ly}`);
    return { script: parts.join('; '), qualify: 'QUALIFY path timing: each "input motionevent" call itself takes some 100 ms or more, so the offsets are lower bounds' };
  }
  throw new Usage('input tap <x> <y> | swipe <x1> <y1> <x2> <y2> <ms> | longpress <x> <y> <ms> | path "<x>,<y>,<t>;..."');
}

export async function cmdInput(o) {
  const role = roleOf(o); const task = taskOf(o);
  const c = inputCommand(o._.slice(1));
  if (role === 'real-phone') {
    // input is not on the real phone's allow-list (M2): gestures there come from the instrumented tests' InputInjector.
    throw new Error('refused on real-phone: input is not on the allow-list');
  }
  const { dev, stop } = await claim(role, task);
  try {
    const r = c.argv ? deviceShell(dev, c.argv.map(String)) : adbS(dev, ['shell', c.script], { timeout: 120_000 });
    if (r.code !== 0) throw new Error(`input failed: ${(r.stdout + r.stderr).trim()}`);
    if (c.qualify) console.log(c.qualify);
    console.log(`input: ${o._[1]} on ${role}`);
    return 0;
  } finally { stop(); }
}

export async function cmdInstall(o, uninstall) {
  const role = roleOf(o); const task = taskOf(o);
  const what = o._[1];
  if (!what) throw new Usage(`${uninstall ? 'uninstall' : 'install'} needs ${uninstall ? 'a package' : 'an APK'}`);
  const { dev, stop } = await claim(role, task);
  try {
    if (!uninstall) {
      const f = installApk(dev, what);
      console.log(`installed ${f.package} on ${role}`);
      return 0;
    }
    if (!ownPackage(what)) throw new Error(`refused: ${what} is not one of this build's packages`);
    const r = adbS(dev, ['uninstall', what]);
    console.log(`uninstall ${what} on ${role}: ${r.stdout.trim() || r.stderr.trim()}`);
    return /Success/.test(r.stdout) ? 0 : 1;
  } finally { stop(); }
}

export async function cmdShell(o) {
  const role = roleOf(o); const task = taskOf(o);
  if (!o.rest || o.rest.length === 0) throw new Usage('shell needs -- <args...>');
  const { dev, stop } = await claim(role, task);
  try {
    const r = deviceShell(dev, o.rest, { timeout: 600_000 });
    process.stdout.write(r.stdout);
    process.stderr.write(r.stderr);
    return r.code;
  } finally { stop(); }
}

export async function cmdPushPull(o, kind) {
  const role = roleOf(o); const task = taskOf(o);
  const [, a, b] = o._;
  if (kind === 'rm') {
    if (!a || !underPrefix(a)) throw new Usage(`rm takes a remote path under ${REMOTE_PREFIX}`);
  } else {
    if (!a || !b) throw new Usage(`${kind} <from> <to>`);
    const remote = kind === 'push' ? b : a;
    if (!underPrefix(remote)) throw new Usage(`the remote path must be under ${REMOTE_PREFIX}`);
    if (kind === 'pull' && role === 'real-phone') throw new Usage('pull is refused on real-phone');
  }
  const { dev, stop } = await claim(role, task);
  try {
    const r = kind === 'rm' ? deviceShell(dev, ['rm', '-rf', a]) : adbS(dev, [kind, a, b], { timeout: 600_000 });
    if (r.code !== 0) throw new Error(`${kind} failed: ${(r.stdout + r.stderr).trim().split(/\r?\n/).pop()}`);
    console.log(`${kind}: done on ${role}`);
    return 0;
  } finally { stop(); }
}

/**
 * Installs and runs one module's tests on a claimed device; prints cases, report lines and QUALIFY lines. Returns the
 * parse (with .ok). Used by check-task, the gate and device-suite as well.
 */
export async function runModuleTests(dev, { task, module, apk, appApk, className, annotation, notAnnotation, args = {}, noRestart = false, log = console.log, retryInstall = true }) {
  if (appApk) await installApkAsync(dev, appApk, { retry: retryInstall, log });
  const facts = await installApkAsync(dev, apk, { retry: retryInstall, log });
  const argv = instrumentArgs({ testPackage: facts.package, runner: facts.runner ?? undefined, className, annotation, notAnnotation, args, noRestart });
  const ok = shellAllowed(dev.role, argv);
  if (!ok.ok) throw new Error(ok.reason);
  const r = await adbAsync(['-s', dev.serial, 'shell', shellLine(argv)]);
  const p = parseInstrument(r.out, { timedOut: r.timedOut });
  for (const c of p.cases) log(`  ${c.status.padEnd(10)} ${c.cls.split('.').pop()}#${c.test}`);
  for (const c of p.cases.filter((x) => x.status === 'failure' || x.status === 'error')) {
    log(`  --- ${c.cls.split('.').pop()}#${c.test}`);
    for (const l of (c.stack ?? '').split(/\r?\n/).slice(0, 12)) log(`      ${l}`);
  }
  for (const l of p.reports) log(l);
  for (const q of p.qualify) log(q);
  for (const why of p.reasons) log(`  FAIL ${why}`);
  return { ...p, ok: !p.failed, facts, module: module.dir };
}

/** The @TwoPhase classes a test APK holds (a log-only run). */
export async function twoPhaseClasses(dev, testPackage, runner) {
  const argv = instrumentArgs({ testPackage, runner, annotation: ANN.TwoPhase, logOnly: true });
  const r = await adbAsync(['-s', dev.serial, 'shell', shellLine(argv)]);
  const p = parseInstrument(r.out, { timedOut: r.timedOut });
  return [...new Set(p.cases.map((c) => c.cls))];
}

export async function runTwoPhase(dev, { apk, cls, args = {}, log = console.log, noRestart = false }) {
  const facts = apkFacts(apk);
  const target = facts.targetPackage ?? facts.package;
  if (!ownPackage(target)) throw new Error(`refused: am kill of ${target}`);
  const run = (argv) => {
    // On real-phone, `input` and `am kill` are not on the allow-list: two-phase runs on emulators only.
    const ok = shellAllowed(dev.role, argv.map(String));
    if (!ok.ok) throw new Error(`refused on ${dev.role}: ${ok.reason}`);
    return adbAsync(['-s', dev.serial, 'shell', shellLine(argv.map(String))]);
  };
  const res = await twoPhase({ run, testPackage: facts.package, targetPackage: target, cls, runner: facts.runner ?? undefined, args, log, noRestart });
  for (const s of res.steps) if (s.parsed) for (const l of s.parsed.reports) log(l);
  log(`two-phase ${cls.split('.').pop()}: ${res.ok ? 'PASS' : `FAIL (${res.why})`}`);
  return res;
}

export async function cmdInstrument(o) {
  const role = roleOf(o); const task = taskOf(o);
  const module = moduleFor(task, o);
  const built = o['no-build'] ? { apk: androidTestApk(task, module.dir), appApk: null } : await buildTestApk(task, module);
  const { dev, stop } = await claim(role, task);
  try {
    const args = Object.fromEntries(o.arg);
    const p = await runModuleTests(dev, {
      task, module, apk: built.apk, appApk: built.appApk, className: o.class, annotation: o.annotation,
      notAnnotation: o['not-annotation'], args, noRestart: !!o['no-restart'],
    });
    console.log(`instrument ${module.dir} on ${role}: ${p.ok ? 'PASS' : 'FAIL'} (${p.cases.filter((c) => c.status === 'pass').length} passed, ${p.cases.length} cases)`);
    return p.ok ? 0 : 1;
  } finally { stop(); }
}

export async function cmdTwoPhase(o) {
  const role = roleOf(o); const task = taskOf(o);
  if (!o.class) throw new Usage('two-phase needs --class <Class>');
  const module = moduleFor(task, o);
  const built = o['no-build'] ? { apk: androidTestApk(task, module.dir), appApk: null } : await buildTestApk(task, module);
  const { dev, stop } = await claim(role, task);
  try {
    if (built.appApk) installApk(dev, built.appApk, { retry: true });
    installApk(dev, built.apk, { retry: true });
    const cls = o.class.includes('.') ? o.class : `${module.namespace}.${o.class}`;
    const res = await runTwoPhase(dev, { apk: built.apk, cls, args: Object.fromEntries(o.arg), noRestart: !!o['no-restart'] });
    return res.ok ? 0 : 1;
  } finally { stop(); }
}

export async function main(argv) {
  let o;
  try {
    o = parseArgs(argv);
    const cmd = o._[0];
    switch (cmd) {
      case 'list': return cmdList();
      case 'shot': return await cmdShot(o);
      case 'host': return await cmdHost(o);
      case 'input': return await cmdInput(o);
      case 'install': return await cmdInstall(o, false);
      case 'uninstall': return await cmdInstall(o, true);
      case 'shell': return await cmdShell(o);
      case 'push': case 'pull': case 'rm': return await cmdPushPull(o, cmd);
      case 'instrument': return await cmdInstrument(o);
      case 'two-phase': return await cmdTwoPhase(o);
      case 'release': {
        if (!o._[1]) throw new Usage('release <id>');
        const r = releaseLeases(o._[1]);
        console.log(r.length ? `released ${r.join(', ')}` : 'no lease held');
        return 0;
      }
      default: throw new Usage('device.mjs list | shot | host | input | install | uninstall | shell | push | pull | rm | instrument | two-phase | release (see the head of scripts/device.mjs)');
    }
  } catch (e) {
    if (e instanceof Usage) {
      console.error(`usage: ${e.message}`);
      return 2;
    }
    console.error(`device.mjs: ${e.message}`);
    return 1;
  }
}

function isMain() {
  try {
    return realpathSync(process.argv[1]).toLowerCase() === realpathSync(fileURLToPath(import.meta.url)).toLowerCase();
  } catch {
    return false;
  }
}

if (isMain()) process.exit(await main(process.argv.slice(2)));
