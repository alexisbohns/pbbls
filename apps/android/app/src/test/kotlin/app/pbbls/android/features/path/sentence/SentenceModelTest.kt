package app.pbbls.android.features.path.sentence

import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.core.model.SentenceDraft
import app.pbbls.android.core.model.SentenceQuestion
import app.pbbls.android.core.model.SentenceQuestion.DOMAIN
import app.pbbls.android.core.model.SentenceQuestion.DURATION
import app.pbbls.android.core.model.SentenceQuestion.EMOTION
import app.pbbls.android.core.model.SentenceQuestion.POLARITY
import app.pbbls.android.core.model.firstQuestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

/** The cases of the web's `sentence.test.ts`, then the settle, which the web keeps in its component. */
class SentenceModelTest {
    private val haptics = mutableListOf<TapHaptic>()
    private val time = TestTimeSource()

    private val answered = SentenceDraft(intensity = 2, positiveness = 1, emotionIds = listOf("e1"), domainIds = listOf("d1"))

    /** A model whose first screen has settled. */
    private fun model(
        question: SentenceQuestion = DURATION,
        draft: SentenceDraft = answered,
        isListOpen: Boolean = false,
    ) = SentenceModel({ haptics += it }, SentenceState(draft, question, isListOpen), time).also { settle() }

    private fun settle() {
        time += 300.milliseconds
    }

    /** One tap, once the screen has settled. */
    private fun SentenceModel.tap(act: SentenceModel.() -> Unit): SentenceState {
        settle()
        act()
        return state.value
    }

    private val SentenceModel.draft get() = state.value.draft
    private val SentenceModel.question get() = state.value.question

    @Test
    fun `nothing is stored before an answer is accepted`() {
        val fresh = SentenceModel({ haptics += it })
        assertEquals(SentenceState(SentenceDraft(), DURATION, isListOpen = false, phase = SentencePhase.OPEN), fresh.state.value)
        assertEquals(SentenceDraft(null, null, emptyList(), emptyList(), null, emptyList()), fresh.state.value.draft)
        assertEquals(listOf(DURATION, POLARITY, EMOTION, DOMAIN), SentenceQuestion.entries)
        assertTrue(haptics.isEmpty())
    }

    @Test
    fun `a tapped duration or polarity moves on, with one buzz each`() {
        val model = model(draft = SentenceDraft())
        assertEquals(SentenceState(SentenceDraft(intensity = 3), POLARITY), model.tap { pickDuration(3) })
        assertEquals(SentenceState(SentenceDraft(intensity = 3, positiveness = -1), EMOTION), model.tap { pickPolarity(-1) })
        assertEquals(listOf(TapHaptic.SELECTION, TapHaptic.SELECTION), haptics)
    }

    @Test
    fun `accepting takes the pale default, my day then neutral, each on its own`() {
        val model = model(draft = SentenceDraft())
        assertEquals(SentenceState(SentenceDraft(intensity = 1), POLARITY), model.tap { accept() })
        assertEquals(SentenceState(SentenceDraft(intensity = 1, positiveness = 0), EMOTION), model.tap { accept() })
        assertEquals(listOf(TapHaptic.ADVANCE, TapHaptic.ADVANCE), haptics)
    }

    @Test
    fun `accepting keeps an answer already given`() {
        val given = answered.copy(intensity = 3, positiveness = -1)
        val model = model(draft = given)
        model.tap { accept() }
        assertEquals(SentenceState(given, EMOTION), model.tap { accept() })
    }

    @Test
    fun `an answer to another question is nothing`() {
        val model = model(POLARITY)
        val before = model.state.value
        assertSame(before, model.tap { pickDuration(3) })
        assertSame(before, model.tap { toggleEmotion("e9") })
        assertSame(before, model.tap { toggleDomain("d9") })
        val first = model(DURATION)
        val start = first.state.value
        assertSame(start, first.tap { pickPolarity(1) })
        assertTrue(haptics.isEmpty())
    }

    @Test
    fun `changing the duration or the polarity keeps the emotions`() {
        val two = answered.copy(emotionIds = listOf("e1", "e2"))
        assertEquals(listOf("e1", "e2"), model(DURATION, two).tap { pickDuration(1) }.draft.emotionIds)
        assertEquals(listOf("e1", "e2"), model(POLARITY, two).tap { pickPolarity(-1) }.draft.emotionIds)
    }

