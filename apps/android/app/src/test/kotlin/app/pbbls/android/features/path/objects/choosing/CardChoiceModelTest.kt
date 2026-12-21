package app.pbbls.android.features.path.objects.choosing

import app.pbbls.android.core.model.PebbleCompletePayload
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.objects.logic.ObjectSnapshots
import app.pbbls.android.testing.MainDispatcherRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** iOS `CardChoiceModelTests`, plus the double confirm and a done choice (the flow must leave once). */
class CardChoiceModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    /** The save the model is given: records every payload it is sent, even one that then fails. */
    private class SaveRecorder {
        val payloads = mutableListOf<PebbleCompletePayload>()
        var failNext = false
        var gate: CompletableDeferred<Unit>? = null

        suspend fun save(payload: PebbleCompletePayload) {
            payloads += payload
            gate?.await()
            if (failNext) {
                failNext = false
                error("offline")
            }
        }
    }

    private val words = ObjectSnapshots.snapshot(photo = false, words = true, voice = false)
    private val bare = ObjectSnapshots.snapshot(photo = false, words = false, voice = false)
    private val photo = ObjectSnapshots.snapshot(photo = true, words = false, voice = false)
    private val recorder = SaveRecorder()

    private fun model(
        snapshot: MomentObjectSnapshot,
        drawn: String,
    ) = CardChoiceModel("m-1", snapshot, drawn, recorder::save)

    @Test
    fun `the picker opens on the drawn model`() {
        val model = model(bare, MomentObjects.TAG.slug)
        assertEquals(MomentObjects.TAG.slug, model.state.value.selection)
        assertEquals(CardChoicePhase.CHOOSING, model.state.value.phase)
        assertFalse(model.state.value.needsSave)
    }

    @Test
    fun `keeping the drawn model saves nothing`() =
        runTest {
            val model = model(words, MomentObjects.TELEGRAM.slug)
            assertTrue(model.confirm())
            assertTrue(recorder.payloads.isEmpty())
            assertEquals(CardChoicePhase.DONE, model.state.value.phase)
        }

    @Test
    fun `a change is one call carrying only moment_id and skin`() =
        runTest {
            val model = model(words, MomentObjects.TELEGRAM.slug)
            model.select(MomentObjects.TAG.slug)
            assertTrue(model.state.value.needsSave)
            assertTrue(model.confirm())
            assertEquals(listOf(PebbleCompletePayload.skinOnly("m-1", MomentObjects.TAG.slug)), recorder.payloads)
            assertEquals(CardChoicePhase.DONE, model.state.value.phase)
            assertEquals(MomentObjects.TAG.slug, model.state.value.drawn)
        }

    @Test
    fun `a failed save keeps the screen and the choice, and retries`() =
        runTest {
            val model = model(words, MomentObjects.TELEGRAM.slug)
            recorder.failNext = true
            model.select(MomentObjects.TAG.slug)
            assertFalse(model.confirm())
            assertEquals(CardChoicePhase.FAILED, model.state.value.phase)
            assertEquals(MomentObjects.TAG.slug, model.state.value.selection)
            assertTrue(model.confirm())
            assertEquals(CardChoicePhase.DONE, model.state.value.phase)
            assertEquals(2, recorder.payloads.size)
        }

    @Test
    fun `a choice after a failure puts the screen back to choosing`() {
        val model = model(words, MomentObjects.TELEGRAM.slug)
        recorder.failNext = true
        model.select(MomentObjects.TAG.slug)
        runTest { model.confirm() }
        model.select(MomentObjects.CLASSIC.slug)
        assertEquals(CardChoicePhase.CHOOSING, model.state.value.phase)
    }

    @Test
    fun `a confirm while one is in flight makes no second call`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            recorder.gate = gate
            val model = model(words, MomentObjects.TELEGRAM.slug)
            model.select(MomentObjects.TAG.slug)
            val first = async { model.confirm() }
            runCurrent()
            assertEquals(CardChoicePhase.SAVING, model.state.value.phase)
            assertFalse(model.confirm())
            model.select(MomentObjects.CLASSIC.slug)
            assertEquals(MomentObjects.TAG.slug, model.state.value.selection)
            gate.complete(Unit)
            assertTrue(first.await())
            assertEquals(1, recorder.payloads.size)
            assertEquals(CardChoicePhase.DONE, model.state.value.phase)
        }

    @Test
    fun `a confirm during a save is not a failure`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            recorder.gate = gate
            val model = model(words, MomentObjects.TELEGRAM.slug)
            model.select(MomentObjects.TAG.slug)
            val first = async { model.confirm() }
            runCurrent()
            assertFalse(model.confirm())
            assertEquals(CardChoicePhase.SAVING, model.state.value.phase)
            gate.complete(Unit)
            first.await()
            assertEquals(CardChoicePhase.DONE, model.state.value.phase)
            assertEquals(1, recorder.payloads.size)
        }

    @Test
    fun `a confirm after the choice is done does not say leave again`() =
        runTest {
            val model = model(words, MomentObjects.TELEGRAM.slug)
            assertTrue(model.confirm())
            assertFalse(model.confirm())
            assertEquals(CardChoicePhase.DONE, model.state.value.phase)
            assertTrue(recorder.payloads.isEmpty())
        }

    @Test
    fun `a selection moved during the save is not what was saved`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            recorder.gate = gate
            val model = model(words, MomentObjects.TAG.slug)
            model.select(MomentObjects.TELEGRAM.slug)
            val first = async { model.confirm() }
            runCurrent()
            // New content that no longer offers the telegram moves the selection while the save runs.
            model.replaceSnapshot(bare)
            gate.complete(Unit)
            first.await()
            assertEquals(MomentObjects.TELEGRAM.slug, recorder.payloads.single().skin)
            assertEquals(MomentObjects.TELEGRAM.slug, model.state.value.drawn)
        }

    @Test
    fun `a cancelled save lands in failed, keeps the choice, and a later confirm makes one call`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            recorder.gate = gate
            val model = model(words, MomentObjects.TELEGRAM.slug)
            model.select(MomentObjects.TAG.slug)
            val job = launch { model.confirm() }
            runCurrent()
            assertEquals(CardChoicePhase.SAVING, model.state.value.phase)
            job.cancel()
            runCurrent()
            assertEquals(CardChoicePhase.FAILED, model.state.value.phase)
            assertEquals(MomentObjects.TAG.slug, model.state.value.selection)
            recorder.gate = null
            assertTrue(model.confirm())
            assertEquals(2, recorder.payloads.size)
            assertEquals(CardChoicePhase.DONE, model.state.value.phase)
        }

    @Test
    fun `new content while the save failed keeps the choice and the failure`() =
        runTest {
            val model = model(bare, MomentObjects.TAG.slug)
            recorder.failNext = true
            model.select(MomentObjects.CLASSIC.slug)
            assertFalse(model.confirm())
            model.replaceSnapshot(words)
            assertEquals(MomentObjects.CLASSIC.slug, model.state.value.selection)
            assertEquals(CardChoicePhase.FAILED, model.state.value.phase)
        }

    @Test
    fun `a model the moment does not meet cannot be selected`() {
        val model = model(bare, MomentObjects.TAG.slug)
        model.select(MomentObjects.INSTANT.slug)
        assertEquals(MomentObjects.TAG.slug, model.state.value.selection)
        assertFalse(MomentObjects.INSTANT.slug in model.state.value.options)
    }

    @Test
    fun `the row offers the met models, classic last`() {
        val model = model(photo, MomentObjects.INSTANT.slug)
        val options = model.state.value.options
        assertEquals(MomentObjects.allowed(photo).map { it.slug }, options)
        assertEquals(MomentObjects.CLASSIC.slug, options.last())
    }

    @Test
    fun `adjusting steps through the row and stops at its ends`() {
        val model = model(bare, MomentObjects.TAG.slug)
        val options = model.state.value.options
        assertEquals(MomentObjects.TAG.slug, options.first())
        model.step(-1)
        assertEquals(options.first(), model.state.value.selection)
        model.step(1)
        assertEquals(options[1], model.state.value.selection)
        model.step(10)
        assertEquals(options.last(), model.state.value.selection)
    }

    @Test
    fun `words read later offer telegram and keep the selection`() {
        val model = model(bare, MomentObjects.TAG.slug)
        model.replaceSnapshot(words)
        assertTrue(MomentObjects.TELEGRAM.slug in model.state.value.options)
        assertEquals(MomentObjects.TAG.slug, model.state.value.selection)
    }

    @Test
    fun `a selection the new content no longer meets falls back to the drawn model`() {
        val model = model(words, MomentObjects.TAG.slug)
        model.select(MomentObjects.TELEGRAM.slug)
        model.replaceSnapshot(bare)
        assertEquals(MomentObjects.TAG.slug, model.state.value.selection)
    }

    @Test
    fun `a stored model the new content no longer meets falls to what the Path draws, and keeping it saves nothing`() =
        runTest {
            val both = ObjectSnapshots.snapshot(photo = true, words = true, voice = false)
            val model = model(both, MomentObjects.INSTANT.slug)
            val noPhoto = ObjectSnapshots.snapshot(photo = false, words = true, voice = false)
            model.replaceSnapshot(noPhoto)
            val expected = MomentObjects.resolve(MomentObjects.INSTANT.slug, noPhoto).slug
            assertEquals(MomentObjects.TELEGRAM.slug, expected)
            assertEquals(expected, model.state.value.selection)
            assertFalse(model.state.value.needsSave)
            assertTrue(model.confirm())
            assertTrue(recorder.payloads.isEmpty())
        }

    @Test
    fun `a tap after the choice is done changes nothing`() =
        runTest {
            val model = model(words, MomentObjects.TELEGRAM.slug)
            model.confirm()
            model.select(MomentObjects.TAG.slug)
            assertEquals(MomentObjects.TELEGRAM.slug, model.state.value.selection)
        }
}
