package app.pbbls.android.features.path.complete

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import app.pbbls.android.R
import app.pbbls.android.core.common.ObserveUiEffects
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.data.LocalEmotionPaletteService
import app.pbbls.android.core.data.LocalReferenceDataService
import app.pbbls.android.core.data.rememberTapHaptics
import app.pbbls.android.core.data.stones.LocalStonePictures
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.readableWidth
import app.pbbls.android.core.designsystem.rememberReduceMotion
import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.PebbleAnswers
import app.pbbls.android.core.model.PebbleCollection
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.ui.stones.familiesOf
import app.pbbls.android.core.ui.stones.rememberFamilies
import app.pbbls.android.core.ui.stones.stoneInputs
import app.pbbls.android.features.path.PAGE_WARM_WAIT_MS
import app.pbbls.android.features.path.complete.ceremony.StoneCeremonyLayout
import app.pbbls.android.features.path.complete.ceremony.StoneCeremonyMode
import app.pbbls.android.features.path.complete.ceremony.SuccessStone
import app.pbbls.android.features.path.complete.ceremony.rememberStoneCeremonyMode
import app.pbbls.android.features.path.flow.RecordFlowChrome
import app.pbbls.android.features.path.flow.RecordStepAction
import app.pbbls.android.features.path.flow.RecordStepScaffold
import app.pbbls.android.features.path.flow.steps.RecordRicherStep
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.MomentObjectForm
import app.pbbls.android.features.path.objects.choosing.CardChoicePhase
import app.pbbls.android.features.path.objects.choosing.MomentCardPicker
import app.pbbls.android.features.path.sharing.SharingPage
import app.pbbls.android.features.path.sharing.SharingSheet
import app.pbbls.android.features.path.sharing.SharingViewModel
import app.pbbls.android.features.path.sharing.sharingSummary
import app.pbbls.android.navigation.CompleteOrigin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.time.ZoneId

/** As the record flow: enough for the slide to read as one motion without holding the user up. */
private const val STEP_TRANSITION_MS = 280

/**
 * The Complete flow (#1048): a moment becomes a pebble in three steps, then
 * an end screen, then "Sa carte" (#1744). A full-screen modal entry (A-14). ✕ never
 * asks (A-4); the answers stay in the per-moment autosave. [onDismiss] is every exit
 * that lands nowhere: ✕ and back ("Record another" is the host's own lambda). [onFinished] is the flow
 * landing, after "Looks good" kept or saved the card. [onAddWords] opens Edit moment and
 * [onRecordAnother] a fresh capture (null for a pebble made from the card).
 */
