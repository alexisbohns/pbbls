package app.pbbls.android.features.path.sharing

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PebblesTheme

/** Everyone who can be picked, behind Other and the stack (F7). A tap picks at once: there is nothing to confirm. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PeopleFacesSheet(
    choice: SharingChoiceState,
    onPerson: (String) -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = PebblesTheme.spacing.lg)
                .padding(bottom = PebblesTheme.spacing.xxl),
        ) {
            Text(
                text = stringResource(R.string.sharing_some_people),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(bottom = PebblesTheme.spacing.md).semantics { heading() },
            )
            PeopleList(
                phase = choice.people,
                connections = choice.connections.orEmpty(),
                pickedIds = choice.pick.people.toSet(),
                onToggle = onPerson,
                onRetry = onRetry,
            )
        }
    }
}
