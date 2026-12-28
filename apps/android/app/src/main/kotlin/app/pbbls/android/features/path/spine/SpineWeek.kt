package app.pbbls.android.features.path.spine

import android.util.Log
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.common.JourneyTags
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.DayTagStyle
import app.pbbls.android.core.data.PathLayout
import app.pbbls.android.core.data.SnapAspectCache
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.rememberReduceMotion
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.core.model.WeekRollEntry
import app.pbbls.android.core.model.wrap.WeekTile
import app.pbbls.android.core.model.wrap.WeekWrap
import app.pbbls.android.core.ui.ReferenceStrings
import app.pbbls.android.core.ui.ReferenceType
import app.pbbls.android.core.ui.render.stone.StoneMotion
import app.pbbls.android.core.ui.stones.rememberFamilies
import app.pbbls.android.features.path.WeekRollBuilder
import app.pbbls.android.features.path.spine.SpineLayout.COL_X
import app.pbbls.android.features.path.spine.SpineLayout.DAY_PAD_BOTTOM
import app.pbbls.android.features.path.spine.SpineLayout.DAY_PAD_TOP
import app.pbbls.android.features.path.spine.SpineLayout.FEED_BOTTOM
import app.pbbls.android.features.path.spine.SpineLayout.FEED_TOP
import app.pbbls.android.features.path.spine.SpineLayout.PAD_R
import app.pbbls.android.features.path.spine.SpineLayout.PEBBLE_GAP
import app.pbbls.android.features.path.spine.SpineLayout.SEAM_HEIGHT
import app.pbbls.android.features.path.spine.SpineLayout.SEAM_LABEL_OVERHANG
import app.pbbls.android.features.path.spine.SpineLayout.STILL_MIN_HEIGHT
import app.pbbls.android.features.path.spine.logic.OpenLayout
import app.pbbls.android.features.path.spine.logic.SpineWeekBuilder
import app.pbbls.android.features.path.spine.logic.WeekCalendar
import app.pbbls.android.features.path.spine.logic.WeekWordsBuilder
import app.pbbls.android.features.path.wrap.WrapLookups
import app.pbbls.android.features.path.wrap.week.WeekLine
import app.pbbls.android.features.path.wrap.week.WeekSheet
import app.pbbls.android.features.path.wrap.week.WeekTiles
import app.pbbls.android.features.path.wrap.week.rememberWrapCopy
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.ZoneId

/**
 * One week of the Path as a book (#1122, spec §Architecture; the web's `SpineWeek.tsx`):
 * the verso — masthead, opening, the persons of the week, the contents — then the recto:
 * the raked ground with every day of the week opened by its seam, oldest first, each
 * pebble a lit stone on the line, and the mouth where the week ends. Only the current week
 * can be empty; its recto is then the fresh-week invitation.
 *
 * One `LazyColumn` over the rows `WeekItems` lays out, every day row on the shared ground
 * (the rake's phase runs over the rows' heights, so it crosses them without a seam) and on
 * the line. The persons and the contents follow the reading: the day crossing a line 35 %
 * down the viewport turns ink in both, read inside the letters and the rows so the list
 * itself never recomposes for it. A contents row scrolls its stone to the middle of the
 * viewport and presses it without opening (spec D8).
 *
 * The day geometry is the web's, hairline to content: 58 dp above a day's first pebble, 38
 * between pebbles, 34 below its last; a still day is at least 48 dp long with *still* 14 dp
 * under its hairline. The seam is [SEAM_LABEL_OVERHANG] taller than its hairline sits, for the
 * label hung above it, and that overhang comes off the previous day's bottom padding —
 * never off the day's own top — so the first day's seam follows the verso by [FEED_TOP]
 * minus the overhang, and the last day keeps its full 34 before the mouth. The day's top
 * padding rides on the seam row, so on a day with moments the 52 dp label (which the seam
 * never measures) overflows into that padding and nothing drawn later covers it; a still
 * day measures its label instead and grows with it, so nothing is ever cut at a large font
 * (52 rather than the web's 48 at the default one).
 *
 * The rail is left-to-right whatever the locale: the line, the leaders and the cairn sit
 * at an absolute [SPINE_X], no RTL locale ships, and mirroring the page is a later task.
 *
 * Without the rail ([PathLayout.OPEN], iOS `SpineOpenFeed`) the same week is drawn from the same rows with no ground, no line and
 * no stones: each day is a [DayLine] (its label centred, one heading), each moment a [SpineObjectRow] (its object centred in the
 * page, an entry at the margin), the mouth leads from the margin. It follows the layout direction, so it mirrors in RTL. A
 * contents press scrolls the moment's row to the middle of the viewport and nudges its object ([StonePressRequests]); it never
 * opens. A change of layout draws the other at once and goes back to the top of the same week.
 *
 * @param today the local date, for which days exist and whether this is the current week.
 * @param paletteFor the pebble's emotion palette; null for a blank stone.
 * @param aspect the session's photo-ratio cache; null in previews and the lab.
 * @param wrap the week's wrap from the server (#1207): the line's summary, the tiles and the sheet;
 *   null until it first loads, when the line shows the week number alone.
 * @param lookups what the wrap's ids point at, and the stones' families.
 * @param nextWeek the week the mouth reaches, named by its own number; absent on the last.
 * @param listState hoisted so a preview can open the page at a row.
 * @param zone the zone the days are cut in and the times print in; the device's by default.
 * @param ratioOverride a primed photo ratio by snap prefix, for previews with no cache.
 * @param hapticsOn Pebbles' haptics switch (#1242 D23), handed to each stone.
 * @param layout the rail, or the open Path (Settings → Path); the rail by default, the screen passes the real one.
 * @param dayTag the material of each day's tag on the open Path (Settings → Path).
 * @param pressRequests the week's asks to press a stone or nudge an object; a test passes its own to read what was asked.
 * @param settled whether this week is the page at rest, asked as a calendar tap's scroll ends: a week a swipe is
 *   leaving does not take the focus. A host with no pager is always settled.
 */
