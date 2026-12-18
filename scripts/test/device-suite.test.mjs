// Unit tests of device-suite.mjs's smoke build choice: only modules with @Smoke cases, and a failed build named by module.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { failedModules, hasSmokeCases } from '../device-suite.mjs';

const MODULES = [
  { dir: 'core/join', path: ':core:join' }, { dir: 'feature/join', path: ':feature:join' },
  { dir: 'feature/editor', path: ':feature:editor' }, { dir: 'imaging', path: ':imaging' }, { dir: 'app', path: ':app' },
];

test('failedModules names the modules of FAILED tasks and of compiler errors, the longest dir first', () => {
  const out = [
    '> Task :imaging:compileDebugKotlin UP-TO-DATE',
    '> Task :feature:editor:compileDebugAndroidTestKotlin FAILED',
    'e: file:///C:/x/Photo_Bench/feature/join/src/androidTest/kotlin/a/B.kt:12:5 Unresolved reference: foo',
    "* What went wrong:",
  ].join('\n');
  assert.deepEqual(failedModules(out, MODULES).sort(), ['feature/editor', 'feature/join']);
  assert.deepEqual(failedModules('BUILD FAILED\n', MODULES), []);
});

test('hasSmokeCases finds @Smoke in androidTest sources only when it is there', () => {
  const root = mkdtempSync(join(tmpdir(), 'pb-smoke-'));
  try {
    const a = join(root, 'a', 'kotlin', 'x');
    mkdirSync(a, { recursive: true });
    writeFileSync(join(a, 'T.kt'), 'class T { @Test fun x() {} }');
    assert.equal(hasSmokeCases(join(root, 'a')), false);
    writeFileSync(join(a, 'U.kt'), '@Smoke\nclass U');
    assert.equal(hasSmokeCases(join(root, 'a')), true);
    assert.equal(hasSmokeCases(join(root, 'missing')), false);
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});
