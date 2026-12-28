package app.pbbls.android.core.common.stones.layouts

import app.pbbls.android.core.common.stones.LayoutInput
import app.pbbls.android.core.common.stones.MaterialLayout

/**
 * Mended basalt, for a hard moment with mixed feelings: broken, then repaired with metal. The layout of
 * `packages/stones/src/concepts/mended-basalt.ts`, which is the shared rock's.
 */
internal class MendedBasalt : MaterialLayout {
    private val basalt = Basalt()

    override val stroke = 0.028

    override fun placement(input: LayoutInput) = basalt.placement(input)

    override fun data(input: LayoutInput) = basalt.data(input)
}
