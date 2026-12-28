package app.pbbls.android.core.common.stones.layouts

import app.pbbls.android.core.common.stones.LayoutInput
import app.pbbls.android.core.common.stones.MaterialLayout
import app.pbbls.android.core.common.stones.PlacementOptions

/** River nicolo, for mixed feelings in an ordinary moment. The layout of `packages/stones/src/concepts/nicolo.ts`. */
internal object Nicolo : MaterialLayout {
    override fun placement(input: LayoutInput) = PlacementOptions(margin = 0.29, max = 0.48)

    override fun data(input: LayoutInput) = leafCutData(input, ::placement)
}
