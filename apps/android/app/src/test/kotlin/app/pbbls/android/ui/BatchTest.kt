package app.pbbls.android.ui

import android.net.Uri
import androidx.annotation.PluralsRes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import app.pbbls.android.R
import app.pbbls.android.core.common.JourneyTags
import app.pbbls.android.core.data.ProcessedImage
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.testing.AppUiTest
import app.pbbls.android.testing.FakeAchievementsService
import app.pbbls.android.testing.FakeComposerMedia
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeSnapWriteRepository
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.postgrestException
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.OffsetDateTime
import javax.inject.Inject

/** Several photos at once, end to end (F6): from the start page to the board, the names, the summary, and the Path. */
@HiltAndroidTest
class BatchTest : AppUiTest() {
    @Inject lateinit var writes: FakeMomentWriteService

    @Inject lateinit var moments: FakeMomentReadService

    @Inject lateinit var media: FakeComposerMedia

    @Inject lateinit var snaps: FakeSnapWriteRepository

    @Inject lateinit var achievements: FakeAchievementsService

    private fun uri(place: Int): Uri = Uri.parse("content://photos/$place")

    /** The start page, and [count] photos picked an hour apart. */
    private fun pick(count: Int) {
        moments.moments = mapOf("moment-new" to UiFixtures.momentDetail(id = "moment-new", pebble = null, sharing = MomentSharing.ONLY_ME))
        media.processed = ProcessedImage(original = byteArrayOf(1), thumb = byteArrayOf(2))
        repeat(count) { media.takenAt[uri(it)] = OffsetDateTime.parse("2026-12-19T00:00:00Z").plusHours(it.toLong()) }
        skipOnboarding()
        launch()
        signIn()
        openPath()
        compose.onNodeWithTag(JourneyTags.NEW_PEBBLE).performClick()
        onText(R.string.batch_several).performClick()
        answerPhotoPicker(List(count, ::uri))
    }

    private fun name() = compose.onNode(hasContentDescription(string(R.string.capture_field_name)) and hasSetTextAction())

    private fun failed() = compose.onNode(hasContentDescription("${string(R.string.photo_label)} ${string(R.string.batch_not_sent)}"))

    private fun onCount(
        @PluralsRes id: Int,
        count: Int,
    ) = compose.onNodeWithText(context.resources.getQuantityString(id, count, count))

    @Test
    fun `three photos are kept, two are named, and Done lands on the Path`() {
        pick(3)
        onCount(R.plurals.batch_title, 3).assertIsDisplayed()
        onText(R.string.batch_secret_for_now).assertIsDisplayed()
        onCount(R.plurals.batch_keep_all, 3).performClick()
        compose.waitForIdle()

        assertEquals(3, writes.saved.count { it.id == null })
        assertTrue(writes.audiences.isEmpty())
        name().performClick()
        name().performTextInput("Lac")
        name().performImeAction()
        compose.waitForIdle()
        // The same field, for the next photo, and still in hand.
        name().assertIsFocused()
        name().performTextInput("Ferry")
        name().performImeAction()
        onText(R.string.batch_finish_later).performClick()
        compose.waitForIdle()

        assertEquals(listOf("Lac", "Ferry"), writes.saved.filter { it.id != null }.map { it.name })
        compose.onNode(hasContentDescription(string(R.string.batch_open, "Ferry"))).assertIsDisplayed()
        assertEquals(1, achievements.fireCheckCount)
        onText(R.string.kept_done).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(JourneyTags.NEW_PEBBLE).assertIsDisplayed()
        onText(R.string.record_photo_title).assertDoesNotExist()
    }

    @Test
    fun `one that failed says so, and is tried again from the summary`() {
        snaps.failNext = postgrestException("not_allowed")
        pick(3)
        onCount(R.plurals.batch_keep_all, 3).performClick()
        onText(R.string.batch_finish_later).performClick()
        compose.waitForIdle()
        failed().assertIsDisplayed()
        compose.onNodeWithText("Retry").performScrollTo().performClick()
        compose.waitForIdle()
        failed().assertDoesNotExist()
        assertEquals(3, writes.saved.size)
        compose.onNode(hasContentDescription(string(R.string.batch_retry_done))).assertExists()
    }

