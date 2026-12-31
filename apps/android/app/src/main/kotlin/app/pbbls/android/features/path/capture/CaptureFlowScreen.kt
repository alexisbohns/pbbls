package app.pbbls.android.features.path.capture

import android.content.ActivityNotFoundException
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import app.pbbls.android.R
import app.pbbls.android.core.common.ObserveUiEffects
import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.core.data.rememberTapHaptics
import app.pbbls.android.core.designsystem.PebblesTopBar
import app.pbbls.android.core.designsystem.Spacing
import app.pbbls.android.core.designsystem.readableWidth
import app.pbbls.android.core.designsystem.rememberReduceMotion
import app.pbbls.android.core.ui.onboardingPromptForSlug
import app.pbbls.android.features.path.crop.PhotoCropEditor
import app.pbbls.android.features.path.flow.steps.MomentField
import app.pbbls.android.features.path.flow.steps.MomentMediaActions
import app.pbbls.android.features.path.flow.steps.MomentPhoto
import app.pbbls.android.features.path.flow.steps.RecordMomentStep
import app.pbbls.android.features.path.flow.steps.RecordPhotoControls
import app.pbbls.android.features.path.flow.steps.RecordPhotoStep
import app.pbbls.android.features.path.sharing.FaceActions
import app.pbbls.android.features.path.sharing.KeepBar
import app.pbbls.android.features.path.sharing.KeepNote
import app.pbbls.android.features.path.sharing.LARGE_TEXT
import app.pbbls.android.features.path.sharing.PeopleFacesSheet
import app.pbbls.android.features.path.sharing.SaveVerb
import app.pbbls.android.features.path.sharing.WhoSeesIt
import app.pbbls.android.features.path.sharing.notYetText
import app.pbbls.android.features.path.sharing.text
import app.pbbls.android.features.path.sharing.words
import app.pbbls.android.features.path.voice.VoiceFormSheets
import kotlinx.coroutines.launch

private const val TAG = "capture-flow"

/** As the record flow: enough for the slide to read as one motion without holding the user up. */
private const val STEP_TRANSITION_MS = 280

/**
 * Capture (#1048, #1515): the start page, then the moment page, whose one button keeps the moment and shows it to who
 * it names. A full-screen modal entry (A-14). [onSaved] returns to Path, [onQuickSaved] opens the moment kept from a
 * page that was opened directly ([startsAtMomentPage]), [onSavedThenComplete] hands its id over to Complete, and
 * [onDismiss] is every other exit: ✕ or back on the first reachable page, silently when nothing was entered, else
 * through the close dialog (R2). [chainsComplete] (Home's New pebble, #1383 D7) always goes on to Complete.
 * [onInvite] is where Other leads with no connection to pick; [promptReason] is the onboarding hand-off's slug (#1510 D9).
 */
