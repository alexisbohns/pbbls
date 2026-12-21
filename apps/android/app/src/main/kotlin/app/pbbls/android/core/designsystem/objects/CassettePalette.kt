package app.pbbls.android.core.designsystem.objects

import androidx.compose.ui.graphics.Color

/**
 * The cassette's materials (port of iOS `CassettePalette`, boards i5 and k3): the magnéto's cream moulded plastic (its ramp,
 * edges, shade and glints, so the cassette reads as the machine's sibling), the label's paper and its printing, the smoked
 * window and the wound tape, the screws and the foot's holes. Physical colours, through [ObjectMaterials.hex]; at night
 * every material is dimmed ([ObjectMaterials.dimmed]), the inks are not. The pebble's colours (the hubs, the band, the
 * emotion) come from its stone palette.
 */
object CassettePalette {
    // ---- The shell (the magnéto's body) ----

    val SHELL_TOP: Color = ObjectMaterials.hex(0xFBF6EC)
    val SHELL_MIDDLE: Color = ObjectMaterials.hex(0xF2EADC)
    val SHELL_BOTTOM: Color = ObjectMaterials.hex(0xE6DBC8)

    /** The moulded edge under the shell, near then far. */
    val EDGE_NEAR: Color = ObjectMaterials.hex(0xCDBFA8)
    val EDGE_FAR: Color = ObjectMaterials.hex(0xC4B59B)

    /** The shade that rounds the shell's lower half, and its lit top and side. */
    val SHADE: Color = ObjectMaterials.hex(0x7A603C, 0.22f)

    /**
     * The shade at its deepest, where the shell turns under at its foot (1.5 × [SHADE]), and along its lower rim (1.4 ×):
     * their own alphas, never an opacity above 1.
     */
    val SHADE_DEEP: Color = ObjectMaterials.hex(0x7A603C, 0.33f)
    val SHADE_RIM: Color = ObjectMaterials.hex(0x7A603C, 0.308f)
    val GLINT: Color = ObjectMaterials.hex(0xFFFFFF, 0.95f)
    val SIDE_GLINT: Color = ObjectMaterials.hex(0xFFFFFF, 0.5f)
    val CONTACT: Color = ObjectMaterials.hex(0x463016, 0.18f)

    /** The lips of a step or a recess moulded into the shell: dark above, lit below. */
    val RECESS_SHADE: Color = ObjectMaterials.hex(0x78603C, 0.35f)
    val RECESS_LIGHT: Color = ObjectMaterials.hex(0xFFFFFF, 0.95f)

    // ---- The foot ----

    val FOOT_TOP: Color = ObjectMaterials.hex(0xE9E0D0)
    val FOOT_BOTTOM: Color = ObjectMaterials.hex(0xDDD1BD)
    val FOOT_EDGE: Color = ObjectMaterials.hex(0xB8A88E, 0.8f)

    /** The capstan and guide holes, through to the dark inside. */
    val HOLE: Color = ObjectMaterials.hex(0x2A2420)

    // ---- Screws ----

    val SCREW_LIGHT: Color = ObjectMaterials.hex(0xE4DCCD)
    val SCREW_DARK: Color = ObjectMaterials.hex(0xB9AE9B)
    val SCREW_RING: Color = ObjectMaterials.hex(0x9A8E7A)
    val SCREW_SLOT: Color = ObjectMaterials.hex(0x7D725F)

    // ---- The label ----

    val PAPER: Color = ObjectMaterials.hex(0xFBFAF6)
    val PAPER_FOOT: Color = ObjectMaterials.hex(0xF3EFE6)
    val PAPER_EDGE: Color = ObjectMaterials.hex(0xD8CFBE)

    /** The printed rule the title is written on. */
    val RULE: Color = ObjectMaterials.hex(0xB8AEA0)

    /** The printed side letter. */
    val SIDE: Color = ObjectMaterials.hex(0x1D1B16)

    /** The pen the title is written with, and the date's printing. */
    val PEN: Color = ObjectMaterials.hex(0x24252F)
    val DATE: Color = ObjectMaterials.hex(0x4A453D)

    /** The light that crosses the band's printing. */
    val BAND_SHEEN: Color = ObjectMaterials.hex(0xFFFFFF, 0.12f)

    // ---- The window (the magnéto's smoked glass) ----

    val GLASS_CENTRE: Color = ObjectMaterials.hex(0x36302A)
    val GLASS_MIDDLE: Color = ObjectMaterials.hex(0x211D19)
    val GLASS_EDGE: Color = ObjectMaterials.hex(0x1A1714)
    val GLASS_DEPTH: Color = ObjectMaterials.hex(0x000000, 0.55f)
    val GLASS_FOOT: Color = ObjectMaterials.hex(0xFFFFFF, 0.1f)
    val GLARE: Color = ObjectMaterials.hex(0xFFFFFF)

    /** The smoke over the reels: they sit behind the glass. */
    val SMOKE: Color = ObjectMaterials.hex(0x1A1714, 0.1f)

    // ---- Tape and reels ----

    val TAPE_LIGHT: Color = ObjectMaterials.hex(0x6B4330)
    val TAPE_MIDDLE: Color = ObjectMaterials.hex(0x45291D)
    val TAPE_EDGE: Color = ObjectMaterials.hex(0x2B1912)
    val TAPE_RING: Color = ObjectMaterials.hex(0x2B1912, 0.3f)
    val HUB_LIGHT: Color = ObjectMaterials.hex(0xFFFDF8)
    val HUB_DARK: Color = ObjectMaterials.hex(0xDDD4C4)
    val HUB_RING: Color = ObjectMaterials.hex(0xB9B0A2)
    val HUB_TOOTH: Color = ObjectMaterials.hex(0x2A2522)
    val HUB_SHADE: Color = ObjectMaterials.hex(0x000000, 0.3f)
    val HUB_GLINT: Color = ObjectMaterials.hex(0xFFFFFF, 0.45f)
}
