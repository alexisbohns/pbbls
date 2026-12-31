package app.pbbls.android.ui

import android.net.Uri
import android.provider.Settings
import androidx.annotation.PluralsRes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import app.pbbls.android.R
import app.pbbls.android.core.common.JourneyTags
import app.pbbls.android.core.data.ProcessedImage
import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.features.path.batch.BatchHandOver
import app.pbbls.android.testing.AppUiTest
import app.pbbls.android.testing.FakeComposerMedia
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeReferenceDataService
import app.pbbls.android.testing.FakeServicesModule
import app.pbbls.android.testing.FakeSnapWriteRepository
import app.pbbls.android.testing.FakeVoiceMicrophone
import app.pbbls.android.testing.FakeVoiceRepository
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.answerUpToTheDomain
import app.pbbls.android.testing.cell
import app.pbbls.android.testing.passTheCeremony
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.OffsetDateTime
import javax.inject.Inject

/**
 * Several photos opened over a moment not kept yet: whatever becomes of the batch, its name, its photo and its voice are
 * there after it, on the page that shows them.
 */
@HiltAndroidTest
class BatchOverDraftTest : AppUiTest() {
    @Inject lateinit var writes: FakeMomentWriteService

    @Inject lateinit var moments: FakeMomentReadService

    @Inject lateinit var media: FakeComposerMedia

    @Inject lateinit var snaps: FakeSnapWriteRepository

    @Inject lateinit var voices: FakeVoiceRepository

    @Inject lateinit var microphone: FakeVoiceMicrophone

    @Inject lateinit var refs: FakeReferenceDataService

    @Inject lateinit var handOver: BatchHandOver

    private fun uri(place: Int): Uri = Uri.parse("content://photos/$place")

    private fun onCount(
        @PluralsRes id: Int,
        count: Int,
    ) = compose.onNodeWithText(context.resources.getQuantityString(id, count, count))

    private fun name() = compose.onNode(hasContentDescription(string(R.string.capture_field_name)) and hasSetTextAction())

    private fun key(id: Int) = compose.onNodeWithContentDescription(string(id))

    @Before
    fun arm() {
        // Reduced motion: the machine's frame loop would keep the test clock from ever being idle.
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        microphone.isAllowed = true
        FakeServicesModule.cannedResponses["/v_emotions_with_palette"] =
            """
            [{"id":"emotion-happy","slug":"happy","name":"Happy","emoji":"🙂","category_id":"cat-1",
              "category_slug":"joy","category_name":"Joy","primary_color":"#6B8F71FF",
              "secondary_color":"#A3C4A8FF","light_color":"#E4F0E6FF","surface_color":"#F3F8F4FF",
              "dark_color":"#2F4A34FF","shaded_color":"#4F6B54FF"}]
            """.trimIndent()
        refs.domains = listOf(Domain(id = "domain-1", slug = "work", name = "Work", label = "Where tests live"))
        refs.hasLoaded = true
        moments.moments = mapOf("moment-new" to UiFixtures.momentDetail(id = "moment-new", pebble = null, sharing = MomentSharing.ONLY_ME))
        media.processed = ProcessedImage(original = byteArrayOf(1), thumb = byteArrayOf(2))
        repeat(2) { media.takenAt[uri(it)] = OffsetDateTime.parse("2026-12-19T00:00:00Z").plusHours(it.toLong()) }
    }

    /** A name, a photo and a voice on the moment page, then "Several" from the start page and two photos. */
    private fun pickOverADraft() {
        skipOnboarding()
        launch()
        signIn()
        openPath()
        compose.onNodeWithTag(JourneyTags.NEW_PEBBLE).performClick()
        onText(R.string.batch_several).performClick()
        answerPhotoPicker(listOf(uri(9)))
        idleMainLooperFor(1_000)
        name().performTextInput("Walk")
        onText(R.string.voice_add).performScrollTo().performClick()
        key(R.string.voice_key_record).performClick()
        // The take's file is made on a real background thread, and Stop is there once the microphone is open.
        val stop = hasContentDescription(string(R.string.voice_key_stop))
        compose.waitUntil(MICROPHONE_TIMEOUT_MS) { compose.onAllNodes(stop).fetchSemanticsNodes().isNotEmpty() }
        idleMainLooperFor(5_000)
        key(R.string.voice_key_stop).performClick()
        idleMainLooperFor(1_000)
        onText(R.string.voice_keep).performClick()
        idleMainLooperFor(1_000)
        key(R.string.record_back_a11y).performClick()
        onText(R.string.record_photo_title).assertIsDisplayed()
        onText(R.string.batch_several).performClick()
        answerPhotoPicker(List(2, ::uri))
        onCount(R.plurals.batch_title, 2).assertIsDisplayed()
    }

