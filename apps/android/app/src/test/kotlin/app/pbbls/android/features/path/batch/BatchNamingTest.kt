package app.pbbls.android.features.path.batch

import app.pbbls.android.core.model.MomentSavePayload
import app.pbbls.android.features.path.capture.CaptureFlowModel
import app.pbbls.android.testing.FakeMomentServer.Fault
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The cases of iOS `BatchNamingTests`, and those of `batch-run.test.ts` it leaves out. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class BatchNamingTest {
    private val none = BatchTexts()

    @Test
    fun `Next sends the name alone, onto the moment already kept, and moves on at once`() =
        runTest {
            val world = BatchWorld(this)
            val model = world.kept(2)
            val first = model.ui.items[0].momentId
            val before = world.server.moments.single { it.id == first }
            model.editName(" Café, tôt ")
            model.next()
            assertEquals(1, model.ui.naming?.at)
            assertEquals(none, model.ui.draft)
            world.settle()
            assertEquals(listOf(MomentSavePayload(id = first, name = "Café, tôt")), world.texts)
            assertEquals(before.copy(name = "Café, tôt"), world.server.moments.single { it.id == first })
            assertEquals(2, world.server.moments.size)
        }

    @Test
    fun `a photo with words and no name keeps its words`() =
        runTest {
            val world = BatchWorld(this)
            val model = world.kept(2)
            model.editWords("Au bord du canal")
            model.next()
            world.settle()
            assertEquals(listOf(MomentSavePayload(id = model.ui.items[0].momentId, description = "Au bord du canal")), world.texts)
            assertEquals(2, model.ui.unnamed.size)
        }

    @Test
    fun `an empty or a skipped photo sends nothing`() =
        runTest {
            val world = BatchWorld(this)
            val model = world.kept(3)
            model.editName("   ")
            model.next()
            model.editName("Le canal")
            model.skip()
            assertEquals(2, model.ui.naming?.at)
            assertEquals(none, model.ui.draft)
            model.next()
            world.settle()
            assertTrue(world.texts.isEmpty())
            assertEquals(BatchPhase.SUMMARY, model.ui.phase)
            assertEquals(3, model.ui.unnamed.size)
        }

    @Test
    fun `a text that comes late, from the photo before, never lands on the next one`() =
        runTest {
            val world = BatchWorld(this)
            val model = world.kept(2)
            val first = model.ui.items[0].snapId
            model.editName("Un")
            model.next()
            model.editName(first, "Un")
            model.editWords(first, "Au bord du canal")
            assertEquals(none, model.ui.draft)
            model.next()
            world.settle()
            assertEquals(listOf("Un"), world.texts.map { it.name })
            assertNull(model.ui.names[model.ui.items[1].snapId])
        }

    @Test
    fun `a text keeps to its limit, and never to half an emoji`() =
        runTest {
            val world = BatchWorld(this)
            val model = world.kept(1)
            model.editName("a".repeat(200))
            assertEquals(CaptureFlowModel.NAME_LIMIT, model.ui.draft.name.length)
            model.editName("a".repeat(CaptureFlowModel.NAME_LIMIT - 1) + "😀")
            assertEquals("a".repeat(CaptureFlowModel.NAME_LIMIT - 1), model.ui.draft.name)
            model.editWords("b".repeat(2_000))
            assertEquals(CaptureFlowModel.DESCRIPTION_LIMIT, model.ui.draft.words.length)
        }

    @Test
    fun `Finish later saves the text on screen, and the others are named later with the words they have`() =
        runTest {
            val world = BatchWorld(this)
            val model = world.kept(3)
            model.editWords("Au bord du canal")
            model.next()
            model.editName("Deux")
            model.finishLater()
            world.settle()
            val others = listOf(model.ui.items[0].snapId, model.ui.items[2].snapId)
            assertEquals(BatchPhase.SUMMARY, model.ui.phase)
            assertEquals(others, model.ui.unnamed.map { it.snapId })
            model.nameOthers()
            assertEquals(others, model.ui.naming?.ids)
            assertEquals("Au bord du canal", model.ui.draft.words)
            assertEquals(2, world.texts.size)
        }

    @Test
    fun `the app leaving the screen saves the text once, and Skip takes it back`() =
        runTest {
            val world = BatchWorld(this)
            val model = world.kept(2)
            model.editName("Le canal")
            model.validate()
            model.validate()
            world.settle()
            assertEquals(0, model.ui.naming?.at)
            assertEquals("Le canal", model.ui.draft.name)
            assertEquals(listOf("Le canal"), world.texts.map { it.name })
            model.skip()
            world.settle()
            assertEquals(listOf("Le canal", ""), world.texts.map { it.name })
            assertEquals(2, model.ui.unnamed.size)
        }

    @Test
    fun `a name that could not be saved stays, is counted, and Retry sends it again`() =
        runTest {
            val world = BatchWorld(this)
            val model = world.kept(2)
            world.server.faults += listOf(Fault.LostAnswer, Fault.NeverArrived)
            model.editName("Un")
            model.next()
            model.editName("Deux")
            model.finishLater()
            world.settle()
            assertEquals(2, model.ui.unsaved)
            assertEquals(listOf("Un", "Deux"), model.ui.items.map { model.ui.names[it.snapId] })
            model.retry()
            assertFalse("no photo is on its way", model.ui.isSending)
            world.settle()
            assertEquals(0, model.ui.unsaved)
            assertEquals(listOf("Un", "Deux"), world.server.moments.map { it.name })
        }

    @Test
    fun `a request the client gave up is an unsaved text, not a crash`() =
        runTest {
            val world = BatchWorld(this)
            val model = world.kept(1)
            world.server.faults += Fault.Dropped
            model.editName("Un")
            model.next()
            world.settle()
            assertEquals(1, model.ui.unsaved)
            model.retry()
            world.settle()
            assertEquals(0, model.ui.unsaved)
            assertEquals(listOf("Un"), world.server.moments.map { it.name })
        }

    @Test
    fun `the second of two quick taps does nothing on the page that has just come`() =
        runTest {
            val world = BatchWorld(this)
            val model = world.kept(3, rest = BatchWorld.REST)
            model.next()
            assertEquals(0, model.ui.naming?.at)
            advanceTimeBy(301)
            model.next()
            model.next()
            assertEquals(1, model.ui.naming?.at)
            model.finishLater()
            model.nameOthers()
            assertEquals(BatchPhase.SUMMARY, model.ui.phase)
        }
}
