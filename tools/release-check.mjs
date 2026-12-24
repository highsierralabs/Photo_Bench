// release-check 1.3: proves an APK is one of Photo Bench's signed releases (plans/T12-release.md §4, M1, M7, M8, M9).
//
// USAGE
//   node tools/release-check.mjs <apk> [--release 1.0.0|1.1.0|1.2.0|1.3.0|1.3.1|1.3.2|1.3.3|1.3.4|1.4.0|1.4.1|1.4.2|1.4.3|1.5.0|1.6.0] [--on phone|phone2|phone3|phone4|tablet|api29]
//                                      [--task <id>] [--keystore-properties <file>]
//   node tools/release-check.mjs --selftest [--recorded <dir>]
//
// Which release the APK must be: --release, else the version in a file name of the form photo-bench-<version>.apk,
// else the latest in RELEASES. A version not in RELEASES is a usage error (exit 2).
//
// Checks, each printed as one line "PASS <name>" or "FAIL <name>: <why>":
//   1 signed   apksigner verify --print-certs: exit 0, and Signer #1's certificate SHA-256 equals the release keystore's
//              (keytool -list -v -alias <alias> -storepass:env PB_KS_PASS; the password goes to keytool through its
//              environment only and is never printed) and equals RELEASE_CERT_SHA256, the certificate 1.0.0 was signed
//              with (public; without it no release installs over another). The keystore is found as the app's build
//              file finds it: the file --keystore-properties names, else keystore.properties in a .keystores/photo-bench
//              folder in the user's home (keys storeFile, storePassword, keyAlias), else the PHOTO_BENCH_KEYSTORE_FILE,
//              PHOTO_BENCH_KEYSTORE_PASSWORD and PHOTO_BENCH_KEY_ALIAS environment variables.
//   2 version  aapt2 dump badging: package com.highsierralabs.photobench, the release's versionName and versionCode.
//   3 manifest checkReleaseManifest(apk) from scripts/lib/manifest-check.mjs, called, not repeated: every failure and
//              every QUALIFY line it gives is a FAIL here (the release has share targets and backup rules).
//   5 install  on an emulator role (never real-phone), through node scripts/device.mjs only: an installed copy of the
//              package with another signer, or with a higher versionCode (Android refuses a downgrade), is
//              uninstalled (said so); install, install again (-r); am start -W of the launcher activity says
//              "Status: ok"; pidof finds the process. Not tried when check 1, 2 or 3 failed (a "SKIP install" line):
//              a wrong APK is not put on the emulator.
// Exit: 0 every check passed; 1 a check failed; 2 something it needs is missing (the APK, the keystore, java, keytool,
// apksigner, aapt2, the device) or the release is unknown: it says which, never where.
//
// --selftest feeds the parsing and judging functions with tool output recorded from a real run (default folder
// .tmp/T12/selftest: apksigner.txt, keytool.txt, badging.txt; written by --record) and with edited copies of it, and
// checks that each edit gives its FAIL line. It needs no device and no keystore.
//   node tools/release-check.mjs <apk> --record [--recorded <dir>]   runs checks 1 and 2 and saves the three outputs.
//
// VERSION HISTORY
//   1.0 (2026-12-18, T12 M1) first version.
//   1.1 (2026-12-18, T12 M7) releases 1.0.0 (versionCode 1) and 1.1.0 (versionCode 2), chosen by --release or the
//       file name; versionCode checked; the signer pinned to 1.0.0's certificate as well as the keystore's; check 5
//       uninstalls a newer installed version before installing an older release.
//   1.2 (2026-12-18, T12 M8) release 1.2.0 (versionCode 3), the latest; the self-test gains its cases.
//   1.3 (2026-12-19, T12 M9) release 1.3.0 (versionCode 4), the latest; the self-test gains its cases.
//   1.4 (2026-12-19) release 1.3.1 (versionCode 5), the latest; the self-test gains its cases.
//   1.5 (2026-12-19) release 1.3.2 (versionCode 6), the latest; the self-test gains its cases.
//   1.6 (2026-12-19) release 1.3.3 (versionCode 7), the latest; the self-test gains its cases.
//   1.7 (2026-12-19) release 1.3.4 (versionCode 8), the latest; the self-test gains its cases.
//   1.8 (2026-12-19) release 1.4.0 (versionCode 9), the latest; the self-test gains its cases.
//   1.9 (2026-12-19) release 1.4.1 (versionCode 10), the latest; the self-test gains its cases.
//   1.10 (2026-12-19) release 1.4.2 (versionCode 11), the latest; the self-test gains its cases.
//   1.11 (2026-12-20) release 1.4.3 (versionCode 12), the latest; the self-test gains its cases.
//   1.12 (2026-12-20) release 1.5.0 (versionCode 13), the latest; the self-test gains its cases.
//   1.13 (2026-12-24) release 1.6.0 (versionCode 14), the latest; the self-test gains its cases.

