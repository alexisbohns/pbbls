package app.pbbls.android.testing

import app.pbbls.android.core.data.voice.VoiceAudioFocus

/** Audio focus in memory: whether it is held, for what, and a way to take it. */
class FakeVoiceAudioFocus(
    private val log: MutableList<String> = mutableListOf(),
) : VoiceAudioFocus {
    /** Whether the next requests are granted; false is a call in progress. */
    var isGranted = true

    /** What focus is held for now; null once it is given back. */
    var held: VoiceAudioFocus.Use? = null
        private set
    val requests = mutableListOf<VoiceAudioFocus.Use>()
    private var onLoss: (() -> Unit)? = null

    override fun request(
        use: VoiceAudioFocus.Use,
        onLoss: () -> Unit,
    ): Boolean {
        log += "focus.request"
        requests += use
        if (!isGranted) return false
        held = use
        this.onLoss = onLoss
        return true
    }

    override fun abandon() {
        if (held != null) log += "focus.abandon"
        held = null
        onLoss = null
    }

    /** Another app takes the sound: a call, an alarm. */
    fun lose() {
        onLoss?.invoke()
    }
}
