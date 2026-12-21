package app.pbbls.android

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.pbbls.android.features.path.objects.choosing.CardChoiceModel
import app.pbbls.android.features.path.objects.choosing.MomentCardPicker
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjects
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val FAKE_SAVE_MILLIS = 600L

/** A fixture and the model it opens on, as a moment the Complete flow or the opened page would hand the picker. */
private class PickerCase(
    val label: String,
    val snapshot: MomentObjectSnapshot,
    val drawn: String,
)

private val pickerCases: List<PickerCase> by lazy {
    listOf(
        PickerCase("Photo", ObjectFixtures.photo(ObjectFixtures.Photo.LANDSCAPE), MomentObjects.OLD_PRINT.slug),
        PickerCase("Words", ObjectFixtures.noPhotoWords(), MomentObjects.TELEGRAM.slug),
        PickerCase("Voice", ObjectFixtures.noPhotoVoice(), MomentObjects.CASSETTE.slug),
    )
}

/**
 * The card picker over a [CardChoiceModel] on the lab's fixtures, with a save that takes 600 ms and, when asked,
 * fails once (the error line and "Try again"). "Next" cycles the fixture, "Reset" opens the same one again. The
 * confirm runs in [scope], the activity's, as a host's ViewModel scope would.
 */
@Composable
internal fun ObjectLabPicker(scope: CoroutineScope) {
    var case by rememberSaveable { mutableIntStateOf(0) }
    var generation by rememberSaveable { mutableIntStateOf(0) }
    var failNext by remember { mutableStateOf(false) }
    val current = pickerCases[case % pickerCases.size]
    val model =
        remember(case, generation) {
            CardChoiceModel(current.snapshot.momentId, current.snapshot, current.drawn) {
                delay(FAKE_SAVE_MILLIS)
                if (failNext) {
                    failNext = false
                    error("lab: the save failed")
                }
            }
        }
    val state by model.state.collectAsState()
    val context = remember(current) { ObjectFixtures.context(current.snapshot) }
    Column {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = { case++ }) { Text("Next: ${pickerCases[(case + 1) % pickerCases.size].label}") }
            OutlinedButton(onClick = { generation++ }) { Text("Reset") }
            FilterChip(selected = failNext, onClick = { failNext = !failNext }, label = { Text("Fail once") })
        }
        MomentCardPicker(
            state = state,
            context = context,
            onSelect = model::select,
            onStep = model::step,
            onConfirm = { scope.launch { model.confirm() } },
            modifier = Modifier.weight(1f),
        )
    }
}