import { spawnSync } from 'node:child_process';
import { existsSync, mkdirSync, readFileSync, readdirSync, writeFileSync } from 'node:fs';
import { homedir } from 'node:os';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { ROOT, aapt2Path, compareVersions, javaHome, sdkDir } from '../scripts/lib/paths.mjs';
import { checkReleaseManifest } from '../scripts/lib/manifest-check.mjs';

export const PACKAGE = 'com.highsierralabs.photobench';
/** Every release: versionName -> versionCode. The last is the latest. */
export const RELEASES = { '1.0.0': '1', '1.1.0': '2', '1.2.0': '3', '1.3.0': '4', '1.3.1': '5', '1.3.2': '6', '1.3.3': '7', '1.3.4': '8', '1.4.0': '9', '1.4.1': '10', '1.4.2': '11', '1.4.3': '12', '1.5.0': '13', '1.6.0': '14' };
export const LATEST = Object.keys(RELEASES).at(-1);
/** The certificate 1.0.0 was signed with (public). Every later release must carry the same one. */
export const RELEASE_CERT_SHA256 = 'f474626d0fcb12b0079d0c9e685c5408d29953e38b13c97c7f5183efc1cd596b';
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

/** The release an APK must be: the override, else photo-bench-<version>.apk in its name, else LATEST. null if unknown. */
export function expectedRelease(apkPath, override) {
  const name = override ?? /photo-bench-(\d+\.\d+\.\d+)\.apk$/i.exec(apkPath ?? '')?.[1] ?? LATEST;
  return RELEASES[name] ? { name, code: RELEASES[name] } : null;
}

/** The installed package's versionCode from `dumpsys package <pkg>`, or null. */
export function parseInstalledVersionCode(text) {
  const m = /\bversionCode=(\d+)/.exec(text ?? '');
  return m ? m[1] : null;
}

