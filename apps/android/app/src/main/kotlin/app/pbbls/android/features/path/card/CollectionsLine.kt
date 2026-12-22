package app.pbbls.android.features.path.card

import android.icu.text.ListFormatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.SpineTypography
import app.pbbls.android.core.model.PebbleCollection

private val MARK = 14.dp
private val MARK_GAP = 6.dp
private val PAIR_GAP = 14.dp
private val LINE_GAP = 4.dp

/**
 * The pebble's collections laid flat on the opened page (spec §Collections): each its mark and its italic name, from the
 * leading edge and wrapping, a mark never parted from its name. Nothing when the pebble is in no collection. TalkBack
 * reads it once, as a list. Port of iOS `CollectionsLine`; an Android collection carries no glyph, so every mark is the
 * collection mark.
 */
@Composable
internal fun CollectionsLine(
    collections: List<PebbleCollection>,
    modifier: Modifier = Modifier,
) {
    if (collections.isEmpty()) return
    val locale = LocalConfiguration.current.locales[0]
    val listed = remember(collections, locale) { ListFormatter.getInstance(locale).format(collections.map { it.name }) }
    val description = stringResource(R.string.card_collections_a11y, listed)
    val ink = PebblesTheme.spine.colors.ink

    FlowRow(
        modifier = modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(PAIR_GAP),
        verticalArrangement = Arrangement.spacedBy(LINE_GAP),
    ) {
        collections.forEach { collection ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(MARK_GAP),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // A mark at the band's size, under the 16 floor, as `CollectionBand` draws it.
                PbblsGlyphImage(glyph = PbblsGlyph.COLLECTION, contentDescription = null, size = MARK, tint = ink)
                Text(text = collection.name, style = SpineTypography.cardBandName, color = ink)
            }
        }
    }
}
