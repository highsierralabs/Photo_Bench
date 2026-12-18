// devices 1.1: one device at a time, by role, never by serial (plans/T00-foundation.md M2, D-T00-06, D-T00-07).
//
// Roles: phone, phone2, phone3, phone4, tablet, api29 (the six emulators, by AVD name) and real-phone (the operator's Pixel 9 Pro XL, by the
// `model:` field of `adb devices -l`). Every other device is refused from its `adb devices -l` line alone, before any
// command is sent to it. Serials stay in memory: no output, file or log carries a physical device's serial.

import { spawnSync } from 'node:child_process';
import { existsSync, mkdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { ROOT, adbPath } from './paths.mjs';

// phone2..phone4 (1.1, the T00 follow-up): three more phone emulators on the same Android 16 image and profile as phone,
// so parallel screen tasks each have one.
export const AVD_ROLES = {
  'Medium_Phone_API_36.1': 'phone', 'PB_Tablet_API_36.1': 'tablet', PB_Phone_API_29: 'api29',
  'PB_Phone2_API_36.1': 'phone2', 'PB_Phone3_API_36.1': 'phone3', 'PB_Phone4_API_36.1': 'phone4',
};
export const ROLE_AVD = Object.fromEntries(Object.entries(AVD_ROLES).map(([a, r]) => [r, a]));
export const ROLE_PORT = { phone: 5554, tablet: 5556, api29: 5558, phone2: 5560, phone3: 5562, phone4: 5564 };
export const PHONE_ROLES = ['phone', 'phone2', 'phone3', 'phone4'];
export const EMULATOR_ROLES = ['phone', 'tablet', 'api29', 'phone2', 'phone3', 'phone4'];
export const ROLES = [...EMULATOR_ROLES, 'real-phone'];
export const REAL_PHONE_MODEL_FIELD = 'Pixel_9_Pro_XL';
export const REAL_PHONE_MODEL = 'Pixel 9 Pro XL';
export const PACKAGE_PREFIX = 'com.highsierralabs.photobench';
export const REMOTE_PREFIX = '/data/local/tmp/photobench-';

/** The lines of `adb devices -l` as records. */
export function parseDevicesL(text) {
  const out = [];
  for (const line of text.split(/\r?\n/)) {
    if (!line.trim() || /^List of devices/.test(line) || /^\*/.test(line)) continue;
    const m = /^(\S+)\s+(\S+)(.*)$/.exec(line.trim());
    if (!m) continue;
    const fields = {};
    for (const kv of m[3].trim().split(/\s+/)) {
      const i = kv.indexOf(':');
      if (i > 0) fields[kv.slice(0, i)] = kv.slice(i + 1);
    }
    out.push({ serial: m[1], state: m[2], model: fields.model ?? null, product: fields.product ?? null, emulator: /^emulator-\d+$/.test(m[1]) });
  }
  return out;
}

/**
 * What the `adb devices -l` line alone says about a device: { next: 'avd' } for an emulator to ask its AVD name,
 * { next: 'confirm', role: 'real-phone' } for the Pixel 9 Pro XL, or { refused } with the reason. Pure.
 */
export function classifyLine(d) {
  if (d.emulator) {
    if (d.state !== 'device') return { refused: `emulator ${d.state}` };
    return { next: 'avd' };
  }
  if (d.state === 'unauthorized') return { refused: 'unauthorized device' };
  if (d.state !== 'device') return { refused: `device ${d.state}` };
  if (d.model === REAL_PHONE_MODEL_FIELD) return { next: 'confirm', role: 'real-phone' };
  if (d.model === 'Pixel_XL') return { refused: 'old Pixel XL (off limits)' };
  return { refused: 'unknown device' };
}

/** The role of an AVD name, or a refusal. Pure. */
export function roleOfAvd(name) {
  const role = AVD_ROLES[name];
  return role ? { role } : { refused: 'unknown AVD' };
}

/** Runs adb synchronously. Returns { code, stdout, stderr }. */
export function adbSync(args, { timeout = 60_000, input } = {}) {
  const r = spawnSync(adbPath(), args, { encoding: 'utf8', timeout, input, maxBuffer: 64 * 1024 * 1024 });
  return { code: r.status ?? (r.error ? 1 : 0), stdout: r.stdout ?? '', stderr: r.stderr ?? (r.error ? String(r.error) : '') };
}

/**
 * Every attached device with its role. exec(args) runs adb (injected in the tests). With confirm = false, nothing is sent
 * to a physical device (what `device.mjs list` uses); with confirm = true, a Pixel 9 Pro XL is asked one
 * `getprop ro.product.model` before it is given the role. Emulators are asked their AVD name and Android version.
 */
export function resolveDevices({ exec = (a) => adbSync(a), confirm = false } = {}) {
  const res = exec(['devices', '-l']);
  const devices = [];
  for (const d of parseDevicesL(res.stdout)) {
    const c = classifyLine(d);
    const rec = { serial: d.serial, state: d.state, model: d.model, emulator: d.emulator, role: null, refused: null, android: null };
    if (c.refused) rec.refused = c.refused;
    else if (c.next === 'avd') {
      const name = exec(['-s', d.serial, 'emu', 'avd', 'name']).stdout.split(/\r?\n/)[0].trim();
      const r = roleOfAvd(name);
      if (r.refused) rec.refused = r.refused;
      else {
        rec.role = r.role;
        rec.android = exec(['-s', d.serial, 'shell', 'getprop', 'ro.build.version.release']).stdout.trim() || null;
      }
    } else if (c.next === 'confirm') {
      if (!confirm) rec.role = 'real-phone';
      else {
        const model = exec(['-s', d.serial, 'shell', 'getprop', 'ro.product.model']).stdout.trim();
        if (model === REAL_PHONE_MODEL) rec.role = 'real-phone';
        else rec.refused = 'unknown device (model did not confirm)';
      }
    }
    devices.push(rec);
  }
  return devices;
}

/** The one device holding role, or an Error saying why not. confirm defaults to true for real-phone. */
export function deviceFor(role, opts = {}) {
  if (!ROLES.includes(role)) throw new Error(`unknown role "${role}" (one of ${ROLES.join(', ')})`);
  const devices = resolveDevices({ confirm: role === 'real-phone', ...opts });
  const hits = devices.filter((d) => d.role === role);
  if (hits.length === 0) throw new Error(`no ${role} device is attached and answering`);
  if (hits.length > 1) throw new Error(`more than one ${role} device is attached`);
  return hits[0];
}

/** One line per device for `device.mjs list`: role, model, Android version, state; never a serial. */
export function describe(d) {
  if (d.refused) return `refused: ${d.refused}`;
  const model = d.emulator ? `${ROLE_AVD[d.role]} (emulator)` : (d.model ?? '?').replaceAll('_', ' ');
  return `${d.role.padEnd(10)} ${model.padEnd(28)} Android ${d.android ?? '(not read)'}  ${d.state}`;
}

// ---------------------------------------------------------------- shell rules

const ownPackage = (p) => typeof p === 'string' && (p === PACKAGE_PREFIX || p.startsWith(PACKAGE_PREFIX + '.'));
const underPrefix = (p) => typeof p === 'string' && p.startsWith(REMOTE_PREFIX) && !p.includes('..');

/** Is this shell command allowed on the real phone? argv as passed to `adb shell`. { ok, reason }. Pure. */
export function realPhoneShellAllowed(argv) {
  const [a, b, ...rest] = argv;
  if (a === 'am' && b === 'instrument') return { ok: true };
  if (a === 'am' && b === 'force-stop') return ownPackage(rest[0]) ? { ok: true } : { ok: false, reason: 'force-stop of another package' };
  if (a === 'am' && b === 'start') {
    const n = rest.indexOf('-n');
    const comp = n >= 0 ? rest[n + 1] : null;
    return comp && ownPackage(comp.split('/')[0]) ? { ok: true } : { ok: false, reason: 'am start needs -n <this build\'s package>/<activity>' };
  }
  if (a === 'screencap') return { ok: true };
  if (a === 'dumpsys' && ['gfxinfo', 'meminfo', 'display'].includes(b)) {
    const pkgs = rest.filter((x) => !x.startsWith('-') && x !== 'reset' && x !== 'framestats');
    return pkgs.every(ownPackage) ? { ok: true } : { ok: false, reason: 'dumpsys of another package' };
  }
  if (a === 'getprop') return { ok: true };
  if (a === 'ls' || a === 'mkdir' || a === 'rm') {
    const args = [b, ...rest].filter((x) => x !== undefined);
    const flags = args.filter((x) => x.startsWith('-'));
    const paths = args.filter((x) => !x.startsWith('-'));
    const okFlags = a === 'rm' ? flags.every((f) => f === '-rf' || f === '-r' || f === '-f') : a === 'mkdir' ? flags.every((f) => f === '-p') : true;
    if (!okFlags) return { ok: false, reason: `${a} with flags ${flags.join(' ')}` };
    if (paths.length === 0) return { ok: false, reason: `${a} needs a path under ${REMOTE_PREFIX}` };
    return paths.every(underPrefix) ? { ok: true } : { ok: false, reason: `${a} outside ${REMOTE_PREFIX}` };
  }
  return { ok: false, reason: `"${a}${b ? ' ' + b : ''}" is not on the real phone's allow-list` };
}

/** Is this shell command allowed on an emulator? Anything but `pm uninstall` of another package and `reboot`. Pure. */
export function emulatorShellAllowed(argv) {
  const [a, b, ...rest] = argv;
  if (a === 'reboot') return { ok: false, reason: 'reboot' };
  if (a === 'pm' && b === 'uninstall') {
    const pkg = rest.filter((x) => !x.startsWith('-'))[0];
    return ownPackage(pkg) ? { ok: true } : { ok: false, reason: 'pm uninstall of another package' };
  }
  if (a === 'cmd' && b === 'package' && rest[0] === 'uninstall') {
    const pkg = rest.slice(1).filter((x) => !x.startsWith('-'))[0];
    return ownPackage(pkg) ? { ok: true } : { ok: false, reason: 'uninstall of another package' };
  }
  return { ok: true };
}

export function shellAllowed(role, argv) {
  return role === 'real-phone' ? realPhoneShellAllowed(argv) : emulatorShellAllowed(argv);
}

export { ownPackage, underPrefix };

// ---------------------------------------------------------------- leases

export const LEASE_MS = 10 * 60 * 1000;
export const LEASE_POLL_MS = 5000;

export function pidAlive(pid) {
  try {
    process.kill(pid, 0);
    return true;
  } catch (e) {
    return e.code === 'EPERM';
  }
}

const leaseFile = (dir, role) => join(dir, `${role}.json`);

export function readLease(dir, role) {
  const f = leaseFile(dir, role);
  if (!existsSync(f)) return null;
  try {
    return JSON.parse(readFileSync(f, 'utf8'));
  } catch {
    return null;
  }
}

/**
 * One attempt to take or renew the lease on role for task. Returns { ok: true, qualify? } or { ok: false, holder }.
 * A lease expires LEASE_MS after its last renewal; an expired lease whose process is gone is taken over with a QUALIFY
 * line. Pure apart from the lease file; now and alive are injectable.
 */
export function tryLease(dir, role, task, { now = Date.now(), pid = process.pid, alive = pidAlive } = {}) {
  mkdirSync(dir, { recursive: true });
  const cur = readLease(dir, role);
  let qualify = null;
  if (cur && cur.task !== task) {
    const expired = cur.expires <= now;
    // A live holder renews every minute (keepLease); two minutes past expiry means it is not renewing (a reused pid,
    // or a hung process), so its lease is taken over even if the pid answers.
    const stale = cur.expires + 2 * 60_000 <= now;
    if (!expired || (alive(cur.pid) && !stale)) return { ok: false, holder: cur };
    qualify = `QUALIFY lease: took over ${role} from ${cur.task}, whose lease expired at ${clock(cur.expires)}`;
  }
  writeFileSync(leaseFile(dir, role), JSON.stringify({ task, pid, expires: now + LEASE_MS, since: cur && cur.task === task ? cur.since : now }));
  return qualify ? { ok: true, qualify } : { ok: true };
}

export function clock(ms) {
  const d = new Date(ms);
  return `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`;
}

/** Waits for the lease, polling, up to waitMin minutes. Prints who holds it. Resolves the tryLease result or throws. */
export async function acquireLease(role, task, { dir = join(ROOT, '.tmp', 'device-lease'), waitMin = 20, log = console.log, sleep, now, alive } = {}) {
  const pause = sleep ?? ((ms) => new Promise((r) => setTimeout(r, ms)));
  const clockNow = now ?? (() => Date.now());
  const deadline = clockNow() + waitMin * 60_000;
  let said = null;
  while (true) {
    const r = tryLease(dir, role, task, { now: clockNow(), alive });
    if (r.ok) {
      if (r.qualify) log(r.qualify);
      return r;
    }
    const msg = `${role} is held by ${r.holder.task} until ${clock(r.holder.expires)}`;
    if (msg !== said) {
      log(`waiting: ${msg}`);
      said = msg;
    }
    if (clockNow() >= deadline) throw new Error(`gave up after ${waitMin} min: ${msg}`);
    await pause(LEASE_POLL_MS);
  }
}

/** Renews task's lease on role every minute while a long command runs. Returns a stop function. */
export function keepLease(role, task, dir = join(ROOT, '.tmp', 'device-lease')) {
  const t = setInterval(() => tryLease(dir, role, task), 60_000);
  t.unref();
  return () => clearInterval(t);
}

/** Gives back every lease task holds. Returns the roles released. */
export function releaseLeases(task, dir = join(ROOT, '.tmp', 'device-lease')) {
  const out = [];
  for (const role of ROLES) {
    const cur = readLease(dir, role);
    if (cur && cur.task === task) {
      rmSync(leaseFile(dir, role), { force: true });
      out.push(role);
    }
  }
  return out;
}
