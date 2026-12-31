package app.pbbls.android.features.path.create

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage
import app.pbbls.android.core.designsystem.PbblsGlyphSize
import app.pbbls.android.core.model.FormSnap
import app.pbbls.android.core.model.FormVoice
import app.pbbls.android.core.model.PebbleDraft
import app.pbbls.android.core.model.ValencePolarity
import app.pbbls.android.features.path.voice.VoiceChip

/**
 * Edit moment's form (R5): when, name, description, and the photo and voice sections. Pure UI: it reports every edit through
 * [onDraftChange]. Edit pebble's half is its sentence.
 */
@Composable
fun PebbleForm(
    draft: PebbleDraft,
    onDraftChange: (PebbleDraft) -> Unit,
    saveError: String?,
    modifier: Modifier = Modifier,
    formSnap: FormSnap? = null,
    onAddPhoto: () -> Unit = {},
    onRetryPending: () -> Unit = {},
    onRemovePending: () -> Unit = {},
    onRemoveExistingSnap: () -> Unit = {},
    /** "Share the photo too", under the photo, when it applies. */
    photoSharing: (@Composable () -> Unit)? = null,
    voice: FormVoice? = null,
    /** "Add a voice" when there is none; a voice already there shows either way. */
    offersVoice: Boolean = false,
    onAddVoice: () -> Unit = {},
    onOpenVoice: () -> Unit = {},
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        WhenRow(
            happenedAt = draft.happenedAt,
            onChange = { onDraftChange(draft.copy(happenedAt = it)) },
        )
        OutlinedTextField(
            value = draft.name,
            onValueChange = { onDraftChange(draft.copy(name = it)) },
            label = { Text(stringResource(R.string.create_name_placeholder)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = draft.description,
            onValueChange = { onDraftChange(draft.copy(description = it)) },
            label = { Text(stringResource(R.string.create_description_placeholder)) },
            maxLines = 5,
            modifier = Modifier.fillMaxWidth(),
        )
        // Photo section (M42) before the inline error (iOS order).
        FormSectionHeader(stringResource(R.string.create_photo_header))
        when (formSnap) {
            null -> AddMediaRow(PbblsGlyph.CAMERA, stringResource(R.string.photo_add), onClick = onAddPhoto)
            is FormSnap.Existing ->
                ExistingSnapRow(
                    storagePath = formSnap.storagePath,
                    isRemoving = false,
                    onRemove = onRemoveExistingSnap,
                )
            is FormSnap.Pending ->
                AttachedPhotoView(
                    snap = formSnap.snap,
                    onRetry = onRetryPending,
                    onRemove = onRemovePending,
                )
        }
        photoSharing?.invoke()
        if (voice != null || offersVoice) {
            FormSectionHeader(stringResource(R.string.voice_section))
            if (voice != null) {
                VoiceChip(voice = voice, onClick = onOpenVoice)
            } else {
                AddMediaRow(PbblsGlyph.MICROPHONE, stringResource(R.string.voice_add), onClick = onAddVoice)
            }
        }
        if (saveError != null) {
            Text(
                text = saveError,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * One tap-target form row: a 32dp leading indicator, a label, an optional
 * trailing value, and a chevron. `internal` so [WhenRow] (a sibling file in this
 * package) reuses it.
 */
@Composable
internal fun FormRow(
    leading: @Composable () -> Unit,
    label: String,
    value: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .clickable(enabled = enabled, onClick = onClick)
                .padding(vertical = 12.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Text(label, style = MaterialTheme.typography.bodyLarge, color = colors.onSurface)
        // A long value gives way, never the chevron.
        Text(
            value.orEmpty(),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
internal fun FormSectionHeader(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

/** The empty photo or voice slot — iOS `Label("Add a photo", systemImage: "photo.badge.plus")` row. */
@Composable
private fun AddMediaRow(
    glyph: PbblsGlyph,
    label: String,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .clickable(onClick = onClick)
                .padding(vertical = 12.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PbblsGlyphImage(
            glyph = glyph,
            size = PbblsGlyphSize.ROW,
            contentDescription = null,
            tint = colors.primary,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurface,
        )
    }
}

/** Polarity → localized label; `internal` so the valence picker reuses it. */
internal fun valencePolarityLabelRes(polarity: ValencePolarity): Int =
    when (polarity) {
        ValencePolarity.HIGHLIGHT -> R.string.valence_highlight
        ValencePolarity.NEUTRAL -> R.string.valence_neutral
        ValencePolarity.LOWLIGHT -> R.string.valence_lowlight
    }
