// device-suite 1.0: the release checks outside the gate (architecture.md §6, plans/T00-foundation.md M8).
//
// USAGE: node scripts/device-suite.mjs --avd tablet --smoke | --avd api29 --smoke | --phone [--release-like]
//        (--smoke also takes --module <dir>, repeatable: only those modules are built and run)
//   --avd <role> --smoke  starts the emulator if needed, builds the test APK of every Android module whose androidTest
//                         sources hold an @Smoke case (the others are named as not built) in .tmp/suite/b, runs each one's
//                         @Smoke cases (never @PhoneSuite), then stops the emulator if it started it. A failed build
//                         says which module(s) failed.
//   --phone               the operator's Pixel 9 Pro XL. Absent: "SKIPPED phone suite: no Pixel 9 Pro XL attached", exit 3.
//                         The photo folder is PHOTO_BENCH_TEST_PHOTOS, else photos.dir in local.test.properties; with none
//                         (or an empty one) the @PhoneSuite classes run without photoDir (QUALIFY no test photo folder).
//                         Otherwise its top-level .jpg/.jpeg/.png/.webp/.heic files are pushed to
//                         /data/local/tmp/photobench-photos (logged as "name WxH" from the container header only), every
//                         module's @PhoneSuite classes run with -e photoDir, PF1 and OUT4 lines are printed as written and
//                         each PF3 line is judged. In a finally (Ctrl-C too) the folder is removed and checked gone, the
//                         test packages the suite installed are uninstalled, and "photos removed from the phone: yes" is
//                         printed. Never a pull, never a screenshot on the phone.
//   --phone --release-like (1.2, T00 Follow-up 2) the same, with the libraries' test APKs built non-debuggable
//                         (-Ppb.benchRelease=true, :m:assembleReleaseAndroidTest) in .tmp/suite/r, after the line
//                         "release-like: non-debuggable test APKs"; PF3 lines judged as before.
// Exit 0 pass, 1 fail, 2 bad usage, 3 skipped (saying why).

