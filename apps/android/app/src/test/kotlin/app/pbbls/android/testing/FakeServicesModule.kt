package app.pbbls.android.testing

import app.pbbls.android.core.data.AchievementsServicing
import app.pbbls.android.core.data.CameraPhotos
import app.pbbls.android.core.data.CollectionsServicing
import app.pbbls.android.core.data.CompleteSnapshotStoring
import app.pbbls.android.core.data.ConnectionsServicing
import app.pbbls.android.core.data.ConsentServicing
import app.pbbls.android.core.data.GlyphMarketServicing
import app.pbbls.android.core.data.GlyphServicing
import app.pbbls.android.core.data.HomeServicing
import app.pbbls.android.core.data.LinkDeclining
import app.pbbls.android.core.data.LogsServicing
import app.pbbls.android.core.data.MomentReadServicing
import app.pbbls.android.core.data.MomentWriteServicing
import app.pbbls.android.core.data.OnboardingServicing
import app.pbbls.android.core.data.PathStatsServicing
import app.pbbls.android.core.data.PathWrapServicing
import app.pbbls.android.core.data.ProfileServicing
import app.pbbls.android.core.data.ReferenceDataServicing
import app.pbbls.android.core.data.ReportServicing
import app.pbbls.android.core.data.SettingsLinksServicing
import app.pbbls.android.core.data.SettingsStore
import app.pbbls.android.core.data.SignedUrlProviding
import app.pbbls.android.core.data.SnapBoundsDecoder
import app.pbbls.android.core.data.SnapURLCache
import app.pbbls.android.core.data.SnapUrls
import app.pbbls.android.core.data.SnapWriteRepositing
import app.pbbls.android.core.data.SoulsServicing
import app.pbbls.android.core.data.SupabaseServicing
import app.pbbls.android.core.data.WrapDiskCaching
import app.pbbls.android.core.data.cloth.ClothPictureStoring
import app.pbbls.android.core.data.cloth.ClothPicturing
import app.pbbls.android.core.data.stones.StonePictureStoring
import app.pbbls.android.core.data.stones.StonePicturing
import app.pbbls.android.core.data.voice.VoiceFileStore
import app.pbbls.android.core.data.voice.VoiceMachineFactory
import app.pbbls.android.core.data.voice.VoiceMicrophone
import app.pbbls.android.core.data.voice.VoiceRepositing
import app.pbbls.android.di.ClockModule
import app.pbbls.android.di.IoApplicationScope
import app.pbbls.android.di.MainDispatcher
import app.pbbls.android.di.ServiceBindings
import app.pbbls.android.di.ServiceModule
import app.pbbls.android.di.SupabaseModule
import app.pbbls.android.features.path.ComposerMedia
import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.annotations.SupabaseInternal
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.MemoryCodeVerifierCache
import io.github.jan.supabase.auth.MemorySessionManager
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.functions.Functions
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.storage.Storage
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Singleton
import kotlin.time.TimeSource

/**
 * The Hilt graph every Robolectric UI test runs against (#857).
 *
 * It replaces the clock and the three production modules that reach a network or a
 * `BuildConfig` secret, and leaves the rest of the graph real:
 *
 * - [ServiceBindings]: every `…Servicing` seam is bound to its in-memory fake.
 *   Each fake is also provided under its own type, so a test injects
 *   `FakeMomentReadService` and arms it directly — no cast, and no second instance.
 * - [SupabaseModule]: the client is a real `SupabaseClient` over a Ktor
 *   [MockEngine], never `AppEnvironment`. The concrete services that still have
 *   no seam (`EmotionPaletteService`, `KarmaNotificationService`, …) are built
 *   by Hilt as in production, and whatever they send is answered here with an
 *   empty JSON array — so a test is deterministic with no network, and a fork
 *   PR with no secrets runs the same suite. [unexpectedRequests] records every
 *   URL, which is what to read when a screen seems to be waiting on nothing.
 * - [ClockModule]: no journey waits for a screen to settle ([UnhurriedTime]).
 * - [ServiceModule]: the snapshot store, snap writer and signed-URL cache are
 *   replaced with fakes; the real ones write to disk and Storage.
 *
 * Hilt builds a fresh component per test, so every fake starts clean.
 */
@Module
@TestInstallIn(
    components = [SingletonComponent::class],
    replaces = [ServiceBindings::class, SupabaseModule::class, ServiceModule::class, ClockModule::class],
)
object FakeServicesModule {
    /** Every URL a concrete (unfaked) service requested, in order. Cleared per process, not per test. */
    val unexpectedRequests: MutableList<String> = Collections.synchronizedList(mutableListOf())

