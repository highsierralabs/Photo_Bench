package com.highsierralabs.photobench.ui.common

import androidx.annotation.DrawableRes

/**
 * The one icon set for every module (reconcile.md, D-24): 24 x 24 dp vector drawables drawn for ui/common, strokes 2 dp with
 * round ends, black, so Material 3's Icon tints them. Use `Icon(painterResource(BenchIcons.Undo), contentDescription)`.
 * EditorTool.icon takes one of these.
 */
object BenchIcons {
    @DrawableRes val Undo: Int = R.drawable.pb_ic_undo
    @DrawableRes val Redo: Int = R.drawable.pb_ic_redo
    @DrawableRes val Back: Int = R.drawable.pb_ic_back
    @DrawableRes val Close: Int = R.drawable.pb_ic_close
    @DrawableRes val Check: Int = R.drawable.pb_ic_check
    @DrawableRes val More: Int = R.drawable.pb_ic_more
    @DrawableRes val Fit: Int = R.drawable.pb_ic_fit
    @DrawableRes val Reset: Int = R.drawable.pb_ic_reset
    @DrawableRes val Info: Int = R.drawable.pb_ic_info
    @DrawableRes val Crop: Int = R.drawable.pb_ic_crop
    @DrawableRes val RotateLeft: Int = R.drawable.pb_ic_rotate_left
    @DrawableRes val RotateRight: Int = R.drawable.pb_ic_rotate_right
    @DrawableRes val FlipHorizontal: Int = R.drawable.pb_ic_flip_horizontal
    @DrawableRes val FlipVertical: Int = R.drawable.pb_ic_flip_vertical
    @DrawableRes val Straighten: Int = R.drawable.pb_ic_straighten
    @DrawableRes val Resize: Int = R.drawable.pb_ic_resize
    @DrawableRes val Markup: Int = R.drawable.pb_ic_markup
    @DrawableRes val Text: Int = R.drawable.pb_ic_text
    @DrawableRes val Arrow: Int = R.drawable.pb_ic_arrow
    @DrawableRes val Line: Int = R.drawable.pb_ic_line
    @DrawableRes val Freehand: Int = R.drawable.pb_ic_freehand
    @DrawableRes val Delete: Int = R.drawable.pb_ic_delete
    @DrawableRes val Share: Int = R.drawable.pb_ic_share
    @DrawableRes val Save: Int = R.drawable.pb_ic_save
    @DrawableRes val Add: Int = R.drawable.pb_ic_add
    @DrawableRes val Remove: Int = R.drawable.pb_ic_remove
    @DrawableRes val Replace: Int = R.drawable.pb_ic_replace
    @DrawableRes val Swap: Int = R.drawable.pb_ic_swap
    @DrawableRes val LayoutRow: Int = R.drawable.pb_ic_layout_row
    @DrawableRes val LayoutColumn: Int = R.drawable.pb_ic_layout_column
    @DrawableRes val LayoutGrid: Int = R.drawable.pb_ic_layout_grid
    @DrawableRes val Trim: Int = R.drawable.pb_ic_trim
    @DrawableRes val Palette: Int = R.drawable.pb_ic_palette
    @DrawableRes val Clean: Int = R.drawable.pb_ic_clean

    // Version 1.1 (DC-01, T13 M7).
    /** An outline ring: the markup tool chip for a circle mark (ED-8). */
    @DrawableRes val Circle: Int = R.drawable.pb_ic_circle
    /** A filled disc, the ring's size: the fill toggle of a circle mark (ED-8). */
    @DrawableRes val CircleFilled: Int = R.drawable.pb_ic_circle_filled
    /**
     * Reset (ED-9): back to the picture as opened, one undoable step; sits beside Undo and Redo. A counter-clockwise ring with its gap at
     * the top and a dot at the centre. Not [Reset], which the crop tool keeps for "reset crop".
     */
    @DrawableRes val ResetAll: Int = R.drawable.pb_ic_reset_all

