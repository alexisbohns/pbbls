package app.pbbls.android.core.ui.stones

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.pbbls.android.core.data.stones.GravityTilt
import app.pbbls.android.core.data.stones.LocalStonePictures
import app.pbbls.android.core.data.stones.StoneTilt
import app.pbbls.android.core.model.PebbleGlyph
import app.pbbls.android.core.model.Valence

/**
 * The stone of a pebble that is open, whose light follows the phone (N10): a [MomentStone], the same picture in the same
 * place, until the phone leans. Its light is then drawn over it, and stays where it leans once the phone is still.
 *
 * It listens to [tilt] only while the light can be seen and is wanted: its own picture is there, some of its box is on
 * screen, the app is in front with no sheet or dialog over it, motion is not reduced and battery saver is off. Whenever it stops listening it gives its
 * light back, once its last image is drawn, which stays. Only for one stone at a time on a page: each light holds its stone's bake.
 */
@Composable
fun OpenedStone(
    valence: Valence,
    pebbleId: String,
    families: List<String>?,
    glyph: PebbleGlyph?,
    width: Dp,
    modifier: Modifier = Modifier,
    tilt: StoneTilt = rememberGravityTilt(),
) {
    if (families == null) {
        MomentStone(valence, pebbleId, families = null, glyph, width, modifier)
        return
    }
    val inputs = remember(valence, pebbleId, families, glyph, width) { stoneInputs(valence, pebbleId, families, glyph, width) }
    val job = rememberStoneJob(inputs)
    val stones = LocalStonePictures.current
    val scope = rememberCoroutineScope()
    // One pebble's light never shows over another.
    val lit = remember(stones, job) { LitImage() }
    val light = remember(stones, job) { StoneLight(scope, open = { stones.openLight(job) }, show = { lit.image = it }) }

    // Another stone takes its place: nobody would see its last image.
    DisposableEffect(light) { onDispose { light.close() } }

    var isOnScreen by remember { mutableStateOf(false) }
    val isStill = rememberLiveReduceMotion()
    val isSaving = rememberBatterySaver()
    // A sheet or a dialog is a window of its own, over a page that stays resumed.
    val isInFront = LocalWindowInfo.current.isWindowFocused
    val mayLean = lit.isOverItsPicture && isOnScreen && isInFront && !isStill && !isSaving
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(light, tilt, lifecycle, mayLean) {
        if (!mayLean) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                tilt.leans().collect(light::lean)
            } finally {
                light.rest()
            }
        }
    }
    StonePictureImage(
        inputs = inputs,
        size = valence.sizeGroup,
        polarity = valence.polarity,
        width = width,
        // What a parent clips is not on screen either.
        modifier = modifier.onGloballyPositioned { isOnScreen = !it.boundsInWindow().isEmpty },
        lit = lit,
    )
}

@Composable
private fun rememberGravityTilt(): StoneTilt {
    val context = LocalContext.current
    val view = LocalView.current
    return remember(context, view) { GravityTilt(context) { view.display?.rotation ?: 0 } }
}

/**
 * [app.pbbls.android.core.designsystem.rememberReduceMotion], followed as it changes: a pebble may stay open while the
 * setting is turned on. An animation there reads it once, as it starts; this light would go on.
 */
@Composable
private fun rememberLiveReduceMotion(): Boolean {
    if (LocalInspectionMode.current) return true
    val resolver = LocalContext.current.contentResolver

    fun read() = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    var isReduced by remember(resolver) { mutableStateOf(read()) }
    DisposableEffect(resolver) {
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    isReduced = read()
                }
            }
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        // It may have changed since it was first read.
        isReduced = read()
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return isReduced
}

/** Whether the phone saves its battery, followed as it changes. */
@Composable
private fun rememberBatterySaver(): Boolean {
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    var isOn by remember(power) { mutableStateOf(power?.isPowerSaveMode == true) }
    DisposableEffect(context, power) {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    context: Context,
                    intent: Intent,
                ) {
                    isOn = power?.isPowerSaveMode == true
                }
            }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        // It may have changed since it was first read.
        isOn = power?.isPowerSaveMode == true
        onDispose { context.unregisterReceiver(receiver) }
    }
    return isOn
}
