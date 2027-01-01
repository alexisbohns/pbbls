package app.pbbls.android.features.path.sentence

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbbls.android.R
import app.pbbls.android.core.data.LocalEmotionPaletteService
import app.pbbls.android.core.data.LocalReferenceDataService
import app.pbbls.android.core.data.isMissingLists
import app.pbbls.android.core.data.loadMissingLists
import app.pbbls.android.core.designsystem.PageTypography
import app.pbbls.android.core.designsystem.PebblesActionHeight
import app.pbbls.android.core.designsystem.PebblesPrimaryButton
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.Spacing
import app.pbbls.android.core.designsystem.rememberReduceMotion
import app.pbbls.android.core.model.SentenceDraft
import app.pbbls.android.core.model.SentenceQuestion
import app.pbbls.android.core.model.ShownCells
import app.pbbls.android.core.model.shownCells
import app.pbbls.android.core.model.tenDomains
import app.pbbls.android.core.model.tenEmotions
import app.pbbls.android.core.ui.AnnouncedFailures
import app.pbbls.android.core.ui.SentenceStrings
import app.pbbls.android.core.ui.failure
import app.pbbls.android.features.path.kept.FailedLine
import app.pbbls.android.features.path.outOfReachWhile
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private const val ENTER_MS = 300
private const val LEAVE_MS = 120
private val CHOICES = 272.dp
private val TARGET = 48.dp
private val HANDLE_WIDTH = 38.dp
private val HANDLE_HEIGHT = 4.dp

/** What ten cells take, and the bar under them. Every question leaves both, so that the four stand at one place. */
private val CELLS = HANDLE_HEIGHT + Spacing.sm + CHOICES
private val BAR = PebblesActionHeight + Spacing.md * 2
private const val HANDLE_ALPHA = 0.3f

/**
 * The button after the last question. Its [error], which the host says to a screen reader, stays until a press succeeds;
 * without [takesPress] none can, and none is offered.
 */
internal class SentenceEnd(
    val label: String,
    val isBusy: Boolean,
    val error: String?,
    val takesPress: Boolean = true,
    val onPress: () -> Unit,
)

/** One screen of the sentence: a question, or the full list over it. */
private data class SentencePage(
    val question: SentenceQuestion,
    val isList: Boolean,
)

/**
 * The four questions of the sentence, one at a time (F17 to F22), and the full list the last two open. It holds no answer:
 * the rules are [model]'s. Nothing here shows the stone.
 *
 * @param withPeople someone is noted on the moment: the domains start with them (F19).
 * @param name the moment's name; without one the header shows nothing and says [title].
 * @param openedAt the question it was opened at, when not the first: nothing is shown before it.
 * @param onBack to the previous question, or out of the first.
 * @param onClose leaves from any question; without it there is no ✕.
 */
