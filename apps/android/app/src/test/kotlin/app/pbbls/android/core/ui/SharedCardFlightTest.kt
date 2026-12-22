package app.pbbls.android.core.ui

import android.app.Application
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The two ends of a card's flight stay one object: each end draws its card (the Path's red, the page's blue) and, in every
 * sampled frame of the open and of the close, the red body and the blue body are in the same place and of the same size. The
 * bounds the flight holds are the card plus a room all round, and they are scaled by their width: a room that is not the same
 * share of both cards' widths makes the two ends drift apart (an object seen twice).
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK], qualifiers = "en-rUS-w400dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SharedCardFlightTest {
    @get:Rule
    val compose = createComposeRule()

    private var open by mutableStateOf(false)
    private var showPath by mutableStateOf(true)
    private var showPage by mutableStateOf(true)

    private class Card(
        val x: Dp,
        val y: Dp,
        val width: Dp,
        val height: Dp,
    )

    /** One end: the card's frame outlined in [color], or nothing while that end is hidden (its room still flies). */
    @androidx.compose.runtime.Composable
    private fun End(
        card: Card,
        color: Color,
        shown: Boolean,
    ) {
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .offset(card.x, card.y)
                    .then(sharedCardBounds("m", card.width, enter = EnterTransition.None, exit = ExitTransition.None))
                    .size(card.width, card.height)
                    .drawBehind { if (shown) drawRect(color, style = Stroke(3f)) },
            )
        }
    }

    private data class Box4(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
    )

    private fun ImageBitmap.box(): Box4? {
        val map = toPixelMap()
        var l = Int.MAX_VALUE
        var t = Int.MAX_VALUE
        var r = -1
        var b = -1
        for (y in 0 until map.height) {
            for (x in 0 until map.width) {
                if (map[x, y].alpha > 0.5f && map[x, y].red + map[x, y].green + map[x, y].blue < 2f) {
                    l = minOf(l, x)
                    t = minOf(t, y)
                    r = maxOf(r, x)
                    b = maxOf(b, y)
                }
            }
        }
        return if (r < 0) null else Box4(l, t, r, b)
    }

    /** The visible end's frame, frame by frame of one flight [toOpen] (open or close), the other end hidden. */
    private fun frames(toOpen: Boolean): List<Box4?> {
        compose.mainClock.autoAdvance = true
        compose.runOnUiThread {
            open = !toOpen
            Snapshot.sendApplyNotifications()
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread {
            open = toOpen
            Snapshot.sendApplyNotifications()
        }
        compose.mainClock.advanceTimeByFrame()
        return List(30) {
            compose.mainClock.advanceTimeBy(16)
            compose.onRoot().captureToImage().box()
        }
    }

    private fun flight(
        path: Card,
        page: Card,
        sameShape: Boolean,
    ) {
        compose.setContent {
            SharedTransitionLayout {
                AnimatedContent(targetState = open, label = "flight") { isOpen ->
                    CompositionLocalProvider(
                        LocalSharedTransitionScope provides this@SharedTransitionLayout,
                        LocalNavAnimatedContentScope provides this,
                    ) {
                        if (isOpen) End(page, Color.Blue, showPage) else End(path, Color.Red, showPath)
                    }
                }
            }
        }
        compose.waitForIdle()
        val drift = mutableListOf<String>()
        for (toOpen in listOf(true, false)) {
            // The same flight twice, once with each end drawn: the two ends' frames are compared frame by frame.
            showPath = true
            showPage = false
            val pathEnd = frames(toOpen)
            showPath = false
            showPage = true
            val pageEnd = frames(toOpen)
            val name = if (toOpen) "open" else "close"
            var compared = 0
            for (step in pathEnd.indices) {
                val a = pathEnd[step] ?: continue
                val b = pageEnd[step] ?: continue
                compared++
                val gaps =
                    listOf("left" to a.left - b.left, "top" to a.top - b.top, "right" to a.right - b.right) +
                        if (sameShape) listOf("bottom" to a.bottom - b.bottom) else emptyList()
                for ((side, gap) in gaps) {
                    if (kotlin.math.abs(gap) >
                        2
                    ) {
                        drift += "$name frame $step: $side differs by $gap px (path end $a, page end $b)"
                    }
                }
            }
            assertTrue("both ends were drawn in some frames of the $name", compared >= 10)
        }
        compose.mainClock.autoAdvance = true
        assertEquals(drift.joinToString("\n"), 0, drift.size)
    }

    @Test
    fun `a tag stays one object through the open and the close`() =
        flight(Card(40.dp, 100.dp, 200.dp, 300.dp), Card(20.dp, 200.dp, 360.dp, 540.dp), sameShape = true)

    @Test
    fun `a landscape cassette stays one object through the open and the close`() =
        flight(Card(40.dp, 100.dp, 300.dp, 190.dp), Card(20.dp, 200.dp, 360.dp, 228.dp), sameShape = true)

    @Test
    fun `a tall instant stays one object through the open and the close`() =
        flight(Card(60.dp, 60.dp, 180.dp, 330.dp), Card(20.dp, 120.dp, 360.dp, 660.dp), sameShape = true)

    @Test
    fun `a classic card keeps its left, top and width through the open and the close`() =
        // The held card is taller than the Path's (its leaf under the legend): its frame is not the card's shape.
        flight(Card(70.dp, 150.dp, 240.dp, 260.dp), Card(20.dp, 200.dp, 360.dp, 420.dp), sameShape = false)
}
