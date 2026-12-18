// Unit tests of the gate's split of the device work over two emulators (scripts/lib/device-queues.mjs), with fake runners.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import {
  DEFAULT_WEIGHTS, checksNote, deviceMembers, deviceSuiteNote, planQueues, qualifyLines, queueLines, readWeights, runQueues, writeTimes,
} from '../lib/device-queues.mjs';
import { fmt, summarize } from '../gate.mjs';

const MODS = ['app', 'testing', 'ui/common', 'testing-ui', 'imaging', 'feature/editor', 'feature/markup', 'feature/join', 'feature/save', 'feature/clean'];
const items = () => [
  ...MODS.map((d) => ({ key: d, kind: 'module', label: d })),
  { key: 'check:restore', kind: 'check', label: 'restore' },
];
const keys = (q) => q.items.map((i) => i.key);
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

test('two devices: every item on exactly one, the queues balanced, the order kept', () => {
  const its = items();
  const [a, b] = planQueues(its, ['phone', 'phone2'], DEFAULT_WEIGHTS);
  assert.equal(a.role, 'phone');
  assert.equal(b.role, 'phone2');
  assert.deepEqual([...keys(a), ...keys(b)].sort(), its.map((i) => i.key).sort());
  const total = its.reduce((s, i) => s + DEFAULT_WEIGHTS[i.key], 0);
  // The best split of these weights is within the smallest item of half.
  assert.ok(Math.max(a.load, b.load) - total / 2 <= Math.min(...Object.values(DEFAULT_WEIGHTS)), `${a.load} / ${b.load}`);
  for (const q of [a, b]) {
    const idx = keys(q).map((k) => its.findIndex((i) => i.key === k));
    assert.deepEqual(idx, [...idx].sort((x, y) => x - y), 'items keep the gate order inside a queue');
  }
});

test('two devices: one very long item goes alone against all the others', () => {
  const its = items();
  const w = { ...DEFAULT_WEIGHTS, app: 2000 };
  const [a, b] = planQueues(its, ['phone', 'phone2'], w);
  assert.deepEqual(keys(a), ['app']);
  assert.equal(keys(b).length, its.length - 1);
});

test('one device: everything on it, in the gate order', () => {
  const its = items();
  const qs = planQueues(its, ['phone'], DEFAULT_WEIGHTS);
  assert.equal(qs.length, 1);
  assert.deepEqual(keys(qs[0]), its.map((i) => i.key));
});

test('three devices: longest first, every item placed once', () => {
  const its = items();
  const qs = planQueues(its, ['phone', 'phone2', 'phone3'], DEFAULT_WEIGHTS);
  assert.deepEqual(qs.flatMap(keys).sort(), its.map((i) => i.key).sort());
  assert.ok(qs.every((q) => q.items.length > 0));
});

