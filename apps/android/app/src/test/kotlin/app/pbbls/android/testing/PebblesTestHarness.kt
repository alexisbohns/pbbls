package app.pbbls.android.testing

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import app.pbbls.android.core.data.AchievementsServicing
import app.pbbls.android.core.data.EmotionPaletteService
import app.pbbls.android.core.data.LocalEmotionPaletteService
import app.pbbls.android.core.data.LocalReferenceDataService
import app.pbbls.android.core.data.LocalSnapURLCache
import app.pbbls.android.core.data.MomentReadServicing
import app.pbbls.android.core.data.PathStatsServicing
import app.pbbls.android.core.data.ProfileServicing
import app.pbbls.android.core.data.ReferenceDataServicing
import app.pbbls.android.core.data.SignedUrlProviding
import app.pbbls.android.core.data.SnapURLCache
import app.pbbls.android.core.data.SupabaseService
import app.pbbls.android.core.data.SupabaseServicing
import app.pbbls.android.core.data.cloth.ClothPicturing
import app.pbbls.android.core.data.cloth.LocalClothPictures
import app.pbbls.android.core.data.stones.LocalStonePictures
import app.pbbls.android.core.data.stones.StonePicturing
import io.github.jan.supabase.annotations.SupabaseInternal
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.MemoryCodeVerifierCache
import io.github.jan.supabase.auth.MemorySessionManager
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.TestScope

/**
 * The fake graph a test drives (#848). Every field defaults to a fresh fake, so
 * a test names only the seam it cares about:
 *
 * ```
 * val graph = FakeServices(momentRead = FakeMomentReadService(path = fixture))
 * ```
 *
 * Only the extracted seams are here — the five from #848 plus one per screen
 * #849 has migrated. The name no longer echoes a production type: `di/ServiceGraph`
 * was deleted in #852, and this was never a fake OF it — it is a bag of fakes a
 * test can name one field of. The rest still have no interface, on purpose
 * (`apps/android/CLAUDE.md`: extract a seam when a test needs one, not before).
 * These fields back ViewModel constructors directly in most tests; only
 * [referenceData] is also handed to [PebblesTestHarness] below, since it is one
 * of the four permanent CompositionLocals.
 *
 * **Where the fakes live, and why.** Not one of them holds a `SupabaseClient` or
 * reads `BuildConfig` — that is the whole point: each screen's load, error and
 * save path becomes drivable without a live project. They sit in `src/test`
 * because that is their only consumer until #857 lands Robolectric; they move to
 * a real `core/testing` module with #851.
 */
class FakeServices(
    val supabase: SupabaseServicing = FakeSupabaseService(),
    val momentRead: MomentReadServicing = FakeMomentReadService(),
    val profileService: ProfileServicing = FakeProfileService(),
    val referenceData: ReferenceDataServicing = FakeReferenceDataService(),
    val achievements: AchievementsServicing = FakeAchievementsService(),
    val pathStats: PathStatsServicing = FakePathStatsService(),
)

/** Answers on the spot, on the caller's thread: a load a test does not wait for cannot outlive it. */
private fun noServer() =
    MockEngine(
        MockEngineConfig().apply {
            dispatcher = Dispatchers.Unconfined
            addHandler { respondError(HttpStatusCode.ServiceUnavailable) }
        },
    )

/**
 * A real [EmotionPaletteService] over a syntactically valid but fake project —
 * the same recipe `ServiceFakesTest.servicesConstructWithoutSecrets` uses,
 * because [EmotionPaletteService] is concrete with no extracted interface
 * (its client never leaves the JVM — see `di/SupabaseModule`'s KDoc). [engine] answers its
 * `load()`, which the Path calls too: an error unless a test gives one. The `@OptIn`
 * is `autoSetupPlatform`'s, documented there as "For testing."
 */
@OptIn(SupabaseInternal::class)
internal fun fakeEmotionPaletteService(engine: HttpClientEngine = noServer()): EmotionPaletteService {
    val client =
        createSupabaseClient(
            supabaseUrl = "https://example.supabase.co",
            supabaseKey = "not-a-real-key",
        ) {
            httpEngine = engine
            install(Auth) {
                sessionManager = MemorySessionManager()
                codeVerifierCache = MemoryCodeVerifierCache()
                autoLoadFromStorage = false
                autoSetupPlatform = false
            }
            install(Postgrest)
        }
    return EmotionPaletteService(SupabaseService(client, TestScope()))
}

/** A real [SnapURLCache] whose provider is never expected to be called from this harness. */
private fun fakeSnapURLCache(): SnapURLCache =
    SnapURLCache(
        provider =
            object : SignedUrlProviding {
                override suspend fun signedUrls(storagePrefix: String) =
                    error("SnapURLCache.signedUrls should not be reached through PebblesTestHarness")
            },
        scope = CoroutineScope(SupervisorJob()),
        nowMillis = { 0L },
    )

/**
 * Provides the five permanent CompositionLocals in one place, so a screen
 * test is one wrap rather than five nested `CompositionLocalProvider`s.
 *
 * Nothing composes this yet: driving a composable on the JVM needs Robolectric,
 * which is #857. It is written now because a harness that arrives with the
 * seams is one that gets used.
 *
 * This file COMPILING is itself the gate: if one of the five reverts to a
 * concrete type this fake cannot supply, or a screen re-acquires a dependency
 * through a sixth local, this stops compiling and `testDebugUnitTest` goes
 * red (#852: `di/ServiceGraph` and every other `Local…Service` are gone —
 * `apps/android/CLAUDE.md`).
 */
@Composable
fun PebblesTestHarness(
    graph: FakeServices = FakeServices(),
    palettes: EmotionPaletteService = fakeEmotionPaletteService(),
    snapUrls: SnapURLCache = fakeSnapURLCache(),
    stones: StonePicturing = FakeStonePictures(),
    cloth: ClothPicturing = FakeClothPictures(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalEmotionPaletteService provides palettes,
        LocalReferenceDataService provides graph.referenceData,
        LocalSnapURLCache provides snapUrls,
        LocalStonePictures provides stones,
        LocalClothPictures provides cloth,
        content = content,
    )
}
