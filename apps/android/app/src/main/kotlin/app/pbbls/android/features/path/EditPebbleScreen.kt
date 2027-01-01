package app.pbbls.android.features.path

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import app.pbbls.android.R
import app.pbbls.android.core.common.ObserveUiEffects
import app.pbbls.android.core.data.LocalEmotionPaletteService
import app.pbbls.android.core.data.LocalReferenceDataService
import app.pbbls.android.core.data.loadMissingLists
import app.pbbls.android.core.data.rememberTapHaptics
import app.pbbls.android.core.designsystem.Spacing
import app.pbbls.android.core.designsystem.readableWidth
import app.pbbls.android.core.model.SentenceQuestion
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.model.ValenceSizeGroup
import app.pbbls.android.core.model.renderHeightDp
import app.pbbls.android.core.ui.AnnouncedFailures
import app.pbbls.android.core.ui.failure
import app.pbbls.android.core.ui.render.stone.StoneGeometry
import app.pbbls.android.core.ui.stones.MomentStone
import app.pbbls.android.core.ui.stones.familiesOf
import app.pbbls.android.core.ui.stones.rememberFamilies
import app.pbbls.android.features.path.create.CollectionRow
import app.pbbls.android.features.path.create.FormSectionHeader
import app.pbbls.android.features.path.kept.FailedLine
import app.pbbls.android.features.path.people.PeopleFaces
import app.pbbls.android.features.path.sentence.Sentence
import app.pbbls.android.features.path.sentence.SentenceEnd
import app.pbbls.android.features.path.sentence.SentenceModel
import app.pbbls.android.features.path.sentence.WrittenSentence
import app.pbbls.android.features.path.sentence.isLeaving
import kotlin.math.floor

private const val OPEN_MS = 280

/** What Edit pebble's buttons do; the answers themselves are the sentence's. */
class EditPebbleActions(
    val onCancel: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onRetryLoad: () -> Unit = {},
    val onOpen: (SentenceQuestion) -> Unit = {},
    val onPickCollection: (String?) -> Unit = {},
    /** Out of the sentence, by its back or its ✕. */
    val onBack: () -> Unit = {},
    val onClose: () -> Unit = {},
    val onKeepEditing: () -> Unit = {},
    val onDiscard: () -> Unit = {},
)

/**
 * Edit pebble (R5, F24): the pebble half of a moment under its stone, saved with `complete_pebble` and nothing else. Its
 * sentence is written out, and each answer opens it at its question, over the page. The moment's own fields and its photo are
 * Edit moment's, so there is no photo picker and no upload to clean up.
 *
 * A pushed entry (#852). Its back handler is always enabled (D9): a *disabled* one
 * would let back fall through and pop the screen mid-save.
 */
@Composable
fun EditPebbleScreen(
    momentId: String,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: EditPebbleViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val palettes = LocalEmotionPaletteService.current
    val refs = LocalReferenceDataService.current
    // Each buzz asks Pebbles' haptics switch (#1242 D23).
    val haptic = rememberTapHaptics { viewModel.hapticsOn }

    LaunchedEffect(momentId) { viewModel.start(momentId) }
    LaunchedEffect(Unit) { loadMissingLists(palettes, refs) }

    ObserveUiEffects(viewModel.effects) { effect ->
        when (effect) {
            is EditPebbleEffect.Haptic -> haptic(effect.flavor)
            EditPebbleEffect.Saved, EditPebbleEffect.Dismissed -> onLeave()
        }
    }

    val backState = rememberNavigationEventState(currentInfo = NavigationEventInfo.None)
    NavigationBackHandler(state = backState) { viewModel.back() }

    val emotionIds = (uiState as? EditPebbleUiState.Content)?.sentence?.draft?.emotionIds
    val actions =
        remember(viewModel) {
            EditPebbleActions(
                onCancel = viewModel::cancel,
                onSave = viewModel::save,
                onRetryLoad = { viewModel.retry() },
                onOpen = viewModel::openAt,
                onPickCollection = viewModel::pickCollection,
                onBack = viewModel::back,
                onClose = viewModel::close,
                onKeepEditing = viewModel::keepEditing,
                onDiscard = viewModel::discard,
            )
        }
    EditPebbleContent(
        uiState = uiState,
        model = viewModel.machine(),
        families = rememberFamilies(emotionIds?.let { palettes.familiesOf(it.getOrNull(0), it.getOrNull(1)) }),
        actions = actions,
        modifier = modifier,
    )
}

/**
 * Edit pebble without its ViewModel: the page, the sentence over it, and the question asked on leaving. Screenshots drive it.
 * [families] are those of the pebble the answers would make, null while the emotions are not loaded.
 */
@Composable
fun EditPebbleContent(
    uiState: EditPebbleUiState,
    model: SentenceModel,
    families: List<String>?,
    actions: EditPebbleActions,
    modifier: Modifier = Modifier,
) {
    val content = uiState as? EditPebbleUiState.Content
    // Kept while the sentence is over the page, which comes back where it was, and to the line pressed.
    val scroll = rememberScrollState()
    var returnedFrom by remember { mutableStateOf<SentenceQuestion?>(null) }
    if (content?.isSentenceOpen == true) SideEffect { returnedFrom = content.openedAt }

    Box(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .safeDrawingPadding(),
    ) {
        AnimatedContent(
            targetState = content?.isSentenceOpen == true,
            // Still with reduced motion: nothing moves in a cross-fade.
            transitionSpec = { fadeIn(tween(OPEN_MS)) togetherWith fadeOut(tween(OPEN_MS)) },
            label = "editPebble",
            modifier = Modifier.fillMaxSize(),
        ) { isSentence ->
            Box(Modifier.fillMaxSize().outOfReachWhile(isLeaving)) {
                if (isSentence && content != null) {
                    EditSentence(content, model, actions)
                } else {
                    EditPage(uiState, families, scroll, returnedFrom, actions)
                }
            }
        }
        AnnouncedFailures(failure(content?.saveErrorRes, content?.saveFailures ?: 0))
    }
    if (content?.asksToLeave == true) DiscardDialog(content.isUnsure, actions.onKeepEditing, actions.onDiscard)
}

