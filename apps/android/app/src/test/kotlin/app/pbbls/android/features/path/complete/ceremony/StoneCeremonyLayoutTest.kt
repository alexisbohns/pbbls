package app.pbbls.android.features.path.complete.ceremony

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.model.ValenceSizeGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The layout half of iOS's `StoneCeremonyTimelineTests`, with its numbers. */
class StoneCeremonyLayoutTest {
    @Test
    fun sizes() {
        assertEquals(listOf(122.dp, 158.dp, 168.dp), ValenceSizeGroup.entries.map { StoneCeremonyLayout.heroSize(it).width })
        assertEquals(DpSize(158.dp, 158.dp), StoneCeremonyLayout.heroSize(ValenceSizeGroup.MEDIUM))
        assertEquals(200f, StoneCeremonyLayout.heroSize(ValenceSizeGroup.LARGE).height.value, 1f)
        assertEquals(listOf(24.dp, 28.dp, 34.dp), ValenceSizeGroup.entries.map { StoneCeremonyLayout.landingSize(it).width })
        assertEquals(19.23f, StoneCeremonyLayout.slotHeight(ValenceSizeGroup.SMALL).value, 0.01f)
        assertEquals(28f, StoneCeremonyLayout.slotHeight(ValenceSizeGroup.MEDIUM).value, 0f)
        assertEquals(40.6f, StoneCeremonyLayout.slotHeight(ValenceSizeGroup.LARGE).value, 0.05f)
        assertEquals(2.388f, StoneCeremonyLayout.heroWaveReach(393f, 158f, 0), 0.001f)
        assertEquals(2.245f, StoneCeremonyLayout.heroWaveReach(393f, 158f, 1), 0.001f)
    }

    @Test
    fun `the words push the stone up, never out`() {
        fun centre(text: Float) = StoneCeremonyLayout.pauseCentreY(region = 630f, heroHeight = 158f, textHeight = text, gap = 26f)
        assertEquals(315f, centre(80f), 0f)
        assertEquals(225f, centre(300f), 0f)
        assertEquals(79f, centre(600f), 0f)
    }

    @Test
    fun flight() {
        val from = Rect(117.5f, 260f, 275.5f, 418f)
        val to = Rect(230f, 96f, 258f, 124f)
        assertEquals(from, StoneCeremonyLayout.flightRect(from, to, 0f))
        assertEquals(to, StoneCeremonyLayout.flightRect(from, to, 1f))
        val middle = StoneCeremonyLayout.flightRect(from, to, 0.5f)
        assertEquals((from.center.x + to.center.x) / 2, middle.center.x, 0.001f)
        assertEquals((from.width + to.width) / 2, middle.width, 0.001f)
        // The landing picture fades in over the last 40 % only, over a hero that stays whole until it is covered.
        assertEquals(0f, StoneCeremonyLayout.flightCrossfade(0.6f), 0f)
        assertEquals(0.5f, StoneCeremonyLayout.flightCrossfade(0.8f), 0.0001f)
        assertEquals(1f, StoneCeremonyLayout.flightCrossfade(1f), 0f)
        assertTrue(StoneCeremonyLayout.heroOpacity(0.8f) == 1f && StoneCeremonyLayout.heroOpacity(1f) == 0f)
    }
}
