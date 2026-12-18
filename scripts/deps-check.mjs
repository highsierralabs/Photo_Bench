// deps-check 1.0: the module dependency rules of architecture.md §3.2, read from each module's build.gradle.kts
// (plans/T00-foundation.md M3).
//
// USAGE: node scripts/deps-check.mjs [--root <dir>] [--selftest]
//   --selftest  plants one bad build file per rule in a temporary copy and checks that each rule catches it.
// OUTPUT: one line per failure, "<file>:<line>: R<n> <what>", then OK or FAIL. Exit 0 clean, 1 failures, 2 bad usage.
//
// Rules:
//   R1 core/*: no Android application or library plugin (com.android.lint allowed); main configurations name no project but :core:model.
//   R2 contracts: main configurations name only :core:model.
//   R3 ui/common: main only :contracts / :core:model; :testing on androidTest only.
//   R4 imaging: main only :contracts / :core:model. feature/*: main only core/*, :contracts, :ui:common; androidTest may add
//      :imaging, :testing, :testing-ui; never another feature.
//   R5 nothing depends on :app.
//   R6 :testing, :testing-ui and testFixtures(...) only on test configurations, except testing's api(testFixtures(:core:model))
//      and testing-ui's api(:testing); testing names only :core:model, :contracts; testing-ui only :testing, :contracts, :ui:common.
//   R7 every external dependency is a libs. alias in the catalog; every catalog library's group starts with androidx. or
//      org.jetbrains.kotlinx, or is junit; junit and kotlinx-coroutines-test only on test configurations or in testing.
//   R8 no string coordinate in a build file.

import { cpSync, existsSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { realpathSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { ROOT } from './lib/paths.mjs';
import { moduleDirs, gradlePath } from './lib/modules.mjs';

const MAIN = new Set(['api', 'implementation', 'compileOnly', 'runtimeOnly', 'debugImplementation', 'releaseImplementation', 'debugApi', 'releaseApi']);
export const isTestConfig = (c) => /^(test|androidTest)/.test(c);
export const isMainConfig = (c) => MAIN.has(c);

/** The catalog's libraries: accessor ("androidx.compose.ui") -> { group, name, alias, line }. */
export function readCatalog(text) {
  const libs = new Map();
  let section = null;
  text.split(/\r?\n/).forEach((line, i) => {
    const s = /^\s*\[([^\]]+)\]/.exec(line);
    if (s) { section = s[1]; return; }
    if (section !== 'libraries') return;
    const m = /^\s*([A-Za-z0-9_.-]+)\s*=\s*(.*)$/.exec(line);
    if (!m) return;
    let group = /group\s*=\s*"([^"]+)"/.exec(m[2])?.[1];
    let name = /name\s*=\s*"([^"]+)"/.exec(m[2])?.[1];
    const mod = /module\s*=\s*"([^":]+):([^"]+)"/.exec(m[2]);
    if (mod) { group = mod[1]; name = mod[2]; }
    const plain = /^"([^":]+):([^":]+):[^"]*"/.exec(m[2]);
    if (plain) { group = plain[1]; name = plain[2]; }
    libs.set(m[1].replace(/[-_]/g, '.'), { alias: m[1], group: group ?? null, name: name ?? null, line: i + 1 });
  });
  return libs;
}

