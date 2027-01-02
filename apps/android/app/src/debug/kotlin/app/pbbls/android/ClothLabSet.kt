package app.pbbls.android

import android.content.Context
import app.pbbls.android.core.common.cloth.ClothBand
import app.pbbls.android.core.common.cloth.ClothData
import app.pbbls.android.core.common.cloth.ClothMark
import app.pbbls.android.core.common.cloth.ClothName
import app.pbbls.android.core.common.cloth.ClothPatch
import app.pbbls.android.core.common.cloth.ClothPiece
import app.pbbls.android.core.common.cloth.ClothSand
import app.pbbls.android.core.common.cloth.ClothStitch
import app.pbbls.android.core.common.cloth.ClothStrip
import app.pbbls.android.core.common.cloth.ClothTongue
import app.pbbls.android.core.common.cloth.PatchGround
import app.pbbls.android.core.common.cloth.PatchShape
import app.pbbls.android.core.common.cloth.PatchThreads
import app.pbbls.android.core.common.cloth.RingPebble
import app.pbbls.android.core.common.cloth.TongueEnd
import app.pbbls.android.core.common.stones.SignStroke
import app.pbbls.android.core.data.cloth.ClothLetters
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.ceil

/** The paper a picture is looked at on. The pictures themselves are kept clear. */
internal enum class ClothPaper { DAY, NIGHT, WALLPAPER_DAY, WALLPAPER_NIGHT }

internal enum class ClothLabPage(
    val title: String,
) {
    BANDS("Bands"),
    HARD("Hard drawings"),
    SAND("Sand"),
    PATCHES("Patches"),
    TONGUES("Tongues"),
    COVER("Cover"),
}

internal class ClothLabPicture(
    val page: ClothLabPage,
    /** Also the file's name, after its number. */
    val name: String,
    val piece: ClothPiece,
    val night: Boolean,
    val paper: ClothPaper = if (night) ClothPaper.NIGHT else ClothPaper.DAY,
    /** A patch laid over the piece, its middle [patchAt] points under the cloth's top: tongues alone. */
    val patch: ClothPatch? = null,
    val patchAt: Double = 0.0,
)

/** Someone on a band. Without a drawing, the cloth there is bare. */
private class Someone(
    val name: String,
    val drawing: String?,
    val stitch: ClothStitch = ClothStitch.BACK,
)

/** The empty room around a piece of cotton, in points: the planner's own. */
internal const val CLOTH_LAB_PAD = 12.0

private const val END = 26.0
private const val SCREEN = 393.0

/** Room around a drawing that its person takes when their name is shorter. */
private const val BESIDE = 14.0

/**
 * What the lab draws, from the package's own drawings and months (`golden/inputs.json`), as its
 * `scripts/pictures-set.ts` and the iPhone's bench put them together.
 */
