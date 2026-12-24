# Photo Bench: architecture

Photo Bench is a personal Android image editor for the operator's own phone and tablet:
open a picture or several, make a few common edits or join them, save a clean copy with
no metadata, and send it on. Offline and private: no accounts, no cloud, no network.

Status: approved by the operator, 2026-12-17, tag `photo-bench-design-1`. Version 1.1
(§11, DC-01) approved by the operator 2026-12-18, tag `photo-bench-design-2`. Version 1.2
(§12, DC-02) asked for and approved by the operator 2026-12-18, tag `photo-bench-design-3`.
Version 1.3 (§13, DC-04) asked for and approved by the operator 2026-12-18, tag
`photo-bench-design-4`. Public under the MIT License at the operator's word, 2026-12-19
(DC-05, A10). Version 1.4 (§14, DC-06, the gallery) asked for and approved by the operator 2026-12-19 12:51, tag
`photo-bench-design-5`; released as 1.4.0 the same day. Version 1.6 (§15, DC-07, the blur tool) asked for
and approved by the operator 2026-12-23 17:39, tag `photo-bench-design-6`.

Evidence tags: `[O]` observed in this build on this machine (the prototype's commands and
figures are in §2.2); `[W]` from a source listed in `AGENTS.md`; `[I]` inferred, not
tested; `[M]` from memory. The brief is `docs/BRIEF.md`; "the brief" below means that file.

## 1. Overview

### What the user gets

1. **Pictures come in two ways.** From the system Photo Picker (one or several), or by
   sharing images to the app from any other app. Sharing offers two targets: "Photo
   Bench" (edit or join) and "Remove metadata" (clean and send on).
2. **An editor for one picture.** Resize, crop, rotate and flip, straighten, and mark up
   with text, arrows, lines and freehand drawing, with undo and redo. What is on screen is
   what is saved, rendered from the original at full resolution.
3. **A join screen for several pictures.** Rows, columns and grids of 2 to 9 pictures;
   reorder, add, remove and replace; trim each picture at the seams by hand, or let the app
   find and remove blank margins; gap, background and border. The joined picture then goes
   through the same editor.
4. **Saving that is safe to share.** Always a new file in `Pictures/Photo Bench/`, never
   the original. JPEG or PNG, an optional maximum file size, and no metadata in any saved
   file. A Share button sends it on.
5. **"Remove metadata" without editing.** Shows in plain words what each picture carries,
   then writes cleaned copies whose image data is untouched, and offers to share them.
6. **It fits the devices and stays private.** Works on 50 MP photos, on phone and tablet
   in both orientations, in light and dark, survives rotation, and asks for no network or
   storage permission.
7. **(v1.4) A gallery of one folder you choose.** Browse it as thumbnails, look at a
   picture full screen, and send one to the editor or Remove metadata, or several to a
   join, without the Photo Picker. Read-only, and still no Android permission.
8. **(v1.6) A blur tool in the editor.** Mark an area of the picture freehand or with a
   shape (circle, oval, square, bar, star), then blur it, pixelate it, frost it or cover it
   with a solid colour. An area can be moved, resized, turned, restyled and deleted until the
   picture is saved, and the saved file shows it as the screen does.

### Requirements

Every row is a commitment. The ids and the wording are the brief's (section 3); where a
row here is shorter than the brief, the brief's wording governs. Additions made by this
design are marked **(design)** and are part of what is put for approval. How each is
checked is in §6. Numbers the brief told the design to set are targets (§5), not part of
these rows.

