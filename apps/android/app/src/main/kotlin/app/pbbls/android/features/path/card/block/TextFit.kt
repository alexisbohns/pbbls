package app.pbbls.android.features.path.card.block

import androidx.compose.ui.unit.Density

/*
 * How the block's words are set smaller rather than split (the domains' names and the emotion's).
 */

/** The smallest a word is ever set, as iOS's list: past it, it breaks rather than vanish. */
internal const val SHRINK_FLOOR = 0.6f

/** Room kept when a name is scaled down: text does not scale to the exact pixel. */
private const val FIT_MARGIN = 0.98f

/** The scale at which a word [widest] px wide fits [room] px: 1 when it already does. No floor: see [SHRINK_FLOOR]. */
internal fun fit(
    room: Float,
    widest: Float,
): Float = if (widest <= room || widest == 0f) 1f else room * FIT_MARGIN / widest

/** This density with text set at [scale] of its size: tracking follows, and no size is named. */
internal fun Density.shrunk(scale: Float): Density = if (scale < 1f) Density(density * scale, fontScale) else this
