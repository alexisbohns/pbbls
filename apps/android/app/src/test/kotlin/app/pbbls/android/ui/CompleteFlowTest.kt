package app.pbbls.android.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import app.pbbls.android.R
import app.pbbls.android.core.common.JourneyTags
import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.PebbleCollection
import app.pbbls.android.core.model.PebbleCompletePayload
import app.pbbls.android.features.path.card.block.PEBBLE_BLOCK_TAG
import app.pbbls.android.features.path.objects.choosing.PickerTags
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.testing.AppUiTest
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeReferenceDataService
import app.pbbls.android.testing.FakeServicesModule
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.answerUpToTheDomain
import app.pbbls.android.testing.cell
import app.pbbls.android.testing.figure
import app.pbbls.android.testing.passTheCeremony
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.inject.Inject

/**
 * The Complete flow end to end (#1048, #1515): a bare moment's read page offers
 * "Make it a pebble", the four questions of the sentence are answered by tapping,
 * `complete_pebble` gets the moment id and the answers in tap order, the success
 * screen shows the karma earned, and its exit returns to the read page.
 *
 * The page it returns to reads again: a pebble made here shows on the moment's page and on the Path.
 */
@HiltAndroidTest
class CompleteFlowTest : AppUiTest() {
    @Inject lateinit var moments: FakeMomentReadService

    @Inject lateinit var writes: FakeMomentWriteService

    @Inject lateinit var refs: FakeReferenceDataService

    @After
    fun clearCannedResponses() {
        FakeServicesModule.cannedResponses.clear()
    }

    /** Two bare moments on this week's Path, the first opened into Complete from its read page. */
    private fun openCompleteFromPath() {
        armFixtures()
        skipOnboarding()
        launch()
        signIn()
        openPath()
        openFirstBareMoment()
    }

    private fun armFixtures() {
        // The last emotion and the last domain are not in this build: they have no words here but their names.
        FakeServicesModule.cannedResponses["/v_emotions_with_palette"] =
            """
            [{"id":"emotion-happy","slug":"happy","name":"Happy","emoji":"🙂","category_id":"cat-1",
              "category_slug":"joy","category_name":"Joy","primary_color":"#6B8F71FF",
              "secondary_color":"#A3C4A8FF","light_color":"#E4F0E6FF","surface_color":"#F3F8F4FF",
              "dark_color":"#2F4A34FF","shaded_color":"#4F6B54FF"},
             {"id":"emotion-calmish","slug":"test-calm","name":"Calmish","emoji":"🙂","category_id":"cat-2",
              "category_slug":"test-cat","category_name":"Testing","primary_color":"#6B8F71FF",
              "secondary_color":"#A3C4A8FF","light_color":"#E4F0E6FF","surface_color":"#F3F8F4FF",
              "dark_color":"#2F4A34FF","shaded_color":"#4F6B54FF"}]
            """.trimIndent()
        refs.domains =
            listOf(
                Domain(id = "domain-1", slug = "work", name = "Work", label = "Where tests live"),
                Domain(id = "domain-2", slug = "family", name = "Family", label = "Where others live"),
                Domain(id = "domain-3", slug = "friends", name = "Friends", label = "Where thirds live"),
                Domain(id = "domain-4", slug = "health", name = "Health", label = "Where fourths live"),
                Domain(id = "domain-5", slug = "test-domain", name = "Testworld", label = "Where new domains live"),
            )
        refs.souls = listOf(UiFixtures.soul(id = "soul-1", name = "Mo").copy(pebblesCount = 3))
        refs.hasLoaded = true
        moments.path =
            listOf(
                UiFixtures.pathMoment(id = "moment-1", name = "Swim", pebble = null, happenedAt = UiFixtures.thisWeek()),
                UiFixtures.pathMoment(id = "moment-2", name = "Hike", pebble = null, happenedAt = UiFixtures.thisWeek()),
            )
        moments.moments =
            mapOf(
                "moment-1" to UiFixtures.momentDetail(id = "moment-1", name = "Swim", pebble = null, sharing = MomentSharing.ONLY_ME),
                "moment-2" to UiFixtures.momentDetail(id = "moment-2", name = "Hike", pebble = null, sharing = MomentSharing.ONLY_ME),
            )
    }

