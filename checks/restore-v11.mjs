// checks/restore-v11.mjs (T10 M9; plans/T10-integration.md): version 1.1's additions across a process death, driven from
// outside as a user's device would do it. ED-9 (3 of 3, with T05's ResetTest and T07's join case) and PL-4's process-death
// check carried to the 1.1 document (ED-8's circles). One flow: the debug app opened from the launcher, three cards given to
// it through its debug-only way in (files/intake/ and the pb.debug.intake extra), the join's column layout (one commit),
// Home, `am kill` (the pid is seen to change), a relaunch from the launcher intent: the join is back, Reset gives the
// starting picture and is then disabled, Undo the column layout again. Since v1.2 (T10 M11, JN-9 and PL-4): a seam swipe
// leaves a cut pending (the X on screen), Home, kill, relaunch: the join as committed, nothing pending. Next; in the editor an outline and a filled circle
// placed by taps, the tool closed; Home, kill, relaunch: the editor with both circles (the picture's probe and the session
// file's circles, one filled and one not), Reset gives the picture as the editor opened it and is then disabled, Undo
// brings the circles back. A separate script from restore.mjs so that each stays under the runner's 5 minutes.
// Run as: node checks/restore-v11.mjs --on <role> --task <id> --build-root <dir>   (exit 0 pass, 1 fail, 3 skipped)
import { mkdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { APP_PACKAGE, appDebugApk, backgroundAndKill, claimRole, install, launchApp, parseCheckArgs, pidOf, screenshot, shell } from '../scripts/lib/drive.mjs';
import { card, decodePng, probe, probeMaxDiff } from './lib/png.mjs';
import { byId, sleep, tap, tapAt, waitFor } from './lib/ui.mjs';

const SAME = 8; // the largest cell difference (of 255, 12 x 12 probe) still called the same picture
const CHANGED = 20; // the least largest cell difference called a change
const PKG = APP_PACKAGE;

let args;
try {
  args = parseCheckArgs(process.argv.slice(2));
} catch (e) {
  console.log(`restore-v11: ${e.message}`);
  process.exit(1);
}
const apk = appDebugApk(args.buildRoot);
if (!apk) {
  console.log('the debug app is not built in the build root');
  process.exit(3);
}
const shots = join('.tmp', args.task, 'restore-v11');
mkdirSync(shots, { recursive: true });

const say = (s) => console.log(`restore-v11: ${s}`);
const fail = (s) => {
  throw new Error(s);
};

function grab(dev, name) {
  const f = join(shots, `${name}.png`);
  screenshot(dev, f);
  return decodePng(readFileSync(f));
}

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
  if (after === before) fail('am kill left the process running (pid unchanged after 5 tries)');
  launchApp(dev);
  await sleep(2500);
  const relaunched = pidOf(dev);
  if (!relaunched || relaunched === before) fail('the relaunch did not start a new process');
  say(`process killed and relaunched from the launcher intent (pid ${before} -> ${after ?? 'none'} -> ${relaunched})`);
}

function bounds(xml, id) {
  const n = byId(xml, id);
  if (!n?.bounds) fail(`no ${id} on the screen`);
  return n.bounds;
}

/** The viewport, inset a little, for probes. */
function inset([l, t, r, b]) {
  return [l + 8, t + 8, r - 8, b - 8];
}

/** The picture's box inside the viewport of a screenshot: the pixels that are not the light backdrop (228 grey). */
function pictureBox(img, [l, t, r, b]) {
  let x0 = r, y0 = b, x1 = -1, y1 = -1;
  for (let y = t; y < b; y += 2) {
    for (let x = l; x < r; x += 2) {
      const o = (y * img.width + x) * img.channels;
      const back = Math.abs(img.data[o] - 228) < 8 && Math.abs(img.data[o + 1] - 228) < 8 && Math.abs(img.data[o + 2] - 228) < 8;
      if (!back) {
        if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y;
      }
    }
  }
  if (x1 < 0) fail('no picture found in the viewport');
  return [x0, y0, x1, y1];
}

const p12 = (img, rect) => probe(img, rect, 12);

