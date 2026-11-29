package app.pbbls.android.features.path.capture

import android.content.ActivityNotFoundException
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import app.pbbls.android.R
import app.pbbls.android.core.common.ObserveUiEffects
import app.pbbls.android.core.data.rememberTapHaptics
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage
import app.pbbls.android.core.designsystem.PbblsGlyphSize
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.Spacing
import app.pbbls.android.core.model.AttachedSnap
import app.pbbls.android.core.model.FormSnap
import app.pbbls.android.core.ui.onboardingPromptForSlug
import app.pbbls.android.features.path.crop.PhotoCropEditor
import app.pbbls.android.features.path.flow.steps.ClampedField
import app.pbbls.android.features.path.flow.steps.RecordWhenChip
import app.pbbls.android.features.path.flow.steps.Thumbnail
import app.pbbls.android.features.path.flow.steps.stateLabel
import kotlinx.coroutines.launch

private const val TAG = "quick-moment"

/** The note's counter fades in once this many characters are left (as on the moment page). */
private const val COUNTDOWN_FROM = 40

/** The 48 dp touch target. */
private val MinTarget = 48.dp

/**
 * The quick moment (#1717, iOS `QuickMomentForm` #1715): a Material 3 modal bottom sheet over Home with
 * the drag handle, the title and a filled Save, then the when chip, the name, and two chips that add a
 * photo or a note. Save keeps it as a moment (`save_moment`) and [onSaved] opens it on the Path.
 *
 * Leaving is the sheet's own gestures: a swipe down, a scrim tap or back. Each asks "Keep this moment?"
 * once something was entered, and the sheet holds its place meanwhile; with nothing entered it simply
 * closes. The sheet animates away before [onDismiss] or [onSaved] pops the entry.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickMomentSheet(
    promptReason: String?,
    onDismiss: () -> Unit,
    onSaved: (momentId: String) -> Unit,
    viewModel: CaptureFlowViewModel = hiltViewModel(),
) {
    remember(viewModel, promptReason) {
        viewModel.start(chainsComplete = false, startsAtMomentPage = true, promptReason = promptReason)
        true
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val haptic = rememberTapHaptics { viewModel.hapticsOn }
    val scope = rememberCoroutineScope()

    // Set once the flow is leaving (a discard or a save): from then the sheet may hide.
    var isLeaving by remember { mutableStateOf(false) }
    val holdsSomething by rememberUpdatedState(
        uiState.flow.hasInput || uiState.isPicking || uiState.snap != null || uiState.flow.isFrozen,
    )
    val sheetState =
        rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { target ->
                if (target != SheetValue.Hidden || isLeaving || !holdsSomething) {
                    true
                } else {
                    // A swipe or a scrim tap with something typed asks first, and the sheet stays.
                    viewModel.onCloseRequested()
                    false
                }
            },
        )

    fun leave(then: () -> Unit) {
        isLeaving = true
        scope.launch { sheetState.hide() }.invokeOnCompletion { then() }
    }

    ObserveUiEffects(viewModel.effects) { effect ->
        when (effect) {
            is CaptureFlowEffect.Haptic -> haptic(effect.flavor)
            is CaptureFlowEffect.QuickSaved -> leave { onSaved(effect.momentId) }
            // The quick sheet never chains into Complete; a plain Saved is the old full page's.
            CaptureFlowEffect.Saved, is CaptureFlowEffect.SavedThenComplete -> leave(onDismiss)
            CaptureFlowEffect.Dismiss -> leave(onDismiss)
        }
    }

    val photoPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            uri?.let(viewModel::onPhotoPicked)
        }
    val camera =
        rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
            viewModel.onCameraResult(taken)
        }
    // Outside the sheet's window, so this is the entry's lifecycle (see `SelfSheetScene`).
    LifecycleResumeEffect(viewModel) {
        viewModel.onResumed()
        onPauseOrDispose {}
    }

    ModalBottomSheet(
        onDismissRequest = {
            // Reached only once the sheet agreed to hide: nothing to keep, or already leaving.
            if (!isLeaving) {
                isLeaving = true
                viewModel.onCloseRequested()
            }
        },
        sheetState = sheetState,
        // Back goes through the flow (a crop to cancel, a question to ask), as on the full page.
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false),
    ) {
        val backState = rememberNavigationEventState(currentInfo = NavigationEventInfo.None)
        NavigationBackHandler(state = backState) { viewModel.onSystemBack() }
        QuickMomentForm(
            uiState = uiState,
            model = viewModel.machine(),
            onSave = { viewModel.save(thenComplete = false) },
            onPickPhoto = {
                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onTakePhoto = {
                viewModel.onCameraRequested()?.let { uri ->
                    try {
                        camera.launch(uri)
                    } catch (e: ActivityNotFoundException) {
                        Log.w(TAG, "no camera app answered", e)
                        viewModel.onCameraLaunchFailed()
                    }
                }
            },
            onRetryPhoto = viewModel::onRetryPhoto,
            onRemovePhoto = viewModel::onRemovePhoto,
        )
    }

    if (uiState.isCloseConfirmPresented) {
        CaptureCloseDialog(
            offersSave = uiState.closeOffersSave,
            onSave = viewModel::onSaveFromClose,
            onDiscard = viewModel::onDiscard,
            onKeepGoing = {
                isLeaving = false
                viewModel.onKeepGoing()
            },
        )
    }

    // Over the sheet, the editor needs a window of its own: a full-screen dialog, edge to edge.
    uiState.cropping?.let { session ->
        Dialog(
            onDismissRequest = viewModel::onCropCancelled,
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            PhotoCropEditor(
                session = session,
                onCancel = viewModel::onCropCancelled,
                onDone = viewModel::onCropDone,
                hapticsOn = { viewModel.hapticsOn },
            )
        }
    }
}

/**
 * The sheet's body without the sheet, so previews render it: the title row with Save, the when chip
 * centred on its own, the name on one line, the note once asked for, the photo once attached, and the
 * chips that add whichever of the two is missing.
 */
