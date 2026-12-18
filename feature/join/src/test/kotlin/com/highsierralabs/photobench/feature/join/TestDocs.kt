package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.JoinCell
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.SourceRef

internal object TestDocs {
    fun ref(i: Int, w: Int, h: Int): SourceRef.File =
        SourceRef.File("s-test/src-$i.jpg", PictureFormat.JPEG, IntSize(w, h), 1, "p$i.jpg", "image/jpeg")

    /** Pictures of unlike shapes. */
    val SHAPES = listOf(1200 to 800, 600 to 900, 800 to 800, 1000 to 500, 500 to 1000, 900 to 600, 700 to 700, 1100 to 700, 640 to 960)

    fun doc(n: Int, grid: JoinGrid, mode: GridMode = GridMode.FILL): JoinDoc =
        JoinDoc((0 until n).map { i -> JoinCell("c${i + 1}", ref(i, SHAPES[i].first, SHAPES[i].second)) }, grid, mode)
}
