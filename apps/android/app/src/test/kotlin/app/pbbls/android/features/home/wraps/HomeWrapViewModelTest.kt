package app.pbbls.android.features.home.wraps

import app.pbbls.android.R
import app.pbbls.android.core.data.DisplayPreferences
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.HomeShortcutsPreference
import app.pbbls.android.core.data.LandedMoments
import app.pbbls.android.core.data.TabIntent
import app.pbbls.android.core.data.TabIntents
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.home.HomeWrapMonth
import app.pbbls.android.core.model.wrap.MonthWrap
import app.pbbls.android.core.model.wrap.MonthWrapDto
import app.pbbls.android.core.model.wrap.WrapJson
import app.pbbls.android.core.model.wrap.toModel
import app.pbbls.android.features.home.HomeSection
import app.pbbls.android.features.home.HomeViewModel
import app.pbbls.android.testing.EmotionRows
import app.pbbls.android.testing.FakeAchievementsService
import app.pbbls.android.testing.FakeClothPictures
import app.pbbls.android.testing.FakeHomeService
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakePathWrapService
import app.pbbls.android.testing.MainDispatcherRule
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.fakeEmotionPaletteService
import app.pbbls.android.testing.inMemorySettings
import app.pbbls.android.testing.recordEffects
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.YearMonth

