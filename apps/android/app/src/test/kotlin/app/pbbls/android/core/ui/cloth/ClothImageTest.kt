package app.pbbls.android.core.ui.cloth

import android.app.Application
import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.common.cloth.ClothBand
import app.pbbls.android.core.common.cloth.ClothFlatData
import app.pbbls.android.core.common.cloth.ClothMark
import app.pbbls.android.core.common.cloth.ClothName
import app.pbbls.android.core.common.cloth.ClothPiece
import app.pbbls.android.core.common.cloth.ClothSand
import app.pbbls.android.core.common.cloth.ClothStrip
import app.pbbls.android.core.common.stones.SignStroke
import app.pbbls.android.core.data.cloth.ClothJob
import app.pbbls.android.core.data.cloth.ClothPicture
import app.pbbls.android.core.data.cloth.ClothPicturing
import app.pbbls.android.core.data.cloth.LocalClothPictures
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.testing.FakeClothPictures
import app.pbbls.android.testing.PIXEL_TEST_SDK
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

private const val FRAME = "frame"
private const val CLOTH = "cloth"
private val GROUND = Color(0xFF00FF00)

/** 100 by 40 points of cotton, 12 of room around: 248 by 128 pixels at 2 a point. */
private fun band(
    marks: List<ClothMark> = emptyList(),
    names: ClothStrip? = null,
    width: Double = 100.0,
) = ClothBand(width, height = 40.0, centre = 20.0, ends = true, marks = marks, names = names)

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-rUS-w600dp-h900dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ClothImageTest {
    @get:Rule
    val compose = createComposeRule()

    /** Pictures given by hand. */
    private class ShownPictures : ClothPicturing by FakeClothPictures() {
        val shown = mutableStateMapOf<ClothJob, ClothPicture>()
        val asked = mutableListOf<ClothJob>()
        override var era by mutableIntStateOf(0)

        override fun peek(job: ClothJob): ClothPicture = shown[job] ?: ClothPicture.Waiting

        override fun ask(job: ClothJob): Flow<ClothPicture> {
            asked += job
            return flowOf(peek(job))
        }
    }

    private val pictures = ShownPictures()
    private var piece by mutableStateOf<ClothPiece>(band())
    private var awaited by mutableStateOf(ClothAwaited.FLAT)
    private var isNight by mutableStateOf(false)
    private var direction by mutableStateOf(LayoutDirection.Ltr)

    private fun job(night: Boolean = isNight) = ClothJob(piece, 2f, night)

    private fun show() {
        compose.setContent {
            val uiMode = if (isNight) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            val configuration = Configuration(LocalConfiguration.current).also { it.uiMode = uiMode }
            Themed(configuration) {
                CompositionLocalProvider(
                    LocalDensity provides Density(2f),
                    LocalLayoutDirection provides direction,
                    LocalClothPictures provides pictures,
                ) {
                    Box(Modifier.size(160.dp, 100.dp).background(GROUND).testTag(FRAME), contentAlignment = Alignment.Center) {
                        ClothImage(piece, Modifier.testTag(CLOTH), awaited)
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    @Composable
    private fun Themed(
        configuration: Configuration,
        content: @Composable () -> Unit,
    ) = CompositionLocalProvider(LocalConfiguration provides configuration) { PebblesTheme(content = content) }

    private fun pixels(): PixelMap = compose.onNodeWithTag(FRAME).captureToImage().toPixelMap()

    /** At [x], [y] points from the cloth's own corner, which is at 30, 30 in the frame. */
    private fun PixelMap.at(
        x: Double,
        y: Double,
    ) = this[((30 + x) * 2).toInt(), ((30 + y) * 2).toInt()]

    private fun flat(
        colour: Color,
        width: Int = 248,
        height: Int = 128,
    ) = ImageBitmap(width, height).also {
        Canvas(it).drawRect(0f, 0f, width.toFloat(), height.toFloat(), Paint().apply { color = colour })
    }

    private fun ready(colour: Color) = ClothPicture.Ready(flat(colour))

    private fun assertColour(
        expected: Color,
        actual: Color,
    ) {
        val apart = maxOf(abs(expected.red - actual.red), abs(expected.green - actual.green), abs(expected.blue - actual.blue))
        assertTrue("expected $expected, got $actual", apart < 0.02f)
    }

    private fun rgb(shares: List<Double>) = Color(shares[0].toFloat(), shares[1].toFloat(), shares[2].toFloat())

    private val cotton = rgb(ClothFlatData.COTTON_DAY.cloth)

    @Test
    fun `the layout box is the cloth's, and the picture runs past it by its pad`() {
        pictures.shown[job()] = ready(Color.Red)
        show()

        val bounds = compose.onNodeWithTag(CLOTH).getUnclippedBoundsInRoot()
        assertEquals(100.dp, bounds.right - bounds.left)
        assertEquals(40.dp, bounds.bottom - bounds.top)
        val seen = pixels()
        assertColour(Color.Red, seen.at(-11.0, -11.0))
        assertColour(Color.Red, seen.at(111.0, 51.0))
        assertColour(GROUND, seen.at(-13.0, 20.0))
        assertColour(GROUND, seen.at(113.0, 20.0))
    }

    @Test
    fun `right to left, the cloth does not turn over`() {
        direction = LayoutDirection.Rtl
        pictures.shown[job()] =
            ClothPicture.Ready(
                flat(Color.Red).also { Canvas(it).drawRect(0f, 0f, 60f, 128f, Paint().apply { color = Color.Blue }) },
            )
        show()

        assertColour(Color.Blue, pixels().at(-6.0, 20.0))
        assertColour(Color.Red, pixels().at(106.0, 20.0))
    }

    @Test
    fun `a kept picture is there on the first frame, with nothing to wait for`() {
        awaited = ClothAwaited.NOTHING
        pictures.shown[job()] = ready(Color.Red)
        compose.mainClock.autoAdvance = false
        show()
        compose.mainClock.advanceTimeByFrame()

        assertColour(Color.Red, pixels().at(50.0, 20.0))
    }

    @Test
    fun `while awaited, the flat cloth stands in`() {
        show()

        assertColour(cotton, pixels().at(50.0, 20.0))
        // Its ends are seen, and no shadow.
        assertColour(GROUND, pixels().at(-3.0, 20.0))
        assertEquals(listOf(job()), pictures.asked)
    }

    @Test
    fun `awaited with nothing, nothing is seen, and the picture fades in`() {
        awaited = ClothAwaited.NOTHING
        show()
        assertColour(GROUND, pixels().at(50.0, 20.0))

        compose.mainClock.autoAdvance = false
        pictures.shown[job()] = ready(Color.Red)
        // With the clock held, nothing else says that it was written.
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(180)
        val halfway = pixels().at(50.0, 20.0)
        assertTrue("$halfway", halfway.red in 0.1f..0.98f)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()

        assertColour(Color.Red, pixels().at(50.0, 20.0))
    }

    @Test
    fun `awaited with nothing, a cloth that cannot be drawn shows flat`() {
        awaited = ClothAwaited.NOTHING
        show()

        pictures.shown[job()] = ClothPicture.Failed
        compose.waitForIdle()

        assertColour(cotton, pixels().at(50.0, 20.0))
    }

    @Test
    fun `when the light changes, the former picture stays until the new one is ready`() {
        pictures.shown[job()] = ready(Color.Red)
        show()

        isNight = true
        compose.waitForIdle()
        assertColour(Color.Red, pixels().at(50.0, 20.0))
        assertEquals(job(night = true), pictures.asked.last())

        pictures.shown[job()] = ready(Color.Blue)
        compose.waitForIdle()
        assertColour(Color.Blue, pixels().at(50.0, 20.0))
    }

    @Test
    fun `a light that cannot be drawn shows flat, not the former picture`() {
        pictures.shown[job()] = ready(Color.Red)
        show()

        pictures.shown[job(night = true)] = ClothPicture.Failed
        isNight = true
        compose.waitForIdle()

        assertColour(rgb(ClothFlatData.COTTON_NIGHT.cloth), pixels().at(50.0, 20.0))
    }

    @Test
    fun `another piece never shows the former's picture`() {
        pictures.shown[job()] = ready(Color.Red)
        show()

        piece = band(width = 100.5)
        compose.waitForIdle()

        assertColour(cotton, pixels().at(50.0, 20.0))
    }

    @Test
    fun `after a sign-out, nothing of the former picture is held`() {
        pictures.shown[job()] = ready(Color.Red)
        show()

        pictures.shown.clear()
        pictures.era++
        isNight = true
        compose.waitForIdle()

        assertColour(rgb(ClothFlatData.COTTON_NIGHT.cloth), pixels().at(50.0, 20.0))
    }

    @Test
    fun `the flat cloth has the drawings in thread and the names written`() {
        val strip = ClothStrip(top = 4.0, height = 26.0, texts = listOf(ClothName("HHH", x = 75.0, size = 17.0)))
        // A bar across, where the engine sews it: the middle of the mark.
        val mark = ClothMark(x = 25.0, side = 30.0, strokes = listOf(SignStroke("M10,100 L190,100", 6.0)))
        piece = band(marks = listOf(mark), names = strip)
        show()

        val seen = pixels()
        assertColour(rgb(ClothFlatData.COTTON_DAY.thread), seen.at(25.0, 20.0))
        assertColour(cotton, seen.at(25.0, 10.0))
        val ink = rgb(ClothFlatData.COTTON_DAY.names!!)
        val written =
            (60..90).any { x ->
                (4..30).any { y -> abs(seen.at(x.toDouble(), y.toDouble()).blue - ink.blue) < 0.05f }
            }
        assertTrue("no name is written", written)
    }

    @Test
    fun `nothing stands for the sand`() {
        piece = ClothSand(side = 40.0, pebbles = emptyList())
        show()

        assertColour(GROUND, pixels().at(20.0, 20.0))
    }

    @Test
    fun `TalkBack does not see it`() {
        show()

        val node = compose.onNodeWithTag(CLOTH).fetchSemanticsNode()
        assertTrue(node.config.none { it.key == SemanticsProperties.Text || it.key == SemanticsProperties.ContentDescription })
        assertTrue(node.children.isEmpty())
    }
}
