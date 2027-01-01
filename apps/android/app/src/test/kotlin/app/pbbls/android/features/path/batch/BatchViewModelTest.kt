package app.pbbls.android.features.path.batch

import android.app.Application
import android.net.Uri
import androidx.lifecycle.ViewModelStore
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.LandedMoments
import app.pbbls.android.core.data.ProcessedImage
import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.features.path.PathChange
import app.pbbls.android.features.path.PathChanges
import app.pbbls.android.features.path.PathFocusRequests
import app.pbbls.android.testing.FakeAchievementsService
import app.pbbls.android.testing.FakeComposerMedia
import app.pbbls.android.testing.FakeMomentServer
import app.pbbls.android.testing.FakeSnapWriteRepository
import app.pbbls.android.testing.FakeSupabaseService
import app.pbbls.android.testing.MainDispatcherRule
import app.pbbls.android.testing.inMemorySettings
import app.pbbls.android.testing.postgrestException
import app.pbbls.android.testing.recordEffects
import app.pbbls.android.testing.testSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.OffsetDateTime

/** What the ViewModel adds to [BatchModel]: the hand-over, what goes back, and the pages behind. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class BatchViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class Phone(
        test: TestScope,
    ) {
        val handOver = BatchHandOver()
        val server = FakeMomentServer()
        val snapRepo = FakeSnapWriteRepository().apply { momentOf = server::momentIdOfSnap }
        val media = FakeComposerMedia().apply { processed = ProcessedImage(byteArrayOf(1), byteArrayOf(2)) }
        val supabase = FakeSupabaseService(session = testSession("user-1"))
        val achievements = FakeAchievementsService()
        val focusRequests = PathFocusRequests()
        val pathChanges = PathChanges()
        val landed = LandedMoments()
        val application = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(test.testScheduler))
        private val time = test.testScheduler.timeSource

        fun open(count: Int): BatchViewModel {
            handOver.give(List(count, ::uri))
            repeat(count) { media.takenAt[uri(it)] = OffsetDateTime.parse("2026-12-19T0$it:00:00Z") }
            return made()
        }

        fun made() =
            BatchViewModel(
                handOver = handOver,
                supabase = supabase,
                media = media,
                snapRepo = snapRepo,
                writes = server,
                reads = server,
                achievements = achievements,
                focusRequests = focusRequests,
                pathChanges = pathChanges,
                landed = landed,
                haptics = HapticsPreference(inMemorySettings()),
                time = time,
                scope = application,
            )
    }

    private val BatchViewModel.ui get() = uiState.value

    private fun clear(viewModel: BatchViewModel) =
        ViewModelStore().run {
            put("batch", viewModel)
            clear()
        }

    @Test
    fun `the photos handed over are read at once, and taken only once`() =
        runTest {
            val phone = Phone(this)
            val viewModel = phone.open(3)
            runCurrent()
            assertEquals(3, viewModel.ui.items.size)
            assertTrue(viewModel.ui.isRead)
            assertEquals(BatchPhase.BOARD, viewModel.ui.phase)
            assertTrue(phone.server.saves.isEmpty())
            assertTrue(
                phone
                    .made()
                    .ui.items
                    .isEmpty(),
            )
        }

    @Test
    fun `with nothing handed over, the page closes and nothing starts`() =
        runTest {
            val phone = Phone(this)
            val viewModel = phone.made()
            val effects = recordEffects(viewModel.effects)
            runCurrent()
            assertEquals(listOf<BatchEffect>(BatchEffect.Lost), effects.values)
            viewModel.actions.onKeepAll()
            viewModel.onAppStopped()
            runCurrent()
            assertTrue(phone.server.saves.isEmpty())
            effects.stop()
        }

    @Test
    fun `back from the board goes to the start page, with nothing kept`() =
        runTest {
            val phone = Phone(this)
            val viewModel = phone.open(2)
            val effects = recordEffects(viewModel.effects)
            runCurrent()
            viewModel.onBack()
            viewModel.onBack()
            runCurrent()
            assertEquals(BatchEffect.Back, effects.values.first())
            assertTrue(phone.server.saves.isEmpty())
            assertNull(phone.focusRequests.consume())
            effects.stop()
        }

    @Test
    fun `back while photos go asks, back while naming sums up, and back from there leaves for the latest moment`() =
        runTest {
            val phone = Phone(this)
            phone.snapRepo.uploadGate = CompletableDeferred()
            val viewModel = phone.open(3)
            val effects = recordEffects(viewModel.effects)
            runCurrent()
            viewModel.actions.onKeepAll()
            runCurrent()
            viewModel.onBack()
            assertEquals(BatchQuestion.PHOTOS, viewModel.ui.question)
            viewModel.actions.onStay(BatchQuestion.PHOTOS)
            phone.snapRepo.uploadGate?.complete(Unit)
            runCurrent()
            assertEquals(BatchPhase.NAMING, viewModel.ui.phase)
            viewModel.onBack()
            assertEquals(BatchPhase.SUMMARY, viewModel.ui.phase)
            viewModel.onBack()
            runCurrent()

            val latest =
                viewModel.ui.items
                    .last()
                    .momentId!!
            assertEquals(BatchEffect.Leave(BatchExit.Path(latest)), effects.values.last { it !is BatchEffect.Haptic })
            assertEquals(latest.lowercase(), phone.focusRequests.consume())
            effects.stop()
        }

    @Test
    fun `the pages behind hear of the moments once the batch is left, and the achievements are asked for once`() =
        runTest {
            val phone = Phone(this)
            val heard = recordEffects(phone.pathChanges.changes)
            val viewModel = phone.open(2)
            runCurrent()
            viewModel.actions.onKeepAll()
            runCurrent()
            assertTrue(heard.values.isEmpty())
            viewModel.actions.onFinishLater()
            val second =
                viewModel.ui.items
                    .first()
                    .momentId!!
            viewModel.actions.onLeave(second)
            runCurrent()
            assertEquals(listOf<PathChange>(PathChange.Kept(second)), heard.values)
            assertEquals(second.lowercase(), phone.focusRequests.consume())
            clear(viewModel)
            runCurrent()
            assertEquals(1, heard.values.size)
            assertEquals(1, phone.achievements.fireCheckCount)
            heard.stop()
        }

    /** The photos under way outlive the page, whatever took it. */
    @Test
    fun `cleared while photos go, those under way land and no other starts`() =
        runTest {
            val phone = Phone(this)
            val heard = recordEffects(phone.pathChanges.changes)
            val atHome = recordEffects(phone.landed.flow)
            phone.snapRepo.uploadGate = CompletableDeferred()
            val viewModel = phone.open(5)
            runCurrent()
            viewModel.actions.onKeepAll()
            runCurrent()
            clear(viewModel)
            phone.snapRepo.uploadGate?.complete(Unit)
            runCurrent()
            assertEquals(2, phone.server.saves.size)
            assertEquals(1, heard.values.size)
            assertEquals(1, atHome.values.size)
            atHome.stop()
            // Nobody asked for that week.
            assertNull(phone.focusRequests.consume())
            assertEquals(1, phone.achievements.fireCheckCount)
            heard.stop()
        }

    @Test
    fun `the app leaving the screen saves the text on it`() =
        runTest {
            val phone = Phone(this)
            val viewModel = phone.open(2)
            runCurrent()
            viewModel.actions.onKeepAll()
            runCurrent()
            val first =
                viewModel.ui.naming!!
                    .id
            viewModel.actions.onName(first, "Lac")
            viewModel.onAppStopped()
            runCurrent()
            assertEquals(
                "Lac",
                phone.server.saves
                    .last()
                    .name,
            )
            assertEquals(first, viewModel.ui.naming?.id)
        }

    @Test
    fun `one that fails is only itself, and says so in the hand`() =
        runTest {
            val phone = Phone(this)
            phone.snapRepo.failNext = postgrestException("not_allowed")
            val viewModel = phone.open(6)
            val effects = recordEffects(viewModel.effects)
            runCurrent()
            viewModel.actions.onKeepAll()
            runCurrent()
            assertEquals(1, viewModel.ui.failed)
            assertEquals(5, viewModel.ui.kept)
            assertEquals(
                TapHaptic.WARNING,
                effects.values
                    .filterIsInstance<BatchEffect.Haptic>()
                    .last()
                    .flavor,
            )
            effects.stop()
        }

    private companion object {
        fun uri(place: Int): Uri = Uri.parse("content://photos/$place")
    }
}