@Composable
fun CaptureFlowScreen(
    chainsComplete: Boolean,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    onQuickSaved: (momentId: String) -> Unit,
    onSavedThenComplete: (momentId: String) -> Unit,
    onInvite: () -> Unit,
    modifier: Modifier = Modifier,
    startsAtMomentPage: Boolean = false,
    promptReason: String? = null,
    viewModel: CaptureFlowViewModel = hiltViewModel(),
) {
    // Before the state is first read, so a quick moment never flashes the photo step. Idempotent. It
    // returns a flag only because `remember` may not return Unit; nothing reads it.
    remember(viewModel, chainsComplete, startsAtMomentPage, promptReason) {
        viewModel.start(chainsComplete, startsAtMomentPage, promptReason)
        true
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Each buzz asks Pebbles' haptics switch (#1242 D23).
    val haptic = rememberTapHaptics { viewModel.hapticsOn }

    ObserveUiEffects(viewModel.effects) { effect ->
        when (effect) {
            is CaptureFlowEffect.Haptic -> haptic(effect.flavor)
            CaptureFlowEffect.Saved -> onSaved()
            is CaptureFlowEffect.QuickSaved -> onQuickSaved(effect.momentId)
            is CaptureFlowEffect.SavedThenComplete -> onSavedThenComplete(effect.momentId)
            CaptureFlowEffect.Dismiss -> onDismiss()
        }
    }

    // Always enabled: back walks the steps and asks to close on the first one;
    // it never falls through to whatever hosts the flow.
    val backState = rememberNavigationEventState(currentInfo = NavigationEventInfo.None)
    NavigationBackHandler(state = backState) { viewModel.onSystemBack() }

    val photoPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            uri?.let(viewModel::onPhotoPicked)
        }

    // The camera is another process: its answer may reach a new ViewModel, which finds the shot in saved state.
    val camera =
        rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
            viewModel.onCameraResult(taken)
        }
    // Results land before the resume, so a shot still out here never got its answer.
    LifecycleResumeEffect(viewModel) {
        viewModel.onResumed()
        onPauseOrDispose {}
    }

    // Every tap on who sees the moment buzzes, like the rest of the page (M58 D4).
    fun chosen(change: () -> Unit) {
        haptic(TapHaptic.SELECTION)
        change()
    }
    var picksPeople by rememberSaveable { mutableStateOf(false) }

    Box(modifier.fillMaxSize()) {
        CaptureFlowContent(
            uiState = uiState,
            model = viewModel.machine(),
            media =
                MomentMediaActions(
                    onPick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    onTake =
                        {
                            viewModel.onCameraRequested()?.let { uri ->
                                try {
                                    camera.launch(uri)
                                } catch (e: ActivityNotFoundException) {
                                    Log.w(TAG, "no camera app answered", e)
                                    viewModel.onCameraLaunchFailed()
                                }
                            }
                            Unit
                        }.takeIf { uiState.cameraAvailable },
                    onCrop = viewModel::onCropRequested,
                    onRemove = viewModel::onRemovePhoto,
                    onRetry = viewModel::onRetryPhoto,
                    onAddVoice = viewModel.voiceForm::openRecorder,
                    onOpenVoice = viewModel.voiceForm::openListening,
                ),
            faces =
                FaceActions(
                    onLevel = { chosen { viewModel.choice.choose(it) } },
                    onPerson = { chosen { viewModel.choice.tapPerson(it) } },
                    onPeople = { if (uiState.choice.hasNoConnection) onInvite() else picksPeople = true },
                ),
            onPhotoAnswer = { chosen { viewModel.choice.answerPhoto(it) } },
            onSave = { viewModel.save(thenComplete = uiState.chainsComplete) },
            onSaveThenComplete = { viewModel.save(thenComplete = true) },
            onBack = viewModel::onSystemBack,
            onClose = viewModel::onCloseRequested,
            onSaveFromClose = viewModel::onSaveFromClose,
            onKeepGoing = viewModel::onKeepGoing,
            onDiscard = viewModel::onDiscard,
            onRetryShare = viewModel::onRetryShare,
            onLeaveUnshared = viewModel::onLeaveUnshared,
            modifier = Modifier.fillMaxSize(),
        )

        // Over the flow, opened from the photo.
        uiState.cropping?.let { session ->
            PhotoCropEditor(
                session = session,
                onCancel = viewModel::onCropCancelled,
                onDone = viewModel::onCropDone,
                hapticsOn = { viewModel.hapticsOn },
            )
        }
    }
    VoiceFormSheets(viewModel.voiceForm, hapticsOn = { viewModel.hapticsOn })
    if (picksPeople) {
        PeopleFacesSheet(
            choice = uiState.choice,
            onPerson = { chosen { viewModel.choice.tapPerson(it) } },
            onRetry = { viewModel.choice.load() },
            onDismiss = { picksPeople = false },
        )
    }
}

/** Stateless, so the previews render every page and dialog without a ViewModel. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CaptureFlowContent(
    uiState: CaptureFlowUiState,
    model: CaptureFlowModel,
    onSave: () -> Unit,
    onSaveThenComplete: () -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onSaveFromClose: () -> Unit,
    onKeepGoing: () -> Unit,
    onDiscard: () -> Unit,
    modifier: Modifier = Modifier,
    media: MomentMediaActions = MomentMediaActions(),
    faces: FaceActions = FaceActions(),
    onPhotoAnswer: (Boolean) -> Unit = {},
    onRetryShare: () -> Unit = {},
    onLeaveUnshared: () -> Unit = {},
    isKeyboardUp: Boolean = WindowInsets.isImeVisible,
    /** The field focused before any is, for the previews. */
    initialField: MomentField? = null,
) {
    val flow = uiState.flow
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // The moment of this form is kept: the screen is only on its way out, and must not look like a new one.
        if (uiState.isAlreadyKept) return@Column
        val goesBack = flow.step.previous != null && !uiState.startsAtMomentPage
        PebblesTopBar(
            title = stringResource(flow.step.titleRes),
            leading = {
                IconButton(onClick = if (goesBack) onBack else onClose) {
                    Icon(
                        painter = painterResource(if (goesBack) R.drawable.ic_arrow_back else R.drawable.ic_x_circle),
                        contentDescription = stringResource(if (goesBack) R.string.record_back_a11y else R.string.action_close),
                    )
                }
            },
        )

        val reduceMotion = rememberReduceMotion()
        AnimatedContent(
            targetState = flow.step,
            transitionSpec = {
                if (reduceMotion) return@AnimatedContent EnterTransition.None togetherWith ExitTransition.None
                val entering = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                val spec = tween<Float>(STEP_TRANSITION_MS)
                val slideSpec = tween<IntOffset>(STEP_TRANSITION_MS)
                val enter = slideInHorizontally(slideSpec) { it * entering } + fadeIn(spec)
                val exit = slideOutHorizontally(slideSpec) { it * -entering } + fadeOut(spec)
                enter togetherWith exit using SizeTransform(clip = false)
            },
            label = "captureFlowStep",
            modifier = Modifier.fillMaxWidth().weight(1f),
        ) { step ->
            when (step) {
                CaptureStep.PHOTO -> StartPage(uiState, media, onJustWrite = model::advance)
                CaptureStep.MOMENT ->
                    MomentPage(
                        uiState = uiState,
                        model = model,
                        media = media,
                        faces = faces,
                        onPhotoAnswer = onPhotoAnswer,
                        onSave = onSave,
                        onSaveThenComplete = onSaveThenComplete,
                        isKeyboardUp = isKeyboardUp,
                        initialField = initialField,
                    )
            }
        }
    }

    if (uiState.isCloseConfirmPresented) {
        CaptureCloseDialog(
            keepText =
                uiState.choice
                    .words()
                    .text(LocalResources.current, SaveVerb.KEEP)
                    .takeIf { uiState.closeOffersSave },
            onSave = onSaveFromClose,
            onDiscard = onDiscard,
            onKeepGoing = onKeepGoing,
        )
    }
    uiState.unshared?.let {
        UnsharedDialog(
            unshared = it,
            message = uiState.choice.words().notYetText(LocalResources.current),
            showText = uiState.choice.words().text(LocalResources.current, SaveVerb.SHOW),
            onRetry = onRetryShare,
            onLeave = onLeaveUnshared,
        )
    }
}