@Composable
fun QuickMomentForm(
    uiState: CaptureFlowUiState,
    model: CaptureFlowModel,
    onSave: () -> Unit,
    onPickPhoto: () -> Unit,
    onTakePhoto: () -> Unit,
    onRetryPhoto: () -> Unit,
    onRemovePhoto: () -> Unit,
    modifier: Modifier = Modifier,
    focusesName: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val flow = uiState.flow
    val focusManager = LocalFocusManager.current
    val nameFocus = remember { FocusRequester() }
    val noteFocus = remember { FocusRequester() }
    var showsNote by rememberSaveable { mutableStateOf(flow.draft.description.isNotEmpty()) }
    var asksNoteFocus by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (focusesName) nameFocus.requestFocus() }
    LaunchedEffect(showsNote, asksNoteFocus) {
        if (showsNote && asksNoteFocus) {
            noteFocus.requestFocus()
            asksNoteFocus = false
        }
    }
    val hasPhoto = uiState.snap is FormSnap.Pending

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.lg)
                .padding(bottom = Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.quick_moment_title),
                style = MaterialTheme.typography.titleLarge,
                color = colors.onSurface,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            Button(
                onClick = onSave,
                enabled = uiState.canSaveNow,
                modifier = Modifier.heightIn(min = MinTarget),
            ) {
                if (flow.isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(PbblsGlyphSize.ROW.value.dp),
                        strokeWidth = 2.dp,
                        color = colors.onPrimary,
                    )
                } else {
                    Text(text = stringResource(R.string.action_save), style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            RecordWhenChip(
                happenedAt = flow.draft.happenedAt,
                source = flow.whenSource,
                onChange = { model.setHappenedAt(it) },
            )
        }

        val nameLabel = stringResource(R.string.capture_field_name)
        ClampedField(
            text = flow.draft.name,
            limit = CaptureFlowModel.NAME_LIMIT,
            onChange = { model.setName(it) },
            textStyle = PebblesTheme.hand.nameInputHand,
            placeholder =
                stringResource(onboardingPromptForSlug(uiState.promptReason) ?: R.string.quick_moment_name_placeholder),
            minLines = 1,
            maxLines = 1,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
            focusRequester = nameFocus,
            // A name is one line: a hardware return closes the keyboard, as the IME's Done does.
            onNewline = { focusManager.clearFocus() },
            label = nameLabel,
        )

        if (showsNote) {
            NoteField(text = flow.draft.description, onChange = { model.setDescription(it) }, focusRequester = noteFocus)
        }

        (uiState.snap as? FormSnap.Pending)?.let {
            QuickPhotoRow(attached = it.snap, onRetry = onRetryPhoto, onRemove = onRemovePhoto)
        }

        if (!hasPhoto || !showsNote) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                if (!hasPhoto) {
                    AddPhotoChip(
                        enabled = !flow.isFrozen,
                        isPicking = uiState.isPicking,
                        showsCamera = uiState.cameraAvailable,
                        onCamera = onTakePhoto,
                        onLibrary = onPickPhoto,
                    )
                }
                if (!showsNote) {
                    QuickChip(
                        label = stringResource(R.string.quick_moment_add_note),
                        glyph = PbblsGlyph.PENCIL_WRITE,
                        enabled = !flow.isFrozen,
                        onClick = {
                            showsNote = true
                            asksNoteFocus = true
                        },
                    )
                }
            }
        }

        uiState.snapBlockedMessageRes?.let { Message(it, error = false) }
        flow.errorRes?.let { Message(it, error = true) }
    }
}

