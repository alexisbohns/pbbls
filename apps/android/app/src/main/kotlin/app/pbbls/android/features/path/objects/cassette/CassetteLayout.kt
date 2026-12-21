package app.pbbls.android.features.path.objects.cassette

import androidx.compose.ui.graphics.Color
import app.pbbls.android.core.designsystem.LightScheme
import app.pbbls.android.features.path.objects.forms.ObjectDates
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * The cassette's measures (port of iOS `CassetteLayout`, board i5: the 300 px shell is 100u) and the few pure choices it
 * makes: the label's date line and the band's ink. Every measure is in units of the shell's width (`u = width / 100`);
 * the label's parts are in the label's own frame, from its top left corner.
 */
internal object CassetteLayout {
    /** The shell's width over its height: a compact cassette, 100 × 63.3u. */
    const val ASPECT = 1.58f

    /** Every model names a fixed count, so the Path and the opened page agree. */
    const val NAMED_IN_FULL = 3

    // ---- Shell ----

    const val CORNER = 3f

    /** The moulded step that runs round the shell, in from its edge. */
    const val RIM_INSET = 1.7f
    const val RIM_CORNER = 2f

    /** The four screws: their side, and their centres in from each edge. */
    const val SCREW = 2.4f
    const val SCREW_INSET = 4.2f
    const val FOOT_BASE = 60f
    const val FOOT_TOP = 46f
    const val FOOT_HEIGHT = 13f

    /** The foot's holes from the shell's centre line and its lower edge (board i5). */
    const val CAPSTAN = 3.3f
    const val CAPSTAN_X = 17.3f
    const val CAPSTAN_UP = 6.6f
    const val GUIDE_HOLE = 1.7f
    const val GUIDE_X = 10f
    const val GUIDE_UP = 4f
    const val HEAD_SLOT_WIDTH = 8f
    const val HEAD_SLOT_HEIGHT = 4f
    const val HEAD_SLOT_UP = 7.3f

    /** The fifth screw, at the foot's top centre. */
    const val FOOT_SCREW_UP = 10.6f

    // ---- Label ----

    const val LABEL_SIDE = 6f
    const val LABEL_TOP = 4f
    const val LABEL_HEIGHT = 44f
    const val LABEL_CORNER = 0.8f

    /** The writing's room: from the label's leading edge, and short of its trailing edge. */
    const val WRITING_LEADING = 4f
    const val WRITING_TRAILING = 6f
    const val WRITING_TOP = 3.2f
    const val SIDE = 6f
    const val TITLE = 7.5f
    const val DATE = 3.2f
    const val RULE = 0.2f
    const val SIDE_GAP = 2.4f

    /** The band across the label's foot. */
    const val BAND = 9f
    const val MARK = 3f
    const val NAMES = 2.6f
    const val NAMES_TRACKING = 0.13f

    /** The stamp and the emotion under it, centred on this distance from the label's leading edge. */
    const val STAMP = 12f
    const val STAMP_CENTRE = 11f
    const val EMOTION = 2.4f
    const val EMOTION_TRACKING = 0.18f

    // ---- Window ----

    /** The cut in the label that shows the shell, centred on the shell. */
    const val WINDOW_WIDTH = 44f
    const val WINDOW_HEIGHT = 15f
    const val WINDOW_TOP = 17.2f
    const val WINDOW_CORNER = 2f

    /** The smoked glass inside the cut. */
    const val GLASS_INSET = 1.3f
    const val GLASS_CORNER = 1.3f

    /** The reels' centres either side of the window's centre, their hubs and the wound tape. */
    const val REEL_OFFSET = 12.3f
    const val HUB = 9f
    const val HUB_CENTRE = 5.4f
    const val SUPPLY_PACK = 17.4f
    const val TAKE_UP_PACK = 11.4f

    // ---- Pure choices ----

    /**
     * The date printed on the label: "SUN 11/22/2026 · 4:05 PM", "DIM 22/11/2026 · 16:05", in the date locale's order and
     * hour cycle.
     */
    fun dateLine(
        at: Instant,
        zone: ZoneId,
        locale: Locale,
    ): String {
        val day = ObjectDates.shortWeekday(at, zone, locale).uppercase(locale)
        val numeric = ObjectDates.numericDate(at, zone, locale)
        val time = ObjectDates.time(at, zone, locale).uppercase(locale)
        return "$day $numeric · $time"
    }

    /** WCAG relative luminance of an sRGB colour (gamma-encoded components, 0…1). */
    fun luminance(
        red: Float,
        green: Float,
        blue: Float,
    ): Float {
        fun linear(c: Float): Double = if (c <= 0.04045f) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        return (0.2126 * linear(red) + 0.7152 * linear(green) + 0.0722 * linear(blue)).toFloat()
    }

    /** WCAG relative luminance of [color] (an opaque sRGB colour). */
    fun luminance(color: Color): Float = luminance(color.red, color.green, color.blue)

    /**
     * The band's two inks, read once from the day's roles (the band is printed: its inks are the day's whatever the
     * scheme): `onSurface`, the dark one, and `onPrimary`, the light one.
     */
    val DARK_INK_LUMINANCE: Float = luminance(LightScheme.onSurface)
    val LIGHT_INK_LUMINANCE: Float = luminance(LightScheme.onPrimary)

    /** The WCAG contrast ratio between two relative luminances. */
    fun contrast(
        a: Float,
        b: Float,
    ): Float = (max(a, b) + 0.05f) / (min(a, b) + 0.05f)

    /** Whether the band's people print in the dark ink: when it contrasts more with the band than the light ink does. */
    fun bandTakesDarkInk(luminance: Float): Boolean = contrast(luminance, DARK_INK_LUMINANCE) > contrast(luminance, LIGHT_INK_LUMINANCE)
}
