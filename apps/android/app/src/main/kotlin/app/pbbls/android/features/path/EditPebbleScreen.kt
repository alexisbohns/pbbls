package app.pbbls.android.features.path

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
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
import app.pbbls.android.core.designsystem.readableWidth
import app.pbbls.android.core.model.EmotionWithPalette
import app.pbbls.android.core.model.PebbleDraft
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.model.ValenceSizeGroup
import app.pbbls.android.core.model.renderHeightDp
import app.pbbls.android.core.ui.render.stone.StoneGeometry
import app.pbbls.android.core.ui.stones.MomentStone
import app.pbbls.android.core.ui.stones.familiesOf
import app.pbbls.android.core.ui.stones.rememberFamilies
import app.pbbls.android.features.path.create.PebbleForm
import kotlin.math.floor

/**
 * Edit pebble (R5): the pebble half of a moment — emotion, domain, valence,
 * souls and collection — under its stone, saved with
 * `complete_pebble` and nothing else. The moment's own fields and its photo
 * are Edit moment's, so there is no photo picker and no upload to clean up.
 *
 * A pushed entry (#852). Keeps a `NavigationBackHandler`, always enabled
 * (D9): `dismiss()` already no-ops while saving, and a *disabled* handler
 * would let back fall through and pop the screen mid-save.
 */
@Composable
fun EditPebbleScreen(
    momentId: String,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: EditPebbleViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val palettes = LocalEmotionPaletteService.current

    LaunchedEffect(momentId) { viewModel.start(momentId) }

    ObserveUiEffects(viewModel.effects) { effect ->
        when (effect) {
            EditPebbleEffect.Saved -> onSaved()
            EditPebbleEffect.Dismissed -> onDismiss()
        }
    }

    val backState = rememberNavigationEventState(currentInfo = NavigationEventInfo.None)
    NavigationBackHandler(state = backState) { viewModel.dismiss() }

    val content = uiState as? EditPebbleUiState.Content
    val emotionId = content?.draft?.emotionId
    val families = rememberFamilies(content?.let { palettes.familiesOf(emotionId, it.secondEmotionId) })
    EditPebbleContent(
        uiState = uiState,
        families = families,
        selectedEmotion = emotionId?.let { palettes.byEmotionId[it] },
        onDraftChange = viewModel::onDraftChange,
        onCancel = viewModel::dismiss,
        onSave = viewModel::save,
        onRetry = viewModel::retry,
        onAchievementCheck = viewModel::onAchievementCheck,
        modifier = modifier,
        hapticsOn = { viewModel.hapticsOn },
    )
}

/**
 * Edit pebble without its ViewModel: the bar, the stone and the three states.
 * [EditPebbleScreen] wires it; screenshots drive it. [families] are
 * those of the pebble the draft would make, null while the emotions are not loaded, and [selectedEmotion] is the draft's;
 * the caller resolves both.
 * [hapticsOn] is Pebbles' haptics switch (#1242 D23), for the valence picker.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EditPebbleContent(
    uiState: EditPebbleUiState,
    families: List<String>?,
    selectedEmotion: EmotionWithPalette?,
    onDraftChange: (PebbleDraft) -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    onRetry: () -> Unit,
    hapticsOn: () -> Boolean,
    modifier: Modifier = Modifier,
    onAchievementCheck: () -> Unit = {},
) {
    val referenceData = LocalReferenceDataService.current
    val colors = MaterialTheme.colorScheme
    val content = uiState as? EditPebbleUiState.Content

    Column(
        modifier
            .fillMaxSize()
            .background(colors.surface)
            .safeDrawingPadding()
            .readableWidth(),
    ) {
        EditTopBar(
            title = stringResource(R.string.edit_pebble_title),
            isSaving = content?.isSaving == true,
            saveEnabled = content?.canSave == true,
            onCancel = onCancel,
            onSave = onSave,
        )
        // Exhaustive with no `else`: a new EditPebbleUiState case must render.
        when (val state = uiState) {
            EditPebbleUiState.Loading ->
                Box(Modifier.fillMaxSize(), Alignment.Center) {
                    LoadingIndicator()
                }
            EditPebbleUiState.Error ->
                EditLoadError(onRetry = onRetry)
            is EditPebbleUiState.Content ->
                PebbleForm(
                    draft = state.draft,
                    onDraftChange = onDraftChange,
                    domains = referenceData.domains,
                    souls = referenceData.souls,
                    collections = referenceData.collections,
                    selectedEmotion = selectedEmotion,
                    saveError = state.saveErrorRes?.let { stringResource(it) },
                    header = {
                        val valence = state.draft.valence ?: Valence.NEUTRAL_MEDIUM
                        Box(Modifier.fillMaxWidth(), Alignment.Center) {
                            MomentStone(
                                valence = valence,
                                pebbleId = state.pebbleId,
                                families = families,
                                glyph = state.glyph,
                                width = previewStoneWidth(valence.sizeGroup),
                            )
                        }
                    },
                    showMomentFields = false,
                    showPebbleFields = true,
                    modifier = Modifier.weight(1f),
                    onAchievementCheck = onAchievementCheck,
                    hapticsOn = hapticsOn,
                )
        }
    }
}

/** The width of the stone above the form: its size's own height, to the whole dp under it on the longest side. */
private fun previewStoneWidth(size: ValenceSizeGroup): Dp {
    val box = StoneGeometry.outlineBox(size)
    val longest = floor(size.renderHeightDp * box.longest / box.height)
    return StoneGeometry.widthFor(size, longest.dp)
}
