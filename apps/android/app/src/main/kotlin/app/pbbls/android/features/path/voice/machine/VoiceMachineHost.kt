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
import androidx.compose.ui.platform.LocalLayoutDirection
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
import androidx.compose.ui.unit.LayoutDirection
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
 * the frame clock, fitting the width, TalkBack and haptics. The clock runs only while the tape moves, the screen is
 * in front and motion is not reduced; otherwise nothing here asks for a frame, and the time follows the engines' own
 * ticks.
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
    val reduceMotion = rememberReduceMotion()
    val isMoving by remember(state) { derivedStateOf { state.snapshot.phase.isMoving } }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    if (isMoving && !reduceMotion && lifecycle.isAtLeast(Lifecycle.State.RESUMED)) {
        LaunchedEffect(state) {
            val onFrame = state::onFrame
            while (true) withFrameNanos(onFrame)
        }
    }
    VoiceMachine(
        snapshot = { state.snapshot },
        onIntent = { intent -> state.send(intent).also { done -> if (done) onHaptic(TapHaptic.ADVANCE) } },
        modifier = modifier,
        elapsedMs = { state.elapsedMs },
        reduceMotion = reduceMotion,
    )
}

/**
 * The machine drawing any [snapshot], with no engine behind it: what the previews and the lab show. [onIntent] returns
 * whether it was done.
 */
@Composable
internal fun VoiceMachine(
    snapshot: () -> VoiceMachineSnapshot,
    onIntent: (VoiceMachineIntent) -> Boolean,
    modifier: Modifier = Modifier,
    elapsedMs: () -> Int = { snapshot().elapsedSeconds * 1_000 },
    reduceMotion: Boolean = rememberReduceMotion(),
) {
    // One lambda each for the machine's whole life, so what is remembered on them holds.
    val currentSnapshot by rememberUpdatedState(snapshot)
    val currentElapsedMs by rememberUpdatedState(elapsedMs)
    val readSnapshot = remember { { currentSnapshot() } }
    val readElapsedMs = remember { { currentElapsedMs() } }
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val scale = machineScale(maxWidth)
        val density = LocalDensity.current
        Box(Modifier.size(MAGNETO_WIDTH.dp * scale, MAGNETO_HEIGHT.dp * scale), contentAlignment = Alignment.Center) {
            // The machine is drawn at its own density, so it stays sharp when it shrinks and ignores the font scale.
            // It is an object, not a layout: it does not turn round in a right-to-left language.
            CompositionLocalProvider(
                LocalDensity provides Density(density.density * scale, fontScale = 1f),
                LocalLayoutDirection provides LayoutDirection.Ltr,
            ) {
                Box(Modifier.semantics { isTraversalGroup = true }) {
                    MagnetoSkin(
                        snapshot = readSnapshot,
                        elapsedMs = readElapsedMs,
                        reduceMotion = reduceMotion,
                        colors = MagnetoColors.of(PebblesTheme.spine.colors.isNight),
                        onIntent = { onIntent(it) },
                    )
                    SpokenKeys(readSnapshot, onIntent)
                }
            }
        }
    }
}

/** A key on offer, with the seconds into the voice and of it: a change of either is a change of what TalkBack says. */
private data class SpokenKey(
    val key: VoiceMachineKey,
    val place: MagnetoKeyPlace,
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
            listening = listeningSeconds.takeIf { key.intent == VoiceMachineIntent.PLAY },
        )
    }

/**
 * What TalkBack finds: one button per key that does something, over the drawn one. A button belongs to its slot, not
 * to its action, so the focus stays on it when record becomes stop.
 *
 * The time is said only at rest, with the play key. TalkBack reads a change of the focused key aloud by itself, so a
 * running time would be spoken every second, into the recording or over the voice.
 */
@Composable
private fun SpokenKeys(
    snapshot: () -> VoiceMachineSnapshot,
    onIntent: (VoiceMachineIntent) -> Boolean,
) {
    val spoken by remember(snapshot) { derivedStateOf { snapshot().spokenKeys() } }
    val locale = LocalConfiguration.current.locales[0]
    spoken.forEach { (key, place, listening) ->
        key(key.slot) {
            val label = stringResource(key.intent.label)
            val time =
                listening?.let { (into, total) ->
                    stringResource(
                        R.string.voice_time_of,
                        VoiceTimeFormat.spoken(into * 1_000, locale),
                        VoiceTimeFormat.spoken(total * 1_000, locale),
                    )
                }
            Box(
                Modifier
                    .offset(place.x.dp, place.y.dp)
                    .size(TARGET_WIDTH.dp, TARGET_HEIGHT.dp)
                    .semantics {
                        contentDescription = listOfNotNull(label, time).joinToString()
                        role = Role.Button
                        traversalIndex = key.slot.ordinal.toFloat()
                        onClick { onIntent(key.intent) }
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
