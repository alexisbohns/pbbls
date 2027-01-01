package app.pbbls.android.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Clean domain type — a soul + its glyph + how many moments it was at. Mirrors iOS SoulWithGlyph. */
data class SoulWithGlyph(
    val id: String,
    val name: String,
    val glyphId: String,
    val glyph: Glyph,
    /** Moments, with or without a pebble (#1871); the name is the wire alias's. */
    val pebblesCount: Int = 0,
)

/**
 * Wire row for `souls` selects. PostgREST nests the joined glyph under the FK
 * relation name `glyphs` and returns `moment_souls(count)` as `[{ "count": N }]`;
 * an absent aggregate (a select that doesn't ask for it) decodes to 0 defensively.
 */
@Serializable
data class SoulRow(
    val id: String,
    val name: String,
    @SerialName("glyph_id")
    val glyphId: String,
    @SerialName("glyphs")
    val glyph: Glyph,
    @SerialName("pebbles_count")
    val pebblesCount: List<CountRow> = emptyList(),
) {
    fun toSoulWithGlyph(): SoulWithGlyph =
        SoulWithGlyph(
            id = id,
            name = name,
            glyphId = glyphId,
            glyph = glyph,
            pebblesCount = pebblesCount.firstOrNull()?.count ?: 0,
        )

    @Serializable
    data class CountRow(
        val count: Int,
    )
}
