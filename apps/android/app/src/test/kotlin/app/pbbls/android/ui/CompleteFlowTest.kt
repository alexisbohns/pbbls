package app.pbbls.android.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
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
import app.pbbls.android.core.model.SoulRef
import app.pbbls.android.features.path.card.block.PEBBLE_BLOCK_TAG
import app.pbbls.android.features.path.objects.choosing.PickerTags
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.testing.AppUiTest
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeRecordFlowMemory
import app.pbbls.android.testing.FakeReferenceDataService
import app.pbbls.android.testing.FakeServicesModule
import app.pbbls.android.testing.UiFixtures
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
 * "Make it a pebble", the valence, the emotion and the Life page are walked by tapping,
 * `complete_pebble` gets the moment id, the domains in tap order and the people, the success
 * screen shows the karma earned, and its exit returns to the read page.
 *
 * It does not assert the read page's refresh on return: under Robolectric the
 * re-shown sheet's lifecycle owner never reaches RESUMED, so its resume
 * refresh never fires, after Edit moment as much as after Complete.
 */
@HiltAndroidTest
class CompleteFlowTest : AppUiTest() {
    @Inject lateinit var moments: FakeMomentReadService

    @Inject lateinit var writes: FakeMomentWriteService

    @Inject lateinit var refs: FakeReferenceDataService

