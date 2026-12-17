package app.pbbls.android.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The one voice a moment may hold, as `v_moments_full.voice` projects it. [storagePath] is the object in
 * `pebbles-voice`, `{user_id}/{voice_id}/voice.m4a`; [durationMs] is the take's length, 1 000 to 60 000.
 */
@Serializable
data class VoiceNote(
    val id: String,
    @SerialName("storage_path")
    val storagePath: String,
    @SerialName("duration_ms")
    val durationMs: Int,
)