    @Test
    fun `accepting on the emotions and the domains opens the list`() {
        assertEquals(SentenceState(answered, EMOTION, isListOpen = true), model(EMOTION).tap { accept() })
        assertEquals(SentenceState(answered, DOMAIN, isListOpen = true), model(DOMAIN).tap { accept() })
        val open = model(DOMAIN, isListOpen = true)
        val before = open.state.value
        assertSame(before, open.tap { accept() })
    }

    @Test
    fun `only the last two questions have a list, and it closes`() {
        assertTrue(model(EMOTION).tap { openList() }.isListOpen)
        assertFalse(model(DURATION).tap { openList() }.isListOpen)
        val model = model(DOMAIN)
        model.tap { openList() }
        assertEquals(SentenceState(answered, DOMAIN), model.tap { closeList() })
    }

    @Test
    fun `tapping the chosen emotion clears it, and nothing advances`() {
        val none = answered.copy(emotionIds = emptyList())
        val model = model(EMOTION, none)
        assertEquals(SentenceState(answered.copy(emotionIds = listOf("e2")), EMOTION), model.tap { toggleEmotion("e2") })
        assertEquals(SentenceState(none, EMOTION), model.tap { toggleEmotion("e2") })
    }

    @Test
    fun `a second emotion is kept after the first, and a third does nothing`() {
        val model = model(EMOTION)
        val two = model.tap { toggleEmotion("a") }
        assertEquals(listOf("e1", "a"), two.draft.emotionIds)
        haptics.clear()
        assertSame(two, model.tap { toggleEmotion("b") })
        assertTrue(haptics.isEmpty())
    }

    @Test
    fun `clearing the main emotion promotes the second`() {
        val model = model(EMOTION, answered.copy(emotionIds = listOf("e1", "e2")))
        assertEquals(listOf("e2"), model.tap { toggleEmotion("e1") }.draft.emotionIds)
        assertEquals(listOf("e2", "e1"), model.tap { toggleEmotion("e1") }.draft.emotionIds)
    }

    @Test
    fun `validating goes from the emotions to the domains, from their list too`() {
        assertEquals(SentenceState(answered, DOMAIN), model(EMOTION).tap { validate() })
        assertEquals(SentenceState(answered, DOMAIN), model(EMOTION, isListOpen = true).tap { validate() })
    }

    @Test
    fun `validating without an emotion does nothing`() {
        val model = model(EMOTION, answered.copy(emotionIds = emptyList()), isListOpen = true)
        val before = model.state.value
        assertSame(before, model.tap { validate() })
        assertTrue(haptics.isEmpty())
    }

    @Test
    fun `validating the domain list returns to the sentence`() {
        val model = model(DOMAIN, isListOpen = true)
        assertEquals(SentenceState(answered, DOMAIN), model.tap { validate() })
        assertEquals(SentenceState(answered, DOMAIN), model.tap { validate() })
    }

    @Test
    fun `a fourth domain does nothing, and the order tapped is kept`() {
        val model = model(DOMAIN, answered.copy(domainIds = emptyList()))
        listOf("c", "a", "b").forEach { id -> model.tap { toggleDomain(id) } }
        val three = model.state.value
        assertEquals(listOf("c", "a", "b"), three.draft.domainIds)
        assertSame(three, model.tap { toggleDomain("d") })
        assertEquals(listOf("c", "b"), model.tap { toggleDomain("a") }.draft.domainIds)
    }

    @Test
    fun `opening at a question closes the list and erases nothing`() {
        assertEquals(SentenceState(answered, DURATION), model(DOMAIN, isListOpen = true).tap { openAt(DURATION) })
    }

    /** Edit pebble's page was over it: the tap that opened it must not answer it too. */
    @Test
    fun `opened again at the question it was left on, it settles again`() {
        val model = model(DURATION)
        model.openAt(DURATION)
        model.pickDuration(3)
        assertEquals(answered, model.draft)
        assertEquals(listOf(TapHaptic.ADVANCE), haptics)
        assertEquals(3, model.tap { pickDuration(3) }.draft.intensity)
    }

    @Test
    fun `back stops at the question it was opened at`() {
        val model = model(DOMAIN, isListOpen = true)
        assertTrue(model.back(first = EMOTION))
        settle()
        assertTrue(model.back(first = EMOTION))
        assertTrue("the same tap", model.back(first = EMOTION))
        settle()
        assertFalse(model.back(first = EMOTION))
        assertEquals(EMOTION, model.question)
    }

