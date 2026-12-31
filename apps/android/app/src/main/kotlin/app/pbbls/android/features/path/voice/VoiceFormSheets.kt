package app.pbbls.android.features.path.voice

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import app.pbbls.android.R
import app.pbbls.android.core.common.ObserveUiEffects
import app.pbbls.android.core.data.rememberTapHaptics
import app.pbbls.android.core.data.voice.VoicePlayerState
import app.pbbls.android.core.ui.Failure
import app.pbbls.android.core.ui.failure
import app.pbbls.android.features.path.voice.machine.VoiceMachineHost

private const val TAG = "voice-sheets"

/** The voice's failure as its page announces it: the listening sheet over the page says the same one itself. */
@Composable
internal fun voiceFailure(
    @StringRes messageRes: Int?,
    sheet: VoiceSheet?,
    times: Int = 0,
): Failure? =
    failure(messageRes, times)
        ?.copy(isSaidOver = sheet == VoiceSheet.LISTENING && messageRes == VoiceBlock.FAILED.messageRes)

/**
 * The sheets and questions of [controller], to compose once in a form's screen whether one is open or not: it also
 * asks for the microphone and tells the controller when the app comes and goes. A rotation is neither.
 *
 * @param onShown the sheet over the page, until it has slid away: TalkBack hears nothing of the page meanwhile.
 */
@Composable
fun VoiceFormSheets(
    controller: VoiceFormController,
    hapticsOn: () -> Boolean,
    onShown: (VoiceSheet?) -> Unit = {},
) {
    val state by controller.state.collectAsStateWithLifecycle()

    val askForMicrophone =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), controller::onMicrophoneAnswer)
    ObserveUiEffects(controller.microphoneRequests) { askForMicrophone.launch(Manifest.permission.RECORD_AUDIO) }

    OnAppStopped(controller::onStopped)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { controller.onResumed() }

    // The sheet on screen. It follows the controller's, but slides away before another takes its place.
    val tellShown by rememberUpdatedState(onShown)
    var shown by remember(controller) { mutableStateOf(state.sheet) }
    if (shown == null) LaunchedEffect(state.sheet) { shown = state.sheet }
    shown?.let { sheet ->
        key(sheet) {
            DisposableEffect(Unit) {
                tellShown(sheet)
                onDispose { tellShown(null) }
            }
            VoiceSheetWindow(
                sheet = sheet,
                controller = controller,
                stage = state.stage,
                takeMs = state.takeMs,
                keepsAtOnce = state.keepsAtOnce,
                isLeaving = state.sheet != sheet,
                onGone = { shown = null },
                hapticsOn = hapticsOn,
            )
        }
    }
    state.question?.let { question ->
        VoiceQuestionDialog(question, onConfirm = controller::confirmQuestion, onDismiss = controller::dismissQuestion)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VoiceSheetWindow(
    sheet: VoiceSheet,
    controller: VoiceFormController,
    stage: VoiceRecorderStage,
    takeMs: Int?,
    keepsAtOnce: Boolean,
    isLeaving: Boolean,
    onGone: () -> Unit,
    hapticsOn: () -> Boolean,
) {
    val leaves by rememberUpdatedState(isLeaving)

    /** Whether a swipe, the scrim or back may close it. */
    fun mayLeave() = leaves || sheet == VoiceSheet.LISTENING || controller.mayLeaveRecorder()

    fun close() = if (sheet == VoiceSheet.RECORDER) controller.closeRecorder() else controller.closeListening()

    val sheetState =
        rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { target -> target != SheetValue.Hidden || mayLeave() },
        )
    if (isLeaving) {
        LaunchedEffect(Unit) {
            try {
                sheetState.hide()
            } finally {
                onGone()
            }
        }
    }
    val haptic = rememberTapHaptics(hapticsOn)

    ModalBottomSheet(
        onDismissRequest = ::close,
        sheetState = sheetState,
        // A take is not dragged about, let alone away.
        sheetGesturesEnabled = sheet != VoiceSheet.RECORDER || stage != VoiceRecorderStage.RECORDING,
        containerColor = MaterialTheme.colorScheme.surface,
        // The sheet is its own window, with its own back dispatcher: its stock back would not ask.
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false),
    ) {
        val backState = rememberNavigationEventState(currentInfo = NavigationEventInfo.None)
        NavigationBackHandler(state = backState) { if (!leaves && mayLeave()) close() }
        when (sheet) {
            VoiceSheet.RECORDER -> {
                val context = LocalContext.current
                VoiceRecorderSheetContent(
                    stage = stage,
                    takeMs = takeMs,
                    keepsAtOnce = keepsAtOnce,
                    onCancel = controller::cancelRecorder,
                    onKeep = controller::keep,
                    onOpenSettings = context::openAppSettings,
                ) { modifier -> VoiceMachineHost(controller.recorderMachine, haptic, modifier) }
            }
            VoiceSheet.LISTENING -> {
                val player by controller.player.state.collectAsStateWithLifecycle()
                VoiceListeningSheetContent(
                    upload = controller.listeningMachine.source.upload,
                    isLoading = player == VoicePlayerState.Loading,
                    isUnavailable = player == VoicePlayerState.Unavailable,
                    onDone = controller::closeListening,
                    onRetry = { controller.retryFromSheet() },
                    onRemove = controller::askToRemove,
                ) { modifier -> VoiceMachineHost(controller.listeningMachine, haptic, modifier) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun VoiceQuestionDialog(
    question: VoiceQuestion,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceContainerHigh,
        title = {
            Text(
                text = stringResource(question.titleRes),
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = colors.onSurface,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(text = stringResource(question.confirmRes), style = MaterialTheme.typography.bodyLarge, color = colors.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.voice_cancel),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurfaceVariant,
                )
            }
        },
    )
}

@get:StringRes
private val VoiceQuestion.titleRes: Int
    get() =
        when (this) {
            VoiceQuestion.DISCARD_TAKE -> R.string.voice_discard_title
            VoiceQuestion.RECORD_AGAIN -> R.string.voice_redo_title
            VoiceQuestion.REMOVE -> R.string.voice_remove_title
        }

@get:StringRes
private val VoiceQuestion.confirmRes: Int
    get() =
        when (this) {
            VoiceQuestion.DISCARD_TAKE -> R.string.voice_discard
            VoiceQuestion.RECORD_AGAIN -> R.string.voice_key_redo
            VoiceQuestion.REMOVE -> R.string.voice_remove_confirm
        }

/** This app's page in the system's settings, where a refused microphone is allowed. */
private fun Context.openAppSettings() {
    try {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    } catch (e: ActivityNotFoundException) {
        Log.e(TAG, "no settings screen answered", e)
    }
}
