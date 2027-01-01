package app.pbbls.android.features.path.batch

import app.pbbls.android.testing.FakeMomentServer.Fault
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The cases of iOS `BatchLeavingTests`. */
@RunWith(RobolectricTestRunner::class)
class BatchLeavingTest {
    private fun moment(id: String?) = BatchExit.Moment(id!!)

    private val TestScope.world get() = BatchWorld(this)

    @Test
    fun `leaving goes to the latest moment kept, or to the one asked for, and says so once`() =
        runTest {
            val world = world
            val model = world.kept(3)
            model.finishLater()
            val latest =
                model.ui.items
                    .last()
                    .momentId
            model.leave()
            model.leave()
            world.settle()
            model.leave()
            model.close()
            world.settle()
            assertEquals(listOf<BatchExit>(BatchExit.Path(latest)), world.exits)
            assertEquals(listOf(latest), world.landed)

            val other = this.world
            val second = other.kept(2)
            second.finishLater()
            val first =
                second.ui.items
                    .first()
                    .momentId
            second.leave(to = first)
            other.settle()
            assertEquals(listOf<BatchExit>(moment(first)), other.exits)
            assertEquals(listOf(first), other.landed)
        }

    @Test
    fun `leaving while photos go asks, and staying keeps them all`() =
        runTest {
            val world = world
            val model = world.ready(4)
            world.storage.hold()
            model.keepAll()
            world.settle()
            model.leave()
            assertEquals(BatchQuestion.PHOTOS, model.ui.question)
            model.leave()
            world.settle()
            assertTrue(world.exits.isEmpty())
            model.stay(BatchQuestion.PHOTOS)
            assertNull(model.ui.question)
            // The question goes when the last photo is in.
            model.leave()
            world.storage.open()
            world.settle()
            assertNull(model.ui.question)
            assertEquals(BatchPhase.NAMING, model.ui.phase)
            assertEquals(4, world.server.moments.size)
        }

    @Test
    fun `leaving anyway starts no other photo, lets those under way finish, and never names`() =
        runTest {
            val world = world
            val model = world.ready(6)
            world.storage.hold()
            model.keepAll()
            world.settle()
            model.leave()
            model.leaveAnyway(BatchQuestion.PHOTOS)
            world.settle()
            assertEquals(listOf<BatchExit>(BatchExit.Path(null)), world.exits)
            assertTrue(world.landed.isEmpty())
            world.storage.open()
            world.settle()
            assertEquals(2, world.server.moments.size)
            assertEquals(BatchPhase.KEEPING, model.ui.phase)
            assertTrue(world.storage.discarded.isEmpty())
            // Known only now.
            assertEquals(listOf(model.ui.items[1].momentId), world.landed)
            assertEquals(1, world.achievements)
        }

    @Test
    fun `left halfway, the pages behind hear of what is kept, then of the rest, and achievements wait for the last`() =
        runTest {
            val world = world
            val model = world.ready(4)
            world.storage.onUpload = { if (world.storage.uploads.size == 3) world.storage.hold() }
            model.keepAll()
            world.settle()
            val latest = model.ui.items[1].momentId
            model.leave()
            model.leaveAnyway(BatchQuestion.PHOTOS)
            world.settle()
            assertEquals(listOf<BatchExit>(BatchExit.Path(latest)), world.exits)
            assertEquals(listOf(latest), world.landed)
            assertEquals(0, world.achievements)
            world.storage.open()
            world.settle()
            assertEquals(listOf(latest, model.ui.items[3].momentId), world.landed)
            assertEquals(1, world.achievements)
        }

    @Test
    fun `leaving with a name that cannot be saved tries once more, then asks`() =
        runTest {
            val world = world
            val model = world.kept(2)
            world.server.faults += listOf(Fault.NeverArrived, Fault.NeverArrived)
            model.editName("Un")
            model.finishLater()
            world.settle()
            model.leave()
            world.settle()
            assertEquals(BatchQuestion.TEXTS, model.ui.question)
            assertEquals(listOf("Un", "Un"), world.texts.map { it.name })
            // Pressed again, it is asked anew.
            world.server.faults += Fault.NeverArrived
            model.leave()
            world.settle()
            assertEquals(BatchQuestion.TEXTS, model.ui.question)
            assertEquals(3, world.texts.size)
            model.stay(BatchQuestion.TEXTS)
            assertEquals("Un", model.ui.names[model.ui.items[0].snapId])
            assertFalse(model.ui.isLeaving)
            assertTrue(world.exits.isEmpty())
            // This time it goes through: nothing to ask.
            model.leave()
            world.settle()
            assertEquals(1, world.exits.size)
            assertEquals(1, world.server.moments.count { it.name == "Un" })
        }