internal class ClothLabSet(
    context: Context,
) {
    private val letters = ClothLetters(context)
    private val inputs = JSONObject(context.assets.open("inputs.json").use { it.readBytes().decodeToString() })

    private fun strokes(array: JSONArray): List<SignStroke> =
        List(array.length()) { i ->
            val stroke = array.getJSONObject(i)
            SignStroke(stroke.getString("d"), stroke.getDouble("width"))
        }

    fun drawing(name: String): List<SignStroke> {
        val group = if (inputs.getJSONObject("people").has(name)) "people" else "hard"
        return strokes(inputs.getJSONObject(group).getJSONArray(name))
    }

    private val hard: List<String> =
        inputs
            .getJSONObject("hard")
            .keys()
            .asSequence()
            .toList()

    fun sand(month: String): ClothSand {
        val pebbles = inputs.getJSONObject("months").getJSONObject(month).getJSONArray("pebbles")
        return ClothSand(
            ClothSand.MONTH_SIDE,
            List(pebbles.length()) {
                val pebble = pebbles.getJSONObject(it)
                RingPebble(pebble.getInt("day"), pebble.getInt("intensity"))
            },
        )
    }

    private fun patch(
        radius: Double = 54.0,
        shape: PatchShape = PatchShape.PENTAGON,
        threads: PatchThreads = PatchThreads.GARANCE,
        ground: PatchGround = PatchGround.RAYS,
        stitching: Int = 4,
        scallop: List<List<Int>>? = null,
        of: String? = "toi",
    ) = ClothPatch(radius, shape, threads, ground, stitching, scallop, of?.let(::drawing))

    /** People side by side, their width coming from their names unless it is given. */
    private fun band(
        people: List<Someone>,
        height: Double,
        centre: Double,
        side: Double,
        gap: Double,
        names: Double?,
        ends: Boolean = false,
        width: Double? = null,
    ): ClothBand {
        val size = ClothData.Lettering.SIZE
        val sewn = people.map { letters.sewn(it.name, size, ClothData.Lettering.WIDEST) }
        val slots = sewn.map { maxOf(side + BESIDE, letters.width(it, size)) }
        val long = slots.sum() + gap * (people.size - 1)
        val whole = width ?: maxOf(SCREEN, ceil(long + 2 * END))
        var left = (whole - long) / 2
        val middles =
            slots.map { slot ->
                val middle = left + slot / 2
                left += slot + gap
                middle
            }
        return ClothBand(
            width = whole,
            height = height,
            centre = centre,
            ends = ends,
            marks = people.mapIndexed { i, who -> ClothMark(middles[i], side, who.drawing?.let(::drawing), who.stitch) },
            names =
                names?.let { top ->
                    ClothStrip(top, ClothData.Lettering.STRIP, sewn.mapIndexed { i, text -> ClothName(text, middles[i], size) })
                },
        )
    }

    /** The trial's band: one stitch, or each in turn. */
    private fun trial(stitch: ClothStitch?): ClothBand {
        val turn = ClothStitch.entries
        val people =
            listOf("Mara" to "mara", "Alexandre" to "elio", "Grand-Maman" to "jules", "Elio" to "toi")
                .mapIndexed { i, (name, who) -> Someone(name, who, stitch ?: turn[i % turn.size]) }
        return band(people, height = 150.0, centre = 84.0, side = 48.0, gap = 26.0, names = 114.0)
    }

    /** The month's cover: five people, the most it has, all in back stitch. */
    fun cover(): ClothBand =
        band(
            listOf("Mara" to "mara", "Elio" to "elio", "Jules" to "jules", "Béa" to "bea", "Bruno" to "bruno")
                .map { (name, who) -> Someone(name, who) },
            height = 112.0,
            centre = 43.0,
            side = 52.0,
            gap = 14.0,
            names = 73.0,
            ends = true,
            width = 367.0,
        )

    private fun twelve(): ClothBand {
        val people =
            listOf(
                "Alexandre" to "hugo",
                "Mara" to "mara",
                "Grand-Maman" to "dora",
                "Elio" to "elio",
                "Béa" to "bea",
                "Bruno" to "bruno",
                "Jules" to "jules",
                "Inès" to "ines",
                "Maximilienne" to "hugo",
                "Zoé" to "dora",
                "Bartholomé" to "elio",
                "Marguerite" to "bruno",
            ).map { (name, who) -> Someone(name, who) }
        return band(people, height = 146.0, centre = 76.0, side = 54.0, gap = 26.0, names = 108.0)
    }

    /** Names that put the alphabet to the test, and some it leaves to the font. */
    private fun names(): ClothBand {
        val who = listOf("mara", "elio", "jules", "toi", "bea", "bruno")
        val people =
            listOf(
                "Zoé",
                "Øystein",
                "Łukasz",
                "Nguyễn Ánh",
                "Ελένη",
                "Юлія",
                "Françoise",
                "👨‍👩‍👧 Ana",
                "李娜",
                "محمد",
                "Z̤͔̀́̂̃̄̅̆̇oé",
                "Marie-Antoinette Bartholomé",
            ).mapIndexed { i, name -> Someone(name, who[i % who.size]) }
        return band(people, height = 150.0, centre = 84.0, side = 48.0, gap = 26.0, names = 114.0)
    }

    fun pictures(): List<ClothLabPicture> = bands() + hardDrawings() + sands() + patches() + tongues()

    private fun bands(): List<ClothLabPicture> =
        listOf(false, true).flatMap { night ->
            val moment = if (night) "night" else "day"
            val stitched = listOf(null to "mixed") + ClothStitch.entries.map { it to it.slug }
            stitched.map { (stitch, name) ->
                ClothLabPicture(ClothLabPage.BANDS, "band-$name-$moment", trial(stitch), night)
            } +
                ClothLabPicture(ClothLabPage.BANDS, "band-cover-$moment", cover(), night) +
                ClothLabPicture(ClothLabPage.BANDS, "band-twelve-$moment", twelve(), night) +
                ClothLabPicture(ClothLabPage.BANDS, "band-names-$moment", names(), night)
        }

    private fun hardDrawings(): List<ClothLabPicture> =
        listOf(false, true).flatMap { night ->
            ClothStitch.entries.map { stitch ->
                val people = hard.map { Someone("", it, stitch) }
                val piece = band(people, height = 100.0, centre = 50.0, side = 48.0, gap = 16.0, names = null)
                ClothLabPicture(ClothLabPage.HARD, "hard-${stitch.slug}-${if (night) "night" else "day"}", piece, night)
            }
        }

    private fun sands(): List<ClothLabPicture> =
        listOf("leger", "type", "charge").flatMap { month ->
            ClothPaper.entries.map { paper ->
                // The sand is worked out for the brand's paper, and laid on whatever the scheme's is.
                val night = paper == ClothPaper.NIGHT || paper == ClothPaper.WALLPAPER_NIGHT
                val name = "sand-$month-${paper.name.lowercase().replace('_', '-')}"
                ClothLabPicture(ClothLabPage.SAND, name, sand(month), night, paper)
            }
        }

    private fun patches(): List<ClothLabPicture> {
        fun one(
            name: String,
            patch: ClothPatch,
            night: Boolean = false,
        ) = ClothLabPicture(ClothLabPage.PATCHES, "patch-$name", patch, night)
        val hardPatches =
            listOf(
                Triple("trait", PatchShape.ROUND, PatchThreads.SAPIN),
                Triple("point", PatchShape.PEBBLE, PatchThreads.GARANCE),
                Triple("fouillis", PatchShape.PENTAGON, PatchThreads.NUIT),
                Triple("mot", PatchShape.HEXAGON, PatchThreads.OCRE),
                Triple("coin", PatchShape.ROUND, PatchThreads.PRUNE),
                Triple("spirale", PatchShape.SHIELD, PatchThreads.ECRU),
                Triple("long", PatchShape.ROUND, PatchThreads.CIEL),
                Triple("points", PatchShape.PEBBLE, PatchThreads.ROSE),
                Triple("epais", PatchShape.PENTAGON, PatchThreads.ENCRE),
            )
        return (1..4).map { one("stage-$it", patch(stitching = it)) } +
            PatchGround.entries.map { one("ground-${it.slug}", patch(ground = it)) } +
            PatchShape.entries.map { one("shape-${it.slug}", patch(shape = it, stitching = 3, radius = 50.0)) } +
            PatchThreads.entries.map { one("threads-${it.slug}", patch(threads = it)) } +
            hardPatches.map { (of, shape, threads) ->
                one("hard-$of", patch(of = of, shape = shape, threads = threads, stitching = 3, radius = 46.0))
            } +
            one("scallop-duo", patch(radius = 60.0, scallop = DUO)) +
            one("scallop-duo-night", patch(radius = 60.0, scallop = DUO), night = true) +
            one("bare", patch(radius = 30.0, of = null))
    }

    private fun tongues(): List<ClothLabPicture> =
        listOf(false, true).flatMap { night ->
            TongueEnd.entries.map { end ->
                val size = ClothData.TONGUES.getValue(end)
                ClothLabPicture(
                    ClothLabPage.TONGUES,
                    "tongue-${end.slug}-${if (night) "night" else "day"}",
                    ClothTongue(end),
                    night,
                    patch = patch(radius = size.patchRadius, scallop = DUO),
                    patchAt = size.patchCentre,
                )
            }
        }

    private companion object {
        val DUO = listOf(listOf(238, 224, 198), listOf(70, 100, 132))
    }
}

