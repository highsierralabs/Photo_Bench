---
id: T02-meta
title: Metadata report and lossless stripper
status: done         # draft | ready | in-progress | blocked | done | abandoned
depends_on: [T00]
owns:
  - plans/T02-meta.md
  - core/meta/src/**
reads:
  - architecture.md
  - AGENTS.md
  - core/model/**
  - contracts/**
  - ui/common/**
  - testing/**
  - docs/BRIEF.md
  - plans/T00-foundation.md
  - plans/T04-imaging.md
  - plans/T09-clean.md
updated: 2026-12-18
---

# T02: Metadata report and lossless stripper

## 1. Purpose

The engine of OUT-4 and OUT-5: say in plain kinds what a JPEG, PNG or WebP carries, and write a copy with the metadata gone and the image data byte for byte untouched. Pure Kotlin, proven by unit tests on generated files and read back with parsers it shares no code with.

What a user will get because of it (through T09 and T04): a list such as "location, camera, dates, thumbnail" for each picture before cleaning; cleaned copies whose JPEG scan data, PNG pixel chunks and WebP image chunks are the original's bytes; a copy of a picture stored sideways that still opens the right way up; and, for every file the app saves, edited ones included, no metadata left in it.

## 2. Context and orientation

- Module `core/meta`, Kotlin JVM, no Android plugin, depends only on `core/model` (`architecture.md` §3.2). T00 is done: the module's `build.gradle.kts` exists with JUnit 4 for tests, a 256 MB test heap and `java.awt.headless=true` (T00 §4.1), and `PictureFormat`, `MetaKind`, `CleanBlocker`, `MetaReport`, `StripPolicy`, `StripResult` and the `MetadataStripper` seam exist in `core/model` (`plans/T00-foundation.md` §4.2.8). This task writes only `core/meta/src/main/kotlin/**` and `core/meta/src/test/kotlin/**`. Package `com.highsierralabs.photobench.core.meta`.
- The main source runs on Android API 29. Use the Kotlin standard library, `java.io` and `java.util.zip` (`CRC32`, `Inflater`) only: no `java.nio.file`, no `java.awt`, no `javax.*`, no JDK API newer than API 29. The tests may use the whole JDK, `javax.imageio` included (set `java.awt.headless=true` in each test class that touches it).
- Who calls this: T09 (report and clean, for OUT-5) and, through a seam, T04 (the last step of every export, for OUT-4). `imaging` has no Gradle edge to this module (`architecture.md` D-21): it calls `core/model`'s `MetadataStripper`, file to file, which this module implements as `FileStripper` (M6) and T10 hands to T04's `ImagingFactory`. T04's encodes are files in its export cache, never a whole file in a `ByteArray` (D-27). T09 calls `Meta.report` and `Meta.strip` directly (T00 D-T00-25) on `ByteSource { imaging.openInput(ref) }` (a fresh stream on the session copy each time) and strips into the output stream of `MediaSaver.saveStream`; on a `Failed` result it throws inside `write`, and `MediaSaver` removes the pending row.
- What the prototype found (`AGENTS.md` §3 "Pictures and metadata", `architecture.md` §2.2): Pixel photos are baseline JPEG with one scan; before it come `Exif` APP1, XMP and extended XMP APP1, `JP` APP11 (JUMBF, C2PA), `ICC_PROFILE` APP2, `MPF` APP2, sometimes `urn:iso:std:iso:ts:21496:-1` APP2 and `JFIF` after the APP1s; after the primary EOI comes a gain-map JPEG with its own XMP and sometimes EXIF. Keeping only SOI, JFIF, ICC, Adobe, the tables, the frame, the scan and EOI left every scan identical. **Trap:** `MPF` turned up by chance inside the scan data of two of nine files, so any check for leftovers walks segments and chunks; it never searches bytes. The prototype's walk (`.tmp/meta/probe.mjs`, scratch, may be gone) finds the end of a scan as the first `FF` not followed by `00`, `D0`..`D7` or another `FF`, skipping `FF` fill bytes, and stops the primary image at the first EOI met outside scan data. `Bitmap.compress` writes JFIF and an ICC profile into JPEG, `iCCP` or `sRGB` into PNG, and, if a gain map is still attached, Ultra HDR parts, a platform EXIF and PNG `gmAP`/`gdAT` chunks (§2.2).

### 2.1 Terms

- **Walk:** reading a container's structure (segments or chunks with their offsets and lengths) without decoding pixels.
- **Plan:** the result of a walk for stripping: an ordered list of byte ranges of the input to copy, and small byte blocks to insert (a rewritten JFIF, a rewritten VP8X, a fixed RIFF header, the orientation block), together with the final length.
- **Mode:** `CLEAN` (OUT-5: keep orientation when it is not 1, `architecture.md` D-19) or `EXPORT` (OUT-4 for edited files: never add anything; the editor's output is already upright). They are the contract's `StripPolicy.CLEAN_COPY` and `StripPolicy.EXPORT`.
- **Orientation:** the EXIF tag 0x0112, values 1..8; absent, 0 or above 8 means 1.

### 2.2 Streams, not one buffer (decided)

Inputs can be 15 MB and more (a 50 MP Pixel JPEG is about 25 MB). Everything reads a `ByteSource`, a re-openable source of an `InputStream`, and writes to an `OutputStream`, through one 64 KiB buffer of its own. A strip is **two passes**: pass 1 walks the whole file and builds the plan, checking every length, CRC and terminator, and writes nothing; pass 2 copies the plan's ranges in order (skipping between them) and inserts its blocks. A malformed or truncated file is therefore refused before a single byte is written, and the memory used is the buffer plus one segment at a time (an APP1 of at most 64 KiB, a PNG text chunk capped at 1 MiB when it must be read, a WebP EXIF or XMP chunk capped likewise; larger ones are skipped and classed by their identifier only). Pass 2 checks that it read exactly the planned bytes and fails if the source changed underneath it. Two sequential reads of a 25 MB cache file cost tens of milliseconds; T04's encodes are files too (`FileStripper` opens a `ByteSource.of(file)`). `ByteSource.of(ByteArray)` is for tests and small inputs only.

## 3. Scope

- Owns `core/meta/src/**` (main and test), and this plan.
- Read-only: `core/model/**` and the rest of the tree.
- Not here: decoding pixels; HEIC/HEIF beyond recognising it (T09 offers the JPEG copy; its report kinds for HEIC come from AndroidX ExifInterface in T09, `architecture.md` §2.1); turning the report kinds into words (T09); MediaStore, file names and `_clean` (T04, T09); the device checks of OUT-4 and OUT-5 (T04, T09, T10).

## 4. Interfaces

Consumes from `core/model` (`plans/T00-foundation.md` §4.2.8): `MetaReport(format, kinds, orientation, colourProfile, metadataBytes, cleanable, blocker)` with its computed `kept` (orientation alone when cleanable and orientation is 2..8, D-19), `MetaKind` (with `IPTC` and `OTHER`), `PictureFormat` (`JPEG`, `PNG`, `WEBP`, `HEIF`, `OTHER`, each with its `mimeType`) and its one sniff rule `PictureFormat.sniff(header)`, `CleanBlocker`, `StripPolicy`, `StripResult`, `MetadataStripper`.

Provides, in `com.highsierralabs.photobench.core.meta`:

```kotlin
fun interface ByteSource { fun open(): InputStream            // a fresh stream at offset 0 on every call
    companion object { fun of(bytes: ByteArray): ByteSource; fun of(file: java.io.File): ByteSource } }

enum class StripMode { CLEAN, EXPORT }

enum class MetaFailure { UNRECOGNISED, NOT_LOSSLESS, TRUNCATED, MALFORMED, UNSUPPORTED_FEATURE, SOURCE_CHANGED, IO }
sealed interface MetaResult<out T> {
    data class Ok<T>(val value: T) : MetaResult<T>
    data class Failed(val failure: MetaFailure, val detail: String) : MetaResult<Nothing>
}   // detail names an offset, a marker or a chunk type, never a metadata value

data class StripSummary(val format: PictureFormat, val bytesIn: Long, val bytesOut: Long,
                        val removed: Set<MetaKind>, val orientationKept: Int?)   // null unless CLEAN kept 2..8

object Meta {
    fun sniff(source: ByteSource): MetaResult<PictureFormat>          // Ok(PictureFormat.sniff(first 32 bytes)); IO on a read failure
    fun report(source: ByteSource): MetaResult<MetaReport>            // HEIF -> Ok with cleanable = false, blocker NOT_LOSSLESS; OTHER -> Failed(UNRECOGNISED)
    fun orientation(source: ByteSource): MetaResult<Int>              // 1..8, 1 when absent
    fun strip(source: ByteSource, out: OutputStream, mode: StripMode): MetaResult<StripSummary>
}

/** The contract's seam (core/model MetadataStripper), file to file, for T04's export; T10 passes it to ImagingFactory.create.
 *  strip(input, output, policy) = Meta.strip(ByteSource.of(input), a buffered stream on output, EXPORT or CLEAN for EXPORT or CLEAN_COPY).
 *  Ok -> StripResult.Stripped(format, removed, orientationKept, bytesOut). Failed -> output deleted, then StripResult.Refused(blocker,
 *  detail) with UNRECOGNISED and NOT_LOSSLESS -> NOT_LOSSLESS, TRUNCATED -> TRUNCATED, MALFORMED -> MALFORMED, UNSUPPORTED_FEATURE ->
 *  UNSUPPORTED_FEATURE, SOURCE_CHANGED and IO -> MALFORMED with a detail that says which ("source changed", "io: <exception class>").
 *  Never throws but OutOfMemoryError; worker thread. */
