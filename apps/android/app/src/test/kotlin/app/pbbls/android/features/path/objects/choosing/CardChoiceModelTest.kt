package app.pbbls.android.features.path.objects.choosing

import app.pbbls.android.core.data.SignedUrlProviding
import app.pbbls.android.core.data.SnapAspectCache
import app.pbbls.android.core.data.SnapBoundsDecoder
import app.pbbls.android.core.data.SnapURLCache
import app.pbbls.android.core.data.SnapUrls
import app.pbbls.android.core.model.PebbleCompletePayload
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.objects.logic.ObjectSnapshots
import app.pbbls.android.testing.MainDispatcherRule
import app.pbbls.android.testing.postgrestException
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
        stored: String?,
    ) = CardChoiceModel("m-1", snapshot, stored, save = recorder::save)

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

    @Test
    fun `words added with nothing stored move an untouched selection to the telegram, and keeping it saves nothing`() =
        runTest {
            val model = model(bare, null)
            assertEquals(MomentObjects.TAG.slug, model.state.value.selection)
            model.replaceSnapshot(words)
            assertEquals(MomentObjects.TELEGRAM.slug, model.state.value.selection)
            assertEquals(MomentObjects.TELEGRAM.slug, model.state.value.drawn)
            assertTrue(model.confirm())
            assertTrue(recorder.payloads.isEmpty())
        }

    @Test
    fun `words added to a moment that stored the tag leave the tag`() =
        runTest {
            val model = model(bare, MomentObjects.TAG.slug)
            model.replaceSnapshot(words)
            assertEquals(MomentObjects.TAG.slug, model.state.value.selection)
            assertTrue(model.confirm())
            assertTrue(recorder.payloads.isEmpty())
        }

    @Test
    fun `a selection the person touched stays when the new content still meets it`() {
        val model = model(bare, null)
        model.select(MomentObjects.CLASSIC.slug)
        model.replaceSnapshot(words)
        assertEquals(MomentObjects.CLASSIC.slug, model.state.value.selection)
    }

    @Test
    fun `a re-read that holds another stored card moves an untouched selection, not a touched one`() {
        val untouched = model(words, MomentObjects.TAG.slug)
        untouched.replaceSnapshot(words, MomentObjects.TELEGRAM.slug)
        assertEquals(MomentObjects.TELEGRAM.slug, untouched.state.value.selection)
        assertEquals(MomentObjects.TELEGRAM.slug, untouched.state.value.drawn)

        val touched = model(words, MomentObjects.TAG.slug)
        touched.select(MomentObjects.CLASSIC.slug)
        touched.replaceSnapshot(words, MomentObjects.TELEGRAM.slug)
        assertEquals(MomentObjects.CLASSIC.slug, touched.state.value.selection)
        assertEquals(MomentObjects.TELEGRAM.slug, touched.state.value.drawn)
    }

    @Test
    fun `after a lost answer what is stored is unknown, so going back to the drawn card still writes`() =
        runTest {
            val model = model(bare, MomentObjects.TAG.slug)
            recorder.failNext = true
            model.select(MomentObjects.CLASSIC.slug)
            assertFalse(model.confirm())
            model.select(MomentObjects.TAG.slug)
            assertTrue(model.state.value.needsSave)
            assertTrue(model.confirm())
            assertEquals(
                listOf(MomentObjects.CLASSIC.slug, MomentObjects.TAG.slug),
                recorder.payloads.map { it.skin },
            )
            assertEquals(MomentObjects.TAG.slug, model.state.value.drawn)
        }

    @Test
    fun `after a cancelled save what is stored is unknown too`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            recorder.gate = gate
            val model = model(bare, MomentObjects.TAG.slug)
            model.select(MomentObjects.CLASSIC.slug)
            val job = launch { model.confirm() }
            runCurrent()
            job.cancel()
            runCurrent()
            recorder.gate = null
            model.select(MomentObjects.TAG.slug)
            assertTrue(model.confirm())
            assertEquals(2, recorder.payloads.size)
            assertEquals(MomentObjects.TAG.slug, recorder.payloads.last().skin)
        }

    @Test
    fun `after a refusal nothing changed, so going back to the drawn card writes nothing`() =
        runTest {
            val refusing =
                CardChoiceModel("m-1", bare, MomentObjects.TAG.slug) {
                    recorder.payloads += it
                    throw postgrestException("collection_not_owned", sqlState = "42501", status = HttpStatusCode.Forbidden)
                }
            refusing.select(MomentObjects.CLASSIC.slug)
            assertFalse(refusing.confirm())
            refusing.select(MomentObjects.TAG.slug)
            assertFalse(refusing.state.value.needsSave)
            assertTrue(refusing.confirm())
            assertEquals(1, recorder.payloads.size)
        }

    @Test
    fun `a refusal after a lost answer does not make what is stored known again`() =
        runTest {
            var calls = 0
            val model =
                CardChoiceModel("m-1", bare, MomentObjects.TAG.slug) {
                    recorder.payloads += it
                    calls++
                    if (calls == 1) {
                        throw java.io.IOException("offline")
                    } else if (calls == 2) {
                        throw postgrestException("collection_not_owned", sqlState = "42501", status = HttpStatusCode.Forbidden)
                    }
                }
            model.select(MomentObjects.CLASSIC.slug)
            // The first answer is lost: the classic card may be stored. The second is a refusal: it says nothing about the first.
            assertFalse(model.confirm())
            assertFalse(model.confirm())
            model.select(MomentObjects.TAG.slug)
            assertTrue(model.state.value.needsSave)
            assertTrue(model.confirm())
            assertEquals(
                listOf(MomentObjects.CLASSIC.slug, MomentObjects.CLASSIC.slug, MomentObjects.TAG.slug),
                recorder.payloads.map { it.skin },
            )
        }

    @Test
    fun `a saved choice is what is stored`() =
        runTest {
            val model = model(words, null)
            model.select(MomentObjects.CLASSIC.slug)
            assertTrue(model.confirm())
            model.replaceSnapshot(bare)
            // The classic card is met by every moment: it stays the drawn one.
            assertEquals(MomentObjects.CLASSIC.slug, model.state.value.drawn)
            assertEquals(MomentObjects.CLASSIC.slug, model.state.value.selection)
        }

    @Test
    fun `a picker opened knowing a save was lost writes the drawn model`() =
        runTest {
            val model = CardChoiceModel("m-1", words, MomentObjects.TELEGRAM.slug, storedUnknown = true, save = recorder::save)
            assertTrue(model.state.value.storedUnknown)
            assertTrue(model.state.value.needsSave)
            assertTrue(model.confirm())
            assertEquals(listOf(PebbleCompletePayload.skinOnly("m-1", MomentObjects.TELEGRAM.slug)), recorder.payloads)
            assertFalse(model.state.value.storedUnknown)
        }

    @Test
    fun `a picker opened by default knows what is stored`() {
        assertFalse(model(words, MomentObjects.TELEGRAM.slug).state.value.storedUnknown)
    }

    // ---- settleRatio ----

    private class Probes {
        val probed = mutableListOf<String>()
        var gate: CompletableDeferred<Unit>? = null

        fun cache(scope: CoroutineScope): SnapAspectCache {
            val provider =
                object : SignedUrlProviding {
                    override suspend fun signedUrls(storagePrefix: String) =
                        SnapUrls(original = "o/$storagePrefix", thumb = "t/$storagePrefix")
                }
            return SnapAspectCache(
                urls = SnapURLCache(provider, scope, nowMillis = { 0L }),
                scope = scope,
                decoder =
                    SnapBoundsDecoder { url ->
                        probed += url
                        gate?.await()
                        300 to 200
                    },
            )
        }
    }

    @Test
    fun `a photo with no ratio settles to the probed one, and the selection stays`() =
        runTest {
            val probes = Probes()
            val aspects = probes.cache(CoroutineScope(coroutineContext + SupervisorJob()))
            val model = model(ObjectSnapshots.snapshot(photo = true, words = false, voice = false, ratio = null), null)
            model.select(MomentObjects.CLASSIC.slug)

            model.settleRatio(aspects)

            assertEquals(1.5f, model.state.value.snapshot.photoRatio)
            assertEquals(MomentObjects.CLASSIC.slug, model.state.value.selection)
        }

    @Test
    fun `a known ratio probes nothing`() =
        runTest {
            val probes = Probes()
            val aspects = probes.cache(CoroutineScope(coroutineContext + SupervisorJob()))
            val model = model(photo, null)

            model.settleRatio(aspects)

            assertTrue(probes.probed.isEmpty())
            assertEquals(1.5f, model.state.value.snapshot.photoRatio)
        }

    @Test
    fun `a moment with no photo probes nothing`() =
        runTest {
            val probes = Probes()
            val aspects = probes.cache(CoroutineScope(coroutineContext + SupervisorJob()))

            model(bare, null).settleRatio(aspects)

            assertTrue(probes.probed.isEmpty())
        }

    @Test
    fun `the late ratio of a replaced photo is not applied`() =
        runTest {
            val probes = Probes()
            val held = CompletableDeferred<Unit>()
            probes.gate = held
            val aspects = probes.cache(CoroutineScope(coroutineContext + SupervisorJob()))
            val model = model(ObjectSnapshots.snapshot(photo = true, words = false, voice = false, ratio = null), null)

            val settling = launch { model.settleRatio(aspects) }
            runCurrent()
            val replaced =
                model.state.value.snapshot
                    .copy(photoPath = "u/other")
            model.replaceSnapshot(replaced)
            held.complete(Unit)
            settling.join()

            assertEquals("u/other", model.state.value.snapshot.photoPath)
            assertNull(model.state.value.snapshot.photoRatio)
        }
}
