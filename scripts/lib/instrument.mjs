// instrument 1.0: install a test APK on one named device and run it with `am instrument -w -r`
// (plans/T00-foundation.md M2, D-T00-05). `am instrument` exits 0 whatever happened: the parse is the verdict.

import { spawn, spawnSync } from 'node:child_process';
import { adbPath, aapt2Path } from './paths.mjs';

export const RUNNER = 'androidx.test.runner.AndroidJUnitRunner';
export const ANN = {
  PhoneSuite: 'com.highsierralabs.photobench.testing.PhoneSuite',
  TwoPhase: 'com.highsierralabs.photobench.testing.TwoPhase',
  Smoke: 'com.highsierralabs.photobench.testing.Smoke',
};
// One module's whole device run. A guard against a hung run, not a budget: the app's 24 cases take about 8 minutes on the
// emulator since version 1.5 (8 minutes was the limit until then, and the run reached it).
export const TIMEOUT_MS = 12 * 60 * 1000;
const STATUS = { 1: 'start', 0: 'pass', '-1': 'error', '-2': 'failure', '-3': 'ignored', '-4': 'assumption' };

/** The `am instrument` argument list. */
export function instrumentArgs({ testPackage, runner = RUNNER, className, annotation, notAnnotation, args = {}, noRestart = false, logOnly = false }) {
  const a = ['am', 'instrument', '-w', '-r'];
  if (noRestart) a.push('--no-restart');
  if (className) a.push('-e', 'class', className);
  if (annotation) a.push('-e', 'annotation', annotation);
  if (notAnnotation) a.push('-e', 'notAnnotation', Array.isArray(notAnnotation) ? notAnnotation.join(',') : notAnnotation);
  if (logOnly) a.push('-e', 'log', 'true');
  for (const [k, v] of Object.entries(args)) a.push('-e', k, String(v));
  a.push(`${testPackage}/${runner}`);
  return a;
}

/**
 * Parses an `am instrument -r` transcript. Returns { cases: [{cls, test, status, stack}], reports: [lines],
 * code, shortMsg, failedToStart, failed, reasons: [why it failed], qualify: [lines] }.
 */
export function parseInstrument(text, { timedOut = false } = {}) {
  const lines = text.split(/\r?\n/);
  const cases = [];
  const reports = [];
  const reasons = [];
  const qualify = [];
  let bundle = {};
  let lastKey = null;
  let resultBundle = {};
  let inResult = false;
  let code = null;
  let failedToStart = null;
  const open = new Map();
  for (const line of lines) {
    let m;
    if ((m = /^INSTRUMENTATION_STATUS: ([^=]+)=(.*)$/.exec(line))) {
      bundle[m[1]] = m[2];
      lastKey = m[1];
      inResult = false;
    } else if ((m = /^INSTRUMENTATION_STATUS_CODE: (-?\d+)/.exec(line))) {
      const c = m[1];
      if (bundle['pb.report'] !== undefined) reports.push(bundle['pb.report']);
      if (bundle.class && bundle.test && STATUS[c]) {
        const key = `${bundle.class}#${bundle.test}`;
        if (c === '1') open.set(key, true);
        else {
          open.delete(key);
          cases.push({ cls: bundle.class, test: bundle.test, status: STATUS[c], stack: bundle.stack ?? null });
        }
      }
      bundle = {};
      lastKey = null;
    } else if ((m = /^INSTRUMENTATION_RESULT: ([^=]+)=(.*)$/.exec(line))) {
      resultBundle[m[1]] = m[2];
      lastKey = m[1];
      inResult = true;
    } else if ((m = /^INSTRUMENTATION_CODE: (-?\d+)/.exec(line))) {
      code = Number(m[1]);
    } else if ((m = /^INSTRUMENTATION_FAILED: (.*)$/.exec(line))) {
      failedToStart = m[1];
    } else if ((m = /^onError: commandError=true message=(.*)$/.exec(line))) {
      reasons.push(`am instrument refused: ${m[1].slice(0, 200)}`);
    } else if (/^INSTRUMENTATION_ABORTED/.test(line)) {
      reasons.push(line.trim());
    } else if (lastKey) {
      const target = inResult ? resultBundle : bundle;
      target[lastKey] += '\n' + line;
    }
  }
  for (const c of cases) {
    if (c.status === 'error' || c.status === 'failure') reasons.push(`${c.status}: ${c.cls}#${c.test}`);
    if (c.status === 'ignored') qualify.push(`QUALIFY skipped: ${c.cls}#${c.test} (ignored)`);
    if (c.status === 'assumption') qualify.push(`QUALIFY skipped: ${c.cls}#${c.test} (${firstLine(c.stack) ?? 'assumption failed'})`);
  }
  for (const key of open.keys()) reasons.push(`no result for ${key} (crash?)`);
  const shortMsg = resultBundle.shortMsg ?? null;
  if (shortMsg) reasons.push(`instrumentation: ${shortMsg.trim()}`);
  if (failedToStart) reasons.push(`instrumentation failed to start: ${failedToStart}`);
  if (timedOut) reasons.push('timed out');
  else if (code === null && !failedToStart) reasons.push('no final INSTRUMENTATION_CODE');
  const stream = resultBundle.stream ?? '';
  if (/FAILURES!!!/.test(stream) && !reasons.some((r) => r.startsWith('failure') || r.startsWith('error'))) reasons.push('the runner reported FAILURES');
  const ran = cases.filter((c) => c.status === 'pass' || c.status === 'failure' || c.status === 'error').length;
  if (cases.length === 0 && reasons.length === 0) qualify.push('QUALIFY no device tests');
  return { cases, reports, code, shortMsg, failedToStart, failed: reasons.length > 0, reasons, qualify, ran };
}