    /**
     * Response bodies by request path suffix (`/rest/v1/v_emotions_with_palette`),
     * for a journey that needs data from a concrete service. Anything not listed
     * answers `[]`. Per process like [unexpectedRequests]: a test that arms it
     * clears it in its own `@After`.
     */
    val cannedResponses: MutableMap<String, String> = ConcurrentHashMap()

    // ---- The client, for the services that have no seam yet ----

    @OptIn(SupabaseInternal::class)
    @Provides
    @Singleton
    fun provideSupabaseClient(): SupabaseClient =
        createSupabaseClient(
            supabaseUrl = "https://fake.supabase.test",
            supabaseKey = "not-a-real-key",
        ) {
            httpEngine =
                MockEngine { request ->
                    unexpectedRequests += request.url.toString()
                    val path = request.url.encodedPath
                    respond(
                        content = cannedResponses.entries.firstOrNull { path.endsWith(it.key) }?.value ?: "[]",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                }
            install(Auth) {
                sessionManager = MemorySessionManager()
                codeVerifierCache = MemoryCodeVerifierCache()
                autoLoadFromStorage = false
                autoSetupPlatform = false
            }
            install(Postgrest)
            install(Storage)
            install(Functions)
        }

    @Provides
    fun provideTimeSource(): TimeSource = UnhurriedTime()

    // ---- Fakes under their own type (what a test injects) ----

    @Provides @Singleton
    fun fakeSupabase() = FakeSupabaseService()

    @Provides @Singleton
    fun fakeMomentRead() = FakeMomentReadService()

    @Provides @Singleton
    fun fakeMomentWrite() = FakeMomentWriteService()

    @Provides @Singleton
    fun fakeProfile() = FakeProfileService()

    @Provides @Singleton
    fun fakeReferenceData() = FakeReferenceDataService()

    @Provides @Singleton
    fun fakeAchievements() = FakeAchievementsService()

    @Provides @Singleton
    fun fakePathStats() = FakePathStatsService()

    @Provides @Singleton
    fun fakePathWraps() = FakePathWrapService()

    @Provides @Singleton
    fun fakeWrapDiskCache() = FakeWrapDiskCache()

    @Provides @Singleton
    fun fakeStonePictures() = FakeStonePictures()

    @Provides @Singleton
    fun fakeStonePictureStore() = FakeStonePictureStore()

    @Provides @Singleton
    fun fakeClothPictures() = FakeClothPictures()

    @Provides @Singleton
    fun fakeClothPictureStore() = FakeClothPictureStore()

    /**
     * Settings in memory (#1207): the real store is one DataStore file per process, which would
     * carry one test's onboarding and theme flags into the next.
     */
    @Provides @Singleton
    fun settings(): SettingsStore = inMemorySettings()

    @Provides @Singleton
    fun fakeComposerMedia() = FakeComposerMedia()

    @Provides @Singleton
    fun fakeSouls() = FakeSoulsService()

    @Provides @Singleton
    fun fakeCollections() = FakeCollectionsService()

    @Provides @Singleton
    fun fakeConnections() = FakeConnectionsService()

    @Provides @Singleton
    fun fakeConsent() = FakeConsentService()

    @Provides @Singleton
    fun fakeGlyph() = FakeGlyphService()

    @Provides @Singleton
    fun fakeGlyphMarket() = FakeGlyphMarketService()

    @Provides @Singleton
    fun fakeLogs() = FakeLogsService()

    @Provides @Singleton
    fun fakeHome() = FakeHomeService()

    @Provides @Singleton
    fun fakeSettingsLinks() = FakeSettingsLinksService()

    @Provides @Singleton
    fun fakeReport() = FakeReportService()

    @Provides @Singleton
    fun fakeOnboarding() = FakeOnboardingService()

    @Provides @Singleton
    fun fakeCompleteSnapshotStore() = FakeCompleteSnapshotStore()

    @Provides @Singleton
    fun fakeLinkDeclines() = FakeLinkDeclines()

    @Provides @Singleton
    fun fakeSnapWrite() = FakeSnapWriteRepository()

    @Provides @Singleton
    fun fakeCameraPhotos() = FakeCameraPhotos()

    @Provides @Singleton
    fun fakeVoice() = FakeVoiceRepository()

    @Provides @Singleton
    fun fakeVoiceMicrophone() = FakeVoiceMicrophone()

    /** Real recorders and players over a fake microphone and engine, all on the looper a UI test drives. */
    @Provides @Singleton
    fun fakeVoiceMachines(
        files: VoiceFileStore,
        repo: FakeVoiceRepository,
        @MainDispatcher main: CoroutineDispatcher,
    ) = FakeVoiceMachineFactory(files, repo, io = main, timeSource = LooperTimeSource)

    // ---- The seams, bound to the same instances ----

    @Provides
    fun supabase(fake: FakeSupabaseService): SupabaseServicing = fake

    @Provides
    fun momentRead(fake: FakeMomentReadService): MomentReadServicing = fake

    @Provides
    fun momentWrite(fake: FakeMomentWriteService): MomentWriteServicing = fake

    @Provides
    fun profile(fake: FakeProfileService): ProfileServicing = fake

    @Provides
    fun referenceData(fake: FakeReferenceDataService): ReferenceDataServicing = fake

    @Provides
    fun achievements(fake: FakeAchievementsService): AchievementsServicing = fake

    @Provides
    fun pathStats(fake: FakePathStatsService): PathStatsServicing = fake

    @Provides
    fun pathWraps(fake: FakePathWrapService): PathWrapServicing = fake

    @Provides
    fun wrapDiskCache(fake: FakeWrapDiskCache): WrapDiskCaching = fake

    @Provides
    fun stonePictures(fake: FakeStonePictures): StonePicturing = fake

    @Provides
    fun stonePictureStore(fake: FakeStonePictureStore): StonePictureStoring = fake

    @Provides
    fun clothPictures(fake: FakeClothPictures): ClothPicturing = fake

    @Provides
    fun clothPictureStore(fake: FakeClothPictureStore): ClothPictureStoring = fake

    @Provides
    fun composerMedia(fake: FakeComposerMedia): ComposerMedia = fake

    @Provides
    fun cameraPhotos(fake: FakeCameraPhotos): CameraPhotos = fake

    @Provides
    fun souls(fake: FakeSoulsService): SoulsServicing = fake

    @Provides
    fun collections(fake: FakeCollectionsService): CollectionsServicing = fake

    @Provides
    fun connections(fake: FakeConnectionsService): ConnectionsServicing = fake

    @Provides
    fun consent(fake: FakeConsentService): ConsentServicing = fake

    @Provides
    fun glyph(fake: FakeGlyphService): GlyphServicing = fake

    @Provides
    fun glyphMarket(fake: FakeGlyphMarketService): GlyphMarketServicing = fake

    @Provides
    fun logs(fake: FakeLogsService): LogsServicing = fake

    @Provides
    fun home(fake: FakeHomeService): HomeServicing = fake

    @Provides
    fun settingsLinks(fake: FakeSettingsLinksService): SettingsLinksServicing = fake

    @Provides
    fun report(fake: FakeReportService): ReportServicing = fake

    @Provides
    fun onboarding(fake: FakeOnboardingService): OnboardingServicing = fake

    @Provides
    fun completeSnapshotStore(fake: FakeCompleteSnapshotStore): CompleteSnapshotStoring = fake

    @Provides
    fun linkDeclines(fake: FakeLinkDeclines): LinkDeclining = fake

    @Provides
    fun snapWrite(fake: FakeSnapWriteRepository): SnapWriteRepositing = fake

    @Provides
    fun voiceRepositing(fake: FakeVoiceRepository): VoiceRepositing = fake

    @Provides
    fun voiceMachines(fake: FakeVoiceMachineFactory): VoiceMachineFactory = fake

    @Provides
    fun voiceMicrophone(fake: FakeVoiceMicrophone): VoiceMicrophone = fake

    /** Nothing in a UI test is worth signing; an empty URL is a failed image load, which renders the placeholder. */
    @Provides
    @Singleton
    fun snapURLCache(
        @IoApplicationScope scope: CoroutineScope,
    ): SnapURLCache =
        SnapURLCache(
            provider =
                object : SignedUrlProviding {
                    override suspend fun signedUrls(storagePrefix: String) = SnapUrls(original = "", thumb = "")
                },
            scope = scope,
            nowMillis = { 0L },
        )

    /** No thumb is ever fetched in a UI test, so no ratio is ever known; the card stays square. */
    @Provides
    @Singleton
    fun snapBoundsDecoder(): SnapBoundsDecoder = SnapBoundsDecoder { null }
}