@Composable
internal fun Sentence(
    state: SentenceState,
    model: SentenceModel,
    withPeople: Boolean,
    title: String,
    name: String?,
    onBack: () -> Unit,
    end: SentenceEnd,
    modifier: Modifier = Modifier,
    faces: @Composable () -> Unit = {},
    openedAt: SentenceQuestion = SentenceQuestion.DURATION,
    onClose: (() -> Unit)? = null,
) {
    val palettes = LocalEmotionPaletteService.current
    val refs = LocalReferenceDataService.current
    val isNight = PebblesTheme.spine.colors.isNight
    val words = rememberSentenceWords()
    val draft = state.draft
    val emotions = palettes.byEmotionId.values
    val domains = refs.domains
    val lines = rememberSentenceLines(draft, emotions, domains, words, isNight)
    val emotionCells =
        rememberCells(
            tenEmotions(draft.shownIntensity, draft.shownPositiveness),
            emotions.picked(draft.emotionIds) { it.id }.map { it.slug },
        )
    val domainCells = rememberCells(tenDomains(withPeople), domains.picked(draft.domainIds) { it.id }.map { it.slug })
    val sources = rememberSources()
    val reduceMotion = rememberReduceMotion()

    val slide = rememberSlide(state, reduceMotion)

    // Nothing above says what stands on this page's ground.
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        // The question a list closes over: "All" takes the focus back.
        var listClosedAt by remember { mutableStateOf<SentenceQuestion?>(null) }
        if (state.isListOpen) SideEffect { listClosedAt = state.question }

        AnimatedContent(
            targetState = SentencePage(state.question, state.isListOpen),
            transitionSpec = {
                (fadeIn(tween(ENTER_MS)) togetherWith fadeOut(tween(LEAVE_MS))) using SizeTransform(clip = false)
            },
            label = "sentence",
            modifier = modifier.fillMaxSize(),
        ) { page ->
            Box(Modifier.outOfReachWhile(isLeaving)) {
                when {
                    page.isList && page.question == SentenceQuestion.EMOTION ->
                        EmotionList(lines(page.question), name, emotions, draft, words, isNight, model)
                    page.isList -> DomainList(lines(page.question), domains, draft, withPeople, words, model)
                    else -> {
                        val previous =
                            SentenceQuestion.entries.getOrNull(page.question.ordinal - 1).takeIf { page.question != openedAt }
                        val rowsReady =
                            when (page.question) {
                                SentenceQuestion.EMOTION -> emotions.isNotEmpty()
                                SentenceQuestion.DOMAIN -> domains.isNotEmpty()
                                else -> true
                            }
                        val all = remember { FocusRequester() }
                        val heading = remember { FocusRequester() }
                        LaunchedEffect(Unit) {
                            // After a frame both are attached.
                            withFrameNanos { }
                            (if (listClosedAt == page.question && rowsReady) all else heading).requestFocus()
                            listClosedAt = null
                        }
                        // Retry leaves with its line once the cells are there: the question takes its focus.
                        val focused = LocalFocusManager.current
                        val wasMissing = remember { !rowsReady }
                        LaunchedEffect(rowsReady) {
                            if (!rowsReady || !wasMissing || !sources.hasAsked) return@LaunchedEffect
                            withFrameNanos { }
                            // It may hold it since it opened, under a screen reader that has gone to the button since.
                            focused.clearFocus()
                            heading.requestFocus()
                        }
                        Column(
                            Modifier
                                .fillMaxSize()
                                .swipes(
                                    // Only where the list would not be empty.
                                    onUp = { if (rowsReady) model.accept() },
                                    onDown = { if (previous != null) onBack() },
                                ),
                        ) {
                            SentenceHeader(onBack = onBack, onClose = onClose.takeIf { previous != null }) {
                                MomentName(title, name, faces)
                            }
                            QuestionPage(
                                modifier = Modifier.weight(1f),
                                // Large, the cells are one column and scroll.
                                reserved =
                                    when {
                                        isLargeText() -> 0.dp
                                        page.question < SentenceQuestion.EMOTION -> CELLS + BAR
                                        else -> CELLS
                                    },
                                before = {
                                    if (previous != null) {
                                        PreviousQuestion(lines(previous), onBack, Modifier.slidesIn(this@AnimatedContent, slide))
                                    }
                                },
                                question = {
                                    SentenceLineText(
                                        lines(page.question),
                                        PageTypography.sentenceQuestion,
                                        Modifier.slidesIn(this@AnimatedContent, slide).screenHeading(heading),
                                    )
                                },
                                after = { Hint(page.question, draft) },
                                answers = {
                                    Answers(page.question, draft, model, sources) {
                                        if (page.question == SentenceQuestion.EMOTION) {
                                            AnswerGrid(
                                                emotionCells.mapNotNull { slug ->
                                                    emotions.firstOrNull { it.slug == slug }
                                                },
                                            ) { row, at ->
                                                val isFull = draft.emotionIds.size >= SentenceDraft.MAX_EMOTIONS
                                                EmotionCell(
                                                    row,
                                                    words.emotionName(row),
                                                    draft.emotionIds,
                                                    isFull,
                                                    isNight,
                                                    model::toggleEmotion,
                                                    at,
                                                )
                                            }
                                        } else {
                                            AnswerGrid(
                                                domainCells.mapNotNull { slug ->
                                                    domains.firstOrNull { it.slug == slug }
                                                },
                                            ) { row, at ->
                                                val isFull = draft.domainIds.size >= SentenceDraft.MAX_DOMAINS
                                                DomainCell(row, words.domainName(row), draft.domainIds, isFull, model::toggleDomain, at)
                                            }
                                        }
                                    }
                                },
                            )
                            QuestionBar(page.question, draft, model, end, rowsReady, all)
                        }
                    }
                }
            }
        }
        val asked = state.question
        val isMissing = !state.isListOpen && sources.isEmpty(asked) && sources.hasFailed(asked)
        AnnouncedFailures(failure(missingRes(asked).takeIf { isMissing }, sources.failures))
    }
}