@Composable
private fun Message(
    @StringRes res: Int,
    error: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    Text(
        text = stringResource(res),
        style = MaterialTheme.typography.bodyMedium,
        color = if (error) colors.error else colors.onSurfaceVariant,
    )
}

/** The note, with the characters left fading in once [COUNTDOWN_FROM] remain (iOS, the moment page). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NoteField(
    text: String,
    onChange: (String) -> Unit,
    focusRequester: FocusRequester,
) {
    val colors = MaterialTheme.colorScheme
    val remaining = (CaptureFlowModel.DESCRIPTION_LIMIT - text.length).coerceAtLeast(0)
    val showsCountdown = remaining <= COUNTDOWN_FROM
    // Always laid out, only faded: the field must not jump when the counter appears mid-typing.
    val countdownAlpha by animateFloatAsState(
        targetValue = if (showsCountdown) 1f else 0f,
        animationSpec = tween(durationMillis = 200),
        label = "quickNoteCountdownAlpha",
    )
    val remainingLabel = stringResource(R.string.record_name_remaining_a11y, remaining)
    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        ClampedField(
            text = text,
            limit = CaptureFlowModel.DESCRIPTION_LIMIT,
            onChange = onChange,
            textStyle = MaterialTheme.typography.bodyLarge,
            placeholder = stringResource(R.string.quick_moment_note_placeholder),
            minLines = 2,
            maxLines = 8,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Default),
            keyboardActions = KeyboardActions.Default,
            focusRequester = focusRequester,
            label = stringResource(R.string.capture_field_words),
        )
        Text(
            text = remaining.toString(),
            style = MaterialTheme.typography.labelMediumEmphasized,
            color = if (remaining == 0) colors.error else colors.onSurfaceVariant,
            modifier =
                Modifier.alpha(countdownAlpha).clearAndSetSemantics {
                    if (showsCountdown) contentDescription = remainingLabel
                },
        )
    }
}

/** "Add a photo": a menu with the camera and the library, or the library straight away with no camera. */
@Composable
private fun AddPhotoChip(
    enabled: Boolean,
    isPicking: Boolean,
    showsCamera: Boolean,
    onCamera: () -> Unit,
    onLibrary: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        QuickChip(
            label = stringResource(R.string.photo_add),
            glyph = PbblsGlyph.CAMERA,
            enabled = enabled && !isPicking,
            onClick = { if (showsCamera) expanded = true else onLibrary() },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.quick_moment_take_photo)) },
                onClick = {
                    expanded = false
                    onCamera()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.quick_moment_choose_library)) },
                onClick = {
                    expanded = false
                    onLibrary()
                },
            )
        }
    }
}

/** The stock assist chip in the when chip's colours, so the three read as one family. */
@Composable
private fun QuickChip(
    label: String,
    glyph: PbblsGlyph,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    AssistChip(
        onClick = onClick,
        enabled = enabled,
        label = { Text(text = label, style = MaterialTheme.typography.labelLarge, maxLines = 1) },
        leadingIcon = {
            PbblsGlyphImage(
                glyph = glyph,
                size = PbblsGlyphSize.INLINE,
                contentDescription = null,
                tint = colors.onSecondaryContainer,
            )
        },
        colors =
            AssistChipDefaults.assistChipColors(
                containerColor = colors.secondaryContainer,
                labelColor = colors.onSecondaryContainer,
            ),
        border = null,
    )
}

/** The attached photo: its thumbnail, its upload state, Retry when it failed, and remove. */
@Composable
private fun QuickPhotoRow(
    attached: AttachedSnap,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Thumbnail(attached)
        val (label, color) = stateLabel(attached.state)
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = color(colors), modifier = Modifier.weight(1f))
        if (attached.state == AttachedSnap.UploadState.FAILED) {
            TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = MinTarget)) {
                Text(
                    text = stringResource(R.string.record_photo_retry),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.primary,
                )
            }
        }
        IconButton(onClick = onRemove, modifier = Modifier.size(MinTarget)) {
            Icon(
                painter = painterResource(R.drawable.ic_x_circle),
                contentDescription = stringResource(R.string.photo_remove_a11y),
                tint = colors.onSurfaceVariant,
            )
        }
    }
}
