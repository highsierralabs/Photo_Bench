// modules 1.0: the Gradle modules, their kinds and packages, and which plan owns which (plans/T00-foundation.md M3).

import { existsSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { ROOT } from './paths.mjs';
import { findPlan, ownsMatcher, readPlans } from '../plans-check.mjs';

/** Module dirs from settings.gradle.kts, in file order: include(":feature:editor") -> "feature/editor". */
export function moduleDirs(root = ROOT, settingsText = null) {
  const text = settingsText ?? readFileSync(join(root, 'settings.gradle.kts'), 'utf8');
  const out = [];
  for (const m of text.matchAll(/^\s*include\(\s*"(:[^"]+)"\s*\)/gm)) out.push(m[1].slice(1).replaceAll(':', '/'));
  return out;
}

export const gradlePath = (dir) => ':' + dir.replaceAll('/', ':');

/** 'jvm' | 'library' | 'application' | 'unknown', from the plugins a build file applies. Pure. */
export function kindOf(buildText) {
  if (/libs\.plugins\.android\.application|id\("com\.android\.application"\)/.test(buildText)) return 'application';
  if (/libs\.plugins\.android\.library|id\("com\.android\.library"\)/.test(buildText)) return 'library';
  if (/libs\.plugins\.kotlin\.jvm|kotlin\("jvm"\)|id\("org\.jetbrains\.kotlin\.jvm"\)/.test(buildText)) return 'jvm';
  return 'unknown';
}

export function namespaceOf(buildText) {
  return /^\s*namespace\s*=\s*"([^"]+)"/m.exec(buildText)?.[1] ?? null;
}

/** Every module: { dir, path, kind, namespace, testPackage, buildFile }. */
export function readModules(root = ROOT) {
  return moduleDirs(root).map((dir) => {
    const buildFile = join(root, dir, 'build.gradle.kts');
    const text = existsSync(buildFile) ? readFileSync(buildFile, 'utf8') : '';
    const kind = kindOf(text);
    const namespace = namespaceOf(text);
    const testPackage = kind === 'library' || kind === 'application' ? `${namespace}.test` : null;
    return { dir, path: gradlePath(dir), kind, namespace, testPackage, buildFile, buildText: text };
  });
}

/** The modules a plan owns: those for which its owns list accepts "<dir>/src/main/kotlin/x.kt". */
export function modulesOfPlan(plan, modules) {
  const owned = ownsMatcher(plan);
  return modules.filter((m) => owned(`${m.dir}/src/main/kotlin/x.kt`));
}

/** The plan for a task id ("T05" or "T05-editor") and its modules; plan null when there is none. */
export function planModules(task, root = ROOT) {
  const plans = readPlans(root);
  const plan = findPlan(plans, task);
  const modules = readModules(root);
  return { plans, plan, modules: plan ? modulesOfPlan(plan, modules) : [], all: modules };
}

/** The Gradle tasks that build and unit-test a module (check-task step 3). */
export function buildTasks(m) {
  if (m.kind === 'jvm') return [`${m.path}:test`];
  if (m.kind === 'library') return [`${m.path}:testDebugUnitTest`, `${m.path}:assembleDebug`, `${m.path}:assembleDebugAndroidTest`];
  if (m.kind === 'application') return [`${m.path}:testDebugUnitTest`, `${m.path}:assembleDebug`, `${m.path}:assembleDebugAndroidTest`];
  return [];
}

/** Where a module's JVM test results land: jvm modules in test-results/test, Android ones in test-results/testDebugUnitTest. */
export const androidKinds = new Set(['library', 'application']);
