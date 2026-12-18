// Unit tests of the PF3 judge, the header-only picture sizes, and the phone suite's skip and clean-up paths
// (with a fake device: nothing here talks to a real one).
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { judgePf3 } from '../lib/pf3.mjs';
import { pictureSize } from '../lib/picture-size.mjs';
import { describePhoto, phone, photoFolder, photoNames } from '../device-suite.mjs';

const line = (o) => 'PF3 ' + Object.entries(o).map(([k, v]) => `${k}=${v}`).join(' ');
const base = { case: 'crop-drag', photo: 'a.jpg', size: '6144x8160', frames: 240, refreshHz: 120, median: 7.9, p95: 15.1, max: 31, settle: 120 };

test('at 120 Hz: within one frame median, two frames p95, 50 ms max, settle under 250 passes', () => {
  const j = judgePf3(line(base));
  assert.equal(j.ok, true, j.text);
  assert.match(j.text, /^PF3 crop-drag PASS \(median 7.9 <= 8.3, p95 15.1 <= 16.7, max 31 <= 50, settle 120 < 250/);
});

test('at 60 Hz the frame is 16.7 ms', () => {
  assert.equal(judgePf3(line({ ...base, refreshHz: 60, median: 16, p95: 33 })).ok, true);
  assert.equal(judgePf3(line({ ...base, refreshHz: 60, median: 17 })).ok, false);
});

test('p95 just over two frames fails', () => {
  const j = judgePf3(line({ ...base, p95: 16.8 }));
  assert.equal(j.ok, false);
  assert.match(j.text, /p95 16.8 > 16.7/);
});

test('max over 50 and settle at 250 fail', () => {
  assert.equal(judgePf3(line({ ...base, max: 51 })).ok, false);
  assert.equal(judgePf3(line({ ...base, settle: 250 })).ok, false);
});

test('a missing field fails, naming it; other lines are not PF3', () => {
  const { p95, ...rest } = base;
  void p95;
  const j = judgePf3(line(rest));
  assert.equal(j.ok, false);
  assert.match(j.text, /missing p95/);
  assert.equal(judgePf3('PF1 something'), null);
});

test('pictureSize reads JPEG SOF, PNG IHDR and the three WebP headers, nothing else', () => {
  const jpeg = Buffer.from([0xff, 0xd8, 0xff, 0xe1, 0x00, 0x04, 0x45, 0x78, 0xff, 0xc0, 0x00, 0x11, 0x08, 0x1f, 0xe0, 0x18, 0x00, 0x03]);
  assert.deepEqual(pictureSize(jpeg), { width: 0x1800, height: 0x1fe0 }); // 6144 x 8160
  const png = Buffer.alloc(24);
  Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 0, 0, 0, 13]).copy(png);
  png.write('IHDR', 12, 'latin1');
  png.writeUInt32BE(640, 16);
  png.writeUInt32BE(480, 20);
  assert.deepEqual(pictureSize(png), { width: 640, height: 480 });
  const vp8x = Buffer.alloc(30);
  vp8x.write('RIFF', 0, 'latin1'); vp8x.write('WEBP', 8, 'latin1'); vp8x.write('VP8X', 12, 'latin1');
  vp8x.writeUIntLE(1999, 24, 3); vp8x.writeUIntLE(999, 27, 3);
  assert.deepEqual(pictureSize(vp8x), { width: 2000, height: 1000 });
  const vp8l = Buffer.alloc(30);
  vp8l.write('RIFF', 0, 'latin1'); vp8l.write('WEBP', 8, 'latin1'); vp8l.write('VP8L', 12, 'latin1');
  vp8l[20] = 0x2f;
  vp8l.writeUInt32LE((63) | (31 << 14), 21);
  assert.deepEqual(pictureSize(vp8l), { width: 64, height: 32 });
  assert.equal(pictureSize(Buffer.from('GIF89a')), null);
  assert.equal(describePhoto('x.heic', Buffer.from('....ftypheic')), 'x.heic (size not read)');
  assert.equal(describePhoto('p.jpg', jpeg), 'p.jpg 6144x8160');
});

