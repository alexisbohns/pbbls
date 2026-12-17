package app.pbbls.android.features.path.voice

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage

/**
 * The mark of a moment that has a voice (ports iOS `VoiceMark`): the waveform in the row's quiet ink, sized by the
 * caller to fit in the line it joins. Decorative: the pebble's description says it has a voice note, in
 * [R.string.voice_mark]'s words (`withVoiceNote`).
 */
@Composable
fun VoiceMark(
    size: Dp,
    modifier: Modifier = Modifier,
) {
    PbblsGlyphImage(
        PbblsGlyph.WAVEFORM,
        contentDescription = null,
        modifier = modifier,
        size = size,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
