package app.pbbls.android.core.designsystem.objects

import androidx.compose.ui.graphics.Color

/**
 * The telegram's materials and inks (port of iOS `TelegramPalette`, boards h7 and k2): the fibrous form, its printed blue-grey
 * rules and labels, the pasted strips of tape and their black capitals. Physical colours, through [ObjectMaterials.hex]; at
 * night the form and the tape are dimmed ([ObjectMaterials.dimmed]), the inks are not.
 */
object TelegramPalette {
    /** The form's stock at 170°. */
    val PAPER_TOP: Color = ObjectMaterials.hex(0xF3EEE0)
    val PAPER_BOTTOM: Color = ObjectMaterials.hex(0xEAE3D0)

    /** The form's cut edge (the board's 0.5 px ring), its lit top and its pressed lip. */
    val PAPER_EDGE: Color = ObjectMaterials.hex(0x463A24, 0.28f)
    val EDGE_LIGHT: Color = ObjectMaterials.hex(0xFFFFFF, 0.7f)
    val PAPER_LIP: Color = ObjectMaterials.hex(0xD3C9B4)

    /** The printed form: header, rules and the inner frame. */
    val FORM: Color = ObjectMaterials.hex(0x3F5569)

    /** The boxes' labels. */
    val LABEL: Color = ObjectMaterials.hex(0x4F6274)

    /** What the office filled in: the figures and the people. */
    val ENTRY: Color = ObjectMaterials.hex(0x1D1B16)

    /** The strip of tape, a shade brighter than the form. */
    val TAPE_TOP: Color = ObjectMaterials.hex(0xFBF8EF)
    val TAPE_BOTTOM: Color = ObjectMaterials.hex(0xF4F0E4)
    val TAPE_EDGE: Color = ObjectMaterials.hex(0x3C301E, 0.25f)
    val TAPE_SHADOW: Color = ObjectMaterials.hex(0x281E0F, 0.18f)

    /** The message's printed capitals. */
    val TAPE_INK: Color = ObjectMaterials.hex(0x1D1B16)
}
