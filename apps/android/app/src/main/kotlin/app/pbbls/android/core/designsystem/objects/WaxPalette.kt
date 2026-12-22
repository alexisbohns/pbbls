package app.pbbls.android.core.designsystem.objects

/**
 * The burnt-sienna wax of the pebble block's seals (port of iOS `WaxSealArt`), as `0xRRGGBB` numbers painted through
 * [ObjectMaterials.hex]. One wax in either scheme: a seal is not dimmed at night.
 */
object WaxPalette {
    /** The body and the flat face. */
    const val SIENNA: Long = 0xA0522D

    /** The lit side of the rim and of everything pressed. */
    const val RIM: Long = 0xB8683F

    /** The shaded side. */
    const val DEEP: Long = 0x7A3B1E

    /** The soft shine on the rim's lit shoulder. */
    const val SHEEN: Long = 0xF2C8A4

    /** The shadow the wax casts on the pulp. */
    const val CAST: Long = 0x2E1608
}