    @Inject lateinit var memory: FakeRecordFlowMemory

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
        // Slugs with no catalog entry, so the tiles read the names below (D9 fallback).
        FakeServicesModule.cannedResponses["/v_emotions_with_palette"] =
            """
            [{"id":"emotion-calm","slug":"test-calm","name":"Calmish","emoji":"🙂","category_id":"cat-1",
              "category_slug":"test-cat","category_name":"Testing","primary_color":"#6B8F71FF",
              "secondary_color":"#A3C4A8FF","light_color":"#E4F0E6FF","surface_color":"#F3F8F4FF",
              "dark_color":"#2F4A34FF","shaded_color":"#4F6B54FF"}]
            """.trimIndent()
        refs.domains =
            listOf(
                Domain(id = "domain-1", slug = "test-domain", name = "Testworld", label = "Where tests live"),
                Domain(id = "domain-2", slug = "test-other", name = "Otherland", label = "Where others live"),
                Domain(id = "domain-3", slug = "test-third", name = "Thirdplace", label = "Where thirds live"),
                Domain(id = "domain-4", slug = "test-fourth", name = "Fourthspot", label = "Where fourths live"),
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
        memory.markValenceHelpSeen("user-1")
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

        compose.onNodeWithContentDescription(string(R.string.action_close)).performClick()
        compose.waitForIdle()
        onText(R.string.record_valence_title).assertDoesNotExist()

        call().performScrollTo().performTouchInput { click(center) }
        compose.waitForIdle()
        onText(R.string.record_valence_title).assertIsDisplayed()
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

    /** Valence, then the emotion, landing on Life. */
    private fun walkToLife() {
        compose
            .onNodeWithContentDescription(
                "${string(R.string.valence_group_medium_name)}, ${string(R.string.valence_highlight)}",
            ).performClick()
        onText(R.string.record_action_continue).performClick()
        compose.onNodeWithText("Calmish").performClick()
        onText(R.string.record_life_title).assertIsDisplayed()
    }

    @Test
    fun `an account's first pebble opens the valence help once and marks it seen`() {
        openCompleteFromPath()

        onText(R.string.record_valence_title).assertIsDisplayed()
        onText(R.string.valence_help_line_1).assertIsDisplayed()
        assertEquals(true, memory.isValenceHelpSeen("user-1"))
    }

    @Test
    fun `a bare moment becomes a pebble from its read page, two domains and a person on one page`() {
        // The account's first pebble would open the help sheet over the fan; the test above is that case.
        memory.markValenceHelpSeen("user-1")
        openCompleteFromPath()

        onText(R.string.record_valence_title).assertIsDisplayed()
        // The fan arrives empty and Continue waits for a stone (D7): pick one first.
        compose.onNodeWithText(string(R.string.valence_ghost_prompt).uppercase()).assertIsDisplayed()
        walkToLife()
        // Nothing yet: the button waits, and there is no caption.
        compose.onNodeWithText("Where tests live").assertDoesNotExist()
        onText(R.string.complete_cta).assertIsNotEnabled()

        compose.onNodeWithText("Otherland").performClick()
        compose.onNodeWithText("Where others live").assertIsDisplayed()
        compose.onNodeWithText("Testworld").performClick()
        compose.onAllNodes(hasText("Mo") and isToggleable()).onFirst().performClick()
        onText(R.string.complete_cta).assertIsEnabled()
        makeThePebble()

        val sent = writes.completed.single()
        assertEquals("moment-1", sent.momentId)
        assertEquals(listOf("domain-2", "domain-1"), sent.domainIds)
        assertEquals(listOf("moment-1" to listOf("soul-1")), writes.people)
        assertNull("none chosen, none sent", sent.collectionIds)
        compose.onNodeWithContentDescription(string(R.string.record_karma_a11y, 4)).assertIsDisplayed()

        continueToCard()
        tapLooksGood()

        onText(R.string.path_objects_its_card).assertDoesNotExist()
        compose.onNodeWithContentDescription(string(R.string.more_actions_a11y)).assertIsDisplayed()
        // The proposal went with the completion (the fixture moment has no photo, words or voice); keeping it wrote nothing.
        assertEquals(1, writes.completed.size)
        assertEquals(MomentObjects.TAG.slug, writes.completed.single().skin)
    }

    @Test
    fun `the chooser opened before the moment has loaded takes nobody off`() {
        memory.markValenceHelpSeen("user-1")
        armFixtures()
        skipOnboarding()
        launch()
        signIn()
        openPath()
        compose.onAllNodesWithTag(JourneyTags.PATH_PEBBLE_ROW)[0].performClick()
        compose.waitForIdle()
        val gate = CompletableDeferred<Unit>()
        moments.momentGate = gate
        moments.moments =
            mapOf(
                "moment-1" to
                    UiFixtures.momentDetail(id = "moment-1", name = "Swim", pebble = null, souls = listOf(SoulRef("soul-lea", "Léa"))),
            )
        refs.souls = refs.souls + UiFixtures.soul(id = "soul-lea", name = "Léa")
        onText(R.string.complete_cta).performScrollTo().performClick()
        walkToLife()
        compose.onNodeWithText("Testworld").performClick()
        onText(R.string.souls_more).performClick()
        compose.waitForIdle()
        gate.complete(Unit)
        compose.waitForIdle()
        // The sheet's own Mo is drawn after the strip's.
        compose.onAllNodes(hasText("Mo") and isToggleable()).onLast().performClick()
        onText(R.string.souls_done_count, 1).performClick()
        compose.waitForIdle()
        makeThePebble()

        assertEquals(listOf("moment-1" to listOf("soul-lea", "soul-1")), writes.people)
    }

    @Test
    fun `a fourth domain changes nothing`() {
        memory.markValenceHelpSeen("user-1")
        openCompleteFromPath()
        walkToLife()

        listOf("Testworld", "Otherland", "Thirdplace", "Fourthspot").forEach { compose.onNodeWithText(it).performClick() }
        onText(R.string.complete_cta).performClick()

        assertEquals(listOf("domain-1", "domain-2", "domain-3"), writes.completed.single().domainIds)
    }

    @Test
    fun `a failed write keeps the page with its line, and the button retries`() {
        memory.markValenceHelpSeen("user-1")
        openCompleteFromPath()
        walkToLife()
        compose.onNodeWithText("Testworld").performClick()
        writes.failOnComplete = java.io.IOException("offline")

        onText(R.string.complete_cta).performClick()

        onText(R.string.complete_partial_failure).assertIsDisplayed()
        onText(R.string.record_life_title).assertIsDisplayed()
        assertEquals(0, writes.completed.size)

        makeThePebble()

        assertEquals("moment-1", writes.completed.single().momentId)
        compose.onNodeWithContentDescription(string(R.string.record_karma_a11y, 4)).assertIsDisplayed()
    }

    @Test
    fun `the next flow shows what the last one picked as RECENT`() {
        memory.markValenceHelpSeen("user-1")
        openCompleteFromPath()
        onText(R.string.record_valence_title).assertIsDisplayed()
        walkToLife()
        onText(R.string.record_life_recent).assertDoesNotExist()
        compose.onNodeWithText("Otherland").performClick()
        makeThePebble()
        assertEquals(listOf("domain-2"), memory.recentDomainIds("user-1"))
        finishKeepingTheCard()

        // A second flow, from the read page the first one returned to (the fake still serves the moment bare):
        // Otherland now sits in RECENT and in ALL.
        onText(R.string.complete_cta).performClick()
        walkToLife()
        onText(R.string.record_life_recent).assertIsDisplayed()
        compose.onAllNodes(hasText("Otherland") and isToggleable()).assertCountEquals(2)
    }

    // ---- Make it richer: the end screen's rows edit the finished pebble (D12) ----

    private fun completeFromLife() {
        compose.onNodeWithText("Testworld").performClick()
        makeThePebble()
        onText(R.string.record_action_continue).assertIsDisplayed()
    }

    /** The last answer is given: the pebble is made, and its stone lands on its day. */
    private fun makeThePebble() {
        onText(R.string.complete_cta).performClick()
        compose.passTheCeremony(string(R.string.record_action_continue))
    }

    @Test
    fun `the end screen shows its rows, who can see it is one write of its own, and Continue then Looks good lands on the read page`() {
        memory.markValenceHelpSeen("user-1")
        refs.collections = listOf(PebbleCollection(id = "c-1", name = "Wins"))
        openCompleteFromPath()
        walkToLife()
        completeFromLife()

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
        memory.markValenceHelpSeen("user-1")
        openCompleteFromPath()
        walkToLife()
        completeFromLife()

        onText(R.string.richer_who_can_see).assertIsDisplayed()
        onText(R.string.richer_add_collection).assertDoesNotExist()
    }

    @Test
    fun `back on the end screen leaves it, and nothing was lost`() {
        memory.markValenceHelpSeen("user-1")
        openCompleteFromPath()
        walkToLife()
        completeFromLife()

        pressBack()

        onText(R.string.record_action_continue).assertDoesNotExist()
        onText(R.string.path_objects_its_card).assertDoesNotExist()
        compose.onNodeWithContentDescription(string(R.string.more_actions_a11y)).assertIsDisplayed()
    }

    @Test
    fun `a changed card is saved and lands`() {
        memory.markValenceHelpSeen("user-1")
        openCompleteFromPath()
        walkToLife()
        completeFromLife()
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
        memory.markValenceHelpSeen("user-1")
        openCompleteFromPath()
        walkToLife()
        completeFromLife()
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
        memory.markValenceHelpSeen("user-1")
        openCompleteFromPath()
        walkToLife()
        completeFromLife()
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
        memory.markValenceHelpSeen("user-1")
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
        walkToLife()
        completeFromLife()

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
        memory.markValenceHelpSeen("user-1")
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
        walkToLife()
        completeFromLife()

        finishKeepingTheCard()

        onText(R.string.path_objects_its_card).assertDoesNotExist()
        compose.onNode(hasText(string(R.string.tab_path)) and isSelectable()).assertIsSelected()
        compose.onNodeWithContentDescription(string(R.string.more_actions_a11y)).assertIsDisplayed()
    }

    @Test
    fun `a bare moment says You started this once Complete was closed with answers kept`() {
        memory.markValenceHelpSeen("user-1")
        openCompleteFromPath()
        compose
            .onNodeWithContentDescription(
                "${string(R.string.valence_group_medium_name)}, ${string(R.string.valence_highlight)}",
            ).performClick()
        compose.onNodeWithContentDescription(string(R.string.action_close)).performClick()
        compose.waitForIdle()

        // Back on the bare page, which reads again on its next entry: leave it and open it afresh.
        pressBack()
        compose.onAllNodesWithTag(JourneyTags.PATH_PEBBLE_ROW)[0].performClick()

        onText(R.string.bare_place_started).performScrollTo().assertIsDisplayed()
        onText(R.string.complete_cta).assertDoesNotExist()
        // Continue resumes the kept answers: the valence is answered, so it lands on the emotion.
        onText(R.string.record_action_continue).performScrollTo().performClick()
        onText(R.string.record_emotion_title).assertIsDisplayed()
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
        memory.markValenceHelpSeen("user-1")
        openCompleteFromPath()
        onText(R.string.record_valence_title).assertIsDisplayed()

        reopenWhileItSlidesAway(R.string.record_valence_title) {
            compose.onNodeWithContentDescription(string(R.string.action_close)).performClick()
        }

        onText(R.string.record_valence_title).assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.action_close)).performClick()
        compose.waitForIdle()
        onText(R.string.record_valence_title).assertDoesNotExist()
        onText(R.string.complete_cta).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `a flow that landed and was reopened while it slides away can be closed again`() {
        memory.markValenceHelpSeen("user-1")
        openCompleteFromPath()
        walkToLife()
        completeFromLife()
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
        memory.markValenceHelpSeen("user-1")
        openCompleteFromPath()
        walkToLife()
        completeFromLife()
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
        memory.markValenceHelpSeen("user-1")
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
        walkToLife()
        completeFromLife()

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

    @Test
    fun `close on the card of a capture goes back to the kept page, whose Done ends on the Path`() {
        memory.markValenceHelpSeen("user-1")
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
        walkToLife()
        completeFromLife()
        continueToCard()

        compose.onNodeWithContentDescription(string(R.string.action_close)).performClick()
        compose.waitForIdle()
        onText(R.string.kept_done).performClick()
        compose.waitForIdle()

        onText(R.string.path_objects_its_card).assertDoesNotExist()
        compose.onNode(hasText(string(R.string.tab_path)) and isSelectable()).assertIsSelected()
        compose.onAllNodesWithTag(JourneyTags.PATH_PEBBLE_ROW)[0].assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.more_actions_a11y)).assertDoesNotExist()
    }

    private companion object {
        const val BETWEEN_TAPS_MS = 60L

        /** The last frame before the press that crashes NavDisplay. */
        const val LAST_GOOD_FRAME_MS = 594L

        /** How far inside the call's top edge the press lands, in pixels. */
        const val PRESS_IN_PX = 6f
    }
}
