// Unit tests of scripts/lib/instrument.mjs over hand-written `am instrument -r` transcripts.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { instrumentArgs, manifestFacts, parseInstrument, twoPhase } from '../lib/instrument.mjs';

const start = (cls, t, n = 1) => [
  `INSTRUMENTATION_STATUS: class=${cls}`, `INSTRUMENTATION_STATUS: current=${n}`, 'INSTRUMENTATION_STATUS: id=AndroidJUnitRunner',
  'INSTRUMENTATION_STATUS: numtests=2', 'INSTRUMENTATION_STATUS: stream=', `${cls}:`, `INSTRUMENTATION_STATUS: test=${t}`, 'INSTRUMENTATION_STATUS_CODE: 1',
];
const end = (cls, t, code, stack) => [
  `INSTRUMENTATION_STATUS: class=${cls}`, 'INSTRUMENTATION_STATUS: current=1', 'INSTRUMENTATION_STATUS: id=AndroidJUnitRunner',
  'INSTRUMENTATION_STATUS: numtests=2', ...(stack ? [`INSTRUMENTATION_STATUS: stack=${stack}`, '\tat org.junit.Assert.fail(Assert.java:89)'] : []),
  'INSTRUMENTATION_STATUS: stream=.', `INSTRUMENTATION_STATUS: test=${t}`, `INSTRUMENTATION_STATUS_CODE: ${code}`,
];
const result = (stream) => ['INSTRUMENTATION_RESULT: stream=', '', `Time: 1.23`, '', stream, '', 'INSTRUMENTATION_CODE: -1'];
const report = (text) => [`INSTRUMENTATION_STATUS: pb.report=${text}`, 'INSTRUMENTATION_STATUS_CODE: 2'];
const C = 'com.highsierralabs.photobench.testing.HostSmokeTest';

test('all pass', () => {
  const t = [...start(C, 'a'), ...report('HOST card corners tl=1,2'), ...end(C, 'a', 0), ...start(C, 'b', 2), ...end(C, 'b', 0), ...result('OK (2 tests)')].join('\n');
  const p = parseInstrument(t);
  assert.equal(p.failed, false, p.reasons.join('; '));
  assert.equal(p.cases.length, 2);
  assert.equal(p.ran, 2);
  assert.deepEqual(p.reports, ['HOST card corners tl=1,2']);
  assert.deepEqual(p.qualify, []);
});

test('a failure fails and keeps its stack', () => {
  const t = [...start(C, 'a'), ...end(C, 'a', -2, 'java.lang.AssertionError: red is not left of green'), ...result('FAILURES!!!\nTests run: 1,  Failures: 1')].join('\n');
  const p = parseInstrument(t);
  assert.equal(p.failed, true);
  assert.deepEqual(p.reasons, [`failure: ${C}#a`]);
  assert.match(p.cases[0].stack, /red is not left of green\n\tat org.junit/);
});

test('an error fails', () => {
  const p = parseInstrument([...start(C, 'a'), ...end(C, 'a', -1, 'java.lang.IllegalStateException'), ...result('FAILURES!!!')].join('\n'));
  assert.equal(p.failed, true);
  assert.match(p.reasons[0], /^error: /);
});

