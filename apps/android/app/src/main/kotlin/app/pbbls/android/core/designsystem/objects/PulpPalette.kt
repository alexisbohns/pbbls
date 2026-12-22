package app.pbbls.android.core.designsystem.objects

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * The moulded pulp of the pebble block, by scheme (port of iOS `PulpPalette`). Values are `0xRRGGBB` numbers, not
 * colours, because the block's ink is mixed and measured against them; [color] paints one, through [ObjectMaterials.hex].
 *
 * Light is the board's paper pulp. Dark is darker and cooler, with the same hollows. It has its own palette, so it is
 * never dimmed. [ink] and [muted] reach 4.5:1 on both [face] and [hollow] (pinned in `BlockInkTest`).
 */
@Immutable
data class PulpPalette(
    /** The raised surface of the box. */
    val face: Long,
    /** The hollow a cell is pressed into. */
    val hollow: Long,
    /** The lit rim of a hollow. */
    val lip: Long,
    /** The shadowed rim of a hollow. */
    val shade: Long,
    /** The floor of a figure cut into a hollow: a step below the hollow toward the shade. */
    val groove: Long,
    /** The shadowed top wall of a figure cut into a hollow: darker than the shade. */
    val wall: Long,
    /** The plain ink of values. */
    val ink: Long,
    /** The quieter ink (labels, the empty block's questions). */
    val muted: Long,
) {
    fun color(rgb: Long): Color = ObjectMaterials.hex(rgb)

    companion object {
        val LIGHT =
            PulpPalette(
                face = 0xDED6C6,
                hollow = 0xD3CBBB,
                lip = 0xE9E3D6,
                shade = 0xB9B09E,
                groove = 0xC6BDAA,
                wall = 0x9E9480,
                ink = 0x3B342B,
                muted = 0x5A5247,
            )

        val DARK =
            PulpPalette(
                face = 0x34363A,
                hollow = 0x2C2D2F,
                lip = 0x3F4146,
                shade = 0x1F2022,
                groove = 0x252628,
                wall = 0x141516,
                ink = 0xE6E1D8,
                muted = 0xB5B0A7,
            )

        fun of(night: Boolean): PulpPalette = if (night) DARK else LIGHT
    }
}
