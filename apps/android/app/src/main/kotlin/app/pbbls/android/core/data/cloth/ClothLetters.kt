package app.pbbls.android.core.data.cloth

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.graphics.fonts.FontStyle
import android.icu.lang.UCharacter
import android.icu.lang.UProperty
import android.icu.text.BreakIterator
import androidx.core.graphics.createBitmap
import app.pbbls.android.R
import app.pbbls.android.core.common.cloth.ClothAlphabet
import app.pbbls.android.core.common.cloth.ClothData
import app.pbbls.android.core.common.cloth.ClothName
import app.pbbls.android.core.common.cloth.ClothNames
import app.pbbls.android.core.common.cloth.ClothStrip
import app.pbbls.android.core.common.cloth.LetterSlice
import java.nio.ByteBuffer
import kotlin.math.ceil
import kotlin.math.floor

/** Widths are measured on letters this many times larger, so that no rounding of the platform shows. */
private const val MEASURED_AT = 20f

/** Written after whatever is cut. */
private const val CUT = "…"

private const val VARIATION_EMOJI = 0xFE0F
private const val KEYCAP = 0x20E3

/**
 * The names of a band: `ClothLetters.swift` of the iPhone. The engine sews those whose signs its alphabet has
 * ([ClothAlphabet]); the app writes the others with the font, by the package's rules, `ClothData.Lettering`.
 *
 * It can be called from any thread.
 */
