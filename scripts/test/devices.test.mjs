// Unit tests of scripts/lib/devices.mjs: roles from `adb devices -l`, the refusals, the shell rules and the lease.
// The serials below are made up.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import {
  acquireLease, classifyLine, describe, emulatorShellAllowed, parseDevicesL, readLease, realPhoneShellAllowed,
  releaseLeases, resolveDevices, tryLease, LEASE_MS,
  AVD_ROLES, EMULATOR_ROLES, PHONE_ROLES, ROLES, ROLE_AVD, ROLE_PORT, deviceFor,
} from '../lib/devices.mjs';

const LIST = [
  'List of devices attached',
  'FAKEPHONE01            device product:komodo model:Pixel_9_Pro_XL device:komodo transport_id:5',
  'FAKEOLD0002            device product:marlin model:Pixel_XL device:marlin transport_id:6',
  'FAKEUNAUTH3            unauthorized transport_id:7',
  'FAKEOFFLINE            offline transport_id:8',
  'FAKENOMODEL            device transport_id:9',
  'emulator-5554          device product:sdk_gphone64_x86_64 model:sdk_gphone64_x86_64 device:emu64xa transport_id:10',
  'emulator-5556          device product:sdk_gphone64_x86_64 model:Pixel_Tablet device:emu64xa transport_id:11',
  'emulator-5560          device product:sdk_gphone64_x86_64 model:sdk_gphone64_x86_64 device:emu64xa transport_id:12',
  '',
].join('\n');

/** A fake adb that records every call. */
function fakeAdb(avds = { 'emulator-5554': 'Medium_Phone_API_36.1', 'emulator-5556': 'PB_Tablet_API_36.1', 'emulator-5560': 'Some_Other_AVD' }) {
  const calls = [];
  const exec = (args) => {
    calls.push(args);
    if (args[0] === 'devices') return { code: 0, stdout: LIST, stderr: '' };
    const [, serial, ...rest] = args;
    if (rest[0] === 'emu') return { code: 0, stdout: `${avds[serial]}\nOK\n`, stderr: '' };
    if (rest.join(' ') === 'shell getprop ro.build.version.release') return { code: 0, stdout: '16\n', stderr: '' };
    if (rest.join(' ') === 'shell getprop ro.product.model') return { code: 0, stdout: 'Pixel 9 Pro XL\n', stderr: '' };
    return { code: 1, stdout: '', stderr: 'unexpected' };
  };
  return { exec, calls };
}

test('parseDevicesL reads serial, state and model', () => {
  const d = parseDevicesL(LIST);
  assert.equal(d.length, 8);
  assert.deepEqual(d[0], { serial: 'FAKEPHONE01', state: 'device', model: 'Pixel_9_Pro_XL', product: 'komodo', emulator: false });
  assert.equal(d[2].state, 'unauthorized');
  assert.equal(d[5].emulator, true);
});

test('the line alone refuses the old Pixel XL, unauthorized, offline and modelless devices', () => {
  const d = parseDevicesL(LIST);
  assert.deepEqual(classifyLine(d[1]), { refused: 'old Pixel XL (off limits)' });
  assert.deepEqual(classifyLine(d[2]), { refused: 'unauthorized device' });
  assert.deepEqual(classifyLine(d[3]), { refused: 'device offline' });
  assert.deepEqual(classifyLine(d[4]), { refused: 'unknown device' });
  assert.deepEqual(classifyLine(d[0]), { next: 'confirm', role: 'real-phone' });
});

test('list sends nothing to any physical device; emulators resolve by AVD name; an unknown AVD is refused', () => {
  const { exec, calls } = fakeAdb();
  const devs = resolveDevices({ exec, confirm: false });
  const physical = ['FAKEPHONE01', 'FAKEOLD0002', 'FAKEUNAUTH3', 'FAKEOFFLINE', 'FAKENOMODEL'];
  for (const c of calls) assert.ok(!physical.includes(c[1]), `a command went to a physical device: ${c.join(' ')}`);
  assert.deepEqual(devs.map((d) => d.role ?? `refused: ${d.refused}`), [
    'real-phone', 'refused: old Pixel XL (off limits)', 'refused: unauthorized device', 'refused: device offline',
    'refused: unknown device', 'phone', 'tablet', 'refused: unknown AVD',
  ]);
});

