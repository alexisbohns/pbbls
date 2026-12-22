package app.pbbls.android.core.designsystem.objects

import androidx.compose.ui.graphics.Color

/**
 * The old print's materials and inks (port of iOS `OldPrintPalette`, board g6): the white paper, the black frame and its
 * printed edge, the photo's bed, and the inks of the margin. Physical colours, through [ObjectMaterials.hex]; at night
 * the paper and the frame are dimmed ([ObjectMaterials.dimmed]), the inks are not.
 */
object OldPrintPalette {
    /** The paper's gradient at 160°: the board's `#F8F6F1 → #F1EEE7` round the brief's `#F4F1EA`. */
    val PAPER_TOP: Color = ObjectMaterials.hex(0xF8F6F1)
    val PAPER: Color = ObjectMaterials.hex(0xF4F1EA)
    val PAPER_BOTTOM: Color = ObjectMaterials.hex(0xF1EEE7)

    /** The paper's lit top edge (the board's inset highlight). */
    val EDGE_LIGHT: Color = ObjectMaterials.hex(0xFFFFFF, 0.95f)

    /** The frame: the negative's black border, printed. */
    val FRAME: Color = ObjectMaterials.hex(0x141210)

    /** The frame's outer hairline. */
    val FRAME_LINE: Color = ObjectMaterials.hex(0x000000, 0.3f)

    /** The edge markings, printed light in the frame's foot. */
    val EDGE_INK: Color = ObjectMaterials.hex(0xD8D0C2, 0.85f)

    /** The photo's bed before (and around) the picture. */
    val PHOTO_BED: Color = ObjectMaterials.hex(0x222222)

    /** The photo's cut edge. */
    val PHOTO_EDGE: Color = ObjectMaterials.hex(0x000000, 0.4f)

    /** The vignette's warm dark, at the corners of the picture. */
    val VIGNETTE: Color = ObjectMaterials.hex(0x140F0A, 0.22f)

    /** The faint sheen across the picture. */
    val SHEEN: Color = ObjectMaterials.hex(0xFFFFFF, 0.12f)

    /** The title, in mono. */
    val TITLE: Color = ObjectMaterials.hex(0x1F1D18)

    /** The people's names and marks. */
    val PEOPLE: Color = ObjectMaterials.hex(0x2B2822)

    /** The emotion, in mono. */
    val EMOTION: Color = ObjectMaterials.hex(0x6A645A)
}
