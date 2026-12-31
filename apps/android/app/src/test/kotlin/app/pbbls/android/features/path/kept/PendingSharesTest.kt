package app.pbbls.android.features.path.kept

import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.features.path.sharing.Pick
import app.pbbls.android.features.path.sharing.SharingChoiceState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The cases of `apps/web/lib/record/pending-share.test.ts` that are about what is held; the retries are the page's. */
class PendingSharesTest {
    private val withLea = SharingChoiceState(pick = Pick(MomentAudience.PEOPLE, listOf("c-1")))
    private val pending = PendingShare(withLea)

    private fun people(vararg ids: String) = MomentSharing.of(MomentAudience.PEOPLE, ids.toSet())

    @Test
    fun `one share is held per moment, whatever the case of its id`() {
        val shares = PendingShares()
        shares.set("ABC", pending)
        assertEquals(pending, shares.get("abc"))
        assertNull(shares.get("other"))
        shares.clear("abc")
        assertNull(shares.get("ABC"))
    }

    @Test
    fun `everything goes at once`() {
        val shares = PendingShares()
        shares.set("a", pending)
        shares.set("b", pending)
        shares.clearAll()
        assertNull(shares.get("a"))
        assertNull(shares.get("b"))
    }

    @Test
    fun `a share is still owed while the moment is at Me`() {
        assertTrue(pending.isOwed(MomentSharing.ONLY_ME))
        assertFalse(pending.isOwed(people("c-2")))
        assertFalse(pending.isOwed(MomentSharing.of(MomentAudience.PUBLIC)))
    }

    @Test
    fun `the one person to add is owed it while they are left out`() {
        val adds = pending.copy(adds = AddedPerson("c-1", "Léa"))
        assertTrue(adds.isOwed(MomentSharing.ONLY_ME))
        assertTrue(adds.isOwed(people("c-2")))
        assertFalse(adds.isOwed(people("c-1", "c-2")))
        assertFalse(adds.isOwed(MomentSharing.of(MomentAudience.CONNECTIONS)))
    }
}
