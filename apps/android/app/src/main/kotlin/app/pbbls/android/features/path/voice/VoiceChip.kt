package app.pbbls.android.features.path.voice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage
import app.pbbls.android.core.designsystem.PbblsGlyphSize
import app.pbbls.android.core.designsystem.Spacing
import app.pbbls.android.core.model.AttachedVoice
import app.pbbls.android.core.model.FormVoice

/** The 48 dp touch target. */
private val MinTarget = 48.dp
private val MarkSize = 18.dp

/**
 * A form's voice, small (ports iOS `VoiceChip`): the waveform and the length, or where the upload stands while it is
 * not done. One tap opens the listening sheet; the machine itself is too tall to sit in a page.
 */
@Composable
fun VoiceChip(
    voice: FormVoice,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val upload = (voice as? FormVoice.Pending)?.voice?.state
    val status =
        when (upload) {
            AttachedVoice.UploadState.UPLOADING -> stringResource(R.string.voice_uploading)
            AttachedVoice.UploadState.FAILED -> stringResource(R.string.voice_upload_failed)
            AttachedVoice.UploadState.UPLOADED, null -> null
        }
    val label = stringResource(R.string.voice_chip_a11y, VoiceTimeFormat.spoken(voice.durationMs, LocalConfiguration.current.locales[0]))
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = colors.surfaceContainerHigh,
        modifier =
            modifier.semantics {
                contentDescription = label
                if (status != null) stateDescription = status
            },
    ) {
        Row(
            modifier = Modifier.heightIn(min = MinTarget).padding(horizontal = Spacing.md).clearAndSetSemantics {},
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VoiceMark(MarkSize)
            Text(
                text = status ?: VoiceTimeFormat.clock(voice.durationMs),
                style = MaterialTheme.typography.bodyMedium,
                color = if (upload == AttachedVoice.UploadState.FAILED) colors.error else colors.onSurfaceVariant,
            )
        }
    }
}

/** "Add a voice", where the form has none. Its label sits on the column edge, like "Add a photo". */
@Composable
fun AddVoiceButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    TextButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = MinTarget),
        contentPadding = PaddingValues(end = Spacing.md),
    ) {
        PbblsGlyphImage(glyph = PbblsGlyph.MICROPHONE, size = PbblsGlyphSize.ROW, contentDescription = null, tint = colors.primary)
        Text(
            text = stringResource(R.string.voice_add),
            style = MaterialTheme.typography.labelLarge,
            color = colors.primary,
            modifier = Modifier.padding(start = Spacing.sm),
        )
    }
}
