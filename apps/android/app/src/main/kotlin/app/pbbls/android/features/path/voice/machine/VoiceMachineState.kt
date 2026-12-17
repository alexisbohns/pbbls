package app.pbbls.android.features.path.voice.machine

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.structuralEqualityPolicy
import app.pbbls.android.core.data.voice.VoiceLimits
import app.pbbls.android.core.data.voice.VoicePlayer
import app.pbbls.android.core.data.voice.VoicePlayerState
import app.pbbls.android.core.data.voice.VoiceRecorder
import app.pbbls.android.core.data.voice.VoiceRecorderState
import app.pbbls.android.core.model.AttachedVoice
import kotlinx.coroutines.flow.combine
import java.time.Instant
import kotlin.math.roundToInt

/** Keeps the time between two of the recorder's seconds from ever reading the next one. */
private const val JUST_UNDER_A_SECOND_MS = 999

/** The player ticks every 100 ms, late when the main thread is busy; past this the voice itself has stalled. */
private const val PLAYER_STALL_MS = 250
private const val NANOS_PER_MS = 1_000_000L

/** What the machine is told of the voice by its owner, beside the two engines. */
@Immutable
data class VoiceMachineSource(
    /** The upload of a voice not saved yet; null for a saved one. */
    val upload: AttachedVoice.UploadState? = null,
    /** A kept or saved voice's length; null when there is none. A take under review brings its own. */
    val keptDurationMs: Int? = null,
    val date: Instant? = null,
    /** False where the voice can only be listened to. */
    val allowsRedo: Boolean = true,
    /** The owner has taken the recording over: every key is dead. */
    val isLocked: Boolean = false,
)

/**
 * Reads the recorder, the player and the [source] as one [snapshot] and a position, [elapsedMs], and turns a skin's
 * intents into calls on them (ports iOS `VoiceMachineModel`). [recorder] is null where the voice can only be heard.
 *
 * [VoiceMachineHost] runs [observe] and [onFrame]; an owner only constructs it and keeps [source] up to date.
 * Main thread only.
 */
