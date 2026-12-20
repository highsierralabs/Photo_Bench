package com.highsierralabs.photobench.testing.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.highsierralabs.photobench.contracts.EditorTool
import com.highsierralabs.photobench.contracts.Imaging
import com.highsierralabs.photobench.contracts.Preview
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.contracts.ToolHost
import com.highsierralabs.photobench.contracts.ToolSession
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.EditSession
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.testing.host.HostExtras
import com.highsierralabs.photobench.ui.common.BenchIcons
import com.highsierralabs.photobench.ui.common.BenchScaffold
import com.highsierralabs.photobench.ui.common.ColourStyle
import com.highsierralabs.photobench.ui.common.PhotoBenchTheme
import com.highsierralabs.photobench.ui.common.R as CommonR
import com.highsierralabs.photobench.ui.common.ViewportState
import com.highsierralabs.photobench.ui.common.ZoomableViewport

/** PhotoBenchTheme with darkTheme from extras.theme (light, dark, or the system's) and, since v1.5, the style from pb.style (pastel, else neutral). */
@Composable
fun HostTheme(extras: HostExtras, content: @Composable () -> Unit) {
    val dark = when (extras.theme) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    PhotoBenchTheme(darkTheme = dark, style = hostStyle(extras), content = content)
}

/** (v1.5) The colours a debug host was asked for: pb.style=pastel, else the neutral style. */
fun hostStyle(extras: HostExtras): ColourStyle = if (extras.string("pb.style") == "pastel") ColourStyle.PASTEL else ColourStyle.NEUTRAL

object ToolTestTags {
    const val VIEWPORT: String = "pb.test.viewport"
    const val UNDO: String = "pb.test.undo"
    const val REDO: String = "pb.test.redo"
}

/**
 * The stand-in tool host (T06 R1): implements ToolHost over EditSession<EditDoc> by the rules of contracts' ToolHost KDoc,
 * as the editor (T05) does: propose never touches the history; commit pushes once (a document equal to the committed one
 * pushes nothing) and drops the proposal; cancel drops the proposal; undo and redo first call the active session's
 * finishPending(). Snapshot-backed; main thread. Keep it in a ViewModel ([rememberToolTestHostState]) so it survives
 * recreate(): the history, a pending proposal and the viewport's zoom all do.
 */
@Stable
class ToolTestHostState(initial: EditDoc, val preview: Preview, val imaging: Imaging) {
    var session: EditSession<EditDoc> by mutableStateOf(EditSession.of(initial))
        private set

    /** History entries (the initial document counts as one). */
    val historySize: Int get() = session.history.size

    /** Calls of host.commit, whether or not they pushed. */
    var commitCount: Int by mutableIntStateOf(0)
        private set

    /** Calls of host.propose. */
    var proposalCount: Int by mutableIntStateOf(0)
        private set

    /** The viewport's view; held here so it survives recreate() with the rest. */
    val viewport: ViewportState = ViewportState()

    internal var frame: ToolFrame by mutableStateOf(ToolFrame.OUTPUT)
    internal var activeSession: ToolSession? = null

    /** frame px -> viewport px: the viewport's contentToScreen. */
    val frameToScreen: Affine get() = viewport.contentToScreen

    /** source px -> viewport px for the frame shown (OUTPUT: shown.sourceToOutput(); TURNED: geometry.sourceToTurned). */
    val sourceToScreen: Affine get() = sourceToFrame(session.shown, frame) then viewport.contentToScreen

    val host: ToolHost = object : ToolHost {
        override val shown: EditDoc get() = session.shown
        override val committed: EditDoc get() = session.committed
        override val sourceSize: IntSize get() = session.shown.sourceSize
        override val frame: ToolFrame get() = this@ToolTestHostState.frame
        override val frameToScreen: Affine get() = this@ToolTestHostState.frameToScreen
        override val sourceToScreen: Affine get() = this@ToolTestHostState.sourceToScreen
        override val viewportSize: IntSize get() = viewport.viewportSize

        override fun propose(doc: EditDoc) {
            proposalCount++
            session = session.propose(doc)
        }

        override fun commit(doc: EditDoc) {
            commitCount++
            session = session.commit(doc)
        }

        override fun cancel() {
            session = session.cancel()
        }
    }

    /** Set up a document without the UI (one history entry unless it equals the committed one). */
    fun commitDirect(doc: EditDoc) {
        session = session.commit(doc)
    }

    fun undo() {
        activeSession?.finishPending()
        session = session.undo()
    }

    fun redo() {
        activeSession?.finishPending()
        session = session.redo()
    }

    companion object {
        fun sourceToFrame(doc: EditDoc, frame: ToolFrame): Affine = when (frame) {
            ToolFrame.OUTPUT -> doc.sourceToOutput()
            ToolFrame.TURNED -> doc.geometry.sourceToTurned(doc.sourceSize)
        }

        /** OUTPUT: shown.outputPixelSize(); TURNED: geometry.turnedFrameSize(sourceSize). */
        fun frameSize(doc: EditDoc, frame: ToolFrame): IntSize = when (frame) {
            ToolFrame.OUTPUT -> doc.outputPixelSize()
            ToolFrame.TURNED -> doc.geometry.turnedFrameSize(doc.sourceSize)
        }
    }
}

private class ToolTestHostHolder(val state: ToolTestHostState) : ViewModel()

/** The state, in a ViewModel keyed by key, so it survives recreate(). create runs once per key per ViewModel store. */
@Composable
fun rememberToolTestHostState(key: String = "pb.toolTestHost", create: () -> ToolTestHostState): ToolTestHostState =
    viewModel(key = key) { ToolTestHostHolder(create()) }.state

/**
 * BenchScaffold with a minimal top bar (Undo tagged pb.test.undo, Redo pb.test.redo), a ZoomableViewport (tagged
 * pb.test.viewport) whose content is the tool's frame (OUTPUT: shown.outputPixelSize(); TURNED: the turned frame) painted with
 * imaging.paint(canvas, shown, preview, tool.frame, contentToScreen), the session's Overlay inside the viewport and its
 * Controls in the controls slot.
 */
@Composable
fun ToolTestHost(tool: EditorTool, state: ToolTestHostState, modifier: Modifier = Modifier) {
    SideEffect { state.frame = tool.frame }
    val session = tool.rememberSession(state.host)
    SideEffect { state.activeSession = session }
    val shown = state.session.shown
    BenchScaffold(
        modifier = modifier,
        topBar = {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { state.undo() }, enabled = state.session.canUndo, modifier = Modifier.testTag(ToolTestTags.UNDO)) {
                    Icon(painterResource(BenchIcons.Undo), stringResource(CommonR.string.pb_undo))
                }
                IconButton(onClick = { state.redo() }, enabled = state.session.canRedo, modifier = Modifier.testTag(ToolTestTags.REDO)) {
                    Icon(painterResource(BenchIcons.Redo), stringResource(CommonR.string.pb_redo))
                }
                Text(
                    stringResource(tool.label),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        },
        picture = {
            ZoomableViewport(
                state = state.viewport,
                contentSize = ToolTestHostState.frameSize(shown, tool.frame),
                modifier = Modifier.fillMaxSize().testTag(ToolTestTags.VIEWPORT),
                draw = { m -> state.imaging.paint(drawContext.canvas.nativeCanvas, state.session.shown, state.preview, tool.frame, m) },
            ) {
                session.Overlay(Modifier.fillMaxSize())
            }
        },
        controls = { session.Controls(Modifier.fillMaxWidth()) },
    )
}
