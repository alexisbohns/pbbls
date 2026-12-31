package app.pbbls.android.features.path.batch

import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.testing.FakeMomentServer.Fault
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.OffsetDateTime

/** The cases of iOS `BatchModelTests`, and those of `batch-run.test.ts` and `batch-keeper.test.ts` it leaves out. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class BatchKeepingTest {
    private fun at(text: String) = OffsetDateTime.parse(text)

    // ---- The board ----

    @Test
    fun `each photo has its own date, and one without a date is now, oldest first`() =
        runTest {
            val world = BatchWorld(this)
            val model = world.batch(listOf("2026-12-20T09:12:00+01:00", null, "2026-12-19T10:08:00+01:00"))
            assertFalse(model.ui.isRead)
            model.read()
            world.settle()
            assertTrue(model.ui.isRead)
            assertEquals(3, model.ui.thumbs.size)
            assertEquals(
                listOf(at("2026-12-19T10:08:00+01:00"), at("2026-12-20T09:12:00+01:00"), BatchWorld.NOW),
                model.ui.items.map { it.happenedAt },
            )
            assertEquals(listOf(true, true, false), model.ui.items.map { it.fromPhoto })
            assertEquals("one photo after another", 1, world.mostReadAtOnce)
        }

    @Test
    fun `every photo has an id of its own, in lower case`() =
        runTest {
            val ids =
                BatchWorld(this)
                    .batch(listOf(null, null, null))
                    .ui.items
                    .map { it.snapId }
            assertEquals(3, ids.toSet().size)
            assertEquals(ids.map { it.lowercase() }, ids)
        }

    @Test
    fun `nothing is kept before every date is read, and twenty at most are`() =
        runTest {
            val world = BatchWorld(this)
            val model = world.batch(List(25) { null })
            assertEquals(20, model.ui.items.size)
            assertEquals(5, model.ui.left)
            model.keepAll()
            world.settle()
            assertEquals(BatchPhase.BOARD, model.ui.phase)
            assertTrue(world.storage.uploads.isEmpty())
            model.read()
            world.settle()
            model.keepAll()
            world.settle()
            assertEquals(20, world.server.moments.size)
        }

    @Test
    fun `a photo whose bytes never come holds the board for twenty seconds, then fails alone`() =
        runTest {
            val world = BatchWorld(this)
            world.stalled = setOf(1)
            val model = world.batch(List(3) { "2026-12-19T0$it:00:00Z" })
            model.read()
            runCurrent()
            assertFalse(model.ui.isRead)
            advanceTimeBy(20_001)
            assertTrue(model.ui.isRead)
            model.keepAll()
            runCurrent()
            assertEquals("the others do not wait for it", 2, world.server.moments.size)
            assertTrue(model.ui.isSending)
            advanceTimeBy(60_001)
            assertFalse(model.ui.isSending)
            assertEquals(1, model.ui.failed)
            assertEquals("never read twice at once", 1, world.reads[1])
        }

    // ---- Keeping ----

    @Test
    fun `one moment per photo, at its date, with its photo and nothing else, two at a time`() =
        runTest {
            val world = BatchWorld(this)
            val model = world.ready(6)
            model.keepAll()
            model.keepAll()
            world.settle()
            assertEquals(6, world.server.saves.size)
            assertTrue("nobody is told", world.server.audiences.isEmpty())
            assertEquals(2, world.storage.mostAtOnce)
            for (item in model.ui.items) {
                val row = world.server.moments.single { it.id == item.momentId }
                assertEquals(listOf(item.snapId), row.snaps.map { it.id })
                assertEquals(listOf("user-1/${item.snapId}"), row.snaps.map { it.storagePath })
                assertEquals(item.happenedAt, row.happenedAt)
                assertNull(row.name)
                assertNull(row.description)
                assertNull(row.voice)
                assertEquals(MomentAudience.SECRET.wire, row.audience)
            }
            assertTrue("read once", world.reads.values.all { it == 1 })
            assertEquals(BatchPhase.NAMING, model.ui.phase)
            assertEquals(model.ui.items.map { it.snapId }, model.ui.naming?.ids)
        }

    @Test
    fun `naming waits for the whole run`() =
        runTest {
            val world = BatchWorld(this)
            val model = world.ready(3)
            world.storage.onUpload = { if (world.storage.uploads.size == 3) world.storage.hold() }
            model.keepAll()
            world.settle()
            assertEquals(2, model.ui.kept)
            assertEquals(BatchPhase.KEEPING, model.ui.phase)
            world.storage.open()
            world.settle()
            assertEquals(BatchPhase.NAMING, model.ui.phase)
        }

    @Test
    fun `the third of six fails, five are kept, and Retry sends it alone under its id`() =
        runTest {
            val world = BatchWorld(this)
            val model = world.ready(6)
            val third = model.ui.items[2].snapId
            world.storage.fail(third, offline, offline)
            model.keepAll()
            world.settle()
            assertEquals(
                listOf(2),
                model.ui.items.indices
                    .filter { model.ui.items[it].status == BatchStatus.FAILED },
            )
            assertFalse(third in model.ui.naming!!.ids)
            model.finishLater()
            assertEquals(5, model.ui.kept)
            assertEquals(1, model.ui.failed)
            val before = world.storage.uploads.size
            model.retry()
            model.retry()
            assertEquals("still said while it runs", 1, model.ui.failed)
            world.settle()
            assertEquals(listOf(third), world.storage.uploads.drop(before))
            assertEquals(0, model.ui.failed)
            assertEquals(6, world.server.moments.size)
            assertFalse(model.ui.isRetrying || model.ui.isSending)
        }

    @Test
    fun `an answer lost and found at once is one moment`() =
        runTest {
            val world = BatchWorld(this)
            val model = world.ready(1)
            world.server.faults += Fault.LostAnswer
            model.keepAll()
            world.settle()
            assertEquals(BatchStatus.KEPT, model.ui.items[0].status)
            assertEquals(listOf(model.ui.items[0].momentId), world.server.moments.map { it.id })
            assertEquals(1, world.storage.uploads.size)
        }

    @Test
    fun `an answer lost and not found, then Retry, is one moment`() =
        runTest {
            val world = BatchWorld(this)
            val model = world.ready(1)
            world.server.faults += Fault.LostAnswer
            world.server.readsFail = true
            model.keepAll()
            world.settle()
            assertEquals(BatchStatus.FAILED, model.ui.items[0].status)
            assertEquals("nothing sent blindly", 1, world.server.saves.size)
            world.server.readsFail = false
            model.retry()
            world.settle()
            assertEquals(listOf(model.ui.items[0].momentId), world.server.moments.map { it.id })
            assertEquals(1, world.storage.uploads.size)
        }

    @Test
    fun `a save that never arrived is tried once more at once, under the same id`() =
        runTest {
            val world = BatchWorld(this)
            val model = world.ready(1)
            world.server.faults += Fault.NeverArrived
            model.keepAll()
            world.settle()
            assertEquals(BatchStatus.KEPT, model.ui.items[0].status)
            assertEquals(
                listOf(model.ui.items[0].snapId, model.ui.items[0].snapId),
                world.server.saves.map {
                    it.snaps!!.single().id
                },
            )
            assertEquals(1, world.storage.uploads.size)
        }

    @Test
    fun `and only once more`() =
        runTest {
            val world = BatchWorld(this)
            val model = world.ready(1)
            world.server.faults += listOf(Fault.NeverArrived, Fault.NeverArrived, Fault.NeverArrived)
            model.keepAll()
            world.settle()
            assertEquals(BatchStatus.FAILED, model.ui.items[0].status)
            assertEquals(2, world.server.saves.size)
        }

    @Test
    fun `a refusal is not asked for twice`() =
        runTest {
            val world = BatchWorld(this)
            val model = world.ready(1)
            world.server.faults += Fault.Refused("invalid_snap")
            model.keepAll()
            world.settle()
            assertEquals(BatchStatus.FAILED, model.ui.items[0].status)
            assertEquals(1, world.server.saves.size)
            assertEquals(BatchPhase.SUMMARY, model.ui.phase)
            assertNull(model.ui.naming)
        }

    @Test
    fun `a photo that cannot be read fails alone, and once it can it is kept at its own date`() =
        runTest {
            val world = BatchWorld(this)
            world.unreadable = setOf(1)
            val model = world.batch(listOf("2026-12-19T10:00:00Z", "2026-12-18T10:00:00Z", "2026-12-20T10:00:00Z"))
            model.read()
            world.settle()
            model.keepAll()
            world.settle()
            model.finishLater()
            assertEquals(2, model.ui.kept)
            assertEquals(1, model.ui.failed)
            world.unreadable = emptySet()
            model.retry()
            world.settle()
            assertEquals(3, model.ui.kept)
            assertTrue(model.ui.items.all { it.fromPhoto })
            assertEquals(oldestFirst(model.ui.items), model.ui.items)
            assertEquals(
                at("2026-12-18T10:00:00Z"),
                world.server.moments
                    .last()
                    .happenedAt,
            )
        }

    @Test
    fun `requests the client gave up leave no photo on its way`() =
        runTest {
            val world = BatchWorld(this)
            val model = world.ready(5)
            model.ui.items
                .drop(2)
                .forEach { world.storage.fail(it.snapId, CancellationException("dropped"), offline) }
            model.keepAll()
            world.settle()
            assertEquals(2, model.ui.kept)
            assertFalse(model.ui.isSending)
            assertTrue(model.ui.items.none { it.status == BatchStatus.SENDING })
            model.finishLater()
            model.retry()
            world.settle()
            assertEquals(5, world.server.moments.size)
        }

    // ---- The account ----

    @Test
    fun `another account during the upload, and the photo is not saved as theirs`() =
        runTest {
            val world = BatchWorld(this)
            val model = world.ready(1)
            world.storage.hold()
            model.keepAll()
            world.settle()
            world.account = "user-2"
            world.storage.open()
            world.settle()
            assertEquals(BatchStatus.FAILED, model.ui.items[0].status)
            assertTrue(world.server.saves.isEmpty())
            model.retry()
            world.settle()
            assertTrue("nor later", world.server.saves.isEmpty())
            assertEquals(listOf("user-1"), world.storage.owners)
        }

    @Test
    fun `another account while a lost save is looked for, and nothing more is sent`() =
        runTest {
            val world = BatchWorld(this)
            val model = world.ready(1)
            world.server.faults += Fault.NeverArrived
            // The look-up is the moment the account changes at.
            world.server.onLookup = { world.account = "user-2" }
            model.keepAll()
            world.settle()
            assertEquals(1, world.server.saves.size)
            assertEquals(BatchStatus.FAILED, model.ui.items[0].status)
        }

    @Test
    fun `signed out, nothing is sent`() =
        runTest {
            val world = BatchWorld(this)
            val model = world.ready(2)
            world.account = null
            model.keepAll()
            world.settle()
            assertEquals(2, model.ui.failed)
            assertTrue(world.storage.uploads.isEmpty())
            assertTrue(world.server.saves.isEmpty())
        }

    @Test
    fun `another account while naming, and the text is not sent as theirs`() =
        runTest {
            val world = BatchWorld(this)
            val model = world.kept(1)
            model.editName("Un")
            world.account = "user-2"
            model.next()
            world.settle()
            assertTrue(world.texts.isEmpty())
            assertEquals(1, model.ui.unsaved)
        }

    // ---- Achievements ----

    @Test
    fun `achievements are checked once, when something is kept at last, before the pages behind hear of it`() =
        runTest {
            val world = BatchWorld(this)
            val model = world.ready(2)
            model.ui.items.forEach { world.storage.fail(it.snapId, offline, offline) }
            model.keepAll()
            world.settle()
            assertEquals(BatchPhase.SUMMARY, model.ui.phase)
            assertEquals(0, world.achievements)
            model.retry()
            world.settle()
            assertEquals(1, world.achievements)
            assertTrue(world.landed.isEmpty())
            model.nameOthers()
            model.finishLater()
            model.leave()
            world.settle()
            assertEquals(1, world.achievements)
        }

    /** The count is what makes the second one heard. */
    @Test
    fun `a retry that fails twice is counted twice`() =
        runTest {
            val world = BatchWorld(this)
            val model = world.ready(1)
            val only = model.ui.items[0].snapId
            world.storage.fail(only, *Array(6) { offline })
            model.keepAll()
            world.settle()
            repeat(2) { place ->
                model.retry()
                world.settle()
                assertEquals(1, model.ui.failed)
                assertEquals(place + 1, model.ui.retries)
            }
        }
}