/** "Start with a picture" (F3): the library, the camera, the voice, or straight to the words. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StartPage(
    uiState: CaptureFlowUiState,
    media: MomentMediaActions,
    onJustWrite: () -> Unit,
) {
    val flow = uiState.flow
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .readableWidth()
                    .padding(horizontal = Spacing.lg)
                    .padding(bottom = Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Text(
                text = stringResource(R.string.record_photo_title),
                style = MaterialTheme.typography.headlineMediumEmphasized,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth().semantics { heading() },
            )
            RecordPhotoStep(
                snap = uiState.snap,
                isPicking = uiState.isPicking,
                enabled = !flow.isFrozen,
                onPick = media.onPick,
                modifier = Modifier.weight(1f),
            )
            uiState.photoErrorRes?.let {
                Text(
                    text = stringResource(it),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow)) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            RecordPhotoControls(
                enabled = !flow.isFrozen,
                showsCamera = uiState.cameraAvailable,
                showsVoice = uiState.offersVoice && !flow.hasInput,
                hasInput = flow.hasInput,
                onJustWrite = onJustWrite,
                onVoice = media.onAddVoice,
                onCamera = { media.onTake?.invoke() },
                modifier =
                    Modifier
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                        .readableWidth()
                        .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            )
        }
    }
}

/**
 * The moment and, under it, the bar that keeps it. With the keyboard up the bar is one line and the page shows what is
 * being written; when a large text or a short window leaves too little room, who sees the moment scrolls with the page.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MomentPage(
    uiState: CaptureFlowUiState,
    model: CaptureFlowModel,
    media: MomentMediaActions,
    faces: FaceActions,
    onPhotoAnswer: (Boolean) -> Unit,
    onSave: () -> Unit,
    onSaveThenComplete: () -> Unit,
    isKeyboardUp: Boolean,
    initialField: MomentField?,
) {
    val flow = uiState.flow
    var focused by remember { mutableStateOf(initialField) }
    val typing = focused.takeIf { isKeyboardUp }
    val focus = LocalFocusManager.current
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val barHoldsFaces =
        LocalDensity.current.fontScale < LARGE_TEXT && LocalWindowInfo.current.containerDpSize.height >= SHORT_WINDOW
    val nameOnly = flow.draft.name.isNotBlank() && flow.draft.description.isBlank()

    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .readableWidth()
                    .verticalScroll(scroll)
                    .padding(horizontal = Spacing.lg)
                    .padding(top = Spacing.sm, bottom = Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.xl),
        ) {
            RecordMomentStep(
                draft = flow.draft,
                whenSource = flow.whenSource,
                photo =
                    MomentPhoto(
                        snap = uiState.snap,
                        bytes = uiState.photo,
                        storagePath = uiState.photoPath,
                        isPicking = uiState.isPicking,
                        canCrop = uiState.canCrop,
                        errorRes = uiState.photoErrorRes,
                    ),
                actions = media,
                typing = typing,
                onFieldFocus = { field, isFocused ->
                    if (isFocused) {
                        focused = field
                    } else if (focused == field) {
                        focused = null
                    }
                },
                onNameChange = { model.setName(it) },
                onWordsChange = { model.setDescription(it) },
                onWhenChange = { model.setHappenedAt(it) },
                enabled = !flow.isFrozen,
                isShared = !uiState.choice.pick.isMe,
                voice = uiState.voice,
                offersVoice = uiState.offersVoice,
                namePromptRes = onboardingPromptForSlug(uiState.promptReason),
            )
            if (!barHoldsFaces && typing == null) WhoSeesIt(uiState.choice, faces, onPhotoAnswer, nameOnly)
        }
        KeepBar(
            choice = uiState.choice,
            actions = faces,
            onPhotoAnswer = onPhotoAnswer,
            onUnfold = {
                focus.clearFocus()
                if (!barHoldsFaces) scope.launch { scroll.animateScrollTo(scroll.maxValue) }
            },
            canKeep = uiState.canSaveNow,
            isKeeping = flow.isSaving && (uiState.chainsComplete || !flow.savingThenComplete),
            onKeep = onSave,
            isFolded = typing != null,
            nameOnly = nameOnly,
            note = pageNote(uiState),
            holdsFaces = barHoldsFaces,
        ) {
            // Until the kept page has its own way there.
            if (uiState.offersPebble) {
                TextButton(onClick = onSaveThenComplete, enabled = uiState.canSaveNow) {
                    if (flow.isSaving && flow.savingThenComplete) {
                        LoadingIndicator(Modifier.size(SAVING_SPINNER))
                    } else {
                        Text(stringResource(R.string.capture_save_and_pebble), textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

private val SAVING_SPINNER = 24.dp

/** Under this height the faces would leave the fields no room. */
private val SHORT_WINDOW = 600.dp

