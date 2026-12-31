package app.pbbls.android.features.path.complete

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import app.pbbls.android.R
import app.pbbls.android.core.common.ObserveUiEffects
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.data.EmotionPaletteService
import app.pbbls.android.core.data.LocalEmotionPaletteService
import app.pbbls.android.core.data.LocalReferenceDataService
import app.pbbls.android.core.data.rememberTapHaptics
import app.pbbls.android.core.data.stones.LocalStonePictures
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.readableWidth
import app.pbbls.android.core.designsystem.rememberReduceMotion
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.PebbleCollection
import app.pbbls.android.core.model.SentenceDraft
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.ui.AnnouncedFailures
import app.pbbls.android.core.ui.Failure
import app.pbbls.android.core.ui.stones.familiesOf
import app.pbbls.android.core.ui.stones.rememberFamilies
import app.pbbls.android.core.ui.stones.stoneInputs
import app.pbbls.android.features.path.PAGE_WARM_WAIT_MS
import app.pbbls.android.features.path.complete.ceremony.StoneCeremonyLayout
import app.pbbls.android.features.path.complete.ceremony.StoneCeremonyMode
import app.pbbls.android.features.path.complete.ceremony.SuccessStone
import app.pbbls.android.features.path.complete.ceremony.rememberStoneCeremonyMode
import app.pbbls.android.features.path.flow.steps.RecordRicherStep
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.MomentObjectForm
import app.pbbls.android.features.path.objects.choosing.CardChoicePhase
import app.pbbls.android.features.path.objects.choosing.MomentCardPicker
import app.pbbls.android.features.path.outOfReachWhile
import app.pbbls.android.features.path.people.PeopleFaces
import app.pbbls.android.features.path.sentence.Sentence
import app.pbbls.android.features.path.sentence.SentenceEnd
import app.pbbls.android.features.path.sentence.SentenceModel
import app.pbbls.android.features.path.sentence.SentencePhase
import app.pbbls.android.features.path.sharing.SharingPage
import app.pbbls.android.features.path.sharing.SharingSheet
import app.pbbls.android.features.path.sharing.SharingViewModel
import app.pbbls.android.features.path.sharing.sharingSummary
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.time.ZoneId

/** As the record flow: enough for the slide to read as one motion without holding the user up. */
private const val STEP_TRANSITION_MS = 280

/**
 * The Complete flow (#1048): a moment becomes a pebble in four questions (F17), then
 * an end screen, then "Sa carte" (#1744). A full-screen modal entry (A-14). ✕ never
 * asks (A-4); the answers stay in the per-moment autosave. [onDismiss] is ✕ and back while
 * questions are left, [onClosed] the same once the pebble is made. [onFinished] is the flow
 * landing, after "Looks good" kept or saved the card. [onAddWords] opens Edit moment and
 * [onRecordAnother] a fresh capture (null for a pebble made from the card).
 */
