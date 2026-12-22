package app.pbbls.android.features.path.objects.forms

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.DpSize

/**
 * The one curve every model's pebble mark lands on (the ink stamp, the postmark, the laid stone); port of iOS
 * `PebbleMarkLanding`. `progress` runs from 0 (absent) to 1 (laid): the mark fades in over the first 0.35, falls from
 * 1.6 times its size to a press at 0.96 by [PRESS_AT], then settles at its size by 1. Pure functions of the progress:
 * no clock, no state. The print drives it.
 */
object PebbleMarkLanding {
    /** Where the mark is pressed into the object: its smallest. */
    const val PRESS_AT = 0.6f

    private const val FADE_END = 0.35f
    private const val START_SCALE = 1.6f
    private const val PRESS_SCALE = 0.96f

    /** Ramps in over 0–0.35, eased out; 1 from there. */
    fun opacity(progress: Float): Float {
        val x = (progress / FADE_END).coerceIn(0f, 1f)
        return 1f - (1f - x) * (1f - x)
    }

    /** 1.6 → 0.96 by [PRESS_AT], eased in like a falling stamp; then 0.96 → 1, smoothly. */
    fun scale(progress: Float): Float {
        if (progress <= 0f) return START_SCALE
        if (progress >= 1f) return 1f
        if (progress <= PRESS_AT) {
            val rest = 1f - progress / PRESS_AT
            return PRESS_SCALE + (START_SCALE - PRESS_SCALE) * rest * rest
        }
        val x = (progress - PRESS_AT) / (1f - PRESS_AT)
        return PRESS_SCALE + (1f - PRESS_SCALE) * x * x * (3f - 2f * x)
    }
}

/**
 * A model's pebble mark: landing as [landing] says when the moment is a pebble ([sealed]); for a moment with no pebble,
 * nothing drawn and its [room] kept, so the object's layout and aspect are the sealed one's and the mark later lands in
 * its own place. At a [landing] of 1 or more the content is laid out untouched, so a sealed object at rest draws as it
 * did before the landing existed; at 0 or less it is hidden, its room kept; between, it is scaled about its centre.
 */
@Composable
fun PebbleMark(
    sealed: Boolean,
    room: DpSize,
    landing: Float,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    when {
        !sealed -> Spacer(modifier.size(room).clearAndSetSemantics { })
        landing >= 1f -> Box(modifier) { content() }
        landing <= 0f -> Box(modifier.graphicsLayer { alpha = 0f }) { content() }
        else ->
            Box(
                modifier.graphicsLayer {
                    // Alpha rides each draw op: an offscreen group would have the stamp's multiply meet nothing.
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                    alpha = PebbleMarkLanding.opacity(landing)
                    val scale = PebbleMarkLanding.scale(landing)
                    scaleX = scale
                    scaleY = scale
                },
            ) { content() }
    }
}
