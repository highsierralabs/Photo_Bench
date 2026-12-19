// checks/restore.mjs (T10, PL-4's second case; plans/T10-integration.md §0): restore after process death, driven from
// outside as a user's device would do it. Two passes, each: the debug app opened from the launcher, generated pictures given
// to it through its debug-only way in (files/intake/ and the pb.debug.intake extra: the shell cannot grant a URI inside
// EXTRA_STREAM), three edits through the UI and one undo, Home, `am kill` (the pid is seen to change), a relaunch from the
// launcher intent, then: the same screen, undo and redo both available, the picture's probe within a margin of the one
// before the kill; two more undos reach the starting picture (the whole history came back, A-7), two redos return to the
// picture before the kill, and a third redo takes the step that was undone. (a) the editor: a quarter turn, the 1:1
// preset, another quarter turn; (b) a join of three: a seam trim (since v1.2 a drag, then the checkmark, JN-9), the column
// layout, the row layout. (c) A-4: a share from
// outside while the app is not running (a task whose root is the SEND), one edit, Home, the kill, a launcher tap: the
// editor comes back (not a fresh home over it), and Back (through the guard) leads to the app's home.
// Run as: node checks/restore.mjs --on <role> --task <id> --build-root <dir>   (exit 0 pass, 1 fail, 3 skipped)
import { mkdirSync } from 'node:fs';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { APP_PACKAGE, appDebugApk, backgroundAndKill, claimRole, install, launchApp, parseCheckArgs, pidOf, screenshot, shell } from '../scripts/lib/drive.mjs';
import { card, decodePng, probe, probeDiff } from './lib/png.mjs';
import { byId, sleep, tap, tapAt, waitFor } from './lib/ui.mjs';

const MARGIN = 12; // mean absolute difference per channel of the 6 x 6 probe, of 255
const PKG = APP_PACKAGE;

let args;
try {
  args = parseCheckArgs(process.argv.slice(2));
} catch (e) {
  console.log(`restore: ${e.message}`);
  process.exit(1);
}
const apk = appDebugApk(args.buildRoot);
if (!apk) {
  console.log('the debug app is not built in the build root');
  process.exit(3);
}
const shots = join('.tmp', args.task, 'restore');
mkdirSync(shots, { recursive: true });

const say = (s) => console.log(`restore: ${s}`);
const fail = (s) => {
  throw new Error(s);
};

function grab(dev, name) {
  const f = join(shots, `${name}.png`);
  screenshot(dev, f);
  return decodePng(readFileSync(f));
}

/** Copies generated cards into files/intake/ (base64 through run-as; nothing is pushed outside the app's own folder). */
function intake(dev, cards) {
  shell(dev, ['run-as', PKG, 'sh', '-c', 'rm -rf files/intake && mkdir -p files/intake']);
  for (const [name, png] of cards) {
    const r = shell(dev, ['run-as', PKG, 'sh', '-c', `echo ${png.toString('base64')} | base64 -d > files/intake/${name}`]);
    if (r.code !== 0) fail(`could not write ${name} into the app's intake folder`);
  }
}

function share(dev, names) {
  const action = names.length > 1 ? 'android.intent.action.SEND_MULTIPLE' : 'android.intent.action.SEND';
  const r = shell(dev, ['am', 'start', '-W', '-a', action, '-t', 'image/*', '--esa', 'pb.debug.intake', names.join(','), '-n', `${PKG}/.MainActivity`]);
  if (!/Status: ok/.test(r.stdout)) fail(`the share did not start: ${(r.stdout + r.stderr).trim().split(/\r?\n/).pop()}`);
}

async function killAndRelaunch(dev) {
  const before = pidOf(dev);
  if (!before) fail('the app was not running before the kill');
  let after = before;
  for (let i = 0; i < 5 && after === before; i++) {
    backgroundAndKill(dev);
    await sleep(1500);
    after = pidOf(dev);
  }
  if (after === before) fail(`am kill left the process running (pid unchanged after 5 tries)`);
  say(`process killed (pid ${before} -> ${after ?? 'none'})`);
  launchApp(dev);
  await sleep(2500);
  const relaunched = pidOf(dev);
  if (!relaunched || relaunched === before) fail('the relaunch did not start a new process');
  say(`relaunched from the launcher intent (new pid ${relaunched})`);
}

function viewport(xml, id) {
  const n = byId(xml, id);
  if (!n?.bounds) fail(`no ${id} on the screen`);
  const [l, t, r, b] = n.bounds;
  return [l + 8, t + 8, r - 8, b - 8];
}

