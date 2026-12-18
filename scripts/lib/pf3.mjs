// pf3 1.0: judging the PF3 lines the phone suite prints (architecture.md §5, plans/T00-foundation.md M8).
// A line: PF3 case=<n> photo=<name> size=<W>x<H> frames=<n> refreshHz=<f> median=<ms> p95=<ms> max=<ms> settle=<ms>
// Pass: median <= one display frame (1000 / refreshHz), p95 <= two frames, max <= 50 ms, settle < 250 ms.

export const PF3_FIELDS = ['case', 'photo', 'size', 'frames', 'refreshHz', 'median', 'p95', 'max', 'settle'];
export const MAX_FRAME_MS = 50;
export const SETTLE_MS = 250;

export function parsePf3(line) {
  if (!/^PF3 /.test(line)) return null;
  const f = {};
  for (const m of line.slice(4).matchAll(/(\w+)=(\S+)/g)) f[m[1]] = m[2];
  return f;
}

const r1 = (x) => Math.round(x * 10) / 10;

/** { case, ok, text } for one PF3 line; text is "PF3 <case> PASS|FAIL (...)". */
export function judgePf3(line) {
  const f = parsePf3(line);
  if (!f) return null;
  const missing = PF3_FIELDS.filter((k) => f[k] === undefined);
  const nums = ['frames', 'refreshHz', 'median', 'p95', 'max', 'settle'];
  const bad = nums.filter((k) => f[k] !== undefined && !Number.isFinite(Number(f[k])));
  const name = f.case ?? '?';
  if (missing.length || bad.length) {
    return { case: name, ok: false, text: `PF3 ${name} FAIL (${[...missing.map((k) => `missing ${k}`), ...bad.map((k) => `${k} is not a number`)].join(', ')})` };
  }
  const hz = Number(f.refreshHz);
  const frame = 1000 / hz;
  const median = Number(f.median), p95 = Number(f.p95), max = Number(f.max), settle = Number(f.settle);
  const checks = [
    [median <= frame, `median ${median} ${median <= frame ? '<=' : '>'} ${r1(frame)}`],
    [p95 <= 2 * frame, `p95 ${p95} ${p95 <= 2 * frame ? '<=' : '>'} ${r1(2 * frame)}`],
    [max <= MAX_FRAME_MS, `max ${max} ${max <= MAX_FRAME_MS ? '<=' : '>'} ${MAX_FRAME_MS}`],
    [settle < SETTLE_MS, `settle ${settle} ${settle < SETTLE_MS ? '<' : '>='} ${SETTLE_MS}`],
    [Number(f.frames) > 0, `frames ${f.frames}`],
  ];
  const ok = checks.every(([c]) => c);
  return { case: name, ok, text: `PF3 ${name} ${ok ? 'PASS' : 'FAIL'} (${checks.map(([, t]) => t).join(', ')} ms at ${hz} Hz)` };
}
