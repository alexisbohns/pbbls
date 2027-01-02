// Written by `npm run generate --workspace=@pbbls/cloth`. Never edit it.
package app.pbbls.android.core.common.cloth

/** Colours as red, green and blue from 0 to 1. [names] are the cotton's only, [hem] a patch's border. */
class FlatColours(
    val cloth: List<Double>,
    val thread: List<Double>,
    val names: List<Double>?,
    val hem: List<Double>?,
)

/** What the flat cloth is drawn from while a picture is awaited, or when it cannot be drawn. */
object ClothFlatData {
    val COTTON_DAY: FlatColours =
        FlatColours(listOf(0.9431, 0.9098, 0.8431), listOf(0.4122, 0.4692, 0.5882), listOf(0.2968, 0.3378, 0.4235), null)

    val COTTON_NIGHT: FlatColours =
        FlatColours(listOf(0.1911, 0.1876, 0.1996), listOf(0.6805, 0.652, 0.5976), listOf(0.6805, 0.652, 0.5976), null)

    val PATCH_DAY: Map<PatchThreads, FlatColours> =
        mapOf(
            PatchThreads.GARANCE to
                FlatColours(listOf(0.5722, 0.2033, 0.1732), listOf(0.8718, 0.8471, 0.7906), null, listOf(0.812, 0.7642, 0.6755)),
            PatchThreads.SAPIN to
                FlatColours(listOf(0.1656, 0.2861, 0.2409), listOf(0.8647, 0.84, 0.7729), null, listOf(0.7369, 0.5868, 0.3002)),
            PatchThreads.NUIT to
                FlatColours(listOf(0.1506, 0.1995, 0.3238), listOf(0.8647, 0.84, 0.7729), null, listOf(0.7438, 0.5118, 0.3275)),
            PatchThreads.OCRE to
                FlatColours(listOf(0.7906, 0.5873, 0.2635), listOf(0.2118, 0.1482, 0.1271), null, listOf(0.2388, 0.1638, 0.1296)),
            PatchThreads.PRUNE to
                FlatColours(listOf(0.3689, 0.2184, 0.3238), listOf(0.8682, 0.8118, 0.7553), null, listOf(0.7779, 0.5868, 0.5186)),
            PatchThreads.ECRU to
                FlatColours(listOf(0.9073, 0.8734, 0.7944), listOf(0.5365, 0.1906, 0.1624), null, listOf(0.1365, 0.1808, 0.2934)),
            PatchThreads.CIEL to
                FlatColours(listOf(0.5045, 0.6249, 0.6852), listOf(0.1271, 0.1765, 0.2682), null, listOf(0.8393, 0.8154, 0.7574)),
            PatchThreads.ROSE to
                FlatColours(listOf(0.8659, 0.6776, 0.6475), listOf(0.4306, 0.1765, 0.2188), null, listOf(0.4162, 0.1706, 0.2115)),
            PatchThreads.ENCRE to
                FlatColours(listOf(0.1656, 0.1581, 0.1732), listOf(0.8259, 0.72, 0.5506), null, listOf(0.6755, 0.3275, 0.232)),
        )

    val PATCH_NIGHT: Map<PatchThreads, FlatColours> =
        mapOf(
            PatchThreads.GARANCE to
                FlatColours(listOf(0.4947, 0.1758, 0.1497), listOf(0.7555, 0.7341, 0.6852), null, listOf(0.7, 0.6588, 0.5824)),
            PatchThreads.SAPIN to
                FlatColours(listOf(0.1432, 0.2474, 0.2083), listOf(0.7494, 0.728, 0.6699), null, listOf(0.6353, 0.5059, 0.2588)),
            PatchThreads.NUIT to
                FlatColours(listOf(0.1302, 0.1725, 0.2799), listOf(0.7494, 0.728, 0.6699), null, listOf(0.6412, 0.4412, 0.2824)),
            PatchThreads.OCRE to
                FlatColours(listOf(0.6835, 0.5078, 0.2278), listOf(0.1835, 0.1285, 0.1101), null, listOf(0.2059, 0.1412, 0.1118)),
            PatchThreads.PRUNE to
                FlatColours(listOf(0.319, 0.1888, 0.2799), listOf(0.7525, 0.7035, 0.6546), null, listOf(0.6706, 0.5059, 0.4471)),
            PatchThreads.ECRU to
                FlatColours(listOf(0.7844, 0.7551, 0.6868), listOf(0.4649, 0.1652, 0.1407), null, listOf(0.1176, 0.1559, 0.2529)),
            PatchThreads.CIEL to
                FlatColours(listOf(0.4362, 0.5403, 0.5924), listOf(0.1101, 0.1529, 0.2325), null, listOf(0.7235, 0.7029, 0.6529)),
            PatchThreads.ROSE to
                FlatColours(listOf(0.7486, 0.5859, 0.5598), listOf(0.3732, 0.1529, 0.1896), null, listOf(0.3588, 0.1471, 0.1824)),
            PatchThreads.ENCRE to
                FlatColours(listOf(0.1432, 0.1367, 0.1497), listOf(0.7158, 0.624, 0.4772), null, listOf(0.5824, 0.2824, 0.2)),
        )

    /** What the light leaves of a scallop's colours, which come with the piece. */
    const val SCALLOP_LIGHT_DAY: Double = 0.87
    const val SCALLOP_LIGHT_NIGHT: Double = 0.75

    /** The width of a patch's border, as a share of its radius. */
    const val PATCH_BORDER: Double = 0.115

    /** How far a scalloped patch's ground goes, as a share of its plain edge. */
    const val SCALLOP_GROUND: Double = 0.875
}
