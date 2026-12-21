package app.pbbls.android.core.ui.render.stone

import android.app.Application
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.Valence
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.CountDownLatch

/**
 * A stone whose size is not painted yet draws the same stone painted at another size, not the flat placeholder: the
 * first frame after its object grows (a tag opening from the Path to its page) is still lit.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-rUS-w390dp-h1200dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LitStoneFirstFrameTest {
    @get:Rule
    val compose = createComposeRule()

    private val palette =
        requireNotNull(
            EmotionPalette.fromHex(
                primaryHex = "#7B5E99FF",
                secondaryHex = "#AE91CCFF",
                lightHex = "#F2EFF5FF",
                surfaceHex = "#7B5E991A",
                darkHex = "#2A2138FF",
                shadedHex = "#4A3A5CFF",
            ),
        )

    private var width by mutableStateOf(44.dp)

    @Before
    fun noStonesYet() = StoneBitmapCache.clear()

    private fun show(at: Dp) {
        width = at
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    LitStone(
                        valence = Valence.HIGHLIGHT_MEDIUM,
                        palette = palette,
                        glyph = null,
                        seed = 7L,
                        press = rememberStonePressState(),
                        modifier = Modifier.testTag(STONE),
                        width = width,
                        rings = 0f,
                    )
                }
            }
        }
    }

    /** How many stones are painted: the cache has no accessor, and the tests are its only readers. */
    private fun painted(): Int {
        val field = StoneBitmapCache::class.java.getDeclaredField("lru").apply { isAccessible = true }
        return (field.get(null) as LruCache<*, *>).size()
    }

    /**
     * How much of the stone's box its two commonest colours cover (the ground and, on a flat placeholder, the body): a
     * flat shape is nearly all of it, a lit stone's gradient, grain and carving are not.
     */
    private fun flatShare(): Float =
        compose.onNodeWithTag(STONE).captureToImage().toPixelMap().let { map ->
            val counts = HashMap<Int, Int>()
            for (y in 0 until map.height) for (x in 0 until map.width) counts.merge(map[x, y].toArgb(), 1, Int::plus)
            val commonest = counts.values.sortedDescending().take(2)
            commonest.sum().toFloat() / (map.width * map.height)
        }

    /**
     * Holds every `Dispatchers.Default` thread until [release], so the stone's paint cannot land: the frames in
     * between are the first frames, on whatever the cache gave them.
     */
    private fun holdPaints(): () -> Unit {
        val gate = CountDownLatch(1)
        val scope = CoroutineScope(Dispatchers.Default)
        repeat(Runtime.getRuntime().availableProcessors() + 2) { scope.launch { gate.await() } }
        return {
            gate.countDown()
            scope.cancel()
        }
    }

    @Test
    fun `a larger size not painted yet shows the smaller stone scaled, lit on its first frame`() {
        show(44.dp)
        compose.waitUntil(10_000L) { painted() > 0 }
        compose.waitForIdle()

        val release = holdPaints()
        try {
            width = 66.dp
            compose.waitForIdle()

            val flat = flatShare()
            assertTrue("$flat of the box is flat: the placeholder", flat < 0.7f)
        } finally {
            release()
        }
    }

    @Test
    fun `with no size painted the flat placeholder holds the frame`() {
        val release = holdPaints()
        try {
            show(66.dp)
            compose.waitForIdle()

            val flat = flatShare()
            assertTrue("$flat of the box is flat: expected the placeholder", flat > 0.9f)
        } finally {
            release()
        }
    }

    private companion object {
        const val STONE = "lit-stone"
    }
}
