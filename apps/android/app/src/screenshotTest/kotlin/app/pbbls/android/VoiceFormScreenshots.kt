package app.pbbls.android

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.AttachedVoice
import app.pbbls.android.core.model.FormVoice
import app.pbbls.android.features.path.voice.VoiceListeningSheetContent
import app.pbbls.android.features.path.voice.VoiceRecorderSheetContent
import app.pbbls.android.features.path.voice.VoiceRecorderStage
import app.pbbls.android.features.path.voice.machine.VoiceMachine
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase
import app.pbbls.android.features.path.voice.machine.VoiceMachineSnapshot
import com.android.tools.screenshot.PreviewTest

/** A voice of 42 seconds made in the form, as iOS's references have it. */
internal fun pendingVoice(state: AttachedVoice.UploadState) =
    FormVoice.Pending(AttachedVoice("preview-voice", "user/preview-voice/voice.m4a", localFile = null, durationMs = 42_000, state = state))

@Composable
private fun RecorderSheet(
    stage: VoiceRecorderStage,
    machine: VoiceMachineSnapshot,
    keepsAtOnce: Boolean = false,
) {
    PebblesTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            VoiceRecorderSheetContent(stage, onCancel = {}, onKeep = {}, onOpenSettings = {}, keepsAtOnce = keepsAtOnce) { modifier ->
                VoiceMachine(snapshot = { machine }, onIntent = { false }, modifier = modifier, reduceMotion = false)
            }
        }
    }
}

@Composable
private fun ListeningSheet(
    machine: VoiceMachineSnapshot,
    upload: AttachedVoice.UploadState? = null,
    isLoading: Boolean = false,
    isUnavailable: Boolean = false,
) {
    // The sheet has no recorder, so its record key is dead in every phase.
    val listening = machine.copy(canRecord = false)
    PebblesTheme {
        Surface(color = MaterialTheme.colorScheme.surface) {
            VoiceListeningSheetContent(upload, isLoading, isUnavailable, onDone = {}, onRetry = {}, onRemove = {}) { modifier ->
                VoiceMachine(snapshot = { listening }, onIntent = { false }, modifier = modifier, reduceMotion = false)
            }
        }
    }
}

/** Waiting for the record key: nothing to keep yet. */
@PreviewTest
@Preview
@PreviewFrench
@Composable
fun VoiceRecorderSheet_Ready() = RecorderSheet(VoiceRecorderStage.READY, voiceMachineAt(VoiceMachinePhase.EMPTY, durationMs = 0))

@PreviewTest
@Preview
@Composable
fun VoiceRecorderSheet_Recording() =
    RecorderSheet(VoiceRecorderStage.RECORDING, voiceMachineAt(VoiceMachinePhase.RECORDING, elapsedSeconds = 20))

@PreviewTest
@Preview
@Preview(name = "dark", uiMode = UI_MODE_NIGHT_YES)
@PreviewLargeFont
@Composable
fun VoiceRecorderSheet_Review() = RecorderSheet(VoiceRecorderStage.REVIEW, voiceMachineAt(VoiceMachinePhase.RECORDED, durationMs = 17_000))

/** The microphone was refused: why, and the way to the settings, in place of Keep. */
@PreviewTest
@Preview
@PreviewFrench
@Preview(name = "dark", uiMode = UI_MODE_NIGHT_YES)
@Composable
fun VoiceRecorderSheet_Denied() = RecorderSheet(VoiceRecorderStage.DENIED, voiceMachineAt(VoiceMachinePhase.DENIED, durationMs = 0))

@PreviewTest
@Preview
@PreviewFrench
@Composable
fun VoiceRecorderSheet_Failed() = RecorderSheet(VoiceRecorderStage.FAILED, voiceMachineAt(VoiceMachinePhase.UNAVAILABLE, durationMs = 0))

/** A 320 dp phone: the machine shrinks to fit. */
@PreviewTest
@Preview(widthDp = 320)
@Composable
fun VoiceRecorderSheet_Narrow() = RecorderSheet(VoiceRecorderStage.REVIEW, voiceMachineAt(VoiceMachinePhase.RECORDED))

@PreviewTest
@Preview
@PreviewFrench
@Preview(name = "dark", uiMode = UI_MODE_NIGHT_YES)
@Composable
fun VoiceListeningSheet_Ready() = ListeningSheet(voiceMachineAt(VoiceMachinePhase.RECORDED))

@PreviewTest
@Preview
@Composable
fun VoiceListeningSheet_Uploading() =
    ListeningSheet(voiceMachineAt(VoiceMachinePhase.UPLOADING), upload = AttachedVoice.UploadState.UPLOADING)

@PreviewTest
@Preview
@PreviewFrench
@Preview(name = "dark", uiMode = UI_MODE_NIGHT_YES)
@Composable
fun VoiceListeningSheet_Failed() =
    ListeningSheet(voiceMachineAt(VoiceMachinePhase.UPLOAD_FAILED), upload = AttachedVoice.UploadState.FAILED)

@PreviewTest
@Preview
@Composable
fun VoiceListeningSheet_Loading() = ListeningSheet(voiceMachineAt(VoiceMachinePhase.LOADING), isLoading = true)

@PreviewTest
@Preview
@PreviewFrench
@Composable
fun VoiceListeningSheet_Unavailable() = ListeningSheet(voiceMachineAt(VoiceMachinePhase.UNAVAILABLE, canPlay = true), isUnavailable = true)

/** Over an empty page the stop keeps the take: a line stands where Keep would. */
@PreviewTest
@Preview(name = "fr", locale = "fr")
@Preview(name = "fr fs2 dark", locale = "fr", fontScale = 2f, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun VoiceRecorderSheet_AtOnce() =
    RecorderSheet(VoiceRecorderStage.RECORDING, voiceMachineAt(VoiceMachinePhase.RECORDING, elapsedSeconds = 20), keepsAtOnce = true)
