# Photo Bench

**Install version 1.6.0: download `photo-bench-1.6.0.apk` from the [latest release](https://github.com/highsierralabs/Photo_Bench/releases/latest), open it on an Android phone or tablet (Android 10 or later) and allow the install scan when Android asks.**

A small, private picture editor for Android, with a gallery of the folder you choose. Crop, turn, straighten and resize a photo,
write on it with text you can turn to any angle, arrows, lines, circles and a pen, blur or cover
the parts you would rather not show, or join two to nine pictures into one; look it over full screen, down to its own pixels, before you save; then save a copy
under the name you choose that carries nothing but the picture: no location, no camera
details, no dates. It can also show you everything a photo carries, and strip it without
touching the picture at all, so you can send it on as it is. It works offline, asks for no
permission, and never changes your original. It wears neutral greys or, if you like, pastels.

![The Blur tool on a phone, two screens: on the left an outline being drawn round the tower behind a courthouse, still under the finger, with the kinds Freehand, Circle, Oval, Square, Bar and Star and the effects Gaussian, Pixelate, Frosted and Solid below; on the right, after the finger lifts, the tower inside the outline is pixelated, with a round rotate handle beside it, Delete, Done, Strength 50 and Size 77](docs/screenshots/blur-freehand-phone.jpg)

![Straightening a lake photo on a tablet: the fine grid shows while the ruler is dragged, here to -4.8 degrees, the crop box keeps to the largest upright rectangle, and the tools sit beside the picture, with Home beside Reset at the top and the Grid row under the tool](docs/screenshots/straighten-tablet.jpg)

![Three desert photos joined in a row on a tablet, in the Pastel colours in dark mode, a seam handle held mid-drag: the pictures keep their sizes, the part of the right-hand picture to be cut is shaded, the magnifier above the finger shows the cut line, a label reads 1422 px, and the controls beside the join are greyed out until the cut is accepted or dropped](docs/screenshots/join-cut-tablet.jpg)

| | | | |
|---|---|---|---|
| ![Markup on a phone: a red arrow to a courthouse entrance, a filled yellow circle in the sky and a red outlined circle on the tower beside it, selected, with its round resize handle, Delete and Done, and the Outline and Filled choices under the colours](docs/screenshots/circle-phone.jpg) | ![The save sheet in the Pastel colours with "Limit file size" on and 1 MB chosen: "It will be 988 KB (988,225 bytes) at quality 74", and the file name "Lake McDonald sunrise" typed in, with .jpg beside it](docs/screenshots/rename-phone.jpg) | ![The metadata viewer on a lake photo, with the metadata it was published with: camera maker and model, lens, the dates and times it was taken and modified, and the start of its capture settings](docs/screenshots/viewer-phone.jpg) | ![The home screen in dark mode: Open gallery, Edit a picture, Join pictures and Remove metadata, with the colours button beside the info button at the top](docs/screenshots/home-dark-phone.jpg) |

## What it does

- **Three ways in:** the app's own gallery, Android's own photo picker, or Photo Bench in
  another app's share menu. Sharing to "Remove metadata" goes straight to the
  clean-up.
- **Gallery (new in 1.4):** "Open gallery" shows the pictures in one folder you choose, such
  as your camera's, newest first, with its subfolders as folders you can open. The first time,
  Android's own folder picker asks which folder; "Change folder" picks another. Tap a picture to
  see it full screen (swipe, double-tap or pinch to zoom), then Edit it or Remove metadata. Pinch
  the grid itself (new in 1.4.1) for bigger or smaller thumbnails, one to six across in portrait;
  at three or fewer each picture shows whole, in its own portrait or landscape shape. Long
  press to select several, numbered in the order you pick them: Join two to nine, or Remove
  metadata from any number. It only reads the folder: it never deletes, moves or renames a
  file, and it needs no Android permission.
- **Crop & turn:** drag the corners or edges of the crop box, or drag the box itself; free
  or one of eight fixed shapes (original, 1:1, 4:3, 3:4, 3:2, 2:3, 16:9, 9:16); rotate a
  quarter turn either way; flip either way. While you hold a corner or an edge, a
  magnifier above and to the left of your finger shows the crop line at three times the
  size, with a line through its centre exactly where the crop falls; it moves to the
  right of your finger near the left edge of the screen, and below it near the top.
- **Straighten:** drag the ruler up to 45 degrees either way, or nudge it a tenth of a
  degree at a time; a fine grid shows while you drag, and the crop keeps to the largest
  upright rectangle, so no blank corners are saved.
- **Grid (new in 1.4.2):** a Grid row under every tool's panel lays None, 3 x 3, 4 x 4 or a
  golden-ratio grid over the picture while you edit. The crop box always shows your grid while
  you drag it (3 x 3 until you pick one). The Preview and the saved picture never show it, and
  the choice is remembered.
- **Resize:** by width or height in pixels, with the shape locked or not, or by
  percentage, with one tap on 25%, 50%, 75% or 100%, or (new in 1.4) 125%, 150%, 175% or 200%;
  the new size is shown before you apply it.
- **Mark up:** text in eight colours with a plain, outlined or boxed look; arrows, straight
  lines, circles (outlined or filled) and freehand drawing, each with its own colour and
  width. Any mark can be selected, moved, restyled or deleted until you save. A selected
  text has a round handle on a short stem: drag it round to turn the text about its
  centre, and it snaps level, or to an exact quarter turn, when you come within 4 degrees.
- **Blur or cover a part (new in 1.6):** draw round it with a finger and the outline closes when you
  lift, or tap to place a circle, an oval, a square, a bar or a star. Give the area a Gaussian blur,
  Pixelate or Frosted glass, each with a Strength, or cover it with a Solid colour: black or
  one of eight others. Tap an area to select it, then drag it, make it bigger or smaller with Size, turn it by its
  round handle, make an oval or a bar longer or shorter with Length, change its effect, or
  delete it. A picture can carry any number of areas, and so can a join once it is in the editor. They follow the
  picture through a crop, a turn or a resize, and can be changed until you save. **A blur makes a thing hard to
  read; only Solid is sure to hide it:** see [Before you rely on a blur](#before-you-rely-on-a-blur).
- **Undo, redo, Reset and Home:** undo and redo cover every edit. Reset takes the picture
  or the join back to how it was when you opened it, in one step, and Undo brings your
  edits back. Home, right of Reset, takes you straight back to the app's home screen; if
  anything is not saved it asks first, as Back does ("Discard your changes?").
- **Join pictures:** two to nine, in a row, a column or a grid, filled, fitted or packed
  tight; drag to reorder, swap two, add, remove or replace one; set a gap (with -1 px and +1 px
  beside its slider for fine steps, since 1.4.3), a border and a background colour. Trim each picture by hand at the seams and at the outer ends: the
  pictures keep their sizes while you drag, a shade shows what will be cut off, and when
  you let go a red X and a green checkmark wait halfway over the cut picture's own edge (side by
  side on its top edge for an up-and-down cut line, the X over the checkmark on its right
  edge for a side-to-side one), to drop the cut or to accept it and close the join up. The
  picture does not move when a cut starts. The magnifier shows the cut line while you drag. Or let "Trim
  empty space" find and remove blank margins. The joined picture then goes on to the
  editor.
- **Preview, full screen:** the Preview button in the editor and on the join screen shows
  the picture exactly as it will be saved, with nothing over it. Pinch and drag to look
  around, up to four times the saved picture's actual pixels, where each pixel shows as a
  sharp square; double-tap to jump to actual size and back. It changes nothing: Back takes
  you to where you were.
- **Save a copy that fits, under your name:** JPEG or PNG, a quality setting, and an
  optional file-size limit (500 KB to 10 MB, or your own figure). The app finds the highest
  JPEG quality that fits and tells you the size and quality before you save; the file is
  never larger than the limit. Name the copy as you like, or clear the field: it stays
  empty, and the line under it says the name the copy will get. A name already taken gets a
  number instead of replacing the other file. Every copy goes to `Pictures/Photo Bench`,
  and Share sends it on.
- **See and remove metadata:** shows in plain words what each picture carries (location,
  camera model and settings, dates, and more), and the (i) beside a picture's name opens
  every value it holds, grouped by kind. Then it writes clean copies whose picture data is
  not re-encoded. Several pictures at once, each with a box to leave it out; a picture
  with nothing to remove starts unticked.
- **Big photos, phone and tablet:** works on 50-megapixel photos; on a wide screen the
  tools sit beside the picture; light and dark follow your system setting; turning the
  device loses nothing.
- **Colours (new in 1.5):** the palette button on the home screen offers Neutral, the greys the
  app has always worn, or Pastel: the same screens with lavender and mint. Each has a light and
  a dark form, and your system setting still chooses between them. The grey behind a picture is
  the same in both, so the frame does not tint how a photo looks. The choice is remembered.
- **Small and offline:** an app of under 4 MB with no network access at all.

## How to use it

![Cropping a courthouse photo from the left with the magnifier on the edge, drawing an arrow, typing "Main entrance" and turning it by its handle, drawing round the tower with the Blur tool, seeing it pixelated, frosted and then covered in solid blue, opening Preview, then saving with a 1 MB limit](docs/screenshots/in-use.gif)

*On a phone: crop a photo with the magnifier showing the edge, draw an arrow, write a text and turn it by its
handle, draw round a part with Blur and try Pixelate, Frosted and Solid on it, look at it in Preview, and save it under a
1 MB limit. Played about a third faster than it was recorded.*

| Do this | To |
|---|---|
| Pinch or drag with two fingers, anywhere on the picture | Zoom in (up to 8x) and move around; in the editor, the "Fit" button zooms back out |
| Drag with one finger when zoomed in, away from a handle or mark | Move around the picture |
| Drag a corner or edge of the crop box (Crop & turn) | Change the crop, keeping the chosen shape; hold it to see the crop line in the magnifier |
| Drag inside the crop box | Move the crop |
| Drag the ruler sideways (Crop & turn) | Straighten; tap or hold -0.1 and +0.1 for fine steps, 0° to go back to level |
| Drag on the picture with Arrow, Line or Draw chosen (Markup) | Draw that mark |
| Tap the picture with Circle chosen (Markup), or drag out from where its centre should be | Place a circle; Outline and Filled choose its look |
| Drag a selected circle's round handle | Make the circle bigger or smaller; its line keeps its width |
| Tap the picture with Text chosen (Markup) | Start a new text there and type it |
| Tap a mark, then drag it | Select it, then move it; Delete and Done appear while it is selected |
| Drag the round handle on the short stem above a selected text (on another side when the top is off the picture) | Turn the text about its centre, the way your finger goes round it; it snaps level, or to a quarter turn, within 4 degrees. One Undo takes the turn back |
| Drag round a part of the picture with Freehand chosen (Blur) | Draw an area; it closes when you lift |
| Tap the picture with a shape chosen (Blur) | Place the shape there |
| Tap an area (Blur), then drag it | Select it, then move it; Size, Length for an oval or a bar, Delete and Done appear while it is selected. Tap away from it to let go |
| Drag a selected area's round handle | Turn it; it snaps level, or to a quarter turn, when you come near |
| Tap a picture in a join | Select it: its edges get handles, and Replace, Remove, Swap and Reset crop appear |
| Drag a seam handle in a join | Shade the part of the picture on that side of the seam to cut; the pictures keep their sizes |
| Drag a handle on the outer edge of a join | Shade that picture's outer end to cut |
| Let go of a join handle, then tap the green checkmark or the red X beside the picture | Accept the cut, and the layout closes up; or drop it. Back and Undo drop it too, and the handle can be dragged again first |
| Tap Preview (editor or join) | See the picture full screen as it will be saved |
| Tap Home (editor or join) | Go back to the home screen; with changes not saved, you are asked first (Discard or Keep editing) |
| Pinch, drag, or double-tap in Preview | Zoom up to 4x the saved pixels and move around; double-tap for actual size and back to the whole picture; Back closes it |
| Drag a selected picture inside its cell (Fill) | Choose which part of it shows |
| Press and hold a picture in a join, then drag it | Move it to another place |
| Select a picture, tap Swap, tap another | Swap the two |

The tools are in a row under the picture on a phone and beside it on a tablet: Crop &
turn, Markup, Blur and Resize, with Undo, Redo, Reset, Home, Preview and Save at the top. Each
tool's own settings appear below its name, with the Grid row under them. On a very narrow screen or with a large system
font, Save shows as its icon alone.

![The editor on a phone with Crop & turn open: Back, Undo, Redo, Reset, Home and Preview (the eye) at the top beside Save, the crop box with its handles and a 3 x 3 grid over the picture, the shapes from Free to 9:16, the straighten ruler with -0.1 and +0.1, rotate, flip, 0° and Reset crop, and the Grid row with 3 x 3 chosen](docs/screenshots/crop-phone.jpg)

## A look around

The pictures of the editor and the home screen on a phone are of version 1.6.0 as shipped, on an Android emulator. The rest
are older: the two of Preview are of 1.2.0, and the tablet, the joins, the gallery, the save sheet, Remove metadata and Home's
question are of 1.5.0 (so the tool row on the tablet does not show Blur yet). They are in the Neutral colours unless the caption
says Pastel.

![The five shapes of the Blur tool on a lake photo, each in a Solid colour: a blue circle, a green square, a pink star, a yellow oval and a black bar, which is selected and turned by its round handle; below, Delete and Done, the four effects, the nine colours, Size 37 and Length 4.0x](docs/screenshots/blur-shapes-phone.jpg)

![The same picture with the phone on its side: the picture on the left, and beside it the tools, Delete and Done, the four effects, the nine colours, the line "Blur makes a thing hard to read. Only Solid is sure to hide it.", Size and Length](docs/screenshots/blur-landscape-phone.jpg)

![Crop & turn on a lake photo, four times: Neutral in light and in dark, then Pastel in light and in dark. The layout is the same in all four, a 3 x 3 grid lies over the picture, and the grey behind the picture is the same in both styles](docs/screenshots/colours-phone.jpg)

| | | | |
|---|---|---|---|
| ![The gallery on a phone: "Photos, 7 pictures" with Change folder, three pictures across, each whole in its own shape: lake photos, a courthouse and three desert arches](docs/screenshots/gallery-phone.jpg) | ![The gallery's viewer: the courthouse photo full screen, its file name, date and "3 of 7" above, Edit and Remove metadata below](docs/screenshots/gallery-viewer-phone.jpg) | ![A selection in the gallery: "4 selected", three arch photos and a lake photo framed and numbered 1 to 4 in the order picked, Join and Remove metadata below](docs/screenshots/gallery-select-phone.jpg) | ![The home screen in Pastel, dark mode, with the colours menu open: Neutral, "Greys, light or dark", and Pastel, "Lavender and mint, light or dark", which is chosen](docs/screenshots/home-pastel-phone.jpg) |

| | | | |
|---|---|---|---|
| ![Crop & turn on a phone, the right edge of the crop box held mid-drag: the magnifier sits above and to the left of the finger, three times larger, its centre line on the crop edge, with the part to be cropped away shaded and a 3 x 3 grid in the box](docs/screenshots/loupe-crop-phone.jpg) | ![Markup on a phone: the text "Main entrance" in white with an outline, selected and turned about 14 degrees to follow the courthouse's facade, its dashed outline turned with it, and the round rotate handle on a short stem from the outline](docs/screenshots/rotate-text-phone.jpg) | ![Resize on a lake photo: 150% chosen in the second row of presets, "From 4,000 x 2,666", "Result: 6,000 x 3,999 px", with Apply](docs/screenshots/resize-presets-phone.jpg) | ![The save sheet in the Pastel colours with the file name field cleared: the field is empty, and the line under it reads "Left empty, it is saved as horizon-lake_edited.jpg"](docs/screenshots/name-empty-phone.jpg) |

| | | | |
|---|---|---|---|
| ![Four pictures joined in a 2 x 2 grid on a phone, a cut waiting on the bottom right picture: its left part is shaded, and a red X and a green checkmark sit side by side on that picture's own top edge, in the middle of the join; the gap reads 0.3% (15 px) between -1 px and +1 px](docs/screenshots/join-cut-phone.jpg) | ![The same four pictures in a column after a cut at the bottom end was accepted: the bottom picture shorter, the column closed up, a handle at each end and a pair at each seam, the gap row with -1 px and +1 px](docs/screenshots/join-ends-phone.jpg) | ![Remove metadata with three pictures open: a note about file names with an X to dismiss it, and for each picture what it carries, an (i) for every value, and a "Clean this picture" box, one of them unticked, so the button reads "Clean 2 pictures"](docs/screenshots/remove-metadata-phone.jpg) | ![Home pressed in the editor after marks were added: "Discard your changes? Your changes have not been saved.", with Keep editing and Discard](docs/screenshots/home-guard-phone.jpg) |

![A row of four pictures on a phone in landscape, a seam cut waiting: the left part of the third picture is shaded, and the red X and the green checkmark sit side by side on its top edge; the title reads "4 pictures", and a line under the join says it will be saved smaller to stay under the 64 MP limit](docs/screenshots/join-cut-row-phone.jpg)

![Reset in the editor: on the left a lake photo cropped from two sides, with Reset lit in the top bar; on the right the same photo after Reset, back as it was opened, Reset greyed out and Undo still there to bring the edits back](docs/screenshots/reset-phone.jpg)

![Preview on a phone: on the left the marked-up courthouse photo full screen at fit, with nothing over it but the close button; on the right the same Preview after a double-tap at the arrow's tip, at the saved picture's actual size, where the carved inscription beside the door can be read](docs/screenshots/preview-phone.jpg)

![Part of the Preview screen, at its own size, zoomed to four times the saved pixels on a copy of the courthouse photo resized to 400 pixels wide: the arrow's edge steps in square pixels](docs/screenshots/preview-pixels-phone.jpg)

## Before you rely on a blur

![A page with one made-up card number written five times: not covered, then under a Gaussian blur, Pixelate and Frosted glass at strength 50, and under a black Solid](docs/screenshots/blur-effects-phone.jpg)

- **Blurring is not hiding.** Gaussian, Pixelate and Frosted make a thing hard to read. At a low
  Strength it may still be made out, and no check here can promise that a given strength hides a given
  text. For a number, a name or a face that must not be seen, use **Solid**.
- **Draw a Solid a little larger than what it must hide.** It hides what is inside it. In a picture
  saved at its own size, not straightened and not part of a join, nothing under a Solid shows outside it. When
  the picture is resized, straightened or joined, the pixels just outside the Solid's edge can carry a trace
  of what lies just under that edge: a pixel or two when a picture is made smaller or straightened, more where one is
  enlarged. Preview and the editor can show the same.
- **A JPEG already carries traces.** The visible pixels beside a covered thing hold a little of it
  from when the photo was first saved, whatever an app does: one more reason to leave a margin.
- **Let two Solids overlap by an amount you can see.** Where they barely touch along a very long edge, a hair-thin line
  of the picture can show between them.
- **A join's blur can look slightly different** if the app's window changes size, as in split screen, between two saves.
- **Resize last.** After a resize with the shape unlocked, a new shape comes out stretched and its rotate handle
  trails your finger.
- **A tap in the hollow of a narrow outline,** such as a thin U, keeps the area selected: tap well away from it, or use Done.
- **A very small freehand area** cannot be made smaller with Size: delete it and draw it again.
- **Marks stay on top.** Text and arrows are drawn above every area, so a blur does not hide them: delete the
  mark instead.
- The saved copy is one flat picture with no layer in it. Your original is not changed, so it still shows
  everything: share the copy.

## Your pictures and your privacy

- **Nothing leaves the phone unless you share it.** The app has no network permission and
  no storage permission, and Android backup is switched off for it.
- **Your original is never changed.** Every save is a new file in `Pictures/Photo Bench`.
- **The gallery only reads.** It sees the one folder you chose for it (and its subfolders),
  through a read-only grant Android gives when you pick the folder; it keeps nothing of it but
  the folder's address, and its thumbnails are held in memory only. Choose another folder and
  the old grant is given up.
- **Saved files carry no metadata:** no location, camera details, dates, comments,
  thumbnails or content credentials. Only the colour profile is kept, so colours look
  right.
- **Looking is only looking.** The metadata viewer reads the app's own copy of the picture
  and shows the values on screen; it writes none of them to Android's log (a check reads
  the log for planted values and finds none), and they cannot be selected or copied.
- **File names:** an edit or a join is saved under the name in the save sheet, which you
  can change. Remove metadata keeps the picture's own name with `_clean` added when the
  picture comes with one (a picture chosen in the photo picker comes with none and gets a
  dated name). Camera file names often hold the date and time a photo was taken: rename
  the copy if that matters.
- **Copies inside the app:** while you work, the app keeps a copy of your session inside
  its own storage (not in your gallery, not backed up) so nothing is lost if Android closes
  it; it is removed when you leave the picture, or after 7 days at most.

## Good to know

- Needs Android 10 or later.
- **Android hides a photo's location from apps** that do not ask for a location permission,
  and Photo Bench asks for none. So the metadata viewer usually cannot show where a photo
  was taken: it says the location is in the file but Android hid it, and Android may hide
  some of the extra description data (XMP) the same way. The clean copy has no location
  either way.
- Ultra HDR is not kept: edited and cleaned photos from Pixel phones come out as standard
  dynamic range, without the extra brightness on HDR screens.
- HEIC photos cannot be cleaned without re-encoding, so Remove metadata offers a
  high-quality JPEG copy instead, and the viewer shows only what Android's own reader finds
  in a HEIC. Opening HEIC was tested only with one made on an emulator.
- In phone landscape, the keyboard covers most of the picture while you type a text.
- Checked on Android emulators (phones and a tablet on Android 16, a phone on Android 10)
  and, for version 1.0's saving, cleaning, 50 MP photos and the speed of dragging, on a
  Pixel 9 Pro XL (Android 17), where straightening a 50 MP photo ran a little slower than
  the build's own speed target; the additions of 1.1 to 1.6 only on the emulators, apart from the
  Pastel colours, which the operator looked at by hand in a test build of 1.5 and found good.
  The Blur tool has not been run on Android 10. Not yet tried on a real tablet, on Android 11 to 15, or on phones from other makers. The
  things to try first on your own phone and tablet are in
  [the checklist](docs/RUN_LOG.md#closeout).
- **In a filled grid join, a cut does a little more than the shade shows.** The grid takes
  its shape from the trimmed pictures, so after the checkmark the cut picture is scaled to
  the new shape and can lose some of its height (or width) too, and the other pictures'
  framing moves a little. Rows, columns, Fit and Tight cut exactly what was shaded.
- **The X and the checkmark cover part of the picture** since 1.3.2: half of each sits over
  the picture's edge, and zoomed in near the screen's edge they cover more of it; in a grid,
  on an inner edge, both halves are over pictures. On a red or green part of a photo they can
  be harder to see (1.4.3 draws them bolder). On a phone in portrait the join
  screen's top bar has no room for its title and shows none.
- **The text's rotate handle** has no TalkBack action yet, so a text cannot be turned with
  a screen reader.
- **A blurred area cannot be reshaped point by point:** move, size or turn it, or draw it again.
- **The gallery reads a big folder slowly the first time:** on the phone emulator, 2,000
  pictures took 3 to 4 seconds before the first thumbnail, and it then shows at once until the
  app is closed. Your phone's speed is not known yet. It shows pictures, not videos; pictures
  that are only in a cloud service do not appear; the date it shows is the file's, which can
  differ from when the photo was taken; opening a subfolder ends a selection.
- Every known limit is listed in [docs/BUILD.md](docs/BUILD.md#known-limits).

## Under the hood

Kotlin and Jetpack Compose with Material 3, on AndroidX libraries only. An edit never
touches the pixels: the editor keeps one description of the picture (its crop, turn,
straighten angle, size and marks), and the same painter draws that description twice,
from a small preview on screen and from the original at full resolution when you save, so
what you see is what you get. Preview and the magnifier use the same painter once more, on
just the part of the original they show, decoded at the zoom's scale. Cleaning and the
metadata viewer work on the file's bytes, never on the picture. The stack, the build
commands, what was checked and by whom, and the design are in [docs/BUILD.md](docs/BUILD.md), [architecture.md](architecture.md) and the
[run log](docs/RUN_LOG.md).

## What's new in 1.6

A blur tool, asked for in one message: Blur sits between Markup and Resize in the editor, for a single picture
and for a join. Mark an area freehand or with one of five shapes, move, size and turn it, and give it a
Gaussian blur, Pixelate, Frosted glass or a Solid colour. A blur beside a Solid spreads the Solid's colour, not what the Solid
hides. Undo, Redo, Reset, Preview and Save treat areas like every other edit, and the saved file shows them where the screen does.
The home screen and the help text now name it. Nothing was taken away.
[1.6.0](docs/release/photo-bench-1.6.0.apk) installs over 1.5.0 as an update, and is signed with the same key as every
earlier version.

## What's new in 1.5

An optional second set of colours, asked for because dark mode looked a little too much of one
colour. The palette button on the home screen, beside the info button, opens a menu of two: Neutral,
the greys of every earlier version and still what the app starts with, and Pastel, the same design
with lavender on the home tiles, switches, sliders' thumbs and text buttons, and mint on Save, the
chosen tool, chosen chips, the fine-step buttons and the gallery's folder tiles. Each has a light and
a dark form; the system's setting still chooses between them. Nothing was moved or reworded: only the
colours change, and the grey behind a picture stays the same grey in both. The choice applies at once
to every screen and is remembered. [1.5.0](docs/release/photo-bench-1.5.0.apk) installs over 1.4.3
and every earlier version.

## What's new in 1.4

A gallery, asked for so that browsing need not go through another app: "Open gallery" above
"Edit a picture" shows the pictures of a folder you choose, with a full-screen viewer and a
selection that goes to Edit, Join or Remove metadata. Back from any of them returns to the
gallery. And Resize gains a second row of presets, 125% to 200%, beside the % box under the
first. [1.4.0](docs/release/photo-bench-1.4.0.apk) installs over 1.3.4 and every earlier version.

**1.4.1** lets you pinch the gallery's grid to choose how many pictures go across: spread for fewer
and bigger, pinch in for more, a column at a time while your fingers move, from six down to one in
portrait (more in landscape). The choice is remembered. At three columns or fewer each picture shows
whole, in its own portrait or landscape shape, in a staggered layout; above that the tiles are square
as before. On a phone whose grid already showed three across in 1.4.0, it now opens full frame.
[1.4.1](docs/release/photo-bench-1.4.1.apk) installs over 1.4.0 and every earlier version.

**1.4.2** adds a grid over the picture in the editor: a Grid row under every tool's panel, and under
the editor with no tool open, offers None, 3 x 3, 4 x 4 and Golden (lines at about 38% and 62% each
way). The chosen grid shows while you edit and is remembered; it starts at None. Dragging the crop box
always shows a grid, in your pattern (with None chosen, the last one you picked, 3 x 3 at first);
straightening still shows its fine grid. The Preview and the saved file never show it. In landscape on
a phone the row is a short scroll down the side panel. [1.4.2](docs/release/photo-bench-1.4.2.apk)
installs over 1.4.1 and every earlier version.

**1.4.3** changes three things on the join screen. In a grid, a cut's X and checkmark sit on the edge
of the picture being cut (its top edge, or its right edge), not on the outer edge of the whole join.
They are drawn bolder, with strokes nearly twice as thick (about 4 dp), so they hold up better over a busy picture.
And the gap has a -1 px and a +1 px either side of its slider: one pixel a tap, repeating while held,
one Undo step a press, as straighten's -0.1 and +0.1 do; its value now sits on the Gap line and stays
on one line at any size. [1.4.3](docs/release/photo-bench-1.4.3.apk) installs over 1.4.2 and every
earlier version.

## What's new in 1.3

Four changes, asked for after 1.2 was tried by hand. A selected text has a rotate handle,
like a circle's, that turns it to any angle and snaps it level. Home, right of Reset in the
editor and on the join screen, goes straight back to the home screen, asking first if
anything is not saved. On the join screen the X and the checkmark are now a plain red X
and green checkmark, smaller, with no disc behind them, and they sit just outside the
picture instead of on it: above it, side by side, for an up-and-down cut line, and at its
right, the X over the checkmark, for a side-to-side one. And a name field cleared in the
save sheet now stays empty, where 1.2 showed the default name in grey inside it until you
typed; the line under it still says what the copy will be called.
[1.3.0](docs/release/photo-bench-1.3.0.apk) installs over 1.2.0, 1.1.0 and 1.0.0 as an
update; the earlier files are kept beside it in `docs/release/`.

**1.3.1** changes one thing: on the join screen Back, Undo, Redo, Reset and Home now sit
together on the left, as in the editor, with Preview and Next on the right.
[1.3.1](docs/release/photo-bench-1.3.1.apk) installs over 1.3.0 and every earlier version.

**1.3.2** changes two things. The notes at the top of Remove metadata (the Ultra HDR note
and the file-name note) each have an X: a note you dismiss is not shown again. And on the
join screen the X and the checkmark sit halfway over the picture's edge instead of beside
it, so the room 1.3 kept free for them goes back to the picture: in phone portrait the test
row of two pictures shows about 15% wider at fit than in 1.3.1.
[1.3.2](docs/release/photo-bench-1.3.2.apk) installs over 1.3.1 and every earlier version.

**1.3.3** changes one thing, on Remove metadata with more than one picture open: each JPEG,
PNG and WebP card has a "Clean this picture" box, so you can leave a picture out, and a
picture with nothing to remove (it carries no metadata, or only the orientation the copy
keeps) starts unticked. Your own ticks win, and turning the phone or the app being closed in
the background keeps them. A HEIC card keeps its "Make a JPEG copy" box, which already
chooses whether a copy is made. One picture alone has no box and is cleaned as before.
[1.3.3](docs/release/photo-bench-1.3.3.apk) installs over 1.3.2 and every earlier version.

**1.3.4** comes with the repository going public under the MIT License: About Photo Bench
gains a "Made by" section that names its maker (Kris E. Granholm, highsierralabs), gives
the source address as plain text and shows the MIT License. Nothing else changed.
[1.3.4](docs/release/photo-bench-1.3.4.apk) installs over 1.3.3 and every earlier version.

## What's new in 1.2

Three additions, asked for after 1.1 was tried by hand: Preview, a full-screen look at the
picture as it will be saved, from the editor and the join screen, with pinch-zoom to four
times its actual pixels; a magnifier that follows your finger while you drag a crop edge
or a join handle, with a line through its centre where the cut falls; and cut, then
confirm on the join screen, where a drag shades what will go and the pictures keep their
sizes until you tap the checkmark. One behaviour of 1.1 changed with it: a join no longer
closes up while you drag, only when you accept the cut.
[1.2.0](docs/release/photo-bench-1.2.0.apk) installs over 1.1.0 and 1.0.0 as an update;
both earlier files are kept beside it in `docs/release/`.

## What's new in 1.1

Five additions, asked for after the first version was tried by hand: circles in Markup,
outlined or filled; Reset in the editor and the join screen; trim handles at the outer ends
of a join; a name for the copy in the save sheet; and the metadata viewer behind the (i) in
Remove metadata. Nothing of 1.0 was taken away, and 1.1.0 installs over 1.0.0 as an update.
The 1.0.0 file is kept beside it in [`docs/release/`](docs/release/photo-bench-1.0.0.apk).

## Build cost

Built by autonomous runs of the go-claude-go skill in Claude Code: version 1.0.0 on
2026-12-17 and 18, version 1.1.0 on 2026-12-18 from the operator's five requests,
version 1.2.0 the same evening from three more, and version 1.3.0, started late that
evening, from four more. Versions 1.3.1 to 1.4.0 followed on 2026-12-19 from the operator's
later requests; 1.4.0 took about 4 h 50 min, with 2 subagents (Opus 5.5) and Codex CLI on
`gpt-6.3-astra` reviewing in 3 requests. Versions 1.4.1 to 1.5.0 followed on 2026-12-19 and 20, each from one
request of the operator's, made by the session itself with no subagents and no review round. Their metered cost was
not measured separately. Version 1.6.0 (the blur tool) followed on 2026-12-23 and 24 from one request: about 11 h 39 min of work with Claude Fable 5.2 orchestrating, 23 subagents (18 Opus, 5 Sonnet) and Codex CLI on
`gpt-6.3-astra` reviewing in 3 requests; the session meter read $206.52 for it.

| | Version 1.3.0 | Version 1.2.0 | Version 1.1.0 | Version 1.0.0 |
|---|---|---|---|---|
| Time | 2 h 44 min, all active | 4 h 47 min, all active | 4 h 17 min, all active | 10 h 50 min, all active |
| The operator's part | One message and three answers | One message, four answers, one more answer (an added repair round) | One message and four answers | The brief and the design approval |
| Agents | Claude Opus 5.5 orchestrating, with 12 subagents (all Opus 5.5); Codex CLI on `gpt-6.3-astra` reviewing in 3 requests | Claude Opus 5.5 orchestrating, with 12 subagents (11 Opus 5.5, 1 Sonnet 5.5); Codex CLI on `gpt-6.3-astra` reviewing in 3 requests | Claude Opus 5.5 orchestrating, with 30 subagents (25 Opus 5.5, 4 Sonnet 5.5, 1 Haiku 5.5); Codex CLI on `gpt-6.3-astra` reviewing in 3 requests | Claude Fable 5.2 orchestrating, with 41 subagents (39 Opus 5.5, 2 Sonnet 5.5); Codex CLI on `gpt-6.3-astra` reviewing in 3 requests |
| Output | 0.7 million tokens over 1,108 API responses | 1.4 million tokens over 1,647 API responses | 1.9 million tokens over 2,477 API responses | 4.8 million tokens over 3,949 API responses |
| Metered cost | $88.41 | $162.39 | $180.78 | $431.50 |

Metered cost is Claude Code's session meter at API prices: an estimate on a subscription,
not a bill. The breakdown by agent and by stage, and what each figure covers, is in
[docs/BUILD.md](docs/BUILD.md#build-cost).

## License

Photo Bench is released under the MIT License: see [LICENSE](LICENSE). Copyright (c) 2026
Kris E. Granholm. The app ships only AndroidX, Jetpack Compose and Kotlin libraries, all under
the Apache License 2.0; they are listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). The
photographs in `docs/screenshots/` are public domain; their sources are in
[docs/BUILD.md](docs/BUILD.md#pictures-in-the-screenshots).
