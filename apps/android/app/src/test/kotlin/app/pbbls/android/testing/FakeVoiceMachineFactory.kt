package app.pbbls.android.testing

import android.os.SystemClock
import app.pbbls.android.core.data.voice.VoiceFileStore
import app.pbbls.android.core.data.voice.VoiceMachineFactory
import app.pbbls.android.core.data.voice.VoicePlayer
import app.pbbls.android.core.data.voice.VoiceRecorder
import app.pbbls.android.core.data.voice.VoiceRepositing
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestDispatcher
import java.io.File
import kotlin.time.AbstractLongTimeSource
import kotlin.time.DurationUnit
import kotlin.time.TimeSource

/**
 * The real [VoiceRecorder] and [VoicePlayer] over a fake microphone, engine, focus and download, so a ViewModel or a
 * UI test drives the hardware and keeps the rules.
 *
 * A player that plays has a ticker that never ends: advance the clock by a duration, not `advanceUntilIdle`, until
 * it is paused, stopped or released.
 */
class FakeVoiceMachineFactory(
    private val files: VoiceFileStore,
    private val repo: VoiceRepositing,
    private val io: CoroutineDispatcher,
    private val timeSource: TimeSource,
) : VoiceMachineFactory {
    /** For a JVM test: everything on [dispatcher]'s virtual time, files under [directory]. */
    @OptIn(ExperimentalCoroutinesApi::class)
    constructor(
        dispatcher: TestDispatcher,
        directory: File,
        repo: VoiceRepositing = FakeVoiceRepository(),
    ) : this(VoiceFileStore(directory, dispatcher, System::currentTimeMillis), repo, dispatcher, dispatcher.scheduler.timeSource)

    /** One microphone per recorder made, oldest first. */
    val captures = mutableListOf<FakeVoiceCapture>()

    /** The last recorder's microphone. */
    val capture: FakeVoiceCapture get() = captures.last()

    /** What the next recorders' microphones start as: a longer take, a failure. */
    var setUpCapture: FakeVoiceCapture.() -> Unit = {}

    /** Shared by every recorder, and by every player. */
    val recordingFocus = FakeVoiceAudioFocus()
    val playbackFocus = FakeVoiceAudioFocus()

    /** Shared by every player made. */
    val engines = FakeVoiceEngines()
    val fetcher = FakeVoiceFetcher()

    override fun recorder(scope: CoroutineScope): VoiceRecorder {
        val capture = FakeVoiceCapture().apply(setUpCapture).also { captures += it }
        return VoiceRecorder(capture, recordingFocus, files, scope, io, timeSource)
    }

    override fun player(scope: CoroutineScope) = VoicePlayer(engines, playbackFocus, files, repo, fetcher, scope)
}

/** Robolectric's clock, the one its main looper delays by. */
object LooperTimeSource : AbstractLongTimeSource(DurationUnit.MILLISECONDS) {
    override fun read(): Long = SystemClock.uptimeMillis()
}
