package app.pbbls.android.testing

import app.pbbls.android.features.path.voice.VoiceFormControllerFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import java.io.File
import kotlin.io.path.createTempDirectory

/**
 * What a form's ViewModel needs for its voice, over a fake microphone, speaker and Storage, in the test's own time.
 * Make it once `Dispatchers.Main` is a test dispatcher ([MainDispatcherRule]), whose clock it shares.
 */
class FakeVoiceForms(
    dispatcher: TestDispatcher = StandardTestDispatcher(),
) {
    private val directory: File = createTempDirectory("voice").toFile()
    val repo = FakeVoiceRepository()
    val microphone = FakeVoiceMicrophone()
    val machines = FakeVoiceMachineFactory(dispatcher, directory, repo)
    val controllers = VoiceFormControllerFactory(machines, microphone, repo, CoroutineScope(SupervisorJob() + dispatcher))

    /** Every recording and download on the phone now. */
    val filesOnDisk: List<File> get() = directory.walk().filter { it.isFile }.toList()
}
