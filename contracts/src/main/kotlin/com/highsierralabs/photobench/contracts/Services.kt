package com.highsierralabs.photobench.contracts

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf

/** One per flow: T10 makes it from T04's ImagingFactory parts with the flow's session; a debug host does the same with a session it creates. */
data class Services(
    val imaging: Imaging,
    val mediaSaver: MediaSaver,
    val sessions: SessionStore,
    val picker: PicturePicker,
    /** The flow's session: Imaging.open(uri, services.session). */
    val session: SessionId,
)

val LocalServices: ProvidableCompositionLocal<Services> =
    staticCompositionLocalOf { error("No Services provided: wrap the screen in CompositionLocalProvider(LocalServices provides ...)") }
