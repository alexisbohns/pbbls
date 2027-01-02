package app.pbbls.android.features.path.wrap.month.cover

import app.pbbls.android.core.common.cloth.ClothSeat
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.PathPebble
import app.pbbls.android.core.model.ValencePolarity
import app.pbbls.android.core.model.wrap.CoverDay
import app.pbbls.android.core.model.wrap.CoverPebble
import app.pbbls.android.core.model.wrap.MonthCover
import app.pbbls.android.features.path.wrap.WrapLookups
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.OffsetDateTime

/**
 * The cover's ring (iOS `CoverRingTests`): the stones must sit where the sand is raked for them, at any side. iOS reads
 * it off the screen; here it is the numbers the ring is laid out from.
 */
class CoverRingTest {
    @Test
    fun `on a ring smaller than its full size, a stone sits at its seat`() {
        val id = "00000000-0000-4000-8000-000000000000"
        val cover =
            MonthCover(
                listOf(CoverDay(7, listOf(CoverPebble(id, null, 3, ValencePolarity.NEUTRAL)))),
                emptyList(),
                emptyList(),
                emptyList(),
                emptyList(),
            )
        val moment =
            PathMoment(
                id = id,
                happenedAt = OffsetDateTime.MIN,
                createdAt = OffsetDateTime.MIN,
                pebble = PathPebble(id = "10000000-0000-4000-8000-000000000000", intensity = 3, positiveness = 0),
            )
        val lookups = WrapLookups({ moment }, { null }, { null }, { null }, { null }, { listOf("anger") })
        val seat = ClothSeat(263.0, 271.0, 40.02)
        for (side in listOf(160.0, 120.0)) {
            val stone = CoverStone.of(cover, listOf(seat), lookups, side).single()
            assertEquals(seat.x * side / 361, stone.x, 0.001)
            assertEquals(seat.y * side / 361, stone.y, 0.001)
        }
    }
}
