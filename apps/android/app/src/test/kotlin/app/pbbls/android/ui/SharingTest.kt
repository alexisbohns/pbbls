package app.pbbls.android.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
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
}
