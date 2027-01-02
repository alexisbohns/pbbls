package app.pbbls.android.features.path

import androidx.compose.runtime.snapshots.Snapshot
import app.pbbls.android.R
import app.pbbls.android.core.data.DayView
import app.pbbls.android.core.data.DisplayPreferences
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.PathLayout
import app.pbbls.android.core.data.PathPreferences
import app.pbbls.android.core.data.SignedUrlProviding
import app.pbbls.android.core.data.SnapAspectCache
import app.pbbls.android.core.data.SnapBoundsDecoder
import app.pbbls.android.core.data.SnapURLCache
import app.pbbls.android.core.data.SnapUrls
import app.pbbls.android.core.data.TabIntent
import app.pbbls.android.core.data.TabIntents
import app.pbbls.android.core.model.MomentDeleteChoice
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.RippleSummary
import app.pbbls.android.core.model.wrap.Strip
import app.pbbls.android.core.model.wrap.StripItem
import app.pbbls.android.features.path.strip.PathPage
import app.pbbls.android.features.path.wrap.WrapState
import app.pbbls.android.features.path.wrap.shown
import app.pbbls.android.testing.FakeClothPictures
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakePathStatsService
import app.pbbls.android.testing.FakePathWrapService
import app.pbbls.android.testing.FakeSoulsService
import app.pbbls.android.testing.FakeStonePictures
import app.pbbls.android.testing.MainDispatcherRule
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.fakeEmotionPaletteService
import app.pbbls.android.testing.inMemorySettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException
import java.time.OffsetDateTime

/**
 * The Path timeline's load, refresh, delete and cover contract (#849).
 *
 * None of this was reachable from a test before: the screen held all of it in
 * `remember` inside a composable that read five `Local…Service`s.
 */
class PathViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val now: OffsetDateTime = OffsetDateTime.now()

    /** Dated now: the pager opens on the current week. `createdAt` equals `happenedAt`. */
    private fun moment(
        id: String,
        happenedAt: OffsetDateTime = now,
    ): PathMoment = UiFixtures.pathMoment(id = id, name = "Moment $id", happenedAt = happenedAt)

    private fun viewModel(
        path: FakeMomentReadService = FakeMomentReadService(),
        stats: FakePathStatsService = FakePathStatsService(),
        writes: FakeMomentWriteService = FakeMomentWriteService(),
        focusRequests: PathFocusRequests = PathFocusRequests(),
        souls: FakeSoulsService = FakeSoulsService(),
        wraps: FakePathWrapService = FakePathWrapService(),
        display: DisplayPreferences = DisplayPreferences(inMemorySettings()),
        haptics: HapticsPreference = HapticsPreference(inMemorySettings()),
        pathPreferences: PathPreferences = PathPreferences(inMemorySettings()),
        tabIntents: TabIntents = TabIntents(),
        pathChanges: PathChanges = PathChanges(),
        seeds: PathSeeds = PathSeeds(),
        cloth: FakeClothPictures = FakeClothPictures(),
    ) = PathViewModel(
        path,
        stats,
        writes,
        focusRequests,
        souls,
        wraps,
        display,
        haptics,
        pathPreferences,
        tabIntents,
        pathChanges,
        mainDispatcherRule.dispatcher,
        snapAspect(),
        seeds,
        fakeEmotionPaletteService(),
        FakeStonePictures(),
        cloth,
    )

    /** Never reached from a ViewModel test: the ratio probe belongs to the cards. */
    private fun snapAspect(): SnapAspectCache {
        val scope = CoroutineScope(SupervisorJob())
        val provider =
            object : SignedUrlProviding {
                override suspend fun signedUrls(storagePrefix: String) = SnapUrls(original = "", thumb = "")
            }
        return SnapAspectCache(
            urls = SnapURLCache(provider, scope, nowMillis = { 0L }),
            scope = scope,
            decoder = SnapBoundsDecoder { null },
        )
    }

    // MARK: - Layout (#1813)

    @Test
    fun `the path reads the layout Settings chose`() =
        runTest {
            val preferences = PathPreferences(inMemorySettings())
            val viewModel = viewModel(pathPreferences = preferences)
            advanceUntilIdle()
            assertEquals(PathLayout.OPEN, viewModel.pathLayout)

            preferences.setLayout(PathLayout.RAIL)

            assertEquals(PathLayout.RAIL, viewModel.pathLayout)
        }

    // MARK: - Focus requests (R14)

    @Test
    fun `a focus request moves the timeline to that moment's week on the next load`() =
        runTest {
            val old = moment("old", happenedAt = now.minusWeeks(3))
            val focusRequests = PathFocusRequests()
            val viewModel = viewModel(path = FakeMomentReadService(path = listOf(moment("new"), old)), focusRequests = focusRequests)
            advanceUntilIdle()
            val before = viewModel.uiState.value as PathUiState.Content
            val oldWeek = before.entries.first { entry -> entry.moments.any { it.id == "old" } }.weekStart
            assertTrue("starts on the current week", before.focus != PathPage.Week(oldWeek))

            focusRequests.request("OLD")
            viewModel.onResumed()
            viewModel.onResumed()
            advanceUntilIdle()

            assertEquals(PathPage.Week(oldWeek), (viewModel.uiState.value as PathUiState.Content).focus)
            assertNull("the request is consumed", focusRequests.consume())
        }

    @Test
    fun `an unknown focus request keeps the current focus`() =
        runTest {
            val focusRequests = PathFocusRequests()
            val viewModel =
                viewModel(
                    path = FakeMomentReadService(path = listOf(moment("new"), moment("old", happenedAt = now.minusWeeks(3)))),
                    focusRequests = focusRequests,
                )
            advanceUntilIdle()
            val focused = (viewModel.uiState.value as PathUiState.Content).focus

            focusRequests.request("gone")
            viewModel.onResumed()
            viewModel.onResumed()
            advanceUntilIdle()

            assertEquals(focused, (viewModel.uiState.value as PathUiState.Content).focus)
        }

    // MARK: - A week from Home (#1383 D10)

    @Test
    fun `a week posted from Home focuses that week on the next resume, once`() =
        runTest {
            val old = moment("old", happenedAt = now.minusWeeks(3))
            val tabIntents = TabIntents()
            val viewModel = viewModel(path = FakeMomentReadService(path = listOf(moment("new"), old)), tabIntents = tabIntents)
            viewModel.onResumed()
            advanceUntilIdle()
            val before = viewModel.uiState.value as PathUiState.Content
            val oldWeek = weekOf(old)
            assertTrue("starts on the current week", before.focus != PathPage.Week(oldWeek))

            tabIntents.post(TabIntent.FocusWeek(oldWeek))
            viewModel.onResumed()
            advanceUntilIdle()

            assertEquals(PathPage.Week(oldWeek), (viewModel.uiState.value as PathUiState.Content).focus)
            assertNull("the intent is consumed", tabIntents.pending.value)

            viewModel.onFocus(before.focus)
            viewModel.onResumed()
            advanceUntilIdle()
            assertEquals("a later resume does not focus it again", before.focus, (viewModel.uiState.value as PathUiState.Content).focus)
        }

    @Test
    fun `a Path opened by a week tap lands on that week once its first load is in`() =
        runTest {
            val old = moment("old", happenedAt = now.minusWeeks(3))
            val tabIntents = TabIntents()
            tabIntents.post(TabIntent.FocusWeek(weekOf(old)))
            val viewModel = viewModel(path = FakeMomentReadService(path = listOf(moment("new"), old)), tabIntents = tabIntents)

            viewModel.onResumed()
            advanceUntilIdle()

            assertEquals(PathPage.Week(weekOf(old)), (viewModel.uiState.value as PathUiState.Content).focus)
            assertNull(tabIntents.pending.value)
        }

    @Test
    fun `an intent for another tab is left for it`() =
        runTest {
            val tabIntents = TabIntents()
            val viewModel = viewModel(path = FakeMomentReadService(path = listOf(moment("new"))), tabIntents = tabIntents)
            tabIntents.post(TabIntent.CreateSoul)

            viewModel.onResumed()
            advanceUntilIdle()

            assertEquals(TabIntent.CreateSoul, tabIntents.pending.value)
        }

    // MARK: - Returning from a pushed screen

    /**
     * `PathScreen` kept its pebbles in `remember`, so pushing Profile and popping
     * back rebuilt it and re-ran the fetch. The ViewModel is scoped to the
     * `NavBackStackEntry`, which survives that round trip — so without the resume
     * hook, a pebble edited from a pushed screen stayed stale on the timeline.
     * (Deferred from PR #896, where the souls and collections lists got the same
     * treatment.)
     */
    @Test
    fun `returning to the timeline re-reads it`() =
        runTest {
            val path = FakeMomentReadService(path = listOf(moment("p1")))
            val viewModel = viewModel(path = path)
            advanceUntilIdle()
            val loadsAfterInit = path.loadPathCount

            // First resume: the screen just opened, `init` already loaded.
            viewModel.onResumed()
            advanceUntilIdle()
            assertEquals(loadsAfterInit, path.loadPathCount)

            // Second: back from Profile.
            viewModel.onResumed()
            advanceUntilIdle()
            assertEquals(loadsAfterInit + 1, path.loadPathCount)
        }

    /** The refresh is silent — it must not blank the timeline to a spinner. */
    @Test
    fun `returning does not flash the spinner`() =
        runTest {
            val viewModel = viewModel(path = FakeMomentReadService(path = listOf(moment("p1"))))
            advanceUntilIdle()
            viewModel.onResumed()

            viewModel.onResumed()
            assertTrue(viewModel.uiState.value is PathUiState.Content)
        }

    // MARK: - Load

    @Test
    fun `starts Loading and resolves to Content`() =
        runTest {
            val viewModel = viewModel(FakeMomentReadService(path = listOf(moment("a"))))
            assertEquals(PathUiState.Loading, viewModel.uiState.value)

            advanceUntilIdle()

            val state = viewModel.uiState.value as PathUiState.Content
            assertTrue(state.entries.any { entry -> entry.moments.any { it.id == "a" } })
        }

    @Test
    fun `a failed first load becomes Error`() =
        runTest {
            val path = FakeMomentReadService()
            path.failNext = IOException("offline")
            val viewModel = viewModel(path)
            advanceUntilIdle()

            assertEquals(R.string.path_load_error, (viewModel.uiState.value as PathUiState.Error).messageRes)
        }

    @Test
    fun `retry recovers from a failed first load`() =
        runTest {
            val path = FakeMomentReadService(path = listOf(moment("a")))
            path.failNext = IOException("offline")
            val viewModel = viewModel(path)
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value is PathUiState.Error)

            viewModel.retry()
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value is PathUiState.Content)
        }

    /**
     * The regression the split between [PathViewModel.retry] and
     * [PathViewModel.reload] exists for: a background refresh that loses the
     * network must not replace a timeline the user is looking at with an error
     * screen.
     */
    @Test
    fun `a failed reload keeps the timeline that is already up`() =
        runTest {
            val path = FakeMomentReadService(path = listOf(moment("a")))
            val viewModel = viewModel(path)
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value is PathUiState.Content)

            path.failNext = IOException("offline")
            viewModel.reload()
            advanceUntilIdle()

            val state = viewModel.uiState.value as PathUiState.Content
            assertTrue(state.entries.any { entry -> entry.moments.any { it.id == "a" } })
        }

    /** Rotation, as far as a JVM test carries it: no refetch on re-read. */
    @Test
    fun `reading the state again does not refetch`() =
        runTest {
            val path = FakeMomentReadService(path = listOf(moment("a")))
            val viewModel = viewModel(path)
            advanceUntilIdle()

            repeat(5) { viewModel.uiState.value }

            assertEquals(1, path.loadPathCount)
        }

    // MARK: - Souls

    @Test
    fun `content carries the souls by id`() =
        runTest {
            val souls = FakeSoulsService(souls = listOf(UiFixtures.soul(id = "s1", name = "Ana"), UiFixtures.soul(id = "s2", name = "Bo")))
            val viewModel = viewModel(souls = souls)
            advanceUntilIdle()

            val state = viewModel.uiState.value as PathUiState.Content
            assertEquals(setOf("s1", "s2"), state.soulsById.keys)
            assertEquals("Ana", state.soulsById["s1"]?.name)
        }

    @Test
    fun `a souls failure leaves an empty map, not an error`() =
        runTest {
            val souls = FakeSoulsService()
            souls.failNext = IllegalStateException("souls down")
            val viewModel = viewModel(path = FakeMomentReadService(path = listOf(moment("a"))), souls = souls)
            advanceUntilIdle()

            val state = viewModel.uiState.value as PathUiState.Content
            assertTrue(state.soulsById.isEmpty())
            assertTrue(state.entries.any { entry -> entry.moments.any { it.id == "a" } })
        }

    // MARK: - Stats and the local active-today override

    @Test
    fun `loads stats alongside the timeline`() =
        runTest {
            val stats = FakePathStatsService()
            viewModel(stats = stats)
            advanceUntilIdle()

            assertEquals(1, stats.loadCount)
        }

    /**
     * The server compares `active_today` against UTC `current_date`. A user past
     * local midnight with no pebble today must not be told they were active.
     */
    @Test
    fun `ripple recomputes active_today against the device day`() =
        runTest {
            val stats =
                FakePathStatsService(
                    ripple = RippleSummary(rippleLevel = 3, pebbles28d = 7, activeToday = true),
                )
            val path = FakeMomentReadService(path = listOf(moment("old", happenedAt = now.minusDays(3))))
            val viewModel = viewModel(path, stats)
            advanceUntilIdle()

            val state = viewModel.uiState.value as PathUiState.Content
            assertFalse("no pebble created today, so active_today must be false", state.ripple!!.activeToday)
        }

    @Test
    fun `ripple keeps active_today when a pebble was created today`() =
        runTest {
            val stats =
                FakePathStatsService(
                    ripple = RippleSummary(rippleLevel = 3, pebbles28d = 7, activeToday = false),
                )
            val viewModel = viewModel(FakeMomentReadService(path = listOf(moment("today"))), stats)
            advanceUntilIdle()

            val state = viewModel.uiState.value as PathUiState.Content
            assertTrue(state.ripple!!.activeToday)
        }

    /**
     * The `snapshotFlow` bridge, which the other stats tests do *not* cover:
     * they would pass off the synchronous read inside `publish()`. This one
     * changes the shared service after the load has settled, the way the glyph
     * picker's `applyKarmaBalance` does while Path is underneath it, and asserts
     * the timeline's state follows.
     *
     * `Snapshot.sendApplyNotifications()` is explicit here because nothing else
     * drives it off device — in the app the Recomposer's frame clock does.
     */
    @Test
    fun `a karma change on the shared stats service reaches the state`() =
        runTest {
            val stats = FakePathStatsService(karma = 10)
            val viewModel = viewModel(stats = stats)
            advanceUntilIdle()
            assertEquals(10, (viewModel.uiState.value as PathUiState.Content).karma)

            stats.applyKarmaBalance(42)
            Snapshot.sendApplyNotifications()
            advanceUntilIdle()

            assertEquals(42, (viewModel.uiState.value as PathUiState.Content).karma)
        }

    @Test
    fun `no server ripple means no ripple at all`() =
        runTest {
            val viewModel = viewModel()
            advanceUntilIdle()

            assertNull((viewModel.uiState.value as PathUiState.Content).ripple)
        }

    @Test
    fun `an uncompleted moment is on the timeline`() =
        runTest {
            val path =
                FakeMomentReadService(
                    path = listOf(UiFixtures.pathMoment(id = "bare", name = null, happenedAt = now, pebble = null, firstSnapPath = "u/s")),
                )
            val viewModel = viewModel(path)
            advanceUntilIdle()

            val content = viewModel.uiState.value as PathUiState.Content
            assertEquals(listOf("bare"), content.entries.flatMap { it.moments }.map { it.id })
        }

    /** A moment captured today without its pebble is not activity yet (A-13). */
    @Test
    fun `ripple counts today only for a completed moment created today`() =
        runTest {
            val stats = FakePathStatsService(ripple = RippleSummary(rippleLevel = 1, pebbles28d = 1, activeToday = true))
            val path = FakeMomentReadService(path = listOf(UiFixtures.pathMoment(happenedAt = now, pebble = null)))
            val viewModel = viewModel(path, stats)
            advanceUntilIdle()

            assertEquals(false, (viewModel.uiState.value as PathUiState.Content).ripple?.activeToday)
        }

    // MARK: - Delete

    @Test
    fun `confirming a delete removes the moment and reloads`() =
        runTest {
            val path = FakeMomentReadService(path = listOf(moment("a")))
            val writes = FakeMomentWriteService()
            val viewModel = viewModel(path, writes = writes)
            advanceUntilIdle()

            viewModel.requestDelete(moment("a"))
            assertEquals(
                "a",
                viewModel.covers.value.pendingDeletion
                    ?.id,
            )

            path.path = emptyList()
            viewModel.confirmDelete(MomentDeleteChoice.MOMENT)
            advanceUntilIdle()

            assertEquals(listOf("a"), writes.deletedMoments)
            assertNull(viewModel.covers.value.pendingDeletion)
            val state = viewModel.uiState.value as PathUiState.Content
            assertTrue(state.entries.all { it.moments.isEmpty() })
        }

    @Test
    fun `a failed delete surfaces the error dialog`() =
        runTest {
            val writes = FakeMomentWriteService()
            writes.failNext = IOException("offline")
            val viewModel = viewModel(writes = writes)
            advanceUntilIdle()

            viewModel.requestDelete(moment("a"))
            viewModel.confirmDelete(MomentDeleteChoice.MOMENT)
            advanceUntilIdle()

            assertTrue(viewModel.covers.value.didDeleteFail)

            viewModel.dismissDeleteError()
            assertFalse(viewModel.covers.value.didDeleteFail)
        }

    @Test
    fun `cancelling a delete writes nothing`() =
        runTest {
            val writes = FakeMomentWriteService()
            val viewModel = viewModel(writes = writes)
            advanceUntilIdle()

            viewModel.requestDelete(moment("a"))
            viewModel.cancelDelete()
            advanceUntilIdle()

            assertTrue(writes.deletedMoments.isEmpty())
            assertNull(viewModel.covers.value.pendingDeletion)
        }

    /** R8: "Delete the pebble, keep the moment" sends the PEBBLE id to `delete_pebble`. */
    @Test
    fun `deleting only the pebble keeps the moment`() =
        runTest {
            val target = UiFixtures.pathMoment(id = "m-1", happenedAt = now, pebble = UiFixtures.pathPebble(id = "p-1"))
            val path = FakeMomentReadService(path = listOf(target))
            val writes = FakeMomentWriteService()
            val viewModel = viewModel(path, writes = writes)
            advanceUntilIdle()
            val loadsBefore = path.loadPathCount

            viewModel.requestDelete(target)
            viewModel.confirmDelete(MomentDeleteChoice.PEBBLE_ONLY)
            advanceUntilIdle()

            assertEquals(listOf("p-1"), writes.deletedPebbles)
            assertTrue(writes.deletedMoments.isEmpty())
            assertEquals(loadsBefore + 1, path.loadPathCount)
        }

    @Test
    fun `deleting the moment deletes the moment`() =
        runTest {
            val target = UiFixtures.pathMoment(id = "m-1", happenedAt = now)
            val path = FakeMomentReadService(path = listOf(target))
            val writes = FakeMomentWriteService()
            val viewModel = viewModel(path, writes = writes)
            advanceUntilIdle()

            viewModel.requestDelete(target)
            viewModel.confirmDelete(MomentDeleteChoice.MOMENT)
            advanceUntilIdle()

            assertEquals(listOf("m-1"), writes.deletedMoments)
            assertTrue(writes.deletedPebbles.isEmpty())
        }

    // MARK: - The strip (#1207)

    @Test
    fun `the strip loads with the feed, in the device zone, and its months become pages`() =
        runTest {
            val month = java.time.YearMonth.from(now.toLocalDate().minusMonths(1))
            val wraps = FakePathWrapService(strip = Strip(listOf(StripItem.Month(month, 3))))
            val viewModel = viewModel(path = FakeMomentReadService(path = listOf(moment("a"))), wraps = wraps)
            advanceUntilIdle()

            val state = viewModel.uiState.value as PathUiState.Content
            assertEquals(1, wraps.stripCount)
            assertEquals(java.time.ZoneId.systemDefault(), wraps.lastZone)
            assertTrue(PathPage.Month(month) in state.pages)
            assertTrue("the feed's week still has its page", state.pages.any { it is PathPage.Week })

            viewModel.onFocus(PathPage.Month(month))
            assertEquals(PathPage.Month(month), (viewModel.uiState.value as PathUiState.Content).focus)
        }

    @Test
    fun `a month's page asks for the cloth's programs as it opens, before its wrap has come`() =
        runTest {
            val month = java.time.YearMonth.from(now.toLocalDate().minusMonths(1))
            val wraps = FakePathWrapService(strip = Strip(listOf(StripItem.Month(month, 3))))
            val cloth = FakeClothPictures()
            val viewModel = viewModel(path = FakeMomentReadService(path = listOf(moment("a"))), wraps = wraps, cloth = cloth)
            advanceUntilIdle()
            assertEquals("a week's page asks for none", 0, cloth.prepareCount)

            viewModel.onFocus(PathPage.Month(month))

            assertEquals(1, cloth.prepareCount)
        }

    @Test
    fun `a failed strip leaves the timeline on the feed's weeks, and a failed refresh keeps the last strip`() =
        runTest {
            val month = java.time.YearMonth.from(now.toLocalDate().minusMonths(1))
            val wraps = FakePathWrapService(strip = Strip(listOf(StripItem.Month(month, 3))))
            wraps.failNext = IOException("offline")
            val viewModel = viewModel(path = FakeMomentReadService(path = listOf(moment("a"))), wraps = wraps)
            advanceUntilIdle()

            val first = viewModel.uiState.value as PathUiState.Content
            assertNull(first.strip)
            assertEquals(listOf(PathPage.Week(first.entries.single().weekStart)), first.pages)

            viewModel.reload()
            advanceUntilIdle()
            wraps.failNext = IOException("offline again")
            viewModel.reload()
            advanceUntilIdle()

            assertTrue(PathPage.Month(month) in (viewModel.uiState.value as PathUiState.Content).pages)
        }

    // MARK: - Week wraps (#1207, spec §7.1)

    private fun weekOf(moment: PathMoment) =
        WeekRollBuilder.weekStart(moment.happenedAt.atZoneSameInstant(java.time.ZoneId.systemDefault()).toLocalDate())

    @Test
    fun `the focused week's wrap and its neighbours' load once, and a write marks them stale behind the wrap`() =
        runTest {
            val current = moment("now")
            val old = moment("old", happenedAt = now.minusWeeks(1))
            val wraps = FakePathWrapService()
            wraps.weeks[weekOf(current)] = FakePathWrapService.emptyWeek(weekOf(current)).copy(pebbles = 4)
            val viewModel = viewModel(path = FakeMomentReadService(path = listOf(current, old)), wraps = wraps)
            advanceUntilIdle()

            val state = viewModel.uiState.value as PathUiState.Content
            assertEquals(setOf(weekOf(current), weekOf(old)), wraps.weekCalls.toSet())
            assertEquals(4, (state.weekWraps.getValue(weekOf(current)) as WrapState.Ready).value.pebbles)

            // Moving between loaded weeks fetches nothing again.
            viewModel.onFocus(PathPage.Week(weekOf(old)))
            advanceUntilIdle()
            assertEquals(2, wraps.weekCalls.size)

            // A write reloads: the wraps are refetched, and stay shown meanwhile.
            wraps.weeks[weekOf(current)] = FakePathWrapService.emptyWeek(weekOf(current)).copy(pebbles = 5)
            viewModel.reload()
            advanceUntilIdle()
            assertEquals(4, wraps.weekCalls.size)
            assertEquals(
                5,
                (viewModel.uiState.value as PathUiState.Content)
                    .weekWraps
                    .getValue(weekOf(current))
                    .shown
                    ?.pebbles,
            )
        }

    @Test
    fun `a failed wrap keeps the last good one, and the next focus retries`() =
        runTest {
            val current = moment("now")
            // Another week to focus and come back from: a focus only moves to a page the Path holds.
            val old = moment("old", happenedAt = now.minusWeeks(9))
            val wraps = FakePathWrapService()
            wraps.weeks[weekOf(current)] = FakePathWrapService.emptyWeek(weekOf(current)).copy(pebbles = 4)
            val viewModel = viewModel(path = FakeMomentReadService(path = listOf(current, old)), wraps = wraps)
            advanceUntilIdle()

            wraps.failNextWeek = IOException("offline")
            viewModel.reload()
            advanceUntilIdle()
            val failed = (viewModel.uiState.value as PathUiState.Content).weekWraps.getValue(weekOf(current))
            assertTrue(failed is WrapState.Failed)
            assertEquals(4, failed.shown?.pebbles)

            viewModel.onFocus(PathPage.Week(weekOf(old)))
            viewModel.onFocus(PathPage.Week(weekOf(current)))
            advanceUntilIdle()
            assertTrue((viewModel.uiState.value as PathUiState.Content).weekWraps.getValue(weekOf(current)) is WrapState.Ready)
        }

    @Test
    fun `a focus on a week the path doesn't hold leaves the focus where it was`() =
        runTest {
            val current = moment("now")
            val wraps = FakePathWrapService()
            val viewModel = viewModel(path = FakeMomentReadService(path = listOf(current)), wraps = wraps)
            advanceUntilIdle()
            val before = viewModel.uiState.value as PathUiState.Content
            // An empty past week is a spacer in the strip, not a page: a month card's column still names it.
            val absent = PathPage.Week(weekOf(current).minusWeeks(9))
            assertFalse(absent in before.pages)

            viewModel.onFocus(absent)
            advanceUntilIdle()

            assertEquals(before.focus, (viewModel.uiState.value as PathUiState.Content).focus)
            assertFalse("no wrap is fetched for it", absent.weekStart in wraps.weekCalls)
        }

    @Test
    fun `a week opens on the device's copy, stale, and an offline start keeps the kept strip`() =
        runTest {
            val current = moment("now")
            val month = java.time.YearMonth.from(now.toLocalDate().minusMonths(1))
            val wraps = FakePathWrapService()
            wraps.keptStrip = Strip(listOf(StripItem.Month(month, 3)))
            wraps.keptWeeks[weekOf(current)] = FakePathWrapService.emptyWeek(weekOf(current)).copy(pebbles = 7)
            wraps.failNext = IOException("offline")
            wraps.failNextWeek = IOException("offline")
            val viewModel = viewModel(path = FakeMomentReadService(path = listOf(current)), wraps = wraps)
            advanceUntilIdle()

            val state = viewModel.uiState.value as PathUiState.Content
            assertTrue("the kept strip's month is a page", PathPage.Month(month) in state.pages)
            val week = state.weekWraps.getValue(weekOf(current))
            assertTrue("a failed fetch keeps the kept copy on screen", week is WrapState.Failed)
            assertEquals(7, week.shown?.pebbles)
        }

    // MARK: - Month pages and the day view (#1207, D6, D9)

    @Test
    fun `a focused month loads its wrap, and the day view is remembered`() =
        runTest {
            val current = moment("now")
            val month = java.time.YearMonth.from(now.toLocalDate().minusMonths(1))
            val monthWrap =
                app.pbbls.android.core.model.wrap.MonthWrap(
                    month,
                    month.lengthOfMonth(),
                    month.atDay(1).dayOfWeek,
                    4,
                    1,
                    emptyList(),
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                )
            val wraps = FakePathWrapService(strip = Strip(listOf(StripItem.Month(month, 4))), months = mutableMapOf(month to monthWrap))
            val display = DisplayPreferences(inMemorySettings())
            val viewModel = viewModel(path = FakeMomentReadService(path = listOf(current)), wraps = wraps, display = display)
            advanceUntilIdle()

            viewModel.onFocus(PathPage.Month(month))
            advanceUntilIdle()
            val state = viewModel.uiState.value as PathUiState.Content
            assertEquals(
                4,
                state.monthWraps
                    .getValue(month)
                    .shown
                    ?.pebbles,
            )
            assertEquals(DayView.CIRCLE, state.dayView)

            viewModel.onDayView(DayView.CALENDAR)
            assertEquals(DayView.CALENDAR, (viewModel.uiState.value as PathUiState.Content).dayView)
            assertEquals(DayView.CALENDAR, display.dayView)
        }

    @Test
    fun `the Path reads Pebbles' haptics switch at each ask`() {
        val haptics = HapticsPreference(inMemorySettings())
        val viewModel = viewModel(haptics = haptics)
        assertTrue(viewModel.hapticsOn)
        // Switched off in Settings while the Path lives: its next vibration asks and hears off.
        haptics.setOn(false)
        assertFalse(viewModel.hapticsOn)
    }

    @Test
    fun `a pressed moment is handed to the page it opens`() {
        val seeds = PathSeeds()
        val pressed = moment("m-1")

        viewModel(seeds = seeds).seed(pressed)

        assertEquals(pressed, seeds.take("m-1"))
    }
}
