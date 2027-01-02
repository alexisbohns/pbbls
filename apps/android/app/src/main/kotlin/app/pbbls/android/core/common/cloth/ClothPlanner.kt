package app.pbbls.android.core.common.cloth

import app.pbbls.android.core.common.stones.SignStroke
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/*
 * Everything a drawing needs, worked out before any pixel: its size, its columns, and what its shaders receive. A port
 * of `plan.ts`. The constants here are the ones that file keeps to itself, which the generator does not copy.
 */

/** Past this no eye sees more, and the working textures grow with its square. */
private const val DENSEST = 3.0

/**
 * The most pixels drawn at once: the working textures of a column are this size, at 16 bytes a pixel. Smaller ones save
 * nothing more: each column has its own passes, which take memory too, and draws again what it shares with the next.
 */
private const val COLUMN_PIXELS = 500_000.0

/** Points a column shares with each neighbour: what the light looks at around a pixel. */
private const val REACH = 4

/** The widest texture every browser and phone can be counted on to have. */
private const val WIDEST = 4096

internal const val COTTON_PAD = 12.0
internal const val PATCH_PAD = 10.0

/** Cloth is drawn this much finer than the picture, then reduced. */
private const val FINER = 2

/** How far around its drawing the cotton is still pulled down by the thread. */
private const val COTTON_REACH = 7.0

/** A drawing on the cloth, in the picture's points. */
private class Sewn(
    val thread: ClothThread,
    val x: Double,
    val y: Double,
    val halfWidth: Double,
    val halfHeight: Double,
    /** Half the thread's width. */
    val pen: Double,
    /** The stitch's code, see [ClothData.STITCHES]. A patch keeps its own thread: 0. */
    val stitch: Int,
)

/** Where the names lie, in the picture's points. */
private class NamesStrip(
    val top: Double,
    val height: Double,
)

/** A piece of cloth, before it is cut in columns. */
private class Cloth(
    val material: ClothMaterial,
    /** In points, the room around it included. */
    val width: Double,
    val height: Double,
    val pad: Double,
    val marks: List<Sewn>,
    val names: NamesStrip?,
    val unsewn: List<Int>,
    val reach: Double,
    val uniforms: List<ClothUniform>,
    val outline: FloatArray?,
)

private class Column(
    val x: Int,
    val width: Int,
    val drawnX: Int,
    val drawnWidth: Int,
    val drawnHeight: Int,
)

private fun uniform(
    name: String,
    vararg values: Double,
) = ClothUniform(name, values)

/** A colour as the shaders take it, from 0 to 1. */
private fun unit(colour: List<Int>): DoubleArray = DoubleArray(colour.size) { colour[it] / 255.0 }

/** Whole pixels that hold [points]. A hair is taken off first: 417.0000001 is 417. */
private fun pixels(
    points: Double,
    density: Double,
): Int = ceil(points * density - 1e-6).toInt()

private fun around(
    thread: ClothThread,
    x: Double,
    y: Double,
    pen: Double,
    stitch: Int,
): Sewn {
    fun farthest(axis: Int): Double {
        var far = 0.0
        for (i in axis until thread.ends.size step 2) far = maxOf(far, abs(thread.ends[i].toDouble()))
        return far
    }
    return Sewn(thread, x, y, farthest(0), farthest(1), pen, stitch)
}

private fun sewn(
    strokes: List<SignStroke>?,
    room: Double,
    x: Double,
    y: Double,
    pen: Double,
    stitch: Int = 0,
): List<Sewn> = listOfNotNull(threadOf(strokes, room)?.let { around(it, x, y, pen, stitch) })

private fun threadTexture(marks: List<Sewn>): ClothTable? {
    if (marks.isEmpty()) return null
    val width = marks.maxOf { it.thread.count }
    val height = marks.size * 2
    val floats = FloatArray(width * height * 4)
    marks.forEachIndexed { i, mark ->
        mark.thread.ends.copyInto(floats, i * 2 * width * 4)
        mark.thread.along.copyInto(floats, (i * 2 + 1) * width * 4)
    }
    return ClothTable(width, height, floats)
}

/** Cuts the picture in [count] columns of the same width, to a pixel. */
private fun cut(
    count: Int,
    width: Int,
    height: Int,
    density: Double,
): List<Column> {
    val shared = ceil(REACH * density).toInt()
    return List(count) { i ->
        val x = i * width / count
        val end = (i + 1) * width / count
        val from = maxOf(0, x - shared)
        val to = minOf(width, end + shared)
        Column(x, end - x, drawnX = from * FINER, drawnWidth = (to - from) * FINER, drawnHeight = height * FINER)
    }
}