/** The wrap sheet (#1383 D12; iOS `HomeWrapSheet`): the month's state, the unfold, the page, the week tap. */
class HomeWrapViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val october = YearMonth.of(2026, 10)
    private val revealedAt = Instant.parse("2026-11-01T09:00:00Z")
    private val folded = HomeWrapMonth(october, count = 23, revealedAt = null, cover = null)

    private val home = FakeHomeService(months = listOf(folded), revealedAt = revealedAt)
    private val wraps = FakePathWrapService()
    private val tabIntents = TabIntents()
    private val settings = inMemorySettings()

    private val reads = FakeMomentReadService()
    private val cloth = FakeClothPictures()
    private val emotions = EmotionRows("joy")
    private val palettes = fakeEmotionPaletteService(emotions.engine)

    private fun viewModel() =
        HomeWrapViewModel(home, wraps, tabIntents, DisplayPreferences(settings), HapticsPreference(settings), reads, cloth, palettes)

    /** The server's own month, moved to October. */
    private fun octoberWrap(): MonthWrap =
        WrapJson
            .decodeFromString<MonthWrapDto>(requireNotNull(javaClass.getResource("/month-full.json")).readText())
            .toModel()
            .copy(month = october)

    @Test
    fun `a folded month opens folded`() =
        runTest {
            val viewModel = viewModel()

            viewModel.start(october)
            assertEquals(HomeWrapUiState.Loading, viewModel.uiState.value)
            advanceUntilIdle()

            assertEquals(HomeWrapUiState.Folded(folded), viewModel.uiState.value)
            assertTrue("a folded month reads no page", wraps.monthCalls.isEmpty())
        }

    @Test
    fun `a revealed month opens on its page`() =
        runTest {
            home.months = listOf(folded.copy(revealedAt = revealedAt))
            wraps.months[october] = octoberWrap()
            val viewModel = viewModel()

            viewModel.start(october)
            advanceUntilIdle()

            assertEquals(
                HomeWrapUiState.Revealed(folded.copy(revealedAt = revealedAt), HomeSection.Ready(octoberWrap()), moments = emptyMap()),
                viewModel.uiState.value,
            )
        }

    @Test
    fun `unfold flips the sheet to the page, and Home's card on its next read`() =
        runTest {
            wraps.months[october] = octoberWrap()
            val sheet = viewModel()
            val homeViewModel =
                HomeViewModel(
                    home,
                    wraps,
                    tabIntents,
                    HomeShortcutsPreference(settings),
                    HapticsPreference(settings),
                    FakeAchievementsService(),
                    FakeMomentReadService(),
                    LandedMoments(),
                )
            homeViewModel.onResumed()
            sheet.start(october)
            advanceUntilIdle()

            sheet.unfold()
            advanceUntilIdle()

            assertEquals(listOf(october), home.reveals)
            val state = sheet.uiState.value
            assertTrue("the sheet is revealed: $state", state is HomeWrapUiState.Revealed)
            assertEquals(HomeSection.Ready(octoberWrap()), (state as HomeWrapUiState.Revealed).deck)

            // Home's card follows through the server, on the resume after the sheet.
            homeViewModel.onResumed()
            advanceUntilIdle()
            val card = (homeViewModel.uiState.value.wraps as HomeSection.Ready).value.months.single()
            assertFalse("Home's card is unfolded", card.isFolded)
        }

    @Test
    fun `a failed unfold keeps the month folded and says so`() =
        runTest {
            home.failNextReveal = RuntimeException("offline")
            val viewModel = viewModel()
            viewModel.start(october)
            advanceUntilIdle()

            viewModel.unfold()
            assertEquals(HomeWrapUiState.Folded(folded, Unfold.RUNNING), viewModel.uiState.value)
            advanceUntilIdle()

            assertEquals(HomeWrapUiState.Folded(folded, Unfold.FAILED), viewModel.uiState.value)

            // A second try goes through.
            viewModel.unfold()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value is HomeWrapUiState.Revealed)
        }

    @Test
    fun `a failed read of the months shows the error, and Try again reads them back`() =
        runTest {
            home.failNextWraps = RuntimeException("offline")
            val viewModel = viewModel()
            viewModel.start(october)
            advanceUntilIdle()
            assertEquals(HomeWrapUiState.Error(R.string.home_wraps_error), viewModel.uiState.value)

            viewModel.retry()
            advanceUntilIdle()
            assertEquals(HomeWrapUiState.Folded(folded), viewModel.uiState.value)
        }

    @Test
    fun `a failed page with no copy says so, and Try again reads it back`() =
        runTest {
            home.months = listOf(folded.copy(revealedAt = revealedAt))
            val viewModel = viewModel()
            viewModel.start(october)
            advanceUntilIdle()
            assertEquals(HomeSection.Failed, (viewModel.uiState.value as HomeWrapUiState.Revealed).deck)

            wraps.months[october] = octoberWrap()
            viewModel.retry()
            advanceUntilIdle()
            assertEquals(HomeSection.Ready(octoberWrap()), (viewModel.uiState.value as HomeWrapUiState.Revealed).deck)
        }

    @Test
    fun `a month no longer among Home's closes the sheet`() =
        runTest {
            home.months = emptyList()
            val viewModel = viewModel()
            val effects = recordEffects(viewModel.effects)

            viewModel.start(october)
            advanceUntilIdle()

            assertEquals(listOf(HomeWrapEffect.Close), effects.values)
            effects.stop()
        }

    private fun revealed() {
        home.months = listOf(folded.copy(revealedAt = revealedAt))
        wraps.months[october] = octoberWrap()
    }

    private fun HomeWrapViewModel.shown() = uiState.value as HomeWrapUiState.Revealed

    @Test
    fun `the sheet asks for the programs and the month's moments as it opens, folded or not, a day more on each side`() =
        runTest {
            val viewModel = viewModel()

            viewModel.start(october)
            assertEquals("before anything has come", 1, cloth.prepareCount)
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value is HomeWrapUiState.Folded)
            assertEquals(listOf(Instant.parse("2026-09-30T00:00:00Z") to Instant.parse("2026-11-03T00:00:00Z")), reads.ranges)
        }

    @Test
    fun `the moments are kept by their id in lower case`() =
        runTest {
            revealed()
            val moment = UiFixtures.pathMoment(id = "ABCD-1", name = "a", happenedAt = OffsetDateTime.parse("2026-10-02T10:00:00Z"))
            reads.path = listOf(moment)
            val viewModel = viewModel()

            viewModel.start(october)
            advanceUntilIdle()

            assertEquals(mapOf("abcd-1" to moment), viewModel.shown().moments)
        }

    @Test
    fun `the page waits for the moments three seconds at most, and takes them when they come later`() =
        runTest {
            revealed()
            val gate = CompletableDeferred<Unit>()
            reads.rangeGate = gate
            reads.path = listOf(UiFixtures.pathMoment(id = "late", name = "a", happenedAt = OffsetDateTime.parse("2026-10-02T10:00:00Z")))
            val viewModel = viewModel()

            viewModel.start(october)
            runCurrent()
            assertEquals(HomeSection.Ready(octoberWrap()), viewModel.shown().deck)
            assertNull(viewModel.shown().moments)
            advanceTimeBy(2_999)
            runCurrent()
            assertNull(viewModel.shown().moments)
            advanceTimeBy(2)
            runCurrent()
            assertEquals(emptyMap<String, PathMoment>(), viewModel.shown().moments)

            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(setOf("late"), viewModel.shown().moments?.keys)
        }

    @Test
    fun `a failed read of the moments still shows the month`() =
        runTest {
            revealed()
            reads.failRange = RuntimeException("offline")
            val viewModel = viewModel()

            viewModel.start(october)
            runCurrent()

            assertEquals(HomeSection.Ready(octoberWrap()), viewModel.shown().deck)
            assertEquals(emptyMap<String, PathMoment>(), viewModel.shown().moments)
        }

    @Test
    fun `Try again reads the moments that failed too`() =
        runTest {
            revealed()
            home.failNextWraps = RuntimeException("offline")
            reads.failRange = RuntimeException("offline")
            reads.path = listOf(UiFixtures.pathMoment(id = "back", name = "a", happenedAt = OffsetDateTime.parse("2026-10-02T10:00:00Z")))
            val viewModel = viewModel()
            viewModel.start(october)
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value is HomeWrapUiState.Error)

            reads.failRange = null
            viewModel.retry()
            advanceUntilIdle()

            assertEquals(setOf("back"), viewModel.shown().moments?.keys)
        }

    @Test
    fun `Unfold reads the moments that failed too, and only those`() =
        runTest {
            wraps.months[october] = octoberWrap()
            reads.failRange = RuntimeException("offline")
            reads.path = listOf(UiFixtures.pathMoment(id = "back", name = "a", happenedAt = OffsetDateTime.parse("2026-10-02T10:00:00Z")))
            val viewModel = viewModel()
            viewModel.start(october)
            advanceUntilIdle()

            reads.failRange = null
            viewModel.unfold()
            advanceUntilIdle()
            assertEquals(setOf("back"), viewModel.shown().moments?.keys)
            assertEquals(2, reads.ranges.size)

            viewModel.retry()
            advanceUntilIdle()
            assertEquals("they are there", 2, reads.ranges.size)
        }

    @Test
    fun `the sheet loads the emotions the launch did not`() =
        runTest {
            viewModel().start(october)
            // The fake server answers on a thread of its own.
            withContext(Dispatchers.Default) { withTimeout(5_000) { while (!palettes.hasLoaded) delay(5) } }

            assertTrue(palettes.hasLoaded)
        }

    @Test
    fun `a week tap leaves the Path a focus on that week`() =
        runTest {
            val viewModel = viewModel()
            val monday = LocalDate.of(2026, 10, 12)

            viewModel.onWeek(monday)

            assertEquals(TabIntent.FocusWeek(monday), tabIntents.pending.value)
        }
}