    private fun openFirstBareMoment() {
        compose.onAllNodesWithTag(JourneyTags.PATH_PEBBLE_ROW)[0].performClick()
        onText(R.string.complete_cta).performScrollTo().performClick()
    }

    @Test
    fun `two taps on the empty block open one flow, and the page opens it again`() =
        twoTapsOpenOneFlow { compose.onNodeWithTag(PEBBLE_BLOCK_TAG) }

    @Test
    fun `two taps on Make it a pebble open one flow, and the page opens it again`() = twoTapsOpenOneFlow { onText(R.string.complete_cta) }

    /** A second tap lands while the flow is still sliding in over [call], which is still there to be hit. */
    private fun twoTapsOpenOneFlow(call: () -> SemanticsNodeInteraction) {
        armFixtures()
        skipOnboarding()
        launch()
        signIn()
        openPath()
        compose.onAllNodesWithTag(JourneyTags.PATH_PEBBLE_ROW)[0].performClick()
        call().performScrollTo()
        compose.waitForIdle()

        compose.mainClock.autoAdvance = false
        call().performTouchInput { click(center) }
        compose.mainClock.advanceTimeBy(BETWEEN_TAPS_MS)
        call().performTouchInput { click(center) }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()

        compose.onNodeWithContentDescription(string(R.string.record_back_a11y)).performClick()
        compose.waitForIdle()
        onText(R.string.sentence_stem_duration).assertDoesNotExist()

        call().performScrollTo().performTouchInput { click(center) }
        compose.waitForIdle()
        onText(R.string.sentence_stem_duration).assertIsDisplayed()
    }

    /** The end screen's Continue, then "Its card": the picker's parts sit below a tall card, so scroll to each. */
    private fun continueToCard() {
        onText(R.string.record_action_continue).performClick()
        onText(R.string.path_objects_its_card).assertIsDisplayed()
    }

    private fun tapLooksGood() {
        onText(R.string.path_objects_looks_good).performScrollTo().performClick()
        compose.waitForIdle()
    }

    /** Continue past the end screen and keep the drawn card: the flow lands. */
    private fun finishKeepingTheCard() {
        continueToCard()
        tapLooksGood()
    }

    private val happy get() = string(R.string.emotion_happy_name)
    private val work get() = string(R.string.domain_work_name)

    /** The first three answers, landing on what it is about. */
    private fun walkToTheDomains() {
        compose.answerUpToTheDomain(happy)
        onText(R.string.sentence_stem_open_domain).assertIsDisplayed()
    }

    @Test
    fun `a bare moment becomes a pebble from its read page, in one sentence`() {
        openCompleteFromPath()
        walkToTheDomains()
        onText(R.string.sentence_see_my_pebble).assertIsNotEnabled()
        compose.cell(string(R.string.domain_family_name)).performClick()
        compose.cell(work).performClick()
        onText(R.string.sentence_see_my_pebble).assertIsEnabled()
        makeThePebble()

        val sent = writes.completed.single()
        assertEquals("moment-1", sent.momentId)
        assertEquals(2, sent.intensity)
        assertEquals(1, sent.positiveness)
        assertEquals(listOf("emotion-happy"), sent.emotionIds)
        assertEquals(listOf("domain-2", "domain-1"), sent.domainIds)
        assertNull("none chosen, none sent", sent.collectionIds)
        compose.onNodeWithContentDescription(string(R.string.record_karma_a11y, 4)).assertIsDisplayed()

        finishKeepingTheCard()

        onText(R.string.path_objects_its_card).assertDoesNotExist()
        compose.onNodeWithContentDescription(string(R.string.more_actions_a11y)).assertIsDisplayed()
        // The proposal went with the completion (the fixture moment has no photo, words or voice); keeping it wrote nothing.
        assertEquals(1, writes.completed.size)
        assertEquals(MomentObjects.TAG.slug, writes.completed.single().skin)
    }

