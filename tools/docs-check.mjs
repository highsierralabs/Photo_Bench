// docs-check 1.0: the README's and the build page's links, anchors and pictures (plans/T12-release.md §4, M5).
//
// USAGE
//   node tools/docs-check.mjs [--root <dir>]
//
// Reads README.md and docs/BUILD.md under the root (default: the repository). For each:
//   - every relative link and image ([text](target), ![alt](target), [label]: target, <a href>, <img src>) outside code
//     resolves to a file under the root, with the same letter case on disk (GitHub's file names are case-sensitive,
//     this machine's are not), and, when the root is the repository, a file git does not ignore;
//   - every #anchor (in the same file or another Markdown file) names a heading of its target, slugged as GitHub does
//     (lower case, punctuation dropped, spaces to hyphens, -1, -2 for repeats), or an <a id/name> in it;
// and every picture in docs/screenshots/ (png, jpg, jpeg, gif, webp, svg) is referenced by one of the two.
// Web links (http, https, mailto) are not fetched. Each fault is one line "FAIL <file>:<line>: <why>".
// Exit: 0 all resolve; 1 a fault; 2 a document is missing (it says which).
//
// VERSION HISTORY
//   1.0 (2026-12-18, T12 M1/M5) first version.

import { spawnSync } from 'node:child_process';
import { existsSync, readFileSync, readdirSync, statSync } from 'node:fs';
import { dirname, join, relative, resolve, sep } from 'node:path';
import { fileURLToPath } from 'node:url';
import { ROOT } from '../scripts/lib/paths.mjs';

export const DOCS = ['README.md', 'docs/BUILD.md'];
export const PICTURES = 'docs/screenshots';
const PICTURE_EXT = /\.(png|jpe?g|gif|webp|svg)$/i;

// ---------------------------------------------------------------- pure