test('a crash fails: a started case with no end and a shortMsg', () => {
  const t = [...start(C, 'a'), 'INSTRUMENTATION_RESULT: shortMsg=Process crashed.', 'INSTRUMENTATION_CODE: 0'].join('\n');
  const p = parseInstrument(t);
  assert.equal(p.failed, true);
  assert.ok(p.reasons.some((r) => /no result for .*#a/.test(r)));
  assert.ok(p.reasons.some((r) => /Process crashed/.test(r)));
});

test('no final code fails', () => {
  const p = parseInstrument([...start(C, 'a'), ...end(C, 'a', 0)].join('\n'));
  assert.equal(p.failed, true);
  assert.ok(p.reasons.includes('no final INSTRUMENTATION_CODE'));
});

test('a timeout fails', () => {
  const p = parseInstrument(start(C, 'a').join('\n'), { timedOut: true });
  assert.ok(p.reasons.includes('timed out'));
});

test('instrumentation that cannot start fails', () => {
  const p = parseInstrument('INSTRUMENTATION_FAILED: com.x.test/androidx.test.runner.AndroidJUnitRunner\nINSTRUMENTATION_STATUS: Error=Unable to find instrumentation info\nINSTRUMENTATION_STATUS_CODE: -1');
  assert.equal(p.failed, true);
  assert.match(p.reasons.join(), /failed to start/);
});

test('ignored and assumption cases pass with QUALIFY lines', () => {
  const t = [...start(C, 'a'), ...end(C, 'a', -3), ...start(C, 'b', 2), ...end(C, 'b', -4, 'org.junit.AssumptionViolatedException: needs API 31'), ...result('OK (2 tests)')].join('\n');
  const p = parseInstrument(t);
  assert.equal(p.failed, false);
  assert.deepEqual(p.qualify, [
    `QUALIFY skipped: ${C}#a (ignored)`,
    `QUALIFY skipped: ${C}#b (org.junit.AssumptionViolatedException: needs API 31)`,
  ]);
});

test('zero cases is "no device tests"', () => {
  const p = parseInstrument(result('OK (0 tests)').join('\n'));
  assert.equal(p.failed, false);
  assert.deepEqual(p.qualify, ['QUALIFY no device tests']);
});

test('instrumentArgs', () => {
  assert.deepEqual(
    instrumentArgs({ testPackage: 'p.test', className: 'p.A#b', notAnnotation: ['x.P', 'x.T'], args: { photoDir: '/data/local/tmp/photobench-photos' }, noRestart: true }),
    ['am', 'instrument', '-w', '-r', '--no-restart', '-e', 'class', 'p.A#b', '-e', 'notAnnotation', 'x.P,x.T', '-e', 'photoDir', '/data/local/tmp/photobench-photos', 'p.test/androidx.test.runner.AndroidJUnitRunner'],
  );
});

test('manifestFacts reads the package, the target and the runner', () => {
  const xml = [
    'N: android=http://schemas.android.com/apk/res/android (line=2)',
    '  E: manifest (line=2)',
    '    A: package="com.highsierralabs.photobench.testing.test" (Raw: "com.highsierralabs.photobench.testing.test")',
    '    E: instrumentation (line=11)',
    '      A: http://schemas.android.com/apk/res/android:label(0x01010001)="Tests for com.x" (Raw: "Tests")',
    '      A: http://schemas.android.com/apk/res/android:name(0x01010003)="androidx.test.runner.AndroidJUnitRunner" (Raw: "androidx.test.runner.AndroidJUnitRunner")',
    '      A: http://schemas.android.com/apk/res/android:targetPackage(0x01010021)="com.highsierralabs.photobench.testing.test" (Raw: "x")',
  ].join('\n');
  assert.deepEqual(manifestFacts(xml), {
    package: 'com.highsierralabs.photobench.testing.test',
    targetPackage: 'com.highsierralabs.photobench.testing.test',
    runner: 'androidx.test.runner.AndroidJUnitRunner',
  });
});

test('the two-phase sequence: phase1, Home, am kill, phase2, in that order', async () => {
  const calls = [];
  const pass = (t) => ({ out: [...start(C, t), ...end(C, t, 0), ...result('OK (1 test)')].join('\n'), timedOut: false });
  const run = async (argv) => {
    calls.push(argv.join(' '));
    if (argv[1] === 'instrument') return pass(argv.find((a) => a.includes('#')).split('#')[1]);
    return { out: '', timedOut: false };
  };
  const r = await twoPhase({ run, testPackage: 'p.test', targetPackage: 'p', cls: C });
  assert.equal(r.ok, true);
  assert.equal(calls.length, 4);
  assert.match(calls[0], /^am instrument -w -r -e class .*HostSmokeTest#phase1 p\.test\//);
  assert.equal(calls[1], 'input keyevent 3');
  assert.equal(calls[2], 'am kill p');
  assert.match(calls[3], /^am instrument -w -r -e class .*#phase2 /);
});

test('two-phase stops after a failed phase1', async () => {
  const calls = [];
  const run = async (argv) => {
    calls.push(argv.join(' '));
    return { out: [...start(C, 'phase1'), ...end(C, 'phase1', -2, 'boom'), ...result('FAILURES!!!')].join('\n'), timedOut: false };
  };
  const r = await twoPhase({ run, testPackage: 'p.test', targetPackage: 'p', cls: C });
  assert.equal(r.ok, false);
  assert.equal(calls.length, 1);
});

test('two-phase passes --no-restart to both phases when asked', async () => {
  const calls = [];
  const run = async (argv) => {
    calls.push(argv.join(' '));
    const t = argv.find((a) => a.includes('#'))?.split('#')[1];
    return { out: t ? [...start(C, t), ...end(C, t, 0), ...result('OK (1 test)')].join('\n') : '', timedOut: false };
  };
  const r = await twoPhase({ run, testPackage: 'p.test', targetPackage: 'p', cls: C, noRestart: true });
  assert.equal(r.ok, true);
  assert.match(calls[0], /--no-restart -e class/);
  assert.match(calls[3], /--no-restart -e class/);
});

test('an am instrument refusal is a reason', () => {
  const p = parseInstrument('onError: commandError=true message=Attempt to invoke virtual method on a null object reference\njava.lang.NullPointerException');
  assert.equal(p.failed, true);
  assert.match(p.reasons[0], /^am instrument refused: /);
});
