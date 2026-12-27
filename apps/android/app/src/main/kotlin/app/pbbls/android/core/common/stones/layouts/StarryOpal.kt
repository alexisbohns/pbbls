package app.pbbls.android.core.common.stones.layouts

import app.pbbls.android.core.common.stones.LayoutInput
import app.pbbls.android.core.common.stones.MaterialLayout
import app.pbbls.android.core.common.stones.PlacementOptions
import app.pbbls.android.core.common.stones.Pt
import app.pbbls.android.core.common.stones.StoneIntensity

/**
 * Starry opal, for a good moment with only bright feelings. The layout of
 * `packages/stones/src/concepts/starry-opal.ts`.
 */
internal object StarryOpal : MaterialLayout {
    override val stroke = 0.027

    /** The sign sits low on this stone, to leave the star its sky. */
    override fun placement(input: LayoutInput): PlacementOptions {
        val centre = input.field.centre
        return when (input.spec.size) {
            StoneIntensity.SMALL -> PlacementOptions(margin = 0.13, max = 0.4, centre = Pt(centre.x, centre.y - 0.19))
            StoneIntensity.MEDIUM -> PlacementOptions(margin = 0.15, max = 0.42, centre = Pt(centre.x, centre.y - 0.24))
            StoneIntensity.LARGE -> PlacementOptions(margin = 0.17, max = 0.44, centre = Pt(centre.x, centre.y - 0.27))
        }
    }

    override fun data(input: LayoutInput) = leafCutData(input, ::placement)
}
