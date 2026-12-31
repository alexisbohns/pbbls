package app.pbbls.android.features.path

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import app.pbbls.android.R
import app.pbbls.android.core.common.ObserveUiEffects
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.readableWidth
import app.pbbls.android.core.model.AttachedSnap
import app.pbbls.android.core.model.AttachedVoice
import app.pbbls.android.core.model.FormSnap
import app.pbbls.android.core.model.FormVoice
import app.pbbls.android.core.model.PebbleDraft
import app.pbbls.android.core.ui.AnnouncedFailures
import app.pbbls.android.core.ui.failure
import app.pbbls.android.features.path.create.PebbleForm
import app.pbbls.android.features.path.crop.PhotoCropEditor
import app.pbbls.android.features.path.sharing.PhotoAnswer
import app.pbbls.android.features.path.sharing.PhotoQuestion
import app.pbbls.android.features.path.sharing.sharingSummary
import app.pbbls.android.features.path.voice.VoiceFormSheets
import app.pbbls.android.features.path.voice.VoiceSheet
import app.pbbls.android.features.path.voice.voiceFailure

/**
 * Edit moment (R5): when, name, description, photo and voice, saved with
 * `save_moment` and nothing else. Removing the saved photo only detaches it;
 * Save sends the whole snap set and the server enforces "a name, a photo or a
 * voice" in the same write (R6), so Save stays disabled, with the hint shown,
 * while the trimmed name is empty and neither is attached.
 *
 * Cancel and back ask before losing a change, like Edit pebble; leaving runs the pending-upload cleanup a bare
 * `Navigator.goBack()` would skip.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EditMomentScreen(
    momentId: String,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: EditMomentViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var voiceSheet by remember { mutableStateOf<VoiceSheet?>(null) }

    LaunchedEffect(momentId) { viewModel.start(momentId) }

    ObserveUiEffects(viewModel.effects) { effect ->
        when (effect) {
            EditMomentEffect.Saved -> onSaved()
            EditMomentEffect.Dismissed -> onDismiss()
        }
    }

    val photoPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            uri?.let(viewModel::onPhotoPicked)
        }

    val backState = rememberNavigationEventState(currentInfo = NavigationEventInfo.None)
    NavigationBackHandler(state = backState) { viewModel.onSystemBack() }

    Box(modifier.fillMaxSize()) {
        EditMomentContent(
            uiState = uiState,
            onDraftChange = viewModel::onDraftChange,
            onCancel = viewModel::cancel,
            onSave = viewModel::save,
            onRetry = viewModel::retry,
            onAddPhoto = {
                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onRetryPhoto = viewModel::onRetryPhoto,
            onRemovePhoto = viewModel::onRemovePhoto,
            onRemoveExistingSnap = viewModel::onRemoveExistingSnap,
            onAddVoice = viewModel.voiceForm::openRecorder,
            onOpenVoice = viewModel.voiceForm::openListening,
            onPhotoAnswer = viewModel::onPhotoAnswer,
            voiceSheet = voiceSheet,
            modifier = Modifier.fillMaxSize(),
        )

        // Over the form, never under a sheet: the picker is another activity and has returned by now.
        (uiState as? EditMomentUiState.Content)?.cropping?.let { session ->
            PhotoCropEditor(
                session = session,
                onCancel = viewModel::onCropCancelled,
                onDone = viewModel::onCropDone,
                hapticsOn = { viewModel.hapticsOn },
            )
        }
    }
    if ((uiState as? EditMomentUiState.Content)?.photoShareFailed == true) {
        PhotoShareFailedDialog(onRetry = viewModel::retryPhotoShare, onSkip = viewModel::skipPhotoShare)
    }
    (uiState as? EditMomentUiState.Content)?.takeIf { it.asksPhotoAgain }?.audience?.let { audience ->
        PhotoAskedAgainDialog(
            audience = sharingSummary(audience, (uiState as EditMomentUiState.Content).connections),
            onAnswer = viewModel::answerPhotoAgain,
        )
    }
    (uiState as? EditMomentUiState.Content)?.takeIf { it.asksToLeave }?.let { content ->
        DiscardDialog(isUnsure = content.isUnsure, onKeepEditing = viewModel::keepEditing, onDiscard = viewModel::dismiss)
    }
    VoiceFormSheets(viewModel.voiceForm, hapticsOn = { viewModel.hapticsOn }, onShown = { voiceSheet = it })
}

/**
 * Edit moment without its ViewModel: the bar and the three states. [EditMomentScreen] wires it; screenshots drive it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EditMomentContent(
    uiState: EditMomentUiState,
    onDraftChange: (PebbleDraft) -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onAddPhoto: () -> Unit = {},
    onRetryPhoto: () -> Unit = {},
    onRemovePhoto: () -> Unit = {},
    onRemoveExistingSnap: () -> Unit = {},
    onAddVoice: () -> Unit = {},
    onOpenVoice: () -> Unit = {},
    onPhotoAnswer: (Boolean) -> Unit = {},
    /** The voice's sheet over the page. */
    voiceSheet: VoiceSheet? = null,
) {
    val colors = MaterialTheme.colorScheme
    val content = uiState as? EditMomentUiState.Content

    Column(
        modifier
            .fillMaxSize()
            .background(colors.surface)
            .safeDrawingPadding()
            .readableWidth(),
    ) {
        // Its save says why it waits for the photo or the voice, in the same words or nearly.
        val photo = (content?.snap as? FormSnap.Pending)?.snap?.state
        val voice = (content?.voice as? FormVoice.Pending)?.voice?.state
        AnnouncedFailures(
            failure(content?.saveErrorRes, content?.saveFailures ?: 0),
            failure(R.string.pebble_save_error_photo_failed.takeIf { photo == AttachedSnap.UploadState.FAILED }),
            voiceFailure(R.string.voice_save_error_failed.takeIf { voice == AttachedVoice.UploadState.FAILED }, voiceSheet),
            isHeldBack = voiceSheet != null,
        )
        EditTopBar(
            title = stringResource(R.string.edit_moment),
            isSaving = content?.isSaving == true,
            saveEnabled = content?.canSave == true,
            onCancel = onCancel,
            onSave = onSave,
        )
        // Exhaustive with no `else`: a new EditMomentUiState case must render.
        when (val state = uiState) {
            EditMomentUiState.Loading ->
                Box(Modifier.fillMaxSize(), Alignment.Center) {
                    LoadingIndicator()
                }
            EditMomentUiState.Error ->
                EditLoadError(onRetry = onRetry)
            is EditMomentUiState.Content ->
                Column(Modifier.fillMaxSize()) {
                    PebbleForm(
                        draft = state.draft,
                        onDraftChange = onDraftChange,
                        saveError = state.saveErrorRes?.let { stringResource(it) },
                        modifier = Modifier.weight(1f),
                        formSnap = state.snap,
                        onAddPhoto = onAddPhoto,
                        onRetryPending = onRetryPhoto,
                        onRemovePending = onRemovePhoto,
                        onRemoveExistingSnap = onRemoveExistingSnap,
                        photoSharing =
                            state.audience?.takeIf { state.asksPhoto }?.let { audience ->
                                {
                                    NewPhotoQuestion(
                                        audience = sharingSummary(audience, state.connections),
                                        answer = state.photoAnswer,
                                        enabled = !state.isSaving,
                                        onAnswer = onPhotoAnswer,
                                    )
                                }
                            },
                        voice = state.voice,
                        offersVoice = state.offersVoice,
                        onAddVoice = onAddVoice,
                        onOpenVoice = onOpenVoice,
                    )
                    if (!state.hasContent) {
                        Text(
                            stringResource(R.string.edit_moment_needs_content),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                }
        }
    }
}

/** A new photo on a moment others see: who they are, then whether they see the photo too. */
@Composable
private fun NewPhotoQuestion(
    audience: String,
    answer: PhotoAnswer,
    enabled: Boolean,
    onAnswer: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(PebblesTheme.spacing.xs)) {
        Text(stringResource(R.string.richer_who_can_see), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
        Text(audience, style = MaterialTheme.typography.bodyLarge, color = colors.onSurface)
        PhotoQuestion(answer, enabled = enabled, onAnswer = onAnswer, asksEachTime = true)
    }
}

/** The moment is saved, and more people see it than the question named: the photo stays private until they answer. */
@Composable
internal fun PhotoAskedAgainDialog(
    audience: String,
    onAnswer: (Boolean) -> Unit,
) {
    AlertDialog(
        onDismissRequest = { onAnswer(false) },
        title = { Text(stringResource(R.string.richer_who_can_see)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(PebblesTheme.spacing.md)) {
                Text(audience, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                Text(stringResource(R.string.sharing_photo_too))
            }
        },
        confirmButton = { TextButton(onClick = { onAnswer(true) }) { Text(stringResource(R.string.sharing_photo_yes)) } },
        dismissButton = { TextButton(onClick = { onAnswer(false) }) { Text(stringResource(R.string.sharing_photo_no)) } },
    )
}

/** The moment is saved; only its new photo is not shared yet. */
@Composable
private fun PhotoShareFailedDialog(
    onRetry: () -> Unit,
    onSkip: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onSkip,
        title = { Text(stringResource(R.string.sharing_photo_failed_title)) },
        text = { Text(stringResource(R.string.sharing_photo_failed_message)) },
        confirmButton = { TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) } },
        dismissButton = { TextButton(onClick = onSkip) { Text(stringResource(R.string.action_not_now)) } },
    )
}
