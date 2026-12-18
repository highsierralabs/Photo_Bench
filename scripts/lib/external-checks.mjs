// external-checks 1.0: runs the checks/*.mjs scripts that drive the installed app from outside (plans/T00-foundation.md,
// the T00 follow-up; T10 owns checks/). Called by gate.mjs (after the device suite) and check-task.mjs --device (for a
// plan that owns checks/**).
//
// Each check is run as `node checks/<name>.mjs --on <role> --task <id> --build-root <dir>` with ROOT as its working folder.
// Exit 0 pass, 1 fail, 3 skipped (the reason is its last line), anything else fail; killed and failed after timeoutMs.
// Every line it prints is passed to log as it comes (QUALIFY lines too, so the caller repeats them in its summary).

import { spawn } from 'node:child_process';
import { existsSync, readdirSync } from 'node:fs';
import { join } from 'node:path';
import { ROOT } from './paths.mjs';

export const CHECKS_DIR = join(ROOT, 'checks');
export const CHECK_TIMEOUT_MS = 5 * 60 * 1000;

/** The check scripts: checks/*.mjs at the top level, sorted. [] when the folder is absent. */
export function listChecks(dir = CHECKS_DIR) {
  if (!existsSync(dir)) return [];
  return readdirSync(dir, { withFileTypes: true }).filter((e) => e.isFile() && e.name.endsWith('.mjs')).map((e) => join(dir, e.name)).sort();
}

const nameOf = (file) => file.split(/[\\/]/).pop().replace(/\.mjs$/, '');

/**
 * Runs one check. Resolves { name, status: 'pass'|'fail'|'skip'|'timeout', code, secs, lastLine }.
 * lines: each output line goes to log(line) unchanged.
 */
export function runCheck(file, { on, task, buildRoot, timeoutMs = CHECK_TIMEOUT_MS, log = console.log, cwd = ROOT } = {}) {
  const name = nameOf(file);
  const t0 = Date.now();
  return new Promise((res) => {
    const child = spawn(process.execPath, [file, '--on', on, '--task', task, '--build-root', buildRoot], { cwd, windowsHide: true });
    let partial = '';
    let lastLine = '';
    let timedOut = false;
    const take = (d) => {
      partial += d.toString();
      const lines = partial.split(/\r?\n/);
      partial = lines.pop();
      for (const l of lines) emit(l);
    };
    const emit = (l) => {
      if (l.trim()) lastLine = l.trim();
      log(l);
    };
    child.stdout.on('data', take);
    child.stderr.on('data', take);
    const timer = setTimeout(() => { timedOut = true; child.kill(); }, timeoutMs);
    child.on('close', (code) => {
      clearTimeout(timer);
      if (partial) emit(partial);
      const secs = (Date.now() - t0) / 1000;
      const status = timedOut ? 'timeout' : code === 0 ? 'pass' : code === 3 ? 'skip' : 'fail';
      res({ name, status, code, secs, lastLine });
    });
  });
}

/**
 * Runs every check in turn. Returns { ok, results }. Logs one closing line per check, and a QUALIFY line for each skip
 * and for an empty or absent folder. ok: no check failed or timed out.
 */
export async function runChecks({ on, task, buildRoot, dir = CHECKS_DIR, timeoutMs = CHECK_TIMEOUT_MS, log = console.log } = {}) {
  const files = listChecks(dir);
  if (files.length === 0) {
    log('QUALIFY no external checks');
    return { ok: true, results: [] };
  }
  const results = [];
  for (const f of files) {
    log(`external check ${nameOf(f)} on ${on}:`);
    const r = await runCheck(f, { on, task, buildRoot, timeoutMs, log });
    results.push(r);
    log(closingLine(r, timeoutMs));
  }
  return { ok: results.every((r) => r.status === 'pass' || r.status === 'skip'), results };
}

/** The line that closes one check's output (a QUALIFY line for a skip). Pure. */
export function closingLine(r, timeoutMs = CHECK_TIMEOUT_MS) {
  const t = `${Math.round(r.secs)} s`;
  if (r.status === 'pass') return `external check ${r.name}: PASS (${t})`;
  if (r.status === 'skip') return `QUALIFY external check ${r.name} skipped: ${r.lastLine || '(no reason given)'}`;
  if (r.status === 'timeout') return `external check ${r.name}: FAIL (killed after ${Math.round(timeoutMs / 1000)} s)`;
  return `external check ${r.name}: FAIL (exit ${r.code}, ${t})`;
}

export { nameOf as checkName };
