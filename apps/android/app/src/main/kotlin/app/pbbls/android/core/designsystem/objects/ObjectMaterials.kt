package app.pbbls.android.core.designsystem.objects

import androidx.compose.ui.graphics.Color

/**
 * The physical materials every moment object shares (port of iOS `ObjectMaterials`): the one hex builder the models'
 * palettes name their paper, kraft, plastic, string and metal through, the night's dim and the cast shadow, and the few
 * materials the shared parts draw (the grain's inks, the silver print's tone).
 *
 * The one deliberate exception to theme roles for moment objects, like [app.pbbls.android.core.designsystem.MagnetoColors]:
 * these are materials, not chrome. Inks and chrome stay on `MaterialTheme.colorScheme` and the Spine's colours; the
 * pebble's colour on its stone palette. It lives in `core` and so knows no feature type: the ink of each grain kind is
 * `grainInk` in `features/path/objects/forms`.
 *
 * Light and night share the materials, as the magnéto does: at night a material is multiplied by [dim] (here, colour by
 * colour, so no layer has to filter) and its cast shadow deepens ([cast]).
 */
object ObjectMaterials {
    /** An sRGB colour from `0xRRGGBB`: the only colour literal of the moment objects. */
    fun hex(
        rgb: Long,
        alpha: Float = 1f,
    ): Color =
        Color(
            red = ((rgb shr 16) and 0xFF) / 255f,
            green = ((rgb shr 8) and 0xFF) / 255f,
            blue = (rgb and 0xFF) / 255f,
            alpha = alpha,
        )

    // ---- Light and night ----

    /** Multiplied over a material at night. */
    val DIM_NIGHT: Color = hex(0xDBDBDB)

    /** [DIM_NIGHT] at night, white (no change) by day. */
    fun dim(night: Boolean): Color = if (night) DIM_NIGHT else Color.White

    /** This material under [night]'s dim: each channel multiplied, the alpha kept. */
    fun Color.dimmed(night: Boolean): Color {
        if (!night) return this
        return Color(red = red * DIM_NIGHT.red, green = green * DIM_NIGHT.green, blue = blue * DIM_NIGHT.blue, alpha = alpha)
    }

    /** An object's shadow on the ground: the magnéto's `cast`. */
    fun cast(night: Boolean): Color = if (night) hex(0x000000, 0.62f) else hex(0x463016, 0.30f)

    // ---- Shared materials ----

    /** The paper stock of a print or a sheet: the board's warm off-white, before the night's dim. */
    val PAPER_STOCK: Color = hex(0xF4EFE6)

    /** The paper grain's ink: the board's `--grain` colour matrix (.1, .08, .05). */
    val GRAIN_INK: Color = hex(0x1A140D)

    /** The fibre's ink: the board's `--fibre` (.2, .18, .15). */
    val FIBRE_INK: Color = hex(0x332E26)

    /** The kraft's ink: the board's `--kraft` (.25, .15, .06). */
    val KRAFT_INK: Color = hex(0x40260F)

    /** Kraft's lighter hairs, laid over its multiplied grain. */
    val KRAFT_LIGHT: Color = hex(0xF4E6CB)

    /** Moulded plastic's grain: a cool near-black, so a cassette shell does not read as paper. */
    val PLASTIC_INK: Color = hex(0x14161A)

    /** The silver print's warm tone, multiplied at 13 % (the board's `sepia(.13)`). */
    val SEPIA: Color = hex(0x704214)
}
