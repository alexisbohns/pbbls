package app.pbbls.android.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** The cases web pins in `moment-people.test.ts`. */
class MomentPeopleTest {
    @Test
    fun `merging adds the newcomers after the current people, once each`() {
        assertEquals(listOf("a", "b"), mergePeople(listOf("a"), listOf("b", "a")))
        assertEquals(listOf("b"), mergePeople(emptyList(), listOf("b", "b")))
        assertEquals(listOf("a"), mergePeople(listOf("a"), emptyList()))
    }

    @Test
    fun `only the change made here is applied to the people the moment has now`() {
        assertEquals(listOf("b", "x", "c"), changedPeople(start = listOf("a", "b"), chosen = listOf("b", "c"), now = listOf("a", "b", "x")))
    }

    @Test
    fun `after a lost write the choice starts from what the read says of it`() {
        val start = listOf("a")
        val touched = touchedPeople(start, chosen = listOf("b"))
        assertEquals("landed", listOf("b"), settledPeople(start, touched, now = listOf("b", "x")))
        assertEquals("did not land", listOf("a"), settledPeople(start, touched, now = listOf("a", "x")))
    }
}