/** Check 1 from apksigner's { code, out } and keytool's output. { ok, line, digest }. */
export function judgeSigned(apksigner, keytoolOut, pinned = RELEASE_CERT_SHA256) {
  const want = parseKeytoolDigest(keytoolOut);
  if (!want) return { ok: false, line: 'FAIL signed: no SHA-256 fingerprint in keytool\'s output' };
  if (apksigner.code !== 0) {
    const first = (apksigner.out ?? '').split(/\r?\n/).find((l) => l.trim()) ?? `exit ${apksigner.code}`;
    return { ok: false, line: `FAIL signed: apksigner verify failed (${first.trim()})` };
  }
  const got = parseApksignerDigest(apksigner.out);
  if (!got) return { ok: false, line: 'FAIL signed: no Signer #1 certificate SHA-256 in apksigner\'s output' };
  if (got !== want) return { ok: false, digest: got, line: `FAIL signed: signer SHA-256 ${got} is not the release key's ${want}` };
  if (got !== pinned) return { ok: false, digest: got, line: `FAIL signed: signer SHA-256 ${got} is the keystore's but not the certificate 1.0.0 was signed with (${pinned}): no update would install over 1.0.0` };
  return { ok: true, digest: got, line: `PASS signed (signer certificate SHA-256 ${got}, the certificate of 1.0.0)` };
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

/** Check 2 against a release { name, code } (default the latest). { ok, line, facts }. */
export function judgeVersion(badgingText, release = expectedRelease(null)) {
  const f = parseBadging(badgingText);
  const why = [];
  if (f.package !== PACKAGE) why.push(`package is ${f.package ?? 'missing'}, not ${PACKAGE}`);
  if (f.versionName !== release.name) why.push(`versionName is ${f.versionName ?? 'missing'}, not ${release.name}`);
  if (f.versionCode !== release.code) why.push(`versionCode is ${f.versionCode ?? 'missing'}, not ${release.code}`);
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

async function checkInstall(apk, { role, task, releaseDigest, launcher, versionCode, log }) {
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
    const installedCode = parseInstalledVersionCode(sh('dumpsys', 'package', PACKAGE).out);
    const newer = installedCode !== null && Number(installedCode) > Number(versionCode);
    if (installed !== releaseDigest) {
      const u = device(['uninstall', ...on, PACKAGE]);
      if (u.code !== 0) return `FAIL install: the installed ${PACKAGE} has ${installed ? 'another signer' : 'an unreadable signer'} and could not be uninstalled`;
      log(`  the installed ${PACKAGE} had ${installed ? `another signer (${installed})` : 'a signer that could not be read'}: uninstalled`);
    } else if (newer) {
      const u = device(['uninstall', ...on, PACKAGE]);
      if (u.code !== 0) return `FAIL install: the installed ${PACKAGE} is newer (versionCode ${installedCode}) and could not be uninstalled`;
      log(`  the installed ${PACKAGE} is newer (versionCode ${installedCode} over ${versionCode}; Android refuses a downgrade): uninstalled`);
    } else log(`  the installed ${PACKAGE} has the release signer${installedCode ? ` (versionCode ${installedCode})` : ''}: installing over it`);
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

export async function check(apk, { role = 'phone', task = 'T12', propsPath, release: releaseName, log = console.log, record = null } = {}) {
  if (!existsSync(apk)) throw new Missing('the APK does not exist');
  if (!EMULATOR_ROLES.includes(role)) throw new Missing(`--on must be an emulator role (${EMULATOR_ROLES.join(', ')})`);
  const release = expectedRelease(apk, releaseName);
  if (!release) throw new Missing(`no such release is known to this check (known: ${Object.keys(RELEASES).join(', ')})`);
  log(`release ${release.name} (versionCode ${release.code})`);
  let failed = false;
  const ks = findKeystore({ propsPath });
  const kt = keytoolOutput(ks);
  const as = apksignerOutput(apk);
  const s = judgeSigned(as, kt);
  log(s.line);
  failed ||= !s.ok;
  const badging = badgingOutput(apk);
  const v = judgeVersion(badging, release);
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
  const i = await checkInstall(apk, { role, task, releaseDigest: s.digest, launcher: v.facts.launcher, versionCode: release.code, log });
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
  // The recorded badging is 1.0.0's (versionCode 1); edited copies stand for 1.1.0, 1.2.0, 1.3.0, 1.3.1, 1.3.2, 1.3.3, 1.3.4, 1.4.0, 1.4.1, 1.4.2, 1.4.3 and 1.5.0.
  const r100 = expectedRelease('docs/release/photo-bench-1.0.0.apk');
  const r110 = expectedRelease('docs/release/photo-bench-1.1.0.apk');
  const r120 = expectedRelease('docs/release/photo-bench-1.2.0.apk');
  const r130 = expectedRelease('docs/release/photo-bench-1.3.0.apk');
  const r131 = expectedRelease('docs/release/photo-bench-1.3.1.apk');
  const r132 = expectedRelease('docs/release/photo-bench-1.3.2.apk');
  const r133 = expectedRelease('docs/release/photo-bench-1.3.3.apk');
  const r134 = expectedRelease('docs/release/photo-bench-1.3.4.apk');
  const r140 = expectedRelease('docs/release/photo-bench-1.4.0.apk');
  const r141 = expectedRelease('docs/release/photo-bench-1.4.1.apk');
  const r142 = expectedRelease('docs/release/photo-bench-1.4.2.apk');
  const r143 = expectedRelease('docs/release/photo-bench-1.4.3.apk');
  const r150 = expectedRelease('docs/release/photo-bench-1.5.0.apk');
  const r160 = expectedRelease('docs/release/photo-bench-1.6.0.apk');
  const recordedName = parseBadging(bd).versionName;
  const recordedRelease = expectedRelease(null, recordedName) ?? r100;
  const as1 = (name, code) => bd.replace(/versionName='[^']*'/, `versionName='${name}'`).replace(/versionCode='[^']*'/, `versionCode='${code}'`);
  const bd100 = as1('1.0.0', '1');
  const bd110 = as1('1.1.0', '2');
  const bd120 = as1('1.2.0', '3');
  const bd130 = as1('1.3.0', '4');
  const bd131 = as1('1.3.1', '5');
  const bd132 = as1('1.3.2', '6');
  const bd133 = as1('1.3.3', '7');
  const bd134 = as1('1.3.4', '8');
  const bd140 = as1('1.4.0', '9');
  const bd141 = as1('1.4.1', '10');
  const bd142 = as1('1.4.2', '11');
  const bd143 = as1('1.4.3', '12');
  const bd150 = as1('1.5.0', '13');
  const bd160 = as1('1.6.0', '14');
  const both = (a, k) => judgeSigned({ code: 0, out: a }, k).line;
  const cases = [
    ['recorded outputs: check 1 passes', judgeSigned({ code: 0, out: as }, kt).line, /^PASS signed/],
    [`recorded outputs: check 2 passes for ${recordedRelease.name}`, judgeVersion(bd, recordedRelease).line, /^PASS version/],
    ['1.0.0 badging passes for 1.0.0', judgeVersion(bd100, r100).line, /^PASS version \(\S+ 1\.0\.0, versionCode 1\)/],
    ['1.1.0 badging (versionCode 2) passes for 1.1.0', judgeVersion(bd110, r110).line, /^PASS version \(\S+ 1\.1\.0, versionCode 2\)/],
    ['1.0.0 badging fails for 1.1.0', judgeVersion(bd100, r110).line, /^FAIL version: versionName is 1\.0\.0, not 1\.1\.0; versionCode is 1, not 2/],
    ['1.1.0 with versionCode 1 fails for 1.1.0', judgeVersion(as1('1.1.0', '1'), r110).line, /^FAIL version: versionCode is 1, not 2$/],
    ['1.2.0 badging (versionCode 3) passes for 1.2.0', judgeVersion(bd120, r120).line, /^PASS version \(\S+ 1\.2\.0, versionCode 3\)/],
    ['1.1.0 badging fails for 1.2.0', judgeVersion(bd110, r120).line, /^FAIL version: versionName is 1\.1\.0, not 1\.2\.0; versionCode is 2, not 3/],
    ['1.2.0 badging fails for 1.1.0', judgeVersion(bd120, r110).line, /^FAIL version: versionName is 1\.2\.0, not 1\.1\.0; versionCode is 3, not 2/],
    ['1.2.0 with versionCode 2 fails for 1.2.0', judgeVersion(as1('1.2.0', '2'), r120).line, /^FAIL version: versionCode is 2, not 3$/],
    ['1.3.0 badging (versionCode 4) passes for 1.3.0', judgeVersion(bd130, r130).line, /^PASS version \(\S+ 1\.3\.0, versionCode 4\)/],
    ['1.2.0 badging fails for 1.3.0', judgeVersion(bd120, r130).line, /^FAIL version: versionName is 1\.2\.0, not 1\.3\.0; versionCode is 3, not 4/],
    ['1.3.0 badging fails for 1.2.0', judgeVersion(bd130, r120).line, /^FAIL version: versionName is 1\.3\.0, not 1\.2\.0; versionCode is 4, not 3/],
    ['1.3.0 with versionCode 3 fails for 1.3.0', judgeVersion(as1('1.3.0', '3'), r130).line, /^FAIL version: versionCode is 3, not 4$/],
    ['1.3.1 badging (versionCode 5) passes for 1.3.1', judgeVersion(bd131, r131).line, /^PASS version \(\S+ 1\.3\.1, versionCode 5\)/],
    ['1.3.0 badging fails for 1.3.1', judgeVersion(bd130, r131).line, /^FAIL version: versionName is 1\.3\.0, not 1\.3\.1; versionCode is 4, not 5/],
    ['1.3.1 with versionCode 4 fails for 1.3.1', judgeVersion(as1('1.3.1', '4'), r131).line, /^FAIL version: versionCode is 4, not 5$/],
    ['1.3.2 badging (versionCode 6) passes for 1.3.2', judgeVersion(bd132, r132).line, /^PASS version \(\S+ 1\.3\.2, versionCode 6\)/],
    ['1.3.1 badging fails for 1.3.2', judgeVersion(bd131, r132).line, /^FAIL version: versionName is 1\.3\.1, not 1\.3\.2; versionCode is 5, not 6/],
    ['1.3.2 with versionCode 5 fails for 1.3.2', judgeVersion(as1('1.3.2', '5'), r132).line, /^FAIL version: versionCode is 5, not 6$/],
    ['1.3.3 badging (versionCode 7) passes for 1.3.3', judgeVersion(bd133, r133).line, /^PASS version \(\S+ 1\.3\.3, versionCode 7\)/],
    ['1.3.2 badging fails for 1.3.3', judgeVersion(bd132, r133).line, /^FAIL version: versionName is 1\.3\.2, not 1\.3\.3; versionCode is 6, not 7/],
    ['1.3.3 with versionCode 6 fails for 1.3.3', judgeVersion(as1('1.3.3', '6'), r133).line, /^FAIL version: versionCode is 6, not 7$/],
    ['1.3.4 badging (versionCode 8) passes for 1.3.4', judgeVersion(bd134, r134).line, /^PASS version \(\S+ 1\.3\.4, versionCode 8\)/],
    ['1.3.3 badging fails for 1.3.4', judgeVersion(bd133, r134).line, /^FAIL version: versionName is 1\.3\.3, not 1\.3\.4; versionCode is 7, not 8/],
    ['1.3.4 with versionCode 7 fails for 1.3.4', judgeVersion(as1('1.3.4', '7'), r134).line, /^FAIL version: versionCode is 7, not 8$/],
    ['1.4.0 badging (versionCode 9) passes for 1.4.0', judgeVersion(bd140, r140).line, /^PASS version \(\S+ 1\.4\.0, versionCode 9\)/],
    ['1.3.4 badging fails for 1.4.0', judgeVersion(bd134, r140).line, /^FAIL version: versionName is 1\.3\.4, not 1\.4\.0; versionCode is 8, not 9/],
    ['1.4.0 with versionCode 8 fails for 1.4.0', judgeVersion(as1('1.4.0', '8'), r140).line, /^FAIL version: versionCode is 8, not 9$/],
    ['1.4.1 badging (versionCode 10) passes for 1.4.1', judgeVersion(bd141, r141).line, /^PASS version \(\S+ 1\.4\.1, versionCode 10\)/],
    ['1.4.0 badging fails for 1.4.1', judgeVersion(bd140, r141).line, /^FAIL version: versionName is 1\.4\.0, not 1\.4\.1; versionCode is 9, not 10/],
    ['1.4.1 with versionCode 9 fails for 1.4.1', judgeVersion(as1('1.4.1', '9'), r141).line, /^FAIL version: versionCode is 9, not 10$/],
    ['1.4.2 badging (versionCode 11) passes for 1.4.2', judgeVersion(bd142, r142).line, /^PASS version \(\S+ 1\.4\.2, versionCode 11\)/],
    ['1.4.1 badging fails for 1.4.2', judgeVersion(bd141, r142).line, /^FAIL version: versionName is 1\.4\.1, not 1\.4\.2; versionCode is 10, not 11/],
    ['1.4.2 with versionCode 10 fails for 1.4.2', judgeVersion(as1('1.4.2', '10'), r142).line, /^FAIL version: versionCode is 10, not 11$/],
    ['1.4.3 badging (versionCode 12) passes for 1.4.3', judgeVersion(bd143, r143).line, /^PASS version \(\S+ 1\.4\.3, versionCode 12\)/],
    ['1.4.2 badging fails for 1.4.3', judgeVersion(bd142, r143).line, /^FAIL version: versionName is 1\.4\.2, not 1\.4\.3; versionCode is 11, not 12/],
    ['1.4.3 with versionCode 11 fails for 1.4.3', judgeVersion(as1('1.4.3', '11'), r143).line, /^FAIL version: versionCode is 11, not 12$/],
    ['1.5.0 badging (versionCode 13) passes for 1.5.0', judgeVersion(bd150, r150).line, /^PASS version \(\S+ 1\.5\.0, versionCode 13\)/],
    ['1.4.3 badging fails for 1.5.0', judgeVersion(bd143, r150).line, /^FAIL version: versionName is 1\.4\.3, not 1\.5\.0; versionCode is 12, not 13/],
    ['1.5.0 with versionCode 12 fails for 1.5.0', judgeVersion(as1('1.5.0', '12'), r150).line, /^FAIL version: versionCode is 12, not 13$/],
    ['1.6.0 badging (versionCode 14) passes for 1.6.0', judgeVersion(bd160, r160).line, /^PASS version \(\S+ 1\.6\.0, versionCode 14\)/],
    ['1.5.0 badging fails for 1.6.0', judgeVersion(bd150, r160).line, /^FAIL version: versionName is 1\.5\.0, not 1\.6\.0; versionCode is 13, not 14/],
    ['1.6.0 with versionCode 13 fails for 1.6.0', judgeVersion(as1('1.6.0', '13'), r160).line, /^FAIL version: versionCode is 13, not 14$/],
    ['a release picked by file name: 1.0.0, 1.1.0, 1.2.0, 1.3.0, 1.3.1, 1.3.2, 1.3.3, 1.3.4, 1.4.0, 1.4.1, 1.4.2, 1.4.3, 1.5.0, 1.6.0, none (latest), unknown, override', [
      expectedRelease('x/photo-bench-1.0.0.apk')?.code, expectedRelease('x/photo-bench-1.1.0.apk')?.code,
      expectedRelease('x/photo-bench-1.2.0.apk')?.code, expectedRelease('x/photo-bench-1.3.0.apk')?.code,
      expectedRelease('x/photo-bench-1.3.1.apk')?.code,
      expectedRelease('x/photo-bench-1.3.2.apk')?.code,
      expectedRelease('x/photo-bench-1.3.3.apk')?.code,
      expectedRelease('x/photo-bench-1.3.4.apk')?.code,
      expectedRelease('x/photo-bench-1.4.0.apk')?.code,
      expectedRelease('x/photo-bench-1.4.1.apk')?.code,
      expectedRelease('x/photo-bench-1.4.2.apk')?.code,
      expectedRelease('x/photo-bench-1.4.3.apk')?.code,
      expectedRelease('x/photo-bench-1.5.0.apk')?.code,
      expectedRelease('x/photo-bench-1.6.0.apk')?.code,
      expectedRelease('x/app-release.apk')?.name, String(expectedRelease('x/photo-bench-9.9.9.apk')),
      expectedRelease('x/app-release.apk', '1.0.0')?.code].join(' '), /^1 2 3 4 5 6 7 8 9 10 11 12 13 14 1\.6\.0 null 1$/],
    ['installed versionCode read from dumpsys', [parseInstalledVersionCode('  Packages:\n    versionCode=4 minSdk=29 targetSdk=36\n'), String(parseInstalledVersionCode('Unable to find package'))].join(' '), /^4 null$/],
    ['keystore and signer agree but are not 1.0.0\'s certificate', both(as.replace(/(Signer #1 certificate SHA-256 digest:\s*)\S+/, `$1${other}`), kt.replace(/(SHA-?256:\s*)\S+/, `$1${otherColons}`)), /^FAIL signed: signer SHA-256 \S+ is the keystore's but not the certificate 1\.0\.0 was signed with/],
    ['a signer digest that differs from the keystore\'s', judgeSigned({ code: 0, out: as.replace(/(Signer #1 certificate SHA-256 digest:\s*)\S+/, `$1${other}`) }, kt).line, /^FAIL signed: signer SHA-256 /],
    ['a keystore digest that differs from the signer\'s', judgeSigned({ code: 0, out: as }, kt.replace(/(SHA-?256:\s*)\S+/, `$1${otherColons}`)).line, /^FAIL signed: signer SHA-256 /],
    ['apksigner says DOES NOT VERIFY (an unsigned APK)', judgeSigned({ code: 1, out: 'DOES NOT VERIFY\nERROR: Missing META-INF/MANIFEST.MF\n' }, kt).line, /^FAIL signed: apksigner verify failed/],
    ['no Signer #1 line', judgeSigned({ code: 0, out: 'Verifies\n' }, kt).line, /^FAIL signed: no Signer #1/],
    ["versionName='1.0.1'", judgeVersion(bd100.replace(/versionName='[^']*'/, "versionName='1.0.1'"), r100).line, /^FAIL version: versionName is 1\.0\.1/],
    ['a package name that differs', judgeVersion(bd100.replace(/(^package: name=')[^']*'/m, "$1com.example.other'"), r100).line, /^FAIL version: package is com\.example\.other/],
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
    else if (['--on', '--task', '--keystore-properties', '--recorded', '--release'].includes(a)) o[a.slice(2)] = argv[++i];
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
      console.error('usage: node tools/release-check.mjs <apk> [--release <version>] [--on <emulator role>] [--task <id>] [--keystore-properties <file>] | --selftest');
      return 2;
    }
    return await check(resolve(o._[0]), {
      role: o.on ?? 'phone', task: o.task ?? process.env.PB_TASK ?? 'T12', propsPath: o['keystore-properties'], release: o.release, record: o.record ? recorded : null,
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
