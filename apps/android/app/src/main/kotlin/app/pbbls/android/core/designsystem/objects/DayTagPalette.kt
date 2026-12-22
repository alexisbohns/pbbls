package app.pbbls.android.core.designsystem.objects

import androidx.compose.ui.graphics.Color

/**
 * The day tags' materials and inks (port of iOS `DayTagPalette`), through [ObjectMaterials.hex]. At night the paper and
 * tape are dimmed ([ObjectMaterials.dimmed]); the black tape gains a lit rim instead, or it would sink into the night's
 * ground, and the corners and the masking tape have night values of their own.
 */
object DayTagPalette {
    // ---- Embossed tape ----

    /** The tape's black plastic, lit from above: a gloss at the top, a rolled edge at the foot. */
    val TAPE_STOPS: List<Pair<Float, Color>> =
        listOf(
            0f to ObjectMaterials.hex(0x3B3B40),
            0.16f to ObjectMaterials.hex(0x1F1F23),
            0.62f to ObjectMaterials.hex(0x121215),
            1f to ObjectMaterials.hex(0x1D1D21),
        )

    /** The tape's own black, under its cast shadows. */
    val TAPE_BODY: Color = ObjectMaterials.hex(0x121215)

    /** The gloss band's light, the lit top edge and the night rim. */
    val TAPE_GLOSS: Color = ObjectMaterials.hex(0xFFFFFF, 0.10f)
    val TAPE_EDGE_LIGHT: Color = ObjectMaterials.hex(0xFFFFFF, 0.24f)
    val TAPE_EDGE_DARK: Color = ObjectMaterials.hex(0x000000, 0.7f)
    val TAPE_NIGHT_RIM: Color = ObjectMaterials.hex(0xFFFFFF, 0.16f)

    /** The plastic's tooth, light on black. */
    val TAPE_TOOTH: Color = ObjectMaterials.hex(0xFFFFFF)

    /** A raised letter: the plastic whitened where the die stretched it. */
    val LETTER_TOP: Color = ObjectMaterials.hex(0xF3F2EC)
    val LETTER_BOTTOM: Color = ObjectMaterials.hex(0xC6C5BE)

    /** The haze of stretched plastic round each letter. */
    val LETTER_HAZE: Color = ObjectMaterials.hex(0xFFFFFF, 0.22f)

    /** The die's lit edge (above, before) and the letter's shade (below, after). */
    val LETTER_LIGHT: Color = ObjectMaterials.hex(0xFFFFFF, 0.5f)
    val LETTER_SHADE: Color = ObjectMaterials.hex(0x000000, 0.9f)

    /** The die's square impression round each letter. */
    val DIE_PLATE: Color = ObjectMaterials.hex(0xFFFFFF, 0.035f)

    // ---- Typed strip ----

    val STRIP_TOP: Color = ObjectMaterials.hex(0xFFFEF9)
    val STRIP_BOTTOM: Color = ObjectMaterials.hex(0xF4EFE2)
    val STRIP_EDGE: Color = ObjectMaterials.hex(0x3C301E, 0.22f)
    val STRIP_LIGHT: Color = ObjectMaterials.hex(0xFFFFFF, 0.7f)

    /** The ribbon's ink. */
    val RIBBON_BLACK: Color = ObjectMaterials.hex(0x24201B)

    // ---- Photo corners ----

    val CARD_TOP: Color = ObjectMaterials.hex(0xFFFDF6)
    val CARD_BOTTOM: Color = ObjectMaterials.hex(0xF6F0E2)
    val CARD_EDGE: Color = ObjectMaterials.hex(0x3C301E, 0.16f)

    /** The corners' black paper, a little lighter at the fold of the pocket's mouth. */
    val CORNER_TOP: Color = ObjectMaterials.hex(0x2A2724)
    val CORNER_BOTTOM: Color = ObjectMaterials.hex(0x151412)
    val CORNER_FOLD: Color = ObjectMaterials.hex(0xFFFFFF, 0.18f)
    val CORNER_SHADE: Color = ObjectMaterials.hex(0x000000, 0.28f)

    /** The night's corners: the black paper lit enough to hold on the dark ground. */
    val CORNER_NIGHT_TOP: Color = ObjectMaterials.hex(0x55504A)
    val CORNER_NIGHT_BOTTOM: Color = ObjectMaterials.hex(0x3A3632)

    /** The fountain pen. */
    val PEN_INK: Color = ObjectMaterials.hex(0x23201C)

    // ---- Masking tape ----

    /** The crêpe paper, translucent by day; denser by night so it is not lost. */
    val MASKING_TOP: Color = ObjectMaterials.hex(0xE9D8AE, 0.78f)
    val MASKING_BOTTOM: Color = ObjectMaterials.hex(0xDDC99B, 0.78f)
    val MASKING_NIGHT_TOP: Color = ObjectMaterials.hex(0xE2D1A6, 0.92f)
    val MASKING_NIGHT_BOTTOM: Color = ObjectMaterials.hex(0xD3BF90, 0.92f)
    val MASKING_EDGE: Color = ObjectMaterials.hex(0x7D6638, 0.3f)

    /** The felt pen. */
    val FELT_INK: Color = ObjectMaterials.hex(0x1D1B16)
}
