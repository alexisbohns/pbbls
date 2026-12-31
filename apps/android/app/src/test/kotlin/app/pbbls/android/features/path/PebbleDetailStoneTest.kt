package app.pbbls.android.features.path

import android.app.Application
import android.content.res.Configuration
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.core.data.EmotionPaletteService
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.SignedUrlProviding
import app.pbbls.android.core.data.SnapAspectCache
import app.pbbls.android.core.data.SnapBoundsDecoder
import app.pbbls.android.core.data.SnapURLCache
import app.pbbls.android.core.data.SnapUrls
import app.pbbls.android.core.data.stones.StonePicture
import app.pbbls.android.core.data.stones.StonePictureJob
import app.pbbls.android.core.data.voice.VoiceFileStore
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.EmotionRef
import app.pbbls.android.core.model.Valence
import app.pbbls.android.features.path.card.block.PEBBLE_BLOCK_TAG
import app.pbbls.android.features.path.card.block.PebbleBlock
import app.pbbls.android.features.path.card.block.blockStoneJob
import app.pbbls.android.features.path.card.block.logic.PebbleBlockContent
import app.pbbls.android.features.path.card.block.logic.PebbleBlockLayout
import app.pbbls.android.testing.EmotionRows
import app.pbbls.android.testing.FakeCompleteSnapshotStore
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeReferenceDataService
import app.pbbls.android.testing.FakeStonePictures
import app.pbbls.android.testing.FakeSupabaseService
import app.pbbls.android.testing.FakeVoiceMachineFactory
import app.pbbls.android.testing.FakeVoiceRepository
import app.pbbls.android.testing.GravityByHand
import app.pbbls.android.testing.LooperTimeSource
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.fakeEmotionPaletteService
import app.pbbls.android.testing.fakeSharing
import app.pbbls.android.testing.fakeShowing
import app.pbbls.android.testing.fakeWhoWasThere
import app.pbbls.android.testing.inMemorySettings
import app.pbbls.android.testing.testSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/** An opened page has its block's stone drawn before it shows, the very picture the block then asks for, and never waits long for it. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK], qualifiers = "w390dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PebbleDetailStoneTest {
    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val stones = FakeStonePictures()

    /** Two emotions; `classic` draws no stone on its object. */
    private val pebble =
        UiFixtures.momentPebble().copy(
            emotion = EmotionRef(id = "emotion-joy", slug = "joy", name = "Joy"),
            secondaryEmotion = EmotionRef(id = "emotion-fear", slug = "fear", name = "Fear"),
            skin = "classic",
        )
    private val detail = UiFixtures.momentDetail(pebble = pebble)
    private val moments = FakeMomentReadService(moments = mapOf(detail.id to detail)).apply { momentGate = CompletableDeferred() }

    private fun viewModel(): PebbleDetailViewModel {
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

    private fun emotions(): EmotionPaletteService =
        fakeEmotionPaletteService(EmotionRows("joy", "fear").engine).also { runBlocking { it.load() } }

    /** Opens the page, its moment held until [land]. */
    private fun open(
        vm: PebbleDetailViewModel,
        palettes: EmotionPaletteService,
    ) {
        compose.setContent {
            PebblesTheme {
                PebblesTestHarness(palettes = palettes, stones = stones) {
                    PebbleDetailScreen(
                        momentId = detail.id,
                        viewModel = vm,
                        sharing = fakeSharing(),
                        people = fakeWhoWasThere(),
                        showing = fakeShowing(),
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private fun land() {
        compose.runOnIdle { moments.momentGate?.complete(Unit) }
        compose.waitForIdle()
    }

    @Test
    fun `the block's stone is warmed before the page shows, and is the one the block asks for`() {
        val vm = viewModel()
        var atPublication: List<StonePictureJob>? = null
        CoroutineScope(Dispatchers.Unconfined).launch {
            vm.uiState.first { it is PebbleDetailUiState.Content }
            atPublication = stones.warmed.map { it.first }
        }
        open(vm, emotions())
        land()

        compose.onNode(hasTestTag(PEBBLE_BLOCK_TAG)).assertExists()
        assertEquals("the only stone of the page", stones.asked, atPublication)
        assertEquals(listOf(listOf("joy", "fear")), stones.asked.map { it.inputs.families })
        assertEquals("its patience", listOf(300L), stones.warmed.map { it.second })
    }

    @Test
    fun `the block's stone alone follows the phone, the tag's own stays a picture`() {
        val tagged = detail.copy(pebble = pebble.copy(skin = "tag"))
        moments.moments = mapOf(detail.id to tagged)
        stones.picture = StonePicture.Ready(ImageBitmap(300, 300), exact = true)
        val gravity = GravityByHand(ApplicationProvider.getApplicationContext())
        open(viewModel(), emotions())
        land()
        val block = stones.warmed.single().first
        assertTrue("the tag has its own stone", stones.asked.any { it != block })

        compose.onNode(hasTestTag(PEBBLE_BLOCK_TAG)).performScrollTo()
        assertEquals(1, gravity.listeners)
        gravity.raise(rightDegrees = 0.0)
        gravity.raise(rightDegrees = 20.0)
        compose.waitForIdle()
        assertEquals(setOf(block), stones.lit.toSet())
    }

    @Test
    fun `while the emotions are not loaded nothing is warmed nor asked for, and the page shows`() {
        val vm = viewModel()
        open(vm, fakeEmotionPaletteService())
        land()

        compose.onNode(hasTestTag(PEBBLE_BLOCK_TAG)).assertExists()
        assertEquals(emptyList<Any>(), stones.warmed)
        assertEquals(emptyList<Any>(), stones.asked)
    }

    @Test
    fun `a stone that takes its time holds the page for 300 ms, no more`() {
        stones.warmGate = CompletableDeferred()
        val vm = viewModel()
        open(vm, emotions())
        val looper = shadowOf(Looper.getMainLooper())

        moments.momentGate?.complete(Unit)
        looper.idleFor(Duration.ofMillis(250))
        assertEquals(PebbleDetailUiState.Loading, vm.uiState.value)
        looper.idleFor(Duration.ofMillis(60))
        assertTrue("${vm.uiState.value}", vm.uiState.value is PebbleDetailUiState.Content)
    }

    @Test
    fun `at every width, density and size, by day and by night, the picture made ahead is the one asked for`() {
        var page by mutableStateOf(1080)
        var density by mutableStateOf(1f)
        var night by mutableStateOf(false)
        var valence by mutableStateOf(Valence.HIGHLIGHT_MEDIUM)
        compose.setContent {
            val configuration =
                Configuration(LocalConfiguration.current).apply {
                    uiMode = if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
                }
            CompositionLocalProvider(LocalConfiguration provides configuration, LocalDensity provides Density(density, fontScale = 2f)) {
                PebblesTheme {
                    PebblesTestHarness(stones = stones) {
                        val shown = pebble.copy(intensity = valence.intensity, positiveness = valence.positiveness)
                        val width = with(LocalDensity.current) { page.toDp() }
                        Box(Modifier.requiredWidth(width)) {
                            PebbleBlock(
                                PebbleBlockContent.of(shown),
                                shown,
                                null,
                                FAMILIES,
                                emptyList(),
                                PebbleBlockLayout.boxWidth(width),
                            )
                        }
                    }
                }
            }
        }
        val seen = mutableSetOf<StonePictureJob>()
        for (pageDp in listOf(320f, 360f, 392.7f, 411.4f, 600f)) {
            for (scale in listOf(1f, 1.5f, 2.625f, 3.5f)) {
                for (dark in listOf(false, true)) {
                    for (feeling in listOf(Valence.LOWLIGHT_SMALL, Valence.HIGHLIGHT_MEDIUM, Valence.NEUTRAL_LARGE)) {
                        page = (pageDp * scale).toInt()
                        density = scale
                        night = dark
                        valence = feeling
                        compose.waitForIdle()
                        val shown = pebble.copy(intensity = feeling.intensity, positiveness = feeling.positiveness)
                        val ahead = blockStoneJob(shown, FAMILIES, dark, page, Density(scale))
                        assertEquals("$pageDp dp at $scale, night $dark, $feeling", stones.asked.last(), ahead)
                        seen += stones.asked.last()
                    }
                }
            }
        }
        assertEquals("each asked for its own", 5 * 4 * 2 * 3, seen.size)
    }

    @Test
    fun `there is no picture to make ahead without a width, a room or the families`() {
        val density = Density(2f)
        assertNull(blockStoneJob(pebble, FAMILIES, false, pageWidthPx = 0, density))
        assertNull(blockStoneJob(pebble, FAMILIES, false, pageWidthPx = 60, density))
        assertNull(blockStoneJob(pebble, null, false, pageWidthPx = 780, density))
    }

    private companion object {
        val FAMILIES = listOf("joy", "fear")
    }
}
