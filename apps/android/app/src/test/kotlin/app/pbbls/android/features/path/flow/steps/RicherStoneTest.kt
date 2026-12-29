package app.pbbls.android.features.path.flow.steps

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.core.data.stones.StonePicture
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.Valence
import app.pbbls.android.testing.FakeStonePictures
import app.pbbls.android.testing.GravityByHand
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The success step's stone: the pebble's own, 240 dp on its longest side whatever its size. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h800dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RicherStoneTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `every size is asked for at 240 dp`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val gravity = GravityByHand(app)
        val stones = FakeStonePictures().apply { picture = StonePicture.Ready(ImageBitmap(720, 720), exact = true) }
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
                        hasVoice = false,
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
            gravity.raise(rightDegrees = 0.0)
            gravity.raise(rightDegrees = 20.0)
            compose.waitForIdle()
            val asked = stones.asked.last().inputs
            assertEquals(size.intensity to 240, asked.intensity to asked.displayed)
            assertEquals("pebble-1" to listOf("joy"), asked.pebbleId to asked.families)
            val ahead = richerStoneJob("pebble-1", UiFixtures.pebbleGlyph(), size, listOf("joy"), night = false, Density(2f))
            assertEquals("the one made ahead", stones.asked.last(), ahead)
            assertEquals("its light may follow the phone", listOf(stones.asked.last()), stones.lit.takeLast(1))
        }
    }
}
