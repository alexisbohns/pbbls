package app.pbbls.android.features.path.card.block.logic

import android.content.res.Resources
import android.icu.text.ListFormatter
import androidx.annotation.StringRes
import app.pbbls.android.R
import app.pbbls.android.core.model.DomainRef
import app.pbbls.android.core.model.ValencePolarity
import app.pbbls.android.core.model.ValenceSizeGroup
import app.pbbls.android.core.ui.ReferenceStrings
import app.pbbls.android.core.ui.ReferenceType
import app.pbbls.android.features.path.spine.stoneKindRes
import java.util.Locale

/**
 * What each cell of the pebble block says: its small-caps label, its value in lowercase, and the sentence
 * TalkBack reads. A cell with no pebble yet asks a question in the value's place; a pebble without domains asks
 * nothing, its hollows stay blind. Mirrors iOS `PebbleBlockWords`.
 */
object PebbleBlockWords {
    /** The stone cell's question as authored (« Une pierre »); it prints no label, so this is its whole text. */
    @StringRes
    val STONE_QUESTION: Int = R.string.pebble_block_ask_stone

    /** The cell's small-caps label; null for the stone, which prints none. */
    @StringRes
    fun labelRes(cell: PebbleBlockCell): Int? =
        when (cell) {
            PebbleBlockCell.STONE -> null
            PebbleBlockCell.EMOTION -> R.string.pebble_block_label_emotion
            PebbleBlockCell.DOMAINS -> R.string.pebble_block_label_domains
            PebbleBlockCell.POLARITY -> R.string.pebble_block_label_polarity
            PebbleBlockCell.INTENSITY -> R.string.pebble_block_label_intensity
        }

    /**
     * The cell's value, lowercased with [locale]. On an empty block it is the question the cell asks; null when
     * the cell prints no value: the filled stone, and a pebble's domains cell (its names sit under the seals).
     */
    fun value(
        cell: PebbleBlockCell,
        content: PebbleBlockContent,
        resources: Resources,
        locale: Locale,
    ): String? {
        if (content.isEmpty) return resources.getString(questionRes(cell)).lowercase(locale)
        return when (cell) {
            PebbleBlockCell.STONE, PebbleBlockCell.DOMAINS -> null
            PebbleBlockCell.EMOTION ->
                content.emotion?.let { referenceName(ReferenceType.EMOTION, it.slug, it.name, resources) }
            PebbleBlockCell.POLARITY -> content.polarity?.let { resources.getString(polarityRes(it)) }
            PebbleBlockCell.INTENSITY -> content.intensity?.let { resources.getString(intensityRes(it)) }
        }?.lowercase(locale)
    }

    /** A domain's name under its seal, lowercased. */
    fun domainName(
        ref: DomainRef,
        resources: Resources,
        locale: Locale,
    ): String = referenceName(ReferenceType.DOMAIN, ref.slug, ref.name, resources).lowercase(locale)

    /**
     * "Label, value" as authored: a filled stone reads its kind, the empty one « Une pierre », and the domains
     * read their names joined by the locale's list format; a pebble without domains reads the label alone.
     */
    fun accessibilityLabel(
        cell: PebbleBlockCell,
        content: PebbleBlockContent,
        resources: Resources,
        locale: Locale,
    ): String {
        if (cell == PebbleBlockCell.STONE) {
            val valence = content.valence ?: return resources.getString(STONE_QUESTION)
            return resources.getString(stoneKindRes(valence.sizeGroup, valence.polarity))
        }
        val label = labelRes(cell)?.let(resources::getString).orEmpty()
        val value =
            if (cell == PebbleBlockCell.DOMAINS && !content.isEmpty) {
                content.domains
                    .takeIf { it.isNotEmpty() }
                    ?.map { domainName(it, resources, locale) }
                    ?.let { ListFormatter.getInstance(locale).format(it) }
            } else {
                value(cell, content, resources, locale)
            }
        return if (value == null) label else "$label, $value"
    }

    private fun referenceName(
        type: ReferenceType,
        slug: String,
        fallbackDbName: String,
        resources: Resources,
    ): String = ReferenceStrings.resourceId(type, slug)?.let(resources::getString) ?: fallbackDbName

    @StringRes
    private fun questionRes(cell: PebbleBlockCell): Int =
        when (cell) {
            PebbleBlockCell.STONE -> STONE_QUESTION
            PebbleBlockCell.EMOTION -> R.string.pebble_block_ask_emotion
            PebbleBlockCell.DOMAINS -> R.string.pebble_block_ask_domains
            PebbleBlockCell.POLARITY -> R.string.pebble_block_ask_polarity
            PebbleBlockCell.INTENSITY -> R.string.pebble_block_ask_intensity
        }

    @StringRes
    private fun polarityRes(polarity: ValencePolarity): Int =
        when (polarity) {
            ValencePolarity.LOWLIGHT -> R.string.pebble_block_polarity_lowlight
            ValencePolarity.NEUTRAL -> R.string.pebble_block_polarity_neutral
            ValencePolarity.HIGHLIGHT -> R.string.pebble_block_polarity_highlight
        }

    @StringRes
    private fun intensityRes(size: ValenceSizeGroup): Int =
        when (size) {
            ValenceSizeGroup.SMALL -> R.string.pebble_block_intensity_small
            ValenceSizeGroup.MEDIUM -> R.string.pebble_block_intensity_medium
            ValenceSizeGroup.LARGE -> R.string.pebble_block_intensity_large
        }
}