/** Lines with fenced code blocks blanked and inline code spans removed, so links in code are not read. */
export function stripCode(text) {
  const out = [];
  let fence = null;
  for (const line of text.split(/\r?\n/)) {
    const f = /^\s{0,3}(`{3,}|~{3,})/.exec(line);
    if (fence) {
      if (f && f[1][0] === fence[0] && f[1].length >= fence.length && /^\s*(`+|~+)\s*$/.test(line)) fence = null;
      out.push('');
      continue;
    }
    if (f) { fence = f[1]; out.push(''); continue; }
    out.push(line.replace(/(`+)[\s\S]*?\1/g, ''));
  }
  return out;
}

/** GitHub's heading slug. */
export function slug(heading) {
  return heading
    .replace(/<[^>]+>/g, '')
    .replace(/\[([^\]]*)\]\([^)]*\)/g, '$1')
    .trim()
    .toLowerCase()
    .replace(/[^\p{L}\p{N}\s_-]/gu, '')
    .replace(/\s/g, '-');
}

/** The anchors a Markdown text defines: heading slugs (with -n for repeats) and <a id|name>. */
export function anchorsOf(text) {
  const seen = new Map();
  const out = new Set();
  const lines = stripCode(text);
  const raw = text.split(/\r?\n/);
  for (let i = 0; i < lines.length; i++) {
    let h = /^\s{0,3}#{1,6}\s+(.*?)\s*#*\s*$/.exec(lines[i])?.[1];
    if (h === undefined && i > 0 && lines[i - 1].trim() && /^\s{0,3}(=+|-+)\s*$/.test(lines[i]) && !/^\s*([-*+]|\d+\.)\s/.test(lines[i - 1])) h = lines[i - 1].trim();
    if (h !== undefined) {
      // inline code counts in a heading's text: take it from the raw line
      const rawH = /^\s{0,3}#{1,6}\s+(.*?)\s*#*\s*$/.exec(raw[i])?.[1] ?? h;
      const base = slug(rawH);
      const n = seen.get(base) ?? 0;
      out.add(n ? `${base}-${n}` : base);
      seen.set(base, n + 1);
    }
    for (const m of lines[i].matchAll(/<a\s[^>]*\b(?:id|name)="([^"]+)"/gi)) out.add(m[1]);
  }
  return out;
}

/** The link targets in a Markdown text: [{ line, target, image }]. */
export function linksOf(text) {
  const out = [];
  stripCode(text).forEach((l, i) => {
    const line = i + 1;
    for (const m of l.matchAll(/(!?)\[(?:[^\[\]]|\[[^\]]*\])*\]\(\s*(<[^>]*>|[^)\s]+)(?:\s+(?:"[^"]*"|'[^']*'|\([^)]*\)))?\s*\)/g)) {
      out.push({ line, target: m[2].replace(/^<|>$/g, ''), image: m[1] === '!' });
    }
    const ref = /^\s{0,3}\[[^\]]+\]:\s*(<[^>]*>|\S+)/.exec(l);
    if (ref) out.push({ line, target: ref[1].replace(/^<|>$/g, ''), image: false });
    for (const m of l.matchAll(/<(a|img)\s[^>]*\b(href|src)="([^"]+)"/gi)) out.push({ line, target: m[3], image: m[1].toLowerCase() === 'img' });
  });
  return out;
}

export const isExternal = (t) => /^[a-z][a-z0-9+.-]*:/i.test(t);

// ---------------------------------------------------------------- files

/** Does the path exist with exactly this letter case, segment by segment from root? */
function exactCase(root, rel) {
  let cur = root;
  for (const seg of rel.split('/').filter((s) => s && s !== '.')) {
    if (seg === '..') { cur = dirname(cur); continue; }
    let names;
    try { names = readdirSync(cur); } catch { return false; }
    if (!names.includes(seg)) return false;
    cur = join(cur, seg);
  }
  return true;
}

function gitIgnored(root, files) {
  if (files.length === 0) return new Set();
  const r = spawnSync('git', ['-C', root, 'check-ignore', '--stdin'], { input: files.join('\n'), encoding: 'utf8' });
  return new Set((r.stdout ?? '').split(/\r?\n/).filter(Boolean).map((p) => p.replaceAll('\\', '/')));
}

export function checkDocs(root, { log = console.log } = {}) {
  const missing = DOCS.filter((d) => !existsSync(join(root, d)));
  if (missing.length) {
    for (const d of missing) log(`MISSING: ${d} does not exist yet`);
    return 2;
  }
  const isRepo = resolve(root).toLowerCase() === resolve(ROOT).toLowerCase();
  const faults = [];
  const referenced = new Set();
  const anchorCache = new Map();
  const anchors = (abs) => {
    if (!anchorCache.has(abs)) anchorCache.set(abs, anchorsOf(readFileSync(abs, 'utf8')));
    return anchorCache.get(abs);
  };
  const toCheckIgnore = [];
  let count = 0;
  for (const doc of DOCS) {
    const abs = join(root, doc);
    const text = readFileSync(abs, 'utf8');
    for (const { line, target } of linksOf(text)) {
      if (isExternal(target)) continue;
      count++;
      const where = `${doc}:${line}`;
      const hash = target.indexOf('#');
      let pathPart = hash >= 0 ? target.slice(0, hash) : target;
      const anchor = hash >= 0 ? decodeURIComponent(target.slice(hash + 1)) : null;
      pathPart = pathPart.split('?')[0];
      try { pathPart = decodeURIComponent(pathPart); } catch { /* left as written */ }
      let targetAbs = abs;
      if (pathPart) {
        if (pathPart.startsWith('/')) { faults.push(`FAIL ${where}: "${target}" is absolute; use a relative link`); continue; }
        targetAbs = resolve(dirname(abs), pathPart);
        const rel = relative(root, targetAbs).split(sep).join('/');
        if (rel.startsWith('..')) { faults.push(`FAIL ${where}: "${target}" points outside the tree`); continue; }
        if (!existsSync(targetAbs)) { faults.push(`FAIL ${where}: "${target}" does not exist`); continue; }
        if (!exactCase(root, rel)) { faults.push(`FAIL ${where}: "${target}" differs in letter case from the file on disk`); continue; }
        referenced.add(rel);
        if (isRepo) toCheckIgnore.push({ rel, where, target });
      }
      if (anchor !== null && anchor !== '') {
        if (statSync(targetAbs).isDirectory() || !/\.md$/i.test(targetAbs)) { faults.push(`FAIL ${where}: "${target}" has an anchor but its target is not a Markdown file`); continue; }
        if (!anchors(targetAbs).has(anchor)) faults.push(`FAIL ${where}: "#${anchor}" is not a heading of ${pathPart || doc}`);
      }
    }
  }
  if (isRepo && toCheckIgnore.length) {
    const ignored = gitIgnored(root, toCheckIgnore.map((x) => x.rel));
    for (const x of toCheckIgnore) if (ignored.has(x.rel)) faults.push(`FAIL ${x.where}: "${x.target}" is ignored by git, so it will not be in the repository`);
  }
  const picDir = join(root, PICTURES);
  let pictures = 0;
  if (existsSync(picDir)) {
    const walk = (d) => {
      for (const f of readdirSync(d)) {
        const p = join(d, f);
        if (statSync(p).isDirectory()) walk(p);
        else if (PICTURE_EXT.test(f)) {
          pictures++;
          const rel = relative(root, p).split(sep).join('/');
          if (!referenced.has(rel)) faults.push(`FAIL ${rel}: not referenced by ${DOCS.join(' or ')}`);
        }
      }
    };
    walk(picDir);
  } else log(`note: no ${PICTURES}/ folder`);
  for (const f of faults) log(f);
  log(`docs-check: ${count} relative links in ${DOCS.length} documents, ${pictures} pictures in ${PICTURES}/; ${faults.length ? `${faults.length} faults` : 'all resolve'}`);
  return faults.length ? 1 : 0;
}

export function main(argv) {
  const i = argv.indexOf('--root');
  const root = i >= 0 ? resolve(argv[i + 1] ?? '.') : ROOT;
  if (!existsSync(root)) { console.log('MISSING: the --root folder does not exist'); return 2; }
  return checkDocs(root);
}

const isMain = process.argv[1] && resolve(process.argv[1]).toLowerCase() === fileURLToPath(import.meta.url).toLowerCase();
if (isMain) process.exit(main(process.argv.slice(2)));