object FileStripper : MetadataStripper
```

Guarantees T04 and T09 may rely on:

- No exception escapes a public function except `OutOfMemoryError` and `CancellationException`: `IOException` becomes `IO`, any other `RuntimeException` inside a walk becomes `MALFORMED`.
- `strip` writes nothing to `out` when it returns `Failed` for any reason other than `IO` or `SOURCE_CHANGED` during pass 2; on those two the caller discards what was written (`FileStripper` deletes its output file; T09 throws inside `saveStream`'s `write`, which removes the pending row).
- In `EXPORT` mode `bytesOut <= bytesIn` (the contract's KDoc: "never writes more bytes than it reads under EXPORT"). So T04's size search (D-06) may measure the stripped bytes and stay under the target; T04 must measure after stripping, since those are the bytes saved.
- The kept image data is the input's bytes: JPEG `SOS` segments with their scan data, PNG `IDAT`/`fdAT` chunks, WebP `VP8 `/`VP8L`/`ALPH`/`ANMF` payloads are copied unchanged.
- Thread-safe: no shared mutable state; each call has its own buffer.

## 5. Plan of work

**M1. The JPEG walk and stripper, with an independent walker to check it.** Goal: OUT-5's core on JPEG, the riskiest part. Work:
- Walk from SOI: skip `FF` fill bytes before a marker; a marker without a length is SOI, EOI, RSTn or TEM; every other marker has a big-endian length of at least 2. After `SOS` the scan data runs to the first `FF` that is followed by neither `00`, `D0`..`D7` nor `FF` (a run of `FF` is fill before the next marker). The primary image ends at the first EOI met outside scan data (in a progressive file after the last scan). Read APPn identifiers as the ASCII bytes before the first NUL (at most 40).
- Keep: SOI; APP0 `JFIF` (rewritten to 16 bytes with thumbnail width and height 0 and no thumbnail bytes when its own thumbnail fields are non-zero; JFIF can carry an uncompressed thumbnail and OUT-4 forbids thumbnails); every APP2 `ICC_PROFILE` in order; APP14 `Adobe`; DQT, SOF0/1/2/3/9/10/11, DHT, DAC, DRI, DNL, every SOS with its scan data, and the tables between progressive scans; EOI. Drop: every other APPn (APP0 `JFXX` and other APP0s, APP1 `Exif` and XMP and extended XMP, APP2 `MPF`, ISO 21496-1 and others, APP11, APP13, APP3..APP15 except Adobe), COM, and everything after the primary EOI.
- Refuse with `UNSUPPORTED_FEATURE`: hierarchical frames (SOF5/6/7/13/14/15, DHP, EXP), JPEG-LS (`F7`, `F8`), any other marker not listed above; a second frame header. Refuse with `MALFORMED`: no SOF before the first SOS, a length below 2, a marker byte where data must be, a segment running past the end of the file; `TRUNCATED`: the file ends before the primary EOI.
- In the test tree, written from the JPEG standard's marker table and not from the main code (no shared helper, no copy): `TestJpegWalker`, which lists segments with offsets and identifiers and returns the scans' bytes and what follows the primary EOI.
- Fixtures, generated by test code: `javax.imageio` encodes a 64x48 baseline JPEG and a progressive one (`ImageWriteParam.setProgressiveMode(MODE_DEFAULT)`, which puts DHT between scans), from a seeded noise-and-gradient picture. `JpegSplicer` (test code) inserts, after SOI: a JFIF with a 2x2 thumbnail, a JFXX APP0, an `Exif` APP1 (hand-built TIFF, big-endian and little-endian variants: IFD0 with Make, Model, Software, DateTime, Artist, Copyright, ImageDescription, Orientation; an Exif IFD with DateTimeOriginal, UserComment, BodySerialNumber, LensModel, MakerNote; a GPS IFD with latitude and longitude; IFD1 with a JPEG thumbnail), XMP and extended XMP APP1s (with GPS, `hdrgm:` and `MotionPhoto` properties), ICC APP2 (the JDK's sRGB profile from `ICC_Profile.getInstance(CS_sRGB).getData()`, split into two chunks to test ordering), `MPF` APP2, an ISO 21496-1 APP2, an APP11 `JP` box with a `c2pa` label, an APP13 `Photoshop 3.0` with an IPTC resource, a COM, an APP14 `Adobe`; and after the EOI a second ImageIO JPEG with its own Exif and XMP, then 100 bytes of noise. Some fixtures put JFIF after the APP1s, as Pixel files do.
- **The trap, on purpose:** `ScanSignatureFixture` overwrites runs inside a scan's data with the ASCII bytes of `Exif\0\0`, `MPF\0`, `http://ns.adobe.com/xap/1.0/` and `ICC_PROFILE` (none contains `FF`, so the structure stays valid; this fixture is for structure tests only and is not decoded).
Proof: `JpegStripTest` — for every fixture: the stripped file walks cleanly with `TestJpegWalker`; its segment list is exactly SOI, [JFIF], ICC..., [Adobe], tables, frame, scans, EOI; it ends at its EOI with no trailing byte; every scan is byte-identical to the original's; the JFIF thumbnail fields are 0. `JpegImageIoReadBackTest` (decodable fixtures only): `ImageIO.read` of original and copy give identical `getRGB` arrays; the copy's native metadata tree (`javax_imageio_jpeg_image_1.0`) has no `unknown` node with an APP1, APP11 or APP13 tag, no `com`, no `JFXX`, no `app0JFIF` thumbnail, and has `app2ICC` when the original had ICC. `ScanTrapTest`: the trap fixture strips with the signature runs still inside the copy's scan (scan identical), `TestJpegWalker` reports no leftover segment, and a naive byte search of the copy *does* find the signatures, which shows why the check walks.

**M2. Refusal, truncation and fuzz.** Goal: a malformed or cut-off file fails cleanly and never yields a broken copy silently. Work: the `MetaResult` boundary (catching as stated in §4), and the pass-1-before-pass-2 order of §2.2. Proof: `JpegTruncationTest` — every prefix of three small fixtures (baseline, progressive, with trailing gain map; a few thousand prefixes each): `strip` returns `Failed(TRUNCATED or MALFORMED)` for every prefix that ends before the primary EOI, writes zero bytes to `out` on failure, and returns `Ok` with the same output for every prefix that ends after it. `JpegFuzzTest`: 3,000 seeded mutations (byte flips, inserted and deleted bytes, lengths set to 0, 1, 0xFFFF) per fixture: never an exception; every `Ok` output walks cleanly with `TestJpegWalker` and contains no dropped segment type. `JpegRefusalTest`: a hierarchical SOF, an unknown marker, a missing SOF, two SOFs give the stated failures. `SourceChangedTest`: a `ByteSource` whose second stream differs gives `SOURCE_CHANGED`.

**M3. EXIF: the orientation reader, the report's EXIF kinds, the orientation block.** Goal: IN-4's JVM check of orientation, the kinds that come from EXIF, and OUT-5's one exception. Work:
- A TIFF reader over a buffered EXIF block (bounded at 64 KiB for JPEG, 1 MiB for PNG and WebP): both byte orders; IFD0, the Exif IFD (0x8769), the GPS IFD (0x8825), IFD1; offsets and counts checked against the block (counts times sizes in `Long`), each IFD visited at most once, at most 1,000 entries read in all.
- Orientation (0x0112) from IFD0: values 1..8 returned; absent, 0 or above 8 is 1. An `Exif` block whose IFD0 cannot be read (bad header or offset) makes `orientation` return `Failed(MALFORMED)` and `strip` in `CLEAN` mode return the same, because the copy's orientation would otherwise be a guess; in `EXPORT` mode the block is simply dropped. When several `Exif` APP1s exist, the first is read.
- Kinds from tags: LOCATION (a GPS IFD with at least one entry); CAMERA (Make, Model, the Exif IFD's capture settings, BodySerialNumber, LensMake, LensModel, LensSerialNumber, ImageUniqueID, MakerNote); DATES (DateTime, DateTimeOriginal, DateTimeDigitized, OffsetTime*, SubSecTime*); SOFTWARE (Software, ProcessingSoftware); AUTHOR (Artist, Copyright, CameraOwnerName, XPAuthor); COMMENTS (ImageDescription, UserComment, XPComment, XPTitle, XPSubject, XPKeywords); THUMBNAIL (IFD1 with JPEGInterchangeFormat or strips); ORIENTATION (value other than 1); any other IFD0 tag: OTHER. Values are never kept or returned.
- **The orientation block (CLEAN mode, orientation 2..8 only).** A 26-byte big-endian TIFF: `4D 4D 00 2A 00 00 00 08` (header, IFD0 at offset 8), `00 01` (one entry), `01 12 00 03 00 00 00 01 00 0n 00 00` (tag 0x0112, type SHORT, count 1, value `n`, two bytes of padding), `00 00 00 00` (no next IFD). Wrapped per format:
  - JPEG: an APP1 of 36 bytes, `FF E1 00 22 45 78 69 66 00 00` + the TIFF, placed right after the (kept) JFIF APP0, or right after SOI when there is none.
  - PNG: an `eXIf` chunk of 38 bytes, `00 00 00 1A 65 58 49 66` + the TIFF + its CRC-32 over type and data, placed right after IHDR (before PLTE and IDAT). Only when the original's `eXIf` gives orientation 2..8; otherwise none. (A legacy `Raw profile type exif` text chunk is dropped and reported as OTHER, and its orientation is not read: AndroidX ExifInterface reads PNG orientation from `eXIf` only [M], so the app opened such a file upright as stored, and the copy opens the same way.)
  - WebP: an `EXIF` chunk of 34 bytes, `45 58 49 46 1A 00 00 00` + the TIFF (bare TIFF, no `Exif\0\0` prefix, as libwebp writes it [M]), placed after the image data where the WebP container places EXIF, with the VP8X EXIF flag set. A simple (non-VP8X) WebP has no EXIF, so it never needs one.
Proof: `TiffReaderTest` (both byte orders, each tag group, a cyclic IFD pointer, an offset past the end, a count of 0x7FFFFFFF, orientation 0, 1..8 and 9). `OrientationTest`: for each of the eight values, in JPEG (big- and little-endian), PNG `eXIf` and WebP `EXIF` (with and without the `Exif\0\0` prefix on input), `Meta.orientation` returns it. `OrientationBlockTest`: a `CLEAN` strip of orientation 6 gives exactly the bytes above inside the copy (checked by `TestJpegWalker`/`TestPngWalker`/`TestWebpWalker`), a copy whose only EXIF content is that one tag (read back by the test tree's own TIFF lister and, for JPEG, by ImageIO's metadata tree as one `unknown` APP1 of 36 bytes), and `orientationKept = 6`; orientation 1 or absent gives no block; `EXPORT` never adds one; the JPEG copy's ImageIO-decoded pixels equal the original's.

**M4. PNG.** Goal: OUT-4 and OUT-5 for PNG. Work: walk the signature and chunks (length, type, data, CRC); stop at IEND; anything after IEND is dropped and reported as OTHER_EMBEDDED. Keep IHDR, PLTE, IDAT, IEND, tRNS, gAMA, cHRM, sRGB, iCCP, sBIT, pHYs, cICP, mDCv, cLLi, and for animated PNG acTL, fcTL and fdAT (frame data is image data; dropping it would change the picture). Drop every other chunk: tEXt, zTXt, iTXt (XMP as `XML:com.adobe.xmp`), eXIf, tIME, bKGD, hIST, sPLT, oFFs, pCAL, sCAL, sTER, dSIG, `caBX` (C2PA), `gmAP` and `gdAT` (the platform's gain map), and unknown ancillary chunks. An unknown critical chunk (upper-case first letter) is `UNSUPPORTED_FEATURE`. A CRC mismatch on a kept chunk is `MALFORMED`; on a dropped chunk it is ignored. Kinds: text keywords Author, Copyright -> AUTHOR; Creation Time -> DATES; Software -> SOFTWARE; Comment, Description, Title, Disclaimer, Warning -> COMMENTS; `XML:com.adobe.xmp` -> XMP plus the XMP hints of M5; `Raw profile type exif` or `APP1` -> OTHER; eXIf -> the EXIF kinds of M3; tIME -> DATES; caBX -> CONTENT_CREDENTIALS; gmAP, gdAT -> HDR_GAIN_MAP; any other dropped chunk -> OTHER. Compressed iTXt and zTXt are inflated only to look for XMP hints, capped at 1 MiB. `TestPngWalker` in the test tree, written independently. Fixtures: `javax.imageio` PNGs (8-bit RGB, RGBA, palette with tRNS, 16-bit grey), with chunks spliced in by test code: each text kind, an iTXt XMP (plain and compressed), eXIf (orientation 1 and 6), tIME, bKGD, iCCP (the JDK's sRGB profile deflated with `java.util.zip.Deflater`), caBX, gmAP/gdAT, a private ancillary chunk, an unknown critical chunk, bytes after IEND; and a hand-built APNG (acTL plus fcTL and fdAT frames built from the IDAT data). Proof: `PngStripTest` — each fixture's copy walks cleanly, holds exactly the kept chunk types in the original order, every IDAT and fdAT byte-identical, ends at IEND. `PngImageIoReadBackTest`: decoded pixels identical; the copy's `javax_imageio_png_1.0` tree has no tEXt, zTXt, iTXt, tIME or UnknownChunks entry except the expected orientation `eXIf` in the orientation-6 case. `PngTruncationTest` and `PngFuzzTest` as in M2.

**M5. WebP, the XMP hints, and the report for all three formats.** Goal: OUT-4 and OUT-5 for WebP, and a complete `MetaReport`. Work:
- WebP: `RIFF`, a little-endian size, `WEBP`, then chunks (FourCC, little-endian size, payload, one pad byte when the size is odd). A simple file (`VP8 ` or `VP8L` alone) keeps its one chunk. An extended file (`VP8X` first) keeps VP8X with the EXIF (0x08) and XMP (0x04) flag bits cleared [M: bit layout from the WebP container specification, `Rsv:2 I:1 L:1 E:1 X:1 A:1 R:1`], ICCP, ANIM, ANMF (payload untouched), ALPH, `VP8 `, `VP8L`; drops `EXIF`, `XMP `, and every unknown chunk (C2PA in WebP is such a chunk [M]). The RIFF size is recomputed; bytes past the declared RIFF size are dropped and reported as OTHER_EMBEDDED; a file shorter than its declared size is `TRUNCATED`. `TestWebpWalker` in the test tree, written independently.
- WebP fixtures are **hand-built containers in test code** with synthetic image payloads (a `VP8L` payload starting with the signature byte `0x2F` and a 14-bit width and height, followed by seeded bytes; a `VP8 ` payload with a key-frame header and seeded bytes; an `ALPH` payload), not base64 blobs: the stripper never decodes, so the check is that the image chunks come out byte-identical. No JVM decoder for WebP exists here; a decoded round trip of a cleaned WebP is a device check (CCR-2.4, T09).
- XMP hints, read from a buffered XMP packet (at most 64 KiB per JPEG segment; extended XMP segments one at a time): property names containing `GPSLatitude` or `GPSLongitude` -> LOCATION; `DateCreated`, `CreateDate`, `DateTimeOriginal` -> DATES; `creator`, `rights` -> AUTHOR; `CreatorTool` -> SOFTWARE; `hdrgm:` or `GainMap` -> HDR_GAIN_MAP; `MotionPhoto`, `MicroVideo` or `GContainer` items -> OTHER_EMBEDDED; `c2pa` -> CONTENT_CREDENTIALS. These are searches inside a metadata packet that was already found by walking, never inside image data.
- The JPEG report's segment kinds: COM -> COMMENTS; JFIF or JFXX thumbnail -> THUMBNAIL; APP2 `MPF` -> OTHER_EMBEDDED; APP2 ISO 21496-1 -> HDR_GAIN_MAP; APP11 `JP` with a `c2pa` label -> CONTENT_CREDENTIALS, otherwise OTHER; APP13 `Photoshop 3.0` with an IPTC resource (0x0404) -> IPTC, otherwise OTHER; any other dropped APPn -> OTHER; bytes after the primary EOI -> OTHER_EMBEDDED, plus HDR_GAIN_MAP when the MPF, the XMP or the ISO 21496-1 segment points to a gain map. `colourProfile` is true when ICC (or PNG iCCP or sRGB, WebP ICCP) is present; `metadataBytes` is what the strip would remove.
- `sniff`: the contract's one rule, called, not written again: `PictureFormat.sniff` of the first 32 bytes (T00 §4.2.8: JPEG `FF D8 FF`; PNG's eight-byte signature; `RIFF....WEBP`; an `ftyp` box at bytes 4..7 is AVIF first (major brand `avif` or `avis`, or a compatible `avif`/`avis` with no HEIF brand), which is `OTHER`, else HEIF when the major or a compatible brand is one of `heic`, `heix`, `hevc`, `hevx`, `heim`, `heis`, `mif1`, `msf1`; anything else `OTHER`). `report` and `strip` of an `OTHER` file are `Failed(UNRECOGNISED)`.
Proof: `WebpStripTest` (simple lossy, simple lossless, extended with ICCP+EXIF+XMP+unknown, animated with two ANMF frames, odd-sized chunks with pads, trailing bytes): each copy walks cleanly with `TestWebpWalker`, the RIFF size equals file length minus 8, the VP8X flags have EXIF and XMP clear and ICC kept, every kept chunk is byte-identical, no EXIF or XMP chunk is left except the orientation block in the orientation-6 case. `WebpTruncationTest`, `WebpFuzzTest` as in M2. `ReportTest`: for each fixture of M1, M4 and M5 the report's kinds are exactly the expected set (a table in the test), `cleanable` is true, a report never contains any of the fixture's planted values (the fixtures plant marker strings such as `PB-SECRET-GPS` and the test checks that `report(...).toString()` and every `Failed.detail` lack them); HEIF and an unknown file give the stated results.

