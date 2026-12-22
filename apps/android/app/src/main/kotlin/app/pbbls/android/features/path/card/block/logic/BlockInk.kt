package app.pbbls.android.features.path.card.block.logic

import app.pbbls.android.core.designsystem.objects.PulpPalette
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.features.path.objects.cassette.CassetteLayout

/** The emotion's ink on the pulp, stepped until it reads. Mirrors iOS `BlockInk`. */
object BlockInk {
    const val MINIMUM_CONTRAST = 4.5f

    private const val STEP = 0.08f
    private const val MAX_STEPS = 12

    private val BLACK = BlockRGB(0x000000)
    private val WHITE = BlockRGB(0xFFFFFF)

    /** The surfaces text sits on: face and hollow. */
    fun grounds(pulp: PulpPalette): List<BlockRGB> = listOf(BlockRGB(pulp.face), BlockRGB(pulp.hollow))

    /** The ink's contrast on the pulp: the worst over its [grounds]. */
    fun contrast(
        ink: BlockRGB,
        pulp: PulpPalette,
    ): Float = grounds(pulp).minOf { CassetteLayout.contrast(ink.luminance, it.luminance) }

    /**
     * The emotion's own colour, deepened (light) or lightened (night) until it reaches [MINIMUM_CONTRAST] on the pulp.
     * Light starts from `shaded`, night from `secondary`; `dark_color` is not used (it is near-black in the seed, so it
     * would read as plain ink). A null palette or an unreadable hex gives the pulp's plain ink.
     */
    fun emotion(
        palette: EmotionPalette?,
        night: Boolean,
    ): BlockRGB {
        val pulp = PulpPalette.of(night)
        val start = palette?.let { BlockRGB.parse(if (night) it.secondaryHex else it.shadedHex) }
        var ink = start ?: return BlockRGB(pulp.ink)
        val target = if (night) WHITE else BLACK
        var steps = 0
        while (contrast(ink, pulp) < MINIMUM_CONTRAST && steps < MAX_STEPS) {
            ink = ink.mixed(toward = target, k = STEP)
            steps++
        }
        return ink
    }
}
