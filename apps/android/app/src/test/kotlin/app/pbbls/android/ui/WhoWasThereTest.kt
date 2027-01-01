package app.pbbls.android.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.espresso.Espresso
import app.pbbls.android.R
import app.pbbls.android.core.common.JourneyTags
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.SoulRef
import app.pbbls.android.testing.AppUiTest
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeReferenceDataService
import app.pbbls.android.testing.FakeSoulsService
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.postgrestException
import dagger.hilt.android.testing.HiltAndroidTest
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config
import java.io.IOException
import javax.inject.Inject

/** Who was at a moment (#1871, #1915): its row on the opened page, the chooser over it, and the person's own page. */
@HiltAndroidTest
class WhoWasThereTest : AppUiTest() {
    @Inject lateinit var moments: FakeMomentReadService

    @Inject lateinit var writes: FakeMomentWriteService

    @Inject lateinit var refs: FakeReferenceDataService

    @Inject lateinit var souls: FakeSoulsService

    private val lea = SoulRef("soul-lea", "Léa")
    private val tom = SoulRef("soul-tom", "Tom")

    private fun bare(vararg people: SoulRef): MomentDetail = UiFixtures.momentDetail(name = "Swim", pebble = null, souls = people.toList())

    private fun openPage(detail: MomentDetail) {
        moments.path = listOf(UiFixtures.pathMoment(name = "Swim", pebble = null, happenedAt = UiFixtures.thisWeek()))
        moments.moments = mapOf("moment-1" to detail)
        refs.souls = listOf(UiFixtures.soul(id = "soul-lea", name = "Léa"), UiFixtures.soul(id = "soul-tom", name = "Tom"))
        refs.hasLoaded = true
        skipOnboarding()
        launch()
        signIn()
        openPath()
        compose.onAllNodesWithTag(JourneyTags.PATH_PEBBLE_ROW)[0].performClick()
        compose.waitForIdle()
    }

    private fun row(spoken: String) = compose.onNodeWithContentDescription(spoken)