/** The fewest columns that each fit in memory and hold no more drawings than their uniforms can. */
private fun columnsOf(
    cloth: Cloth,
    width: Int,
    height: Int,
    density: Double,
    columnPixels: Double,
): List<Pair<Column, List<Int>>> {
    val perPoint = density * FINER

    fun heldBy(column: Column): List<Int> =
        cloth.marks.indices.filter { i ->
            val mark = cloth.marks[i]
            mark.x + mark.halfWidth + cloth.reach > column.drawnX / perPoint &&
                mark.x - mark.halfWidth - cloth.reach < (column.drawnX + column.drawnWidth) / perPoint
        }
    // The names' texture is wider than its column.
    val widest =
        minOf(WIDEST - 2 * ceil(ClothData.Lettering.MARGIN * perPoint), columnPixels / (height * FINER))
    for (count in 1..width) {
        val columns = cut(count, width, height, density)
        if (columns.any { it.drawnWidth > widest }) continue
        val held = columns.map { it to heldBy(it) }
        if (held.all { it.second.size <= ClothData.MAX_MARKS }) return held
    }
    error(
        "cloth: no column can hold a picture $width by $height, or more than ${ClothData.MAX_MARKS} drawings and names " +
            "lie in one place",
    )
}

/** The slice of the names under a column and a little around it, cut to whole pixels and to the picture. */
private fun lettersOf(
    names: NamesStrip?,
    column: Column,
    width: Int,
    perPoint: Double,
): LetterSlice? {
    if (names == null) return null
    val around = ceil(ClothData.Lettering.MARGIN * perPoint).toInt()
    val x = maxOf(0, column.drawnX - around)
    val y = maxOf(0, floor(names.top * perPoint).toInt())
    val right = minOf(width * FINER, column.drawnX + column.drawnWidth + around)
    val foot = minOf(column.drawnHeight, ceil((names.top + names.height) * perPoint - 1e-6).toInt())
    return if (foot > y) LetterSlice(x, y, right - x, foot - y) else null
}

private fun planCloth(
    cloth: Cloth,
    density: Double,
    night: Boolean,
    columnPixels: Double,
): ClothPlan {
    val width = pixels(cloth.width, density)
    val height = pixels(cloth.height, density)
    val perPoint = density * FINER
    val columns =
        columnsOf(cloth, width, height, density, columnPixels).map { (column, held) ->
            val letters = lettersOf(cloth.names, column, width, perPoint)
            val halfX = column.drawnWidth / perPoint / 2
            val halfY = column.drawnHeight / perPoint / 2
            val left = column.drawnX / perPoint
            val marks = held.map { cloth.marks[it] }
            val uniforms =
                buildList {
                    addAll(cloth.uniforms)
                    if (cloth.material == ClothMaterial.COTTON) {
                        val slice =
                            letters?.let {
                                doubleArrayOf(it.x.toDouble(), it.y.toDouble(), it.width.toDouble(), it.height.toDouble())
                            }
                        add(ClothUniform("uNames", slice ?: DoubleArray(4)))
                    }
                    add(uniform("uNight", if (night) 1.0 else 0.0))
                    add(uniform("uExt", halfX, halfY))
                    add(uniform("uCen", left + halfX, halfY))
                    add(uniform("uOrigin", column.drawnX.toDouble(), 0.0))
                    add(uniform("uDrawn", column.drawnWidth.toDouble(), column.drawnHeight.toDouble()))
                    add(uniform("uPerPoint", perPoint))
                    add(uniform("uReach", cloth.reach))
                    add(uniform("uMarkN", held.size.toDouble()))
                    add(
                        ClothUniform(
                            "uMarks",
                            marks.flatMap { listOf(it.x, it.y, it.halfWidth, it.halfHeight) }.toDoubleArray(),
                        ),
                    )
                    add(
                        ClothUniform(
                            "uPens",
                            held
                                .flatMap {
                                    val mark = cloth.marks[it]
                                    listOf(it * 2.0, mark.thread.count.toDouble(), mark.pen, mark.stitch.toDouble())
                                }.toDoubleArray(),
                        ),
                    )
                }
            ClothColumn(column.x, column.width, column.drawnX, column.drawnWidth, column.drawnHeight, letters, uniforms)
        }
    return ClothPlan(
        material = cloth.material,
        width = width,
        height = height,
        pad = cloth.pad,
        perPoint = perPoint,
        columns = columns,
        thread = threadTexture(cloth.marks),
        outline = cloth.outline,
        unsewn = cloth.unsewn,
    )
}