class ClothLetters(
    private val context: Context,
) : ClothNames {
    /** Ysabeau, and for the scripts it lacks the system's fonts at the same weight. */
    private val typeface: Typeface by lazy {
        val weight = ClothData.Lettering.WEIGHT
        val font =
            Font
                .Builder(context.resources, R.font.ysabeau)
                .setFontVariationSettings("'wght' $weight")
                .setWeight(weight)
                .build()
        Typeface
            .CustomFallbackBuilder(FontFamily.Builder(font).build())
            .setSystemFallback("sans-serif")
            .setStyle(FontStyle(weight, FontStyle.FONT_SLANT_UPRIGHT))
            .build()
    }

    override fun sewn(
        name: String,
        size: Double,
        widest: Double,
    ): String {
        // A sign of the alphabet is never an emoji: only the others are worth asking about.
        val kept =
            graphemes(name)
                .filter { ClothAlphabet.width(it, size) != null || !isColoured(it) }
                .joinToString("")
        // A sign that shows nothing, pasted with a name, must not send it to the font. A name the alphabet cannot sew
        // anyway keeps them: Persian and Hindi shape their letters with them.
        val bare = spaced(kept.without(UProperty.DEFAULT_IGNORABLE_CODE_POINT))
        val plain = if (ClothAlphabet.width(bare, size) == null) spaced(kept) else bare
        if (width(plain, size) <= widest) return plain
        // The most letters that fit, looked for by halves.
        val letters = graphemes(plain)
        var fits = 0
        var over = letters.size
        while (over - fits > 1) {
            val count = (fits + over) / 2
            if (width(cut(letters, count), size) <= widest) fits = count else over = count
        }
        return cut(letters, fits)
    }

    /** As wide as its thread; as wide as the font writes it for a name the alphabet lacks a sign of. */
    override fun width(
        text: String,
        size: Double,
    ): Double = ClothAlphabet.width(text, size) ?: (paint(text, size, MEASURED_AT.toDouble()).measureText(text) / MEASURED_AT).toDouble()

    /**
     * How much of each pixel of [slice] the [names] cover, a byte a pixel, row 0 at the top. [strip] is their place in
     * the band, which has [pad] points of room around it, and there are [perPoint] pixels in a point.
     *
     * Each name is drawn whole, wherever the slice cuts it: two slices then agree on a letter they share.
     */
    fun mask(
        names: List<ClothName>,
        strip: ClothStrip,
        pad: Double,
        slice: LetterSlice,
        perPoint: Double,
    ): ByteArray {
        val bytes = ByteArray(slice.width * slice.height)
        for (name in names) {
            val letters = written(name, strip, pad, perPoint) ?: continue
            val bounds = RectF().also { letters.computeBounds(it, true) }
            val around = (ClothData.Lettering.STROKE * perPoint).toFloat()
            val left = floor(bounds.left - around).toInt()
            val top = floor(bounds.top - around).toInt()
            val right = ceil(bounds.right + around).toInt()
            val bottom = ceil(bounds.bottom + around).toInt()
            val from = maxOf(left, slice.x)
            val to = minOf(right, slice.x + slice.width)
            val first = maxOf(top, slice.y)
            val last = minOf(bottom, slice.y + slice.height)
            if (from >= to || first >= last) continue
            val cover = drawn(letters, left, top, right - left, bottom - top, perPoint)
            for (y in first until last) {
                for (x in from until to) {
                    val at = (y - slice.y) * slice.width + x - slice.x
                    val covered = cover.bytes[(y - top) * cover.row + x - left]
                    if ((covered.toInt() and 0xFF) > (bytes[at].toInt() and 0xFF)) bytes[at] = covered
                }
            }
        }
        return bytes
    }

    private class Cover(
        val bytes: ByteArray,
        /** Bytes from one row to the next. */
        val row: Int,
    )

    /** The letters filled, then thickened by their stroke. [left] and [top] are in the pixels of the letters. */
    private fun drawn(
        letters: Path,
        left: Int,
        top: Int,
        width: Int,
        height: Int,
        perPoint: Double,
    ): Cover {
        // Alpha alone: what is drawn is coverage, whatever its colour.
        val picture = createBitmap(width, height, Bitmap.Config.ALPHA_8)
        val pen =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL_AND_STROKE
                strokeWidth = (ClothData.Lettering.STROKE * perPoint).toFloat()
                strokeJoin = Paint.Join.ROUND
            }
        Canvas(picture).apply {
            translate(-left.toFloat(), -top.toFloat())
            drawPath(letters, pen)
        }
        val bytes = ByteArray(picture.rowBytes * height)
        picture.copyPixelsToBuffer(ByteBuffer.wrap(bytes))
        return Cover(bytes, picture.rowBytes).also { picture.recycle() }
    }

    /**
     * A name's letters in the picture's drawn pixels, or null when nothing of it shows. One taller than the strip, as
     * accents piled up or another script's letters can be, is made smaller until it is whole. The flat cloth writes
     * with it too, so that a name waits where it will be.
     */
    internal fun written(
        name: ClothName,
        strip: ClothStrip,
        pad: Double,
        perPoint: Double,
    ): Path? {
        val paint = paint(name.text, name.size, perPoint)
        val letters = Path()
        paint.getTextPath(name.text, 0, name.text.length, 0f, 0f, letters)
        if (letters.isEmpty) return null
        val bounds = RectF().also { letters.computeBounds(it, true) }
        val stroke = ClothData.Lettering.STROKE * perPoint
        val margin = ClothData.Lettering.MARGIN * perPoint
        val baseline = strip.height * ClothData.Lettering.BASELINE / ClothData.Lettering.STRIP
        val above = baseline * perPoint - margin
        val below = (strip.height - baseline) * perPoint - margin
        // The stroke keeps its width whatever the letters are shrunk to, so its room is taken off first.
        val scale =
            minOf(
                1.0,
                (above - stroke / 2) / maxOf(-bounds.top.toDouble(), 1.0),
                (below - stroke / 2) / maxOf(bounds.bottom.toDouble(), 1.0),
            )
        val left = (pad + name.x) * perPoint - paint.measureText(name.text) * scale / 2
        val foot = (pad + strip.top + baseline) * perPoint
        letters.transform(
            Matrix().apply {
                setScale(scale.toFloat(), scale.toFloat())
                postTranslate(left.toFloat(), foot.toFloat())
            },
        )
        return letters
    }

    /**
     * Letters of [size] points, [perPoint] pixels to a point. The spacing is in points whatever the size, as on the
     * iPhone. A name the engine sews is spaced as its thread, so that what is written lies where the thread would.
     */
    private fun paint(
        text: String,
        size: Double,
        perPoint: Double,
    ): Paint {
        val sewn = ClothAlphabet.width(text, ClothData.Lettering.SIZE) != null
        val spacing = if (sewn) ClothData.Name.SPACING else ClothData.Lettering.SPACING
        return Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            typeface = this@ClothLetters.typeface
            textSize = (size * perPoint).toFloat()
            // Asked in ems.
            letterSpacing = (spacing / size).toFloat()
        }
    }

    private fun graphemes(text: String): List<String> {
        val breaks = BreakIterator.getCharacterInstance()
        breaks.setText(text)
        var from = breaks.first()
        return buildList {
            var to = breaks.next()
            while (to != BreakIterator.DONE) {
                add(text.substring(from, to))
                from = to
                to = breaks.next()
            }
        }
    }

    /**
     * An emoji is a picture in its font: one thread cannot sew it. That is what is shown as one by itself, and what asks
     * to be.
     */
    private fun isColoured(grapheme: String): Boolean {
        val points = grapheme.codePoints().toArray()
        if (points.any { UCharacter.hasBinaryProperty(it, UProperty.EMOJI_PRESENTATION) }) return true
        return points.any { it == VARIATION_EMOJI || it == KEYCAP } &&
            UCharacter.hasBinaryProperty(points[0], UProperty.EMOJI)
    }

    private fun String.without(property: Int): String {
        val kept = StringBuilder()
        codePoints().forEach { if (!UCharacter.hasBinaryProperty(it, property)) kept.appendCodePoint(it) }
        return kept.toString()
    }

    /** One space between words, none around them. */
    private fun spaced(text: String): String {
        val spaced = StringBuilder()
        var gap = false
        text.codePoints().forEach {
            if (UCharacter.isUWhiteSpace(it)) {
                gap = spaced.isNotEmpty()
            } else {
                if (gap) spaced.append(' ')
                gap = false
                spaced.appendCodePoint(it)
            }
        }
        return spaced.toString()
    }

    private fun cut(
        letters: List<String>,
        count: Int,
    ): String = letters.subList(0, count).joinToString("").trim() + CUT
}
