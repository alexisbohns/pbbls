package app.pbbls.android.features.path.objects.forms

/** SplitMix64, as iOS's `SplitMix64` (the postmark's): the same stream for the same seed on both surfaces. */
internal class SplitMix64(
    private var state: ULong,
) {
    fun next(): ULong {
        state += 0x9E37_79B9_7F4A_7C15uL
        var z = state
        z = (z xor (z shr 30)) * 0xBF58_476D_1CE4_E5B9uL
        z = (z xor (z shr 27)) * 0x94D0_49BB_1331_11EBuL
        return z xor (z shr 31)
    }

    /** A double in [0, 1), from the top 53 bits. */
    fun nextUnit(): Double = (next() shr 11).toDouble() / (1L shl 53).toDouble()
}
