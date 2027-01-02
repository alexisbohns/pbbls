package app.pbbls.android.features.path

import android.app.Application
import androidx.compose.runtime.snapshots.Snapshot
import app.pbbls.android.core.data.DayTagStyle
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
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.features.path.objects.forms.ObjectGrainTiles
import app.pbbls.android.features.path.objects.logic.ObjectGrain
import app.pbbls.android.features.path.strip.PathPage
import app.pbbls.android.testing.FakeClothPictures
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakePathStatsService
import app.pbbls.android.testing.FakePathWrapService
import app.pbbls.android.testing.FakeSoulsService
import app.pbbls.android.testing.FakeStonePictures
import app.pbbls.android.testing.MainDispatcherRule
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.fakeEmotionPaletteService
import app.pbbls.android.testing.inMemorySettings
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.OffsetDateTime
import kotlin.coroutines.CoroutineContext

/** The Path makes, off the main thread, only the grain tiles the models on its weeks draw (Task 3). */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PathGrainWarmTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val now: OffsetDateTime = OffsetDateTime.now()

    @Before
    fun forget() = ObjectGrainTiles.forgetTiles()

    private fun viewModel(
        path: List<PathMoment>,
        defaultDispatcher: CoroutineDispatcher = mainDispatcherRule.dispatcher,
        tabIntents: TabIntents = TabIntents(),
        preferences: PathPreferences = PathPreferences(inMemorySettings()),
    ) = PathViewModel(
        FakeMomentReadService(path = path),
        FakePathStatsService(),
        FakeMomentWriteService(),
        PathFocusRequests(),
        FakeSoulsService(),
        FakePathWrapService(),
        DisplayPreferences(inMemorySettings()),
        HapticsPreference(inMemorySettings()),
        preferences,
        tabIntents,
        PathChanges(),
        defaultDispatcher,
        snapAspect(),
        PathSeeds(),
        fakeEmotionPaletteService(),
        FakeStonePictures(),
        FakeClothPictures(),
    )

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

    private fun classicCard(id: String): PathMoment {
        val base = UiFixtures.pathMoment(id = id, happenedAt = now, firstSnapPath = "u/$id")
        return base.copy(pebble = base.pebble?.copy(skin = "classic"))
    }

    @Test
    fun `a week with a bare moment makes the tiles its proposal draws`() =
        runTest {
            // No words, no voice, no photo: the proposal is a tag, which draws kraft, fibre and paper.
            val bare = UiFixtures.pathMoment(id = "bare", happenedAt = now, pebble = null)
            val viewModel = viewModel(listOf(bare))
            assertTrue("nothing is made before the week loads", ObjectGrainTiles.missing(setOf(ObjectGrain.KRAFT)).isNotEmpty())

            advanceUntilIdle()

            assertTrue(ObjectGrain.KRAFT in viewModel.objectGrains)
            assertEquals(emptyList<Any>(), ObjectGrainTiles.missing(setOf(ObjectGrain.KRAFT)))
            assertEquals(emptyList<Any>(), ObjectGrainTiles.missing(viewModel.objectGrains))
        }

    @Test
    fun `a week of classic photo cards makes on the rail only the fibre of their block`() =
        runTest {
            val preferences = PathPreferences(inMemorySettings()).apply { setLayout(PathLayout.RAIL) }
            val viewModel = viewModel(listOf(classicCard("a"), classicCard("b")), preferences = preferences)

            advanceUntilIdle()

            // No object draws a grain, but each of these pebbles' pages opens onto its block.
            assertEquals(emptySet<ObjectGrain>(), viewModel.objectGrains)
            assertEquals(emptyList<Any>(), ObjectGrainTiles.missing(setOf(ObjectGrain.FIBRE)))
            assertEquals(1, ObjectGrainTiles.memoCount)
        }

    @Test
    fun `the open Path also makes its day tag's tile, and a new style's as it is chosen`() =
        runTest {
            val preferences = PathPreferences(inMemorySettings())
            val viewModel = viewModel(listOf(classicCard("a")), preferences = preferences)

            advanceUntilIdle()

            // The open Path wears the embossed tape, and no moment here draws a grain of its own.
            assertEquals(emptySet<ObjectGrain>(), viewModel.objectGrains)
            assertEquals(emptyList<Any>(), ObjectGrainTiles.missing(setOf(ObjectGrain.PLASTIC)))
            assertEquals("and the block's fibre", 2, ObjectGrainTiles.memoCount)
            ObjectGrainTiles.forgetTiles()

            preferences.setDayTagStyle(DayTagStyle.MASKING)
            Snapshot.sendApplyNotifications()
            advanceUntilIdle()

            assertEquals(emptyList<Any>(), ObjectGrainTiles.missing(setOf(ObjectGrain.FIBRE)))
        }

    @Test
    fun `the rail makes a tag's tile only once the Path opens`() =
        runTest {
            val preferences = PathPreferences(inMemorySettings()).apply { setLayout(PathLayout.RAIL) }
            viewModel(listOf(classicCard("a")), preferences = preferences)
            advanceUntilIdle()
            assertTrue(ObjectGrainTiles.missing(setOf(ObjectGrain.PLASTIC)).isNotEmpty())

            preferences.setLayout(PathLayout.OPEN)
            Snapshot.sendApplyNotifications()
            advanceUntilIdle()

            assertEquals(emptyList<Any>(), ObjectGrainTiles.missing(setOf(ObjectGrain.PLASTIC)))
        }

    @Test
    fun `the first publish finds the tiles made`() =
        runTest {
            val bare = UiFixtures.pathMoment(id = "bare", happenedAt = now, pebble = null)
            val viewModel = viewModel(listOf(bare))
            val missingAtFirstContent = mutableListOf<Int>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.uiState.collect { state ->
                    if (state is PathUiState.Content && missingAtFirstContent.isEmpty()) {
                        missingAtFirstContent +=
                            ObjectGrainTiles.missing(setOf(ObjectGrain.KRAFT, ObjectGrain.FIBRE, ObjectGrain.PAPER)).size
                    }
                }
            }

            advanceUntilIdle()

            assertEquals("the weeks' tiles were made before the rows were shown", listOf(0), missingAtFirstContent)
        }

    /** The first content waits for the day tag's tile too, not only the models': the preferences' own warm-up may lag. */
    @Test
    fun `the first publish finds the day tag's tile made`() =
        runTest {
            val held = mutableListOf<Runnable>()
            val holding =
                object : CoroutineDispatcher() {
                    override fun dispatch(
                        context: CoroutineContext,
                        block: Runnable,
                    ) {
                        held += block
                    }
                }
            val viewModel = viewModel(listOf(classicCard("a")), defaultDispatcher = holding)
            runCurrent()
            assertEquals("the preferences' warm-up, then the load's", 2, held.size)

            // The load's alone: the preferences' warm-up stays held.
            held.last().run()
            runCurrent()

            assertTrue(viewModel.uiState.value is PathUiState.Content)
            assertEquals(emptyList<Any>(), ObjectGrainTiles.missing(setOf(ObjectGrain.PLASTIC)))
        }

    @Test
    fun `a warm-up that never ends still publishes`() =
        runTest {
            val bare = UiFixtures.pathMoment(id = "bare", happenedAt = now, pebble = null)
            // A dispatcher that never runs anything: the warm-up never starts, so it never ends.
            val stuck =
                object : CoroutineDispatcher() {
                    override fun dispatch(
                        context: CoroutineContext,
                        block: Runnable,
                    ) = Unit
                }
            val viewModel = viewModel(listOf(bare), defaultDispatcher = stuck)

            advanceUntilIdle()

            assertTrue(viewModel.uiState.value is PathUiState.Content)
        }

    @Test
    fun `a week asked from home while the first load waits for the tiles is not lost`() =
        runTest {
            val old = UiFixtures.pathMoment(id = "old", happenedAt = now.minusWeeks(3))
            val current = UiFixtures.pathMoment(id = "new", happenedAt = now)
            val stuck =
                object : CoroutineDispatcher() {
                    override fun dispatch(
                        context: CoroutineContext,
                        block: Runnable,
                    ) = Unit
                }
            val tabIntents = TabIntents()
            val viewModel = viewModel(listOf(current, old), defaultDispatcher = stuck, tabIntents = tabIntents)
            // The load is in, parked on the warm-up that never ends: nothing is on screen yet.
            runCurrent()
            assertTrue(viewModel.uiState.value is PathUiState.Loading)

            val oldWeek = WeekRollBuilder.weekStart(old.happenedAt.atZoneSameInstant(java.time.ZoneId.systemDefault()).toLocalDate())
            tabIntents.post(TabIntent.FocusWeek(oldWeek))
            viewModel.onResumed()
            advanceUntilIdle()

            assertEquals(PathPage.Week(oldWeek), (viewModel.uiState.value as PathUiState.Content).focus)
        }
}
