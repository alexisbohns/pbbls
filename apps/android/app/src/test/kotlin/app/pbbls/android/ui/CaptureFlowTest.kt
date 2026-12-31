package app.pbbls.android.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import app.pbbls.android.R
import app.pbbls.android.core.common.JourneyTags
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.testing.AppUiTest
import app.pbbls.android.testing.FakeConnectionsService
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.connection
import app.pbbls.android.testing.postgrestException
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException
import javax.inject.Inject

/**
 * Capture end to end (#1048): New pebble opens it, the two steps are walked
 * by tapping, `save_moment` gets the name, and the moment's own page opens
 * (F5): its Done lands back on the Path, "Make it a pebble" opens Complete over it.
 */
@HiltAndroidTest
class CaptureFlowTest : AppUiTest() {
    @Inject lateinit var writes: FakeMomentWriteService

    @Inject lateinit var connections: FakeConnectionsService

    @Inject lateinit var moments: FakeMomentReadService

    private fun onCaptureNameStep(
        name: String,
        momentId: String = "moment-new",
    ) {
        moments.moments =
            mapOf(momentId to UiFixtures.momentDetail(id = momentId, name = name, pebble = null, sharing = MomentSharing.ONLY_ME))
        skipOnboarding()
        launch()
        signIn()
        openPath()
        compose.onNodeWithTag(JourneyTags.NEW_PEBBLE).performClick()
        onText(R.string.record_photo_title).assertIsDisplayed()
        onText(R.string.capture_just_write).performClick()
        onText(R.string.capture_moment_title).assertIsDisplayed()
        compose.onAllNodes(hasSetTextAction())[0].performTextInput(name)
    }

    @Test
    fun doneReturnsToWhereTheFlowStarted() {
        onCaptureNameStep("Walk")

        onText(R.string.sharing_keep_me).performClick()
        onText(R.string.kept_done).performClick()

        compose.onNodeWithTag(JourneyTags.NEW_PEBBLE).assertIsDisplayed()
        onText(R.string.capture_moment_title).assertDoesNotExist()
        val saved = writes.saved.single()
        assertEquals("Walk", saved.name)
        assertNull(saved.description)
        assertNull(saved.snaps)
    }

    @Test
    fun `Make it a pebble opens Complete over the kept page, and back comes back to it`() {
        writes.nextMomentId = "moment-9"
        onCaptureNameStep("Walk", momentId = "moment-9")
        onText(R.string.sharing_keep_me).performClick()

        onText(R.string.complete_cta).performClick()

        onText(R.string.sentence_stem_duration).assertIsDisplayed()
        assertEquals("Walk", writes.saved.single().name)

        pressBack()
        onText(R.string.kept_more).assertIsDisplayed()
        // The kept page replaced Capture: back from it lands on Path, not on the name step.
        pressBack()
        compose.onNodeWithTag(JourneyTags.NEW_PEBBLE).assertIsDisplayed()
        onText(R.string.capture_moment_title).assertDoesNotExist()
    }

    private fun onText(text: String) = compose.onNodeWithText(text)

    @Test
    fun `the button names who is picked, and shows them the moment`() {
        connections.connections = listOf(connection("c-1", "Léa"))
        onCaptureNameStep("Walk")
        onText("Léa").performClick()
        onText(string(R.string.sharing_keep_one, "Léa")).performClick()
        compose.waitForIdle()

        assertEquals("Walk", writes.saved.single().name)
        assertEquals(listOf(MomentSharing.of(MomentAudience.PEOPLE, setOf("c-1"))), writes.audiences.map { it.second })
        onText(R.string.kept_done).performClick()
        compose.onNodeWithTag(JourneyTags.NEW_PEBBLE).assertIsDisplayed()
    }

    @Test
    fun aRestoredPageIsAtMeWithNoPhotoAnswer() {
        connections.connections = listOf(connection("c-1", "Léa"))
        onCaptureNameStep("Walk")
        onText("Léa").performClick()
        onText(string(R.string.sharing_keep_one, "Léa")).assertIsDisplayed()

        restartAfterProcessDeath()
        signIn()
        compose.waitForIdle()

        compose.onNodeWithText("Walk").assertIsDisplayed()
        onText(R.string.sharing_keep_me).assertIsEnabled()
    }

    @Test
    fun otherOpensTheInviteScreenWithNoConnection() {
        onCaptureNameStep("Walk")
        onText(R.string.sharing_face_other).performClick()
        compose.waitForIdle()
        onText(R.string.connections_invite_title).assertIsDisplayed()

        pressBack()
        compose.onNodeWithText("Walk").assertIsDisplayed()
    }

    @Test
    fun otherOpensThePeopleWithConnections() {
        connections.connections = (1..6).map { connection("c-$it", "Person $it") }
        onCaptureNameStep("Walk")
        onText(R.string.sharing_face_other).performClick()
        onText("Person 6").performClick()
        compose.waitForIdle()
        onText(string(R.string.sharing_keep_one, "Person 6")).assertExists()
    }

    @Test
    fun nothingToShowBlocksTheButtonAndSaysWhy() {
        connections.connections = listOf(connection("c-1", "Léa"))
        onCaptureNameStep(" ")
        onText("Léa").performClick()
        onText(string(R.string.sharing_keep_one, "Léa")).assertIsNotEnabled()
        onText(R.string.sharing_shows_nothing).assertIsDisplayed()
    }

