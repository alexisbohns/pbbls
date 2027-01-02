package app.pbbls.android.core.common.cloth

/*
 * Everything a drawing needs, worked out before any pixel: `Plan` of `packages/cloth/src/plan.ts`. Unlike what is asked
 * ([ClothPiece]), a plan speaks in pixels as well as in points, and each value says which:
 *
 * - points are dp, the units of the piece;
 * - real pixels are those of the finished picture, at `density` pixels in a point;
 * - drawn pixels are those the passes draw: twice as many each way for cloth (each real pixel is then the mean of
 *   four), and the real ones for the sand.
 */

/** Which passes draw it. Cotton and patches are drawn into two targets, then lit; the sand has the one pass. */
enum class ClothMaterial(
    val slug: String,
) {
    COTTON("cotton"),
    PATCH("patch"),
    SAND("sand"),
}

/**
 * One uniform of a column, by its name in the shaders. A single number is an array of one, and an array of vectors is
 * flat. Whether it is a whole number is the shader's to say.
 */
class ClothUniform(
    val name: String,
    val values: DoubleArray,
)

/** A part of the picture, drawn on its own so that its textures fit in memory. Columns lie side by side. */
class ClothColumn(
    /** Its left edge and width in the picture, in real pixels. */
    val x: Int,
    val width: Int,
    /** Its left edge, width and height as it is drawn, with what it shares with its neighbours, in drawn pixels. */
    val drawnX: Int,
    val drawnWidth: Int,
    val drawnHeight: Int,
    /** The part of the names this column reads, or none without names. */
    val letters: LetterSlice?,
    val uniforms: List<ClothUniform>,
)

/**
 * A rectangle of the picture at its drawn size, in drawn pixels: a place in the band, in points, falls at
 * `(place + pad) * perPoint - (x, y)`.
 */
class LetterSlice(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
)

/** A texture of four floats a texel. [width] and [height] are in texels; what they hold is in points. */
class ClothTable(
    val width: Int,
    val height: Int,
    val floats: FloatArray,
)

class ClothPlan(
    val material: ClothMaterial,
    /** The picture, in real pixels, the room around the cloth included. */
    val width: Int,
    val height: Int,
    /** The empty room around the cloth, in points. */
    val pad: Double,
    /** Drawn pixels in a point: twice the density for cloth, the density for the sand. */
    val perPoint: Double,
    val columns: List<ClothColumn>,
    /**
     * The texture `tThread`. For cloth, two rows a mark: its segments' ends, then the way along them. For the sand, one
     * texel a stone (x, y, radius, intensity). Null when there is nothing in it.
     */
    val thread: ClothTable?,
    /**
     * The texture `tOutline`, one row of [ClothData.OUTLINE_STEPS] + 1 texels, four floats each: the edge of a patch.
     * Null for the others.
     */
    val outline: FloatArray?,
    /** The places, among the strip's `texts`, of the names left to write with the font: a sign is missing. */
    val unsewn: List<Int>,
)
