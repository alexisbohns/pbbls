package app.pbbls.android.features.path.capture

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PebblesPrimaryButton
import app.pbbls.android.core.designsystem.PebblesTopBar
import app.pbbls.android.core.designsystem.Spacing
import app.pbbls.android.core.designsystem.readableWidth
import app.pbbls.android.features.path.flow.steps.MomentPhoto
import app.pbbls.android.features.path.flow.steps.PhotoPicture
import app.pbbls.android.features.path.voice.VoiceChip

private val MIN_TARGET = 48.dp

/**
 * In the moment page's place while a photo or a voice is kept at once (F5): it, and where it stands. Nothing can be
 * written or chosen before the moment has its own page. When it did not go through, Retry sends the same one again and
 * Discard gives it up; [onClose] asks first.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AtOncePage(
    uiState: CaptureFlowUiState,
    what: AtOnce,
    onRetry: () -> Unit,
    onDiscard: () -> Unit,
    onClose: () -> Unit,
) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        PebblesTopBar(
            title = stringResource(if (what == AtOnce.PHOTO) R.string.kept_photo_title else R.string.kept_voice_title),
            leading = {
                IconButton(onClick = onClose) {
                    Icon(painterResource(R.drawable.ic_x_circle), contentDescription = stringResource(R.string.action_close))
                }
            },
        )
        Box(
            Modifier
                .weight(1f)
                .readableWidth()
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg)
                .padding(top = Spacing.sm, bottom = Spacing.lg),
        ) {
            when (what) {
                AtOnce.PHOTO ->
                    PhotoPicture(
                        MomentPhoto(uiState.snap, uiState.photo, uiState.photoPath, uiState.isPicking || uiState.flow.isSaving),
                        Modifier.fillMaxSize().clip(MaterialTheme.shapes.large),
                    )
                AtOnce.VOICE -> {
                    uiState.voice?.let { VoiceChip(it, onClick = {}, enabled = false) }
                    if (uiState.atOnceFailureRes == null) LoadingIndicator(Modifier.align(Alignment.Center))
                }
            }
        }
        uiState.atOnceFailureRes?.let { Failed(it, onRetry, onDiscard) }
    }
}

@Composable
private fun Failed(
    @StringRes messageRes: Int,
    onRetry: () -> Unit,
    onDiscard: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().background(colors.surfaceContainerLow), horizontalAlignment = Alignment.CenterHorizontally) {
        HorizontalDivider(color = colors.outlineVariant)
        Column(
            modifier =
                Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                    .readableWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(messageRes),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = colors.error,
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
            )
            PebblesPrimaryButton(text = stringResource(R.string.record_photo_retry), onClick = onRetry)
            TextButton(onClick = onDiscard, modifier = Modifier.heightIn(min = MIN_TARGET)) {
                Text(stringResource(R.string.record_close_discard), style = MaterialTheme.typography.labelLarge, color = colors.primary)
            }
        }
    }
}
