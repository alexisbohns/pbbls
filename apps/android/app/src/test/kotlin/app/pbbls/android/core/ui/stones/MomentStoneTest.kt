package app.pbbls.android.core.ui.stones

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.common.stones.SignStroke
import app.pbbls.android.core.common.stones.StoneInputs
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.BlankPalette
import app.pbbls.android.core.model.GlyphStroke
import app.pbbls.android.core.model.PebbleGlyph
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.model.ValenceSizeGroup
import app.pbbls.android.core.ui.render.stone.StoneGeometry
import app.pbbls.android.testing.FakeStonePictures
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-rUS-w400dp-h800dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MomentStoneTest {
    @get:Rule
    val compose = createComposeRule()

    private val stones = FakeStonePictures()
    private var valence by mutableStateOf(Valence.HIGHLIGHT_MEDIUM)
    private var pebbleId by mutableStateOf<String?>(ID)
    private var families by mutableStateOf<List<String>?>(listOf("joy", "fear"))
    private var glyph by mutableStateOf<PebbleGlyph?>(UiFixtures.pebbleGlyph())
    private var width by mutableStateOf(44.dp)
    private var scale by mutableFloatStateOf(1f)
    private var ground = Color.White

    private fun show() {
        compose.setContent {
            PebblesTheme {
                PebblesTestHarness(stones = stones) {
                    Box(Modifier.background(ground)) {
                        MomentStone(
                            valence = valence,
                            pebbleId = pebbleId,
                            families = families,
                            glyph = glyph,
                            width = width,
                            modifier = Modifier.testTag(STONE),
                            scale = { scale },
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun pixels() = compose.onNodeWithTag(STONE).captureToImage().toPixelMap()

    private fun middle() = pixels().let { it[it.width / 2, it.height / 2] }

    /** The first quarter of the stone's middle row, from the left: its outline is in it. */
    private fun edge() = pixels().let { map -> (0 until map.width / 4).map { map[it, map.height / 2] } }

    /** On the stone's edge side at its middle height: covered at full size, bare at half. */
    private fun nearTheEdge() = pixels().let { it[it.width / 8, it.height / 2] }

    @Test
    fun `a pebble's stone is asked for with all it is made of`() {
        show()
        val strokes = UiFixtures.pebbleGlyph().strokes.map { SignStroke(it.d, it.width) }
        assertEquals(listOf(StoneInputs(1, 2, listOf("joy", "fear"), strokes, ID, 44)), stones.asked.map { it.inputs })
    }

    @Test
    fun `while the families are not loaded it is a grey silhouette, and nothing is asked for`() {
        families = null
        show()
        assertColour(GREY, middle())
        assertEquals(emptyList<Any>(), stones.asked)
        val before = compose.onNodeWithTag(STONE).getUnclippedBoundsInRoot()

        // The load that succeeds later.
        families = listOf("joy")
        compose.waitForIdle()

        assertEquals(listOf(listOf("joy")), stones.asked.map { it.inputs.families })
        assertEquals(before, compose.onNodeWithTag(STONE).getUnclippedBoundsInRoot())
    }

    @Test
    fun `a pebble of no known family is asked for, grey`() {
        families = emptyList()
        show()
        assertColour(GREY, middle())
        assertEquals(listOf(emptyList<String>()), stones.asked.map { it.inputs.families })
    }

    @Test
    fun `without a pebble it is the blank stone, and nothing is asked for`() {
        pebbleId = null
        for (known in listOf(null, listOf("joy"))) {
            families = known
            if (known == null) show() else compose.waitForIdle()
            assertTrue("something is drawn", middle() != Color.White)
            assertEquals(emptyList<Any>(), stones.asked)
        }
    }

    @Test
    fun `the blank stone is a wash inside an opaque outline, on paper`() = assertBlankOn(Color.White)

    @Test
    @Config(qualifiers = "+night")
    fun `the blank stone is a wash inside an opaque outline, at night`() = assertBlankOn(Color.Black)

    /** The same greys on both grounds, and a line as thick on a large stone as on a small one, as on the web. */
    private fun assertBlankOn(paper: Color) {
        ground = paper
        pebbleId = null
        show()
        val wash = BlankPalette.surface.compositeOver(paper)
        for (wide in listOf(44.dp, 132.dp)) {
            width = wide
            compose.waitForIdle()
            assertColour(wash, middle())
            // 1.5 dp at two pixels a dp, less what falls between two pixels.
            val opaque = edge().count { it.toArgb() == GREY.toArgb() }
            assertTrue("$opaque opaque pixels at $wide", opaque in 2..3)
        }
        assertEquals(emptyList<Any>(), stones.asked)
    }

    @Test
    fun `a bare moment that becomes a pebble in place asks for its stone`() {
        pebbleId = null
        show()
        assertEquals(emptyList<Any>(), stones.asked)

        pebbleId = ID
        compose.waitForIdle()

        assertEquals(listOf(ID), stones.asked.map { it.inputs.pebbleId })
        assertColour(JOY, middle())
    }

    @Test
    fun `a glyph changed in place asks for the stone that carries it`() {
        show()
        glyph = UiFixtures.pebbleGlyph().copy(strokes = listOf(GlyphStroke("M 10 10 L 90 90", 4.0)))
        compose.waitForIdle()
        glyph = null
        compose.waitForIdle()

        val before = UiFixtures.pebbleGlyph().strokes.map { SignStroke(it.d, it.width) }
        assertEquals(
            listOf(before, listOf(SignStroke("M 10 10 L 90 90", 4.0)), emptyList()),
            stones.asked.map { it.inputs.strokes },
        )
    }

    @Test
    fun `it says nothing, whatever it shows`() {
        show()
        for (id in listOf(ID, null)) {
            for (known in listOf(listOf("joy"), null)) {
                pebbleId = id
                families = known
                compose.waitForIdle()
                val saying = SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription)
                assertEquals("$id $known", 0, compose.onAllNodes(saying).fetchSemanticsNodes().size)
            }
        }
    }

    @Test
    fun `it is asked for at its longest side, a whole number of dp`() {
        show()
        val asked =
            Valence.entries.map {
                valence = it
                width = StoneGeometry.STONE_WIDTH_DP.getValue(it.sizeGroup).dp
                compose.waitForIdle()
                val box = compose.onNodeWithTag(STONE).getUnclippedBoundsInRoot()
                val job = stones.asked.last().inputs
                assertEquals(it.positiveness to it.intensity, job.positiveness to job.intensity)
                assertEquals(job.displayed.toFloat(), maxOf(box.right - box.left, box.bottom - box.top).value, HALF_A_PIXEL)
                it.sizeGroup to job.displayed
            }
        val sides = mapOf(ValenceSizeGroup.SMALL to 34, ValenceSizeGroup.MEDIUM to 44, ValenceSizeGroup.LARGE to 64)
        assertEquals(Valence.entries.map { it.sizeGroup to sides.getValue(it.sizeGroup) }, asked)
    }

    @Test
    fun `its scale is drawn, silhouette or blank stone, and moves nothing`() {
        show()
        for (id in listOf(ID, null)) {
            pebbleId = id
            families = null
            scale = 1f
            compose.waitForIdle()
            val bounds = compose.onNodeWithTag(STONE).getUnclippedBoundsInRoot()
            assertTrue("$id covers its edge", nearTheEdge() != Color.White)
            scale = 0.5f
            compose.waitForIdle()
            assertColour(Color.White, nearTheEdge())
            assertEquals(bounds, compose.onNodeWithTag(STONE).getUnclippedBoundsInRoot())
        }
    }

    private fun assertColour(
        expected: Color,
        actual: Color,
    ) = assertEquals(Integer.toHexString(expected.toArgb()), Integer.toHexString(actual.toArgb()))

    private companion object {
        const val STONE = "stone"
        const val ID = "421bf91a-431b-4aad-801b-f5f4411bf787"
        val GREY = Color(0xFF868686)
        val JOY = Color(0xFFA15C08)

        /** At two pixels a dp. */
        const val HALF_A_PIXEL = 0.26f
    }
}