@Composable
internal fun SpineWeek(
    entry: WeekRollEntry,
    today: LocalDate,
    soulsById: Map<String, SoulWithGlyph>,
    paletteFor: (PathMoment) -> EmotionPalette?,
    aspect: SnapAspectCache?,
    onOpen: (PathMoment) -> Unit,
    onRequestDelete: (PathMoment) -> Unit,
    wrap: WeekWrap?,
    lookups: WrapLookups,
    nextWeek: WeekNeighbour?,
    onCreatePebble: () -> Unit,
    hapticsOn: () -> Boolean,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    zone: ZoneId = ZoneId.systemDefault(),
    ratioOverride: ((String) -> Float?)? = null,
    layout: PathLayout = PathLayout.RAIL,
    dayTag: DayTagStyle = DayTagStyle.EMBOSSED,
    pressRequests: StonePressRequests = remember { StonePressRequests() },
    settled: () -> Boolean = { true },
) {
    val open = layout == PathLayout.OPEN
    val colors = PebblesTheme.spine.colors
    val density = LocalDensity.current
    val locale = LocalConfiguration.current.locales[0]
    val scope = rememberCoroutineScope()
    val reduceMotion by rememberUpdatedState(rememberReduceMotion())

    val week = remember(entry, today, zone) { SpineWeekBuilder.build(entry, zone, today) }
    // The people lines name souls in the server's persons order; before the wrap, in each pebble's own.
    val personsOrder = remember(wrap) { slotOrder(wrap?.persons.orEmpty().map { it.soulId }) }
    // The ids the slots match on are lowercased once for the week, never per row.
    val slotSoulsById = remember(soulsById) { slotSouls(soulsById) }
    val copy = rememberWrapCopy()
    val words = remember(entry.weekStart, locale) { WeekWordsBuilder.of(entry.weekStart, locale) }
    val current = remember(entry.weekStart, today) { WeekRollBuilder.weekStart(today) == entry.weekStart }
    val empty = entry.moments.isEmpty()
    val hasTiles = wrap?.tiles?.isNotEmpty() == true
    val items = remember(week, hasTiles, empty, layout) { WeekItems(week, hasTiles = hasTiles, empty = empty, layout = layout) }
    val summary =
        wrap?.let { copy.line(it.pebbles, it.people, it.live, hasMoments = !empty) }
            ?: if (empty) copy.line(0, 0, live = false, hasMoments = false) else null

    // The sheet's open tile, kept across a rotation; never in the ViewModel (spec §7).
    var sheetTile by rememberSaveable(entry.weekStart) { mutableStateOf<String?>(null) }

    val readingDay = rememberReadingDay(listState) { key -> key?.let(items.dayOfKey::get) }
    val firstDay = week.days.firstOrNull()?.index
    val dayRead = remember(readingDay, firstDay) { { readingDay.value ?: firstDay } }

    // The calendar's seven cells, built once per week with no reading day: the band's dots read `dayRead` in their draw, so
    // the day crossing the line redraws them and recomposes neither the band nor the list.
    val calendarCells = remember(week) { WeekCalendar.cells(week, readingDay = null) }
    val resources = LocalResources.current
    // The cell's words name the top stone's emotion in the app's language, as the stone's own description does.
    val emotionName: (PathMoment) -> String? =
        remember(resources) {
            { moment ->
                moment.pebble?.emotion?.let { emotion ->
                    ReferenceStrings.resourceId(ReferenceType.EMOTION, emotion.slug)?.let(resources::getString) ?: emotion.name
                }
            }
        }
    // A day line's focus, which a calendar tap moves to once the line is on screen; one per day of the week, kept while its
    // rows change: a line handed a new holder would lose the focus it had.
    val dayFocus = remember { (0..6).associateWith { DayFocus() } }
    // Read at the end of the tap's scroll: the host's page index may have moved since the tap.
    val pageAtRest by rememberUpdatedState(settled)

    // The ground's phase: each day row records its height, and the row after it starts
    // the rake where it left off. Draw-time reads, so a card settling to its photo's ratio
    // redraws the rows under it and recomposes nothing.
    val tile = rememberRakeTile()
    val heights = remember(items) { mutableStateMapOf<Int, Int>() }

    // The contents → press: scroll the stone to the middle, then ask it to press (never open).
    val goJob = remember { JobHolder() }
    DisposableEffect(items) {
        onDispose {
            goJob.job?.cancel()
            pressRequests.cancel()
        }
    }
    val go: (PathMoment) -> Unit = { moment ->
        val index = items.indexOf(moment.id)
        if (index >= 0) {
            val row = items.rows[index] as WeekRow.Pebble
            goJob.job?.cancel()
            goJob.job =
                scope.launch {
                    if (open) {
                        centreRow(listState, density, index, row, reduceMotion)
                    } else {
                        val offset = stoneScrollOffset(listState, density, moment, row.place)
                        if (reduceMotion) listState.scrollToItem(index, offset) else listState.animateScrollToItem(index, offset)
                    }
                    if (!reduceMotion) delay(StoneMotion.GO_PRESS_DELAY_MS)
                    // A fling during the delay may have carried the stone off; ask only what is there.
                    if (listState.layoutInfo.visibleItemsInfo.any { it.key == moment.id }) pressRequests.request(moment.id)
                }
        }
    }

    // A calendar tap: scroll the day's line to the top, then hand it the focus. A second tap during the scroll cancels the first.
    val goDay: (Int) -> Unit = { dayIndex ->
        val index = items.indexOfDay(dayIndex)
        val row = items.rows.getOrNull(index) as? WeekRow.Seam
        if (row != null) {
            goJob.job?.cancel()
            goJob.job =
                scope.launch {
                    val shown = scrollToDay(listState, density, index, row, reduceMotion)
                    // A week the pager is leaving keeps off the focus: taking it would pull the pager back.
                    if (!shown || !pageAtRest()) return@launch
                    dayFocus[dayIndex]?.let { focus ->
                        runCatchingCancellable { focus.request() }
                            .onFailure { Log.w(PATH_LOG_TAG, "the day line could not take the focus", it) }
                    }
                }
        }
    }

    // A change of layout draws the other at once and goes back to the top of the same week: the rows are not the same list,
    // so a position kept by key would land on another place of the page.
    // Saved beside the list state it explains: the Path leaves composition for Settings (and a week for its neighbour), and what
    // the list restores is the position in the layout it was drawn in, not the one the preference has become since.
    var drawnLayout by rememberSaveable { mutableStateOf(layout) }
    LaunchedEffect(layout) {
        if (drawnLayout != layout) {
            drawnLayout = layout
            listState.scrollToItem(0)
        }
    }

    // The rail is left-to-right whatever the locale; the open Path follows the layout direction.
    val direction = if (open) LocalLayoutDirection.current else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        // One measure for the week: the rail's object column is the list's width less the leader and the margin; the open
        // rows take the width itself and cut their own column from it.
        BoxWithConstraints(modifier) {
            val width = maxWidth
            val column = width - COL_X - PAD_R
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().testTag(JourneyTags.PATH_WEEK_LIST),
                contentPadding = PaddingValues(bottom = FEED_BOTTOM),
            ) {
                items(items.rows, key = { it.key }, contentType = { it.contentType }) { row ->
                    when (row) {
                        WeekRow.Line ->
                            WeekLine(
                                isoWeek = WeekRollBuilder.isoWeekNumber(entry.weekStart),
                                summary = summary,
                                onCollect = if (empty && current) onCreatePebble else null,
                            )
                        WeekRow.Calendar ->
                            WeekCalendarView(
                                cells = calendarCells,
                                paletteFor = paletteFor,
                                emotionName = emotionName,
                                readingDay = dayRead,
                                onGo = goDay,
                            )
                        WeekRow.Tiles -> wrap?.let { WeekTiles(it, week.days, lookups, onOpen = { tile -> sheetTile = tile.name }) }
                        is WeekRow.Seam ->
                            if (open) {
                                DayLine(
                                    day = row.day,
                                    first = row.first,
                                    last = row.last,
                                    focus = dayFocus[row.day.index],
                                    dayTag = dayTag,
                                )
                            } else {
                                val seam =
                                    Modifier
                                        .then(SpineGroundElement(tile, if (row.first) FEED_TOP else 0.dp, row.ground, heights, colors.line))
                                        .padding(top = if (row.first) FEED_TOP - SEAM_LABEL_OVERHANG else 0.dp)
                                if (row.day.still) {
                                    // The seam measures its own 48 and its label; the last day has no next
                                    // seam to hand the overhang to, so it keeps its full 48 to the mouth.
                                    DaySeam(
                                        day = row.day,
                                        modifier = if (row.last) seam.heightIn(min = STILL_MIN_HEIGHT + SEAM_LABEL_OVERHANG) else seam,
                                    )
                                } else {
                                    DaySeam(day = row.day, modifier = seam.padding(bottom = DAY_PAD_TOP - SEAM_HEIGHT))
                                }
                            }
                        is WeekRow.Pebble ->
                            if (open) {
                                SpineObjectRow(
                                    moment = row.moment,
                                    lastOfDay = row.lastOfDay,
                                    lastDay = row.lastDay,
                                    palette = paletteFor(row.moment),
                                    families = rememberFamilies(row.moment, lookups.familiesFor),
                                    soulsById = slotSoulsById,
                                    personsOrder = personsOrder,
                                    aspect = aspect,
                                    width = width,
                                    zone = zone,
                                    pressRequests = pressRequests,
                                    hapticsOn = hapticsOn,
                                    onOpen = onOpen,
                                    onRequestDelete = onRequestDelete,
                                    ratioOverride = row.moment.firstSnapPath?.let { prefix -> ratioOverride?.invoke(prefix) },
                                )
                            } else {
                                SpinePebble(
                                    moment = row.moment,
                                    palette = paletteFor(row.moment),
                                    families = rememberFamilies(row.moment, lookups.familiesFor),
                                    soulsById = slotSoulsById,
                                    personsOrder = personsOrder,
                                    aspect = aspect,
                                    column = column,
                                    zone = zone,
                                    pressRequests = pressRequests,
                                    onOpen = onOpen,
                                    onRequestDelete = onRequestDelete,
                                    modifier =
                                        Modifier
                                            .then(SpineGroundElement(tile, 0.dp, row.ground, heights, colors.line))
                                            .padding(
                                                top = pebbleTopPadding(row.place),
                                                bottom =
                                                    when {
                                                        !row.lastOfDay -> 0.dp
                                                        row.lastDay -> DAY_PAD_BOTTOM
                                                        else -> DAY_PAD_BOTTOM - SEAM_LABEL_OVERHANG
                                                    },
                                            ),
                                    ratioOverride = row.moment.firstSnapPath?.let { prefix -> ratioOverride?.invoke(prefix) },
                                    hapticsOn = hapticsOn,
                                )
                            }
                        is WeekRow.Mouth ->
                            WeekMouth(
                                words = words,
                                current = current,
                                nextWeek = nextWeek,
                                // The rail's mouth draws its own last run of the line; the open one has no line, no ground.
                                modifier =
                                    if (open) {
                                        Modifier
                                    } else {
                                        Modifier.then(
                                            SpineGroundElement(tile, 0.dp, row.ground, heights, line = null),
                                        )
                                    },
                                layout = layout,
                            )
                    }
                }
            }
        }
    }

    val openTile = sheetTile?.let { name -> WeekTile.entries.firstOrNull { it.name == name } }
    if (wrap != null && openTile != null && openTile in wrap.tiles) {
        WeekSheet(
            wrap = wrap,
            week = week,
            zone = zone,
            soulsById = soulsById,
            lookups = lookups,
            readingDay = dayRead,
            initialTile = openTile,
            onDismiss = { sheetTile = null },
            onGo = go,
            onPageChange = { page -> wrap.tiles.getOrNull(page)?.let { sheetTile = it.name } },
        )
    }
}

