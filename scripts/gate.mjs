// gate 1.3: the whole check (architecture.md §6, plans/T00-foundation.md M7). The orchestrator's, not a task's.
//
// USAGE: node scripts/gate.mjs [--no-device] [--serial]
// Members, in order, each timed: (1) plans-check --unowned; (2) deps-check and the scripts' own tests; (3) every JVM unit
// test in one isolated run (.tmp/gate/b, --continue); (4) the debug and release builds and every assembleDebugAndroidTest;
// (5) the API lint: :app:lintRelease and the pure modules' lint (scripts/lib/lint-core.mjs); (6) checkReleaseManifest on
// the release APK; (7) the device suite: each Android module's test APK without @PhoneSuite and @TwoPhase, then that
// APK's @TwoPhase classes; (8) the external checks: every checks/*.mjs (scripts/lib/external-checks.mjs), with
// --build-root .tmp/gate/b, 5 minutes each ("QUALIFY no external checks" when there are none).
// (7) and (8) run on three phone AVDs at once, phone, phone2 and phone3 (1.3, M17): each module and each check on one of
// them, split by their last known times (scripts/lib/device-queues.mjs; .tmp/gate/times.json, written after each run).
// Each AVD is started and stopped by the gate if it was not running, under the gate's lease (task "gate"). phone is
// waited for; phone2 and phone3 are extras: for each that cannot be had the others take its work, with a QUALIFY line
// naming it and how many queues ran. --serial runs on phone alone on purpose. A failure on any device fails the gate; a
// device that stops answering fails the rest of its queue, each item with a line.
// --no-device skips (7) and (8) with QUALIFY lines. No test is retried; a failed install is retried once, with a QUALIFY line.
// OUTPUT: each member's verdict and time (with several devices the device suite's time is the device phase's wall time and the
// checks ran beside it), each device's queue, every QUALIFY line again, the total time; GATE PASS or GATE FAIL.
// Exit 0 pass, 1 fail, 2 bad usage.

