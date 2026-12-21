package app.pbbls.android.core.designsystem.objects

import androidx.compose.ui.graphics.Color

/**
 * The tag's materials and inks (port of iOS `TagPalette`, board f2): the kraft card, its reinforcing ring and metal
 * eyelet, the string, the small white print, and the inks struck or written on the kraft. Physical colours, through
 * [ObjectMaterials.hex]; at night the materials are dimmed ([ObjectMaterials.dimmed]), the inks are not.
 */
object TagPalette {
    /** The kraft card's gradient at 174°. */
    val KRAFT_TOP: Color = ObjectMaterials.hex(0xEFE4CB)
    val KRAFT_BOTTOM: Color = ObjectMaterials.hex(0xE2D2B0)

    /** The reinforcing ring glued round the hole. */
    val RING_LIGHT: Color = ObjectMaterials.hex(0xE8DCC0)
    val RING_DARK: Color = ObjectMaterials.hex(0xD9C8A4)
    val RING_HIGHLIGHT: Color = ObjectMaterials.hex(0xFFFFFF, 0.6f)
    val RING_SHADOW: Color = ObjectMaterials.hex(0x503C1E, 0.25f)

    /** The eyelet, from the hole out: the hole, the inner lip, the barrel, its lit rim, the flange, its edge. */
    val EYELET_HOLE: Color = ObjectMaterials.hex(0xE9E0CF)
    val EYELET_LIP: Color = ObjectMaterials.hex(0x6F695E)
    val EYELET_BARREL: Color = ObjectMaterials.hex(0xC9C5BC)
    val EYELET_RIM: Color = ObjectMaterials.hex(0xF1EFE9)
    val EYELET_FLANGE: Color = ObjectMaterials.hex(0xA19C92)
    val EYELET_EDGE: Color = ObjectMaterials.hex(0x7D786E)
    val EYELET_GLINT: Color = ObjectMaterials.hex(0xFFFFFF, 0.85f)
    val EYELET_SHADOW: Color = ObjectMaterials.hex(0x281E14, 0.35f)

    /** The string: its fibre, its twist, the knot's strands (a shade deeper), the knot's core, and the turns seen behind the print. */
    val STRING: Color = ObjectMaterials.hex(0xC9B48C)
    val TWIST: Color = ObjectMaterials.hex(0x9C8762)
    val KNOT: Color = ObjectMaterials.hex(0xC3AD84)
    val KNOT_CORE: Color = ObjectMaterials.hex(0xB39D74)
    val STRING_BEHIND: Color = ObjectMaterials.hex(0xA8936C)

    /** The print's paper at 160°, its photo's bed, cut edge and sheen. */
    val PRINT_TOP: Color = ObjectMaterials.hex(0xFDFCF8)
    val PRINT_BOTTOM: Color = ObjectMaterials.hex(0xF3F0E8)
    val PHOTO_BED: Color = ObjectMaterials.hex(0x222222)
    val PHOTO_EDGE: Color = ObjectMaterials.hex(0x000000, 0.18f)
    val SHEEN: Color = ObjectMaterials.hex(0xFFFFFF, 0.2f)

    /** The struck inks: the date stamp and the emotion, berry on kraft. */
    val BERRY: Color = ObjectMaterials.hex(0x8E4955)

    /** The written title, the printed names, the excerpt. */
    val TITLE: Color = ObjectMaterials.hex(0x262127)
    val PEOPLE: Color = ObjectMaterials.hex(0x1D1B16)
    val EXCERPT: Color = ObjectMaterials.hex(0x3D372F)
}