/** What the page itself has to say over the button, the last save's answer first. */
@Composable
private fun pageNote(uiState: CaptureFlowUiState): KeepNote? {
    val flow = uiState.flow
    val blocked = uiState.snapBlockedMessageRes ?: uiState.voiceBlockedMessageRes
    val isOnItsWay = blocked == R.string.pebble_save_error_photo_uploading || blocked == R.string.voice_save_error_uploading
    val onlyWords = !flow.isFrozen && !flow.canSave && flow.hasInput
    return when {
        flow.errorRes != null -> KeepNote(stringResource(flow.errorRes))
        blocked != null -> KeepNote(stringResource(blocked), isProblem = !isOnItsWay)
        onlyWords -> KeepNote(stringResource(R.string.moment_error_empty))
        else -> null
    }
}

/**
 * "Keep this moment?" (R2). [keepText] is the bar's button, who will see the moment included: it keeps and shows in the
 * same tap, over a page where no face may be drawn. Null when that button cannot be pressed now;
 * Discard deletes the uploaded photo; Keep going stays. Material lays out two
 * action slots and the dialog needs three, so the two exits share the confirm
 * slot, stacked, and the stay-put option keeps the dismiss slot.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CaptureCloseDialog(
    keepText: String?,
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    onKeepGoing: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        // Tapping outside is "keep going": the least destructive of the three.
        onDismissRequest = onKeepGoing,
        containerColor = colors.surfaceContainerHigh,
        title = {
            Text(
                text = stringResource(R.string.capture_close_title),
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = colors.onSurface,
            )
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                if (keepText != null) {
                    TextButton(onClick = onSave) {
                        Text(
                            text = keepText,
                            textAlign = TextAlign.End,
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.primary,
                        )
                    }
                }
                TextButton(onClick = onDiscard) {
                    Text(
                        text = stringResource(R.string.record_close_discard),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.error,
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onKeepGoing) {
                Text(
                    text = stringResource(R.string.record_close_keep_going),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurfaceVariant,
                )
            }
        },
    )
}

/**
 * The moment is kept and its sharing did not go through. A refusal can be tried again; when the answer was lost nobody
 * knows who sees the moment, so there is nothing to retry and nothing to claim. The button that tries again shows the
 * moment, so it names who will see it ([showText]).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun UnsharedDialog(
    unshared: Unshared,
    message: String,
    showText: String,
    onRetry: () -> Unit,
    onLeave: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onLeave,
        text = { Text(if (unshared.isUnchecked) stringResource(R.string.sharing_unchecked) else message) },
        confirmButton = {
            when {
                unshared.isUnchecked -> TextButton(onClick = onLeave) { Text(stringResource(R.string.action_close)) }
                unshared.isSending -> LoadingIndicator(Modifier.size(SENDING_SPINNER))
                else -> TextButton(onClick = onRetry) { Text(showText, textAlign = TextAlign.End) }
            }
        },
        dismissButton =
            if (unshared.isUnchecked) {
                null
            } else {
                { TextButton(onClick = onLeave, enabled = !unshared.isSending) { Text(stringResource(R.string.action_not_now)) } }
            },
    )
}

private val SENDING_SPINNER = 48.dp