async function enabled(dev, id) {
  const w = await waitFor(dev, id, 10_000);
  if (!w.node) fail(`no ${id} on the screen`);
  return w.node.enabled;
}

/** The app's session folders (its own files, through run-as). Older sessions of interrupted runs may lie there for 7 days. */
function sessionIds(dev) {
  return shell(dev, ['run-as', PKG, 'sh', '-c', 'ls no_backup/sessions 2>/dev/null']).stdout.split(/\s+/).filter(Boolean);
}

/** This flow's session file: how many circle entries over the history (the codec writes "radius" then "filled" last). */
function sessionCircles(dev, id) {
  const text = shell(dev, ['run-as', PKG, 'sh', '-c', `cat no_backup/sessions/${id}/state.json`]).stdout;
  return { filled: (text.match(/"type":"circle"[^}]*?"filled":true/g) ?? []).length, outline: (text.match(/"type":"circle"[^}]*?"filled":false/g) ?? []).length };
}

async function backToHome(dev) {
  for (let i = 0; i < 6; i++) {
    shell(dev, ['input', 'keyevent', '4']);
    await sleep(900);
    const g = await waitFor(dev, 'pb.guard.discard', 1500);
    if (g.node) await tap(dev, 'pb.guard.discard');
    if ((await waitFor(dev, 'pb.home.root', 1500)).node) return true;
  }
  return false;
}