    @Test
    fun `the texts that failed are sent again all together, and if all fail once more leaving is offered`() =
        runTest {
            val world = world
            val model = world.kept(4)
            world.server.faults += List(8) { Fault.NeverArrived }
            for (name in listOf("Un", "Deux", "Trois", "Quatre")) {
                model.editName(name)
                model.next()
            }
            world.settle()
            assertEquals(4, model.ui.unsaved)
            world.holdTexts()
            model.leave()
            world.settle()
            assertEquals(4, world.textsWaiting)
            assertTrue(model.ui.isLeaving)
            world.openTexts()
            world.settle()
            assertEquals(BatchQuestion.TEXTS, model.ui.question)
            assertFalse(model.ui.isLeaving)
            model.leaveAnyway(BatchQuestion.TEXTS)
            world.settle()
            assertEquals(1, world.exits.size)
        }

    /** The summary, with the first [photos] failed and a name not saved on the last one; both are held. */
    private fun BatchWorld.troubled(photos: Int): BatchModel {
        val model = ready(photos + 1)
        model.ui.items
            .take(photos)
            .forEach { storage.fail(it.snapId, offline, offline) }
        model.keepAll()
        settle()
        server.faults += Fault.NeverArrived
        model.editName("Un")
        model.next()
        settle()
        storage.hold()
        holdTexts()
        return model
    }

    @Test
    fun `Retry sends the photos and the texts together, once each`() =
        runTest {
            val world = world
            val model = world.troubled(photos = 1)
            assertEquals(1, model.ui.failed)
            assertEquals(1, model.ui.unsaved)
            val before = world.storage.uploads.size
            model.retry()
            world.settle()
            assertEquals(before + 1, world.storage.uploads.size)
            assertEquals(1, world.textsWaiting)
            assertTrue(model.ui.isRetrying)
            model.retry()
            world.storage.open()
            world.openTexts()
            world.settle()
            assertEquals(0, model.ui.failed)
            assertEquals(0, model.ui.unsaved)
            assertFalse(model.ui.isRetrying)
            assertEquals(2, world.server.moments.size)
            assertEquals(listOf("Un", "Un"), world.texts.map { it.name })
        }

    @Test
    fun `Leave during that retry starts no other photo, even while the text is still being saved`() =
        runTest {
            val world = world
            val model = world.troubled(photos = 4)
            val before = world.storage.uploads.size
            model.retry()
            world.settle()
            model.leave()
            assertEquals(BatchQuestion.PHOTOS, model.ui.question)
            model.leaveAnyway(BatchQuestion.PHOTOS)
            world.settle()
            world.storage.open()
            world.settle()
            assertEquals(before + 2, world.storage.uploads.size)
            assertTrue(model.ui.isLeaving)
            // The text fails again: asked about in its turn, and staying takes nothing away.
            world.server.faults += Fault.NeverArrived
            world.openTexts()
            world.settle()
            assertEquals(BatchQuestion.TEXTS, model.ui.question)
            model.stay(BatchQuestion.TEXTS)
            assertEquals(2, model.ui.failed)
            assertEquals(1, model.ui.unsaved)
            model.retry()
            world.settle()
            assertEquals(0, model.ui.failed)
            assertEquals(0, model.ui.unsaved)
            assertEquals(5, world.server.moments.size)
            model.leave()
            world.settle()
            assertEquals(listOf<BatchExit>(BatchExit.Path(model.ui.items[4].momentId)), world.exits)
            assertEquals(1, world.achievements)
        }