function firstLine(s) {
  if (!s) return null;
  const l = s.split(/\r?\n/)[0].trim();
  return l.length > 160 ? l.slice(0, 160) + '...' : l;
}

/** The class names a log-only run lists (`-e log true`). */
export function listedClasses(parsed) {
  return [...new Set(parsed.cases.map((c) => c.cls))];
}

/** Runs adb asynchronously with a timeout; resolves { code, out, timedOut }. Output lines go to onLine. */
export function adbAsync(args, { timeout = TIMEOUT_MS, onLine } = {}) {
  return new Promise((res) => {
    const child = spawn(adbPath(), args, { windowsHide: true });
    let out = '';
    let partial = '';
    let timedOut = false;
    const timer = setTimeout(() => {
      timedOut = true;
      child.kill();
    }, timeout);
    const take = (d) => {
      const s = d.toString();
      out += s;
      if (onLine) {
        partial += s;
        const ls = partial.split(/\r?\n/);
        partial = ls.pop();
        ls.forEach(onLine);
      }
    };
    child.stdout.on('data', take);
    child.stderr.on('data', take);
    child.on('close', (code) => {
      clearTimeout(timer);
      if (onLine && partial) onLine(partial);
      res({ code: code ?? 1, out, timedOut });
    });
  });
}

/** Facts about a test APK from aapt2: { package, targetPackage, runner }. */
export function apkFacts(apk) {
  const r = spawnSync(aapt2Path(), ['dump', 'xmltree', '--file', 'AndroidManifest.xml', apk], { encoding: 'utf8', maxBuffer: 64 * 1024 * 1024 });
  if (r.status !== 0) throw new Error(`aapt2 could not read ${apk}: ${(r.stderr || '').trim()}`);
  return manifestFacts(r.stdout);
}

/** Parses `aapt2 dump xmltree` output of a test APK's manifest. Pure. */
export function manifestFacts(xml) {
  const pkg = /A: package="([^"]+)"/.exec(xml)?.[1] ?? null;
  const inst = xml.split(/E: instrumentation/)[1] ?? '';
  const targetPackage = /android:targetPackage\([^)]*\)="([^"]+)"/.exec(inst)?.[1] ?? null;
  const runner = /android:name\([^)]*\)="([^"]+)"/.exec(inst)?.[1] ?? null;
  return { package: pkg, targetPackage, runner };
}

/**
 * The two-phase sequence for one class (T10 A-2): phase1; Home; am kill <target>; phase2. noRestart passes --no-restart
 * to both phases; it is off by default because on API 36 `am instrument --no-restart` fails with a NullPointerException
 * in ActivityManagerService.startInstrumentation whenever the target's process is not running, which after am kill it
 * never is (observed 2026-12-17, D-T00-28). run(args) runs `adb -s <serial> shell <args>` and resolves its transcript. Returns { ok, steps, parsed }.
 */
export async function twoPhase({ run, testPackage, targetPackage, cls, runner = RUNNER, args = {}, log = () => {}, noRestart = false }) {
  const steps = [];
  const p1 = await run(instrumentArgs({ testPackage, runner, className: `${cls}#phase1`, noRestart, args }));
  const r1 = parseInstrument(p1.out, { timedOut: p1.timedOut });
  steps.push({ step: 'phase1', parsed: r1 });
  log(`two-phase ${cls}: phase1 ${r1.failed ? 'FAILED' : 'passed'}`);
  if (r1.failed || r1.ran === 0) return { ok: false, steps, why: r1.reasons.join('; ') || 'phase1 did not run' };
  await run(['input', 'keyevent', '3']);
  steps.push({ step: 'home' });
  await run(['am', 'kill', targetPackage]);
  steps.push({ step: 'kill' });
  log(`two-phase ${cls}: Home, am kill ${targetPackage}`);
  const p2 = await run(instrumentArgs({ testPackage, runner, className: `${cls}#phase2`, noRestart, args }));
  const r2 = parseInstrument(p2.out, { timedOut: p2.timedOut });
  steps.push({ step: 'phase2', parsed: r2 });
  log(`two-phase ${cls}: phase2 ${r2.failed ? 'FAILED' : 'passed'}`);
  if (r2.failed || r2.ran === 0) return { ok: false, steps, why: r2.reasons.join('; ') || 'phase2 did not run' };
  return { ok: true, steps };
}