/** What a band and a tongue have in common. [centre] is the height of the drawings, from the cloth's top. */
private fun cotton(
    width: Double,
    height: Double,
    centre: Double,
    ends: Boolean,
    tongueHalfWidth: Double,
    tongueCut: Double,
    names: NamesStrip?,
    unsewn: List<Int>,
    marks: List<Sewn>,
    night: Boolean,
): Cloth {
    val colours = if (night) ClothData.NIGHT else ClothData.DAY
    val pad = COTTON_PAD
    return Cloth(
        material = ClothMaterial.COTTON,
        width = width + 2 * pad,
        height = height + 2 * pad,
        pad = pad,
        marks = marks,
        names = names?.let { NamesStrip(pad + it.top, it.height) },
        unsewn = unsewn,
        reach = COTTON_REACH,
        outline = null,
        uniforms =
            listOf(
                uniform("uCloth", pad, pad, pad + width, pad + height),
                uniform("uCentre", pad + width / 2, pad + centre),
                uniform("uTongue", tongueHalfWidth, tongueCut),
                uniform("uEnds", if (ends) 1.0 else 0.0),
                ClothUniform("uDark", unit(colours.dark)),
                ClothUniform("uLight", unit(colours.light)),
                ClothUniform("uYarn", unit(colours.thread)),
                uniform("uInk", colours.names),
                ClothUniform("uHem", unit(colours.hem)),
            ),
    )
}

private fun bandCloth(
    band: ClothBand,
    night: Boolean,
    lines: ClothLines,
): Cloth {
    val strip = band.names
    val drawings =
        band.marks.flatMap { mark ->
            val rule = ClothData.STITCHES.getValue(mark.stitch)
            sewn(
                mark.strokes,
                mark.side,
                COTTON_PAD + mark.x,
                COTTON_PAD + band.centre,
                threadRadius(mark.side) * rule.width,
                rule.code,
            )
        }
    val unsewn = mutableListOf<Int>()
    val sewnNames = mutableListOf<Sewn>()
    strip?.texts?.forEachIndexed { i, text ->
        val name = threadOfName(lines, text.text, text.size)
        if (name == null) unsewn += i
        if (name !is NameThreading.Sewn) return@forEachIndexed
        // Where the app writes the other names, a strip grown with the text moves the line down.
        val line = COTTON_PAD + strip.top + (strip.height * ClothData.Lettering.BASELINE) / ClothData.Lettering.STRIP
        sewnNames +=
            around(
                name.thread,
                COTTON_PAD + text.x + name.x,
                line + name.y,
                (ClothData.Name.PEN * text.size) / ClothData.Name.SIZE,
                ClothData.NAME_STITCH_CODE,
            )
    }
    return cotton(
        width = band.width,
        height = band.height,
        centre = band.centre,
        ends = band.ends,
        tongueHalfWidth = 0.0,
        tongueCut = 0.0,
        // With every name sewn, no strip is read.
        names = if (unsewn.isEmpty()) null else strip?.let { NamesStrip(it.top, it.height) },
        unsewn = unsewn,
        marks = drawings + sewnNames,
        night = night,
    )
}

private fun tongueCloth(
    tongue: ClothTongue,
    night: Boolean,
): Cloth {
    val size = ClothData.TONGUES.getValue(tongue.end)
    return cotton(
        width = size.width,
        height = size.height,
        centre = size.patchCentre,
        ends = false,
        tongueHalfWidth = size.width / 2,
        tongueCut = size.cut,
        names = null,
        unsewn = emptyList(),
        marks = emptyList(),
        night = night,
    )
}

/** Half the width of the thread a patch's drawing is sewn with. */
internal fun patchPen(radius: Double) = maxOf(1.15, radius * 0.05)

internal fun shapeDrop(shape: PatchShape) =
    when (shape) {
        PatchShape.SHIELD -> -0.06
        PatchShape.PENTAGON -> 0.03
        else -> 0.0
    }

/** The side of the room a patch's drawing is sewn in, in points. */
internal fun patchRoom(patch: ClothPatch): Double = patch.radius * (if (patch.stitching >= 3) 1.0 else 1.08)

private fun groundCode(ground: PatchGround) =
    when (ground) {
        PatchGround.RAYS -> 0.0
        PatchGround.PLAIN -> 1.0
        PatchGround.CHEVRONS -> 2.0
        PatchGround.WAVES -> 3.0
    }

