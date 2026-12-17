package app.pbbls.android.core.model

import java.io.File

/** A take the recorder finished: the m4a on disk and how long it ran. */
data class RecordedVoice(
    val file: File,
    val durationMs: Int,
)

/**
 * One take attached to a form, with the state of its upload (ports iOS `AttachedVoice`).
 *
 * [localFile] is the recording, kept so the player needs no download; it is null for a draft restored after the
 * process died, whose file was already uploaded. [storagePath] is where the object lives once uploaded.
 */
data class AttachedVoice(
    /** Client-generated lowercase UUID: the Storage folder and `voices.id`. */
    val id: String,
    val storagePath: String,
    val localFile: File?,
    val durationMs: Int,
    val state: UploadState,
) {
    enum class UploadState {
        UPLOADING,
        UPLOADED,
        FAILED,
    }
}

/**
 * The (at most one) voice an in-progress moment form holds (ports iOS `FormVoice`).
 *
 * - [Existing]: saved on the moment. Removing or replacing it detaches it; the save drops the row and then its file.
 * - [Pending]: a take of this form, uploading, uploaded or failed, with no row yet.
 */
sealed interface FormVoice {
    val durationMs: Int

    data class Existing(
        val voice: VoiceNote,
    ) : FormVoice {
        override val durationMs: Int get() = voice.durationMs
    }

    data class Pending(
        val voice: AttachedVoice,
    ) : FormVoice {
        override val durationMs: Int get() = voice.durationMs
    }
}
