package app.pbbls.android.features.path

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.KarmaNotificationService
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.EmotionRef
import app.pbbls.android.core.model.Valence
import app.pbbls.android.testing.EmotionRows
import app.pbbls.android.testing.FakeAchievementsService
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeStonePictures
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.fakeEmotionPaletteService
import app.pbbls.android.testing.inMemorySettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The stone above Edit pebble: the one `complete_pebble` would leave, were the draft saved now. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h800dp-xhdpi", sdk = [PIXEL_TEST_SDK])
class EditPebbleStoneTest {
    @get:Rule
    val compose = createComposeRule()

    private val stones = FakeStonePictures()

    @Test
    fun `it follows the draft, and keeps the second emotion until the main one is the same`() {
        val fear = EmotionRef(id = "emotion-fear", slug = "fear", name = "Fear")
        val detail = UiFixtures.momentDetail(pebble = UiFixtures.momentPebble().copy(secondaryEmotion = fear))
        val viewModel =
            EditPebbleViewModel(
                moments = FakeMomentReadService(moments = mapOf(detail.id to detail)),
                writes = FakeMomentWriteService(),
                karma = KarmaNotificationService(CoroutineScope(SupervisorJob())),
                achievements = FakeAchievementsService(),
                haptics = HapticsPreference(inMemorySettings()),
            )
        val palettes = fakeEmotionPaletteService(EmotionRows("joy", "fear", "peace").engine).also { runBlocking { it.load() } }
        compose.setContent {
            PebblesTestHarness(palettes = palettes, stones = stones) {
                PebblesTheme { EditPebbleScreen(momentId = detail.id, onDismiss = {}, onSaved = {}, viewModel = viewModel) }
            }
        }
        compose.waitForIdle()

        fun asked() = stones.asked.last().inputs

        fun edit(change: (EditPebbleUiState.Content) -> EditPebbleUiState.Content) {
            compose.runOnIdle { viewModel.onDraftChange(change(viewModel.uiState.value as EditPebbleUiState.Content).draft) }
            compose.waitForIdle()
        }
        assertEquals("pebble-1" to listOf("joy", "fear"), asked().pebbleId to asked().families)

        edit { it.copy(draft = it.draft.copy(emotionId = "emotion-peace")) }
        assertEquals(listOf("peace", "fear"), asked().families)

        edit { it.copy(draft = it.draft.copy(emotionId = "emotion-fear")) }
        assertEquals(listOf("fear"), asked().families)

        edit { it.copy(draft = it.draft.copy(valence = Valence.LOWLIGHT_LARGE)) }
        assertEquals(Triple(-1, 3, 260), Triple(asked().positiveness, asked().intensity, asked().displayed))
    }
}
