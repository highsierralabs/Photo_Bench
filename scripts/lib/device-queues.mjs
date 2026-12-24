// device-queues 1.1: the gate's device work split over up to three phone emulators (plans/T00-foundation.md, Follow-up 3
// and M17).
//
// The device members of the gate (each Android module's test APK with its @TwoPhase classes, and each checks/*.mjs) are
// items. planQueues puts every item on exactly one device so that the queues end at about the same time, by the items'
// last known times (DEFAULT_WEIGHTS, overridden by .tmp/gate/times.json, which the gate writes after each run).
// runQueues runs the queues at the same time, each item after the other on its own device; an item's output is held and
// printed as one block when it ends, so different devices' lines never interleave. A failed item whose device no longer answers
// ends that queue: the items left on it are failed as "not run" with a line saying so. The report functions are pure
// and depend only on the results, in item order, never on which device finished first.

import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname } from 'node:path';

/**
 * Seconds each item took in the first two-device gate (2026-12-17, phone and phone2 at once, phone4 also running), for
 * a tree with no .tmp/gate/times.json yet; the file, written after every run, overrides them. Keys: a module's dir, or
 * "check:<name>". Unknown items weigh UNKNOWN_WEIGHT.
 */
export const DEFAULT_WEIGHTS = {
  app: 215, testing: 16, 'ui/common': 18, 'testing-ui': 14, imaging: 29, 'feature/editor': 79, 'feature/markup': 47,
  'feature/join': 54, 'feature/save': 39, 'feature/clean': 14, 'feature/gallery': 60, 'feature/blur': 60,
  'check:restore': 122,
};
export const UNKNOWN_WEIGHT = 60;

/** The emulator roles the gate wants. The first is waited for; the others are extras the gate runs without. */
export const GATE_ROLES = ['phone', 'phone2', 'phone3'];

/**
 * One QUALIFY line for each wanted role that could not be had ({ role, why } in missing), saying how many queues ran.
 * None when nothing is missing, or when no role at all was had (the gate then fails the device members with the
 * reasons). Pure.
 */
export function absenceLines(wanted, missing) {
  const ran = wanted.filter((r) => !missing.some((m) => m.role === r));
  if (ran.length === 0) return [];
  const how = ran.length === 1 ? 'serially on 1 queue' : `on ${ran.length} queues`;
  return missing.map((m) => `QUALIFY no ${m.role} (${m.why}): device suite ran ${how} of ${wanted.length} (${ran.join(', ')})`);
}

/** The weights: the defaults, overridden by a times file ({ key: secs }) when it exists and parses. */
export function readWeights(file, defaults = DEFAULT_WEIGHTS) {
  const w = { ...defaults };
  if (file && existsSync(file)) {
    try {
      const t = JSON.parse(readFileSync(file, 'utf8'));
      for (const [k, v] of Object.entries(t)) if (typeof v === 'number' && v > 0) w[k] = v;
    } catch { /* a broken file: the defaults */ }
  }
  return w;
}

/** Writes the measured seconds of every item that passed into the times file, keeping the other entries. */
export function writeTimes(file, results) {
  let t = {};
  if (existsSync(file)) {
    try { t = JSON.parse(readFileSync(file, 'utf8')); } catch { t = {}; }
  }
  for (const r of results) if (r.ok && r.status === 'ran') t[r.key] = Math.round(r.secs * 10) / 10;
  mkdirSync(dirname(file), { recursive: true });
  writeFileSync(file, JSON.stringify(t, null, 2) + '\n');
  return t;
}

const weightOf = (item, weights) => weights[item.key] ?? UNKNOWN_WEIGHT;

/**
 * Puts each item on one of roles. Returns [{ role, items, load }] in the order of roles; within a queue the items keep
 * their order in the input (modules before checks, as the gate lists them). Two roles: the exact best split (smallest
 * longest queue; up to 20 items); more: longest item first onto the lightest queue. One role: every item, in order. Pure.
 */
export function planQueues(items, roles, weights = DEFAULT_WEIGHTS) {
  if (roles.length === 0) throw new Error('planQueues: no device');
  const w = items.map((it) => weightOf(it, weights));
  const pick = new Array(items.length).fill(0);
  if (roles.length === 2 && items.length > 0 && items.length <= 20) {
    const total = w.reduce((a, b) => a + b, 0);
    let best = null;
    // Item 0 is held on the first role: the other half of the masks are the same splits mirrored.
    for (let mask = 0; mask < 1 << (items.length - 1); mask++) {
      let second = 0;
      for (let i = 1; i < items.length; i++) if (mask & (1 << (i - 1))) second += w[i];
      const longest = Math.max(second, total - second);
      if (!best || longest < best.longest - 1e-9) best = { longest, mask };
    }
    for (let i = 1; i < items.length; i++) if (best.mask & (1 << (i - 1))) pick[i] = 1;
  } else if (roles.length > 1) {
    const load = roles.map(() => 0);
    const order = items.map((_, i) => i).sort((a, b) => w[b] - w[a] || a - b);
    for (const i of order) {
      let q = 0;
      for (let j = 1; j < roles.length; j++) if (load[j] < load[q]) q = j;
      pick[i] = q;
      load[q] += w[i];
    }
  }
  return roles.map((role, q) => {
    const its = items.filter((_, i) => pick[i] === q);
    return { role, items: its, load: its.reduce((a, it) => a + weightOf(it, weights), 0) };
  });
}

