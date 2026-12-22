package app.pbbls.android.features.path.objects.cassette

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import app.pbbls.android.ObjectFixtures
import app.pbbls.android.core.data.LocalSnapURLCache
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.features.path.objects.OBJECT_HOST_TAG
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The cassette at night: every material is dimmed, the band (printed in the pebble's colour) and the inks are not. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-rUS-w390dp-h1200dp-night-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CassetteObjectNightUiTest {
    @get:Rule
    val compose = createComposeRule()

    private fun render(): PixelMap {
        val snapshot = ObjectFixtures.voice(7, "Call", souls = 3, positiveness = 1, emotion = "joyful")
        compose.setContent {
            PebblesTestHarness {
                CompositionLocalProvider(LocalSnapURLCache provides null) {
                    PebblesTheme {
                        Box(Modifier.testTag(OBJECT_HOST_TAG)) {
                            CassetteObject.Draw(snapshot, 300.dp, ObjectFixtures.context(snapshot), Modifier)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        return compose.onNodeWithTag(OBJECT_HOST_TAG).captureToImage().toPixelMap()
    }

    @Test
    fun `the shell's plastic is dimmed at night, the band is not`() {
        val map = render()
        val unit = map.width / 100f
        // The shell's cream between its edge and the label, near the top: by day red is about 0.98, dimmed by 0xDB/0xFF at night.
        val shell = map[(2f * unit).toInt(), (20f * unit).toInt()]
        assertTrue("the shell is dimmed (${shell.red})", shell.red < 0.9f && shell.red > 0.6f)
        // The band is the day's pebble colour: joy's shaded #714006 at 94 % over the paper, never dimmed.
        val band = map[(90f * unit).toInt(), (45f * unit).toInt()]
        assertTrue(
            "the band keeps the pebble's colour (${band.red}, ${band.green}, ${band.blue})",
            band.red in 0.38f..0.52f && band.blue < 0.25f,
        )
    }
}
