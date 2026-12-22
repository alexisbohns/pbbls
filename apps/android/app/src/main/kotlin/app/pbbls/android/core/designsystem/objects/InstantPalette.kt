package app.pbbls.android.core.designsystem.objects

import androidx.compose.ui.graphics.Color

/**
 * The instant print's materials and inks (port of iOS `InstantPalette`, board l1 prise 1): the print's matte white, the
 * photo's dark bed, and the three inks written in its bottom margin. Physical colours, through [ObjectMaterials.hex];
 * at night the paper's colours are dimmed ([ObjectMaterials.dimmed]), the photo and the inks are not.
 */
object InstantPalette {
    /** The paper's gradient at 172°: `#FBFAF6 → #F5F3EC (70 %) → #F1EFE7`. */
    val PAPER_TOP: Color = ObjectMaterials.hex(0xFBFAF6)
    val PAPER_MIDDLE: Color = ObjectMaterials.hex(0xF5F3EC)
    val PAPER_BOTTOM: Color = ObjectMaterials.hex(0xF1EFE7)

    /** The print's lit top edge and its lit sides (the board's inset highlights). */
    val EDGE_LIGHT: Color = ObjectMaterials.hex(0xFFFFFF, 0.95f)

    /** The print's lower edge, turned from the light. */
    val EDGE_SHADE: Color = ObjectMaterials.hex(0x000000, 0.06f)

    /** The photo's window before (and around) the picture. */
    val PHOTO_BED: Color = ObjectMaterials.hex(0x1D1B18)

    /** The window's cut edge and its inner shade. */
    val PHOTO_EDGE: Color = ObjectMaterials.hex(0x000000, 0.45f)
    val PHOTO_SHADE: Color = ObjectMaterials.hex(0x000000, 0.35f)

    /** The vignette's warm dark, at the corners of the picture. */
    val VIGNETTE: Color = ObjectMaterials.hex(0x1E140A, 0.2f)

    /** The glossy sheen across the picture. */
    val SHEEN: Color = ObjectMaterials.hex(0xFFFFFF, 0.2f)

    /** The title in the hand. */
    val TITLE: Color = ObjectMaterials.hex(0x1D1B16)

    /** The date, in mono. */
    val DATE: Color = ObjectMaterials.hex(0x4A463E)

    /** The people's names and marks. */
    val PEOPLE: Color = ObjectMaterials.hex(0x2B2822)
}