/** The moment, in its hand, with who was there. */
@Composable
private fun MomentName(
    title: String,
    name: String?,
    faces: @Composable () -> Unit,
) {
    Row(
        // Of no size, it would say nothing.
        Modifier.sizeIn(minWidth = TARGET, minHeight = TARGET).semantics(mergeDescendants = true) {
            heading()
            if (name == null) contentDescription = title
        },
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        faces()
        if (name != null) SentenceName(name, Modifier.weight(1f, fill = false))
    }
}

@Composable
internal fun SentenceName(
    name: String,
    modifier: Modifier = Modifier,
) = Text(name, modifier, style = PebblesTheme.hand.bodyLeadHand, maxLines = 1, overflow = TextOverflow.Ellipsis)

/** How the question comes in: from under going on, from over going back; in place when a list closes or motion is reduced. */
@Composable
private fun rememberSlide(
    state: SentenceState,
    reduceMotion: Boolean,
): EnterTransition {
    val seen = remember { Seen(state.question) }
    if (seen.question != state.question || seen.isListOpen != state.isListOpen) {
        seen.way = state.question.compareTo(seen.question).coerceIn(-1, 1)
        seen.question = state.question
        seen.isListOpen = state.isListOpen
    }
    val way = seen.way
    return if (reduceMotion || way == 0) EnterTransition.None else slideInVertically(tween(ENTER_MS)) { it * way }
}

private class Seen(
    var question: SentenceQuestion,
) {
    var isListOpen = false
    var way = 0
}

private fun Modifier.slidesIn(
    scope: AnimatedVisibilityScope,
    enter: EnterTransition,
): Modifier = with(scope) { animateEnterExit(enter = enter, exit = ExitTransition.None) }

@Composable
private fun PreviousQuestion(
    line: SentenceLine,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    SentenceLineText(
        line,
        PageTypography.sentenceBefore.copy(color = muted),
        modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClickLabel = stringResource(R.string.sentence_previous), role = Role.Button, onClick = onBack)
            .heightIn(min = TARGET)
            .padding(horizontal = Spacing.md),
    )
}

@Composable
private fun Hint(
    question: SentenceQuestion,
    draft: SentenceDraft,
) {
    val hint =
        when {
            // Until the second: the first alone would not say that another tap adds one.
            question == SentenceQuestion.EMOTION && draft.emotionIds.size < SentenceDraft.MAX_EMOTIONS -> R.string.sentence_hint_emotion
            question == SentenceQuestion.DOMAIN && draft.domainIds.isEmpty() -> R.string.sentence_hint_domain
            else -> return
        }
    Text(
        stringResource(hint),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

/** The figures or the cells; [cells] draws those of the last two questions. */
@Composable
private fun Answers(
    question: SentenceQuestion,
    draft: SentenceDraft,
    model: SentenceModel,
    sources: SentenceSources,
    cells: @Composable () -> Unit,
) {
    // No bar stands under them.
    val underFigures = Modifier.padding(bottom = Spacing.xl)
    when (question) {
        SentenceQuestion.DURATION -> {
            val answers = (1..3).map { FigureAnswer(it, stringResource(SentenceStrings.duration(it))) { DurationFigure(it) } }
            FigureCells(answers, draft.intensity, model::pickDuration, underFigures)
        }
        SentenceQuestion.POLARITY -> {
            val answers = (-1..1).map { FigureAnswer(it, stringResource(SentenceStrings.polarity(it))) { PolarityFigure(it) } }
            FigureCells(answers, draft.positiveness, model::pickPolarity, underFigures)
        }
        SentenceQuestion.EMOTION, SentenceQuestion.DOMAIN ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val ink = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = HANDLE_ALPHA)
                Box(Modifier.width(HANDLE_WIDTH).height(HANDLE_HEIGHT).background(ink, MaterialTheme.shapes.extraSmall))
                Box(Modifier.fillMaxWidth().padding(top = Spacing.sm)) {
                    if (sources.isEmpty(question)) MissingRows(question, sources) else cells()
                }
            }
    }
}