test('the four phone emulators resolve to phone, phone2, phone3, phone4 by AVD name, beside the tablet and api29', () => {
  // Emulator lines in the shape `adb devices -l` printed for them on this machine (the T00 follow-up, 2026-12-17).
  const lines = [
    'List of devices attached',
    'emulator-5554          device product:sdk_gphone64_x86_64 model:sdk_gphone64_x86_64 device:emu64xa transport_id:1',
    'emulator-5556          device product:sdk_gphone64_x86_64 model:Pixel_Tablet device:emu64xa transport_id:2',
    'emulator-5558          device product:sdk_gphone64_x86_64 model:Android_SDK_built_for_x86_64 device:generic_x86_64 transport_id:3',
    'emulator-5560          device product:sdk_gphone64_x86_64 model:sdk_gphone64_x86_64 device:emu64xa transport_id:4',
    'emulator-5562          device product:sdk_gphone64_x86_64 model:sdk_gphone64_x86_64 device:emu64xa transport_id:5',
    'emulator-5564          device product:sdk_gphone64_x86_64 model:sdk_gphone64_x86_64 device:emu64xa transport_id:6',
    '',
  ].join('\n');
  const avds = {
    'emulator-5554': 'Medium_Phone_API_36.1', 'emulator-5556': 'PB_Tablet_API_36.1', 'emulator-5558': 'PB_Phone_API_29',
    'emulator-5560': 'PB_Phone2_API_36.1', 'emulator-5562': 'PB_Phone3_API_36.1', 'emulator-5564': 'PB_Phone4_API_36.1',
  };
  const exec = (args) => {
    if (args[0] === 'devices') return { code: 0, stdout: lines, stderr: '' };
    const [, serial, ...rest] = args;
    if (rest[0] === 'emu') return { code: 0, stdout: `${avds[serial]}\r\nOK\r\n`, stderr: '' };
    if (rest.join(' ') === 'shell getprop ro.build.version.release') return { code: 0, stdout: '16\n', stderr: '' };
    return { code: 1, stdout: '', stderr: 'unexpected' };
  };
  const devs = resolveDevices({ exec });
  assert.deepEqual(devs.map((d) => d.role), ['phone', 'tablet', 'api29', 'phone2', 'phone3', 'phone4']);
  assert.deepEqual(PHONE_ROLES, ['phone', 'phone2', 'phone3', 'phone4']);
  for (const r of PHONE_ROLES) assert.ok(EMULATOR_ROLES.includes(r) && ROLES.includes(r), r);
  assert.deepEqual(PHONE_ROLES.map((r) => ROLE_PORT[r]), [5554, 5560, 5562, 5564]);
  assert.equal(new Set(Object.values(ROLE_PORT)).size, EMULATOR_ROLES.length, 'every emulator has its own port');
  for (const r of EMULATOR_ROLES) assert.equal(AVD_ROLES[ROLE_AVD[r]], r);
  assert.equal(deviceFor('phone3', { exec }).serial, 'emulator-5562');
  assert.match(describe(devs[4]), /^phone3\s+PB_Phone3_API_36\.1 \(emulator\)/);
});

