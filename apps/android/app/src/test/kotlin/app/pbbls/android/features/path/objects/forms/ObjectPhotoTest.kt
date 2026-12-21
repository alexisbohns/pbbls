package app.pbbls.android.features.path.objects.forms

import android.app.Application
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.data.LocalSnapURLCache
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.objects.ObjectMaterials
import app.pbbls.android.features.path.objects.ObjectPhotoOverride
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h800dp-mdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ObjectPhotoTest {
    @get:Rule
    val compose = createComposeRule()

    private var bed = Color.Unspecified

    @Before
    fun forgetLogs() = ObjectPhotoSource.forgetLogged()

    private fun solid(colour: Color): ImageBitmap {
        val bitmap = ImageBitmap(10, 10)
        Canvas(bitmap).drawRect(0f, 0f, 10f, 10f, Paint().apply { color = colour })
        return bitmap
    }

    private fun draw(
        look: ObjectPhotoLook,
        photos: ObjectPhotoOverride?,
        recompositions: Int = 0,
        path: String = "owner/moment/photo",
    ) {
        var bump by mutableIntStateOf(0)
        compose.setContent {
            PebblesTestHarness {
                CompositionLocalProvider(LocalSnapURLCache provides null) {
                    PebblesTheme {
                        bed = MaterialTheme.colorScheme.surfaceContainerHighest
                        Box(Modifier.size(40.dp).testTag("photo")) {
                            bump.let { ObjectPhoto(path, 1f, look, photos, Modifier.fillMaxWidth()) }
                        }
                    }
                }
            }
        }
        repeat(recompositions) {
            bump++
            compose.waitForIdle()
        }
        compose.waitForIdle()
    }

    private fun centre() =
        compose
            .onNodeWithTag("photo")
            .captureToImage()
            .toPixelMap()
            .let { it[it.width / 2, it.height / 2] }

    @Test
    fun `an override's bitmap is drawn, cropped to the box`() {
        draw(ObjectPhotoLook.COLOUR, ObjectPhotoOverride { solid(Color(red = 1f, green = 0f, blue = 0f)) })
        val pixel = centre()
        assertEquals(1f, pixel.red, 0.02f)
        assertEquals(0f, pixel.green, 0.02f)
    }

    @Test
    fun `a silver print is grey with a warm tone, not the colour`() {
        draw(ObjectPhotoLook.SILVER, ObjectPhotoOverride { solid(Color(red = 1f, green = 0f, blue = 0f)) })
        val pixel = centre()
        // Red has no green or blue left to speak of: the channels sit close, and the tone makes red lead.
        assertTrue("silver is not saturated red: $pixel", pixel.green > 0.1f)
        assertTrue("warm: red at least blue", pixel.red >= pixel.blue)
    }

    @Test
    fun `no override and no signing cache draws the bed`() {
        draw(ObjectPhotoLook.COLOUR, photos = null)
        val pixel = centre()
        assertEquals(bed.red, pixel.red, 0.02f)
        assertEquals(bed.green, pixel.green, 0.02f)
        assertEquals(bed.blue, pixel.blue, 0.02f)
    }

    // Review Focus 3
    @Test
    fun photoWithoutSigningDrawsTheBed() {
        ShadowLog.reset()
        draw(ObjectPhotoLook.COLOUR, photos = null, recompositions = 3, path = "owner/moment/unsigned")
        val warnings = ShadowLog.getLogs().filter { it.tag == "objects" && it.type >= Log.WARN }
        assertEquals("one warning at most, however often it recomposes: $warnings", 1, warnings.size)
        assertEquals("the bed", bed.red, centre().red, 0.02f)
    }

    @Test
    fun `the silver tone is the sepia multiplied at thirteen percent over a greyscale with lifted contrast`() {
        val matrix = silverMatrix().values
        val sepia = ObjectMaterials.SEPIA
        val warm = floatArrayOf(sepia.red, sepia.green, sepia.blue)
        // Mid grey in: grey' = 1.06 * 0.5 - 0.01 = 0.52, then the tone scales each channel by (1 - .13) + .13 * sepia.
        for (channel in 0..2) {
            val row = channel * 5
            val out = matrix[row] * 0.5f + matrix[row + 1] * 0.5f + matrix[row + 2] * 0.5f + matrix[row + 4] / 255f
            val expected = 0.52f * (0.87f + 0.13f * warm[channel])
            assertEquals("channel $channel", expected, out, 1e-3f)
        }
    }
}
