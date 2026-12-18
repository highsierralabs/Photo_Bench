# Photo Bench

**Install: open [`docs/release/photo-bench-1.0.0.apk`](docs/release/photo-bench-1.0.0.apk) on an Android phone or tablet (Android 10 or later) and allow the install when Android asks.**

A small, private picture editor for Android. Crop, turn, straighten and resize a photo,
write on it with text, arrows, lines and a pen, or join two to nine pictures into one,
then save a copy that carries nothing but the picture: no location, no camera details, no
dates. It can also strip that information from a photo without touching the picture at
all, so you can send it on as it is. It works offline, asks for no permission, and never
changes your original.

![Straightening a lake photo on a tablet: the fine grid shows while the ruler is dragged, the crop box keeps to the largest upright rectangle, and the tools sit beside the picture](docs/screenshots/straighten-tablet.jpg)

![Four photos joined in a 2x2 grid on a tablet, with a white gap and a handle on each side of every seam for trimming](docs/screenshots/join-tablet.jpg)

| | | | |
|---|---|---|---|
| ![Markup on a phone: a red arrow pointing at a courthouse entrance, and the words "Main entrance" in a dark box](docs/screenshots/markup-phone.jpg) | ![The save sheet with "Limit file size" on and 1 MB chosen: "It will be 992 KB at quality 80, 4,000 x 2,294"](docs/screenshots/save-size-phone.jpg) | ![Remove metadata after cleaning a photo that carried location, camera and date fields: the copy is saved and all of it was removed](docs/screenshots/remove-metadata-phone.jpg) | ![The home screen in dark mode: Edit a picture, Join pictures, Remove metadata](docs/screenshots/home-dark-phone.jpg) |

## What it does

- **Two ways in:** pick pictures with Android's own photo picker, or share them to Photo
  Bench from another app's share menu. Sharing to "Remove metadata" goes straight to the
  clean-up.
- **Crop & turn:** drag the corners or edges of the crop box, or drag the box itself; free
  or one of eight fixed shapes (original, 1:1, 4:3, 3:4, 3:2, 2:3, 16:9, 9:16); rotate a
  quarter turn either way; flip either way.
- **Straighten:** drag the ruler up to 45 degrees either way, or nudge it a tenth of a
  degree at a time; a fine grid shows while you drag, and the crop keeps to the largest
  upright rectangle, so no blank corners are saved.
- **Resize:** by width or height in pixels, with the shape locked or not, or by
  percentage; the new size is shown before you apply it.
- **Mark up:** text in eight colours with a plain, outlined or boxed look; arrows, straight
  lines and freehand drawing, each with its own colour and width. Any mark can be selected,
  moved, restyled or deleted until you save. Undo and redo cover every edit.
- **Join pictures:** two to nine, in a row, a column or a grid, filled, fitted or packed
  tight; drag to reorder, swap two, add, remove or replace one; set a gap, a border and a
  background colour. Trim each picture at the seams by hand, or let "Trim empty space"
  find and remove blank margins. The joined picture then goes on to the editor.
- **Save a copy that fits:** JPEG or PNG, a quality setting, and an optional file-size
  limit (500 KB to 10 MB, or your own figure). The app finds the highest JPEG quality that
  fits and tells you the size and quality before you save; the file is never larger than
  the limit. Every copy goes to `Pictures/Photo Bench`, and Share sends it on.
- **Remove metadata:** shows in plain words what each picture carries (location, camera
  model and settings, dates, and more), then writes clean copies whose picture data is not
  re-encoded. Several pictures at once.
- **Big photos, phone and tablet:** works on 50-megapixel photos; on a wide screen the
  tools sit beside the picture; light and dark follow your system setting; turning the
  device loses nothing.
- **Small and offline:** an app of about 3 MB with no network access at all.

## How to use it

![Opening a lake photo, dragging two corners of the crop box, nudging the straighten ruler, drawing an arrow, adding the text "Lake McDonald", then saving with a 1 MB limit](docs/screenshots/in-use.gif)

*On a phone: open a photo, crop it, straighten it a little, draw an arrow, add a text, and
save it under a 1 MB limit. The last frame, the saved copy, is a still of the same
session.*

