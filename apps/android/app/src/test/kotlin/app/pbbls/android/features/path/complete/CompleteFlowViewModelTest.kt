package app.pbbls.android.features.path.complete

import androidx.lifecycle.viewModelScope
import app.pbbls.android.R
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.KarmaNotificationService
import app.pbbls.android.core.data.SignedUrlProviding
import app.pbbls.android.core.data.SnapAspectCache
import app.pbbls.android.core.data.SnapBoundsDecoder
import app.pbbls.android.core.data.SnapURLCache
import app.pbbls.android.core.data.SnapUrls
import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.core.model.CompleteSnapshot
import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.DomainRef
import app.pbbls.android.core.model.EmotionRef
import app.pbbls.android.core.model.KarmaReason
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.MomentSnap
import app.pbbls.android.core.model.PebbleCollection
import app.pbbls.android.core.model.PebbleCompletePayload
import app.pbbls.android.core.model.SentenceDraft
import app.pbbls.android.core.model.SentenceQuestion
import app.pbbls.android.core.model.SoulRef
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.features.path.PathFocusRequests
import app.pbbls.android.features.path.objects.choosing.CardChoicePhase
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.objects.logic.ObjectSoul
import app.pbbls.android.features.path.people.PeopleWrites
import app.pbbls.android.features.path.sentence.SentenceModel
import app.pbbls.android.features.path.sentence.SentencePhase
import app.pbbls.android.features.path.sharing.AudienceKnowledge
import app.pbbls.android.testing.EmotionRows
import app.pbbls.android.testing.FakeAchievementsService
import app.pbbls.android.testing.FakeCompleteSnapshotStore
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeReferenceDataService
import app.pbbls.android.testing.FakeSupabaseService
import app.pbbls.android.testing.MainDispatcherRule
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.UnhurriedTime
import app.pbbls.android.testing.fakeEmotionPaletteService
import app.pbbls.android.testing.inMemorySettings
import app.pbbls.android.testing.postgrestException
import app.pbbls.android.testing.recordEffects
import app.pbbls.android.testing.testSession
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource
import kotlin.time.TimeSource

class CompleteFlowViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    /** The probe's scope must run on the test's clock but not be a background job, or `advanceUntilIdle()` skips it (S2-C4). */
    private fun TestScope.harness() = Harness(backgroundScope, CoroutineScope(coroutineContext + SupervisorJob()))

    private class Harness(
        private val scope: CoroutineScope,
        private val ioScope: CoroutineScope,
    ) {
        val read = FakeMomentReadService(moments = mapOf("m-1" to UiFixtures.momentDetail(id = "m-1", name = "Swim", pebble = null)))
        val write = FakeMomentWriteService()
        val refs = FakeReferenceDataService(hasLoaded = true)
        val snapshots = FakeCompleteSnapshotStore()
        val achievements = FakeAchievementsService()
        val supabase = FakeSupabaseService(session = testSession("user-1"))
        val focusRequests = PathFocusRequests()
        val peopleWrites = PeopleWrites()
        val audiences = AudienceKnowledge()

        /** What the sheet over the end screen does: [answer] is the write. */
        suspend fun share(
            sharing: MomentSharing,
            answer: suspend () -> Unit = {},
        ) {
            try {
                audiences.send("m-1", sharing, answer)
                viewModel.onAudienceSaved()
            } catch (_: IOException) {
                viewModel.onAudienceUnknown()
            }
        }

        suspend fun loseShare() = share(MomentSharing.of(MomentAudience.PUBLIC)) { throw IOException("the answer was lost") }

        /** What a probe of a photo's bounds answers, by the thumb's url (which the provider below makes the storage prefix). */
        var bounds: (String) -> Pair<Int, Int>? = { null }

        /** Holds every probe until completed. */
        var boundsGate: CompletableDeferred<Unit>? = null
        private val snapAspect =
            SnapAspectCache(
                urls =
                    SnapURLCache(
                        object : SignedUrlProviding {
                            override suspend fun signedUrls(storagePrefix: String) =
                                SnapUrls(original = storagePrefix, thumb = storagePrefix)
                        },
                        ioScope,
                        nowMillis = { 0L },
                    ),
                scope = ioScope,
                decoder =
                    SnapBoundsDecoder { url ->
                        boundsGate?.await()
                        bounds(url)
                    },
            )

        val palettes = fakeEmotionPaletteService(EmotionRows("fear", "joy").engine)

        /** Every tap comes on a settled screen, unless a test takes this clock over. */
        var time: TimeSource = UnhurriedTime()

        fun newViewModel() =
            CompleteFlowViewModel(
                reads = read,
                writes = write,
                refs = refs,
                snapshots = snapshots,
                karma = KarmaNotificationService(scope),
                achievements = achievements,
                supabase = supabase,
                focusRequests = focusRequests,
                haptics = HapticsPreference(inMemorySettings()),
                snapAspect = snapAspect,
                palettes = palettes,
                peopleWrites = peopleWrites,
                audiences = audiences,
                time = time,
            )

        val viewModel by lazy { newViewModel() }

        /** The card model the one completion carried; null when none was sent. */
        val sentSkin: String? get() = write.completed.single().skin

        fun answerEverything(valence: Valence = Valence.LOWLIGHT_MEDIUM) {
            val m = viewModel.machine()
            m.pickDuration(valence.intensity)
            m.pickPolarity(valence.positiveness)
            if ("e-1" !in m.state.value.draft.emotionIds) m.toggleEmotion("e-1")
            m.validate()
            m.toggleDomain("d-1")
        }
    }

    @Test
    fun `completing sends the answers, clears the autosave, reads karma and glyph, then checks achievements once`() =
        runTest {
            val h = harness()
            h.read.glyph = UiFixtures.pebbleGlyph()
            h.write.karma = 5
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.viewModel.complete()
            advanceUntilIdle()

            assertEquals(
                PebbleCompletePayload(
                    "m-1",
                    emotionIds = listOf("e-1"),
                    intensity = 2,
                    positiveness = -1,
                    domainIds = listOf("d-1"),
                    skin = "tag",
                ),
                h.write.completed.single(),
            )
            assertTrue(h.snapshots.stored.isEmpty())
            assertEquals(listOf("pebble-new" to KarmaReason.PEBBLE_CREATED), h.write.karmaReads)
            assertEquals(listOf("pebble-new"), h.read.resolvedGlyphFor)
            assertEquals("the check waits for the ceremony", 0, h.achievements.fireCheckCount)
            h.viewModel.onCeremonySettled()
            h.viewModel.onCeremonySettled()
            assertEquals(1, h.achievements.fireCheckCount)
            val flow = h.viewModel.uiState.value
            assertTrue(flow.completed != null)
            assertEquals(CompleteResult("pebble-new", 5, UiFixtures.pebbleGlyph()), flow.completed)
            assertEquals("Swim", h.viewModel.uiState.value.momentName)
        }

    @Test
    fun `a high-distress completion still succeeds but checks no achievements`() =
        runTest {
            val h = harness()
            h.write.karma = 5
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything(Valence.LOWLIGHT_LARGE)
            h.viewModel.complete()
            advanceUntilIdle()

            assertTrue(CompleteFlowEffect.Haptic(TapHaptic.SUCCESS) !in effects.values)
            effects.stop()
            h.viewModel.onCeremonySettled()

            assertEquals(0, h.achievements.fireCheckCount)
            val flow = h.viewModel.uiState.value
            assertTrue(flow.completed != null)
            // The server still granted the karma; only the client celebration is withheld.
            assertEquals(5, flow.completed?.karmaDelta)
        }

    @Test
    fun `a completion asks the path to show the moment's week`() =
        runTest {
            val h = harness()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.viewModel.complete()
            advanceUntilIdle()
            assertEquals("m-1", h.focusRequests.consume())
        }

    @Test
    fun `a refused completion asks the path for nothing`() =
        runTest {
            val h = harness()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.write.failOnComplete = postgrestException("collection_not_owned", sqlState = "42501", status = HttpStatusCode.Forbidden)
            h.viewModel.complete()
            advanceUntilIdle()
            assertNull(h.focusRequests.consume())
        }

    @Test
    fun `a missing glyph or karma row still reaches success`() =
        runTest {
            val h = harness()
            h.read.glyph = null
            h.write.karma = null
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.viewModel.complete()
            advanceUntilIdle()
            assertEquals(CompleteResult("pebble-new", null, null), h.viewModel.uiState.value.completed)
        }

    @Test
    fun `a refusal stays on life with its copy and keeps the autosave`() =
        runTest {
            val h = harness()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.write.failOnComplete = postgrestException("collection_not_owned", sqlState = "42501", status = HttpStatusCode.Forbidden)
            h.viewModel.complete()
            advanceUntilIdle()
            val flow = h.viewModel.uiState.value
            assertEquals(SentenceQuestion.DOMAIN, flow.sentence.question)
            assertEquals(R.string.pebble_error_collection_gone, flow.errorRes)
            assertEquals(
                "e-1",
                h.snapshots.stored["m-1"]
                    ?.second
                    ?.emotionIds
                    ?.single(),
            )
            assertEquals(0, h.achievements.fireCheckCount)
        }

    /** A list may be older than a collection made on another device: only the server's refusal, then a fresh list, takes it off. */
    @Test
    fun `a draft's collection missing from the list is sent, and leaves once the server refuses it and a fresh list lacks it`() =
        runTest {
            val h = harness()
            h.snapshots.save("m-1", "user-1", CompleteSnapshot.from(SentenceDraft(collectionId = "c-1")))
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()

            fun refuse() {
                h.write.failOnComplete =
                    postgrestException("collection_not_owned", sqlState = "42501", status = HttpStatusCode.Forbidden)
                h.viewModel.complete()
            }
            val collection = {
                h.viewModel.uiState.value.sentence.draft.collectionId
            }

            h.refs.refreshFails = true
            refuse()
            advanceUntilIdle()
            assertEquals("a list that did not answer proves nothing", "c-1", collection())
            h.refs.refreshFails = false
            h.refs.collections = listOf(PebbleCollection("c-1", "Swims"))
            refuse()
            advanceUntilIdle()
            assertEquals("still on a fresh list", "c-1", collection())
            h.refs.collections = emptyList()
            refuse()
            advanceUntilIdle()
            assertNull(collection())
            assertEquals(R.string.pebble_error_collection_gone, h.viewModel.uiState.value.errorRes)
            assertEquals(
                emptyList<String>(),
                h.snapshots.stored["m-1"]
                    ?.second
                    ?.collectionIds,
            )
            h.viewModel.complete()
            advanceUntilIdle()
            assertNull(
                h.write.completed
                    .single()
                    .collectionIds,
            )
        }

    @Test
    fun `a draft's domain missing from an older list is kept, and only a fresh list proves it retired`() =
        runTest {
            val family = Domain("d-1", "family", "Family", "Family")
            val pets = Domain("d-new", "pets", "Pets", "Pets")

            suspend fun restored(prepare: FakeReferenceDataService.() -> Unit): List<String> {
                val h = harness()
                h.refs.domains = listOf(family)
                h.refs.prepare()
                h.snapshots.save("m-1", "user-1", CompleteSnapshot.from(SentenceDraft(domainIds = listOf("d-new", "d-1"))))
                h.viewModel.start("m-1")
                advanceUntilIdle()
                return h.viewModel.uiState.value.sentence.draft.domainIds
            }
            assertEquals("added since", listOf("d-new", "d-1"), restored { domainsOnRefresh = listOf(family, pets) })
            assertEquals("no answer proves nothing", listOf("d-new", "d-1"), restored { refreshFails = true })
            assertEquals("retired", listOf("d-1"), restored { domainsOnRefresh = listOf(family) })
        }

    @Test
    fun `an older draft of four domains keeps the three that are left once one proves retired`() =
        runTest {
            val h = harness()
            val left = listOf("d-1", "d-2", "d-3")
            h.refs.domains = left.map { Domain(it, it, it, "") }
            h.snapshots.save("m-1", "user-1", CompleteSnapshot(2, 1, listOf("e-1"), listOf("d-gone") + left))
            h.viewModel.start("m-1")
            advanceUntilIdle()
            assertEquals(left, h.viewModel.uiState.value.sentence.draft.domainIds)
        }

    @Test
    fun `a draft's collection this phone does not know is sent with the pebble`() =
        runTest {
            val h = harness()
            h.snapshots.save("m-1", "user-1", CompleteSnapshot.from(SentenceDraft(collectionId = "c-other-device")))
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.viewModel.complete()
            advanceUntilIdle()
            assertEquals(
                listOf("c-other-device"),
                h.write.completed
                    .single()
                    .collectionIds,
            )
        }

    @Test
    fun `closing keeps the answers and dismisses without asking`() =
        runTest {
            val h = harness()
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.viewModel.machine().openAt(SentenceQuestion.EMOTION)
            h.viewModel.machine().toggleEmotion("e-1")
            h.viewModel.onClose()
            advanceUntilIdle()
            assertEquals(
                "e-1",
                h.snapshots.stored["m-1"]
                    ?.second
                    ?.emotionIds
                    ?.single(),
            )
            assertTrue(CompleteFlowEffect.Dismiss in effects.values)
            effects.stop()
        }

    @Test
    fun `start is guarded so a rotation does not reload or restore`() =
        runTest {
            val h = harness()
            h.viewModel.start("m-1")
            h.viewModel.start("m-1")
            advanceUntilIdle()
            assertEquals(listOf("m-1"), h.read.loadedMomentIds)
        }

    // ---- Make it richer: the end screen's rows edit a finished pebble, one write per tap ----

    private suspend fun kotlinx.coroutines.test.TestScope.finished(
        h: Harness,
        valence: Valence = Valence.LOWLIGHT_MEDIUM,
    ) {
        h.viewModel.start("m-1")
        advanceUntilIdle()
        h.answerEverything(valence)
        h.viewModel.complete()
        advanceUntilIdle()
        h.write.completed.clear()
    }

    @Test
    fun `the moment's name, day and words arrive with the load, and the words row waits for it`() =
        runTest {
            val h = harness()
            assertEquals(true, h.viewModel.uiState.value.hasWords)
            assertEquals(false, h.viewModel.uiState.value.isMomentLoaded)

            h.viewModel.start("m-1")
            advanceUntilIdle()

            val ui = h.viewModel.uiState.value
            assertEquals(true, ui.isMomentLoaded)
            assertEquals("Swim", ui.momentName)
            assertEquals(false, ui.hasWords)
            assertEquals(
                h.read.moments
                    .getValue("m-1")
                    .happenedAt,
                ui.happenedAt,
            )
        }

    @Test
    fun `the end screen says who can see the moment, and what the sheet saved`() =
        runTest {
            val h = harness()
            val people = MomentSharing.of(MomentAudience.PEOPLE, setOf("c-1"))
            h.read.moments = mapOf("m-1" to UiFixtures.momentDetail(id = "m-1", pebble = null, sharing = people))
            finished(h)
            assertEquals(people, h.viewModel.uiState.value.sharing)

            h.share(MomentSharing.ONLY_ME)
            advanceUntilIdle()
            assertEquals(MomentSharing.ONLY_ME, h.viewModel.uiState.value.sharing)
            // The sheet did the writing.
            assertTrue(h.write.completed.isEmpty())
        }

    @Test
    fun `after a sharing without an answer the row says nobody until the moment is read`() =
        runTest {
            val h = harness()
            h.read.moments = mapOf("m-1" to UiFixtures.momentDetail(id = "m-1", pebble = null, sharing = MomentSharing.ONLY_ME))
            finished(h)
            h.read.failMoment = IOException("offline")
            h.loseShare()
            advanceUntilIdle()
            assertNull(h.viewModel.uiState.value.sharing)

            val public = MomentSharing.of(MomentAudience.PUBLIC)
            h.read.failMoment = null
            h.read.moments = mapOf("m-1" to UiFixtures.momentDetail(id = "m-1", pebble = null, sharing = public))
            h.loseShare()
            advanceUntilIdle()
            assertEquals(public, h.viewModel.uiState.value.sharing)
        }

    @Test
    fun `after a sharing without an answer the flow's own reads name nobody unless it landed`() =
        runTest {
            val h = harness()
            h.read.moments = mapOf("m-1" to UiFixtures.momentDetail(id = "m-1", pebble = null, sharing = MomentSharing.ONLY_ME))
            finished(h)
            h.loseShare()
            advanceUntilIdle()
            assertNull("it may still land", h.viewModel.uiState.value.sharing)
            h.viewModel.onResumed()
            h.viewModel.onResumed()
            advanceUntilIdle()
            assertNull(h.viewModel.uiState.value.sharing)
        }

    @Test
    fun `a read that left before a second sharing never says who sees the moment`() =
        runTest {
            val h = harness()
            h.read.moments = mapOf("m-1" to UiFixtures.momentDetail(id = "m-1", pebble = null, sharing = MomentSharing.ONLY_ME))
            finished(h)
            val first = CompletableDeferred<Unit>()
            h.read.momentGate = first
            h.loseShare()
            runCurrent()

            // Unknown again: only a read that left after counts.
            val second = CompletableDeferred<Unit>()
            h.read.momentGate = second
            h.loseShare()
            runCurrent()
            first.complete(Unit)
            advanceUntilIdle()
            assertNull(h.viewModel.uiState.value.sharing)

            // Then a sharing that lands.
            val public = MomentSharing.of(MomentAudience.PUBLIC)
            val third = CompletableDeferred<Unit>()
            h.read.momentGate = third
            h.share(public)
            runCurrent()
            second.complete(Unit)
            advanceUntilIdle()
            assertEquals(public, h.viewModel.uiState.value.sharing)

            // The read it cut leaves again: the words added meanwhile are still found.
            h.read.moments =
                mapOf("m-1" to UiFixtures.momentDetail(id = "m-1", pebble = null, sharing = public).copy(description = "Cold water"))
            third.complete(Unit)
            advanceUntilIdle()
            assertEquals(public, h.viewModel.uiState.value.sharing)
            assertEquals(true, h.viewModel.uiState.value.hasWords)
        }

    @Test
    fun `the end screen's stone is made before it shows, from the pebble the server made`() =
        runTest {
            val h = harness()
            h.read.glyph = UiFixtures.pebbleGlyph()
            val asked = mutableListOf<Triple<String, String?, Valence?>>()
            h.viewModel.dressStone { result, answers ->
                asked += Triple(result.pebbleId, result.glyph?.id, answers.valence)
                assertNull("the step does not show yet", h.viewModel.uiState.value.completed)
            }
            finished(h)
            val completed = h.viewModel.uiState.value.completed!!
            assertEquals(listOf(Triple(completed.pebbleId, completed.glyph?.id, Valence.LOWLIGHT_MEDIUM)), asked)
        }

    @Test
    fun `a stone that takes its time holds the end screen for 300 ms, no more, and one that fails for nothing`() =
        runTest {
            for (isStuck in listOf(true, false)) {
                val h = harness()
                h.viewModel.start("m-1")
                advanceUntilIdle()
                h.answerEverything()
                var began = -1L
                h.viewModel.dressStone { _, _ ->
                    began = currentTime
                    if (isStuck) awaitCancellation() else error("no stone")
                }
                h.viewModel.complete()
                while (h.viewModel.uiState.value.completed == null && currentTime < 60_000) advanceTimeBy(10)
                assertTrue(h.viewModel.uiState.value.completed != null)
                assertEquals(if (isStuck) 300f else 0f, (currentTime - began).toFloat(), 20f)
            }
        }

    @Test
    fun `editing the collection sends that one id, and null sends an empty set`() =
        runTest {
            val h = harness()
            finished(h)

            h.viewModel.editCollection("c-1")
            advanceUntilIdle()
            h.viewModel.editCollection(null)
            advanceUntilIdle()

            assertEquals(
                listOf(
                    PebbleCompletePayload("m-1", collectionIds = listOf("c-1")),
                    PebbleCompletePayload("m-1", collectionIds = emptyList()),
                ),
                h.write.completed,
            )
            assertNull(h.viewModel.uiState.value.sentence.draft.collectionId)
        }

    @Test
    fun `a successful edit buzzes a selection and a failed one keeps the old value with its line`() =
        runTest {
            val h = harness()
            finished(h)
            val effects = recordEffects(h.viewModel.effects)

            h.viewModel.editCollection("c-2")
            advanceUntilIdle()
            assertTrue(CompleteFlowEffect.Haptic(TapHaptic.SELECTION) in effects.values)

            h.write.failOnComplete = java.io.IOException("offline")
            h.viewModel.editCollection("c-1")
            advanceUntilIdle()
            effects.stop()

            val ui = h.viewModel.uiState.value
            assertEquals("c-2", ui.sentence.draft.collectionId)
            assertEquals(R.string.moment_save_error_generic, ui.editErrorRes)
            assertEquals(false, ui.isEditing)

            // The next edit clears the line.
            h.viewModel.editCollection("c-1")
            advanceUntilIdle()
            assertNull(h.viewModel.uiState.value.editErrorRes)
            assertEquals("c-1", h.viewModel.uiState.value.sentence.draft.collectionId)
        }

    @Test
    fun `an edit that fails like the last is another failure`() =
        runTest {
            val h = harness()
            finished(h)
            repeat(2) {
                h.write.failOnComplete = java.io.IOException("offline")
                h.viewModel.editCollection("c-1")
                advanceUntilIdle()
            }
            assertEquals(2, h.viewModel.uiState.value.failures)
        }

    @Test
    fun `a second edit while one runs is ignored`() =
        runTest {
            val h = harness()
            finished(h)
            val gate = CompletableDeferred<Unit>()
            h.write.gate = gate

            h.viewModel.editCollection("c-1")
            advanceUntilIdle()
            assertTrue(h.viewModel.uiState.value.isEditing)
            h.viewModel.editCollection("c-2")
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(listOf(PebbleCompletePayload("m-1", collectionIds = listOf("c-1"))), h.write.completed)
            assertEquals("c-1", h.viewModel.uiState.value.sentence.draft.collectionId)
        }

    @Test
    fun `an edit before the moment is known writes nothing`() =
        runTest {
            val h = harness()
            h.viewModel.editCollection("c-1")
            advanceUntilIdle()
            assertTrue(h.write.completed.isEmpty())
        }

    @Test
    fun `a voice note is known at the load and at the re-read, so words promise no more karma`() =
        runTest {
            val h = harness()
            val voice = VoiceNote("v-1", "user-1/v-1/voice.m4a", 5_000)
            h.viewModel.start("m-1")
            advanceUntilIdle()
            assertEquals(false, h.viewModel.uiState.value.hasVoice)

            h.read.moments = mapOf("m-1" to UiFixtures.momentDetail(id = "m-1", name = "Swim", pebble = null, voice = voice))
            // The first resume is the entry's own.
            h.viewModel.onResumed()
            h.viewModel.onResumed()
            advanceUntilIdle()
            assertEquals(true, h.viewModel.uiState.value.hasVoice)
        }

    @Test
    fun `resume re-reads whether the moment has words, but not the first time`() =
        runTest {
            val h = harness()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.viewModel.onResumed()
            advanceUntilIdle()
            assertEquals(listOf("m-1"), h.read.loadedMomentIds)
            assertEquals(false, h.viewModel.uiState.value.hasWords)

            h.read.moments =
                mapOf("m-1" to UiFixtures.momentDetail(id = "m-1", name = "Swim", description = "Cold, and lovely", pebble = null))
            h.viewModel.onResumed()
            advanceUntilIdle()

            assertEquals(listOf("m-1", "m-1"), h.read.loadedMomentIds)
            assertEquals(true, h.viewModel.uiState.value.hasWords)
        }

    @Test
    fun `a quiet pebble stays quiet through an edit too`() =
        runTest {
            val h = harness()
            h.write.karma = 5
            finished(h, Valence.LOWLIGHT_LARGE)
            h.viewModel.onCeremonySettled()
            val karmaChecks = h.achievements.fireCheckCount
            val effects = recordEffects(h.viewModel.effects)

            h.viewModel.editCollection("c-1")
            advanceUntilIdle()
            effects.stop()

            assertEquals(0, karmaChecks)
            assertEquals(0, h.achievements.fireCheckCount)
            assertEquals(
                5,
                h.viewModel.uiState.value.completed
                    ?.karmaDelta,
            )
            assertEquals(
                true,
                h.viewModel.uiState.value.sentence.draft.valence
                    ?.quietSuccess,
            )
        }

    // ---- A finished pebble never reopens ----

    private val finishedMoment = UiFixtures.momentDetail(id = "m-1", name = "Swim")

    @Test
    fun `a re-created entry on a moment that already has a pebble dismisses and never writes`() =
        runTest {
            val h = harness()
            h.read.moments = mapOf("m-1" to finishedMoment)
            val effects = recordEffects(h.viewModel.effects)

            h.viewModel.start("m-1")
            advanceUntilIdle()
            assertTrue(CompleteFlowEffect.Dismiss in effects.values)

            h.answerEverything()
            h.viewModel.complete()
            advanceUntilIdle()
            effects.stop()
            assertTrue(h.write.completed.isEmpty())
            assertEquals(SentencePhase.OPEN, h.viewModel.uiState.value.sentence.phase)
        }

    @Test
    fun `a fresh entry on a bare moment does not dismiss`() =
        runTest {
            val h = harness()
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.start("m-1")
            advanceUntilIdle()
            effects.stop()
            assertTrue(CompleteFlowEffect.Dismiss !in effects.values)
        }

    @Test
    fun `after this flow's own completion a moment that now has a pebble does not dismiss`() =
        runTest {
            val h = harness()
            finished(h)
            h.read.moments = mapOf("m-1" to finishedMoment)
            val effects = recordEffects(h.viewModel.effects)

            h.viewModel.start("m-1")
            h.viewModel.onResumed()
            advanceUntilIdle()
            effects.stop()

            assertTrue(CompleteFlowEffect.Dismiss !in effects.values)
            assertTrue(h.viewModel.uiState.value.completed != null)
        }

    @Test
    fun `a completion waits for the moment's load, and a finished moment then writes nothing`() =
        runTest {
            val h = harness()
            h.read.moments = mapOf("m-1" to finishedMoment)
            val gate = CompletableDeferred<Unit>()
            h.read.momentGate = gate
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.start("m-1")
            h.answerEverything()

            h.viewModel.complete()
            advanceUntilIdle()
            assertTrue(h.write.completed.isEmpty())

            gate.complete(Unit)
            advanceUntilIdle()
            effects.stop()
            assertTrue(h.write.completed.isEmpty())
            assertTrue(CompleteFlowEffect.Dismiss in effects.values)
        }

    @Test
    fun `a bare moment's completion waits for the load, then goes out`() =
        runTest {
            val h = harness()
            val gate = CompletableDeferred<Unit>()
            h.read.momentGate = gate
            h.viewModel.start("m-1")
            h.answerEverything()

            h.viewModel.complete()
            advanceUntilIdle()
            assertTrue(h.write.completed.isEmpty())

            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(1, h.write.completed.size)
        }

    // ---- The first completion carries the proposed card model ----

    private val photoMoment =
        UiFixtures.momentDetail(
            id = "m-1",
            name = "Swim",
            pebble = null,
            snaps = listOf(MomentSnap(id = "s-1", storagePath = "user-1/s-1", sortOrder = 0)),
        )

    /** The moment as the server holds it once a pebble with this card exists. */
    private fun storedWithSkin(skin: String?) = UiFixtures.momentDetail(id = "m-1", pebble = ownPebble.copy(skin = skin))

    /** What [Harness.answerEverything] makes. */
    private val ownPebble =
        UiFixtures
            .momentPebble(valence = Valence.LOWLIGHT_MEDIUM, domains = listOf(DomainRef("d-1", "family", "Family")))
            .copy(emotion = EmotionRef("e-1", "joy", "Joy"))

    @Test
    fun `a completion sends the proposal with the pebble's domains`() =
        runTest {
            val h = harness()
            h.read.moments = mapOf("m-1" to photoMoment)
            h.refs.domains = listOf(Domain("d-1", "family", "Family", "Family"))
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.viewModel.complete()
            advanceUntilIdle()
            assertEquals("old-print", h.sentSkin)
        }

    @Test
    fun `a failed moment read sends no skin, and the flow still succeeds`() =
        runTest {
            val h = harness()
            h.read.moments = emptyMap()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.viewModel.complete()
            advanceUntilIdle()
            assertNull(h.sentSkin)
            assertTrue(h.viewModel.uiState.value.completed != null)
        }

    @Test
    fun `a retried read after a failed start still proposes`() =
        runTest {
            val h = harness()
            h.read.failNext = java.io.IOException("offline")
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.viewModel.complete()
            advanceUntilIdle()
            assertEquals("tag", h.sentSkin)
            // The start read (failed), the one before the write, the one after it.
            assertEquals(listOf("m-1", "m-1", "m-1"), h.read.loadedMomentIds)
        }

    @Test
    fun `a retry after a failed write reads again and never overwrites a stored card`() =
        runTest {
            val h = harness()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            // The answer to the first write is lost; the server did store the pebble, with a card of its own.
            h.write.failOnComplete = java.io.IOException("offline")
            h.viewModel.complete()
            advanceUntilIdle()
            assertTrue(h.write.completed.isEmpty())
            // The start read, then the one before the write that failed.
            assertEquals(listOf("m-1", "m-1"), h.read.loadedMomentIds)

            h.read.moments = mapOf("m-1" to storedWithSkin("instant"))
            h.viewModel.complete()
            advanceUntilIdle()

            // Plus the retry's own read before its write, and the read after it.
            assertEquals(listOf("m-1", "m-1", "m-1", "m-1"), h.read.loadedMomentIds)
            assertNull(h.sentSkin)
            assertTrue(h.viewModel.uiState.value.completed != null)
        }

    @Test
    fun `a retry that finds its own pebble without a card still proposes one`() =
        runTest {
            val h = harness()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.write.failOnComplete = java.io.IOException("offline")
            h.viewModel.complete()
            advanceUntilIdle()

            h.read.moments = mapOf("m-1" to storedWithSkin(null))
            h.viewModel.complete()
            advanceUntilIdle()
            assertEquals("tag", h.sentSkin)
        }

    @Test
    fun `a retry whose read fails sends no skin`() =
        runTest {
            val h = harness()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.write.failOnComplete = java.io.IOException("offline")
            h.viewModel.complete()
            advanceUntilIdle()

            h.read.moments = emptyMap()
            h.viewModel.complete()
            advanceUntilIdle()
            assertNull(h.sentSkin)
        }

    @Test
    fun `a pebble found by the pre-write read, before any write of ours, is never overwritten`() =
        runTest {
            val h = harness()
            // The start read fails, so only the pre-write read sees the pebble someone else made.
            h.read.failNext = java.io.IOException("offline")
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.read.moments = mapOf("m-1" to finishedMoment)
            h.answerEverything()
            h.viewModel.complete()
            advanceUntilIdle()
            effects.stop()

            assertTrue(h.write.completed.isEmpty())
            assertTrue(CompleteFlowEffect.Dismiss in effects.values)
            assertEquals(SentencePhase.OPEN, h.viewModel.uiState.value.sentence.phase)
            assertEquals(SentenceQuestion.DOMAIN, h.viewModel.uiState.value.sentence.question)
        }

    @Test
    fun `a pebble made elsewhere after the start read is never overwritten`() =
        runTest {
            val h = harness()
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.start("m-1")
            advanceUntilIdle()
            // Another device completes the moment, with a card of its own, after this flow opened.
            h.read.moments = mapOf("m-1" to storedWithSkin("instant"))
            h.answerEverything()
            h.viewModel.complete()
            advanceUntilIdle()
            effects.stop()

            assertTrue(h.write.completed.isEmpty())
            assertTrue(CompleteFlowEffect.Dismiss in effects.values)
            assertEquals(SentencePhase.OPEN, h.viewModel.uiState.value.sentence.phase)
        }

    @Test
    fun `a normal completion reads before the write, not only at the start`() =
        runTest {
            val h = harness()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.viewModel.complete()
            advanceUntilIdle()
            // The start read, the one before the write, the one after it.
            assertEquals(listOf("m-1", "m-1", "m-1"), h.read.loadedMomentIds)
            assertEquals("tag", h.sentSkin)
        }

    @Test
    fun `a pre-write read that fails falls back to the start read`() =
        runTest {
            val h = harness()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.read.failNext = java.io.IOException("offline")
            h.viewModel.complete()
            advanceUntilIdle()
            assertEquals("tag", h.sentSkin)
        }

    @Test
    fun `a pre-write read that hangs gives up after three seconds and falls back to the start read`() =
        runTest {
            val h = harness()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.read.momentGate = CompletableDeferred()
            h.viewModel.complete()
            advanceTimeBy(2_900)
            assertTrue(h.write.completed.isEmpty())
            advanceUntilIdle()
            assertEquals("tag", h.sentSkin)
            assertTrue(h.viewModel.uiState.value.completed != null)
        }

    @Test
    fun `after a refusal that stored nothing, a pebble found by the next read is someone else's`() =
        runTest {
            val h = harness()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.write.failOnComplete = postgrestException("collection_not_owned", sqlState = "42501", status = HttpStatusCode.Forbidden)
            h.viewModel.complete()
            advanceUntilIdle()

            val effects = recordEffects(h.viewModel.effects)
            h.read.moments = mapOf("m-1" to storedWithSkin("instant"))
            h.viewModel.complete()
            advanceUntilIdle()
            effects.stop()
            assertTrue(h.write.completed.isEmpty())
            assertTrue(CompleteFlowEffect.Dismiss in effects.values)
        }

    @Test
    fun `after a lost answer, a pebble found by the next read is this flow's own`() =
        runTest {
            val h = harness()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.write.failOnComplete = java.io.IOException("offline")
            h.viewModel.complete()
            advanceUntilIdle()

            h.read.moments = mapOf("m-1" to storedWithSkin(null))
            h.viewModel.complete()
            advanceUntilIdle()
            assertEquals(1, h.write.completed.size)
        }

    @Test
    fun `a refusal after a lost answer keeps the pebble of this flow its own`() =
        runTest {
            val h = harness()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            // The first write may have been stored, its answer lost.
            h.write.failOnComplete = java.io.IOException("offline")
            h.viewModel.complete()
            advanceUntilIdle()
            // The second is refused: it says nothing about the first.
            h.write.failOnComplete = postgrestException("collection_not_owned", sqlState = "42501", status = HttpStatusCode.Forbidden)
            h.viewModel.complete()
            advanceUntilIdle()

            val effects = recordEffects(h.viewModel.effects)
            h.write.failOnComplete = null
            h.read.moments = mapOf("m-1" to storedWithSkin(null))
            h.viewModel.complete()
            advanceUntilIdle()
            effects.stop()
            assertEquals(1, h.write.completed.size)
            assertTrue(CompleteFlowEffect.Dismiss !in effects.values)
        }

    @Test
    fun `a photo whose domains are not in the loaded list sends no skin`() =
        runTest {
            val h = harness()
            h.read.moments = mapOf("m-1" to photoMoment)
            // Reference data never loaded: d-1 is picked but unknown, so "family" cannot be told.
            h.refs.domains = emptyList()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.viewModel.complete()
            advanceUntilIdle()
            assertNull(h.sentSkin)
            assertTrue(h.viewModel.uiState.value.completed != null)
        }

    @Test
    fun `a moment without a photo still proposes when its domains are unknown`() =
        runTest {
            val h = harness()
            h.refs.domains = emptyList()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.viewModel.complete()
            advanceUntilIdle()
            assertEquals("tag", h.sentSkin)
        }

    @Test
    fun `a failed load does not block making a pebble`() =
        runTest {
            val h = harness()
            h.read.failNext = java.io.IOException("offline")
            h.viewModel.start("m-1")
            h.answerEverything()

            h.viewModel.complete()
            advanceUntilIdle()

            assertEquals(1, h.write.completed.size)
            assertTrue(h.viewModel.uiState.value.completed != null)
        }

    // --- "Sa carte" -------------------------------------------------------------------------------------

    /** Opens the flow on `m-1`, answers everything and completes: the end screen is up when this returns. */
    private fun TestScope.finish(
        h: Harness,
        valence: Valence = Valence.LOWLIGHT_MEDIUM,
        settle: TestScope.() -> Unit = { advanceUntilIdle() },
    ) {
        h.viewModel.start("m-1")
        settle()
        h.answerEverything(valence)
        h.viewModel.complete()
        settle()
    }

    /**
     * A held probe is cut off after four virtual seconds, and `advanceUntilIdle()` jumps the clock: tests that hold
     * one step the clock by hand instead.
     */
    private fun TestScope.step() = advanceTimeBy(100)

    @Test
    fun `a completion opens the card on the saved proposal`() =
        runTest {
            val h = harness()
            finish(h)
            val card = h.viewModel.uiState.value.card!!
            assertEquals("tag", card.drawn)
            assertEquals("tag", card.selection)
            assertEquals(listOf("tag", "classic"), card.options)
            assertEquals(SuccessPhase.RICHER, h.viewModel.uiState.value.successPhase)
        }

    @Test
    fun `the card opens from the read after the write`() =
        runTest {
            val h = harness()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.write.gate = CompletableDeferred()
            h.viewModel.complete()
            advanceUntilIdle()
            // The server now holds the pebble; the read after the write finds it.
            val stored = storedWithSkin("tag")
            h.read.moments = mapOf("m-1" to stored)
            h.write.gate?.complete(Unit)
            advanceUntilIdle()

            assertEquals(listOf("m-1", "m-1", "m-1"), h.read.loadedMomentIds)
            assertEquals(
                MomentObjectSnapshot.from(stored, null),
                h.viewModel.uiState.value.card!!
                    .snapshot,
            )
        }

    @Test
    fun `a failed moment read sends no skin, and the card still reads after the write`() =
        runTest {
            val h = harness()
            h.read.failNext = java.io.IOException("offline")
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything(Valence.HIGHLIGHT_LARGE)
            h.read.failNext = java.io.IOException("offline")
            h.viewModel.complete()
            advanceUntilIdle()

            assertNull(
                h.write.completed
                    .single()
                    .skin,
            )
            val card = h.viewModel.uiState.value.card!!
            // Nothing was stored: the picker opens on what the Path draws for the moment.
            assertEquals(MomentObjects.resolve(null, card.snapshot).slug, card.drawn)
        }

    @Test
    fun `the card is sealed with the flow's own pebble when the read after the write fails`() =
        runTest {
            val h = harness()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything(Valence.HIGHLIGHT_LARGE)
            h.write.gate = CompletableDeferred()
            h.viewModel.complete()
            advanceUntilIdle()
            h.read.moments = emptyMap()
            h.write.gate?.complete(Unit)
            advanceUntilIdle()

            val snapshot =
                h.viewModel.uiState.value.card!!
                    .snapshot
            assertTrue(snapshot.hasPebble)
            assertEquals("pebble-new", snapshot.pebbleId)
            assertEquals(Valence.HIGHLIGHT_LARGE.intensity, snapshot.intensity)
            assertEquals(Valence.HIGHLIGHT_LARGE.positiveness, snapshot.positiveness)
            // The pre-write read stands in as the source, not the older start read: it is the same bare moment here.
            assertEquals("Swim", snapshot.name)
        }

    @Test
    fun `a slow read after the write holds the end screen for three seconds, not longer`() =
        runTest {
            val h = harness()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.write.gate = CompletableDeferred()
            h.viewModel.complete()
            advanceUntilIdle()
            h.read.momentGate = CompletableDeferred()
            h.write.gate?.complete(Unit)
            advanceTimeBy(2_900)
            assertNull(h.viewModel.uiState.value.completed)
            // Just past the cap, the end screen is up: the cap is three seconds, not more.
            advanceTimeBy(200)
            runCurrent()
            assertTrue(h.viewModel.uiState.value.completed != null)
            assertTrue(
                h.viewModel.uiState.value.card!!
                    .snapshot.hasPebble,
            )
        }

    @Test
    fun `with no read at all there is no card, and Done lands`() =
        runTest {
            val h = harness()
            h.read.moments = emptyMap()
            val effects = recordEffects(h.viewModel.effects)
            finish(h)
            assertNull(h.viewModel.uiState.value.card)
            assertTrue(h.viewModel.uiState.value.completed != null)
            h.viewModel.onDone()
            advanceUntilIdle()
            effects.stop()
            assertTrue(CompleteFlowEffect.Finished in effects.values)
            assertEquals(SuccessPhase.RICHER, h.viewModel.uiState.value.successPhase)
        }

    @Test
    fun `Done opens the card, and Looks good unchanged writes nothing and lands`() =
        runTest {
            val h = harness()
            val effects = recordEffects(h.viewModel.effects)
            finish(h)
            h.viewModel.onDone()
            advanceUntilIdle()
            assertEquals(SuccessPhase.CARD, h.viewModel.uiState.value.successPhase)
            assertTrue(CompleteFlowEffect.Finished !in effects.values)

            h.viewModel.confirmCard()
            advanceUntilIdle()
            effects.stop()
            assertEquals(1, h.write.completed.size)
            assertEquals(1, effects.values.count { it == CompleteFlowEffect.Finished })
        }

    @Test
    fun `a changed card is one call with moment_id and skin, then lands`() =
        runTest {
            val h = harness()
            val effects = recordEffects(h.viewModel.effects)
            finish(h)
            h.viewModel.onCeremonySettled()
            val checks = h.achievements.fireCheckCount
            val karmaReads = h.write.karmaReads.size
            h.viewModel.onDone()
            h.viewModel.selectCard("classic")
            h.viewModel.confirmCard()
            advanceUntilIdle()
            effects.stop()

            assertEquals(PebbleCompletePayload.skinOnly("m-1", "classic"), h.write.completed.last())
            assertEquals(2, h.write.completed.size)
            assertEquals(1, effects.values.count { it == CompleteFlowEffect.Finished })
            assertEquals(checks, h.achievements.fireCheckCount)
            assertEquals(karmaReads, h.write.karmaReads.size)
            assertEquals(
                "classic",
                h.viewModel.uiState.value.card!!
                    .drawn,
            )
        }

    @Test
    fun `a failed card save keeps the card and retries`() =
        runTest {
            val h = harness()
            val effects = recordEffects(h.viewModel.effects)
            finish(h)
            h.viewModel.onDone()
            h.write.failOnComplete = java.io.IOException("offline")
            h.viewModel.selectCard("classic")
            h.viewModel.confirmCard()
            advanceUntilIdle()
            val failed = h.viewModel.uiState.value.card!!
            assertEquals(CardChoicePhase.FAILED, failed.phase)
            assertEquals("classic", failed.selection)
            assertTrue(CompleteFlowEffect.Finished !in effects.values)

            h.viewModel.confirmCard()
            advanceUntilIdle()
            effects.stop()
            assertEquals(1, effects.values.count { it == CompleteFlowEffect.Finished })
            assertEquals(PebbleCompletePayload.skinOnly("m-1", "classic"), h.write.completed.last())
        }

    @Test
    fun `Looks good twice writes once`() =
        runTest {
            val h = harness()
            val effects = recordEffects(h.viewModel.effects)
            finish(h)
            h.viewModel.onDone()
            h.write.gate = CompletableDeferred()
            h.viewModel.selectCard("classic")
            h.viewModel.confirmCard()
            h.viewModel.confirmCard()
            advanceUntilIdle()
            h.write.gate?.complete(Unit)
            advanceUntilIdle()
            // A tap after the flow has landed is nothing either.
            h.viewModel.confirmCard()
            advanceUntilIdle()
            effects.stop()

            assertEquals(1, h.write.completed.count { it.skin == "classic" && it.emotionIds == null })
            assertEquals(1, effects.values.count { it == CompleteFlowEffect.Finished })
        }

    @Test
    fun `Looks good twice on an unchanged card lands once`() =
        runTest {
            val h = harness()
            val effects = recordEffects(h.viewModel.effects)
            finish(h)
            h.viewModel.onDone()
            h.viewModel.confirmCard()
            h.viewModel.confirmCard()
            advanceUntilIdle()
            effects.stop()
            assertEquals(1, effects.values.count { it == CompleteFlowEffect.Finished })
        }

    @Test
    fun `back and close wait for the card's save`() =
        runTest {
            val h = harness()
            val effects = recordEffects(h.viewModel.effects)
            finish(h)
            h.viewModel.onDone()
            h.write.gate = CompletableDeferred()
            h.viewModel.selectCard("classic")
            h.viewModel.confirmCard()
            advanceUntilIdle()
            val before = effects.values.size
            h.viewModel.onSystemBack()
            h.viewModel.onClose()
            advanceUntilIdle()
            assertEquals(before, effects.values.size)

            h.write.gate?.complete(Unit)
            advanceUntilIdle()
            effects.stop()
            assertTrue(CompleteFlowEffect.Finished in effects.values)
            assertTrue(CompleteFlowEffect.Dismiss !in effects.values)
            assertTrue(CompleteFlowEffect.Closed !in effects.values)
        }

    @Test
    fun `close on the card with no save in flight closes the finished flow, and never lands`() =
        runTest {
            val h = harness()
            val effects = recordEffects(h.viewModel.effects)
            finish(h)
            h.viewModel.onDone()
            h.viewModel.onClose()
            advanceUntilIdle()
            effects.stop()
            assertTrue(CompleteFlowEffect.Closed in effects.values)
            assertTrue(CompleteFlowEffect.Finished !in effects.values)
        }

    @Test
    fun `once the flow has landed, close and back are nothing`() =
        runTest {
            val h = harness()
            val effects = recordEffects(h.viewModel.effects)
            finish(h)
            h.viewModel.onDone()
            h.viewModel.confirmCard()
            advanceUntilIdle()
            h.viewModel.onClose()
            h.viewModel.onSystemBack()
            h.viewModel.onDone()
            advanceUntilIdle()
            effects.stop()
            assertTrue(CompleteFlowEffect.Dismiss !in effects.values)
            assertEquals(1, effects.values.count { it == CompleteFlowEffect.Finished })
            assertTrue(CompleteFlowEffect.Closed !in effects.values)
        }

    @Test
    fun `back on the end screen leaves without landing`() =
        runTest {
            val h = harness()
            val effects = recordEffects(h.viewModel.effects)
            finish(h)
            h.viewModel.onSystemBack()
            advanceUntilIdle()
            effects.stop()
            assertTrue(CompleteFlowEffect.Closed in effects.values)
            assertTrue(CompleteFlowEffect.Finished !in effects.values)
        }

    @Test
    fun `words added on the end screen reach the card`() =
        runTest {
            val h = harness()
            finish(h)
            val card = h.viewModel.uiState.value.card!!
            assertEquals("tag", card.selection)
            assertTrue("telegram" !in card.options)

            h.read.moments =
                mapOf("m-1" to UiFixtures.momentDetail(id = "m-1", name = "Swim", description = "Rain on the window.", pebble = null))
            h.viewModel.onResumed()
            h.viewModel.onResumed()
            advanceUntilIdle()

            val after = h.viewModel.uiState.value.card!!
            assertTrue("telegram" in after.options)
            assertEquals("tag", after.selection)
            assertTrue(after.snapshot.hasPebble)
        }

    @Test
    fun `the probed ratio reaches the card without moving the selection`() =
        runTest {
            val h = harness()
            h.read.moments = mapOf("m-1" to photoMoment)
            h.refs.domains = listOf(Domain("d-1", "family", "Family", "Family"))
            h.bounds = { 600 to 400 }
            h.boundsGate = CompletableDeferred()
            finish(h, settle = { step() })
            val before = h.viewModel.uiState.value.card!!
            assertNull(before.snapshot.photoRatio)

            h.boundsGate?.complete(Unit)
            step()
            val after = h.viewModel.uiState.value.card!!
            assertEquals(1.5f, after.snapshot.photoRatio)
            assertEquals(before.selection, after.selection)
            assertEquals(before.drawn, after.drawn)
        }

    @Test
    fun `a photo replaced while the first probe is held keeps the new photo's shape`() =
        runTest {
            val h = harness()
            h.read.moments = mapOf("m-1" to photoMoment)
            h.refs.domains = listOf(Domain("d-1", "family", "Family", "Family"))
            h.bounds = { url -> if (url == "user-1/s-1") 600 to 400 else 300 to 600 }
            h.boundsGate = CompletableDeferred()
            finish(h, settle = { step() })

            h.read.moments =
                mapOf(
                    "m-1" to
                        UiFixtures.momentDetail(
                            id = "m-1",
                            name = "Swim",
                            pebble = null,
                            snaps = listOf(MomentSnap(id = "s-2", storagePath = "user-1/s-2", sortOrder = 0)),
                        ),
                )
            h.viewModel.onResumed()
            h.viewModel.onResumed()
            step()
            h.boundsGate?.complete(Unit)
            step()

            val snapshot =
                h.viewModel.uiState.value.card!!
                    .snapshot
            assertEquals("user-1/s-2", snapshot.photoPath)
            assertEquals(0.5f, snapshot.photoRatio)
        }

    // --- the card opens on what the server holds ----------------------------------------------------------

    /** Completes the flow with the write parked, so a test can change what the server holds before the read after it. */
    private fun TestScope.completeWithServerChange(
        h: Harness,
        serverHolds: MomentDetail,
        valence: Valence = Valence.LOWLIGHT_MEDIUM,
    ) {
        h.viewModel.start("m-1")
        advanceUntilIdle()
        h.answerEverything(valence)
        h.write.gate = CompletableDeferred()
        h.viewModel.complete()
        advanceUntilIdle()
        h.read.moments = mapOf("m-1" to serverHolds)
        h.write.gate?.complete(Unit)
        advanceUntilIdle()
    }

    @Test
    fun `a card changed elsewhere between the write and the read after it is the one the picker opens on`() =
        runTest {
            val h = harness()
            completeWithServerChange(h, storedWithSkin("classic"))
            val card = h.viewModel.uiState.value.card!!
            assertEquals(
                "tag",
                h.write.completed
                    .single()
                    .skin,
            )
            assertEquals("classic", card.drawn)
            assertEquals("classic", card.selection)
        }

    @Test
    fun `a photo with a family domain opens on the old print the server holds`() =
        runTest {
            val h = harness()
            h.read.moments = mapOf("m-1" to photoMoment)
            h.refs.domains = listOf(Domain("d-1", "family", "Family", "Family"))
            val held =
                UiFixtures.momentDetail(
                    id = "m-1",
                    name = "Swim",
                    snaps = photoMoment.snaps,
                    pebble = UiFixtures.momentPebble().copy(skin = MomentObjects.OLD_PRINT.slug),
                )
            completeWithServerChange(h, held)
            assertEquals(
                MomentObjects.OLD_PRINT.slug,
                h.write.completed
                    .single()
                    .skin,
            )
            assertEquals(
                MomentObjects.OLD_PRINT.slug,
                h.viewModel.uiState.value.card!!
                    .drawn,
            )
        }

    @Test
    fun `a retry that finds its own pebble stored with another card opens on that card`() =
        runTest {
            val h = harness()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.write.failOnComplete = java.io.IOException("offline")
            h.viewModel.complete()
            advanceUntilIdle()
            h.read.moments = mapOf("m-1" to storedWithSkin("classic"))
            h.viewModel.complete()
            advanceUntilIdle()
            assertEquals(
                "classic",
                h.viewModel.uiState.value.card!!
                    .drawn,
            )
            assertEquals(
                "classic",
                h.viewModel.uiState.value.card!!
                    .selection,
            )
        }

    @Test
    fun `a card opened after a lost answer and a retry with no proposal does not know what is stored`() =
        runTest {
            val h = harness()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            // The first write may have stored its proposal, its answer lost.
            h.write.failOnComplete = java.io.IOException("offline")
            h.viewModel.complete()
            advanceUntilIdle()
            // The retry reads nothing before its write (so proposes nothing), and the read after it finds no pebble.
            h.read.failNext = java.io.IOException("offline")
            h.viewModel.complete()
            advanceUntilIdle()

            val card = h.viewModel.uiState.value.card!!
            assertTrue(card.storedUnknown)
            assertTrue(card.needsSave)
            h.viewModel.confirmCard()
            advanceUntilIdle()
            assertEquals(
                PebbleCompletePayload.skinOnly("m-1", card.selection),
                h.write.completed.last(),
            )
        }

    @Test
    fun `a card after a first attempt that stored nothing knows what is stored`() =
        runTest {
            val h = harness()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.write.failOnComplete = postgrestException("collection_not_owned", sqlState = "42501", status = HttpStatusCode.Forbidden)
            h.viewModel.complete()
            advanceUntilIdle()
            h.read.failNext = java.io.IOException("offline")
            h.viewModel.complete()
            advanceUntilIdle()

            assertFalse(
                h.viewModel.uiState.value.card!!
                    .storedUnknown,
            )
        }

    private val wordsStoredAs: (String) -> MomentDetail = { skin ->
        UiFixtures.momentDetail(
            id = "m-1",
            name = "Swim",
            description = "Rain on the window.",
            pebble = UiFixtures.momentPebble().copy(skin = skin),
        )
    }

    @Test
    fun `a resume whose re-read holds another card moves an untouched selection`() =
        runTest {
            val h = harness()
            finish(h)
            assertEquals(
                "tag",
                h.viewModel.uiState.value.card!!
                    .selection,
            )
            h.read.moments = mapOf("m-1" to wordsStoredAs("telegram"))
            h.viewModel.onResumed()
            h.viewModel.onResumed()
            advanceUntilIdle()
            val card = h.viewModel.uiState.value.card!!
            assertEquals("telegram", card.drawn)
            assertEquals("telegram", card.selection)
        }

    @Test
    fun `a resume whose re-read holds another card leaves a selection the person touched`() =
        runTest {
            val h = harness()
            finish(h)
            h.viewModel.selectCard("classic")
            h.read.moments = mapOf("m-1" to wordsStoredAs("telegram"))
            h.viewModel.onResumed()
            h.viewModel.onResumed()
            advanceUntilIdle()
            val card = h.viewModel.uiState.value.card!!
            assertEquals("telegram", card.drawn)
            assertEquals("classic", card.selection)
        }

    // --- sources and overlay ---------------------------------------------------------------------------------

    @Test
    fun `the card falls back to the read before the write, not the older start read`() =
        runTest {
            val h = harness()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.read.moments = mapOf("m-1" to UiFixtures.momentDetail(id = "m-1", name = "Dive", pebble = null))
            h.write.gate = CompletableDeferred()
            h.viewModel.complete()
            advanceUntilIdle()
            h.read.moments = emptyMap()
            h.write.gate?.complete(Unit)
            advanceUntilIdle()
            assertEquals(
                "Dive",
                h.viewModel.uiState.value.card!!
                    .snapshot.name,
            )
        }

    @Test
    fun `the sealed card carries the flow's own glyph and souls`() =
        runTest {
            val h = harness()
            h.read.glyph = UiFixtures.pebbleGlyph()
            h.refs.souls = listOf(UiFixtures.soul(id = "s-1", name = "Ana"), UiFixtures.soul(id = "s-2", name = "Bo"))
            h.snapshots.save("m-1", "user-1", CompleteSnapshot(soulIds = listOf("s-2", "s-1")))
            h.viewModel.start("m-1")
            advanceUntilIdle()
            // The older draft's people are the moment's by now.
            h.read.moments =
                mapOf(
                    "m-1" to
                        UiFixtures.momentDetail(
                            id = "m-1",
                            pebble = null,
                            souls = listOf(SoulRef("s-2", "Bo"), SoulRef("s-1", "Ana")),
                        ),
                )
            h.answerEverything()
            h.write.gate = CompletableDeferred()
            h.viewModel.complete()
            advanceUntilIdle()
            h.read.moments = emptyMap()
            h.write.gate?.complete(Unit)
            advanceUntilIdle()
            val snapshot =
                h.viewModel.uiState.value.card!!
                    .snapshot
            assertEquals(UiFixtures.pebbleGlyph(), snapshot.glyph)
            assertEquals(listOf(ObjectSoul("s-2", "Bo"), ObjectSoul("s-1", "Ana")), snapshot.souls)
        }

    // --- leaving -------------------------------------------------------------------------------------------------

    @Test
    fun `Done twice with no card lands once`() =
        runTest {
            val h = harness()
            h.read.moments = emptyMap()
            val effects = recordEffects(h.viewModel.effects)
            finish(h)
            h.viewModel.onDone()
            h.viewModel.onDone()
            advanceUntilIdle()
            effects.stop()
            assertEquals(1, effects.values.count { it == CompleteFlowEffect.Finished })
        }

    @Test
    fun `close on a question step twice closes once`() =
        runTest {
            val h = harness()
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.viewModel.onClose()
            h.viewModel.onClose()
            h.viewModel.onSystemBack()
            advanceUntilIdle()
            effects.stop()
            assertEquals(1, effects.values.count { it == CompleteFlowEffect.Dismiss })
        }

    @Test
    fun `a flow reopened after it left can leave again`() =
        runTest {
            val h = harness()
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.viewModel.onResumed()
            h.viewModel.onClose()
            h.viewModel.onClose()
            advanceUntilIdle()
            assertEquals(1, effects.values.count { it == CompleteFlowEffect.Dismiss })
            // The entry's key is the same, so reopening it while it slides away is this ViewModel resuming again.
            h.viewModel.onResumed()
            h.viewModel.onClose()
            advanceUntilIdle()
            effects.stop()
            assertEquals(2, effects.values.count { it == CompleteFlowEffect.Dismiss })
        }

    @Test
    fun `a pebble found elsewhere dismisses once, whatever follows`() =
        runTest {
            val h = harness()
            h.read.moments = mapOf("m-1" to storedWithSkin("instant"))
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.viewModel.onClose()
            advanceUntilIdle()
            effects.stop()
            assertEquals(1, effects.values.count { it == CompleteFlowEffect.Dismiss })
        }

    @Test
    fun `a card save still lands when the view model is cleared mid-save`() =
        runTest {
            val h = harness()
            finish(h)
            h.viewModel.onDone()
            h.write.gate = CompletableDeferred()
            h.viewModel.selectCard("classic")
            h.viewModel.confirmCard()
            advanceUntilIdle()
            // The entry is cleared while the call is in flight: the write is not cancelled with it.
            h.viewModel.viewModelScope.cancel()
            h.write.gate?.complete(Unit)
            advanceUntilIdle()
            assertEquals(PebbleCompletePayload.skinOnly("m-1", "classic"), h.write.completed.last())
        }

    // --- the sentence (F17 to F23) ---------------------------------------------------------------------------------

    @Test
    fun seeMyPebbleSendsOneCompleteWithEmotionIds() =
        runTest {
            val h = harness()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.viewModel.machine().openAt(SentenceQuestion.EMOTION)
            h.viewModel.machine().toggleEmotion("e-2")
            h.viewModel.complete()
            advanceUntilIdle()

            val sent = h.write.completed.single()
            assertEquals(listOf("e-1", "e-2"), sent.emotionIds)
            assertNull("nobody chose a collection, so nothing may erase one", sent.collectionIds)
        }

    @Test
    fun twoTapsSendOne() =
        runTest {
            val h = harness()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.write.gate = CompletableDeferred()
            h.viewModel.complete()
            h.viewModel.complete()
            advanceUntilIdle()
            h.viewModel.complete()
            h.viewModel.onSystemBack()
            h.viewModel.onClose()
            assertEquals(SentencePhase.SENDING, h.viewModel.uiState.value.sentence.phase)
            h.write.gate?.complete(Unit)
            advanceUntilIdle()
            assertEquals(1, h.write.completed.size)
        }

    @Test
    fun aFailureKeepsTheSentenceWithRetry() =
        runTest {
            val h = harness()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            advanceUntilIdle()
            val sentence = h.viewModel.uiState.value.sentence
            h.write.failOnComplete = IOException("offline")
            h.viewModel.complete()
            advanceUntilIdle()
            assertEquals("whole, on its last question", sentence, h.viewModel.uiState.value.sentence)
            assertEquals(R.string.complete_partial_failure, h.viewModel.uiState.value.errorRes)
            assertEquals(CompleteSnapshot.from(sentence.draft), h.snapshots.stored["m-1"]?.second)

            h.write.gate = CompletableDeferred()
            h.viewModel.complete()
            runCurrent()
            assertEquals("the reason stays while it is tried again", R.string.complete_partial_failure, h.viewModel.uiState.value.errorRes)
            h.write.gate?.complete(Unit)
            advanceUntilIdle()
            assertEquals(
                "pebble-new",
                h.viewModel.uiState.value.completed
                    ?.pebbleId,
            )
            assertNull(h.viewModel.uiState.value.errorRes)
        }

    /** Review Focus 5: our own first try got no answer, and another device made the pebble meanwhile. */
    @Test
    fun aPebbleMadeElsewhereIsNotOverwritten() =
        runTest {
            val others =
                listOf(
                    ownPebble.copy(intensity = 3),
                    ownPebble.copy(positiveness = 1),
                    ownPebble.copy(emotion = EmotionRef("e-7", "calm", "Calm")),
                    ownPebble.copy(secondaryEmotion = EmotionRef("e-7", "calm", "Calm")),
                    ownPebble.copy(domains = listOf(DomainRef("d-7", "work", "Work"))),
                )
            for (other in others) {
                val h = harness()
                val effects = recordEffects(h.viewModel.effects)
                h.viewModel.start("m-1")
                advanceUntilIdle()
                h.answerEverything()
                h.write.failOnComplete = IOException("the answer was lost")
                h.viewModel.complete()
                advanceUntilIdle()
                h.read.moments = mapOf("m-1" to UiFixtures.momentDetail(id = "m-1", pebble = other))
                h.viewModel.complete()
                advanceUntilIdle()
                effects.stop()
                assertTrue("$other", h.write.completed.isEmpty())
                assertTrue("$other", CompleteFlowEffect.Dismiss in effects.values)
            }
        }

    /** The first try landed and its answer was lost; the answers then changed. Either try may be the one the server holds. */
    @Test
    fun `a pebble any unanswered try made is this flow's own`() =
        runTest {
            val h = harness()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.write.failOnComplete = IOException("the answer was lost")
            h.viewModel.complete()
            advanceUntilIdle()
            h.viewModel.machine().toggleDomain("d-2")
            h.write.failOnComplete = IOException("the answer was lost")
            h.viewModel.complete()
            advanceUntilIdle()
            h.read.moments = mapOf("m-1" to storedWithSkin(null))
            h.viewModel.complete()
            advanceUntilIdle()
            assertEquals(
                listOf("d-1", "d-2"),
                h.write.completed
                    .single()
                    .domainIds,
            )
        }

    @Test
    fun negativeAndMyMonthStillTakesTheQuietBranch() =
        runTest {
            val h = harness()
            h.write.karma = 5
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything(Valence.LOWLIGHT_LARGE)
            advanceUntilIdle()
            assertEquals(
                true,
                h.viewModel.uiState.value.sentence.draft.valence
                    ?.quietSuccess,
            )
            h.viewModel.complete()
            advanceUntilIdle()
            h.viewModel.onCeremonySettled()
            assertEquals(0, h.achievements.fireCheckCount)
        }

    @Test
    fun theCardIsDrawnWithTheMomentsPeopleAndBothEmotions() =
        runTest {
            val h = harness()
            h.momentWith(lea)
            h.draftWith("s-tom")
            h.viewModel.start("m-1")
            advanceUntilIdle()
            assertEquals(listOf("m-1" to listOf("s-lea", "s-tom")), h.write.people)
            h.momentWith(lea, SoulRef("s-tom", "Tom"))
            h.palettes.load()
            h.viewModel.machine().run {
                pickDuration(2)
                pickPolarity(1)
                toggleEmotion("emotion-fear")
                // Off: the draft had it.
                toggleEmotion("e-1")
                toggleEmotion("emotion-joy")
                validate()
                toggleDomain("d-1")
            }
            h.write.gate = CompletableDeferred()
            h.viewModel.complete()
            advanceUntilIdle()
            // No read after the write: what the card shows is what the flow knows.
            h.read.moments = emptyMap()
            h.write.gate?.complete(Unit)
            advanceUntilIdle()
            val card =
                h.viewModel.uiState.value.card!!
                    .snapshot
            assertEquals(listOf(ObjectSoul("s-lea", "Léa"), ObjectSoul("s-tom", "Tom")), card.souls)
            assertEquals("emotion-fear", card.emotion?.id)
            assertEquals("emotion-joy", card.secondaryEmotion?.id)
        }

    @Test
    fun aStartedSentenceReopensOnItsFirstOpenQuestion() =
        runTest {
            val cases =
                mapOf(
                    SentenceDraft(intensity = 2) to SentenceQuestion.POLARITY,
                    SentenceDraft(positiveness = 1) to SentenceQuestion.DURATION,
                    SentenceDraft(intensity = 2, positiveness = 0) to SentenceQuestion.EMOTION,
                    SentenceDraft(intensity = 2, positiveness = 0, emotionIds = listOf("e-1")) to SentenceQuestion.DOMAIN,
                )
            for ((draft, question) in cases) {
                val h = harness()
                h.snapshots.save("m-1", "user-1", CompleteSnapshot.from(draft))
                val effects = recordEffects(h.viewModel.effects)
                h.viewModel.start("m-1")
                advanceUntilIdle()
                effects.stop()
                assertEquals(question, h.viewModel.uiState.value.sentence.question)
                assertEquals(draft, h.viewModel.uiState.value.sentence.draft)
                assertTrue("coming back is silent", effects.values.isEmpty())
            }
        }

    @Test
    fun `a draft of another account is never shown, nor left for it to find`() =
        runTest {
            val h = harness()
            h.snapshots.save("m-1", "user-2", CompleteSnapshot(intensity = 3))
            h.snapshots.save("m-2", "user-1", CompleteSnapshot(intensity = 2))
            h.viewModel.start("m-1")
            advanceUntilIdle()
            assertEquals(SentenceDraft(), h.viewModel.uiState.value.sentence.draft)
            assertNull(h.snapshots.stored["m-1"])
        }

    @Test
    fun `each answer is on the device as soon as it is given, and an untouched sentence never is`() =
        runTest {
            val h = harness()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.viewModel.onStopped()
            assertNull(h.snapshots.stored["m-1"])
            h.viewModel.machine().pickDuration(2)
            runCurrent()
            assertEquals("user-1" to CompleteSnapshot(intensity = 2), h.snapshots.stored["m-1"])
            h.viewModel.machine().pickPolarity(0)
            runCurrent()
            assertEquals("user-1" to CompleteSnapshot(intensity = 2, positiveness = 0), h.snapshots.stored["m-1"])
        }

    @Test
    fun `an answer given while the screen goes away is on the device`() =
        runTest {
            val h = harness()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.viewModel.machine().pickDuration(2)
            // Nothing else runs before the app stops.
            h.viewModel.onStopped()
            assertEquals("user-1" to CompleteSnapshot(intensity = 2), h.snapshots.stored["m-1"])
        }

    @Test
    fun `once the pebble exists nothing puts the draft back`() =
        runTest {
            val h = harness()
            finish(h)
            h.viewModel.editCollection("c-1")
            advanceUntilIdle()
            h.viewModel.onStopped()
            assertEquals("c-1", h.viewModel.uiState.value.sentence.draft.collectionId)
            assertTrue(h.snapshots.stored.isEmpty())
        }

    /** The lists its domains are held to may take long, or never come: the answers do not wait for them. */
    @Test
    fun `an answer given while the lists load joins the older ones, on the device too, and leaving loses nothing`() =
        runTest {
            for (leaves in listOf(true, false)) {
                val h = harness()
                val lists = CompletableDeferred<Unit>()
                h.refs.hasLoaded = false
                h.refs.loadGate = lists
                h.snapshots.save("m-1", "user-1", CompleteSnapshot(positiveness = 1, emotionIds = listOf("e-1"), domainIds = listOf("d-1")))
                h.viewModel.start("m-1")
                h.viewModel.machine().pickDuration(3)
                if (leaves) h.viewModel.onClose() else runCurrent()
                val whole = CompleteSnapshot(3, 1, listOf("e-1"), listOf("d-1"))
                assertEquals("leaves $leaves", whole, h.snapshots.stored["m-1"]?.second)
                lists.complete(Unit)
                advanceUntilIdle()
                assertEquals("leaves $leaves", whole, h.snapshots.stored["m-1"]?.second)
            }
        }

    @Test
    fun `a draft whose only domain proves retired as it is sent makes nothing, and asks again`() =
        runTest {
            val h = harness()
            val lists = CompletableDeferred<Unit>()
            h.refs.hasLoaded = false
            h.refs.loadGate = lists
            h.refs.domains = listOf(Domain("d-now", "pets", "Pets", ""))
            h.snapshots.save("m-1", "user-1", CompleteSnapshot(2, 1, listOf("e-1"), listOf("d-old")))
            h.viewModel.start("m-1")
            runCurrent()
            h.viewModel.complete()
            lists.complete(Unit)
            advanceUntilIdle()
            assertTrue(h.write.completed.isEmpty())
            val sentence = h.viewModel.uiState.value.sentence
            assertEquals(emptyList<String>(), sentence.draft.domainIds)
            assertEquals(SentenceQuestion.DOMAIN to SentencePhase.OPEN, sentence.question to sentence.phase)
        }

    // --- a pebble found on the moment: the answers kept here are for nothing ---

    @Test
    fun `the answers of a moment that has its pebble go, and are not written back`() =
        runTest {
            val opening = harness()
            opening.read.moments = mapOf("m-1" to storedWithSkin("instant"))
            opening.snapshots.save("m-1", "user-1", CompleteSnapshot(2, 1, listOf("e-1")))
            opening.viewModel.start("m-1")
            advanceUntilIdle()
            opening.viewModel.onStopped()
            assertNull("as it opens", opening.snapshots.stored["m-1"])

            val sending = harness()
            sending.viewModel.start("m-1")
            advanceUntilIdle()
            sending.answerEverything()
            sending.read.moments = mapOf("m-1" to storedWithSkin("instant"))
            sending.viewModel.complete()
            advanceUntilIdle()
            sending.viewModel.onStopped()
            assertTrue(sending.write.completed.isEmpty())
            assertNull("as it is sent", sending.snapshots.stored["m-1"])
        }

    /** Nobody added them to the moment: they are not dropped in silence (contract, point 12). */
    @Test
    fun `the people of that draft stay until they are written`() =
        runTest {
            val h = harness()
            h.read.moments = mapOf("m-1" to storedWithSkin("instant"))
            h.draftWith("s-tom")
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.viewModel.onStopped()
            assertTrue(h.write.people.isEmpty())
            assertEquals(CompleteSnapshot(soulIds = listOf("s-tom")), h.snapshots.stored["m-1"]?.second)
        }

    /** The first read had no answer, and the one before the people's write finds the pebble. */
    @Test
    fun `a pebble found while adding the draft's people closes the flow and writes nobody`() =
        runTest {
            val h = harness()
            val effects = recordEffects(h.viewModel.effects)
            h.draftWith("s-tom")
            h.read.moments = mapOf("m-1" to storedWithSkin("instant"))
            h.read.failNext = IOException("offline")
            h.viewModel.start("m-1")
            advanceUntilIdle()
            effects.stop()
            assertTrue(h.write.people.isEmpty())
            assertEquals(1, effects.values.count { it == CompleteFlowEffect.Dismiss })
            assertEquals(CompleteSnapshot(soulIds = listOf("s-tom")), h.snapshots.stored["m-1"]?.second)
        }

    @Test
    fun backClosesTheListThenGoesOneQuestionBackThenLeaves() =
        runTest {
            val h = harness()
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.viewModel.machine().pickDuration(2)
            h.viewModel.machine().pickPolarity(1)
            h.viewModel.machine().openList()

            val seen = mutableListOf<Pair<SentenceQuestion, Boolean>>()
            repeat(3) {
                h.viewModel.onSystemBack()
                advanceUntilIdle()
                h.viewModel.uiState.value.sentence
                    .let { seen += it.question to it.isListOpen }
            }
            assertEquals(
                listOf(SentenceQuestion.EMOTION to false, SentenceQuestion.POLARITY to false, SentenceQuestion.DURATION to false),
                seen,
            )
            assertTrue(CompleteFlowEffect.Dismiss !in effects.values)
            h.viewModel.onSystemBack()
            advanceUntilIdle()
            effects.stop()
            assertTrue(CompleteFlowEffect.Dismiss in effects.values)
            assertEquals("nothing was erased", CompleteSnapshot(intensity = 2, positiveness = 1), h.snapshots.stored["m-1"]?.second)
        }

    @Test
    fun `a second tap within 300 ms answers nothing`() =
        runTest {
            val h = harness()
            val clock = TestTimeSource()
            h.time = clock
            h.viewModel.start("m-1")
            advanceUntilIdle()
            clock += SentenceModel.SETTLE
            h.viewModel.machine().pickDuration(2)
            clock += SentenceModel.SETTLE - 1.milliseconds
            h.viewModel.machine().pickPolarity(1)
            assertNull(
                h.viewModel
                    .machine()
                    .state.value.draft.positiveness,
            )
            clock += 1.milliseconds
            h.viewModel.machine().pickPolarity(1)
            assertEquals(
                1,
                h.viewModel
                    .machine()
                    .state.value.draft.positiveness,
            )
        }

    // --- who was there (#1871, #1915): the moment's, and an older draft's to add ----------------------------------------

    private val lea = SoulRef("s-lea", "Léa")
    private val tom = SoulRef("s-tom", "Tom")

    private fun Harness.momentWith(vararg people: SoulRef) {
        read.moments = mapOf("m-1" to UiFixtures.momentDetail(id = "m-1", name = "Swim", pebble = null, souls = people.toList()))
        refs.souls = listOf(UiFixtures.soul(id = "s-lea", name = "Léa"), UiFixtures.soul(id = "s-tom", name = "Tom"))
    }

    /** A draft from a build that asked who was there. */
    private fun Harness.draftWith(vararg soulIds: String) =
        snapshots.save("m-1", "user-1", CompleteSnapshot(emotionIds = listOf("e-1"), soulIds = soulIds.toList()))

    private val Harness.people get() = viewModel.uiState.value.people

    private val Harness.draftPeople get() =
        snapshots.stored["m-1"]
            ?.second
            ?.soulIds

    @Test
    fun `the moment's people are the sentence's, and are not written again`() =
        runTest {
            val h = harness()
            h.momentWith(lea)
            h.viewModel.start("m-1")
            advanceUntilIdle()
            assertEquals(listOf("s-lea"), h.people)
            assertNull("an untouched flow is no draft", h.snapshots.stored["m-1"])
            h.answerEverything()
            h.viewModel.complete()
            advanceUntilIdle()
            assertEquals(listOf("pebble"), h.write.order)
        }

    @Test
    fun `an old draft adds its people after the moment's as the flow opens, whichever read answers first`() =
        runTest {
            for (isLoadLate in listOf(false, true)) {
                val h = harness()
                h.momentWith(lea)
                h.draftWith("s-tom", "s-lea")
                if (isLoadLate) h.read.momentGate = CompletableDeferred()
                h.viewModel.start("m-1")
                advanceUntilIdle()
                h.read.momentGate?.complete(Unit)
                advanceUntilIdle()
                assertEquals("late load: $isLoadLate", listOf("m-1" to listOf("s-lea", "s-tom")), h.write.people)
                assertEquals("late load: $isLoadLate", listOf("s-lea", "s-tom"), h.people)
                assertEquals(
                    "they left the draft, its answers stay",
                    CompleteSnapshot(emotionIds = listOf("e-1")),
                    h.snapshots.stored["m-1"]?.second,
                )
            }
        }

    @Test
    fun olderDraftPeopleAreWrittenBeforeCompleting() =
        runTest {
            val h = harness()
            h.momentWith(lea)
            h.draftWith("s-tom")
            // Offline as the flow opened.
            h.write.failOnPeople = IOException("offline")
            h.viewModel.start("m-1")
            advanceUntilIdle()
            assertEquals(listOf("s-tom"), h.draftPeople)
            assertNull("nobody asked for anything yet", h.viewModel.uiState.value.errorRes)
            h.answerEverything()
            // The app dies between the two writes.
            h.write.onPeople = { h.write.gate = CompletableDeferred() }
            h.viewModel.complete()
            runCurrent()
            assertEquals(listOf("m-1" to listOf("s-lea", "s-tom")), h.write.people)
            assertEquals("written, they leave the draft at once", emptyList<String>(), h.draftPeople)
            h.write.gate?.complete(Unit)
            advanceUntilIdle()
            assertEquals(listOf("people", "pebble"), h.write.order)
        }

    @Test
    fun `when the people cannot be written nothing is completed, they stay in the draft, and the button retries`() =
        runTest {
            val h = harness()
            h.momentWith(lea)
            h.draftWith("s-tom")
            h.write.failOnPeople = IOException("offline")
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.write.failOnPeople = IOException("offline")
            h.viewModel.complete()
            advanceUntilIdle()
            assertTrue(h.write.completed.isEmpty())
            assertEquals(SentenceQuestion.DOMAIN, h.viewModel.uiState.value.sentence.question)
            assertEquals(SentencePhase.OPEN, h.viewModel.uiState.value.sentence.phase)
            assertEquals(R.string.complete_partial_failure, h.viewModel.uiState.value.errorRes)
            assertEquals(listOf("s-tom"), h.draftPeople)

            h.viewModel.complete()
            advanceUntilIdle()
            assertEquals(listOf("people", "pebble"), h.write.order)
        }

    @Test
    fun `people already written are not written again when only the pebble failed`() =
        runTest {
            val h = harness()
            h.momentWith(lea)
            h.draftWith("s-tom")
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.write.failOnComplete = postgrestException("collection_not_owned", sqlState = "42501", status = HttpStatusCode.Forbidden)
            h.viewModel.complete()
            advanceUntilIdle()
            h.viewModel.complete()
            advanceUntilIdle()
            assertEquals(1, h.write.people.size)
            assertEquals(1, h.write.completed.size)
        }

    @Test
    fun `someone noted on another device meanwhile stays`() =
        runTest {
            val h = harness()
            h.momentWith(lea)
            h.draftWith("s-tom")
            h.write.failOnPeople = IOException("offline")
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.momentWith(lea, SoulRef("s-ines", "Inès"))
            h.viewModel.complete()
            advanceUntilIdle()
            assertEquals(listOf("m-1" to listOf("s-lea", "s-ines", "s-tom")), h.write.people)
        }

    @Test
    fun `people to add to a moment that cannot be read write nothing`() =
        runTest {
            val h = harness()
            h.momentWith(lea)
            h.draftWith("s-tom")
            h.read.failMoment = IOException("offline")
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.viewModel.complete()
            advanceUntilIdle()
            assertTrue(h.write.order.isEmpty())
            assertEquals(R.string.complete_partial_failure, h.viewModel.uiState.value.errorRes)
            assertEquals(listOf("s-tom"), h.draftPeople)
        }

    @Test
    fun `a person who is gone is dropped, and the next try passes`() =
        runTest {
            val h = harness()
            h.momentWith()
            h.draftWith("s-lea", "s-tom")
            h.write.failOnPeople = IOException("offline")
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.refs.soulsOnRefresh = listOf(UiFixtures.soul(id = "s-lea", name = "Léa"))
            h.write.failOnPeople = postgrestException("soul_not_owned", sqlState = "42501", status = HttpStatusCode.Forbidden)
            h.viewModel.complete()
            advanceUntilIdle()
            assertEquals(R.string.pebble_error_soul_gone, h.viewModel.uiState.value.errorRes)
            assertEquals(listOf("s-lea"), h.draftPeople)

            h.viewModel.complete()
            advanceUntilIdle()
            assertEquals(listOf("m-1" to listOf("s-lea")), h.write.people)
            assertEquals(1, h.write.completed.size)
        }

    @Test
    fun `a refresh that fails takes nobody off`() =
        runTest {
            val h = harness()
            h.momentWith()
            h.draftWith("s-lea", "s-web")
            h.refs.refreshFails = true
            h.write.failOnPeople = postgrestException("soul_not_owned", sqlState = "42501", status = HttpStatusCode.Forbidden)
            h.viewModel.start("m-1")
            advanceUntilIdle()
            assertEquals(listOf("s-lea", "s-web"), h.draftPeople)
        }

    @Test
    fun `after a lost answer the people are sent again though the moment already has them`() =
        runTest {
            val h = harness()
            h.momentWith(lea)
            h.draftWith("s-tom")
            h.write.losePeopleAnswer = true
            h.viewModel.start("m-1")
            advanceUntilIdle()
            assertEquals(listOf("s-tom"), h.draftPeople)
            h.momentWith(lea, tom)
            h.answerEverything()
            h.viewModel.complete()
            advanceUntilIdle()
            assertEquals(listOf("people", "people", "pebble"), h.write.order)
        }

    @Test
    fun `left after a lost answer, the page underneath is told its people are unsure`() =
        runTest {
            val h = harness()
            h.momentWith(lea)
            h.draftWith("s-tom")
            h.write.losePeopleAnswer = true
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.viewModel.onClose()
            advanceUntilIdle()
            assertTrue(h.peopleWrites.takeStalePage("m-1"))
        }

    @Test
    fun `closed while the people are on their way, they still leave the draft`() =
        runTest {
            val h = harness()
            h.momentWith(lea)
            h.draftWith("s-tom")
            val running = h.peopleWrites.lockOf("m-1")
            running.lock()
            h.viewModel.start("m-1")
            runCurrent()
            running.unlock()
            h.write.gate = CompletableDeferred()
            runCurrent()
            h.viewModel.viewModelScope.cancel()
            h.write.gate?.complete(Unit)
            advanceUntilIdle()
            assertEquals(1, h.write.people.size)
            assertEquals(emptyList<String>(), h.draftPeople)
        }

    @Test
    fun `the flow's people wait for a save already running for the moment`() =
        runTest {
            val h = harness()
            h.momentWith(lea)
            h.draftWith("s-tom")
            val running = h.peopleWrites.lockOf("m-1")
            running.lock()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            assertTrue(h.write.order.isEmpty())
            h.momentWith()
            running.unlock()
            advanceUntilIdle()
            assertEquals("Léa was taken off by it", listOf("m-1" to listOf("s-tom")), h.write.people)
        }

    @Test
    fun `leaving while the lists load does not erase the draft, and a first answer does not lose its people`() =
        runTest {
            for (leaves in listOf(true, false)) {
                val h = harness()
                val gate = h.slowDraft("s-ana")
                h.write.failOnPeople = IOException("offline")
                h.viewModel.start("m-1")
                runCurrent()
                if (leaves) h.viewModel.onClose() else h.viewModel.machine().pickDuration(1)
                assertEquals(listOf("s-ana"), h.draftPeople)
                gate.complete(Unit)
                advanceUntilIdle()
                assertEquals("leaves $leaves", listOf("s-ana"), h.draftPeople)
            }
        }

    /** The draft waits for the reference lists until the gate opens. */
    private fun Harness.slowDraft(vararg soulIds: String): CompletableDeferred<Unit> {
        val gate = CompletableDeferred<Unit>()
        momentWith()
        refs.hasLoaded = false
        refs.loadGate = gate
        snapshots.save("m-1", "user-1", CompleteSnapshot(emotionIds = listOf("e-9"), soulIds = soulIds.toList()))
        return gate
    }

    @Test
    fun `a pebble made while the lists load waits for them, and its people are written`() =
        runTest {
            val h = harness()
            val gate = h.slowDraft("s-ana")
            h.viewModel.start("m-1")
            runCurrent()
            h.answerEverything()
            h.viewModel.complete()
            advanceUntilIdle()
            assertTrue(h.write.order.isEmpty())
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(listOf("m-1" to listOf("s-ana")), h.write.people)
            assertEquals(
                listOf("e-9", "e-1"),
                h.write.completed
                    .single()
                    .emotionIds,
            )
            assertTrue(h.snapshots.stored.isEmpty())
        }

    @Test
    fun `a slow read is waited for when the people depend on it, and only then`() =
        runTest {
            for (hasPending in listOf(true, false)) {
                val h = harness()
                h.momentWith(lea)
                if (hasPending) h.draftWith("s-tom")
                h.write.failOnPeople = IOException("offline")
                h.viewModel.start("m-1")
                advanceUntilIdle()
                h.answerEverything()
                val gate = CompletableDeferred<Unit>()
                h.read.momentGate = gate
                h.viewModel.complete()
                advanceTimeBy(8_000)
                assertEquals("$hasPending", if (hasPending) emptyList() else listOf("pebble"), h.write.order)
                assertNull("$hasPending", h.viewModel.uiState.value.errorRes)
                gate.complete(Unit)
                advanceUntilIdle()
                assertEquals("$hasPending", if (hasPending) listOf("people", "pebble") else listOf("pebble"), h.write.order)
            }
        }

    @Test
    fun `cleared while waiting for the draft, no pebble is made and the draft stays`() =
        runTest {
            val h = harness()
            h.slowDraft("s-ana")
            h.viewModel.start("m-1")
            runCurrent()
            h.answerEverything()
            h.viewModel.complete()
            runCurrent()
            h.viewModel.viewModelScope.cancel()
            advanceUntilIdle()
            assertTrue(h.write.order.isEmpty())
            assertEquals(listOf("s-ana"), h.draftPeople)
        }

    @Test
    fun `no draft, or one restored without the reference lists, does not hold the pebble up`() =
        runTest {
            for (hasDraft in listOf(false, true)) {
                val h = harness()
                val gate = h.slowDraft("s-ana")
                h.refs.loadFails = true
                if (hasDraft) gate.complete(Unit) else h.snapshots.clear("m-1")
                h.viewModel.start("m-1")
                runCurrent()
                h.answerEverything()
                h.viewModel.complete()
                advanceUntilIdle()
                assertEquals("draft $hasDraft", if (hasDraft) listOf("people", "pebble") else listOf("pebble"), h.write.order)
            }
        }

    @Test
    fun `while a sharing waits for its answer the end screen names nobody, whatever a read brings`() =
        runTest {
            val h = harness()
            h.read.moments = mapOf("m-1" to UiFixtures.momentDetail(id = "m-1", pebble = null, sharing = MomentSharing.ONLY_ME))
            finished(h)
            h.viewModel.onResumed()
            val public = MomentSharing.of(MomentAudience.PUBLIC)
            for (lost in listOf(true, false)) {
                val read = CompletableDeferred<Unit>()
                h.read.momentGate = read
                h.viewModel.onResumed()
                runCurrent()
                val answer = CompletableDeferred<Unit>()
                launch { h.share(public) { answer.await() } }
                runCurrent()
                assertNull(h.viewModel.uiState.value.sharing)
                read.complete(Unit)
                runCurrent()
                assertNull("a read that left before the share", h.viewModel.uiState.value.sharing)
                h.viewModel.onResumed()
                runCurrent()
                assertNull("a read that left before the answer", h.viewModel.uiState.value.sharing)

                h.read.failMoment = IOException("offline")
                if (lost) answer.completeExceptionally(IOException("lost")) else answer.complete(Unit)
                advanceUntilIdle()
                assertEquals(if (lost) null else public, h.viewModel.uiState.value.sharing)
                h.read.failMoment = null
            }
        }

    @Test
    fun `of two re-reads the older one never brings its words back`() =
        runTest {
            val h = harness()
            val bare = UiFixtures.momentDetail(id = "m-1", pebble = null)
            h.read.moments = mapOf("m-1" to bare.copy(description = null))
            finished(h)
            h.viewModel.onResumed()
            val older = CompletableDeferred<Unit>()
            h.read.momentGate = older
            h.viewModel.onResumed()
            runCurrent()
            h.read.momentGate = null
            h.read.moments = mapOf("m-1" to bare.copy(description = "Cold water"))
            h.viewModel.onResumed()
            runCurrent()
            assertEquals(true, h.viewModel.uiState.value.hasWords)
            h.read.moments = mapOf("m-1" to bare.copy(description = null))
            older.complete(Unit)
            advanceUntilIdle()
            assertEquals(true, h.viewModel.uiState.value.hasWords)
        }
}
