package app.pbbls.android.ui

import android.provider.Settings
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import app.pbbls.android.R
import app.pbbls.android.core.common.JourneyTags
import app.pbbls.android.core.data.AchievementMomentCard
import app.pbbls.android.core.data.AchievementNotificationService
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.testing.AppUiTest
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeVoiceMachineFactory
import app.pbbls.android.testing.UiFixtures
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.inject.Inject

/**
 * Back-handler precedence (#857). `NavDisplay` registers the handler that pops
 * the stack; a screen that registers its own `NavigationBackHandler` while it
 * is composed must win over it, and anything drawn above the display must win
 * over both. Each test sends the system back gesture through the activity's
 * dispatcher ([AppUiTest.pressBack]), so the platform decides — not the test.
 */
@HiltAndroidTest
class BackTest : AppUiTest() {
    @Inject lateinit var moments: FakeMomentReadService

    @Inject lateinit var achievements: AchievementNotificationService

    @Inject lateinit var voices: FakeVoiceMachineFactory

    private fun onPath() {
        skipOnboarding()
        launch()
        signIn()
        openPath()
    }

    private fun openCapture() {
        compose.onNodeWithTag(JourneyTags.NEW_PEBBLE).performClick()
        onText(R.string.record_photo_title).assertIsDisplayed()
    }

    @Test
    fun `back on a later capture step goes to the previous step, not off the cover`() {
        onPath()
        openCapture()
        onText(R.string.capture_just_write).performClick()
        onText(R.string.capture_moment_title).assertIsDisplayed()

        pressBack()

        onText(R.string.record_photo_title).assertIsDisplayed()
    }

    @Test
    fun `back on the first capture step with nothing written closes the flow`() {
        onPath()
        openCapture()

        pressBack()

        onText(R.string.record_photo_title).assertDoesNotExist()
        compose.onNodeWithTag(JourneyTags.NEW_PEBBLE).assertIsDisplayed()
    }

    @Test
    fun `back from the page goes to the photo, and only back from the photo asks before closing`() {
        onPath()
        openCapture()
        onText(R.string.capture_just_write).performClick()
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("Coffee with Mo")
        onText(R.string.capture_moment_title).assertIsDisplayed()

        pressBack()
        onText(R.string.record_photo_title).assertIsDisplayed()
        onText(R.string.capture_close_title).assertDoesNotExist()

        pressBack()
        onText(R.string.capture_close_title).assertIsDisplayed()

        onText(R.string.record_close_keep_going).performClick()
        onText(R.string.capture_close_title).assertDoesNotExist()
        onText(R.string.record_photo_title).assertIsDisplayed()
    }

    @Test
    fun `a cover with no handler of its own is popped by the display`() {
        onPath()
        onText(R.string.tab_you).performClick()
        compose.onNodeWithContentDescription(string(R.string.settings_title)).performClick()
        onText(R.string.settings_title).assertIsDisplayed()

        pressBack()

        onYou().assertIsDisplayed()
    }

    @Test
    fun `back on the edit cover dismisses it to the detail beneath`() {
        moments.path = listOf(UiFixtures.pathMoment(happenedAt = UiFixtures.thisWeek()))
        moments.moments = mapOf("moment-1" to UiFixtures.momentDetail())
        onPath()
        // The first load may wait for the grain tiles of the weeks (up to 300 ms, off the main thread): the rows come after it.
        compose.waitUntil(ROWS_TIMEOUT_MS) { compose.onAllNodesWithTag(JourneyTags.PATH_PEBBLE_ROW).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag(JourneyTags.PATH_PEBBLE_ROW).performClick()
        compose.onNodeWithContentDescription(string(R.string.more_actions_a11y)).performClick()
        onText(R.string.edit_pebble_title).performClick()
        onText(R.string.edit_pebble_title).assertIsDisplayed()

        pressBack()

        onText(R.string.edit_pebble_title).assertDoesNotExist()
        compose.onNodeWithContentDescription(string(R.string.more_actions_a11y)).assertIsDisplayed()
    }

    /** No callback of the page runs on a system back: the display stops the popped entry's lifecycle. */
    @Test
    fun `back from a moment whose voice plays stops it before the page is gone`() {
        // Reduced motion: the machine's frame loop would keep the test clock from ever being idle.
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        moments.path = listOf(UiFixtures.pathMoment(happenedAt = UiFixtures.thisWeek()))
        val note = VoiceNote(id = "voice-1", storagePath = "user-1/voice-1/voice.m4a", durationMs = 12_000)
        moments.moments = mapOf("moment-1" to UiFixtures.momentDetail(voice = note))
        onPath()
        compose.onNodeWithTag(JourneyTags.PATH_PEBBLE_ROW).performClick()
        val play = compose.onNodeWithContentDescription(string(R.string.voice_key_play), substring = true)
        play.performScrollTo().performClick()
        idleMainLooperFor(1_000)
        assertTrue(voices.engines.last.isPlaying)

        compose.mainClock.autoAdvance = false
        sendBack()
        repeat(3) {
            compose.mainClock.advanceTimeByFrame()
            idleMainLooperFor(1)
        }
        assertFalse(voices.engines.last.isPlaying)
        compose.onNodeWithContentDescription(string(R.string.more_actions_a11y)).assertExists()
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun `onboarding swallows back`() {
        launch()
        signIn()
        onText(R.string.onboarding_promise_cta).assertIsDisplayed()

        pressBack()

        onText(R.string.onboarding_promise_cta).assertIsDisplayed()
    }

    @Test
    fun `an achievement moment over a cover takes back before the cover does`() {
        onPath()
        onText(R.string.tab_you).performClick()
        compose.onNodeWithContentDescription(string(R.string.settings_title)).performClick()
        compose.runOnIdle {
            achievements.present(listOf(AchievementMomentCard(slug = "first-pebble", record = null, karmaGranted = 5)))
        }
        onText(R.string.achievement_moment_eyebrow).assertIsDisplayed()

        pressBack()

        onText(R.string.achievement_moment_eyebrow).assertDoesNotExist()
        onText(R.string.settings_title).assertIsDisplayed()

        pressBack()

        onYou().assertIsDisplayed()
    }

    private companion object {
        const val ROWS_TIMEOUT_MS = 5_000L
    }
}