**M6. Streaming proof and the public surface.** Goal: 15 MB and larger inputs stay cheap, and the API is what T04 (through the seam) and T09 will call. Work: `ByteSource.of(File)` and `of(ByteArray)`; the one-buffer copy; `FileStripper` (§4) over `Meta.strip`; KDoc on every public declaration. `FileStripperTest`: for a fixture of each format under `EXPORT` and `CLEAN_COPY`, the output file equals `Meta.strip`'s bytes and `Stripped` carries the same summary; a truncated input gives `Refused(TRUNCATED, ...)` and no output file left; an `OTHER` input gives `Refused(NOT_LOSSLESS, ...)`; a source that changes between the passes gives `Refused(MALFORMED, "source changed")`. Proof: `StreamingTest` — a synthetic JPEG of 400 MB, produced on the fly by a test `InputStream` (headers, then a repeated 64 KiB block of scan data with stuffed `FF 00` and RSTn markers, then EOI and a 1 MB trailer), stripped into a counting `OutputStream`: `Ok`, output length equals input minus trailer and dropped segments, in under 10 s on this PC, with the module's test heap held to 256 MB (CCR-2.3), so a design that buffered the file would fail. `ExportModeTest`: for 500 seeded fixtures of all three formats, `EXPORT` output length <= input length. Forbidden imports in the main source are covered by the acceptance search of §6.

**M7. Version 1.1 (DC-01): the metadata lister (OUT-8, `architecture.md` §11.1).** Goal: `object MetaLister : MetadataLister` in `com.highsierralabs.photobench.core.meta`, `override fun list(open: () -> InputStream, format: PictureFormat): MetaListing`, exactly T00 M9's signature, following the key, label and group rules in the KDoc of `core/model/.../MetaListing.kt`. Work:
- **Reuse the walks.** `Found` gets an optional `ListingSink`; the JPEG, PNG and WebP walkers of M1, M4 and M5 call it where they already hold a segment or chunk (with no sink they behave byte for byte as before; the COM segment is read instead of skipped only when a sink is present). `MetaLister` runs the same walk (one stream, one 64 KiB buffer plus one segment) and turns the sink into a `MetaListing`. A walk that stops (`MetaException`, any other `RuntimeException`) gives what was listed with `complete = false`; an `IOException` passes out, as the contract says; `CancellationException` passes out. HEIF and OTHER give `MetaListing.empty(format)`; a stream whose sniff disagrees with `format` gives an empty listing with `complete = false`.
- **EXIF** (`ExifLister`, a new bounded TIFF walk, separate from M3's kinds-only `Tiff`): IFD0, Exif IFD, GPS IFD, Interop IFD, IFD1; each IFD visited once, at most `Tiff.MAX_ENTRIES` entries per block, offsets and `count x size` checked in `Long`, at most 64 elements of one value read. A table of known tags gives key (ExifInterface's TAG_ spelling), label, group and formatter; an unknown tag is `0xNNNN` in EXIF_OTHER (LOCATION in the GPS IFD) with its raw value. MakerNote is a MAKER_NOTES block of `count` bytes; IFD1's JPEGInterchangeFormatLength (or the sum of its StripByteCounts) a THUMBNAIL block. GPSLatitude, GPSLongitude (and the Dest pair) fold their Ref in as signed decimal degrees; GPSAltitude folds GPSAltitudeRef in, in metres, with "above sea level" or "below sea level".
- **Formatting:** rationals as plain decimals (at most 6 places, trailing zeros dropped); ExposureTime as `1/n s` when it reduces to one over an integer, else seconds; FNumber `f/2.8`; lengths in mm; bias in EV; enums by name (Orientation, ResolutionUnit, ExposureProgram, MeteringMode, LightSource, Flash bits, ColorSpace, SensingMethod, WhiteBalance, ExposureMode, SceneCaptureType, CustomRendered, GainControl, Contrast, Saturation, Sharpness, SubjectDistanceRange, SensitivityType, YCbCrPositioning, the GPS refs and modes), unknown codes as `Unknown (n)`; versions `0232` -> `2.32`; dates as written; UserComment by its charset code; XP tags UTF-16LE; strings UTF-8 (Latin-1 when not valid UTF-8), NUL runs to a space and trimmed, control characters dropped. Every value cut at 500 characters with ` ... (cut)`; an XMP packet at 20,000 (it is the one long text the viewer shows on purpose), its `<?xpacket ...?>` wrappers and padding removed.
- **JPEG:** APP1 Exif -> EXIF fields; APP1 XMP -> field `XMP`; extended XMP segments' data (after GUID, length, offset) joined into one field `XMP:extended`; APP13 Photoshop 3.0 -> 8BIM resources -> 0x0404 IPTC-IIM datasets as `IPTC:r:d` with their names (record 2 per IIM 4.2; a dataset with an extended length is read; trailing zero padding ends the list quietly), an APP13 without IPTC an UNKNOWN block; COM -> field `COM`; APP11 `JP` segments summed into one CONTENT_CREDENTIALS block (UNKNOWN when no `c2pa` label); APP2 MPF and ISO 21496-1 and the bytes after the primary EOI as GAIN_MAP blocks when a gain-map signal is present (ISO 21496-1 segment, `hdrgm:`/`GainMap` in XMP, or MPF together with trailing data), otherwise UNKNOWN; JFIF with a thumbnail and JFXX as THUMBNAIL blocks; every other APPn but JFIF, ICC_PROFILE and Adobe an UNKNOWN block named by marker. Blocks with the same kind and name are summed.
- **PNG:** tEXt, zTXt (inflated with `java.util.zip`, output capped at 1 MiB as M4 already does), iTXt (compressed or not) -> `PNG:<type>:<keyword>` in COMMENTS; keyword `XML:com.adobe.xmp` -> `XMP`; `Raw profile type exif|iptc|xmp|APP1` decoded from hex (bounded) to EXIF, IPTC or XMP fields, other raw profiles an UNKNOWN block; eXIf -> EXIF; tIME -> `PNG:tIME` (`yyyy-MM-dd HH:mm:ss UTC`); caBX CONTENT_CREDENTIALS; gmAP/gdAT GAIN_MAP; every other dropped ancillary chunk an UNKNOWN block named by its type.
- **WebP:** EXIF (with or without `Exif\0\0`) and `XMP ` chunks, at top level and inside ANMF frames, simple files included; `C2PA` CONTENT_CREDENTIALS; other unknown chunks UNKNOWN blocks.
- **Bounds:** at most 2,000 fields and 200 blocks (beyond: not listed, `complete = false`); every read already bounded by the walks (64 KiB segment, 1 MiB chunk, 1 MiB inflate); IIM and 8BIM walks check every length against their buffer. No `println`, no logging, no value in any exception message or `toString`.
Proof (`ListerTests.kt`): `ViewerListingTest` - for `ViewerFixtures.jpeg` (ImageIO base, with and without a real thumbnail JPEG), `.png` and `.webp`, `missingFrom(listing)` is empty, `complete` is true, the GPS fields read `12.5`, `-140.25` and `1234.5 m above sea level`, ExposureTime `1/250 s`, the IPTC names, every field in its KDoc group, and no planted value in `listing.toString()`. `ListerRobustnessTest` - every prefix of each viewer fixture and 2,000 seeded mutations each: never throws, a prefix ending before the walk's end says `complete = false`; a cyclic IFD, a count of 0x7FFFFFFF, an IFD offset past the end, a zTXt bomb (64 MiB of zeros deflated) and an IPTC dataset longer than its resource finish fast with `complete = false` or a bounded value. `ListerEmptyTest` - an ImageIO JPEG and PNG and a simple WebP with no metadata give an empty listing, complete; HEIF and OTHER give `MetaListing.empty`; an `IOException` from the stream passes out. The 41 earlier tests still pass. One new case seen to fail on a broken copy (the GPS ref sign ignored), then pass.

