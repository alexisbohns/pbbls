package app.pbbls.android.features.path.card.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When a card flies between the Spine and the held card (#1135). */
class CardFlightTest {
    @Test
    fun `a slot that draws an object flies to its page and the text entry does not`() {
        assertTrue(CardFlight.spineCardFlies(drawsObject = true))
        // The entry has no object to land: it opens with the page's fade-through.
        assertFalse(CardFlight.spineCardFlies(drawsObject = false))
    }

    @Test
    fun `the held card flies unless printing or leaving`() {
        assertTrue(CardFlight.heldCardFlies(printing = false, leaving = false))
        // The bare object under the print holds the other end of its key.
        assertFalse(CardFlight.heldCardFlies(printing = true, leaving = false))
        // A deleted moment's slot has gone from the Path.
        assertFalse(CardFlight.heldCardFlies(printing = false, leaving = true))
    }

    @Test
    fun `the loading page holds a blank card for every open`() {
        assertEquals("m1", CardFlight.placeholderFor("m1"))
    }
}