@Composable
private fun EditSentence(
    content: EditPebbleUiState.Content,
    model: SentenceModel,
    actions: EditPebbleActions,
) {
    val souls = LocalReferenceDataService.current.souls
    Sentence(
        state = content.sentence,
        model = model,
        withPeople = content.peopleIds.isNotEmpty(),
        title = stringResource(R.string.edit_pebble_title),
        name = content.momentName,
        faces = { PeopleFaces(content.peopleIds.mapNotNull { id -> souls.firstOrNull { it.id == id } }) },
        openedAt = content.openedAt,
        onBack = actions.onBack,
        onClose = actions.onClose,
        end =
            SentenceEnd(
                label = stringResource(R.string.action_save),
                isBusy = content.isSaving,
                error = content.saveErrorRes?.let { stringResource(it) },
                onPress = actions.onSave,
                takesPress = !content.isGone,
            ),
        modifier = Modifier.readableWidth(),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EditPage(
    uiState: EditPebbleUiState,
    families: List<String>?,
    scroll: ScrollState,
    returnedFrom: SentenceQuestion?,
    actions: EditPebbleActions,
) {
    val content = uiState as? EditPebbleUiState.Content
    Column(Modifier.fillMaxSize().readableWidth()) {
        EditTopBar(
            title = stringResource(R.string.edit_pebble_title),
            isSaving = content?.isSaving == true,
            saveEnabled = content?.canSave == true,
            onCancel = actions.onCancel,
            onSave = actions.onSave,
        )
        // Exhaustive with no `else`: a new EditPebbleUiState case must render.
        when (uiState) {
            EditPebbleUiState.Loading ->
                Box(Modifier.fillMaxSize(), Alignment.Center) {
                    LoadingIndicator()
                }
            EditPebbleUiState.Error ->
                EditLoadError(onRetry = actions.onRetryLoad)
            is EditPebbleUiState.Content -> {
                // By the button that failed, where the page's scroll cannot hide it.
                uiState.saveErrorRes?.let { error ->
                    Box(Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm)) {
                        FailedLine(
                            text = stringResource(error),
                            // Without its lost collection the edit may have nothing left to send.
                            button = stringResource(R.string.action_retry).takeIf { uiState.canSave || uiState.isSaving },
                            isBusy = uiState.isSaving,
                            onPress = actions.onSave,
                        )
                    }
                }
                PebbleFields(uiState, families, returnedFrom, actions, Modifier.weight(1f).verticalScroll(scroll))
            }
        }
    }
}

@Composable
private fun PebbleFields(
    content: EditPebbleUiState.Content,
    families: List<String>?,
    returnedFrom: SentenceQuestion?,
    actions: EditPebbleActions,
    modifier: Modifier = Modifier,
) {
    val collections = LocalReferenceDataService.current.collections
    val names = (collections + content.storedCollections).associate { it.id to it.name }
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = Spacing.lg).padding(bottom = Spacing.xxl),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        Box(Modifier.fillMaxWidth(), Alignment.Center) {
            val valence = content.sentence.draft.valence ?: Valence.NEUTRAL_MEDIUM
            MomentStone(
                valence = valence,
                pebbleId = content.pebbleId,
                families = families,
                glyph = content.glyph,
                width = previewStoneWidth(valence.sizeGroup),
            )
        }
        FormSectionHeader(stringResource(R.string.create_mood_header), Modifier.semantics { heading() })
        WrittenSentence(content.sentence.draft, enabled = !content.isSaving, onOpen = actions.onOpen, returnedFrom = returnedFrom)
        FormSectionHeader(stringResource(R.string.create_optional_header), Modifier.semantics { heading() })
        CollectionRow(
            names = content.collectionIds.mapNotNull(names::get),
            collections = collections,
            enabled = !content.isSaving,
            onSelect = actions.onPickCollection,
        )
    }
}

/** A change would be lost: said before leaving, by the bar or by back. What an unanswered save sent may be saved all the same. */
@Composable
internal fun DiscardDialog(
    isUnsure: Boolean,
    onKeepEditing: () -> Unit,
    onDiscard: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        // A tap outside keeps the changes.
        onDismissRequest = onKeepEditing,
        containerColor = colors.surfaceContainerHigh,
        title = {
            Text(
                stringResource(R.string.edit_pebble_discard_title),
                style = MaterialTheme.typography.titleLarge,
                color = colors.onSurface,
            )
        },
        text =
            if (isUnsure) {
                null
            } else {
                {
                    Text(
                        stringResource(R.string.edit_pebble_discard_text),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant,
                    )
                }
            },
        confirmButton = {
            TextButton(onClick = onDiscard) {
                Text(stringResource(R.string.edit_pebble_discard), style = MaterialTheme.typography.bodyLarge, color = colors.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onKeepEditing) {
                Text(
                    stringResource(R.string.edit_pebble_keep_editing),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurfaceVariant,
                )
            }
        },
    )
}

/** The width of the stone above the form: its size's own height, to the whole dp under it on the longest side. */
private fun previewStoneWidth(size: ValenceSizeGroup): Dp {
    val box = StoneGeometry.outlineBox(size)
    val longest = floor(size.renderHeightDp * box.longest / box.height)
    return StoneGeometry.widthFor(size, longest.dp)
}
