// gradle 1.0: an isolated Gradle run per task (plans/T00-foundation.md M1 d, D-T00-03, D-T00-04).
// Every module's outputs land in .tmp/<id>/b/<module dir>/; the project cache and Kotlin's folder are per task too, so
// two tasks' runs neither collide nor queue (proved in M1). Never `--stop`: idle daemons end by themselves.

import { spawn } from 'node:child_process';
import { existsSync, mkdirSync, readdirSync, readFileSync, statSync } from 'node:fs';
import { join, relative } from 'node:path';
import { ROOT, gradleCommand, gradleEnv } from './paths.mjs';

/** The build root of an isolated run, relative to ROOT. */
export const buildRootOf = (id) => `.tmp/${id}/b`;

/** The arguments that make a run isolated for id. */
export function isolatedArgs(id) {
  return [
    `-Ppb.buildRoot=${buildRootOf(id)}`,
    '--project-cache-dir', `.tmp/${id}/gc`,
    `-Pkotlin.project.persistent.dir=.tmp/${id}/kotlin`,
    '-Dorg.gradle.jvmargs=-Xmx2g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8',
    '-Dorg.gradle.daemon.idletimeout=600000',
    '-Pkotlin.compiler.execution.strategy=in-process',
    '--max-workers=4',
    '--console=plain',
  ];
}

/**
 * Runs Gradle for id with tasks. Lines go to onLine (default: printed, with progress noise left out). Resolves
 * { code, out, secs }. extra: more arguments (e.g. --continue).
 */
export function runGradle(id, tasks, { extra = [], onLine, quiet = false } = {}) {
  mkdirSync(join(ROOT, '.tmp', id), { recursive: true });
  const { cmd, args, verbatim } = gradleCommand([...isolatedArgs(id), ...extra, ...tasks]);
  const t0 = Date.now();
  return new Promise((res) => {
    const child = spawn(cmd, args, { cwd: ROOT, env: gradleEnv(), windowsVerbatimArguments: verbatim });
    let out = '';
    let partial = '';
    const take = (d) => {
      const s = d.toString();
      out += s;
      partial += s;
      const lines = partial.split(/\r?\n/);
      partial = lines.pop();
      for (const l of lines) emit(l);
    };
    const emit = (l) => {
      if (onLine) return onLine(l);
      if (quiet) return;
      if (/^> Task .*(UP-TO-DATE|NO-SOURCE|SKIPPED|FROM-CACHE)$/.test(l) || /^> Task /.test(l)) return;
      if (/Consider enabling configuration cache|^\s*$/.test(l)) return;
      console.log(`  gradle| ${l}`);
    };
    child.stdout.on('data', take);
    child.stderr.on('data', take);
    child.on('close', (code) => {
      if (partial) emit(partial);
      res({ code: code ?? 1, out, secs: (Date.now() - t0) / 1000 });
    });
  });
}

/** The module's output folder inside id's build root. */
export function moduleBuildDir(id, moduleDir) {
  return join(ROOT, buildRootOf(id), moduleDir);
}

/** The APKs under dir (non-recursive into subfolders other than the given one). */
export function apksIn(dir) {
  if (!existsSync(dir)) return [];
  return readdirSync(dir).filter((f) => f.endsWith('.apk')).map((f) => join(dir, f));
}

export function androidTestApk(id, moduleDir) {
  return apksIn(join(moduleBuildDir(id, moduleDir), 'outputs', 'apk', 'androidTest', 'debug'))[0] ?? null;
}

/** JUnit XML results of a module's JVM tests: { tests, failures, errors, skipped, failed: [names] }. */
export function junitResults(id, moduleDir) {
  const base = join(moduleBuildDir(id, moduleDir), 'test-results');
  const sum = { tests: 0, failures: 0, errors: 0, skipped: 0, failed: [], files: 0 };
  if (!existsSync(base)) return sum;
  const walk = (d) => {
    for (const f of readdirSync(d)) {
      const p = join(d, f);
      if (statSync(p).isDirectory()) walk(p);
      else if (/^TEST-.*\.xml$/.test(f)) {
        const x = readFileSync(p, 'utf8');
        const head = /<testsuite\b[^>]*>/.exec(x)?.[0] ?? '';
        const attr = (k) => Number(new RegExp(`\\b${k}="(\\d+)"`).exec(head)?.[1] ?? 0);
        sum.files++;
        sum.tests += attr('tests');
        sum.failures += attr('failures');
        sum.errors += attr('errors');
        sum.skipped += attr('skipped');
        for (const m of x.matchAll(/<testcase name="([^"]*)" classname="([^"]*)"[^>]*>\s*<(failure|error)\b/g)) sum.failed.push(`${m[2]}#${m[1]}`);
      }
    }
  };
  walk(base);
  return sum;
}

export const rel = (p) => relative(ROOT, p).replaceAll('\\', '/');
