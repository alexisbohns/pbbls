package app.pbbls.android.features.path

import app.pbbls.android.R
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.KarmaEarnedContent
import app.pbbls.android.core.data.KarmaNotificationService
import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.core.model.DomainRef
import app.pbbls.android.core.model.EmotionRef
import app.pbbls.android.core.model.KarmaReason
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentPebble
import app.pbbls.android.core.model.PebbleCollection
import app.pbbls.android.core.model.PebbleCompletePayload
import app.pbbls.android.core.model.SentenceDraft
import app.pbbls.android.core.model.SentenceQuestion
import app.pbbls.android.core.model.SoulRef
import app.pbbls.android.features.path.sentence.SentenceModel
import app.pbbls.android.testing.FakeAchievementsService
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeReferenceDataService
import app.pbbls.android.testing.MainDispatcherRule
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.inMemorySettings
import app.pbbls.android.testing.postgrestException
import app.pbbls.android.testing.recordEffects
import io.github.jan.supabase.auth.exception.SessionRequiredException
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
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
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

/** Edit pebble (R5): the pebble half of a moment on its sentence, written with `complete_pebble` and nothing else. */
class EditPebbleViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class Harness(
        scope: CoroutineScope,
        detail: MomentDetail = UiFixtures.momentDetail(),
    ) {
        private val detail = detail
        val read = FakeMomentReadService(moments = mapOf("moment-1" to detail))
        val writes = FakeMomentWriteService()
        val achievements = FakeAchievementsService()
        val refs = FakeReferenceDataService(collections = listOf(wins, walks), hasLoaded = true)
        val time = TestTimeSource()
        val karma = KarmaNotificationService(scope)
        val viewModel =
            EditPebbleViewModel(
                moments = read,
                writes = writes,
                karma = karma,
                achievements = achievements,
                haptics = HapticsPreference(inMemorySettings()),
                refs = refs,
                time = time,
            )
        val state get() = viewModel.uiState.value as EditPebbleUiState.Content
        val sent get() = writes.completed.single()

        /** What another device does to the pebble: null takes it off its moment. */
        fun elsewhere(pebble: MomentPebble?) {
            read.moments = mapOf("moment-1" to detail.copy(pebble = pebble))
        }
    }

    /** One tap on a screen that has settled. */
    private fun TestScope.tap(
        h: Harness,
        act: EditPebbleViewModel.() -> Unit,
    ) {
        h.time += 300.milliseconds
        h.viewModel.act()
        advanceUntilIdle()
    }

    private fun TestScope.answer(
        h: Harness,
        act: SentenceModel.() -> Unit,
    ) = tap(h) { machine().act() }

    private fun TestScope.opened(detail: MomentDetail = UiFixtures.momentDetail()): Harness =
        Harness(backgroundScope, detail).also {
            it.viewModel.start("moment-1")
            advanceUntilIdle()
        }

    /** One answer changed, and back on the page. */
    private fun TestScope.changeDuration(
        h: Harness,
        intensity: Int,
    ) {
        tap(h) { openAt(SentenceQuestion.DURATION) }
        answer(h) { pickDuration(intensity) }
        tap(h) { close() }
    }

    /** Opens the domains, picks one more, and saves from there. */
    private fun TestScope.saveAChange(h: Harness) {
        tap(h) { openAt(SentenceQuestion.DOMAIN) }
        answer(h) { toggleDomain("domain-9") }
        tap(h) { save() }
    }

    @Test
    fun `loads both emotions, the main one first, and every domain and collection`() =
        runTest {
            val h = Harness(backgroundScope, rich)
            h.viewModel.start("moment-1")
            assertEquals(EditPebbleUiState.Loading, h.viewModel.uiState.value)
            advanceUntilIdle()

            assertEquals(SentenceDraft(2, 1, listOf(UiFixtures.joy.id, "emotion-fear"), FOUR), h.state.sentence.draft)
            assertEquals(listOf("c-wins", "c-walks"), h.state.collectionIds)
            assertEquals(listOf("soul-1"), h.state.peopleIds)
            assertFalse(h.state.isSentenceOpen)
            assertFalse("nothing to save yet", h.state.canSave)
        }

    @Test
    fun `saving writes the pebble only, reads the karma total around it and checks achievements once`() =
        runTest {
            val h = opened()
            val effects = recordEffects(h.viewModel.effects)
            saveAChange(h)
            assertEquals(
                PebbleCompletePayload(momentId = "moment-1", domainIds = listOf("domain-1", "domain-9")),
                h.sent,
            )
            assertTrue(h.writes.saved.isEmpty())
            assertTrue("people are the moment's", h.writes.people.isEmpty())
            assertTrue("and so is who sees it", h.writes.audiences.isEmpty())
            assertEquals(listOf("pebble-1", "pebble-1"), h.writes.karmaTotalReads)
            assertTrue(h.writes.karmaReads.isEmpty())
            assertEquals(1, h.achievements.fireCheckCount)
            assertEquals(1, effects.values.count { it == EditPebbleEffect.Saved })
            effects.stop()
        }

    @Test
    fun `an edit of the duration sends nothing else, whatever another device changed meanwhile`() =
        runTest {
            val h = opened(rich)
            changeDuration(h, 3)
            h.elsewhere(rich.pebble?.copy(positiveness = -1, secondaryEmotion = null))
            tap(h) { save() }
            assertEquals(PebbleCompletePayload("moment-1", intensity = 3), h.sent)
        }

    @Test
    fun `a collection removed by hand sends an empty list, one picked replaces them`() =
        runTest {
            val none = opened(rich)
            tap(none) { pickCollection(null) }
            tap(none) { save() }
            assertEquals(emptyList<String>(), none.sent.collectionIds)
            assertNull(none.sent.domainIds)

            val one = opened(rich)
            tap(one) { pickCollection("c-walks") }
            tap(one) { save() }
            assertEquals(listOf("c-walks"), one.sent.collectionIds)
        }

    @Test
    fun `two taps on save send one`() =
        runTest {
            val h = opened()
            tap(h) { pickCollection("c-wins") }
            h.writes.gate = CompletableDeferred()
            h.time += 300.milliseconds
            repeat(2) { h.viewModel.save() }
            advanceUntilIdle()
            assertTrue(h.state.isSaving)
            tap(h) { save() }
            h.writes.gate?.complete(Unit)
            advanceUntilIdle()
            assertEquals(1, h.writes.completed.size)
        }

    @Test
    fun `while it saves nothing moves, back included`() =
        runTest {
            val h = opened()
            val effects = recordEffects(h.viewModel.effects)
            tap(h) { pickCollection("c-wins") }
            h.writes.gate = CompletableDeferred()
            tap(h) { save() }
            val saving = h.state
            tap(h) { back() }
            tap(h) { cancel() }
            tap(h) { pickCollection(null) }
            tap(h) { openAt(SentenceQuestion.EMOTION) }
            assertEquals(saving, h.state)
            assertFalse(effects.values.contains(EditPebbleEffect.Dismissed))
            h.writes.gate?.complete(Unit)
            advanceUntilIdle()
            effects.stop()
        }

    @Test
    fun `save with nothing changed leaves without writing`() =
        runTest {
            val h = opened()
            val effects = recordEffects(h.viewModel.effects)
            tap(h) { openAt(SentenceQuestion.DOMAIN) }
            tap(h) { save() }
            assertTrue(h.writes.completed.isEmpty())
            assertTrue(effects.values.contains(EditPebbleEffect.Dismissed))
            effects.stop()
        }

    @Test
    fun `the tap that validated the emotions does not save`() =
        runTest {
            val h = opened()
            val effects = recordEffects(h.viewModel.effects)
            tap(h) { openAt(SentenceQuestion.EMOTION) }
            answer(h) { validate() }
            h.time += 299.milliseconds
            h.viewModel.save()
            advanceUntilIdle()
            assertEquals(SentenceQuestion.DOMAIN, h.state.sentence.question)
            assertFalse(effects.values.contains(EditPebbleEffect.Dismissed))
            effects.stop()
        }

    // --- the ways back ---

    @Test
    fun `back closes the list, then walks to the question it was opened at, then closes the sentence, then leaves`() =
        runTest {
            val h = opened()
            val effects = recordEffects(h.viewModel.effects)
            tap(h) { openAt(SentenceQuestion.POLARITY) }
            answer(h) { accept() }
            answer(h) { openList() }
            assertTrue(h.state.sentence.isListOpen)

            tap(h) { back() }
            assertFalse(h.state.sentence.isListOpen)
            assertEquals(SentenceQuestion.EMOTION, h.state.sentence.question)
            tap(h) { back() }
            assertEquals(SentenceQuestion.POLARITY, h.state.sentence.question)
            assertTrue(h.state.isSentenceOpen)
            tap(h) { back() }
            assertFalse(h.state.isSentenceOpen)
            assertFalse(effects.values.contains(EditPebbleEffect.Dismissed))
            tap(h) { back() }
            assertTrue(effects.values.contains(EditPebbleEffect.Dismissed))
            effects.stop()
        }

    @Test
    fun `closing the sentence keeps its answers, and a double press closes it once`() =
        runTest {
            val h = opened()
            val effects = recordEffects(h.viewModel.effects)
            tap(h) { openAt(SentenceQuestion.DURATION) }
            answer(h) { pickDuration(1) }
            tap(h) { close() }
            // Cancel and Save stand where back and ✕ were.
            h.time += 299.milliseconds
            h.viewModel.cancel()
            h.viewModel.save()
            h.viewModel.back()
            h.viewModel.openAt(SentenceQuestion.DOMAIN)
            advanceUntilIdle()
            assertEquals(1, h.state.sentence.draft.intensity)
            assertFalse(h.state.isSentenceOpen || h.state.asksToLeave || h.state.isSaving)
            assertEquals(listOf<EditPebbleEffect>(), effects.values.filterNot { it is EditPebbleEffect.Haptic })
            assertTrue(h.state.canSave)
            effects.stop()
        }

    @Test
    fun `a question opened again settles again`() =
        runTest {
            val h = opened()
            tap(h) { openAt(SentenceQuestion.DOMAIN) }
            tap(h) { close() }
            tap(h) { openAt(SentenceQuestion.DOMAIN) }
            h.viewModel.machine().toggleDomain("domain-9")
            h.viewModel.save()
            advanceUntilIdle()
            assertEquals(listOf("domain-1"), h.state.sentence.draft.domainIds)
            assertTrue(h.state.isSentenceOpen)
            assertFalse(h.state.isSaving)
        }

    /** The page has just come: its lines are there to press, and the sentence has not settled. */
    @Test
    fun `a line pressed too early opens nothing, rather than another question`() =
        runTest {
            val h = opened()
            h.time += 299.milliseconds
            h.viewModel.openAt(SentenceQuestion.DURATION)
            advanceUntilIdle()
            assertFalse(h.state.isSentenceOpen)
            h.time += 1.milliseconds
            h.viewModel.openAt(SentenceQuestion.DURATION)
            advanceUntilIdle()
            assertTrue(h.state.isSentenceOpen)
            assertEquals(SentenceQuestion.DURATION, h.state.sentence.question)
        }

    @Test
    fun `leaving with a change asks first, and an answer put back is no change`() =
        runTest {
            val h = opened()
            val effects = recordEffects(h.viewModel.effects)
            tap(h) { pickCollection("c-wins") }
            tap(h) { back() }
            assertTrue(h.state.asksToLeave)
            tap(h) { keepEditing() }
            assertFalse(h.state.asksToLeave)
            assertEquals(listOf("c-wins"), h.state.collectionIds)
            assertFalse(effects.values.contains(EditPebbleEffect.Dismissed))

            tap(h) { cancel() }
            assertTrue(h.state.asksToLeave)
            tap(h) { discard() }
            assertTrue(effects.values.contains(EditPebbleEffect.Dismissed))
            assertTrue(h.writes.completed.isEmpty())
            effects.stop()

            val undone = opened()
            val left = recordEffects(undone.viewModel.effects)
            tap(undone) { pickCollection("c-wins") }
            tap(undone) { pickCollection(null) }
            tap(undone) { back() }
            assertFalse(undone.state.asksToLeave)
            assertTrue(left.values.contains(EditPebbleEffect.Dismissed))
            left.stop()
        }

    // --- what goes wrong ---

    @Test
    fun `a refusal keeps every answer, shows the shared copy and checks nothing`() =
        runTest {
            val h = opened(rich)
            tap(h) { openAt(SentenceQuestion.EMOTION) }
            answer(h) { toggleEmotion("emotion-fear") }
            answer(h) { validate() }
            h.writes.failOnComplete = postgrestException("no", sqlState = "42501", status = HttpStatusCode.Forbidden)
            val effects = recordEffects(h.viewModel.effects)
            tap(h) { save() }
            assertEquals(R.string.record_signed_out_error, h.state.saveErrorRes)
            assertFalse(h.state.isGone || h.state.isUnsure)
            assertFalse(h.state.isSaving)
            assertTrue(h.state.isSentenceOpen)
            assertEquals(listOf(UiFixtures.joy.id), h.state.sentence.draft.emotionIds)
            assertTrue(effects.values.contains(EditPebbleEffect.Haptic(TapHaptic.WARNING)))
            assertEquals(0, h.achievements.fireCheckCount)
            assertTrue(h.writes.karmaReads.isEmpty())
            effects.stop()

            tap(h) { save() }
            assertEquals(listOf(UiFixtures.joy.id), h.sent.emotionIds)
        }

    @Test
    fun `an answer changed after a failure takes its line away`() =
        runTest {
            val h = opened()
            h.writes.failOnComplete = IOException("offline")
            saveAChange(h)
            assertEquals(R.string.moment_save_error_generic, h.state.saveErrorRes)
            answer(h) { toggleDomain("domain-8") }
            assertNull(h.state.saveErrorRes)
        }

    /** The server may hold the new collection: none put back is a change again, and is said. */
    @Test
    fun `after a lost answer the first answers can still be saved back`() =
        runTest {
            val h = opened()
            tap(h) { pickCollection("c-wins") }
            h.writes.failOnComplete = IOException("the answer was lost")
            tap(h) { save() }
            assertEquals(R.string.moment_save_error_generic, h.state.saveErrorRes)
            assertEquals(listOf("c-wins"), h.state.collectionIds)
            tap(h) { pickCollection(null) }
            assertTrue(h.state.canSave)
            tap(h) { save() }
            assertEquals(emptyList<String>(), h.sent.collectionIds)
        }

    @Test
    fun `a refused collection leaves only once a fresh list no longer has it`() =
        runTest {
            val gone = postgrestException("collection_not_owned", sqlState = "42501", status = HttpStatusCode.Forbidden)
            val h = opened(rich)
            tap(h) { openAt(SentenceQuestion.DURATION) }
            answer(h) { pickDuration(3) }
            tap(h) { close() }
            tap(h) { pickCollection("c-gone") }

            h.refs.refreshFails = true
            h.writes.failOnComplete = gone
            tap(h) { save() }
            assertEquals("no fresh list, no verdict", listOf("c-gone"), h.state.collectionIds)
            assertEquals(R.string.pebble_error_collection_gone, h.state.saveErrorRes)

            h.refs.refreshFails = false
            h.writes.failOnComplete = gone
            tap(h) { save() }
            assertEquals("back to what the pebble has", listOf("c-wins", "c-walks"), h.state.collectionIds)
            assertEquals(R.string.pebble_error_collection_gone, h.state.saveErrorRes)

            tap(h) { save() }
            assertEquals("those of the pebble are not erased", PebbleCompletePayload("moment-1", intensity = 3), h.sent)
        }

    @Test
    fun `a collection still on the fresh list stays picked`() =
        runTest {
            val h = opened()
            tap(h) { pickCollection("c-wins") }
            h.writes.failOnComplete = postgrestException("collection_not_owned", sqlState = "42501", status = HttpStatusCode.Forbidden)
            tap(h) { save() }
            assertEquals(1, h.refs.refreshCollectionsCount)
            assertEquals(listOf("c-wins"), h.state.collectionIds)
        }

    // --- changed or removed elsewhere (contract, point 13) ---

    /** Nothing is written, nothing is offered again, and there is nothing left to ask about on the way out. */
    private fun TestScope.assertGone(
        h: Harness,
        line: Int = R.string.pebble_error_gone,
        writes: Int = 0,
    ) {
        assertEquals(writes, h.writes.completed.size)
        assertEquals(line, h.state.saveErrorRes)
        assertTrue(h.state.isGone)
        assertFalse(h.state.isSaving || h.state.canSave)
        changeDuration(h, 1)
        assertEquals("another answer does not bring it back", line, h.state.saveErrorRes)
        tap(h) { save() }
        assertEquals(writes, h.writes.completed.size)
        val effects = recordEffects(h.viewModel.effects)
        tap(h) { back() }
        assertFalse(h.state.asksToLeave)
        assertTrue(effects.values.contains(EditPebbleEffect.Dismissed))
        effects.stop()
        assertEquals(0, h.achievements.fireCheckCount)
    }

    @Test
    fun `a pebble deleted elsewhere is not made again`() =
        runTest {
            val h = opened()
            changeDuration(h, 3)
            h.elsewhere(null)
            tap(h) { save() }
            assertGone(h)
        }

    @Test
    fun `a pebble deleted then made again elsewhere is left alone`() =
        runTest {
            val h = opened()
            changeDuration(h, 3)
            h.elsewhere(UiFixtures.momentPebble(id = "pebble-2"))
            tap(h) { save() }
            assertGone(h)
        }

    @Test
    fun `the pebble is looked for last, nothing is read between that and the write`() =
        runTest {
            val h = opened()
            changeDuration(h, 3)
            h.writes.onKarmaTotal = { h.elsewhere(null) }
            tap(h) { save() }
            assertGone(h)
        }

    /** The server asks for what a new pebble needs only when there is none to change. */
    @Test
    fun `a pebble deleted during the write is gone too`() =
        runTest {
            for (missing in listOf("pebble_needs_emotion", "pebble_needs_valence", "pebble_needs_domain")) {
                val h = opened()
                changeDuration(h, 3)
                h.writes.failOnComplete = postgrestException(missing)
                tap(h) { save() }
                assertGone(h)
            }
        }

    @Test
    fun `a moment deleted elsewhere says so`() =
        runTest {
            val before = opened()
            changeDuration(before, 3)
            before.read.moments = emptyMap()
            tap(before) { save() }
            assertGone(before, R.string.moment_error_not_found)

            val during = opened()
            changeDuration(during, 3)
            during.writes.failOnComplete = postgrestException("moment_not_found", sqlState = "P0002")
            tap(during) { save() }
            assertGone(during, R.string.moment_error_not_found)
        }

    @Test
    fun `without the read nothing is sent, the answers stay and it can be tried again`() =
        runTest {
            val h = opened()
            changeDuration(h, 3)
            h.read.failNext = IOException("offline")
            tap(h) { save() }
            assertTrue(h.writes.completed.isEmpty())
            assertEquals(R.string.moment_save_error_generic, h.state.saveErrorRes)
            assertEquals(3, h.state.sentence.draft.intensity)
            assertTrue(h.state.canSave)
            assertFalse("nothing was sent", h.state.isGone || h.state.isUnsure)
            tap(h) { save() }
            assertEquals(3, h.sent.intensity)
        }

    // --- lost answers ---

    @Test
    fun `a lost answer is looked for once, and not said to fail when the pebble holds what was sent`() =
        runTest {
            val h = opened()
            val effects = recordEffects(h.viewModel.effects)
            h.writes.karmaTotalBefore = 7
            h.writes.karmaTotalAfter = 8
            changeDuration(h, 3)
            h.writes.loseCompleteAnswer = true
            h.writes.onComplete = { h.elsewhere(UiFixtures.momentPebble().copy(intensity = 3)) }
            tap(h) { save() }
            assertNull(h.state.saveErrorRes)
            assertEquals(1, effects.values.count { it == EditPebbleEffect.Saved })
            assertEquals(KarmaEarnedContent(1, KarmaReason.PEBBLE_ENRICHED), h.karma.activeCapsule)
            assertEquals(1, h.achievements.fireCheckCount)
            assertEquals("the page, before the write, after it", 3, h.read.loadedMomentIds.size)
            effects.stop()
        }

    @Test
    fun `another pebble that holds the same is not this save`() =
        runTest {
            val h = opened()
            changeDuration(h, 3)
            h.writes.failOnComplete = IOException("the answer was lost")
            h.writes.onComplete = { h.elsewhere(UiFixtures.momentPebble(id = "pebble-2").copy(intensity = 3)) }
            tap(h) { save() }
            assertEquals(R.string.moment_save_error_generic, h.state.saveErrorRes)
            assertTrue(h.state.isUnsure)
            tap(h) { save() }
            assertGone(h)
        }

    /** What [MomentReadService][app.pbbls.android.core.data.MomentReadService] throws while the library has no live session. */
    @Test
    fun `a read without a session never says the pebble is gone, before the write nor after a lost answer`() =
        runTest {
            val before = opened()
            changeDuration(before, 3)
            before.read.failMoment = SessionRequiredException("no session")
            tap(before) { save() }
            assertTrue(before.writes.completed.isEmpty())
            assertFalse(before.state.isUnsure)

            val after = opened()
            changeDuration(after, 3)
            after.writes.loseCompleteAnswer = true
            after.writes.onComplete = { after.read.failMoment = SessionRequiredException("no session") }
            tap(after) { save() }
            assertEquals(1, after.writes.completed.size)

            for (h in listOf(before, after)) {
                assertFalse(h.state.isGone)
                assertEquals(R.string.moment_save_error_generic, h.state.saveErrorRes)
                assertEquals(3, h.state.sentence.draft.intensity)
                assertTrue(h.state.canSave)
            }
        }

    /** The answer is lost, and so is the check: the server may hold what was sent. */
    private fun TestScope.loseASave(h: Harness) {
        h.writes.loseCompleteAnswer = true
        h.writes.onComplete = { h.read.failMoment = IOException("offline") }
        tap(h) { save() }
        h.writes.onComplete = {}
        h.read.failMoment = null
        assertEquals(R.string.moment_save_error_generic, h.state.saveErrorRes)
    }

    @Test
    fun `an answer put back after an unanswered save is sent again`() =
        runTest {
            val h = opened()
            changeDuration(h, 3)
            loseASave(h)
            changeDuration(h, 2)
            assertTrue(h.state.canSave)
            tap(h) { save() }
            assertEquals(listOf(3, 2).map { PebbleCompletePayload("moment-1", intensity = it) }, h.writes.completed)
        }

    @Test
    fun `trying again after an unanswered save says what the edit earned`() =
        runTest {
            val h = opened()
            h.writes.karmaTotalBefore = 7
            h.writes.karmaTotalAfter = 8
            changeDuration(h, 3)
            loseASave(h)
            tap(h) { save() }
            assertEquals(2, h.writes.completed.size)
            assertEquals(KarmaEarnedContent(1, KarmaReason.PEBBLE_ENRICHED), h.karma.activeCapsule)
        }

    @Test
    fun `leaving says that nothing is saved only when that is known`() =
        runTest {
            val h = opened()
            changeDuration(h, 3)
            h.read.failNext = IOException("offline")
            tap(h) { save() }
            tap(h) { cancel() }
            assertTrue(h.state.asksToLeave)
            assertFalse(h.state.isUnsure)
            tap(h) { keepEditing() }
            loseASave(h)
            tap(h) { cancel() }
            assertTrue(h.state.asksToLeave)
            assertTrue(h.state.isUnsure)
        }

    // --- karma ---

    /** `complete_pebble` records a row only when the total moves (R13): an unchanged total shows nothing. */
    @Test
    fun `a save that earns no karma notifies nothing`() =
        runTest {
            val h = opened()
            h.writes.karmaTotalBefore = 7
            h.writes.karmaTotalAfter = 7
            saveAChange(h)
            assertNull(h.karma.activeCapsule)
        }

    @Test
    fun `a save that earns karma notifies what that save earned`() =
        runTest {
            val h = opened()
            h.writes.karmaTotalBefore = 7
            h.writes.karmaTotalAfter = 8
            saveAChange(h)
            assertEquals(KarmaEarnedContent(1, KarmaReason.PEBBLE_ENRICHED), h.karma.activeCapsule)
        }

    @Test
    fun `a failed karma read notifies nothing`() =
        runTest {
            val before = opened()
            before.writes.karmaTotalBefore = null
            before.writes.karmaTotalAfter = 8
            saveAChange(before)
            assertNull(before.karma.activeCapsule)

            val after = opened()
            after.writes.karmaTotalBefore = 7
            after.writes.karmaTotalAfter = null
            saveAChange(after)
            assertNull(after.karma.activeCapsule)
        }

    // --- the load ---

    @Test
    fun `a moment without your pebble has no pebble to edit`() =
        runTest {
            val h = opened(UiFixtures.momentDetail(pebble = null))
            assertEquals(EditPebbleUiState.Error, h.viewModel.uiState.value)
        }

    @Test
    fun `an incomplete pebble cannot be saved`() =
        runTest {
            val h = opened()
            tap(h) { openAt(SentenceQuestion.DOMAIN) }
            answer(h) { toggleDomain("domain-1") }
            assertFalse(h.state.canSave)
            tap(h) { save() }
            assertTrue(h.writes.completed.isEmpty())
            assertFalse(h.state.isSaving)
        }

    /** A rotation re-runs the screen's `LaunchedEffect`; it must not discard edits. */
    @Test
    fun `reopening the same moment does not reload over edits in progress`() =
        runTest {
            val h = opened()
            tap(h) { openAt(SentenceQuestion.DOMAIN) }
            answer(h) { toggleDomain("domain-9") }
            h.viewModel.start("moment-1")
            advanceUntilIdle()
            assertEquals(listOf("moment-1"), h.read.loadedMomentIds)
            assertEquals(listOf("domain-1", "domain-9"), h.state.sentence.draft.domainIds)
        }

    @Test
    fun `a failed load is the error state and retry recovers`() =
        runTest {
            val h = Harness(backgroundScope)
            h.read.failNext = IOException("offline")
            h.viewModel.start("moment-1")
            advanceUntilIdle()
            assertEquals(EditPebbleUiState.Error, h.viewModel.uiState.value)

            h.viewModel.retry()
            advanceUntilIdle()
            assertEquals(
                listOf(UiFixtures.joy.id),
                h.state.sentence.draft.emotionIds,
            )
        }

    @Test
    fun `leaving before it is loaded, or untouched, asks nothing and writes nothing`() =
        runTest {
            val h = Harness(backgroundScope)
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.start("moment-1")
            h.viewModel.back()
            advanceUntilIdle()
            assertTrue(effects.values.contains(EditPebbleEffect.Dismissed))
            tap(h) { cancel() }
            assertFalse(h.state.asksToLeave)
            assertTrue(h.writes.completed.isEmpty())
            effects.stop()
        }

    private companion object {
        val wins = PebbleCollection(id = "c-wins", name = "Wins")
        val walks = PebbleCollection(id = "c-walks", name = "Walks")
        val FOUR = listOf("d-1", "d-2", "d-3", "d-4")

        /** What an older build or the web may have stored. */
        val rich =
            UiFixtures.momentDetail(
                souls = listOf(SoulRef("soul-1", "Maya")),
                pebble =
                    UiFixtures
                        .momentPebble(
                            domains = FOUR.map { DomainRef(id = it, slug = "health", name = it) },
                            collections = listOf(wins, walks),
                        ).copy(secondaryEmotion = EmotionRef(id = "emotion-fear", slug = "fear", name = "Fear")),
            )
    }

    @Test
    fun `a save that fails like the last is another failure`() =
        runTest {
            val h = opened()
            repeat(2) {
                h.writes.failOnComplete = IOException("offline")
                if (it == 0) saveAChange(h) else tap(h) { save() }
            }
            assertEquals(2, h.state.saveFailures)
        }
}
