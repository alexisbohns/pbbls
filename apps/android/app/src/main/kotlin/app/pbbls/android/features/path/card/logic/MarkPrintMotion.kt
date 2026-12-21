package app.pbbls.android.features.path.card.logic

/**
 * The mark's print (iOS `MarkPrintMotion`): one linear 0 to 1 over [DURATION_MS], read
 * through several windows, so every part reads the same clock. [swap] runs over 0–0.3 (the
 * unsealed object crossfades into the chosen model, drawn with its mark absent), [mark]
 * over 0–1 across 0.3–0.8 of the timeline (the pebble's mark lands, pressed at 0.6),
 * [blocks] over 0.6–1 (the bare page's blocks go out by 0.8, the pebble's come in by 1).
 * An object taller than the view plays one [CROSSFADE_MS] crossfade instead.
 */
internal object MarkPrintMotion {
    const val DURATION_MS = 1200
    const val CROSSFADE_MS = 250

    /** The mark presses into the object here, on the timeline: the haptic. */
    const val PRESS_AT = 0.6f

    private const val SWAP_END = 0.3f
    private const val MARK_START = 0.3f
    private const val MARK_END = 0.8f
    private const val BLOCKS_START = 0.6f
    private const val BLOCKS_SWITCH = 0.8f

    fun swap(t: Float): Float = ramp(t, 0f, SWAP_END)

    /** The mark's landing on the object; `mark(PRESS_AT)` is `PebbleMarkLanding.PRESS_AT`. */
    fun mark(t: Float): Float = ramp(t, MARK_START, MARK_END)

    /** The blocks' window: their slot's height eases from the bare page's to the pebble's. */
    fun blocks(t: Float): Float = ramp(t, BLOCKS_START, 1f)

    /** The bare blocks fade out over the window's first half (0.6–0.8)… */
    fun bareBlocksOut(t: Float): Float = ramp(t, BLOCKS_START, BLOCKS_SWITCH)

    /** …then the pebble's fade in over its second (0.8–1): never both at once. */
    fun pebbleBlocksIn(t: Float): Float = ramp(t, BLOCKS_SWITCH, 1f)

    /** The crossfade's blocks: out over its first half, in over its second. */
    fun firstHalf(t: Float): Float = ramp(t, 0f, 0.5f)

    fun secondHalf(t: Float): Float = ramp(t, 0.5f, 1f)

    /** The timeline for [elapsedMs] of a print (or a crossfade) [durationMs] long. */
    fun timeline(
        elapsedMs: Long,
        durationMs: Int,
    ): Float = (elapsedMs.toFloat() / durationMs).coerceIn(0f, 1f)

    private fun ramp(
        x: Float,
        start: Float,
        end: Float,
    ): Float = ((x - start) / (end - start)).coerceIn(0f, 1f)
}
