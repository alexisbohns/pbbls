package app.pbbls.android

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import app.pbbls.android.core.data.rememberTapHaptics
import app.pbbls.android.core.data.voice.VoiceMachineFactory
import app.pbbls.android.core.data.voice.VoicePlayer
import app.pbbls.android.core.data.voice.VoiceRecorder
import app.pbbls.android.core.data.voice.VoiceRecorderState
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.features.path.voice.machine.VoiceMachine
import app.pbbls.android.features.path.voice.machine.VoiceMachineHost
import app.pbbls.android.features.path.voice.machine.VoiceMachinePhase
import app.pbbls.android.features.path.voice.machine.VoiceMachineState
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.measureTime

private const val TAG = "voice-lab"

/**
 * The voice lab (#1729): a debug-only launcher entry with a form's voice and its real sheets ([VoiceLabForm]), the
 * magnéto over the real microphone and speaker, and every phase below it, stopped, to hold against iOS. Nothing is
 * uploaded and no account is needed; the take stays in the cache until the next one or until the lab closes.
 */
@AndroidEntryPoint
class VoiceLabActivity : ComponentActivity() {
    @Inject lateinit var machines: VoiceMachineFactory

    private lateinit var recorder: VoiceRecorder
    private lateinit var player: VoicePlayer

    private val askForMicrophone =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) recorder.start() else recorder.denied()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        recorder = machines.recorder(lifecycleScope)
        player = machines.player(lifecycleScope)
        val state = VoiceMachineState(recorder, player, onRecord = ::record, onRedo = ::record)
        lifecycleScope.launch {
            recorder.state.filterIsInstance<VoiceRecorderState.Finished>().collect {
                Log.i(TAG, "a take of ${it.voice.durationMs} ms")
                player.load(it.voice.file)
            }
        }
        setContent {
            PebblesTheme {
                Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) { VoiceLab(state) }
            }
        }
    }

    private fun record() {
        val permission = Manifest.permission.RECORD_AUDIO
        if (ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED) {
            recorder.start()
        } else {
            askForMicrophone.launch(permission)
        }
    }

    override fun onStart() {
        super.onStart()
        val permission = Manifest.permission.RECORD_AUDIO
        if (ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED) recorder.allowed()
    }

    override fun onStop() {
        recorder.interrupt()
        player.pause()
        super.onStop()
    }

    override fun onDestroy() {
        val closing = measureTime { recorder.release() }
        val silencing = measureTime { player.release() }
        Log.i(TAG, "released: recorder $closing, player $silencing")
        super.onDestroy()
    }
}

private val FIXED_PHASES =
    listOf(
        "Empty" to voiceMachineAt(VoiceMachinePhase.EMPTY, durationMs = 0),
        "Recording, 20 s" to voiceMachineAt(VoiceMachinePhase.RECORDING, elapsedSeconds = 20),
        "Recording, 56 s" to voiceMachineAt(VoiceMachinePhase.RECORDING, elapsedSeconds = 56),
        "Recorded" to voiceMachineAt(VoiceMachinePhase.RECORDED),
        "Playing, 21 s" to voiceMachineAt(VoiceMachinePhase.PLAYING, elapsedSeconds = 21),
        "Paused, 21 s" to voiceMachineAt(VoiceMachinePhase.PAUSED, elapsedSeconds = 21),
        "Finished" to voiceMachineAt(VoiceMachinePhase.FINISHED),
        "Uploading" to voiceMachineAt(VoiceMachinePhase.UPLOADING),
        "Upload failed" to voiceMachineAt(VoiceMachinePhase.UPLOAD_FAILED),
        "Loading" to voiceMachineAt(VoiceMachinePhase.LOADING),
        "Unavailable" to voiceMachineAt(VoiceMachinePhase.UNAVAILABLE),
        "Denied" to voiceMachineAt(VoiceMachinePhase.DENIED, durationMs = 0),
    )

@Composable
private fun VoiceLab(state: VoiceMachineState) {
    val haptics = rememberTapHaptics { true }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        VoiceLabForm()
        VoiceMachineHost(state, onHaptic = haptics, modifier = Modifier.fillMaxWidth())
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            items(FIXED_PHASES, key = { it.first }) { (name, snapshot) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    VoiceMachine(snapshot = { snapshot }, onIntent = { false }, modifier = Modifier.fillMaxWidth(), reduceMotion = false)
                }
            }
        }
    }
}
