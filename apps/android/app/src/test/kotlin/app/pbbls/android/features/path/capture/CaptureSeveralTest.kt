package app.pbbls.android.features.path.capture

import android.app.Application
import android.net.Uri
import app.pbbls.android.R
import app.pbbls.android.testing.MainDispatcherRule
import app.pbbls.android.testing.recordEffects
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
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

    @Test
    fun `a photo on its way comes first`() =
        runTest {
            val h = Harness()
            val effects = recordEffects(h.viewModel.effects)
            h.snapRepo.uploadGate = CompletableDeferred()
            pickPhoto(h.viewModel)
            runCurrent()
            h.viewModel.onSeveralPicked(several)
            runCurrent()
            assertEquals(R.string.pebble_save_error_photo_uploading, h.ui.photoErrorRes)
            assertTrue(effects.values.none { it is CaptureFlowEffect.Several })
            assertTrue(h.handOver.take().isEmpty())
            effects.stop()
        }
}
