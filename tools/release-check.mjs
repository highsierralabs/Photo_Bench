// release-check 1.0: proves an APK is Photo Bench's signed release (plans/T12-release.md §4, M1).
//
// USAGE
//   node tools/release-check.mjs <apk> [--on phone|phone2|phone3|phone4|tablet|api29] [--task <id>]
//                                      [--keystore-properties <file>]
//   node tools/release-check.mjs --selftest [--recorded <dir>]
//
// Checks, each printed as one line "PASS <name>" or "FAIL <name>: <why>":
//   1 signed   apksigner verify --print-certs: exit 0, and Signer #1's certificate SHA-256 equals the release keystore's
//              (keytool -list -v -alias <alias> -storepass:env PB_KS_PASS; the password goes to keytool through its
//              environment only and is never printed). The keystore is found as the app's build file finds it: the file
//              --keystore-properties names, else keystore.properties in a .keystores/photo-bench folder in the user's
//              home (keys storeFile, storePassword, keyAlias), else the PHOTO_BENCH_KEYSTORE_FILE,
//              PHOTO_BENCH_KEYSTORE_PASSWORD and PHOTO_BENCH_KEY_ALIAS environment variables.
//   2 version  aapt2 dump badging: package com.highsierralabs.photobench, versionName 1.0.0.
//   3 manifest checkReleaseManifest(apk) from scripts/lib/manifest-check.mjs, called, not repeated: every failure and
//              every QUALIFY line it gives is a FAIL here (the release has share targets and backup rules).
//   5 install  on an emulator role (never real-phone), through node scripts/device.mjs only: an installed copy of the
//              package with another signer is uninstalled (said so); install, install again (-r); am start -W of the
//              launcher activity says "Status: ok"; pidof finds the process. Not tried when check 1, 2 or 3 failed
//              (a "SKIP install" line): a wrong APK is not put on the emulator.
// Exit: 0 every check passed; 1 a check failed; 2 something it needs is missing (the APK, the keystore, java, keytool,
// apksigner, aapt2, the device): it says which, never where.
//
// --selftest feeds the parsing and judging functions with tool output recorded from a real run (default folder
// .tmp/T12/selftest: apksigner.txt, keytool.txt, badging.txt; written by --record) and with edited copies of it, and
// checks that each edit gives its FAIL line. It needs no device and no keystore.
//   node tools/release-check.mjs <apk> --record [--recorded <dir>]   runs checks 1 and 2 and saves the three outputs.
//
// VERSION HISTORY
//   1.0 (2026-12-18, T12 M1) first version.

import { spawnSync } from 'node:child_process';
import { existsSync, mkdirSync, readFileSync, readdirSync, writeFileSync } from 'node:fs';
import { homedir } from 'node:os';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { ROOT, aapt2Path, compareVersions, javaHome, sdkDir } from '../scripts/lib/paths.mjs';
import { checkReleaseManifest } from '../scripts/lib/manifest-check.mjs';

export const PACKAGE = 'com.highsierralabs.photobench';
export const VERSION_NAME = '1.0.0';
const EMULATOR_ROLES = ['phone', 'phone2', 'phone3', 'phone4', 'tablet', 'api29'];

class Missing extends Error {}

// ---------------------------------------------------------------- pure parsing and judging

/** Lower-case hex with no separators. */
export const normHex = (s) => (s ?? '').replace(/[^0-9a-fA-F]/g, '').toLowerCase();

/** Signer #1's certificate SHA-256 from `apksigner verify --print-certs`, or null. */
export function parseApksignerDigest(text) {
  const m = /Signer #1 certificate SHA-256 digest:\s*([0-9a-fA-F:]+)/.exec(text ?? '');
  return m ? normHex(m[1]) : null;
}

/** The certificate's SHA-256 fingerprint from `keytool -list -v`, or null. */
export function parseKeytoolDigest(text) {
  const m = /SHA-?256:\s*([0-9A-Fa-f]{2}(?::[0-9A-Fa-f]{2}){31})/.exec(text ?? '');
  return m ? normHex(m[1]) : null;
}