async function pass(dev, name, { cards, screenRoot, undoId, redoId, viewportId, prepare, edit }) {
  shell(dev, ['am', 'force-stop', PKG]);
  launchApp(dev);
  if (!(await waitFor(dev, 'pb.home.root', 30_000)).node) fail(`${name}: the home did not appear`);
  intake(dev, cards);
  share(dev, cards.map(([n]) => n));
  let w = await waitFor(dev, screenRoot, 30_000);
  if (!w.node) fail(`${name}: ${screenRoot} did not appear after the share`);
  await sleep(1500);
  if (prepare) await prepare();
  w = await waitFor(dev, viewportId);
  const pStart = probe(grab(dev, `${name}-start`), viewport(w.xml, viewportId));
  await edit(w.xml);
  await tap(dev, undoId);
  await sleep(1200);
  w = await waitFor(dev, redoId);
  const undo = byId(w.xml, undoId), redo = byId(w.xml, redoId);
  if (!undo?.enabled || !redo?.enabled) fail(`${name}: before the kill, undo ${undo?.enabled} and redo ${redo?.enabled}; both should be available`);
  const vp = viewport(w.xml, viewportId);
  const p0 = probe(grab(dev, `${name}-before`), vp);

  await killAndRelaunch(dev);
  w = await waitFor(dev, screenRoot, 30_000);
  if (!w.node) fail(`${name}: after the relaunch the screen is not ${screenRoot} (the flow was not restored)`);
  await sleep(2500);
  w = await waitFor(dev, redoId);
  const u2 = byId(w.xml, undoId), r2 = byId(w.xml, redoId);
  say(`${name}: after the relaunch, ${screenRoot} shown; undo ${u2?.enabled}, redo ${r2?.enabled}`);
  if (!u2?.enabled || !r2?.enabled) fail(`${name}: after the relaunch undo ${u2?.enabled} and redo ${r2?.enabled}; both should be available`);
  const vp2 = viewport(w.xml, viewportId);
  const p1 = probe(grab(dev, `${name}-after`), vp2);
  const d = probeDiff(p0, p1);
  say(`${name}: picture probe difference ${d.toFixed(2)} of 255 (margin ${MARGIN})`);
  if (d > MARGIN) fail(`${name}: the picture after the relaunch differs from the one before (${d.toFixed(2)} > ${MARGIN})`);

  // The whole history (A-7): two more undos reach the starting picture, two redos come back to the one before the kill.
  await tap(dev, undoId);
  await sleep(1200);
  w = await waitFor(dev, undoId);
  if (!byId(w.xml, undoId)?.enabled) fail(`${name}: after the relaunch only one step could be undone (the history before it was lost)`);
  await tap(dev, undoId);
  await sleep(1500);
  w = await waitFor(dev, undoId);
  const ds = probeDiff(pStart, probe(grab(dev, `${name}-undone`), viewport(w.xml, viewportId)));
  say(`${name}: two undos after the relaunch: undo now ${byId(w.xml, undoId)?.enabled ? 'available' : 'used up'}, difference from the starting picture ${ds.toFixed(2)}`);
  if (byId(w.xml, undoId)?.enabled) fail(`${name}: two undos did not reach the start of the history`);
  if (ds > MARGIN) fail(`${name}: two undos after the relaunch did not give the starting picture back (${ds.toFixed(2)} > ${MARGIN})`);
  await tap(dev, redoId);
  await sleep(1200);
  await tap(dev, redoId);
  await sleep(1500);
  w = await waitFor(dev, redoId);
  const dq = probeDiff(p1, probe(grab(dev, `${name}-reredone`), viewport(w.xml, viewportId)));
  say(`${name}: two redos: difference from the picture before the kill ${dq.toFixed(2)}`);
  if (dq > MARGIN) fail(`${name}: two redos did not come back to the picture before the kill (${dq.toFixed(2)} > ${MARGIN})`);

  await tap(dev, redoId);
  await sleep(1500);
  w = await waitFor(dev, redoId);
  const r3 = byId(w.xml, redoId);
  const p2 = probe(grab(dev, `${name}-redone`), viewport(w.xml, viewportId));
  const dr = probeDiff(p1, p2);
  say(`${name}: redo: redo now ${r3?.enabled ? 'still available' : 'used up'}, picture changed by ${dr.toFixed(2)}`);
  if (r3?.enabled) fail(`${name}: redo did not take the one step back`);
  if (dr < 1) fail(`${name}: redo did not change the picture`);

  // Leave nothing behind: back out of the flow, discarding (the session is deleted).
  for (let i = 0; i < 4; i++) {
    shell(dev, ['input', 'keyevent', '4']);
    await sleep(900);
    const g = await waitFor(dev, 'pb.guard.discard', 1500);
    if (g.node) await tap(dev, 'pb.guard.discard');
    const x = (await waitFor(dev, 'pb.home.root', 1500)).node;
    if (x) break;
  }
}