/** The dependency declarations of a build file: { config, expr, line, projects: [path], testFixtures: bool, libs: [accessor], strings: [s] }. */
export function readDeps(text) {
  const out = [];
  const lines = text.split(/\r?\n/);
  let depth = 0;
  let inDeps = false;
  let depsDepth = -1;
  lines.forEach((raw, i) => {
    const line = raw.replace(/\/\/.*$/, '');
    if (!inDeps && /^\s*dependencies\s*\{/.test(line)) {
      inDeps = true;
      depsDepth = depth;
    }
    if (inDeps) {
      const m = /^\s*([A-Za-z]+)\s*\((.*)\)\s*$/.exec(line);
      if (m && m[1] !== 'dependencies') {
        const expr = m[2];
        out.push({
          config: m[1],
          expr,
          line: i + 1,
          projects: [...expr.matchAll(/project\(\s*"(:[^"]+)"\s*\)/g)].map((x) => x[1]),
          testFixtures: /testFixtures\(/.test(expr),
          libs: [...expr.matchAll(/\blibs\.([A-Za-z0-9_.]+)/g)].map((x) => x[1]),
          strings: [...expr.matchAll(/"([^"]*)"/g)].map((x) => x[1]).filter((s) => !s.startsWith(':')),
        });
      }
    }
    for (const ch of line) {
      if (ch === '{') depth++;
      if (ch === '}') {
        depth--;
        if (inDeps && depth === depsDepth) inDeps = false;
      }
    }
  });
  return out;
}

/** The plugins a build file applies, as written (alias accessors and ids). */
export function readPlugins(text) {
  const m = /plugins\s*\{([\s\S]*?)\}/.exec(text);
  if (!m) return [];
  return [...m[1].matchAll(/alias\(libs\.plugins\.([A-Za-z0-9_.]+)\)|id\("([^"]+)"\)|`([^`]+)`/g)].map((x) => x[1] ?? x[2] ?? x[3]);
}

/** Every rule over one tree. Returns failures as strings. */
export function checkTree(root = ROOT) {
  const failures = [];
  const fail = (file, line, rule, what) => failures.push(`${file}:${line}: ${rule} ${what}`);
  const catalogFile = 'gradle/libs.versions.toml';
  const catalog = readCatalog(readFileSync(join(root, catalogFile), 'utf8'));
  for (const [acc, lib] of catalog) {
    const g = lib.group ?? '';
    if (!(g.startsWith('androidx.') || g === 'org.jetbrains.kotlinx' || g.startsWith('org.jetbrains.kotlinx.') || g === 'junit')) {
      fail(catalogFile, lib.line, 'R7', `catalog library ${lib.alias} has group "${g || '?'}": only androidx.*, org.jetbrains.kotlinx or junit`);
    }
  }
  const dirs = moduleDirs(root);
  const files = [...dirs.map((d) => ({ dir: d, file: `${d}/build.gradle.kts` })), { dir: '', file: 'build.gradle.kts' }];
  for (const { dir, file } of files) {
    const full = join(root, file);
    if (!existsSync(full)) {
      if (dir) fail(file, 0, 'R0', 'build file missing');
      continue;
    }
    const text = readFileSync(full, 'utf8');
    const deps = readDeps(text);
    const plugins = readPlugins(text);
    const self = dir ? gradlePath(dir, root) : ":";
    const isCore = dir.startsWith('core/');
    const isFeature = dir.startsWith('feature/');

    if (isCore && plugins.some((p) => /^android\.(application|library)$/.test(p) || /^com\.android\.(application|library)$/.test(p))) {
      fail(file, 1, 'R1', 'a core module applies an Android application or library plugin');
    }
    // R8: no string coordinate anywhere in a dependency declaration, and none in the file at all.
    text.split(/\r?\n/).forEach((l, i) => {
      for (const m of l.matchAll(/"([A-Za-z0-9_.-]+:[A-Za-z0-9_.-]+(:[^"]*)?)"/g)) {
        if (!m[1].startsWith(':')) fail(file, i + 1, 'R8', `string coordinate "${m[1]}"`);
      }
    });
    for (const d of deps) {
      const main = isMainConfig(d.config);
      const test = isTestConfig(d.config);
      const androidTest = d.config.startsWith('androidTest');
      for (const p of d.projects) {
        if (p === ':app') fail(file, d.line, 'R5', `depends on :app`);
        const isTestingLib = p === ':testing' || p === ':testing-ui';
        if (isCore && main && p !== ':core:model') fail(file, d.line, 'R1', `core module names ${p} on ${d.config}`);
        if (dir === 'contracts' && main && p !== ':core:model') fail(file, d.line, 'R2', `contracts names ${p}`);
        if (dir === 'ui/common') {
          if (main && ![':contracts', ':core:model'].includes(p)) fail(file, d.line, 'R3', `ui/common names ${p} on ${d.config}`);
          if (p === ':testing' && !androidTest) fail(file, d.line, 'R3', `:testing on ${d.config} (androidTest only)`);
        }
        if (dir === 'imaging' && main && ![':contracts', ':core:model'].includes(p)) fail(file, d.line, 'R4', `imaging names ${p} on ${d.config}`);
        if (isFeature) {
          if (p.startsWith(':feature:') && p !== self) fail(file, d.line, 'R4', `a feature names another feature, ${p}`);
          else if (main && !(p.startsWith(':core:') || p === ':contracts' || p === ':ui:common')) fail(file, d.line, 'R4', `a feature names ${p} on ${d.config}`);
          else if (androidTest && !(p.startsWith(':core:') || [':contracts', ':ui:common', ':imaging', ':testing', ':testing-ui'].includes(p))) {
            fail(file, d.line, 'R4', `a feature's androidTest names ${p}`);
          }
        }
        if (dir === 'testing' && ![':core:model', ':contracts'].includes(p)) fail(file, d.line, 'R6', `testing names ${p}`);
        if (dir === 'testing-ui' && ![':testing', ':contracts', ':ui:common'].includes(p)) fail(file, d.line, 'R6', `testing-ui names ${p}`);
        const exempt = (dir === 'testing' && d.testFixtures && p === ':core:model') || (dir === 'testing-ui' && p === ':testing');
        if ((isTestingLib || d.testFixtures) && !test && !exempt) fail(file, d.line, 'R6', `${d.testFixtures ? `testFixtures(${p})` : p} on ${d.config}, not a test configuration`);
      }
      for (const acc of d.libs) {
        if (acc.startsWith('plugins.') || acc.startsWith('versions.') || acc.startsWith('bundles.')) continue;
        const lib = catalog.get(acc);
        if (!lib) {
          fail(file, d.line, 'R7', `libs.${acc} is not in the catalog`);
          continue;
        }
        const testOnly = lib.group === 'junit' || lib.name === 'kotlinx-coroutines-test';
        if (testOnly && !test && dir !== 'testing') fail(file, d.line, 'R7', `${lib.alias} on ${d.config}, not a test configuration`);
      }
      if (d.libs.length === 0 && d.projects.length === 0) {
        if (!d.strings.length) fail(file, d.line, 'R7', `dependency "${d.expr}" is not a libs. alias or a project`);
      }
    }
  }
  return failures;
}

/** Plants one fault per rule in a temporary copy of the build files and checks each is caught. */
export function selftest(root = ROOT, log = console.log) {
  const plants = [
    ['R1', 'core/geometry/build.gradle.kts', (t) => t.replace('api(project(":core:model"))', 'api(project(":core:model"))\n    implementation(project(":core:meta"))')],
    ['R2', 'contracts/build.gradle.kts', (t) => t.replace('api(project(":core:model"))', 'api(project(":core:model"))\n    implementation(project(":core:meta"))')],
    ['R3', 'ui/common/build.gradle.kts', (t) => t.replace('api(project(":contracts"))', 'api(project(":contracts"))\n    implementation(project(":imaging"))')],
    ['R4', 'feature/editor/build.gradle.kts', (t) => t.replace('implementation(project(":ui:common"))', 'implementation(project(":ui:common"))\n    implementation(project(":feature:markup"))')],
    ['R5', 'imaging/build.gradle.kts', (t) => t.replace('api(project(":contracts"))', 'api(project(":contracts"))\n    androidTestImplementation(project(":app"))')],
    ['R6', 'imaging/build.gradle.kts', (t) => t.replace('api(project(":contracts"))', 'api(project(":contracts"))\n    implementation(testFixtures(project(":core:model")))')],
    ['R7', 'gradle/libs.versions.toml', (t) => t.replace('[libraries]', '[libraries]\nokhttp = { group = "com.squareup.okhttp3", name = "okhttp", version = "4.12.0" }')],
    ['R8', 'imaging/build.gradle.kts', (t) => t.replace('api(project(":contracts"))', 'api(project(":contracts"))\n    implementation("androidx.core:core:1.0.0")')],
  ];
  const copy = mkdtempSync(join(tmpdir(), 'pb-deps-'));
  let ok = true;
  try {
    const files = ['settings.gradle.kts', 'build.gradle.kts', 'gradle/libs.versions.toml', ...moduleDirs(root).map((d) => `${d}/build.gradle.kts`)];
    const copyAll = () => { for (const f of files) if (existsSync(join(root, f))) cpSync(join(root, f), join(copy, f), { recursive: true }); };
    copyAll();
    const base = checkTree(copy);
    if (base.length) {
      log(`selftest: the unplanted copy already fails:\n  ${base.join('\n  ')}`);
      return false;
    }
    for (const [rule, file, edit] of plants) {
      copyAll();
      const before = readFileSync(join(copy, file), 'utf8');
      const after = edit(before);
      if (after === before) { log(`selftest ${rule}: the plant did not apply to ${file}`); ok = false; continue; }
      writeFileSync(join(copy, file), after);
      const got = checkTree(copy).filter((f) => f.includes(`: ${rule} `));
      log(`selftest ${rule}: ${got.length ? 'caught' : 'MISSED'}${got.length ? ` (${got[0].replace(/^[^:]+:\d+: /, '')})` : ''}`);
      if (!got.length) ok = false;
    }
  } finally {
    rmSync(copy, { recursive: true, force: true });
  }
  return ok;
}

function main(argv) {
  let root = ROOT;
  let self = false;
  for (let i = 0; i < argv.length; i++) {
    if (argv[i] === '--root' && argv[i + 1]) root = argv[++i];
    else if (argv[i] === '--selftest') self = true;
    else {
      console.error('usage: node scripts/deps-check.mjs [--root <dir>] [--selftest]');
      return 2;
    }
  }
  if (self) {
    const ok = selftest(root);
    console.log(ok ? 'SELFTEST OK: all eight rules caught their plant' : 'SELFTEST FAIL');
    return ok ? 0 : 1;
  }
  const failures = checkTree(root);
  for (const f of failures) console.log(f);
  console.log(failures.length ? `FAIL: ${failures.length} problem(s)` : `OK: ${moduleDirs(root).length} modules follow R1 to R8`);
  return failures.length ? 1 : 0;
}

function isMain() {
  try {
    return realpathSync(process.argv[1]).toLowerCase() === realpathSync(fileURLToPath(import.meta.url)).toLowerCase();
  } catch {
    return false;
  }
}

if (isMain()) process.exit(main(process.argv.slice(2)));
