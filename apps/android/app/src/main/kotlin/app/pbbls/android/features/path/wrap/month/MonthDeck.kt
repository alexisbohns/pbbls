package app.pbbls.android.features.path.wrap.month

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.pbbls.android.core.data.DayView
import app.pbbls.android.core.data.SnapAspectCache
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.wrap.MonthSection
import app.pbbls.android.core.model.wrap.MonthWrap
import app.pbbls.android.features.path.wrap.WrapLookups
import app.pbbls.android.features.path.wrap.copy.WrapCopy
import app.pbbls.android.features.path.wrap.intro.IntroBeat
import app.pbbls.android.features.path.wrap.intro.IntroClock
import app.pbbls.android.features.path.wrap.intro.IntroHost
import app.pbbls.android.features.path.wrap.intro.IntroScore
import app.pbbls.android.features.path.wrap.intro.IntroSequence
import app.pbbls.android.features.path.wrap.intro.end
import app.pbbls.android.features.path.wrap.intro.onAnyTap
import app.pbbls.android.features.path.wrap.month.cover.MonthCoverCard
import app.pbbls.android.features.path.wrap.week.rememberWrapCopy
import java.time.LocalDate
import java.time.ZoneId

/** The month's deck (#1242 D21; iOS `MonthDeck`'s statics): which cards it deals, and what each plays. */
internal object MonthDeck {
    /** The cover if shown, each section that shows in the server's order, then the end card; nothing for an empty month. */
    fun cards(
        wrap: MonthWrap,
        lookups: WrapLookups,
    ): List<IntroSequence> {
        val cover = if (wrap.cover != null) listOf(IntroSequence.Cover) else emptyList()
        val dealt = cover + wrap.sections.filter { MonthSections.isShown(it, wrap, lookups) }.map { IntroSequence.Section(it) }
        return if (dealt.isEmpty()) emptyList() else dealt + IntroSequence.End
    }

    /**
     * The first tone or hours card carries the insights head (iOS `MonthDeck.leadsInsights`). Over the dealt
     * [cards]: a figure with nothing to show deals no card, and the head moves to the other.
     */
    fun leadsInsights(
        card: IntroSequence,
        cards: List<IntroSequence>,
    ): Boolean =
        card ==
            cards.firstOrNull {
                it == IntroSequence.Section(MonthSection.TONE) || it == IntroSequence.Section(MonthSection.HOURS)
            }

    /**
     * A card's title (iOS `MonthDeck.head`): its section's head, as the page draws it; the insights head on the
     * card that leads them; none on the cover, whose title is the month, nor on the end card.
     */
    fun head(
        card: IntroSequence,
        wrap: MonthWrap,
        lookups: WrapLookups,
        copy: WrapCopy,
        dayView: DayView,
        leadsInsights: Boolean,
    ): MonthHead? =
        when (card) {
            IntroSequence.Cover, IntroSequence.End -> null
            is IntroSequence.Section ->
                if (leadsInsights) MonthSections.insightsHead(copy) else MonthSections.head(card.section, wrap, lookups, copy, dayView)
        }

    /**
     * What a card plays. The cover's beats are its card's own, known once its pictures are (`MonthCoverCard`): here
     * it has none. The weeks their columns, one at a time; the milestones their
     * stones stamped, each with its words; the persons their rows in turn; the domains their gauges filling;
     * the gem its count, then its families; the tone its sweep and the hours their stones, under the insights
     * head when they lead it; the end card its arrival, then its replay rising.
     */
    fun beats(
        card: IntroSequence,
        wrap: MonthWrap,
        lookups: WrapLookups,
        leadsInsights: Boolean,
    ): List<IntroBeat> =
        when (card) {
            IntroSequence.Cover -> emptyList()
            is IntroSequence.Section ->
                when (card.section) {
                    MonthSection.WEEKS -> WeeksSummary.introBeats(wrap)
                    MonthSection.MILESTONES -> MilestonesSection.introBeats(wrap, lookups)
                    MonthSection.PERSONS -> PersonsSection.introBeats(wrap, lookups)
                    MonthSection.DOMAINS -> DomainsSection.introBeats(wrap, lookups)
                    MonthSection.GEM -> EmotionGem.introBeats(wrap)
                    MonthSection.TONE -> ToneFigure.introBeats(wrap, leadsInsights)
                    MonthSection.HOURS -> HoursFigure.introBeats(wrap, lookups, leadsInsights)
                }
            IntroSequence.End -> IntroScore.end()
        }
}

