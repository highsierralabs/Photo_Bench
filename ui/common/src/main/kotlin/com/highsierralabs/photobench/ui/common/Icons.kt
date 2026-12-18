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

    /** Every icon with its name, in the order above (the debug host's icons scene). */
    val all: List<Pair<String, Int>> by lazy {
        listOf(
            "Undo" to Undo, "Redo" to Redo, "Back" to Back, "Close" to Close, "Check" to Check, "More" to More, "Fit" to Fit,
            "Reset" to Reset, "Info" to Info, "Crop" to Crop, "RotateLeft" to RotateLeft, "RotateRight" to RotateRight,
            "FlipHorizontal" to FlipHorizontal, "FlipVertical" to FlipVertical, "Straighten" to Straighten, "Resize" to Resize,
            "Markup" to Markup, "Text" to Text, "Arrow" to Arrow, "Line" to Line, "Freehand" to Freehand, "Delete" to Delete,
            "Share" to Share, "Save" to Save, "Add" to Add, "Remove" to Remove, "Replace" to Replace, "Swap" to Swap,
            "LayoutRow" to LayoutRow, "LayoutColumn" to LayoutColumn, "LayoutGrid" to LayoutGrid, "Trim" to Trim,
            "Palette" to Palette, "Clean" to Clean,
        )
    }
}
