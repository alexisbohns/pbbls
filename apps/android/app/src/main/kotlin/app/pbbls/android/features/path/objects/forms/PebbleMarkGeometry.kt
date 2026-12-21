package app.pbbls.android.features.path.objects.forms

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.ui.render.PebbleOutlineGeometry
import app.pbbls.android.features.path.card.CardLayout
import app.pbbls.android.features.path.card.logic.PostmarkNoise
import kotlin.math.PI

/**
 * What the pebble's printed forms (the ink stamp, the postmark) and the laid stone share (port of iOS
 * `PebbleMarkGeometry`): the stone's own frame by valence, and the wear a stamp takes. The silhouette itself, the
 * glyph's carving and the three recipes by polarity are the seal's (`StoneSeal`), as on every other stone print.
 */
object PebbleMarkGeometry {
    /** The mark's frame at [width]: the outline's own aspect for the valence's size. */
    fun frame(
        width: Dp,
        valence: Valence,
    ): DpSize = DpSize(width, width / PebbleOutlineGeometry.aspectRatio(valence.sizeGroup))

    /**
     * The ink's texture reuses [PostmarkNoise] under a few fixed seeds, so a Path of many moments holds at most four
     * 64 KiB images, never one per moment.
     */
    val NOISE_SEEDS: List<Long> = listOf(0x5354_414D_5001L, 0x5354_414D_5002L, 0x5354_414D_5003L, 0x5354_414D_5004L)

    /** The noise seed for a moment's [seed], from the fixed four. */
    fun noiseSeed(seed: Long): Long = NOISE_SEEDS[Math.floorMod(seed and SEED_MASK, NOISE_SEEDS.size.toLong()).toInt()]

    /** How much ink the light side loses (the far end of the pressure gradient). */
    const val PRESSURE_LOSS = 0.25f

    internal const val SEED_MASK = 0xFFFF_FFFFL
}

/**
 * How the wear lies on one mark, from the moment's other bits, so two moments sharing a noise seed still wear
 * differently. The seed is read as 32 bits, as iOS's `UInt32`.
 */
@Immutable
class PebbleMarkWear(
    seed: Long,
) {
    private val bits = seed and PebbleMarkGeometry.SEED_MASK

    /** Quarter turns of the noise, 0…3, and whether it is mirrored. */
    val quarterTurns: Int = ((bits shr 2) % 4).toInt()
    val mirrored: Boolean = (bits shr 4) and 1L == 1L

    /** Which quarter of the noise, drawn at twice the mark's size, lies on it: the blotches. */
    val quadrant: Int = ((bits shr 5) % 4).toInt()

    /** The side the stamp was pressed less on, as an angle in radians: the ink thins toward it. */
    val light: Float = ((bits shr 8) % 360).toFloat() * (PI.toFloat() / 180f)
}

/**
 * The postmark noise as white pixels carrying its alpha, one image per fixed seed, made when first asked for and kept
 * (at most four). White because the marks are multiplied into their paper: white is what the cut leaves.
 */
internal object PebbleMarkNoise {
    private val images = HashMap<Long, ImageBitmap>()

    fun image(seed: Long): ImageBitmap =
        synchronized(images) {
            images.getOrPut(PebbleMarkGeometry.noiseSeed(seed)) {
                val side = CardLayout.NOISE_SIZE_PX
                val alphas = PostmarkNoise.alphas(side, PebbleMarkGeometry.noiseSeed(seed))
                val pixels = IntArray(alphas.size) { (alphas[it] shl 24) or 0xFFFFFF }
                Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888).asImageBitmap()
            }
        }
}