/** The one in-flight contents → press, cancelled by the next and when the week changes. */
private class JobHolder {
    var job: Job? = null
}

/** Between two pebbles of a day; the day's first follows its seam's padding instead. */
private fun pebbleTopPadding(placeInDay: Int): Dp = if (placeInDay == 0) 0.dp else PEBBLE_GAP

/**
 * The `scrollOffset` that puts [moment]'s stone in the middle of the viewport: the row's
 * top lands half a viewport up from the stone's centre, which sits its top padding plus the
 * anchor into the row. Negative, as `LazyListState` counts an offset from the item's top.
 */
private fun stoneScrollOffset(
    listState: LazyListState,
    density: Density,
    moment: PathMoment,
    placeInDay: Int,
): Int {
    val viewport = listState.layoutInfo.viewportSize.height
    val centre = with(density) { (pebbleTopPadding(placeInDay) + stoneAnchor(moment)).roundToPx() }
    return -(viewport / 2 - centre)
}

/**
 * Brings [index]'s row to the middle of the viewport, once (the open Path's contents press): the row is scrolled to where its top
 * sits at the middle (a long jump is one motion), then nudged by half of its object so the object itself is centred. Both
 * jump under reduced motion. The row is waited for in the visible items before it is measured, and a week too short to bring it
 * that far leaves it where it can reach.
 */
