package app.pbbls.android.features.path.objects.telegram

import androidx.annotation.VisibleForTesting
import app.pbbls.android.features.path.objects.forms.ObjectShadowLayer
import kotlin.math.ceil

/**
 * The telegram's measures (port of iOS `TelegramObject.Measure`, board h7: 336 px = 100u), in units of the form's width
 * (`u = width / 100`). The form's height is `width / 1.36` whatever the message.
 */
internal object TelegramLayout {
    /** The form's width over its height: constant, whatever the message. */
    const val FORM_ASPECT = 1.36f

    /** Every model names a fixed count, so the Path and the opened page agree. */
    const val NAMED_IN_FULL = 3

    const val CORNER = 0.6f
    const val TOP = 3.6f
    const val SIDE = 4.2f
    const val INNER_INSET = 1.8f
    const val INNER_RULE = 0.25f
    const val INNER_RULE_ALPHA = 0.7f
    const val HEADER = 5f
    const val HEADER_TRACKING = 0.3f
    const val HEADER_TOP = 0.9f
    const val HEADER_BOTTOM = 1.8f
    const val HEADER_SIDE = 0.6f
    const val LABEL = 1.8f
    const val LABEL_TRACKING = 0.2f
    const val VALUE = 3f
    const val VALUE_WEIGHT = 600
    const val MONO_LINE_HEIGHT = 1.28f
    const val CELL_GAP = 1.2f
    const val CELL_TOP = 1.2f
    const val CELL_BOTTOM = 1.5f
    const val CELL_SIDE = 1.5f
    const val ADDRESSEE = 6.4f
    const val ADDRESSEE_GAP = 3f
    const val MARK = 3f
    const val NAMES = 3.1f
    const val NAMES_TRACKING = 0.12f
    const val BODY_TOP = 3.6f
    const val BODY_SIDE = 1.2f
    const val STRIP = 3f
    const val STRIP_TRACKING = 0.08f
    const val STRIP_GAP = 1.2f
    const val STRIP_TOP = 0.9f
    const val STRIP_BOTTOM = 0.6f
    const val POSTMARK = 24f

    /** Inclusive Sans's own line, as a multiple of its size. */
    const val CAPS_LINE_HEIGHT = 1.2f

    /** A strip's height: its padding around one line of tape. */
    const val STRIP_HEIGHT = STRIP_TOP + STRIP * CAPS_LINE_HEIGHT + STRIP_BOTTOM

    /** From a strip's top to the next one's. */
    const val STRIP_PITCH = STRIP_HEIGHT + STRIP_GAP

    /** The postmark's centre from the trailing and bottom edges. */
    const val POSTMARK_CENTRE = 15f

    /** The text's own minimum when a line is squeezed, as iOS's `minimumScaleFactor`. */
    const val HEADER_MIN_SCALE = 0.6f
    const val CELL_MIN_SCALE = 0.7f

    /** The rules: the header's, then the grid's, the addressee's and the box dividers'. */
    const val HEADER_RULE = 0.5f
    const val RULE = 0.2f
    const val RULE_MIN_DP = 0.4f

    /*
     * Where each thing on the form sits, from the form's top, added up in units in reading order. Each is placed there and
     * rounded to a pixel once, never stacked: stacked, every rounded padding, rule and line moved what followed it, by up to
     * 8 px between the Path's width and the opened page's, and the two drawings cross-faded in flight doubled the words.
     */
    const val HEADER_LINE = HEADER * CAPS_LINE_HEIGHT
    const val HEADER_TEXT_TOP = TOP + HEADER_TOP
    const val HEADER_RULE_TOP = HEADER_TEXT_TOP + HEADER_LINE + HEADER_BOTTOM
    const val GRID_TOP = HEADER_RULE_TOP + HEADER_RULE

    const val LABEL_LINE = LABEL * CAPS_LINE_HEIGHT
    const val VALUE_LINE = VALUE * MONO_LINE_HEIGHT
    const val LABEL_TOP = GRID_TOP + CELL_TOP
    const val VALUE_TOP = LABEL_TOP + LABEL_LINE + CELL_GAP
    const val GRID_HEIGHT = CELL_TOP + LABEL_LINE + CELL_GAP + VALUE_LINE + CELL_BOTTOM
    const val GRID_RULE_TOP = GRID_TOP + GRID_HEIGHT

