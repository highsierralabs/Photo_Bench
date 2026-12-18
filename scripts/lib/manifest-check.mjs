// manifest-check 1.0: the release APK's manifest promises (plans/T00-foundation.md M7 item 3; T10 A-4; T12 R-2 calls it).
//
// checkReleaseManifest(apkPath) reads `aapt2 dump permissions`, `dump badging`, `dump xmltree --file AndroidManifest.xml`
// and `dump resources`, and returns { ok, failures: [..], qualify: [..], facts }. It fails on any uses-permission starting
// android.permission. and on any other not in the allow-list; it wants minSdkVersion 29 and targetSdkVersion 36. Once the
// merged manifest has any component with a SEND filter it also wants allowBackup false, dataExtractionRules set, and two
// exported components of this package filtering SEND and SEND_MULTIPLE for image/*, labelled "Photo Bench" and
// "Remove metadata"; before that (before T10) those items are QUALIFY lines (D-T00-24).

import { spawnSync } from 'node:child_process';
import { aapt2Path } from './paths.mjs';

export const PACKAGE = 'com.highsierralabs.photobench';
export const ALLOWED_PERMISSIONS = [`${PACKAGE}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`];
export const SHARE_LABELS = ['Photo Bench', 'Remove metadata'];

export function dumpApk(apk) {
  const run = (args) => {
    const r = spawnSync(aapt2Path(), ['dump', ...args, apk], { encoding: 'utf8', maxBuffer: 256 * 1024 * 1024 });
    if (r.status !== 0) throw new Error(`aapt2 dump ${args[0]} failed: ${(r.stderr || '').trim().split(/\r?\n/)[0]}`);
    return r.stdout;
  };
  return {
    permissions: run(['permissions']),
    badging: run(['badging']),
    xmltree: run(['xmltree', '--file', 'AndroidManifest.xml']),
    resources: run(['resources']),
  };
}

/** `aapt2 dump xmltree` as a tree of { tag, attrs: {name: value}, children }. Pure. */
export function parseXmlTree(text) {
  const root = { tag: '#root', attrs: {}, children: [], depth: -1 };
  const stack = [root];
  for (const line of text.split(/\r?\n/)) {
    const m = /^(\s*)(E|A): (.*)$/.exec(line);
    if (!m) continue;
    const depth = m[1].length;
    if (m[2] === 'E') {
      const tag = m[3].split(' ')[0];
      while (stack.length > 1 && stack[stack.length - 1].depth >= depth) stack.pop();
      const node = { tag, attrs: {}, children: [], depth };
      stack[stack.length - 1].children.push(node);
      stack.push(node);
    } else {
      // A: http://schemas.android.com/apk/res/android:name(0x01010003)="value" (Raw: "...")  |  A: package="x"  |  =false  |  =@0x7f..
      const a = /^(?:\S*?:)?([A-Za-z]+)(?:\(0x[0-9a-f]+\))?=(.*)$/.exec(m[3]);
      if (!a) continue;
      while (stack.length > 1 && stack[stack.length - 1].depth >= depth) stack.pop();
      let v = a[2].trim();
      const q = /^"((?:[^"\\]|\\.)*)"/.exec(v);
      if (q) v = q[1];
      else if (/^\(type 0x12\)0x0$/.test(v)) v = 'false';
      else if (/^\(type 0x12\)0x[0-9a-f]+$/i.test(v)) v = 'true';
      else v = v.split(' ')[0];
      stack[stack.length - 1].attrs[a[1]] = v;
    }
  }
  return root;
}

const walkTree = (n, f) => { f(n); n.children.forEach((c) => walkTree(c, f)); };

/** Resource id -> its first string value, from `aapt2 dump resources`. Pure. */
export function parseResources(text) {
  const out = {};
  let cur = null;
  for (const line of text.split(/\r?\n/)) {
    const r = /^\s*resource (0x[0-9a-f]+) (\S+)/i.exec(line);
    if (r) { cur = r[1].toLowerCase(); continue; }
    const v = /^\s*\([^)]*\) "(.*)"\s*$/.exec(line);
    if (cur && v && out[cur] === undefined) out[cur] = v[1];
  }
  return out;
}

