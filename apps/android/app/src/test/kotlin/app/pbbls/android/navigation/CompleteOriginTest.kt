package app.pbbls.android.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What "Record another" opens, per origin. */
class CompleteOriginTest {
    @Test
    fun `each origin restarts the kind of capture that began it, and the card has none`() {
        assertEquals(PebblesKey.Capture(), CompleteOrigin.CAPTURE.restart())
        assertEquals(PebblesKey.Capture(chainsComplete = true), CompleteOrigin.HOME_NEW_PEBBLE.restart())
        assertEquals(PebblesKey.Capture(startsAtMomentPage = true), CompleteOrigin.QUICK_MOMENT.restart())
        assertNull(CompleteOrigin.CARD.restart())
        assertNull(CompleteOrigin.HOME_TASK.restart())
    }

    @Test
    fun `only the held card's flow does not land on the Path`() {
        assertFalse(CompleteOrigin.CARD.landsOnPath)
        assertTrue(CompleteOrigin.entries.filter { it != CompleteOrigin.CARD }.all { it.landsOnPath })
    }

    @Test
    fun `a flow follows a save when its capture made the moment`() {
        assertTrue(CompleteOrigin.CAPTURE.followsASave)
        assertTrue(CompleteOrigin.HOME_NEW_PEBBLE.followsASave)
        assertTrue(CompleteOrigin.QUICK_MOMENT.followsASave)
        assertFalse(CompleteOrigin.CARD.followsASave)
        assertFalse(CompleteOrigin.HOME_TASK.followsASave)
    }
}
