package app.pbbls.android.features.path.card.block.logic

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.model.ValenceSizeGroup
import app.pbbls.android.core.ui.render.PebbleOutlineGeometry
import app.pbbls.android.core.ui.render.stone.StoneGeometry
import app.pbbls.android.features.path.card.CardLayout
import kotlin.math.floor
import kotlin.math.max

/**
 * The pebble block's geometry, in dp (port of iOS `PebbleBlockLayout`). The box takes the page column's width, so it
 * lines up with the object and the rows above it; the heights are fixed minimums and the two columns follow the width.
 */
internal object PebbleBlockLayout {
    val GAP = 7.dp
    val ROW_HEIGHT = 86.dp
    val BAND_HEIGHT = 64.dp
    val CELL_PADDING = 10.dp

    /** A cell's corner, and the box's: concentric-looking at the mock's 12 and 16. */
    val HOLLOW_RADIUS = 12.dp
    val BOX_RADIUS = 16.dp
    val SEAL_HOLLOW = 37.dp
    val SEAL = 33.dp
    val CURVE = DpSize(30.dp, 19.dp)
    val CURVE_PITCH = 13.dp
    val FIGURE_BOX = DpSize(22.dp, 22.dp)
    val FIGURE_GAP = 6.dp

    /** The widest a stone may be, as a share of its column. */
    const val LARGE_STONE_SHARE = 0.8f

    /** The stone's oval hollow: a share of the column wide, and its height as a share of its width. */
    const val OVAL_SHARE = 0.92f
    const val OVAL_ASPECT = 0.84f

    /** The most of the oval's height a stone may take: it rests in it, bare, never past its rim. */
    const val STONE_IN_OVAL = 0.95f

    /** The box's soft drop shadow, static: blur, fall, and its black's opacity by scheme. */
    val SHADOW_RADIUS = 6.dp
    val SHADOW_Y = 3.dp
    const val SHADOW_OPACITY_DAY = 0.14f
    const val SHADOW_OPACITY_NIGHT = 0.45f

    /** Labels stop growing at this font scale (iOS: xxxLarge); values keep growing. */
    const val LABEL_MAX_FONT_SCALE = 1.35f

    /** From this font scale the curves and figures stand under the words (iOS: the accessibility sizes). */
    const val FIGURES_UNDER_AT_FONT_SCALE = 1.5f

    /** The stone's cell spans both top rows and the gap between them. */
    val STONE_CELL_HEIGHT: Dp = ROW_HEIGHT * 2 + GAP

    /** Each size's share of the largest fit in the oval: the shape says the size, so even a small stone fills most of its hollow. */
    fun sizeShare(size: ValenceSizeGroup): Float =
        when (size) {
            ValenceSizeGroup.SMALL -> 0.58f
            ValenceSizeGroup.MEDIUM -> 0.72f
            ValenceSizeGroup.LARGE -> 1f
        }

    fun boxWidth(maxWidth: Dp): Dp = CardLayout.cardWidth(maxWidth)

    /** Two equal columns between three gaps (the box's two sides and the middle). */
    fun column(boxWidth: Dp): Dp = (boxWidth - GAP * 3) / 2

    /** The stone's oval hollow, centred in its cell: wider than tall. */
    fun oval(column: Dp): DpSize {
        val width = column * OVAL_SHARE
        return DpSize(width, width * OVAL_ASPECT)
    }

    /** A stone's shape at the held card's size: a large one [CardLayout.HELD_STONE_WIDTH] wide, the others in the Spine's proportions. */
    fun heldStoneSize(size: ValenceSizeGroup): DpSize {
        val widths = StoneGeometry.FIGURE_WIDTH_DP
        val width = CardLayout.HELD_STONE_WIDTH * (widths.getValue(size) / widths.getValue(ValenceSizeGroup.LARGE))
        return DpSize(width, width / PebbleOutlineGeometry.aspectRatio(size))
    }

    /**
     * The stone in its oval, bare: each shape fitted to the oval's rest box ([STONE_IN_OVAL] of its height,
     * [LARGE_STONE_SHARE] of the column wide), then taken down to its size's [sizeShare], so no stone runs out of its hollow,
     * then to a whole dp on its longest side, as its picture is asked for.
     */
    fun stoneSize(
        size: ValenceSizeGroup,
        column: Dp,
    ): DpSize {
        val shape = heldStoneSize(size)
        val widthFit = column * LARGE_STONE_SHARE / shape.width
        val heightFit = oval(column).height * STONE_IN_OVAL / shape.height
        val fit = minOf(widthFit, heightFit) * sizeShare(size)
        val longest = floor(max(shape.width.value, shape.height.value) * fit).coerceAtLeast(1f)
        val width = StoneGeometry.widthFor(size, longest.dp)
        return DpSize(width, width / PebbleOutlineGeometry.aspectRatio(size))
    }
}
