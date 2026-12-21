package app.pbbls.android.features.path

import android.app.Application
import app.pbbls.android.core.data.DisplayPreferences
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.PathPreferences
import app.pbbls.android.core.data.SignedUrlProviding
import app.pbbls.android.core.data.SnapAspectCache
import app.pbbls.android.core.data.SnapBoundsDecoder
import app.pbbls.android.core.data.SnapURLCache
import app.pbbls.android.core.data.SnapUrls
import app.pbbls.android.core.data.TabIntents
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.features.path.objects.forms.ObjectGrainTiles
import app.pbbls.android.features.path.objects.logic.ObjectGrain
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakePathStatsService
import app.pbbls.android.testing.FakePathWrapService
import app.pbbls.android.testing.FakeSoulsService
import app.pbbls.android.testing.MainDispatcherRule
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.inMemorySettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.advanceUntilIdle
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

    private fun viewModel(path: List<PathMoment>) =
        PathViewModel(
            FakeMomentReadService(path = path),
            FakePathStatsService(),
            FakeMomentWriteService(),
            PathFocusRequests(),
            FakeSoulsService(),
            FakePathWrapService(),
            DisplayPreferences(inMemorySettings()),
            HapticsPreference(inMemorySettings()),
            PathPreferences(inMemorySettings()),
            TabIntents(),
            PathChanges(),
            mainDispatcherRule.dispatcher,
            snapAspect(),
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
    fun `a week of classic photo cards makes no tile`() =
        runTest {
            val viewModel = viewModel(listOf(classicCard("a"), classicCard("b")))

            advanceUntilIdle()

            assertEquals(emptySet<ObjectGrain>(), viewModel.objectGrains)
            assertEquals(0, ObjectGrainTiles.memoCount)
        }
}
