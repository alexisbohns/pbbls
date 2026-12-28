package app.pbbls.android.core.common.stones.layouts

import app.pbbls.android.core.common.stones.LayoutInput
import app.pbbls.android.core.common.stones.PlacementOptions
import app.pbbls.android.core.common.stones.pairRows
import app.pbbls.android.core.common.stones.placedPoint

/**
 * What the V cut of the night opal and the nicolo reads. Row 0 is (density, sign scale, number of free ends, 0), then the free stroke
 * ends, two per row, in stone units. A port of `leafCutData` in `packages/stones/src/concepts/shared/leaf-cut.ts`.
 */
internal fun leafCutData(
    input: LayoutInput,
    options: (LayoutInput) -> PlacementOptions,
): List<DoubleArray> {
    val sign = input.spec.sign ?: return listOf(DoubleArray(4))
    val placement = input.place(options(input))
    val ends = sign.ends.take(60).map { placedPoint(placement, it) }
    return listOf(doubleArrayOf(sign.density, placement.s, ends.size.toDouble(), 0.0)) + pairRows(ends)
}
