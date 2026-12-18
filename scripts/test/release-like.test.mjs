// Unit tests of the release-like flavour (plans/T00-foundation.md Follow-up 2): the default Gradle arguments and tasks are
// exactly what they were, the release-like ones add -Ppb.benchRelease=true in a build root of their own, and the phone
// suite passes the flavour on (with a fake device: nothing here talks to a real one).
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { DEBUG, RELEASE_LIKE, RELEASE_LIKE_LINE, androidTestTask, buildRootOf, isolatedArgs, testVariantOf } from '../lib/gradle.mjs';
import { gradleTasks } from '../check-task.mjs';
import { phone } from '../device-suite.mjs';
import { parseArgs } from '../device.mjs';

const editor = { dir: 'feature/editor', path: ':feature:editor', kind: 'library' };
const app = { dir: 'app', path: ':app', kind: 'application' };
const model = { dir: 'core/model', path: ':core:model', kind: 'jvm' };

test('the default flavour gives the arguments of every run so far', () => {
  assert.deepEqual(isolatedArgs('T05'), [
    '-Ppb.buildRoot=.tmp/T05/b', '--project-cache-dir', '.tmp/T05/gc', '-Pkotlin.project.persistent.dir=.tmp/T05/kotlin',
    '-Dorg.gradle.jvmargs=-Xmx2g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8', '-Dorg.gradle.daemon.idletimeout=600000',
    '-Pkotlin.compiler.execution.strategy=in-process', '--max-workers=4', '--console=plain',
  ]);
  assert.deepEqual(isolatedArgs('T05', DEBUG), isolatedArgs('T05'));
  assert.equal(buildRootOf('T05'), '.tmp/T05/b');
  assert.ok(!isolatedArgs('T05').some((a) => a.includes('benchRelease')));
});

test('release-like passes the property in its own build root, project cache and Kotlin folder', () => {
  const a = isolatedArgs('T05', RELEASE_LIKE);
  assert.ok(a.includes('-Ppb.benchRelease=true'));
  assert.ok(a.includes('-Ppb.buildRoot=.tmp/T05/r'));
  assert.equal(a[a.indexOf('--project-cache-dir') + 1], '.tmp/T05/gc-r');
  assert.ok(a.includes('-Pkotlin.project.persistent.dir=.tmp/T05/kotlin-r'));
  assert.equal(RELEASE_LIKE_LINE, 'release-like: non-debuggable test APKs');
});

test('libraries switch to the release test variant; the app keeps debug', () => {
  assert.equal(androidTestTask(editor), ':feature:editor:assembleDebugAndroidTest');
  assert.equal(androidTestTask(editor, RELEASE_LIKE), ':feature:editor:assembleReleaseAndroidTest');
  assert.equal(androidTestTask(app, RELEASE_LIKE), ':app:assembleDebugAndroidTest');
  assert.equal(testVariantOf('library', RELEASE_LIKE), 'release');
  assert.equal(testVariantOf('library'), 'debug');
});

test('check-task: default tasks unchanged; release-like builds only the test APKs', () => {
  assert.deepEqual(gradleTasks([model, editor]), [':core:model:test', ':feature:editor:testDebugUnitTest', ':feature:editor:assembleDebug', ':feature:editor:assembleDebugAndroidTest']);
  assert.deepEqual(gradleTasks([model, editor], RELEASE_LIKE), [':feature:editor:assembleReleaseAndroidTest']);
  assert.deepEqual(gradleTasks([app], RELEASE_LIKE), [':app:assembleDebugAndroidTest', ':app:assembleDebug']);
  assert.equal(parseArgs(['T05', '--device', '--phone-suite-dry-run', '--release-like'])['release-like'], true);
});

test('--phone --release-like prints the line and builds release-like (fake device, no photos)', async () => {
  const logs = [];
  let flavourSeen = null;
  const code = await phone({
    log: (l) => logs.push(l), env: {}, releaseLike: true,
    findPhone: () => ({ serial: 'FAKEPHONE01', role: 'real-phone' }),
    shell: () => ({ code: 0, stdout: '', stderr: '' }),
    adb: () => ({ code: 0, stdout: 'Success', stderr: '' }),
    build: async (log, only, o) => { flavourSeen = o?.flavour; return []; },
    run: async () => { throw new Error('no module to run'); },
  });
  assert.equal(code, 0, logs.join('\n'));
  assert.equal(flavourSeen, RELEASE_LIKE);
  assert.ok(logs.includes(RELEASE_LIKE_LINE), logs.join('\n'));
});

test('--phone without the option builds debug and says nothing of release-like', async () => {
  const logs = [];
  let flavourSeen = null;
  await phone({
    log: (l) => logs.push(l), env: {},
    findPhone: () => ({ serial: 'FAKEPHONE01', role: 'real-phone' }),
    shell: () => ({ code: 0, stdout: '', stderr: '' }),
    adb: () => ({ code: 0, stdout: 'Success', stderr: '' }),
    build: async (log, only, o) => { flavourSeen = o?.flavour; return []; },
  });
  assert.equal(flavourSeen, DEBUG);
  assert.ok(!logs.some((l) => /release-like/.test(l)), logs.join('\n'));
});
