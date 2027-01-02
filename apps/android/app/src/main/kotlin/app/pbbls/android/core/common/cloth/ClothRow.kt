package app.pbbls.android.core.common.cloth

import kotlin.math.abs

// The people of a band, side by side: `rowOf` of `row.ts`, as `ClothRow.swift` of the iPhone has it.
class ClothRow(
    val width: Double,
    val centres: List<Double>,
    val scrolls: Boolean,
) {
    companion object {
        /** A person takes their name's width, or their drawing and this much room if that is wider. */
        const val BESIDE_DRAWING = 14.0

        /** How far inside a person the screen's edge must fall for them to read as cut. */
        private const val CUT = 8.0
        private const val WIDEST_EXTRA_GAP = 24

        /**
         * A row that fits is centred in the viewport. One that does not starts at the first person, and its gaps may
         * widen so that the viewport's edge cuts someone. [widths] are the names' own, [end] the room at each end.
         */
        fun of(
            widths: List<Double>,
            side: Double,
            gap: Double,
            end: Double,
            viewport: Double,
        ): ClothRow {
            if (widths.isEmpty()) return ClothRow(viewport, emptyList(), scrolls = false)
            val slots = widths.map { maxOf(it, side + BESIDE_DRAWING) }

            fun spaced(between: Double): ClothRow {
                var left = end
                val centres =
                    slots.map { slot ->
                        val centre = left + slot / 2
                        left += slot + between
                        centre
                    }
                return ClothRow(left - between + end, centres, scrolls = true)
            }

            val packed = spaced(gap)
            if (packed.width <= viewport) {
                val shift = (viewport - packed.width) / 2
                return ClothRow(viewport, packed.centres.map { it + shift }, scrolls = false)
            }
            for (extra in 0..WIDEST_EXTRA_GAP) {
                val widened = spaced(gap + extra)
                if (widened.centres.indices.any { abs(viewport - widened.centres[it]) <= slots[it] / 2 - CUT }) return widened
            }
            return packed
        }
    }
}