| Id | Commitment |
|---|---|
| IN-1 | Open one picture from the system Photo Picker |
| IN-2 | Open several at once from the Photo Picker, for a join |
| IN-3 | Share target. One shared image opens the editor; several open the join screen in the order received. A second target labelled "Remove metadata" goes straight to OUT-5 |
| IN-4 | Inputs: JPEG, PNG, WebP, and HEIC/HEIF where the device decodes them. EXIF orientation is applied on load. **(design)** Any other type is refused with a message that names the supported ones |
| ED-1 | Resize by width or height in pixels with the aspect ratio locked (unlockable), or by percentage; the resulting dimensions are shown before applying; downscaling stays sharp at large reductions |
| ED-2 | Crop with drag handles and a draggable box; free aspect and the presets original, 1:1, 4:3, 3:4, 3:2, 2:3, 16:9, 9:16; pinch-zoom to crop precisely |
| ED-3 | Rotate 90 degrees either way; flip horizontally and vertically |
| ED-4 | Straighten by a free angle of at least plus or minus 45 degrees, with a fine control of 0.1 degree or finer and a grid while dragging; crops automatically to the largest upright rectangle with no blank corners |
| ED-5 | Markup: text (size, colour, and an outline or backing box), arrows, straight lines, freehand; colour and stroke width for each; a mark can be selected, moved, restyled, edited (text) and deleted until the picture is saved |
| ED-6 | Undo and redo across every edit in the session |
| ED-7 | What you see is what you save: the saved file is rendered from the original at full resolution, with marks in the same place, proportion and look as on screen |
| JN-1 | Layouts: a row of 2 to 4, a column of 2 to 4, and grids 2x2, 2x3, 3x2, 3x3; the screen offers the layouts that fit the number of pictures |
| JN-2 | Rearrange by dragging and by tap-to-swap; add, remove and replace a picture in place |
| JN-3 | Different shapes: rows scale to a common height and columns to a common width, uncropped; grids have fill (centre crop, adjustable per cell), fit (letterboxed) and tight (rows scaled to a common height, then to the full width) |
| JN-4 | Gap width (default zero) and background colour, with an optional outer border of the same width |
| JN-5 | The joined picture goes on to the single-picture editor before saving |
| JN-6 | Trim at the seams: every seam has handles; dragging one trims the facing edge of the picture on that side and the layout closes up; a full crop of one cell (all four edges) is a tap away. **(v1.2, DC-02)** The layout closes up when the cut is accepted, not during the drag (JN-9) |
| JN-7 | "Trim empty space" finds bands of near-uniform colour along edges that face a seam, shows what it would remove, and removes it for one seam or all; adjustable tolerance; undoable; the result can still be trimmed by hand |
| OUT-1 | Saves a new file under `Pictures/Photo Bench/` through MediaStore; the original is never changed or overwritten |
| OUT-2 | JPEG by default with a quality setting (default 92); PNG as an option; the choice is remembered |
| OUT-3 | Target file size: the user picks a maximum (presets or a typed value) and the app finds the highest JPEG quality that fits at the same pixel dimensions; it shows the size and quality before saving; the saved file is never larger than the target; if the target cannot be met above the quality floor it says so and offers the downscale that would meet it at a stated quality; with PNG it explains and offers JPEG or a downscale |
| OUT-4 | No metadata: every saved file is free of EXIF (GPS and camera fields included), XMP, IPTC, maker notes, comments and embedded thumbnails; the colour profile (ICC) is kept. **(design)** Content Credentials (the C2PA block Pixel cameras embed) and HDR gain-map data count as metadata and are removed too |
| OUT-5 | Remove metadata only, reached from the home screen, the "Remove metadata" share target, and the editor of an unedited picture; shows what each picture carries in plain words; the image data is not re-encoded (JPEG scan data byte for byte the same; PNG and WebP pixel data the same); copies are named with `_clean` in `Pictures/Photo Bench/`; a JPEG copy ends at the primary image's end-of-image marker; HEIC/HEIF is offered a high-quality JPEG copy instead; a Share button sends the copies on. **(design)** One exception to "free of EXIF": a picture whose pixels are stored sideways and turned by its EXIF orientation keeps that one field, orientation, and nothing else, because removing it without re-encoding would make the copy open sideways. Files that come out of the editor never need it |
| OUT-6 | After saving, a Share button sends the new file through the system share sheet |
| PF-1 | Every operation works on a 50 MP photo on the Pixel 9 Pro XL without running out of memory |
| PF-2 | Saved pictures have a pixel cap; a join or resize that would pass it is scaled to fit, and the screen says so before saving, with the resulting dimensions |
| PF-3 | Editing stays responsive on the phone: a gesture's preview keeps up with the finger. Unacceptable: the picture lagging visibly behind a drag, a control that stops answering, a freeze while a tool is in use |
| PL-1 | Phone and tablet, portrait and landscape; on a wide screen the tools sit beside the picture |
| PL-2 | Material 3; follows the system's dark/light setting |
| PL-3 | Private by construction: no `INTERNET` permission in the merged manifest and no storage or media permissions |
| PL-4 | Rotation or another configuration change loses nothing. **(design)** After process death the app restores the open picture or join, every edit made, the undo history and the screen you were on. Not restored: a gesture in progress, text being typed in an open field, zoom and pan, a save that was running |
| PL-5 | minSdk 29 (Android 10); targetSdk 36 (the installed platform 36.1) |
| ED-8 | **(v1.1)** Circle marks: placed by a tap (a default size) or by a drag outward from the centre; resized by dragging a handle on the edge; moved, restyled (colour, width, filled or outline), deleted and undone like every other mark (ED-5, ED-6); drawn round on the picture as placed, and thereafter treated as paint (D-25: a later unlocked resize may stretch it, as the saved file shows) |
| ED-9 | **(v1.1)** Reset, beside Undo and Redo in the editor and on the join screen, returns the document to the state it was in when it was opened (for a join: the pictures, their order and the layout it started with). It is one step in the history: Undo takes it back. It asks nothing first and is disabled when there is nothing to reset |
| JN-8 | **(v1.1)** Handles at the outer ends: besides the seam handles (JN-6), the ends of the joined picture carry handles without a cell being selected first (the left and right ends of a row, the top and bottom ends of a column, and every outer edge of a grid's border cells). Dragging one trims that picture's outer edge and the layout closes up, as a seam trim does (since v1.2, when the cut is accepted, JN-9) |
| OUT-7 | **(v1.1)** The save sheet shows the file name it will use, in a field the user can change. The suffix follows the format and is not part of the field; characters a file name cannot hold are refused with a message; an empty field falls back to the default name; when the name is taken the stored name gets a number, and the result says the name actually stored. **(v1.3, DC-04)** A field the user has cleared shows nothing inside it (no greyed default name); the line under it says what the file will be called |
| OUT-8 | **(v1.1)** A metadata viewer: on the "Remove metadata" screen an (i) beside each picture's name opens every metadata value the app can read in that file, grouped by kind (location as coordinates and altitude, with no map; camera and lens; dates; capture settings; serial numbers and owner; software; the other EXIF fields; IPTC; comments; XMP as text), and for blocks it does not decode (content credentials, gain map, maker notes, thumbnail, unknown segments) that they are present and their size. Read-only and offline: the app logs, copies and stores none of the values. JPEG, PNG and WebP are read by the app's own parser; HEIC as far as AndroidX ExifInterface reads it |
| ED-10 | **(v1.2)** Preview: a Preview button in the editor and on the join screen opens the picture full screen as it would be saved (crop, turn, flip, straighten and marks; for a join, the joined picture with its gap, background and border), with no controls over it. Pinch to zoom about the fingers, drag to pan, double-tap to zoom in at that point or back out to the whole picture; from the whole picture up to 4x actual pixels (four screen pixels per pixel of the saved picture), detail sharp at every zoom, single pixels shown as crisp squares past actual size. Back or a close button returns to the screen as it was. Read-only: it changes nothing in the document or its history |
| ED-11 | **(v1.2)** Crop magnifier: while a finger drags a crop handle in the editor (an edge or a corner), and while it drags any trim handle on the join screen (seam, end, or a selected picture's four), a round magnifier shows the area where the crop line meets the finger, magnified about 3x, with the crop line drawn through its centre (two lines meeting at the centre for a corner). It sits above and to the left of the finger, moves to the right side when it would pass the left edge of the screen and below the finger when it would pass the top, and follows the finger until it lifts. Detail inside it is drawn from the full-resolution picture where the screen's copy is not sharp enough |
| JN-9 | **(v1.2)** Cut, then confirm, on the join screen. While a trim handle (seam, end, or a selected picture's four) is dragged, the pictures keep their sizes and places and a shade covers the part of that picture that would be cut. On lift, the cut stays shaded and an X and a checkmark appear above the handle: the checkmark applies the cut, one undoable step, and the pictures join up as JN-6 says; the X drops it and the picture is as it was. A drag only cuts further in from the edge as it stands; a part already cut comes back by Undo or Reset (ED-9). One cut is pending at a time. **(v1.3, DC-04)** The X and the checkmark are a plain red X and a plain green checkmark with no solid backing, and they never cover the joined picture: for a vertical cut line they sit above the picture, level with the line, the X beside the checkmark; for a horizontal cut line they sit at the picture's right, level with the line, the X above the checkmark. Room for them is kept free above and at the right of the join at all times, so nothing moves when a cut starts |
| ED-12 | **(v1.3)** A selected text mark has a rotate handle, drawn like the circle's handle (ED-8). Dragging it turns the text about its centre to follow the finger; within about 4 degrees of level (0, 90, 180 or 270 degrees) it snaps to exactly level. The text's size, colour and backing stay as they are. One drag is one step in the history (ED-6), and the saved file shows the text at the angle the screen shows (ED-7) |
| ED-13 | **(v1.3)** Home: a Home button right of Reset (ED-9), in the editor and on the join screen, goes straight to the app's home screen. When the open picture or join has changes that are not saved, it first asks whether to discard them (the question Back asks); with nothing unsaved it asks nothing |
| GL-1 | **(v1.4)** "Open gallery" on the home screen, above "Edit a picture" |
| GL-2 | **(v1.4)** The first time the gallery is opened it explains itself and asks for its folder through Android's own folder picker; the folder is remembered across restarts with a read-only grant and no Android permission. "Change folder" in the gallery picks another and gives up the old grant. When the grant is gone (the folder deleted or renamed, the grant revoked, the app's storage cleared) the gallery says so and asks again |
| GL-3 | **(v1.4)** The gallery shows the folder's JPEG, PNG, WebP and HEIC pictures as thumbnails, newest first by the file's modified time; its subfolders appear as folder tiles above them and open inside the gallery; Back climbs to the chosen folder, never above it. Other files are not shown |
| GL-4 | **(v1.4)** Tapping a picture shows it full screen: swipe to the next and previous picture of the same folder, double-tap or pinch to zoom; from there "Edit" opens it in the editor and "Remove metadata" in the clean flow, each through the same intake as the Photo Picker (IN-1, OUT-5) |
| GL-5 | **(v1.4)** A long press starts a selection; taps add and remove pictures, numbered in the order picked; the selection offers "Join" (2 to 9 pictures, in the order picked, JN-*) and "Remove metadata" (any number, OUT-5); with more than nine, Join says why it is not offered |
| GL-6 | **(v1.4)** Read-only: the gallery never deletes, moves, renames or changes a file, and offers no Share of an original (an original carries its metadata; a clean copy is shared from the flows) |
| GL-7 | **(v1.4)** While a folder is read the gallery says so and can be left; a folder read once is shown at once when the gallery is opened again while the app runs, and read again quietly to catch changes. Nothing about the folder's pictures is written to the app's storage: thumbnails are kept in memory only; the folder's address is the one thing stored |
| GL-8 | **(v1.4)** Rotation and process death keep the gallery: the folder, the subfolder open in it, the picture open full screen and the selection (PL-4). Not kept: the scroll position to the exact row, the zoom |
| BL-1 | **(v1.6)** A Blur tool in the editor's row of tools, beside Crop & turn, Markup and Resize, for a single picture and for a joined one (JN-5) |
| BL-2 | **(v1.6)** A freehand area: with Freehand chosen, a finger dragged over the picture draws an outline; when it lifts, the outline closes with a straight line back to where it began, and everything inside it is the area. A drag too small to enclose anything adds nothing |
| BL-3 | **(v1.6)** Shape areas: Circle, Oval, Square, Bar and Star. With a shape chosen, a tap on the picture places it there at a default size. **(design)** Oval and Bar have a Length slider that makes them longer or shorter; Circle, Square and Star keep their proportions |
| BL-4 | **(v1.6)** An area of any kind, freehand included, is selected by a tap on it. Selected, it can be dragged to another place; a Size slider makes it larger or smaller about its centre; a rotate handle turns it about its centre to follow the finger, snapping to level near 0, 90, 180 and 270 degrees as a text mark's handle does (ED-12); Delete removes it. Each finished change is one step in the history (ED-6), and Reset (ED-9) removes every area with the other edits. A picture can carry any number of areas |
| BL-5 | **(v1.6)** Effects. An area has one of four: Gaussian blur, Pixelate, Frosted glass, or Solid colour. The first three have a Strength slider, and the weakest setting still visibly changes the area; Solid is black unless another colour is picked from a row of colours, and is fully opaque. The effect, the strength and the colour of a selected area can be changed until the picture is saved; a new area starts with the effect, strength and colour last used |
| BL-6 | **(v1.6)** What you see is what you save (ED-7): the saved file, and Preview (ED-10), show every area in the same place, size, shape, turn, effect and strength as the editor does. Areas live on the picture: a later crop, turn, flip, straighten or resize carries them with it, as it carries marks (D-03) |
| BL-7 | **(v1.6)** A covered area is covered in the file. Inside a Solid area the saved picture holds the chosen colour and nothing of what was under it; inside a blurred, pixelated or frosted area it holds the processed pixels only. The saved file is one flat picture with no layer, thumbnail or other copy of the original in it (OUT-4), and the original is never changed (OUT-1). **(design)** Solid areas are drawn above blurred, pixelated and frosted ones, whatever the order they were made in, and marks (ED-5) are drawn above every area. **(design)** The tool says in one line that blurring makes a thing hard to read, and that only Solid is sure to hide it |
| BL-8 | **(v1.6)** The areas are part of the edit like everything else: rotation and process death keep them (PL-4), a 50 MP photo works (PF-1), and moving an area, turning it and dragging its sliders keep up with the finger (PF-3) |

### Non-goals and gaps

Non-goals for v1 (the brief, section 6): Ultra HDR gain maps are not kept, so edited and
cleaned Pixel photos are standard dynamic range, and the app's help says so; no filters,
colour or exposure adjustment; no shapes beyond arrows, lines and (since v1.1) circles; no layers panel or
stickers; no keep-metadata option; no RAW/DNG, animated GIF or video; no batch editing
(OUT-5 alone cleans several at once); no Play Store listing, cloud or network; no "Edit
with" or "Open with" entry (share only). **(v1.4)** The gallery shows one chosen folder and its
subfolders, not every picture on the device; it shows no video, keeps no copy of a picture's
thumbnail on disk, cannot reach pictures that are only in a cloud service, and never deletes, moves,
renames or shares an original. **(v1.6)** The blur tool has no brush (areas are outlines and shapes),
no soft edge, no "blur everything but this", no detection of faces or text, and no motion blur; it works
on the picture, not on marks, which stay sharp above it; a freehand outline cannot be reshaped point by
point (it is moved, resized, turned or drawn again); Circle, Square and Star cannot be stretched; a Solid
colour is never see-through; the join screen and the gallery have no blur of their own (a join is
blurred in the editor it goes on to).

Known before the build starts:

- **Not verifiable on this machine:** phones from other makers; Android versions other
  than 10 (emulator), 16 (emulators) and 17 (the operator's phone); how the share sheet
  looks inside other apps; a real upload limit on a real site; how the gestures feel
  under a real finger (PF-3 is measured with scripted input and frame statistics).
- **The operator's tablet** is not connected and its model is unknown. A Pixel Tablet
  emulator stands in; the real tablet is a named gap unless it is connected during the
  run, when it is read with `adb` and used on the brief's terms.
- **HEIC/HEIF** is verified only as far as an emulator can produce and decode one. The
  operator's photos are JPEG. Rotation stored inside a HEIC is not verified.
- **Sharing from Google Photos on the phone** is on the operator's closeout checklist:
  the run does not drive the operator's own photo library.
- **No test photo is stored sideways** (all nine are upright, orientation 1 `[O]`), so
  EXIF orientation is verified on generated files only.
- **Colour:** output keeps the source's colour space and profile. The operator's photos
  all decode as sRGB `[O]`, so a wide-gamut (Display P3) picture is exercised only with
  one made in code. Whether colours look the same is judged by an inspection, not
  measured beyond a pixel comparison of a round trip.
- **Devices with less memory than the operator's phone** (16 GB). The 2 GB emulator
  carried the 50 MP pipeline `[O]`, with swap; a real low-memory tablet is not tested.
- **(v1.6) The blur tool under a real finger** (drawing an outline, the rotate handle, the
  sliders) cannot be judged on an emulator: the operator's try of the candidate is the check
  (A12, §15.4). The phone was not attached when design 6 was written; PF-3's frame times for
  the new gestures are measured only if it is attached at the release.
- **(v1.6) Whether a blur hides a particular thing** is not something a check here can show:
  how readable blurred or pixelated text stays depends on the text and the strength. The app
  promises what BL-7 says and tells the user that only Solid is sure.

## 2. Tech stack

Kotlin, Jetpack Compose (Material 3) and AndroidX only, built with the Gradle wrapper
(the brief, section 4). No NDK, no third-party library in the app.

### 2.1 Pinned versions

Read back from what was installed, 2026-12-17 `[O]`. The version catalog is
`gradle/libs.versions.toml`.

| Piece | Choice | Version | Why |
|---|---|---|---|
| Build | Gradle wrapper | 9.3.1 | The version the installed Android Studio (2025.3) generates projects with; already on disk |
| Android plugin | AGP | 9.1.1 | The newest patch of the 9.1 line that this Android Studio writes into a new project (9.1.0), so the project opens there. AGP 9.5.3 exists and is not used for that reason |
| Language | Kotlin | 2.3.21 | AGP 9.1 has Kotlin built in and brings 2.2.10; the Compose compiler plugin at 2.3.21 raises it |
| JDK | Android Studio's OpenJDK | 21.0.9 | Already installed; bytecode target 17 |
| Platform | compileSdk 36.1, targetSdk 36, minSdk 29 | android-36.1 | The brief (PL-5). The newest AndroidX releases (Compose 1.12 and 1.13, core 1.19, lifecycle 2.11) refuse to compile against anything below platform 37, which is not installed, so the libraries are the newest that accept 36.1 |
| UI | Compose BOM | 2026.06.01 (Compose 1.11.4, Material 3 1.4.0) | As above |
| | activity-compose | 1.13.0 | Photo Picker contracts, `enableEdgeToEdge` |
| | lifecycle (viewmodel-compose, runtime-compose) | 2.10.0 | State across configuration change, `SavedStateHandle` |
| | core-ktx | 1.18.0 | |
| | material3 adaptive | 1.2.0 | Window size classes for PL-1 |
| Metadata reading | androidx.exifinterface | 1.4.2 | Orientation on load and the "what it carries" summary for HEIC; the independent parser in the tests |
| Tests | JUnit 4.13.2; androidx.test runner 1.7.0, core 1.7.0, rules 1.7.0, ext.junit 1.3.0; Espresso 3.7.0; Compose ui-test (BOM); UI Automator 2.4.1 | | Not shipped in the app |
| Tooling | Node 24 | | The gate, the per-task check, device scripts and `plans-check` |

Commands and what they printed:

- `./gradlew buildEnvironment` listed `com.android.tools.build:gradle:9.1.1` with
  `kotlin-gradle-plugin:2.2.10`.
- `./gradlew :app:checkDebugAarMetadata` with Compose BOM 2026.12.00 and again with
  2026.09.00 failed with "requires libraries and applications that depend on it to
  compile against version 37 or later" for Compose ui, foundation and animation,
  material3, core 1.19.1 and 1.20.0, lifecycle 2.11.0 and 2.11.1. With BOM 2026.06.01,
  core-ktx 1.18.0, lifecycle 2.10.0, activity-compose 1.13.0 and adaptive 1.2.0 it
  printed `BUILD SUCCESSFUL`, and `./gradlew :app:assembleDebug` produced an APK.

Third-party libraries shipped in the app: **none**. Kotlin's standard library and
kotlinx-coroutines 1.9.0 arrive with Compose and are counted with it. Test-only, never in
the APK: JUnit 4 (EPL-1.0) and Hamcrest (BSD-3-Clause), which AndroidX's own test runner
requires; they are outside the brief's Apache-2.0/MIT rule for added libraries because
nothing of them ships, and this is named in §7 so the operator approves it knowingly.

No dependency lockfile: every version is pinned exactly in the catalog and no dynamic
version is used, so the catalog is the record (D-11).

### 2.2 The prototype

Two prototypes ran before this design was put for approval, 2026-12-17. Both live in the
ignored scratch folder, so what they showed is recorded here.

**The 50 MP path (PF-1), on the operator's Pixel 9 Pro XL (Android 17, 16 GB) and on the
2 GB phone emulator.** A throwaway app at the pinned versions (`.tmp/proto/`), measured by
instrumented tests run one method at a time:

```
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb -s <serial> shell am instrument -w -r -e class <pkg>.BenchTest#t2_pipeline \
    <pkg>.test/androidx.test.runner.AndroidJUnitRunner
```

| What | Result `[O]` |
|---|---|
| Kotlin 2.3.21 with Compose 1.11.4 under AGP 9.1.1 | Compiled clean on the first try; a Compose activity ran on the emulator |
| The operator's photos | Nine JPEGs; four are 6144x8160 (50.1 MP); all decode as sRGB with an Ultra HDR gain map attached; a full decode of 50 MP takes about 260 ms, a quarter-size decode about 105 ms |
| Where bitmap pixels live | In the native heap: about 190 MB for each 50 MP bitmap, the Java heap does not move, `largeHeap` is irrelevant |
| The pipeline at 50 MP: decode, draw turned 7.3 degrees and cropped into a second bitmap, recycle, JPEG at quality 92 | Phone: 1.0 to 1.3 s, peak native memory 350 MB, on a generated 8160x6120 picture and on a real 6144x8160 photo. Emulator: 2.5 to 3.5 s, the same peak |
| Headroom | Six 8160x6120 bitmaps held at once (1.15 GB native) on the phone and on the emulator, no failure; the test stopped at six on purpose |
| JPEG encode of 50 MP | 0.33 to 0.85 s, rising with quality; size rose strictly with quality at 40, 60, 80, 92 and 100 on every picture |
| Predicting the full-size bytes from a quarter-size copy | Not good enough: the ratio runs from 7.1 to 12.6 across the real photos and moves 12% to 37% with quality inside one photo. The search bisects at full size: at most 7 encodes, 3 to 4 s |
| PNG encode of 50 MP | 13 to 17 s and 30 to 67 MB: the save sheet needs real progress for PNG |
| What `Bitmap.compress` writes | Always an ICC profile (472 bytes for sRGB, 536 for Display P3) and JFIF. **A bitmap that still carries its gain map is written as Ultra HDR**: MPF, gain-map XMP, ISO 21496-1 metadata, a second JPEG after the first EOI, and a 52-byte EXIF block of the platform's own. `setGainmap(null)`, or drawing into a fresh bitmap, stops all of that. Nothing of the source's EXIF or XMP is ever carried over. PNG gets `iCCP` or `sRGB`, plus `gmAP` and `gdAT` chunks when a gain map is attached |
| Freeing memory | A bitmap that a `Canvas` drew into was not freed by `recycle()` until a garbage collection; the export must detach the canvas (`setBitmap(null)`) before the next large allocation |

What that settles: PF-1 holds with one full-size source and one full-size output alive at
a time, with room to spare; the size search needs no shortcut; the export must drop the
gain map explicitly and still run the stripper last (D-05); the gate can exercise 50 MP
on the emulator.

**The metadata stripper (OUT-5), on this PC over the nine photos**
(`node .tmp/meta/probe.mjs <folder>`, a Node prototype of the JPEG walk that prints
structure only):

| What | Result `[O]` |
|---|---|
| Structure | Baseline JPEG, one scan. Before the scan: EXIF, XMP and extended XMP, an APP11 `JP` box (JUMBF, the carrier of C2PA content credentials), `ICC_PROFILE`, `MPF`, and in the one edited photo ISO 21496-1 gain-map metadata. After the primary EOI: a second JPEG, the gain map, 8 KB to 262 KB, with XMP and sometimes EXIF of its own |
| Orientation | All nine are stored upright (orientation 1) |
| Keeping only SOI, JFIF, `ICC_PROFILE`, `Adobe`, the tables, the frame, the scan and EOI | Every scan byte-identical in all nine; each copy ends at the primary EOI and is 91 KB to 357 KB smaller |
| Checking for leftovers by searching bytes | Unsound: `MPF` appears by chance inside the scan data of two of the nine. A leftover check walks the segments |

## 3. System design

### 3.1 The ideas the build hangs on

**One description, drawn twice (D-01).** An edit never touches pixels. The editor holds
an `EditDoc`: a reference to the source picture, one `Geometry`, one output scale, and a
list of marks. The screen and the saved file are both produced by the same painter
drawing that description onto an `android.graphics.Canvas`: on screen into the Compose
canvas from a small preview decode, at save time into a full-resolution bitmap from the
original. ED-7 holds by construction, and undo is a stack of immutable `EditDoc` values.

**One geometry for crop, rotate, flip and straighten (D-02).** `Geometry` is quarter
turns, one flip flag, a straighten angle and a crop rectangle in the turned frame, not a
list of operations. Every tool edits the same value, so straighten and crop cannot
disagree, and re-cropping after a rotation works on the picture as it now stands. The
map from source pixels to output pixels is one affine matrix derived from it.

**Marks live on the picture (D-03).** Each mark stores its own small matrix into source
pixel space, captured when it is placed. A later crop, turn or resize carries the mark
with the picture, as if it had been painted in, yet it stays editable until the save.

**A picture source is anything that can draw itself at a scale (D-04).** A single file
and a join are both a `PictureSource`. The join screen produces a `JoinDoc` (cells with
their trims, a layout, gap, colours); a pure function turns it into rectangles; the
editor then treats the join as its source. Nothing is flattened to a temporary file
until the save.

**Cleaning is byte surgery, not image work (D-05).** The metadata stripper walks the
container (JPEG segments, PNG chunks, WebP RIFF chunks) and copies only what the image
needs. It never decodes a pixel, so "not re-encoded" is true by construction. Every file
the app saves, edited ones included, passes through it as the last step.

### 3.2 Modules

One Gradle module per task, so parallel executors never compile each other's half-written
files, and the dependency rules are enforced by the build itself.

| Module | Kind | Responsible for |
|---|---|---|
| `core/model` | Kotlin JVM | The contracts with no Android in them: `EditDoc`, `Geometry` and its matrix, `Mark`, `JoinDoc`, layout result types, metadata report types, the undo stack, the session codec |
| `core/geometry` | Kotlin JVM | Crop and straighten constraint maths (largest upright rectangle inside a turned picture, handle drags under an aspect preset, turning and flipping a crop), resize arithmetic |
| `core/meta` | Kotlin JVM | Container parsers, the metadata report ("what it carries"), the stripper for JPEG, PNG and WebP, an EXIF orientation reader |
| `core/join` | Kotlin JVM | Layout maths for rows, columns and grids in the three grid modes, seam trims, gap and border, the pixel cap, empty-space detection on a pixel grid |
| `contracts` | Android library | Service interfaces that mention Android types (`PictureSource`, `Imaging`, `MediaSaver`, `SessionStore`, `MarkPainter`, `EditorTool`), and the composition local that hands them to screens |
| `ui/common` | Android library | Theme (Material 3, light and dark), the layout that puts tools under or beside the picture, the zoomable picture viewport, colour and stroke pickers, the icon set, the system picker and share adapters |
| `testing` | Android library | Generated test pictures with fabricated metadata (GPS included), fakes of the services, helpers for device tests. Depends on nothing but the contracts |
| `testing-ui` | Android library | Test support that needs the shared UI: the stand-in editor host a tool is seen and tested in |
| `imaging` | Android library | Decoding with orientation applied, preview loading, the document painter, full-resolution export, stepped downscaling, JPEG and PNG encoding, the size search, MediaStore saving, the session store |
| `feature/editor` | Android library | The editor screen: viewport, undo and redo, the crop/rotate/flip/straighten tool, the resize tool, the tool slot other tools plug into |
| `feature/markup` | Android library | The markup tool and the painter that draws marks (used by screen and export alike) |
| `feature/join` | Android library | The join screen |
| `feature/save` | Android library | The save sheet: format, quality, target size, the cap notice, the result and Share |
| `feature/clean` | Android library | The "Remove metadata" flow |
| `feature/gallery` | Android library | **(v1.4)** The gallery: the folder grant and its store, the folder listing, thumbnails, the grid, the full-screen viewer, the selection |
| `feature/blur` | Android library | **(v1.6)** The blur tool: placing, selecting, moving, sizing and turning areas, the freehand outline, the effect controls. It draws outlines and handles only; the areas themselves are painted by `imaging` (§15.2) |
| `app` | Android application | The activity, navigation, the home screen, the share targets, session restore, wiring services to screens, the release build |

Dependency rules, checked by `scripts/deps-check.mjs` in the gate (it reads each module's
`build.gradle.kts`):

- `core/*` modules apply no Android plugin and depend only on `core/model`.
- `contracts` depends on `core/model`; `ui/common` on `contracts`.
- `imaging` depends on `core/model` and `contracts` only. It reaches the stripper
  (`core/meta`), the join layout (`core/join`) and the mark painter (`feature/markup`)
  through interfaces in the contracts, which `app` binds; so it can be built beside them.
- A `feature/*` module depends on `core/*`, `contracts` and `ui/common`, never on another
  feature. It may use `imaging` in its device tests and its debug host.
- `app` depends on everything. Nothing depends on `app`.
- `testing` and `testing-ui` may be used only from test source sets; `testing` does not
  depend on `ui/common`.

### 3.3 One cycle

Open: a picker or share URI is copied into the session's folder in the app's private,
not-backed-up storage (the app keeps no long-lived claim on another app's file; **(v1.4)** the one exception is the read grant on the gallery's folder, which the user chose and can change), its type and orientation are read, a preview is
decoded at screen scale. Edit: a tool proposes a new `EditDoc`; the editor shows it by
repainting the canvas with the same painter the export uses; on release the new value is
pushed on the undo stack and the session file is rewritten. Save: the export decodes the
original at the scale the output needs, paints the document into a full-size bitmap,
encodes it, passes the bytes through the stripper, and hands them to MediaStore as a new
pending file in `Pictures/Photo Bench/`. Share: the saved file's content URI goes to the
system share sheet with a read grant.

## 4. Contracts

Owned by T00 and frozen when it is done; after that they change only by a contract
change request (`AGENTS.md`, "Plan files"). The files, not this section, are the
authority for their exact shape.

| File (under the module's `src/main/kotlin/.../`) | Shape |
|---|---|
| `core/model`: primitives | `IntSize`, `IntRect`, `RectD`, `Vec2`, `Affine` (a plain 2x3 matrix: compose, invert, map); geometry in `Double`, colours as ARGB `Int` |
| `core/model`: `Geometry` | Quarter turns, flip, straighten angle, crop rectangle and whether the crop is automatic (D-18); `turnedFrameSize`, `sourceToTurned`, `sourceToOutput`, `outputSize`. The conventions (flip first, then quarter turns, then straighten clockwise-positive about the turned frame's centre, then crop, then scale) are stated once, in its KDoc |
| `core/model`: `EditDoc`, `SourceRef` | `EditDoc(source, geometry, scaleX, scaleY, marks)`; `SourceRef.File` (a key relative to the session store's root, the display name, type, upright size, orientation) or `SourceRef.Join` (a `JoinDoc` with its computed `JoinLayout`); all immutable |
| `core/model`: `Mark` | `Text`, `Arrow`, `Line`, `Freehand`, each with an id, an `Affine` into source space, colour and stroke width in mark-local units; text adds content, size and a backing (none, outline, box) |
| `core/model`: `Cover`, `CoverGeometry` | **(v1.6)** An area of the blur tool: an id, a shape kind (freehand, circle, oval, square, bar, star), a centre and half-extents in source px, a turn, the outline's points for a freehand one, and an effect (Gaussian, pixelate or frosted with a strength of 1 to 100, or solid with an opaque colour). `EditDoc.covers` is the list, in the order made. `CoverGeometry` is the one outline of a cover (its closed path in source px, its bounds, whether a point is inside) for the painter, the tool's overlay and its hit test alike, and the one map from a strength to picture pixels |
| `core/model`: `JoinDoc`, `JoinLayout` | Cells (id, stored file, trim on four edges, fill offset), grid rows and columns, grid mode, gap, background, border; the layout result: canvas, natural size, scale applied, whether capped, and for each cell a source and a destination rectangle, plus the empty slots |
| `core/model`: `MetaReport`, `PictureFormat` | The format (one sniff rule for every module), the kinds of metadata found, what a clean keeps, whether a lossless clean is possible. Kinds only, never a value |
| `core/model`: `History`, `EditSession`, `SessionState`, `SessionCodec` | The undo and redo stack over any immutable value; the stack plus a live proposal; what a session persists; its text codec (numbers round-trip exactly) |
| `core/model`: `MetadataStripper`, `Pixels` / `PixelGrid` | The seams that let `imaging` be built beside `core/meta` and `core/join`: strip file to file under a policy (export or clean copy); an ARGB grid readable by row and column |
| `core/model`: `Limits` | The constants of §5 (pixel cap, longest side, quality floor, defaults) in one place |
| `contracts`: `PictureSource` | A source with a pixel size that prepares a picture for a scale and a purpose (preview or export), which then draws itself under a matrix |
| `contracts`: `Imaging` | Open a URI into a session (opened, unsupported or unreadable); a stream on the stored copy; a preview; paint a document onto a canvas in the output frame or the whole turned frame; the output plan with the cap; export by quality, by JPEG byte target or by PNG byte target, with progress, returning an encoded file; reduced and full-resolution pixel grids |
| `contracts`: `MediaSaver` | Save an encoded file, or a stream, as a new picture under `Pictures/Photo Bench/`; never overwrites; returns the URI and the name actually stored. No whole file is held in memory (D-27) |
| `contracts`: `SessionStore` | Create, write (atomically), read, find the latest, delete, clean up old sessions; sessions live in no-backup storage |
| `contracts`: `MarkPainter` | Draw a list of marks onto a canvas under a matrix; hit-test a point. Safe from two threads |
| `contracts`: `EditorTool` | `ToolHost` (the shown and committed document, the frame and its matrices; propose, commit, cancel), `ToolSession` (overlay, controls, finish what is pending), `EditorTool` (id, icon, label, frame) |
| `contracts`: `PicturePicker`, `shareIntent`, `Services` | A picker launcher that survives rotation; the share chooser intent; the bundle of services with the flow's session, and its composition local |

The full signatures are in `plans/T00-foundation.md` §4 until T00 has written the files; the
shared UI's are in `plans/T13-ui-common.md` §4.

## 5. Quality and budgets

Starting values. Each may move, inside the behaviour §1 commits to, with a decision-log
entry.

| What | Starting value | From |
|---|---|---|
| Pixel cap for a saved picture (PF-2) | 64,000,000 pixels (256 MB as a bitmap) | Above the operator's 50.1 MP originals; a capped join feeding a capped output peaks near 512 MB, under half of the 1.15 GB the prototype held (§2.2) |
| Quality floor for the size search (OUT-3) | 40 | The brief |
| Size search | Bisection on JPEG quality between the floor and 100 at full size; the size compared with the target is the size after the stripper has run, and those very bytes are saved | D-06 |
| Downscale offered when the target cannot be met | Found by bisection on scale at quality 80 | |
| HEIC clean fallback (OUT-5) | JPEG at quality 95 | |
| Preview decode | Long side at most 2,048 px or the window's long side, whichever is larger | |
| Downscaling at export | The decoder's power-of-two reduction for JPEG, then halving steps, then one filtered step of less than 2x | ED-1 |
| Gesture frame time on the Pixel 9 Pro XL (PF-3) | During a 2 s scripted drag (crop handle, straighten, freehand) on a 50 MP photo: the median frame within one display frame (8.3 ms at 120 Hz), the 95th percentile within two, none over 50 ms | `dumpsys gfxinfo` |
| Time to save a 50 MP photo as JPEG at quality 92 on the phone | About 1.5 s (the prototype's pipeline took 1.0 to 1.3 s) | §2.2 |
| Target-size search on a 50 MP photo | At most 7 full-size encodes, about 4 s, with progress and a way to cancel | §2.2 |
| PNG of a 50 MP photo | 13 to 17 s on the phone: progress, a way to cancel, and a line in the sheet that PNG is slow and large at this size | §2.2 |
| Memory during export | One full-size source and one full-size output alive at a time; the canvas detached and the source recycled before encoding | §2.2 |
| Join natural size | Rows take the tallest picture's height, columns the widest one's width, grids show no picture below its own resolution; then the cap applies | No detail is thrown away before the cap |
| Layouts offered for a count (JN-1) | 2: 1x2, 2x1. 3: 1x3, 3x1, 2x2. 4: 2x2, 1x4, 4x1, 2x3. 5 and 6: 2x3, 3x2. 7 to 9: 3x3 (rows x columns) | D-17 |
| Gap and border | Stored in output pixels, up to 1,000; shown to the user in a unit that reads on a large join | |
| Empty-space detection | A band counts as empty when 99% of its pixels are within the tolerance of the edge colour; default tolerance 12 of 255, adjustable; found on a reduced copy and refined to the pixel on a strip of the original | JN-7 |
| Tools beside the picture (PL-1) | When the window is at least 600 dp wide and wider than it is tall | |
| Transparent pixels saved as JPEG | Flattened onto white | |
| Colour | Output keeps the source's colour space; a join of mixed spaces is sRGB | |
| Theme | A fixed neutral Material 3 scheme in light and dark, no wallpaper-based colour. **(v1.5, D-40)** A second fixed scheme the user may choose on the home, Pastel, also in light and dark; the grey behind a picture is the same in both | A neutral frame does not tint the judgment of a picture; screenshots repeat |
| The gate's run time | 10 minutes with the emulator already running. **(v1.6)** It has run 15 to 19 minutes since 1.4 (16 min 30 s at 1.5.0, on two phone emulators); for 1.6 it is held under 20 minutes | The check budget; A11 |
| **(v1.6)** An area's strength (BL-5) | 1 to 100, spaced evenly by ratio over a share of the picture's long side: Gaussian, a blur radius (sigma) of 1.2% to 5%; Pixelate, blocks of 1.6% to 6% (design 6 started them at 0.8% and 1.2%; polish, T11, raised the weakest ends on 2026-12-24 after the weakest Gaussian left a 72 px card number readable: every setting under 100 hides more and none less); Frosted, pixels thrown up to 1.5% to 6% away, in a grain of about 0.25%, from a copy softened by 0.75 of that reach (D-47). A new area starts at 50. The prototype's weakest settings (0.4%, 0.5%, 0.6%) left text readable and were raised (§15.1) | So one strength looks the same on any picture, at any zoom and in the file (as D-31 does for mark sizes) |
| **(v1.6)** An effect tile | A grid in the area's own frame, at most 512 cells a side (the cells grow past that), filled from the picture reduced to a long side of at most 1,024 px (design 6 said 2,048; T04 M13 halved it: the finest grid still has more than one of its pixels a cell, and a join's copy is always exactly 1,024 so that two screens give one result); up to 16 tiles or 8 MB kept in memory | §15.2, D-42 |
| **(v1.6)** A new shape's size | A quarter of the short side of the part of the picture in sight (at fit, of the whole picture), and never under the slider's 2%; a new Bar is an eighth across and 4 times as long, so half that short side long (design 6's quarter made it as long as the whole side); the Size slider runs from 2% to 100% of the long side; Oval starts 1.5 times as long as wide, and Length runs from 1 to 8 times. Size and Length move evenly by ratio | T15's decision log: zoomed in on a number plate, a quarter of the whole picture would fill the screen |
| **(v1.6)** Solid colours | Black first, then white, mid grey and the six colours of the mark palette | |
| Session clean-up | Sessions older than 7 days are deleted at start | |

## 6. Verification

The check budget is the skill's full-mode figures: at most three device cases for one
commitment, the gate inside ten minutes, one planted fault for each output path and twelve
at most, and check-only work inside half the product's time. Unit tests of pure functions
are outside the case count. "Reads" says what the check looks at; "Leaves unshown" is the
main thing it cannot tell.

Environments: **JVM** (unit tests on this PC); **phone AVD** (`Medium_Phone_API_36.1`,
Android 16, in the gate); **tablet AVD** (`PB_Tablet_API_36.1`, Pixel Tablet profile) and
**Android 10 AVD** (`PB_Phone_API_29`), both release checks; **the phone** (Pixel 9 Pro
XL, Android 17, a release check when connected).

| Id | Check | Reads | Where | Leaves unshown |
|---|---|---|---|---|
| IN-1, IN-2 | The picker contract is launched for one and for several, and a stubbed result opens the editor or the join screen with those pictures | The intent sent; the screen's state and a drawn-picture probe (the viewport is not blank and differs between two pictures) | Phone AVD | The system picker's own screen, which cannot be automated |
| IN-3 | Real `ACTION_SEND` and `ACTION_SEND_MULTIPLE` intents with content URIs open the editor, the join screen in the order sent, and the clean flow through the "Remove metadata" alias; the built APK's manifest lists both targets with their labels | Intents delivered to the installed app; `aapt2 dump` of the APK | Phone AVD; Android 10 AVD | How the share sheet shows the two targets inside other apps (inspection on an emulator; the operator's checklist on the phone) |
| IN-4 | Decode of generated JPEG, PNG and WebP; the eight EXIF orientations each open upright (pixel probe of a marked corner); an unsupported type gets the message | Decoded pixels | JVM for the orientation reader; phone AVD | HEIC beyond one smoke case; other makers' files |
| ED-1 | Resize arithmetic (unit); an exported file has the stated dimensions; a fine checkerboard reduced 8x comes out even grey, not moire (the mean and spread of the pixels) | The saved file's pixels | JVM; phone AVD | Whether a real photo looks sharp (inspection) |
| ED-2, ED-4 | Geometry unit tests: the crop stays inside the turned picture for every preset and angle, handle drags obey the preset, the largest upright rectangle is exact against a brute-force search. Device: a handle drag and a straighten drag on a test card change the exported pixels as the maths says; pinch zooms the viewport | Pure values; exported pixels; the screen | JVM; phone AVD | The feel of the gestures (PF-3 and inspection) |
| ED-3 | The four turns and two flips of a test card with distinct corners export with the corners where they belong | Exported pixels | Phone AVD | |
| ED-5 | Each mark kind is placed, moved, restyled, edited and deleted through the UI; the export shows it and stops showing it after delete | The screen (a pixel probe where the mark is) and the exported pixels | Phone AVD | Legibility of text on a busy picture (inspection) |
| ED-6 | A scripted session of one edit of every kind is undone to the start and redone to the end; the export after each matches | The history's values (unit); exported pixels at start and end | JVM; phone AVD | |
| ED-7 | For a document with a crop, a straighten and one mark of each kind: a screenshot of the viewport and the full-resolution export, reduced to the same size, agree within a margin; the marks' centres agree within 1% of the picture's width | The screen as presented and the saved file | Phone AVD | Fine differences between the screen's and the export's text rendering (inspection at 100%) |
| JN-1, JN-3, JN-4 | Layout unit tests for every layout, grid mode, gap and border, with pictures of unlike shapes: no overlap, the stated scaling rule, the canvas size. Device: a join of coloured cards exports with each colour in its rectangle | Pure values; exported pixels | JVM; phone AVD | |
| JN-2 | Drag and tap-to-swap change the order; add, remove and replace work | The join screen's state and its drawn cells (colour probes) | Phone AVD | Drag feel |
| JN-5 | From the join screen into the editor: a crop and a mark on a join export correctly | Exported pixels | Phone AVD | |
| JN-6 | Dragging a seam handle trims only the facing edge of that picture and the canvas closes up (unit on the layout; device on coloured cards with a ruled edge); the four-edge crop of a cell | Pure values; exported pixels | JVM; phone AVD | |
| JN-7 | Detection unit tests: plain margins, letterbox bars, a noisy near-uniform band inside and outside the tolerance, a picture with no margin, a margin on an edge that faces no seam (left alone). Device: the preview shows the bands, applying removes them from the export, undo restores them | Pure values; exported pixels | JVM; phone AVD | Real screenshots' borders (inspection with public-domain samples) |
| OUT-1 | A save creates a new MediaStore row under `Pictures/Photo Bench/`; the source file's bytes are unchanged (hash before and after) | MediaStore; file bytes | Phone AVD; Android 10 AVD | |
| OUT-2 | Default JPEG at 92; PNG chosen is remembered after the activity is recreated; the files are what they claim | The saved file's header; the stored preference read back | Phone AVD | |
| OUT-3 | Search unit tests against synthetic size curves, including a non-monotonic one and an unreachable target. Device: for three targets the saved file is at or under the target and the next quality up would not fit; an unreachable target shows the downscale offer and that file fits; PNG shows the explanation | Pure values; the saved file's byte count | JVM; phone AVD | A real site's limit |
| OUT-4 | Every file saved by any path in the device suite is read back with two parsers the stripper does not share code with (AndroidX ExifInterface, and a marker and chunk walker in the test tree): no EXIF fields, XMP, IPTC, comments, thumbnail, content credentials, gain map or trailing data; an ICC profile is present when the source had one | The saved file's bytes | Phone AVD; the phone, with the real photos | Metadata kinds neither parser knows |
| OUT-5 | Stripper unit tests on generated JPEG (baseline and progressive, with EXIF, GPS, XMP, IPTC, comment, thumbnail, a trailing second image, orientations 1 and 6), PNG and WebP, read back with a walker in the test tree and, for JPEG and PNG, the JDK's ImageIO metadata reader (the JDK cannot read WebP, whose decode and ExifInterface read-back are device cases): nothing left, scan or pixel data identical. Device: the flow from the home button and from the share alias writes `_clean` copies and shows the report; HEIC is offered the JPEG copy | File bytes; decoded pixels; the screen's report text | JVM; phone AVD; the phone, with the real Ultra HDR photos | Formats' rarer metadata carriers |
| OUT-6 | Share sends `ACTION_SEND` (or `SEND_MULTIPLE`) with the saved MediaStore URI, its type and a read grant | The intent as sent | Phone AVD | That another app can read it: a test inside one package cannot show a grant across apps, so sharing into a second app on the emulator is an inspection |
| PF-1 | Open, each tool, a 3x3 join, export at quality 92, a target-size save and a clean, with no out-of-memory error and the right output dimensions: in the gate on a generated 8160x6120 JPEG on the emulator; on the phone on that picture and on the operator's 50 MP photos | Exit status, output dimensions, peak native memory | Phone AVD (gate); the phone (release check) | Devices with less memory than these |
| PF-2 | Layout unit tests for the cap; device: a join past the cap shows the notice with the scaled dimensions and exports at them | Pure values; the screen's text; the saved file's dimensions | JVM; phone AVD | |
| PF-3 | Frame statistics during scripted drags of a crop handle, the straighten control and a freehand stroke on a 50 MP photo | `dumpsys gfxinfo` on the phone | The phone (release check) | A real finger; the emulator says nothing about it |
| PL-1 | The layout rule (unit); screenshots of home, editor, join, save and clean at phone portrait, phone landscape, tablet landscape and tablet portrait, with a probe that the tools are beside the picture on the wide ones and under it on the narrow ones | The screen's layout bounds; screenshots looked at | Phone AVD; tablet AVD | The operator's real tablet |
| PL-2 | The theme switches with the system setting (a pixel probe of the background in each); Material 3 components by inspection | The screen | Phone AVD | Taste |
| PL-3 | The release APK's permissions list holds no `android.permission.*` entry, and its manifest turns backup off (`allowBackup` false, extraction rules that exclude everything), so nothing of the app is copied to a cloud backup | `aapt2 dump` of the APK | This PC, in the gate | |
| PL-4 | An editor session and a join session each survive `recreate()` and a killed process (`am kill` after backgrounding) with the document, the undo history and the screen intact | The restored state and the export after restore | Phone AVD | |
| PL-5 | The APK's manifest values; one end-to-end pass (open by share, edit, save, clean) on the Android 10 emulator | `aapt2 dump badging`; the saved files | This PC; Android 10 AVD | Android 11 to 15 |

A lint run for calls that Android 10 lacks (`NewApi`) covers the pure modules, which
compile against a full JDK: in the gate if it fits the time, otherwise a release check.

**Inspections** (by the orchestrator, recorded in the closeout with the screenshots
used): a saved picture shared into a second app on the emulator; every screen at the four window sizes in light and dark; a real photo's export
at 100% beside the screen for ED-7; text legibility on busy pictures; the share sheet on
an emulator showing both targets; the empty-space preview on public-domain screenshots.
By the stranger's-eyes pass: the whole of §1 "What the user gets" on the release build.

**What cannot be verified here** is listed in §1, "Non-goals and gaps".

**The gate** is `node scripts/gate.mjs`: `plans-check --unowned`, the module dependency
check, every JVM unit test, the debug and release builds, the permissions check on the
release APK, and the device suite on the phone AVD (the gate starts the emulator if it is
not running and stops the one it started). Its output keeps every line that qualifies a
pass: a skipped case, a retry, a suite that did not run because no device answered.

**Release checks** outside the gate, each by its command:

| Check | Command (built by T00 unless noted) |
|---|---|
| The device suite's smoke subset on the tablet emulator | `node scripts/device-suite.mjs --avd tablet --smoke` |
| The end-to-end pass on the Android 10 emulator | `node scripts/device-suite.mjs --avd api29 --smoke` |
| The phone suite: PF-1, PF-3, and OUT-4 and OUT-5 on the real photos | `node scripts/device-suite.mjs --phone` (skips, saying so, when the phone or the photo folder is absent; then those checks go on the operator's checklist) |
| The release file: signed with the release key, version 1.0.0, no permissions, installs over itself | `node tools/release-check.mjs docs/release/photo-bench-1.0.0.apk` (T12) |

The operator's test photos are read from the folder named in the environment variable
`PHOTO_BENCH_TEST_PHOTOS` or in the ignored file `local.test.properties`; they are pushed
to a device only by the phone suite, deleted from it afterwards, and never enter the
tree, a report that leaves the machine, or a tracked file (the brief, section 5).

## 7. What is agreed

Approved by the operator on 2026-12-17 (tag `photo-bench-design-1`). The rows below
change only with the operator's approval. Everything else in this file is a starting value: the build may
change it and records why in the decision log (§9).

| Id | Agreed | Where |
|---|---|---|
| A1 | The user gets what the six headings (seven since v1.4, DC-06; eight since v1.6, DC-07) of §1 "What the user gets" name; the detail under each is a starting value | §1 |
| A2 | The requirements IN-1 to PL-5 as worded in §1, which are the brief's with five additions marked **(design)**: unsupported types are refused with a message (IN-4); content credentials and gain-map data are removed as metadata (OUT-4); a cleaned copy of a picture stored sideways keeps its orientation field and nothing else (OUT-5); what process death restores (PL-4); targetSdk written as 36 (PL-5). The numbers and methods in §5 and §6 are targets, not part of this row | §1 |
| A2b | **(v1.1, DC-01)** The requirements ED-8, ED-9, JN-8, OUT-7 and OUT-8 as worded in §1 | §1 |
| A2c | **(v1.2, DC-02)** The requirements ED-10, ED-11 and JN-9 as worded in §1, and the v1.2 notes on JN-6 and JN-8 | §1 |
| A2d | **(v1.3, DC-04)** The requirements ED-12 and ED-13 as worded in §1, and the v1.3 notes on OUT-7 and JN-9 | §1 |
| A2e | **(v1.4, DC-06)** The requirements GL-1 to GL-8 as worded in §1 | §1 |
| A2f | **(v1.6, DC-07)** The requirements BL-1 to BL-8 as worded in §1, with three additions marked **(design)**: a Length slider for Oval and Bar (BL-3); Solid areas above the other effects and marks above every area (BL-7); the line saying that only Solid is sure to hide a thing (BL-7). The numbers and methods in §5 and §15 are targets, not part of this row | §1 |
| A3 | The non-goals stay non-goals: no Ultra HDR output, no filters or adjustments, no shapes beyond arrows, lines and (DC-01) circles, no layers or stickers, no keep-metadata option, no RAW, GIF animation or video, no batch editing apart from OUT-5, no Play Store, cloud or network, no "Edit with" or "Open with"; **(DC-06)** the gallery's limits in §1 (one folder and its subfolders, no video, no thumbnail kept on disk, no delete, move, rename or Share of an original); **(DC-07)** the blur tool's limits in §1 (no brush, no soft edge, no inverse blur, no detection of faces or text, no motion blur, nothing done to marks, no reshaping of a freehand outline, no see-through Solid, no blur on the join screen or in the gallery); **(DC-08, accepted by the operator 2026-12-24)** seven limits of the blur tool in version 1.6.0, each a finding the reviewer marked as leaving a commitment unmet: (1) in a file that was resized, straightened or joined, the pixels just outside a Solid's edge can hold an average of what lies just under that edge (BL-7 as D-48 reads it; D-50); (2) two Solids that overlap by less than about a sixth of a pixel along a very long, nearly upright edge can show a thin line of the picture between them (BL-7); (3) a join's blur can differ if its reduced copy is rebuilt at another window size between two saves (BL-6, BL-8); (4) a shape placed after an unlocked resize starts stretched (BL-3) and (5) its rotate handle lags the finger (BL-4); (6) a tap in the hollow of a narrow outline leaves it selected (BL-2, BL-4); (7) a freehand area drawn under the Size slider's floor cannot be made smaller than it was drawn (BL-4) | §1; DC-08 |
| A4 | Kotlin, Jetpack Compose with Material 3, and AndroidX, built with the Gradle wrapper; no NDK | §2 |
| A5 | Third-party libraries shipped in the app: none. Adding one (Apache-2.0 or MIT only) changes this row. Test-only tools that never ship: JUnit 4 (EPL-1.0) and Hamcrest (BSD-3-Clause), which the AndroidX test runner needs | §2 |
| A6 | An edit is a description applied to the original, never a change to pixels until the save; the screen and the saved file are drawn by the same code; crop, rotate, flip and straighten are one geometry | §3.1 |
| A7 | Private by construction: originals are never modified, saves go only through MediaStore to `Pictures/Photo Bench/`, every saved file passes through the metadata stripper, and nothing in the app can reach the network | §1, §3 |
| A8 | Devices: the run may install its own builds on the operator's Pixel 9 Pro XL and tablet when they are connected, changes no setting and no other app on them, and never touches the old Pixel XL | the brief, section 5 |
| A9 | The operator's test photos never enter the repository, a tracked file, a review packet or a report that leaves the machine; the signing keystore and its passwords live outside the repository | the brief, sections 5 and 7 |
| A10 | Delivery: a private GitHub repository `highsierralabs/Photo_Bench`, pushed at milestones and at the release; nothing public; no licence file; a signed release APK committed at `docs/release/photo-bench-1.0.0.apk`; **(DC-01)** version 1.1 at `docs/release/photo-bench-1.1.0.apk`, signed with the same key, beside the 1.0.0 file, committed and pushed when built; **(DC-02)** version 1.2 at `docs/release/photo-bench-1.2.0.apk` on the same terms; **(DC-04)** version 1.3 at `docs/release/photo-bench-1.3.0.apk` on the same terms; **(DC-05, 2026-12-19)** the repository public on GitHub under the MIT License (`LICENSE`, Copyright (c) 2026 Kris E. Granholm), from version 1.3.4, whose help screen names the maker and the source address in plain text and shows the licence; the earlier words "private", "nothing public" and "no licence file" no longer hold; **(DC-06)** version 1.4 at `docs/release/photo-bench-1.4.0.apk` on the same terms, pushed to the public repository at the release; **(DC-07)** version 1.6 at `docs/release/photo-bench-1.6.0.apk`, signed with the same key: each finished unit committed locally during the build, nothing pushed until the operator's answer at the checkpoint (A12), then the tag and the push to the public repository | the brief, sections 2 and 7; DC-05; DC-06; DC-07 |
| A11 | Full mode. Review: one round and one confirmation, and one more repair and confirmation held for a blocker; every pass counted. Ceiling: none named. Check budget: the skill's full-mode figures. **(DC-01)** Version 1.1 gets the same count of its own, on what changed since `photo-bench-v1.0.0`; **(DC-02)** version 1.2 likewise, on what changed since `photo-bench-v1.1.0`; **(DC-03)** plus one more repair and its confirmation, for the loupe detail race only; **(DC-04)** version 1.3 gets the same count of its own (one round, one confirmation, one reserve), on what changed since `photo-bench-v1.2.0`; **(DC-06)** version 1.4 likewise (one round, one confirmation, one reserve, by Codex Astra), on what changed since `photo-bench-v1.3.4`, after a stranger's pass on the release build; **(DC-07)** version 1.6 likewise: full mode, one round, one confirmation and one reserve, by Codex Astra, on what changed since `photo-bench-v1.5.0`, after a stranger's pass and the polish task; no ceiling; the check budget's full-mode figures, except that the gate, which has run 15 to 19 minutes since 1.4, is held under 20 | the brief, section 2; DC-07 |
| A12 | **(v1.6, DC-07)** A checkpoint before the release: the operator tries the signed 1.6.0 candidate on their phone, and the tag and the push wait for their answer (§15.4) | DC-07 |

## 8. Task decomposition

| Task | Plan | Owns | Needs |
|---|---|---|---|
| T00 | `plans/T00-foundation.md` | The Gradle build (root files, `gradle/**`, every module's `build.gradle.kts`), `core/model/**`, `contracts/**`, `testing/**`, `scripts/**` | |
| T01 | `plans/T01-geometry.md` | `core/geometry/src/**` | T00 |
| T02 | `plans/T02-meta.md` | `core/meta/src/**` | T00 |
| T03 | `plans/T03-join-layout.md` | `core/join/src/**` | T00 |
| T04 | `plans/T04-imaging.md` | `imaging/src/**` | T00 |
| T05 | `plans/T05-editor.md` | `feature/editor/src/**` | T00, T01, T04 |
| T06 | `plans/T06-markup.md` | `feature/markup/src/**` | T00, T04 |
| T07 | `plans/T07-join-screen.md` | `feature/join/src/**` | T00, T03, T04 |
| T08 | `plans/T08-save.md` | `feature/save/src/**` | T00, T04 |
| T09 | `plans/T09-clean.md` | `feature/clean/src/**` | T00, T02, T04 |
| T10 | `plans/T10-integration.md` | `app/src/**`, `app/proguard-rules.pro` | T01 to T09 |
| T11 | `plans/T11-polish.md` | Its plan only | T10 |
| T12 | `plans/T12-release.md` | `README.md`, `docs/BUILD.md`, `docs/screenshots/**`, `docs/release/**`, `THIRD_PARTY_NOTICES.md`, `tools/**` | T11 |
| T13 | `plans/T13-ui-common.md` | `ui/common/src/**`, `testing-ui/src/**` | T00 |
| T14 | `plans/T14-gallery.md` | **(v1.4)** `feature/gallery/src/**` | T00, T13 |
| T15 | `plans/T15-blur.md` | **(v1.6)** `feature/blur/src/**` | T00, T04, T13 |

T13 was cut out of T00 on 2026-12-17, after the approval, so the foundation finishes
sooner (D-20). Order: `T00 -> T01, T02, T03, T04, T13 (in parallel) -> T05, T06, T07,
T08, T09 (in parallel) -> T10 -> the stranger's-eyes pass -> T11 -> review round 1 -> one batch of repairs ->
the confirmation -> T12`.

Why the parallel waves are safe: every task has a Gradle module of its own and writes
only its `src/` folder; the build files and the contracts belong to T00 and are frozen;
a feature is seen alone through a debug host activity in its own test APK, whose package
name differs from every sibling's, so several can be installed on one emulator at once.
The per-task check builds into a build folder of its own (`.tmp/<task>/b`) so two
Gradle runs never write the same output `[I]`; if that proves unworkable in T00, the
fallback is Gradle's own lock, which makes the checks take turns. The emulator is
started by the orchestrator and shared; device cases take a lease on it in turn, since
two tasks cannot hold the screen at once; the operator's phone is used by one agent at a
time, through `scripts/device.mjs`, which refuses any device that is not an emulator or
the Pixel 9 Pro XL.

## 9. Decision log

| Id | Decision | Why, and what lost |
|---|---|---|
| D-01 | One document, drawn by one painter for screen and file | ED-7 by construction. Lost: applying each edit to a working bitmap, which is simpler but degrades with every step, cannot keep full resolution in memory twice, and makes undo a pile of bitmaps |
| D-02 | One `Geometry` value, not a list of operations | The brief asks for straighten to share one geometry with crop; a list would need replaying and makes "re-crop" ambiguous. Lost: arbitrary operation history, which undo over whole documents gives anyway |
| D-03 | Marks carry a matrix into source space | Marks follow the picture through later geometry and scale with the export. Lost: marks in screen space, which drift when the crop changes |
| D-04 | A join is a picture source, not a flattened file | No 200 MB temporary file, and the join stays editable when the user goes back. Lost: rendering the join once to a cache file, kept as the fallback if a painted join proves too slow to preview |
| D-05 | The stripper is container surgery in pure Kotlin, and every saved file passes through it | "Not re-encoded" by construction; one enforcement point for OUT-4. Lost: relying on `Bitmap.compress` to write nothing, which is the platform's business and differs by version |
| D-06 | The size search saves the encode it measured | "Never larger than the target" by construction, even if size were not monotonic in quality |
| D-07 | A cleaned copy of a sideways-stored picture keeps the orientation field alone | The alternatives break a stronger promise: dropping it makes the copy open sideways; turning the pixels means re-encoding (or a lossless transform that rewrites the scan data and can trim edge blocks). Put to the operator in A2 |
| D-08 | Content credentials (C2PA, in APP11) and ISO 21496-1 gain-map metadata are removed | Both were found in every test photo `[O]`; they describe the capture and the device. Put to the operator in A2 |
| D-09 | One Gradle module per task | Parallel executors cannot break each other's compile, and the dependency rules are enforced by the build. Lost: a single `app` module with packages, which is less ceremony but one half-written file stops every sibling |
| D-10 | Libraries held at the newest versions that compile against platform 36.1 | The brief fixes the platform; the alternative, installing platform 37 and compiling against it with a plugin that predates it, adds an unknown for no feature the app needs |
| D-11 | No dependency lockfile | Exact pins in the catalog; no dynamic versions; a lockfile for fourteen modules is upkeep without a benefit here |
| D-12 | Hand-written navigation and a hand-written session codec | Five screens and a small document do not need a navigation or a serialization library, and the brief prefers none |
| D-13 | "Remove metadata" as an activity alias with its own label and filter | One activity, two share targets; the alias tells the app which was chosen `[I]`, checked on the emulator in T10 |
| D-14 | Opened pictures are copied into the session's folder under the app's no-backup files directory (not the cache, which the system may clear while the app is in the background) | A share grant ends with the task; the copy makes the full-resolution save and process-death restore independent of the sending app. Cost: one copy of each original (a few MB) until the session is cleaned up |
| D-15 | A fixed neutral colour scheme, not wallpaper colours | See §5 |
| D-16 | The Android 10 emulator and the tablet emulator are release checks, not gate members | The gate's time budget; one engine in the gate, the others for a smoke pass |
| D-17 | 2026-12-17. JN-1 for counts that fill no listed layout (5, 7, 8): a grid is offered when no row of it would be wholly empty; an empty slot is background in fill and fit; in tight mode the pictures are spread over the rows as evenly as they go (7 in a 3x3 is 3, 2, 2), so there is no empty slot and a lone picture in a row happens only when it cannot be avoided (amended the same evening after the first render, where a lone seventh picture filled three quarters of the join). Nine pictures at most | The brief lists layouts by shape and says the screen offers "the layouts that fit"; it did not foresee these counts. Lost: refusing 5, 7 and 8, which a user would meet as a wall |
| D-18 | 2026-12-17. The reading of ED-4 the checks test: an automatic crop becomes the largest upright rectangle (largest area under Free, the largest of the preset's aspect otherwise); a crop made by hand is kept while it fits and shrunk about its own centre with its own aspect when it does not, never replaced | The literal reading would throw away a crop the user had just made. `Geometry` records whether the crop is automatic |
| D-19 | 2026-12-17. The reading of OUT-5's exception: "stored sideways" is any EXIF orientation other than 1, so upside-down and mirrored pictures keep the orientation field too | The purpose approved in D-07 is that the copy opens as the original did; dropping orientation 3 would open the copy upside down |
| D-20 | 2026-12-17. The shared UI is cut out of T00 into T13, with a `testing-ui` module so that `testing`, and through it `imaging`, never compiles a half-written `ui/common` | The foundation's planner put T00 at more than ten hours; everything the first wave needs is in the part that stays |
| D-21 | 2026-12-17. `imaging` reaches the stripper, the join layout and the mark painter through interfaces in the contracts | It is built in the same wave as the modules that implement them |
| D-22 | 2026-12-17. Android backup is off for the app | "No cloud" has to hold for the session files and preferences too, not only for the network permission |
| D-23 | 2026-12-17. The JFIF header is rewritten without its optional thumbnail when cleaning | OUT-4 forbids embedded thumbnails; the scan data is untouched |
| D-24 | 2026-12-17. No icon library: `ui/common` carries one hand-drawn vector icon set | Material 3 1.4.0 no longer brings the Material icons, and A5 allows no addition for them |
| D-25 | 2026-12-17. Marks behave as paint on the picture: a later flip mirrors text and an unlocked resize stretches marks, exactly as the saved file shows | D-03; the alternative, marks that ignore later geometry, breaks ED-7 |
| D-27 | 2026-12-17. No whole encoded file is held in memory: the stripper, the export result and the saver pass files or streams | A 50 MP PNG is 30 to 67 MB and the emulator's Java heap limit is 192 MB (§2.2) |
| D-28 | 2026-12-17. The app writes the session file, from the state the editor and the join screen expose | One writer; the screens stay free of storage |
| D-29 | 2026-12-17. PF-3 after the first measurement on the phone (debug builds, 120 Hz, a 50 MP photo: crop drag median 8 ms; straighten median 9, 95th percentile 17; freehand median 11). The target of §5 is not moved. The two gestures over it go to their owners as performance work before the review (the picture should not be repainted for every frame of a freehand stroke; the straighten drag's per-frame work), and are measured again; the figures that count for the release are taken the same way and reported as they are | A target missed by 1 to 3 ms on a debug build is not a visible lag, but loosening it on the first reading would be relaxing a check to pass. Whether the commitment (the preview keeps up with the finger) holds is judged from the figures and, on the release build, by the operator's hand |
| D-30 | 2026-12-17. PF-3 is judged on non-debuggable builds, which is what a user installs; the debug figures of D-29 are an upper bound. Measured that way on the phone the same evening, all three gestures are inside the target (medians 7 to 8 ms, 95th percentiles 10 to 11), so no performance work is ordered. The target itself did not move | A debuggable build costs Compose and the runtime a large and known overhead; the first reading was of the wrong build, not of a slow product. Still not measured: the minified release APK itself (the benches run in the modules' test hosts), which stays with the operator's hand |
| D-31 | 2026-12-17. Mark widths and text sizes are whole numbers in units of the picture (one unit is 1/400 of the picture's long side), not screen sizes captured through the zoom at the moment of drawing | The stranger's pass found the number changing with the window (12 became 13.9 after a rotation). A size that belongs to the picture reads the same everywhere and gives marks of one weight across the picture. Cost: a stroke drawn while zoomed in looks thicker on screen than one drawn at fit. This replaces the sentence of D-03's note on sizes |
| D-32 | 2026-12-17. A join whose layout has empty slots starts in tight mode; a picture that arrives without a name (the Photo Picker hides file names and gives a bare number) is saved as `Photo_<date>_<time>` with its suffix; the size limit is not remembered from one picture to the next, the format and quality are | The stranger's pass: a seven-picture join saved a third white; saves named `281_edited.jpg`; a 30 KB limit followed the user to the next picture. OUT-2 asks for the format choice to be remembered, OUT-5 for the original's name to be kept, which still holds whenever the system gives one |
| D-33 | 2026-12-18. `EditDoc.sourceToOutput()` maps the crop exactly onto the rounded output rectangle (scale `out / crop` per axis) instead of applying the raw resize factors; its signature is unchanged. Each halving of a decoded bitmap is an exact 2x2 mean into `ceil(w/2) x ceil(h/2)` with the edge pixel repeated past an odd side, and a picture is clipped to its own rectangle when drawn (the first repair, a halving at the real ratio, aliased one-pixel detail and was replaced). A quarter turn swaps the two resize factors | Review round 1 and its repairs: with the raw factors a picture stopped a fraction of a pixel short of a size that had rounded up, so the file's last row or column was a blend with the background; an odd side lost a whole pixel at each halving; a turn after an unlocked resize squeezed the picture. Lost: the scale shown as a percentage is exact only to the rounding of the size, which is what the size fields already showed |
| D-34 | 2026-12-18. Two findings of review round 1 are kept as limits, not repaired. The size search stays a bisection (at most seven encodes): on a picture whose JPEG size does not rise with quality it can settle below the highest quality that fits, or offer a downscale where some untried quality would have fitted; the file is never over the target and what is shown is what is saved. A finished save sheet is not brought back after process death; the editor, its history and the saved file are | The reviewer's cases for the first were near-flat synthetic stripes, and no photograph was shown to behave so; a search that cannot miss needs every quality encoded (61 encodes of up to a second each at 50 MP). For the second nothing is lost. Both are listed in `docs/BUILD.md` |
| D-35 | 2026-12-18. PF-3 at the release: on the phone, with non-debuggable test builds and a 50 MP photo, the straighten drag's median frame read 10 ms in both final runs (95th percentile 11 to 12 ms, no frame over 28 ms), over the §5 target of 8.3 ms; the crop drag read 9 ms in one run and 6 in the other, freehand 8 in both; on a 12 MP picture all three are inside (6 to 7 ms). The target is not moved and the phone suite's verdict for that case is reported as it printed, FAIL. The release is not held for it | The commitment (PF-3: the preview keeps up with the finger, no visible lag, no freeze) is judged met by these figures: every gesture runs at about 100 frames a second or better in the median and no frame took longer than 36 ms. The same case read 8 ms on the evening of 2026-12-17 on an earlier tree, so either the last tasks cost it 2 ms or the reading sits on the edge of a one-millisecond bucket; which was not established. A performance change now would reopen a product that has had its last review round. Lost: a release whose every target is met. The operator's hand on a 50 MP photo is the check that counts, and it is first on the checklist |
| D-36 | 2026-12-18 (v1.1). "Reset crop" in Crop & turn keeps every mark where it is on the picture; a text mark also comes back upright and unmirrored at its own size. Lines, arrows, freehand and circles stay paint on the picture (D-25), and a flip or a turn still mirrors or turns text as D-25 says | The stranger's pass: a reset after a turn and a flip left earlier text sideways and mirrored, which no one asking for "reset the crop" wants. Only the reset is the exception to D-25 |
| D-37 | 2026-12-18 (v1.1). The metadata viewer shows what the app is given. Android (MediaProvider) zeroes a picture's GPS values in the copy it gives an app without ACCESS_MEDIA_LOCATION, through the Photo Picker and through a share alike. It also blanks a whole XMP packet it cannot parse, or only its `exif:GPS*` elements. Where the viewer sees such zeroed values it says the location is in the file but Android hides it from apps, and it calls a blanked packet blanked, not empty. The coordinates of OUT-8 are shown when the app is given them. No permission is added | Seen on the emulator (`.tmp/PICK/`, the session copies pulled with `run-as`): 17 GPS bytes zeroed, the length unchanged, camera and dates intact. MediaProvider's `XmpDataParser` source shows the two XMP rules. Adding ACCESS_MEDIA_LOCATION (a runtime permission, with `MediaStore.setRequireOriginal`) would break PL-3 as agreed, and whether it lifts redaction for picker URIs was not checked: that choice is the operator's. Cleaned copies are not affected: the location is removed either way |
| D-38 | 2026-12-18 (v1.2). The loupe's first-draw frames are a limit, not repaired further. On the emulator (software GPU) the first draw under the loupe's circular mask compiles GPU programs: after two repairs (T13's mask layer and warm-up, then the hosts' `primeLoupe`) a crop-handle drag reads median 21 ms and p95 32 to 113 ms, as in v1.1, but a max of 150 to 200 ms against v1.1's 48; the first opening of Crop & turn in a process takes one frame of about 400 ms; the first lift of a join cut in a process one frame of 200 to 265 ms. A held join seam drag reads 24 to 35 ms at worst | Two failed repairs to one behaviour mean reconsidering, not a third patch (the skill's rule). Every figure is from the emulator, whose GPU is software; programs a real GPU compiles once are cached by the platform across launches `[M]`, and the phone, the device PF-3 is judged on, was not attached. The phone suite's PF-3 case and the operator's hand are the check; the closeout's checklist names it. Lost: a release whose emulator benches match v1.1's max frame |
| D-39 | 2026-12-18 (v1.2). In a Fill grid the checkmark keeps the cut line where the shade ended and shows no shaded or hidden pixel (review finding 1). To do so it fixes the window's far edge too: the part of the picture Fill was hiding beyond that edge becomes a trim (405 px of a 2000 px picture in the reviewer's case), which shows only if the join is later switched to Fit, Tight, a row or a column. The grid's cell shape is still worked out from every picture's trimmed size (JN-3, `core/join`), so after a cut the cut picture is scaled to the new shape and loses part of its unshaded area across the other axis (measured: 40.5% of the height for four 1000x1000 pictures cut 500 px from the right, 11.3% in the test grid, under 1% in the reviewer's two other cases), and the other cells' centre crops move. Fit, Tight, rows and columns are exact. Left as a limit after two repairs; the orchestrator kept this behaviour rather than return to the reviewed one, where hidden content came into view on the far side (the stranger's finding) | Exact Fill cuts need cell shapes that do not follow the trims, a change to `core/join` and the model (an optional `JoinDoc.cellAspect`, written in T07's plan §11), which is design work after the last review round: the next step offered to the operator. Lost: in Fill only, a checkmark whose result is exactly the shade's complement and that touches no other edge |
| D-40 | 2026-12-20 (v1.5). An optional second colour style, Pastel, beside the neutral one of D-15, chosen with a palette button on the home and kept on the phone; each style has a light and a dark scheme and the system's setting still chooses between them (PL-2). Pastel is the neutral design with colour (lavender, mint and peach by role; `plans/T13-ui-common.md` M15 has the numbers): no layout, component or wording changes but the home's one button. The backdrop behind a picture stays the neutral grey in both pastel schemes, the surfaces take only a faint tint, and neutral remains the default. Still no wallpaper-based colour | The operator's request of 2026-12-20: dark mode "works fine" but is "a little too monochromatic"; "not a ui redesign, but a pair of light and dark themes that use pastels for the current design". The theme is a starting value of §5, not a row of §7. D-15's reason is kept for the one surface a picture is judged against. Lost: nothing for a user who never opens the menu |
| D-26 | 2026-12-17. Tap-to-swap on the join screen is tap a cell, Swap, tap another | A plain tap already selects a cell for its four-edge crop (JN-6) |
| D-41 | 2026-12-23 (v1.6). The blur tool's areas are a list of their own in the document (`EditDoc.covers`), not a kind of mark, and are painted by `imaging`, not by the mark painter | The mark painter is handed a canvas and cannot read the pixels under it, which a blur needs; a new kind in the sealed `Mark` type would reach into every `when` of the markup tool. Lost: one drawing order shared with marks (D-43) |
| D-42 | 2026-12-23 (v1.6). **Incomplete as first written; see D-48: the picture a tile is made from now has the Solids painted in.** An effect is worked out once on a small grid in the area's own frame (an "effect tile"), from a reduced copy of the whole picture, and that one tile is drawn under the picture's matrix on the screen, in Preview, in the loupe and in the saved file | BL-6 by construction: the grid depends on the area and its strength, never on what is being drawn to, so the file cannot show another blur than the screen did; and the cost does not grow with a 50 MP picture. The prototype (§15.1) put the tile within about one colour level of a true Gaussian of the full-size picture. Lost: filtering the full-size pixels at the save, which would hold a second full-size bitmap (256 MB at the cap) and could differ from the screen |
| D-43 | 2026-12-23 (v1.6). **The order stands; its reason was half the story; see D-48.** Drawing order: the picture, then the blurred, pixelated and frosted areas in the order made, then the Solid areas, then the marks | A tile is made from the picture alone, so a blur drawn over a Solid area would bring back, blurred, what the Solid had hidden; Solid on top can only hide more. Marks stay above so that a label can sit on a cover, and because a tile cannot blur a mark. Lost: hiding a mark by covering it (delete the mark instead; the screen shows it is still there). Put to the operator in A2f |
| D-44 | 2026-12-23 (v1.6). A strength is a share of the picture's long side, not a number of screen pixels, and the weakest setting was raised after the prototype's pictures were looked at (§5, §15.1) | As D-31 for mark sizes. Lost: a setting so light that it only softens |
| D-45 | 2026-12-23 (v1.6). The session format stays at version 1; the areas are a new field that an older file simply lacks | As the circle in 1.1. A session written by 1.6 and read by an older build would lose its areas, which only a downgrade could meet |
| D-49 | 2026-12-23 (v1.6). In the picture a tile is made from, a Solid's colour goes 4 reduced pixels past its outline, not 2. **Built: T04 M13.5, `ff1daa5`** (the constant `SolidPaint.GROW`; this row was written before it was built) | T04's measurement on large JPEGs (`f035fa9`), the 3072 x 4096 rows of which the orchestrator's own run reproduced to the pixel count: where the JPEG decoder itself halves a picture (a long side of exactly 4,096 px), a base pixel is 4 source px and a 4:2:0 colour block is 16, so a growth of 2 covers half a block. There, with a saturated colour hidden, the painted base was off the page with nothing hidden in 952 px (red) and 568 (blue) by at most 2 levels, and a finished Gaussian at strength 100 in 204 px on the screen and 865 of 884,452 in the export by 1 level; for blue that 1 level was shown not to be hidden colour (the picture equals one made from a page that never had the patch), for red it was not settled. At 3072 x 4080 and 6144 x 8160, the operator's photographs' sizes, every row was exactly equal at 2; a growth of 4 gave 0 in every row T04 ran. So this closes a margin of 1 level on one shape, far under what the file's own visible pixels carry (10 to 22 levels at 4 px from a Solid's edge, with no area on the picture at all); it is not the repair of a fault anyone could see. Chosen because D-48's rule is "never", an exact rule is one a release check can assert, and the cost is not visible: a blur right beside a Solid shows a little more of the Solid's colour. Lost: nothing a user would notice. T04 did not recommend for or against. As built, by the orchestrator's own run of the release set at `ff1daa5` (22:55 to 22:58 on 2026-12-23): all 90 rows equal to the page with nothing hidden, px for px, the six rows that differed at 2 among them. Not shown: a join of large JPEGs (a cell its decoder reduces, then the join's two filtered draws, may reach past 4; inferred by T04, not measured), a real photograph, a quality other than 92 |
| D-50 | 2026-12-24 (v1.6, after review round 1 and its confirmation). **In a saved file a Solid is filled twice, smooth and then in whole pixels; on the screen and in a region once, smooth, as design 6 had it. Resampling's fringe beside a Solid is a known limit of 1.6, put before the operator, not repaired** | Finding 1 of the review, confirmed on a device: two Solids that overlap slightly, each filled with anti-aliasing, left the picture showing in the pixels of their seam (16 levels on the reviewer's pair, up to 139 on a turned one), against BL-7's own words. A second, not anti-aliased fill of every Solid, last, makes a pixel whose centre is inside any Solid that Solid's colour exactly (`CoverPainter.drawSolid(..., forFile)`, true from `Exporter` alone), to within the rasterizer's own rounding: 0.02 px on ordinary shapes, up to 0.075 px along an edge 5,800 px long and nearly upright (measured after the reserve round predicted it: where two such Solids overlap by less than about a sixth of a pixel, 390 seam pixels still show up to 143 levels of the page). A rim of 1/16 px that covered those went out with the growth, and the review count was used up before the measurement: a known limit. It is kept off the screen because there it closed a real gap between two Solids seen from afar, so that the screen showed as covered what the file leaves in sight (the confirmation round's R2): the screen may show less covered than the file holds, never more. Finding 2, also confirmed: a picture that is reduced, enlarged, straightened or joined is resampled before a Solid is painted, so the pixels just outside the Solid's edge hold an average that includes what lies just under the edge: about one and a half of the pixels the picture is drawn from, which is a pixel or two of the file when a picture is reduced or straightened and more, in proportion, when a picture or a join's cell is enlarged (the reserve round calculates 8.5 px beside a cell enlarged 32 times; a file of unchanged size is still resampled when a join scales a cell) (lossless pages, saved PNG: 28 levels half a pixel out on the reviewer's example; 171 levels, 1.7 px out, at 150%; none in a file at its own size, unturned). Growing the Solid by the resampling's reach was built, made single pictures exact, and was taken out: the confirmation found that a join gave every Solid its farthest cell's reach (about 48 px beside a small picture enlarged 32 times), that the reach could be under the truth for one decode, and that the growth's stroke painted a line along an outline that retraces itself; an earlier form had grown the Solid on the screen by 4 to 5 px. Two repairs and then new defects: by this build's rule the approach is reconsidered, not patched a third time. Lost: exactness beside a Solid in a resampled file. The repair that is right paints the Solids into each picture before it is resampled, cell by cell (the way D-48 treats a tile's source): a design change for a later version |
| D-51 | 2026-12-24 (v1.6, DC-08). Version 1.6.0 is released with seven limits the operator accepted, and locally: tagged, not pushed | The review count of A11 was used up (one round, its confirmation, the reserve) with seven findings marked COMMITMENT left unrepaired; the run judged none to block and put them to the operator with the candidate (the run log's DC-08 has each with its evidence). Asked whether to accept them, to have the Solid fringe repaired first under a new count, or to hold, the operator chose "Accept all as limits (Recommended)"; asked what next after trying the candidate, "Release locally, no push". So A3 names the seven, A10's push waits for the operator's word, and the repair of the fringe (Solids painted into each picture before it is resampled) is for a later version |
| D-48 | 2026-12-23 (v1.6), 20:25. **D-42 and D-43 were incomplete, and the build that followed them leaks.** Decided: every tile is to be worked out from a picture in which every Solid area of the document is already painted, each reduced pixel a Solid touches taking its colour entirely, and a tile is never to outlive a change to a Solid. The drawing order of D-43 stands. **Not yet built when this was written** (T04 M13.4 ordered; §15.2 still describes the tree as it is, and is brought up to date only when the repair is committed and seen to pass). **Built since: T04 M13.4, `7aab08e`**, and §15.2 now describes it. Seen: its leak case failed on the tree before it (beside a Solid, in the PNG, 103,052 of 123,996 px darker than the Solid's colour allows under Frosted, 48,062 of 218,227 under Pixelate, 91,162 of 228,702 under Gaussian, and the same through the screen's paint and a region render) and passes after, in the executor's run and in the orchestrator's own (JVM 66 of 66, device 17 of 17); in the app, on a release build of that commit, the stranger's session that had shown 1,165 pure black pixels beside a Solid shows none, and in the middle of the Solid's height nothing off a mix of white and the Solid's colour under Pixelate or Gaussian. **Still open when this was added:** the leak case had run on PNG pages only and its strengths were not recorded (JPEG pages of four sizes and strengths 1, 50 and 100 were being run); in the app's scene the two ends of the Solid lie beside black that is not hidden, so what is left there, and a small residue under Frosted at strength 99, were not told apart from an honest blur of what can be seen. **Lost:** dragging a Solid beside a blur now rebuilds the blur's tile (10 to 15 ms a frame on the emulator at 50 MP, against 4 to 7 for dragging an area before; T04's figures, not a phone's) | D-43 reasoned that a tile made from the picture alone, drawn over a Solid, would bring back what the Solid hid, and put Solids on top. It did not follow the same fact the other way: a tile made from the picture alone carries what is under a Solid out past the Solid's edge, into the part of a blur that lies beside it. The stranger's pass found it on the release build of `044c6cf`; the orchestrator ran the stranger's session again (20:22): a 65 x 70 px patch of margin, 4,550 of 4,550 white in the original, held 1,165 pure black pixels beside a Solid under a Frosted area, 242 greys under a Gaussian, 1,750 dark grey under Pixelate; inside the Solid 12,800 of 12,800 were its colour. BL-7's sentences hold to the letter and its meaning ("a covered area is covered") does not, and the tool's line "Only Solid is sure to hide it" is untrue there: it blocks the release. Not a change to §7: A2f's order (Solid above the other effects, marks above all) is kept. Not shown: that covered text can be read back from the leak (not tried) |
| D-47 | 2026-12-23 (v1.6). The frost scatters a softened copy of the picture, not the picture itself: the grid is blurred by a Gaussian of 0.75 of the reach before each grain takes the value of a cell a random step away (T04 M13.3) | Seen in the app's first stills: at strength 50 the plain scatter left a drawn face recognisable, eyes and mouth as clusters of speckle, where Gaussian and Pixelate at 50 hid it; a scatter keeps the picture's own contrast at each place and the eye reads through it as through a dither. A softening of 0.5 still showed eye patches; at 0.75 the eyes are gone at 50 and a reddish patch remains where the mouth was. Judged by looking at one drawn face 300 px across and capitals 24 px tall on the emulator, not on a photograph. Lost: grain in the middle of an evenly coloured patch, which nearly vanishes; and the time of a whole-picture frost tile read 23.1 ms against 15 to 19 before, on a busier machine, so whether it got slower is not established |
| D-46 | 2026-12-23 (v1.6). The tool is a module of its own, `feature/blur` (T15), not part of `feature/markup` | It can be built beside the painter's work and seen alone in its debug host; markup's interaction file is already 1,200 lines. Lost: sharing markup's handle code, which a feature may not import anyway (§3.2) |

## 10. Open risks

| Risk | Mitigation |
|---|---|
| Memory on 50 MP pictures | Prototyped first (§2.2): 350 MB peak against 1.15 GB held. One full-size source and one full-size output at a time; sources decoded at the scale the output needs; the cap. T04's first milestone repeats the measurement inside the real export |
| The platform writes Ultra HDR and its own EXIF when a bitmap keeps its gain map (§2.2) | The decode drops the gain map at once, and every saved file passes through the stripper; OUT-4's check reads the saved bytes |
| `connectedAndroidTest` installs on every attached device, which could include the off-limits Pixel XL | No script or agent calls it. Device tests are installed and run on one named target through `scripts/device.mjs`, which refuses any device that is not an emulator or the Pixel 9 Pro XL |
| WYSIWYG between a hardware-drawn screen and a software-drawn file (text metrics, filtering) | One painter and one set of draw calls; the ED-7 check compares the screen with the file; text is drawn as a path if the two disagree |
| Gesture conflicts in Compose (pinch-zoom against handle drags; seam handles against reordering) | The first milestones of T05 and T07 are the gestures, on the phone AVD, with the user-made cases first (short, slow, reversed, from an edge) |
| Parallel Gradle runs in one tree | Per-task build folders; fallback to taking turns (§8) |
| The phone is disconnected when its checks are due | Those checks move to the operator's closeout checklist, as the brief allows, and the closeout says which did not run |
| A library on the 36.1-compatible line has a defect fixed only in a version that needs platform 37 | Work round it in our code; raising the platform is a stack matter inside A4 and is logged |
| The Android 10 emulator behaves unlike the 36.1 ones (picker fallback, MediaStore pending rows) | Its smoke pass runs when T10 lands, not at the release |
| The pure modules compile against JDK 21 but run on Android 10: a JDK call that Android lacks passes every JVM test | The lint `NewApi` run over them; the Android 10 smoke pass goes through strip, layout and geometry |
| WebP container details (VP8X flags, the EXIF chunk form) are from memory | A device read-back with ExifInterface in T09's cases |
| The gate passes ten minutes once every feature has device cases | It prints its time; cases are merged or a suite moves to the release checks, and the plan says which |
| `am instrument` may force-stop the app between runs, which would wipe the saved state a process-death case needs | T10's first milestone proves a two-phase run with `--no-restart`; the fallback is a self-instrumenting test module, which is the orchestrator's to add |
| PF-3 is measured on debug builds inside the modules' debug hosts, so it is pessimistic and the release build stays unmeasured by a script | The stranger's-eyes pass and the operator's checklist use the release build |
| The share sheet does not show two targets for one app as expected | Checked on the emulator in T10's first milestone; the fallback is a second activity instead of an alias |
| **(v1.6)** Building an area's tile on every frame of a drag is too slow on the phone for a large area | T04's first 1.6 milestone times it inside the real painter on the emulator (the work is on the processor, which the emulator does show); the fallback is a coarser tile while the finger is down and the full one on release. The phone itself is the operator's checkpoint |
| **(v1.6)** The screen (a hardware canvas) and the file (a software canvas) scale a tile differently | BL-6's check compares the screen with the file; the prototype's worst case is the hard edge of a pixelate block, which differs only along the block edges |
| **(v1.6)** A tile kept in memory goes stale and the file shows an area from before a change | Tiles are keyed by the source and the area's whole value; one of the planted faults is a key that leaves the strength out. **Since D-48** a tile also depends on the document's Solids, and the key holds every one of them: with the old key planted on the repaired code, the screen, a region and the file were 95 to 255 levels from a fresh render after a Solid changed (T04 M13.4) |
| **(v1.6)** Another run's five emulators are on this PC and share its processor (as seen at 16:46 on 2026-12-23, when design 6 was written; at 22:29 they were gone, and when they went was not observed, so nothing after 16:46 may be put down to them: the run log's correction of 22:32) | Timing cases carry margins already; a gate member that fails on an untouched module is run again once and recorded as an incident. Count what is running at the time of a timing failure, from the process list, before blaming it |

## 11. Version 1.1

Asked for by the operator on 2026-12-18 after trying 1.0.0 by hand, and approved with
four answers the same morning (DC-01 in `docs/RUN_LOG.md`, with their words). Five
additions, ED-8, ED-9, JN-8, OUT-7 and OUT-8 in §1; nothing of 1.0 is taken away.
Everything above still holds; this section says only what is new and who builds it.

### 11.1 Design

- **Circle (ED-8).** A new `Mark.Circle` in `core/model`: centred on the mark-local
  origin, a radius in mark-local units, and a `filled` flag; colour and stroke width as
  every mark (D-31 units). Resizing changes the radius, not the affine, so the stroke
  keeps its width. Painted by `feature/markup`'s painter on screen and in the export alike
  (D-01). The session codec reads 1.0 sessions unchanged and round-trips circles.
- **Reset (ED-9).** A history step, not a wipe: the document pushed is the history's
  first value (for the editor, the `EditDoc` as opened, its source unchanged; for a join,
  the `JoinDoc` as first laid out). Equal to the current value means disabled. Nothing new
  in the contracts beyond what `History` already gives (its first value), unless T00 finds
  it must expose one.
- **Outer-end handles (JN-8).** `feature/join`'s handle placement gains a third kind,
  `END`, on the canvas's outer edges as JN-8 lists them, trimming that cell's edge through
  the same trim path as a seam handle (no new layout maths in `core/join`). The selected
  cell's four crop handles still take its place. Excluded from the back gesture like the
  others (AGENTS.md).
- **Rename (OUT-7).** The save sheet holds the name as text, prefilled from `saveFileName`
  (D-32); the suffix is shown beside the field. Refused characters: `/ \ : * ? " < > |`,
  control characters, a leading dot, and more than 120 characters. `MediaSaver` already
  takes the display name and returns the one stored; whether MediaStore numbers a taken
  name itself on API 29 and on 36 is checked by T08 and, if not, done in `imaging`'s saver
  (T04). The typed name is not restored after process death (PL-4's "text being typed").
- **Metadata viewer (OUT-8).** New value types in `core/model` (`MetaListing`: groups of
  labelled fields, each a label and a display string, plus present-only blocks with their
  byte size), produced by a pure lister in `core/meta` that walks the same containers the
  report walks (EXIF IFD0, Exif, GPS and Interop IFDs, IFD1's thumbnail as a block; XMP
  packets as text; IPTC IIM datasets; JPEG comments; PNG text chunks and `eXIf`; WebP
  `EXIF` and `XMP ` chunks). Values are formatted for reading (rationals as numbers, GPS
  as signed decimal degrees, known enums by name); an unknown tag is shown by number with
  its raw value, cut to a readable length. HEIC goes through ExifInterface in
  `feature/clean`. `MetaReport` stays "kinds only, never a value" (§4): the viewer is a
  second, separate type, so nothing that logs or tests a report can carry a value.
  The screen is a full-height sheet or page from the (i), scrollable, with the groups in
  a fixed order and empty groups left out.
- **Privacy of the viewer.** It reads only the session's stored copy. No value is written
  to a log, a session file, the clipboard or a check's output. Device and JVM cases use
  the fabricated metadata in `testing`; the phone suite may run the lister over the
  operator's photos and print, per file, only its name, its pixel size and counts of
  fields and blocks (the brief, section 5).

### 11.2 Tasks

The paths stay with the plans that own them (§8); each plan gets a "Version 1.1"
milestone, written by its executor before its first line of code. Order:

1. **T00** alone: `Mark.Circle` and its codec, `MetaListing` and the seam that hands a
   lister to the clean screen (a `Services` member or a constructor parameter, T00's
   call), test fixtures (a JPEG, PNG and WebP with fabricated values in every group the
   viewer shows), version 1.1.0 (versionCode 2), and any script change the new cases need.
2. In parallel: **T02** (the lister), **T05** (Reset in the editor), **T06** (the circle
   tool and its painting), **T07** (end handles; Reset in join), **T08** (rename),
   **T09** (the viewer screen and the HEIC path), **T13** (icons: circle, reset, info).
   T09 builds against a fake lister until T02 lands.
3. **T10**: wiring, the end-to-end cases (a circle survives save and process death; Reset
   then Undo; a renamed save; the viewer opened from a shared file), the release build.
4. The gate, a stranger's pass over the five additions on the release build, polish only
   where it finds something, review round 1 (Codex) on the diff since
   `photo-bench-v1.0.0`, one batch of repairs, the confirmation, then **T12**: the
   1.1.0 APK, README and `docs/BUILD.md` updated, a still of each addition (generated or
   public-domain pictures only), the release checks, tag `photo-bench-v1.1.0`, push.

### 11.3 Verification of the additions

| Id | Check | Where |
|---|---|---|
| ED-8 | Placed by tap and by drag, resized by its handle, restyled (fill on and off), moved, deleted, undone; the export shows it where the screen does (the ED-7 comparison with a circle added) | JVM; phone AVD |
| ED-9 | Reset after edits of every kind gives the opened document; Undo after Reset gives the edited one; disabled at the start (editor and join) | JVM; phone AVD |
| JN-8 | Placement for a row, a column and a grid (unit); a drag on an end handle trims only that edge and the export closes up (coloured cards) | JVM; phone AVD |
| OUT-7 | Name rules (unit); a renamed save is stored under that name; a second save of the same name is numbered and the result says so | JVM; phone AVD; Android 10 AVD (smoke) |
| OUT-8 | The lister over fabricated files of each format finds every planted value in its group and formats it (unit); the viewer opens from the (i) and shows the planted values; nothing in a log carries a value (a case reads logcat for the planted values) | JVM; phone AVD; the phone (counts only) |

The planted-fault pass of §6 repeats for the new output paths only: the circle in the
saved file, the stored name, and the viewer's values.

## 12. Version 1.2

Asked for by the operator on 2026-12-18, after trying 1.1.0 by hand ("The changes are
working well"), and approved with four answers the same afternoon (DC-02 in
`docs/RUN_LOG.md`, with their words). Three additions, ED-10, ED-11 and JN-9 in §1. One
behaviour of 1.0 changes at their request: a join trim no longer closes the layout up
during the drag (JN-6 and JN-8 carry a note). Everything else above still holds.

### 12.1 Design

- **One region renderer (ED-10, ED-11).** A new call on `Imaging`, added by T00 and built
  by T04: render a rectangle of a document's frame (OUTPUT or TURNED, as `paint` takes
  them) at a given scale into a bitmap the caller may draw and must release, decoding only
  the part of each source the rectangle needs (a `BitmapRegionDecoder` region with a
  sample size, per cell for a join), then drawing it through the same painter as `paint`
  and the export (D-01, A6). A join's document is the `EditDoc` whose source is
  `SourceRef.Join` (JN-5), so the join screen uses the same call. Its peak memory is one
  region bitmap of about the screen's size plus the decoded source region; it never
  decodes a whole 50 MP source at full size. Cancellable: a newer request replaces an older
  one. T00 names it (starting value: `renderRegion(doc, frame, frameRect, scale)`).
- **Preview (ED-10).** A full-screen page in `ui/common` (T13), opened from a Preview
  button in the editor's top bar (T05) and the join screen's (T07); it takes the document
  and `Imaging` and nothing else. The whole picture is drawn from the screen's preview
  through `paint` (OUTPUT); after a gesture settles (starting value 120 ms) the visible
  rectangle is rendered by the region renderer at the zoom's scale, capped at the saved
  picture's own resolution, and drawn over the base. Past actual size it is drawn without
  filtering, so pixels are squares. Zoom maths (fit, the 4x limit, pinch about the focal
  point, pan clamped to the picture, double-tap to 100% at the point and back to fit) is a
  pure class with JVM tests. System bars are hidden while it is open and come back when it
  closes. It is not a step in the history and is not restored after process death (as
  zoom and pan are not, PL-4); a rotation keeps it open, back at fit. On the join screen
  it shows the join as it stands, with no pending cut applied (JN-9).
- **Magnifier (ED-11).** A loupe in `ui/common` (T13): a placement function (pure, JVM
  tests: up and left of the finger by default, the right side when the loupe would cross
  the left edge, below the finger when it would cross the top inset, always inside the
  window) and a composable that draws, clipped to a circle, the caller's own scene scaled
  about a focus point, then the crop line or lines through the centre in a colour that
  reads on any picture (a light line with a dark edge). Starting values: 120 dp across,
  3x, the centre 90 dp from the finger. The focus point is on the crop line at the
  finger: for an edge handle, the point of the edge level with the finger; for a corner,
  the corner. The scene is what the screen draws there (picture, shade, handles left
  out), and, where the screen's copy is coarser than the loupe needs, a region rendered
  around the focus at the loupe's scale (refreshed at most every 100 ms during the drag;
  the coarse copy shows meanwhile). The editor's crop tool (T05) and the join canvas
  (T07) host it. PF-3 holds: the loupe draws the same bitmaps the screen already holds.
- **Cut, then confirm (JN-9).** `feature/join` only (T07); no change to `core/join`'s
  trim maths. A drag on a trim handle builds a pending cut (cell, edge, amount) held by the
  view model, not the document: the canvas draws the committed layout and shades the
  pending part of that cell. The drag range runs from the edge as it stands inward to the
  trim floor (v1.1's 10% or 24 dp); dragging back to the edge leaves nothing pending. On
  lift an X and a checkmark (T13's icons; at least 48 dp targets) sit above the handle's
  centre, side by side, moved inside the canvas when the handle is near an edge. The
  checkmark sends the cut through the existing trim path as one history step; the X, Back
  and Undo drop it. While a cut is pending: the other handles are hidden, the pending
  handle can be dragged again, and the controls that change the join or leave the screen
  (layout, gap, colour, border, add, remove, replace, swap, reorder, Trim empty space,
  Redo, Reset, Next, Preview) are disabled. A pending cut survives rotation (the view
  model) and is not restored after process death (a gesture in progress, PL-4). The
  selected picture's four crop handles follow the same rules.

### 12.2 Tasks

The paths stay with the plans that own them (§8); each plan gets a "Version 1.2"
milestone, written by its executor before its first line of code. Order:

1. **T00** alone: the region renderer's signature in `contracts` and a fake of it in
   `testing`, version 1.2.0 (versionCode 3), and any script change the new cases need.
2. In parallel: **T04** (the region renderer), **T13** (the preview page, the zoom maths,
   the loupe and its placement, icons for Preview, accept and drop), **T07** (cut and
   confirm). T05 and the join's preview and loupe wiring follow T13.
3. **T05** (Preview button; the loupe in the crop tool) and **T07**'s second part (Preview
   button; the loupe on the join handles), in parallel.
4. **T10**: wiring, end-to-end cases (a preview of an edited picture and of a join; a held
   crop drag showing its loupe; a join cut, then X, then a cut and the checkmark, then
   Undo), the release build.
5. The gate, a stranger's pass over the three additions on the release build, fixes by
   owner where it finds something, review round 1 (Codex) on the diff since
   `photo-bench-v1.1.0`, one batch of repairs, the confirmation, then **T12**: the 1.2.0
   APK, README and `docs/BUILD.md` updated, a still of each addition (generated or
   public-domain pictures only), the release checks, tag `photo-bench-v1.2.0`, push.

### 12.3 Verification of the additions

| Id | Check | Where |
|---|---|---|
| ED-10 | Zoom maths (unit: fit, the 4x limit, the focal point kept under the fingers, pan clamped, double-tap both ways); the region renderer's pixels equal the same rectangle of the export within a margin, for a turned and cropped picture with marks and for a join (device); the preview at fit agrees with the export reduced to the screen (the ED-7 comparison); at 4x a one-pixel checker card shows each pixel as a 4x4 square; Back leaves the document and its history unchanged | JVM; phone AVD |
| ED-11 | Placement (unit: default, the left edge, the top, a corner of the window, landscape); while a scripted drag is held (down and moves, no lift) the loupe is on screen up and left of the finger, its centre line falls on the crop edge (a card whose columns are numbered by colour shows the edge column at the centre), and it is gone after the lift; the same on a join seam handle | JVM; phone AVD |
| JN-9 | The reducer (unit): a drag changes no cell rectangle; lift leaves a pending cut; the checkmark gives the same document as a v1.1 trim of that amount; X, Back and Undo leave the document unchanged; the disabled controls; dragging back to the edge leaves nothing pending. Device: during a held drag the cells' screen rectangles are unchanged and the shaded part is darker; X and the checkmark are on screen above the handle; after the checkmark the export closes up (coloured cards) | JVM; phone AVD |

The planted-fault pass of §6 repeats for the new paths only: a preview that draws the
source instead of the output, a loupe line off by its own width from the edge, and a
checkmark that trims the opposite edge.

## 13. Version 1.3

Asked for by the operator on 2026-12-18, after trying 1.2.0 by hand ("Everything works as
expected"), and approved with three answers the same evening (DC-04 in `docs/RUN_LOG.md`,
with their words). Two additions, ED-12 and ED-13 in §1, and two changes of behaviour at
their request: the save name field (OUT-7) and the place and look of the join's X and
checkmark (JN-9). Everything else above still holds.

### 13.1 Design

- **The empty name field (OUT-7, T08).** The field's greyed placeholder showed the default
  name inside a cleared field, so it looked as if clearing had not worked. The field shows
  no placeholder; the line under it ("Left empty, it is saved as ...") stays the only place the
  default appears. Nothing else about naming changes.
- **The text rotate handle (ED-12, T06).** No contract change: a mark's `affine` may
  already hold a rotation (D-03). A selected text (not a draft being typed, unless it is
  simple to include) shows a handle drawn like the circle's: starting value, on a short
  stem from the middle of the selection outline's top edge, turning with the text, moved to
  another side of the outline when that place is off the visible picture. A drag on it
  turns the mark about its local origin (the text block's centre) by the change in the
  finger's angle about that centre, as seen on screen, so a flipped or turned picture
  turns the text the way the finger goes. The angle on screen snaps to a multiple of 90
  degrees within 4 degrees (starting value). The drag is one history step, proposed live
  like a move. The handle has the circle's touch size, its back-gesture exclusion near a
  side edge, and a TalkBack label.
- **Home (ED-13, T13, T05, T07, T10).** T13 adds a Home icon and its label to `ui/common`.
  T05 adds a Home button right of Reset in the editor's top bar, sending a new
  `EditorEvent.Home`; T07 adds one in the join's top bar, through a new `onHome` callback
  of `JoinScreen`. Both are disabled while the screen loads, and the join's while a pending cut (JN-9) holds
  it, as Next is; a canvas gesture does not disable them, as it disables no other top-bar
  button (review finding 7, decided by the orchestrator). T10 wires them to the app's existing guard: the same
  unsaved-changes test and the same question as Back, then the flow ends at the home
  screen (`endFlow(toHome = true)`), for an editor reached from a join too, and for a flow
  that came in by a share. "Home" means the app's own home screen, not Android's.
- **The X and the checkmark (JN-9, T07).** Plain glyphs: `BenchIcons.Drop` tinted red and
  `BenchIcons.Accept` tinted green (colours chosen to read on the screen's surface in light
  and dark, since they no longer sit on the picture), no disc or shadow behind them, at
  least 48 dp touch targets around a smaller glyph (starting value 28 dp). The join's fit
  keeps a strip free above the joined picture and one at its right at all times (starting
  value 56 dp each, inside the canvas), so the picture never moves when a cut starts. A
  vertical cut line (a column seam, a row's ends, a cell's left or right edge): X then
  checkmark side by side in the top strip, centred on the line's x, held inside the
  canvas. A horizontal line: X over the checkmark in the right strip, centred on the
  line's y. The handle's own place does not change.

### 13.2 Tasks

The paths stay with the plans that own them (§8); each plan gets a "Version 1.3"
milestone, written by its executor before its first line of code. Order:

1. **T00** alone: version 1.3.0 (versionCode 4), and any script change the new cases need.
2. In parallel: **T08** (the name field), **T06** (the rotate handle), **T13** (the Home
   icon), **T07** (the X and checkmark, the reserved strips). T05 and T07's Home button
   follow T13.
3. **T05** and **T07**'s second part: the Home buttons.
4. **T10**: the wiring, end-to-end cases (clear the name and see an empty field; rotate a
   text, save, and find the text turned in the file; Home with and without unsaved changes,
   from the editor and the join; a join cut showing X and checkmark off the picture for a
   vertical and a horizontal line), the release build.
5. The gate, a stranger's pass over the four changes on the release build, fixes by owner,
   review round 1 (Codex) on the diff since `photo-bench-v1.2.0`, one batch of repairs, the
   confirmation, then **T12**: the 1.3.0 APK, README and `docs/BUILD.md`, stills of the
   changes (generated or public-domain pictures, as for 1.2; never the operator's), the release checks, tag `photo-bench-v1.3.0`, push.

### 13.3 Verification of the additions

| Id | Check | Where |
|---|---|---|
| OUT-7 (v1.3) | Device: clear the field; the field's text node is empty and no node inside the field shows the default; the line under it names the default; Save stores the default name | phone AVD |
| ED-12 | Unit: the angle from a handle drag about the centre, the snap both sides of level and at 90, a flipped and a turned picture, one history step, undo. Device: a held drag on the handle turns the drawn text; the saved file shows the text turned (a coloured bar of text read by its bounding direction) | JVM; phone AVD |
| ED-13 | Device: Home with nothing changed goes straight home; with an edit it asks, Keep stays, Discard goes home; from an editor reached from a join it ends the whole flow; Home is right of Reset | phone AVD |
| JN-9 (v1.3) | Unit: the button placement for vertical and horizontal lines, near the canvas ends. Device: with a cut pending on a vertical seam the two buttons' bounds lie above the picture's top and side by side; on a horizontal seam at its right, X above; neither overlaps the picture; the cells' screen rectangles are the same before, during and after the drag | JVM; phone AVD |

The planted-fault pass of §6 repeats for the new paths only: a field that shows the
default as its text, a rotate drag that turns the opposite way, a Home that skips the
question, and buttons drawn over the picture.

## 14. Version 1.4

Asked for by the operator on 2026-12-19, after 1.3.4 went public ("I think what this app
needs next is its own gallery option. That's the only place left I'm jumping in between this
and Google photos."), with the folder picker chosen over a photos permission (DC-06 in
`docs/RUN_LOG.md`, with their words). One addition, the gallery (GL-1 to GL-8 in §1).
Everything else above still holds; PL-3 holds unchanged: no Android permission is added.

### 14.1 What the prototype showed `[O]`

A throwaway instrumented case (`.tmp/proto/GalleryProtoTest.kt`, ignored; run inside the
clean module's test APK and removed) seeded 2,002 JPEGs (2,000 of 50 KB with an EXIF
thumbnail, two of 12 MP without) into `Pictures/pbproto` on the emulators, drove the real
system folder picker with UiAutomator, kept the grant, and read the folder after a forced stop.

| | Phone AVD (Android 16) | Android 10 AVD |
|---|---|---|
| The picker | `com.google.android.documentsui`; "Use this folder", then "Allow" | `com.android.documentsui`; "Allow access to ...", then "Allow" |
| Grant kept after a forced stop | yes, read | yes, read |
| Listing 2,002 children (all columns, three runs) | 3,867 / 3,557 / 3,930 ms, then 3,047 / 3,137 / 2,702 ms | 64 / 61 / 53 ms |
| Listing, document id only | 2,322 ms | 23 ms |
| 30 thumbnails at 288 px from the provider | 348 ms | 74 ms |
| One 12 MP picture's thumbnail | 27 to 30 ms | 13 to 14 ms |
| Opening a 12 MP file through the grant | 37 ms | 3 ms |
| MediaStore, same folder (only the app's own rows, no permission) | 12 ms | 7 ms |

So the folder picker works on both versions without a permission, thumbnails and opening are
cheap, and **listing is the cost: about 1.2 to 1.9 ms a file on Android 16**, some forty times
Android 10's. The cause is inferred, not measured: Android 11 moved shared storage behind a
FUSE layer, and the storage provider looks at each file through it. The operator's phone runs
Android 17; its speed is not known here (a faster processor, the same layer).

### 14.2 Design

- **Where it lives.** A new module, `feature/gallery` (T14), on the feature rules of §3.2: it
  depends on `core/model`, `contracts` and `ui/common` and reaches no other feature. It hands
  pictures to the app as content URIs through callbacks (`onEdit(uri)`, `onJoin(uris)`,
  `onClean(uris)`); the app (T10) feeds them to the same intake the Photo Picker's results use,
  which copies each into the session (D-14), so every flow after it is unchanged. No contract
  change is foreseen; if one is needed it goes to T00 as an additive request.
- **The folder.** `ACTION_OPEN_DOCUMENT_TREE` with an initial location of `DCIM` (starting
  value), then `takePersistableUriPermission` for reading only. The tree URI is stored in the
  module's private preferences (backup is already off, D-22). "Change folder" opens the picker
  again; on a new choice the old grant is released. The gallery checks the grant on every open;
  when it is gone it shows the first-run explanation again with a line saying why.
- **Listing.** `DocumentsContract` children of the current folder, on a background dispatcher,
  with the columns the grid needs (id, name, MIME type, modified time, flags). Kept: JPEG, PNG,
  WebP, HEIC/HEIF by MIME type, and directories as folder tiles. Sorted newest first by modified
  time, folders by name. The result for each folder is kept in memory for the life of the
  process; opening a folder again shows that list at once and lists again in the background,
  replacing it only when it changed. The first open of a folder shows a progress line with the
  count when known; the screen stays usable (Back, Change folder).
- **Thumbnails.** `DocumentsContract.getDocumentThumbnail` at the tile's pixel size, loaded for
  visible tiles only, off the main thread, cancelled when a tile leaves the screen, held in a
  memory cache bounded in bytes (starting value 32 MB). A failed thumbnail shows a plain tile
  with the file's type. Nothing is written to disk.
- **The viewer.** A full-screen pager over the current folder's pictures: each page decodes its
  picture at screen size from the document URI (`ImageDecoder` with a target size, EXIF
  orientation applied, gain map dropped as `imaging` does), neighbours preloaded one each side.
  Double-tap and pinch zoom up to 3x of fit (starting value) on that screen-size decode: for
  pixel-level detail, Edit and its Preview (ED-11). A bottom bar: Edit, Remove metadata. The
  file's name and date in a top bar with Back.
- **The selection.** A long press on a tile selects it and enters selection mode; the top bar
  shows the count and a Cancel; each selected tile shows its number in the order picked. A
  bottom bar: Join (enabled for 2 to 9; with more, a short line says a join takes at most nine)
  and Remove metadata. Selection is within one folder; opening a subfolder ends it.
- **Navigation (T10).** A new `Route.GALLERY` between home and the flows. From the gallery,
  Edit, Join and Remove metadata push their flow above it; Back from that flow returns to the
  gallery where the user was; Home (ED-13) still goes to the home screen. The home screen gets
  "Open gallery" (icon and sub-line, as the other three) above "Edit a picture". The help
  screen's privacy text gains the gallery: it sees the one folder chosen for it, can only read
  it, and keeps nothing of it but the folder's address.
- **State (GL-8).** The route, the folder path below the chosen folder, the open picture's
  document id and the selected ids are saved in the gallery's `SavedStateHandle`; a restore
  lists again and reopens them where they still exist.
- **Icons (T13).** A gallery icon for the home button and a folder icon for folder tiles and
  Change folder, in `ui/common`'s set, drawn like the others.

### 14.3 Tasks

Each plan gets a "Version 1.4" milestone, written by its executor before its first line of
code; the new plan is `plans/T14-gallery.md`. Order:

1. **T00** alone: the `feature/gallery` module (settings, its build file, the dependency rules,
   the per-task check), version 1.4.0 (versionCode 9).
2. In parallel: **T13** (the two icons) and **T14** (the gallery, against its debug host with a
   seeded folder; it uses placeholders until T13's icons land).
3. **T10**: the home button, the route and its restore, the wiring to the three flows, the help
   text, end-to-end cases, the release build.
4. The gate, a stranger's pass on the release build, fixes by owner, review round 1 (Codex
   Astra) on the diff since `photo-bench-v1.3.4`, one batch of repairs, the confirmation, then
   **T12**: the 1.4.0 APK, README and `docs/BUILD.md`, stills of the gallery (the public-domain
   pictures already in `docs/screenshots/` sources, copied to an emulator folder; never the
   operator's), the release checks, tag `photo-bench-v1.4.0`, push.

### 14.4 Verification of the additions

| Id | Check | Where |
|---|---|---|
| GL-1 | Device: the home screen's "Open gallery" is above "Edit a picture" (bounds) | phone AVD |
| GL-2 | Device: the first open explains and opens the system picker, driven by UiAutomator to a seeded folder; the grid then shows it; after a forced stop the gallery opens on that folder without asking; Change folder to a second folder releases the first grant (`persistedUriPermissions`); a released grant brings the explanation back | phone AVD; Android 10 AVD |
| GL-3 | Unit: the filter (types kept and dropped), the order, folder tiles first. Device: a seeded folder with JPEG, PNG, WebP, a GIF and a text file, and a subfolder: the right tiles, the subfolder opens, Back climbs and stops at the chosen folder | JVM; phone AVD |
| GL-4 | Device: a tap opens the viewer on that picture; a swipe shows the next; Edit opens the editor whose session copy equals the file's bytes; Remove metadata opens the clean flow with it | phone AVD |
| GL-5 | Device: three tiles selected in a set order open a join in that order; ten selected: Join is not offered and the line says why; Remove metadata with ten opens the clean flow with ten | phone AVD |
| GL-6 | Device: after every case the seeded files' bytes and modified times are unchanged; the release manifest still holds no permission (PL-3, in the gate) | phone AVD; this PC |
| GL-7 | Device, 2,000 seeded files (since 2026-12-24, T14, incident I-17; until then "recorded, starting budget 6 s on the phone AVD" for the first open, which judged the emulator's provider on the day): on first open the app's listing takes at most 130% of the slower of two raw queries of the same children made by the test in the same run, plus 300 ms; the first thumbnail is drawn at most 750 ms after the listing ended; the whole time is recorded, with a 15 s ceiling that marks the device unfit; on a second open in the same process the first thumbnail within 300 ms (starting budget); the app's files hold no thumbnail after browsing (a scan of its data folder for image files outside sessions) | phone AVD |
| GL-8 | Device: `recreate()` and a killed process with a subfolder open, with the viewer open, and with a selection of three: each comes back | phone AVD |

The planted-fault pass of §6 repeats for the new paths only: a grant not kept (taken but not
persisted), a filter that drops PNG, a selection that joins in tile order instead of the order
picked, and a cache that writes thumbnails to disk.

What cannot be verified here: the speed on the operator's phone (on the closeout checklist,
with a count of the photos in the folder they choose), how the folder picker looks on it, and
folders on an SD card or USB drive.

## 15. Version 1.6

Asked for by the operator on 2026-12-23 as the brief of a go-claude-go run ("Add a blur tool to
the Edit a picture ..."; DC-07 in `docs/RUN_LOG.md` has the brief and the four answers word for
word): a lasso for the freehand area, four effects (Gaussian, Pixelate, Frosted glass, Solid), full
mode, and a checkpoint on the operator's phone before the push. One addition, the blur tool (BL-1
to BL-8 in §1). Everything above still holds: no permission (PL-3), no library (A5), no pixel
changed before the save (A6).

### 15.1 What the prototype showed `[O]`

A throwaway Node script (`.tmp/PROTO-blur/proto.mjs`, ignored; `node proto.mjs <out folder>`, by a
Sonnet subagent, 2026-12-23) built the effect tiles of §15.2 for two generated pictures (a 4000 x
3000 "photo" with a face stand-in and rows of fake text; a 1344 x 2992 phone screen with real 5 x 7
letters, used because the tracked screenshots are JPEG and the script reads none) and drew each area
twice: onto the picture at 1080 px wide ("screen") and at full size ("file"). Four areas (two
ellipses, a rectangle, a rectangle turned 12 degrees), three strengths each.

| | Gaussian | Pixelate | Frosted, cells drawn hard | Frosted, cells drawn smooth |
|---|---|---|---|---|
| Tile at the weakest strength tried | 90 x 110 to 162 x 56 cells | 32 x 40 to 60 x 18 | 84 x 104 to 156 x 50 | the same |
| Time to build one tile (Node on this PC, median of 5) | 0.1 to 2.4 ms | under 0.4 ms | 0.05 to 1.9 ms | the same |
| Screen against the file reduced to the screen's size, inside the area: mean, and 99th percentile, in levels of 255 | 0.03 to 0.18; 0 to 1 | 0.04 to 2.3; 0 to 29 | 0.3 to 10.5; 10 to 79 | 0.06 to 1.4; 1 to 10 |
| The file against a true Gaussian of the full-size picture, 4 px inside the area | mean 0.5 to 1.2; 99th percentile 2 to 4 | | | |

- **The tile holds.** A Gaussian tile drawn at two sizes is the same picture to about one level, and
  is within about one level, on average, of blurring the full-size pixels. The export crops at 100%
  showed no steps or blocks from the scaling (the subagent's look, and mine at the sheets).
- **Hard cell edges differ between the two sizes, and only there.** A screen pixel that straddles
  two pixelate blocks takes one of them; the file, reduced, averages both. That is the same tile
  sampled differently, so BL-6's check compares Pixelate and Frosted block by block, not pixel by
  pixel.
- **The weakest settings tried were too weak** (my look at four sheets): at a Gaussian radius of 0.4%
  of the long side "CODE 809214" could be read, in letters about 1.3% of the long side tall; pixelate
  blocks of 0.5% left the shapes of letters; frost of 0.6% left the face plain. The middle and strong
  settings left nothing readable. The starting ranges of §5 begin higher.
- **Frost with a grain a third of its reach** looked like shuffled blocks at the strong end, not like
  glass. §5 starts with a fine grain that stays the same while the reach grows.
- **Not shown:** the time on a phone (this was Node on a PC), the hardware canvas, a real photograph
  or screenshot. T04's first milestone times the tile inside the real painter.

### 15.2 Design

- **The model (T00).** `Cover` in `core/model` (§4): a shape kind, a centre, half-extents and a turn
  in source pixels, a freehand outline's points in that frame, and an effect. `EditDoc.covers` holds
  them in the order made; `isUnedited` is false while there is one, so the editor's "Remove metadata"
  shortcut (OUT-5) is offered only for a picture with no area. The session codec writes them as a new
  field, each distinct area and list once, as it does marks (D-45). An area is a value like every
  other part of the document, so undo, redo and Reset need nothing new.
- **One outline (T00).** `CoverGeometry` turns an area into its closed outline in source pixels, its
  bounds and a point-inside test, and a strength into picture pixels (§5). The painter clips to that
  outline, the tool draws and hit-tests that outline: what is shown selected is what is covered.
- **The painter (T04).** `imaging`'s one painter (D-01) draws the picture, then the areas, then the
  marks (D-43). A Solid area is its outline filled with its colour. Any other is its **effect tile**
  drawn under the source-to-canvas matrix and clipped to the outline (D-42): a small bitmap on a grid
  that lies in the area's own frame, with a cell size set by the strength. Gaussian: the grid's cells
  are area averages of the picture, blurred with a fixed small kernel, drawn smooth. Pixelate: the
  cells are the blocks, drawn hard. Frosted: each cell takes the value of a cell a fixed
  pseudo-random step away (the same step every time, from the cell's position and the area's id),
  read from a copy of the grid already softened by a Gaussian of 0.75 of the reach (D-47), drawn
  hard. Cells that fall outside the picture take the nearest colour inside it. The outline's
  edge is anti-aliased: the pixels on the edge itself are a blend with the picture, and nothing
  further in.
- **Where a tile comes from (T04).** From a reduced copy of the whole picture (§5), never from the
  part a region render happens to have decoded. On the screen the editor's preview is that copy, and
  a tile is built when an area is first painted or has changed; the export and the region renderer
  (Preview, the loupe) take the tile from a small in-memory store, or build it from a reduced decode
  before their own work. A joined picture is reduced the same way (D-04). Nothing is written to disk.
  **Since T04 M13.4 (`7aab08e`, D-48):** the copy a tile is sampled from has every Solid area of the
  document painted into it first, so that an area beside a Solid can spread the Solid's colour and
  never what it hides. A reduced pixel takes a Solid's colour whole or not at all: every pixel the
  Solid's outline comes near, and four more outward (D-49; two until T04 M13.5), with no soft edge
  (`SolidPaint.kt`). The Solids
  are painted into a copy for that state of the document, never into the kept one. The store's key
  is the source, the area's whole value and every Solid's whole value, so a tile does not outlive a
  Solid that was added, moved, resized, turned, recoloured or deleted `[O: T04]`.
  **Since T04 M13.7 (review round 1, D-50):** in a saved file each Solid is filled twice, smooth and then
  in whole pixels, so that where two Solids overlap no pixel inside them shows the picture; on the screen
  and in a region each is filled once, smooth. What a resampled picture carries into the pixel or two
  beside a Solid's edge is a known limit (D-50) `[O: T04]`.
- **The tool (T15).** `feature/blur` gives the editor one more `EditorTool`, in the OUTPUT frame like
  Markup. Its overlay draws each area's outline, and for the selected one a rotate handle drawn like
  the text mark's; while a freehand outline is drawn, the line under the finger. Its controls: the
  kind (Freehand, Circle, Oval, Square, Bar, Star), the effect, then Strength or the colour row, Size,
  Length for Oval and Bar, Delete, and BL-7's line. One finger on the picture: a tap on an area
  selects it; a tap elsewhere, with no area selected, places the chosen shape, and with one selected
  only lets go of it, so that the next tap places (T15 M5, `218474d`: design 6 had the tap place at
  once, and the stranger's pass got a second shape it had not asked for); with Freehand chosen a drag
  draws an outline; a drag that starts on the selected area moves it. Two fingers always belong to the
  viewport (pinch and pan). A gesture proposes on every frame and commits once on release (ED-6). It
  paints no pixel of the picture itself.
- **The app (T10).** The tool row becomes Crop & turn, Markup, Blur, Resize. The help screen's text
  gains the tool and BL-7's caution. Version 1.6.0, versionCode 14 (T00's file).
- **Shared UI (T13).** Icons for the tool and for the Oval, Square, Bar and Star kinds (Freehand and
  Circle exist), and the Solid colour row's palette, in `ui/common`.
- **The editor (T05).** The tool row must hold four tools at every window size, phone landscape
  included; if it already does, T05 records that and changes nothing.
- **Test support (T00).** The fake painter in `testing` fills each area's outline flat, so the tool
  can be built and seen in its stand-in host before the real painter lands.

### 15.3 Tasks

Each reopened plan gets a "Version 1.6" milestone, written out by its executor before its first
line of code from the stub the design commit puts there; the new plan is `plans/T15-blur.md`. The
main session is on Fable and only orchestrates (the local notes): every executor is an Opus or
Sonnet subagent. Order:

1. **T00** alone: `Cover`, `CoverGeometry`, `EditDoc.covers`, the codec, the limits of §5, the fake
   painter's fill, the `feature/blur` module (settings, its build file, the dependency rules, the
   per-task check, the gate's queues), version 1.6.0. The contracts freeze again when it is done.
2. In parallel: **T04** (the tiles, the painter, the export and the region renderer), **T13** (the
   icons and the palette), **T05** (the tool row) and **T15** (the tool, in its debug host against the
   fake painter; its last milestone, on the real painter and the saved file, waits for T04).
3. **T10**: the tool in the app, the help text, end-to-end and restore cases, the release build.
4. The gate; a stranger's pass on the release build; **T11**, the polish task (45 to 90 minutes,
   alone); review round 1 (Codex Astra) on the diff since `photo-bench-v1.5.0`; one batch of repairs;
   the stranger's sessions run again; the confirmation.
5. The signed candidate to the operator (A12). While they try it: **T12**'s README, build page and
   stills. After their answer: the 1.6.0 APK in `docs/release/`, the gate and the release checks over
   the committed tree, tag `photo-bench-v1.6.0`, push.

### 15.4 Verification of the additions

At most three device cases a commitment; unit tests of pure functions are outside that count.

| Id | Check | Reads | Where | Leaves unshown |
|---|---|---|---|---|
| BL-1 | Device: the app's editor shows Blur in its tool row, on a single picture and on a join, and opening it shows its controls | The screen's nodes | phone AVD | |
| BL-2 | Unit: an outline closes; one that encloses nothing is refused. Device: a scripted drag round a patch of a test card with Solid chosen; in the saved file the patch is the colour and a point outside the outline is unchanged; a tiny drag leaves the document as it was | Pure values; the saved file's pixels | JVM; phone AVD | How a finger-drawn outline feels (A12) |
| BL-3 | Unit: each kind's outline (a point between two arms of the star is outside, an arm's tip inside). Device: each of the five shapes placed by a tap and saved: a probe inside and one outside each; Length changes an oval's and a bar's long side only | Pure values; the saved file's pixels | JVM; phone AVD | |
| BL-4 | Unit: moving, sizing, turning and the snap, with the wrap across 180 degrees. Device: select, drag, Size, the rotate handle, Delete, each one history step; Undo restores; the saved file shows the area where it was left | Pure values; the history; the saved file's pixels | JVM; phone AVD | The handle under a real finger (A12) |
| BL-5 | Unit: the grid effects (a Gaussian keeps the mean and spreads more with strength; a pixelate block is its cells' mean; frost only moves values and is the same on every run). Device: each effect over a striped card: in the saved file the stripes' contrast inside the area falls, and falls further at a higher strength; pixelate gives flat blocks; Solid gives the colour; changing a selected area's effect changes the file | Pure values; the saved file's pixels | JVM; phone AVD | Whether a strength hides a given thing (§1, gaps) |
| BL-6 | Device: a document with a crop, a straighten and one area of each effect: the viewport's screenshot against the saved file reduced to its size, within a margin (block by block for Pixelate and Frosted); a Preview region against the same rectangle of the file; after a flip and a quarter turn the area is where the geometry puts it | The screen as presented; the region renderer's bitmap; the saved file | phone AVD | Fine differences in how the two canvases scale a tile (inspection at 100%) |
| BL-7 | Device: a Solid area over a high-contrast patch: every pixel more than two in from its edge in a saved PNG is exactly the colour, and in a saved JPEG within the encoder's tolerance; where a blurred area made later overlaps it, the overlap is still the colour; a mark over an area shows above it; the line of caution is on the tool's panel. The saved files pass OUT-4's read-back, as every file the device suite saves does | The saved file's pixels and bytes; the screen's text | phone AVD | |
| BL-8 | Device: `recreate()` and a killed process with two areas open come back with them, and the file saved after is the same; the generated 8160 x 6120 picture with a large blurred area saves without running out of memory, its peak recorded. Frame times for dragging an area, on the phone, only if it is attached at the release | The restored state and the saved file; exit status and peak memory; `dumpsys gfxinfo` | phone AVD; the phone if attached | PF-3 for the new gestures when the phone is absent (A12) |
| A12 | The operator installs the signed candidate over 1.5.0 on their phone and tries, on photos of their own: a freehand outline; each shape; move, Size, Length and the rotate handle; each effect across its strengths; the Solid colours; Undo and Reset; Preview; Save, then the saved file opened in another app; one 50 MP photo. Wrong would be: an outline or an area lagging behind the finger, a handle that is hard to catch, a saved file that differs from the screen, anything showing through a Solid area, a freeze | The operator's report | The operator's phone | What they did not try; any device but theirs |

**A release check outside the gate, since T04 M13.5 (D-49):** `node scripts/check-task.mjs T04 --device
--on <role> --class com.highsierralabs.photobench.imaging.SolidLeakLargeJpegTest --arg pb.leak=1`
(about 190 s). On generated JPEG pages of 3072 x 4096 (the smallest its decoder reduces), 3072 x 4080 and
6144 x 8160, with red, blue, and white under black hidden by a Solid: the painted base, and Gaussian 100,
Pixelate 50 and Frosted 1 beside the Solid through paint, a region and a PNG export, each equal px for
px to the same page with nothing hidden; 90 rows, no margin. Seen to fail with the growth back at 2
(6 rows) and with the Solids left out (81 rows). Leaves unshown: a join of large JPEGs, a real
photograph, qualities other than 92, HEIC.

The planted-fault pass of §6 repeats for the new paths only, eight at most: an export that leaves
the areas out; a Solid drawn slightly see-through; a tile drawn at an offset in the file only; a
blur drawn above a Solid; a strength the painter ignores; a freehand outline whose inside is not
filled; a turn the outline shows and the painter does not apply; areas dropped when a session is
read back.

**Inspections** (the orchestrator's, with the stills used): each effect at its weakest, middle and
strongest setting on a public-domain photograph and on a generated screen of text, on the release
build; the tool's panel at phone portrait, phone landscape and the tablet emulator, light and dark,
neutral and pastel.

What cannot be verified here: a real finger, and the phone's frame times unless it is attached (A12
stands for both); a real tablet; TalkBack on the new controls; whether a given strength makes a
given text unreadable.
