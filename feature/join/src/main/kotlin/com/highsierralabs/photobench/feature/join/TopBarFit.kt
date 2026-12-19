package com.highsierralabs.photobench.feature.join

import kotlin.math.max
import kotlin.math.min

/**
 * How the join's top bar fits its width (PL-1; v1.3 review, finding 6). Pure, in dp. Six icon buttons (Back, Undo, Redo,
 * Reset, Home, Preview) and Next, with the title in what is left (shown only when it fits whole).
 *
 * - [Mode.FULL]: 48 dp slots and Material's labelled text button, as before; when they fit.
 * - [Mode.COMPACT]: Next as a text button of its measured label plus 4 dp a side (at least 48 dp); the icon buttons share
 *   the rest, at most 48 dp and at least [MIN_SLOT_DP] (their 40 dp buttons).
 * - [Mode.ICON]: when even that does not fit, Next as a 48 dp arrow labelled "Next" for TalkBack.
 */
internal data class TopBarFit(val mode: Mode, val slotDp: Float, val nextDp: Float) {
    enum class Mode { FULL, COMPACT, ICON }

    companion object {
        const val ICONS: Int = 6
        const val SLOT_DP: Float = 48f
        const val MIN_SLOT_DP: Float = 40f

        /** Material 3's text button: at least 58 dp wide, 12 dp padding a side (measured on the emulator, M14). */
        const val TEXT_BUTTON_MIN_DP: Float = 58f
        const val TEXT_BUTTON_PAD_DP: Float = 12f
        const val COMPACT_PAD_DP: Float = 4f
        const val NEXT_MIN_DP: Float = 48f

        /** [widthDp]: the bar's width inside its padding; [labelDp]: "Next" measured in the bar's label style. */
        fun of(widthDp: Float, labelDp: Float): TopBarFit {
            val full = max(TEXT_BUTTON_MIN_DP, labelDp + 2 * TEXT_BUTTON_PAD_DP)
            if (ICONS * SLOT_DP + full <= widthDp) return TopBarFit(Mode.FULL, SLOT_DP, full)
            val compact = max(NEXT_MIN_DP, labelDp + 2 * COMPACT_PAD_DP)
            val slot = min(SLOT_DP, (widthDp - compact) / ICONS)
            if (slot >= MIN_SLOT_DP) return TopBarFit(Mode.COMPACT, slot, compact)
            return TopBarFit(Mode.ICON, max(MIN_SLOT_DP, min(SLOT_DP, (widthDp - NEXT_MIN_DP) / ICONS)), NEXT_MIN_DP)
        }
    }
}
