package app.pbbls.android.core.ui.cloth

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import app.pbbls.android.core.common.cloth.COTTON_PAD
import app.pbbls.android.core.common.cloth.ClothAlphabet
import app.pbbls.android.core.common.cloth.ClothBand
import app.pbbls.android.core.common.cloth.ClothData
import app.pbbls.android.core.common.cloth.ClothFlatData
import app.pbbls.android.core.common.cloth.ClothPatch
import app.pbbls.android.core.common.cloth.ClothPiece
import app.pbbls.android.core.common.cloth.ClothSand
import app.pbbls.android.core.common.cloth.ClothThread
import app.pbbls.android.core.common.cloth.ClothTongue
import app.pbbls.android.core.common.cloth.FlatColours
import app.pbbls.android.core.common.cloth.PATCH_PAD
import app.pbbls.android.core.common.cloth.PatchShape
import app.pbbls.android.core.common.cloth.outlineTable
import app.pbbls.android.core.common.cloth.patchPen
import app.pbbls.android.core.common.cloth.patchRoom
import app.pbbls.android.core.common.cloth.shapeDrop
import app.pbbls.android.core.common.cloth.threadOf
import app.pbbls.android.core.common.cloth.threadRadius
import app.pbbls.android.core.data.cloth.ClothLetters
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The cloth's own width, in points, without the room for its shadow. */
internal val ClothPiece.width: Double
    get() =
        when (this) {
            is ClothBand -> width
            is ClothTongue -> ClothData.TONGUES.getValue(end).width
            is ClothPatch -> radius * 2
            is ClothSand -> side
        }

internal val ClothPiece.height: Double
    get() =
        when (this) {
            is ClothBand -> height
            is ClothTongue -> ClothData.TONGUES.getValue(end).height
            is ClothPatch -> radius * 2
            is ClothSand -> side
        }

/** The room around the cloth in its picture, in points. */
internal val ClothPiece.pad: Double
    get() =
        when (this) {
            is ClothBand, is ClothTongue -> COTTON_PAD
            is ClothPatch -> PATCH_PAD
            is ClothSand -> 0.0
        }

/**
 * The cloth without its weave, over the whole of its picture's place: `ClothFlat` of the iPhone. It needs no GPU, so it
 * is there at the first frame. Nothing stands for the sand: its picture is light and shade on the caller's paper.
 */
@Composable
internal fun ClothFlat(
    piece: ClothPiece,
    night: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    // Drawings are read and names measured once, not at each composition.
    val shapes = remember(piece) { flatShapesOf(piece, ClothLetters(context)) }
    val colours = remember(piece, night) { colours(piece, night) }
    val light = if (night) ClothFlatData.SCALLOP_LIGHT_NIGHT else ClothFlatData.SCALLOP_LIGHT_DAY
    Canvas(modifier) {
        scale(density, Offset.Zero) {
            for (layer in shapes.layers) draw(layer, colours, light)
        }
    }
}

private fun colours(
    piece: ClothPiece,
    night: Boolean,
): FlatColours =
    when {
        piece is ClothPatch ->
            (if (night) ClothFlatData.PATCH_NIGHT else ClothFlatData.PATCH_DAY).getValue(piece.threads)
        night -> ClothFlatData.COTTON_NIGHT
        else -> ClothFlatData.COTTON_DAY
    }

internal sealed interface FlatInk {
    data object Cloth : FlatInk

    data object Thread : FlatInk

    data object Names : FlatInk

    data object Hem : FlatInk

    /** A colour of the piece's own scallop, red, green and blue from 0 to 255. */
    class Own(
        val rgb: List<Int>,
    ) : FlatInk
}

/** Drawn one over the other. */
internal class FlatLayer(
    val path: Path,
    val ink: FlatInk,
    /** The width of a line. Null: the path is filled. */
    val line: Float? = null,
    /** Nothing of the layer shows outside it. */
    val inside: Path? = null,
)

/** What a flat cloth is made of, in points, its picture's corner at 0. */
internal class FlatShapes(
    val layers: List<FlatLayer>,
)