| Do this | To |
|---|---|
| Pinch or drag with two fingers, anywhere on the picture | Zoom in (up to 8x) and move around; in the editor, the "Fit" button zooms back out |
| Drag with one finger when zoomed in, away from a handle or mark | Move around the picture |
| Drag a corner or edge of the crop box (Crop & turn) | Change the crop, keeping the chosen shape |
| Drag inside the crop box | Move the crop |
| Drag the ruler sideways (Crop & turn) | Straighten; tap or hold -0.1 and +0.1 for fine steps, Level to go back to zero |
| Drag on the picture with Arrow, Line or Draw chosen (Markup) | Draw that mark |
| Tap the picture with Text chosen (Markup) | Start a new text there and type it |
| Tap a mark, then drag it | Select it, then move it; Delete and Done appear while it is selected |
| Tap a picture in a join | Select it: its edges get handles, and Replace, Remove, Swap and Reset crop appear |
| Drag a seam handle in a join | Trim the picture on that side of the seam; the layout closes up |
| Drag a selected picture inside its cell (Fill) | Choose which part of it shows |
| Press and hold a picture in a join, then drag it | Move it to another place |
| Select a picture, tap Swap, tap another | Swap the two |

The tools are in a row under the picture on a phone and beside it on a tablet: Crop &
turn, Markup and Resize, with Undo, Redo and Save at the top. Each tool's own settings
appear below its name.

![The editor on a phone with Crop & turn open: the crop box with its handles, the shapes from Free to 9:16, the straighten ruler with -0.1 and +0.1, and rotate, flip, Level and Reset](docs/screenshots/crop-phone.jpg)

## Your pictures and your privacy

- **Nothing leaves the phone unless you share it.** The app has no network permission and
  no storage permission, and Android backup is switched off for it.
- **Your original is never changed.** Every save is a new file in `Pictures/Photo Bench`.
- **Saved files carry no metadata:** no location, camera details, dates, comments,
  thumbnails or content credentials. Only the colour profile is kept, so colours look
  right.
- **The file name is kept** (with `_edited` or `_clean` added). Camera file names often
  hold the date and time a photo was taken: rename the copy if that matters.
- **Copies inside the app:** while you work, the app keeps a copy of your session inside
  its own storage (not in your gallery, not backed up) so nothing is lost if Android closes
  it; it is removed when you leave the picture, or after 7 days at most.

## Good to know

- Needs Android 10 or later.
- Ultra HDR is not kept: edited and cleaned photos from Pixel phones come out as standard
  dynamic range, without the extra brightness on HDR screens.
- HEIC photos cannot be cleaned without re-encoding, so Remove metadata offers a
  high-quality JPEG copy instead. Opening HEIC was tested only with one made on an
  emulator.
- In phone landscape, the keyboard covers most of the picture while you type a text.
- Checked on Android emulators (a phone and a tablet on Android 16, a phone on Android 10)
  and, for saving, cleaning, 50 MP photos and the speed of dragging, on a Pixel 9 Pro XL
  (Android 17), where straightening a 50 MP photo ran a little slower than the build's
  own speed target. Not yet tried on a real tablet, on Android 11 to 15, or on phones from
  other makers. The things to try first on your own phone and tablet are in
  [the checklist](docs/RUN_LOG.md#closeout).
- Every known limit is listed in [docs/BUILD.md](docs/BUILD.md#known-limits).

## Under the hood

Kotlin and Jetpack Compose with Material 3, on AndroidX libraries only. An edit never
touches the pixels: the editor keeps one description of the picture (its crop, turn,
straighten angle, size and marks), and the same painter draws that description twice,
from a small preview on screen and from the original at full resolution when you save, so
what you see is what you get. Cleaning works on the file's bytes, never on the picture.
The stack, the build commands, what was checked and by whom, and the design are in
[docs/BUILD.md](docs/BUILD.md), [architecture.md](architecture.md) and the
[run log](docs/RUN_LOG.md).

## Build cost

Built on 2026-12-17 and 18 by an autonomous run of the go-claude-go skill in Claude Code.

| | |
|---|---|
| Time | 10 h 50 min from the brief to the closeout, all of it active |
| The operator's part | The brief, and the design approved in one answer; nothing after that |
| Agents | Claude Fable 5.2 orchestrating, with 41 subagents (39 on Claude Opus 5.5, 2 on Claude Sonnet 5.5); reviewed by Codex CLI on `gpt-6.3-astra` in 3 requests |
| Output | 4.8 million output tokens over 3,949 API responses |
| Metered cost | $431.50 at API prices as Claude Code's session meter read it: an estimate on a subscription, not a bill, and what it covers is not established |

The breakdown by agent and by stage, and how to read these figures, is in
[docs/BUILD.md](docs/BUILD.md#build-cost).

## License

No licence has been chosen for this repository yet. The app ships only AndroidX, Jetpack
Compose and Kotlin libraries, all under the Apache License 2.0; they are listed in
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
