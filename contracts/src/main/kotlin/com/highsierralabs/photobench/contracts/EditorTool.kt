package com.highsierralabs.photobench.contracts

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntSize

/** OUTPUT: output px (crop, times scale). TURNED: turned-frame px, scale ignored, the whole straightened picture. */
enum class ToolFrame { OUTPUT, TURNED }

/**
 * Implemented by the editor (T05) and by testing-ui's ToolTestHost (T13), both over EditSession, so a tool that works in one works in the
 * other. Every val is snapshot-backed (read in a draw lambda it invalidates drawing only). Main thread only. propose never touches the
 * undo stack and may be called every frame; commit pushes once (a doc equal to committed pushes nothing) and drops the proposal; cancel
 * drops the proposal; the host calls ToolSession.finishPending() before an undo, a redo, a tool switch, a save and leaving the screen;
 * two-pointer gestures always belong to the viewport (ui/common, T13). Persisting the history is not the host's job here (T10 does it).
 */
@Stable
interface ToolHost {
    val shown: EditDoc
    val committed: EditDoc
    val sourceSize: IntSize
    val frame: ToolFrame

    /** frame px -> viewport px. */
    val frameToScreen: Affine

    /** source px -> viewport px, for the frame shown. */
    val sourceToScreen: Affine
    val viewportSize: IntSize

    fun propose(doc: EditDoc)
    fun commit(doc: EditDoc)
    fun cancel()
}

@Stable
interface ToolSession {
    /** Above the picture; pointer input before the viewport. */
    @Composable
    fun Overlay(modifier: Modifier)

    @Composable
    fun Controls(modifier: Modifier)

    /** Commit what is half-finished (text being typed). */
    fun finishPending()
}

interface EditorTool {
    /** Stable, persisted. */
    val id: String

    /** ui/common's icon set (T13). */
    @get:DrawableRes
    val icon: Int

    @get:StringRes
    val label: Int
    val frame: ToolFrame

    @Composable
    fun rememberSession(host: ToolHost): ToolSession
}
