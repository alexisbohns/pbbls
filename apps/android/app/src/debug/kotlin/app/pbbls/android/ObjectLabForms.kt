package app.pbbls.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.objects.ObjectMaterials
import app.pbbls.android.core.designsystem.objects.ObjectMaterials.dimmed
import app.pbbls.android.core.model.PebbleGlyph
import app.pbbls.android.core.model.Valence
import app.pbbls.android.features.path.objects.forms.LaidStone
import app.pbbls.android.features.path.objects.forms.ObjectGrainLayer
import app.pbbls.android.features.path.objects.forms.PebbleInkStamp
import app.pbbls.android.features.path.objects.forms.PebblePostmark
import app.pbbls.android.features.path.objects.forms.objectRaster
import app.pbbls.android.features.path.objects.logic.ObjectGrain

private val STAMP_WIDTH = 60.dp
private val OPENED_STAMP_WIDTH = 96.dp
private val POSTMARK_DIAMETER = 80.dp
private val STONE_WIDTH = 70.dp

/** The three valences of a polarity, small to large: `Valence.entries` runs lowlight, neutral, highlight, three sizes each. */
private val polarities: List<List<Valence>> = Valence.entries.chunked(3)

/**
 * The pebble's forms, as the models will use them (#1744): the ink stamp for every polarity and size, the postmark for
 * every polarity, both with and without a glyph, on a sheet of paper; and the laid stone for every polarity on kraft,
 * each swatch one object layer, as an object is. The one pebble of the fixtures lends its glyph and colours.
 */
@Composable
internal fun ObjectLabForms(modifier: Modifier = Modifier) {
    val night = PebblesTheme.spine.colors.isNight
    val snapshot = remember { ObjectFixtures.photo(ObjectFixtures.Photo.SQUARE) }
    val (palette, families) = remember(snapshot) { ObjectFixtures.context(snapshot) }
    val hobbies =
        remember {
            SpineFixtureWeek.glyphs
                .getValue("glyph-hobbies")
                .let { PebbleGlyph(id = it.id, name = it.name, strokes = it.strokes, viewBox = it.viewBox) }
        }
    val paper = remember(night) { ObjectMaterials.PAPER_STOCK.dimmed(night) }
    val kraft = remember(night) { lerp(ObjectMaterials.KRAFT_LIGHT, ObjectMaterials.KRAFT_INK, 0.3f).dimmed(night) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "Forms",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Swatch(paper, ObjectGrain.PAPER, night) {
            polarities.forEach { sizes ->
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    sizes.forEach { PebbleInkStamp(it, snapshot.glyph, palette, snapshot.stoneSeed, STAMP_WIDTH) }
                }
            }
            // The opened size: the lines follow the width, as they do on iOS.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                polarities.forEach { sizes -> PebbleInkStamp(sizes[1], snapshot.glyph, palette, snapshot.stoneSeed, OPENED_STAMP_WIDTH) }
            }
            // A glyph whose strokes are stored at width 4 (the hobbies'): it carves as heavy as a width-6 one, as on iOS.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                polarities.forEach { sizes -> PebbleInkStamp(sizes[1], hobbies, palette, snapshot.stoneSeed, OPENED_STAMP_WIDTH) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                PebbleInkStamp(Valence.NEUTRAL_MEDIUM, null, palette, snapshot.stoneSeed, STAMP_WIDTH)
                PebblePostmark(
                    Valence.NEUTRAL_MEDIUM,
                    null,
                    palette,
                    snapshot.stoneSeed,
                    snapshot.emotion?.name.orEmpty(),
                    snapshot.happenedAt,
                    POSTMARK_DIAMETER,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                polarities.forEach { sizes ->
                    PebblePostmark(
                        sizes[1],
                        snapshot.glyph,
                        palette,
                        snapshot.stoneSeed,
                        snapshot.emotion?.name.orEmpty(),
                        snapshot.happenedAt,
                        POSTMARK_DIAMETER,
                    )
                }
            }
        }
        Swatch(kraft, ObjectGrain.KRAFT, night) {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                polarities.forEach { sizes -> LaidStone(sizes[1], snapshot.pebbleId, families, snapshot.glyph, STONE_WIDTH) }
            }
        }
    }
}

/** A sheet of [material] and its [grain]: one object layer, as every moment object is, so marks multiply into it. */
@Composable
private fun Swatch(
    material: Color,
    grain: ObjectGrain,
    night: Boolean,
    content: @Composable () -> Unit,
) {
    Box(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .objectRaster(),
    ) {
        Box(Modifier.matchParentSize().background(material))
        ObjectGrainLayer(grain, night, Modifier.matchParentSize())
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            content()
        }
    }
}
