package com.highsierralabs.photobench.core.model

/** Source px removed per edge (each >= 0). */
data class Trim(val left: Int = 0, val top: Int = 0, val right: Int = 0, val bottom: Int = 0) {
    init {
        require(left >= 0 && top >= 0 && right >= 0 && bottom >= 0) { "trims must be >= 0" }
    }
}

/** Each in [-1, 1]; 0 centred; -1 left/top. */
data class FillOffset(val x: Double = 0.0, val y: Double = 0.0) {
    init {
        require(x in -1.0..1.0 && y in -1.0..1.0) { "fill offsets must be in [-1, 1]" }
    }
}

/** rows x columns: 1xn is a row, nx1 a column (D-T00-13). */
data class JoinGrid(val rows: Int, val cols: Int) {
    init {
        require(rows >= 1 && cols >= 1) { "a grid needs at least one row and one column" }
    }
}

enum class GridMode { FILL, FIT, TIGHT }

data class JoinCell(
    /** Stable, unique in the doc; kept by move and swap; a replaced picture gets a new id. */
    val id: String,
    /** Its size is the cell's upright size. */
    val source: SourceRef.File,
    val trim: Trim = Trim(),
    val fill: FillOffset = FillOffset(),
)

data class JoinDoc(
    /** Reading order. */
    val cells: List<JoinCell>,
    val grid: JoinGrid,
    val mode: GridMode = GridMode.FILL,
    /** Output px, 0..[Limits.JOIN_MAX_GAP]. */
    val gap: Int = 0,
    val background: Int = Argb.WHITE,
    /** An outer border of gap width. */
    val border: Boolean = false,
) {
    init {
        require(gap in 0..Limits.JOIN_MAX_GAP) { "gap must be 0..${Limits.JOIN_MAX_GAP}, got $gap" }
        require(cells.map { it.id }.toSet().size == cells.size) { "cell ids must be unique" }
    }
}

data class CellPlacement(
    val index: Int,
    val id: String,
    /** The cell's box in the grid, canvas px. */
    val slot: IntRect,
    /** Where the picture is drawn, canvas px; equals slot except in fit mode. */
    val dst: IntRect,
    /** The cell's upright source px after trim and the fill window. */
    val src: RectD,
)

data class JoinLayout(
    /** After the cap: the size the join is saved at. */
    val canvas: IntSize,
    /** Before the cap. */
    val natural: IntSize,
    /** Content scale applied by the cap, (0, 1]. */
    val scale: Double,
    val capped: Boolean,
    val cells: List<CellPlacement>,
    /** Background slots of a short last row (fill and fit). */
    val emptySlots: List<IntRect>,
)
