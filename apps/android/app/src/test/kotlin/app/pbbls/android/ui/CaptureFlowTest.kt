package app.pbbls.android.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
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
import app.pbbls.android.testing.FakeMomentWriteService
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
 * by tapping, `save_moment` gets the name, and the two saves land where A-14
 * says: "Keep for me" back on Path, "Save & make it a pebble" on Complete's first
 * step for the new moment.
 */
@HiltAndroidTest
class CaptureFlowTest : AppUiTest() {
    @Inject lateinit var writes: FakeMomentWriteService

    @Inject lateinit var connections: FakeConnectionsService

    private fun onCaptureNameStep(name: String) {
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
    fun `saving a capture returns to the path`() {
        onCaptureNameStep("Walk")

        onText(R.string.sharing_keep_me).performClick()

        compose.onNodeWithTag(JourneyTags.NEW_PEBBLE).assertIsDisplayed()
        onText(R.string.capture_moment_title).assertDoesNotExist()
        val saved = writes.saved.single()
        assertEquals("Walk", saved.name)
        assertNull(saved.description)
        assertNull(saved.snaps)
    }

    @Test
    fun `make it a pebble now saves and opens Complete for the new moment`() {
        writes.nextMomentId = "moment-9"
        onCaptureNameStep("Walk")

        onText(R.string.capture_save_and_pebble).performClick()

        onText(R.string.record_valence_title).assertIsDisplayed()
        assertEquals("Walk", writes.saved.single().name)

        // Complete replaced Capture, so leaving it lands on Path, not back on the name step.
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
        onText(R.string.action_retry).performClick()
        compose.waitForIdle()

        assertEquals(1, writes.saved.size)
        assertEquals(1, writes.audiences.size)
        compose.onNodeWithTag(JourneyTags.NEW_PEBBLE).assertIsDisplayed()
    }

    @Test
    fun `a lost share says it could not be checked, and offers no retry`() {
        connections.connections = listOf(connection("c-1", "Léa"))
        onCaptureNameStep("Walk")
        onText("Léa").performClick()
        writes.failOnAudience = IOException("timed out")
        onText(string(R.string.sharing_keep_one, "Léa")).performClick()
        compose.waitForIdle()

        onText(R.string.sharing_unchecked).assertIsDisplayed()
        onText(R.string.action_retry).assertDoesNotExist()
        onText(R.string.action_close).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(JourneyTags.NEW_PEBBLE).assertIsDisplayed()
    }
}