private suspend fun centreRow(
    listState: LazyListState,
    density: Density,
    index: Int,
    row: WeekRow.Pebble,
    reduceMotion: Boolean,
) {
    val viewport = listState.layoutInfo.viewportSize.height
    if (reduceMotion) listState.scrollToItem(index, -viewport / 2) else listState.animateScrollToItem(index, -viewport / 2)
    val info =
        withTimeoutOrNull(VISIBLE_WAIT_MS) {
            snapshotFlow { listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == row.key } }.filterNotNull().first()
        } ?: return
    // The row's size holds the pad under its object; the object's own middle is what lands in the page's.
    val pad = with(density) { OpenLayout.objectPadBottom(row.lastOfDay, row.lastDay).dp.roundToPx() }
    val middle = info.offset + (info.size - pad) / 2f
    val delta = middle - viewport / 2f
    if (reduceMotion) listState.scrollBy(delta) else listState.animateScrollBy(delta)
}

/**
 * Brings the [row] of the day at [index] to the top of the list (a calendar tap), so its label lands there. The week's first
 * day's line carries the feed's [OpenLayout.FEED_TOP] above its label, so it scrolls that much further: the label, not the
 * pad, is what meets the top, as for every other day. Then the row is waited for among the visible items and given one
 * frame, so the focus that follows finds its line composed; a week too short to bring it that far leaves it where it can reach.
 *
 * @return false when the row never showed, and there is no line to focus.
 */
private suspend fun scrollToDay(
    listState: LazyListState,
    density: Density,
    index: Int,
    row: WeekRow.Seam,
    reduceMotion: Boolean,
): Boolean {
    val offset = if (row.first) with(density) { OpenLayout.FEED_TOP.dp.roundToPx() } else 0
    if (reduceMotion) listState.scrollToItem(index, offset) else listState.animateScrollToItem(index, offset)
    withTimeoutOrNull(VISIBLE_WAIT_MS) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.any { it.key == row.key } }.first { it }
    } ?: return false
    withFrameNanos {}
    return true
}

/** How long the contents press waits for a row to be composed after the scroll. */
private const val VISIBLE_WAIT_MS = 500L

private const val PATH_LOG_TAG = "path"
