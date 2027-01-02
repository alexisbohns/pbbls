package app.pbbls.android.features.path

import androidx.compose.runtime.snapshots.Snapshot
import app.pbbls.android.core.common.stones.StoneMaterial
import app.pbbls.android.core.common.stones.StoneMaterial.LABRADORITE
import app.pbbls.android.core.common.stones.StoneMaterial.ONYX
import app.pbbls.android.core.common.stones.StoneMaterial.STARRY_OPAL
import app.pbbls.android.core.data.DisplayPreferences
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.PathPreferences
import app.pbbls.android.core.data.SignedUrlProviding
import app.pbbls.android.core.data.SnapAspectCache
import app.pbbls.android.core.data.SnapBoundsDecoder
import app.pbbls.android.core.data.SnapURLCache
import app.pbbls.android.core.data.SnapUrls
import app.pbbls.android.core.data.TabIntents
import app.pbbls.android.core.model.EmotionRef
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.Valence
import app.pbbls.android.testing.EmotionRows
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException
import java.time.OffsetDateTime
import kotlin.coroutines.CoroutineContext

/** The Path has the matters of the person's stones made ready, once it knows both the pebbles and the emotions. */
class PathStonePrepareTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val stones = FakeStonePictures()
    private val rows = EmotionRows("joy", "fear", "sadness")
    private val palettes = fakeEmotionPaletteService(rows.engine)

    private fun viewModel(
        path: FakeMomentReadService,
        changes: PathChanges = PathChanges(),
        defaultDispatcher: CoroutineDispatcher = mainDispatcherRule.dispatcher,
    ): PathViewModel {
        val scope = CoroutineScope(SupervisorJob())
        val provider =
            object : SignedUrlProviding {
                override suspend fun signedUrls(storagePrefix: String) = SnapUrls(original = "", thumb = "")
            }
        return PathViewModel(
            path,
            FakePathStatsService(),
            FakeMomentWriteService(),
            PathFocusRequests(),
            FakeSoulsService(),
            FakePathWrapService(),
            DisplayPreferences(inMemorySettings()),
            HapticsPreference(inMemorySettings()),
            PathPreferences(inMemorySettings()),
            TabIntents(),
            changes,
            defaultDispatcher,
            SnapAspectCache(SnapURLCache(provider, scope, nowMillis = { 0L }), scope, SnapBoundsDecoder { null }),
            PathSeeds(),
            palettes,
            stones,
            FakeClothPictures(),
        )
    }

    private fun moment(
        id: String,
        valence: Valence,
        main: String,
        second: String? = null,
        weeksAgo: Long = 0,
    ): PathMoment {
        val pebble = UiFixtures.pathPebble(id = "p-$id", valence = valence)
        return UiFixtures.pathMoment(
            id = id,
            happenedAt = OffsetDateTime.now().minusWeeks(weeksAgo),
            pebble = pebble.copy(emotion = emotion(main), secondaryEmotion = second?.let(::emotion)),
        )
    }

    private fun emotion(family: String) = EmotionRef(id = "emotion-$family", slug = family, name = family)

    private suspend fun TestScope.loadEmotions() {
        palettes.load()
        // The Path may be the one loading them.
        settle { !palettes.isLoading }
    }

    private val path =
        listOf(
            moment("a", Valence.HIGHLIGHT_MEDIUM, "joy"),
            moment("b", Valence.HIGHLIGHT_SMALL, "joy"),
            // Its second emotion makes it another stone.
            moment("c", Valence.HIGHLIGHT_LARGE, "joy", second = "fear", weeksAgo = 9),
            UiFixtures.pathMoment(id = "bare", happenedAt = OffsetDateTime.now(), pebble = null),
        )

    @Test
    fun `the moments first, then the emotions`() =
        runTest {
            rows.isUp = false
            viewModel(FakeMomentReadService(path = path))
            settle { rows.requests == 2 && !palettes.isLoading }
            assertEquals(emptyList<Set<StoneMaterial>>(), stones.prepared)

            rows.isUp = true
            loadEmotions()

            assertEquals(listOf(setOf(STARRY_OPAL, ONYX)), stones.prepared)
        }

    @Test
    fun `the emotions first, then the moments`() =
        runTest {
            loadEmotions()
            viewModel(FakeMomentReadService(path = path))
            advanceUntilIdle()
            assertEquals(listOf(setOf(STARRY_OPAL, ONYX)), stones.prepared)
        }

    @Test
    fun `a failed load of the emotions prepares nothing, a later one does`() =
        runTest {
            rows.isUp = false
            viewModel(FakeMomentReadService(path = path))
            // The Path's own two tries first: beside another load, how many it makes depends on who is faster.
            settle { rows.requests == 2 && !palettes.isLoading }
            loadEmotions()
            assertEquals(3, rows.requests)
            assertTrue(palettes.loadFailed)
            assertEquals(emptyList<Set<StoneMaterial>>(), stones.prepared)

            rows.isUp = true
            loadEmotions()

            assertEquals(listOf(setOf(STARRY_OPAL, ONYX)), stones.prepared)
        }

    /** The queue of the main thread runs while the load is waited for. */
    private suspend fun TestScope.settle(isSettled: () -> Boolean) {
        withContext(Dispatchers.Default) { withTimeout(10_000) { while (!isSettled()) delay(5) } }
        Snapshot.sendApplyNotifications()
        advanceUntilIdle()
    }

    @Test
    fun `a refresh of the Path loads the emotions that never loaded, without waiting for them`() =
        runTest {
            rows.isUp = false
            palettes.load()
            val read = FakeMomentReadService(path = path)
            val viewModel = viewModel(read)
            // As it starts, and once its moments are there.
            settle { rows.requests == 3 && !palettes.isLoading }
            assertTrue("their failure is not the Path's", viewModel.uiState.value is PathUiState.Content)
            assertTrue(palettes.loadFailed)

            rows.isUp = true
            viewModel.onResumed()
            assertEquals("the first resume loads nothing", 3, rows.requests)
            viewModel.onResumed()
            settle { palettes.hasLoaded && !palettes.isLoading }
            assertEquals(listOf(setOf(STARRY_OPAL, ONYX)), stones.prepared)

            viewModel.reload()
            advanceUntilIdle()
            assertEquals("once loaded, they are left alone", 4, rows.requests)
        }

    /** `RootScreen`'s own load, not over when the Path starts: the Path leaves it be, and must not count on it. */
    private suspend fun TestScope.launchLoadPending(): Job {
        rows.gate = CompletableDeferred()
        val launched = launch { palettes.load() }
        settle { rows.requests == 1 }
        return launched
    }

    private suspend fun TestScope.failLaunchLoad(launched: Job) {
        // That one alone: whoever asks next is answered.
        val held = checkNotNull(rows.gate)
        rows.gate = null
        held.complete(false)
        settle { launched.isCompleted }
    }

    @Test
    fun `the launch's load fails after the moments have arrived, and the Path asks again`() =
        runTest {
            val launched = launchLoadPending()
            val viewModel = viewModel(FakeMomentReadService(path = path))
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value is PathUiState.Content)
            assertEquals("one is under way", 1, rows.requests)

            failLaunchLoad(launched)
            settle { palettes.hasLoaded }

            assertEquals(2, rows.requests)
            assertEquals(listOf(setOf(STARRY_OPAL, ONYX)), stones.prepared)
        }

    @Test
    fun `the launch's load fails before the moments arrive, and the Path asks again`() =
        runTest {
            val launched = launchLoadPending()
            val read = FakeMomentReadService(path = path).apply { pathGate = CompletableDeferred() }
            viewModel(read)
            advanceUntilIdle()

            failLaunchLoad(launched)
            assertEquals("the moments are not there", 1, rows.requests)
            read.pathGate?.complete(Unit)
            settle { palettes.hasLoaded }

            assertEquals(2, rows.requests)
            assertEquals(listOf(setOf(STARRY_OPAL, ONYX)), stones.prepared)
        }

    @Test
    fun `offline, the Path does not ask for the emotions for ever`() =
        runTest {
            rows.isUp = false
            viewModel(FakeMomentReadService().apply { failPath = IOException("offline") })
            settle { rows.requests == 1 && !palettes.isLoading }
            assertStill(1)
        }

    @Test
    fun `the moments there and the emotions down, the Path asks once more and stops`() =
        runTest {
            rows.isUp = false
            viewModel(FakeMomentReadService(path = path))
            settle { rows.requests == 2 && !palettes.isLoading }
            assertStill(2)
        }

    /** Long enough for another request to leave, on the client's own threads. */
    private suspend fun TestScope.assertStill(requests: Int) {
        withContext(Dispatchers.Default) { delay(300) }
        settle { !palettes.isLoading }
        assertEquals(requests, rows.requests)
        assertTrue(palettes.loadFailed)
    }

    @Test
    fun `a refresh with the same matters says nothing, one that brings another does`() =
        runTest {
            loadEmotions()
            val read = FakeMomentReadService(path = path)
            val viewModel = viewModel(read)
            advanceUntilIdle()

            read.path = path + moment("d", Valence.HIGHLIGHT_SMALL, "joy")
            viewModel.reload()
            advanceUntilIdle()
            assertEquals(1, stones.prepared.size)

            read.path = path + moment("e", Valence.LOWLIGHT_SMALL, "sadness")
            viewModel.reload()
            advanceUntilIdle()
            assertEquals(listOf(setOf(STARRY_OPAL, ONYX), setOf(STARRY_OPAL, ONYX, LABRADORITE)), stones.prepared)
        }

    @Test
    fun `a Path with no pebble prepares nothing`() =
        runTest {
            loadEmotions()
            viewModel(FakeMomentReadService(path = path.filter { it.pebble == null }))
            advanceUntilIdle()
            assertEquals(emptyList<Set<StoneMaterial>>(), stones.prepared)
        }

    /** The other thread never answers: the matters wait, the Path does not. */
    @Test
    fun `the Path waits for none of it`() =
        runTest {
            loadEmotions()
            val stuck =
                object : CoroutineDispatcher() {
                    override fun dispatch(
                        context: CoroutineContext,
                        block: Runnable,
                    ) = Unit
                }
            val viewModel = viewModel(FakeMomentReadService(path = path), defaultDispatcher = stuck)
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value is PathUiState.Content)
            assertEquals(emptyList<Set<StoneMaterial>>(), stones.prepared)
        }
}
