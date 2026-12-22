package app.pbbls.android.features.path.card.block.logic

import androidx.compose.ui.graphics.Color
import app.pbbls.android.core.designsystem.objects.ObjectMaterials
import app.pbbls.android.features.path.objects.cassette.CassetteLayout
import kotlin.math.roundToLong

/**
 * An sRGB colour as numbers (channels 0…1), so the pebble block can mix it and measure its contrast without a round trip
 * through [Color]. Mirrors iOS `BlockRGB`.
 */
data class BlockRGB(
    val red: Float,
    val green: Float,
    val blue: Float,
) {
    /** From `0xRRGGBB`. */
    constructor(rgb: Long) : this(
        red = ((rgb shr 16) and 0xFF) / 255f,
        green = ((rgb shr 8) and 0xFF) / 255f,
        blue = (rgb and 0xFF) / 255f,
    )

    /** WCAG relative luminance. */
    val luminance: Float get() = CassetteLayout.luminance(red, green, blue)

    /** This colour moved [k] (0…1) of the way toward [toward]. */
    fun mixed(
        toward: BlockRGB,
        k: Float,
    ): BlockRGB =
        BlockRGB(
            red = red + (toward.red - red) * k,
            green = green + (toward.green - green) * k,
            blue = blue + (toward.blue - blue) * k,
        )

    /** As a [Color], through [ObjectMaterials.hex]: channels round to the 8 bits a display shows anyway. */
    val color: Color get() = ObjectMaterials.hex((byte(red) shl 16) or (byte(green) shl 8) or byte(blue))

    private fun byte(channel: Float): Long = (channel.coerceIn(0f, 1f) * 255f).roundToLong()

    companion object {
        /**
         * From `#RRGGBB` or `#RRGGBBAA` (the alpha byte is dropped), the `#` optional and surrounding whitespace
         * tolerated, as iOS does. Hex digits only: anything else, a sign included, is null.
         */
        fun parse(hex: String): BlockRGB? {
            val digits = hex.trim().removePrefix("#")
            if (digits.length != 6 && digits.length != 8) return null
            // Checked by hand: `toLong(16)` would take a sign.
            if (!digits.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
            return BlockRGB(digits.take(6).toLong(16))
        }
    }
}
