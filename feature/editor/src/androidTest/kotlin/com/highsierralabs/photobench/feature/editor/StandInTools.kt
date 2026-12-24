package com.highsierralabs.photobench.feature.editor

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.highsierralabs.photobench.contracts.EditorTool
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.contracts.ToolHost
import com.highsierralabs.photobench.contracts.ToolSession
import com.highsierralabs.photobench.feature.editor.test.R
import com.highsierralabs.photobench.ui.common.BenchIcons

/** A tool that is only its place in the row: an icon and a label, no overlay and no controls. */
private class StandInTool(
    override val id: String,
    @StringRes override val label: Int,
    @DrawableRes override val icon: Int,
) : EditorTool {
    override val frame: ToolFrame = ToolFrame.OUTPUT

    @Composable
    override fun rememberSession(host: ToolHost): ToolSession = remember {
        object : ToolSession {
            @Composable
            override fun Overlay(modifier: Modifier) = Box(modifier)

            @Composable
            override fun Controls(modifier: Modifier) = Box(modifier)

            override fun finishPending() {}
        }
    }
}

/**
 * (v1.6, DC-07) The app's tool row with four tools, in the app's order: Crop & turn, Markup, Blur, Resize. Markup and Blur
 * are stand-ins with the real labels (their modules are not this one's); the icons are only of the right size.
 */
internal fun fourTools(): List<EditorTool> {
    val (geometry, resize) = editorOwnTools()
    return listOf(
        geometry,
        StandInTool("markup", R.string.pb_editor_standin_markup, BenchIcons.Markup),
        StandInTool("blur", R.string.pb_editor_standin_blur, BenchIcons.Freehand),
        resize,
    )
}