@Composable
private fun QuestionBar(
    question: SentenceQuestion,
    draft: SentenceDraft,
    model: SentenceModel,
    end: SentenceEnd,
    canOpenList: Boolean,
    all: FocusRequester,
) {
    if (question == SentenceQuestion.DURATION || question == SentenceQuestion.POLARITY) return
    val isLast = question == SentenceQuestion.DOMAIN
    if (isLast && end.error != null) {
        Box(Modifier.padding(horizontal = Spacing.lg).padding(top = Spacing.sm)) {
            val retry = stringResource(R.string.action_retry).takeIf { end.takesPress }
            FailedLine(end.error, retry, isBusy = end.isBusy, onPress = end.onPress)
        }
    }
    SentenceBar(
        quiet = { at ->
            val label = stringResource(if (isLast) R.string.sentence_all_domain else R.string.sentence_all_emotion)
            SentenceAllButton(label, enabled = canOpenList, onClick = model::openList, at.returnsFocus(all))
        },
        main = { at ->
            if (isLast) {
                PebblesPrimaryButton(end.label, end.onPress, at, enabled = draft.isComplete && end.takesPress, isLoading = end.isBusy)
            } else {
                ValidateButton(enabled = draft.emotionIds.isNotEmpty(), onClick = model::validate, at)
            }
        },
    )
}

@StringRes
private fun missingRes(question: SentenceQuestion): Int =
    if (question == SentenceQuestion.EMOTION) R.string.sentence_emotions_failed else R.string.sentence_domains_failed

