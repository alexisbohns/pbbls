package app.pbbls.android.features.path.complete.ceremony

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import app.pbbls.android.core.model.ValenceSizeGroup
import app.pbbls.android.core.ui.render.stone.SealSize
import app.pbbls.android.core.ui.render.stone.StoneGeometry

/**
 * The stone reveal ceremony's sizes (#1692), iOS's: the hero on the stage, the stone it lands as in the week, and how far
 * the hero's waves travel. The heights come from the stone's own outline.
 */
object StoneCeremonyLayout {
    fun heroSize(size: ValenceSizeGroup): DpSize =
        sized(
            size,
            when (size) {
                ValenceSizeGroup.SMALL -> 122.dp
                ValenceSizeGroup.MEDIUM -> 158.dp
                ValenceSizeGroup.LARGE -> 168.dp
            },
        )

    /** The stone once it has landed in the week: the milestone seal's size. */
    fun landingSize(size: ValenceSizeGroup): DpSize = sized(size, SealSize.MILESTONE.width(size))

    /** The marked day's slot: as tall as the landed stone. */
    fun slotHeight(size: ValenceSizeGroup): Dp = maxOf(10.dp, landingSize(size).height)

    /** How far wave [k] travels, in stone widths: the screen's width, a hair under, but never under two stones. */
    fun heroWaveReach(
        screenWidth: Float,
        heroWidth: Float,
        k: Int,
    ): Float = maxOf(2f, screenWidth / heroWidth * 0.96f) * (1 - 0.06f * k)

    /** How far under the hero the name sits at the pause, before it slides to its rest. */
    val NameGap = 26.dp

    /**
     * The hero's centre at the pause, from the region's top: the region's centre, raised as far as the words under it
     * ([gap], then [textHeight]) need to end at the region's bottom, never above the region's top.
     */
    fun pauseCentreY(
        region: Float,
        heroHeight: Float,
        textHeight: Float,
        gap: Float,
    ): Float {
        val lowest = region - textHeight - gap - heroHeight / 2
        return maxOf(heroHeight / 2, minOf(region / 2, lowest))
    }

    /** Where the flying stone is at [progress] of its flight, which the timeline has eased. */
    fun flightRect(
        from: Rect,
        to: Rect,
        progress: Float,
    ): Rect =
        Rect(
            left = lerp(from.left, to.left, progress),
            top = lerp(from.top, to.top, progress),
            right = lerp(from.right, to.right, progress),
            bottom = lerp(from.bottom, to.bottom, progress),
        )

    /** How far the landing picture has replaced the hero's: 0 for the first 60 % of the flight, then 1 at its end. */
    fun flightCrossfade(progress: Float): Float {
        val x = ((progress - CROSSFADE_FROM) / (1 - CROSSFADE_FROM)).coerceIn(0f, 1f)
        return x * x * (3 - 2 * x)
    }

    /** The hero stays whole under the landing picture, which fades in over it, so that nothing shows through the stone. */
    fun heroOpacity(progress: Float): Float = if (flightCrossfade(progress) < 1) 1f else 0f

    private const val CROSSFADE_FROM = 0.6f

    private fun sized(
        size: ValenceSizeGroup,
        width: Dp,
    ): DpSize {
        val outline = StoneGeometry.outlineBox(size)
        return DpSize(width, width * (outline.height / outline.width))
    }
}