internal fun flatShapesOf(
    piece: ClothPiece,
    letters: ClothLetters,
): FlatShapes =
    FlatShapes(
        when (piece) {
            is ClothBand -> band(piece, letters)
            is ClothTongue -> tongue(piece)
            is ClothPatch -> patch(piece)
            is ClothSand -> emptyList()
        },
    )

private fun band(
    band: ClothBand,
    letters: ClothLetters,
): List<FlatLayer> =
    buildList {
        val pad = COTTON_PAD
        // Without ends, it runs past the picture.
        val past = if (band.ends) 0.0 else pad
        add(
            FlatLayer(
                Path().apply { addRect(rect(pad - past, pad, pad + band.width + past, pad + band.height)) },
                FlatInk.Cloth,
            ),
        )
        for (mark in band.marks) {
            // The engine's own thread: as large, as thick and in the same place as it is sewn.
            val thread = threadOf(mark.strokes, mark.side) ?: continue
            val width = 2 * threadRadius(mark.side) * ClothData.STITCHES.getValue(mark.stitch).width
            add(FlatLayer(sewn(thread, pad + mark.x, pad + band.centre), FlatInk.Thread, width.toFloat()))
        }
        val strip = band.names ?: return@buildList
        for (name in strip.texts) {
            val written = letters.written(name, strip, pad, perPoint = 1.0)?.asComposePath() ?: continue
            add(FlatLayer(written, FlatInk.Names))
            // A sewn name is a fine thread: the font's letters alone are as fine. The others are thickened, as they are
            // when written on the picture.
            if (ClothAlphabet.width(name.text, name.size) == null) {
                add(FlatLayer(written, FlatInk.Names, ClothData.Lettering.STROKE.toFloat()))
            }
        }
    }

private fun sewn(
    thread: ClothThread,
    x: Double,
    y: Double,
) = Path().apply {
    val ends = thread.ends
    for (at in 0 until thread.count * 4 step 4) {
        moveTo((x + ends[at]).toFloat(), (y + ends[at + 1]).toFloat())
        lineTo((x + ends[at + 2]).toFloat(), (y + ends[at + 3]).toFloat())
    }
}

private fun tongue(tongue: ClothTongue): List<FlatLayer> {
    val size = ClothData.TONGUES.getValue(tongue.end)
    val left = COTTON_PAD.toFloat()
    val right = (COTTON_PAD + size.width).toFloat()
    val middle = (COTTON_PAD + size.width / 2).toFloat()
    val foot = (COTTON_PAD + size.height).toFloat()
    val cloth =
        Path().apply {
            // It hangs from above, past the picture.
            moveTo(right, 0f)
            if (size.cut > 0) {
                lineTo(right, foot)
                lineTo(middle, foot - size.cut.toFloat())
                lineTo(left, foot)
            } else {
                val half = (size.width / 2).toFloat()
                arcTo(Rect(left, foot - 2 * half, right, foot), 0f, 180f, false)
            }
            lineTo(left, 0f)
            close()
        }
    return listOf(FlatLayer(cloth, FlatInk.Cloth))
}

/** One point of a patch's edge for this many steps of the shader's table. */
private const val EDGE_EVERY = 8

private fun patch(patch: ClothPatch): List<FlatLayer> =
    buildList {
        val radius = patch.radius
        val middle = radius + PATCH_PAD
        val scallop = patch.scallop.orEmpty().filter { it.size == 3 }
        val distances = edgeOf(patch.shape, scallop.isNotEmpty()).map { it * radius }
        val edge = around(middle, distances)
        val isBound = scallop.isEmpty() && patch.stitching != 1
        // Under a border the cloth stops halfway, so that none of it is seen around.
        var ground =
            if (isBound) around(middle, distances.map { it * (1 - ClothFlatData.PATCH_BORDER / 2) }) else edge
        if (scallop.isNotEmpty()) {
            lobes(patch.shape, middle, radius * 2, scallop.size).forEachIndexed { i, path ->
                add(FlatLayer(path, FlatInk.Own(scallop[i]), inside = edge))
            }
            ground = around(middle, edgeOf(patch.shape, false).map { it * radius * ClothFlatData.SCALLOP_GROUND })
        }
        add(FlatLayer(ground, FlatInk.Cloth))
        threadOf(patch.strokes, patchRoom(patch))?.let {
            val path = sewn(it, middle, middle + radius * shapeDrop(patch.shape))
            add(FlatLayer(path, FlatInk.Thread, (patchPen(radius) * 2).toFloat(), inside = ground))
        }
        // The border is wound over what comes near the edge. A cut piece has none.
        if (isBound) add(FlatLayer(edge, FlatInk.Hem, (2 * radius * ClothFlatData.PATCH_BORDER).toFloat(), inside = edge))
    }