@Stable
class VoiceMachineState(
    private val recorder: VoiceRecorder?,
    private val player: VoicePlayer,
    source: VoiceMachineSource = VoiceMachineSource(),
    /** The record key. An owner that still has to ask for the microphone does it here, then starts the recorder. */
    private val onRecord: () -> Unit = { recorder?.start() },
    /** Play with nothing loaded: the owner loads the voice and plays it. */
    private val onFirstPlay: () -> Unit = {},
    /** The player is already silent when this is called. */
    private val onRedo: () -> Unit = {},
    private val onRetryUpload: () -> Unit = {},
) {
    private data class Engines(
        val recorder: VoiceRecorderState?,
        val player: VoicePlayerState,
        val finishCount: Int,
    )

    var source by mutableStateOf(source)

    private var engines by mutableStateOf(readEngines())
    private var progress by mutableFloatStateOf(player.progress.value)

    /** The finish count when the voice was last played or thrown away: the player passed it, so it reached the end. */
    private var seenFinishes by mutableIntStateOf(player.finishCount.value)

    /** Where the last frame put the tape; null when only the engine's own word counts. */
    private var frameElapsedMs by mutableStateOf<Int?>(null)

    /** Whether the engines spoke since the last frame, and the first frame that saw what they said. */
    private var isNewTick = true
    private var tickFrameNanos = 0L

    /** Where the tape last was while playing, which the next frame does not turn back from. */
    private var playedToMs: Int? = null

    private val phase: VoiceMachinePhase
        get() =
            voiceMachinePhase(
                recorder = engines.recorder,
                player = engines.player,
                upload = source.upload,
                playedToEnd = engines.finishCount != seenFinishes,
                hasVoice = source.keptDurationMs != null,
            )

    private val lengthMs: Int get() = if (engines.recorder is VoiceRecorderState.Recording) VoiceLimits.MAX_MS else voiceLengthMs()

    /**
     * Into the take while recording, else into the voice. Read it only where it is drawn: while the tape moves it
     * changes with every frame.
     */
    val elapsedMs: Int get() = (frameElapsedMs ?: engineElapsedMs()).coerceIn(0, lengthMs)

    private val elapsedSeconds by derivedStateOf { elapsedMs / 1_000 }

    /** The same object until something in it changes, at most once a second: it can be read while composing. */
    val snapshot: VoiceMachineSnapshot by derivedStateOf(structuralEqualityPolicy()) {
        val phase = phase
        VoiceMachineSnapshot(
            phase = phase,
            elapsedSeconds = elapsedSeconds,
            lengthMs = lengthMs,
            canRecord = permits(VoiceMachineIntent.RECORD, phase),
            canPlay = permits(VoiceMachineIntent.PLAY, phase),
            canStop = permits(VoiceMachineIntent.STOP, phase),
            canRedo = permits(VoiceMachineIntent.REDO, phase),
            date = source.date,
        )
    }

    /** Does what the phase and the context allow, and drops the rest. Returns whether it was done. */
    fun send(intent: VoiceMachineIntent): Boolean {
        refresh()
        val phase = phase
        if (!permits(intent, phase)) return false
        when (intent) {
            VoiceMachineIntent.RECORD -> {
                forgetFinish()
                onRecord()
            }
            VoiceMachineIntent.STOP -> if (phase == VoiceMachinePhase.RECORDING) recorder?.stop() else player.stop()
            VoiceMachineIntent.PLAY -> {
                forgetFinish()
                if (engines.player == VoicePlayerState.Idle) onFirstPlay() else player.play()
            }
            VoiceMachineIntent.PAUSE -> player.pause()
            VoiceMachineIntent.REDO -> {
                forgetFinish()
                player.stop()
                onRedo()
            }
            VoiceMachineIntent.RETRY_UPLOAD -> onRetryUpload()
        }
        refresh()
        return true
    }

    /** Follows the engines until cancelled. */
    internal suspend fun observe() {
        val playback = combine(player.state, player.progress, player.finishCount) { _, _, _ -> }
        if (recorder == null) {
            playback.collect { refresh() }
        } else {
            combine(recorder.state, playback) { _, _ -> }.collect { refresh() }
        }
    }

    /**
     * One frame of a moving tape. The recorder only speaks once a second and the player ten times, so the time since
     * the first frame that saw their last word is added. A player that reports a little less than was shown holds
     * the tape still until it catches up, rather than turning it back.
     */
    internal fun onFrame(frameNanos: Long) {
        if (isNewTick) {
            isNewTick = false
            tickFrameNanos = frameNanos
        }
        val sinceTickMs = ((frameNanos - tickFrameNanos) / NANOS_PER_MS).toInt().coerceAtLeast(0)
        if (engines.recorder is VoiceRecorderState.Recording) {
            frameElapsedMs = engineElapsedMs() + sinceTickMs.coerceAtMost(JUST_UNDER_A_SECOND_MS)
            return
        }
        val reached = engineElapsedMs() + sinceTickMs.coerceAtMost(PLAYER_STALL_MS)
        val shown = playedToMs?.takeIf { it - reached in 1..PLAYER_STALL_MS } ?: reached
        playedToMs = shown
        frameElapsedMs = shown
    }

    private fun refresh() {
        val now = readEngines()
        val nowProgress = player.progress.value
        if (now == engines && nowProgress == progress) return
        engines = now
        progress = nowProgress
        frameElapsedMs = null
        isNewTick = true
        if (now.player != VoicePlayerState.Playing) playedToMs = null
    }

    private fun readEngines() = Engines(recorder?.state?.value, player.state.value, player.finishCount.value)

    private fun engineElapsedMs(): Int =
        when (val recorder = engines.recorder) {
            is VoiceRecorderState.Recording -> recorder.elapsedSeconds * 1_000
            else -> (progress * voiceLengthMs()).roundToInt()
        }

    private fun voiceLengthMs(): Int = (engines.recorder as? VoiceRecorderState.Finished)?.voice?.durationMs ?: source.keptDurationMs ?: 0

    private fun forgetFinish() {
        seenFinishes = engines.finishCount
    }

    private fun permits(
        intent: VoiceMachineIntent,
        phase: VoiceMachinePhase,
    ): Boolean =
        !source.isLocked &&
            intent in phase.accepts &&
            when (intent) {
                VoiceMachineIntent.RECORD -> recorder != null
                VoiceMachineIntent.REDO -> source.allowsRedo
                VoiceMachineIntent.PLAY -> phase != VoiceMachinePhase.UNAVAILABLE || hasVoiceToTryAgain
                else -> true
            }

    /** A stored voice or a kept take that would not play, as against a recording that never started. */
    private val hasVoiceToTryAgain: Boolean
        get() =
            engines.recorder != VoiceRecorderState.Failed &&
                (source.keptDurationMs != null || engines.recorder is VoiceRecorderState.Finished)
}