private fun patchCloth(patch: ClothPatch): Cloth {
    val radius = patch.radius
    val colours = patch.scallop.orEmpty()
    require(colours.size <= ClothData.MAX_SCALLOP) {
        "cloth: a scallop of ${colours.size} colours, room for ${ClothData.MAX_SCALLOP}"
    }
    val centre = radius + PATCH_PAD
    val pen = patchPen(radius)
    val room = patchRoom(patch)
    val outline = outlineTable(patch.shape, radius, colours.isNotEmpty())

    fun way(step: Int) = outline[step * 4 + 2].toDouble()
    val round = way(ClothData.OUTLINE_STEPS)

    // A whole number of threads goes round, so the border closes on itself.
    fun turns(step: Double) = floor(round / step + 0.5) / round
    val threads = ClothData.THREAD_SETS.getValue(patch.threads)
    return Cloth(
        material = ClothMaterial.PATCH,
        width = 2 * centre,
        height = 2 * centre,
        pad = PATCH_PAD,
        marks = sewn(patch.strokes, room, centre, centre + radius * shapeDrop(patch.shape), pen),
        names = null,
        unsewn = emptyList(),
        // Where the ground's pattern is whole again.
        reach = 1.3 * pen + 0.16 * radius,
        outline = outline,
        uniforms =
            listOf(
                uniform("uCentre", centre, centre),
                uniform("uRadius", radius),
                uniform("uStitching", patch.stitching.toDouble()),
                uniform("uGround", groundCode(patch.ground)),
                ClothUniform("uBase", unit(threads.cloth)),
                ClothUniform("uEdge", unit(threads.border)),
                ClothUniform("uYarn", unit(threads.drawing)),
                uniform("uTurns", turns(1.05), turns(0.35), turns(0.7), 1 / turns(radius * 0.115)),
                // The lobes are counted from the top.
                uniform("uRound", round, lobesOf(round, radius).toDouble(), way((ClothData.OUTLINE_STEPS * 3) / 4)),
                uniform("uScallopN", colours.size.toDouble()),
                ClothUniform("uScallop", colours.flatMap { unit(it).asList() }.toDoubleArray()),
            ),
    )
}

private fun planSand(
    sand: ClothSand,
    density: Double,
    night: Boolean,
): ClothPlan {
    val width = pixels(sand.side, density)
    val stones = ringOf(sand.pebbles)
    val rows = (stones.size + ClothData.STONES_A_ROW - 1) / ClothData.STONES_A_ROW
    val floats = FloatArray(ClothData.STONES_A_ROW * rows * 4)
    stones.forEachIndexed { i, stone ->
        floats[i * 4] = stone.x.toFloat()
        floats[i * 4 + 1] = stone.y.toFloat()
        floats[i * 4 + 2] = (stone.width / 2).toFloat()
        floats[i * 4 + 3] = sand.pebbles[i].intensity.toFloat()
    }
    // The ring and its sand are described in the square of the month's sand, whatever side it is drawn at.
    val half = ClothSand.MONTH_SIDE / 2
    val paper = (if (night) ClothData.NIGHT else ClothData.DAY).paper
    val uniforms =
        listOf(
            uniform("uExt", half, half),
            uniform("uCen", half, half),
            uniform("uNight", if (night) 1.0 else 0.0),
            ClothUniform("uPaper", unit(paper)),
            uniform("uStoneN", stones.size.toDouble()),
        )
    return ClothPlan(
        material = ClothMaterial.SAND,
        width = width,
        height = width,
        pad = 0.0,
        perPoint = density,
        columns = listOf(ClothColumn(0, width, 0, width, width, letters = null, uniforms = uniforms)),
        thread = if (rows > 0) ClothTable(ClothData.STONES_A_ROW, rows, floats) else null,
        outline = null,
        unsewn = emptyList(),
    )
}

/** Plans pieces of cloth. It reads drawings and places stones, which takes a while: off the main thread. */
class ClothPlanner(
    private val lines: ClothLines,
) {
    /** [density] is the screen's, above 0 and 3 at most. */
    fun of(
        piece: ClothPiece,
        density: Double,
        night: Boolean,
    ): ClothPlan = of(piece, density, night, COLUMN_PIXELS)

    /** [columnPixels] is only ever given to check that columns leave no trace. */
    internal fun of(
        piece: ClothPiece,
        density: Double,
        night: Boolean,
        columnPixels: Double,
    ): ClothPlan {
        require(density > 0 && density <= DENSEST) { "cloth: a density must be above 0 and at most $DENSEST, not $density" }
        return when (piece) {
            is ClothBand -> planCloth(bandCloth(piece, night, lines), density, night, columnPixels)
            is ClothTongue -> planCloth(tongueCloth(piece, night), density, night, columnPixels)
            is ClothPatch -> planCloth(patchCloth(piece), density, night, columnPixels)
            is ClothSand -> planSand(piece, density, night)
        }
    }
}
