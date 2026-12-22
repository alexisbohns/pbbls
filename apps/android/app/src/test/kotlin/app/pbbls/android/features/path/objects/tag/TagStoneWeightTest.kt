package app.pbbls.android.features.path.objects.tag

import android.app.Application
import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.ui.render.stone.StoneBitmapCache
import app.pbbls.android.core.ui.render.stone.StoneGeometry
import app.pbbls.android.core.ui.render.stone.StonePainter
import app.pbbls.android.core.ui.render.stone.StoneSpec
import app.pbbls.android.core.ui.render.stone.toStonePalette
import app.pbbls.android.features.path.card.CardLayout
import app.pbbls.android.features.path.card.block.logic.PebbleBlockLayout
import app.pbbls.android.features.path.objects.forms.ObjectSizes
import app.pbbls.android.features.path.spine.SpineLayout
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt

/**
 * What the stones of a tag weigh in the bitmap cache at a Pixel 8's density (2.625, 411 dp wide): the Path's, the
 * opened page's, the picker's (the Path's size again), and the pebble block's under the page. [StoneBitmapCache]'s budget is written from these figures.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TagStoneWeightTest {
    private val resources get() = ApplicationProvider.getApplicationContext<Context>().resources

    private val density = Density(PIXEL_8_DENSITY)
    private val screen = PIXEL_8_WIDTH_PX / PIXEL_8_DENSITY
    private val column = screen - SpineLayout.COL_X.value - SpineLayout.PAD_R.value
    private val pride =
        requireNotNull(
            EmotionPalette.fromHex("#7B5E99FF", "#AE91CCFF", "#F2EFF5FF", "#7B5E991A", "#2A2138FF", "#4A3A5CFF"),
        ).toStonePalette()

    /** The bytes of [valence]'s stone on a tag [objectWidth] dp wide. */
    private fun weight(
        valence: Valence,
        objectWidth: Float,
    ): Int = weight(valence, TagCard.stoneWidth(objectWidth / 100f, valence).dp, density)

    /** The bytes of the pebble block's stone under a page [screen] dp wide. */
    private fun blockWeight(valence: Valence): Int {
        val column = PebbleBlockLayout.column(PebbleBlockLayout.boxWidth(screen.dp))
        return weight(valence, PebbleBlockLayout.stoneSize(valence.sizeGroup, column).width, density)
    }

    /** The bytes of a stone [widthDp] wide, painted as the cache paints it. */
    private fun weight(
        valence: Valence,
        widthDp: Dp,
        at: Density,
    ): Int {
        val width = with(at) { widthDp.roundToPx() }
        val box = StoneGeometry.outlineBox(valence.sizeGroup)
        val height = (width * box.height / box.width).roundToInt()
        val spec = StoneSpec(valence.sizeGroup, valence.polarity, pride, null, 1L, Color.Black, 0.3f, false)
        val painted = StonePainter.render(spec, width, height, resources)
        return painted.image.width * painted.image.height * 4
    }

    @Test
    fun `a week, its neighbours and an opened page fit the budget`() {
        val aspect = TagAssembly.aspect(null, false)
        val path = Valence.entries.map { weight(it, ObjectSizes.pathWidth(aspect, it.intensity, column, "tag")) }
        val page = Valence.entries.map { weight(it, CardLayout.cardWidth(screen.dp).value) }

        val block = Valence.entries.map(::blockWeight)

        val threeWeeks = THREE_WEEKS_STONES * path.max() + page.max()
        assertTrue("${threeWeeks / 1024} KB over ${StoneBitmapCache.BUDGET_BYTES / 1024} KB", threeWeeks <= StoneBitmapCache.BUDGET_BYTES)
        // A tag's page holds two, the tag's own and the block's: with both, one of the forty gives way.
        val withBlock = (THREE_WEEKS_STONES - 1) * path.max() + page.max() + block.max()
        assertTrue("${withBlock / 1024} KB over ${StoneBitmapCache.BUDGET_BYTES / 1024} KB", withBlock <= StoneBitmapCache.BUDGET_BYTES)
        // The cache was sized for the rail's stones: it held far fewer than a week and its neighbours of these.
        assertTrue(THREE_WEEKS_STONES * path.max() > OLD_BUDGET_BYTES)
    }

    private companion object {
        const val PIXEL_8_DENSITY = 2.625f
        const val PIXEL_8_WIDTH_PX = 1080f

        /** About thirteen moments a week, and a week with its two neighbours: the figure the budget was first written for. */
        const val THREE_WEEKS_STONES = 40
        const val OLD_BUDGET_BYTES = 8 * 1024 * 1024
    }
}
