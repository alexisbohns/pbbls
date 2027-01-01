package app.pbbls.android.features.path.capture

import android.app.Application
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import app.pbbls.android.R
import app.pbbls.android.testing.MainDispatcherRule
import app.pbbls.android.testing.recordEffects
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "Several", on the start page (F6). */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class CaptureSeveralTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val several = List(3) { Uri.parse("content://photos/$it") }

    @Test
    fun `several photos are handed over, and nothing goes on the page`() =
        runTest {
            val h = Harness()
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.onSeveralPicked(several)
            advanceUntilIdle()
            assertEquals(listOf<CaptureFlowEffect>(CaptureFlowEffect.Several(keepsPage = false)), effects.values)
            assertEquals(several, h.handOver.take())
            assertTrue(h.snapRepo.uploaded.isEmpty())
            assertEquals(CaptureStep.PHOTO, h.ui.flow.step)
            effects.stop()
        }

    @Test
    fun `one photo is an ordinary moment, and none is nothing`() =
        runTest {
            val h = Harness()
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.onSeveralPicked(emptyList())
            advanceUntilIdle()
            assertTrue(h.snapRepo.uploaded.isEmpty())
            h.viewModel.onSeveralPicked(several.take(1))
            advanceUntilIdle()
            assertEquals(1, h.snapRepo.uploaded.size)
            assertTrue(effects.values.none { it is CaptureFlowEffect.Several })
            assertTrue(h.handOver.take().isEmpty())
            effects.stop()
        }

    /** The batch closes the page under it when it is left: not one that holds a moment. */
    @Test
    fun `a page that holds something is kept`() =
        runTest {
            val h = Harness()
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.machine().setName("Walk")
            advanceUntilIdle()
            h.viewModel.onSeveralPicked(several)
            advanceUntilIdle()
            assertEquals(CaptureFlowEffect.Several(keepsPage = true), effects.values.last())
            effects.stop()
        }

    /** Asked at the tap and again with [several]: refused both times, with [line], and nothing leaves the page. */
    private fun TestScope.assertRefused(
        h: Harness,
        line: Int,
    ) {
        val effects = recordEffects(h.viewModel.effects)
        settle()
        assertNull(h.ui.startLineRes)
        assertFalse(h.viewModel.onSeveralRequested())
        settle()
        assertEquals(line, h.ui.startLineRes)
        val sent = h.snapRepo.uploaded.size
        for (picked in listOf(several, several.take(1))) {
            h.viewModel.onSeveralPicked(picked)
            settle()
            assertEquals(line, h.ui.startLineRes)
        }
        assertEquals(sent, h.snapRepo.uploaded.size)
        assertTrue(effects.values.none { it is CaptureFlowEffect.Several })
        assertTrue(h.handOver.take().isEmpty())
        effects.stop()
    }

    private fun assertAllowed(h: Harness) {
        assertNull(h.ui.startLineRes)
        assertTrue(h.viewModel.onSeveralRequested())
    }

    @Test
    fun `a photo being read comes first`() =
        runTest {
            val h = Harness()
            h.media.loadGate = CompletableDeferred()
            pickPhoto(h.viewModel)
            assertRefused(h, R.string.pebble_save_error_photo_uploading)
            h.viewModel.onRemovePhoto()
            settle()
            assertAllowed(h)
        }

    @Test
    fun `a photo being sent comes first, and the line goes once it is there`() =
        runTest {
            val h = Harness()
            h.snapRepo.uploadGate = CompletableDeferred()
            pickPhoto(h.viewModel)
            assertRefused(h, R.string.pebble_save_error_photo_uploading)
            h.snapRepo.uploadGate?.complete(Unit)
            settle()
            assertAllowed(h)
        }

    @Test
    fun `a photo that failed comes first`() =
        runTest {
            val h = Harness()
            h.snapRepo.failUploads = IllegalStateException("refused")
            pickPhoto(h.viewModel)
            advanceUntilIdle()
            h.viewModel.machine().goTo(CaptureStep.PHOTO)
            assertRefused(h, R.string.pebble_save_error_photo_failed)
        }

    @Test
    fun `a voice being sent comes first`() =
        runTest {
            val h = Harness()
            val gate = CompletableDeferred<Unit>()
            h.voices.repo.onUpload = { gate.await() }
            recordAndKeep(h)
            h.viewModel.machine().goTo(CaptureStep.PHOTO)
            assertRefused(h, R.string.voice_save_error_uploading)
            gate.complete(Unit)
            settle()
            assertAllowed(h)
        }

    @Test
    fun `a voice that failed comes first`() =
        runTest {
            val h = Harness()
            repeat(9) { h.voices.repo.uploadResults += IllegalStateException("refused") }
            recordAndKeep(h)
            advanceTimeBy(60_000)
            h.viewModel.machine().goTo(CaptureStep.PHOTO)
            assertRefused(h, R.string.voice_save_error_failed)
        }

    /** What was refused is said where it was asked: the moment page has its own line. */
    @Test
    fun `the line does not come back with another wait`() =
        runTest {
            val h = Harness()
            h.snapRepo.uploadGate = CompletableDeferred()
            pickPhoto(h.viewModel)
            h.viewModel.onSeveralRequested()
            h.viewModel.machine().goTo(CaptureStep.MOMENT)
            settle()
            h.viewModel.machine().goTo(CaptureStep.PHOTO)
            settle()
            assertNull(h.ui.startLineRes)
        }

    /** Asked as the page is drawn again: it opens on what it holds, once. */
    @Test
    fun `left for the pages behind, a batch gives the page back where its text shows`() =
        runTest {
            val h = Harness()
            h.viewModel.machine().setName("Walk")
            settle()
            h.viewModel.start()
            assertEquals(CaptureStep.PHOTO, h.ui.flow.step)
            h.handOver.left()
            h.viewModel.start()
            assertEquals(CaptureStep.MOMENT, h.ui.flow.step)
            h.viewModel.machine().goTo(CaptureStep.PHOTO)
            h.viewModel.start()
            assertEquals(CaptureStep.PHOTO, h.ui.flow.step)

            val empty = Harness()
            empty.handOver.left()
            empty.viewModel.start()
            assertEquals(CaptureStep.PHOTO, empty.ui.flow.step)
        }

    /** Whatever was over the page when the process died, a moment of the summary included. */
    @Test
    fun `a draft with only a name opens on the moment page after a process death over it`() =
        runTest {
            val handle = SavedStateHandle()
            val before = Harness(handle)
            before.viewModel.machine().setName("Walk")
            settle()
            before.viewModel.start()
            before.viewModel.onSeveralPicked(several)
            settle()

            val after = Harness(bundleOf(handle))
            after.viewModel.start()
            assertEquals("Walk", after.ui.flow.draft.name)
            assertEquals(CaptureStep.MOMENT, after.ui.flow.step)
            // Once: the start page can be gone back to.
            after.viewModel.machine().goTo(CaptureStep.PHOTO)
            after.viewModel.start()
            assertEquals(CaptureStep.PHOTO, after.ui.flow.step)
        }

    @Test
    fun `back from the board, a process death later finds the page where it was`() =
        runTest {
            val handle = SavedStateHandle()
            val before = Harness(handle)
            before.viewModel.machine().setName("Walk")
            before.viewModel.start()
            before.viewModel.onSeveralPicked(several)
            before.viewModel.start()
            settle()
            assertEquals(CaptureStep.PHOTO, before.ui.flow.step)

            val after = Harness(bundleOf(handle))
            after.viewModel.start()
            assertEquals(CaptureStep.PHOTO, after.ui.flow.step)
        }
}
