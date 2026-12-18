// Unit tests of the gate's closing summary.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { fmt, summarize } from '../gate.mjs';

test('fmt', () => {
  assert.equal(fmt(5.4), '5s');
  assert.equal(fmt(680), '11m20s');
});

test('all members pass: GATE PASS, QUALIFY lines repeated', () => {
  const s = summarize([{ name: 'a', ok: true, secs: 3 }, { name: 'b', ok: true, secs: 70, note: 'n' }], ['QUALIFY no JVM tests in :x'], 73);
  assert.equal(s.ok, true);
  assert.match(s.text, /pass {2}\( {4}3s\) {2}a/);
  assert.match(s.text, /QUALIFY no JVM tests in :x/);
  assert.match(s.text, /total 1m13s\nGATE PASS$/);
});

test('one failure: GATE FAIL', () => {
  const s = summarize([{ name: 'a', ok: true, secs: 1 }, { name: 'b', ok: false, secs: 1 }], [], 2);
  assert.equal(s.ok, false);
  assert.match(s.text, /FAIL .*b\n/);
  assert.match(s.text, /GATE FAIL$/);
});

test('over the budget: a QUALIFY line, still a pass', () => {
  const s = summarize([{ name: 'a', ok: true, secs: 680 }], [], 680);
  assert.equal(s.ok, true);
  assert.match(s.text, /QUALIFY over budget: 11m20s > 10m00s/);
});