/** The checks over the four dumps. Pure. */
export function checkDumps(d) {
  const failures = [];
  const qualify = [];
  const perms = [...d.permissions.matchAll(/uses-permission(?:-sdk-23)?: name='([^']+)'/g)].map((m) => m[1]);
  for (const p of perms) {
    if (p.startsWith('android.permission.')) failures.push(`uses-permission ${p}`);
    else if (!ALLOWED_PERMISSIONS.includes(p)) failures.push(`uses-permission ${p} (not in the allow-list)`);
  }
  const min = /(?:minSdkVersion|sdkVersion):'(\d+)'/.exec(d.badging)?.[1];
  const target = /targetSdkVersion:'(\d+)'/.exec(d.badging)?.[1];
  if (min !== '29') failures.push(`minSdkVersion is ${min ?? 'missing'}, not 29`);
  if (target !== '36') failures.push(`targetSdkVersion is ${target ?? 'missing'}, not 36`);

  const tree = parseXmlTree(d.xmltree);
  const res = parseResources(d.resources);
  const label = (v) => (v && v.startsWith('@') ? res[v.slice(1).toLowerCase()] ?? v : v);
  let app = null;
  let pkg = null;
  walkTree(tree, (n) => {
    if (n.tag === 'manifest') pkg = n.attrs.package ?? pkg;
    if (n.tag === 'application') app = n;
  });
  const components = [];
  if (app) {
    for (const c of app.children) {
      if (!['activity', 'activity-alias'].includes(c.tag)) continue;
      const actions = new Set();
      const mimes = new Set();
      for (const f of c.children.filter((x) => x.tag === 'intent-filter')) {
        walkTree(f, (n) => {
          if (n.tag === 'action') actions.add(n.attrs.name);
          if (n.tag === 'data' && n.attrs.mimeType) mimes.add(n.attrs.mimeType);
        });
      }
      components.push({ name: c.attrs.name, exported: c.attrs.exported === 'true', actions, mimes, label: label(c.attrs.label) });
    }
  }
  const shareTargets = components.filter((c) => c.actions.has('android.intent.action.SEND') || c.actions.has('android.intent.action.SEND_MULTIPLE'));
  const strict = shareTargets.length > 0;
  const backup = [];
  if (!app || app.attrs.allowBackup !== 'false') backup.push(`allowBackup is ${app?.attrs.allowBackup ?? 'not set'}, not false`);
  if (!app || !app.attrs.dataExtractionRules) backup.push('dataExtractionRules is not set');
  const share = [];
  const full = shareTargets.filter((c) => c.exported && c.actions.has('android.intent.action.SEND') && c.actions.has('android.intent.action.SEND_MULTIPLE') && c.mimes.has('image/*'));
  if (full.length !== 2) share.push(`${full.length} exported components filter SEND and SEND_MULTIPLE for image/*, not 2`);
  const labels = full.map((c) => c.label).sort();
  for (const l of SHARE_LABELS) if (!labels.includes(l)) share.push(`no share target labelled "${l}" (labels: ${labels.join(', ') || 'none'})`);
  if (pkg !== PACKAGE) failures.push(`package is ${pkg}, not ${PACKAGE}`);
  if (strict) failures.push(...backup, ...share);
  else {
    for (const b of backup) qualify.push(`QUALIFY manifest: ${b} (no SEND filter yet, checked once T10 adds the share targets)`);
    qualify.push('QUALIFY manifest: no share targets yet (no component has a SEND filter)');
  }
  return { ok: failures.length === 0, failures, qualify, facts: { permissions: perms, min, target, package: pkg, shareTargets: shareTargets.length } };
}

export function checkReleaseManifest(apkPath) {
  return checkDumps(dumpApk(apkPath));
}