    private fun openChooser() {
        row(string(R.string.souls_who_was_there)).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun toggle(name: String) = compose.onAllNodes(hasText(name) and isToggleable()).onFirst().performClick()

    @Test
    fun `a moment with nobody asks who was there`() {
        openPage(bare())
        row("Who was there?").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "+fr")
    fun `it asks in French`() {
        openPage(bare())
        row("Qui était là ?").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `two people picked are written once, and the page names them`() {
        openPage(bare())
        openChooser()
        toggle("Léa")
        toggle("Tom")
        writes.onPeople = { moments.moments = mapOf("moment-1" to bare(lea, tom)) }
        onText(R.string.souls_done_count, 2).performClick()
        compose.waitForIdle()

        assertEquals(listOf("moment-1" to listOf("soul-lea", "soul-tom")), writes.people)
        row(string(R.string.people_row_a11y, "Léa and Tom")).assertExists()
        onText(R.string.souls_done_count, 2).assertDoesNotExist()
    }

    @Test
    fun `closed without Done, nothing is written`() {
        openPage(bare())
        openChooser()
        toggle("Léa")
        Espresso.pressBack()
        compose.waitForIdle()

        assertTrue(writes.people.isEmpty())
        onText(R.string.souls_done_count, 1).assertDoesNotExist()
        row(string(R.string.souls_who_was_there)).assertExists()
    }

    @Test
    fun `a failed write keeps the choice, says so, and Retry writes it`() {
        openPage(bare())
        openChooser()
        toggle("Léa")
        writes.failOnPeople = IOException("offline")
        onText(R.string.souls_done_count, 1).performClick()
        compose.waitForIdle()

        onText(R.string.moment_save_error_generic).assertIsDisplayed()
        assertTrue(writes.people.isEmpty())
        compose.onNodeWithContentDescription(string(R.string.souls_remove_named, "Léa")).assertExists()

        onText(R.string.profile_retry).performClick()
        compose.waitForIdle()
        assertEquals(listOf("moment-1" to listOf("soul-lea")), writes.people)
        onText(R.string.moment_save_error_generic).assertDoesNotExist()
    }

    @Test
    fun `a person who is gone leaves the choice, and the others can be saved`() {
        openPage(bare())
        openChooser()
        toggle("Léa")
        toggle("Tom")
        refs.soulsOnRefresh = listOf(UiFixtures.soul(id = "soul-lea", name = "Léa"))
        writes.failOnPeople = postgrestException("soul_not_owned", sqlState = "42501", status = HttpStatusCode.Forbidden)
        onText(R.string.souls_done_count, 2).performClick()
        compose.waitForIdle()

        onText(R.string.pebble_error_soul_gone).assertIsDisplayed()
        compose.onAllNodesWithText("Tom").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
        assertTrue(writes.people.isEmpty())

        onText(R.string.profile_retry).performClick()
        compose.waitForIdle()
        assertEquals(listOf("moment-1" to listOf("soul-lea")), writes.people)
    }

    @Test
    fun `a person's page lists a bare moment, and deletes it from there`() {
        souls.souls = listOf(UiFixtures.soul(id = "soul-lea", name = "Léa"))
        moments.withSoul = listOf(bare(lea))
        skipOnboarding()
        launch()
        signIn()
        compose.onNode(hasText(string(R.string.tab_people)) and isSelectable()).performClick()
        compose.onAllNodesWithText("Léa").onFirst().performClick()
        compose.waitForIdle()

        compose.onNodeWithText("1 moment").assertIsDisplayed()
        val moment = compose.onNodeWithText("Swim")
        moment.assertIsDisplayed()

        moment.performTouchInput { longClick() }
        onText(R.string.pebble_delete).performClick()
        onText(R.string.delete_moment).performClick()
        compose.waitForIdle()

        assertEquals(listOf("moment-1"), writes.deletedMoments)
        assertTrue(writes.deletedPebbles.isEmpty())
    }

    @Test
    fun `nobody can be tapped in or out while the save runs, and the page shows who was sent`() {
        openPage(bare())
        openChooser()
        toggle("Léa")
        val gate = CompletableDeferred<Unit>()
        writes.gate = gate
        writes.onPeople = { sent -> moments.moments = mapOf("moment-1" to bare(*listOf(lea, tom).filter { it.id in sent }.toTypedArray())) }
        onText(R.string.souls_done_count, 1).performClick()
        compose.waitForIdle()
        toggle("Tom")
        compose.waitForIdle()
        onText(R.string.souls_done_count, 1).assertIsNotEnabled()
        onText(R.string.souls_done_count, 2).assertDoesNotExist()

        gate.complete(Unit)
        compose.waitForIdle()
        assertEquals(listOf("moment-1" to listOf("soul-lea")), writes.people)
        row(string(R.string.people_row_a11y, "Léa")).assertExists()
    }

    @Test
    fun `a save whose answer is lost never leaves the old people on the page`() {
        openPage(bare())
        openChooser()
        toggle("Léa")
        writes.losePeopleAnswer = true
        writes.onPeople = { moments.failMoment = IOException("offline") }
        onText(R.string.souls_done_count, 1).performClick()
        compose.waitForIdle()
        onText(R.string.moment_save_error_generic).assertIsDisplayed()

        // The sheet closes on it, and the page reads the moment again: that fails too, so it says so.
        Espresso.pressBack()
        compose.waitForIdle()
        row(string(R.string.souls_who_was_there)).assertDoesNotExist()

        moments.failMoment = null
        moments.moments = mapOf("moment-1" to bare(lea))
        onText(R.string.profile_retry).performClick()
        compose.waitForIdle()
        row(string(R.string.people_row_a11y, "Léa")).assertExists()
    }
}
