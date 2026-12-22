package app.pbbls.android.features.path.objects.forms

import org.junit.Assert.assertEquals
import org.junit.Test

/** The one generator behind the grain tiles and the day tags' marks (iOS `SplitMix64`): its stream is fixed. */
class SplitMix64Test {
    @Test
    fun `seed 0 draws the reference stream`() {
        val random = SplitMix64(0uL)
        assertEquals(
            listOf(0xE220A8397B1DCDAFuL, 0x6E789E6AA1B965F4uL, 0x06C45D188009454FuL),
            List(3) { random.next() },
        )
    }

    @Test
    fun `a unit is the top 53 bits of a draw`() {
        assertEquals((0xE220A8397B1DCDAFuL shr 11).toDouble() / 9007199254740992.0, SplitMix64(0uL).nextUnit(), 0.0)
    }
}