    /** An emotion and a domain added on the server since this build are in the full lists, by name. */
    @Test
    fun anUnknownSlugShowsItsName() {
        openCompleteFromPath()
        compose.figure(R.string.sentence_duration_day).performClick()
        compose.figure(R.string.sentence_polarity_neutral).performClick()
        compose.cell("Calmish").assertDoesNotExist()
        onText(R.string.sentence_all_emotion).performClick()
        compose.onNode(hasText("Testing") and isHeading()).assertExists()
        compose.cell("Calmish").performScrollTo().performClick()
        onText(R.string.sentence_validate).performClick()
        compose.onNode(hasText("Calmish", substring = true) and hasClickAction()).assertIsDisplayed()

        onText(R.string.sentence_all_domain).performClick()
        onText(R.string.sentence_group_other).performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("Where new domains live") and isToggleable()).performScrollTo().performClick()
        onText(R.string.sentence_validate).performClick()
        onText(R.string.sentence_see_my_pebble).performClick()
        val sent = writes.completed.single()
        assertEquals(listOf("emotion-calmish"), sent.emotionIds)
        assertEquals(listOf("domain-5"), sent.domainIds)
    }

    @Test
    fun `a failed write keeps the sentence with its line, and Try again makes the pebble`() {
        openCompleteFromPath()
        walkToTheDomains()
        compose.cell(work).performClick()
        writes.failOnComplete = java.io.IOException("offline")
        onText(R.string.sentence_see_my_pebble).performClick()

        onText(R.string.complete_partial_failure).assertIsDisplayed()
        compose.cell(work).assertIsOn()
        assertEquals(0, writes.completed.size)

        compose.onNodeWithText("Retry").performClick()
        compose.passTheCeremony(string(R.string.record_action_continue))
        assertEquals("moment-1", writes.completed.single().momentId)
    }

    @Test
    fun aStartedSentenceSaysSoOnTheMomentPageAndReopensOnItsFirstOpenQuestion() {
        openCompleteFromPath()
        compose.figure(R.string.sentence_duration_week).performClick()
        compose.figure(R.string.sentence_polarity_positive).performClick()
        compose.onNodeWithContentDescription(string(R.string.action_close)).performClick()
        compose.waitForIdle()

        // Back on the bare page, which reads again on its next entry: leave it and open it afresh.
        pressBack()
        compose.onAllNodesWithTag(JourneyTags.PATH_PEBBLE_ROW)[0].performClick()

        onText(R.string.bare_place_started).performScrollTo().assertIsDisplayed()
        onText(R.string.complete_cta).assertDoesNotExist()
        onText(R.string.record_action_continue).performScrollTo().performClick()
        onText(R.string.sentence_stem_open_emotion).assertIsDisplayed()

        // Another moment has nothing of it.
        compose.onNodeWithContentDescription(string(R.string.action_close)).performClick()
        compose.waitForIdle()
        pressBack()
        compose.onAllNodesWithTag(JourneyTags.PATH_PEBBLE_ROW)[1].performClick()
        onText(R.string.bare_place_started).assertDoesNotExist()
    }

    /** The kept page's door says it too, and the flow opened from it comes back to it. */
    @Test
    fun `a sentence begun from the kept page is said on its door`() {
        captureWalk()
        onText(R.string.kept_pebble_detail).assertExists()
        onText(R.string.complete_cta).performClick()
        compose.figure(R.string.sentence_duration_week).performClick()
        repeat(2) { pressBack() }

        onText(R.string.kept_more).assertIsDisplayed()
        onText(R.string.bare_place_started).assertExists()
        onText(R.string.kept_pebble_detail).assertDoesNotExist()
    }

    @Test
    fun `back in the gesture closes the list, goes one question back, then leaves`() {
        openCompleteFromPath()
        compose.figure(R.string.sentence_duration_week).performClick()
        compose.figure(R.string.sentence_polarity_positive).performClick()
        onText(R.string.sentence_all_emotion).performClick()
        compose.onNodeWithContentDescription(string(R.string.sentence_search)).performClick()
        compose.onNode(hasSetTextAction()).assertExists()

        pressBack()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.onNodeWithContentDescription(string(R.string.sentence_search)).assertIsDisplayed()
        pressBack()
        onText(R.string.sentence_all_emotion).assertIsDisplayed()
        pressBack()
        compose.figure(R.string.sentence_polarity_positive).assertIsSelected()
        pressBack()
        compose.figure(R.string.sentence_duration_week).assertIsSelected()
        pressBack()
        onText(R.string.sentence_stem_duration).assertDoesNotExist()
        compose.onNodeWithContentDescription(string(R.string.more_actions_a11y)).assertIsDisplayed()
    }

    @Test
    fun `the app leaving the screen keeps what was answered`() {
        openCompleteFromPath()
        compose.figure(R.string.sentence_duration_week).performClick()
        backgroundAndReturn()
        restartAfterProcessDeath()
        signIn()
        compose.figure(R.string.sentence_polarity_positive).assertIsDisplayed()
    }

    /** A capture named Walk, on its kept page. */
    private fun captureWalk() {
        armFixtures()
        writes.nextMomentId = "moment-9"
        moments.moments = moments.moments + ("moment-9" to UiFixtures.momentDetail(id = "moment-9", name = "Walk", pebble = null))
        skipOnboarding()
        launch()
        signIn()
        openPath()
        compose.onNodeWithTag(JourneyTags.NEW_PEBBLE).performClick()
        onText(R.string.capture_just_write).performClick()
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("Walk")
        onText(R.string.sharing_keep_me).performClick()
    }

    // ---- Make it richer: the end screen's rows edit the finished pebble (D12) ----

    private fun completeFromTheDomains() {
        compose.cell(work).performClick()
        makeThePebble()
        onText(R.string.record_action_continue).assertIsDisplayed()
    }

    /** The last answer is given: the pebble is made, and its stone lands on its day. */
    private fun makeThePebble() {
        onText(R.string.sentence_see_my_pebble).performClick()
        compose.passTheCeremony(string(R.string.record_action_continue))
    }

    @Test
    fun `the end screen shows its rows, who can see it is one write of its own, and Continue then Looks good lands on the read page`() {
        refs.collections = listOf(PebbleCollection(id = "c-1", name = "Wins"))
        openCompleteFromPath()
        walkToTheDomains()
        completeFromTheDomains()

        compose.onNodeWithContentDescription(string(R.string.record_karma_a11y, 4)).assertIsDisplayed()
        onText(R.string.richer_section).assertIsDisplayed()
        onText(R.string.richer_add_collection).assertIsDisplayed()
        onText(R.string.richer_add_words).assertIsDisplayed()
        // The end screen can be left: ✕, and nothing else of the flow's chrome.
        compose.onNodeWithContentDescription(string(R.string.action_close)).assertIsDisplayed()
        // A moment from the Path offers no Record another.
        onText(R.string.richer_record_another).assertDoesNotExist()

        onText(R.string.richer_who_can_see).performClick()
        // Public says what it means under its name.
        compose
            .onNode(hasText(string(R.string.sharing_face_public)) and hasText(string(R.string.sharing_anyone_with_link)))
            .performClick()
        onText(R.string.action_save).performClick()
        compose.waitForIdle()

        assertEquals(listOf("moment-1" to MomentSharing.of(MomentAudience.PUBLIC)), writes.audiences)
        // The row now reads the new value, beside its title.
        compose.onNode(hasText(string(R.string.richer_who_can_see)) and hasText(string(R.string.sharing_face_public))).assertExists()

        finishKeepingTheCard()
        onText(R.string.path_objects_its_card).assertDoesNotExist()
        compose.onNodeWithContentDescription(string(R.string.more_actions_a11y)).assertIsDisplayed()
        // Keeping the card wrote nothing: the completion, no more.
        assertEquals(1, writes.completed.size)
    }

    @Test
    fun `Add to a collection is absent when the account has none`() {
        openCompleteFromPath()
        walkToTheDomains()
        completeFromTheDomains()

        onText(R.string.richer_who_can_see).assertIsDisplayed()
        onText(R.string.richer_add_collection).assertDoesNotExist()
    }

    @Test
    fun `back on the end screen leaves it, and nothing was lost`() {
        openCompleteFromPath()
        walkToTheDomains()
        completeFromTheDomains()

        pressBack()

        onText(R.string.record_action_continue).assertDoesNotExist()
        onText(R.string.path_objects_its_card).assertDoesNotExist()
        compose.onNodeWithContentDescription(string(R.string.more_actions_a11y)).assertIsDisplayed()
    }

    @Test
    fun `a changed card is saved and lands`() {
        openCompleteFromPath()
        walkToTheDomains()
        completeFromTheDomains()
        continueToCard()

        compose.onNodeWithTag(PickerTags.option(MomentObjects.CLASSIC.slug)).performScrollTo().performClick()
        tapLooksGood()

        assertEquals(PebbleCompletePayload.skinOnly("moment-1", MomentObjects.CLASSIC.slug), writes.completed.last())
        assertEquals(2, writes.completed.size)
        onText(R.string.path_objects_its_card).assertDoesNotExist()
        compose.onNodeWithContentDescription(string(R.string.more_actions_a11y)).assertIsDisplayed()
    }

    @Test
    fun `a failed card save keeps the card with Try again`() {
        openCompleteFromPath()
        walkToTheDomains()
        completeFromTheDomains()
        continueToCard()
        compose.onNodeWithTag(PickerTags.option(MomentObjects.CLASSIC.slug)).performScrollTo().performClick()
        writes.failOnComplete = java.io.IOException("offline")

        tapLooksGood()

        onText(R.string.path_objects_card_save_error).assertIsDisplayed()
        onText(R.string.action_retry).performScrollTo().assertIsDisplayed()
        onText(R.string.path_objects_its_card).assertIsDisplayed()

        onText(R.string.action_retry).performScrollTo().performClick()
        compose.waitForIdle()

        assertEquals(PebbleCompletePayload.skinOnly("moment-1", MomentObjects.CLASSIC.slug), writes.completed.last())
        onText(R.string.path_objects_its_card).assertDoesNotExist()
        compose.onNodeWithContentDescription(string(R.string.more_actions_a11y)).assertIsDisplayed()
    }

    @Test
    fun `close on the card leaves without landing`() {
        openCompleteFromPath()
        walkToTheDomains()
        completeFromTheDomains()
        continueToCard()

        compose.onNodeWithContentDescription(string(R.string.action_close)).performClick()
        compose.waitForIdle()

        onText(R.string.path_objects_its_card).assertDoesNotExist()
        compose.onNodeWithContentDescription(string(R.string.more_actions_a11y)).assertIsDisplayed()
        // Only the completion: the proposal it carried is the card the Path draws.
        assertEquals(1, writes.completed.size)
    }

    @Test
    fun `Record another from a capture opens a fresh photo step with nothing left over`() {
        armFixtures()
        writes.nextMomentId = "moment-9"
        moments.moments = moments.moments + ("moment-9" to UiFixtures.momentDetail(id = "moment-9", name = "Walk", pebble = null))
        skipOnboarding()
        launch()
        signIn()
        openPath()
        compose.onNodeWithTag(JourneyTags.NEW_PEBBLE).performClick()
        onText(R.string.capture_just_write).performClick()
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("Walk")
        onText(R.string.sharing_keep_me).performClick()
        onText(R.string.complete_cta).performClick()
        walkToTheDomains()
        completeFromTheDomains()

        onText(R.string.richer_record_another).performClick()
        compose.waitForIdle()

        onText(R.string.record_photo_title).assertIsDisplayed()
        onText(R.string.record_action_continue).assertDoesNotExist()
        onText(R.string.path_objects_its_card).assertDoesNotExist()
        onText(R.string.capture_just_write).performClick()
        // The first capture's name is gone: the save waits for one.
        onText(R.string.sharing_keep_me).assertIsNotEnabled()
        assertEquals(listOf("Walk"), writes.saved.map { it.name })
    }

    @Test
    fun `a pebble made from a capture lands on its page on the Path`() {
        armFixtures()
        writes.nextMomentId = "moment-9"
        moments.moments = moments.moments + ("moment-9" to UiFixtures.momentDetail(id = "moment-9", name = "Walk", pebble = null))
        skipOnboarding()
        launch()
        signIn()
        openPath()
        compose.onNodeWithTag(JourneyTags.NEW_PEBBLE).performClick()
        onText(R.string.capture_just_write).performClick()
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("Walk")
        onText(R.string.sharing_keep_me).performClick()
        onText(R.string.complete_cta).performClick()
        walkToTheDomains()
        completeFromTheDomains()

        finishKeepingTheCard()

        onText(R.string.path_objects_its_card).assertDoesNotExist()
        compose.onNode(hasText(string(R.string.tab_path)) and isSelectable()).assertIsSelected()
        compose.onNodeWithContentDescription(string(R.string.more_actions_a11y)).assertIsDisplayed()
    }

    @Test
    fun `Add a few words on the bare page opens Edit moment`() {
        armFixtures()
        skipOnboarding()
        launch()
        signIn()
        openPath()
        compose.onAllNodesWithTag(JourneyTags.PATH_PEBBLE_ROW)[0].performClick()

        onText(R.string.richer_add_words).performScrollTo().performClick()

        onText(R.string.edit_moment).assertIsDisplayed()
    }

    // ---- Leaving and reopening (the exit slide, the card's close, the fade) ----

    /**
     * The old flow is still sliding away when the page beneath is tapped again. The page keeps its scroll, but the closing
     * flow covers the call until late in the slide, so this advances a frame at a time until the flow's top edge is below
     * the call's, and presses there, with [old] still composed. It must not run on to 594 to 608 ms: a press then
     * crashes NavDisplay (navigation3 1.2.2, a known bug with its own follow-up).
     */
    private fun reopenWhileItSlidesAway(
        old: Int,
        leave: () -> Unit,
    ) {
        val resting = closeTop()
        compose.mainClock.autoAdvance = false
        val started = compose.mainClock.currentTime
        leave()
        do {
            compose.mainClock.advanceTimeByFrame()
            assertTrue("the flow still covered the call", compose.mainClock.currentTime - started < LAST_GOOD_FRAME_MS)
        } while (flowCoversTheCall(resting))
        onText(old).assertExists()
        onText(R.string.complete_cta).performTouchInput { click(Offset(centerX, PRESS_IN_PX)) }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    /**
     * The page under the flow is composed again only as the flow leaves; until the call is there it counts as covered. The
     * flow's top is its close button's place less where that rests; the position, as bounds are clipped to the screen.
     */
    private fun flowCoversTheCall(resting: Float): Boolean {
        val calls = compose.onAllNodes(hasText(string(R.string.complete_cta))).fetchSemanticsNodes()
        if (calls.isEmpty()) return true
        return closeTop() - resting <= calls.single().boundsInRoot.top + PRESS_IN_PX
    }

    private fun closeTop(): Float =
        compose
            .onNodeWithContentDescription(string(R.string.action_close))
            .fetchSemanticsNode()
            .positionInRoot
            .y

    @Test
    fun `a flow closed and reopened while it slides away can be closed again`() {
        openCompleteFromPath()
        compose.figure(R.string.sentence_duration_week).performClick()
        onText(R.string.sentence_stem_polarity).assertIsDisplayed()

        reopenWhileItSlidesAway(R.string.sentence_stem_polarity) {
            compose.onNodeWithContentDescription(string(R.string.action_close)).performClick()
        }

        onText(R.string.sentence_stem_polarity).assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.action_close)).performClick()
        compose.waitForIdle()
        onText(R.string.sentence_stem_polarity).assertDoesNotExist()
        onText(R.string.bare_place_started).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `a flow that landed and was reopened while it slides away can be closed again`() {
        openCompleteFromPath()
        walkToTheDomains()
        completeFromTheDomains()
        continueToCard()

        onText(R.string.path_objects_looks_good).performScrollTo()
        reopenWhileItSlidesAway(R.string.path_objects_its_card) { onText(R.string.path_objects_looks_good).performClick() }

        // The same flow, back on its card: ✕ still works.
        onText(R.string.path_objects_its_card).assertExists()
        compose.onNodeWithContentDescription(string(R.string.action_close)).performClick()
        compose.waitForIdle()
        onText(R.string.path_objects_its_card).assertDoesNotExist()
        onText(R.string.complete_cta).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `the card's close waits for its save`() {
        openCompleteFromPath()
        walkToTheDomains()
        completeFromTheDomains()
        continueToCard()
        compose.onNodeWithTag(PickerTags.option(MomentObjects.CLASSIC.slug)).performScrollTo().performClick()
        val gate = CompletableDeferred<Unit>()
        writes.gate = gate

        tapLooksGood()

        compose.onNodeWithContentDescription(string(R.string.action_close)).assertIsNotEnabled()
        gate.complete(Unit)
        compose.waitForIdle()
        onText(R.string.path_objects_its_card).assertDoesNotExist()
    }

    @Test
    fun `the page the fade leaves is out of reach`() {
        armFixtures()
        writes.nextMomentId = "moment-9"
        moments.moments = moments.moments + ("moment-9" to UiFixtures.momentDetail(id = "moment-9", name = "Walk", pebble = null))
        skipOnboarding()
        launch()
        signIn()
        openPath()
        compose.onNodeWithTag(JourneyTags.NEW_PEBBLE).performClick()
        onText(R.string.capture_just_write).performClick()
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("Walk")
        onText(R.string.sharing_keep_me).performClick()
        onText(R.string.complete_cta).performClick()
        walkToTheDomains()
        completeFromTheDomains()

        compose.mainClock.autoAdvance = false
        onText(R.string.record_action_continue).performClick()
        compose.mainClock.advanceTimeBy(100)
        // The end screen is still fading out, but it is no longer a page: not to touch, not to read aloud.
        onText(R.string.richer_record_another).assertDoesNotExist()
        onText(R.string.richer_who_can_see).assertDoesNotExist()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()

        onText(R.string.record_photo_title).assertDoesNotExist()
        onText(R.string.path_objects_its_card).assertIsDisplayed()
    }

    // ---- Leaving once the pebble is made ends the flow: the page of the kept moment is over with it ----

    /** A capture whose pebble is made, on its end screen. The server lists it from now on, and not before. */
    private fun makeThePebbleOfACapture() {
        captureWalk()
        onText(R.string.complete_cta).performClick()
        walkToTheDomains()
        completeFromTheDomains()
        // Alone, so its row is on the screen.
        moments.path = listOf(UiFixtures.pathMoment(id = "moment-9", name = "Walk", happenedAt = UiFixtures.thisWeek()))
    }

    /** The Path, not the kept page nor the moment's, with the new pebble on it. */
    private fun assertOnThePathWithTheNewPebble() {
        compose.waitForIdle()
        onText(R.string.path_objects_its_card).assertDoesNotExist()
        onText(R.string.record_action_continue).assertDoesNotExist()
        onText(R.string.kept_done).assertDoesNotExist()
        compose.onNode(hasText(string(R.string.tab_path)) and isSelectable()).assertIsSelected()
        compose.onNodeWithContentDescription(string(R.string.more_actions_a11y)).assertDoesNotExist()
        compose
            .onNode(hasTestTag(JourneyTags.PATH_PEBBLE_ROW) and hasAnyDescendant(hasContentDescription("Walk", substring = true)))
            .assertIsDisplayed()
    }

    @Test
    fun `close on the card of a capture ends on the Path, not on the kept page`() {
        makeThePebbleOfACapture()
        continueToCard()
        compose.onNodeWithContentDescription(string(R.string.action_close)).performClick()
        assertOnThePathWithTheNewPebble()
    }

    @Test
    fun `back on the card of a capture ends on the Path`() {
        makeThePebbleOfACapture()
        continueToCard()
        pressBack()
        assertOnThePathWithTheNewPebble()
    }

    @Test
    fun `close on the end screen of a capture ends on the Path`() {
        makeThePebbleOfACapture()
        compose.onNodeWithContentDescription(string(R.string.action_close)).performClick()
        assertOnThePathWithTheNewPebble()
    }

    @Test
    fun `back on the end screen of a capture ends on the Path`() {
        makeThePebbleOfACapture()
        pressBack()
        assertOnThePathWithTheNewPebble()
    }

    @Test
    fun `leaving a finished pebble opened from its moment shows it on that page`() {
        openCompleteFromPath()
        walkToTheDomains()
        completeFromTheDomains()
        moments.moments = moments.moments + ("moment-1" to UiFixtures.momentDetail(id = "moment-1", name = "Swim"))
        compose.onNodeWithContentDescription(string(R.string.action_close)).performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription(string(R.string.more_actions_a11y)).assertIsDisplayed()
        compose.onNodeWithTag(PEBBLE_BLOCK_TAG).assertExists()
        onText(R.string.complete_cta).assertDoesNotExist()
    }

    private companion object {
        const val BETWEEN_TAPS_MS = 60L

        /** The last frame before the press that crashes NavDisplay. */
        const val LAST_GOOD_FRAME_MS = 594L

        /** How far inside the call's top edge the press lands, in pixels. */
        const val PRESS_IN_PX = 6f
    }
}
