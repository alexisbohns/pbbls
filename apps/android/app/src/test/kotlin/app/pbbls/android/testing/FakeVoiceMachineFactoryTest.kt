package app.pbbls.android.testing

import android.app.Application
import android.os.Looper
import app.pbbls.android.core.data.voice.VoiceFileStore
import app.pbbls.android.core.data.voice.VoicePlayerState
import app.pbbls.android.core.data.voice.VoiceRecorderState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** The fake machines on Robolectric's looper, as every UI test gets them: the seconds follow the clock the test moves. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class FakeVoiceMachineFactoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val looper = shadowOf(Looper.getMainLooper())

    @Test
    fun `a take records, is handed over and plays on the looper's clock`() {
        val main = Dispatchers.Main.immediate
        val files = VoiceFileStore(folder.root, main, System::currentTimeMillis)
        val machines = FakeVoiceMachineFactory(files, FakeVoiceRepository(), io = main, timeSource = LooperTimeSource)
        val scope = CoroutineScope(SupervisorJob() + main)
        val recorder = machines.recorder(scope)

        recorder.start()
        looper.idleFor(Duration.ofSeconds(7))
        assertEquals(VoiceRecorderState.Recording(7), recorder.state.value)
        recorder.stop()
        looper.idle()
        val take = checkNotNull(recorder.handOver())
        recorder.release()

        val player = machines.player(scope)
        player.load(take.file)
        player.play()
        looper.idle()
        assertEquals(VoicePlayerState.Playing, player.state.value)
        machines.engines.last.position = 5_000
        looper.idleFor(Duration.ofMillis(100))
        assertEquals(0.5f, player.progress.value)
        player.release()
        assertFalse(machines.engines.last.isPlaying)
    }
}
