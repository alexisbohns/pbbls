package app.pbbls.android.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.pbbls.android.R
import app.pbbls.android.core.common.JourneyTags
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.MomentSnap
import app.pbbls.android.testing.AppUiTest
import app.pbbls.android.testing.FakeConnectionsService
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeProfileService
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.connection
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import javax.inject.Inject

/** Who can see a moment, from its opened page (#1852): the row, the parts, the choices, the people, and Save. */
@HiltAndroidTest
class SharingTest : AppUiTest() {
    @Inject lateinit var moments: FakeMomentReadService

    @Inject lateinit var writes: FakeMomentWriteService

    @Inject lateinit var connections: FakeConnectionsService

    @Inject lateinit var profiles: FakeProfileService

    private fun moment(sharing: MomentSharing) =
        UiFixtures.momentDetail(
            name = "Swim",
            snaps = listOf(MomentSnap("snap-1", "user-1/snap-1", 0)),
            pebble = null,
            sharing = sharing,
        )

    private fun row(label: String) = compose.onNodeWithContentDescription(string(R.string.sharing_row_a11y, label), substring = true)

    @Test
    fun `a moment is shared with one person, its photo kept private`() {
        val withLea = MomentSharing.of(MomentAudience.PEOPLE, setOf("c-1"))
        moments.path = listOf(UiFixtures.pathMoment(name = "Swim", pebble = null, happenedAt = UiFixtures.thisWeek()))
        moments.moments = mapOf("moment-1" to moment(MomentSharing.ONLY_ME))
        connections.connections = listOf(connection("c-1", "Léa"), connection("c-2", "Tom"))
        skipOnboarding()
        launch()
        signIn()
        openPath()
        compose.onAllNodesWithTag(JourneyTags.PATH_PEBBLE_ROW)[0].performClick()

        row(string(R.string.sharing_only_you)).performScrollTo().performClick()
        onText(R.string.sharing_part_emotions).assertIsDisplayed()
        onText(R.string.sharing_part_moment).performClick()
        onText(R.string.sharing_some_people).performClick()
        compose.onNodeWithText("Léa").performClick()
        // The page under the sheet has a Back of its own.
        compose.onAllNodesWithContentDescription(string(R.string.profile_back_a11y)).onLast().performClick()

        // The first photo answer has to be given.
        onText(R.string.action_save).assertIsNotEnabled()
        onText(R.string.sharing_photo_keep).performClick()
        moments.moments = mapOf("moment-1" to moment(withLea))
        onText(R.string.action_save).assertIsEnabled().performClick()
        compose.waitForIdle()

        assertEquals(listOf("moment-1" to withLea), writes.audiences)
        assertEquals(listOf(false), profiles.setUsualPhotoAnswerCalls)
        assertTrue(writes.completed.isEmpty())
        row("Léa").assertExists()
        compose
            .onNodeWithContentDescription(string(R.string.sharing_photo_stays_private), substring = true)
            .assertExists()
    }

    // ---- Never fewer people than the truth, on the page as it is drawn ----

    private val public = MomentSharing.of(MomentAudience.PUBLIC)

    /** What the page draws, told by no one while it loads: TalkBack's own tree leaves the loading rows out. */
    private fun drawnRows(label: String = "") =
        compose.onAllNodesWithContentDescription(
            string(R.string.sharing_row_a11y, label).removeSuffix("."),
            substring = true,
            useUnmergedTree = true,
        )

    /** Opens a pebble the Path holds as secret, whose page says Only you, and saves it as public. */
    private fun sharePublicly(before: () -> Unit) {
        moments.path = listOf(UiFixtures.pathMoment(name = "Swim", happenedAt = UiFixtures.thisWeek()))
        moments.moments = mapOf("moment-1" to UiFixtures.momentDetail(name = "Swim", sharing = MomentSharing.ONLY_ME))
        skipOnboarding()
        launch()
        signIn()
        openPath()
        compose.onAllNodesWithTag(JourneyTags.PATH_PEBBLE_ROW)[0].performClick()
        row(string(R.string.sharing_only_you)).performScrollTo().performClick()
        onText(R.string.sharing_part_moment).performClick()
        onText(R.string.sharing_anyone_with_link).performClick()
        before()
        onText(R.string.action_save).performClick()
        compose.waitForIdle()
    }

    @Test
    fun `after a lost answer the page that loads again names nobody until it is read`() {
        val read = CompletableDeferred<Unit>()
        sharePublicly {
            writes.failOnAudience = IOException("timed out")
            moments.momentGate = read
        }
        drawnRows().assertCountEquals(0)

        moments.moments = mapOf("moment-1" to UiFixtures.momentDetail(name = "Swim", sharing = public))
        compose.runOnIdle { read.complete(Unit) }
        compose.waitForIdle()
        row(string(R.string.sharing_face_public)).assertExists()
    }

    @Test
    fun `after a lost answer the page says it cannot tell, and Check again tells`() {
        sharePublicly { writes.failOnAudience = IOException("timed out") }
        // The sheet is still up over the page.
        drawnRows().assertCountEquals(0)
        onText(R.string.kept_check_again).performScrollTo().performClick()
        compose.waitForIdle()
        row(string(R.string.sharing_only_you)).assertExists()
    }

    @Test
    fun `a shared pebble opened again from a row that has not caught up says who sees it from the first frame`() {
        sharePublicly { moments.moments = mapOf("moment-1" to UiFixtures.momentDetail(name = "Swim", sharing = public)) }
        pressBack()
        compose.waitForIdle()
        moments.momentGate = CompletableDeferred()
        compose.onAllNodesWithTag(JourneyTags.PATH_PEBBLE_ROW)[0].performClick()
        compose.waitForIdle()

        drawnRows(string(R.string.sharing_only_you)).assertCountEquals(0)
        drawnRows(string(R.string.sharing_face_public)).assertCountEquals(1)
    }

    private fun openUnknownFromTheMenu(answer: () -> Unit) {
        moments.path = listOf(UiFixtures.pathMoment(name = "Swim", pebble = null, happenedAt = UiFixtures.thisWeek()))
        moments.moments = mapOf("moment-1" to moment(MomentSharing.ONLY_ME).copy(audience = "neighbours"))
        skipOnboarding()
        launch()
        signIn()
        openPath()
        compose.onAllNodesWithTag(JourneyTags.PATH_PEBBLE_ROW)[0].performClick()
        drawnRows().assertCountEquals(0)
        answer()
        compose.onNodeWithContentDescription(string(R.string.more_actions_a11y)).performClick()
        onText(R.string.richer_who_can_see).performClick()
        compose.waitForIdle()
    }

    @Test
    fun `the menu reads who sees the moment before its sheet opens, when the page does not know`() {
        openUnknownFromTheMenu { moments.moments = mapOf("moment-1" to moment(public)) }
        onText(R.string.sharing_part_moment).assertIsDisplayed()
        // The parts say it, and nothing on the sheet says the moment is for its person alone.
        compose.onAllNodesWithText(string(R.string.sharing_face_public)).onFirst().assertExists()
        onText(R.string.sharing_unavailable).assertDoesNotExist()
    }

    @Test
    fun `the menu opens no sheet while nobody can say who sees the moment, and says so`() {
        openUnknownFromTheMenu {}
        onText(R.string.sharing_part_moment).assertDoesNotExist()
        onText(R.string.sharing_unavailable).assertIsDisplayed()
    }
}
