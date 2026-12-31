package app.pbbls.android.features.path.sharing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import app.pbbls.android.R
import app.pbbls.android.core.common.ObserveUiEffects
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.core.designsystem.ListGroup
import app.pbbls.android.core.designsystem.ListGroupItemScope
import app.pbbls.android.core.designsystem.PbblsGlyph
import app.pbbls.android.core.designsystem.PbblsGlyphImage
import app.pbbls.android.core.designsystem.PbblsGlyphSize
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.PebblesTopBar
import app.pbbls.android.core.designsystem.PebblesTopBarTextButton
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.ui.AnnouncedFailures
import app.pbbls.android.core.ui.PeerGlyphMark
import app.pbbls.android.core.ui.failure

/** Two names and a large font must leave the part its own title. */
private val SUMMARY_WIDTH = 140.dp

/** What the sheet reports; every default is a no-op, for previews. */
class SharingActions(
    val onPage: (SharingPage) -> Unit = {},
    val onChoose: (MomentAudience) -> Unit = {},
    val onToggle: (String) -> Unit = {},
    val onPhoto: (Boolean) -> Unit = {},
    val onRetryPeople: () -> Unit = {},
    val onBack: () -> Unit = {},
    val onSave: () -> Unit = {},
)

/**
 * Who sees each part of a moment (#1852, iOS `SharingSheet`), over the screen that holds [viewModel]. From the
 * opened page it starts on the parts; from the end of the Complete flow, straight on the choices. Clearing the state
 * slides the sheet away on the last one it drew, as `CardChoiceSheet` does, and nothing closes it while a save runs.
 */
