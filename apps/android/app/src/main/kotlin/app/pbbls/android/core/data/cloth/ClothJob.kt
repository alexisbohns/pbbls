package app.pbbls.android.core.data.cloth

import android.graphics.Bitmap
import app.pbbls.android.core.common.cloth.ClothBand
import app.pbbls.android.core.common.cloth.ClothData
import app.pbbls.android.core.common.cloth.ClothPatch
import app.pbbls.android.core.common.cloth.ClothPiece
import app.pbbls.android.core.common.cloth.ClothSand
import app.pbbls.android.core.common.cloth.ClothTongue
import app.pbbls.android.core.common.stones.SignStroke
import app.pbbls.android.core.data.stones.sha256Of
import app.pbbls.android.core.data.stones.writeText
import java.io.DataOutputStream
import java.util.Objects

/** Names every kept picture. Raise the number when Android's own drawing changes: the engine only counts its own files. */
const val CLOTH_PICTURE_VERSION = "${ClothData.ENGINE_VERSION}.1"

/** Past this no eye sees more, and the working textures grow with its square. */
private const val MAX_DENSITY = 3f

/**
 * One picture to draw: a piece of cloth, for a screen and a theme. Draw it at this [density], not the screen's: it is
 * the one the [key] names.
 *
 * Jobs made from the same values are equal. That is cheap enough for composition, which the [key] is not.
 */
class ClothJob(
    val piece: ClothPiece,
    density: Float,
    val night: Boolean,
) {
    /** Real pixels in a point, above 0 and 3 at most. */
    val density: Float = if (density > 0f) density.coerceAtMost(MAX_DENSITY) else 1f

    /** Names the picture on the device: everything it depends on. Too slow to work out in composition. */
    val key: String by lazy {
        sha256Of {
            writeText(CLOTH_PICTURE_VERSION)
            writePiece(piece)
            writeFloat(this@ClothJob.density)
            writeBoolean(night)
        }
    }

    override fun equals(other: Any?): Boolean =
        other is ClothJob && piece == other.piece && density == other.density && night == other.night

    override fun hashCode(): Int = Objects.hash(piece, density, night)
}

/** Draws cloth, one picture at a time. It holds a GL context until it is closed. */
interface ClothPainting {
    /** The picture of [job], premultiplied, in real pixels. */
    suspend fun paint(job: ClothJob): Bitmap

    /** Builds what the first picture of cotton or sand waits for, and draws nothing. */
    suspend fun prepare()

    suspend fun close()
}

fun interface ClothStudios {
    suspend fun open(): ClothPainting
}

/** Every field of the piece. Lists carry their size and missing values a mark, so that no two pieces write the same. */
private fun DataOutputStream.writePiece(piece: ClothPiece) {
    when (piece) {
        is ClothBand -> {
            writeText("band")
            writeDouble(piece.width)
            writeDouble(piece.height)
            writeDouble(piece.centre)
            writeBoolean(piece.ends)
            writeList(piece.marks) { mark ->
                writeDouble(mark.x)
                writeDouble(mark.side)
                writeText(mark.stitch.slug)
                writeStrokes(mark.strokes)
            }
            writeBoolean(piece.names != null)
            piece.names?.let { strip ->
                writeDouble(strip.top)
                writeDouble(strip.height)
                writeList(strip.texts) { name ->
                    writeText(name.text)
                    writeDouble(name.x)
                    writeDouble(name.size)
                }
            }
        }
        is ClothTongue -> {
            writeText("tongue")
            writeText(piece.end.slug)
        }
        is ClothPatch -> {
            writeText("patch")
            writeDouble(piece.radius)
            writeText(piece.shape.slug)
            writeText(piece.threads.slug)
            writeText(piece.ground.slug)
            writeInt(piece.stitching)
            writeBoolean(piece.scallop != null)
            piece.scallop?.let { colours -> writeList(colours) { colour -> writeList(colour) { writeInt(it) } } }
            writeStrokes(piece.strokes)
        }
        is ClothSand -> {
            writeText("sand")
            writeDouble(piece.side)
            writeList(piece.pebbles) {
                writeInt(it.day)
                writeInt(it.intensity)
            }
        }
    }
}

private fun DataOutputStream.writeStrokes(strokes: List<SignStroke>?) {
    writeBoolean(strokes != null)
    strokes?.let { drawn ->
        writeList(drawn) {
            writeText(it.d)
            writeDouble(it.width)
        }
    }
}

private fun <T> DataOutputStream.writeList(
    items: List<T>,
    write: DataOutputStream.(T) -> Unit,
) {
    writeInt(items.size)
    items.forEach { write(it) }
}