/** A patch's edge as shares of its radius, clockwise from the right, all around by equal turns. */
private fun edgeOf(
    shape: PatchShape,
    scalloped: Boolean,
): List<Double> {
    val table = outlineTable(shape, 1.0, scalloped)
    return List(ClothData.OUTLINE_STEPS / EDGE_EVERY) { table[it * EDGE_EVERY * 4].toDouble() }
}

/** Where the lobes of a scallop meet, in turns from the right, clockwise. The first is where the one at the top begins. */
private fun lobeStarts(shape: PatchShape): List<Double> {
    val steps = ClothData.OUTLINE_STEPS
    val scalloped = outlineTable(shape, 1.0, true)
    val plain = outlineTable(shape, 1.0, false)
    val depth = DoubleArray(steps) { scalloped[it * 4].toDouble() / plain[it * 4] }
    // Its edge is nearest to the middle there.
    val cuts =
        (0 until steps)
            .filter { depth[it] < depth[(it + steps - 1) % steps] && depth[it] <= depth[(it + 1) % steps] }
            .map { it.toDouble() / steps }
    val top = cuts.count { it < 0.75 } - 1
    return cuts.drop(top) + cuts.take(top)
}

/** Slices wider than the patch, a path for each colour of its scallop, the first at the top. */
private fun lobes(
    shape: PatchShape,
    middle: Double,
    reach: Double,
    colours: Int,
): List<Path> {
    val starts = lobeStarts(shape)
    return List(colours) { colour ->
        Path().apply {
            for (lobe in colour until starts.size step colours) {
                moveTo(middle.toFloat(), middle.toFloat())
                for (turn in listOf(starts[lobe], starts[(lobe + 1) % starts.size])) {
                    val angle = turn * 2 * PI
                    lineTo((middle + reach * cos(angle)).toFloat(), (middle + reach * sin(angle)).toFloat())
                }
                close()
            }
        }
    }
}

/** A shape by its distances from the centre, clockwise from the right. */
private fun around(
    middle: Double,
    distances: List<Double>,
) = Path().apply {
    distances.forEachIndexed { i, far ->
        val angle = i.toDouble() / distances.size * 2 * PI
        val x = (middle + far * cos(angle)).toFloat()
        val y = (middle + far * sin(angle)).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private fun rect(
    left: Double,
    top: Double,
    right: Double,
    bottom: Double,
) = Rect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())

private fun DrawScope.draw(
    layer: FlatLayer,
    colours: FlatColours,
    light: Double,
) {
    val rgb =
        when (val ink = layer.ink) {
            FlatInk.Cloth -> colours.cloth
            FlatInk.Thread -> colours.thread
            FlatInk.Names -> colours.names
            FlatInk.Hem -> colours.hem
            is FlatInk.Own -> ink.rgb.map { it / 255.0 * light }
        } ?: return
    val colour = Color(red = rgb[0].toFloat(), green = rgb[1].toFloat(), blue = rgb[2].toFloat())

    fun DrawScope.paint() {
        val line = layer.line
        if (line == null) {
            drawPath(layer.path, colour)
        } else {
            drawPath(layer.path, colour, style = Stroke(line, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
    val inside = layer.inside
    if (inside == null) paint() else clipPath(inside) { paint() }
}
