// Written by `npm run generate --workspace=@pbbls/cloth`. Never edit it.
package app.pbbls.android.core.common.cloth

/** The cotton of the bands and tongues, by day or by night. A colour is red, green and blue from 0 to 255. */
class ClothColours(
    val dark: List<Int>,
    val light: List<Int>,
    val thread: List<Int>,
    /** The share of the thread's colour that sews the names. */
    val names: Double,
    val hem: List<Int>,
    /** The month card's paper, which the sand is worked out against. */
    val paper: List<Int>,
)

/** The three threads of a patch, each red, green and blue from 0 to 255. */
class ThreadColours(
    val cloth: List<Int>,
    val border: List<Int>,
    val drawing: List<Int>,
)

/** A stitch on cotton: what the shader reads, the points from one to the next, and the share of the thread's radius. */
class StitchRule(
    val code: Int,
    val length: Double,
    val width: Double,
)

/** One end of the tongue, in points. */
class TongueSize(
    val width: Double,
    val height: Double,
    val cut: Double,
    val patchRadius: Double,
    val patchCentre: Double,
    val nameTop: Double,
)

/** What the cloth engine's data holds that Kotlin needs. Lengths are points. */
object ClothData {
    /** Changes with everything a cloth is drawn from. */
    const val ENGINE_VERSION: String = "5cabe73b2300"

    /** Drawings and names in one column. */
    const val MAX_MARKS: Int = 8

    /** Colours of thread along a scallop. */
    const val MAX_SCALLOP: Int = 4

    /** Stones in one row of the sand's texture. */
    const val STONES_A_ROW: Int = 64

    /** Steps of the table of a patch's edge. */
    const val OUTLINE_STEPS: Int = 1440

    val DAY: ClothColours =
        ClothColours(
            dark = listOf(233, 223, 203),
            light = listOf(248, 241, 227),
            thread = listOf(82, 104, 150),
            names = 0.72,
            hem = listOf(206, 190, 160),
            paper = listOf(255, 255, 255),
        )

    val NIGHT: ClothColours =
        ClothColours(
            dark = listOf(44, 43, 46),
            light = listOf(68, 67, 71),
            thread = listOf(232, 221, 200),
            names = 1.0,
            hem = listOf(128, 125, 124),
            paper = listOf(27, 27, 30),
        )

    /** The sets of three threads a patch is sewn with. */
    val THREAD_SETS: Map<PatchThreads, ThreadColours> =
        mapOf(
            PatchThreads.GARANCE to ThreadColours(listOf(152, 54, 46), listOf(238, 224, 198), listOf(247, 240, 224)),
            PatchThreads.SAPIN to ThreadColours(listOf(44, 76, 64), listOf(216, 172, 88), listOf(245, 238, 219)),
            PatchThreads.NUIT to ThreadColours(listOf(40, 53, 86), listOf(218, 150, 96), listOf(245, 238, 219)),
            PatchThreads.OCRE to ThreadColours(listOf(210, 156, 70), listOf(70, 48, 38), listOf(60, 42, 36)),
            PatchThreads.PRUNE to ThreadColours(listOf(98, 58, 86), listOf(228, 172, 152), listOf(246, 230, 214)),
            PatchThreads.ECRU to ThreadColours(listOf(241, 232, 211), listOf(40, 53, 86), listOf(152, 54, 46)),
            PatchThreads.CIEL to ThreadColours(listOf(134, 166, 182), listOf(246, 239, 222), listOf(36, 50, 76)),
            PatchThreads.ROSE to ThreadColours(listOf(230, 180, 172), listOf(122, 50, 62), listOf(122, 50, 62)),
            PatchThreads.ENCRE to ThreadColours(listOf(44, 42, 46), listOf(198, 96, 68), listOf(234, 204, 156)),
        )

    /** How a name is sewn. */
    object Name {
        const val SIZE: Double = 17.0
        const val SPACING: Double = 0.35
        const val PEN: Double = 0.72
    }

    /** How a name is written with the font. */
    object Lettering {
        const val WEIGHT: Int = 500
        const val SIZE: Double = 17.0
        const val SPACING: Double = -0.15
        const val STROKE: Double = 0.1
        const val STRIP: Double = 26.0
        const val BASELINE: Double = 18.0
        const val MARGIN: Double = 1.0
        const val WIDEST: Double = 120.0
    }

    /** The stitches a drawing on cotton can be sewn in. */
    val STITCHES: Map<ClothStitch, StitchRule> =
        mapOf(
            ClothStitch.BACK to StitchRule(0, 5.2, 0.95),
            ClothStitch.STEM to StitchRule(1, 3.3, 1.05),
            ClothStitch.SATIN to StitchRule(2, 1.02, 1.35),
        )

    /** The fine stem stitch of a sewn name. */
    const val NAME_STITCH_CODE: Int = 3
    const val NAME_STITCH_LENGTH: Double = 1.9

    val TONGUES: Map<TongueEnd, TongueSize> =
        mapOf(
            TongueEnd.ROUND to
                TongueSize(
                    width = 172.0,
                    height = 250.0,
                    cut = 0.0,
                    patchRadius = 60.0,
                    patchCentre = 162.0,
                    nameTop = 268.0,
                ),
            TongueEnd.SPLIT to
                TongueSize(
                    width = 164.0,
                    height = 282.0,
                    cut = 36.0,
                    patchRadius = 60.0,
                    patchCentre = 158.0,
                    nameTop = 296.0,
                ),
        )
}
