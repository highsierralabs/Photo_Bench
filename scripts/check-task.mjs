// check-task 1.0: one task's check, beside its siblings, in its own build root (plans/T00-foundation.md M3).
//
// USAGE: node scripts/check-task.mjs <id> [--device] [--class <Class[#method]>] [--on <role>]
//        node scripts/check-task.mjs <id> --device --phone-suite-dry-run [--arg key=value ...]
//   (1) the plan set parses, the plan's status printed; (2) deps-check; (3) one isolated Gradle run (.tmp/<id>/b): JVM
//   modules :m:test, Android modules :m:testDebugUnitTest :m:assembleDebug :m:assembleDebugAndroidTest; (4) with --device,
//   each Android module's device tests on the role (default phone; phone2, phone3, phone4, tablet, api29 with --on) under the lease, without @PhoneSuite and @TwoPhase,
//   then each @TwoPhase class through two-phase; with --phone-suite-dry-run only the @PhoneSuite classes, with the
//   --arg pairs; for a plan that owns checks/** (T10), then every checks/*.mjs with --build-root .tmp/<id>/b under the
//   same lease (scripts/lib/external-checks.mjs; not with --class or --phone-suite-dry-run); (5) for T00 also the scripts'
//   own tests (node --test "scripts/test/*.test.mjs"); (6) a summary with every QUALIFY line again.
//        node scripts/check-task.mjs <id> --device --phone-suite-dry-run --release-like [--arg key=value ...] [--on <role>]
//   (1.1, T00 Follow-up 2) the dry run on non-debuggable code: Gradle gets -Ppb.benchRelease=true in its own build root
//   .tmp/<id>/r, builds only the test APKs (libraries :m:assembleReleaseAndroidTest; the app keeps debug), runs no JVM
//   tests, and prints "release-like: non-debuggable test APKs". The PF3 lines are printed as in a normal dry run.
// Exit 0 only when nothing failed; 2 bad usage.

