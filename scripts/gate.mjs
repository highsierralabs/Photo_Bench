// gate 1.1: the whole check (architecture.md §6, plans/T00-foundation.md M7). The orchestrator's, not a task's.
//
// USAGE: node scripts/gate.mjs [--no-device]
// Members, in order, each timed: (1) plans-check --unowned; (2) deps-check and the scripts' own tests; (3) every JVM unit
// test in one isolated run (.tmp/gate/b, --continue); (4) the debug and release builds and every assembleDebugAndroidTest;
// (5) the API lint: :app:lintRelease and the pure modules' lint (scripts/lib/lint-core.mjs); (6) checkReleaseManifest on
// the release APK; (7) the device suite on the phone AVD (started and stopped by the gate if it was not running; lease as
// task "gate"): each Android module's test APK without @PhoneSuite and @TwoPhase, then the @TwoPhase classes; (8) the
// external checks: every checks/*.mjs (scripts/lib/external-checks.mjs) on the phone AVD under the gate's lease, with
// --build-root .tmp/gate/b, 5 minutes each ("QUALIFY no external checks" when there are none).
// --no-device skips (7) and (8) with QUALIFY lines. No test is retried; a failed install is retried once, with a QUALIFY line.
// OUTPUT: each member's verdict and time, every QUALIFY line again, the total time; GATE PASS or GATE FAIL.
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
import { listChecks, runChecks } from './lib/external-checks.mjs';
import { runLintCore } from './lib/lint-core.mjs';
import { checkReleaseManifest } from './lib/manifest-check.mjs';
import { ANN } from './lib/instrument.mjs';
import { acquireLease, deviceFor, keepLease, releaseLeases } from './lib/devices.mjs';
import { runModuleTests, runTwoPhase, twoPhaseClasses } from './device.mjs';
import { runScriptTests } from './check-task.mjs';
import { down as emuDown, running as emuRunning, up as emuUp } from './emu.mjs';

const ID = 'gate';
export const BUDGET_SECS = 10 * 60;

export function fmt(secs) {
  const s = Math.round(secs);
  return s >= 60 ? `${Math.floor(s / 60)}m${String(s % 60).padStart(2, '0')}s` : `${s}s`;
}

/** The closing block: one line per member, every QUALIFY again, the total, the verdict. Pure. */
export function summarize(members, qualify, totalSecs, budgetSecs = BUDGET_SECS) {
  const lines = ['', '== gate summary'];
  for (const m of members) lines.push(`  ${m.ok ? 'pass' : 'FAIL'}  (${fmt(m.secs).padStart(6)})  ${m.name}${m.note ? `: ${m.note}` : ''}`);
  const q = [...qualify];
  if (totalSecs > budgetSecs) q.push(`QUALIFY over budget: ${fmt(totalSecs)} > ${fmt(budgetSecs)}`);
  for (const l of q) lines.push(`  ${l}`);
  lines.push(`  total ${fmt(totalSecs)}`);
  const ok = members.every((m) => m.ok);
  lines.push(ok ? 'GATE PASS' : 'GATE FAIL');
  return { ok, text: lines.join('\n') };
}

async function main(argv) {
  const noDevice = argv.includes('--no-device');
  if (argv.some((a) => a !== '--no-device')) {
    console.error('usage: node scripts/gate.mjs [--no-device]');
    return 2;
  }
  const t0 = Date.now();
  const members = [];
  const qualify = [];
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
    // The phone AVD and the gate's lease on it are held across both device members; the gate stops the AVD at the end
    // only if it started it.
    let started = false;
    let upOk = true;
    if (!emuRunning('phone')) {
      const u = await emuUp('phone', { log: (l) => say(`  ${l}`) });
      upOk = u.ok;
      started = u.started;
    }
    let stop = () => {};
    try {
      let dev = null;
      let noDev = 'the phone AVD did not start';
      if (upOk) {
        try {
          dev = deviceFor('phone');
          await acquireLease('phone', ID, { log: (l) => say(`  ${l}`) });
          stop = keepLease('phone', ID);
        } catch (e) {
          dev = null;
          noDev = e.message;
        }
      }

      await member('device suite on the phone AVD', async () => {
        if (!dev) return { ok: false, note: noDev };
        let ok = true;
        const notes = [];
        for (const m of android) {
          if (!existsSync(join(ROOT, m.dir, 'src', 'androidTest'))) {
            say(`QUALIFY no device tests in ${m.path} (no src/androidTest)`);
            continue;
          }
          const apk = androidTestApk(ID, m.dir);
          const appApk = m.kind === 'application' ? apksIn(join(moduleBuildDir(ID, m.dir), 'outputs', 'apk', 'debug'))[0] : null;
          if (!apk) { ok = false; say(`  FAIL no test APK for ${m.dir}`); continue; }
          say(`  ${m.dir}:`);
          const p = await runModuleTests(dev, {
            task: ID, module: m, apk, appApk, notAnnotation: [ANN.PhoneSuite, ANN.TwoPhase],
            log: (l) => say(/^QUALIFY no device tests$/.test(l) ? `QUALIFY no device tests in ${m.path}` : l),
          });
          if (!p.ok) ok = false;
          const classes = await twoPhaseClasses(dev, p.facts.package, p.facts.runner);
          for (const cls of classes) {
            const r = await runTwoPhase(dev, { apk, cls, log: say });
            if (!r.ok) ok = false;
          }
          notes.push(`${m.dir} ${p.cases.filter((c) => c.status === 'pass').length}/${p.cases.length}${classes.length ? ` +${classes.length} two-phase` : ''}`);
        }
        return { ok, note: notes.join(', ') || 'no device tests' };
      });

      await member('external checks (checks/*.mjs)', async () => {
        if (listChecks().length === 0) {
          say('QUALIFY no external checks');
          return { ok: true, note: 'none' };
        }
        if (!dev) return { ok: false, note: noDev };
        const r = await runChecks({ on: 'phone', task: ID, buildRoot: buildRootOf(ID), log: (l) => say(/^\s*QUALIFY /.test(l) ? l : `  ${l}`) });
        const count = (s) => r.results.filter((x) => x.status === s).length;
        return { ok: r.ok, note: `${count('pass')} passed, ${count('fail') + count('timeout')} failed, ${count('skip')} skipped` };
      });
    } finally {
      stop();
      releaseLeases(ID);
      if (started) await emuDown('phone', { log: (l) => say(`  ${l}`) });
    }
  }

  const total = (Date.now() - t0) / 1000;
  const s = summarize(members, qualify, total);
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