/** What stands in for the cells while there is nothing to choose from. */
@Composable
private fun MissingRows(
    question: SentenceQuestion,
    sources: SentenceSources,
) {
    Box(Modifier.fillMaxWidth().heightIn(min = CHOICES), contentAlignment = Alignment.Center) {
        if (sources.hasFailed(question)) {
            FailedLine(
                stringResource(missingRes(question)),
                stringResource(R.string.action_retry),
                isBusy = sources.isAsking,
                onPress = sources.askAgain,
            )
        } else {
            Text(
                stringResource(R.string.sentence_loading),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The emotions and the domains, as they stand on this phone. */
private class SentenceSources(
    private val missing: Set<SentenceQuestion>,
    private val failed: Set<SentenceQuestion>,
    val isAsking: Boolean,
    val hasAsked: Boolean,
    val askAgain: () -> Unit,
    /** How many of those came back with nothing. */
    val failures: Int,
) {
    fun isEmpty(question: SentenceQuestion): Boolean = question in missing

    fun hasFailed(question: SentenceQuestion): Boolean = question in failed
}

@Composable
private fun rememberSources(): SentenceSources {
    val palettes = LocalEmotionPaletteService.current
    val refs = LocalReferenceDataService.current
    val scope = rememberCoroutineScope()
    // Asked once, the line stays with its progress until the cells come.
    var hasAsked by remember { mutableStateOf(false) }
    // The opening's own try is over: whatever is still missing is nobody's to bring, so Retry and never a wait for nothing.
    var hasTried by remember { mutableStateOf(false) }
    var isAsking by remember { mutableStateOf(false) }
    var failures by remember { mutableIntStateOf(0) }
    val noEmotions = palettes.byEmotionId.isEmpty()
    val noDomains = refs.domains.isEmpty()
    LaunchedEffect(Unit) {
        if (isAsking || !isMissingLists(palettes, refs)) return@LaunchedEffect
        isAsking = true
        try {
            loadMissingLists(palettes, refs)
            hasTried = true
        } finally {
            isAsking = false
        }
    }
    return SentenceSources(
        missing =
            setOfNotNull(SentenceQuestion.EMOTION.takeIf { noEmotions }, SentenceQuestion.DOMAIN.takeIf { noDomains }),
        failed =
            setOfNotNull(
                SentenceQuestion.EMOTION.takeIf { hasAsked || hasTried || palettes.loadFailed || palettes.hasLoaded },
                SentenceQuestion.DOMAIN.takeIf { hasAsked || hasTried || refs.loadFailed || refs.hasLoaded },
            ),
        isAsking = isAsking,
        hasAsked = hasAsked,
        failures = failures,
        askAgain = {
            if (!isAsking) {
                hasAsked = true
                isAsking = true
                scope.launch {
                    try {
                        // One press for both: they fail together, offline.
                        coroutineScope {
                            // Another page's load may be under way: its answer is this press's. One that brought no row is asked again.
                            if (noEmotions) launch { if (palettes.hasLoaded) palettes.load() else palettes.loadIfMissing() }
                            if (noDomains) launch { refs.load() }
                        }
                        failures += 1
                    } finally {
                        isAsking = false
                    }
                }
            }
        },
    )
}

/** The ten cells for these answers, in the places they already have. */
@Composable
private fun rememberCells(
    ten: List<String>,
    picked: List<String>,
): List<String> {
    val held = remember { arrayOfNulls<ShownCells>(1) }
    val shown = shownCells(held[0], ten, picked)
    SideEffect { held[0] = shown }
    return shown.cells
}

/**
 * The question in the middle of what the answers leave, the one before it over it, and the answers at the bottom. A page too
 * short for them scrolls.
 *
 * @param reserved the height the question leaves to the answers at least, where the page has it.
 */
@Composable
private fun QuestionPage(
    reserved: Dp,
    before: @Composable () -> Unit,
    question: @Composable () -> Unit,
    after: @Composable () -> Unit,
    answers: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier) {
        val height = maxHeight
        val scroll = rememberScrollState()
        // Off where there is nothing to scroll, so that the finger is the swipe's.
        Box(Modifier.verticalScroll(scroll, enabled = scroll.maxValue > 0)) {
            QuestionLayout(height, reserved, before, question, after, answers)
        }
    }
}

@Composable
private fun QuestionLayout(
    height: Dp,
    reserved: Dp,
    before: @Composable () -> Unit,
    question: @Composable () -> Unit,
    after: @Composable () -> Unit,
    answers: @Composable () -> Unit,
) {
    Layout(
        contents = listOf(before, question, after, answers),
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg),
    ) { parts, constraints ->
        val loose = Constraints(maxWidth = constraints.maxWidth)
        val (above, asked, under, choices) =
            parts.map { part -> part.map { it.measure(loose) }.firstOrNull() }
        val gap = Spacing.sm.roundToPx()
        val top = (above?.height ?: 0) + gap
        val foot = gap + (under?.height ?: 0) + gap
        val middle = asked?.height ?: 0
        val bottom = choices?.height ?: 0
        val total = maxOf(height.roundToPx(), top + middle + foot + bottom)
        // Equal shares over and under it, unless what stands there needs more.
        val room = total - reserved.roundToPx().coerceIn(bottom, maxOf(bottom, total - top - middle - foot))
        val askedAt = ((room - middle) / 2).coerceIn(top, maxOf(top, room - foot - middle))
        layout(constraints.maxWidth, total) {
            fun centred(width: Int) = (constraints.maxWidth - width) / 2
            above?.place(centred(above.width), 0)
            asked?.place(centred(asked.width), askedAt)
            under?.place(centred(under.width), askedAt + middle + gap)
            choices?.place(centred(choices.width), total - bottom)
        }
    }
}
