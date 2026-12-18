// Helpers of checks/restore.mjs (T10): a small PNG writer for generated test cards and a reader for screenshots.
// Node's own modules only. Not a check: helpers live in checks/lib/ so the runner does not run them.
import { deflateSync, inflateSync } from 'node:zlib';

const CRC = Array.from({ length: 256 }, (_, n) => {
  let c = n;
  for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
  return c >>> 0;
});
function crc32(buf) {
  let c = 0xffffffff;
  for (const b of buf) c = CRC[(c ^ b) & 0xff] ^ (c >>> 8);
  return (c ^ 0xffffffff) >>> 0;
}
function chunk(type, data) {
  const len = Buffer.alloc(4);
  len.writeUInt32BE(data.length);
  const td = Buffer.concat([Buffer.from(type, 'latin1'), data]);
  const c = Buffer.alloc(4);
  c.writeUInt32BE(crc32(td));
  return Buffer.concat([len, td, c]);
}

/** An RGB PNG of w x h where px(x, y) gives [r, g, b]. */
export function encodePng(w, h, px) {
  const stride = w * 3 + 1;
  const raw = Buffer.alloc(stride * h);
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      const [r, g, b] = px(x, y);
      const o = y * stride + 1 + x * 3;
      raw[o] = r; raw[o + 1] = g; raw[o + 2] = b;
    }
  }
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(w, 0);
  ihdr.writeUInt32BE(h, 4);
  ihdr[8] = 8; ihdr[9] = 2;
  return Buffer.concat([Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]), chunk('IHDR', ihdr), chunk('IDAT', deflateSync(raw, { level: 9 })), chunk('IEND', Buffer.alloc(0))]);
}

/** A colour card: the colour with a dark grid every 50 px and a white band on top, so turns and crops show. */
export function card(w, h, [r, g, b]) {
  return encodePng(w, h, (x, y) => (y < 30 ? [250, 250, 250] : x % 50 < 3 || y % 50 < 3 ? [30, 30, 30] : x < w * 0.25 && y > h * 0.7 ? [250, 200, 0] : [r, g, b]));
}

/** Decodes an 8-bit RGB or RGBA, non-interlaced PNG (what screencap writes). Returns { width, height, channels, data }. */
export function decodePng(buf) {
  let p = 8;
  let width = 0, height = 0, colorType = 0, depth = 0, interlace = 0;
  const idat = [];
  while (p < buf.length) {
    const len = buf.readUInt32BE(p);
    const type = buf.toString('latin1', p + 4, p + 8);
    const data = buf.subarray(p + 8, p + 8 + len);
    if (type === 'IHDR') {
      width = data.readUInt32BE(0); height = data.readUInt32BE(4); depth = data[8]; colorType = data[9]; interlace = data[12];
    } else if (type === 'IDAT') idat.push(data);
    else if (type === 'IEND') break;
    p += 12 + len;
  }
  if (depth !== 8 || interlace !== 0 || (colorType !== 2 && colorType !== 6)) throw new Error(`unsupported PNG (depth ${depth}, colour type ${colorType})`);
  const ch = colorType === 6 ? 4 : 3;
  const raw = inflateSync(Buffer.concat(idat));
  const stride = width * ch;
  const out = Buffer.alloc(stride * height);
  for (let y = 0; y < height; y++) {
    const f = raw[y * (stride + 1)];
    const src = raw.subarray(y * (stride + 1) + 1, (y + 1) * (stride + 1));
    const row = out.subarray(y * stride, (y + 1) * stride);
    const prev = y > 0 ? out.subarray((y - 1) * stride, y * stride) : null;
    for (let i = 0; i < stride; i++) {
      const a = i >= ch ? row[i - ch] : 0;
      const b = prev ? prev[i] : 0;
      const c = prev && i >= ch ? prev[i - ch] : 0;
      let v = src[i];
      if (f === 1) v += a;
      else if (f === 2) v += b;
      else if (f === 3) v += (a + b) >> 1;
      else if (f === 4) {
        const pp = a + b - c;
        const pa = Math.abs(pp - a), pb = Math.abs(pp - b), pc = Math.abs(pp - c);
        v += pa <= pb && pa <= pc ? a : pb <= pc ? b : c;
      }
      row[i] = v & 255;
    }
  }
  return { width, height, channels: ch, data: out };
}

/** The mean colour of each cell of an n x n grid over rect [left, top, right, bottom] of a decoded image. */
export function probe(img, [l, t, r, b], n = 6) {
  const cells = [];
  for (let gy = 0; gy < n; gy++) {
    for (let gx = 0; gx < n; gx++) {
      const x0 = Math.floor(l + ((r - l) * gx) / n), x1 = Math.floor(l + ((r - l) * (gx + 1)) / n);
      const y0 = Math.floor(t + ((b - t) * gy) / n), y1 = Math.floor(t + ((b - t) * (gy + 1)) / n);
      let sr = 0, sg = 0, sb = 0, k = 0;
      for (let y = y0; y < y1; y += 2) {
        for (let x = x0; x < x1; x += 2) {
          const o = (y * img.width + x) * img.channels;
          sr += img.data[o]; sg += img.data[o + 1]; sb += img.data[o + 2]; k++;
        }
      }
      cells.push([sr / k, sg / k, sb / k]);
    }
  }
  return cells;
}

/** The largest of the cells' mean absolute differences per channel (0 to 255): a small change in one place shows here. */
export function probeMaxDiff(a, b) {
  let m = 0;
  for (let i = 0; i < a.length; i++) {
    let s = 0;
    for (let c = 0; c < 3; c++) s += Math.abs(a[i][c] - b[i][c]);
    m = Math.max(m, s / 3);
  }
  return m;
}

/** The mean absolute difference per channel between two probes (0 to 255). */
export function probeDiff(a, b) {
  let s = 0;
  for (let i = 0; i < a.length; i++) for (let c = 0; c < 3; c++) s += Math.abs(a[i][c] - b[i][c]);
  return s / (a.length * 3);
}
