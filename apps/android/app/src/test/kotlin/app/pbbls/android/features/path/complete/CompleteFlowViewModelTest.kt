package app.pbbls.android.features.path.complete

import app.pbbls.android.R
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.KarmaNotificationService
import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.core.model.CompleteSnapshot
import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.KarmaReason
import app.pbbls.android.core.model.MomentSnap
import app.pbbls.android.core.model.PebbleAnswers
import app.pbbls.android.core.model.PebbleCompletePayload
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.model.Visibility
import app.pbbls.android.features.path.PathFocusRequests
import app.pbbls.android.testing.FakeAchievementsService
import app.pbbls.android.testing.FakeCompleteSnapshotStore
import app.pbbls.android.testing.FakeComposerMedia
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeRecordFlowMemory
import app.pbbls.android.testing.FakeReferenceDataService
import app.pbbls.android.testing.FakeSupabaseService
import app.pbbls.android.testing.MainDispatcherRule
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.inMemorySettings
import app.pbbls.android.testing.postgrestException
import app.pbbls.android.testing.recordEffects
import app.pbbls.android.testing.testSession
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class CompleteFlowViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class Harness(
        private val scope: CoroutineScope,
    ) {
        val read = FakeMomentReadService(moments = mapOf("m-1" to UiFixtures.momentDetail(id = "m-1", name = "Swim", pebble = null)))
        val write = FakeMomentWriteService()
        val refs = FakeReferenceDataService(hasLoaded = true)
        val snapshots = FakeCompleteSnapshotStore()
        val achievements = FakeAchievementsService()
        val supabase = FakeSupabaseService(session = testSession("user-1"))
        val focusRequests = PathFocusRequests()
        val memory = FakeRecordFlowMemory()

        fun newViewModel() =
            CompleteFlowViewModel(
                reads = read,
                writes = write,
                refs = refs,
                snapshots = snapshots,
                karma = KarmaNotificationService(scope),
                achievements = achievements,
                supabase = supabase,
                media = FakeComposerMedia(),
                focusRequests = focusRequests,
                haptics = HapticsPreference(inMemorySettings()),
                memory = memory,
            )

        val viewModel = newViewModel()

        /** The card model the one completion carried; null when none was sent. */
        val sentSkin: String? get() = write.completed.single().skin

        fun answerEverything(valence: Valence = Valence.LOWLIGHT_MEDIUM) {
            val m = viewModel.machine()
            m.selectValence(valence)
            m.advance()
            m.selectEmotion("e-1")
            m.toggleDomain("d-1")
        }
    }

    @Test
    fun `completing sends every key, clears the autosave, reads karma and glyph, then checks achievements once`() =
        runTest {
            val h = Harness(backgroundScope)
            h.read.glyph = UiFixtures.pebbleGlyph()
            h.write.karma = 5
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.viewModel.complete()
            advanceUntilIdle()

            assertEquals(
                PebbleCompletePayload("m-1", "e-1", 2, -1, Visibility.SECRET, listOf("d-1"), emptyList(), emptyList(), skin = "tag"),
                h.write.completed.single(),
            )
            assertTrue(h.snapshots.stored.isEmpty())
            assertEquals(listOf("pebble-new" to KarmaReason.PEBBLE_CREATED), h.write.karmaReads)
            assertEquals(listOf("pebble-new"), h.read.resolvedGlyphFor)
            assertEquals(1, h.achievements.fireCheckCount)
            val flow = h.viewModel.uiState.value.flow
            assertEquals(CompleteStep.SUCCESS, flow.step)
            assertEquals(CompleteResult("pebble-new", 5, UiFixtures.pebbleGlyph()), flow.completed)
            assertEquals("Swim", h.viewModel.uiState.value.momentName)
        }

    @Test
    fun `a high-distress completion still succeeds but checks no achievements`() =
        runTest {
            val h = Harness(backgroundScope)
            h.write.karma = 5
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything(Valence.LOWLIGHT_LARGE)
            h.viewModel.complete()
            advanceUntilIdle()

            // The quiet flag reached the model: no success buzz.
            assertTrue(CompleteFlowEffect.Haptic(TapHaptic.SUCCESS) !in effects.values)
            effects.stop()

            assertEquals(0, h.achievements.fireCheckCount)
            val flow = h.viewModel.uiState.value.flow
            assertEquals(CompleteStep.SUCCESS, flow.step)
            // The server still granted the karma; only the client celebration is withheld.
            assertEquals(5, flow.completed?.karmaDelta)
        }

    @Test
    fun `a completion does not leave an autosave behind, even one debounced before it`() =
        runTest {
            val h = Harness(backgroundScope)
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            advanceTimeBy(AUTOSAVE_DEBOUNCE_MS / 2)
            h.viewModel.complete()
            advanceUntilIdle()
            assertTrue(h.snapshots.stored.isEmpty())
        }

    @Test
    fun `a completion asks the path to show the moment's week`() =
        runTest {
            val h = Harness(backgroundScope)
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
            val h = Harness(backgroundScope)
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.write.failOnComplete = postgrestException("collection_not_owned", sqlState = "42501", status = HttpStatusCode.Forbidden)
            h.viewModel.complete()
            advanceUntilIdle()
            assertNull(h.focusRequests.consume())
        }

    @Test
    fun `a completion records its domains for the next RECENT row, and a refusal records none`() =
        runTest {
            val h = Harness(backgroundScope)
            h.memory.recordDomains(listOf("d-old"), "user-1")
            h.viewModel.start("m-1")
            advanceUntilIdle()
            assertEquals(listOf("d-old"), h.viewModel.uiState.value.recentDomainIds)
            h.answerEverything()
            h.viewModel.machine().toggleDomain("d-2")
            h.write.failOnComplete = java.io.IOException("offline")
            h.viewModel.complete()
            advanceUntilIdle()
            assertEquals(listOf("d-old"), h.memory.recentDomainIds("user-1"))

            h.write.failOnComplete = null
            h.viewModel.complete()
            advanceUntilIdle()
            assertEquals(listOf("d-1", "d-2", "d-old"), h.memory.recentDomainIds("user-1"))
        }

    @Test
    fun `a failure without copy of its own says the moment is saved, and the button retries`() =
        runTest {
            val h = Harness(backgroundScope)
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.write.failOnComplete = java.io.IOException("offline")
            h.viewModel.complete()
            advanceUntilIdle()
            val flow = h.viewModel.uiState.value.flow
            assertEquals(CompleteStep.LIFE, flow.step)
            assertEquals(R.string.complete_partial_failure, flow.errorRes)
            assertFalse(flow.isCompleting)

            h.write.failOnComplete = null
            h.viewModel.complete()
            advanceUntilIdle()
            assertEquals(CompleteStep.SUCCESS, h.viewModel.uiState.value.flow.step)
            assertNull(h.viewModel.uiState.value.flow.errorRes)
        }

    @Test
    fun `a missing glyph or karma row still reaches success`() =
        runTest {
            val h = Harness(backgroundScope)
            h.read.glyph = null
            h.write.karma = null
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.viewModel.complete()
            advanceUntilIdle()
            assertEquals(CompleteResult("pebble-new", null, null), h.viewModel.uiState.value.flow.completed)
        }

    @Test
    fun `a refusal stays on life with its copy and keeps the autosave`() =
        runTest {
            val h = Harness(backgroundScope)
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            advanceTimeBy(AUTOSAVE_DEBOUNCE_MS + 1)
            h.write.failOnComplete = postgrestException("collection_not_owned", sqlState = "42501", status = HttpStatusCode.Forbidden)
            h.viewModel.complete()
            advanceUntilIdle()
            val flow = h.viewModel.uiState.value.flow
            assertEquals(CompleteStep.LIFE, flow.step)
            assertEquals(R.string.pebble_error_collection_gone, flow.errorRes)
            assertEquals(
                "e-1",
                h.snapshots.stored["m-1"]
                    ?.second
                    ?.emotionId,
            )
            assertEquals(0, h.achievements.fireCheckCount)
        }

    @Test
    fun `a refusal right after the last pick still keeps that pick on the device`() =
        runTest {
            val h = Harness(backgroundScope)
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.viewModel.machine().toggleSoul("s-9")
            // The write outlasts the debounce, which skips while completing, so
            // the last pick is only in memory when the write fails.
            val gate = CompletableDeferred<Unit>()
            h.write.gate = gate
            h.write.failOnComplete = postgrestException("collection_not_owned", sqlState = "42501", status = HttpStatusCode.Forbidden)
            h.viewModel.complete()
            advanceTimeBy(AUTOSAVE_DEBOUNCE_MS + 1)
            assertEquals(
                null,
                h.snapshots.stored["m-1"]
                    ?.second
                    ?.soulIds,
            )
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(
                listOf("s-9"),
                h.snapshots.stored["m-1"]
                    ?.second
                    ?.soulIds,
            )
        }

    @Test
    fun `answers autosave per moment after the debounce`() =
        runTest {
            val h = Harness(backgroundScope)
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.viewModel.machine().goTo(CompleteStep.EMOTION)
            h.viewModel.machine().selectEmotion("e-1")
            advanceTimeBy(AUTOSAVE_DEBOUNCE_MS - 1)
            assertNull(h.snapshots.stored["m-1"])
            advanceTimeBy(2)
            assertEquals("user-1" to CompleteSnapshot(emotionId = "e-1", visibility = Visibility.SECRET), h.snapshots.stored["m-1"])
        }

    @Test
    fun `reopening restores silently at the first gap, without vanished souls`() =
        runTest {
            val h = Harness(backgroundScope)
            h.refs.souls = listOf(UiFixtures.soul(id = "s-1"))
            h.snapshots.save(
                "m-1",
                "user-1",
                CompleteSnapshot.from(
                    PebbleAnswers(valence = Valence.HIGHLIGHT_SMALL, emotionId = "e-1", soulIds = listOf("s-1", "s-gone")),
                ),
            )
            h.viewModel.start("m-1")
            advanceUntilIdle()
            val flow = h.viewModel.uiState.value.flow
            assertEquals(CompleteStep.LIFE, flow.step)
            assertEquals(listOf("s-1"), flow.answers.soulIds)
        }

    @Test
    fun `a restore never lands over a pick made while it waited`() =
        runTest {
            val h = Harness(backgroundScope)
            h.snapshots.save("m-1", "user-1", CompleteSnapshot.from(PebbleAnswers(valence = Valence.HIGHLIGHT_SMALL, emotionId = "e-1")))
            h.viewModel.start("m-1")
            h.viewModel.machine().selectValence(Valence.LOWLIGHT_LARGE)
            advanceUntilIdle()
            assertEquals(Valence.LOWLIGHT_LARGE, h.viewModel.uiState.value.flow.answers.valence)
            assertNull(h.viewModel.uiState.value.flow.answers.emotionId)
        }

    @Test
    fun `a restored snapshot with a valence restores it, one without shows none`() =
        runTest {
            val withValence = Harness(backgroundScope)
            withValence.snapshots.save("m-1", "user-1", CompleteSnapshot.from(PebbleAnswers(valence = Valence.HIGHLIGHT_SMALL)))
            withValence.viewModel.start("m-1")
            advanceUntilIdle()
            assertEquals(Valence.HIGHLIGHT_SMALL, withValence.viewModel.uiState.value.flow.answers.valence)
            assertEquals(CompleteStep.EMOTION, withValence.viewModel.uiState.value.flow.step)

            val without = Harness(backgroundScope)
            without.snapshots.save("m-1", "user-1", CompleteSnapshot.from(PebbleAnswers(soulIds = listOf("s-1"))))
            without.refs.souls = listOf(UiFixtures.soul(id = "s-1"))
            without.viewModel.start("m-1")
            advanceUntilIdle()
            assertNull(without.viewModel.uiState.value.flow.answers.valence)
            assertEquals(CompleteStep.VALENCE, without.viewModel.uiState.value.flow.step)
        }

    @Test
    fun `a first pebble opens the help once, marks it seen on open, and a back-out never reopens it`() =
        runTest {
            val h = Harness(backgroundScope)
            h.viewModel.start("m-1")
            // Not yet: the read waits behind the restore, and nothing is open until the step asks.
            assertFalse(h.viewModel.uiState.value.isFirstPebble)
            advanceUntilIdle()
            assertEquals(1, h.read.loadPathCount)
            assertTrue(h.viewModel.uiState.value.isFirstPebble)
            assertFalse(h.viewModel.uiState.value.valenceHelpOpen)
            assertFalse(h.memory.isValenceHelpSeen("user-1"))

            h.viewModel.showFirstPebbleHelp()
            assertTrue(h.viewModel.uiState.value.valenceHelpOpen)
            assertTrue(h.memory.isValenceHelpSeen("user-1"))

            h.viewModel.closeValenceHelp()
            h.viewModel.showFirstPebbleHelp()
            assertFalse(h.viewModel.uiState.value.valenceHelpOpen)
        }

    @Test
    fun `a completed pebble on the account keeps the help closed`() =
        runTest {
            val h = Harness(backgroundScope)
            h.read.path = listOf(UiFixtures.pathMoment(id = "old", name = "Old"))
            h.viewModel.start("m-1")
            advanceUntilIdle()
            assertFalse(h.viewModel.uiState.value.isFirstPebble)
            h.viewModel.showFirstPebbleHelp()
            assertFalse(h.viewModel.uiState.value.valenceHelpOpen)
            assertTrue(h.memory.isValenceHelpSeen("user-1")) // settled for good by the read
        }

    @Test
    fun `a failed read keeps the help closed and unmarked`() =
        runTest {
            val h = Harness(backgroundScope)
            h.read.failPath = java.io.IOException("offline")
            h.viewModel.start("m-1")
            advanceUntilIdle()
            assertFalse(h.viewModel.uiState.value.isFirstPebble)
            h.viewModel.showFirstPebbleHelp()
            assertFalse(h.viewModel.uiState.value.valenceHelpOpen)
            assertFalse(h.memory.isValenceHelpSeen("user-1"))
        }

    @Test
    fun `no session means no read and no help`() =
        runTest {
            val h = Harness(backgroundScope)
            h.supabase.session = null
            h.viewModel.start("m-1")
            advanceUntilIdle()
            assertEquals(0, h.read.loadPathCount)
            assertFalse(h.viewModel.uiState.value.isFirstPebble)
            h.viewModel.showFirstPebbleHelp()
            assertFalse(h.viewModel.uiState.value.valenceHelpOpen)
        }

    @Test
    fun `a seen flag means no read at all`() =
        runTest {
            val h = Harness(backgroundScope)
            h.memory.markValenceHelpSeen("user-1")
            h.viewModel.start("m-1")
            advanceUntilIdle()
            assertEquals(0, h.read.loadPathCount)
            assertFalse(h.viewModel.uiState.value.isFirstPebble)
        }

    @Test
    fun `a slow read never holds the restore up`() =
        runTest {
            val h = Harness(backgroundScope)
            h.snapshots.save("m-1", "user-1", CompleteSnapshot.from(PebbleAnswers(valence = Valence.HIGHLIGHT_SMALL)))
            val gate = CompletableDeferred<Unit>()
            h.read.pathGate = gate
            h.viewModel.start("m-1")
            advanceUntilIdle()
            // The read is parked, the draft is already back.
            assertEquals(Valence.HIGHLIGHT_SMALL, h.viewModel.uiState.value.flow.answers.valence)
            assertFalse(h.viewModel.uiState.value.isFirstPebble)
            gate.complete(Unit)
            advanceUntilIdle()
            assertTrue(h.viewModel.uiState.value.isFirstPebble)
        }

    @Test
    fun `the help never opens over another step, and opens on the way back if still unseen`() =
        runTest {
            val h = Harness(backgroundScope)
            h.snapshots.save("m-1", "user-1", CompleteSnapshot.from(PebbleAnswers(valence = Valence.HIGHLIGHT_SMALL)))
            h.viewModel.start("m-1")
            advanceUntilIdle()
            // The restore jumped to emotion; the read landed after. The exiting valence step's effect fires now.
            assertEquals(CompleteStep.EMOTION, h.viewModel.uiState.value.flow.step)
            assertTrue(h.viewModel.uiState.value.isFirstPebble)
            h.viewModel.showFirstPebbleHelp()
            assertFalse(h.viewModel.uiState.value.valenceHelpOpen)
            assertFalse(h.memory.isValenceHelpSeen("user-1"))

            // Back on valence the step's effect fires on entry, and the sheet opens.
            h.viewModel.machine().back()
            h.viewModel.showFirstPebbleHelp()
            assertTrue(h.viewModel.uiState.value.valenceHelpOpen)
            assertTrue(h.memory.isValenceHelpSeen("user-1"))
        }

    @Test
    fun `a settled read that finds a completed pebble settles it for good`() =
        runTest {
            val h = Harness(backgroundScope)
            h.read.path = listOf(UiFixtures.pathMoment(id = "old", name = "Old"))
            h.viewModel.start("m-1")
            advanceUntilIdle()
            assertEquals(1, h.read.loadPathCount)
            assertTrue(h.memory.isValenceHelpSeen("user-1"))

            // The next flow open reads nothing at all.
            val second = h.newViewModel()
            second.start("m-1")
            advanceUntilIdle()
            assertEquals(1, h.read.loadPathCount)
            assertFalse(second.uiState.value.isFirstPebble)
        }

    @Test
    fun `an empty settled read leaves the flag for the sheet to mark on open`() =
        runTest {
            val h = Harness(backgroundScope)
            h.viewModel.start("m-1")
            advanceUntilIdle()
            assertFalse(h.memory.isValenceHelpSeen("user-1"))
        }

    @Test
    fun `the callout opens the help without touching the flag`() =
        runTest {
            val h = Harness(backgroundScope)
            h.viewModel.openValenceHelp()
            assertTrue(h.viewModel.uiState.value.valenceHelpOpen)
            assertFalse(h.memory.isValenceHelpSeen("user-1"))
            h.viewModel.closeValenceHelp()
            assertFalse(h.viewModel.uiState.value.valenceHelpOpen)
        }

    @Test
    fun `closing keeps the answers and dismisses without asking`() =
        runTest {
            val h = Harness(backgroundScope)
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.viewModel.machine().goTo(CompleteStep.EMOTION)
            h.viewModel.machine().selectEmotion("e-1")
            h.viewModel.onClose()
            advanceUntilIdle()
            assertEquals(
                "e-1",
                h.snapshots.stored["m-1"]
                    ?.second
                    ?.emotionId,
            )
            assertTrue(CompleteFlowEffect.Dismiss in effects.values)
            effects.stop()
        }

    @Test
    fun `back on the first step closes`() =
        runTest {
            val h = Harness(backgroundScope)
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.viewModel.onSystemBack()
            advanceUntilIdle()
            assertTrue(CompleteFlowEffect.Dismiss in effects.values)
            effects.stop()
        }

    @Test
    fun `start is guarded so a rotation does not reload or restore`() =
        runTest {
            val h = Harness(backgroundScope)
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
            val h = Harness(backgroundScope)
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
    fun `editing the visibility sends only that key and updates the answers`() =
        runTest {
            val h = Harness(backgroundScope)
            finished(h)

            h.viewModel.editVisibility(Visibility.PUBLIC)
            advanceUntilIdle()

            assertEquals(listOf(PebbleCompletePayload("m-1", visibility = Visibility.PUBLIC)), h.write.completed)
            assertEquals(Visibility.PUBLIC, h.viewModel.uiState.value.flow.answers.visibility)
            assertEquals(false, h.viewModel.uiState.value.isEditing)
        }

    @Test
    fun `editing the collection sends that one id, and null sends an empty set`() =
        runTest {
            val h = Harness(backgroundScope)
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
            assertNull(h.viewModel.uiState.value.flow.answers.collectionId)
        }

    @Test
    fun `a successful edit buzzes a selection and a failed one keeps the old value with its line`() =
        runTest {
            val h = Harness(backgroundScope)
            finished(h)
            val effects = recordEffects(h.viewModel.effects)

            h.viewModel.editVisibility(Visibility.PRIVATE)
            advanceUntilIdle()
            assertTrue(CompleteFlowEffect.Haptic(TapHaptic.SELECTION) in effects.values)

            h.write.failOnComplete = java.io.IOException("offline")
            h.viewModel.editVisibility(Visibility.PUBLIC)
            advanceUntilIdle()
            effects.stop()

            val ui = h.viewModel.uiState.value
            assertEquals(Visibility.PRIVATE, ui.flow.answers.visibility)
            assertEquals(R.string.moment_save_error_generic, ui.editErrorRes)
            assertEquals(false, ui.isEditing)

            // The next edit clears the line.
            h.viewModel.editVisibility(Visibility.PUBLIC)
            advanceUntilIdle()
            assertNull(h.viewModel.uiState.value.editErrorRes)
            assertEquals(Visibility.PUBLIC, h.viewModel.uiState.value.flow.answers.visibility)
        }

    @Test
    fun `a second edit while one runs is ignored`() =
        runTest {
            val h = Harness(backgroundScope)
            finished(h)
            val gate = CompletableDeferred<Unit>()
            h.write.gate = gate

            h.viewModel.editVisibility(Visibility.PUBLIC)
            advanceUntilIdle()
            assertTrue(h.viewModel.uiState.value.isEditing)
            h.viewModel.editCollection("c-1")
            h.viewModel.editVisibility(Visibility.PRIVATE)
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(listOf(PebbleCompletePayload("m-1", visibility = Visibility.PUBLIC)), h.write.completed)
            assertEquals(Visibility.PUBLIC, h.viewModel.uiState.value.flow.answers.visibility)
        }

    @Test
    fun `an edit before the moment is known writes nothing`() =
        runTest {
            val h = Harness(backgroundScope)
            h.viewModel.editVisibility(Visibility.PUBLIC)
            advanceUntilIdle()
            assertTrue(h.write.completed.isEmpty())
        }

    @Test
    fun `resume re-reads whether the moment has words, but not the first time`() =
        runTest {
            val h = Harness(backgroundScope)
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
            val h = Harness(backgroundScope)
            h.write.karma = 5
            finished(h, Valence.LOWLIGHT_LARGE)
            val karmaChecks = h.achievements.fireCheckCount
            val effects = recordEffects(h.viewModel.effects)

            h.viewModel.editVisibility(Visibility.PUBLIC)
            advanceUntilIdle()
            effects.stop()

            assertEquals(0, karmaChecks)
            assertEquals(0, h.achievements.fireCheckCount)
            assertEquals(
                5,
                h.viewModel.uiState.value.flow.completed
                    ?.karmaDelta,
            )
            assertEquals(
                true,
                h.viewModel.uiState.value.flow.answers.valence
                    ?.quietSuccess,
            )
        }

    // ---- A finished pebble never reopens ----

    private val finishedMoment = UiFixtures.momentDetail(id = "m-1", name = "Swim")

    @Test
    fun `a re-created entry on a moment that already has a pebble dismisses and never writes`() =
        runTest {
            val h = Harness(backgroundScope)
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
            assertEquals(false, h.viewModel.uiState.value.flow.isCompleting)
        }

    @Test
    fun `a fresh entry on a bare moment does not dismiss`() =
        runTest {
            val h = Harness(backgroundScope)
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.start("m-1")
            advanceUntilIdle()
            effects.stop()
            assertTrue(CompleteFlowEffect.Dismiss !in effects.values)
        }

    @Test
    fun `after this flow's own completion a moment that now has a pebble does not dismiss`() =
        runTest {
            val h = Harness(backgroundScope)
            finished(h)
            h.read.moments = mapOf("m-1" to finishedMoment)
            val effects = recordEffects(h.viewModel.effects)

            h.viewModel.start("m-1")
            h.viewModel.onResumed()
            advanceUntilIdle()
            effects.stop()

            assertTrue(CompleteFlowEffect.Dismiss !in effects.values)
            assertEquals(CompleteStep.SUCCESS, h.viewModel.uiState.value.flow.step)
        }

    @Test
    fun `a completion waits for the moment's load, and a finished moment then writes nothing`() =
        runTest {
            val h = Harness(backgroundScope)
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
            val h = Harness(backgroundScope)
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
    private fun storedWithSkin(skin: String?) = UiFixtures.momentDetail(id = "m-1", pebble = UiFixtures.momentPebble().copy(skin = skin))

    @Test
    fun `a completion sends the proposal with the pebble's domains`() =
        runTest {
            val h = Harness(backgroundScope)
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
            val h = Harness(backgroundScope)
            h.read.moments = emptyMap()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.viewModel.complete()
            advanceUntilIdle()
            assertNull(h.sentSkin)
            assertEquals(CompleteStep.SUCCESS, h.viewModel.uiState.value.flow.step)
        }

    @Test
    fun `a retried read after a failed start still proposes`() =
        runTest {
            val h = Harness(backgroundScope)
            h.read.failNext = java.io.IOException("offline")
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.viewModel.complete()
            advanceUntilIdle()
            assertEquals("tag", h.sentSkin)
            assertEquals(listOf("m-1", "m-1"), h.read.loadedMomentIds)
        }

    @Test
    fun `a retry after a failed write reads again and never overwrites a stored card`() =
        runTest {
            val h = Harness(backgroundScope)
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

            assertEquals(listOf("m-1", "m-1", "m-1"), h.read.loadedMomentIds)
            assertNull(h.sentSkin)
            assertEquals(CompleteStep.SUCCESS, h.viewModel.uiState.value.flow.step)
        }

    @Test
    fun `a retry that finds its own pebble without a card still proposes one`() =
        runTest {
            val h = Harness(backgroundScope)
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
            val h = Harness(backgroundScope)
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
            val h = Harness(backgroundScope)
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
            assertFalse(h.viewModel.uiState.value.flow.isCompleting)
            assertEquals(CompleteStep.LIFE, h.viewModel.uiState.value.flow.step)
        }

    @Test
    fun `a pebble made elsewhere after the start read is never overwritten`() =
        runTest {
            val h = Harness(backgroundScope)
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
            assertFalse(h.viewModel.uiState.value.flow.isCompleting)
        }

    @Test
    fun `a normal completion reads before the write, not only at the start`() =
        runTest {
            val h = Harness(backgroundScope)
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.viewModel.complete()
            advanceUntilIdle()
            assertEquals(listOf("m-1", "m-1"), h.read.loadedMomentIds)
            assertEquals("tag", h.sentSkin)
        }

    @Test
    fun `a pre-write read that fails falls back to the start read`() =
        runTest {
            val h = Harness(backgroundScope)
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
            val h = Harness(backgroundScope)
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.read.momentGate = CompletableDeferred()
            h.viewModel.complete()
            advanceTimeBy(2_900)
            assertTrue(h.write.completed.isEmpty())
            advanceUntilIdle()
            assertEquals("tag", h.sentSkin)
            assertEquals(CompleteStep.SUCCESS, h.viewModel.uiState.value.flow.step)
        }

    @Test
    fun `after a refusal that stored nothing, a pebble found by the next read is someone else's`() =
        runTest {
            val h = Harness(backgroundScope)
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
            val h = Harness(backgroundScope)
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
            val h = Harness(backgroundScope)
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
            val h = Harness(backgroundScope)
            h.read.moments = mapOf("m-1" to photoMoment)
            // Reference data never loaded: d-1 is picked but unknown, so "family" cannot be told.
            h.refs.domains = emptyList()
            h.viewModel.start("m-1")
            advanceUntilIdle()
            h.answerEverything()
            h.viewModel.complete()
            advanceUntilIdle()
            assertNull(h.sentSkin)
            assertEquals(CompleteStep.SUCCESS, h.viewModel.uiState.value.flow.step)
        }

    @Test
    fun `a moment without a photo still proposes when its domains are unknown`() =
        runTest {
            val h = Harness(backgroundScope)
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
            val h = Harness(backgroundScope)
            h.read.failNext = java.io.IOException("offline")
            h.viewModel.start("m-1")
            h.answerEverything()

            h.viewModel.complete()
            advanceUntilIdle()

            assertEquals(1, h.write.completed.size)
            assertEquals(CompleteStep.SUCCESS, h.viewModel.uiState.value.flow.step)
        }
}
