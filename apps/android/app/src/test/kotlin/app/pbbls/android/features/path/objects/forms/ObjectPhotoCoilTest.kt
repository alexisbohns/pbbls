package app.pbbls.android.features.path.objects.forms

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.core.data.LocalSnapURLCache
import app.pbbls.android.core.data.SignedUrlProviding
import app.pbbls.android.core.data.SnapURLCache
import app.pbbls.android.core.data.SnapUrls
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.objects.ObjectMaterials
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.Uri
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.crossfade
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/**
 * The silver tone follows the picture on the Coil path: [ObjectPhoto] draws it only where a picture is, so the bed is
 * never toned (iOS tones only the image). The loader is a real one with a fetcher this test owns: it serves a mid grey
 * bitmap when released, or fails, and counts its fetches.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h800dp-mdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ObjectPhotoCoilTest {
    @get:Rule
    val compose = createComposeRule()

    private val original = "https://x/original"
    private val release = CompletableDeferred<Unit>()
    private val fetches = AtomicInteger()
    private var failing = false
    private var bed = Color.Unspecified

    private val urls =
        object : SignedUrlProviding {
            override suspend fun signedUrls(storagePrefix: String) = SnapUrls(original, "https://x/thumb")
        }
    private val cache = SnapURLCache(urls, CoroutineScope(SupervisorJob()), nowMillis = { 0L })

    @Before
    fun loader() {
        ObjectPhotoSource.forgetLogged()
        useLoader(crossfade = false)
    }

    @After
    fun resetLoader() = SingletonImageLoader.reset()

    /** The singleton Coil loader `AsyncImage` reads, with a fetcher for [original]; [crossfade] as the app's loader sets it. */
    private fun useLoader(crossfade: Boolean) {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val fetcher =
            Fetcher.Factory<Uri> { data, _, _ ->
                if (data.toString() != original) {
                    null
                } else {
                    Fetcher {
                        fetches.incrementAndGet()
                        release.await()
                        if (failing) throw IOException("offline")
                        val white =
                            Bitmap
                                .createBitmap(
                                    10,
                                    10,
                                    Bitmap.Config.ARGB_8888,
                                ).apply { eraseColor(android.graphics.Color.rgb(GREY, GREY, GREY)) }
                        ImageFetchResult(white.asImage(), isSampled = false, dataSource = DataSource.NETWORK) as FetchResult
                    }
                }
            }
        SingletonImageLoader.setUnsafe(
            ImageLoader
                .Builder(context)
                .components { add(fetcher) }
                .crossfade(crossfade)
                .build(),
        )
    }

    private var show by mutableStateOf(true)

    private fun draw() {
        compose.setContent {
            PebblesTestHarness {
                CompositionLocalProvider(LocalSnapURLCache provides cache) {
                    PebblesTheme {
                        bed = MaterialTheme.colorScheme.surfaceContainerHighest
                        Box(Modifier.size(40.dp).testTag("photo")) {
                            if (show) ObjectPhoto("owner/moment/photo", 1f, ObjectPhotoLook.SILVER, null, Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun pixel() =
        compose
            .onNodeWithTag("photo")
            .captureToImage()
            .toPixelMap()
            .let { it[it.width / 2, it.height / 2] }

    private fun settle(fetchesSoFar: Int) {
        compose.waitUntil(5_000) { fetches.get() >= fetchesSoFar }
        Thread.sleep(250)
        compose.waitForIdle()
    }

    private fun assertBed(
        what: String,
        pixel: Color,
    ) {
        assertEquals("$what: red", bed.red, pixel.red, 0.01f)
        assertEquals("$what: green", bed.green, pixel.green, 0.01f)
        assertEquals("$what: blue", bed.blue, pixel.blue, 0.01f)
    }

    /** The mid grey photo as iOS prints it in silver: contrast and brightness, then the sepia at 13 %. */
    private fun toned(channel: Float): Float {
        val lifted = 1.06f * (GREY / 255f - 0.5f) + 0.5f + 0.02f
        return lifted * (0.87f + 0.13f * channel)
    }

    private fun assertToned(
        what: String,
        pixel: Color,
    ) {
        val sepia = ObjectMaterials.SEPIA
        assertEquals("$what: red", toned(sepia.red), pixel.red, 1.5f / 255f)
        assertEquals("$what: green", toned(sepia.green), pixel.green, 1.5f / 255f)
        assertEquals("$what: blue", toned(sepia.blue), pixel.blue, 1.5f / 255f)
    }

    /** The picture is far from the light bed: a grey photo against `surfaceContainerHighest`. */
    private fun pictured(pixel: Color) = pixel.red < bed.red - 0.2f

    @Test
    fun `while the photo loads with no thumb the bed is not toned, then the picture is`() {
        draw()
        settle(1)
        assertBed("loading", pixel())
        release.complete(Unit)
        settle(1)
        compose.waitUntil(5_000) { pictured(pixel()) }
        assertToned("after success", pixel())
    }

    @Test
    fun `a photo that fails to load leaves the bed untoned`() {
        failing = true
        draw()
        settle(1)
        release.complete(Unit)
        Thread.sleep(300)
        compose.waitForIdle()
        assertBed("after an error", pixel())
    }

    @Test
    fun `a photo served from the memory cache on a second composition is toned at once, without fetching again`() {
        release.complete(Unit)
        draw()
        settle(1)
        compose.waitUntil(5_000) { pictured(pixel()) }
        assertToned("first composition", pixel())
        show = false
        compose.waitForIdle()
        show = true
        compose.waitForIdle()
        Thread.sleep(250)
        compose.waitForIdle()
        assertToned("second composition", pixel())
        assertEquals("the second composition did not fetch", 1, fetches.get())
    }

    // The app's loader fades pictures in (`crossfade(true)`). iOS sets its photo with no animation, and a fade would leave
    // the bed under a half-transparent picture, toned: the photo request opts out, so a frame is the bed or the toned photo.
    @Test
    fun `a photo that loads under a crossfading loader is the bed, then the toned picture, never between`() {
        useLoader(crossfade = true)
        release.complete(Unit)
        compose.mainClock.autoAdvance = false
        draw()
        compose.mainClock.advanceTimeByFrame()
        val frames = ArrayList<Color>()
        repeat(40) {
            compose.mainClock.advanceTimeByFrame()
            Thread.sleep(25)
            frames += pixel()
        }
        assertTrue("the picture arrived (${frames.last()})", pictured(frames.last()))
        for ((index, frame) in frames.withIndex()) {
            val isBed = kotlin.math.abs(frame.red - bed.red) < 0.01f
            val isToned = kotlin.math.abs(frame.red - toned(ObjectMaterials.SEPIA.red)) < 1.5f / 255f
            assertTrue("frame $index is the bed or the toned picture, not $frame", isBed || isToned)
        }
    }

    private companion object {
        const val GREY = 128
    }
}
