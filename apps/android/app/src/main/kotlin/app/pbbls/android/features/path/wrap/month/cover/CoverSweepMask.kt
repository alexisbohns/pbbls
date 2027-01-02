package app.pbbls.android.features.path.wrap.month.cover

import android.graphics.Matrix
import android.graphics.SweepGradient
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import app.pbbls.android.core.ui.cloth.ClothMask
import app.pbbls.android.features.path.wrap.intro.IntroKey
import app.pbbls.android.features.path.wrap.intro.IntroReveal
import app.pbbls.android.features.path.wrap.intro.IntroScore

/** The stops of the gradient round the ring, as the iPhone's. */
private const val STEPS = 72

/** Where the foot is for a sweep gradient, which starts on the right and turns clockwise. */
private const val FOOT_DEGREES = 90.0

private val PLACES = FloatArray(STEPS + 1) { it / STEPS.toFloat() }

/**
 * What shows of the sand while it comes round (`CoverSweepMask` of the iPhone), by the intro's [reveal]: null at
 * rest, and once it has gone round. [origin] is `CoverSweep.origin`; of [ink] only the opacity counts.
 */
internal fun sandSweep(
    reveal: IntroReveal,
    origin: Double,
    ink: Color,
): ClothMask? {
    if (reveal === IntroReveal.settled) return null
    return ClothMask { size ->
        val progress = reveal(IntroKey.Sand)
        if (progress >= 1f) return@ClothMask null
        val elapsed = progress * IntroScore.SAND_SPAN
        val colours = IntArray(STEPS + 1) { ink.copy(alpha = CoverSweep.shown(PLACES[it].toDouble(), elapsed).toFloat()).toArgb() }
        val x = size.width / 2f
        val y = size.height / 2f
        SweepGradient(x, y, colours, PLACES).apply {
            setLocalMatrix(Matrix().apply { setRotate((FOOT_DEGREES + origin * 360).toFloat(), x, y) })
        }
    }
}
