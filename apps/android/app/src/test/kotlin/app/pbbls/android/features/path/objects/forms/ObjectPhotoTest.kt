package app.pbbls.android.features.path.objects.forms

import android.app.Application
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import app.pbbls.android.core.data.SignedUrlProviding
import app.pbbls.android.core.data.SnapURLCache
import app.pbbls.android.core.data.SnapUrls
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.objects.ObjectMaterials
import app.pbbls.android.features.path.objects.ObjectPhotoOverride
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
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
import java.util.concurrent.atomic.AtomicInteger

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
    ) {
        compose.setContent {
            PebblesTestHarness {
                CompositionLocalProvider(LocalSnapURLCache provides null) {
                    PebblesTheme {
                        bed = MaterialTheme.colorScheme.surfaceContainerHighest
                        Box(Modifier.size(40.dp).testTag("photo")) {
                            ObjectPhoto("owner/moment/photo", 1f, look, photos, Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    /** An object drawn under [cache], scrolled out of the Path and back [returns] times (a new composition each time). */
    private fun scrolledBack(
        path: String,
        cache: SnapURLCache?,
        returns: Int,
        settle: () -> Unit = {},
    ) {
        var show by mutableStateOf(true)
        compose.setContent {
            PebblesTestHarness {
                CompositionLocalProvider(LocalSnapURLCache provides cache) {
                    PebblesTheme {
                        bed = MaterialTheme.colorScheme.surfaceContainerHighest
                        Box(Modifier.size(40.dp).testTag("photo")) {
                            if (show) ObjectPhoto(path, 1f, ObjectPhotoLook.COLOUR, null, Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        settle()
        repeat(returns) {
            show = false
            compose.waitForIdle()
            show = true
            compose.waitForIdle()
            settle()
        }
    }

    private fun objectsLogs(minPriority: Int) = ShadowLog.getLogs().filter { it.tag == "objects" && it.type >= minPriority }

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

    // Review Focus 3: the object scrolls out and back (a new composition, a new signing attempt), and logs once.
    @Test
    fun photoWithoutSigningDrawsTheBed() {
        ShadowLog.reset()
        scrolledBack("owner/moment/unsigned", cache = null, returns = 3)
        val warnings = objectsLogs(Log.WARN)
        assertEquals("one warning, however often it scrolls back: $warnings", 1, warnings.size)
        assertEquals("the bed", bed.red, centre().red, 0.02f)
    }

    @Test
    fun `a signing error logs once per path across compositions, and draws the bed`() {
        ShadowLog.reset()
        val calls = AtomicInteger()
        val failing =
            object : SignedUrlProviding {
                override suspend fun signedUrls(storagePrefix: String): SnapUrls {
                    calls.incrementAndGet()
                    throw IllegalStateException("offline")
                }
            }
        val cache = SnapURLCache(failing, CoroutineScope(SupervisorJob()), nowMillis = { 0L })
        var expected = 0
        // The signing runs on the cache's own dispatcher: wait for each attempt, then for its log line to land.
        scrolledBack("owner/moment/failing", cache, returns = 3) {
            expected++
            compose.waitUntil(5_000) { calls.get() >= expected }
            Thread.sleep(200)
            compose.waitForIdle()
        }
        assertEquals("every scroll back tried to sign", 4, calls.get())
        val errors = objectsLogs(Log.ERROR)
        assertEquals("one error for the path, not one per attempt: $errors", 1, errors.size)
        assertEquals("the bed", bed.red, centre().red, 0.02f)
    }

    /** iOS's silver print of a grey [grey]: contrast 1.06 and brightness +0.02 about mid grey, clamped, then the sepia multiplied at 13 %. */
    private fun silver(grey: Float): Triple<Float, Float, Float> {
        val lifted = (1.06f * (grey - 0.5f) + 0.5f + 0.02f).coerceIn(0f, 1f)
        val sepia = ObjectMaterials.SEPIA
        return Triple(
            lifted * (0.87f + 0.13f * sepia.red),
            lifted * (0.87f + 0.13f * sepia.green),
            lifted * (0.87f + 0.13f * sepia.blue),
        )
    }

    private fun assertSilver(grey: Float) {
        draw(ObjectPhotoLook.SILVER, ObjectPhotoOverride { solid(Color(red = grey, green = grey, blue = grey)) })
        val pixel = centre()
        val (red, green, blue) = silver(grey)
        // Within a level and a half of 255: the clamp comes between the two steps, as iOS's does.
        assertEquals("red of $grey", red, pixel.red, 1.5f / 255f)
        assertEquals("green of $grey", green, pixel.green, 1.5f / 255f)
        assertEquals("blue of $grey", blue, pixel.blue, 1.5f / 255f)
    }

    // The tone is multiplied after the greyscale step has clamped: a white that contrast pushes past 1 is the tone, not
    // lighter (one matrix clamped only at the end gave 248, 241, 236 against iOS's 236, 231, 224).
    @Test
    fun `a white photo prints as the sepia tone at thirteen percent and no lighter`() = assertSilver(1f)

    @Test
    fun `a near white photo that contrast pushes past white prints as white does`() = assertSilver(0.97f)

    @Test
    fun `a mid grey photo is lifted by contrast and brightness, then toned`() = assertSilver(0.5f)

    @Test
    fun `a dark photo keeps its lifted blacks, toned`() = assertSilver(0.1f)

    @Test
    fun `the silver bed is not toned, a photo still loading shows it as a colour print's`() {
        draw(ObjectPhotoLook.SILVER, photos = null)
        val pixel = centre()
        assertEquals(bed.red, pixel.red, 0.01f)
        assertEquals(bed.green, pixel.green, 0.01f)
        assertEquals(bed.blue, pixel.blue, 0.01f)
    }

    @Test
    fun `the silver matrix is the greyscale with contrast and brightness only - the tone is a later pass`() {
        val matrix = silverMatrix().values
        for (channel in 0..2) {
            val row = channel * 5
            // Mid grey in: 1.06 * 0.5 - 0.01 = 0.52, the same in every channel.
            val out = matrix[row] * 0.5f + matrix[row + 1] * 0.5f + matrix[row + 2] * 0.5f + matrix[row + 4] / 255f
            assertEquals("channel $channel", 0.52f, out, 1e-3f)
        }
    }
}
