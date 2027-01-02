package app.pbbls.android.features.path.wrap.month.cover

import androidx.compose.ui.unit.dp
import app.pbbls.android.core.common.cloth.ClothSand
import app.pbbls.android.core.common.cloth.ClothSeat
import app.pbbls.android.core.common.cloth.RingPebble
import app.pbbls.android.core.common.stones.StoneInputs
import app.pbbls.android.core.data.stones.StonePictureJob
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.model.ValencePolarity
import app.pbbls.android.core.model.ValenceSizeGroup
import app.pbbls.android.core.model.wrap.CoverPebble
import app.pbbls.android.core.model.wrap.MonthCover
import app.pbbls.android.core.ui.render.stone.StoneGeometry
import app.pbbls.android.core.ui.stones.stoneInputs
import app.pbbls.android.features.path.wrap.WrapLookups
import app.pbbls.android.features.path.wrap.intro.IntroCoverStone
import kotlin.math.roundToInt

/** One of the cover's stones: what it is drawn from, and where it lies in the sand's square. Lengths are dp. */
class CoverStone(
    /** Its place in the month, as [pebbles] lists it. */
    val rank: Int,
    val inputs: StoneInputs,
    val size: ValenceSizeGroup,
    val polarity: ValencePolarity,
    /** Its centre. */
    val x: Double,
    val y: Double,
    /** The outline's. */
    val width: Double,
) {
    companion object {
        /** What the sand is raked for. The stones take the seats in this same order. */
        fun pebbles(cover: MonthCover): List<RingPebble> =
            cover.days.flatMap { day ->
                // The cover counts days from 0, the ring days of the month from 1.
                day.pebbles.map { RingPebble(day.day + 1, intensityOf(it)) }
            }

        /**
         * The lowest on the sand last, so that it is drawn over its neighbours. A stone comes with its moment, and the
         * families it is made of: until then its furrows are empty. None without a seat for each.
         */
        fun of(
            cover: MonthCover,
            seats: List<ClothSeat>,
            lookups: WrapLookups,
            side: Double,
        ): List<CoverStone> {
            val month = cover.days.flatMap { it.pebbles }
            if (month.size != seats.size) return emptyList()
            val scale = side / ClothSand.MONTH_SIDE
            return month
                .zip(seats)
                .mapIndexedNotNull { rank, (entry, seat) ->
                    val moment = lookups.stoneMoment(entry.momentId) ?: return@mapIndexedNotNull null
                    val pebble = moment.pebble ?: return@mapIndexedNotNull null
                    val families = lookups.familiesFor(moment) ?: return@mapIndexedNotNull null
                    // From the cover's intensity, not the moment's: the furrows are raked for it.
                    val size = sizeOf(intensityOf(entry))
                    val longest = seat.width * scale
                    val outline = StoneGeometry.outlineBox(size)
                    val width = longest * outline.width / outline.longest
                    CoverStone(
                        rank = rank,
                        inputs =
                            stoneInputs(pebble.valence, pebble.id, families, pebble.glyph, width.dp)
                                .copy(displayed = longest.roundToInt()),
                        size = size,
                        polarity = pebble.valence.polarity,
                        x = seat.x * scale,
                        y = seat.y * scale,
                        width = width,
                    )
                }.sortedBy { it.y }
        }

        /** What the cover's intro needs of every stone of the month, in [pebbles]' order. */
        fun beats(
            cover: MonthCover,
            seats: List<ClothSeat>,
            lookups: WrapLookups,
        ): List<IntroCoverStone> {
            val month = cover.days.flatMap { it.pebbles }
            if (month.size != seats.size) return emptyList()
            return turns(cover, seats).zip(month) { turn, entry ->
                val moment = lookups.stoneMoment(entry.momentId)
                // As [of]: a stone is shown once its moment, its pebble and its families are there.
                val isSeen = moment?.pebble != null && lookups.familiesFor(moment) != null
                IntroCoverStone(turn, intensityOf(entry), isSeen)
            }
        }

        /** Where each stone of the month sits on the ring's turn, in [pebbles]' order. */
        fun turns(
            cover: MonthCover,
            seats: List<ClothSeat>,
        ): List<Double> = pebbles(cover).zip(seats) { pebble, seat -> CoverSweep.turn(pebble.day, seat) }

        /** By day, then by place in the day: the order they are drawn in. */
        fun jobs(
            stones: List<CoverStone>,
            density: Float,
            night: Boolean,
        ): List<StonePictureJob> = stones.sortedBy { it.rank }.map { StonePictureJob(it.inputs, density, night) }

        /** The ring knows three sizes, and an intensity past them is held to them. */
        private fun intensityOf(pebble: CoverPebble): Int = pebble.intensity.coerceIn(1, 3)

        private fun sizeOf(intensity: Int): ValenceSizeGroup = Valence.entries.first { it.intensity == intensity }.sizeGroup
    }
}