    @Test
    fun `a refused share says the moment is kept, and can be tried again`() {
        connections.connections = listOf(connection("c-1", "Léa"))
        onCaptureNameStep("Walk")
        onText("Léa").performClick()
        writes.failOnAudience = postgrestException("audience_not_allowed")
        onText(string(R.string.sharing_keep_one, "Léa")).performClick()
        compose.waitForIdle()
        // The line names who will see it, over the web's own words.
        onText(string(R.string.sharing_kept_one, "Léa")).assertIsDisplayed()
        onText(R.string.action_retry).performClick()
        compose.waitForIdle()

        assertEquals(1, writes.saved.size)
        assertEquals(1, writes.audiences.size)
        onText(R.string.kept_done).performClick()
        compose.onNodeWithTag(JourneyTags.NEW_PEBBLE).assertIsDisplayed()
    }

    @Test
    fun `someone gone before the page could be told is not named by it, nor by its Try again`() {
        connections.connections = listOf(connection("c-1", "Léa"), connection("c-2", "Tom"))
        onCaptureNameStep("Walk")
        onText("Léa").performClick()
        onText("Tom").performClick()
        writes.failOnAudience = postgrestException("connection_not_found", sqlState = "P0002")
        // Capture cannot read who is left; the moment's page reads it as it opens.
        connections.failNext = IOException("offline")
        connections.connections = listOf(connection("c-1", "Léa"))
        onText(string(R.string.sharing_keep_two, "Léa", "Tom")).performClick()
        compose.waitForIdle()
        assertEquals(1, writes.audienceCalls)
        onText(string(R.string.sharing_kept_one, "Léa")).assertIsDisplayed()

        onText(R.string.action_retry).performClick()
        compose.waitForIdle()
        assertEquals(listOf(MomentSharing.of(MomentAudience.PEOPLE, setOf("c-1"))), writes.audiences.map { it.second })
    }

    @Test
    fun `a lost share says it could not be checked, and reads again without sending`() {
        connections.connections = listOf(connection("c-1", "Léa"))
        onCaptureNameStep("Walk")
        onText("Léa").performClick()
        writes.failOnAudience = IOException("timed out")
        onText(string(R.string.sharing_keep_one, "Léa")).performClick()
        compose.waitForIdle()
        // The page's own read found it at Me, and the share may still land: only the person's read settles it.
        onText(R.string.sharing_unchecked).assertIsDisplayed()
        onText(R.string.kept_check_again).performClick()
        compose.waitForIdle()
        onText(string(R.string.sharing_kept_one, "Léa")).assertIsDisplayed()

        writes.failOnAudience = IOException("timed out")
        onText(R.string.action_retry).performClick()
        compose.waitForIdle()
        onText(R.string.sharing_unchecked).assertIsDisplayed()
        onText(R.string.action_retry).assertDoesNotExist()
        onText(R.string.kept_check_again).performClick()
        compose.waitForIdle()
        assertEquals(2, writes.audienceCalls)
        // It is at Me: now there is a line, and a way to show it.
        onText(R.string.sharing_unchecked).assertDoesNotExist()
        onText(string(R.string.sharing_kept_one, "Léa")).assertIsDisplayed()
        onText(R.string.kept_done).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(JourneyTags.NEW_PEBBLE).assertIsDisplayed()
    }

    // ---- The close dialog keeps, so it names who will see it too ----

    /** Typed and picked on the page, then ✕ on the start page, where no face shows who it is for. */
    private fun closeFromTheStartPage(pick: () -> Unit) {
        connections.connections = listOf(connection("c-1", "Léa"), connection("c-2", "Tom"), connection("c-3", "Inès"))
        onCaptureNameStep("Walk")
        pick()
        compose.onNodeWithContentDescription(string(R.string.record_back_a11y)).performClick()
        onText(R.string.record_photo_title).assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.action_close)).performClick()
        onText(R.string.capture_close_title).assertIsDisplayed()
    }

    private fun keepsFor(
        sharing: MomentSharing?,
        label: String,
    ) {
        onText(label).performClick()
        compose.waitForIdle()
        assertEquals("Walk", writes.saved.single().name)
        assertEquals(listOfNotNull(sharing), writes.audiences.map { it.second })
    }

    @Test
    fun `the close dialog's button says it is kept for me`() {
        closeFromTheStartPage {}
        keepsFor(null, string(R.string.sharing_keep_me))
    }

    @Test
    fun `the close dialog's button names the one person picked`() {
        closeFromTheStartPage { onText("Léa").performClick() }
        keepsFor(MomentSharing.of(MomentAudience.PEOPLE, setOf("c-1")), string(R.string.sharing_keep_one, "Léa"))
    }

    @Test
    fun `the close dialog's button names or counts several people`() {
        closeFromTheStartPage {
            onText("Léa").performClick()
            onText("Tom").performClick()
        }
        keepsFor(MomentSharing.of(MomentAudience.PEOPLE, setOf("c-1", "c-2")), string(R.string.sharing_keep_two, "Léa", "Tom"))
    }

    @Test
    fun `the close dialog's button says public`() {
        closeFromTheStartPage { onText(R.string.sharing_face_public).performClick() }
        keepsFor(MomentSharing.of(MomentAudience.PUBLIC), string(R.string.sharing_keep_public))
    }
}