import { existsSync, openSync, readFileSync, readSync, closeSync, readdirSync, statSync } from 'node:fs';
// (1.1, the T00 follow-up: --smoke builds only the modules whose androidTest sources hold an @Smoke case, and a failed
// build names the module(s) that failed.)
import { join } from 'node:path';
import { realpathSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { ROOT } from './lib/paths.mjs';
import { readModules } from './lib/modules.mjs';
import { DEBUG, RELEASE_LIKE, RELEASE_LIKE_LINE, androidTestApk, androidTestTask, apksIn, buildRootOf, moduleBuildDir, runGradle } from './lib/gradle.mjs';
import { ANN } from './lib/instrument.mjs';
import { EMULATOR_ROLES, acquireLease, adbSync, deviceFor, keepLease, releaseLeases } from './lib/devices.mjs';
import { deviceShell, runModuleTests } from './device.mjs';
import { judgePf3 } from './lib/pf3.mjs';
import { pictureSize } from './lib/picture-size.mjs';
import { down as emuDown, running as emuRunning, up as emuUp } from './emu.mjs';

const ID = 'suite';
export const REMOTE_PHOTOS = '/data/local/tmp/photobench-photos';
export const PHOTO_EXT = /\.(jpe?g|png|webp|heic)$/i;

/** The photo folder: PHOTO_BENCH_TEST_PHOTOS, else photos.dir in local.test.properties; null when neither. Pure apart from reading that file. */
export function photoFolder(env = process.env, root = ROOT) {
  if (env.PHOTO_BENCH_TEST_PHOTOS) return env.PHOTO_BENCH_TEST_PHOTOS;
  const f = join(root, 'local.test.properties');
  if (!existsSync(f)) return null;
  const m = /^\s*photos\.dir\s*[=:]\s*(.*?)\s*$/m.exec(readFileSync(f, 'utf8'));
  return m ? m[1].replace(/\\(.)/g, '$1') : null;
}

/** The pictures at the folder's top level, by name. */
export function photoNames(dir) {
  if (!dir || !existsSync(dir)) return [];
  return readdirSync(dir).filter((n) => PHOTO_EXT.test(n) && statSync(join(dir, n)).isFile()).sort();
}

function headOf(file, n = 512 * 1024) {
  const fd = openSync(file, 'r');
  try {
    const b = Buffer.alloc(n);
    const got = readSync(fd, b, 0, n, 0);
    return b.subarray(0, got);
  } finally {
    closeSync(fd);
  }
}

/** "name WxH" (or "name (size not read)"); nothing else about the file. */
export function describePhoto(name, head) {
  const s = pictureSize(head);
  return s ? `${name} ${s.width}x${s.height}` : `${name} (size not read)`;
}

/** True when a file under dir (recursively) holds the text "@Smoke" (a source scan; .kt and .java). */
export function hasSmokeCases(dir) {
  if (!existsSync(dir)) return false;
  for (const e of readdirSync(dir, { withFileTypes: true })) {
    const p = join(dir, e.name);
    if (e.isDirectory()) { if (hasSmokeCases(p)) return true; } else if (/\.(kt|java)$/.test(e.name) && /@Smoke\b/.test(readFileSync(p, 'utf8'))) return true;
  }
  return false;
}

/**
 * The module dirs a failed Gradle run names: from "> Task :a:b:task FAILED" lines and from "e: file:///.../<dir>/src/..."
 * compiler errors. Pure.
 */
export function failedModules(out, modules) {
  const dirs = new Set();
  for (const m of out.matchAll(/^> Task (:[^\s]+):[^:\s]+ FAILED/gm)) {
    const hit = modules.find((x) => x.path === m[1]);
    if (hit) dirs.add(hit.dir);
  }
  for (const m of out.matchAll(/^e: file:\/\/\/(.+?):\d+/gm)) {
    const p = m[1].replaceAll('\\', '/');
    const hit = [...modules].sort((a, b) => b.dir.length - a.dir.length).find((x) => p.includes(`/${x.dir}/src/`));
    if (hit) dirs.add(hit.dir);
  }
  return [...dirs];
}

async function buildAll(log, only = null, { smokeOnly = false, flavour = DEBUG } = {}) {
  let modules = readModules().filter((m) => !m.lintOnly && (m.kind === 'library' || m.kind === 'application') && (!only || only.includes(m.dir)));
  if (only && modules.length !== only.length) throw new Error(`--module: no Android module ${only.filter((d) => !modules.some((m) => m.dir === d)).join(', ')}`);
  if (smokeOnly) {
    const left = modules.filter((m) => !hasSmokeCases(join(ROOT, m.dir, 'src', 'androidTest')));
    modules = modules.filter((m) => !left.includes(m));
    if (left.length) log(`not built (no @Smoke case in src/androidTest): ${left.map((m) => m.dir).join(', ')}`);
    if (modules.length === 0) return [];
  }
  const tasks = [...modules.map((m) => androidTestTask(m, flavour)), ...(modules.some((m) => m.kind === 'application') ? [':app:assembleDebug'] : [])];
  log(`building ${modules.length} test APKs in ${buildRootOf(ID, flavour)}: ${modules.map((m) => m.dir).join(', ')}`);
  if (flavour === RELEASE_LIKE && modules.some((m) => m.kind === 'application')) log('QUALIFY release-like: the app\'s own test APK stays debug (only libraries switch)');
  const g = await runGradle(ID, tasks, { quiet: true, extra: ['--continue'], flavour });
  if (g.code !== 0) {
    for (const l of g.out.split(/\r?\n/).filter((l) => /^e: |FAILED|What went wrong/.test(l)).slice(0, 20)) log(`  gradle| ${l}`);
    const bad = failedModules(g.out, modules);
    throw new Error(`the build failed${bad.length ? ` in ${bad.join(', ')}` : ' (no module named in the output)'}`);
  }
  return modules.filter((m) => existsSync(join(ROOT, m.dir, 'src', 'androidTest')));
}

function testApks(m, flavour = DEBUG) {
  return {
    apk: androidTestApk(ID, m.dir, flavour, m.kind),
    appApk: m.kind === 'application' ? apksIn(join(moduleBuildDir(ID, m.dir, flavour), 'outputs', 'apk', 'debug'))[0] : null,
  };
}

export async function smoke(role, log = console.log, only = null) {
  let started = false;
  if (!emuRunning(role)) {
    const u = await emuUp(role, { log });
    if (!u.ok) { log(`${role}: did not start`); return 1; }
    started = u.started;
  }
  let ok = true;
  let cases = 0;
  try {
    const modules = await buildAll(log, only, { smokeOnly: true });
    const dev = deviceFor(role);
    await acquireLease(role, ID, { log });
    const stop = keepLease(role, ID);
    try {
      for (const m of modules) {
        const { apk, appApk } = testApks(m);
        log(`${m.dir} on ${role}:`);
        const p = await runModuleTests(dev, { task: ID, module: m, apk, appApk, annotation: ANN.Smoke, notAnnotation: [ANN.PhoneSuite], log: (l) => (/^QUALIFY no device tests$/.test(l) ? null : log(l)) });
        cases += p.cases.length;
        if (!p.ok) ok = false;
      }
    } finally {
      stop();
      releaseLeases(ID);
    }
  } catch (e) {
    log(`FAIL ${e.message}`);
    ok = false;
  } finally {
    if (started) await emuDown(role, { log });
  }
  if (cases === 0) log('QUALIFY no smoke tests');
  log(ok ? `SMOKE PASS on ${role} (${cases} cases)` : `SMOKE FAIL on ${role}`);
  return ok ? 0 : 1;
}

/**
 * The phone suite. deps are injectable for the unit tests: findPhone() returns the device or throws; the rest default to
 * the real ones.
 */
export async function phone({ log = console.log, env = process.env, findPhone = () => deviceFor('real-phone'), build = buildAll, run = runModuleTests, shell = deviceShell, adb = adbSync, releaseLike = false } = {}) {
  const flavour = releaseLike ? RELEASE_LIKE : DEBUG;
  let dev;
  try {
    dev = findPhone();
  } catch (e) {
    log('SKIPPED phone suite: no Pixel 9 Pro XL attached');
    return 3;
  }
  const folder = photoFolder(env);
  const names = photoNames(folder);
  const installed = new Set();
  let pushed = false;
  let ok = true;
  const cleanup = () => {
    if (pushed) {
      shell(dev, ['rm', '-rf', REMOTE_PHOTOS]);
      const ls = shell(dev, ['ls', REMOTE_PHOTOS]);
      const gone = /No such file/.test(ls.stdout + ls.stderr) || (ls.stdout.trim() === '' && ls.code !== 0);
      log(`photos removed from the phone: ${gone ? 'yes' : 'NO'}`);
      if (!gone) ok = false;
    } else log('photos removed from the phone: yes (none were pushed)');
    for (const p of installed) adb(['-s', dev.serial, 'uninstall', p]);
    if (installed.size) log(`uninstalled ${installed.size} test package(s)`);
  };
  const onSigint = () => { try { cleanup(); } finally { process.exit(1); } };
  process.once('SIGINT', onSigint);
  try {
    await acquireLease('real-phone', ID, { log });
    const stop = keepLease('real-phone', ID);
    try {
      shell(dev, ['rm', '-rf', REMOTE_PHOTOS]);
      let args = {};
      if (names.length === 0) {
        log('QUALIFY no test photo folder');
      } else {
        shell(dev, ['mkdir', '-p', REMOTE_PHOTOS]);
        pushed = true;
        for (const n of names) {
          const r = adb(['-s', dev.serial, 'push', join(folder, n), `${REMOTE_PHOTOS}/${n}`], { timeout: 600_000 });
          if (r.code !== 0) throw new Error(`push of ${n} failed`);
          log(`pushed ${describePhoto(n, headOf(join(folder, n)))}`);
        }
        args = { photoDir: REMOTE_PHOTOS };
      }
      if (releaseLike) log(RELEASE_LIKE_LINE);
      const modules = await build(log, null, { flavour });
      for (const m of modules) {
        const { apk, appApk } = testApks(m, flavour);
        log(`${m.dir} on real-phone:`);
        const judged = [];
        const p = await run(dev, {
          task: ID, module: m, apk, appApk, annotation: ANN.PhoneSuite, args,
          log: (l) => {
            if (/^QUALIFY no device tests$/.test(l)) return;
            const j = judgePf3(l);
            log(l);
            if (j) { judged.push(j); log(j.text); }
          },
        });
        installed.add(p.facts.package);
        if (!p.ok || judged.some((j) => !j.ok)) ok = false;
      }
    } finally {
      stop();
      releaseLeases(ID);
    }
  } catch (e) {
    log(`FAIL ${e.message}`);
    ok = false;
  } finally {
    process.removeListener('SIGINT', onSigint);
    cleanup();
  }
  log(ok ? 'PHONE SUITE PASS' : 'PHONE SUITE FAIL');
  return ok ? 0 : 1;
}

async function main(argv) {
  if (argv.length === 1 && argv[0] === '--phone') return phone();
  if (argv.length === 2 && argv.includes('--phone') && argv.includes('--release-like')) return phone({ releaseLike: true });
  const only = [];
  for (let i = 3; i < argv.length; i += 2) if (argv[i] === '--module' && argv[i + 1]) only.push(argv[i + 1]); else only.push(null);
  if (argv.length >= 3 && argv[0] === '--avd' && ['tablet', 'api29'].includes(argv[1]) && argv[2] === '--smoke' && !only.includes(null)) return smoke(argv[1], console.log, only.length ? only : null);
  console.error('usage: node scripts/device-suite.mjs --avd tablet|api29 --smoke [--module <dir> ...] | --phone [--release-like]');
  return 2;
}

function isMain() {
  try {
    return realpathSync(process.argv[1]).toLowerCase() === realpathSync(fileURLToPath(import.meta.url)).toLowerCase();
  } catch {
    return false;
  }
}

if (isMain()) process.exit(await main(process.argv.slice(2)));
