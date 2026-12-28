package app.pbbls.android.core.common.stones.layouts

import app.pbbls.android.core.common.stones.LayoutInput
import app.pbbls.android.core.common.stones.MaterialLayout
import app.pbbls.android.core.common.stones.PlacementOptions

/**
 * White opal, for a good moment with only bright feelings. The layout of `packages/stones/src/concepts/starry-opal.ts`,
 * whose id is older than this look.
 */
internal object StarryOpal : MaterialLayout {
    override fun placement(input: LayoutInput) = PlacementOptions(margin = 0.21, max = 0.52, centre = input.field.centre)

    override fun data(input: LayoutInput) = emptyList<DoubleArray>()
}