    const val NAMES_LINE = NAMES * CAPS_LINE_HEIGHT
    const val ADDRESSEE_TOP = GRID_RULE_TOP + RULE
    const val ADDRESSEE_RULE_TOP = ADDRESSEE_TOP + ADDRESSEE

    /** "To" and the names, each centred on the addressee's row by its own line. */
    const val TO_TOP = ADDRESSEE_TOP + (ADDRESSEE - LABEL_LINE) / 2
    const val NAMES_TOP = ADDRESSEE_TOP + (ADDRESSEE - NAMES_LINE) / 2
    const val DASH_TOP = ADDRESSEE_TOP + (ADDRESSEE - VALUE_LINE) / 2

    /** The first strip's top. */
    const val STRIPS_TOP = ADDRESSEE_RULE_TOP + RULE + BODY_TOP

    /** The form's lit top edge, its cut edge and its lip. */
    const val EDGE_LIGHT = 0.3f
    const val EDGE_LIGHT_MIN_DP = 0.5f
    const val EDGE = 0.15f
    const val EDGE_MIN_DP = 0.4f
    const val LIP_X = 0.15f
    const val LIP_Y = 0.3f

    /** The tape's edge and its soft shadow. */
    const val TAPE_EDGE = 0.12f
    const val TAPE_EDGE_MIN_DP = 0.33f
    const val TAPE_SHADOW_SIGMA = 0.2f
    const val TAPE_SHADOW_X = 0.1f
    const val TAPE_SHADOW_Y = 0.2f

    /** Each strip's hand: degrees and a leading shift in units, after the board's. */
    val TILTS: List<Float> = listOf(-0.4f, 0.3f, -0.2f, 0.25f)
    val SHIFTS: List<Float> = listOf(0f, 0.6f, -0.3f, 0.3f)

    /** The board's near and deep shadows, drawn nearly straight down as the siblings' fall. */
    val SHADOWS =
        listOf(
            ObjectShadowLayer(opacity = 0.45f, radius = 0.75f, x = 0.3f, y = 1.2f),
            ObjectShadowLayer(opacity = 0.93f, radius = 3.9f, x = 1.2f, y = 4.8f, inset = 2.4f),
        )

    /** The strip's room: the width a line may take, in units, inside its tape's padding. */
    fun stripRoom(): List<Float> = TelegramStrips.stripWidths.map { it - 2 * TelegramStrips.TAPE_PADDING }

    /** Enough for every telegram on a screen at two widths; cleared, not evicted, past it (iOS's memo is the same size). */
    private const val STRIP_LIMIT = 64

    private val memo = LinkedHashMap<String, List<String>>()
    private var cuts = 0

    /** How many strips are remembered. */
    val memoCount: Int get() = synchronized(memo) { memo.size }

    /** How many messages have been cut (measured) since the process began: a message remembered is not cut again. */
    @VisibleForTesting
    val cutCount: Int get() = synchronized(memo) { cuts }

    /** Forgets every remembered cut. For tests. */
    @VisibleForTesting
    fun forgetStrips() = synchronized(memo) { memo.clear() }

    /**
     * The message cut into strips at [unit] pixels a unit, each line measured by [measure] (the strip's own text style, in
     * pixels, rounded up as iOS rounds) and kept within its strip. Measured once per message and what the measure reads,
     * then remembered in a small memo (iOS's `TelegramStrips.layout`): a telegram coming back into view does not measure
     * its text again. [reads] names everything the measure depends on besides the message and [unit]: the strip's size in
     * pixels, its tracking, the density and font scale, the language the fallback fonts are chosen for.
     */
    fun strips(
        message: String,
        unit: Float,
        reads: String = "",
        measure: (String) -> Float,
    ): List<String> {
        val key = "$reads|$unit|$message"
        synchronized(memo) { memo[key] }?.let { return it }
        val lines = TelegramStrips.lines(message, stripRoom().map { it * unit }) { ceil(measure(it)) }
        synchronized(memo) {
            if (memo.size >= STRIP_LIMIT) memo.clear()
            memo[key] = lines
            cuts += 1
        }
        return lines
    }
}
