package app.pbbls.android.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MomentSharingTest {
    @Test
    fun `people with nobody left is only me`() {
        assertEquals(MomentSharing.ONLY_ME, MomentSharing.of(MomentAudience.PEOPLE, emptySet(), photosShared = true))
        assertFalse(MomentSharing.ONLY_ME.isShared)
    }

    @Test
    fun `ids belong to people only, and a photo follows at every level but only me`() {
        val public = MomentSharing.of(MomentAudience.PUBLIC, setOf("c-1"), photosShared = true)
        assertTrue(public.connectionIds.isEmpty())
        assertTrue(public.photosShared)
        assertFalse(MomentSharing.of(MomentAudience.SECRET, photosShared = true).photosShared)
        assertTrue(MomentSharing.of(MomentAudience.CONNECTIONS, photosShared = true).photosShared)
    }

    @Test
    fun `an unknown audience or none at all says nothing`() {
        val detail =
            app.pbbls.android.testing.UiFixtures
                .momentDetail()
        assertNull(detail.sharing)
        assertNull(detail.copy(audience = "circle").sharing)
    }

    @Test
    fun `a saved choice reads back`() {
        val people = MomentSharing.of(MomentAudience.PEOPLE, setOf("c-1", "c-2"), photosShared = true)
        val detail =
            app.pbbls.android.testing.UiFixtures
                .momentDetail(sharing = people)
        assertEquals("people", detail.audience)
        assertEquals(people, detail.sharing)
    }

    @Test
    fun `reaching no more people is a matter of who, not of how many`() {
        fun people(vararg ids: String) = MomentSharing.of(MomentAudience.PEOPLE, ids.toSet())
        val connections = MomentSharing.of(MomentAudience.CONNECTIONS)
        val public = MomentSharing.of(MomentAudience.PUBLIC)
        val within =
            listOf(
                MomentSharing.ONLY_ME to people("a"),
                people("a") to people("a", "b"),
                people("a") to connections,
                people("a") to public,
                connections to connections,
                connections to public,
                public to public,
            )
        within.forEach { (now, asked) -> assertTrue("$now in $asked", now.reachesNoMoreThan(asked)) }
        val beyond =
            listOf(
                people("a") to MomentSharing.ONLY_ME,
                people("b") to people("a"),
                people("a", "b") to people("a"),
                connections to people("a"),
                public to connections,
            )
        beyond.forEach { (now, asked) -> assertFalse("$now beyond $asked", now.reachesNoMoreThan(asked)) }
    }
}