import { spawnSync } from 'node:child_process';
import { existsSync, rmSync } from 'node:fs';
import { join } from 'node:path';
import { realpathSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { ROOT } from './lib/paths.mjs';
import { checkTree } from './deps-check.mjs';
import { readModules } from './lib/modules.mjs';
import { androidTestApk, apksIn, buildRootOf, junitResults, moduleBuildDir, runGradle } from './lib/gradle.mjs';
import { checkName, closingLine, listChecks, runCheck } from './lib/external-checks.mjs';
import { runLintCore } from './lib/lint-core.mjs';
import { checkReleaseManifest } from './lib/manifest-check.mjs';
import { ANN } from './lib/instrument.mjs';
import { acquireLease, adbSync, deviceFor, keepLease, releaseLeases } from './lib/devices.mjs';
import { GATE_ROLES, absenceLines, deviceMembers, planQueues, qualifyLines, queueLines, readWeights, runQueues, writeTimes } from './lib/device-queues.mjs';
import { runModuleTests, runTwoPhase, twoPhaseClasses } from './device.mjs';
import { runScriptTests } from './check-task.mjs';
import { down as emuDown, running as emuRunning, up as emuUp } from './emu.mjs';

const ID = 'gate';
export const BUDGET_SECS = 10 * 60;

export function fmt(secs) {
  const s = Math.round(secs);
  return s >= 60 ? `${Math.floor(s / 60)}m${String(s % 60).padStart(2, '0')}s` : `${s}s`;
}

/** The closing block: one line per member, the info lines, every QUALIFY again, the total, the verdict. Pure. */
export function summarize(members, qualify, totalSecs, budgetSecs = BUDGET_SECS, info = []) {
  const lines = ['', '== gate summary'];
  for (const m of members) lines.push(`  ${m.ok ? 'pass' : 'FAIL'}  (${fmt(m.secs).padStart(6)})  ${m.name}${m.note ? `: ${m.note}` : ''}`);
  for (const l of info) lines.push(`  ${l}`);
  const q = [...qualify];
  if (totalSecs > budgetSecs) q.push(`QUALIFY over budget: ${fmt(totalSecs)} > ${fmt(budgetSecs)}`);
  for (const l of q) lines.push(`  ${l}`);
  lines.push(`  total ${fmt(totalSecs)}`);
  const ok = members.every((m) => m.ok);
  lines.push(ok ? 'GATE PASS' : 'GATE FAIL');
  return { ok, text: lines.join('\n') };
}

const TIMES_FILE = join(ROOT, '.tmp', 'gate', 'times.json');

/** Does the device still answer? (asked after a failed item, to tell a failed test from a device that went away) */
function answers(dev) {
  const r = adbSync(['-s', dev.serial, 'shell', 'getprop', 'sys.boot_completed'], { timeout: 15_000 });
  return r.code === 0 && r.stdout.trim() === '1';
}

/** Runs one device item on dev: a module's test APK and its @TwoPhase classes, or one external check. */
async function runDeviceItem(dev, item, log) {
  if (item.kind === 'check') {
    const r = await runCheck(item.file, { on: dev.role, task: ID, buildRoot: buildRootOf(ID), log: (l) => log(/^\s*QUALIFY /.test(l) ? l : `  ${l}`) });
    const close = closingLine(r);
    log(/^QUALIFY /.test(close) ? close : `  ${close}`);
    return { ok: r.status === 'pass' || r.status === 'skip', check: r.status, note: r.status };
  }
  const m = item.module;
  const apk = androidTestApk(ID, m.dir);
  const appApk = m.kind === 'application' ? apksIn(join(moduleBuildDir(ID, m.dir), 'outputs', 'apk', 'debug'))[0] : null;
  if (!apk) {
    log(`  FAIL no test APK for ${m.dir}`);
    return { ok: false, note: `${m.dir} no test APK` };
  }
  const p = await runModuleTests(dev, {
    task: ID, module: m, apk, appApk, notAnnotation: [ANN.PhoneSuite, ANN.TwoPhase],
    log: (l) => log(/^QUALIFY no device tests$/.test(l) ? `QUALIFY no device tests in ${m.path}` : l),
  });
  let ok = p.ok;
  const classes = await twoPhaseClasses(dev, p.facts.package, p.facts.runner);
  for (const cls of classes) {
    const r = await runTwoPhase(dev, { apk, cls, log });
    if (!r.ok) ok = false;
  }
  return { ok, note: `${m.dir} ${p.cases.filter((c) => c.status === 'pass').length}/${p.cases.length}${classes.length ? ` +${classes.length} two-phase` : ''}` };
}

async function main(argv) {
  const noDevice = argv.includes('--no-device');
  const serial = argv.includes('--serial');
  if (argv.some((a) => a !== '--no-device' && a !== '--serial')) {
    console.error('usage: node scripts/gate.mjs [--no-device] [--serial]');
    return 2;
  }
  const t0 = Date.now();
  const members = [];
  const qualify = [];
  const info = [];
  const say = (l) => {
    console.log(l);
    if (/^\s*QUALIFY /.test(l)) qualify.push(l.trim());
  };
  const member = async (name, body) => {
    const s = Date.now();
    console.log(`\n-- ${name}`);
    let r;
    try {
      r = await body();
    } catch (e) {
      say(`  FAIL ${e.message}`);
      r = { ok: false, note: e.message };
    }
    members.push({ name, ok: r.ok, note: r.note, secs: (Date.now() - s) / 1000 });
    return r;
  };

  const modules = readModules().filter((m) => !m.lintOnly);
  const android = modules.filter((m) => m.kind === 'library' || m.kind === 'application');

  await member('plans-check --unowned', () => {
    const r = spawnSync(process.execPath, ['scripts/plans-check.mjs', '--unowned'], { cwd: ROOT, encoding: 'utf8' });
    const lines = (r.stdout ?? '').split(/\r?\n/);
    for (const l of lines.filter((l) => /^(unowned|overlap|plans\/|FAIL|dependency)/.test(l))) say(`  ${l}`);
    return { ok: r.status === 0, note: lines.filter(Boolean).pop() };
  });

  await member('deps-check and the scripts\' tests', () => {
    const f = checkTree(ROOT);
    for (const l of f) say(`  ${l}`);
    const s = runScriptTests(say);
    return { ok: f.length === 0 && s.ok, note: `${f.length ? `${f.length} rule failure(s); ` : 'R1 to R8 OK; '}${s.summary}` };
  });

  await member('JVM unit tests', async () => {
    const tasks = modules.map((m) => (m.kind === 'jvm' ? `${m.path}:test` : `${m.path}:testDebugUnitTest`));
    for (const m of modules) rmSync(join(moduleBuildDir(ID, m.dir), 'test-results'), { recursive: true, force: true });
    const g = await runGradle(ID, tasks, { extra: ['--continue'], quiet: true });
    let total = 0, failed = 0;
    for (const m of modules) {
      const r = junitResults(ID, m.dir);
      total += r.tests;
      failed += r.failures + r.errors;
      if (r.tests === 0) say(`QUALIFY no JVM tests in ${m.path}`);
      for (const f of r.failed) say(`  JVM FAIL ${f}`);
    }
    if (g.code !== 0) for (const l of g.out.split(/\r?\n/).filter((l) => /^e: |FAILED|What went wrong/.test(l)).slice(0, 20)) say(`  gradle| ${l}`);
    return { ok: g.code === 0 && failed === 0, note: `${total - failed}/${total} passed` };
  });

  await member('debug, release and test APK builds', async () => {
    const tasks = [':app:assembleDebug', ':app:assembleRelease', ...android.map((m) => `${m.path}:assembleDebugAndroidTest`)];
    const g = await runGradle(ID, tasks, { quiet: true });
    if (/Photo Bench: release unsigned \(no keystore found\)/.test(g.out)) say('QUALIFY release unsigned (no keystore found)');
    if (g.code !== 0) for (const l of g.out.split(/\r?\n/).filter((l) => /^e: |FAILED|What went wrong|error:/.test(l)).slice(0, 20)) say(`  gradle| ${l}`);
    return { ok: g.code === 0, note: `${tasks.length} tasks` };
  });

  await member('API lint (NewApi, minSdk 29)', async () => {
    const g = await runGradle(ID, [':app:lintRelease'], { quiet: true });
    const appErrors = [...new Set(g.out.split(/\r?\n/).filter((l) => /Error: .*\[NewApi\]/.test(l)))];
    const core = await runLintCore(ID);
    for (const l of [...appErrors, ...core.errors]) say(`  ${l.trim()}`);
    return { ok: g.code === 0 && core.code === 0, note: `app ${g.code === 0 ? 'clean' : 'FAILED'} (${fmt(g.secs)}), core modules ${core.code === 0 ? 'clean' : 'FAILED'} (${fmt(core.secs)})` };
  });

  await member('release manifest', () => {
    const dir = join(moduleBuildDir(ID, 'app'), 'outputs', 'apk', 'release');
    const apk = apksIn(dir)[0];
    if (!apk) return { ok: false, note: 'no release APK' };
    const r = checkReleaseManifest(apk);
    for (const f of r.failures) say(`  FAIL ${f}`);
    for (const q of r.qualify) say(q);
    return { ok: r.ok, note: `permissions: ${r.facts.permissions.join(', ') || 'none'}; min ${r.facts.min}, target ${r.facts.target}` };
  });

  if (noDevice) {
    say('QUALIFY device suite skipped (--no-device)');
    say('QUALIFY external checks skipped (--no-device)');
  } else {
    // The device members (each module's test APK with its @TwoPhase classes, and each external check) run on the phone
    // AVDs of GATE_ROLES at once, split by their last known times; with --serial, or when only one can be had, on one
    // alone, in the old order. The gate holds its lease on each device across the whole device phase and stops
    // at the end only an AVD it started itself.
    console.log(`\n-- device suite and external checks${serial ? ' (--serial)' : ''}`);
    const wanted = serial ? ['phone'] : GATE_ROLES;
    const started = [];
    const stops = [];
    const devs = {};
    const missing = [];
    try {
      const ups = await Promise.all(wanted.map(async (role) => {
        if (emuRunning(role)) return { role, ok: true };
        const u = await emuUp(role, { log: (l) => say(`  ${l}`) });
        if (u.started) started.push(role);
        return { role, ok: u.ok };
      }));
      for (const u of ups) {
        if (!u.ok) { missing.push({ role: u.role, why: 'the AVD did not start' }); continue; }
        try {
          const dev = deviceFor(u.role);
          // phone: wait for the lease as before; the others are extras: a short wait, then run without the one.
          await acquireLease(u.role, ID, { log: (l) => say(`  ${l}`), waitMin: u.role === 'phone' ? 20 : 1 });
          stops.push(keepLease(u.role, ID));
          devs[u.role] = dev;
        } catch (e) {
          missing.push({ role: u.role, why: e.message });
        }
      }
      const roles = wanted.filter((r) => devs[r]);
      for (const l of absenceLines(wanted, missing)) say(l);

      const items = [];
      for (const m of android) {
        if (!existsSync(join(ROOT, m.dir, 'src', 'androidTest'))) {
          say(`QUALIFY no device tests in ${m.path} (no src/androidTest)`);
          continue;
        }
        items.push({ key: m.dir, kind: 'module', label: m.dir, module: m });
      }
      const checkFiles = listChecks();
      for (const f of checkFiles) items.push({ key: `check:${checkName(f)}`, kind: 'check', label: checkName(f), file: f });

      if (roles.length === 0) {
        const why = missing.map((m) => `${m.role}: ${m.why}`).join('; ') || 'no phone AVD';
        for (const m of missing) say(`  no ${m.role}: ${m.why}`);
        members.push({ name: 'device suite on the phone AVD', ok: false, secs: 0, note: why });
        members.push(checkFiles.length ? { name: 'external checks (checks/*.mjs)', ok: false, secs: 0, note: why } : { name: 'external checks (checks/*.mjs)', ok: true, secs: 0, note: 'none' });
        if (!checkFiles.length) say('QUALIFY no external checks');
      } else {
        const weights = readWeights(TIMES_FILE);
        const queues = planQueues(items, roles, weights);
        for (const q of queues) console.log(`  plan ${q.role}: ${q.items.map((i) => i.label).join(', ') || 'nothing'} (about ${fmt(q.load)})`);
        const run = await runQueues(queues, {
          items,
          runItem: (role, item, log) => runDeviceItem(devs[role], item, log),
          alive: (role) => answers(devs[role]),
          log: (l) => console.log(l),
        });
        writeTimes(TIMES_FILE, run.results);
        for (const q of qualifyLines(run.results)) qualify.push(q);
        for (const m of deviceMembers(run, { roles, hasChecks: checkFiles.length > 0 })) members.push(m);
        if (!checkFiles.length) {
          say('QUALIFY no external checks');
          members.push({ name: 'external checks (checks/*.mjs)', ok: true, secs: 0, note: 'none' });
        }
        for (const l of queueLines(run.queues, fmt)) info.push(l);
      }
    } finally {
      for (const s of stops) s();
      releaseLeases(ID);
      for (const role of started) await emuDown(role, { log: (l) => say(`  ${l}`) });
    }
  }

  const total = (Date.now() - t0) / 1000;
  const s = summarize(members, qualify, total, BUDGET_SECS, info);
  console.log(s.text);
  return s.ok ? 0 : 1;
}

function isMain() {
  try {
    return realpathSync(process.argv[1]).toLowerCase() === realpathSync(fileURLToPath(import.meta.url)).toLowerCase();
  } catch {
    return false;
  }
}

if (isMain()) process.exit(await main(process.argv.slice(2)));
