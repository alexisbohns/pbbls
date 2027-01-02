package app.pbbls.android.core.common.cloth

import app.pbbls.android.core.common.stones.SignStroke

/*
 * What can be asked of the cloth engine: `types.ts` of `packages/cloth`. Lengths are points, which are dp here, never
 * pixels. The slugs are the package's own words.
 */

/** Back stitch, stem stitch, satin stitch. */
enum class ClothStitch(
    val slug: String,
) {
    BACK("back"),
    STEM("stem"),
    SATIN("satin"),
}

/** The end of the tongue that hangs on a profile. */
enum class TongueEnd(
    val slug: String,
) {
    ROUND("round"),
    SPLIT("split"),
}

enum class PatchShape(
    val slug: String,
) {
    ROUND("round"),
    PEBBLE("pebble"),
    PENTAGON("pentagon"),
    HEXAGON("hexagon"),
    SHIELD("shield"),
}

/** The set of three threads a patch is sewn with, see [ClothData.THREAD_SETS]. */
enum class PatchThreads(
    val slug: String,
) {
    GARANCE("garance"),
    SAPIN("sapin"),
    NUIT("nuit"),
    OCRE("ocre"),
    PRUNE("prune"),
    ECRU("ecru"),
    CIEL("ciel"),
    ROSE("rose"),
    ENCRE("encre"),
}

/** The pattern of a patch's ground. */
enum class PatchGround(
    val slug: String,
) {
    RAYS("rays"),
    PLAIN("plain"),
    CHEVRONS("chevrons"),
    WAVES("waves"),
}

/** A piece of cloth. Two are equal when they are the same cloth: pieces name the pictures that are kept. */
sealed interface ClothPiece

/** A band with its people. */
data class ClothBand(
    /** In points, without the room around the cloth, as every length here. */
    val width: Double,
    val height: Double,
    /** The height of the drawings' middle, in points from the band's top. */
    val centre: Double,
    /** The cloth folds out of sight at both ends (the cover); otherwise it runs past the picture. */
    val ends: Boolean,
    val marks: List<ClothMark>,
    /** Null without names. */
    val names: ClothStrip?,
) : ClothPiece

/** Someone's drawing on a band. */
data class ClothMark(
    /** Its middle, in points from the band's left. */
    val x: Double,
    /** The side of the square it is sewn in, in points. */
    val side: Double,
    /** Null: bare cloth, a patch goes there. Path data is in the drawing's own units. */
    val strokes: List<SignStroke>?,
    val stitch: ClothStitch = ClothStitch.BACK,
)

/** Where a band's names lie. */
data class ClothStrip(
    /** In points from the band's top. */
    val top: Double,
    /** In points. Nothing written with the font shows outside it. */
    val height: Double,
    /** The names to sew, or to write where the engine lacks a sign. Empty: there is nothing to read. */
    val texts: List<ClothName>,
)

data class ClothName(
    val text: String,
    /** Its middle, in points from the band's left. */
    val x: Double,
    /** The size of its letters, in points. */
    val size: Double,
)

data class ClothTongue(
    val end: TongueEnd,
) : ClothPiece

data class ClothPatch(
    /** In points. */
    val radius: Double,
    val shape: PatchShape,
    val threads: PatchThreads,
    val ground: PatchGround,
    /** How far it is sewn: 1 to 4. */
    val stitching: Int,
    /** The colours of the scallop's threads, each red, green and blue from 0 to 255, or no scallop. */
    val scallop: List<List<Int>>?,
    /** Path data in the drawing's own units. */
    val strokes: List<SignStroke>?,
) : ClothPiece

/** A month's sand, with the places of its stones. */
data class ClothSand(
    /** The side of the square, in points. */
    val side: Double,
    val pebbles: List<RingPebble>,
) : ClothPiece {
    companion object {
        /** The side of the month's sand on the cover, in points: the square the ring is described in. */
        const val MONTH_SIDE = 361.0
    }
}

/** A pebble as the ring places it. */
data class RingPebble(
    /** The day of the month, from 1. */
    val day: Int,
    /** 1 to 3. */
    val intensity: Int,
)

/** Where a stone sits: its centre and width, in points in a square of [ClothSand.MONTH_SIDE]. */
data class ClothSeat(
    val x: Double,
    val y: Double,
    val width: Double,
)

/** Names as they can be sewn. */
interface ClothNames {
    /** [name] as the cloth takes it at [size], no wider than [widest]. Both in points. */
    fun sewn(
        name: String,
        size: Double,
        widest: Double,
    ): String

    /** The width of [text] in letters of [size], both in points. */
    fun width(
        text: String,
        size: Double,
    ): Double
}
