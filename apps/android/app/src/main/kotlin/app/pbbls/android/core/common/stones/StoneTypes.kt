package app.pbbls.android.core.common.stones

/** How the moment was. It gives the outline its shape. */
enum class StonePolarity { LOWLIGHT, NEUTRAL, HIGHLIGHT }

/** How strong it was. It gives the stone its size and relief. */
enum class StoneIntensity { SMALL, MEDIUM, LARGE }

/** The engine's families of emotions, in the order the shaders index them in ([StoneData.FAMILIES]). */
enum class StoneFamily(
    val slug: String,
) {
    JOY("joy"),
    PRIDE("pride"),
    ANGER("anger"),
    FEAR("fear"),
    SHAME("shame"),
    SADNESS("sadness"),
    PEACE("peace"),
}

/** What a stone is made of. [id] names its shaders in `assets/stones/`. */
enum class StoneMaterial(
    val id: String,
) {
    STARRY_OPAL("starry-opal"),
    ONYX("onyx"),
    MALACHITE("malachite"),
    VEINED_PEBBLE("veined-pebble"),
    NICOLO("nicolo"),
    NIGHT_OPAL("night-opal"),
    MENDED_BASALT("mended-basalt"),
    LABRADORITE("labradorite"),
    HOT_CRACK("hot-crack"),
}

/** A point, in the units of whatever it belongs to. */
data class Pt(
    val x: Double,
    val y: Double,
)

/** One moment, as the engine reads it: the same spec always draws the same stone. `StoneSpec` in `types.ts`. */
class EngineSpec(
    val size: StoneIntensity,
    val polarity: StonePolarity,
    /** One or two, the main one first. */
    val emotions: List<StoneFamily>,
    /** The engraved sign, or none. */
    val sign: StoneSign?,
    val seed: Int,
)

/** A pebble's stone: what it is made of, what it says, and the size it is laid out at ([detailClass]). */
class EngineStone(
    val material: StoneMaterial,
    val spec: EngineSpec,
    val px: Int,
)

/** A sign as the distance shader reads it. */
class SignSegments(
    /** Four numbers per segment: from, to, in half drawings, y up. */
    val segments: FloatArray,
    /** Four numbers per segment: how far along the drawing its two ends lie, then how wide the tool cuts at each. */
    val pens: FloatArray,
)
