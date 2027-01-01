package app.pbbls.android.features.path.voice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pbbls.android.R
import app.pbbls.android.core.data.voice.VoicePlayer
import app.pbbls.android.core.data.voice.VoicePlayerState
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage
import app.pbbls.android.core.designsystem.PbblsGlyphSize
import app.pbbls.android.core.designsystem.Spacing
import app.pbbls.android.core.model.VoiceNote

private val MinHeight = 56.dp
private val MarkSize = 18.dp

/**
 * A saved voice while the keyboard is up, when its machine has no room: one key, and the length (canvas C3k). It shares
 * the machine's [player], so what plays goes on through the change, and pressing it leaves the field its focus.
 */
@Composable
internal fun MomentVoiceBand(
    voice: VoiceNote,
    player: VoicePlayer,
    onFirstPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by player.state.collectAsStateWithLifecycle()
    VoiceBand(
        durationMs = voice.durationMs,
        state = state,
        onPlay = { if (state == VoicePlayerState.Idle) onFirstPlay() else player.play() },
        onStop = player::stop,
        modifier = modifier,
    )
}

/** Stateless: what the previews render. */
@Composable
internal fun VoiceBand(
    durationMs: Int,
    state: VoicePlayerState,
    onPlay: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val isGoing = state == VoicePlayerState.Playing || state == VoicePlayerState.Loading
    // As the machine counts it, which this band takes turns with.
    val lengthMs = VoiceTimeFormat.nearestSeconds(durationMs) * 1_000
    val length = stringResource(R.string.voice_chip_a11y, VoiceTimeFormat.spoken(lengthMs, LocalConfiguration.current.locales[0]))
    Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerHigh, modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.heightIn(min = MinHeight).padding(start = Spacing.xs, end = Spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = if (isGoing) onStop else onPlay) {
                PbblsGlyphImage(
                    glyph = if (isGoing) PbblsGlyph.STOP_CIRCLE else PbblsGlyph.PLAY_CIRCLE,
                    contentDescription = stringResource(if (isGoing) R.string.voice_key_stop else R.string.voice_key_play),
                    size = PbblsGlyphSize.ROW,
                    tint = colors.onSurface,
                )
            }
            if (state == VoicePlayerState.Unavailable) {
                Text(
                    text = stringResource(R.string.voice_unavailable),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.error,
                    modifier = Modifier.weight(1f).padding(vertical = Spacing.sm),
                )
            } else {
                Row(Modifier.weight(1f)) { VoiceMark(MarkSize) }
            }
            Text(
                text = VoiceTimeFormat.clock(lengthMs),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.semantics { contentDescription = length },
            )
        }
    }
}
