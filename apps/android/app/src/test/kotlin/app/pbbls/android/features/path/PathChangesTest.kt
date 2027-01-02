package app.pbbls.android.features.path

import app.pbbls.android.core.data.DisplayPreferences
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.MomentReadServicing
import app.pbbls.android.core.data.PathPreferences
import app.pbbls.android.core.data.SignedUrlProviding
import app.pbbls.android.core.data.SnapAspectCache
import app.pbbls.android.core.data.SnapBoundsDecoder
import app.pbbls.android.core.data.SnapURLCache
import app.pbbls.android.core.data.SnapUrls
import app.pbbls.android.core.data.TabIntents
import app.pbbls.android.core.model.PathMoment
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.OffsetDateTime

/** The Path hears what the opened page changed: one `PathChanges`, shared (Task 3b). */
class PathChangesTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val now: OffsetDateTime = OffsetDateTime.now()

    private fun moment(
        id: String,
        skin: String? = null,
        withPebble: Boolean = true,
    ): PathMoment {
        val base = UiFixtures.pathMoment(id = id, name = "Moment $id", happenedAt = now)
        return if (withPebble) base.copy(pebble = base.pebble?.copy(skin = skin)) else base.copy(pebble = null)
    }

    private fun viewModel(
        read: MomentReadServicing,
        changes: PathChanges,
        stats: FakePathStatsService = FakePathStatsService(),
    ): PathViewModel {
        val scope = CoroutineScope(SupervisorJob())
        val provider =
            object : SignedUrlProviding {
                override suspend fun signedUrls(storagePrefix: String) = SnapUrls(original = "", thumb = "")
            }
        return PathViewModel(
            read,
            stats,
            FakeMomentWriteService(),
            PathFocusRequests(),
            FakeSoulsService(),
            FakePathWrapService(),
            DisplayPreferences(inMemorySettings()),
            HapticsPreference(inMemorySettings()),
            PathPreferences(inMemorySettings()),
            TabIntents(),
            changes,
            mainDispatcherRule.dispatcher,
            SnapAspectCache(
                urls = SnapURLCache(provider, scope, nowMillis = { 0L }),
                scope = scope,
                decoder = SnapBoundsDecoder { null },
            ),
            PathSeeds(),
            fakeEmotionPaletteService(),
            FakeStonePictures(),
            FakeClothPictures(),
        )
    }

    private fun PathViewModel.rows(): List<PathMoment> = (uiState.value as PathUiState.Content).entries.flatMap { it.moments }

    private fun PathViewModel.row(id: String): PathMoment = rows().first { it.id.equals(id, ignoreCase = true) }

    @Test
    fun `a card changed on the page shows on the path at once, and the reload keeps it`() =
        runTest {
            val read = FakeMomentReadService(path = listOf(moment("a", skin = "tag"), moment("b")))
            val changes = PathChanges()
            val viewModel = viewModel(read, changes)
            advanceUntilIdle()
            val loads = read.loadPathCount
            assertEquals("tag", viewModel.row("a").pebble?.skin)
            // The reload is parked: what the Path shows until it lands is what the change says.
            read.pathGate = CompletableDeferred()

            changes.send(PathChange.Skin("a", "classic"))
            runCurrent()

            assertEquals("classic", viewModel.row("a").pebble?.skin)
            assertTrue("the spinner never came back", viewModel.uiState.value is PathUiState.Content)
            assertEquals("the other rows are as they were", null, viewModel.row("b").pebble?.skin)
            read.path = listOf(moment("a", skin = "classic"), moment("b"))
            read.pathGate?.complete(Unit)
            advanceUntilIdle()
            assertEquals(loads + 1, read.loadPathCount)
            assertEquals("classic", viewModel.row("a").pebble?.skin)
        }

    @Test
    fun `a pebble deleted on the page leaves a blank stone on the path at once`() =
        runTest {
            val read = FakeMomentReadService(path = listOf(moment("a", skin = "tag")))
            val changes = PathChanges()
            val viewModel = viewModel(read, changes)
            advanceUntilIdle()
            read.pathGate = CompletableDeferred()

            changes.send(PathChange.PebbleDeleted("a"))
            runCurrent()

            assertNull(viewModel.row("a").pebble)
            assertEquals("the moment stays", 1, viewModel.rows().size)
        }

    @Test
    fun `ids compare whatever their case`() =
        runTest {
            val read = FakeMomentReadService(path = listOf(moment("Ab-1", skin = "tag")))
            val changes = PathChanges()
            val viewModel = viewModel(read, changes)
            advanceUntilIdle()
            read.pathGate = CompletableDeferred()

            changes.send(PathChange.Skin("aB-1", "classic"))
            runCurrent()

            assertEquals("classic", viewModel.row("Ab-1").pebble?.skin)
        }

    @Test
    fun `an id the path does not hold only reloads`() =
        runTest {
            val read = FakeMomentReadService(path = listOf(moment("a", skin = "tag")))
            val changes = PathChanges()
            val viewModel = viewModel(read, changes)
            advanceUntilIdle()
            val loads = read.loadPathCount

            changes.send(PathChange.Skin("elsewhere", "classic"))
            advanceUntilIdle()

            assertEquals("tag", viewModel.row("a").pebble?.skin)
            assertEquals(loads + 1, read.loadPathCount)
        }

    /** A batch left while its photos go: they land under a Path that is already on screen. */
    @Test
    fun `moments that land after their page was left are read, known or not`() =
        runTest {
            val read = FakeMomentReadService(path = listOf(moment("a", skin = "tag")))
            val changes = PathChanges()
            val viewModel = viewModel(read, changes)
            advanceUntilIdle()
            val loads = read.loadPathCount
            read.path = listOf(moment("a", skin = "tag"), moment("b"))

            changes.send(PathChange.Kept("b"))
            advanceUntilIdle()
            assertEquals(listOf("a", "b"), viewModel.rows().map { it.id }.sorted())

            changes.send(PathChange.Kept(""))
            advanceUntilIdle()
            assertEquals(loads + 2, read.loadPathCount)
        }

    /** A path read that answers [first] when [gate] opens, then [later] at once: the read in flight began before the change. */
    private class StaleThenFresh(
        private val first: List<PathMoment>,
        private val later: () -> List<PathMoment>,
        private val gate: CompletableDeferred<Unit>,
    ) : MomentReadServicing by FakeMomentReadService() {
        var calls = 0
            private set

        override suspend fun loadPath(): List<PathMoment> {
            calls += 1
            if (calls == 1) return first
            if (calls == 2) {
                gate.await()
                return first
            }
            return later()
        }
    }

    @Test
    fun `a reload already in flight does not put the old row back`() =
        runTest {
            val old = listOf(moment("a", skin = "tag"))
            val fresh = listOf(moment("a", skin = "classic"))
            val gate = CompletableDeferred<Unit>()
            val read = StaleThenFresh(first = old, later = { fresh }, gate = gate)
            val changes = PathChanges()
            val viewModel = viewModel(read, changes)
            advanceUntilIdle()
            // A reload (a resume) starts and is parked on the old answer...
            viewModel.reload()
            runCurrent()
            assertEquals(2, read.calls)

            // ...the page changes the card: the reload that follows the change is the one that counts.
            changes.send(PathChange.Skin("a", "classic"))
            runCurrent()
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(3, read.calls)
            assertEquals("classic", viewModel.row("a").pebble?.skin)
        }

    @Test
    fun `a moment deleted on the page leaves the path at once, its week kept`() =
        runTest {
            val read = FakeMomentReadService(path = listOf(moment("a", skin = "tag")))
            val changes = PathChanges()
            val viewModel = viewModel(read, changes)
            advanceUntilIdle()
            read.pathGate = CompletableDeferred()

            changes.send(PathChange.MomentDeleted("a"))
            runCurrent()

            val content = viewModel.uiState.value as PathUiState.Content
            assertTrue("no row is left", viewModel.rows().isEmpty())
            assertTrue("the week's entry stays, empty", content.entries.isNotEmpty())
            read.path = emptyList()
            read.pathGate?.complete(Unit)
            advanceUntilIdle()
            assertTrue("an empty week for that instant is no error", viewModel.uiState.value is PathUiState.Content)
        }

    @Test
    fun `a failed reload after a change keeps the patched row`() =
        runTest {
            val read = FakeMomentReadService(path = listOf(moment("a", skin = "tag")))
            val changes = PathChanges()
            val viewModel = viewModel(read, changes)
            advanceUntilIdle()
            read.failPath = java.io.IOException("offline")

            changes.send(PathChange.Skin("a", "classic"))
            advanceUntilIdle()

            assertEquals("classic", viewModel.row("a").pebble?.skin)
            assertTrue(viewModel.uiState.value is PathUiState.Content)
        }

    @Test
    fun `two changes in a row end on the second`() =
        runTest {
            val read = FakeMomentReadService(path = listOf(moment("a", skin = "tag")))
            val changes = PathChanges()
            val viewModel = viewModel(read, changes)
            advanceUntilIdle()
            read.failPath = java.io.IOException("offline")

            changes.send(PathChange.Skin("a", "classic"))
            changes.send(PathChange.Skin("a", "telegram"))
            advanceUntilIdle()

            assertEquals("telegram", viewModel.row("a").pebble?.skin)
        }

    @Test
    fun `a skin change reloads the rows without refreshing the stats`() =
        runTest {
            val read = FakeMomentReadService(path = listOf(moment("a", skin = "tag")))
            val stats = FakePathStatsService()
            val changes = PathChanges()
            val viewModel = viewModel(read, changes, stats)
            advanceUntilIdle()
            val loads = read.loadPathCount
            val refreshes = stats.refreshCount

            changes.send(PathChange.Skin("a", "classic"))
            advanceUntilIdle()

            assertEquals(loads + 1, read.loadPathCount)
            assertEquals(refreshes, stats.refreshCount)
        }

    @Test
    fun `a path that was not there when the page changed it loads fresh`() =
        runTest {
            val changes = PathChanges()
            changes.send(PathChange.Skin("a", "classic"))
            val read = FakeMomentReadService(path = listOf(moment("a", skin = "tag")))

            val viewModel = viewModel(read, changes)
            advanceUntilIdle()

            assertEquals("no replay: it shows what the server holds", "tag", viewModel.row("a").pebble?.skin)
            assertEquals(1, read.loadPathCount)
        }
}
