package app.pbbls.android.features.path.voice.machine

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import app.pbbls.android.R
import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.core.designsystem.MagnetoColors
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.rememberReduceMotion
import app.pbbls.android.features.path.voice.VoiceTimeFormat
import app.pbbls.android.features.path.voice.machine.magneto.MAGNETO_HEIGHT
import app.pbbls.android.features.path.voice.machine.magneto.MAGNETO_WIDTH
import app.pbbls.android.features.path.voice.machine.magneto.MagnetoKeyPlace
import app.pbbls.android.features.path.voice.machine.magneto.MagnetoSkin
import app.pbbls.android.features.path.voice.machine.magneto.TARGET_HEIGHT
import app.pbbls.android.features.path.voice.machine.magneto.TARGET_WIDTH

/** Below this the keys would be too small to press, so a narrower place scrolls the machine sideways instead. */
internal const val MINIMUM_SCALE = 0.9f

internal fun machineScale(available: Dp): Float = (available / MAGNETO_WIDTH.dp).coerceIn(MINIMUM_SCALE, 1f)

/**
 * The machine over [state], with everything a skin must not do (ports iOS `VoiceMachineHost`): following the engines,
 * the frame clock, fitting the width, TalkBack and haptics. The clock runs only while the tape moves and the screen
 * is in front; otherwise nothing here asks for a frame.
 *
 * Its shadow falls about 40 dp below and 20 dp beside it: a parent that clips needs that much padding to show it all.
 */
@Composable
fun VoiceMachineHost(
    state: VoiceMachineState,
    onHaptic: (TapHaptic) -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(state) { state.observe() }
    val isMoving by remember(state) { derivedStateOf { state.snapshot.phase.isMoving } }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    if (isMoving && lifecycle.isAtLeast(Lifecycle.State.RESUMED)) {
        LaunchedEffect(state) { while (true) withFrameNanos(state::onFrame) }
    }
    VoiceMachine(
        snapshot = { state.snapshot },
        onIntent = { intent -> if (state.send(intent)) onHaptic(TapHaptic.ADVANCE) },
        modifier = modifier,
    )
}

/** The machine drawing any [snapshot], with no engine behind it: what the previews and the lab show. */
@Composable
internal fun VoiceMachine(
    snapshot: () -> VoiceMachineSnapshot,
    onIntent: (VoiceMachineIntent) -> Unit,
    modifier: Modifier = Modifier,
    reduceMotion: Boolean = rememberReduceMotion(),
) {
    // One lambda for the machine's whole life, so what is remembered on it holds.
    val current by rememberUpdatedState(snapshot)
    val read = remember { { current() } }
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val scale = machineScale(maxWidth)
        val density = LocalDensity.current
        Box(Modifier.size(MAGNETO_WIDTH.dp * scale, MAGNETO_HEIGHT.dp * scale), contentAlignment = Alignment.Center) {
            // The machine is drawn at its own density, so it stays sharp when it shrinks and ignores the font scale.
            CompositionLocalProvider(LocalDensity provides Density(density.density * scale, fontScale = 1f)) {
                Box(Modifier.semantics { isTraversalGroup = true }) {
                    MagnetoSkin(read, reduceMotion, MagnetoColors.of(PebblesTheme.spine.colors.isNight), onIntent)
                    SpokenKeys(read, onIntent)
                }
            }
        }
    }
}

/** A key on offer, with the seconds that describe it: a change of either is a change of what TalkBack says. */
private data class SpokenKey(
    val key: VoiceMachineKey,
    val place: MagnetoKeyPlace,
    val secondsLeft: Int?,
    val listening: Pair<Int, Int>?,
)

private fun VoiceMachineSnapshot.spokenKeys(): List<SpokenKey> =
    keys.map { key ->
        SpokenKey(
            key = key,
            place =
                when (key.slot) {
                    VoiceMachineSlot.PLAY_OR_PAUSE -> MagnetoKeyPlace.PLAY
                    VoiceMachineSlot.REDO -> MagnetoKeyPlace.REDO
                    // A take is stopped where it was started, so the focus does not move.
                    VoiceMachineSlot.RECORD_OR_STOP ->
                        if (canRecord || phase == VoiceMachinePhase.RECORDING) MagnetoKeyPlace.RECORD else MagnetoKeyPlace.STOP
                },
            secondsLeft = secondsLeft.takeIf { key.intent == VoiceMachineIntent.STOP && phase == VoiceMachinePhase.RECORDING },
            listening = listeningSeconds.takeIf { key.slot == VoiceMachineSlot.PLAY_OR_PAUSE },
        )
    }

/**
 * What TalkBack finds: one button per key that does something, over the drawn one. A button belongs to its slot, not
 * to its action, so the focus stays on it when record becomes stop.
 *
 * The time is said with the label and is not a state description, because TalkBack reads a new state aloud by itself:
 * every second, into the recording.
 */
@Composable
private fun SpokenKeys(
    snapshot: () -> VoiceMachineSnapshot,
    onIntent: (VoiceMachineIntent) -> Unit,
) {
    val spoken by remember(snapshot) { derivedStateOf { snapshot().spokenKeys() } }
    val locale = LocalConfiguration.current.locales[0]
    spoken.forEach { (key, place, secondsLeft, listening) ->
        key(key.slot) {
            val label = stringResource(key.intent.label)
            val time =
                when {
                    secondsLeft != null ->
                        stringResource(R.string.voice_time_left, VoiceTimeFormat.spoken(secondsLeft * 1_000, locale))
                    listening != null ->
                        stringResource(
                            R.string.voice_time_of,
                            VoiceTimeFormat.spoken(listening.first * 1_000, locale),
                            VoiceTimeFormat.spoken(listening.second * 1_000, locale),
                        )
                    else -> null
                }
            Box(
                Modifier
                    .offset(place.x.dp, place.y.dp)
                    .size(TARGET_WIDTH.dp, TARGET_HEIGHT.dp)
                    .semantics {
                        contentDescription = listOfNotNull(label, time).joinToString()
                        role = Role.Button
                        traversalIndex = key.slot.ordinal.toFloat()
                        onClick {
                            onIntent(key.intent)
                            true
                        }
                    },
            )
        }
    }
}

private val VoiceMachineIntent.label: Int
    get() =
        when (this) {
            VoiceMachineIntent.RECORD -> R.string.voice_key_record
            VoiceMachineIntent.STOP -> R.string.voice_key_stop
            VoiceMachineIntent.PLAY -> R.string.voice_key_play
            VoiceMachineIntent.PAUSE -> R.string.voice_key_pause
            VoiceMachineIntent.REDO -> R.string.voice_key_redo
            // Never a key.
            VoiceMachineIntent.RETRY_UPLOAD -> error("retrying is the screen's button")
        }
