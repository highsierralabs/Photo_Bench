// Unit tests of scripts/lib/external-checks.mjs (the checks/*.mjs runner) and drive.mjs's argument parsing, with fake
// check scripts in a temporary folder: a pass, a fail, a skip, a QUALIFY line, a timeout.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { listChecks, runCheck, runChecks } from '../lib/external-checks.mjs';
import { appDebugApk, parseCheckArgs } from '../lib/drive.mjs';
import { ownsMatcher } from '../plans-check.mjs';
import { modulesOfPlan } from '../lib/modules.mjs';

function fakeChecks(files) {
  const dir = mkdtempSync(join(tmpdir(), 'pb-checks-'));
  for (const [name, body] of Object.entries(files)) writeFileSync(join(dir, name), body);
  return dir;
}

const ARGS = { on: 'phone', task: 'T10', buildRoot: '.tmp/T10/b' };

test('a check gets --on, --task and --build-root, and every line it prints is passed through', async () => {
  const dir = fakeChecks({
    'a-pass.mjs': "console.log('argv ' + process.argv.slice(2).join(' ')); console.log('QUALIFY restore checked by screenshot only'); console.error('to stderr');",
  });
  try {
    const lines = [];
    const r = await runCheck(join(dir, 'a-pass.mjs'), { ...ARGS, log: (l) => lines.push(l) });
    assert.equal(r.status, 'pass');
    assert.equal(r.code, 0);
    assert.ok(lines.includes('argv --on phone --task T10 --build-root .tmp/T10/b'), lines.join('|'));
    assert.ok(lines.includes('QUALIFY restore checked by screenshot only'));
    assert.ok(lines.includes('to stderr'));
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});

test('runChecks: pass, fail, skip with its reason, a QUALIFY line, and a timeout, in name order', async () => {
  const dir = fakeChecks({
    'b-pass.mjs': "console.log('QUALIFY pass with a limit');",
    'c-fail.mjs': "console.log('the restored crop is gone'); process.exit(1);",
    'd-skip.mjs': "console.log('no debug APK in the build root'); process.exit(3);",
    'e-slow.mjs': 'setTimeout(() => {}, 20000);',
    'e-weird.mjs': 'process.exit(7);',
    'not-a-check.txt': 'x',
  });
  try {
    assert.deepEqual(listChecks(dir).map((f) => f.split(/[\\/]/).pop()), ['b-pass.mjs', 'c-fail.mjs', 'd-skip.mjs', 'e-slow.mjs', 'e-weird.mjs']);
    const lines = [];
    const r = await runChecks({ ...ARGS, dir, timeoutMs: 1500, log: (l) => lines.push(l) });
    assert.deepEqual(r.results.map((x) => [x.name, x.status]), [
      ['b-pass', 'pass'], ['c-fail', 'fail'], ['d-skip', 'skip'], ['e-slow', 'timeout'], ['e-weird', 'fail'],
    ]);
    assert.equal(r.ok, false);
    assert.ok(lines.includes('QUALIFY pass with a limit'));
    assert.ok(lines.includes('the restored crop is gone'));
    assert.ok(lines.includes('QUALIFY external check d-skip skipped: no debug APK in the build root'), lines.join('|'));
    assert.ok(lines.some((l) => /^external check e-slow: FAIL \(killed after 2 s\)$/.test(l)), lines.join('|'));
    assert.ok(lines.some((l) => /^external check e-weird: FAIL \(exit 7/.test(l)));
    assert.ok(lines.some((l) => /^external check b-pass: PASS/.test(l)));
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});

test('only passes and skips: ok', async () => {
  const dir = fakeChecks({ 'a.mjs': '', 'b.mjs': "console.log('emulator has no camera'); process.exit(3);" });
  try {
    const r = await runChecks({ ...ARGS, dir, log: () => {} });
    assert.equal(r.ok, true);
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});

test('no checks folder, or an empty one: ok with "QUALIFY no external checks"', async () => {
  const lines = [];
  const r = await runChecks({ ...ARGS, dir: join(tmpdir(), 'pb-no-such-checks-folder'), log: (l) => lines.push(l) });
  assert.equal(r.ok, true);
  assert.deepEqual(lines, ['QUALIFY no external checks']);
  const empty = fakeChecks({});
  try {
    const lines2 = [];
    assert.equal((await runChecks({ ...ARGS, dir: empty, log: (l) => lines2.push(l) })).ok, true);
    assert.deepEqual(lines2, ['QUALIFY no external checks']);
  } finally {
    rmSync(empty, { recursive: true, force: true });
  }
});

test('parseCheckArgs: the three arguments, an emulator role only, the build root made absolute', () => {
  const o = parseCheckArgs(['--on', 'phone2', '--task', 'T10', '--build-root', '.tmp/T10/b']);
  assert.equal(o.on, 'phone2');
  assert.equal(o.task, 'T10');
  assert.match(o.buildRoot.replaceAll('\\', '/'), /\/\.tmp\/T10\/b$/);
  assert.throws(() => parseCheckArgs(['--on', 'real-phone', '--task', 'T10', '--build-root', 'x']), /emulator role/);
  assert.throws(() => parseCheckArgs(['--on', 'phone', '--task', 'T10']), /missing --build-root/);
  assert.throws(() => parseCheckArgs(['--on', 'phone', '--task', 'T10', '--build-root', 'x', '--extra', 'y']), /unknown argument/);
});

test('a plan owning checks/** runs the checks (check-task) and gains no Gradle module from it', () => {
  const t10 = { file: 'plans/T10-app.md', owns: ['plans/T10-app.md', 'app/src/**', 'checks/**'] };
  const t05 = { file: 'plans/T05-editor.md', owns: ['plans/T05-editor.md', 'feature/editor/src/**'] };
  assert.equal(ownsMatcher(t10)('checks/x.mjs'), true);
  assert.equal(ownsMatcher(t10)('checks/lib/helper.js'), true);
  assert.equal(ownsMatcher(t05)('checks/x.mjs'), false);
  const modules = [{ dir: 'app', lintOnly: false }, { dir: 'feature/editor', lintOnly: false }];
  assert.deepEqual(modulesOfPlan(t10, modules).map((m) => m.dir), ['app']);
});

test('appDebugApk finds <build root>/app/outputs/apk/debug/*.apk, null when absent', () => {
  const root = mkdtempSync(join(tmpdir(), 'pb-broot-'));
  try {
    assert.equal(appDebugApk(root), null);
    const d = join(root, 'app', 'outputs', 'apk', 'debug');
    mkdirSync(d, { recursive: true });
    writeFileSync(join(d, 'app-debug.apk'), 'x');
    assert.equal(appDebugApk(root), join(d, 'app-debug.apk'));
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});