test('unknown items and a times file: the file overrides the defaults', () => {
  const dir = mkdtempSync(join(tmpdir(), 'pbq-'));
  try {
    const f = join(dir, 'times.json');
    assert.equal(readWeights(f).app, DEFAULT_WEIGHTS.app);
    writeFileSync(f, JSON.stringify({ app: 7, imaging: 'x' }));
    const w = readWeights(f);
    assert.equal(w.app, 7);
    assert.equal(w.imaging, DEFAULT_WEIGHTS.imaging);
    writeFileSync(f, '{broken');
    assert.equal(readWeights(f).app, DEFAULT_WEIGHTS.app);
    const t = writeTimes(f, [
      { key: 'app', ok: true, status: 'ran', secs: 181.27 },
      { key: 'imaging', ok: false, status: 'ran', secs: 3 },
      { key: 'feature/join', ok: false, status: 'not-run', secs: 0 },
    ]);
    assert.deepEqual(t, { app: 181.3 });
    assert.equal(readWeights(f).app, 181.3);
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});

// A fake device: each item passes with a note and a QUALIFY line for some, after `ms[key]` milliseconds.
function fakeRunner({ ms = {}, fail = new Set(), throwOn = new Set() } = {}) {
  const ran = [];
  const runItem = async (role, item, log) => {
    ran.push(`${role}:${item.key}`);
    await sleep(ms[item.key] ?? 1);
    if (throwOn.has(item.key)) throw new Error('install of x failed: device offline');
    log(`  pass       ${item.key}Test#a`);
    if (item.key === 'feature/clean' || item.key === 'testing') log(`QUALIFY from ${item.key}`);
    const ok = !fail.has(item.key);
    if (item.kind === 'check') return { ok, check: ok ? 'pass' : 'fail', note: ok ? 'pass' : 'fail' };
    return { ok, note: `${item.key} ${ok ? '1/1' : '0/1'}` };
  };
  return { runItem, ran };
}

test('balanced queues run at the same time; every item reported, in item order, with its device', async () => {
  const its = items();
  const queues = planQueues(its, ['phone', 'phone2'], DEFAULT_WEIGHTS);
  const { runItem, ran } = fakeRunner();
  const out = [];
  const run = await runQueues(queues, { items: its, runItem, log: (l) => out.push(l) });
  assert.equal(run.ok, true);
  assert.equal(ran.length, its.length);
  assert.deepEqual(run.results.map((r) => r.key), its.map((i) => i.key));
  for (const r of run.results) assert.equal(r.role, queues.find((q) => keys(q).includes(r.key)).role);
  assert.equal(run.queues.length, 2);
  // Each item's block is printed whole: its header straight before its lines.
  const h = out.findIndex((l) => l === `  app [${run.results[0].role}]:`);
  assert.ok(h >= 0);
  assert.equal(out[h + 1], '  pass       appTest#a');
  const note = deviceSuiteNote(run.results);
  assert.match(note, /^app 1\/1 \[phone2?\], testing 1\/1 \[phone2?\], /);
  assert.equal(note.split(', ').length, MODS.length);
  assert.match(checksNote(run.results), /^1 passed, 0 failed, 0 skipped \(restore \[phone2?\]\)$/);
});

test('the QUALIFY lines come out in item order whichever device finishes first', async () => {
  const its = items();
  const queues = [
    { role: 'phone', items: its.filter((i) => i.key === 'testing') },
    { role: 'phone2', items: its.filter((i) => i.key !== 'testing') },
  ];
  const slowFirst = await runQueues(queues, { items: its, runItem: fakeRunner({ ms: { testing: 60 } }).runItem, log: () => {} });
  const fastFirst = await runQueues(queues, { items: its, runItem: fakeRunner({ ms: { 'feature/clean': 60 } }).runItem, log: () => {} });
  assert.deepEqual(qualifyLines(slowFirst.results), ['QUALIFY from testing', 'QUALIFY from feature/clean']);
  assert.deepEqual(qualifyLines(fastFirst.results), qualifyLines(slowFirst.results));
});

test('a failure on the second device fails the run; the first device finishes its queue', async () => {
  const its = items();
  const queues = planQueues(its, ['phone', 'phone2'], DEFAULT_WEIGHTS);
  const victim = keys(queues[1])[0];
  const { runItem, ran } = fakeRunner({ fail: new Set([victim]) });
  const run = await runQueues(queues, { items: its, runItem, log: () => {} });
  assert.equal(run.ok, false);
  assert.equal(ran.length, its.length, 'the device still answers: the rest of its queue runs');
  const bad = run.results.filter((r) => !r.ok);
  assert.deepEqual(bad.map((r) => [r.key, r.role]), [[victim, 'phone2']]);
  const members = deviceMembers(run, { roles: ['phone', 'phone2'] });
  assert.equal(members.some((m) => !m.ok), true);
  const s = summarize([...members], [], 100);
  assert.equal(s.ok, false);
  assert.match(s.text, /GATE FAIL$/);
});

test('a device that vanishes: its item fails, the rest of its queue is failed as not run, with a line', async () => {
  const its = items();
  const queues = [
    { role: 'phone', items: its.slice(0, 5) },
    { role: 'phone2', items: its.slice(5) },
  ];
  const gone = its[6].key;
  const { runItem, ran } = fakeRunner({ throwOn: new Set([gone]) });
  const out = [];
  const run = await runQueues(queues, { items: its, runItem, alive: async (role) => role !== 'phone2', log: (l) => out.push(l) });
  assert.equal(run.ok, false);
  assert.equal(run.results.length, its.length, 'no item is silently dropped');
  assert.ok(!ran.includes(`phone2:${its[7].key}`), 'nothing more is sent to the vanished device');
  assert.deepEqual(run.results.slice(0, 5).map((r) => r.ok), [true, true, true, true, true]);
  assert.equal(run.results[5].ok, true);
  assert.equal(run.results[6].status, 'ran');
  assert.equal(run.results[6].ok, false);
  for (const r of run.results.slice(7)) {
    assert.equal(r.status, 'not-run');
    assert.equal(r.ok, false);
  }
  assert.ok(out.some((l) => l === `  FAIL phone2 stopped answering during ${gone}: the rest of its queue is not run`));
  assert.ok(out.some((l) => l === `  FAIL restore not run: phone2 stopped answering after ${gone}`));
  assert.ok(out.some((l) => /install of x failed: device offline/.test(l)));
  assert.equal(run.queues[1].dead, `phone2 stopped answering after ${gone}`);
  const [suite, checks] = deviceMembers(run, { roles: ['phone', 'phone2'] });
  assert.equal(suite.ok, false);
  assert.match(suite.note, /feature\/join not run \[phone2\]/);
  assert.equal(checks.ok, false);
  assert.match(checks.note, /^0 passed, 1 failed, 0 skipped \(restore \[phone2\]\)/);
  assert.match(queueLines(run.queues, fmt)[1], /^queue phone2 \(\d+s\): .*\(phone2 stopped answering after feature\/markup\)$/);
});

test('one device: the members carry the old names and the serial times', async () => {
  const its = items();
  const queues = planQueues(its, ['phone'], DEFAULT_WEIGHTS);
  let t = 0;
  const run = await runQueues(queues, { items: its, runItem: fakeRunner().runItem, log: () => {}, now: () => (t += 1000) });
  const [suite, checks] = deviceMembers(run, { roles: ['phone'] });
  assert.equal(suite.name, 'device suite on the phone AVD');
  assert.equal(checks.name, 'external checks (checks/*.mjs)');
  assert.equal(suite.ok && checks.ok, true);
  assert.equal(suite.secs, MODS.length, 'serial: the sum of the modules\' times (1 s each with this clock)');
  assert.doesNotMatch(checks.note, /beside/);
});

test('summary: queue lines printed after the members', () => {
  const s = summarize([{ name: 'a', ok: true, secs: 3 }], ['QUALIFY x'], 3, 600, ['queue phone (3s): a']);
  assert.match(s.text, /a\n {2}queue phone \(3s\): a\n {2}QUALIFY x\n/);
});
