// Written by `npm run generate --workspace=@pbbls/stones`. Never edit it.
package app.pbbls.android.core.common.stones

/** What the stone engine's data holds that Kotlin needs. */
object StoneData {
    /** Changes with everything a stone is drawn from. */
    const val ENGINE_VERSION: String = "2ca347e91ee9"

    /** The order the shaders index families in. */
    val FAMILIES: List<String> =
        listOf("joy", "pride", "anger", "fear", "shame", "sadness", "peace")

    /** Each family's five tones: primary, secondary, light, shaded, dark. */
    val PALETTES: Map<String, List<String>> =
        mapOf(
            "fear" to listOf("#7B5E99", "#AE91CC", "#F2EFF5", "#56426B", "#19131F"),
            "sadness" to listOf("#59658A", "#8C98BD", "#EEF0F3", "#3E4761", "#12141C"),
            "pride" to listOf("#A9478A", "#EA91CE", "#F6EDF3", "#763261", "#220E1C"),
            "joy" to listOf("#A15C08", "#CF8C39", "#FAF6EA", "#714006", "#201202"),
            "peace" to listOf("#487C5A", "#80BF96", "#EDF2EE", "#32573F", "#0E1912"),
            "anger" to listOf("#8E4242", "#C17575", "#F4ECEC", "#632E2E", "#1C0D0D"),
            "shame" to listOf("#868686", "#B9B9B9", "#F3F3F3", "#5E5E5E", "#1B1B1B"),
        )
}
