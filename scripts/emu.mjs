// emu 1.1: start, stop and report the six emulators by role (plans/T00-foundation.md M2; phone2..phone4 in the follow-up).
//
// USAGE: node scripts/emu.mjs up|down|status <phone|phone2|phone3|phone4|tablet|api29> [--window]
//   up      starts the AVD on its own port (phone 5554, tablet 5556, api29 5558, phone2 5560, phone3 5562, phone4 5564),
//           detached, headless unless --window;
//           waits for sys.boot_completed and a responsive `pm path android` (6 min on a first boot, else 3); sets the
//           animation scales to 0. Already running: says so and records nothing.
//   down    stops only an emulator this script started (recorded in .tmp/emu/<role>.json) and waits up to 60 s for it
//           and its -kill helpers to exit.
//   status  one line per role.
// Exit 0 done, 1 failed, 2 bad usage. The emulators are the orchestrator's: a task does not run this.

import { spawn, spawnSync } from 'node:child_process';
import { existsSync, mkdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { ROOT, emulatorPath } from './lib/paths.mjs';
import { EMULATOR_ROLES, ROLE_AVD, ROLE_PORT, adbSync, resolveDevices } from './lib/devices.mjs';
import { realpathSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const EMU_DIR = join(ROOT, '.tmp', 'emu');
const recordFile = (role) => join(EMU_DIR, `${role}.json`);
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

export function running(role) {
  return resolveDevices().find((d) => d.role === role) ?? null;
}

function serialOf(role) {
  return `emulator-${ROLE_PORT[role]}`;
}

function bootedOnce(role) {
  // A booted AVD has a userdata-qemu.img in its folder; without one (or when the folder is elsewhere) allow a first boot's 6 min.
  const home = process.env.ANDROID_AVD_HOME ?? join(process.env.USERPROFILE ?? process.env.HOME ?? '', '.android', 'avd');
  return existsSync(join(home, `${ROLE_AVD[role]}.avd`, 'userdata-qemu.img'));
}

/** Waits until the emulator answers boot_completed and `pm path android`. */
async function waitBooted(serial, limitMs, log) {
  const t0 = Date.now();
  let stage = 'adb';
  while (Date.now() - t0 < limitMs) {
    const boot = adbSync(['-s', serial, 'shell', 'getprop', 'sys.boot_completed'], { timeout: 15_000 });
    if (boot.code === 0 && boot.stdout.trim() === '1') {
      if (stage !== 'pm') { stage = 'pm'; log(`  boot_completed after ${Math.round((Date.now() - t0) / 1000)} s`); }
      const pm = adbSync(['-s', serial, 'shell', 'pm', 'path', 'android'], { timeout: 15_000 });
      if (pm.code === 0 && /package:/.test(pm.stdout)) return (Date.now() - t0) / 1000;
    }
    await sleep(3000);
  }
  return null;
}

export async function up(role, { window = false, log = console.log } = {}) {
  const cur = running(role);
  if (cur) {
    log(`${role}: already running; nothing recorded`);
    return { ok: true, started: false };
  }
  const serial = serialOf(role);
  const first = !bootedOnce(role);
  const args = ['-avd', ROLE_AVD[role], '-port', String(ROLE_PORT[role]), '-no-snapshot-save', '-no-boot-anim', '-no-audio', '-gpu', 'auto'];
  if (!window) args.push('-no-window');
  mkdirSync(EMU_DIR, { recursive: true });
  const logFile = join(EMU_DIR, `${role}.log`);
  const out = (await import('node:fs')).openSync(logFile, 'w');
  const child = spawn(emulatorPath(), args, { detached: true, stdio: ['ignore', out, out], windowsHide: true });
  child.unref();
  writeFileSync(recordFile(role), JSON.stringify({ role, pid: child.pid, port: ROLE_PORT[role], started: Date.now() }));
  log(`${role}: started ${ROLE_AVD[role]} on port ${ROLE_PORT[role]}; waiting up to ${first ? 6 : 3} min`);
  const t0 = Date.now();
  adbSync(['-s', serial, 'wait-for-device'], { timeout: (first ? 6 : 3) * 60_000 });
  const secs = await waitBooted(serial, (first ? 6 : 3) * 60_000 - (Date.now() - t0), log);
  if (secs === null) {
    log(`${role}: did not finish booting in ${first ? 6 : 3} min; see ${logFile.replace(ROOT, '.').replaceAll('\\', '/')}`);
    return { ok: false, started: true };
  }
  for (const k of ['window_animation_scale', 'transition_animation_scale', 'animator_duration_scale']) {
    adbSync(['-s', serial, 'shell', 'settings', 'put', 'global', k, '0']);
  }
  log(`${role}: ready in ${Math.round((Date.now() - t0) / 1000)} s; animations off`);
  return { ok: true, started: true, secs: (Date.now() - t0) / 1000 };
}

function processAlive(pid) {
  try { process.kill(pid, 0); return true; } catch (e) { return e.code === 'EPERM'; }
}

/** Emulator helper processes (emulator.exe, qemu-system-*) still running, by image name. Windows only. */
function emulatorProcesses() {
  if (process.platform !== 'win32') return [];
  const r = spawnSync('tasklist', ['/fo', 'csv', '/nh'], { encoding: 'utf8' });
  return (r.stdout ?? '').split(/\r?\n/).filter((l) => /^"(emulator|qemu-system)/i.test(l)).map((l) => l.split(',')[0].replaceAll('"', ''));
}

export async function down(role, { log = console.log } = {}) {
  if (!existsSync(recordFile(role))) {
    log(`${role}: not started by emu.mjs; left alone`);
    return { ok: true, stopped: false };
  }
  const rec = JSON.parse(readFileSync(recordFile(role), 'utf8'));
  const serial = serialOf(role);
  adbSync(['-s', serial, 'emu', 'kill'], { timeout: 20_000 });
  const t0 = Date.now();
  while (Date.now() - t0 < 60_000) {
    const gone = !running(role) && !processAlive(rec.pid);
    if (gone && Date.now() - t0 > 2000) break;
    await sleep(2000);
  }
  // The -kill helpers linger about 20 s after the emulator goes.
  while (Date.now() - t0 < 60_000 && emulatorProcesses().length > 0 && !EMULATOR_ROLES.some((r) => r !== role && existsSync(recordFile(r)))) await sleep(2000);
  const left = running(role) || processAlive(rec.pid);
  rmSync(recordFile(role), { force: true });
  log(`${role}: ${left ? 'still running after 60 s' : 'stopped'} in ${Math.round((Date.now() - t0) / 1000)} s`);
  return { ok: !left, stopped: true };
}

export function status(role) {
  const d = running(role);
  const rec = existsSync(recordFile(role));
  return `${role.padEnd(7)} ${d ? 'running' : 'stopped'}${d ? `  Android ${d.android}` : ''}${rec ? '  (started by emu.mjs)' : ''}`;
}

async function main(argv) {
  const [cmd, role, ...rest] = argv;
  const window = rest.includes('--window');
  if (!['up', 'down', 'status'].includes(cmd) || (cmd !== 'status' && !EMULATOR_ROLES.includes(role)) || (role && !EMULATOR_ROLES.includes(role))) {
    console.error(`usage: node scripts/emu.mjs up|down|status <${EMULATOR_ROLES.join('|')}> [--window]`);
    return 2;
  }
  if (cmd === 'status') {
    for (const r of role ? [role] : EMULATOR_ROLES) console.log(status(r));
    return 0;
  }
  const r = cmd === 'up' ? await up(role, { window }) : await down(role);
  return r.ok ? 0 : 1;
}

function isMain() {
  try {
    return realpathSync(process.argv[1]).toLowerCase() === realpathSync(fileURLToPath(import.meta.url)).toLowerCase();
  } catch {
    return false;
  }
}

if (isMain()) process.exit(await main(process.argv.slice(2)));
