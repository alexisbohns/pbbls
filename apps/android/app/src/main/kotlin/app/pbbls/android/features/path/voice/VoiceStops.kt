package app.pbbls.android.features.path.voice

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/**
 * Runs [onStopped] when the app goes (`ON_STOP`), not when the activity is only being recreated: a rotation keeps a
 * take going and a voice playing. Placed outside any sheet, whose window has a lifecycle of its own.
 */
@Composable
fun OnAppStopped(onStopped: () -> Unit) {
    val activity = LocalActivity.current
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (activity?.isChangingConfigurations != true) onStopped()
    }
}

/** Runs [onLeft] when this leaves the composition for good: not when the activity is recreated around it. */
@Composable
fun OnLeft(onLeft: () -> Unit) {
    val activity = LocalActivity.current
    val current = rememberUpdatedState(onLeft)
    DisposableEffect(Unit) {
        onDispose { if (activity?.isChangingConfigurations != true) current.value() }
    }
}
