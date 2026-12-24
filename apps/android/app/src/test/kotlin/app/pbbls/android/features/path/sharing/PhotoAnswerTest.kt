package app.pbbls.android.features.path.sharing

import app.pbbls.android.features.path.sharing.PhotoAnswer.Usual
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** iOS `PhotoAnswerTests`. */
class PhotoAnswerTest {
    @Test
    fun `never asked - nothing preselected, and the first pick is kept`() {
        val answer = PhotoAnswer(usual = Usual.Known(null))
        assertTrue(answer.mustPick)
        assertNull(answer.value)
        assertNull(answer.toRemember)
        val picked = answer.copy(picked = false)
        assertEquals(false, picked.value)
        assertTrue("still two choices, not a switch", picked.mustPick)
        assertEquals(false, picked.toRemember)
    }

    @Test
    fun `a usual answer preselects, and changing it here is not kept`() {
        val answer = PhotoAnswer(usual = Usual.Known(true))
        assertEquals(true, answer.value)
        assertFalse(answer.mustPick)
        assertNull(answer.copy(picked = false).toRemember)
    }

    @Test
    fun `the moment's own answer wins over the usual one`() {
        assertEquals(false, PhotoAnswer(current = false, usual = Usual.Known(true)).value)
        assertFalse(PhotoAnswer(current = false).isLoading)
    }

    @Test
    fun `an unreadable usual answer asks and keeps nothing`() {
        val answer = PhotoAnswer(usual = Usual.Failed, picked = true)
        assertTrue(answer.mustPick)
        assertNull(answer.toRemember)
    }
}