/** A piece in the package's own words (`types.ts`), for the browser to draw the same one. */
internal fun ClothPiece.json(): JSONObject {
    fun strokes(strokes: List<SignStroke>?): Any =
        strokes?.let { drawn -> JSONArray(drawn.map { JSONObject().put("d", it.d).put("width", it.width) }) } ?: JSONObject.NULL
    return when (this) {
        is ClothBand ->
            JSONObject()
                .put("kind", "band")
                .put("width", width)
                .put("height", height)
                .put("centre", centre)
                .put("ends", ends)
                .put(
                    "marks",
                    JSONArray(
                        marks.map {
                            JSONObject()
                                .put(
                                    "x",
                                    it.x,
                                ).put("side", it.side)
                                .put("stitch", it.stitch.slug)
                                .put("strokes", strokes(it.strokes))
                        },
                    ),
                ).put(
                    "names",
                    names?.let { strip ->
                        JSONObject()
                            .put("top", strip.top)
                            .put("height", strip.height)
                            .put(
                                "texts",
                                JSONArray(strip.texts.map { JSONObject().put("text", it.text).put("x", it.x).put("size", it.size) }),
                            )
                    } ?: JSONObject.NULL,
                )
        is ClothTongue -> JSONObject().put("kind", "tongue").put("end", end.slug)
        is ClothPatch ->
            JSONObject()
                .put("kind", "patch")
                .put("radius", radius)
                .put("shape", shape.slug)
                .put("threads", threads.slug)
                .put("ground", ground.slug)
                .put("stitching", stitching)
                .put("scallop", scallop?.let { colours -> JSONArray(colours.map { JSONArray(it) }) } ?: JSONObject.NULL)
                .put("strokes", strokes(strokes))
        is ClothSand ->
            JSONObject()
                .put("kind", "sand")
                .put("side", side)
                .put("pebbles", JSONArray(pebbles.map { JSONObject().put("day", it.day).put("intensity", it.intensity) }))
    }
}
