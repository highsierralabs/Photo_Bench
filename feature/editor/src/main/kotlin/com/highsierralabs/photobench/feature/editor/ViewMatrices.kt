package com.highsierralabs.photobench.feature.editor

import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.RectD

/**
 * The editor's matrices (pure). The viewport's content is the frame: frame px are content px, so frameToScreen is the
 * viewport's contentToScreen. OUTPUT: the saved picture (crop, times scale); TURNED: the whole straightened picture.
 */
object ViewMatrices {
    /** OUTPUT: doc.outputPixelSize(); TURNED: the turned frame (quarter turns only, so it does not move during a drag). */
    fun frameSize(doc: EditDoc, frame: ToolFrame): IntSize = when (frame) {
        ToolFrame.OUTPUT -> doc.outputPixelSize()
        ToolFrame.TURNED -> doc.geometry.turnedFrameSize(doc.sourceSize)
    }

    /** OUTPUT: doc.sourceToOutput(); TURNED: geometry.sourceToTurned(sourceSize). The same maps Imaging.paint uses. */
    fun sourceToFrame(doc: EditDoc, frame: ToolFrame): Affine = when (frame) {
        ToolFrame.OUTPUT -> doc.sourceToOutput()
        ToolFrame.TURNED -> doc.geometry.sourceToTurned(doc.sourceSize)
    }

    fun sourceToScreen(doc: EditDoc, frame: ToolFrame, frameToScreen: Affine): Affine = sourceToFrame(doc, frame) then frameToScreen

    /** Where the picture is on screen: the output rectangle (OUTPUT) or the crop box (TURNED), in viewport px. */
    fun pictureOnScreen(doc: EditDoc, frame: ToolFrame, frameToScreen: Affine): RectD = when (frame) {
        ToolFrame.OUTPUT -> frameToScreen.mapRect(RectD.of(doc.outputPixelSize()))
        ToolFrame.TURNED -> frameToScreen.mapRect(doc.geometry.crop)
    }
}
