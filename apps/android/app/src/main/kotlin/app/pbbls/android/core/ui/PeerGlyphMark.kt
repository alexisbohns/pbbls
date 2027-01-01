package app.pbbls.android.core.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import app.pbbls.android.core.data.PeerGlyph
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage
import app.pbbls.android.core.designsystem.PbblsGlyphSize
import app.pbbls.android.core.ui.render.GlyphImage

/** A connected person's glyph, or the person mark when they carved none. Decorative: their name is beside it. */
@Composable
fun PeerGlyphMark(
    glyph: PeerGlyph?,
    side: Dp,
    modifier: Modifier = Modifier,
    /** One colour for either mark, over a filled shape; each has its own otherwise. */
    tint: Color? = null,
) {
    Box(modifier = modifier.size(side), contentAlignment = Alignment.Center) {
        if (glyph != null && tint != null) {
            GlyphImage(strokes = glyph.strokes, viewBox = glyph.viewBox, strokeColor = tint, modifier = Modifier.size(side))
        } else if (glyph != null) {
            GlyphView(case = GlyphViewCase.PROFILE, strokes = glyph.strokes, viewBox = glyph.viewBox, side = side)
        } else {
            PbblsGlyphImage(
                glyph = PbblsGlyph.PERSON,
                size = PbblsGlyphSize.ROW,
                contentDescription = null,
                tint = tint ?: MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
