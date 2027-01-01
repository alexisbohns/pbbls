package app.pbbls.android

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.tooling.preview.Preview
import app.pbbls.android.core.data.KarmaEarnedContent
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.Glyph
import app.pbbls.android.core.model.GlyphGridItem
import app.pbbls.android.core.model.GlyphStroke
import app.pbbls.android.core.model.KarmaReason
import app.pbbls.android.core.ui.KarmaEarnedCapsule
import app.pbbls.android.features.glyph.picker.GlyphPickerGrid
import com.android.tools.screenshot.PreviewTest

/*
 * Previews for the glyph picker (`GlyphPickerGrid`) and the `KarmaEarnedCapsule` flash: light and dark, driven with
 * fixtures so no services are needed.
 */

// In-range (0..200) strokes so each glyph cell carves a distinct mark.
private val sampleStroke =
    GlyphStroke(
        d = "M30,30 C60,10 140,10 170,30 S190,140 170,170 S60,190 30,170 S10,60 30,30",
        width = 6.0,
    )
private val waveStroke = GlyphStroke(d = "M 20 120 Q 100 40 180 120", width = 6.0)
private val crossStrokes =
    listOf(
        GlyphStroke(d = "M 50 50 L 150 150", width = 6.0),
        GlyphStroke(d = "M 150 50 L 50 150", width = 6.0),
    )
private val peakStroke = GlyphStroke(d = "M 40 150 L 100 50 L 160 150", width = 6.0)

private fun glyphOf(
    id: String,
    name: String?,
    strokes: List<GlyphStroke>,
): Glyph = Glyph(id = id, name = name, strokes = strokes, viewBox = "0 0 200 200")

private val glyphs =
    listOf(
        glyphOf("glyph-1", "Spiral", listOf(sampleStroke)),
        glyphOf("glyph-2", "Wave", listOf(waveStroke)),
        glyphOf("glyph-3", "Cross", crossStrokes),
        glyphOf("glyph-4", "Peak", listOf(peakStroke)),
    )

@Composable
private fun GlyphBodyPreview() {
    GlyphPickerGrid(
        items =
            glyphs.mapIndexed { index, glyph ->
                GlyphGridItem(glyph = glyph, price = index * 5, owned = false, createdAt = null, acquiredAt = null)
            },
        currentGlyphId = "glyph-1",
        showCarveRow = true,
        onCarve = {},
        onSelect = {},
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
    )
}

@Composable
private fun KarmaCapsulePreview(content: KarmaEarnedContent) {
    val gradient = Brush.verticalGradient(listOf(MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.surfaceContainerHighest))
    Box(
        modifier = Modifier.fillMaxSize().background(gradient),
        contentAlignment = Alignment.Center,
    ) {
        KarmaEarnedCapsule(hapticsOn = true, content = content, onTap = {})
    }
}

@PreviewTest
@Preview(showBackground = true)
@PreviewLargeFont
@Composable
fun GlyphPickerLight() {
    PebblesTheme { GlyphBodyPreview() }
}

@PreviewTest
@Preview(showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun GlyphPickerDark() {
    PebblesTheme { GlyphBodyPreview() }
}

@PreviewTest
@Preview(showBackground = true)
@Composable
fun KarmaFlashCreatedLight() {
    PebblesTheme { KarmaCapsulePreview(KarmaEarnedContent(5, KarmaReason.PEBBLE_CREATED)) }
}

@PreviewTest
@Preview(showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun KarmaFlashCreatedDark() {
    PebblesTheme { KarmaCapsulePreview(KarmaEarnedContent(5, KarmaReason.PEBBLE_CREATED)) }
}

@PreviewTest
@Preview(showBackground = true)
@Composable
fun KarmaFlashEnrichedLight() {
    PebblesTheme { KarmaCapsulePreview(KarmaEarnedContent(12, KarmaReason.PEBBLE_ENRICHED)) }
}

@PreviewTest
@Preview(showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun KarmaFlashEnrichedDark() {
    PebblesTheme { KarmaCapsulePreview(KarmaEarnedContent(12, KarmaReason.PEBBLE_ENRICHED)) }
}