const BLUE = [40, 80, 220], RED = [220, 40, 40], GREEN = [40, 170, 70];
const { dev, release } = await claimRole(args.on, args.task);
let code = 0;
try {
  install(dev, apk);
  say('debug app installed');
  shell(dev, ['am', 'force-stop', PKG]);
  launchApp(dev);
  if (!(await waitFor(dev, 'pb.home.root', 30_000)).node) fail('the home did not appear');
  intake(dev, [['v11_a.png', card(600, 400, BLUE)], ['v11_b.png', card(600, 400, RED)], ['v11_c.png', card(600, 400, GREEN)]]);
  const older = sessionIds(dev);
  share(dev, ['v11_a.png', 'v11_b.png', 'v11_c.png']);
  let w = await waitFor(dev, 'join.viewport', 30_000);
  if (!w.node) fail('join: the join screen did not appear after the share');
  await sleep(2000);
  const fresh = sessionIds(dev).filter((s) => !older.includes(s));
  if (fresh.length !== 1) fail(`the share made ${fresh.length} new sessions, not one`);
  const session = fresh[0];

  // ---- the join: one commit, the kill, Reset and Undo after the relaunch.
  w = await waitFor(dev, 'join.viewport');
  let vp = inset(bounds(w.xml, 'join.viewport'));
  const j0 = p12(grab(dev, 'join-start'), vp);
  if (await enabled(dev, 'join.reset')) fail('join: Reset is enabled at the start (nothing to reset)');
  await tap(dev, 'join.layout.3x1');
  await sleep(1500);
  w = await waitFor(dev, 'join.viewport');
  const j1 = p12(grab(dev, 'join-column'), inset(bounds(w.xml, 'join.viewport')));
  if (probeMaxDiff(j0, j1) < CHANGED) fail(`join: the column layout did not change the picture (${probeMaxDiff(j0, j1).toFixed(1)})`);
  say('join: the column layout (one commit); Reset enabled before the kill: ' + (await enabled(dev, 'join.reset')));

  await killAndRelaunch(dev);
  w = await waitFor(dev, 'join.viewport', 30_000);
  if (!w.node) fail('join: after the relaunch the join is not shown (the flow was not restored)');
  await sleep(2500);
  w = await waitFor(dev, 'join.viewport');
  vp = inset(bounds(w.xml, 'join.viewport'));
  const j1b = p12(grab(dev, 'join-relaunched'), vp);
  say(`join: after the relaunch, the picture differs from the one before by ${probeMaxDiff(j1, j1b).toFixed(1)} (same under ${SAME})`);
  if (probeMaxDiff(j1, j1b) > SAME) fail('join: the picture after the relaunch is not the one before the kill');
  if (!(await enabled(dev, 'join.reset'))) fail('join: after the relaunch Reset is disabled (the join as first laid out was lost)');
  await tap(dev, 'join.reset');
  await sleep(1500);
  const jr = p12(grab(dev, 'join-reset'), vp);
  const jrd = probeMaxDiff(j0, jr);
  const jReset = await enabled(dev, 'join.reset');
  say(`join: Reset after the relaunch: difference from the starting picture ${jrd.toFixed(1)}, Reset now ${jReset ? 'enabled' : 'disabled'}`);
  if (jrd > SAME) fail('join: Reset after the relaunch did not give the join as first laid out');
  if (jReset) fail('join: Reset is still enabled after a Reset');
  if (!(await enabled(dev, 'join.undo'))) fail('join: Undo is not available after Reset');
  await tap(dev, 'join.undo');
  await sleep(1500);
  const ju = p12(grab(dev, 'join-undone'), vp);
  say(`join: Undo after Reset: difference from the column layout ${probeMaxDiff(j1, ju).toFixed(1)}`);
  if (probeMaxDiff(j1, ju) > SAME) fail('join: Undo after Reset did not bring the column layout back');

  // ---- (v1.2, JN-9) a pending cut is a gesture in progress: after a process death the join is as committed. A swipe up
  // from the first card's bottom seam handle (6 dp above the seam, at the middle), lifted: the X and the checkmark show.
  w = await waitFor(dev, 'join.viewport');
  const colBox = pictureBox(grab(dev, 'join-column-again'), inset(bounds(w.xml, 'join.viewport')));
  const density = Number((shell(dev, ['wm', 'density']).stdout.match(/(\d+)\s*$/m) ?? [])[1] ?? 420) / 160;
  const seamY = colBox[1] + (colBox[3] - colBox[1]) / 3;
  const hx = Math.round((colBox[0] + colBox[2]) / 2);
  const hy = Math.round(seamY - 6 * density);
  shell(dev, ['input', 'swipe', String(hx), String(hy), String(hx), String(Math.round(hy - 50 * density)), '800']);
  await sleep(1200);
  if (!(await waitFor(dev, 'join.cut.cancel', 5000)).node) fail(`join: the seam swipe at (${hx}, ${hy}) left no pending cut (no X on the screen)`);
  if (await enabled(dev, 'join.next')) fail('join: Next is enabled while a cut is pending');
  grab(dev, 'join-cut-pending');
  say(`join: a cut pending after a seam swipe at (${hx}, ${hy}): the X on the screen, Next disabled`);
  await killAndRelaunch(dev);
  w = await waitFor(dev, 'join.viewport', 30_000);
  if (!w.node) fail('join: after the relaunch with a cut pending the join is not shown');
  await sleep(2500);
  w = await waitFor(dev, 'join.viewport');
  const jp = p12(grab(dev, 'join-cut-relaunched'), inset(bounds(w.xml, 'join.viewport')));
  const pendingLeft = byId(w.xml, 'join.cut.cancel') || byId(w.xml, 'join.cut.apply');
  say(`join: after the relaunch with a cut pending: difference from the join as committed ${probeMaxDiff(ju, jp).toFixed(1)}, cut buttons ${pendingLeft ? 'shown' : 'gone'}`);
  if (pendingLeft) fail('join: after the relaunch a cut is still pending (the X or the checkmark is on the screen)');
  if (probeMaxDiff(ju, jp) > SAME) fail('join: after the relaunch the join is not as committed before the cut');
  if (!(await enabled(dev, 'join.next'))) fail('join: after the relaunch Next is disabled (something is still pending)');

  // ---- the editor on the join: two circles, the kill, Reset and Undo after the relaunch.
  await tap(dev, 'join.next');
  w = await waitFor(dev, 'pb.editor.root', 30_000);
  if (!w.node) fail('editor: Next did not open the editor');
  await sleep(2500);
  w = await waitFor(dev, 'pb.editor.viewport');
  const evp = inset(bounds(w.xml, 'pb.editor.viewport'));
  const e0 = p12(grab(dev, 'editor-start'), evp);
  if (await enabled(dev, 'pb.editor.reset')) fail('editor: Reset is enabled at the start (nothing to reset)');
  await tap(dev, 'pb.editor.tool.markup');
  await tap(dev, 'pb.markup.kind.circle');
  await sleep(1200);
  // The tool's controls change the viewport's size: find the picture with the tool open.
  w = await waitFor(dev, 'pb.editor.viewport');
  const box = pictureBox(grab(dev, 'editor-tool'), inset(bounds(w.xml, 'pb.editor.viewport')));
  const at = (fx, fy) => [box[0] + (box[2] - box[0]) * fx, box[1] + (box[3] - box[1]) * fy];
  await tap(dev, 'pb.markup.colour.0'); // white on the blue card
  await tap(dev, 'pb.markup.fill.outline');
  tapAt(dev, ...at(0.5, 0.2));
  await sleep(1000);
  await tap(dev, 'pb.markup.colour.1'); // black on the green card
  await tap(dev, 'pb.markup.fill.filled');
  tapAt(dev, ...at(0.5, 0.8));
  await sleep(1000);
  shell(dev, ['input', 'keyevent', '4']); // closes the tool; the editor stays
  await sleep(1200);
  if ((await waitFor(dev, 'pb.guard.keep', 1000)).node) fail('editor: Back asked the guard instead of closing the tool');
  w = await waitFor(dev, 'pb.editor.viewport');
  const e1 = p12(grab(dev, 'editor-circles'), evp);
  if (probeMaxDiff(e0, e1) < CHANGED) fail(`editor: the circles did not change the picture (${probeMaxDiff(e0, e1).toFixed(1)})`);
  const s1 = sessionCircles(dev, session);
  say(`editor: two circles placed; the session file holds ${s1.outline} outline and ${s1.filled} filled circle`);
  if (s1.filled < 1 || s1.outline < 1) fail('editor: the session file does not hold both circles before the kill');

  await killAndRelaunch(dev);
  w = await waitFor(dev, 'pb.editor.root', 30_000);
  if (!w.node) fail('editor: after the relaunch the editor is not shown');
  await sleep(2500);
  w = await waitFor(dev, 'pb.editor.viewport');
  const e1b = p12(grab(dev, 'editor-relaunched'), evp);
  say(`editor: after the relaunch, the picture differs from the one before by ${probeMaxDiff(e1, e1b).toFixed(1)}`);
  if (probeMaxDiff(e1, e1b) > SAME) fail('editor: the circles after the relaunch are not the ones before the kill');
  const s2 = sessionCircles(dev, session);
  say(`editor: after the relaunch the session file holds ${s2.outline} outline and ${s2.filled} filled circle`);
  if (s2.filled < 1 || s2.outline < 1) fail('editor: the session file after the relaunch does not hold both circles');
  if (!(await enabled(dev, 'pb.editor.reset'))) fail('editor: after the relaunch Reset is disabled (the picture as first opened was lost)');
  await tap(dev, 'pb.editor.reset');
  await sleep(1500);
  const er = p12(grab(dev, 'editor-reset'), evp);
  const eReset = await enabled(dev, 'pb.editor.reset');
  say(`editor: Reset after the relaunch: difference from the picture as the editor opened it ${probeMaxDiff(e0, er).toFixed(1)}, Reset now ${eReset ? 'enabled' : 'disabled'}`);
  if (probeMaxDiff(e0, er) > SAME) fail('editor: Reset after the relaunch did not give the picture as first opened');
  if (eReset) fail('editor: Reset is still enabled after a Reset');
  await tap(dev, 'pb.editor.undo');
  await sleep(1500);
  const eu = p12(grab(dev, 'editor-undone'), evp);
  say(`editor: Undo after Reset: difference from the picture with the circles ${probeMaxDiff(e1, eu).toFixed(1)}`);
  if (probeMaxDiff(e1, eu) > SAME) fail('editor: Undo after Reset did not bring the circles back');

  if (!(await backToHome(dev))) fail('Back (through the guard) did not lead to the home');
  say('Back through the guard led to the home; the flow ended');
  shell(dev, ['input', 'keyevent', '4']);
  await sleep(600);
} catch (e) {
  console.log(`restore-v11: FAIL ${e.message}`);
  code = 1;
} finally {
  release();
}
console.log('QUALIFY restore-v11: the debug build only (its intake extra); probes of the screen, not pixel equality');
process.exit(code);