@Composable
fun CompleteFlowScreen(
    momentId: String,
    origin: CompleteOrigin,
    onDismiss: () -> Unit,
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
        viewModel.dressStone { result, answers ->
            val families = palettes.familiesOf(answers.emotionId, second = null)
            val stone = SuccessStone(result.pebbleId, answers.shownValence, result.glyph, families)
            stone.jobs(density, night)?.let {
                coroutineScope {
                    launch { stones.warm(it.hero, PAGE_WARM_WAIT_MS) }
                    launch { stones.warm(it.landing, PAGE_WARM_WAIT_MS) }
                }
            }
        }
    }
    // As soon as the feeling is known, and again at the save: the studio rests, and forgets it, after a while.
    val answers = uiState.flow.answers
    val feelings = palettes.familiesOf(answers.emotionId, second = null)
    val isBornHere = rememberStoneCeremonyMode() == StoneCeremonyMode.FULL && uiState.flow.completed == null
    LaunchedEffect(stones, answers.valence, answers.emotionId, feelings, uiState.flow.isCompleting, isBornHere) {
        val valence = answers.valence
        if (!isBornHere || valence == null || answers.emotionId == null || feelings == null) return@LaunchedEffect
        val hero = StoneCeremonyLayout.heroSize(valence.sizeGroup).width
        stones.prepareBirth(stoneInputs(valence, pebbleId = "", feelings, glyph = null, width = hero))
    }
    LaunchedEffect(momentId) { viewModel.start(momentId) }
    LaunchedEffect(uiState.sharing) { sharing.nameRow(uiState.sharing) }

    ObserveUiEffects(viewModel.effects) { effect ->
        when (effect) {
            is CompleteFlowEffect.Haptic -> haptic(effect.flavor)
            CompleteFlowEffect.Dismiss -> onDismiss()
            CompleteFlowEffect.Finished -> onFinished()
        }
    }

    // Words may have been added in Edit moment: the end screen re-reads when it comes back.
    LifecycleResumeEffect(viewModel) {
        viewModel.onResumed()
        onPauseOrDispose {}
    }

    // Always enabled, as in the record flow: back walks the steps, closes on
    // the first one, and leaves from success; it never falls through.
    val backState = rememberNavigationEventState(currentInfo = NavigationEventInfo.None)
    NavigationBackHandler(state = backState) { viewModel.onSystemBack() }

    CompleteFlowContent(
        uiState = uiState,
        origin = origin,
        model = viewModel.machine(),
        domains = refs.domains,
        souls = refs.souls,
        isSoulsLoaded = refs.hasLoaded,
        palette =
            uiState.flow.answers.emotionId
                ?.let(palettes::palette),
        // The flow gives a pebble one emotion.
        families = rememberFamilies(palettes.familiesOf(uiState.flow.answers.emotionId, second = null)),
        onClose = viewModel::onClose,
        onComplete = viewModel::complete,
        onDone = viewModel::onDone,
        onSelectCard = viewModel::selectCard,
        onStepCard = viewModel::stepCard,
        onConfirmCard = viewModel::confirmCard,
        onAchievementCheck = viewModel::onAchievementCheck,
        onSoulCreated = viewModel::onSoulCreated,
        onChooserClosed = viewModel::onChooserClosed,
        onCeremonySettled = viewModel::onCeremonySettled,
        hapticsOn = viewModel.hapticsOn,
        onOpenSupport = onOpenSupport,
        onFirstPebbleHelp = viewModel::showFirstPebbleHelp,
        onOpenValenceHelp = viewModel::openValenceHelp,
        onCloseValenceHelp = viewModel::closeValenceHelp,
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

/** Stateless, so the previews render every step without a ViewModel. */
@Composable
fun CompleteFlowContent(
    uiState: CompleteFlowUiState,
    origin: CompleteOrigin,
    model: CompleteFlowModel,
    domains: List<Domain>,
    souls: List<SoulWithGlyph>,
    isSoulsLoaded: Boolean,
    palette: EmotionPalette?,
    families: List<String>?,
    onClose: () -> Unit,
    onComplete: () -> Unit,
    onDone: () -> Unit,
    hapticsOn: Boolean,
    modifier: Modifier = Modifier,
    onAchievementCheck: () -> Unit = {},
    onSoulCreated: (String) -> Unit = {},
    onChooserClosed: () -> Unit = {},
    onCeremonySettled: () -> Unit = {},
    onOpenSupport: () -> Unit = {},
    onFirstPebbleHelp: () -> Unit = {},
    onOpenValenceHelp: () -> Unit = {},
    onCloseValenceHelp: () -> Unit = {},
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
    val flow = uiState.flow
    val labels =
        CompleteLabels(
            continueLabel = stringResource(R.string.record_action_continue),
        )
    val error = flow.errorRes?.let { stringResource(it) }
    val editError = uiState.editErrorRes?.let { stringResource(it) }
    val recent = uiState.recentDomainIds.mapNotNull { id -> domains.firstOrNull { it.id == id } }
    val bottomInset = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                // Top and sides only: the bottom is each step's own, so Life's bar can tint down to the screen's edge.
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
    ) {
        if (flow.step != CompleteStep.SUCCESS) {
            RecordFlowChrome(
                position = (flow.step.dotIndex ?: 0) + 1,
                total = CompleteStep.counted.size,
                canGoBack = flow.step.previous != null,
                onBack = model::back,
                onClose = onClose,
                modifier = Modifier.readableWidth(),
            )
        }

        val reduceMotion = rememberReduceMotion()
        AnimatedContent(
            targetState = flow.step,
            transitionSpec = {
                if (reduceMotion) return@AnimatedContent EnterTransition.None togetherWith ExitTransition.None
                // The stone is set down on a page that is still.
                if (targetState == CompleteStep.SUCCESS) {
                    return@AnimatedContent fadeIn(tween(STEP_TRANSITION_MS)) togetherWith fadeOut(tween(STEP_TRANSITION_MS))
                }
                val entering = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                val spec = tween<Float>(STEP_TRANSITION_MS)
                val slideSpec = tween<IntOffset>(STEP_TRANSITION_MS)
                val enter = slideInHorizontally(slideSpec) { it * entering } + fadeIn(spec)
                val exit = slideOutHorizontally(slideSpec) { it * -entering } + fadeOut(spec)
                enter togetherWith exit using SizeTransform(clip = false)
            },
            label = "completeFlowStep",
            modifier = Modifier.fillMaxWidth().weight(1f),
        ) { step ->
            val completed = flow.completed
            if (step == CompleteStep.SUCCESS && completed != null) {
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
                    targetState = flow.successPhase,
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
                                    valence = flow.answers.shownValence,
                                    families = families,
                                    collections = collections,
                                    collectionId = flow.answers.collectionId,
                                    sharing = uiState.sharing?.let { sharingSummary(it, connections) },
                                    hasWords = uiState.hasWords,
                                    hasVoice = uiState.hasVoice,
                                    isEditing = uiState.isEditing,
                                    editError = editError,
                                    quiet = flow.answers.valence?.quietSuccess == true,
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
                val body: @Composable () -> Unit = {
                    CompleteStepContent(
                        step = step,
                        answers = flow.answers,
                        isFirstPebble = uiState.isFirstPebble,
                        valenceHelpOpen = uiState.valenceHelpOpen,
                        onFirstPebbleHelp = onFirstPebbleHelp,
                        onOpenValenceHelp = onOpenValenceHelp,
                        onCloseValenceHelp = onCloseValenceHelp,
                        model = model,
                        domains = domains,
                        recent = recent,
                        souls = souls,
                        isSoulsLoaded = isSoulsLoaded,
                        error = error,
                        isCompleting = flow.isCompleting,
                        onComplete = onComplete,
                        onAchievementCheck = onAchievementCheck,
                        onSoulCreated = onSoulCreated,
                        onChooserClosed = onChooserClosed,
                        hapticsOn = hapticsOn,
                    )
                }
                if (step == CompleteStep.LIFE) {
                    // Draws its own title and its bar down to the edge: no scaffold, no bottom inset here. It
                    // caps its own column, so the bar's tint can run the window's width on a tablet.
                    body()
                } else {
                    Box(Modifier.readableWidth().fillMaxSize().then(bottomInset)) {
                        RecordStepScaffold(
                            title = stringResource(step.titleRes),
                            // Only the valence step, and only when the moment was saved a moment ago (D1).
                            subtitle =
                                if (step == CompleteStep.VALENCE && origin.followsASave) {
                                    stringResource(R.string.complete_after_save)
                                } else {
                                    null
                                },
                            action = actionFor(flow.copy(step = step), model, labels),
                            contentScrolls = !step.bringsOwnScroll,
                            content = body,
                        )
                    }
                }
            }
        }
    }
}

/** The end screen's: a completed pebble has one, which nothing in the types says. */
private val PebbleAnswers.shownValence get() = valence ?: Valence.NEUTRAL_MEDIUM

/** A page on its way out: no touch reaches it and no screen reader finds it. */
private fun Modifier.outOfReachWhile(leaving: Boolean): Modifier =
    if (!leaving) {
        this
    } else {
        this
            .clearAndSetSemantics {}
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                }
            }
    }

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

/**
 * The one action a step offers. Valence commits in place, so it needs Continue; the emotion pick is its
 * own advance (A-1), and Life carries its own button in its bar.
 */
private fun actionFor(
    state: CompleteFlowState,
    model: CompleteFlowModel,
    labels: CompleteLabels,
): RecordStepAction? =
    when (state.step) {
        CompleteStep.VALENCE ->
            RecordStepAction.Primary(
                label = labels.continueLabel,
                enabled = state.hasAnswer(CompleteStep.VALENCE),
                isLoading = false,
                onClick = model::advance,
            )

        CompleteStep.EMOTION, CompleteStep.LIFE, CompleteStep.SUCCESS -> null
    }

/** Resolved strings, so the action builder stays a pure function. */
private data class CompleteLabels(
    val continueLabel: String,
)
