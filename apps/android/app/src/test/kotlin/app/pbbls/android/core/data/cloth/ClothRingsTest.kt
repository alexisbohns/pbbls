package app.pbbls.android.core.data.cloth

import android.app.Application
import app.pbbls.android.core.common.cloth.ClothSeat
import app.pbbls.android.core.common.cloth.RingPebble
import app.pbbls.android.testing.PIXEL_TEST_SDK
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Stands in for the ring: counts its runs, and fails as long as it is told to. */
private class FakeRing(
    private var failures: Int = 0,
) : (List<RingPebble>) -> List<ClothSeat> {
    var runs = 0

    override fun invoke(pebbles: List<RingPebble>): List<ClothSeat> {
        runs++
        if (failures-- > 0) error("broken")
        return pebbles.map { ClothSeat(x = it.day.toDouble(), y = 0.0, width = 1.0) }
    }
}

private fun pebble(
    day: Int,
    intensity: Int = 2,
) = RingPebble(day, intensity)

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
class ClothRingsTest {
    private fun TestScope.rings(ring: FakeRing) = ClothRings(StandardTestDispatcher(testScheduler), ring)

    private fun assertSeats(
        expected: List<ClothSeat>,
        seats: List<ClothSeat>,
    ) {
        assertEquals(expected.size, seats.size)
        expected.zip(seats).forEach { (one, other) ->
            assertEquals(one.x, other.x, 0.01)
            assertEquals(one.y, other.y, 0.01)
            assertEquals(one.width, other.width, 0.01)
        }
    }

    @Test
    fun `asked twice at once, the ring is worked out once`() =
        runTest {
            val ring = FakeRing()
            val rings = rings(ring)
            val month = listOf(pebble(3), pebble(9))

            val (first, second) = listOf(async { rings.seats(month) }, async { rings.seats(month) }).awaitAll()

            assertEquals(1, ring.runs)
            assertEquals(first, second)
            assertEquals(listOf(3.0, 9.0), first.map { it.x })
        }

    @Test
    fun `only the last twelve months asked for are remembered`() =
        runTest {
            val ring = FakeRing()
            val rings = rings(ring)
            for (day in 1..12) rings.seats(listOf(pebble(day)))
            // Asked again, the first is no longer the oldest: the second is.
            rings.seats(listOf(pebble(1)))
            rings.seats(listOf(pebble(13)))
            assertEquals(13, ring.runs)

            rings.seats(listOf(pebble(1)))
            assertEquals(13, ring.runs)
            rings.seats(listOf(pebble(2)))
            assertEquals(14, ring.runs)
        }

    @Test
    fun `an empty month gives no seat and asks nothing`() =
        runTest {
            val ring = FakeRing()

            assertTrue(rings(ring).seats(emptyList()).isEmpty())
            assertEquals(0, ring.runs)
        }

    @Test
    fun `without the ring, each stone sits on its day, sized by its intensity`() =
        runTest {
            val month = listOf(pebble(16, 3), pebble(8, 1), pebble(32, 2))

            val seats = rings(FakeRing(failures = Int.MAX_VALUE)).seats(month)

            // Day 8 is a quarter turn clockwise from the foot, day 16 the top, day 32 the foot.
            assertSeats(
                listOf(
                    ClothSeat(180.5, 49.5, 46 * 0.87),
                    ClothSeat(49.5, 180.5, 22 * 0.87),
                    ClothSeat(180.5, 311.5, 32 * 0.87),
                ),
                seats,
            )
        }

    @Test
    fun `without the ring, no two days share a place, and a full month's stones shrink`() {
        val seats = seatsOnTheirDays((1..31).map { pebble(it, 3) })

        assertEquals(31, seats.map { "${it.x.toInt()} ${it.y.toInt()}" }.toSet().size)
        // sqrt(2π × 131 × 1.35 / (31 × 46)) = 0.88272...
        assertTrue(seats.all { Math.abs(it.width - 46 * 0.87 * Math.sqrt(2 * Math.PI * 131 * 1.35 / (31 * 46))) < 1e-9 })
    }

    @Test
    fun `a failed ask is not remembered`() =
        runTest {
            val ring = FakeRing(failures = 1)
            val rings = rings(ring)
            val month = listOf(pebble(3))

            val fallen = rings.seats(month)
            val answered = rings.seats(month)
            rings.seats(month)

            assertNotEquals(fallen, answered)
            assertEquals(listOf(3.0), answered.map { it.x })
            assertEquals(2, ring.runs)
        }
}
