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
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.MomentSnap
import app.pbbls.android.core.model.SoulLink
import app.pbbls.android.core.model.SoulRef
import app.pbbls.android.core.ui.QUESTION_SETTLES_MS
import app.pbbls.android.testing.AppUiTest
import app.pbbls.android.testing.FakeConnectionsService
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeReferenceDataService
import app.pbbls.android.testing.FakeSoulsService
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.afterAnnouncement
import app.pbbls.android.testing.announced
import app.pbbls.android.testing.connection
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

    @Inject lateinit var connections: FakeConnectionsService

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

    // ---- "Show this moment to Tom too?" (F15) ----

    private val withLea = MomentSharing.of(MomentAudience.PEOPLE, setOf("c-lea"))
    private val withBoth = MomentSharing.of(MomentAudience.PEOPLE, setOf("c-lea", "c-tom"))
    private val question get() = string(R.string.show_too_ask, "Tom")

    /** The page of a moment shared with Léa, with Tom just noted there. */
    private fun noteTom(
        sharing: MomentSharing = withLea,
        snaps: List<MomentSnap> = emptyList(),
    ) {
        connections.connections = listOf(connection("c-lea", "Léa"), connection("c-tom", "Tom"))
        connections.links = listOf(SoulLink("soul-lea", "Léa", "c-lea"), SoulLink("soul-tom", "Tom", "c-tom"))
        openPage(bare().copy(snaps = snaps).withSharing(sharing))
        openChooser()
        toggle("Tom")
        writes.onPeople = { moments.moments = mapOf("moment-1" to bare(tom).copy(snaps = snaps).withSharing(sharing)) }
        onText(R.string.souls_done_count, 1).performClick()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(QUESTION_SETTLES_MS + 50)
        compose.waitForIdle()
    }

    private fun show() {
        onText(R.string.show_too_yes).performScrollTo().performClick()
        compose.waitForIdle()
    }

    @Test
    fun `who was just noted is asked about, and Show adds them alone`() {
        noteTom()
        compose.onNodeWithText(question).performScrollTo().assertIsDisplayed()
        assertTrue(writes.audiences.isEmpty())
        show()
        assertEquals(listOf("moment-1" to withBoth), writes.audiences)
        compose.onNodeWithText(question).assertDoesNotExist()
    }

    @Test
    fun `No shows it to nobody`() {
        noteTom()
        onText(R.string.people_question_no).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText(question).assertDoesNotExist()
        assertTrue(writes.audiences.isEmpty())
    }

    @Test
    fun `at Public nothing is asked`() {
        noteTom(MomentSharing.of(MomentAudience.PUBLIC))
        compose.onNodeWithText(question).assertDoesNotExist()
    }

    @Test
    fun `a refusal names them once, and Try again adds them`() {
        noteTom()
        compose.afterAnnouncement()
        writes.failOnAudience = postgrestException("rate_limited")
        show()
        val said = string(R.string.kept_not_added, "Tom")
        assertEquals(1, compose.announced().count { it == said })
        compose.onNodeWithText(said).assertExists()
        compose.onNodeWithText("Retry").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(listOf("moment-1" to withBoth), writes.audiences)
        compose.onNodeWithText(said).assertDoesNotExist()
    }

    @Test
    fun `without an answer nobody is named, and Check again settles it`() {
        noteTom()
        compose.afterAnnouncement()
        writes.failOnAudience = IOException("lost")
        show()
        val said = string(R.string.sharing_unchecked)
        assertEquals(1, compose.announced().count { it == said })
        compose.onNodeWithText(string(R.string.kept_not_added, "Tom")).assertDoesNotExist()
        onText(R.string.kept_check_again).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText(string(R.string.kept_not_added, "Tom")).assertExists()
        assertTrue(writes.audiences.isEmpty())
    }

    @Test
    fun `back waits for the share, then leaves, and stays for a refusal`() {
        noteTom()
        val refusal = CompletableDeferred<Unit>()
        writes.audienceGate = refusal
        writes.failOnAudience = postgrestException("rate_limited")
        show()
        Espresso.pressBack()
        compose.waitForIdle()
        row(string(R.string.people_row_a11y, "Tom")).assertExists()
        refusal.complete(Unit)
        compose.waitForIdle()
        compose.onNodeWithText(string(R.string.kept_not_added, "Tom")).assertExists()

        val landing = CompletableDeferred<Unit>()
        writes.audienceGate = landing
        onText(R.string.flow_retry).performScrollTo().performClick()
        compose.waitForIdle()
        Espresso.pressBack()
        compose.waitForIdle()
        row(string(R.string.people_row_a11y, "Tom")).assertExists()
        landing.complete(Unit)
        compose.waitForIdle()
        row(string(R.string.people_row_a11y, "Tom")).assertDoesNotExist()
        assertEquals(1, writes.audiences.size)
    }

    @Test
    fun `at Me with a photo Show opens the sharing sheet and sends nothing, and the question is over`() {
        noteTom(MomentSharing.ONLY_ME, snaps = listOf(MomentSnap("snap-1", "user-1/snap-1")))
        show()
        compose.onNodeWithText("Tom", substring = true).assertExists()
        onText(R.string.sharing_photo_keep).assertExists()
        assertTrue(writes.audiences.isEmpty())
        Espresso.pressBack()
        compose.waitForIdle()
        compose.onNodeWithText(question).assertDoesNotExist()
    }

    @Test
    fun `behind the people sheet nothing is asked, and it comes back with the page`() {
        noteTom()
        row(string(R.string.people_row_a11y, "Tom")).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText(question).assertDoesNotExist()
        Espresso.pressBack()
        compose.waitForIdle()
        compose.onNodeWithText(question).assertExists()
    }
}