test('the photo folder comes from the environment; only top-level pictures count', () => {
  const dir = mkdtempSync(join(tmpdir(), 'pb-photos-'));
  try {
    writeFileSync(join(dir, 'a.JPG'), 'x');
    writeFileSync(join(dir, 'b.webp'), 'x');
    writeFileSync(join(dir, 'notes.txt'), 'x');
    assert.equal(photoFolder({ PHOTO_BENCH_TEST_PHOTOS: dir }), dir);
    assert.deepEqual(photoNames(dir), ['a.JPG', 'b.webp']);
    assert.deepEqual(photoNames(join(dir, 'missing')), []);
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});

test('--phone with no Pixel 9 Pro XL skips with exit 3 and sends nothing', async () => {
  const logs = [];
  let sent = 0;
  const code = await phone({
    log: (l) => logs.push(l), env: {},
    findPhone: () => { throw new Error('no real-phone device is attached and answering'); },
    shell: () => { sent++; return { code: 0, stdout: '', stderr: '' }; },
    adb: () => { sent++; return { code: 0, stdout: '', stderr: '' }; },
  });
  assert.equal(code, 3);
  assert.deepEqual(logs, ['SKIPPED phone suite: no Pixel 9 Pro XL attached']);
  assert.equal(sent, 0);
});

test('--phone pushes the photos, passes photoDir, judges PF3 and cleans up in finally (fake device)', async () => {
  const dir = mkdtempSync(join(tmpdir(), 'pb-photos-'));
  const lease = mkdtempSync(join(tmpdir(), 'pb-lease-'));
  try {
    writeFileSync(join(dir, 'p.jpg'), Buffer.from([0xff, 0xd8, 0xff, 0xc0, 0x00, 0x11, 0x08, 0x00, 0x20, 0x00, 0x40, 0x03]));
    const logs = [];
    const shellCalls = [];
    const adbCalls = [];
    let removed = false;
    const code = await phone({
      log: (l) => logs.push(l), env: { PHOTO_BENCH_TEST_PHOTOS: dir },
      findPhone: () => ({ serial: 'FAKEPHONE01', role: 'real-phone' }),
      shell: (dev, argv) => {
        shellCalls.push(argv.join(' '));
        if (argv[0] === 'rm' && shellCalls.length > 1) removed = true;
        if (argv[0] === 'ls') return removed ? { code: 1, stdout: '', stderr: 'ls: /data/local/tmp/photobench-photos: No such file or directory' } : { code: 0, stdout: 'p.jpg', stderr: '' };
        return { code: 0, stdout: '', stderr: '' };
      },
      adb: (args) => { adbCalls.push(args.slice(2).join(' ')); return { code: 0, stdout: 'Success', stderr: '' }; },
      build: async () => [{ dir: 'feature/editor', kind: 'library' }],
      run: async (dev, o) => {
        assert.deepEqual(o.args, { photoDir: '/data/local/tmp/photobench-photos' });
        o.log('PF3 case=crop photo=p.jpg size=64x32 frames=100 refreshHz=120 median=9.0 p95=12 max=20 settle=100');
        return { ok: true, cases: [], facts: { package: 'com.highsierralabs.photobench.feature.editor.test' } };
      },
    });
    assert.equal(code, 1, 'the PF3 median of 9.0 ms is over one 120 Hz frame');
    assert.ok(logs.includes('pushed p.jpg 64x32'), logs.join('\n'));
    assert.ok(logs.some((l) => /^PF3 crop FAIL \(median 9 > 8.3/.test(l)), logs.join('\n'));
    assert.ok(logs.includes('photos removed from the phone: yes'), logs.join('\n'));
    assert.ok(adbCalls.some((a) => a === 'uninstall com.highsierralabs.photobench.feature.editor.test'));
    assert.ok(!adbCalls.some((a) => a.startsWith('pull')), 'never a pull');
    assert.ok(!shellCalls.some((s) => s.startsWith('screencap')), 'never a screenshot');
    assert.equal(shellCalls[0], 'rm -rf /data/local/tmp/photobench-photos', 'leftovers removed first');
  } finally {
    rmSync(dir, { recursive: true, force: true });
    rmSync(lease, { recursive: true, force: true });
  }
});