/** Check 1 from apksigner's { code, out } and keytool's output. { ok, line, digest }. */
export function judgeSigned(apksigner, keytoolOut) {
  const want = parseKeytoolDigest(keytoolOut);
  if (!want) return { ok: false, line: 'FAIL signed: no SHA-256 fingerprint in keytool\'s output' };
  if (apksigner.code !== 0) {
    const first = (apksigner.out ?? '').split(/\r?\n/).find((l) => l.trim()) ?? `exit ${apksigner.code}`;
    return { ok: false, line: `FAIL signed: apksigner verify failed (${first.trim()})` };
  }
  const got = parseApksignerDigest(apksigner.out);
  if (!got) return { ok: false, line: 'FAIL signed: no Signer #1 certificate SHA-256 in apksigner\'s output' };
  if (got !== want) return { ok: false, digest: got, line: `FAIL signed: signer SHA-256 ${got} is not the release key's ${want}` };
  return { ok: true, digest: got, line: `PASS signed (signer certificate SHA-256 ${got})` };
}

/** package name, versionName, versionCode and the launcher activity from `aapt2 dump badging`. */
export function parseBadging(text) {
  const pkg = /^package: (.*)$/m.exec(text ?? '')?.[1] ?? '';
  const field = (k) => new RegExp(`\\b${k}='([^']*)'`).exec(pkg)?.[1] ?? null;
  return {
    package: field('name'),
    versionName: field('versionName'),
    versionCode: field('versionCode'),
    launcher: /^launchable-activity: name='([^']+)'/m.exec(text ?? '')?.[1] ?? null,
  };
}

/** Check 2. { ok, line, facts }. */
export function judgeVersion(badgingText) {
  const f = parseBadging(badgingText);
  const why = [];
  if (f.package !== PACKAGE) why.push(`package is ${f.package ?? 'missing'}, not ${PACKAGE}`);
  if (f.versionName !== VERSION_NAME) why.push(`versionName is ${f.versionName ?? 'missing'}, not ${VERSION_NAME}`);
  if (why.length) return { ok: false, facts: f, line: `FAIL version: ${why.join('; ')}` };
  return { ok: true, facts: f, line: `PASS version (${f.package} ${f.versionName}, versionCode ${f.versionCode})` };
}

/** Check 3 from checkReleaseManifest's result: every failure and every QUALIFY line is a FAIL. { ok, lines }. */
export function judgeManifest(r) {
  const lines = [];
  for (const p of r.facts?.permissions ?? []) lines.push(`  uses-permission: ${p}`);
  const why = [...(r.failures ?? []), ...(r.qualify ?? []).map((q) => q.replace(/^QUALIFY\s+/, 'QUALIFY: '))];
  if (why.length) {
    for (const w of why) lines.push(`FAIL manifest: ${w}`);
    return { ok: false, lines };
  }
  const f = r.facts ?? {};
  lines.push(`PASS manifest (no android.permission.*; minSdk ${f.min}, targetSdk ${f.target}; backup off; ${f.shareTargets} share targets)`);
  return { ok: true, lines };
}

/** Java-properties text to an object (key=value or key:value, # and ! comments, backslash escapes). */
export function parseProperties(text) {
  const out = {};
  const lines = text.split(/\r?\n/);
  for (let i = 0; i < lines.length; i++) {
    let l = lines[i].replace(/^\s+/, '');
    if (!l || l.startsWith('#') || l.startsWith('!')) continue;
    while (/(^|[^\\])(\\\\)*\\$/.test(l) && i + 1 < lines.length) l = l.slice(0, -1) + lines[++i].replace(/^\s+/, '');
    const m = /^((?:[^=:\s\\]|\\.)+)\s*[=:\s]\s*(.*)$/.exec(l);
    if (!m) { out[l] = ''; continue; }
    const un = (s) => s.replace(/\\(.)/g, (_, c) => ({ t: '\t', n: '\n', r: '\r', f: '\f' }[c] ?? c));
    out[un(m[1])] = un(m[2]);
  }
  return out;
}

// ---------------------------------------------------------------- tools

const exe = (n) => (process.platform === 'win32' ? `${n}.exe` : n);

function javaBin(name) {
  const p = join(javaHome(), 'bin', exe(name));
  if (!existsSync(p)) throw new Missing(`no ${name} in the JDK`);
  return p;
}

/** apksigner.jar from build-tools 36.1.0, else the highest build-tools that has it. */
function apksignerJar() {
  let bt;
  try { bt = join(sdkDir(), 'build-tools'); } catch { throw new Missing('no Android SDK'); }
  const preferred = join(bt, '36.1.0', 'lib', 'apksigner.jar');
  if (existsSync(preferred)) return preferred;
  const vs = existsSync(bt) ? readdirSync(bt).filter((v) => existsSync(join(bt, v, 'lib', 'apksigner.jar'))).sort(compareVersions) : [];
  if (!vs.length) throw new Missing('no apksigner in the SDK build-tools');
  return join(bt, vs[vs.length - 1], 'lib', 'apksigner.jar');
}

