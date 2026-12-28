package app.pbbls.android.core.data.stones

import org.junit.Assert.assertEquals
import org.junit.Test

/** What keeps the image on screen from being drawn over. */
class LastFramesTest {
    private val givenBack = mutableListOf<Int>()
    private val frames = LastFrames<Int>(givenBack::add)

    /** As [StoneFrames] does it: room first, then the frame. */
    private fun ask(frame: Int) {
        frames.makeRoom()
        frames.keep(frame)
    }

    @Test
    fun `a frame is given back when the fourth after it is asked for, no sooner and no later`() {
        for (frame in 1..4) ask(frame)
        assertEquals("the first three to follow it leave it alone", emptyList<Int>(), givenBack)
        frames.makeRoom()
        assertEquals("before the fourth is drawn: its buffer is the one to draw in", listOf(1), givenBack)
        frames.keep(5)
        for (frame in 6..9) ask(frame)
        assertEquals("the oldest first", listOf(1, 2, 3, 4, 5), givenBack)
    }

    @Test
    fun `a frame that was not made takes the place of none`() {
        for (frame in 1..4) ask(frame)
        repeat(3) { frames.makeRoom() }
        assertEquals(listOf(1), givenBack)
    }

    @Test
    fun `closing gives none back, as the last may still be on screen`() {
        for (frame in 1..3) ask(frame)
        frames.forget()
        assertEquals(emptyList<Int>(), givenBack)
        for (frame in 4..7) ask(frame)
        assertEquals("nor later", emptyList<Int>(), givenBack)
    }
}
