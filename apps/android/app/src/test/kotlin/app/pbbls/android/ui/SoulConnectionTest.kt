package app.pbbls.android.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.espresso.Espresso
import app.pbbls.android.R
import app.pbbls.android.core.model.SoulLink
import app.pbbls.android.testing.AppUiTest
import app.pbbls.android.testing.FakeConnectionsService
import app.pbbls.android.testing.FakeReferenceDataService
import app.pbbls.android.testing.FakeSoulsService
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.announced
import app.pbbls.android.testing.connection
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Test
import javax.inject.Inject

/** Which connection a person is, on their page (F16). */
@HiltAndroidTest
class SoulConnectionTest : AppUiTest() {
    @Inject lateinit var refs: FakeReferenceDataService

    @Inject lateinit var souls: FakeSoulsService

    @Inject lateinit var connections: FakeConnectionsService

    private fun openPerson() {
        val lea = UiFixtures.soul(id = "soul-lea", name = "Léa")
        refs.souls = listOf(lea)
        refs.hasLoaded = true
        souls.souls = listOf(lea)
        souls.soul = lea
        connections.connections = listOf(connection("c-lea", "Léa Martin"), connection("c-tom", "Tom"))
        connections.links = listOf(SoulLink("soul-lea", "Léa"), SoulLink("soul-tommy", "Tommy", "c-tom"))
        skipOnboarding()
        launch()
        signIn()
        compose.onNode(hasText(string(R.string.tab_people)) and isSelectable()).performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Léa").onFirst().performClick()
        compose.waitForIdle()
    }

    private fun openSheet() {
        onText(R.string.soul_link_ask, "Léa").performClick()
        compose.waitForIdle()
    }

    private fun linkButton() = compose.onAllNodesWithText(string(R.string.soul_link_action)).onLast()

    @Test
    fun `the name they share is picked, Link writes it, and Undo takes it back`() {
        openPerson()
        openSheet()
        compose.onNodeWithText("Tom").assertIsNotEnabled()
        onText(R.string.soul_link_taken, "Tommy").assertExists()
        assertEquals("nothing before Link", emptyList<Any>(), connections.linkWrites)
        linkButton().assertIsEnabled().performClick()
        compose.waitForIdle()

        assertEquals(listOf("soul-lea" to "c-lea"), connections.linkWrites)
        compose.onNodeWithText("Connection: Léa Martin").assertIsDisplayed()
        onText(R.string.soul_link_note, "Léa").assertIsDisplayed()

        compose.onNodeWithContentDescription(string(R.string.soul_link_undo_a11y, "Léa Martin")).performClick()
        compose.waitForIdle()
        assertEquals("soul-lea" to null, connections.linkWrites.last())
        onText(R.string.soul_link_ask, "Léa").assertIsDisplayed()
    }

    @Test
    fun `a refusal keeps the sheet, and is said once`() {
        openPerson()
        openSheet()
        connections.links += SoulLink("soul-lili", "Lili", "c-lea")
        linkButton().performClick()
        val refusal = string(R.string.soul_link_error_taken)
        assertEquals(1, compose.announced().count { refusal in it })
        onText(R.string.soul_link_error_taken).assertIsDisplayed()
        onText(R.string.soul_link_taken, "Lili").assertExists()
    }

    @Test
    fun `an invite sent from the sheet comes back to it`() {
        openPerson()
        openSheet()
        onText(R.string.soul_link_invite).performScrollTo().performClick()
        compose.waitForIdle()
        onText(R.string.soul_link_which, "Léa").assertDoesNotExist()

        connections.connections += connection("c-zoe", "Zoé")
        Espresso.pressBack()
        compose.waitForIdle()
        onText(R.string.soul_link_which, "Léa").assertIsDisplayed()
        compose.onNodeWithText("Zoé").assertExists()
    }
}
