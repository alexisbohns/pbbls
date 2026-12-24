package app.pbbls.android.features.path

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.SignedUrlProviding
import app.pbbls.android.core.data.SnapAspectCache
import app.pbbls.android.core.data.SnapBoundsDecoder
import app.pbbls.android.core.data.SnapURLCache
import app.pbbls.android.core.data.SnapUrls
import app.pbbls.android.core.data.voice.VoiceFileStore
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.ui.render.stone.StoneBitmapCache
import app.pbbls.android.features.path.card.block.PEBBLE_BLOCK_TAG
import app.pbbls.android.features.path.card.block.PebbleBlock
import app.pbbls.android.features.path.card.block.logic.PebbleBlockContent
import app.pbbls.android.features.path.card.block.logic.PebbleBlockLayout
import app.pbbls.android.testing.FakeCompleteSnapshotStore
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeReferenceDataService
import app.pbbls.android.testing.FakeSupabaseService
import app.pbbls.android.testing.FakeVoiceMachineFactory
import app.pbbls.android.testing.FakeVoiceRepository
import app.pbbls.android.testing.LooperTimeSource
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.fakeSharing
import app.pbbls.android.testing.inMemorySettings
import app.pbbls.android.testing.testSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A page opened with no stone of its pebble painted yet (a link, a list) paints the block's before it shows, at the size
 * and palette the block then asks for: the block never starts on the flat placeholder.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK], qualifiers = "w390dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PebbleDetailStoneTest {
    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    @Before
    fun noStonesYet() = StoneBitmapCache.clear()

    private fun viewModel(moments: FakeMomentReadService): PebbleDetailViewModel {
        val main = Dispatchers.Main.immediate
        val scope = CoroutineScope(SupervisorJob())
        val urls =
            object : SignedUrlProviding {
                override suspend fun signedUrls(storagePrefix: String) = SnapUrls(original = "", thumb = "")
            }
        return PebbleDetailViewModel(
            moments,
            FakeMomentWriteService(),
            FakeCompleteSnapshotStore(),
            FakeSupabaseService(session = testSession("user-1")),
            SnapAspectCache(SnapURLCache(urls, scope, nowMillis = { 0L }), scope, SnapBoundsDecoder { null }),
            FakeVoiceMachineFactory(
                VoiceFileStore(folder.root, main, System::currentTimeMillis),
                FakeVoiceRepository(),
                main,
                LooperTimeSource,
            ),
            HapticsPreference(inMemorySettings()),
            PathChanges(),
            PathSeeds(),
            FakeReferenceDataService(),
            Dispatchers.Unconfined,
        )
    }

    @Test
    fun `the block's stone is painted before the page shows, as the block asks it`() {
        // `classic` draws no lit stone on its object.
        val detail = UiFixtures.momentDetail(pebble = UiFixtures.momentPebble().copy(skin = "classic"))
        val moments = FakeMomentReadService(moments = mapOf(detail.id to detail))
        moments.momentGate = CompletableDeferred()
        val vm = viewModel(moments)
        var atPublication: Set<String>? = null
        CoroutineScope(Dispatchers.Unconfined).launch {
            vm.uiState.first { it is PebbleDetailUiState.Content }
            atPublication = StoneBitmapCache.cachedKeys()
        }
        var alone by mutableStateOf(false)
        compose.setContent {
            // In inspection mode a stone the cache does not hold is painted as it composes.
            CompositionLocalProvider(LocalInspectionMode provides true) {
                PebblesTheme {
                    PebblesTestHarness {
                        if (alone) {
                            val pebble = detail.pebble
                            val width = PebbleBlockLayout.boxWidth(SCREEN_WIDTH)
                            PebbleBlock(PebbleBlockContent.of(pebble), pebble, null, emptyList(), width)
                        } else {
                            PebbleDetailScreen(momentId = detail.id, viewModel = vm, sharing = fakeSharing())
                        }
                    }
                }
            }
        }
        compose.waitForIdle()

        compose.runOnIdle { moments.momentGate?.complete(Unit) }
        compose.waitForIdle()

        compose.onNode(hasTestTag(PEBBLE_BLOCK_TAG)).assertExists()
        assertEquals("painted when the page was published", 1, atPublication?.size)

        // The block on its own, from an empty cache: what it paints is what it asks for. (The page may draw other stones.)
        compose.runOnIdle {
            StoneBitmapCache.clear()
            alone = true
        }
        compose.waitForIdle()

        assertEquals("the block asks for another", atPublication, StoneBitmapCache.cachedKeys())
    }
}

/** The test screen's width (`w390dp`). */
private val SCREEN_WIDTH = 390.dp
