// paths 1.0: where the JDK, the SDK and its tools are, and how to start Gradle (plans/T00-foundation.md M2).
// Nothing found here is written anywhere: every path stays in memory.

import { existsSync, readdirSync, readFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

/** The build folder (the parent of scripts/). */
export const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), '..', '..');

export const DEFAULT_JDK = 'C:/Program Files/Android/Android Studio/jbr';

export function javaHome(env = process.env) {
  return env.JAVA_HOME && existsSync(env.JAVA_HOME) ? env.JAVA_HOME : DEFAULT_JDK;
}

/** sdk.dir from local.properties, unescaped (a\:\\b -> a:\b), or null. */
export function sdkFromLocalProperties(text) {
  for (const line of text.split(/\r?\n/)) {
    const m = /^\s*sdk\.dir\s*[=:]\s*(.*?)\s*$/.exec(line);
    if (m) return m[1].replace(/\\(.)/g, '$1');
  }
  return null;
}

export function sdkDir(env = process.env, root = ROOT) {
  for (const v of [env.ANDROID_HOME, env.ANDROID_SDK_ROOT]) if (v && existsSync(v)) return v;
  const lp = join(root, 'local.properties');
  if (existsSync(lp)) {
    const d = sdkFromLocalProperties(readFileSync(lp, 'utf8'));
    if (d && existsSync(d)) return d;
  }
  if (env.LOCALAPPDATA) {
    const d = join(env.LOCALAPPDATA, 'Android', 'Sdk');
    if (existsSync(d)) return d;
  }
  throw new Error('no Android SDK found (ANDROID_HOME, ANDROID_SDK_ROOT, local.properties sdk.dir, %LOCALAPPDATA%/Android/Sdk)');
}

const exe = (name) => (process.platform === 'win32' ? `${name}.exe` : name);

export function adbPath() {
  return join(sdkDir(), 'platform-tools', exe('adb'));
}

export function emulatorPath() {
  return join(sdkDir(), 'emulator', exe('emulator'));
}

/** Numeric compare of dotted versions. */
export function compareVersions(a, b) {
  const pa = a.split(/[.-]/).map((x) => parseInt(x, 10) || 0);
  const pb = b.split(/[.-]/).map((x) => parseInt(x, 10) || 0);
  for (let i = 0; i < Math.max(pa.length, pb.length); i++) {
    const d = (pa[i] ?? 0) - (pb[i] ?? 0);
    if (d !== 0) return d;
  }
  return 0;
}

/** aapt2 from the highest build-tools folder that has it. */
export function aapt2Path() {
  const bt = join(sdkDir(), 'build-tools');
  const versions = readdirSync(bt).filter((v) => existsSync(join(bt, v, exe('aapt2')))).sort(compareVersions);
  if (versions.length === 0) throw new Error('no aapt2 under build-tools');
  return join(bt, versions[versions.length - 1], exe('aapt2'));
}

/** The environment for a Gradle child: the JDK named. */
export function gradleEnv(env = process.env) {
  return { ...env, JAVA_HOME: javaHome(env) };
}

/** Quote one argument for cmd.exe. */
export function cmdQuote(a) {
  return /[\s"&|<>^]/.test(a) ? `"${a.replace(/"/g, '""')}"` : a;
}

/**
 * The command and arguments that start the Gradle wrapper. Node 24 refuses to spawn a .bat without a shell, and this
 * session's shells set NoDefaultCurrentDirectoryInExePath, so the wrapper is named by its full path inside one quoted
 * cmd /s /c line.
 */
export function gradleCommand(args, root = ROOT) {
  if (process.platform !== 'win32') return { cmd: join(root, 'gradlew'), args, verbatim: false };
  const line = [cmdQuote(join(root, 'gradlew.bat')), ...args.map(cmdQuote)].join(' ');
  return { cmd: 'cmd.exe', args: ['/d', '/s', '/c', `"${line}"`], verbatim: true };
}
