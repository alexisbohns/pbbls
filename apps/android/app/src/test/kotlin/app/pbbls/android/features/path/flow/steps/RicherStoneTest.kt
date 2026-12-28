package app.pbbls.android.features.path.flow.steps

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.Valence
import app.pbbls.android.testing.FakeStonePictures
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The success step's stone: the pebble's own, 240 dp on its longest side whatever its size. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h800dp-xhdpi", sdk = [PIXEL_TEST_SDK])
class RicherStoneTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `every size is asked for at 240 dp`() {
        val stones = FakeStonePictures()
        var valence by mutableStateOf(Valence.LOWLIGHT_SMALL)
        compose.setContent {
            PebblesTestHarness(stones = stones) {
                PebblesTheme {
                    RecordRicherStep(
                        pebbleId = "pebble-1",
                        name = "Swim",
                        nameLoaded = true,
                        happenedAt = null,
                        glyph = UiFixtures.pebbleGlyph(),
                        karmaDelta = 3,
                        valence = valence,
                        families = listOf("joy"),
                        collections = emptyList(),
                        collectionId = null,
                        sharing = null,
                        hasWords = true,
                        isEditing = false,
                        editError = null,
                        quiet = false,
                        onEditCollection = {},
                        onWhoCanSee = {},
                        onAddWords = {},
                        onDone = {},
                        onOpenSupport = {},
                    )
                }
            }
        }
        for (size in listOf(Valence.LOWLIGHT_SMALL, Valence.NEUTRAL_MEDIUM, Valence.HIGHLIGHT_LARGE)) {
            valence = size
            compose.waitForIdle()
            val asked = stones.asked.last().inputs
            assertEquals(size.intensity to 240, asked.intensity to asked.displayed)
            assertEquals("pebble-1" to listOf("joy"), asked.pebbleId to asked.families)
        }
    }
}