function run(cmd, args, { env, timeout = 120_000 } = {}) {
  const r = spawnSync(cmd, args, { encoding: 'utf8', env: env ?? process.env, timeout, maxBuffer: 64 * 1024 * 1024 });
  return { code: r.status ?? 1, out: `${r.stdout ?? ''}${r.stderr ?? ''}` };
}

/** The keystore file, alias and password; null fields never leave this module's memory. */
export function findKeystore({ propsPath, env = process.env, home = homedir() } = {}) {
  const file = propsPath ? resolve(propsPath) : join(home, '.keystores', 'photo-bench', 'keystore.properties');
  if (existsSync(file)) {
    const p = parseProperties(readFileSync(file, 'utf8'));
    if (!p.storeFile || !p.keyAlias || p.storePassword === undefined) throw new Missing('the keystore properties file lacks storeFile, keyAlias or storePassword');
    const store = resolve(dirname(file), p.storeFile);
    if (!existsSync(store)) throw new Missing('the keystore file the properties name does not exist');
    return { store, alias: p.keyAlias, password: p.storePassword };
  }
  if (propsPath) throw new Missing('the keystore properties file given with --keystore-properties does not exist');
  if (env.PHOTO_BENCH_KEYSTORE_FILE) {
    if (!existsSync(env.PHOTO_BENCH_KEYSTORE_FILE)) throw new Missing('the keystore file PHOTO_BENCH_KEYSTORE_FILE names does not exist');
    return { store: env.PHOTO_BENCH_KEYSTORE_FILE, alias: env.PHOTO_BENCH_KEY_ALIAS ?? '', password: env.PHOTO_BENCH_KEYSTORE_PASSWORD ?? '' };
  }
  throw new Missing('no release keystore (no keystore.properties in the expected folder, no PHOTO_BENCH_KEYSTORE_FILE)');
}

function keytoolOutput(ks) {
  // The password reaches keytool through PB_KS_PASS in its own environment only.
  const env = { ...process.env, PB_KS_PASS: ks.password };
  const r = run(javaBin('keytool'), ['-list', '-v', '-keystore', ks.store, '-alias', ks.alias, '-storepass:env', 'PB_KS_PASS'], { env });
  if (r.code !== 0) throw new Missing(`keytool could not read the release keystore (exit ${r.code})`);
  return r.out;
}

const apksignerOutput = (apk) => run(javaBin('java'), ['-jar', apksignerJar(), 'verify', '--print-certs', apk]);

function badgingOutput(apk) {
  let a;
  try { a = aapt2Path(); } catch { throw new Missing('no aapt2 in the SDK build-tools'); }
  const r = run(a, ['dump', 'badging', apk]);
  return r.code === 0 ? r.out : `aapt2 exit ${r.code}`;
}

// ---------------------------------------------------------------- check 5, through scripts/device.mjs

function device(args) {
  const r = spawnSync(process.execPath, [join(ROOT, 'scripts', 'device.mjs'), ...args], {
    cwd: ROOT, encoding: 'utf8', timeout: 25 * 60_000, maxBuffer: 64 * 1024 * 1024, env: { ...process.env, MSYS_NO_PATHCONV: '1' },
  });
  return { code: r.status ?? 1, out: `${r.stdout ?? ''}${r.stderr ?? ''}` };
}

