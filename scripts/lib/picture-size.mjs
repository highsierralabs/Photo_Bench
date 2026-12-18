// picture-size 1.0: a picture's stored pixel size from its container header only (the phone suite's "name WxH" log
// lines). Reads frame headers; never reads or returns a metadata value. Pure over a Buffer of the file's first bytes.

export function pictureSize(buf) {
  const u16 = (i) => (buf[i] << 8) | buf[i + 1];
  const le16 = (i) => buf[i] | (buf[i + 1] << 8);
  const le24 = (i) => buf[i] | (buf[i + 1] << 8) | (buf[i + 2] << 16);
  if (buf.length >= 4 && buf[0] === 0xff && buf[1] === 0xd8) {
    let i = 2;
    while (i + 4 <= buf.length) {
      if (buf[i] !== 0xff) return null;
      const m = buf[i + 1];
      if (m === 0xff) { i++; continue; }
      if (m === 0xd8 || m === 0x01 || (m >= 0xd0 && m <= 0xd7)) { i += 2; continue; }
      const len = u16(i + 2);
      const isSof = m >= 0xc0 && m <= 0xcf && m !== 0xc4 && m !== 0xc8 && m !== 0xcc;
      if (isSof && i + 9 <= buf.length) return { width: u16(i + 7), height: u16(i + 5) };
      if (m === 0xda || m === 0xd9) return null;
      i += 2 + len;
    }
    return null;
  }
  if (buf.length >= 24 && buf.toString('latin1', 1, 4) === 'PNG' && buf.toString('latin1', 12, 16) === 'IHDR') {
    return { width: buf.readUInt32BE(16), height: buf.readUInt32BE(20) };
  }
  if (buf.length >= 30 && buf.toString('latin1', 0, 4) === 'RIFF' && buf.toString('latin1', 8, 12) === 'WEBP') {
    const fourcc = buf.toString('latin1', 12, 16);
    if (fourcc === 'VP8X') return { width: le24(24) + 1, height: le24(27) + 1 };
    if (fourcc === 'VP8 ') return { width: le16(26) & 0x3fff, height: le16(28) & 0x3fff };
    if (fourcc === 'VP8L') {
      const b = buf.readUInt32LE(21);
      return { width: (b & 0x3fff) + 1, height: ((b >> 14) & 0x3fff) + 1 };
    }
  }
  return null;
}
