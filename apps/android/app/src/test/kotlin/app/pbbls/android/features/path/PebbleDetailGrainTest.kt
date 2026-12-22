package app.pbbls.android.features.path

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.ReferenceDataServicing
import app.pbbls.android.core.data.SignedUrlProviding
import app.pbbls.android.core.data.SnapAspectCache
import app.pbbls.android.core.data.SnapBoundsDecoder
import app.pbbls.android.core.data.SnapURLCache
import app.pbbls.android.core.data.SnapUrls
import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.GlyphStroke
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.features.path.card.block.WaxSealImages
import app.pbbls.android.features.path.objects.forms.ObjectGrainTiles
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.objects.logic.ObjectGrain
import app.pbbls.android.testing.FakeCompleteSnapshotStore
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeReferenceDataService
import app.pbbls.android.testing.FakeSupabaseService
import app.pbbls.android.testing.FakeVoiceMachineFactory
import app.pbbls.android.testing.MainDispatcherRule
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.inMemorySettings
import app.pbbls.android.testing.testSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.coroutines.CoroutineContext

/**
 * A page opened before the Path has made any tile (a link, a restored app) makes every grain it draws off the main
 * thread, before its content is published; and the block's wax seals with them.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PebbleDetailGrainTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val make = ObjectGrainTiles.makeTile
    private var background = false
    private var madeOnMain = 0

    /** A background dispatcher that says when it is the one running, over the test's clock. */
    private fun TestScope.marked(): CoroutineDispatcher {
        val inner = StandardTestDispatcher(testScheduler)
        return object : CoroutineDispatcher() {
            override fun dispatch(
                context: CoroutineContext,
                block: Runnable,
            ) = inner.dispatch(
                context,
                Runnable {
                    background = true
                    block.run()
                    background = false
                },
            )
        }
    }

    @Before
    fun forget() {
        WaxSealImages.forget()
        ObjectGrainTiles.forgetTiles()
        ObjectGrainTiles.makeTile = { key ->
            if (!background) madeOnMain++
            make(key)
        }
    }

    @After
    fun restore() {
        ObjectGrainTiles.makeTile = make
        ObjectGrainTiles.forgetTiles()
    }

    private fun viewModel(
        detail: MomentDetail,
        defaultDispatcher: CoroutineDispatcher,
        reference: ReferenceDataServicing = FakeReferenceDataService(),
        moments: FakeMomentReadService = FakeMomentReadService(moments = mapOf(detail.id to detail)),
    ): PebbleDetailViewModel {
        val scope = CoroutineScope(SupervisorJob())
        val urls =
            object : SignedUrlProviding {
                override suspend fun signedUrls(storagePrefix: String) = SnapUrls(original = "", thumb = "")
            }
        return PebbleDetailViewModel(
            moments,
            FakeMomentWriteService(),
            FakeCompleteSnapshotStore(),
            FakeSupabaseService(session = testSession("user-1")),
            SnapAspectCache(SnapURLCache(urls, scope, nowMillis = { 0L }), scope, SnapBoundsDecoder { null }),
            FakeVoiceMachineFactory(mainDispatcherRule.dispatcher, folder.root),
            HapticsPreference(inMemorySettings()),
            PathChanges(),
            PathSeeds(),
            reference,
            defaultDispatcher,
        )
    }

    private fun tag(): MomentDetail = UiFixtures.momentDetail(pebble = UiFixtures.momentPebble().copy(skin = "tag"))

    private fun serving(detail: MomentDetail) = FakeMomentReadService(moments = mapOf(detail.id to detail))

    @Test
    fun `a pebble's page makes its object's grains and the block's before it shows`() =
        runTest(mainDispatcherRule.dispatcher) {
            val drawn = MomentObjects.registered("tag")!!.grains + ObjectGrain.FIBRE
            val vm = viewModel(tag(), marked())

            vm.start("moment-1")
            advanceUntilIdle()

            assertTrue(vm.uiState.value is PebbleDetailUiState.Content)
            assertEquals(emptyList<Any>(), ObjectGrainTiles.missing(drawn))
            assertEquals("made on the main thread", 0, madeOnMain)
        }

    @Test
    fun `a bare moment's page makes its proposal's grains`() =
        runTest(mainDispatcherRule.dispatcher) {
            val vm = viewModel(UiFixtures.momentDetail(pebble = null), marked())

            vm.start("moment-1")
            advanceUntilIdle()

            // No words, no voice, no photo: the proposal is a tag.
            assertEquals(emptyList<Any>(), ObjectGrainTiles.missing(MomentObjects.registered("tag")!!.grains))
            assertEquals(0, madeOnMain)
        }

    private val health = Domain("domain-1", "health", "Health", "Health", listOf(GlyphStroke("M 40,160 L 160,40", 6.0)), "0 0 200 200")

    /** The block's own ask, which renders only if the page had not. */
    private fun rendersOnAsking(side: Int): Int {
        val before = WaxSealImages.renders
        WaxSealImages.image(health.id, health.strokes, health.viewBox, side)
        return WaxSealImages.renders - before
    }

    @Test
    fun `a pebble's seals are made before it shows, at the block's size`() =
        runTest(mainDispatcherRule.dispatcher) {
            val vm = viewModel(tag(), marked(), FakeReferenceDataService(domains = listOf(health)))
            vm.sizeSeals(SIDE)

            vm.start("moment-1")
            advanceUntilIdle()

            assertEquals(0, rendersOnAsking(SIDE))
        }

    @Test
    fun `seals are made again when the domains arrive after the moment`() =
        runTest(mainDispatcherRule.dispatcher) {
            var domains by mutableStateOf(emptyList<Domain>())
            val late =
                object : ReferenceDataServicing by FakeReferenceDataService() {
                    override val domains: List<Domain> get() = domains
                }
            val vm = viewModel(tag(), marked(), late)
            vm.sizeSeals(SIDE)
            vm.start("moment-1")
            advanceUntilIdle()

            domains = listOf(health)
            Snapshot.sendApplyNotifications()
            advanceUntilIdle()

            assertEquals(0, rendersOnAsking(SIDE))
        }

    @Test
    fun `the block's fibre is made beside the load, not after it`() =
        runTest(mainDispatcherRule.dispatcher) {
            val moments = serving(tag()).apply { momentGate = CompletableDeferred() }
            val vm = viewModel(tag(), marked(), moments = moments)

            vm.start("moment-1")
            advanceUntilIdle()

            assertEquals(emptyList<Any>(), ObjectGrainTiles.missing(setOf(ObjectGrain.FIBRE)))
            assertEquals(PebbleDetailUiState.Loading, vm.uiState.value)
        }

    @Test
    fun `a load that fails warms nothing`() =
        runTest(mainDispatcherRule.dispatcher) {
            val moments = serving(tag())
            val vm = viewModel(tag(), marked(), moments = moments)
            vm.start("moment-1")
            advanceUntilIdle()
            ObjectGrainTiles.forgetTiles()

            moments.failNext = IllegalStateException("offline")
            vm.onResumed()
            vm.onResumed()
            advanceUntilIdle()

            assertEquals(0, ObjectGrainTiles.memoCount)
        }

    @Test
    fun `a warm-up that does not end holds the page up no longer than its cap`() =
        runTest(mainDispatcherRule.dispatcher) {
            val never =
                object : CoroutineDispatcher() {
                    override fun dispatch(
                        context: CoroutineContext,
                        block: Runnable,
                    ) = Unit
                }
            val vm = viewModel(tag(), never)

            vm.start("moment-1")
            advanceTimeBy(299)
            assertEquals(PebbleDetailUiState.Loading, vm.uiState.value)
            advanceTimeBy(2)

            assertTrue(vm.uiState.value is PebbleDetailUiState.Content)
        }
}

private const val SIDE = 99