async function checkInstall(apk, { role, task, releaseDigest, launcher, log }) {
  const list = device(['list']);
  if (!new RegExp(`^${role}\\s.*\\sdevice\\s*$`, 'm').test(list.out)) throw new Missing(`no ${role} emulator attached and answering`);
  const on = ['--on', role, '--task', task];
  const sh = (...a) => device(['shell', ...on, '--', ...a]);

  // An installed copy with another signer (a debug build) is uninstalled first: read its signer from a pulled copy.
  const path = /^package:(\S+\/base\.apk)\s*$/m.exec(sh('pm', 'path', PACKAGE).out)?.[1];
  if (path) {
    const remoteDir = `/data/local/tmp/photobench-${task.toLowerCase()}-rc`;
    const localDir = join(ROOT, '.tmp', task, 'release-check');
    mkdirSync(localDir, { recursive: true });
    const local = join(localDir, 'installed.apk');
    sh('mkdir', '-p', remoteDir);
    const cp = sh('cp', path, `${remoteDir}/installed.apk`);
    const pulled = cp.code === 0 && device(['pull', ...on, `${remoteDir}/installed.apk`, local]).code === 0;
    device(['rm', ...on, remoteDir]);
    const installed = pulled ? parseApksignerDigest(apksignerOutput(local).out) : null;
    if (installed !== releaseDigest) {
      const u = device(['uninstall', ...on, PACKAGE]);
      if (u.code !== 0) return `FAIL install: the installed ${PACKAGE} has ${installed ? 'another signer' : 'an unreadable signer'} and could not be uninstalled`;
      log(`  the installed ${PACKAGE} had ${installed ? `another signer (${installed})` : 'a signer that could not be read'}: uninstalled`);
    } else log(`  the installed ${PACKAGE} has the release signer: installing over it`);
  }
  for (const n of ['first', 'second (-r)']) {
    const r = device(['install', ...on, apk]);
    if (r.code !== 0) return `FAIL install: the ${n} install failed (${r.out.trim().split(/\r?\n/).pop()})`;
  }
  if (!launcher) return 'FAIL install: no launchable activity in the badging';
  const comp = `${PACKAGE}/${launcher}`;
  const st = sh('am', 'start', '-W', '-n', comp);
  if (!/Status: ok/.test(st.out)) return `FAIL install: am start -W ${comp} did not report "Status: ok" (${st.out.trim().split(/\r?\n/).pop()})`;
  let pid = '';
  for (let i = 0; i < 10 && !pid; i++) {
    await new Promise((r) => setTimeout(r, 500));
    pid = sh('pidof', PACKAGE).out.trim();
  }
  if (!/^\d+/.test(pid)) return `FAIL install: ${PACKAGE} is not running after am start`;
  return `PASS install (installed twice on ${role}; am start -W Status: ok; running)`;
}

// ---------------------------------------------------------------- main

export async function check(apk, { role = 'phone', task = 'T12', propsPath, log = console.log, record = null } = {}) {
  if (!existsSync(apk)) throw new Missing('the APK does not exist');
  if (!EMULATOR_ROLES.includes(role)) throw new Missing(`--on must be an emulator role (${EMULATOR_ROLES.join(', ')})`);
  let failed = false;
  const ks = findKeystore({ propsPath });
  const kt = keytoolOutput(ks);
  const as = apksignerOutput(apk);
  const s = judgeSigned(as, kt);
  log(s.line);
  failed ||= !s.ok;
  const badging = badgingOutput(apk);
  const v = judgeVersion(badging);
  log(v.line);
  failed ||= !v.ok;
  if (record) {
    mkdirSync(record, { recursive: true });
    writeFileSync(join(record, 'apksigner.txt'), as.out);
    writeFileSync(join(record, 'keytool.txt'), kt);
    writeFileSync(join(record, 'badging.txt'), badging);
    log(`recorded the three outputs under ${record.replaceAll('\\', '/').replace(ROOT.replaceAll('\\', '/') + '/', '')}`);
    return failed ? 1 : 0;
  }
  let m;
  try { m = judgeManifest(checkReleaseManifest(apk)); } catch (e) { m = { ok: false, lines: [`FAIL manifest: ${e.message}`] }; }
  for (const l of m.lines) log(l);
  failed ||= !m.ok;
  if (failed) {
    log('SKIP install: not tried, an earlier check failed');
    return 1;
  }
  const i = await checkInstall(apk, { role, task, releaseDigest: s.digest, launcher: v.facts.launcher, log });
  log(i);
  return i.startsWith('PASS') ? 0 : 1;
}

// ---------------------------------------------------------------- self-test

