// lint-core 1.0: the API lint (NewApi, minSdk 29) of the pure modules (plans/T00-foundation.md M7 item 2, D-T00-39).
//
// The core modules are Kotlin JVM modules, and lint's NewApi check does not run on them, not even through the app's
// `lint { checkDependencies = true }` (observed 2026-12-17: arrayListOf(1).removeFirst() planted in core/model passed
// :app:lintRelease; the same line in contracts failed it). So this writes a small separate Gradle build under
// .tmp/<id>/lint-core/ (generated, never tracked): one Android library whose Kotlin sources are the real core modules'
// src/main/kotlin folders, linted for NewApi against minSdk 29. The repository's wrapper and version catalog are used.

import { mkdirSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { spawn } from 'node:child_process';
import { ROOT, cmdQuote, gradleEnv, sdkDir } from './paths.mjs';

export const CORE_DIRS = ['core/model', 'core/geometry', 'core/meta', 'core/join'];
const fwd = (p) => p.replaceAll('\\', '/');

/** Writes the lint build for id; returns its folder. */
/** srcRoot: where the core folders are (the repository; a copy for the planted-fault proof). */
export function writeLintBuild(id, srcRoot = ROOT) {
  const dir = join(ROOT, '.tmp', id, 'lint-core');
  mkdirSync(join(dir, 'lintcheck'), { recursive: true });
  writeFileSync(join(dir, 'settings.gradle.kts'), [
    'pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }',
    'dependencyResolutionManagement {',
    '    repositories { google(); mavenCentral() }',
    `    versionCatalogs { create("libs") { from(files("${fwd(join(ROOT, 'gradle', 'libs.versions.toml'))}")) } }`,
    '}',
    'rootProject.name = "PhotoBenchLintCore"',
    'include(":lintcheck")',
    '',
  ].join('\n'));
  writeFileSync(join(dir, 'build.gradle.kts'), 'plugins {\n    alias(libs.plugins.android.library) apply false\n}\n');
  writeFileSync(join(dir, 'gradle.properties'), 'android.useAndroidX=true\norg.gradle.caching=false\n');
  writeFileSync(join(dir, 'lintcheck', 'build.gradle.kts'), [
    'plugins {',
    '    alias(libs.plugins.android.library)',
    '}',
    'android {',
    '    namespace = "com.highsierralabs.photobench.lintcheck"',
    '    compileSdk { version = release(36) { minorApiLevel = 1 } }',
    '    defaultConfig { minSdk = 29 }',
    '    compileOptions {',
    '        sourceCompatibility = JavaVersion.VERSION_17',
    '        targetCompatibility = JavaVersion.VERSION_17',
    '    }',
    '    sourceSets {',
    '        getByName("main") {',
    `            kotlin.directories += listOf(${CORE_DIRS.map((d) => `"${fwd(join(srcRoot, d, 'src', 'main', 'kotlin'))}"`).join(', ')})`,
    '        }',
    '    }',
    '    lint {',
    '        checkOnly += "NewApi"',
    '        abortOnError = true',
    '    }',
    '}',
    '',
  ].join('\n'));
  return dir;
}

/** Runs the lint for id. Resolves { code, secs, out, errors: [lines] }. */
export function runLintCore(id, { onLine, srcRoot = ROOT } = {}) {
  const dir = writeLintBuild(id, srcRoot);
  const args = [
    '-p', dir, '--project-cache-dir', join(dir, '.gc'), '--console=plain',
    '-Dorg.gradle.jvmargs=-Xmx2g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8', '-Dorg.gradle.daemon.idletimeout=600000',
    '-Pkotlin.compiler.execution.strategy=in-process', '--max-workers=4', ':lintcheck:lintRelease',
  ];
  const line = [cmdQuote(join(ROOT, 'gradlew.bat')), ...args.map(cmdQuote)].join(' ');
  const t0 = Date.now();
  return new Promise((res) => {
    const child = process.platform === 'win32'
      ? spawn('cmd.exe', ['/d', '/s', '/c', `"${line}"`], { cwd: ROOT, env: { ...gradleEnv(), ANDROID_HOME: sdkDir() }, windowsVerbatimArguments: true })
      : spawn(join(ROOT, 'gradlew'), args, { cwd: ROOT, env: { ...gradleEnv(), ANDROID_HOME: sdkDir() } });
    let out = '';
    const take = (d) => {
      out += d;
      if (onLine) d.toString().split(/\r?\n/).filter(Boolean).forEach(onLine);
    };
    child.stdout.on('data', take);
    child.stderr.on('data', take);
    child.on('close', (code) => {
      const errors = [...new Set(out.split(/\r?\n/).filter((l) => /Error: .*\[NewApi\]/.test(l)).map((l) => l.replace(fwd(ROOT), '.').replace(ROOT, '.')))];
      res({ code: code ?? 1, secs: (Date.now() - t0) / 1000, out, errors });
    });
  });
}