import { spawnSync } from 'node:child_process';
import { existsSync, readdirSync, rmSync } from 'node:fs';
import { join } from 'node:path';
import { realpathSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { ROOT } from './lib/paths.mjs';
import { checkPlans, ownsMatcher, readRun } from './plans-check.mjs';
import { checkTree } from './deps-check.mjs';
import { planModules } from './lib/modules.mjs';
import { DEBUG, RELEASE_LIKE, RELEASE_LIKE_LINE, androidTestApk, androidTestTask, apksIn, buildRootOf, junitResults, moduleBuildDir, rel, runGradle } from './lib/gradle.mjs';
import { runChecks } from './lib/external-checks.mjs';
import { ANN } from './lib/instrument.mjs';
import { Usage, claim, parseArgs, runModuleTests, runTwoPhase, twoPhaseClasses } from './device.mjs';
import { releaseLeases } from './lib/devices.mjs';

export function scriptTests(root = ROOT) {
  const dir = join(root, 'scripts', 'test');
  return readdirSync(dir).filter((f) => f.endsWith('.test.mjs')).sort().map((f) => join('scripts', 'test', f));
}

/** Runs the scripts' own node tests. Returns { ok, summary }. */
export function runScriptTests(log = console.log) {
  const files = scriptTests();
  const r = spawnSync(process.execPath, ['--test', ...files], { cwd: ROOT, encoding: 'utf8' });
  const out = (r.stdout ?? '') + (r.stderr ?? '');
  const counts = Object.fromEntries([...out.matchAll(/^ℹ (tests|pass|fail) (\d+)/gm)].map((m) => [m[1], Number(m[2])]));
  if (r.status !== 0) for (const l of out.split(/\r?\n/).filter((l) => /^not ok|✖|AssertionError|Error:/.test(l)).slice(0, 30)) log(`  node| ${l}`);
  return { ok: r.status === 0, summary: `${counts.pass ?? 0}/${counts.tests ?? 0} script tests passed (${files.map((f) => f.split(/[\\/]/).pop().replace('.test.mjs', '')).join(', ')})` };
}

/** The Gradle tasks of a check: JVM tests, builds and test APKs (DEBUG); only the test APKs (RELEASE_LIKE). Pure. */
export function gradleTasks(modules, fl = DEBUG) {
  if (fl === RELEASE_LIKE) {
    return modules.filter((m) => m.kind !== 'jvm').flatMap((m) => [androidTestTask(m, fl), ...(m.kind === 'application' ? [`${m.path}:assembleDebug`] : [])]);
  }
  return modules.flatMap((m) => (m.kind === 'jvm' ? [`${m.path}:test`] : [`${m.path}:testDebugUnitTest`, `${m.path}:assembleDebug`, `${m.path}:assembleDebugAndroidTest`]));
}

export async function checkTask(task, o, log = console.log) {
  const t0 = Date.now();
  const qualify = [];
  const failures = [];
  const summary = [];
  const say = (l) => {
    log(l);
    if (/^\s*QUALIFY /.test(l)) qualify.push(l.trim());
  };

  // (1) the plans
  const { plans, plan, modules } = planModules(task);
  const problems = checkPlans(plans, ROOT, readRun(ROOT));
  if (!plan) throw new Usage(`no plan for "${task}"`);
  say(`plan ${plan.id}: status ${plan.status}`);
  if (problems.length) {
    for (const p of problems) say(`  plans: ${p}`);
    failures.push(`plans-check: ${problems.length} problem(s)`);
  } else say(`plans: ${plans.length} plans parse, no overlap`);

  // (2) deps-check
  const deps = checkTree(ROOT);
  if (deps.length) {
    for (const d of deps) say(`  deps: ${d}`);
    failures.push(`deps-check: ${deps.length} problem(s)`);
  } else say('deps-check: OK');

  if (modules.length === 0) {
    say(`${plan.id}: no module`);
  } else {
    say(`modules: ${modules.map((m) => `${m.dir} (${m.kind})`).join(', ')}`);
    // (3) one Gradle run
    const fl = o['release-like'] ? RELEASE_LIKE : DEBUG;
    const tasks = gradleTasks(modules, fl);
    if (fl === RELEASE_LIKE) {
      say(RELEASE_LIKE_LINE);
      say('QUALIFY release-like: no JVM tests run; only the test APKs are built');
    }
    say(`gradle (${buildRootOf(task, fl)}): ${tasks.join(' ')}`);
    // Old results would be counted if a compile failed: clear them first.
    for (const m of modules) rmSync(join(moduleBuildDir(task, m.dir, fl), 'test-results'), { recursive: true, force: true });
    const g = await runGradle(task, tasks, { extra: ['--continue'], flavour: fl });
    say(`gradle: ${g.code === 0 ? 'BUILD SUCCESSFUL' : 'BUILD FAILED'} in ${Math.round(g.secs)} s`);
    if (g.code !== 0) failures.push(fl === RELEASE_LIKE ? 'gradle build failed' : 'gradle build or JVM tests failed');
    for (const m of fl === RELEASE_LIKE ? [] : modules) {
      const r = junitResults(task, m.dir);
      if (r.files === 0 || r.tests === 0) say(`QUALIFY no JVM tests in ${m.path}`);
      const line = `${m.dir}: JVM ${r.tests - r.failures - r.errors - r.skipped}/${r.tests} passed${r.skipped ? `, ${r.skipped} skipped` : ''}`;
      summary.push(line);
      for (const f of r.failed) say(`  JVM FAIL ${f}`);
      if (r.failures + r.errors > 0) failures.push(`${m.dir}: ${r.failures + r.errors} JVM test(s) failed`);
    }

    // (4) device tests
    if (o.device && g.code === 0) {
      const role = o.on ?? 'phone';
      const android = modules.filter((m) => m.kind === 'library' || m.kind === 'application');
      // A plan that owns checks/** runs every checks/*.mjs after its device cases, with its own build root (T10).
      const ownsChecks = ownsMatcher(plan)('checks/x.mjs');
      const externalChecks = async (r) => {
        const res = await runChecks({ on: r, task, buildRoot: buildRootOf(task), log: (l) => say(/^\s*QUALIFY /.test(l) ? l : `  ${l}`) });
        const n = (s) => res.results.filter((x) => x.status === s).length;
        summary.push(`checks/: ${n('pass')} passed, ${n('fail') + n('timeout')} failed, ${n('skip')} skipped`);
        if (!res.ok) failures.push('external checks failed');
      };
      if (android.length === 0) say('QUALIFY --device: no Android module in this plan');
      else {
        const { dev, stop } = await claim(role, task);
        try {
          for (const m of android) {
            const apk = androidTestApk(task, m.dir, fl, m.kind);
            const appApk = m.kind === 'application' ? apksIn(join(moduleBuildDir(task, m.dir, fl), 'outputs', 'apk', 'debug'))[0] : null;
            if (!existsSync(join(ROOT, m.dir, 'src', 'androidTest'))) {
              // A test APK with no androidTest sources may hold no test runner at all (contracts does not): nothing to run.
              say(`QUALIFY no device tests in ${m.path} (no src/androidTest)`);
              summary.push(`${m.dir}: device 0/0 (no src/androidTest)`);
              continue;
            }
            if (!apk) {
              say(`QUALIFY no device tests in ${m.path} (no test APK)`);
              continue;
            }
            const args = Object.fromEntries(o.arg ?? []);
            say(`device ${m.dir} on ${role}${o['phone-suite-dry-run'] ? ' (@PhoneSuite dry run)' : ''}${fl === RELEASE_LIKE ? ` (release-like: ${rel(apk)})` : ''}:`);
            const p = await runModuleTests(dev, {
              task, module: m, apk, appApk, className: o.class, args,
              annotation: o['phone-suite-dry-run'] ? ANN.PhoneSuite : undefined,
              notAnnotation: o['phone-suite-dry-run'] ? undefined : [ANN.PhoneSuite, ANN.TwoPhase],
              log: (l) => say(/^\s*(QUALIFY|FAIL)/.test(l) ? l.replace(/^QUALIFY no device tests$/, `QUALIFY no device tests in ${m.path}`) : l),
            });
            const passed = p.cases.filter((c) => c.status === 'pass').length;
            let line = `${m.dir}: device ${passed}/${p.cases.length} passed`;
            if (!p.ok) failures.push(`${m.dir}: device tests failed`);
            if (!o['phone-suite-dry-run'] && !o.class) {
              const classes = await twoPhaseClasses(dev, p.facts.package, p.facts.runner);
              for (const cls of classes) {
                const r = await runTwoPhase(dev, { apk, cls, args, log: say });
                if (!r.ok) failures.push(`${m.dir}: two-phase ${cls} failed`);
              }
              if (classes.length) line += `, two-phase ${classes.length} class(es)`;
            }
            summary.push(line);
          }
          if (ownsChecks && !o['phone-suite-dry-run'] && !o.class) await externalChecks(role);
        } finally {
          stop();
          releaseLeases(task);
        }
      }
    } else if (o.device) say('QUALIFY --device skipped: the build failed');
  }

  // (5) T00 runs the scripts' own tests
  if (plan.id === 'T00-foundation') {
    const s = runScriptTests(say);
    say(`scripts: ${s.summary}`);
    summary.push(`scripts: ${s.summary}`);
    if (!s.ok) failures.push('script tests failed');
  }

  // (6) the summary
  log('');
  log(`== check-task ${task}: ${Math.round((Date.now() - t0) / 1000)} s`);
  for (const s of summary) log(`  ${s}`);
  for (const q of qualify) log(`  ${q}`);
  for (const f of failures) log(`  FAIL ${f}`);
  log(failures.length ? `CHECK FAIL ${task}` : `CHECK PASS ${task}`);
  return failures.length ? 1 : 0;
}

async function main(argv) {
  try {
    const o = parseArgs(argv);
    const task = o._[0];
    if (!task || !/^T\d\d/.test(task)) throw new Usage('node scripts/check-task.mjs <id> [--device] [--class <Class[#method]>] [--on <role>] [--phone-suite-dry-run [--release-like]] [--arg key=value ...]');
    if (o['phone-suite-dry-run'] && !o.device) throw new Usage('--phone-suite-dry-run needs --device');
    if (o['release-like'] && !o['phone-suite-dry-run']) throw new Usage('--release-like goes with --device --phone-suite-dry-run');
    if (o.on === 'real-phone') throw new Usage('check-task runs on emulators; the real phone is device-suite.mjs --phone');
    return await checkTask(task, o);
  } catch (e) {
    if (e instanceof Usage) {
      console.error(`usage: ${e.message}`);
      return 2;
    }
    console.error(`check-task: ${e.stack ?? e.message}`);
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
