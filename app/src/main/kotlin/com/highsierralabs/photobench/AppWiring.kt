package com.highsierralabs.photobench

import android.content.Context
import com.highsierralabs.photobench.contracts.MarkPainter
import com.highsierralabs.photobench.core.meta.FileStripper
import com.highsierralabs.photobench.core.model.MetadataStripper
import com.highsierralabs.photobench.feature.markup.CanvasMarkPainter
import com.highsierralabs.photobench.imaging.ImagingFactory
import com.highsierralabs.photobench.imaging.ImagingParts

/**
 * What the app hands to ImagingFactory (T10 M2): T06's painter, so the screen and every saved file draw marks alike
 * (ED-7), and T02's FileStripper, so every saved file is stripped (OUT-4). A pass-through stripper here would pass every
 * device case (nothing upstream writes metadata on these devices), so a JVM case names this binding (pre-review fix A-1).
 */
internal object AppWiring {
    /** The stripper every saved file goes through. */
    val stripper: MetadataStripper get() = FileStripper

    /** The process's imaging parts; [create] and [painter] are parameters only so the JVM case can record the call. */
    fun <C> imagingParts(
        context: C,
        create: (C, MarkPainter, MetadataStripper) -> ImagingParts,
        painter: () -> MarkPainter,
    ): ImagingParts = create(context, painter(), stripper)

    /** The app's own call. */
    fun imagingParts(context: Context): ImagingParts = imagingParts(context, ImagingFactory::create, ::CanvasMarkPainter)
}