/**
 * The month as a deck of cards (#1242 D21; iOS `MonthDeck`): a vertical pager, one card a page, one per
 * fling (the pager's default snap). The top card lies over the next, which waits beneath it held in
 * place, a little smaller, its foot peeking; the top leaves upward under the finger, lifted and turned a
 * little; up to two static edges below say how many remain. A card arrives once a throw settles on it:
 * the clock shows it, and the throw ticks. Only vertical, so the Path's pager still takes horizontal
 * swipes. A tap anywhere skips, and still does its job. The cover is a card of its own (`MonthCoverCard`),
 * with no margin, month or stepper, which the other cards still count it in.
 *
 * The top card is read off the pager's settled page, never driven into it (iOS: never a `scrollPosition`
 * binding). The end card's [onReplay] plays the month again from the cover (D14): the page deals a new deck.
 */
@Composable
internal fun MonthDeckPager(
    wrap: MonthWrap,
    lookups: WrapLookups,
    clock: IntroClock,
    dayView: DayView,
    zone: ZoneId,
    aspect: SnapAspectCache?,
    onWeek: (LocalDate) -> Unit,
    onOpen: (PathMoment) -> Unit,
    onMore: (MonthSection) -> Unit,
    onReplay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val copy = rememberWrapCopy()
    val cards = remember(wrap, lookups) { MonthDeck.cards(wrap, lookups) }
    if (cards.isEmpty()) return
    val pager = rememberPagerState { cards.size }
    val month = remember(wrap.month, copy) { "${copy.monthName(wrap.month)} ${wrap.month.year}" }

    // Arrival: the card a throw settles on plays; the one it covered, or uncovered, lands. A throw lands on a
    // tick: `landed` after `show`, which is what starts a card that ticks its own. Keyed on the cards too, so a
    // wrap that deals other cards shows the top one again (a host that left took the top card with it).
    LaunchedEffect(pager, clock, cards) {
        var previous: IntroSequence? = null
        snapshotFlow { pager.settledPage }.collect { page ->
            val card = cards.getOrElse(page) { cards.last() }
            clock.show(card)
            if (previous != null && previous != card) clock.landed(card)
            previous = card
        }
    }

    BoxWithConstraints(modifier.onAnyTap(clock::skip)) {
        // The cover's paper, by which the end card sizes the ring it shows again.
        val inset = MonthDeckLayout.INSET
        val layoutDirection = LocalLayoutDirection.current
        val paper =
            DpSize(
                maxWidth - inset.calculateStartPadding(layoutDirection) - inset.calculateEndPadding(layoutDirection),
                maxHeight - inset.calculateTopPadding() - inset.calculateBottomPadding(),
            )
        MonthDeckEdges(MonthDeckMotion.edges(below = cards.size - 1 - pager.settledPage), Modifier.fillMaxSize())
        VerticalPager(
            state = pager,
            // The month keeps the keys unique per month page (#1241's trap: a swipe to August sent back to September).
            key = { "${wrap.month}-${cards[it]}" },
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize(),
        ) { index ->
            val card = cards[index]
            val leads = MonthDeck.leadsInsights(card, cards)
            val place =
                Modifier
                    // An earlier card lies over a later one.
                    .zIndex((cards.size - index).toFloat())
                    // Only the top card speaks to Switch and Voice Access: the one beneath waits under it.
                    // (TalkBack never sees the deck: touch exploration draws the plain page.)
                    .then(if (index == pager.settledPage) Modifier else Modifier.clearAndSetSemantics {})
                    .graphicsLayer {
                        // The layer is the page: its height is the page's, its bottom the page's bottom.
                        val d = pager.getOffsetDistanceInPages(index)
                        val s = MonthDeckMotion.scale(d)
                        scaleX = s
                        scaleY = s
                        rotationZ = MonthDeckMotion.turn(d)
                        translationY = MonthDeckMotion.offset(d, size.height, MonthDeckMotion.PEEK.dp.toPx())
                        transformOrigin = if (d > 0) TransformOrigin(0.5f, 1f) else TransformOrigin.Center
                    }
                    // The page takes the touch, as iOS's paper does: a tap anywhere on the top card's page (the
                    // next card's peeking foot included) stops there, and never reaches the card held beneath it
                    // (a week, a milestone). Inside the layer, so it follows the card as it moves; it consumes
                    // nothing, so the deck's skip and the pager's throws still see every touch. Never a card
                    // already thrown: still composed beyond the viewport, lifted and turned above the top card,
                    // its page dips into the top of the deck, deepest at its left, and would take the touch there
                    // unseen.
                    .then(if (index >= pager.settledPage) Modifier.takesTouch() else Modifier)
            val beats = { MonthDeck.beats(card, wrap, lookups, leads) }
            if (card == IntroSequence.Cover) {
                // A card of its own, on the same page as the others': its band hangs past its paper, and turns with it.
                Box(place.fillMaxSize().padding(MonthDeckLayout.INSET)) {
                    MonthCoverCard(wrap, lookups, clock = clock)
                }
            } else {
                MonthDeckCard(
                    month = month,
                    step = MonthDeckStep.of(card, cards),
                    head = MonthDeck.head(card, wrap, lookups, copy, dayView, leads),
                    modifier = place,
                ) { room ->
                    IntroHost(clock, card, beats) {
                        if (card is IntroSequence.Section) {
                            MonthSectionContent(
                                card.section,
                                wrap,
                                lookups,
                                dayView,
                                zone,
                                aspect,
                                onWeek,
                                onOpen,
                                onMore,
                                leadsInsights = leads,
                                onCard = true,
                                room = room,
                            )
                        } else {
                            MonthDeckEnd(wrap, lookups, paper, onReplay)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Makes this a touch target that does nothing with what it gets: Compose hit-tests the siblings under a pointer
 * from the top until one has a pointer input there, and a card's page has none of its own.
 */
private fun Modifier.takesTouch(): Modifier =
    pointerInput(Unit) {
        awaitEachGesture { awaitFirstDown(requireUnconsumed = false) }
    }

/**
 * The cards past the next, as static edges below its foot (iOS `MonthDeckEdges`), drawn behind the deck,
 * the deepest first so each lies under the one above it. The count changes once a throw lands: an edge
 * fades rather than blinks. Decorative.
 */
@Composable
private fun MonthDeckEdges(
    count: Int,
    modifier: Modifier,
) {
    Box(modifier.clearAndSetSemantics {}) {
        (MonthDeckMotion.MAX_EDGES downTo 1).forEach { depth ->
            AnimatedVisibility(
                visible = depth <= count,
                modifier = Modifier.fillMaxSize(),
                enter = fadeIn(tween(EDGE_FADE_MS, easing = EaseOut)),
                exit = fadeOut(tween(EDGE_FADE_MS, easing = EaseOut)),
            ) {
                // The paper carries its inset, so this transform is the whole page's, scaled about its bottom.
                MonthDeckPaper(
                    Modifier.graphicsLayer {
                        val s = 1 - MonthDeckMotion.SHRINK * depth
                        scaleX = s
                        scaleY = s
                        transformOrigin = TransformOrigin(0.5f, 1f)
                        translationY = (MonthDeckMotion.PEEK * depth).dp.toPx()
                    },
                )
            }
        }
    }
}

/** An edge's fade as the count changes (iOS `.easeOut(duration: 0.2)`). */
private const val EDGE_FADE_MS = 200
