// Unit tests of scripts/lib/modules.mjs: module dirs, kinds, and which plan owns which module.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { gradlePath, kindOf, moduleDirs, modulesOfPlan, namespaceOf, readModules } from '../lib/modules.mjs';

test('moduleDirs reads include lines in order', () => {
  const s = 'rootProject.name = "X"\ninclude(":app")\ninclude(":core:model")\n// include(":nope")\ninclude(":feature:editor")\n';
  assert.deepEqual(moduleDirs('.', s), ['app', 'core/model', 'feature/editor']);
  assert.equal(gradlePath('feature/editor'), ':feature:editor');
});

test('kindOf and namespaceOf', () => {
  assert.equal(kindOf('plugins {\n    alias(libs.plugins.android.application)\n}'), 'application');
  assert.equal(kindOf('plugins {\n    alias(libs.plugins.android.library)\n    alias(libs.plugins.kotlin.compose)\n}'), 'library');
  assert.equal(kindOf('plugins {\n    alias(libs.plugins.kotlin.jvm)\n    alias(libs.plugins.android.lint)\n}'), 'jvm');
  assert.equal(namespaceOf('android {\n    namespace = "a.b.c"\n}'), 'a.b.c');
});

test('the real tree: seventeen modules with their kinds and test packages', () => {
  const ms = readModules();
  // v1.4: feature/gallery (T14) is the sixteenth. v1.6: feature/blur (T15) is the seventeenth.
  assert.equal(ms.length, 17);
  const by = Object.fromEntries(ms.map((m) => [m.dir, m]));
  assert.equal(by['core/model'].kind, 'jvm');
  assert.equal(by['testing'].kind, 'library');
  assert.equal(by['app'].kind, 'application');
  assert.equal(by['testing-ui'].testPackage, 'com.highsierralabs.photobench.testing.ui.test');
  assert.equal(by['feature/join'].testPackage, 'com.highsierralabs.photobench.feature.join.test');
  assert.equal(by['feature/gallery'].testPackage, 'com.highsierralabs.photobench.feature.gallery.test');
  assert.equal(by['feature/blur'].testPackage, 'com.highsierralabs.photobench.feature.blur.test');
});

test('a plan owns the modules whose src its owns list covers', () => {
  const ms = readModules();
  const dirs = (owns) => modulesOfPlan({ file: 'plans/Tx.md', owns }, ms).map((m) => m.dir).sort();
  assert.deepEqual(dirs(['plans/T05-editor.md', 'feature/editor/src/**']), ['feature/editor']);
  assert.deepEqual(dirs(['app/src/**', 'app/proguard-rules.pro']), ['app']);
  assert.deepEqual(dirs(['ui/common/src/**', 'testing-ui/src/**']), ['testing-ui', 'ui/common']);
  assert.deepEqual(dirs(['core/model/**', 'contracts/**', 'testing/**', 'scripts/**', 'imaging/build.gradle.kts']), ['contracts', 'core/model', 'testing']);
  assert.deepEqual(dirs(['README.md', 'docs/BUILD.md', 'tools/**']), []);
});