    @Test
    fun `a photo nobody answered for also makes the pages behind read again`() =
        runTest {
            val world = world
            val model = world.ready(1)
            world.server.faults += Fault.LostAnswer
            world.server.readsFail = true
            model.keepAll()
            world.settle()
            assertEquals(BatchPhase.SUMMARY, model.ui.phase)
            assertEquals(0, model.ui.kept)
            model.leave()
            world.settle()
            assertEquals(listOf<BatchExit>(BatchExit.Path(null)), world.exits)
            assertEquals(listOf<String?>(null), world.landed)
            assertEquals(0, world.achievements)
        }

    @Test
    fun `leaving anyway gives up that name and nothing else`() =
        runTest {
            val world = world
            val model = world.kept(2)
            world.server.faults += listOf(Fault.NeverArrived, Fault.NeverArrived)
            model.editName("Un")
            model.finishLater()
            model.leave()
            world.settle()
            model.leaveAnyway(BatchQuestion.TEXTS)
            world.settle()
            assertEquals(listOf<BatchExit>(BatchExit.Path(model.ui.items[1].momentId)), world.exits)
            assertEquals(2, world.server.moments.size)
        }

    @Test
    fun `a page taken away while naming saves the text on screen`() =
        runTest {
            val world = world
            val model = world.kept(2)
            model.editName("Un")
            model.close()
            model.close()
            world.settle()
            assertEquals(listOf("Un"), world.texts.map { it.name })
        }

    @Test
    fun `a page taken away before anything is kept sends nothing`() =
        runTest {
            val world = world
            val model = world.ready(3)
            model.close()
            model.keepAll()
            world.settle()
            assertTrue(world.storage.uploads.isEmpty())
            assertTrue(world.landed.isEmpty())
            assertTrue(world.storage.discarded.isEmpty())
        }

    // ---- Files ----

    @Test
    fun `what was uploaded for nothing goes on leaving, and what a moment may use stays`() =
        runTest {
            val world = world
            val model = world.ready(4)
            val ids = model.ui.items.map { it.snapId }
            world.server.readsFail = true
            world.storage.fail(ids[0], offline, offline)
            // The second is refused, the third has no answer and cannot be checked.
            world.server.faults += listOf(Fault.Refused("invalid_snap"), Fault.LostAnswer)
            model.keepAll()
            world.settle()
            assertEquals(
                listOf(BatchStatus.FAILED, BatchStatus.FAILED, BatchStatus.FAILED, BatchStatus.KEPT),
                model.ui.items.map { it.status },
            )
            assertTrue(world.storage.discarded.isEmpty())
            world.server.readsFail = false
            model.finishLater()
            model.leave()
            world.settle()
            assertEquals(setOf(ids[0], ids[1]), world.storage.discarded.toSet())
            assertEquals(setOf(ids[0], ids[1]), world.storage.deleted.toSet())
        }

    @Test
    fun `files are not judged from another account`() =
        runTest {
            val world = world
            val model = world.ready(1)
            world.server.faults += Fault.Refused("invalid_snap")
            model.keepAll()
            world.settle()
            // For them no moment uses these files, whatever the first account's moments say.
            world.account = "user-2"
            model.leave()
            world.settle()
            assertTrue(world.storage.discarded.isEmpty())
        }

    @Test
    fun `a photo that fails after the page was left takes its files with it, and is not tried again`() =
        runTest {
            val world = world
            val model = world.ready(1)
            val id = model.ui.items[0].snapId
            world.storage.hold()
            world.storage.fail(id, offline)
            model.keepAll()
            world.settle()
            model.close()
            world.settle()
            assertTrue(world.storage.discarded.isEmpty())
            world.storage.open()
            world.settle()
            assertEquals(listOf(id), world.storage.discarded)
            assertEquals(1, world.storage.uploads.size)
        }

    /** A request the client drops throws a cancellation, which must not pass for the page's own. */
    @Test
    fun `a text whose request is given up is a text not saved, and leaving asks`() =
        runTest {
            val world = BatchWorld(this)
            val model = world.kept(2)
            world.holdTexts()
            model.editName("Lac")
            model.finishLater()
            model.leave()
            world.settle()
            assertTrue(model.ui.isLeaving)
            world.giveUpTexts()
            world.settle()
            assertFalse(model.ui.isLeaving)
            assertEquals(1, model.ui.unsaved)
            assertEquals(BatchQuestion.TEXTS, model.ui.question)
        }
}
