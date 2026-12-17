package app.pbbls.android.features.path.voice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pbbls.android.R
import app.pbbls.android.core.data.rememberTapHaptics
import app.pbbls.android.core.data.voice.VoicePlayer
import app.pbbls.android.core.data.voice.VoicePlayerState
import app.pbbls.android.core.designsystem.Spacing
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.features.path.voice.machine.VoiceMachineHost
import app.pbbls.android.features.path.voice.machine.VoiceMachineSource
import app.pbbls.android.features.path.voice.machine.VoiceMachineState
import java.time.Instant

/**
 * A saved moment's voice drawn as the listening machine on its page (ports iOS `MomentVoiceMachine`): no chip, no
 * sheet, and no recorder, so record and redo are dead keys. It plays through [player], which its screen owns so it can
 * silence it whenever the user leaves.
 *
 * It never loads on its own and never plays by itself: the first play key calls [onFirstPlay], which loads the stored
 * voice and plays it. A voice that cannot be fetched keeps the machine, says so under it, and its play key tries again.
 * Callers key it on the voice's id, so a replaced voice starts clean.
 */
@Composable
internal fun MomentVoiceMachine(
    voice: VoiceNote,
    date: Instant?,
    player: VoicePlayer,
    onFirstPlay: () -> Unit,
    hapticsOn: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    val firstPlay by rememberUpdatedState(onFirstPlay)
    val state =
        remember(voice.id, player) {
            VoiceMachineState(
                recorder = null,
                player = player,
                source = VoiceMachineSource(keptDurationMs = voice.durationMs, date = date, allowsRedo = false),
                onFirstPlay = { firstPlay() },
            )
        }
    // The moment's time can change under an open page (an edit); the machine does not start over for it.
    SideEffect { if (state.source.date != date) state.source = state.source.copy(date = date) }
    val playerState by player.state.collectAsStateWithLifecycle()
    val haptic = rememberTapHaptics(hapticsOn)
    MomentVoiceContent(isUnavailable = playerState == VoicePlayerState.Unavailable, modifier = modifier) { machineModifier ->
        VoiceMachineHost(state, haptic, machineModifier)
    }
}

/** The machine and, under it, why it cannot be heard; stateless, so the previews render it. */
@Composable
internal fun MomentVoiceContent(
    isUnavailable: Boolean,
    modifier: Modifier = Modifier,
    machine: @Composable (Modifier) -> Unit,
) {
    Column(
        modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        VoiceMachineRow(machine)
        if (isUnavailable) VoiceSheetMessage(stringResource(R.string.voice_unavailable))
    }
}
