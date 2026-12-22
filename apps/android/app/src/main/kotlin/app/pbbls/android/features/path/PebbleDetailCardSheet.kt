package app.pbbls.android.features.path

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.choosing.CardChoicePhase
import app.pbbls.android.features.path.objects.choosing.CardChoiceState
import app.pbbls.android.features.path.objects.choosing.MomentCardPicker

/**
 * "Change card" (iOS `HeldCardPage`'s card sheet): the card picker in a stock Material 3 modal bottom sheet over the
 * opened page. [state] is the ViewModel's picker, null when there is none. Clearing it slides the sheet away before
 * the window leaves the composition, on the last state it drew. While a save runs nothing closes it: not a swipe, the
 * scrim, nor back (the sheet is its own window, so its stock back would not ask), so the page's reload always
 * follows the save. The same pattern as `QuickMomentSheet` and `VoiceFormSheets`.
 */
@Composable
fun CardChoiceSheet(
    state: CardChoiceState?,
    context: MomentObjectContext,
    onSelect: (String) -> Unit,
    onStep: (Int) -> Unit,
    onConfirm: () -> Unit,
    onClose: () -> Unit,
) {
    // The last picker drawn, kept through the slide away.
    var shown by remember { mutableStateOf(state) }
    // A window that finished leaving while a new picker arrived is rebuilt for it, not dropped.
    var generation by remember { mutableIntStateOf(0) }
    val latest by rememberUpdatedState(state)
    LaunchedEffect(state) { if (state != null) shown = state }
    shown?.let { drawn ->
        key(generation) {
            CardChoiceSheetWindow(
                state = drawn,
                context = context,
                isLeaving = state == null,
                onSelect = onSelect,
                onStep = onStep,
                onConfirm = onConfirm,
                onClose = onClose,
                onGone = {
                    shown = latest
                    if (latest != null) generation++
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CardChoiceSheetWindow(
    state: CardChoiceState,
    context: MomentObjectContext,
    isLeaving: Boolean,
    onSelect: (String) -> Unit,
    onStep: (Int) -> Unit,
    onConfirm: () -> Unit,
    onClose: () -> Unit,
    onGone: () -> Unit,
) {
    val leaves by rememberUpdatedState(isLeaving)
    val phase by rememberUpdatedState(state.phase)

    /** Whether a swipe, the scrim or back may close it. */
    fun mayLeave() = leaves || phase != CardChoicePhase.SAVING

    val sheetState =
        rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { target -> target != SheetValue.Hidden || mayLeave() },
        )
    if (isLeaving) {
        LaunchedEffect(Unit) {
            try {
                sheetState.hide()
            } finally {
                onGone()
            }
        }
    }
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false),
    ) {
        val backState = rememberNavigationEventState(currentInfo = NavigationEventInfo.None)
        NavigationBackHandler(state = backState) { if (mayLeave()) onClose() }
        MomentCardPicker(
            state = state,
            context = context,
            onSelect = onSelect,
            onStep = onStep,
            onConfirm = onConfirm,
        )
    }
}