@Composable
fun CompleteFlowScreen(
    momentId: String,
    onDismiss: () -> Unit,
    onClosed: () -> Unit,
    onFinished: () -> Unit,
    onOpenSupport: () -> Unit,
    onAddWords: () -> Unit,
    modifier: Modifier = Modifier,
    onRecordAnother: (() -> Unit)? = null,
    viewModel: CompleteFlowViewModel = hiltViewModel(),
    sharing: SharingViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val refs = LocalReferenceDataService.current
    val palettes = LocalEmotionPaletteService.current
    // Each buzz asks Pebbles' haptics switch (#1242 D23).
    val haptic = rememberTapHaptics { viewModel.hapticsOn }

    val connections by sharing.connections.collectAsStateWithLifecycle()

    val density = LocalDensity.current
    val night = PebblesTheme.spine.colors.isNight
    val stones = LocalStonePictures.current
    LaunchedEffect(density, night, palettes, stones) {
        viewModel.dressStone { result, draft ->
            val stone = SuccessStone(result.pebbleId, draft.stoneValence, result.glyph, palettes.familiesOf(draft))
            stone.jobs(density, night)?.let {
                coroutineScope {
                    launch { stones.warm(it.hero, PAGE_WARM_WAIT_MS) }
                    launch { stones.warm(it.landing, PAGE_WARM_WAIT_MS) }
                }
            }
        }
    }
    // As soon as the feeling is known, and again at the save: the studio rests, and forgets it, after a while.
    val draft = uiState.sentence.draft
    val valence = draft.valence
    val families = rememberFamilies(palettes.familiesOf(draft))
    val isSending = uiState.sentence.phase == SentencePhase.SENDING
    val isBornHere = rememberStoneCeremonyMode() == StoneCeremonyMode.FULL && uiState.completed == null
    LaunchedEffect(stones, valence, families, isSending, isBornHere) {
        if (!isBornHere || valence == null || families.isNullOrEmpty()) return@LaunchedEffect
        val hero = StoneCeremonyLayout.heroSize(valence.sizeGroup).width
        stones.prepareBirth(stoneInputs(valence, pebbleId = "", families, glyph = null, width = hero))
    }
    LaunchedEffect(momentId) { viewModel.start(momentId) }
    LaunchedEffect(uiState.sharing) { sharing.nameRow(uiState.sharing) }

    ObserveUiEffects(viewModel.effects) { effect ->
        when (effect) {
            is CompleteFlowEffect.Haptic -> haptic(effect.flavor)
            CompleteFlowEffect.Dismiss -> onDismiss()
            CompleteFlowEffect.Closed -> onClosed()
            CompleteFlowEffect.Finished -> onFinished()
        }
    }

    // Words may have been added in Edit moment: the end screen re-reads when it comes back.
    LifecycleResumeEffect(viewModel) {
        viewModel.onResumed()
        onPauseOrDispose {}
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.onStopped() }

    // Always enabled, as in the record flow: back closes the list, walks the questions, leaves from
    // the first one and from the end screen; it never falls through.
    val backState = rememberNavigationEventState(currentInfo = NavigationEventInfo.None)
    NavigationBackHandler(state = backState) { viewModel.onSystemBack() }

    CompleteFlowContent(
        uiState = uiState,
        model = viewModel.machine(),
        souls = refs.souls,
        palette = draft.emotionIds.firstOrNull()?.let(palettes::palette),
        families = families,
        onBack = viewModel::onSystemBack,
        onClose = viewModel::onClose,
        onComplete = viewModel::complete,
        onDone = viewModel::onDone,
        onSelectCard = viewModel::selectCard,
        onStepCard = viewModel::stepCard,
        onConfirmCard = viewModel::confirmCard,
        onCeremonySettled = viewModel::onCeremonySettled,
        hapticsOn = viewModel.hapticsOn,
        onOpenSupport = onOpenSupport,
        collections = refs.collections,
        onEditCollection = viewModel::editCollection,
        connections = connections,
        onWhoCanSee = { sharing.open(momentId, SharingPage.CHOICES) },
        onAddWords = onAddWords,
        onRecordAnother = onRecordAnother,
        modifier = modifier,
    )
    SharingSheet(
        viewModel = sharing,
        haptics = haptic,
        onSaved = viewModel::onAudienceSaved,
        onUnchecked = viewModel::onAudienceUnknown,
        onUnavailable = viewModel::onSharingUnavailable,
    )
}

