package app.pbbls.android

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.features.path.voice.VoiceMark
import app.pbbls.android.features.path.voice.machine.VoiceMachine
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase
import com.android.tools.screenshot.PreviewTest

/*
 * The magnéto (#1729), one fixed snapshot per phase, framed exactly as iOS's `VoiceMachineReferences`: the same
 * 786 x 520 pixels and the same seconds, so the two can be laid over each other.
 */

private const val IOS_FRAME = "spec:width=393dp,height=260dp,dpi=320"
private const val IOS_NARROW_FRAME = "spec:width=320dp,height=247dp,dpi=320"

@Preview(name = "paper", device = IOS_FRAME)
private annotation class Paper

@Preview(name = "night", device = IOS_FRAME, uiMode = UI_MODE_NIGHT_YES)
private annotation class Night

@Composable
private fun Machine(
    phase: VoiceMachinePhase,
    elapsedSeconds: Int = 0,
    durationMs: Int = 42_000,
) {
    val snapshot = voiceMachineAt(phase, elapsedSeconds, durationMs)
    PebblesTheme {
        Box(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(vertical = 17.dp),
            contentAlignment = Alignment.Center,
        ) {
            // Reduced motion, which every preview reports, would leave the reels at 0 degrees; iOS's references turn them.
            VoiceMachine(snapshot = { snapshot }, onIntent = { false }, reduceMotion = false)
        }
    }
}

@PreviewTest
@Paper
@Night
@PreviewFrench
@Composable
fun VoiceMachineEmpty() = Machine(VoiceMachinePhase.EMPTY, durationMs = 0)

@PreviewTest
@Paper
@Night
@PreviewLargeFont
@Composable
fun VoiceMachineRecording() = Machine(VoiceMachinePhase.RECORDING, elapsedSeconds = 20)

/** The last five seconds: the digits turn to the error orange. */
@PreviewTest
@Paper
@Night
@Composable
fun VoiceMachineNearCap() = Machine(VoiceMachinePhase.RECORDING, elapsedSeconds = 56)

/** 320 dp is narrower than the machine, which shrinks to fit. */
@PreviewTest
@Preview(device = IOS_NARROW_FRAME)
@Composable
fun VoiceMachineNarrow() = Machine(VoiceMachinePhase.RECORDING, elapsedSeconds = 20)

@PreviewTest
@Paper
@Composable
fun VoiceMachineRecorded() = Machine(VoiceMachinePhase.RECORDED)

@PreviewTest
@Paper
@Night
@Composable
fun VoiceMachinePlaying() = Machine(VoiceMachinePhase.PLAYING, elapsedSeconds = 21)

@PreviewTest
@Paper
@Composable
fun VoiceMachinePaused() = Machine(VoiceMachinePhase.PAUSED, elapsedSeconds = 21)

@PreviewTest
@Paper
@Composable
fun VoiceMachineFinished() = Machine(VoiceMachinePhase.FINISHED)

@PreviewTest
@Paper
@Composable
fun VoiceMachineUploading() = Machine(VoiceMachinePhase.UPLOADING)

@PreviewTest
@Paper
@Composable
fun VoiceMachineUploadFailed() = Machine(VoiceMachinePhase.UPLOAD_FAILED)

@PreviewTest
@Paper
@Composable
fun VoiceMachineLoading() = Machine(VoiceMachinePhase.LOADING)

@PreviewTest
@Paper
@Composable
fun VoiceMachineUnavailable() = Machine(VoiceMachinePhase.UNAVAILABLE)

@PreviewTest
@Paper
@Composable
fun VoiceMachineDenied() = Machine(VoiceMachinePhase.DENIED, durationMs = 0)

@PreviewTest
@Preview(showBackground = true)
@Composable
fun VoiceMarkPaper() =
    PebblesTheme {
        Box(Modifier.background(MaterialTheme.colorScheme.surface).padding(8.dp)) { VoiceMark(size = 18.dp) }
    }
