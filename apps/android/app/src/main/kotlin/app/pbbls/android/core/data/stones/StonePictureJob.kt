package app.pbbls.android.core.data.stones

import app.pbbls.android.core.common.stones.StoneData
import app.pbbls.android.core.common.stones.StoneInputs
import app.pbbls.android.core.common.stones.emotionsOf
import java.io.DataOutputStream

/** Names every kept picture. Raise the number when the renderer changes what it makes: the engine only counts its own files. */
const val PICTURE_VERSION = "${StoneData.ENGINE_VERSION}.1"

/** Beyond three pixels per dp nobody sees the difference, and the cost goes on growing. */
private const val MAX_DENSITY = 3f

/** `densityOf` of the web's `picture-key.ts`: between 1 and 3, to two decimals. */
private fun pictureDensity(ratio: Float): Float = if (ratio.isNaN()) 1f else (roundHalfUp(ratio * 100.0) / 100f).coerceIn(1f, MAX_DENSITY)

/**
 * One picture to draw: a pebble, at a size, for a screen and a theme. Draw it at this [density], not the screen's: it is
 * the one the [key] names.
 */
class StonePictureJob(
    val inputs: StoneInputs,
    density: Float,
    val night: Boolean,
) {
    val density: Float = pictureDensity(density)

    /** Names the picture: everything it depends on. Slow enough on a dense drawing to keep out of composition. */
    val key: String by lazy {
        sha256Of {
            writeStone()
            writeInt(inputs.displayed)
            writeFloat(this@StonePictureJob.density)
        }
    }

    /** Names the stone at any size: a picture of another size can stand in while this one is drawn. */
    val face: String by lazy { sha256Of { writeStone() } }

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