test('leases are per role: phone2 held by one task does not block phone3 for another, and release frees both', () => {
  const dir = mkdtempSync(join(tmpdir(), 'pb-lease-'));
  try {
    const t0 = 1_000_000;
    assert.equal(tryLease(dir, 'phone2', 'T05', { now: t0 }).ok, true);
    assert.equal(tryLease(dir, 'phone3', 'T06', { now: t0 }).ok, true);
    assert.equal(tryLease(dir, 'phone2', 'T06', { now: t0 + 1000, alive: () => true }).ok, false);
    assert.equal(tryLease(dir, 'phone4', 'T05', { now: t0 }).ok, true);
    assert.deepEqual(releaseLeases('T05', dir).sort(), ['phone2', 'phone4']);
    assert.equal(readLease(dir, 'phone3').task, 'T06');
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});

test('confirming the real phone asks it one getprop and nothing is sent to the old Pixel XL', () => {
  const { exec, calls } = fakeAdb();
  const devs = resolveDevices({ exec, confirm: true });
  assert.equal(devs[0].role, 'real-phone');
  const toPhone = calls.filter((c) => c[1] === 'FAKEPHONE01');
  assert.deepEqual(toPhone, [['-s', 'FAKEPHONE01', 'shell', 'getprop', 'ro.product.model']]);
  assert.equal(calls.filter((c) => c[1] === 'FAKEOLD0002').length, 0);
});

test('a Pixel_9_Pro_XL line whose getprop does not confirm is refused', () => {
  const calls = [];
  const exec = (args) => {
    calls.push(args);
    if (args[0] === 'devices') return { code: 0, stdout: 'FAKEPHONE01 device model:Pixel_9_Pro_XL\n', stderr: '' };
    return { code: 0, stdout: 'Something Else\n', stderr: '' };
  };
  const [d] = resolveDevices({ exec, confirm: true });
  assert.equal(d.role, null);
  assert.match(d.refused, /did not confirm/);
});

test('describe never prints a serial', () => {
  const { exec } = fakeAdb();
  for (const d of resolveDevices({ exec })) {
    const line = describe(d);
    assert.ok(!/FAKE|emulator-55/.test(line), line);
  }
});

test('the real phone shell allow-list', () => {
  const ok = (argv) => realPhoneShellAllowed(argv).ok;
  assert.ok(ok(['am', 'instrument', '-w', '-r', 'com.highsierralabs.photobench.test/x']));
  assert.ok(ok(['am', 'start', '-n', 'com.highsierralabs.photobench/.Main']));
  assert.ok(!ok(['am', 'start', '-n', 'com.android.settings/.Settings']));
  assert.ok(ok(['am', 'force-stop', 'com.highsierralabs.photobench.feature.editor.test']));
  assert.ok(!ok(['am', 'force-stop', 'com.google.android.apps.photos']));
  assert.ok(ok(['screencap', '-p', '/data/local/tmp/photobench-x/s.png']));
  assert.ok(ok(['dumpsys', 'gfxinfo', 'com.highsierralabs.photobench', 'reset']));
  assert.ok(!ok(['dumpsys', 'gfxinfo', 'com.android.systemui']));
  assert.ok(ok(['dumpsys', 'display']));
  assert.ok(!ok(['dumpsys', 'package']));
  assert.ok(ok(['getprop', 'ro.product.model']));
  assert.ok(ok(['ls', '/data/local/tmp/photobench-photos']));
  assert.ok(ok(['rm', '-rf', '/data/local/tmp/photobench-photos']));
  assert.ok(ok(['mkdir', '-p', '/data/local/tmp/photobench-photos']));
  assert.ok(!ok(['rm', '-rf', '/sdcard/DCIM']));
  assert.ok(!ok(['rm', '-rf', '/data/local/tmp/photobench-../x']));
  assert.ok(!ok(['ls', '/sdcard']));
  assert.ok(!ok(['input', 'tap', '1', '2']));
  assert.ok(!ok(['settings', 'put', 'global', 'x', '0']));
  assert.ok(!ok(['pm', 'uninstall', 'com.highsierralabs.photobench']));
});

test('the emulator shell rules refuse only reboot and uninstalling another package', () => {
  assert.ok(emulatorShellAllowed(['settings', 'put', 'global', 'sysui_demo_allowed', '1']).ok);
  assert.ok(emulatorShellAllowed(['pm', 'uninstall', 'com.highsierralabs.photobench.test']).ok);
  assert.ok(!emulatorShellAllowed(['pm', 'uninstall', 'com.android.chrome']).ok);
  assert.ok(!emulatorShellAllowed(['reboot']).ok);
});

test('the lease: taken, renewed by its task, refused to another, taken over when expired and dead', () => {
  const dir = mkdtempSync(join(tmpdir(), 'pb-lease-'));
  try {
    const t0 = 1_000_000;
    assert.deepEqual(tryLease(dir, 'phone', 'T05', { now: t0, pid: 111, alive: () => true }), { ok: true });
    const r = tryLease(dir, 'phone', 'T06', { now: t0 + 1000, pid: 222, alive: () => true });
    assert.equal(r.ok, false);
    assert.equal(r.holder.task, 'T05');
    // Renewal moves the expiry.
    tryLease(dir, 'phone', 'T05', { now: t0 + 5 * 60_000, pid: 333, alive: () => true });
    assert.equal(readLease(dir, 'phone').expires, t0 + 5 * 60_000 + LEASE_MS);
    // Expired but the holder answers and is within two minutes of expiry: still held.
    assert.equal(tryLease(dir, 'phone', 'T06', { now: t0 + 5 * 60_000 + LEASE_MS + 1000, pid: 222, alive: () => true }).ok, false);
    // Expired and dead: taken over, with a QUALIFY line.
    const t = tryLease(dir, 'phone', 'T06', { now: t0 + 5 * 60_000 + LEASE_MS + 1000, pid: 222, alive: () => false });
    assert.equal(t.ok, true);
    assert.match(t.qualify, /^QUALIFY lease: took over phone from T05/);
    assert.equal(readLease(dir, 'phone').task, 'T06');
    // Another role is independent.
    assert.equal(tryLease(dir, 'tablet', 'T05', { now: t0 }).ok, true);
    assert.deepEqual(releaseLeases('T06', dir), ['phone']);
    assert.equal(readLease(dir, 'phone'), null);
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});

test('acquireLease waits, says who holds it, and gets it when the holder expires', async () => {
  const dir = mkdtempSync(join(tmpdir(), 'pb-lease-'));
  try {
    let now = 5_000_000;
    tryLease(dir, 'phone', 'T06', { now, pid: 999 });
    const logs = [];
    const r = await acquireLease('phone', 'T05', {
      dir, waitMin: 30, log: (l) => logs.push(l), now: () => now, alive: () => false,
      sleep: async (ms) => { now += ms * 30; },
    });
    assert.equal(r.ok, true);
    assert.match(logs[0], /^waiting: phone is held by T06 until \d\d:\d\d$/);
    assert.ok(logs.some((l) => l.startsWith('QUALIFY lease: took over phone from T06')));
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});

test('acquireLease gives up after the wait', async () => {
  const dir = mkdtempSync(join(tmpdir(), 'pb-lease-'));
  try {
    let now = 5_000_000;
    tryLease(dir, 'phone', 'T06', { now, pid: 999 });
    await assert.rejects(
      acquireLease('phone', 'T05', { dir, waitMin: 1, log: () => {}, now: () => now, alive: () => true, sleep: async (ms) => { now += ms; } }),
      /gave up after 1 min: phone is held by T06/,
    );
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});