    @Test
    fun `leaving while photos go is asked, and Stay stays`() {
        snaps.uploadGate = CompletableDeferred()
        pick(3)
        onCount(R.plurals.batch_keep_all, 3).performClick()
        pressBack()
        onText(R.string.batch_leave_title).assertIsDisplayed()
        onText(R.string.batch_stay).performClick()
        onText(R.string.batch_leave_title).assertDoesNotExist()
        pressBack()
        onText(R.string.kept_leave).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(JourneyTags.NEW_PEBBLE).assertIsDisplayed()
        // Those under way finish.
        compose.runOnIdle { snaps.uploadGate?.complete(Unit) }
        compose.waitForIdle()
        assertEquals(2, writes.saved.size)
    }

    /** Home is alive behind, and reads again each time some have landed. */
    @Test
    fun `left with one kept and others going, the unlock still shows once the last lands`() {
        val others = CompletableDeferred<Unit>()
        snaps.uploadGates += listOf(CompletableDeferred(Unit), others, others)
        pick(3)
        onCount(R.plurals.batch_keep_all, 3).performClick()
        compose.waitForIdle()
        assertEquals(1, writes.saved.size)
        compose.runOnIdle { achievements.news = listOf("first_moment") }
        pressBack()
        onText(R.string.kept_leave).performClick()
        compose.waitForIdle()
        assertTrue(achievements.celebrated.isEmpty())
        compose.runOnIdle { others.complete(Unit) }
        compose.waitForIdle()
        assertEquals(3, writes.saved.size)
        assertEquals(listOf("first_moment"), achievements.celebrated)
    }

    @Test
    fun `one photo is an ordinary moment`() {
        pick(1)
        onCount(R.plurals.batch_title, 1).assertDoesNotExist()
        // The beat its photo stays on the start page.
        idleMainLooperFor(1_000)
        onText(R.string.capture_moment_title).assertIsDisplayed()
    }

    @Test
    fun `back from the board is the start page again`() {
        pick(2)
        onCount(R.plurals.batch_title, 2).assertIsDisplayed()
        pressBack()
        onText(R.string.record_photo_title).assertIsDisplayed()
        assertTrue(writes.saved.isEmpty())
    }

    @Test
    fun `a moment of the summary opens its page`() {
        pick(2)
        onCount(R.plurals.batch_keep_all, 2).performClick()
        name().performClick()
        name().performTextInput("Lac")
        onText(R.string.batch_finish_later).performClick()
        compose.waitForIdle()
        compose.onNode(hasContentDescription(string(R.string.batch_open, "Lac"))).performClick()
        compose.waitForIdle()
        assertTrue("moment-new" in moments.loadedMomentIds)
        onText(R.string.batch_kept_detail).assertDoesNotExist()
        pressBack()
        compose.onNodeWithTag(JourneyTags.NEW_PEBBLE).assertIsDisplayed()
    }

    @Test
    fun `after a process death nothing resumes, and the Path is there`() {
        pick(3)
        onCount(R.plurals.batch_title, 3).assertIsDisplayed()
        restartAfterProcessDeath()
        signIn()
        compose.waitForIdle()
        onCount(R.plurals.batch_title, 3).assertDoesNotExist()
        compose.onNodeWithTag(JourneyTags.NEW_PEBBLE).assertIsDisplayed()
        // Once, before the kill.
        assertEquals(3, media.severalRead.size)
        assertTrue(writes.saved.isEmpty() && snaps.uploaded.isEmpty())
    }

    /** The batch just left is still sliding away when the next photos arrive. */
    @Test
    fun `a batch picked while the last one slides away is a new one`() {
        pick(2)
        compose.mainClock.autoAdvance = false
        sendBack()
        do {
            compose.mainClock.advanceTimeByFrame()
        } while (compose.onAllNodesWithText(string(R.string.batch_several)).fetchSemanticsNodes().isEmpty())
        compose.mainClock.advanceTimeBy(SLIDING_MS)
        onCount(R.plurals.batch_title, 2).assertExists()
        onText(R.string.batch_several).performClick()
        answerPhotoPicker(List(3, ::uri))
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        onCount(R.plurals.batch_title, 3).assertIsDisplayed()
        onCount(R.plurals.batch_keep_all, 3).performClick()
        compose.waitForIdle()
        assertEquals(3, writes.saved.size)
    }

    private companion object {
        /** Well inside the slide. */
        const val SLIDING_MS = 64L
    }
}
