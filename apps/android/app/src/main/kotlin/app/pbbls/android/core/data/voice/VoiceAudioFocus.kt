package app.pbbls.android.core.data.voice

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.util.Log
import androidx.core.content.ContextCompat

private const val TAG = "voice-focus"

/** The right to record or to be heard, borrowed from the other apps for one take or one listen. Main thread only. */
interface VoiceAudioFocus {
    enum class Use {
        /** Nothing else may sound, notifications included. */
        RECORDING,

        /** Music pauses, and resumes afterwards. */
        PLAYBACK,
    }

    /**
     * Asks for focus; false when it is refused (a call is in progress). [onLoss] is called on the main thread when
     * the sound must stop: another app took it, whether for good or for a moment, or, while playing, the headphones
     * went. An app that only asks the others to be quieter is no loss. The caller still has to [abandon].
     */
    fun request(
        use: Use,
        onLoss: () -> Unit,
    ): Boolean

    /** Gives focus back. Safe when none is held. */
    fun abandon()
}

/** What a voice sounds as: speech the user chose to hear, so it follows the media volume. */
internal val VoiceAudioAttributes: AudioAttributes by lazy {
    AudioAttributes
        .Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
}

/** [VoiceAudioFocus] over `AudioManager`. One per recorder or player: each holds its own focus. */
class SystemVoiceAudioFocus(
    private val context: Context,
) : VoiceAudioFocus {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var held: Held? = null

    private class Held(
        val request: AudioFocusRequest,
        val noisy: BroadcastReceiver?,
    )

    override fun request(
        use: VoiceAudioFocus.Use,
        onLoss: () -> Unit,
    ): Boolean {
        abandon()
        // A change posted before [abandon] can still arrive after it, so each request only answers for itself.
        var request: AudioFocusRequest? = null
        val lost = { if (held != null && held?.request === request) onLoss() }
        request =
            AudioFocusRequest
                .Builder(
                    when (use) {
                        VoiceAudioFocus.Use.RECORDING -> AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE
                        VoiceAudioFocus.Use.PLAYBACK -> AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                    },
                ).setAudioAttributes(VoiceAudioAttributes)
                // Ducking changes nothing: TalkBack asks for it to speak, so stopping here would stop a voice whose
                // key it has just read out. Android never lowers speech by itself ([VoiceAudioAttributes]); it tells
                // the listener, which lets it pass, so the voice goes on at its full volume.
                .setWillPauseWhenDucked(false)
                .setOnAudioFocusChangeListener { change -> if (mustStop(change)) lost() }
                .build()
        if (audio.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        held = Held(request, if (use == VoiceAudioFocus.Use.PLAYBACK) registerNoisy(lost) else null)
        return true
    }

    override fun abandon() {
        val held = held ?: return
        this.held = null
        audio.abandonAudioFocusRequest(held.request)
        held.noisy?.let(context::unregisterReceiver)
    }

    /** Headphones unplugged or out of reach: without this the voice would go on aloud, through the speaker. */
    private fun registerNoisy(onNoisy: () -> Unit): BroadcastReceiver {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    context: Context,
                    intent: Intent,
                ) {
                    Log.i(TAG, "the audio output went away")
                    onNoisy()
                }
            }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        return receiver
    }

    private fun mustStop(change: Int): Boolean = change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
}
