package app.pbbls.android.features.path.flow.steps

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.Valence
import app.pbbls.android.testing.FakeStonePictures
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.passTheCeremony
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What "Add a few words" promises at the end of the flow (#1944). */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h800dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RicherWordsKarmaTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `words promise karma only when they earn it aloud`() {
        var hasVoice by mutableStateOf(false)
        var quiet by mutableStateOf(false)
        compose.setContent {
            PebblesTestHarness(stones = FakeStonePictures()) {
                PebblesTheme {
                    RecordRicherStep(
                        pebbleId = "pebble-1",
                        name = "Swim",
                        nameLoaded = true,
                        happenedAt = null,
                        glyph = UiFixtures.pebbleGlyph(),
                        karmaDelta = null,
                        valence = Valence.LOWLIGHT_LARGE,
                        families = listOf("joy"),
                        collections = emptyList(),
                        collectionId = null,
                        sharing = null,
                        hasWords = false,
                        hasVoice = hasVoice,
                        isEditing = false,
                        editError = null,
                        quiet = quiet,
                        hapticsOn = { false },
                        onEditCollection = {},
                        onWhoCanSee = {},
                        onAddWords = {},
                        onDone = {},
                        onOpenSupport = {},
                    )
                }
            }
        }

        compose.passTheCeremony("Continue")

        fun promises(count: Int) {
            compose.waitForIdle()
            compose.onAllNodesWithText("Add a few words", useUnmergedTree = true).assertCountEquals(1)
            compose.onAllNodesWithText("+1 karma", useUnmergedTree = true).assertCountEquals(count)
        }
        promises(1)
        hasVoice = true
        promises(0)
        hasVoice = false
        quiet = true
        promises(0)
    }
}