/** Stateless, so the previews render every page without a ViewModel. */
@Composable
internal fun CompleteFlowContent(
    uiState: CompleteFlowUiState,
    model: SentenceModel,
    souls: List<SoulWithGlyph>,
    palette: EmotionPalette?,
    families: List<String>?,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onComplete: () -> Unit,
    onDone: () -> Unit,
    hapticsOn: Boolean,
    modifier: Modifier = Modifier,
    onCeremonySettled: () -> Unit = {},
    onOpenSupport: () -> Unit = {},
    collections: List<PebbleCollection> = emptyList(),
    onEditCollection: (String?) -> Unit = {},
    connections: List<Connection> = emptyList(),
    onWhoCanSee: () -> Unit = {},
    onAddWords: () -> Unit = {},
    onRecordAnother: (() -> Unit)? = null,
    onSelectCard: (String) -> Unit = {},
    onStepCard: (Int) -> Unit = {},
    onConfirmCard: () -> Unit = {},
) {
    val draft = uiState.sentence.draft
    val error = uiState.errorRes?.let { stringResource(it) }
    val editError = uiState.editErrorRes?.let { stringResource(it) }
    val bottomInset = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
    ) {
        val reduceMotion = rememberReduceMotion()
        AnimatedContent(
            targetState = uiState.completed,
            // The stone is set down on a page that is still.
            transitionSpec = {
                if (reduceMotion) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    fadeIn(tween(STEP_TRANSITION_MS)) togetherWith fadeOut(tween(STEP_TRANSITION_MS))
                }
            },
            label = "completeFlow",
            modifier = Modifier.fillMaxSize(),
        ) { completed ->
            if (completed != null) {
                val cardContext =
                    remember(palette, families, souls) {
                        MomentObjectContext(
                            palette = palette,
                            families = families,
                            soulsById = souls.associateBy { it.id },
                            form = MomentObjectForm.OPENED,
                        )
                    }
                // Two pages of one step, cross-faded in place: no movement, so Reduce Motion cuts the fade. Each page
                // draws from this lambda's own phase, never the state's, or the leaving one would show the new content.
                AnimatedContent(
                    targetState = uiState.successPhase,
                    transitionSpec = {
                        if (reduceMotion) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            fadeIn(tween(STEP_TRANSITION_MS)) togetherWith fadeOut(tween(STEP_TRANSITION_MS))
                        }
                    },
                    label = "completeFlowSuccessPhase",
                    modifier = Modifier.fillMaxSize(),
                ) { phase ->
                    val card = uiState.card
                    // The page the fade is taking away is still composed for its 280 ms: it takes no touch and is not read.
                    val leaving = transition.targetState == EnterExitState.PostExit
                    Box(Modifier.fillMaxSize().outOfReachWhile(leaving)) {
                        if (phase == SuccessPhase.CARD && card != null) {
                            Column(Modifier.fillMaxSize().then(bottomInset)) {
                                FinishedTopBar(onClose = onClose, enabled = card.phase != CardChoicePhase.SAVING)
                                MomentCardPicker(
                                    state = card,
                                    context = cardContext,
                                    onSelect = onSelectCard,
                                    onStep = onStepCard,
                                    onConfirm = onConfirmCard,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        } else {
                            Column(Modifier.fillMaxSize().then(bottomInset)) {
                                // A ceremony is never hurried, but it can be left.
                                FinishedTopBar(onClose = onClose, enabled = true)
                                RecordRicherStep(
                                    pebbleId = completed.pebbleId,
                                    name = uiState.momentName,
                                    nameLoaded = uiState.isMomentLoaded,
                                    happenedAt = uiState.happenedAt?.atZoneSameInstant(ZoneId.systemDefault())?.toLocalDate(),
                                    glyph = completed.glyph,
                                    karmaDelta = completed.karmaDelta,
                                    valence = draft.stoneValence,
                                    families = families,
                                    collections = collections,
                                    collectionId = draft.collectionId,
                                    sharing = uiState.sharing?.let { sharingSummary(it, connections) },
                                    hasWords = uiState.hasWords,
                                    hasVoice = uiState.hasVoice,
                                    isEditing = uiState.isEditing,
                                    editError = editError,
                                    quiet = draft.valence?.quietSuccess == true,
                                    hapticsOn = { hapticsOn },
                                    onEditCollection = onEditCollection,
                                    onWhoCanSee = onWhoCanSee,
                                    onAddWords = onAddWords,
                                    onDone = onDone,
                                    onOpenSupport = onOpenSupport,
                                    onSettled = onCeremonySettled,
                                    onRecordAnother = onRecordAnother,
                                    modifier = Modifier.readableWidth().weight(1f),
                                )
                            }
                        }
                    }
                }
            } else {
                Sentence(
                    state = uiState.sentence,
                    model = model,
                    withPeople = uiState.people.isNotEmpty(),
                    title = stringResource(R.string.complete_page_name),
                    name = uiState.momentName,
                    faces = { PeopleFaces(uiState.people.mapNotNull { id -> souls.firstOrNull { it.id == id } }) },
                    onBack = onBack,
                    onClose = onClose,
                    end =
                        SentenceEnd(
                            label = stringResource(R.string.sentence_see_my_pebble),
                            isBusy = uiState.sentence.phase == SentencePhase.SENDING,
                            error = error,
                            onPress = onComplete,
                        ),
                    modifier = Modifier.readableWidth().then(bottomInset),
                )
            }
        }
        // The questions' failure, then the end screen's: never both.
        AnnouncedFailures((editError ?: error)?.let { Failure(it, uiState.failures) })
    }
}

/** The end screen's: a completed pebble has one, which nothing in the types says. */
private val SentenceDraft.stoneValence get() = valence ?: Valence.NEUTRAL_MEDIUM

/** The first emotion's family, then the second's (#1914). Null until the emotions have loaded. */
private fun EmotionPaletteService.familiesOf(draft: SentenceDraft): List<String>? =
    familiesOf(draft.emotionIds.getOrNull(0), draft.emotionIds.getOrNull(1))

/**
 * The finished pebble's top bar, over its ceremony and over "Sa carte": ✕ alone, no title and no progress (the
 * flow's chrome is for the questions, and has no way back). The host applies the safe-drawing insets, so the bar's own
 * resolve to zero. ✕ is off while the card's save runs: the flow ignores leaving then, so a live button would only do
 * nothing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FinishedTopBar(
    onClose: () -> Unit,
    enabled: Boolean,
) {
    CenterAlignedTopAppBar(
        title = {},
        modifier = Modifier.readableWidth(),
        actions = {
            IconButton(onClick = onClose, enabled = enabled) {
                Icon(
                    painter = painterResource(R.drawable.ic_x_circle),
                    contentDescription = stringResource(R.string.action_close),
                )
            }
        },
        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = Color.Transparent),
    )
}
