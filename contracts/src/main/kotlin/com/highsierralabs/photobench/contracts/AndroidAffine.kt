package com.highsierralabs.photobench.contracts

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.RectD

/** Writes this map into m without allocating. Any thread that owns m. */
fun Affine.copyInto(m: android.graphics.Matrix) {
    val v = FloatArrayHolder.get()
    v[android.graphics.Matrix.MSCALE_X] = sx.toFloat()
    v[android.graphics.Matrix.MSKEW_X] = kx.toFloat()
    v[android.graphics.Matrix.MTRANS_X] = tx.toFloat()
    v[android.graphics.Matrix.MSKEW_Y] = ky.toFloat()
    v[android.graphics.Matrix.MSCALE_Y] = sy.toFloat()
    v[android.graphics.Matrix.MTRANS_Y] = ty.toFloat()
    v[android.graphics.Matrix.MPERSP_0] = 0f
    v[android.graphics.Matrix.MPERSP_1] = 0f
    v[android.graphics.Matrix.MPERSP_2] = 1f
    m.setValues(v)
}

fun Affine.toMatrix(): android.graphics.Matrix = android.graphics.Matrix().also { copyInto(it) }

/** The affine part of m (a perspective part is ignored). */
fun android.graphics.Matrix.toAffine(): Affine {
    val v = FloatArray(9)
    getValues(v)
    return Affine(
        sx = v[android.graphics.Matrix.MSCALE_X].toDouble(),
        kx = v[android.graphics.Matrix.MSKEW_X].toDouble(),
        tx = v[android.graphics.Matrix.MTRANS_X].toDouble(),
        ky = v[android.graphics.Matrix.MSKEW_Y].toDouble(),
        sy = v[android.graphics.Matrix.MSCALE_Y].toDouble(),
        ty = v[android.graphics.Matrix.MTRANS_Y].toDouble(),
    )
}

/** Compose's 4x4 column-major form of this map. */
fun Affine.toComposeMatrix(): androidx.compose.ui.graphics.Matrix {
    val m = androidx.compose.ui.graphics.Matrix()
    val v = m.values
    // Column-major 4x4: index = column * 4 + row.
    v[0] = sx.toFloat(); v[1] = ky.toFloat()
    v[4] = kx.toFloat(); v[5] = sy.toFloat()
    v[12] = tx.toFloat(); v[13] = ty.toFloat()
    return m
}

fun RectD.toRectF(): android.graphics.RectF =
    android.graphics.RectF(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())

/** One scratch array per thread, so copyInto allocates nothing after the first call on a thread. */
private object FloatArrayHolder {
    private val local = ThreadLocal.withInitial { FloatArray(9) }
    fun get(): FloatArray = local.get()!!
}
