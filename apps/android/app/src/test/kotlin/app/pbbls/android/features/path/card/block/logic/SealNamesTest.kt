package app.pbbls.android.features.path.card.block.logic

import org.junit.Assert.assertEquals
import org.junit.Test

class SealNamesTest {
    @Test
    fun `names that fit keep their thirds`() {
        val rooms = SealNames.rooms(width = 120f, slots = 3, gap = 4f, wants = listOf(20f, 20f))

        assertEquals(listOf(SealNames.Room(0f, 38f), SealNames.Room(42f, 36f)), rooms)
    }

    @Test
    fun `a long word borrows what its neighbour leaves`() {
        val rooms = SealNames.rooms(width = 120f, slots = 3, gap = 4f, wants = listOf(50f, 10f, 10f))

        // The first third's 36 grows to the 50 it wants; the second gives it.
        assertEquals(52f, rooms[0].width, 0.01f)
        assertEquals(56f, rooms[1].left, 0.01f)
    }

    @Test
    fun `a name shifts off its seal only as far as its room forces`() {
        val room = SealNames.Room(0f, 50f)

        assertEquals(10f, SealNames.start(centre = 20f, nameWidth = 20f, room = room), 0f)
        assertEquals(0f, SealNames.start(centre = 20f, nameWidth = 46f, room = room), 0f)
        assertEquals(30f, SealNames.start(centre = 48f, nameWidth = 20f, room = room), 0f)
    }

    @Test
    fun `words break only between themselves`() {
        assertEquals(listOf(listOf(0, 1), listOf(2)), SealNames.lines(listOf(20f, 10f, 30f), space = 3f, maxWidth = 40f))
        assertEquals(listOf(listOf(0), listOf(1)), SealNames.lines(listOf(90f, 10f), space = 3f, maxWidth = 40f))
    }
}