    @Test
    fun `back closes the list, then goes one question back, then is the caller's`() {
        val model = model(DOMAIN, isListOpen = true)
        val questions =
            List(4) {
                settle()
                assertTrue(model.back())
                assertEquals(answered, model.draft)
                model.question
            }
        assertEquals(listOf(DOMAIN, EMOTION, POLARITY, DURATION), questions)
        settle()
        haptics.clear()
        assertFalse(model.back())
        assertTrue(haptics.isEmpty())
    }

    @Test
    fun `a sentence reopens on its first question with no answer, silently, or on the domains`() {
        fun restored(draft: SentenceDraft) = model(draft = SentenceDraft()).apply { restore(draft) }.state.value
        assertEquals(SentenceState(SentenceDraft(), DURATION), restored(SentenceDraft()))
        assertEquals(DURATION, restored(SentenceDraft(positiveness = 1, emotionIds = listOf("e1"))).question)
        assertEquals(POLARITY, restored(SentenceDraft(intensity = 1)).question)
        assertEquals(EMOTION, restored(SentenceDraft(intensity = 1, positiveness = 0)).question)
        assertEquals(DOMAIN, restored(answered.copy(domainIds = emptyList())).question)
        assertEquals(SentenceState(answered, DOMAIN), restored(answered))
        assertEquals(DOMAIN, firstQuestion(answered))
        assertTrue(haptics.isEmpty())
    }

    @Test
    fun `a sentence started before its draft came back keeps its answers and takes the draft's people`() {
        val stored = answered.copy(pendingSoulIds = listOf("s-lea"))
        val started = model(draft = SentenceDraft())
        started.tap { pickDuration(3) }
        started.restore(stored)
        assertEquals(SentenceState(SentenceDraft(intensity = 3, pendingSoulIds = listOf("s-lea")), POLARITY), started.state.value)

        val sending = model(DOMAIN)
        assertTrue(sending.beginSending())
        sending.restore(stored.copy(intensity = 1))
        assertEquals(answered.copy(pendingSoulIds = listOf("s-lea")), sending.draft)
        assertEquals(SentencePhase.SENDING, sending.state.value.phase)
    }

    /** They were retired since the draft was kept: found out later, whatever is on screen, and while sending too. */
    @Test
    fun `domains are taken off silently`() {
        val model = model(DOMAIN, answered.copy(domainIds = listOf("d1", "d2")))
        assertTrue(model.beginSending())
        model.takeOffRetired(restored = listOf("d1", "d2"), kept = listOf("d2"))
        assertEquals(listOf("d2"), model.draft.domainIds)
        assertTrue(haptics.isEmpty())
        val now = model.state.value
        model.takeOffRetired(restored = listOf("d1", "d2"), kept = listOf("d2"))
        assertSame(now, model.state.value)
    }

    /** An older draft may hold more than three: the cut to three came before anyone knew one was retired. */
    @Test
    fun `a domain cut from an older draft comes back in the retired one's place, unless the domains were touched`() {
        val older = listOf("gone", "d1", "d2")
        val kept = listOf("d1", "d2", "d3")
        val untouched = model(DOMAIN, answered.copy(domainIds = older))
        untouched.takeOffRetired(older, kept)
        assertEquals(kept, untouched.draft.domainIds)

        val touched = model(DOMAIN, answered.copy(domainIds = older))
        touched.toggleDomain("d2")
        touched.takeOffRetired(older, kept)
        assertEquals(listOf("d1"), touched.draft.domainIds)
        assertTrue(haptics.size == 1)
    }

    @Test
    fun `opening a question says whether it did`() {
        val model = model(DOMAIN)
        assertTrue(model.openAt(POLARITY))
        assertFalse("not settled", model.openAt(DURATION))
        assertEquals(POLARITY, model.question)
        time += SentenceModel.SETTLE
        assertTrue(model.openAt(DURATION))
        assertEquals(DURATION, model.question)
    }

    @Test
    fun `the people left to add are the caller's to settle, while sending too`() {
        val model = model(DOMAIN, answered.copy(pendingSoulIds = listOf("s1", "s2")))
        assertTrue(model.beginSending())
        model.settlePendingPeople(listOf("s2"))
        assertEquals(listOf("s2"), model.draft.pendingSoulIds)
        val settled = model.state.value
        model.settlePendingPeople(listOf("s2"))
        assertSame(settled, model.state.value)
    }

