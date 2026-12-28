package app.pbbls.android.features.path

import app.pbbls.android.R
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.KarmaEarnedContent
import app.pbbls.android.core.data.KarmaNotificationService
import app.pbbls.android.core.model.DomainRef
import app.pbbls.android.core.model.EmotionRef
import app.pbbls.android.core.model.KarmaReason
import app.pbbls.android.core.model.PebbleCompletePayload
import app.pbbls.android.testing.FakeAchievementsService
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.MainDispatcherRule
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.inMemorySettings
import app.pbbls.android.testing.postgrestException
import app.pbbls.android.testing.recordEffects
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException

/** Edit pebble (R5): the pebble half of a moment, written with `complete_pebble` and nothing else. */
class EditPebbleViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class Harness(
        scope: CoroutineScope,
        val read: FakeMomentReadService = FakeMomentReadService(),
        val writes: FakeMomentWriteService = FakeMomentWriteService(),
        val achievements: FakeAchievementsService = FakeAchievementsService(),
    ) {
        val karma = KarmaNotificationService(scope)
        val viewModel =
            EditPebbleViewModel(
                moments = read,
                writes = writes,
                karma = karma,
                achievements = achievements,
                haptics = HapticsPreference(inMemorySettings()),
            )
    }

    @Test
    fun `loads the pebble into the form`() =
        runTest {
            val h = Harness(backgroundScope)
            h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail())

            h.viewModel.start("moment-1")
            assertEquals(EditPebbleUiState.Loading, h.viewModel.uiState.value)
            advanceUntilIdle()

            val draft = (h.viewModel.uiState.value as EditPebbleUiState.Content).draft
            assertEquals(UiFixtures.joy.id, draft.emotionId)
            assertEquals("domain-1", draft.domainId)
        }

    @Test
    fun `saving writes the pebble only, reads the karma total around it and checks achievements once`() =
        runTest {
            val h = Harness(backgroundScope)
            h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail())
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.start("moment-1")
            advanceUntilIdle()
            val state = h.viewModel.uiState.value as EditPebbleUiState.Content
            h.viewModel.onDraftChange(state.draft.copy(soulIds = listOf("soul-9")))
            h.viewModel.save()
            advanceUntilIdle()
            assertEquals(
                PebbleCompletePayload("moment-1", UiFixtures.joy.id, 2, 1, null, listOf("soul-9"), null),
                h.writes.completed.single(),
            )
            assertTrue(h.writes.saved.isEmpty())
            assertEquals(listOf("pebble-1", "pebble-1"), h.writes.karmaTotalReads)
            assertTrue(h.writes.karmaReads.isEmpty())
            assertEquals(1, h.achievements.fireCheckCount)
            assertTrue(effects.values.contains(EditPebbleEffect.Saved))
            effects.stop()
        }

    @Test
    fun `an edit of the emotion on a pebble with three domains omits domain_ids`() =
        runTest {
            val h = Harness(backgroundScope)
            val three = listOf("d-a", "d-b", "d-c").map { DomainRef(id = it, slug = "health", name = it) }
            h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail(pebble = UiFixtures.momentPebble(domains = three)))
            h.viewModel.start("moment-1")
            advanceUntilIdle()
            val state = h.viewModel.uiState.value as EditPebbleUiState.Content
            h.viewModel.onDraftChange(state.draft.copy(emotionId = "e-other"))
            h.viewModel.save()
            advanceUntilIdle()
            val sent = h.writes.completed.single()
            assertNull(sent.domainIds)
            assertNull(sent.collectionIds)
            assertEquals("e-other", sent.emotionId)
        }

    @Test
    fun `the preview keeps the second emotion, unless the draft's main one is now the same`() =
        runTest {
            val h = Harness(backgroundScope)
            val second = EmotionRef(id = "emotion-fear", slug = "fear", name = "Fear")
            h.read.moments =
                mapOf("moment-1" to UiFixtures.momentDetail(pebble = UiFixtures.momentPebble().copy(secondaryEmotion = second)))
            h.viewModel.start("moment-1")
            advanceUntilIdle()

            fun state() = h.viewModel.uiState.value as EditPebbleUiState.Content
            assertEquals("pebble-1", state().pebbleId)
            assertEquals(second.id, state().secondEmotionId)

            h.viewModel.onDraftChange(state().draft.copy(emotionId = "emotion-other"))
            assertEquals("kept under another main one", second.id, state().secondEmotionId)

            h.viewModel.onDraftChange(state().draft.copy(emotionId = second.id))
            assertNull("the same twice is once", state().secondEmotionId)

            // Nothing is saved yet: going back brings it back.
            h.viewModel.onDraftChange(state().draft.copy(emotionId = UiFixtures.joy.id))
            assertEquals(second.id, state().secondEmotionId)
        }

    @Test
    fun `changing the domain sends the pick`() =
        runTest {
            val h = Harness(backgroundScope)
            val three = listOf("d-a", "d-b", "d-c").map { DomainRef(id = it, slug = "health", name = it) }
            h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail(pebble = UiFixtures.momentPebble(domains = three)))
            h.viewModel.start("moment-1")
            advanceUntilIdle()
            val state = h.viewModel.uiState.value as EditPebbleUiState.Content
            h.viewModel.onDraftChange(state.draft.copy(domainId = "d-9"))
            h.viewModel.save()
            advanceUntilIdle()
            assertEquals(
                listOf("d-9"),
                h.writes.completed
                    .single()
                    .domainIds,
            )
        }

    @Test
    fun `a moment without your pebble has no pebble to edit`() =
        runTest {
            val h = Harness(backgroundScope)
            h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail(pebble = null))
            h.viewModel.start("moment-1")
            advanceUntilIdle()
            assertEquals(EditPebbleUiState.Error, h.viewModel.uiState.value)
        }

    @Test
    fun `a refusal shows the shared copy and checks nothing`() =
        runTest {
            val h = Harness(backgroundScope)
            h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail())
            h.viewModel.start("moment-1")
            advanceUntilIdle()
            h.writes.failOnComplete = postgrestException("soul_not_owned", sqlState = "42501", status = HttpStatusCode.Forbidden)
            h.viewModel.save()
            advanceUntilIdle()
            val state = h.viewModel.uiState.value as EditPebbleUiState.Content
            assertEquals(R.string.pebble_error_soul_gone, state.saveErrorRes)
            assertFalse(state.isSaving)
            assertEquals(0, h.achievements.fireCheckCount)
            assertTrue(h.writes.karmaReads.isEmpty())
        }

    /** `complete_pebble` records a row only when the total moves (R13): an unchanged total shows nothing. */
    @Test
    fun `a save that earns no karma notifies nothing`() =
        runTest {
            val h = Harness(backgroundScope)
            h.writes.karmaTotalBefore = 7
            h.writes.karmaTotalAfter = 7
            saveSoulsChange(h)

            assertNull(h.karma.activeCapsule)
        }

    @Test
    fun `a save that earns karma notifies what that save earned`() =
        runTest {
            val h = Harness(backgroundScope)
            h.writes.karmaTotalBefore = 7
            h.writes.karmaTotalAfter = 8
            saveSoulsChange(h)

            assertEquals(KarmaEarnedContent(1, KarmaReason.PEBBLE_ENRICHED), h.karma.activeCapsule)
        }

    @Test
    fun `a failed karma read notifies nothing`() =
        runTest {
            val before = Harness(backgroundScope)
            before.writes.karmaTotalBefore = null
            before.writes.karmaTotalAfter = 8
            saveSoulsChange(before)
            assertNull(before.karma.activeCapsule)

            val after = Harness(backgroundScope)
            after.writes.karmaTotalBefore = 7
            after.writes.karmaTotalAfter = null
            saveSoulsChange(after)
            assertNull(after.karma.activeCapsule)
        }

    private fun TestScope.saveSoulsChange(h: Harness) {
        h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail())
        h.viewModel.start("moment-1")
        advanceUntilIdle()
        val state = h.viewModel.uiState.value as EditPebbleUiState.Content
        h.viewModel.onDraftChange(state.draft.copy(soulIds = listOf("soul-9")))
        h.viewModel.save()
        advanceUntilIdle()
    }

    @Test
    fun `an incomplete pebble cannot be saved`() =
        runTest {
            val h = Harness(backgroundScope)
            h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail())
            h.viewModel.start("moment-1")
            advanceUntilIdle()
            val state = h.viewModel.uiState.value as EditPebbleUiState.Content
            h.viewModel.onDraftChange(state.draft.copy(domainId = null))

            assertFalse((h.viewModel.uiState.value as EditPebbleUiState.Content).canSave)
            h.viewModel.save()
            advanceUntilIdle()
            assertTrue(h.writes.completed.isEmpty())
        }

    /** A rotation re-runs the screen's `LaunchedEffect`; it must not discard edits. */
    @Test
    fun `reopening the same moment does not reload over edits in progress`() =
        runTest {
            val h = Harness(backgroundScope)
            h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail())
            h.viewModel.start("moment-1")
            advanceUntilIdle()
            val edited = (h.viewModel.uiState.value as EditPebbleUiState.Content).draft.copy(soulIds = listOf("soul-9"))
            h.viewModel.onDraftChange(edited)

            h.viewModel.start("moment-1")
            advanceUntilIdle()

            assertEquals(listOf("moment-1"), h.read.loadedMomentIds)
            assertEquals(listOf("soul-9"), (h.viewModel.uiState.value as EditPebbleUiState.Content).draft.soulIds)
        }

    @Test
    fun `a failed load is the error state and retry recovers`() =
        runTest {
            val h = Harness(backgroundScope)
            h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail())
            h.read.failNext = IOException("offline")

            h.viewModel.start("moment-1")
            advanceUntilIdle()
            assertEquals(EditPebbleUiState.Error, h.viewModel.uiState.value)

            h.viewModel.retry()
            advanceUntilIdle()

            assertTrue(h.viewModel.uiState.value is EditPebbleUiState.Content)
        }

    @Test
    fun `dismissing reports it and writes nothing`() =
        runTest {
            val h = Harness(backgroundScope)
            h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail())
            val effects = recordEffects(h.viewModel.effects)

            h.viewModel.start("moment-1")
            advanceUntilIdle()
            h.viewModel.dismiss()
            advanceUntilIdle()

            assertTrue(effects.values.contains(EditPebbleEffect.Dismissed))
            assertTrue(h.writes.completed.isEmpty())
            effects.stop()
        }
}
