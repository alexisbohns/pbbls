package app.pbbls.android.features.path.complete.ceremony

import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.pbbls.android.core.data.stones.LocalStonePictures
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.rememberReduceMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The mode the phone's settings ask for, read once. */
@Composable
fun rememberStoneCeremonyMode(): StoneCeremonyMode {
    val context = LocalContext.current
    val reduceMotion = rememberReduceMotion()
    return remember(context, reduceMotion) {
        val power = context.getSystemService(PowerManager::class.java)
        StoneCeremonyMode.resolve(reduceMotion, lowPower = power?.isPowerSaveMode == true)
    }
}

/** The ceremony as the success step shows it: its clock, its birth, and what the taps do. */
@Stable
class StoneCeremonyState internal constructor(
    private val scope: CoroutineScope,
    private val haptics: StoneCeremonyHapticPlaying,
    /** Outlives the screen: a ceremony that began is never played again. */
    private val reached: MutableIntState,
) {
    val birth = StoneBirthPlayer(scope)

    internal var driver: StoneCeremonyDriver? by mutableStateOf(null)
        private set

    /** The last frame's instant, in seconds. It stands still while nothing runs. */
    private var now by mutableDoubleStateOf(0.0)

    /** Before the ceremony begins every value is at its start: nothing shows. Read it where things are placed or drawn. */
    val frame: StoneCeremonyFrame by derivedStateOf { driver?.ceremony?.frame(now) ?: StoneCeremonyFrame() }

    val phase: StoneCeremonyPhase? get() = driver?.ceremony?.phase
    val isRunning: Boolean by derivedStateOf { driver?.ceremony?.isRunning == true }

    /** The page is in: its rows and its links take touches. */
    val acceptsInput: Boolean by derivedStateOf { driver?.ceremony?.acceptsRicherInput(now) == true }

    internal val hasBegun get() = reached.intValue > NOT_BEGUN

    /** Begins, from the next frame. What was left on the way is found again at rest, with the finished stone. */
    internal suspend fun begin(
        mode: StoneCeremonyMode,
        stone: SuccessStone,
        markedDay: Int,
        stageWidth: Float,
        heroWidth: Float,
    ) {
        if (driver != null) return
        val film = birth.film.takeIf { birth.isShowing }
        val timeline = StoneCeremonyTimeline.of(stone.valence, mode, film?.clock?.ends)
        val heroReach = List(timeline.heroWaveCount) { StoneCeremonyLayout.heroWaveReach(stageWidth, heroWidth, it) }

        fun build(phase: StoneCeremonyPhase) =
            StoneCeremonyDriver(StoneCeremony(timeline, markedDay, heroReach, phase), film?.feel, haptics)
        when (reached.intValue) {
            NOT_BEGUN ->
                withFrameNanos {
                    now = it / NANOS
                    driver = build(StoneCeremonyPhase.SetDown(now)).also(StoneCeremonyDriver::start)
                    reached.intValue = BEGUN
                }
            BEGUN -> driver = build(StoneCeremonyPhase.Paused)
            else -> driver = build(StoneCeremonyPhase.Settled)
        }
    }

    /** Runs the clock until the phase under way is over. */
    internal suspend fun run() {
        val driver = driver ?: return
        while (driver.ceremony.isRunning) {
            withFrameNanos {
                now = it / NANOS
                if (birth.isLost) driver.loseBirth(now)
                driver.tick(now)
                frame.birth?.let(birth::show) ?: birth.finish()
            }
        }
    }

    fun tapOutside() = act { driver?.tapOutside(it) }

    fun tapContinue() =
        act {
            driver?.tapContinue(it)
            if (phase is StoneCeremonyPhase.ToItsDay) reached.intValue = TO_ITS_DAY
        }

    /** Two taps on the stone, or a screen reader's button: the finished stone, at once. */
    fun skipBirth() =
        act {
            driver?.skipBirth(it)
            birth.lose()
        }

    /** A tap counts from the next frame: the clock may have stood still since the last. */
    private fun act(tap: (Double) -> Unit) {
        scope.launch {
            withFrameNanos {
                now = it / NANOS
                tap(now)
            }
        }
    }

    /** The app is left, or its theme changes: whoever comes back finds the finished stone. */
    internal fun loseBirth() {
        birth.lose()
        if (birth.isLost) driver?.loseBirth(now)
    }

    internal fun close() {
        driver?.close()
        birth.close()
    }

    internal companion object {
        const val NOT_BEGUN = 0
        const val BEGUN = 1
        const val TO_ITS_DAY = 2
        private const val NANOS = 1e9

        /** Everything in its place, for the previews. */
        fun settled(
            scope: CoroutineScope,
            haptics: StoneCeremonyHapticPlaying,
            stone: SuccessStone,
            markedDay: Int,
        ) = StoneCeremonyState(scope, haptics, mutableIntStateOf(TO_ITS_DAY)).apply {
            val timeline = StoneCeremonyTimeline.of(stone.valence, StoneCeremonyMode.FULL)
            driver = StoneCeremonyDriver(StoneCeremony(timeline, markedDay, emptyList(), StoneCeremonyPhase.Settled), null, haptics)
        }
    }
}

/**
 * The ceremony of [stone], which begins by itself once its hero can be seen. [onSettled] is told when it has come to rest,
 * by the clock or by a tap.
 */
@Composable
fun rememberStoneCeremony(
    stone: SuccessStone,
    markedDay: Int,
    haptics: StoneCeremonyHapticPlaying,
    onSettled: () -> Unit,
): StoneCeremonyState {
    val scope = rememberCoroutineScope()
    val reached = rememberSaveable { mutableIntStateOf(StoneCeremonyState.NOT_BEGUN) }
    val isPreview = LocalInspectionMode.current
    val state =
        remember(haptics) {
            if (isPreview) {
                StoneCeremonyState.settled(scope, haptics, stone, markedDay)
            } else {
                StoneCeremonyState(scope, haptics, reached)
            }
        }
    val mode = rememberStoneCeremonyMode()
    val pictures = LocalStonePictures.current
    val density = LocalDensity.current
    val night = PebblesTheme.spine.colors.isNight
    val window = LocalWindowInfo.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentStone by rememberUpdatedState(stone)
    val currentDay by rememberUpdatedState(markedDay)
    val settled by rememberUpdatedState(onSettled)

    LaunchedEffect(state, pictures, density, night, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (state.driver != null) return@repeatOnLifecycle
            if (!state.hasBegun) {
                val jobs = suspend { snapshotFlow { currentStone.jobs(density, night) }.filterNotNull().first() }
                StoneCeremonyGate.await(jobs, pictures, state.birth.takeIf { mode == StoneCeremonyMode.FULL })
            }
            val hero = StoneCeremonyLayout.heroSize(currentStone.size).width
            val stageWidth = window.containerSize.width.toFloat()
            state.begin(mode, currentStone, currentDay, stageWidth, with(density) { hero.toPx() })
        }
    }
    LaunchedEffect(state, state.driver, state.isRunning) { state.run() }
    LaunchedEffect(state, state.phase) { if (state.phase == StoneCeremonyPhase.Settled) settled() }
    // The engine may not draw there.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { state.loseBirth() }
    // A birth is drawn for one theme. Does nothing until one plays.
    LaunchedEffect(night) { state.loseBirth() }
    DisposableEffect(state) { onDispose { state.close() } }
    return state
}
