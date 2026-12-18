---
id: T02-meta
title: Metadata report and lossless stripper
status: draft        # draft | ready | in-progress | blocked | done | abandoned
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
updated: 2026-12-17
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

- [ ] M1 The JPEG walk and stripper, with an independent walker to check it
- [ ] M2 Refusal, truncation and fuzz
- [ ] M3 EXIF: the orientation reader, the report's EXIF kinds, the orientation block
- [ ] M4 PNG
- [ ] M5 WebP, the XMP hints, and the report for all three formats
- [ ] M6 Streaming proof and the public surface

Failed repairs: none

## 9. Surprises and discoveries

None yet.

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

## 11. Contract change requests

Filed at planning; T00's plan settled all four (2026-12-17). Each request's fate is at its start. None open.

- **CCR-2.1** [folded (T00 §4.2.8); `PictureFormat` also carries its `mimeType` and the one `sniff` rule; `MetaReport.kept` is computed from `cleanable` and `orientation`] **(`core/model`, `MetaReport.kt`):** `enum class PictureFormat { JPEG, PNG, WEBP, HEIF, OTHER }`; `enum class MetaKind { LOCATION, CAMERA, DATES, THUMBNAIL, SOFTWARE, AUTHOR, COMMENTS, XMP, IPTC, CONTENT_CREDENTIALS, HDR_GAIN_MAP, OTHER_EMBEDDED, ORIENTATION, OTHER }` (adds `IPTC`, which OUT-4 names and §4's list lacks, and `OTHER`, so nothing removed goes unreported; maker notes are reported as CAMERA); `enum class CleanBlocker { NOT_LOSSLESS, TRUNCATED, MALFORMED, UNSUPPORTED_FEATURE }`; `data class MetaReport(format: PictureFormat, kinds: Set<MetaKind>, orientation: Int, colourProfile: Boolean, metadataBytes: Long, cleanable: Boolean, blocker: CleanBlocker?)`. No field ever holds a metadata value. Why: T09 words the kinds and must say "the colour profile is kept" and why a file cannot be cleaned.
- **CCR-2.2** [folded as `MediaSaver.saveStream(displayName, mimeType, size: IntSize?, write: suspend (OutputStream) -> Unit): SavedPicture` (T00 §4.4.4): a throw or a cancellation inside `write` removes the row, instead of a `Boolean` result and a `Uri?`. This module does not call `MediaSaver`; T09 does] **(`contracts`, `MediaSaver.kt`):** besides "save encoded bytes", a streaming form `save(displayName, mimeType, write: (OutputStream) -> Boolean): Uri?` that writes into the pending row and deletes the row when `write` returns false or throws. Why: the stripper streams a 25 MB clean straight into MediaStore and must be able to abandon a copy cleanly; "save bytes" alone forces T09 to hold the whole copy in memory.
- **CCR-2.3** [folded (T00 §4.1, M1 item 4)] **(build, `core/meta/build.gradle.kts`, T00's):** the test task gets `maxHeapSize = "256m"` and the system property `java.awt.headless=true`; JUnit 4 on `testImplementation`. Why: `StreamingTest` proves streaming only under a bounded heap; ImageIO in tests must never look for a display.
- **CCR-2.4** [folded (T00 §4.6.3): `Fixtures.webpWithEverything()`, `Fixtures.orientedJpeg`, `orientedPng` (eXIf) and `orientedWebp` (EXIF chunk) for any orientation; T09's and T04's device cases use them] **(`testing`):** device fixtures for T04 and T09 that the JVM cannot make: a WebP made on the device by `Bitmap.compress(WEBP_LOSSLESS)` with EXIF (GPS included), XMP and ICCP chunks spliced in by the generator; and a JPEG, a PNG (with `eXIf`) and a WebP stored sideways with orientation 6. Why: OUT-5's WebP pixel identity and the orientation exception can only be decoded and read with AndroidX ExifInterface on a device; T02's JVM tests cover the bytes.

## 12. Outcomes and retrospective

Not started.
