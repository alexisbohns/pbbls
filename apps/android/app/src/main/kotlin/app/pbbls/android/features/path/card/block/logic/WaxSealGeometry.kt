package app.pbbls.android.features.path.card.block.logic

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import app.pbbls.android.features.path.objects.forms.SplitMix64
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * A wax seal's poured edge (port of iOS `WaxSealGeometry`): [LOBES] radii in `[INNER r, r]`, one per spoke, from a
 * seeded generator, so each domain keeps its own seal on every device and run. The spokes lean up to [LEAN] of their
 * spacing off even, from a second stream of the same seed, so the edge pours rather than turns. The outline is a smooth
 * closed curve through the spokes' midpoints, each spoke's tip its control point.
 */
internal object WaxSealGeometry {
    const val LOBES = 11

    /** The shortest radius, as a share of the longest. */
    const val INNER = 0.9f

    /** How far a spoke may lean off its even angle, as a share of the spacing. */
    const val LEAN = 0.3

    /** The second stream's seed is the first's, flipped by this: it does not fit a `Long` literal. */
    private const val LEAN_STREAM = 0xA5A5_A5A5_A5A5_A5A5uL

    fun radii(
        seed: Long,
        radius: Float,
    ): List<Float> {
        val random = SplitMix64(seed.toULong())
        return List(LOBES) { radius * (INNER + (1f - INNER) * random.nextUnit().toFloat()) }
    }

    fun outline(
        seed: Long,
        rect: Rect,
    ): Path {
        val centre = rect.center
        val leans = SplitMix64(seed.toULong() xor LEAN_STREAM)
        val spacing = 2 * PI / LOBES
        val tips =
            radii(seed, min(rect.width, rect.height) / 2f).mapIndexed { index, radius ->
                val lean = (2 * leans.nextUnit() - 1) * LEAN * spacing
                val angle = spacing * index + lean - PI / 2
                centre + Offset(radius * cos(angle).toFloat(), radius * sin(angle).toFloat())
            }

        fun middle(
            first: Offset,
            second: Offset,
        ): Offset = (first + second) / 2f

        return Path().apply {
            val start = middle(tips.last(), tips.first())
            moveTo(start.x, start.y)
            tips.forEachIndexed { index, tip ->
                val end = middle(tip, tips[(index + 1) % tips.size])
                quadraticTo(tip.x, tip.y, end.x, end.y)
            }
            close()
        }
    }
}
