package app.pbbls.android.core.data.stones

import app.pbbls.android.core.common.stones.StoneData
import app.pbbls.android.core.common.stones.StoneInputs
import app.pbbls.android.core.common.stones.emotionsOf
import java.io.DataOutputStream
import java.util.Objects

/** Names every kept picture. Raise the number when the renderer changes what it makes: the engine only counts its own files. */
const val PICTURE_VERSION = "${StoneData.ENGINE_VERSION}.1"

/** Beyond three pixels per dp nobody sees the difference, and the cost goes on growing. */
private const val MAX_DENSITY = 3f

/** `densityOf` of the web's `picture-key.ts`: between 1 and 3, to two decimals. */
private fun pictureDensity(ratio: Float): Float = if (ratio.isNaN()) 1f else (roundHalfUp(ratio * 100.0) / 100f).coerceIn(1f, MAX_DENSITY)

/** A stone at any size: its inputs, but for the size it is shown at. */
data class StoneFace(
    private val atNoSize: StoneInputs,
    private val night: Boolean,
)

/**
 * One picture to draw: a pebble, at a size, for a screen and a theme. Draw it at this [density], not the screen's: it is
 * the one the [key] names.
 *
 * Jobs made from the same values are equal. That is cheap enough for composition, which the [key] is not.
 */
class StonePictureJob(
    val inputs: StoneInputs,
    density: Float,
    val night: Boolean,
) {
    val density: Float = pictureDensity(density)

    /** The same for another size of this stone: that picture can stand in while this one is drawn. */
    val face = StoneFace(inputs.copy(displayed = 0), night)

    /** Names the picture on the device: everything it depends on. Slow enough on a dense drawing to keep out of composition. */
    val key: String by lazy {
        sha256Of {
            writeStone()
            writeInt(inputs.displayed)
            writeFloat(this@StonePictureJob.density)
        }
    }

    override fun equals(other: Any?): Boolean =
        other is StonePictureJob && inputs == other.inputs && density == other.density && night == other.night

    override fun hashCode(): Int = Objects.hash(inputs, density, night)

    private fun DataOutputStream.writeStone() {
        writeText(PICTURE_VERSION)
        writeText(inputs.pebbleId.lowercase())
        writeInt(inputs.positiveness)
        writeInt(inputs.intensity)
        val emotions = emotionsOf(inputs.families)
        writeInt(emotions.size)
        emotions.forEach { writeText(it.slug) }
        writeInt(inputs.strokes.size)
        inputs.strokes.forEach {
            writeText(it.d)
            writeDouble(it.width)
        }
        writeBoolean(night)
    }
}
