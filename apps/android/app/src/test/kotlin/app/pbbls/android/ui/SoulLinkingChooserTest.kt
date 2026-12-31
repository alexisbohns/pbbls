package app.pbbls.android.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso
import app.pbbls.android.R
import app.pbbls.android.core.common.JourneyTags
import app.pbbls.android.core.model.SoulLink
import app.pbbls.android.core.ui.QUESTION_SETTLES_MS
import app.pbbls.android.testing.AppUiTest
import app.pbbls.android.testing.FakeConnectionsService
import app.pbbls.android.testing.FakeConnectionsService.LinkFault
import app.pbbls.android.testing.FakeLinkDeclines
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeReferenceDataService
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.afterAnnouncement
import app.pbbls.android.testing.announced
import app.pbbls.android.testing.connection
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.inject.Inject

/** "Is Inès also your connection?" in the chooser of "Who was there?" (F16). */
@HiltAndroidTest
class SoulLinkingChooserTest : AppUiTest() {
    @Inject lateinit var moments: FakeMomentReadService

    @Inject lateinit var writes: FakeMomentWriteService

    @Inject lateinit var refs: FakeReferenceDataService

    @Inject lateinit var connections: FakeConnectionsService

    @Inject lateinit var declines: FakeLinkDeclines

    private val question get() = string(R.string.soul_link_also, "Inès")

    private fun openChooser() {
        moments.path = listOf(UiFixtures.pathMoment(name = "Swim", pebble = null, happenedAt = UiFixtures.thisWeek()))
        moments.moments = mapOf("moment-1" to UiFixtures.momentDetail(name = "Swim", pebble = null))
        refs.souls = listOf(UiFixtures.soul(id = "soul-ines", name = "Inès"), UiFixtures.soul(id = "soul-tom", name = "Tom"))
        refs.hasLoaded = true
        connections.connections = listOf(connection("c-ines", "Inès Moreau"), connection("c-zoe", "Zoé Blanc"))
        connections.links = refs.souls.map { SoulLink(it.id, it.name) }
        skipOnboarding()
        launch()
        signIn()
        openPath()
        compose.onAllNodesWithTag(JourneyTags.PATH_PEBBLE_ROW)[0].performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription(string(R.string.souls_who_was_there)).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun pick(name: String) {
        compose.onAllNodes(hasText(name) and isToggleable()).onFirst().performClick()
        compose.waitForIdle()
    }

    private fun settle() {
        compose.mainClock.advanceTimeBy(QUESTION_SETTLES_MS + 50)
        compose.waitForIdle()
    }

    private fun press(id: Int) {
        onText(id).performClick()
        compose.waitForIdle()
    }

    @Test
    fun `picked, they are asked about once, Yes links them, and Undo takes it back`() {
        openChooser()
        compose.onNodeWithText(question).assertDoesNotExist()
        pick("Inès")
        compose.onNodeWithText(question).assertExists()
        settle()
        press(R.string.soul_link_yes)
        assertEquals(listOf<Pair<String, String?>>("soul-ines" to "c-ines"), connections.linkWrites)
        compose.onNodeWithText(question).assertDoesNotExist()
        compose.onAllNodesWithContentDescription(string(R.string.soul_link_linked_a11y, "Inès")).onFirst().assertExists()

        compose.onNodeWithContentDescription(string(R.string.soul_link_undo_a11y, "Inès Moreau")).performClick()
        compose.waitForIdle()
        assertEquals("soul-ines" to null, connections.linkWrites.last())
        compose.onNodeWithText(question).assertDoesNotExist()
    }

    @Test
    fun `a tap in its first half second answers nothing`() {
        openChooser()
        compose.mainClock.autoAdvance = false
        compose.onAllNodes(hasText("Inès") and isToggleable()).onFirst().performClick()
        repeat(3) {
            compose.waitForIdle()
            compose.mainClock.advanceTimeByFrame()
        }
        onText(R.string.soul_link_yes).performSemanticsAction(SemanticsActions.OnClick)
        onText(R.string.people_question_no).performSemanticsAction(SemanticsActions.OnClick)
        compose.mainClock.advanceTimeBy(100)
        assertTrue(connections.linkWrites.isEmpty() && declines.declined.isEmpty())
        compose.onNodeWithText(question).assertExists()
        compose.mainClock.autoAdvance = true
        settle()
        press(R.string.people_question_no)
        assertEquals(1, declines.declined.size)
        compose.onNodeWithText(question).assertDoesNotExist()
    }

    @Test
    fun `while it is written Done waits and back does not close`() {
        openChooser()
        pick("Inès")
        settle()
        connections.linkGate = CompletableDeferred()
        press(R.string.soul_link_yes)
        onText(R.string.souls_done_count, 1).assertIsNotEnabled()
        Espresso.pressBack()
        compose.waitForIdle()
        connections.linkGate?.complete(Unit)
        compose.waitForIdle()
        onText(R.string.souls_done_count, 1).assertIsEnabled().performClick()
        compose.waitForIdle()
        assertEquals(listOf("moment-1" to listOf("soul-ines")), writes.people)
    }

    @Test
    fun `a link that fails is said once, and the choice stays`() {
        openChooser()
        pick("Inès")
        settle()
        connections.linkFaults += LinkFault.NEVER_ARRIVED
        compose.afterAnnouncement()
        press(R.string.soul_link_yes)
        assertEquals(1, compose.announced().count { it == string(R.string.soul_link_error) })
        onText(R.string.soul_link_error).assertExists()
        compose.onNodeWithText(question).assertExists()
        onText(R.string.souls_done_count, 1).assertIsEnabled()
    }

    private fun search(name: String) {
        compose.onNodeWithContentDescription(string(R.string.souls_add_a11y)).performClick()
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).performTextInput(name)
        compose.waitForIdle()
    }

    @Test
    fun `a new name of a connection is added linked`() {
        openChooser()
        val create = refs.createSoulResult
        refs.createSoulResult = { name -> create(name)?.also { connections.links += SoulLink(it.id, it.name) } }
        search("Zoé")
        compose.onNodeWithText(string(R.string.souls_add_named, "Zoé")).assertDoesNotExist()
        compose.onNodeWithText(string(R.string.souls_add_apart, "Zoé")).assertExists()
        compose.onNodeWithText(string(R.string.souls_add_linked, "Zoé")).performClick()
        compose.waitForIdle()
        assertEquals(listOf<Pair<String, String?>>("soul-Zoé" to "c-zoe"), connections.linkWrites)
        onText(R.string.souls_done_count, 1).assertIsEnabled()
        compose.onNodeWithContentDescription(string(R.string.soul_link_undo_a11y, "Zoé Blanc")).assertExists()
    }

    @Test
    fun `added without linking, they are chosen and not asked about`() {
        openChooser()
        search("Zoé")
        compose.onNodeWithText(string(R.string.souls_add_apart, "Zoé")).performClick()
        compose.waitForIdle()
        assertTrue(connections.linkWrites.isEmpty())
        assertEquals(listOf("soul-Zoé"), declines.declined.map { it.second })
        compose.onNodeWithText(string(R.string.soul_link_also, "Zoé")).assertDoesNotExist()
        onText(R.string.souls_done_count, 1).assertIsEnabled()
    }
}