/**
 * Runs the queues at the same time. runItem(role, item, log) resolves { ok, note?, status? } (it may throw: a fail);
 * alive(role) says whether the device still answers (asked after a failed item); log(line) gets each item's block when
 * the item ends; now() is injectable. Resolves { ok, results, queues }: results in the order of `items`
 * ({ key, kind, label, role, ok, status: 'ran'|'not-run', note, secs, lines }), queues [{ role, secs, dead }].
 */
export async function runQueues(queues, { items, runItem, alive = () => true, log = console.log, now = () => Date.now(), header = defaultHeader } = {}) {
  const byKey = new Map();
  const queueOut = [];
  await Promise.all(queues.map(async (q) => {
    const t0 = now();
    let dead = null;
    for (const item of q.items) {
      if (dead) {
        const line = `  FAIL ${item.label} not run: ${dead}`;
        log(line);
        byKey.set(item.key, { ...pickItem(item), role: q.role, ok: false, status: 'not-run', note: 'not run', secs: 0, lines: [line] });
        continue;
      }
      const lines = [];
      const s = now();
      let r;
      try {
        r = await runItem(q.role, item, (l) => lines.push(l));
      } catch (e) {
        lines.push(`  FAIL ${item.label} on ${q.role}: ${e.message}`);
        r = { ok: false, note: e.message };
      }
      const secs = (now() - s) / 1000;
      if (!r.ok && !(await alive(q.role))) {
        dead = `${q.role} stopped answering after ${item.label}`;
        lines.push(`  FAIL ${q.role} stopped answering during ${item.label}: the rest of its queue is not run`);
      }
      const block = [header(item, q.role), ...lines];
      for (const l of block) log(l);
      byKey.set(item.key, { ...pickItem(item), role: q.role, ok: !!r.ok, status: 'ran', note: r.note ?? null, check: r.check ?? null, secs, lines: block });
    }
    queueOut.push({ role: q.role, secs: (now() - t0) / 1000, dead, items: q.items.map((i) => i.key) });
  }));
  const results = (items ?? queues.flatMap((q) => q.items)).map((it) => byKey.get(it.key)).filter(Boolean);
  const order = queues.map((q) => q.role);
  queueOut.sort((a, b) => order.indexOf(a.role) - order.indexOf(b.role));
  return { ok: results.every((r) => r.ok) && results.length === (items ?? queues.flatMap((q) => q.items)).length, results, queues: queueOut };
}

const pickItem = (it) => ({ key: it.key, kind: it.kind, label: it.label });

function defaultHeader(item, role) {
  return item.kind === 'module' ? `  ${item.label} [${role}]:` : `  external check ${item.label} [${role}]:`;
}

/** The QUALIFY lines of the results, in item order (so they do not depend on which device finished first). Pure. */
export function qualifyLines(results) {
  const out = [];
  for (const r of results) for (const l of r.lines) if (/^\s*QUALIFY /.test(l)) out.push(l.trim());
  return out;
}

/** The device suite's summary note: each module's note (or "not run") and its device, in module order. Pure. */
export function deviceSuiteNote(results) {
  const mods = results.filter((r) => r.kind === 'module');
  if (mods.length === 0) return 'no device tests';
  return mods.map((r) => `${r.status === 'not-run' ? `${r.label} not run` : r.note ?? `${r.label} ${r.ok ? 'pass' : 'FAIL'}`} [${r.role}]`).join(', ');
}

/** The external checks' summary note: counts, then each check's device. results: kind 'check', with .check status. Pure. */
export function checksNote(results) {
  const cs = results.filter((r) => r.kind === 'check');
  const st = (r) => (r.status === 'not-run' ? 'fail' : r.check ?? (r.ok ? 'pass' : 'fail'));
  const n = (...s) => cs.filter((r) => s.includes(st(r))).length;
  return `${n('pass')} passed, ${n('fail', 'timeout')} failed, ${n('skip')} skipped (${cs.map((r) => `${r.label} [${r.role}]`).join(', ')})`;
}

/**
 * The gate's two device members from a runQueues result: the device suite (its time is the device phase's wall time,
 * the longest queue) and the external checks (their own run time; with two devices they ran beside the suite).
 * hasChecks false: the checks member is left to the caller. Pure.
 */
export function deviceMembers(run, { roles, hasChecks = true }) {
  const mods = run.results.filter((r) => r.kind === 'module');
  const checks = run.results.filter((r) => r.kind === 'check');
  const wall = Math.max(0, ...run.queues.map((q) => q.secs));
  const parallel = roles.length > 1;
  const out = [{
    name: parallel ? `device suite on the phone AVDs (${roles.join(', ')})` : 'device suite on the phone AVD',
    ok: mods.every((r) => r.ok),
    secs: parallel ? wall : mods.reduce((a, r) => a + r.secs, 0),
    note: deviceSuiteNote(run.results),
  }];
  if (hasChecks) {
    out.push({
      name: 'external checks (checks/*.mjs)',
      ok: checks.length > 0 && checks.every((r) => r.ok),
      secs: checks.reduce((a, r) => a + r.secs, 0),
      note: `${checksNote(run.results)}${parallel ? ', beside the device suite' : ''}`,
    });
  }
  return out;
}

/** One line per queue for the summary: role, wall time, the items it ran. fmt formats seconds. Pure. */
export function queueLines(queues, fmt) {
  return queues.map((q) => `queue ${q.role} (${fmt(q.secs)}): ${q.items.join(', ') || 'nothing'}${q.dead ? ` (${q.dead})` : ''}`);
}
