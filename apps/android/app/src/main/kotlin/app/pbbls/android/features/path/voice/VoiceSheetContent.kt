package app.pbbls.android.features.path.voice

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PebblesPrimaryButton
import app.pbbls.android.core.designsystem.Spacing
import app.pbbls.android.core.model.AttachedVoice
import app.pbbls.android.core.ui.AnnouncedFailures
import app.pbbls.android.core.ui.failure
import app.pbbls.android.features.path.voice.machine.MINIMUM_SCALE
import app.pbbls.android.features.path.voice.machine.magneto.MAGNETO_WIDTH

private val MinTarget = 48.dp

/**
 * The recorder sheet without the sheet, so the previews render it (a `ModalBottomSheet` does not render there): Cancel
 * and the title, the machine, why it cannot record, and Keep, which is the only way a take joins the form (ports iOS
 * `VoiceRecorderContent`). A take that [keepsAtOnce] has no Keep: its stop is enough, and the sheet says so.
 */
@Composable
fun VoiceRecorderSheetContent(
    stage: VoiceRecorderStage,
    onCancel: () -> Unit,
    onKeep: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    /** The length of the take under review, for TalkBack. */
    takeMs: Int? = null,
    /** Stop keeps the take: there is no Keep to press. */
    keepsAtOnce: Boolean = false,
    machine: @Composable (Modifier) -> Unit,
) {
    // A dark screen would end the take.
    VoiceSheetColumn(if (stage == VoiceRecorderStage.RECORDING) modifier.keepScreenOn() else modifier) {
        VoiceSheetBar(
            title = stringResource(R.string.voice_recorder_title),
            start = { VoiceBarButton(stringResource(R.string.voice_cancel), onCancel) },
            end = { TakeReady(takeMs) },
        )
        VoiceMachineRow(machine)
        when (stage) {
            VoiceRecorderStage.DENIED ->
                VoiceSheetMessage(stringResource(R.string.voice_denied), style = MaterialTheme.typography.bodyLarge)
            VoiceRecorderStage.FAILED -> VoiceSheetMessage(stringResource(R.string.voice_record_failed))
            VoiceRecorderStage.READY, VoiceRecorderStage.RECORDING, VoiceRecorderStage.REVIEW -> Unit
        }
        val buttonModifier = Modifier.padding(horizontal = Spacing.lg)
        if (stage == VoiceRecorderStage.DENIED) {
            PebblesPrimaryButton(stringResource(R.string.voice_open_settings), onClick = onOpenSettings, modifier = buttonModifier)
        } else if (keepsAtOnce) {
            VoiceSheetMessage(stringResource(R.string.voice_prompt_at_once), style = MaterialTheme.typography.bodyLarge)
        } else {
            PebblesPrimaryButton(
                text = stringResource(R.string.voice_keep),
                onClick = onKeep,
                modifier = buttonModifier,
                enabled = stage == VoiceRecorderStage.REVIEW,
            )
        }
    }
}

/**
 * Tells TalkBack, once, that a take has ended, whatever ended it: the screen shows it by the machine alone. It draws
 * nothing. It is there from the start because TalkBack reads a live region that changes, not one that appears, and it
 * holds nothing while recording, where a word would be spoken into the take.
 */
@Composable
private fun TakeReady(takeMs: Int?) {
    val locale = LocalConfiguration.current.locales[0]
    val words =
        takeMs?.let { ms ->
            stringResource(R.string.voice_take_ready_a11y, VoiceTimeFormat.spoken(VoiceTimeFormat.nearestSeconds(ms) * 1_000, locale))
        }
    Box(
        Modifier.fillMaxWidth().height(MinTarget).semantics {
            liveRegion = LiveRegionMode.Polite
            if (words != null) contentDescription = words
        },
    )
}

/**
 * The listening sheet without the sheet: Done, the machine, where the upload or the download stands, and Remove (ports
 * iOS `VoiceListeningContent`). [upload] is null for a saved voice.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun VoiceListeningSheetContent(
    upload: AttachedVoice.UploadState?,
    isLoading: Boolean,
    isUnavailable: Boolean,
    onDone: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    /** It is sliding away: what fails from now on is for the page to say. */
    isLeaving: Boolean = false,
    machine: @Composable (Modifier) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val hasFailed = upload == AttachedVoice.UploadState.FAILED
    // One that was there as the sheet opened was said by the page.
    var isNews by rememberSaveable { mutableStateOf(!hasFailed) }
    LaunchedEffect(hasFailed) { if (!hasFailed) isNews = true }
    VoiceSheetColumn(modifier) {
        VoiceSheetBar(
            // A question over the sheet hides it too: said once the question is gone.
            start = { AnnouncedFailures(failure(R.string.voice_upload_failed.takeIf { hasFailed && isNews && !isLeaving })) },
            end = { VoiceBarButton(stringResource(R.string.voice_done), onDone) },
        )
        VoiceMachineRow(machine)
        when (upload) {
            AttachedVoice.UploadState.UPLOADING -> VoiceSheetMessage(stringResource(R.string.voice_uploading))
            AttachedVoice.UploadState.FAILED -> {
                VoiceSheetMessage(stringResource(R.string.voice_upload_failed), color = colors.error, isLive = false)
                FilledTonalButton(
                    onClick = onRetry,
                    colors =
                        ButtonDefaults.filledTonalButtonColors(
                            containerColor = colors.primaryContainer,
                            contentColor = colors.onPrimaryContainer,
                        ),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg).heightIn(min = MinTarget),
                ) {
                    Text(text = stringResource(R.string.voice_retry), style = MaterialTheme.typography.labelLarge)
                }
            }
            AttachedVoice.UploadState.UPLOADED, null -> if (isLoading) VoiceSheetMessage(stringResource(R.string.voice_loading))
        }
        if (isUnavailable) VoiceSheetMessage(stringResource(R.string.voice_unavailable))
        TextButton(onClick = onRemove, modifier = Modifier.heightIn(min = MinTarget)) {
            Text(
                text = stringResource(R.string.voice_remove),
                style = MaterialTheme.typography.labelLarge,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

/** Scrolls when the phone is on its side or the text is large, so the last button is always in reach. */
@Composable
private fun VoiceSheetColumn(
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        content()
    }
}

/** Two sides of equal width, so the title stays in the middle whatever they hold. */
@Composable
private fun VoiceSheetBar(
    title: String? = null,
    start: @Composable () -> Unit = {},
    end: @Composable () -> Unit = {},
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.sm).heightIn(min = MinTarget),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { start() }
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { end() }
    }
}

@Composable
private fun VoiceBarButton(
    text: String,
    onClick: () -> Unit,
) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = MinTarget)) {
        Text(text = text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

/** The sheet's whole width is the machine's, with no side padding; under its smallest size it scrolls sideways. */
@Composable
internal fun VoiceMachineRow(machine: @Composable (Modifier) -> Unit) {
    val smallest = (MAGNETO_WIDTH * MINIMUM_SCALE).dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < smallest) {
            Box(Modifier.horizontalScroll(rememberScrollState())) { machine(Modifier.width(smallest)) }
        } else {
            machine(Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun VoiceSheetMessage(
    text: String,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    isLive: Boolean = true,
) {
    Text(
        text = text,
        style = style,
        color = color,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(horizontal = Spacing.lg).semantics { if (isLive) liveRegion = LiveRegionMode.Polite },
    )
}
