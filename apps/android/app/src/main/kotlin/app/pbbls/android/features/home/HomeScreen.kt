package app.pbbls.android.features.home

import android.content.ActivityNotFoundException
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pbbls.android.core.common.ObserveUiEffects
import app.pbbls.android.core.data.HomeShortcut
import app.pbbls.android.core.ui.HomeMonthSlot
import app.pbbls.android.features.home.camera.CameraUnavailableDialog
import app.pbbls.android.features.home.checklist.ChecklistTask
import app.pbbls.android.features.home.checklist.ChecklistTaskSheet
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit

private const val TAG = "home"

/**
 * The Home tab (#1383 D1): the first of five, where a signed-in launch lands. Reads again on every
 * resume ([HomeViewModel.onResumed]); [reselected] fires when the user taps Home while on it, which
 * scrolls the page back to the greeting (iOS `scrollToTop`).
 *
 * [monthSlot] is the Path's month grid (D8), filled by the entry provider; a tap on one of its weeks
 * leaves the Path that focus and calls [onOpenPath] (D10). [onOpenWrap] opens a month's wrap sheet (D12),
 * [onOpenGuide] an About Pebbles reading by its slug (D13).
 *
 * A quick action is stored as the last used one, then opens its flow (#1383 D7): the camera moment
 * (the system camera through `TakePicture`) is Home's own, held by [moments]; [onPebble] opens Capture
 * chained into Complete, and [onQuickMoment] opens the moment page (record-flow D13), with the
 * onboarding's prompt reason the first time. Once a camera moment is saved, [onKept] opens its page.
 *
 * Your first five (D11): a task opens its sheet, whose call to action goes where the task is done
 * once the sheet is gone: the moment page, Complete or Capture ([onQuickMoment], [onOpenComplete], [onPebble]),
 * or a tab left an intent ([onOpenCollections], [onOpenPeople], [onOpenGlyphs]).
 */
@Composable
fun HomeScreen(
    reselected: Flow<Unit>,
    monthSlot: HomeMonthSlot,
    onOpenPath: () -> Unit,
    onPebble: () -> Unit,
    onQuickMoment: (promptReason: String?) -> Unit,
    onOpenComplete: (momentId: String) -> Unit,
    onKept: (momentId: String) -> Unit,
    onOpenCollections: () -> Unit,
    onOpenPeople: () -> Unit,
    onOpenGlyphs: () -> Unit,
    onOpenWrap: (YearMonth) -> Unit,
    onOpenGuide: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel(),
    moments: HomeMomentsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val camera by moments.camera.state.collectAsStateWithLifecycle()
    val cameraFailures by moments.camera.failures.collectAsStateWithLifecycle()
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture(), moments.camera::onResult)
    ObserveUiEffects(moments.effects) { effect ->
        when (effect) {
            is HomeMomentEffect.OpenMomentPage -> onQuickMoment(effect.promptReason)
            is HomeMomentEffect.LaunchCamera ->
                try {
                    takePicture.launch(effect.uri)
                } catch (e: ActivityNotFoundException) {
                    Log.e(TAG, "no activity for the camera after all", e)
                    moments.camera.onLaunchFailed()
                }
            is HomeMomentEffect.CameraKept -> {
                viewModel.onMomentSaved()
                onKept(effect.momentId)
            }
        }
    }
    var taskSheet by rememberSaveable { mutableStateOf<ChecklistTask?>(null) }
    ObserveUiEffects(viewModel.effects) { effect ->
        when (effect) {
            HomeEffect.OpenQuickMoment -> onQuickMoment(null)
            is HomeEffect.OpenComplete -> onOpenComplete(effect.momentId)
            HomeEffect.OpenCapture -> onPebble()
            HomeEffect.OpenCollections -> onOpenCollections()
            HomeEffect.OpenPeople -> onOpenPeople()
            HomeEffect.OpenGlyphs -> onOpenGlyphs()
        }
    }
    LifecycleResumeEffect(viewModel, moments) {
        viewModel.onResumed()
        moments.onResumed()
        onPauseOrDispose {}
    }
    val listState = rememberLazyListState()
    LaunchedEffect(reselected, listState) {
        reselected.collect { listState.animateScrollToItem(0) }
    }
    val now by rememberMinuteClock()
    HomeContent(
        state = state,
        now = now,
        monthSlot = monthSlot,
        onWeek = { weekStart ->
            viewModel.onWeek(weekStart)
            onOpenPath()
        },
        modifier = modifier,
        listState = listState,
        onShortcut = { shortcut ->
            viewModel.onShortcutUsed(shortcut)
            when (shortcut) {
                HomeShortcut.CAMERA -> moments.onCamera()
                HomeShortcut.QUICK -> onQuickMoment(null)
                HomeShortcut.PEBBLE -> onPebble()
            }
        },
        hapticsOn = { viewModel.hapticsOn },
        camera = camera,
        cameraFailures = cameraFailures,
        onDismissCameraError = moments.camera::dismissError,
        onRetryCamera = moments.camera::retry,
        onDiscardCamera = moments.camera::discard,
        onTask = { taskSheet = it },
        onClaim = viewModel::claim,
        onOpenWrap = onOpenWrap,
        onRetryWraps = viewModel::retryWraps,
        onOpenGuide = onOpenGuide,
    )
    taskSheet?.let { task ->
        ChecklistTaskSheet(task = task, onGo = { viewModel.onTaskGo(task) }, onDismiss = { taskSheet = null })
    }
    if (camera.isUnavailable) CameraUnavailableDialog(onDismiss = moments.camera::dismissUnavailable)
}

/**
 * The device's local time, read again at each minute's turn, so the greeting's band flips on the hour
 * while Home is on screen (iOS reads its clock every 60 s).
 */
@Composable
private fun rememberMinuteClock(): State<LocalDateTime> =
    produceState(LocalDateTime.now()) {
        while (true) {
            val now = LocalDateTime.now()
            value = now
            delay(ChronoUnit.MILLIS.between(now, now.truncatedTo(ChronoUnit.MINUTES).plusMinutes(1)).coerceAtLeast(1))
        }
    }
