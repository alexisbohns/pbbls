package app.pbbls.android.features.path.voice.machine

import app.pbbls.android.core.data.voice.VoicePlayerState
import app.pbbls.android.core.data.voice.VoiceRecorderState
import app.pbbls.android.core.model.AttachedVoice

enum class VoiceMachinePhase {
    EMPTY,
    RECORDING,
    RECORDED,
    PLAYING,
    PAUSED,
    FINISHED,
    UPLOADING,
    UPLOAD_FAILED,
    LOADING,
    UNAVAILABLE,
    DENIED,
    ;

    /** The tape runs: the only phases the frame clock runs in. */
    val isMoving: Boolean get() = this == RECORDING || this == PLAYING

    /** What the phase accepts. The state still drops what its own context cannot do. */
    val accepts: Set<VoiceMachineIntent>
        get() =
            when (this) {
                EMPTY -> setOf(VoiceMachineIntent.RECORD)
                RECORDING -> setOf(VoiceMachineIntent.STOP)
                RECORDED, FINISHED, UPLOADING -> setOf(VoiceMachineIntent.PLAY, VoiceMachineIntent.REDO)
                PLAYING -> setOf(VoiceMachineIntent.PAUSE, VoiceMachineIntent.STOP, VoiceMachineIntent.REDO)
                PAUSED -> setOf(VoiceMachineIntent.PLAY, VoiceMachineIntent.STOP, VoiceMachineIntent.REDO)
                UPLOAD_FAILED -> setOf(VoiceMachineIntent.RETRY_UPLOAD, VoiceMachineIntent.PLAY, VoiceMachineIntent.REDO)
                UNAVAILABLE -> setOf(VoiceMachineIntent.RECORD, VoiceMachineIntent.REDO)
                LOADING, DENIED -> emptySet()
            }
}

/** What a machine can be asked. Removing a voice is the screen's, and there is no seeking in a minute. */
enum class VoiceMachineIntent {
    RECORD,
    STOP,
    PLAY,
    PAUSE,
    REDO,
    RETRY_UPLOAD,
}

/**
 * Which phase the inputs add up to, first match wins (ports iOS `VoiceMachinePhaseLogic`). The recorder speaks first,
 * then a voice being heard, then its upload, then the player at rest. An upload that is done is no phase.
 */
fun voiceMachinePhase(
    recorder: VoiceRecorderState?,
    player: VoicePlayerState,
    upload: AttachedVoice.UploadState?,
    playedToEnd: Boolean,
    hasVoice: Boolean,
): VoiceMachinePhase {
    val haveVoice = hasVoice || recorder is VoiceRecorderState.Finished
    return when {
        recorder == VoiceRecorderState.Denied -> VoiceMachinePhase.DENIED
        recorder == VoiceRecorderState.Failed -> VoiceMachinePhase.UNAVAILABLE
        recorder is VoiceRecorderState.Recording -> VoiceMachinePhase.RECORDING
        player == VoicePlayerState.Playing -> VoiceMachinePhase.PLAYING
        player == VoicePlayerState.Paused -> VoiceMachinePhase.PAUSED
        upload == AttachedVoice.UploadState.FAILED -> VoiceMachinePhase.UPLOAD_FAILED
        upload == AttachedVoice.UploadState.UPLOADING -> VoiceMachinePhase.UPLOADING
        player == VoicePlayerState.Loading -> VoiceMachinePhase.LOADING
        player == VoicePlayerState.Unavailable -> VoiceMachinePhase.UNAVAILABLE
        !haveVoice -> VoiceMachinePhase.EMPTY
        playedToEnd && player == VoicePlayerState.Ready -> VoiceMachinePhase.FINISHED
        else -> VoiceMachinePhase.RECORDED
    }
}

/** A key as TalkBack knows it, in the drawn order: its action changes, the key does not. */
enum class VoiceMachineSlot {
    RECORD_OR_STOP,
    PLAY_OR_PAUSE,
    REDO,
}

data class VoiceMachineKey(
    val slot: VoiceMachineSlot,
    val intent: VoiceMachineIntent,
)

/** The keys that do something now. Retrying an upload is the screen's button, not a key. */
val VoiceMachineSnapshot.keys: List<VoiceMachineKey>
    get() =
        buildList {
            if (canRecord) {
                add(VoiceMachineKey(VoiceMachineSlot.RECORD_OR_STOP, VoiceMachineIntent.RECORD))
            } else if (canStop) {
                add(VoiceMachineKey(VoiceMachineSlot.RECORD_OR_STOP, VoiceMachineIntent.STOP))
            }
            if (phase == VoiceMachinePhase.PLAYING) {
                add(VoiceMachineKey(VoiceMachineSlot.PLAY_OR_PAUSE, VoiceMachineIntent.PAUSE))
            } else if (canPlay) {
                add(VoiceMachineKey(VoiceMachineSlot.PLAY_OR_PAUSE, VoiceMachineIntent.PLAY))
            }
            if (canRedo) add(VoiceMachineKey(VoiceMachineSlot.REDO, VoiceMachineIntent.REDO))
        }