**M8. Version 1.1 fixes and polish (2026-12-18; the stranger's report, item 1.9; screenshots `shot-104.png`, `shot-105.png`).** Three polish items (P), JVM only. Work:
- **P1, dates for reading.** The lister shows an EXIF date-time (`DateTime`, `DateTimeOriginal`, `DateTimeDigitized`) written `YYYY:MM:DD HH:MM:SS` as `YYYY-MM-DD HH:MM:SS`, followed by ` ` and the offset when the matching OffsetTime field (`OffsetTime`, `OffsetTimeOriginal`, `OffsetTimeDigitized`) reads `+HH:MM` or `-HH:MM`; `GPSDateStamp` `YYYY:MM:DD` as `YYYY-MM-DD`; IPTC dates `CCYYMMDD` as `YYYY-MM-DD` and times `HHMMSS±HHMM` as `HH:MM:SS ±HH:MM`. Only the separators change: the digits are the file's, nothing is converted to another zone or calendar. A value that does not match the pattern exactly (a range check included: month 01-12, day 01-31, hour 00-23, minute 00-59, second 00-60) is shown as written. String building only: no `java.text`, no `DateTimeFormatter`, no locale. The OffsetTime fields stay listed on their own.
- **P2, PNG text keys by meaning.** `PNG:<type>:<keyword>` fields go where a reader looks: `Author`, `Copyright` -> IDENTITY; `Software` -> SOFTWARE; `Creation Time` (and ImageMagick's `date:create`, `date:modify`, `date:timestamp`) -> DATES; `Source` (the device, per the PNG spec) -> CAMERA; `Title`, `Description`, `Comment`, `Disclaimer`, `Warning` and every unknown keyword -> COMMENTS. Keyword match ignores case. Keys unchanged. This departs from the literal text of `MetaGroup`'s KDoc ("COMMENTS: ... PNG tEXt, zTXt and iTXt chunks other than XMP and raw profiles"): a KDoc-only CCR-2.5 below, no signature changes. JPEG and WebP: no keyed text outside EXIF (grouped by tag already), IPTC and XMP (each its own group by the contract); nothing moves there.
- **P3, what T09's summary needs.** `MetaReport.kinds` (core/model, frozen) has one CAMERA kind and one XMP kind. Additive, in core/meta's own API: `enum class KindDetail { CAMERA_MODEL, CAMERA_SETTINGS, CAMERA_SERIAL, MAKER_NOTES, XMP_CONTENT }`, `data class DetailedReport(report: MetaReport, details: Set<KindDetail>)`, and `Meta.detailedReport(source)`, the same walk as `Meta.report` (which now returns its `report` part, unchanged). CAMERA in kinds always comes with at least one camera detail; XMP in kinds without `XMP_CONTENT` means every XMP packet found holds no property (an empty `<rdf:RDF/>`, a bare `rdf:Description`); a packet that cannot be read or scanned counts as content. Never a value.
Proof: `ListerPolishTest` (new, in `ListerTests.kt`): the date forms and their fallbacks; PNG keywords in their groups; `DetailedReportTest` (new): make-and-model only gives CAMERA_MODEL alone, settings give CAMERA_SETTINGS, the stranger's empty packet (rebuilt in the test) gives XMP without XMP_CONTENT, the viewer fixture's packet gives XMP_CONTENT, and for every earlier fixture `report` equals `detailedReport().report` and CAMERA implies a camera detail. `ViewerListingTest`'s pinned `DateTime` value moves to the new form. Each new case seen to fail on the code as it was.

**M9. Version 1.1: redacted bytes (2026-12-18; an investigator's findings on the API 36 emulator, `.tmp/PICK/`).** The app has no ACCESS_MEDIA_LOCATION, so MediaProvider zeroes bytes in what it serves (Photo Picker and a shared MediaStore URI alike; the length is unchanged). Three repairs (R), JVM only:
- **R1, a redacted GPS IFD.** Every GPS value byte arrives zeroed (version, refs, rationals 0/0); the viewer showed "GPS version 0.0.0.0", "Latitude 0/0, 0/0, 0/0", which is false. The EXIF lister recognises a redacted GPS IFD and lists one field in LOCATION in place of all its fields: key `GPSInfoIFDPointer` (the GPS IFD's own tag as ExifInterface spells it, so within `MetaField`'s key rule), label "Location", value `MetaLister.GPS_HIDDEN` = "In the file, but Android hid it from this app". The test for "redacted" (Decision log): the GPS IFD has at least one entry of type RATIONAL or SRATIONAL with a count of at least 1, and every byte of every entry's value is zero (so every rational is 0/0). A real 0° latitude is 0/1: a non-zero denominator, not redacted.
- **R2, a blanked XMP packet.** MediaProvider writes NULs over a whole packet it cannot parse, and over `exif:GPS*` elements otherwise. XML forbids U+0000, so a NUL before the packet's last non-NUL byte was not written by the writer; NULs after it are padding. A packet of NULs only: value `MetaLister.XMP_HIDDEN`. A packet with NUL runs inside its text: value `MetaLister.XMP_PART_HIDDEN` + the text with each run shown as `[hidden by Android]`. Key `XMP` (or `XMP:extended`) unchanged. `MetaLister.isHiddenXmp(value)` tells T09 either case.
- **R3, the detailed report.** `Hints.xmpHasContent` returns true for a blanked packet (all of it or in part): unknown content, `XMP_CONTENT` set, not "empty".
- **R4 (Codex review round 1, item 7), an unfinished inflate.** `Png.inflate` returned what it had when the stream needed more input or hit the 1 MiB cap, and the listing took any result as a good read: a zTXt without its Adler-32 trailer listed complete. It now returns `Inflated(bytes, finished)`, `finished` only at the stream's end with its checksum right; the listing shows what inflated and is incomplete otherwise; the report counts such an XMP packet as unread content. The deflate-bomb case asserts `complete == false`.
- **R5 (item 8), inflate work.** The field cap was checked after each chunk was inflated (10,000 zTXt chunks of 1 MiB: about 9.8 GiB of work). A text chunk met once the cap is reached is not read; and one budget per walk, `Png.INFLATE_BUDGET` = 16 MiB of bytes in plus bytes out across the file (the listing and the report each have one), past which nothing is inflated: the listing is incomplete, an XMP packet unread.
- **R6 (item 9), extended XMP.** Pieces were appended in the order met, GUID, full length and offsets ignored. They are now placed by offset under the first GUID met, in a buffer of at most `EXT_CAP` bytes; a piece of another GUID or full length, or past the full length, is not listed; a gap or a short packet makes the listing incomplete, and the text shown stops at the first gap.
Proof: `RedactedBytesTest` (new, `RedactedTests.kt`): `ViewerFixtures.jpeg` with its GPS value bytes zeroed the way MediaProvider does (a test helper walks the TIFF and zeroes each GPS entry's value, inline or at its offset; the helper checked against the investigator's pulled pair, scratch only) lists one LOCATION field `GPSInfoIFDPointer` and no zero coordinate, and the report still has LOCATION; a GPS IFD with 0/1 values lists coordinates `0°`; a partly zeroed IFD (rationals 0/0 but version intact) is not called redacted; the whole-packet and element-blanked XMP (whole `exif:GPS*` elements zeroed, as observed) are listed as hidden with the remaining text shown and the marks, and the detailed report has `XMP_CONTENT`; trailing NUL padding stays as it was; nothing planted in any toString. `ListerReviewTest` (new, `ReviewTests.kt`): a zTXt without its checksum or cut in half is incomplete; a bomb cut at the cap is incomplete; 10,000 compressed chunks list in under 2 s and incomplete, and the report over 10,000 compressed XMP chunks takes under 2 s with `XMP_CONTENT`; extended pieces in reverse order read as in order; a gap, a short packet, another GUID's piece and a piece past the length are incomplete. Each seen to fail on the code as it is now.

## 6. Validation and acceptance

Commands (each Gradle call preceded, in the same shell call, by `export JAVA_HOME="C:/Program Files/Android/Android Studio/jbr"`):

- `node scripts/check-task.mjs T02` exits 0.
- `./gradlew :core:meta:test --tests "*.JpegStripTest"`, and likewise `JpegImageIoReadBackTest`, `ScanTrapTest`, `JpegTruncationTest`, `JpegFuzzTest`, `JpegRefusalTest`, `SourceChangedTest`, `TiffReaderTest`, `OrientationTest`, `OrientationBlockTest`, `PngStripTest`, `PngImageIoReadBackTest`, `PngTruncationTest`, `PngFuzzTest`, `WebpStripTest`, `WebpTruncationTest`, `WebpFuzzTest`, `ReportTest`, `StreamingTest`, `ExportModeTest`, `FileStripperTest`: each passes. The module's whole suite finishes in under 90 s (a starting value; the gate has ten minutes for everything).
- A search of `core/meta/src/main` for `java.awt`, `javax.`, `java.nio.file` finds nothing; a search of `core/meta/src/test` for imports from the main package inside the `Test*Walker` files finds nothing (the independent walkers share no code with the stripper).
- No test prints or writes a planted metadata value; fixtures are generated in memory and written, if at all, only under the module's build folder.

Device cases: none in this task. The device checks of OUT-4 (every saved file read back with AndroidX ExifInterface and the test tree's walker) and OUT-5 (the clean flow, the share alias, HEIC) belong to T04, T09 and T10 per `architecture.md` §6, and use this module. The picture is read here by decoding original and copy with ImageIO and comparing pixels (JPEG, PNG).

Human checks: none in this task. The orchestrator's phone suite (`scripts/device-suite.mjs --phone`, T09's cases) is where the real Ultra HDR photos are cleaned; nothing in this task opens them.

## 7. Idempotence and recovery

Pure functions and seeded fixtures: re-running gives the same bytes. Nothing is written outside the module's build folder (`.tmp/T02/build` through `check-task`); delete it to start clean. A failing fuzz or truncation case prints its seed, fixture name and offset (never bytes of metadata) so it can be pinned as a named case.

## 8. Progress

- [x] M1 The JPEG walk and stripper, with an independent walker to check it (2026-12-17). `JpegStripTest` (3), `ScanTrapTest` (1), `JpegImageIoReadBackTest` (1) pass in an isolated run (`node .tmp/T02/run.mjs :core:meta:test --tests ...`, a scratch wrapper over `scripts/lib/gradle.mjs runGradle('T02', ...)`). ScanTrap first failed on a test fault (the progressive file's first scan is too short for four signatures); it now uses the longest scan.
- [x] M2 Refusal, truncation and fuzz (2026-12-17). `JpegTruncationTest`, `JpegFuzzTest` (3 x 3,000 mutations), `JpegRefusalTest` (5), `SourceChangedTest` (2) pass. Two test faults fixed on the way: a byte inserted right after SOI made the file unrecognised (the sniff needs FF D8 FF), and the fuzz walker did not allow the orientation APP1 that CLEAN keeps.
- [x] M3 EXIF: the orientation reader, the report's EXIF kinds, the orientation block (2026-12-17). `TiffReaderTest` (3), `OrientationTest` (3), `OrientationBlockTest` (3) pass on the first run.
- [x] M4 PNG (2026-12-17). `PngStripTest` (2), `PngImageIoReadBackTest` (1), `PngTruncationTest` (1), `PngFuzzTest` (3 x 3,000) pass on the first run.
- [x] M5 WebP, the XMP hints, and the report for all three formats (2026-12-17). `WebpStripTest` (2), `WebpTruncationTest` (1), `WebpFuzzTest` (3 x 3,000), `ReportTest` (3, 24 fixtures in the table) pass on the first run.
- [x] M6 Streaming proof and the public surface (2026-12-17). `StreamingTest`: "StreamingTest: 400 MB in 0.30 s, max heap 256 MB" (6,100 blocks of 64 KiB scan data with stuffed FF 00 and RSTn, plus headers, EOI and a 1 MiB trailer; output length exactly input minus trailer minus the two APP1s). `ExportModeTest` (500 seeded fixtures), `FileStripperTest` (2) pass.
- [x] Acceptance (2026-12-17): `node scripts/check-task.mjs T02` -> "core/meta: JVM 39/39 passed", "CHECK PASS T02", 10 s; the 21 named classes all ran (JUnit XML: 0 failures, 0 errors; slowest JpegFuzzTest 1.0 s; whole suite about 5 s of test time). Search of `core/meta/src/main` for `java.awt`, `javax.`, `java.nio.file`: no match. Search of `core/meta/src/test/.../testkit` (the `Test*Walker`s, `TestTiff`, `Samples`) for imports from the main package: no match. The gate's API lint (`scripts/lib/lint-core.mjs runLintCore`, run under `.tmp/T02/`, NewApi at minSdk 29 over every `core/*/src/main`) -> code 0, no errors, 42 s.
- [x] The checks were seen to bite (2026-12-17), two faults planted in main and then undone: keeping COM segments made `JpegStripTest` ("segments expected ...") and `JpegFuzzTest` ("a dropped segment type is left") fail; reading the whole input into memory in pass 1 made `StreamingTest` fail with `OutOfMemoryError: Java heap space`. `ReportTest` stayed green on the COM fault (report and strip agree with each other by construction; the strip tests are the ones that catch it). A search for the plant marker afterwards found nothing.

Failed repairs: none (the three first-run failures were faults in tests, each fixed once; see M1 and M2).

### Repairs after review round 1 (2026-12-18)

- [x] **R1: WebP frames were copied whole (OUT-4, OUT-5).** Test: `WebpFrameSubChunkTest` in `WebpTests.kt`, a two-frame
  WebP built in the test (VP8X, ANIM, frame 1 = header + VP8L + a private `ICMT` note, frame 2 = header + ALPH + VP8),
  stripped in both modes: the note's bytes are not in the copy, the copy walks, RIFF size right, frame sub-chunks are
  VP8L, ALPH, VP8 with payloads and both frame headers identical, frame 2 identical whole, `Robustness.cleanWalk` passes,
  `removed` holds OTHER, and the report names OTHER with `metadataBytes` = the ICMT chunk (30 bytes); plus
  `subChunkPastTheFrameIsMalformed` (the ICMT's size raised past its frame: MALFORMED). `TestWebpWalker` now parses each
  ANMF (16-byte header, then sub-chunks; `frameChunks`, `ALLOWED_IN_FRAME`), and `Robustness.cleanWalk` and
  `WebpStripTest.everyFixture` refuse a frame sub-chunk other than ALPH, VP8 or VP8L.
  - Failing, on the code as it stood: `JVM FAIL ...WebpFrameSubChunkTest#privateSubChunkIsDropped` ("CLEAN: the note is
    not in the copy"), `JVM FAIL ...WebpFrameSubChunkTest#subChunkPastTheFrameIsMalformed` (ClassCastException: the
    malformed frame stripped Ok), and `JVM FAIL ...WebpFuzzTest#mutations` ("animated seed 302 mutation 80: copy walk:
    [frame sub-chunk past the frame at 226]": the old stripper copied a broken frame); "core/meta: JVM 38/41 passed",
    "CHECK FAIL T02".
  - Repair: `Webp.kt`, a new `frame()` walks each kept ANMF: header copied, ALPH/VP8/VP8L copied byte for byte, any
    other sub-chunk classified as an unknown chunk is (C2PA -> CONTENT_CREDENTIALS, everything else OTHER, EXIF or XMP
    in a frame not read), counted in `dropped` and left out; the ANMF size is written anew (an 8-byte Insert), with a
    pad byte when the new size is odd; a frame under 16 bytes or a sub-chunk past the frame's size is MALFORMED.
  - Passing: "core/meta: JVM 41/41 passed", "CHECK PASS T02" (38 s).
  - Files: `core/meta/src/main/kotlin/.../Webp.kt`, `core/meta/src/test/kotlin/.../WebpTests.kt`,
    `core/meta/src/test/kotlin/.../Robustness.kt`, `core/meta/src/test/kotlin/.../testkit/TestWebpWalker.kt`, this plan.
  - Failed repairs to this behaviour: none.

### Version 1.1 (DC-01), M7 (2026-12-18)

- [x] M7 written into §5 before code (2026-12-18).
- [x] MetaLister and its hooks in the walkers (2026-12-18). New: `MetaLister.kt` (the public object), `Listing.kt`
  (`Text`, `ListingSink`, `Iptc`), `ExifLister.kt`. Changed: `Plan.kt` (`Found.sink`), `Jpeg.kt` (one call per APPn, COM
  read instead of skipped when a sink is present, the trailing count), `Png.kt` (calls in `classify`; `inflate` internal),
  `Webp.kt` (calls in `classify`, which now takes the chunk's total size). One compile error on the first run (a Long
  compared with an Int), fixed.
- [x] Acceptance (2026-12-18): `node scripts/check-task.mjs T02` -> "core/meta: JVM 56/56 passed", "CHECK PASS T02" (21 s):
  the 41 earlier tests and 15 new in `ListerTests.kt` (JUnit XML, 0 failures, 0 errors): `ViewerListingTest` (5:
  `everyPlantedValueIsFoundInItsGroup`, `valuesAreFormattedForReading`, `jpegBlocks`, `pngAndWebpBlocksAndProfiles`,
  `theEarlierFixturesListWithoutFault`), `ListerEmptyTest` (4), `ListerRobustnessTest` (6; slowest `mutationsNeverThrow`
  1.1 s for 4 x 2,000 mutations, the 64 MiB deflate bomb 0.38 s with the inflate held to 1 MiB). `missingFrom` is empty
  for `ViewerFixtures.jpeg` (structural and real thumbnail), `.png` and `.webp`, all complete; GPS reads `12.5°`,
  `-140.25°`, `1234.5 m above sea level`; ExposureTime `1/250 s`; FNumber `f/2.8`; no planted string in any `toString`
  or block name. Search of `core/meta/src/main` for `java.awt`, `javax.`, `java.nio.file`, `println`, `Log.`: no match.
  The gate's API lint (`runLintCore('T02')`, NewApi at minSdk 29 over every `core/*/src/main`): code 0, no errors.
- [x] Seen to fail once (2026-12-18): the GPS Ref's sign ignored in `ExifLister.coordinate` (planted, then undone) ->
  `JVM FAIL ...ViewerListingTest#everyPlantedValueIsFoundInItsGroup` ("jpeg: missing ... [field LOCATION GPSLongitude]"),
  `#valuesAreFormattedForReading` and `#pngAndWebpBlocksAndProfiles` ("value of GPSLongitude is not formatted as
  expected"), "core/meta: JVM 53/56 passed", "CHECK FAIL T02". Restored: 56/56, CHECK PASS.

Failed repairs (M7): none.

### Version 1.1 fixes and polish, M8 (2026-12-18)

- Started 09:25 PST (`date`).
- [x] M8 written into §5 before code.
- [x] Tests first (`PolishTests.kt`, `ListerPolishTest`, 6 cases), run on the code as it was: `JVM FAIL ...ListerPolishTest#`
  `exifDatesReadAsDatesWithTheirOffset`, `#theViewerFixturesDatesCarryTheirOffsets`, `#unparsableDatesAreShownAsWritten` (the
  leap-second case), `#iptcDatesAndTimesReadAsDates`, `#pngTextKeysAreGroupedByMeaning`; "core/meta: JVM 57/62 passed",
  "CHECK FAIL T02". (`theFormatDoesNotDependOnTheLocale` passed before and after: it guards, it does not show a change.)
- [x] P1 and P2 written (`Listing.kt`: `Text.exifDateTime/exifDate/exifOffset/iptcDate/iptcTime`, `Png.textGroup` for the
  PNG fields, IPTC date and time datasets; `ExifLister.kt`: DATES fields held until IFD0 and the Exif IFD are read, then
  written in file order with the paired offset; GPSDateStamp; `Png.kt`: `textGroup`, and `textKind` follows it). Then
  `ViewerListingTest#valuesAreFormattedForReading` failed on its pinned `DateTime` (the old look); brought up to date in one
  line. 62/62.
- [x] P3 written (`Api.kt` `KindDetail`, `DetailedReport`; `Meta.detailedReport`, `report` its first part; `Plan.kt`
  `Found.details`, `xmpUnread`, `textKind`, `detailSet`; `Tiff.kt` camera details; `Hints.xmp` takes the `Found` and
  scans the packet, `Hints.xmpHasContent`). `DetailedReportTests.kt`, `DetailedReportTest` (5 cases). 67/67, CHECK PASS.
- [x] Seen to fail on a broken copy (planted, then restored from a backup under `.tmp/T02/bak`): camera tags all classed
  CAMERA_SETTINGS (the old "model and settings" as one) and `xmpHasContent` always true -> `JVM FAIL ...DetailedReportTest#`
  `theDetailedReportIsTheReportForEveryFixture`, `#anEmptyXmpPacketIsXmpWithoutContent`, `#eachCameraDetail`,
  `#makerAndModelAloneAreTheModelNotTheSettings`; "core/meta: JVM 63/67 passed", "CHECK FAIL T02". Restored: 67/67, CHECK PASS.
- [x] The stranger's sample (`holiday_sideways_with_location.jpg`, a generated picture, read in place by a scratch test
  that was deleted after; nothing copied): `detailedReport` kinds HDR_GAIN_MAP, DATES, XMP, CONTENT_CREDENTIALS,
  OTHER_EMBEDDED, COMMENTS, CAMERA, ORIENTATION with details `[CAMERA_MODEL]` only (no settings, no XMP content); the lister
  lists Make, Model, Orientation, DateTime (19 characters, now `YYYY-MM-DD HH:MM:SS`), XMP (the 58-character markup), COM.
- [x] Acceptance (09:39): `node scripts/check-task.mjs T02` -> "core/meta: JVM 67/67 passed", "CHECK PASS T02" (10 s). API lint
  (`runLintCore('T02')`, NewApi at minSdk 29 over every `core/*/src/main`): `{"code":0,"errors":[]}`. Search of
  `core/meta/src/main` for `java.awt`, `javax.`, `java.nio.file`, `println`, `Log.`, `java.text`, `DateTimeFormatter`: no
  match (comments aside).

Failed repairs (M8): none.

### Version 1.1: redacted bytes, M9 (2026-12-18)

- Started 10:03 PST (`date`).
- [x] M9 written into §5 before code; `status: in-progress`.
- [x] Tests first (`RedactedTests.kt`: `Redact`, the zeroing helper; `RedactedBytesTest`, 7 cases), run on the code as it
  was: `JVM FAIL ...RedactedBytesTest#aRedactedGpsIfdIsOneHiddenLocationField` ("one LOCATION field expected:
  [GPSInfoIFDPointer] but was: [GPSVersionID, GPSLatitude, GPSLongitude, GPSAltitude]"), `#aRedactedGpsIfdInEitherByteOrder`
  (the same, be=false), `#aWhollyBlankedPacketIsHiddenNotEmpty` ("undeclared prefix: value says hidden": it was "(empty)"),
  `#blankedElementsAreMarkedAndTheRestShown` ("starts by saying part is hidden"); "core/meta: JVM 71/75 passed", "CHECK FAIL
  T02". The three guards (`aRealZeroLocationIsStillCoordinates`, `aPartlyZeroedGpsIfdIsNotCalledRedacted`,
  `trailingNulPaddingIsNotBlanking`) passed before and after: they hold the line, they do not show the change.
- [x] `Redact` checked against the investigator's files (a scratch test, `ScratchPickTest`, deleted after; the files are
  generated test pictures in `.tmp/PICK/`, read in place, nothing copied): `Redact.gps(pick_test)` equals the Photo Picker's
  and the share's served bytes byte for byte; `Redact.gps(pick_bound)` the share's; `Redact.xmpAll(pick_empty)` the picker's;
  `Redact.gps(Redact.xmpGpsElements(pick_elem))` the share's. After the fix the same scratch test listed the served files:
  one `GPSInfoIFDPointer` field in LOCATION for each, coordinates for the originals, `XMP_HIDDEN` and `XMP_PART_HIDDEN` for
  the blanked packets, the attribute-form packet not called hidden, `XMP_CONTENT` for both blanked ones. 76/76 with it.
- [x] Repair: `ExifLister.redacted` and the one field (`gps`); `Hints.xmpBlanking`, `xmpHasContent` true for a blanked packet;
  `Text.xmp(max, marked)`, `Text.xmpShown` (main and extended XMP); public `MetaLister.GPS_HIDDEN_KEY`, `GPS_HIDDEN`,
  `XMP_HIDDEN`, `XMP_PART_HIDDEN`, `XMP_HIDDEN_MARK`, `isHiddenXmp`. One test fault on the first run after the fix: the mark
  count included the mark word inside the prefix; the count now reads the text after the prefix.
- [x] Acceptance (10:10): `node scripts/check-task.mjs T02` -> "core/meta: JVM 74/74 passed", "CHECK PASS T02" (8 s). API lint
  (`runLintCore('T02')`): `{"code":0,"errors":[]}`. Search of `core/meta/src/main` for `java.awt`, `javax.`, `java.nio.file`,
  `println`, `Log.`, `java.text`: no match.
- [x] Review round 1, items 7 to 9, added to M9 by the orchestrator (10:11). Tests first (`ReviewTests.kt`,
  `ListerReviewTest`, 5 cases; `ListerRobustnessTest#aDeflateBombIsCut` now asserts `complete == false`), on the code as it
  was: `JVM FAIL ...ListerReviewTest#anUnfinishedInflateIsIncomplete` ("no checksum: incomplete"),
  `#aDeflateBombCutAtTheCapIsIncomplete` ("cut at 1 MiB: incomplete"), `#manyCompressedChunksCostLittle` ("listing 10,000
  compressed chunks took 27182 ms"), `#aGapOrAShortPacketIsIncomplete` ("a missing middle piece: incomplete"),
  `#extendedPiecesAreJoinedByOffset` ("reversed: read in offset order"), `ListerRobustnessTest#aDeflateBombIsCut` ("cut at
  the cap: incomplete"); "core/meta: JVM 73/79 passed", "CHECK FAIL T02".
- [x] Repair: `Png.inflate(d, off, len, budget): Inflated?` (`finished`, the budget charged in plus out), `Png.InflateBudget`,
  `INFLATE_BUDGET`, `Png.xmpInflated` for the report; `Found.inflateBudget`; `ListingSink`: the field cap checked before a
  text chunk is read, its own budget, the extended XMP buffer by GUID and offset (`extGuid`, `extFull`, `extBuf`,
  `extPieces`, `extCovered`, `EXT_CAP`, `MAX_EXT_PIECES`). `manyCompressedChunksCostLittle` now 0.47 s with building its
  10 MB file.
- [x] Acceptance (10:16): `node scripts/check-task.mjs T02` -> "core/meta: JVM 79/79 passed", "CHECK PASS T02" (16 s). API lint:
  `{"code":0,"errors":[]}`. `node scripts/plans-check.mjs`: OK. The same search of `core/meta/src/main`: no match.

Failed repairs (M9): none.

## 9. Surprises and discoveries

- 2026-12-17: **A defect in T00's test fixtures (not fixed here, reported).** `FabricatedMeta.expectedKindsFor(WEBP)` removes `HDR_GAIN_MAP` (`core/model/src/testFixtures/.../FabricatedMeta.kt` line 63), but for a `gainMapMetadata = true` meta `WebpFixtures.container` writes `Payloads.xmpPacket(meta)` (`WebpFixtures.kt` line 28), and that packet carries the `hdrgm:` namespace and `hdrgm:Version` (`Bytes.kt` line 144), which this plan's XMP hints report as `HDR_GAIN_MAP`. So `Meta.report` of `WebpFixtures.container(..., FabricatedMeta.FULL)` says `expectedKindsFor(WEBP) + HDR_GAIN_MAP`. A device case in T04 or T09 that compares a WebP report with `expectedKindsFor(WEBP)` for FULL will see one kind more. Suggested fix (T00's): subtract `HDR_GAIN_MAP` for WebP only when the XMP packet is not written or `gainMapMetadata` is false. This task's table adds the kind and says why (`Samples.webpFixtures`).
- 2026-12-17: Everything else matched: the ImageIO JPEG reader accepted the fixture with a JFIF thumbnail, a JFXX extension, a split ICC profile and an Adobe APP14 (and decodes original and copy to identical pixels); the JDK PNG reader lists the kept orientation `eXIf` as an `UnknownChunk`.
- 2026-12-17: The 400 MB streaming strip takes 0.2 to 0.3 s on this PC (both passes, CRC-32 included): reading a file twice costs nothing that matters next to an encode.
- 2026-12-17 (for T04 and T09): `ContainerWalker.imageDataHash` of an original and its copy are equal for every fixture: the stripper keeps everything from the first SOS to the primary EOI, the tables between progressive scans included, and FF fill bytes before a kept marker. A segment between scans that is dropped (an APPn or COM there, never seen in a real file) would make the hashes differ while the scans stay identical.

- 2026-12-18 (R1, reported, not fixed here): T00's `ContainerWalker` (`core/model/src/testFixtures/.../ContainerWalker.kt`,
  `webp()` near line 334) does not look inside ANMF either: its `findings` cannot see a frame's unknown sub-chunk, and
  `imageDataHash` of an animated WebP hashes no frame bitstream (only top-level VP8 and VP8L). This module's own walker
  now covers frames; a device check that relies on `ContainerWalker` for an animated WebP proves less than it says.

- 2026-12-18 (M8, inferred, not tested): on the device the stranger's viewer showed the empty packet as "XMP packet
  (empty)", but on the JVM the lister shows that same file's packet as its 58-character markup. "(empty)" is what
  `ListingSink.field` writes for an empty value, so the bytes the app read on the device probably held no text there: a
  Photo Picker copy may differ from the file pushed (MediaProvider can redact bytes). Not checked; a device case (T09's or
  T10's) would tell. Either way `xmpHasContent` treats NULs as space, so a zeroed packet is also XMP without content.
  **Settled by M9:** the investigator's pulled copies show MediaProvider blanked that packet whole (58 NULs).

- 2026-12-18 (M9, observed in the investigator's pulled files): MediaProvider zeroes a whole `exif:GPS*` element, its
  start tag, content and end tag, not only its content (93 bytes for the two adjacent elements, one run). Attributes
  (`exif:GPSLatitude="..."`) are left as they were. In the GPS IFD the entries keep tag, type, count and offset; only the
  value bytes go (17 bytes in the investigator's file, the version, both refs and every numerator and denominator). A
  packet with an undeclared `rdf:` prefix is blanked whole. Camera, dates, capture settings and software arrive intact.

## 10. Decision log

- 2026-12-17: Streams and two passes (plan, then copy), not one buffer. Reason: 25 MB inputs, bounded memory, and a malformed file refused before anything is written. Cost: the source is read twice; it is a local cache file or a byte array.
- 2026-12-17: Unknown JPEG markers and unknown critical PNG chunks are refused, not dropped or kept. Reason: dropping a needed table breaks the picture, keeping an unknown block may keep metadata; "never a broken copy silently" wins.
- 2026-12-17: A JFIF APP0 with a thumbnail is kept but rewritten without it (16 bytes). Reason: JFIF signals the colour encoding to decoders; its embedded thumbnail is a thumbnail under OUT-4. The scan is not touched.
- 2026-12-17: Orientation is kept for every value 2..8, not only the sideways ones (5..8). Reason: values 2, 3 and 4 also change how the picture opens; dropping them would make the copy open mirrored or upside down, the harm D-07 exists to prevent. This is the design's reading of OUT-5's exception (`architecture.md` D-19), and `MetaReport.kept` computes the same.
- 2026-12-17 (plan aligned with T00's contracts): the format sniff is `PictureFormat.sniff`, not a rule of this module's own; the seam `imaging` calls is `MetadataStripper` (file to file), implemented here as `FileStripper`, so T10 binds this module's object rather than writing an adapter; `CleanBlocker` has no value for an I/O failure, so `FileStripper` reports one as `MALFORMED` with a detail naming it (T04 turns any `Refused` into a failed export either way).
- 2026-12-17: An unreadable EXIF block makes a `CLEAN` strip fail rather than guess orientation 1. Reason: a guess could produce a copy that opens differently from the original.
- 2026-12-17: Animated PNG frames (acTL, fcTL, fdAT) and animated WebP frames (ANIM, ANMF) are kept. Reason: they are image data; removing them would change the picture, which OUT-5 forbids. Animation is not a feature of the editor; this only keeps a clean copy faithful.
- 2026-12-17: PNG colour signalling chunks cICP, mDCv and cLLi are kept with iCCP, sRGB, gAMA and cHRM. Reason: like ICC they decide how colours display and carry nothing about a person or device. The iCCP profile name is kept as written.
- 2026-12-17: WebP fixtures are hand-built containers with synthetic payloads; no WebP decode in the JVM. Reason: no WebP codec in the JDK and no new library; the stripper's promise for WebP is byte identity of image chunks, which these test exactly. Decoding a cleaned WebP is asked of T09 on the device (CCR-2.4).
- 2026-12-17: The orientation block is big-endian, one IFD0 entry, 26 bytes of TIFF; WebP's has no `Exif\0\0` prefix. Reason: the smallest valid EXIF; libwebp's own form for WebP [M]. The reader accepts both forms on input.
- 2026-12-17: Starting values the executor may move with an entry here: the 64 KiB copy buffer, the 1 MiB cap on a text or EXIF chunk read for classification, 1,000 IFD entries, the 400 MB streaming test and its 10 s bound, 3,000 fuzz mutations per fixture, the 90 s suite budget.

- 2026-12-17 (executor): `Meta.report` of a file that cannot be walked to its end (TRUNCATED, MALFORMED, UNSUPPORTED_FEATURE) returns `Ok` with `cleanable = false`, the matching `CleanBlocker` and the kinds seen before the fault, not `Failed`: T09 must be able to say why a picture cannot be cleaned, and `MetaReport.blocker` exists for that. An unreadable EXIF block gives `cleanable = false`, blocker `MALFORMED`. Only an unrecognised file and an I/O failure are `Failed`.
- 2026-12-17 (executor): `Meta.orientation` of HEIF is `Failed(UNRECOGNISED)` (T04 reads HEIF orientation with ExifInterface). A truncated or broken file whose first EXIF block was read before the fault still gives that orientation.
- 2026-12-17 (executor): APP2 `MPF` is reported as HDR_GAIN_MAP when the file also carries a gain-map signal (ISO 21496-1 APP2 or an `hdrgm:`/`GainMap` XMP hint), otherwise as OTHER_EMBEDDED; bytes after the primary EOI are always OTHER_EMBEDDED, plus HDR_GAIN_MAP when MPF or a gain-map signal is present. Reason: `FabricatedMeta.expectedKinds` counts MPF + ISO 21496-1 as HDR_GAIN_MAP alone, and an MPF without a gain map indexes some other embedded image.
- 2026-12-17 (executor): PNG text keywords beyond the plan's list: `Source` -> CAMERA, `Raw profile type iptc` -> IPTC (the form `PngFixtures` writes; `FabricatedMeta` expects IPTC), `Raw profile type xmp` and `XML:com.adobe.xmp` in a zTXt -> XMP. WebP: an unknown chunk named `C2PA` -> CONTENT_CREDENTIALS (the form `WebpFixtures` writes), any other unknown -> OTHER. A stray EXIF or XMP chunk in a simple (non-VP8X) WebP is dropped as OTHER and its orientation is not read: such a file has no place for EXIF, so its copy keeps none.
- 2026-12-17 (executor): JPEG details the plan left open: only the first APP0 JFIF is kept (a later one, or one shorter than 14 bytes, is dropped as OTHER); a JFIF longer than 14 bytes is rewritten to its 16-byte form even with zero thumbnail fields; FF fill bytes belong to the marker after them and are kept or dropped with it; TEM is UNSUPPORTED_FEATURE; a stray RSTn, a stuffed 00 outside scan data, a second SOI and an EOI before any scan are MALFORMED.
- 2026-12-17 (executor): `SOURCE_CHANGED` is detected by a CRC-32 and the length of the region `[0, walkEnd)` (the primary EOI, IEND or the declared RIFF end), computed in pass 1 and again in pass 2. Bytes past that end are never copied, so a change there does not matter and is not reported (`SourceChangedTest` checks both).
- 2026-12-17 (executor): In the truncation tests a prefix shorter than the format's signature (3, 8 or 12 bytes) is `UNRECOGNISED`, which the plan's "TRUNCATED or MALFORMED" did not foresee: the one sniff rule cannot tell a cut signature from another format.
- 2026-12-17 (executor): The independent test readers (`TestJpegWalker`, `TestPngWalker`, `TestWebpWalker`, `TestTiff`) and the fixture builders (`Samples`) live in the test package `...core.meta.testkit`, so any use of main code would need an import, which the acceptance search looks for. `FileStripper` has an `internal fun stripFrom(ByteSource, File, StripPolicy)` so `FileStripperTest` can feed a source that changes between the passes; the public surface is as §4.
- 2026-12-17 (executor): Starting values kept: 64 KiB buffer (plus one 64 KiB segment scratch, so about 192 KiB a call), 1 MiB cap, 1,000 IFD entries, 400 MB stream (0.3 s against the 10 s bound), 3,000 mutations per fixture.

- 2026-12-18 (R1): Inside an ANMF only the 16-byte frame header and ALPH, VP8 and VP8L are kept; the frame's
  sub-chunks are walked like the top level (a missing pad on the last one is tolerated, a sub-chunk past the frame's
  size is MALFORMED). A frame with no image sub-chunk is not refused (as before; the spec requires one, the review did
  not ask for it). The rewritten ANMF gets a pad byte when its new size is odd, except an unchanged frame that had none
  (the RIFF's last chunk), so an EXPORT never grows. The original ANMF pad byte is not copied (a 0 is written).

- 2026-12-18 (M7): The lister rides on the stripper's walks (`Found.sink`) rather than a second set of walkers, so the
  viewer and the cleaner can never disagree about what a file holds. Cost: a walk refusal (an unknown JPEG marker, a bad
  CRC on a kept PNG chunk, a hierarchical frame) ends the listing there, with `complete = false`. With no sink the
  walkers run exactly as before (the 41 earlier tests unchanged).
- 2026-12-18 (M7): `complete = false` also when the walk reached its end but a block inside it could not be read whole (a
  damaged IFD, an IIM dataset past its resource, a bad zTXt stream) or a cap was reached (2,000 fields, 200 blocks): the
  viewer should say "not everything could be read" in all of these.
- 2026-12-18 (M7): Values are cut at 500 characters with " ... (cut)"; an XMP packet at 20,000 (the one long text OUT-8
  asks to show), with its `<?xpacket ...?>` wrappers and padding removed.
- 2026-12-18 (M7): Groups follow `MetaListing`'s KDoc literally: every PNG text chunk but XMP and raw profiles is in
  COMMENTS, also the keywords `Author`, `Software` and `Creation Time` (the report kinds them AUTHOR, SOFTWARE, DATES);
  an unknown GPS tag is in LOCATION (every GPS tag is). EXIF's own IPTC (0x83BB) and XMP (0x02BC) tags are listed in the
  IPTC and XMP groups.
- 2026-12-18 (M7): Blocks beyond the KDoc's examples: a JFIF APP0 with thumbnail fields and a JFXX APP0 are THUMBNAIL
  blocks (OUT-4 counts them as thumbnails); APP2 MPF, ISO 21496-1 and the bytes after the primary EOI are GAIN_MAP when
  a gain-map signal is present (ISO 21496-1, `hdrgm:`/`GainMap` in XMP, or MPF with trailing data), otherwise UNKNOWN
  ("Data after the image"); several APP11 `JP` segments are one CONTENT_CREDENTIALS block (UNKNOWN without a `c2pa`
  label); an APP13 without IPTC is an UNKNOWN block. Block names say what a block is and may name its marker or chunk
  type ("APP3 segment", "PNG chunk prVt"), never content read from it. Same kind and name: summed.
- 2026-12-18 (M7): A simple WebP's stray EXIF or XMP chunk, and one inside an ANMF frame, is listed (the report ignores it
  and the stripper drops it): the viewer shows what the file holds.
- 2026-12-18 (M7): A stream whose sniff is not the `format` passed gives an empty listing with `complete = false` (the
  session copy changed under the caller); HEIF and OTHER are not opened.
- 2026-12-18 (M7): Formatting choices: APEX values (ShutterSpeedValue, ApertureValue, BrightnessValue, MaxApertureValue)
  as plain numbers; ExposureBiasValue signed in EV; GPS degrees with a degree sign; altitude below sea level written
  negative and "below sea level"; PNG tIME as `yyyy-MM-dd HH:mm:ss UTC`; an empty value as "(empty)"; enum codes not known
  as "Unknown (n)". `ImageMagick` raw profiles (`Raw profile type exif|app1|iptc|xmp`) are decoded from hex, at most 1 MiB.

- 2026-12-18 (M8, the date format): the lister writes an EXIF date-time `YYYY:MM:DD HH:MM:SS` as `YYYY-MM-DD HH:MM:SS`,
  plus ` ±HH:MM` from its OffsetTime field (DateTime/OffsetTime, DateTimeOriginal/OffsetTimeOriginal,
  DateTimeDigitized/OffsetTimeDigitized) when that reads exactly `+HH:MM` or `-HH:MM` (hours 00-23, minutes 00-59);
  GPSDateStamp `YYYY:MM:DD` as `YYYY-MM-DD`; IPTC dates (1:70, 2:30, 2:37, 2:47, 2:55, 2:62) `CCYYMMDD` as `YYYY-MM-DD`,
  times (1:80, 2:35, 2:38, 2:60, 2:63) `HHMMSS±HHMM` as `HH:MM:SS ±HH:MM` and `HHMMSS` as `HH:MM:SS`. Ranges checked: month
  01-12, day 01-31, hour 00-23, minute 00-59, second 00-60 (a leap second is valid EXIF). Anything else is shown as written.
  ISO 8601 order with a space, not a `T`: readable and the same in every locale; the digits are ASCII ones from the file,
  built by string concatenation (no `java.text`, no `DateTimeFormatter`, nothing locale-dependent). No zone conversion, and
  SubSecTime is not folded in (it stays its own field). The OffsetTime fields stay listed on their own. Why the offset is
  folded only into its own date: the field says which date it qualifies.
- 2026-12-18 (M8): PNG text keywords by meaning (case ignored): Author, Copyright IDENTITY; Software SOFTWARE; Creation
  Time and ImageMagick's date:create, date:modify, date:timestamp DATES; Source CAMERA (the PNG spec's "device used to
  create the image"); Title, Description, Comment, Disclaimer, Warning and unknown keywords COMMENTS. Labels stay the
  keyword. This supersedes the M7 entry "every PNG text chunk ... is in COMMENTS" and departs from `MetaGroup`'s KDoc text:
  CCR-2.5. The report's kind for a keyword now follows the same function (so `author` and `date:create` are AUTHOR and DATES
  in the report too, where they were OTHER; an unknown keyword stays OTHER). JPEG and WebP: nothing moves (no keyed text
  outside EXIF, IPTC and XMP, which have their own groups).
- 2026-12-18 (M8): The summary's need is met in core/meta's own API, additively, not in `MetaReport` (frozen):
  `KindDetail` and `DetailedReport` in `Api.kt`, `Meta.detailedReport(source): MetaResult<DetailedReport>` (one walk, the
  same `MetaReport` as `Meta.report`, which now unwraps it). CAMERA splits into CAMERA_MODEL (Make, Model, LensMake,
  LensModel, LensSpecification, PNG Source), CAMERA_SETTINGS (the Exif IFD's capture settings), CAMERA_SERIAL
  (BodySerialNumber, LensSerialNumber, ImageUniqueID) and MAKER_NOTES; XMP_CONTENT is set when a packet holds a property or
  could not be read (inflate failure, a chunk over the cap, a raw profile not scanned, an extended XMP segment). The scan is
  byte-wise and bounded, not an XML parser; a packet cut inside a tag counts as content. Details are only reported with
  their kind (`Found.detailSet`).

- 2026-12-18 (M9): **When a GPS IFD is "redacted".** At least one RATIONAL or SRATIONAL entry with a count of at least 1,
  and no non-zero byte in any entry's value (at most 64 KiB looked at). The 0/0 denominators are the tell: a writer's real
  0° N 0° E is 0/1, so it stays coordinates even with the version and refs zero; 0/0 rationals beside a real version are
  not MediaProvider's pattern and are listed as before. A file whose writer really did write every GPS byte zero cannot be
  told apart by its bytes and would be called hidden: such a GPS IFD carries no location anyway.
- 2026-12-18 (M9): **The words.** One LOCATION field, key `GPSInfoIFDPointer` (the pointer tag's ExifInterface name, so the
  key rule of `MetaField` is kept without a CCR), label "Location", value "In the file, but Android hid it from this app"
  ("from this app" rather than "from apps": an app holding ACCESS_MEDIA_LOCATION is shown it). XMP keeps its key; value
  "Hidden by Android: the packet is in the file, but Android replaced all of it with zero bytes before this app could read
  it", or "Partly hidden by Android: each [hidden by Android] below was replaced with zero bytes before this app could read
  it." and a blank line before the text that is left, each NUL run shown as `[hidden by Android]`. All public constants on
  `MetaLister`, with `isHiddenXmp(value)`, so T09 tests for them rather than for wording.
- 2026-12-18 (M9): **When an XMP packet is "blanked".** XML forbids U+0000, so a NUL before the packet's last other byte
  was not written by its writer: PART. NULs and XML whitespace only, with at least one NUL: ALL. NULs after the last other
  byte are padding (NONE), as before. A blanked packet, all or part, is `XMP_CONTENT`: its content is unknown, not empty.
- 2026-12-18 (M9, review items 7 to 9): An unfinished inflate shows what inflated (cut as any value) and marks the listing
  incomplete, rather than dropping it: the viewer still shows what can be read, and says it is not all. The budget, 16 MiB
  of bytes in plus bytes out per walk, is 16 chunks at the 1 MiB cap: far above the text a real PNG carries, and a few
  tens of milliseconds of work at most. The extended XMP's GUID is the first one met, not the one the main packet names in
  `xmpNote:HasExtendedXMP` (that would mean reading the main packet's markup for it); a second GUID marks the listing
  incomplete, so nothing is hidden silently. Only the listing assembles pieces; the report counts any extended XMP as
  content, as before.

## 11. Contract change requests

- **CCR-2.5** [open, KDoc only, T00's] **(`core/model`, `MetaListing.kt`, the `MetaGroup` KDoc):** M8 puts PNG text
  keywords in the group of their meaning. The KDoc's lines should read, additively: IDENTITY "... Artist, Copyright,
  ImageUniqueID; PNG text Author and Copyright"; SOFTWARE "... HostComputer; PNG text Software"; DATES "... PNG tIME; PNG
  text Creation Time (and date:create, date:modify, date:timestamp)"; CAMERA "... LensSpecification; PNG text Source";
  COMMENTS "JPEG COM segments; PNG tEXt, zTXt and iTXt chunks with any other keyword (Title, Description, Comment,
  Disclaimer, Warning, unknown keywords); EXIF UserComment and ImageDescription". No signature changes; `ViewerFixtures`
  plants Comment, Description and Title only, which stay in COMMENTS. Not blocking: the code and its tests are done.

Filed at planning; T00's plan settled the first four (2026-12-17). Each request's fate is at its start. CCR-2.5 (above) is open.

- **CCR-2.1** [folded (T00 §4.2.8); `PictureFormat` also carries its `mimeType` and the one `sniff` rule; `MetaReport.kept` is computed from `cleanable` and `orientation`] **(`core/model`, `MetaReport.kt`):** `enum class PictureFormat { JPEG, PNG, WEBP, HEIF, OTHER }`; `enum class MetaKind { LOCATION, CAMERA, DATES, THUMBNAIL, SOFTWARE, AUTHOR, COMMENTS, XMP, IPTC, CONTENT_CREDENTIALS, HDR_GAIN_MAP, OTHER_EMBEDDED, ORIENTATION, OTHER }` (adds `IPTC`, which OUT-4 names and §4's list lacks, and `OTHER`, so nothing removed goes unreported; maker notes are reported as CAMERA); `enum class CleanBlocker { NOT_LOSSLESS, TRUNCATED, MALFORMED, UNSUPPORTED_FEATURE }`; `data class MetaReport(format: PictureFormat, kinds: Set<MetaKind>, orientation: Int, colourProfile: Boolean, metadataBytes: Long, cleanable: Boolean, blocker: CleanBlocker?)`. No field ever holds a metadata value. Why: T09 words the kinds and must say "the colour profile is kept" and why a file cannot be cleaned.
- **CCR-2.2** [folded as `MediaSaver.saveStream(displayName, mimeType, size: IntSize?, write: suspend (OutputStream) -> Unit): SavedPicture` (T00 §4.4.4): a throw or a cancellation inside `write` removes the row, instead of a `Boolean` result and a `Uri?`. This module does not call `MediaSaver`; T09 does] **(`contracts`, `MediaSaver.kt`):** besides "save encoded bytes", a streaming form `save(displayName, mimeType, write: (OutputStream) -> Boolean): Uri?` that writes into the pending row and deletes the row when `write` returns false or throws. Why: the stripper streams a 25 MB clean straight into MediaStore and must be able to abandon a copy cleanly; "save bytes" alone forces T09 to hold the whole copy in memory.
- **CCR-2.3** [folded (T00 §4.1, M1 item 4)] **(build, `core/meta/build.gradle.kts`, T00's):** the test task gets `maxHeapSize = "256m"` and the system property `java.awt.headless=true`; JUnit 4 on `testImplementation`. Why: `StreamingTest` proves streaming only under a bounded heap; ImageIO in tests must never look for a display.
- **CCR-2.4** [folded (T00 §4.6.3): `Fixtures.webpWithEverything()`, `Fixtures.orientedJpeg`, `orientedPng` (eXIf) and `orientedWebp` (EXIF chunk) for any orientation; T09's and T04's device cases use them] **(`testing`):** device fixtures for T04 and T09 that the JVM cannot make: a WebP made on the device by `Bitmap.compress(WEBP_LOSSLESS)` with EXIF (GPS included), XMP and ICCP chunks spliced in by the generator; and a JPEG, a PNG (with `eXIf`) and a WebP stored sideways with orientation 6. Why: OUT-5's WebP pixel identity and the orientation exception can only be decoded and read with AndroidX ExifInterface on a device; T02's JVM tests cover the bytes.

## 12. Outcomes and retrospective

Done 2026-12-17. `core/meta` main: `Api.kt` (ByteSource, StripMode, MetaFailure, MetaResult, StripSummary), `Meta.kt` (the public object), `FileStripper.kt` (the `MetadataStripper` seam), `Reader.kt` (one buffer, position, CRC), `Plan.kt` (ops, the walk result, pass 2), `Jpeg.kt`, `Png.kt`, `Webp.kt`, `Tiff.kt`, `Hints.kt`. Every public declaration has KDoc. The interface is §4's; the differences are additions in behaviour, logged in §10 (a broken file's report is `Ok` with its blocker; HEIF orientation is `Failed(UNRECOGNISED)`).

Proved on the JVM, by 39 tests in 21 named classes (about 5 s): the kept segment and chunk lists, byte-identical JPEG scans (and `ContainerWalker.imageDataHash`), PNG IDAT/fdAT and WebP image chunks; ImageIO-decoded pixels equal for JPEG and PNG; no dropped kind left by either the test walkers or `ContainerWalker.findings`; every prefix and 27,000 mutations without an escaped exception or a broken copy; the 26-byte orientation block in each format; the report table for 24 fixtures with no planted value in any report or failure detail; streaming at 400 MB under a 256 MB heap; EXPORT never longer than its input over 500 seeded fixtures; the file seam.

Not verified here, and why:
- Real photos: none were read (the brief forbids it). The Pixel structure is reproduced from `AGENTS.md` §3, not observed by this task. T09's phone suite cleans the real Ultra HDR photos.
- WebP decoding: no JVM decoder; byte identity of the image chunks is what is tested. A decoded round trip and ExifInterface's reading of the orientation `EXIF` chunk (bare TIFF, no `Exif\0\0`, from memory) are T09's device checks (CCR-2.4).
- AndroidX ExifInterface's reading of the orientation APP1 and PNG `eXIf`: not on the JVM (no Android); T04 and T09's device cases.
- Behaviour on Android 10 itself: the API lint found no call newer than API 29, which is not a run there; the Android 10 smoke pass (T10) runs strip on it.
- Rare carriers: JPEG APPn or COM between progressive scans, arithmetic-coded (SOF9..11) and lossless (SOF3) files are kept by rule but no fixture of them was decoded (ImageIO writes neither).
- The 10 s streaming bound was measured on this PC only; the phone's speed is T04's.

### Version 1.1 (DC-01), M7: outcomes (2026-12-18)

Done. `MetaLister` implements T00 M9's `MetadataLister` exactly (`object MetaLister`, `list(open, format)`), over the
same walks as the report and the stripper. 15 new JVM cases (56 in all, 21 s for the check) prove every planted value of
`ViewerFixtures` in its group and formatted, for JPEG, PNG and WebP; the blocks with their sizes; empty files empty;
every prefix and 8,000 mutations without a throw; hostile EXIF, IIM, field counts and a deflate bomb bounded; one case
seen to fail on a broken copy. Not verified: real photos (none read here; the phone suite's counts-only run is T09's and
the orchestrator's); Shift_JIS UserComment and big-endian UNICODE UserComment (no fixture); the lister on Android 10
itself (the API lint passes; T10's smoke runs it); T09's binding to `MetaLister` (T09's or T10's). Defects outside my
paths: none found.

### Version 1.1 fixes and polish, M8: outcomes (2026-12-18, 09:25 to 09:41 PST)

Done, all three polish items; nothing left. P1: the viewer's dates read `2001-02-03 04:05:06`, with ` -03:30` when the
paired OffsetTime is valid; IPTC dates and times and GPSDateStamp likewise; anything unparsable as written; no locale in
play (Decision log, the date format). P2: PNG text keywords in the group of their meaning; unknown ones in COMMENTS; the
report's kinds follow the same function; nothing applies to JPEG or WebP; KDoc-only CCR-2.5 open for T00. P3: additive
`Meta.detailedReport` with `KindDetail` (CAMERA_MODEL, CAMERA_SETTINGS, CAMERA_SERIAL, MAKER_NOTES, XMP_CONTENT) for T09's
summary; `Meta.report` unchanged in what it returns. 11 new JVM cases (67 in all); the new cases failed on the code as it
was (P1, P2) or on a broken copy (P3), then passed. Not verified: the look on a device (no emulator in this brief; T09's
viewer and summary are where it shows); why the device viewer showed the stranger's packet as "(empty)" while the JVM shows
its markup (Surprises, M8; inferred, not tested); T09's use of `detailedReport` (theirs).

### Version 1.1: redacted bytes, M9: outcomes (2026-12-18, 10:03 to 10:18 PST)

Done, six repairs. R1: a GPS IFD whose values Android zeroed lists one LOCATION field, `GPSInfoIFDPointer` "In the file,
but Android hid it from this app", and the report keeps LOCATION; a real 0/1 location stays coordinates. R2: a blanked XMP
packet reads "Hidden by Android: ..." whole, or "Partly hidden by Android: ..." with what is left and each zeroed run
marked `[hidden by Android]`; trailing NUL padding is padding. R3: a blanked packet is `XMP_CONTENT`. R4 to R6 (review
round 1, items 7 to 9): an unfinished inflate is incomplete; inflate work stops at the field cap and at a 16 MiB budget per
walk; extended XMP is placed by GUID and offset, a gap or short packet incomplete. 12 new JVM cases (79 in all); every
repair's test failed on the code as it was, then passed; the zeroing helper reproduces the investigator's served bytes
exactly. For T09: `MetaLister.GPS_HIDDEN_KEY` / `GPS_HIDDEN`, `MetaLister.isHiddenXmp(value)`. Not verified: on a device
(no emulator in this brief); a redacted HEIC (T09's ExifInterface path); PNG and WebP files from MediaProvider (the same
lister code, not observed); whether MediaProvider ever leaves a private GPS tag unzeroed (then the IFD is listed as
before, zeros and all).
