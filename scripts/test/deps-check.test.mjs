// Unit tests of scripts/deps-check.mjs: the parsers, the real tree, and the eight planted faults.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { checkTree, readCatalog, readDeps, readPlugins, selftest } from '../deps-check.mjs';

test('readDeps finds configurations, projects, testFixtures and aliases with their lines', () => {
  const t = [
    'plugins {', '    alias(libs.plugins.kotlin.jvm)', '}', '', 'dependencies {',
    '    api(project(":core:model"))', '    testImplementation(testFixtures(project(":core:model")))',
    '    implementation(platform(libs.androidx.compose.bom))', '    // implementation(project(":app"))', '}',
  ].join('\n');
  const d = readDeps(t);
  assert.equal(d.length, 3);
  assert.deepEqual(d[0], { config: 'api', expr: 'project(":core:model")', line: 6, projects: [':core:model'], testFixtures: false, libs: [], strings: [] });
  assert.equal(d[1].testFixtures, true);
  assert.deepEqual(d[2].libs, ['androidx.compose.bom']);
  assert.deepEqual(readPlugins(t), ['kotlin.jvm']);
});

test('readCatalog maps accessors to groups', () => {
  const c = readCatalog('[versions]\na = "1"\n[libraries]\nandroidx-core-ktx = { group = "androidx.core", name = "core-ktx", version.ref = "a" }\njunit = { module = "junit:junit", version = "4" }\n[plugins]\nx = { id = "y" }\n');
  assert.equal(c.get('androidx.core.ktx').group, 'androidx.core');
  assert.equal(c.get('junit').name, 'junit');
  assert.equal(c.size, 2);
});

test('the real tree follows every rule', () => {
  assert.deepEqual(checkTree(), []);
});

test('the self-test catches all eight plants', () => {
  const lines = [];
  assert.equal(selftest(undefined, (l) => lines.push(l)), true, lines.join('\n'));
  assert.equal(lines.filter((l) => / caught/.test(l)).length, 8);
});
