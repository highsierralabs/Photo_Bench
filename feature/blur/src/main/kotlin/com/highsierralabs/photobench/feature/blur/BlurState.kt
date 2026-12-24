package com.highsierralabs.photobench.feature.blur

import com.highsierralabs.photobench.core.model.Argb
import com.highsierralabs.photobench.core.model.CoverEffect
import com.highsierralabs.photobench.core.model.CoverKind
import com.highsierralabs.photobench.core.model.Limits

/** The four effects as the controls name them (BL-5). Saved by name. */
enum class EffectKind { GAUSSIAN, PIXELATE, FROSTED, SOLID }

val CoverEffect.effectKind: EffectKind
    get() = when (this) {
        is CoverEffect.Gaussian -> EffectKind.GAUSSIAN
        is CoverEffect.Pixelate -> EffectKind.PIXELATE
        is CoverEffect.Frosted -> EffectKind.FROSTED
        is CoverEffect.Solid -> EffectKind.SOLID
    }

/** The effect, strength and colour last used (BL-5): what the next area gets. */
data class BlurStyle(
    val effect: EffectKind = EffectKind.GAUSSIAN,
    val strength: Int = Limits.COVER_STRENGTH_DEFAULT,
    /** Opaque ARGB. */
    val colour: Int = Argb.BLACK,
) {
    fun toEffect(): CoverEffect = when (effect) {
        EffectKind.GAUSSIAN -> CoverEffect.Gaussian(strength)
        EffectKind.PIXELATE -> CoverEffect.Pixelate(strength)
        EffectKind.FROSTED -> CoverEffect.Frosted(strength)
        EffectKind.SOLID -> CoverEffect.Solid(colour)
    }

    /** This style after [e] was used: its kind, and its strength or its colour; the other one is kept. */
    fun after(e: CoverEffect): BlurStyle = when (e) {
        is CoverEffect.Graded -> copy(effect = e.effectKind, strength = e.strength)
        is CoverEffect.Solid -> copy(effect = EffectKind.SOLID, colour = e.colour)
    }
}

/** Everything the tool keeps across a configuration change. */
data class BlurState(
    /** What a tap or a drag on the picture makes next. */
    val kind: CoverKind = CoverKind.FREEHAND,
    val style: BlurStyle = BlurStyle(),
    /** The selected area's id; it may name an area an undo has just taken away. */
    val selectedId: Long? = null,
)

/** Where the state lives: a snapshot state in the UI, a plain field in tests. */
interface BlurStateStore {
    var state: BlurState
}

/** The kind and style last chosen in this process: a new session of the tool starts from them. Main thread. */
internal class BlurMemory {
    var last: BlurState = BlurState()
        set(v) { field = v.copy(selectedId = null) }
}

/** [BlurState] as a list of strings, for a Bundle; a list it does not understand decodes to null. */
internal object BlurStateCodec {
    private const val VERSION = "1"

    fun encode(s: BlurState): ArrayList<String> = arrayListOf(
        VERSION, s.kind.name, s.style.effect.name, s.style.strength.toString(), s.style.colour.toString(), s.selectedId?.toString() ?: "",
    )

    fun decode(l: List<*>): BlurState? = runCatching {
        val v = l.map { it as String }
        require(v[0] == VERSION)
        val style = BlurStyle(EffectKind.valueOf(v[2]), v[3].toInt(), v[4].toInt())
        style.copy(effect = EffectKind.GAUSSIAN).toEffect() // throws for a strength out of range
        style.copy(effect = EffectKind.SOLID).toEffect() // throws for a colour that is not opaque
        BlurState(CoverKind.valueOf(v[1]), style, v[5].takeIf { it.isNotEmpty() }?.toLong())
    }.getOrNull()
}