    @Test
    fun `only a complete sentence is sent, and two taps send one`() {
        for (missing in listOf(
            answered.copy(intensity = null),
            answered.copy(positiveness = null),
            answered.copy(emotionIds = emptyList()),
            answered.copy(domainIds = emptyList()),
        )) {
            assertFalse(model(DOMAIN, missing).beginSending())
        }
        assertTrue("an older pebble's four domains", model(DOMAIN, answered.copy(domainIds = listOf("a", "b", "c", "d"))).beginSending())
        val model = model(DOMAIN)
        assertTrue(model.beginSending())
        settle()
        assertFalse(model.beginSending())
    }

    @Test
    fun `nothing changes while the sentence is sent, and a failure gives it back whole`() {
        val model = model(DOMAIN)
        assertTrue(model.beginSending())
        val sending = model.state.value
        everyTap(model)
        assertSame(sending, model.state.value)
        assertTrue("back is held", model.back())
        haptics.clear()
        model.sendingFailed()
        assertEquals(SentenceState(answered, DOMAIN), model.state.value)
        assertEquals(listOf(TapHaptic.WARNING), haptics)
        settle()
        assertTrue(model.beginSending())
    }

    @Test
    fun `given up in silence, a sending leaves the sentence as it was`() {
        val model = model(DOMAIN)
        assertTrue(model.beginSending())
        haptics.clear()
        model.cancelSending()
        assertEquals(SentenceState(answered, DOMAIN), model.state.value)
        assertTrue(haptics.isEmpty())
    }

    @Test
    fun `nothing leaves a sentence that was sent`() {
        val model = model(DOMAIN)
        model.beginSending()
        model.done()
        val done = model.state.value
        assertEquals(SentenceState(answered, DOMAIN, phase = SentencePhase.DONE), done)
        everyTap(model)
        model.restore(SentenceDraft())
        model.sendingFailed()
        model.cancelSending()
        assertSame(done, model.state.value)
    }

    private fun everyTap(model: SentenceModel) {
        SentenceQuestion.entries.forEach { question -> model.tap { openAt(question) } }
        model.tap { accept() }
        model.tap { validate() }
        model.tap { openList() }
        model.tap { closeList() }
        model.tap { pickDuration(1) }
        model.tap { pickPolarity(0) }
        model.tap { toggleEmotion("e9") }
        model.tap { toggleDomain("d9") }
        model.tap { back() }
    }

    @Test
    fun `a tap within 300 ms of a change of screen is the same tap`() {
        val model = model(draft = SentenceDraft())
        model.pickDuration(3)
        val second = model.state.value
        time += 299.milliseconds
        model.pickPolarity(1)
        model.accept()
        assertTrue("held, not the caller's", model.back())
        assertSame(second, model.state.value)
        time += 1.milliseconds
        model.pickPolarity(1)
        assertEquals(EMOTION, model.question)
    }

    @Test
    fun `the list opening and closing settles too, and so does the first screen`() {
        val fresh = SentenceModel({ haptics += it }, SentenceState(answered, EMOTION), time)
        fresh.toggleEmotion("a")
        assertEquals(listOf("e1"), fresh.draft.emotionIds)
        settle()
        fresh.openList()
        fresh.toggleEmotion("a")
        assertEquals(listOf("e1"), fresh.draft.emotionIds)
        settle()
        fresh.validate()
        assertFalse("the tap that validated the emotions sends nothing", fresh.beginSending())
        settle()
        assertTrue(fresh.beginSending())
    }

    @Test
    fun `picks on one screen need no settle between them`() {
        val model = model(DOMAIN, answered.copy(domainIds = emptyList()))
        model.toggleDomain("a")
        model.toggleDomain("b")
        assertEquals(listOf("a", "b"), model.draft.domainIds)
    }

    /** Off the end screen's row, or gone from the server: neither is an answer, so neither buzzes nor waits. */
    @Test
    fun `the collection is settled at once and in silence, and nothing else moves`() {
        val model = model(DOMAIN)
        val before = model.state.value
        model.settleCollection("k1")
        assertEquals(before.copy(draft = answered.copy(collectionId = "k1")), model.state.value)
        model.settleCollection(null)
        assertEquals(before, model.state.value)
        assertTrue(haptics.isEmpty())
    }
}
