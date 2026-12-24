// Helpers of checks/restore.mjs (T10): reading a uiautomator dump and tapping what it names. Node's own modules and
// scripts/lib/drive.mjs only.
import { dumpUi, shell } from '../../scripts/lib/drive.mjs';

export const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

/** Every node of a dump with a resource-id: { id, text, enabled, checked, bounds: [l, t, r, b] }. */
export function nodes(xml) {
  const out = [];
  for (const m of xml.matchAll(/<node\b[^>]*>/g)) {
    const tag = m[0];
    const attr = (k) => new RegExp(`\\b${k}="([^"]*)"`).exec(tag)?.[1];
    const b = /bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"/.exec(tag);
    out.push({ id: attr('resource-id') ?? '', text: attr('text') ?? '', enabled: attr('enabled') === 'true', checked: attr('checked') === 'true', bounds: b ? b.slice(1).map(Number) : null });
  }
  return out;
}

export function byId(xml, id) {
  return nodes(xml).find((n) => n.id === id) ?? null;
}

/** Dumps until a node with id is there (or timeoutMs). Dismisses a "System UI isn't responding" dialog on the way. */
export async function waitFor(dev, id, timeoutMs = 30_000) {
  const until = Date.now() + timeoutMs;
  let last = '';
  while (Date.now() < until) {
    try {
      last = dumpUi(dev);
    } catch {
      await sleep(500);
      continue;
    }
    if (/isn.t responding/.test(last)) {
      const wait = nodes(last).find((n) => /^Wait$/i.test(n.text));
      if (wait?.bounds) tapBounds(dev, wait.bounds);
      await sleep(800);
      continue;
    }
    const n = byId(last, id);
    if (n) return { xml: last, node: n };
    await sleep(600);
  }
  return { xml: last, node: null };
}

/** A tap with a real down and up (a 60 ms swipe in place). */
export function tapAt(dev, x, y) {
  shell(dev, ['input', 'swipe', String(Math.round(x)), String(Math.round(y)), String(Math.round(x)), String(Math.round(y)), '60']);
}

export function tapBounds(dev, [l, t, r, b]) {
  tapAt(dev, (l + r) / 2, (t + b) / 2);
}

/** Finds id (waiting) and taps its centre; throws when it is not there. */
export async function tap(dev, id, timeoutMs = 15_000) {
  const { node } = await waitFor(dev, id, timeoutMs);
  if (!node?.bounds) throw new Error(`nothing tagged ${id} on the screen`);
  tapBounds(dev, node.bounds);
  await sleep(700);
  return node;
}
