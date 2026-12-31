package app.pbbls.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.pbbls.android.core.data.Discarded
import app.pbbls.android.core.data.voice.VoiceMachineFactory
import app.pbbls.android.core.data.voice.VoiceMicrophone
import app.pbbls.android.core.data.voice.VoiceRepositing
import app.pbbls.android.core.designsystem.Spacing
import app.pbbls.android.di.ApplicationScope
import app.pbbls.android.features.path.voice.AddVoiceButton
import app.pbbls.android.features.path.voice.VoiceChip
import app.pbbls.android.features.path.voice.VoiceFormControllerFactory
import app.pbbls.android.features.path.voice.VoiceFormSheets
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/** The voice of a form that saves nothing: the real sheets and microphone, over uploads that go nowhere. */
@HiltViewModel
class VoiceLabViewModel
    @Inject
    constructor(
        machines: VoiceMachineFactory,
        microphone: VoiceMicrophone,
        @ApplicationScope scope: CoroutineScope,
    ) : ViewModel() {
        var uploadsFail by mutableStateOf(false)

        private val storage =
            object : VoiceRepositing {
                override suspend fun upload(
                    file: File,
                    voiceId: String,
                    userId: String,
                ) {
                    delay(2.seconds)
                    if (uploadsFail) throw IOException("the lab's uploads fail")
                }

                override suspend fun discardUnused(
                    voiceId: String,
                    storagePath: String,
                ) = Discarded.REMOVED

                override suspend fun delete(storagePath: String) = Unit

                override suspend fun signedUrl(storagePath: String): String = throw IOException("the lab stores nothing")
            }

        val form = VoiceFormControllerFactory(machines, microphone, storage, scope).create(viewModelScope, { "lab" }, { false })

        override fun onCleared() {
            form.cancel()
            form.release()
        }
    }

/** Add a voice, then its chip: keep, listen, record again, remove, and a failed upload to retry. */
@Composable
fun VoiceLabForm(viewModel: VoiceLabViewModel = hiltViewModel()) {
    val voice by viewModel.form.voice.collectAsStateWithLifecycle()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.lg),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        voice?.let { VoiceChip(it, onClick = viewModel.form::openListening) } ?: AddVoiceButton(viewModel.form::openRecorder)
        FilterChip(viewModel.uploadsFail, { viewModel.uploadsFail = !viewModel.uploadsFail }, label = { Text("Uploads fail") })
    }
    VoiceFormSheets(viewModel.form, hapticsOn = { true })
}
