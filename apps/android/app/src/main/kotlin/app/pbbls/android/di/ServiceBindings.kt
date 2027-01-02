package app.pbbls.android.di

import app.pbbls.android.core.data.AchievementsService
import app.pbbls.android.core.data.AchievementsServicing
import app.pbbls.android.core.data.AndroidCameraPhotos
import app.pbbls.android.core.data.CameraPhotos
import app.pbbls.android.core.data.CoilSnapBoundsDecoder
import app.pbbls.android.core.data.CollectionsService
import app.pbbls.android.core.data.CollectionsServicing
import app.pbbls.android.core.data.CompleteSnapshotStore
import app.pbbls.android.core.data.CompleteSnapshotStoring
import app.pbbls.android.core.data.ConnectionsService
import app.pbbls.android.core.data.ConnectionsServicing
import app.pbbls.android.core.data.ConsentService
import app.pbbls.android.core.data.ConsentServicing
import app.pbbls.android.core.data.GlyphMarketService
import app.pbbls.android.core.data.GlyphMarketServicing
import app.pbbls.android.core.data.GlyphService
import app.pbbls.android.core.data.GlyphServicing
import app.pbbls.android.core.data.HomeService
import app.pbbls.android.core.data.HomeServicing
import app.pbbls.android.core.data.LinkDeclines
import app.pbbls.android.core.data.LinkDeclining
import app.pbbls.android.core.data.LogsService
import app.pbbls.android.core.data.LogsServicing
import app.pbbls.android.core.data.MomentReadService
import app.pbbls.android.core.data.MomentReadServicing
import app.pbbls.android.core.data.MomentWriteService
import app.pbbls.android.core.data.MomentWriteServicing
import app.pbbls.android.core.data.OnboardingService
import app.pbbls.android.core.data.OnboardingServicing
import app.pbbls.android.core.data.PathStatsService
import app.pbbls.android.core.data.PathStatsServicing
import app.pbbls.android.core.data.PathWrapService
import app.pbbls.android.core.data.PathWrapServicing
import app.pbbls.android.core.data.ProfileService
import app.pbbls.android.core.data.ProfileServicing
import app.pbbls.android.core.data.ReferenceDataService
import app.pbbls.android.core.data.ReferenceDataServicing
import app.pbbls.android.core.data.ReportService
import app.pbbls.android.core.data.ReportServicing
import app.pbbls.android.core.data.SettingsLinksService
import app.pbbls.android.core.data.SettingsLinksServicing
import app.pbbls.android.core.data.SnapBoundsDecoder
import app.pbbls.android.core.data.SoulsService
import app.pbbls.android.core.data.SoulsServicing
import app.pbbls.android.core.data.SupabaseService
import app.pbbls.android.core.data.SupabaseServicing
import app.pbbls.android.core.data.WrapDiskCache
import app.pbbls.android.core.data.WrapDiskCaching
import app.pbbls.android.core.data.cloth.ClothPictureStore
import app.pbbls.android.core.data.cloth.ClothPictureStoring
import app.pbbls.android.core.data.cloth.ClothPictures
import app.pbbls.android.core.data.cloth.ClothPicturing
import app.pbbls.android.core.data.stones.GlStoneStudios
import app.pbbls.android.core.data.stones.StonePictureStore
import app.pbbls.android.core.data.stones.StonePictureStoring
import app.pbbls.android.core.data.stones.StonePictures
import app.pbbls.android.core.data.stones.StonePicturing
import app.pbbls.android.core.data.stones.StoneStudios
import app.pbbls.android.core.data.voice.PebbleVoiceRepository
import app.pbbls.android.core.data.voice.SystemVoiceMachineFactory
import app.pbbls.android.core.data.voice.SystemVoiceMicrophone
import app.pbbls.android.core.data.voice.VoiceMachineFactory
import app.pbbls.android.core.data.voice.VoiceMicrophone
import app.pbbls.android.core.data.voice.VoiceRepositing
import app.pbbls.android.features.path.AndroidComposerMedia
import app.pbbls.android.features.path.ComposerMedia
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Interface → implementation for the services a test needs to fake (#848).
 *
 * The standing rule is "extract a `…Servicing` interface for a fake only when a
 * test needs one" (`apps/android/CLAUDE.md`), so this list grows one entry at a
 * time: #848 landed the first five, and #849 adds one per screen as that screen
 * gets a ViewModel and a test — `AchievementsServicing` is the first of them.
 * Adding an interface here with no fake and no test behind it is the thing that
 * rule exists to prevent.
 */
@Module
@InstallIn(SingletonComponent::class)
interface ServiceBindings {
    @Binds
    @Singleton
    fun bindSupabaseServicing(impl: SupabaseService): SupabaseServicing

    @Binds
    @Singleton
    fun bindMomentReadServicing(impl: MomentReadService): MomentReadServicing

    @Binds
    @Singleton
    fun bindWrapDiskCaching(impl: WrapDiskCache): WrapDiskCaching

    @Binds
    @Singleton
    fun bindStonePicturing(impl: StonePictures): StonePicturing

    @Binds
    @Singleton
    fun bindStonePictureStoring(impl: StonePictureStore): StonePictureStoring

    @Binds
    @Singleton
    fun bindStoneStudios(impl: GlStoneStudios): StoneStudios

    @Binds
    @Singleton
    fun bindClothPicturing(impl: ClothPictures): ClothPicturing

    @Binds
    @Singleton
    fun bindClothPictureStoring(impl: ClothPictureStore): ClothPictureStoring

    @Binds
    @Singleton
    fun bindPathWrapServicing(impl: PathWrapService): PathWrapServicing

    @Binds
    @Singleton
    fun bindMomentWriteServicing(impl: MomentWriteService): MomentWriteServicing

    @Binds
    @Singleton
    fun bindProfileServicing(impl: ProfileService): ProfileServicing

    @Binds
    @Singleton
    fun bindReferenceDataServicing(impl: ReferenceDataService): ReferenceDataServicing

    @Binds
    @Singleton
    fun bindAchievementsServicing(impl: AchievementsService): AchievementsServicing

    @Binds
    @Singleton
    fun bindPathStatsServicing(impl: PathStatsService): PathStatsServicing

    @Binds
    @Singleton
    fun bindCompleteSnapshotStoring(impl: CompleteSnapshotStore): CompleteSnapshotStoring

    @Binds
    @Singleton
    fun bindLinkDeclining(impl: LinkDeclines): LinkDeclining

    @Binds
    @Singleton
    fun bindComposerMedia(impl: AndroidComposerMedia): ComposerMedia

    @Binds
    @Singleton
    fun bindCameraPhotos(impl: AndroidCameraPhotos): CameraPhotos

    @Binds
    @Singleton
    fun bindSoulsServicing(impl: SoulsService): SoulsServicing

    @Binds
    @Singleton
    fun bindCollectionsServicing(impl: CollectionsService): CollectionsServicing

    @Binds
    @Singleton
    fun bindConnectionsServicing(impl: ConnectionsService): ConnectionsServicing

    @Binds
    @Singleton
    fun bindGlyphServicing(impl: GlyphService): GlyphServicing

    @Binds
    @Singleton
    fun bindGlyphMarketServicing(impl: GlyphMarketService): GlyphMarketServicing

    @Binds
    @Singleton
    fun bindLogsServicing(impl: LogsService): LogsServicing

    @Binds
    @Singleton
    fun bindConsentServicing(impl: ConsentService): ConsentServicing

    @Binds
    @Singleton
    fun bindHomeServicing(impl: HomeService): HomeServicing

    @Binds
    @Singleton
    fun bindSettingsLinksServicing(impl: SettingsLinksService): SettingsLinksServicing

    @Binds
    @Singleton
    fun bindOnboardingServicing(impl: OnboardingService): OnboardingServicing

    @Binds
    @Singleton
    fun bindSnapBoundsDecoder(impl: CoilSnapBoundsDecoder): SnapBoundsDecoder

    @Binds
    @Singleton
    fun bindReportServicing(impl: ReportService): ReportServicing

    @Binds
    @Singleton
    fun bindVoiceRepositing(impl: PebbleVoiceRepository): VoiceRepositing

    @Binds
    @Singleton
    fun bindVoiceMachineFactory(impl: SystemVoiceMachineFactory): VoiceMachineFactory

    @Binds
    @Singleton
    fun bindVoiceMicrophone(impl: SystemVoiceMicrophone): VoiceMicrophone
}