@Composable
internal fun SharingSheet(
    viewModel: SharingViewModel,
    haptics: (TapHaptic) -> Unit,
    onSaved: () -> Unit,
    onUnchecked: () -> Unit,
    onUnavailable: () -> Unit = {},
) {
    val state by viewModel.sheet.collectAsStateWithLifecycle()
    ObserveUiEffects(viewModel.effects) { effect ->
        when (effect) {
            is SharingEffect.Saved -> {
                haptics(TapHaptic.SELECTION)
                onSaved()
            }
            is SharingEffect.Unchecked -> onUnchecked()
            SharingEffect.Unavailable -> onUnavailable()
        }
    }
    val tap by rememberUpdatedState(haptics)
    val actions =
        remember(viewModel) {
            SharingActions(
                onPage = viewModel::show,
                onChoose = {
                    tap(TapHaptic.SELECTION)
                    viewModel.choose(it)
                },
                onToggle = {
                    tap(TapHaptic.SELECTION)
                    viewModel.toggle(it)
                },
                onPhoto = {
                    tap(TapHaptic.SELECTION)
                    viewModel.answerPhoto(it)
                },
                onRetryPeople = viewModel::retryPeople,
                onBack = viewModel::back,
                onSave = viewModel::save,
            )
        }

    var shown by remember { mutableStateOf(state) }
    var generation by remember { mutableIntStateOf(0) }
    val latest by rememberUpdatedState(state)
    LaunchedEffect(state) { if (state != null) shown = state }
    shown?.let { drawn ->
        key(generation) {
            SharingSheetWindow(
                state = drawn,
                isLeaving = state == null,
                actions = actions,
                onClose = viewModel::close,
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
private fun SharingSheetWindow(
    state: SharingState,
    isLeaving: Boolean,
    actions: SharingActions,
    onClose: () -> Unit,
    onGone: () -> Unit,
) {
    val mayLeave by rememberUpdatedState(isLeaving || !state.isSaving)
    val sheetState =
        rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { target -> target != SheetValue.Hidden || mayLeave },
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
        // Back walks the pages before it leaves.
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false),
    ) {
        val backState = rememberNavigationEventState(currentInfo = NavigationEventInfo.None)
        NavigationBackHandler(state = backState) { if (mayLeave) actions.onBack() }
        SharingSheetContent(state = state, actions = actions, modifier = Modifier.fillMaxHeight())
    }
}

/** The sheet's inside without the sheet, so the previews render it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SharingSheetContent(
    state: SharingState,
    actions: SharingActions,
    modifier: Modifier = Modifier,
) {
    val onPeople = state.page == SharingPage.PEOPLE
    Column(modifier.fillMaxWidth()) {
        AnnouncedFailures(failure(state.errorRes, state.failures))
        PebblesTopBar(
            title = stringResource(if (onPeople) R.string.sharing_some_people else R.string.richer_who_can_see),
            leading = {
                if (state.previousPage == null) {
                    PebblesTopBarTextButton(stringResource(R.string.action_cancel), actions.onBack, enabled = !state.isSaving)
                } else {
                    IconButton(onClick = actions.onBack, enabled = !state.isSaving) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.profile_back_a11y))
                    }
                }
            },
            trailing = {
                when {
                    onPeople -> Unit
                    state.isSaving -> LoadingIndicator(Modifier.size(40.dp))
                    else -> TextButton(onClick = actions.onSave, enabled = state.canSave) { Text(stringResource(R.string.action_save)) }
                }
            },
        )
        // Each page scrolls on its own.
        key(state.page) {
            Column(
                modifier =
                    Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = PebblesTheme.spacing.lg)
                        .padding(top = PebblesTheme.spacing.sm, bottom = PebblesTheme.spacing.xxl),
                verticalArrangement = Arrangement.spacedBy(PebblesTheme.spacing.lg),
            ) {
                when (state.page) {
                    SharingPage.PARTS -> PartsPage(state, actions)
                    SharingPage.CHOICES -> ChoicesPage(state, actions)
                    SharingPage.PEOPLE ->
                        PeopleList(state.people, state.connections, state.selectedIds, actions.onToggle, actions.onRetryPeople)
                }
            }
        }
    }
}

/**
 * The four parts of a moment and who sees each. The last two never leave the owner in this version: they are there
 * to answer "what will Léa not see?".
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PartsPage(
    state: SharingState,
    actions: SharingActions,
) {
    val summary =
        if (state.needsPeople) stringResource(state.level.labelRes) else sharingSummary(state.choice, state.connections)
    ListGroup(
        items =
            listOf {
                SegmentedListItem(
                    onClick = { actions.onPage(SharingPage.CHOICES) },
                    shapes = shapes,
                    colors = colors,
                    enabled = !state.isSaving,
                    supportingContent = { Text(stringResource(R.string.sharing_part_moment_detail)) },
                    trailingContent = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(PebblesTheme.spacing.sm),
                        ) {
                            Text(
                                text = summary,
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.End,
                                modifier = Modifier.widthIn(max = SUMMARY_WIDTH),
                            )
                            SharingChevron()
                        }
                    },
                ) {
                    Text(stringResource(R.string.sharing_part_moment))
                }
            },
    )
    if (state.asksPhoto) {
        PhotoAnswerGroup(state.photo, enabled = !state.isSaving, onAnswer = actions.onPhoto)
    }
    ListGroup(
        items =
            buildList {
                if (state.hasPhoto && !state.asksPhoto) add { OnlyYouItem(stringResource(R.string.create_photo_header)) }
                add { OnlyYouItem(stringResource(R.string.sharing_part_emotions)) }
                add { OnlyYouItem(stringResource(R.string.sharing_part_voice_and_cards)) }
            },
    )
    Notices(state)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ListGroupItemScope.OnlyYouItem(title: String) {
    SegmentedListItem(
        shapes = shapes,
        colors = colors,
        modifier = Modifier.semantics(mergeDescendants = true) {},
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PebblesTheme.spacing.sm),
            ) {
                Text(stringResource(R.string.sharing_only_you), style = MaterialTheme.typography.bodyMedium)
                PbblsGlyphImage(glyph = PbblsGlyph.LOCK, size = PbblsGlyphSize.INLINE, contentDescription = null)
            }
        },
    ) {
        Text(title)
    }
}

/** The four choices, the photo question when it applies, and what stays private. */
@Composable
private fun ChoicesPage(
    state: SharingState,
    actions: SharingActions,
) {
    val names =
        if (state.level == MomentAudience.PEOPLE && !state.needsPeople && state.people == PeoplePhase.LOADED) {
            sharingSummary(state.choice, state.connections)
        } else {
            null
        }
    ListGroup(
        items =
            MomentAudience.entries.map { level ->
                {
                    SharingChoiceItem(
                        title = stringResource(level.labelRes),
                        glyph = level.glyph,
                        isSelected = state.level == level,
                        enabled = !state.isSaving,
                        onClick = { actions.onChoose(level) },
                        detail =
                            when (level) {
                                MomentAudience.PEOPLE -> names
                                MomentAudience.PUBLIC -> stringResource(R.string.sharing_anyone_with_link)
                                else -> null
                            },
                        opens = level == MomentAudience.PEOPLE,
                    )
                }
            },
    )
    if (state.asksPhoto) {
        PhotoAnswerGroup(state.photo, enabled = !state.isSaving, onAnswer = actions.onPhoto)
    }
    Notices(state)
}

/** What is missing, what nobody would see, what always stays private, and a failed save. */
@Composable
private fun Notices(state: SharingState) {
    Column(verticalArrangement = Arrangement.spacedBy(PebblesTheme.spacing.sm)) {
        state.errorRes?.let { SharingNote(stringResource(it), isError = true) }
        if (state.needsPeople) SharingNote(stringResource(R.string.sharing_pick_someone))
        if (state.showsNothing) {
            SharingNote(stringResource(if (state.hasPhoto) R.string.sharing_shows_nothing_photo else R.string.sharing_shows_nothing))
        }
        SharingNote(stringResource(R.string.sharing_always_private))
    }
}

/** The caller's connections, any number of them picked. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PeopleList(
    phase: PeoplePhase,
    connections: List<Connection>,
    pickedIds: Set<String>,
    onToggle: (String) -> Unit,
    onRetry: () -> Unit,
) {
    val someone = stringResource(R.string.connections_unnamed_peer)
    when {
        phase == PeoplePhase.LOADING -> Box(Modifier.fillMaxWidth(), Alignment.Center) { LoadingIndicator() }
        phase == PeoplePhase.FAILED ->
            CenteredNote(stringResource(R.string.connections_load_error)) {
                TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
            }
        connections.isEmpty() -> CenteredNote(stringResource(R.string.connections_empty))
        else ->
            ListGroup(
                items =
                    connections.map { connection ->
                        {
                            val isPicked = connection.connectionId in pickedIds
                            SegmentedListItem(
                                onClick = { onToggle(connection.connectionId) },
                                shapes = shapes,
                                colors = colors,
                                modifier =
                                    Modifier.semantics {
                                        role = Role.Checkbox
                                        toggleableState = ToggleableState(isPicked)
                                    },
                                leadingContent = { PeerGlyphMark(glyph = connection.peer.glyph, side = 32.dp) },
                                trailingContent = { Checkbox(checked = isPicked, onCheckedChange = null) },
                            ) {
                                Text(connection.peer.displayName ?: someone)
                            }
                        }
                    },
            )
    }
}

@Composable
private fun CenteredNote(
    text: String,
    action: @Composable () -> Unit = {},
) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        action()
    }
}
