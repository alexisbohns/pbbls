package app.pbbls.android.features.path.complete

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.KarmaNotificationService
import app.pbbls.android.core.data.SignedUrlProviding
import app.pbbls.android.core.data.SnapAspectCache
import app.pbbls.android.core.data.SnapBoundsDecoder
import app.pbbls.android.core.data.SnapURLCache
import app.pbbls.android.core.data.SnapUrls
import app.pbbls.android.core.data.stones.StonePictureJob
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.features.path.PathFocusRequests
import app.pbbls.android.features.path.people.PeopleWrites
import app.pbbls.android.features.path.sentence.SentenceModel
import app.pbbls.android.features.path.sharing.AudienceKnowledge
import app.pbbls.android.testing.EmotionRows
import app.pbbls.android.testing.FakeAchievementsService
import app.pbbls.android.testing.FakeCompleteSnapshotStore
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeReferenceDataService
import app.pbbls.android.testing.FakeServices
import app.pbbls.android.testing.FakeStonePictures
import app.pbbls.android.testing.FakeSupabaseService
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.UnhurriedTime
import app.pbbls.android.testing.fakeEmotionPaletteService
import app.pbbls.android.testing.fakeSharing
import app.pbbls.android.testing.inMemorySettings
import app.pbbls.android.testing.testSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Complete flow's screen has its end screen's stone drawn before it shows: the very picture that stone then asks for. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK], qualifiers = "w390dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CompleteFlowStoneTest {
    @get:Rule
    val compose = createComposeRule()

    private val stones = FakeStonePictures()
    private val writes = FakeMomentWriteService()
    private val palettes = fakeEmotionPaletteService(EmotionRows("joy", "fear").engine).also { runBlocking { it.load() } }
    private val refs = FakeReferenceDataService(hasLoaded = true)

    private fun viewModel(): CompleteFlowViewModel {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val urls =
            object : SignedUrlProviding {
                override suspend fun signedUrls(storagePrefix: String) = SnapUrls(original = "", thumb = "")
            }
        return CompleteFlowViewModel(
            reads =
                FakeMomentReadService(
                    moments = mapOf("m-1" to UiFixtures.momentDetail(id = "m-1", name = "Swim", pebble = null)),
                    glyph = UiFixtures.pebbleGlyph(),
                ),
            writes = writes,
            refs = refs,
            snapshots = FakeCompleteSnapshotStore(),
            karma = KarmaNotificationService(scope),
            achievements = FakeAchievementsService(),
            supabase = FakeSupabaseService(session = testSession("user-1")),
            focusRequests = PathFocusRequests(),
            haptics = HapticsPreference(inMemorySettings()),
            snapAspect =
                SnapAspectCache(
                    urls = SnapURLCache(urls, scope, nowMillis = { 0L }),
                    scope = scope,
                    decoder = SnapBoundsDecoder { null },
                ),
            palettes = palettes,
            peopleWrites = PeopleWrites(),
            audiences = AudienceKnowledge(),
            time = UnhurriedTime(),
        )
    }

    private fun assertMadeAhead(isNight: Boolean) {
        val vm = viewModel()
        compose.setContent {
            PebblesTheme {
                PebblesTestHarness(graph = FakeServices(referenceData = refs), palettes = palettes, stones = stones) {
                    CompleteFlowScreen(
                        momentId = "m-1",
                        onDismiss = {},
                        onClosed = {},
                        onFinished = {},
                        onOpenSupport = {},
                        onAddWords = {},
                        viewModel = vm,
                        sharing = fakeSharing(),
                    )
                }
            }
        }
        compose.waitForIdle()
        // Each question and each list is on screen in turn, in the flow that holds the stone.
        listOf<SentenceModel.() -> Unit>(
            { pickDuration(3) },
            { pickPolarity(1) },
            {
                toggleEmotion("emotion-fear")
                toggleEmotion("emotion-joy")
            },
            { openList() },
            { validate() },
            { toggleDomain("d-1") },
            { openList() },
            { closeList() },
        ).forEach { step ->
            compose.runOnIdle { vm.machine().step() }
            compose.waitForIdle()
            assertEquals("no stone before the end", emptyList<StonePictureJob>(), stones.asked)
        }
        val save = CompletableDeferred<Unit>()
        compose.runOnIdle {
            assertEquals("the birth is readied as soon as the feeling is known", 1, stones.awaitedBirths.size)
            writes.gate = save
            vm.complete()
        }
        compose.runOnIdle {
            assertEquals("and again as the pebble is saved", 2, stones.awaitedBirths.size)
            save.complete(Unit)
        }
        compose.waitUntil(5_000) { vm.uiState.value.completed != null }
        compose.waitForIdle()

        val made: StonePictureJob = stones.warmed.first().first
        assertEquals("what the end screen asks for", stones.warmed.map { it.first }.toSet(), stones.asked.toSet())
        assertEquals("the hero and the landing, and their patience", listOf(300L, 300L), stones.warmed.map { it.second })
        assertEquals(setOf(made.inputs.displayed), stones.awaitedBirths.map { it.displayed }.toSet())
        assertEquals(setOf(listOf("fear", "joy")), stones.awaitedBirths.map { it.families }.toSet())
        assertEquals(isNight, made.night)
        assertEquals(listOf("fear", "joy"), made.inputs.families)
        assertEquals("pebble-new", made.inputs.pebbleId)
    }

    @Test
    fun `the end screen's stone is the one made ahead, by day`() = assertMadeAhead(isNight = false)

    @Test
    @Config(qualifiers = "+night")
    fun `the end screen's stone is the one made ahead, by night`() = assertMadeAhead(isNight = true)
}