export function selftest(dir, log = console.log) {
  const need = ['apksigner.txt', 'keytool.txt', 'badging.txt'];
  for (const f of need) if (!existsSync(join(dir, f))) throw new Missing(`no recorded ${f} (run with --record on a signed release APK first)`);
  const [as, kt, bd] = need.map((f) => readFileSync(join(dir, f), 'utf8'));
  const real = parseApksignerDigest(as);
  const other = real ? (real[0] === '0' ? '1' : '0') + real.slice(1) : null;
  const otherColons = other ? other.match(/../g).join(':').toUpperCase() : '';
  const cases = [
    ['recorded outputs: check 1 passes', judgeSigned({ code: 0, out: as }, kt).line, /^PASS signed/],
    ['recorded outputs: check 2 passes', judgeVersion(bd).line, /^PASS version/],
    ['a signer digest that differs from the keystore\'s', judgeSigned({ code: 0, out: as.replace(/(Signer #1 certificate SHA-256 digest:\s*)\S+/, `$1${other}`) }, kt).line, /^FAIL signed: signer SHA-256 /],
    ['a keystore digest that differs from the signer\'s', judgeSigned({ code: 0, out: as }, kt.replace(/(SHA-?256:\s*)\S+/, `$1${otherColons}`)).line, /^FAIL signed: signer SHA-256 /],
    ['apksigner says DOES NOT VERIFY (an unsigned APK)', judgeSigned({ code: 1, out: 'DOES NOT VERIFY\nERROR: Missing META-INF/MANIFEST.MF\n' }, kt).line, /^FAIL signed: apksigner verify failed/],
    ['no Signer #1 line', judgeSigned({ code: 0, out: 'Verifies\n' }, kt).line, /^FAIL signed: no Signer #1/],
    ["versionName='1.0.1'", judgeVersion(bd.replace(/versionName='[^']*'/, "versionName='1.0.1'")).line, /^FAIL version: versionName is 1\.0\.1/],
    ['a package name that differs', judgeVersion(bd.replace(/(^package: name=')[^']*'/m, "$1com.example.other'")).line, /^FAIL version: package is com\.example\.other/],
    ['a manifest failure from checkReleaseManifest (stub)', judgeManifest({ failures: ['uses-permission android.permission.INTERNET'], qualify: [], facts: { permissions: ['android.permission.INTERNET'] } }).lines.join('\n'), /^FAIL manifest: uses-permission android\.permission\.INTERNET$/m],
    ['a QUALIFY line from checkReleaseManifest (stub)', judgeManifest({ failures: [], qualify: ['QUALIFY manifest: no share targets yet (no component has a SEND filter)'], facts: { permissions: [] } }).lines.join('\n'), /^FAIL manifest: QUALIFY: manifest: no share targets yet/m],
    ['a clean result from checkReleaseManifest (stub)', judgeManifest({ failures: [], qualify: [], facts: { permissions: [], min: '29', target: '36', shareTargets: 2 } }).lines.join('\n'), /^PASS manifest/m],
  ];
  let bad = 0;
  if (!real) { log('selftest FAIL: the recorded apksigner output has no Signer #1 digest'); return 1; }
  for (const [name, got, want] of cases) {
    const ok = want.test(got);
    if (!ok) bad++;
    log(`selftest ${ok ? 'ok  ' : 'FAIL'} ${name}\n    -> ${got.split('\n').filter((l) => /^(PASS|FAIL)/.test(l)).join(' | ') || got}`);
  }
  log(`selftest: ${cases.length - bad} of ${cases.length} cases as expected`);
  return bad ? 1 : 0;
}

function parse(argv) {
  const o = { _: [] };
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a === '--selftest' || a === '--record') o[a.slice(2)] = true;
    else if (['--on', '--task', '--keystore-properties', '--recorded'].includes(a)) o[a.slice(2)] = argv[++i];
    else o._.push(a);
  }
  return o;
}

export async function main(argv) {
  const o = parse(argv);
  const recorded = resolve(o.recorded ?? join(ROOT, '.tmp', 'T12', 'selftest'));
  try {
    if (o.selftest) return selftest(recorded);
    if (o._.length !== 1) {
      console.error('usage: node tools/release-check.mjs <apk> [--on <emulator role>] [--task <id>] [--keystore-properties <file>] | --selftest');
      return 2;
    }
    return await check(resolve(o._[0]), {
      role: o.on ?? 'phone', task: o.task ?? process.env.PB_TASK ?? 'T12', propsPath: o['keystore-properties'], record: o.record ? recorded : null,
    });
  } catch (e) {
    if (e instanceof Missing) {
      console.log(`MISSING: ${e.message}`);
      return 2;
    }
    throw e;
  }
}

const isMain = process.argv[1] && resolve(process.argv[1]).toLowerCase() === fileURLToPath(import.meta.url).toLowerCase();
if (isMain) process.exit(await main(process.argv.slice(2)));
