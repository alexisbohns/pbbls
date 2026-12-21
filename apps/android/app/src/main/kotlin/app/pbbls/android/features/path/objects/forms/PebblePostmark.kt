package app.pbbls.android.features.path.objects.forms

import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import app.pbbls.android.core.designsystem.SpineTypography
import app.pbbls.android.core.designsystem.objects.ObjectType
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.PebbleGlyph
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.ui.render.PebbleOutlineGeometry
import app.pbbls.android.core.ui.render.stone.SealInkWeights
import app.pbbls.android.features.path.card.CardLayout
import app.pbbls.android.features.path.card.logic.RingFit
import app.pbbls.android.features.path.card.logic.RingFits
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The pebble as a post office's date stamp: an outer and an inner ring, the emotion's name ringing between them
 * ([RingFits], as the domains' postmarks), the pebble's ink stamp at the centre, and the date across the lower third
 * between two hairlines with the time below, struck slightly askew (port of iOS `PebblePostmark`). The four signs are
 * the centre's (`PebbleInkStamp`); the ring and the band are in the palette's spot ink.
 *
 * Laid out at [CardLayout.POSTMARK_DIAMETER] (72 units) and scaled to [diameter], so the ring's fit is the domains' own;
 * the centre stamp's lines are proportional to its own width, as the ink stamp's. Multiplied into the paper like the
 * ink stamp, with the same wear over the whole disc (see [PebbleInkStamp]). The date and the time follow the
 * objects' date source ([ObjectDates]): the app's locale (its order and hour cycle) in the device's zone, shrunk to fit
 * the band when long. Printed text is laid left to right whatever the layout direction. Nothing animates; the ring's fit
 * is made once per name and language ([PebblePostmarkText.ring]). Hidden from TalkBack: the object reads the moment.
 */
@Composable
fun PebblePostmark(
    valence: Valence,
    glyph: PebbleGlyph?,
    palette: EmotionPalette?,
    seed: Long,
    emotionName: String,
    at: Instant,
    diameter: Dp,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val measurer = rememberTextMeasurer()
    val ink = rememberPebbleInk(valence, glyph, palette, seed)
    val type = remember(measurer) { PostmarkType(measurer) }
    // Bold text (a system setting) widens the letters the ring is fitted by: it is part of what the ring reads.
    val bold = LocalConfiguration.current.fontWeightAdjustment
    val ring =
        remember(emotionName, locale, type, bold) {
            PebblePostmarkText.ring(emotionName, PostmarkLayout.RING_CIRCUMFERENCE, locale, bold, type::measure)
        }
    val stamp = remember(at, locale) { PebblePostmarkText.stamp(at, ZoneId.systemDefault(), locale) }
    val band = remember(stamp, type) { PostmarkBand(type.layoutText(stamp.first, DATE_STYLE), type.layoutText(stamp.second, TIME_STYLE)) }
    val stampFrame = remember(valence) { PostmarkLayout.stampFrame(valence) }
    Spacer(
        modifier
            .size(diameter)
            .clearAndSetSemantics { }
            .drawWithCache {
                val side = size.width
                val unit = side / PostmarkLayout.UNIT
                val stampWidth = stampFrame.first * unit
                val stampHeight = stampFrame.second * unit
                val body = ink.body(stampWidth)
                val fade = ink.fade(side, side)
                val weights = SealInkWeights.forWidth(stampWidth, minCarve = unit)
                val glyphs = ring.chars.map { type.layout(it.char, ring.fit.sizeSp) }
                val disc = Path().apply { addOval(Rect(Offset(side / 2f, side / 2f), side / 2f)) }
                val layer = multiplyPaint()
                val bounds = Rect(0f, 0f, side, side)
                onDrawBehind {
                    multiplied(bounds, layer) {
                        rotate(TILT, Offset(side / 2f, side / 2f)) {
                            withTransform({ scale(unit, unit, Offset.Zero) }) {
                                drawRings(ring, glyphs, ink.spot)
                                drawBand(band, ink.spot)
                            }
                            translate((side - stampWidth) / 2f, PostmarkLayout.STAMP_MIDDLE * side - stampHeight / 2f) {
                                drawPebbleInk(ink, body, stampWidth, weights)
                            }
                            clipPath(disc) { drawInkWear(ink, fade, side, side) }
                        }
                    }
                }
            },
    )
}

private const val TILT = -8f
private val UNIT_DENSITY = Density(1f, 1f)
private val DATE_STYLE = ObjectType.mono(PostmarkLayout.DATE_SIZE.sp, 700)
private val TIME_STYLE = ObjectType.mono((0.6f * PostmarkLayout.DATE_SIZE).sp, 600)

/** The postmark's measures, in layout units: the domains' stamp at 72. */
internal object PostmarkLayout {
    val UNIT: Float = CardLayout.POSTMARK_DIAMETER.value

    /** The centre stamp's box, in shares of the diameter: 0.36 wide, and no taller than 0.34 so a tall stone clears the band. */
    const val STAMP_WIDTH = 0.36f
    const val STAMP_HEIGHT = 0.34f

    /** The centre stamp's middle, from the top, in shares of the diameter. */
    const val STAMP_MIDDLE = 0.40f

    /** The band's hairlines, from the top, in shares of the diameter. */
    const val BAND_TOP = 0.605f
    const val BAND_BOTTOM = 0.735f

    /** The date's size in layout units; the time's is 0.6 of it. */
    const val DATE_SIZE = 6.4f

    /** A text shrinks to what is available when longer, down to this share. */
    const val MIN_TEXT_SCALE = 0.6f

    /** The ring's text baseline: in from the edge by the domains' inset. */
    val RING_BASELINE: Float = UNIT / 2f - CardLayout.POSTMARK_TEXT_INSET.value

    /** The circle the ring's baseline runs on. */
    val RING_CIRCUMFERENCE: Float = 2f * PI.toFloat() * RING_BASELINE

    /** The inner ring's radius: the baseline's, less its drop. */
    val INNER_RADIUS: Float = RING_BASELINE - CardLayout.POSTMARK_INNER_RING_DROP.value

    /** The centre stamp's frame in layout units: 0.36 of the diameter wide, narrowed for a tall stone. */
    fun stampFrame(valence: Valence): Pair<Float, Float> {
        val aspect = PebbleOutlineGeometry.aspectRatio(valence.sizeGroup)
        val width = min(STAMP_WIDTH * UNIT, STAMP_HEIGHT * UNIT * aspect)
        return width to width / aspect
    }

    /** The inner ring's chord at [y], in layout units. */
    fun chord(y: Float): Float {
        val dy = y - UNIT / 2f
        return 2f * sqrt(max(INNER_RADIUS * INNER_RADIUS - dy * dy, 0f))
    }
}

/** The date and the time as laid out, once per (stamp, type). */
private class PostmarkBand(
    val date: TextLayoutResult,
    val time: TextLayoutResult,
)

/** Measures the postmark's text in layout units (one unit a pixel, no font scale), caching each character's layout. */
private class PostmarkType(
    private val measurer: TextMeasurer,
) {
    private val characters = HashMap<Pair<Char, Float>, TextLayoutResult>()

    fun layout(
        c: Char,
        sizeSp: Float,
    ): TextLayoutResult =
        characters.getOrPut(c to sizeSp) {
            layoutText(c.toString(), SpineTypography.postmarkRing(sizeSp))
        }

    fun layoutText(
        text: String,
        style: TextStyle,
    ): TextLayoutResult =
        measurer.measure(
            text = text,
            style = style,
            overflow = TextOverflow.Visible,
            softWrap = false,
            maxLines = 1,
            layoutDirection = LayoutDirection.Ltr,
            density = UNIT_DENSITY,
        )

    /** The float advance, not the intrinsic width, which rounds each character up to a whole pixel. */
    private fun advance(
        c: Char,
        sizeSp: Float,
    ): Float = layout(c, sizeSp).getHorizontalPosition(1, usePrimaryDirection = true)

    /** What [RingFits] measures a string by: the sum of the advances the ring steps by, so the ring closes exactly. */
    fun measure(
        text: String,
        sizeSp: Float,
    ): Float = text.sumOf { advance(it, sizeSp).toDouble() }.toFloat()
}

private fun DrawScope.drawRings(
    ring: PostmarkRing,
    glyphs: List<TextLayoutResult>,
    ink: Color,
) {
    val centre = Offset(PostmarkLayout.UNIT / 2f, PostmarkLayout.UNIT / 2f)
    drawCircle(
        color = ink,
        radius = PostmarkLayout.UNIT / 2f - CardLayout.POSTMARK_OUTER_RING_INSET.value,
        center = centre,
        style = Stroke(CardLayout.POSTMARK_OUTER_RING.value),
    )
    drawCircle(
        color = ink,
        radius = PostmarkLayout.INNER_RADIUS,
        center = centre,
        style = Stroke(CardLayout.POSTMARK_INNER_RING.value),
    )
    ring.chars.forEachIndexed { i, c ->
        rotate(c.degrees, centre) {
            drawText(
                textLayoutResult = glyphs[i],
                color = ink,
                topLeft = Offset(centre.x - c.advance / 2f, centre.y - PostmarkLayout.RING_BASELINE - glyphs[i].firstBaseline),
            )
        }
    }
}

/** Two hairlines across the inner ring's lower third, the date between them, the time below. */
private fun DrawScope.drawBand(
    band: PostmarkBand,
    ink: Color,
) {
    val unit = PostmarkLayout.UNIT
    val centre = unit / 2f
    for (share in listOf(PostmarkLayout.BAND_TOP, PostmarkLayout.BAND_BOTTOM)) {
        val y = share * unit
        val half = PostmarkLayout.chord(y) / 2f
        drawLine(ink, Offset(centre - half, y), Offset(centre + half, y), strokeWidth = CardLayout.POSTMARK_INNER_RING.value)
    }
    val dayMiddle = (PostmarkLayout.BAND_TOP + PostmarkLayout.BAND_BOTTOM) / 2f * unit
    drawFitted(
        band.date,
        ink,
        Offset(centre, dayMiddle),
        centred = true,
        available =
            PostmarkLayout.chord(dayMiddle + band.date.lineHeight() / 2f) - 2f,
    )
    val timeTop = PostmarkLayout.BAND_BOTTOM * unit + 0.6f
    drawFitted(
        band.time,
        ink,
        Offset(centre, timeTop),
        centred = false,
        available =
            PostmarkLayout.chord(timeTop + 0.8f * band.time.lineHeight()) - 1f,
    )
}

private fun TextLayoutResult.lineHeight(): Float = getLineBottom(0) - getLineTop(0)

private fun TextLayoutResult.lineWidth(): Float = getLineRight(0) - getLineLeft(0)

/** Draws [layout] at [point] (its middle, or its top), shrunk about it when wider than [available] (never under the minimum). */
private fun DrawScope.drawFitted(
    layout: TextLayoutResult,
    ink: Color,
    point: Offset,
    centred: Boolean,
    available: Float,
) {
    val width = layout.lineWidth()
    val scale = if (width > available && width > 0f) max(available / width, PostmarkLayout.MIN_TEXT_SCALE) else 1f
    val topLeft = Offset(point.x - width / 2f, if (centred) point.y - layout.lineHeight() / 2f else point.y)
    withTransform({ scale(scale, scale, point) }) { drawText(layout, color = ink, topLeft = topLeft) }
}

/** One ring character: [degrees] clockwise from the top to its middle, [advance] its step along the ring. */
internal class PostmarkChar(
    val char: Char,
    val advance: Float,
    val degrees: Float,
)

/** A ring laid out: the fit [RingFits] gave and every printed (non-space) character of it, placed. */
internal class PostmarkRing(
    val fit: RingFit,
    val chars: List<PostmarkChar>,
)

/** What the postmark prints: its date and time, and its ring, made once per name and language. */
internal object PebblePostmarkText {
    private const val RING_LIMIT = 32

    private val rings = LinkedHashMap<String, PostmarkRing>()

    /**
     * The date (day, month and a two-digit year, numerals only, in the locale's order) and the time on the locale's
     * clock, in [zone]: an American reader must not read 06.10 as June.
     */
    fun stamp(
        at: Instant,
        zone: ZoneId,
        locale: Locale,
    ): Pair<String, String> = ObjectDates.shortNumericDate(at, zone, locale) to ObjectDates.time(at, zone, locale)

    /**
     * The ring for [name] on a baseline of [circumferencePx]: [RingFits] fitted with [measure] (the advance of a text
     * at a size, in the unit the circumference is in), every character placed on its arc, the name centred on the top.
     * Measured once per (name, language, circumference, [weightAdjustment]: the system's bold-text setting widens the
     * letters) and kept in a small memo, cleared whole when full (a Path shows a handful of emotions), so a row coming back
     * into view does not measure it again.
     */
    fun ring(
        name: String,
        circumferencePx: Float,
        locale: Locale,
        weightAdjustment: Int,
        measure: (text: String, sizeSp: Float) -> Float,
    ): PostmarkRing {
        val key = "${locale.toLanguageTag()}|$weightAdjustment|$circumferencePx|$name"
        synchronized(rings) { rings[key] }?.let { return it }
        val ring = layout(name, circumferencePx, locale, measure)
        synchronized(rings) {
            if (rings.size >= RING_LIMIT) rings.clear()
            rings[key] = ring
        }
        return ring
    }

    @VisibleForTesting
    val ringMemoCount: Int get() = synchronized(rings) { rings.size }

    /** Every character advances by its own measured width plus the fit's tracking, so the ring closes and its seam is an ordinary gap. */
    private fun layout(
        name: String,
        circumferencePx: Float,
        locale: Locale,
        measure: (String, Float) -> Float,
    ): PostmarkRing {
        val fit = RingFits.fit(name, circumferencePx, locale, measure)
        val radius = circumferencePx / (2f * PI.toFloat())
        val unitLength = fit.text.length / fit.repetitions
        val nameLength = unitLength - RingFits.SEPARATOR.length

        fun advance(c: Char) = measure(c.toString(), fit.sizeSp)
        var nameSpan = 0f
        for (k in 0 until nameLength) nameSpan += advance(fit.text[k]) + if (k < nameLength - 1) fit.trackingPx else 0f
        var arc = -nameSpan / 2f
        val chars = ArrayList<PostmarkChar>(fit.text.length)
        for (c in fit.text) {
            val advance = advance(c)
            if (!c.isWhitespace()) chars += PostmarkChar(c, advance, (arc + advance / 2f) / radius * 180f / PI.toFloat())
            arc += advance + fit.trackingPx
        }
        return PostmarkRing(fit, chars)
    }
}