/** (c) A-4: where a launcher tap lands after a share from outside and a process kill, and where Back goes from there. */
async function launcherAfterShare(dev) {
  shell(dev, ['am', 'force-stop', PKG]);
  launchApp(dev); // the process must run for run-as to write the intake file; then it is stopped again
  if (!(await waitFor(dev, 'pb.home.root', 30_000)).node) fail('share: the home did not appear');
  intake(dev, [['r_share.png', card(600, 400, GREEN)]]);
  shell(dev, ['am', 'force-stop', PKG]);
  share(dev, ['r_share.png']); // am start adds NEW_TASK: a new task whose root is the SEND
  if (!(await waitFor(dev, 'pb.editor.root', 30_000)).node) fail('share: the editor did not open');
  await sleep(1200);
  await tap(dev, 'pb.editor.tool.geometry');
  await tap(dev, 'pb.geometry.rotateRight');
  await killAndRelaunch(dev);
  const early = await waitFor(dev, 'pb.home.root', 2500);
  if (early.node) fail('share: the launcher tap showed the home, not the shared picture\'s editor (A-4)');
  if (!(await waitFor(dev, 'pb.editor.root', 30_000)).node) fail('share: after the launcher tap the editor is not shown');
  say('share: after the launcher tap the editor came back');
  await sleep(1500);
  // The first Back closes the open tool (the editor's own), the next asks the guard; Discard ends the flow.
  let home = false;
  for (let i = 0; i < 3 && !home; i++) {
    shell(dev, ['input', 'keyevent', '4']);
    await sleep(1200);
    const g = await waitFor(dev, 'pb.guard.discard', 2500);
    if (g.node) await tap(dev, 'pb.guard.discard');
    home = !!(await waitFor(dev, 'pb.home.root', 3000)).node;
  }
  if (!home) fail('share: Back from the editor did not lead to the home');
  say('share: Back (the tool closed, then the guard) led to the home');
  shell(dev, ['input', 'keyevent', '4']);
  await sleep(800);
}

const RED = [220, 40, 40], BLUE = [40, 80, 220], GREEN = [40, 170, 70];
const { dev, release } = await claimRole(args.on, args.task);
let code = 0;
try {
  install(dev, apk);
  say('debug app installed');

  await pass(dev, 'editor', {
    cards: [['r_editor.png', card(600, 400, RED)]],
    screenRoot: 'pb.editor.root',
    undoId: 'pb.editor.undo',
    redoId: 'pb.editor.redo',
    viewportId: 'pb.editor.viewport',
    prepare: async () => {
      await tap(dev, 'pb.editor.tool.geometry');
      await sleep(800);
    },
    edit: async () => {
      await tap(dev, 'pb.geometry.rotateRight');
      await tap(dev, 'pb.geometry.preset.1x1');
      await tap(dev, 'pb.geometry.rotateRight');
      say('editor: a quarter turn, the 1:1 preset and another quarter turn, then one undo');
    },
  });

  await pass(dev, 'join', {
    cards: [['r_a.png', card(600, 400, BLUE)], ['r_b.png', card(600, 400, RED)], ['r_c.png', card(600, 400, GREEN)]],
    screenRoot: 'join.viewport',
    undoId: 'join.undo',
    redoId: 'join.redo',
    viewportId: 'join.viewport',
    edit: async (xml) => {
      // A trim: the handle left of the first seam of the 1x3 row, dragged towards the first picture's middle.
      const [l, t, r, b] = viewport(xml, 'join.viewport');
      const img = grab(dev, 'join-start');
      const y = Math.round((t + b) / 2);
      let left = -1, right = -1;
      for (let x = l; x < r; x++) {
        const o = (y * img.width + x) * img.channels;
        const grey = Math.abs(img.data[o] - 228) < 8 && Math.abs(img.data[o + 1] - 228) < 8 && Math.abs(img.data[o + 2] - 228) < 8;
        if (!grey) { if (left < 0) left = x; right = x; }
      }
      if (left < 0) fail('join: no picture found in the viewport');
      const seam = left + (right - left) / 3;
      const hx = Math.round(seam - (right - left) * 0.035);
      shell(dev, ['input', 'swipe', String(hx), String(y), String(Math.round(hx - (right - left) * 0.08)), String(y), '700']);
      await sleep(1200);
      // Since v1.2 (JN-9) the drag leaves the cut pending: the checkmark commits it as one step.
      if (!(await waitFor(dev, 'join.cut.apply', 5000)).node) fail('join: the seam drag left no cut to apply (no checkmark on the screen)');
      await tap(dev, 'join.cut.apply');
      await sleep(1200);
      await tap(dev, 'join.layout.3x1');
      await sleep(1000);
      await tap(dev, 'join.layout.1x3');
      say('join: a seam trim, the column layout and the row layout, then one undo');
      const x2 = (await waitFor(dev, 'join.undo')).xml;
      if (!byId(x2, 'join.undo')?.enabled) fail('join: the edits made no commit');
    },
  });
  say('both passes restored the screen, the history and the picture');
  await launcherAfterShare(dev);
} catch (e) {
  console.log(`restore: FAIL ${e.message}`);
  code = 1;
} finally {
  release();
}
console.log('QUALIFY restore: the debug build only (its intake extra); a gesture in progress, zoom and typed text are not restored, by design (PL-4)');
process.exit(code);