    // Version 1.2 (DC-02, T13 M9).
    /** Preview (ED-10): an eye; opens the picture full screen as it will be saved. Label: `R.string.pb_preview`. */
    @DrawableRes val Preview: Int = R.drawable.pb_ic_preview
    /**
     * Accept a pending change (JN-9's "Apply cut"): the same checkmark as [Check], named for what it does. Monochrome, tinted
     * by Icon (nothing rests on green versus red); label it, e.g. `R.string.pb_apply_cut`.
     */
    @DrawableRes val Accept: Int = R.drawable.pb_ic_check
    /** Drop a pending change (JN-9's "Cancel cut"): the same X as [Close]. Label it, e.g. `R.string.pb_cancel_cut`. */
    @DrawableRes val Drop: Int = R.drawable.pb_ic_close

    // Version 1.3 (DC-04, T13 M13).
    /**
     * Home (ED-13): ends the flow at the app's home screen; sits right of Reset in the editor's and the join's top bars. A house
     * outline with a door. Label: `R.string.pb_home`.
     */
    @DrawableRes val Home: Int = R.drawable.pb_ic_home

    // Version 1.4 (DC-06, T13 M14).
    /** The gallery (GL-1): a picture frame with a hill and a sun; the home screen's "Open gallery". Label it in the caller. */
    @DrawableRes val Gallery: Int = R.drawable.pb_ic_gallery
    /** A folder (GL-2, GL-3): the gallery's folder tiles and "Change folder". Label it in the caller. */
    @DrawableRes val Folder: Int = R.drawable.pb_ic_folder

    // Version 1.6 (DC-07, T13 M18): the blur tool (BL-1, BL-3). Its other kinds use [Freehand] and [Circle].
    /** The Blur tool (BL-1): a disc dissolving into dots. Label it in the caller. */
    @DrawableRes val Blur: Int = R.drawable.pb_ic_blur
    /** An outline ellipse: the Oval area kind. */
    @DrawableRes val Oval: Int = R.drawable.pb_ic_oval
    /** An outline square: the Square area kind. */
    @DrawableRes val Square: Int = R.drawable.pb_ic_square
    /** A long, flat rectangle: the Bar area kind. */
    @DrawableRes val Bar: Int = R.drawable.pb_ic_bar
    /** A five-pointed star, first point up: the Star area kind. */
    @DrawableRes val Star: Int = R.drawable.pb_ic_star

    /** Every icon with its name, in the order above (the debug host's icons scene). */
    val all: List<Pair<String, Int>> by lazy {
        listOf(
            "Undo" to Undo, "Redo" to Redo, "Back" to Back, "Close" to Close, "Check" to Check, "More" to More, "Fit" to Fit,
            "Reset" to Reset, "Info" to Info, "Crop" to Crop, "RotateLeft" to RotateLeft, "RotateRight" to RotateRight,
            "FlipHorizontal" to FlipHorizontal, "FlipVertical" to FlipVertical, "Straighten" to Straighten, "Resize" to Resize,
            "Markup" to Markup, "Text" to Text, "Arrow" to Arrow, "Line" to Line, "Freehand" to Freehand, "Delete" to Delete,
            "Share" to Share, "Save" to Save, "Add" to Add, "Remove" to Remove, "Replace" to Replace, "Swap" to Swap,
            "LayoutRow" to LayoutRow, "LayoutColumn" to LayoutColumn, "LayoutGrid" to LayoutGrid, "Trim" to Trim,
            "Palette" to Palette, "Clean" to Clean, "Circle" to Circle, "CircleFilled" to CircleFilled, "ResetAll" to ResetAll,
            "Preview" to Preview, "Accept" to Accept, "Drop" to Drop, "Home" to Home, "Gallery" to Gallery, "Folder" to Folder,
            "Blur" to Blur, "Oval" to Oval, "Square" to Square, "Bar" to Bar, "Star" to Star,
        )
    }
}