    private fun keepAndFinishLater() {
        onCount(R.plurals.batch_keep_all, 2).performClick()
        onText(R.string.batch_finish_later).performClick()
        compose.waitForIdle()
    }

    private fun openTheFirst() {
        val open = string(R.string.batch_open, "").trim()
        compose.onAllNodes(hasContentDescription(open, substring = true))[0].performClick()
        compose.waitForIdle()
    }

    private fun assertTheDraftIsThere() {
        compose.waitForIdle()
        onText(R.string.capture_moment_title).assertIsDisplayed()
        compose.onNodeWithText("Walk").assertExists()
        key(R.string.photo_label).assertExists()
        compose.onNode(hasContentDescription(string(R.string.voice_chip_a11y, "").trim(), substring = true)).assertExists()
        assertTrue(snaps.deletedSnapIds.isEmpty() && snaps.deletedPrefixes.isEmpty())
        assertTrue(voices.deletedPaths.isEmpty())
    }

    @Test
    fun `Done comes back to the draft`() {
        pickOverADraft()
        keepAndFinishLater()
        onText(R.string.kept_done).performClick()
        assertTheDraftIsThere()
    }

    @Test
    fun `Leave comes back to the draft`() {
        pickOverADraft()
        snaps.uploadGate = CompletableDeferred()
        onCount(R.plurals.batch_keep_all, 2).performClick()
        pressBack()
        onText(R.string.kept_leave).performClick()
        assertTheDraftIsThere()
        compose.runOnIdle { snaps.uploadGate?.complete(Unit) }
        assertTheDraftIsThere()
    }

    @Test
    fun `back from the board is the start page, and the draft is behind it`() {
        pickOverADraft()
        pressBack()
        onText(R.string.record_photo_title).assertIsDisplayed()
        onText(R.string.capture_just_write).assertDoesNotExist()
        assertTrue(writes.saved.isEmpty())
    }

    @Test
    fun `a moment opened from the summary, then Done, comes back to the draft`() {
        pickOverADraft()
        keepAndFinishLater()
        openTheFirst()
        onText(R.string.kept_done).performClick()
        assertTheDraftIsThere()
    }

    /** The end screen offers no Record another there: a second start page would cover the draft. */
    @Test
    fun `a pebble made from the summary comes back to the draft`() {
        pickOverADraft()
        keepAndFinishLater()
        openTheFirst()
        onText(R.string.complete_cta).performClick()
        compose.answerUpToTheDomain("Happy")
        compose.cell("Work").performClick()
        onText(R.string.sentence_see_my_pebble).performClick()
        compose.passTheCeremony(string(R.string.record_action_continue))
        onText(R.string.richer_record_another).assertDoesNotExist()
        onText(R.string.record_action_continue).performClick()
        onText(R.string.path_objects_looks_good).performScrollTo().performClick()
        compose.waitForIdle()
        onText(R.string.kept_done).performClick()
        assertTheDraftIsThere()
    }

    /** With a photo or a voice in Storage the page opens there anyway: only a name is what could look lost. */
    @Test
    fun `a process death over a moment of the summary, then Done, comes back to the draft`() {
        skipOnboarding()
        launch()
        signIn()
        openPath()
        compose.onNodeWithTag(JourneyTags.NEW_PEBBLE).performClick()
        onText(R.string.capture_just_write).performClick()
        name().performTextInput("Walk")
        key(R.string.record_back_a11y).performClick()
        onText(R.string.batch_several).performClick()
        answerPhotoPicker(List(2, ::uri))
        keepAndFinishLater()
        openTheFirst()
        // The test's singletons outlive its process death; the phone's do not.
        compose.runOnIdle { handOver.takeLeft() }
        restartAfterProcessDeath()
        signIn()
        onText(R.string.kept_done).performClick()
        compose.waitForIdle()
        onText(R.string.capture_moment_title).assertIsDisplayed()
        compose.onNodeWithText("Walk").assertExists()
    }

    @Test
    fun `after a process death the batch is gone and the draft is there`() {
        pickOverADraft()
        restartAfterProcessDeath()
        signIn()
        assertTheDraftIsThere()
    }

    private companion object {
        /** The longest a test waits for the microphone to open. */
        const val MICROPHONE_TIMEOUT_MS = 5_000L
    }
}
