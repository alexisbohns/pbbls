package app.pbbls.android.features.path.wrap.month.cover

import app.pbbls.android.core.common.cloth.ClothBand
import app.pbbls.android.core.common.cloth.ClothData
import app.pbbls.android.core.common.cloth.ClothMark
import app.pbbls.android.core.common.cloth.ClothName
import app.pbbls.android.core.common.cloth.ClothNames
import app.pbbls.android.core.common.cloth.ClothStrip
import app.pbbls.android.core.common.stones.SignStroke
import app.pbbls.android.core.model.wrap.MonthCover
import app.pbbls.android.features.path.wrap.WrapLookups
import kotlin.math.max
import kotlin.math.min

/** The cover's band of cotton: the month's most present people, embroidered. */
data class CoverBand(
    /** Soul ids, in the order they are sewn. */
    val people: List<String>,
    /** Its names are only those with something to sew. */
    val piece: ClothBand,
) {
    companion object {
        /** The names' size at the usual text size: smaller than on a pebble's own band, so that the ring leads. */
        const val NAME_SIZE = 13.0

        /**
         * The names' size the cover's strip and widest name were drawn against: a pebble's band has since grown its own,
         * and the cover keeps its height.
         */
        private const val DRAWN_FOR = 16.0
        private const val MOST = 5

        /** The band runs this far past each side of the card. */
        private const val OVERHANG = 3.0

        /** What people keep clear of the card's edges. */
        private const val INSET = 16.0
        private const val LEAST_GAP = 6.0
        private const val MOST_GAP = 38.0

        /** The room of a person, however short their name. */
        private const val ROOM = 46.0
        private const val GLYPH_SIDE = 36.0
        private const val GLYPH_CENTRE = 31.0
        private const val STRIP_TOP = 51.0

        /** Under the names, down to the band's edge. */
        private const val BELOW = 9.0

        /**
         * Null when the month has nobody this phone can show, or the card has no width yet. As many people as have
         * room, the most present first: larger text or longer names leave fewer, rather than cut them.
         */
        fun of(
            cover: MonthCover,
            lookups: WrapLookups,
            cardWidth: Double,
            textScale: Double,
            names: ClothNames,
        ): CoverBand? {
            // The names grow with larger text, up to one and a half, and never shrink.
            val size = NAME_SIZE * textScale.coerceIn(1.0, 1.5)
            val inUse = size / DRAWN_FOR
            val free = cardWidth - 2 * INSET
            if (free <= 0) return null
            val widest = min(ClothData.Lettering.WIDEST * inUse, free)
            val known =
                cover.soulsByPresence
                    .asSequence()
                    .mapNotNull { id ->
                        lookups.soul(id)?.let { soul ->
                            // A drawing not here yet leaves bare cloth.
                            val strokes =
                                soul.glyph.strokes
                                    .map { SignStroke(it.d, it.width) }
                                    .ifEmpty { null }
                            Person(id, names.sewn(soul.name, size, widest), strokes)
                        }
                    }
                    // A name of emoji alone and no drawing would leave an empty place.
                    .filter { it.name.isNotEmpty() || it.strokes != null }
                    .take(MOST)
            val present = mutableListOf<Person>()
            val slots = mutableListOf<Double>()
            for (person in known) {
                val slot = max(ROOM, names.width(person.name, size))
                if (slots.sum() + slot + LEAST_GAP * slots.size > free + 0.001) break
                present += person
                slots += slot
            }
            if (present.isEmpty()) return null
            val taken = slots.sum()
            val gap = if (present.size > 1) min(MOST_GAP, (free - taken) / (present.size - 1)) else 0.0

            val width = cardWidth + 2 * OVERHANG
            var left = (width - taken - gap * (present.size - 1)) / 2
            val marks = mutableListOf<ClothMark>()
            val texts = mutableListOf<ClothName>()
            present.forEachIndexed { index, person ->
                val middle = left + slots[index] / 2
                marks += ClothMark(middle, GLYPH_SIDE, person.strokes)
                if (person.name.isNotEmpty()) texts += ClothName(person.name, middle, size)
                left += slots[index] + gap
            }

            val strip = ClothData.Lettering.STRIP * inUse
            val band =
                ClothBand(
                    width = width,
                    height = STRIP_TOP + strip + BELOW,
                    centre = GLYPH_CENTRE,
                    ends = true,
                    marks = marks,
                    names = ClothStrip(STRIP_TOP, strip, texts),
                )
            return CoverBand(present.map { it.id }, band)
        }
    }

    private class Person(
        val id: String,
        val name: String,
        val strokes: List<SignStroke>?,
    )
}
