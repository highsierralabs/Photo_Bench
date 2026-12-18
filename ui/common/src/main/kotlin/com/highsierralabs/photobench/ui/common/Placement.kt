package com.highsierralabs.photobench.ui.common

import com.highsierralabs.photobench.core.model.Limits

enum class ToolPlacement { UNDER, BESIDE }

/** BESIDE when widthDp >= Limits.WIDE_MIN_WIDTH_DP and widthDp > heightDp (architecture.md §5, PL-1). Pure. */
fun toolPlacement(widthDp: Float, heightDp: Float): ToolPlacement =
    if (widthDp >= Limits.WIDE_MIN_WIDTH_DP && widthDp > heightDp) ToolPlacement.BESIDE else ToolPlacement.UNDER

/** Test tags of [BenchScaffold]'s slots. */
object BenchTags {
    const val PICTURE: String = "pb.scaffold.picture"
    const val CONTROLS: String = "pb.scaffold.controls"
    const val RAIL: String = "pb.scaffold.rail"
}
