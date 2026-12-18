// Unit tests of scripts/lib/manifest-check.mjs over recorded-style aapt2 output (hand-written in aapt2's format).
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { checkDumps, parseResources, parseXmlTree } from '../lib/manifest-check.mjs';

const A = 'http://schemas.android.com/apk/res/android';
const perms = (...extra) => ['package: com.highsierralabs.photobench', 'permission: com.highsierralabs.photobench.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION',
  "uses-permission: name='com.highsierralabs.photobench.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'", ...extra].join('\n');
const badging = "package: name='com.highsierralabs.photobench' versionCode='1' versionName='1.0.0'\nsdkVersion:'29'\ntargetSdkVersion:'36'\napplication-label:'Photo Bench'\n";

function target(name, labelRef, exported = 'true') {
  return [
    `      E: activity-alias (line=30)`,
    `        A: ${A}:label(0x01010001)=${labelRef}`,
    `        A: ${A}:name(0x01010003)="${name}" (Raw: "${name}")`,
    `        A: ${A}:exported(0x01010010)=${exported}`,
    `        E: intent-filter (line=34)`,
    `          E: action (line=35)`,
    `            A: ${A}:name(0x01010003)="android.intent.action.SEND" (Raw: "android.intent.action.SEND")`,
    `          E: category (line=36)`,
    `            A: ${A}:name(0x01010003)="android.intent.category.DEFAULT" (Raw: "android.intent.category.DEFAULT")`,
    `          E: data (line=37)`,
    `            A: ${A}:mimeType(0x01010026)="image/*" (Raw: "image/*")`,
    `        E: intent-filter (line=39)`,
    `          E: action (line=40)`,
    `            A: ${A}:name(0x01010003)="android.intent.action.SEND_MULTIPLE" (Raw: "android.intent.action.SEND_MULTIPLE")`,
    `          E: data (line=42)`,
    `            A: ${A}:mimeType(0x01010026)="image/*" (Raw: "image/*")`,
  ];
}

function xml({ backup = '(type 0x12)0x0', rules = true, targets = [] } = {}) {
  return [
    `N: android=${A} (line=2)`,
    '  E: manifest (line=2)',
    `    A: ${A}:versionCode(0x0101021b)=1`,
    '    A: package="com.highsierralabs.photobench" (Raw: "com.highsierralabs.photobench")',
    '    E: uses-sdk (line=7)',
    `      A: ${A}:minSdkVersion(0x0101020c)=29`,
    '    E: application (line=13)',
    `      A: ${A}:label(0x01010001)="Photo Bench" (Raw: "Photo Bench")`,
    ...(backup ? [`      A: ${A}:allowBackup(0x01010280)=${backup}`] : []),
    ...(rules ? [`      A: ${A}:dataExtractionRules(0x0101063e)=@0x7f120000`] : []),
    `      E: activity (line=20)`,
    `        A: ${A}:name(0x01010003)="com.highsierralabs.photobench.MainActivity" (Raw: "x")`,
    `        A: ${A}:exported(0x01010010)=(type 0x12)0xffffffff`,
    ...targets.flat(),
  ].join('\n');
}

const resources = [
  'Package name=com.highsierralabs.photobench id=7f',
  '  type string id=0e entryCount=2',
  '    resource 0x7f0e0000 string/app_name',
  '      () "Photo Bench"',
  '    resource 0x7f0e0001 string/remove_metadata',
  '      () "Remove metadata"',
].join('\n');

test('before T10: no share targets, backup items are QUALIFY lines, the permission allow-list holds', () => {
  const r = checkDumps({ permissions: perms(), badging, xmltree: xml({ backup: null, rules: false }), resources });
  assert.equal(r.ok, true, r.failures.join('; '));
  assert.equal(r.qualify.length, 3);
  assert.match(r.qualify[2], /no share targets yet/);
});

test('a stray android.permission.INTERNET fails', () => {
  const r = checkDumps({ permissions: perms("uses-permission: name='android.permission.INTERNET'"), badging, xmltree: xml(), resources });
  assert.equal(r.ok, false);
  assert.deepEqual(r.failures, ['uses-permission android.permission.INTERNET']);
});

test('an unknown non-android permission fails too', () => {
  const r = checkDumps({ permissions: perms("uses-permission: name='com.example.SOMETHING'"), badging, xmltree: xml(), resources });
  assert.match(r.failures[0], /not in the allow-list/);
});

test('with both share targets, labels resolved through the resource table, the manifest passes in full', () => {
  const r = checkDumps({
    permissions: perms(), badging, resources,
    xmltree: xml({ targets: [target('.ShareEdit', '@0x7f0e0000'), target('.ShareClean', '@0x7f0e0001')] }),
  });
  assert.equal(r.ok, true, r.failures.join('; '));
  assert.deepEqual(r.qualify, []);
  assert.equal(r.facts.shareTargets, 2);
});

test('once a SEND filter exists, backup and labels are checked in full', () => {
  const r = checkDumps({
    permissions: perms(), badging, resources,
    xmltree: xml({ backup: '(type 0x12)0xffffffff', rules: false, targets: [target('.ShareEdit', '@0x7f0e0000')] }),
  });
  assert.equal(r.ok, false);
  assert.ok(r.failures.some((f) => /allowBackup is true/.test(f)), r.failures.join('; '));
  assert.ok(r.failures.some((f) => /dataExtractionRules/.test(f)));
  assert.ok(r.failures.some((f) => /1 exported components/.test(f)));
  assert.ok(r.failures.some((f) => /Remove metadata/.test(f)));
});

test('wrong sdk levels fail', () => {
  const r = checkDumps({ permissions: perms(), badging: "sdkVersion:'26'\ntargetSdkVersion:'35'\n", xmltree: xml(), resources });
  assert.deepEqual(r.failures, ['minSdkVersion is 26, not 29', 'targetSdkVersion is 35, not 36']);
});

test('the parsers', () => {
  const t = parseXmlTree(xml());
  const app = t.children[0].children.find((c) => c.tag === 'application');
  assert.equal(app.attrs.allowBackup, 'false');
  assert.equal(app.children[0].attrs.exported, 'true');
  assert.deepEqual(parseResources(resources), { '0x7f0e0000': 'Photo Bench', '0x7f0e0001': 'Remove metadata' });
});
