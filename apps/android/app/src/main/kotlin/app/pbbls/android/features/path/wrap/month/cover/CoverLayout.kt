package app.pbbls.android.features.path.wrap.month.cover

import app.pbbls.android.core.common.cloth.ClothSand
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Where the ring goes on the month's cover, from the card's top. The band has its place at the foot. */
data class CoverLayout(
    /** The sand's square, in whole dp: it is part of the picture's key. */
    val side: Int,
    val ringTop: Double,
) {
    companion object {
        /** The room under the band. Without one, the ring has as much above and below. */
        const val FOOT = 27.0

        /**
         * The ring gives way on a small card, never the band. What room is left over is shared above the ring and
         * between the two.
         */
        fun fitting(
            width: Double,
            height: Double,
            bandHeight: Double?,
        ): CoverLayout {
            val room = height - under(bandHeight)
            // The hundredth: a whole number that sums left a hair short stays itself.
            val side = floor(max(0.0, minOf(ClothSand.MONTH_SIDE, width, room)) + 0.01).toInt()
            if (bandHeight == null) return CoverLayout(side, (height - side) / 2)
            return CoverLayout(side, max(0.0, room - side) / 2)
        }

        /** The height of a card that nothing else sizes: the plain page's. */
        fun height(
            width: Double,
            bandHeight: Double?,
        ): Double = min(ClothSand.MONTH_SIDE, width) + under(bandHeight)

        /** What the ring cannot have: the band and its foot, or as much above the ring as below it. */
        private fun under(bandHeight: Double?): Double = bandHeight?.let { it + FOOT } ?: (2 * FOOT)
    }
}
