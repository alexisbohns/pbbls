package app.pbbls.android.core.data.voice

import android.util.Log
import app.pbbls.android.core.model.VoiceNote
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import kotlin.time.Duration.Companion.milliseconds

private const val TAG = "voice-player"

sealed interface VoicePlayerState {
    /** Nothing is loaded. */
    data object Idle : VoicePlayerState

    data object Loading : VoicePlayerState

    /** At the start, silent. */
    data object Ready : VoicePlayerState

    data object Playing : VoicePlayerState

    data object Paused : VoicePlayerState

    /** The voice could not be fetched or opened, or broke while playing. Playing it tries again. */
    data object Unavailable : VoicePlayerState
}

/**
 * Plays one voice (ports iOS `VoicePlayer` and `VoicePlayback`, #1729): a take from its local file, or a stored
 * voice, which is signed, downloaded and then played from the local copy. Nothing is fetched before [load].
 *
 * Audio focus is held only while playing. Losing it, or the headphones, pauses and never resumes by itself.
 *
 * Main thread only, [scope] included. The owner calls [release] when it goes.
 */
class VoicePlayer(
    private val engines: VoiceEngineOpening,
    private val focus: VoiceAudioFocus,
    private val files: VoiceFileStore,
    private val repo: VoiceRepositing,
    private val fetcher: VoiceFetching,
    private val scope: CoroutineScope,
) {
    private sealed interface Source {
        /** A recording on disk, which stays its owner's. */
        data class Local(
            val file: File,
        ) : Source

        data class Stored(
            val voice: VoiceNote,
        ) : Source
    }

    private val mutableState = MutableStateFlow<VoicePlayerState>(VoicePlayerState.Idle)
    private val mutableProgress = MutableStateFlow(0f)
    private val mutableFinishCount = MutableStateFlow(0)

    val state: StateFlow<VoicePlayerState> = mutableState.asStateFlow()

    /** 0 to 1, refreshed every [TICK] while playing and still otherwise. */
    val progress: StateFlow<Float> = mutableProgress.asStateFlow()

    /** Goes up each time the voice reaches its end by itself. */
    val finishCount: StateFlow<Int> = mutableFinishCount.asStateFlow()

    private var source: Source? = null
    private var engine: VoiceEngine? = null

    /** The local copy of a stored voice, deleted with the source it belongs to. */
    private var download: File? = null
    private var loading: Job? = null
    private var ticker: Job? = null
    private var playWhenReady = false
    private var isReleased = false

    /** Goes up whenever the source changes, so a late call from an engine that is gone is ignored. */
    private var generation = 0

    // ---- Loading ----

    /** A take. The file stays the caller's: the player never deletes it. */
    fun load(file: File) = load(Source.Local(file), thenPlay = false)

    /** A stored voice, fetched now. */
    fun load(voice: VoiceNote) = load(Source.Stored(voice), thenPlay = false)

    /**
     * The first press on play, with nothing loaded: [file] loads and plays. One press is one try, even when the load
     * fails before this returns.
     */
    fun loadAndPlay(file: File) = load(Source.Local(file), thenPlay = true)

    /** The same for a stored voice. */
    fun loadAndPlay(voice: VoiceNote) = load(Source.Stored(voice), thenPlay = true)

    // ---- Transport ----

    /** The play key: plays or pauses. A tap while the voice loads does nothing. */
    fun toggle() {
        when (mutableState.value) {
            VoicePlayerState.Playing -> pause()
            VoicePlayerState.Loading -> Unit
            else -> play()
        }
    }

    /** Plays, as soon as it is loaded if need be. A voice that could not be loaded is loaded again. */
    fun play() {
        when (mutableState.value) {
            VoicePlayerState.Ready, VoicePlayerState.Paused -> startPlaying()
            VoicePlayerState.Loading -> playWhenReady = true
            VoicePlayerState.Unavailable -> source?.let { load(it, thenPlay = true) }
            VoicePlayerState.Idle, VoicePlayerState.Playing -> Unit
        }
    }

    /** Pauses, or takes back a [play] that is waiting for the voice to load. */
    fun pause() {
        playWhenReady = false
        if (mutableState.value != VoicePlayerState.Playing) return
        engine?.pause()
        stopTicker()
        refreshProgress()
        mutableState.value = VoicePlayerState.Paused
        focus.abandon()
    }

    /** Silent and back at the start, whatever the state. A load in flight is cancelled and forgotten. */
    fun stop() {
        if (mutableState.value == VoicePlayerState.Loading) {
            clear()
            return
        }
        halt()
        engine?.pause()
        engine?.rewind()
        if (engine != null) mutableState.value = VoicePlayerState.Ready
    }

    /** Silent, and nothing is loaded any more: the owner's voice changed, or its file is about to go. */
    fun clear() {
        unload()
        source = null
        mutableState.value = VoicePlayerState.Idle
    }

    /** The owner is going: silent before this returns, and the downloaded copy is deleted. Nothing loads afterwards. */
    fun release() {
        isReleased = true
        clear()
    }

    // ---- Private ----

    private fun load(
        source: Source,
        thenPlay: Boolean,
    ) {
        if (isReleased) return
        unload()
        this.source = source
        playWhenReady = thenPlay
        mutableState.value = VoicePlayerState.Loading
        val mine = generation
        loading = scope.launch { open(source, mine) }
    }

    private suspend fun open(
        source: Source,
        mine: Int,
    ) {
        try {
            val file =
                when (source) {
                    is Source.Local -> source.file
                    is Source.Stored -> fetch(source.voice)
                }
            engine =
                engines.open(
                    file,
                    onFinished = { if (mine == generation) finished() },
                    onFailed = { if (mine == generation) failed() },
                )
        } catch (e: Exception) {
            // A newer source or a stop cancelled this load: it must not publish. Any other cancellation is a timeout
            // further down, which is a failure like the rest.
            currentCoroutineContext().ensureActive()
            // The message can carry the signed URL.
            Log.e(TAG, "could not load the voice: ${e::class.simpleName}")
            failed()
            return
        }
        mutableState.value = VoicePlayerState.Ready
        if (playWhenReady) startPlaying()
    }

    /** The local copy of [voice]; on any failure, cancellation included, no file stays. */
    private suspend fun fetch(voice: VoiceNote): File {
        val url = repo.signedUrl(voice.storagePath)
        currentCoroutineContext().ensureActive()
        val file = files.newDownload()
        try {
            fetcher.fetch(url, file)
            currentCoroutineContext().ensureActive()
        } catch (e: Throwable) {
            files.delete(file)
            throw e
        }
        download = file
        return file
    }

    private fun startPlaying() {
        val engine = engine ?: return
        playWhenReady = false
        if (!focus.request(VoiceAudioFocus.Use.PLAYBACK, ::pause)) {
            Log.w(TAG, "audio focus refused")
            return
        }
        if (!engine.play()) {
            failed()
            return
        }
        mutableState.value = VoicePlayerState.Playing
        startTicker(engine)
    }

    private fun finished() {
        // An end that was already on its way when the user stopped is not one.
        if (mutableState.value != VoicePlayerState.Playing && mutableState.value != VoicePlayerState.Paused) return
        halt()
        engine?.rewind()
        mutableFinishCount.update { it + 1 }
        mutableState.value = VoicePlayerState.Ready
    }

    /** The voice cannot be heard. The source stays, for [play] to try again. */
    private fun failed() {
        unload()
        mutableState.value = VoicePlayerState.Unavailable
    }

    /** Lets go of everything the current source opened. The state is the caller's to set. */
    private fun unload() {
        generation += 1
        loading?.cancel()
        loading = null
        halt()
        engine?.release()
        engine = null
        download?.let(files::delete)
        download = null
    }

    private fun halt() {
        playWhenReady = false
        stopTicker()
        mutableProgress.value = 0f
        focus.abandon()
    }

    private fun startTicker(engine: VoiceEngine) {
        stopTicker()
        ticker =
            scope.launch {
                var silentTicks = 0
                while (true) {
                    delay(TICK)
                    refreshProgress()
                    // An engine that went silent without saying why must not look as if it played. One silent tick is
                    // normal: the end of the voice is reported just after the sound stops.
                    silentTicks = if (engine.isPlaying) 0 else silentTicks + 1
                    if (silentTicks == 2) pause()
                }
            }
    }

    private fun stopTicker() {
        ticker?.cancel()
        ticker = null
    }

    private fun refreshProgress() {
        val engine = engine ?: return
        if (engine.durationMs <= 0) return
        mutableProgress.value = (engine.positionMs.toFloat() / engine.durationMs).coerceIn(0f, 1f)
    }

    private companion object {
        val TICK = 100.milliseconds
    }
}
