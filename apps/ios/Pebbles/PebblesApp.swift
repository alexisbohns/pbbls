import SwiftUI
import UIKit

@main
struct PebblesApp: App {
    @State private var supabase: SupabaseService
    @State private var palettes: EmotionPaletteService
    @State private var refs: ReferenceDataService
    @State private var stats: PathStatsService
    @State private var snapURLs: SnapURLCache
    @State private var snapAspects: SnapAspectCache
    @State private var karma: KarmaNotificationService
    @State private var achievementNotify: AchievementNotificationService
    @State private var achievements: AchievementsService
    @State private var completeDrafts: CompleteDraftStore
    @State private var captureDrafts: CaptureDraftStore
    @State private var connections: ConnectionsService
    @State private var karmaOverlay = KarmaOverlayWindowController()
    @State private var momentsRevision = MomentsRevision()
    @Environment(\.scenePhase) private var scenePhase

    init() {
        GlyphCatalog.shared.prewarm()
        let supabase = SupabaseService()
        let palettes = EmotionPaletteService(client: supabase.client)
        let refs = ReferenceDataService(client: supabase.client)
        let achievementNotify = AchievementNotificationService()
        let achievements = AchievementsService(client: supabase.client)
        achievements.bind(palettes: palettes, refs: refs, notify: achievementNotify)
        self._supabase = State(initialValue: supabase)
        self._palettes = State(initialValue: palettes)
        self._refs     = State(initialValue: refs)
        self._stats    = State(initialValue: PathStatsService(supabase: supabase))
        let snapURLs = SnapURLCache(client: supabase.client)
        self._snapURLs = State(initialValue: snapURLs)
        // The Spine's photo ratios (#1130 D3), signed through the same cache.
        self._snapAspects = State(initialValue: SnapAspectCache(urls: snapURLs))
        self._karma    = State(initialValue: KarmaNotificationService())
        self._achievementNotify = State(initialValue: achievementNotify)
        self._achievements = State(initialValue: achievements)
        self._completeDrafts = State(initialValue: CompleteDraftStore())
        self._captureDrafts = State(initialValue: CaptureDraftStore())
        self._connections = State(initialValue: ConnectionsService(supabase: supabase))
        Self.configureSegmentedControlAppearance()
        Self.configureNavigationBarAppearance()
        Self.configureTabBarAppearance()
    }

    var body: some Scene {
        WindowGroup {
            #if DEBUG
            // A bench opened from launch stands alone: it needs no session.
            if CoverBench.isAsked {
                pausingPictures(CoverBench())
            } else if PebbleBandBench.isAsked {
                pausingPictures(PebbleBandBench())
            } else {
                app
            }
            #else
            app
            #endif
        }
    }

    /// iOS refuses graphics work off the screen: nothing is drawn there.
    private func pausingPictures(_ content: some View) -> some View {
        content.onChange(of: scenePhase, initial: true) { _, phase in
            StonePictures.shared.setPaused(phase != .active)
            ClothPictures.shared.setPaused(phase != .active)
        }
    }

    private var app: some View {
        pausingPictures(RootView()
            .environment(supabase)
            .environment(palettes)
            .environment(refs)
            .environment(stats)
            .environment(snapURLs)
            .environment(snapAspects)
            .environment(karma)
            .environment(achievementNotify)
            .environment(achievements)
            .environment(completeDrafts)
            .environment(captureDrafts)
            .environment(connections)
            .environment(momentsRevision)
            .onAppear { karmaOverlay.attachIfNeeded(service: karma, achievements: achievementNotify) })
    }

    /// Restyles the system segmented control to match the Pebbles design tokens.
    /// Applied globally because the app currently has only one segmented Picker
    /// (`PebblesAuthSwitcher`); if a second variant is added later, scope this
    /// via `appearance(whenContainedInInstancesOf:)`.
    private static func configureSegmentedControlAppearance() {
        let proxy = UISegmentedControl.appearance()
        proxy.backgroundColor = UIColor.pebbles(.surfaceContainerHighest)
        proxy.selectedSegmentTintColor = UIColor.pebbles(.secondaryContainer)

        proxy.setTitleTextAttributes([
            .foregroundColor: UIColor.pebbles(.onSecondaryContainer),
            .font: UIFont.systemFont(ofSize: UIFont.systemFontSize, weight: .medium)
        ], for: .selected)

        proxy.setTitleTextAttributes([
            .foregroundColor: UIColor.pebbles(.onSurfaceVariant),
            .font: UIFont.systemFont(ofSize: UIFont.systemFontSize, weight: .regular)
        ], for: .normal)
    }

    /// Recolors the navigation bar title so it picks up the `onSurface` role
    /// instead of SwiftUI's default `UIColor.label`. Asset-catalog can't
    /// override `Color.primary` directly — only `AccentColor` has that
    /// magic — so titles must be re-tinted via the UIKit appearance proxy.
    /// Applied to both inline and large-title display modes.
    private static func configureNavigationBarAppearance() {
        let foreground = UIColor.pebbles(.onSurface)

        let appearance = UINavigationBarAppearance()
        appearance.configureWithDefaultBackground()
        appearance.titleTextAttributes = [.foregroundColor: foreground]
        appearance.largeTitleTextAttributes = [.foregroundColor: foreground]

        let proxy = UINavigationBar.appearance()
        proxy.standardAppearance = appearance
        proxy.scrollEdgeAppearance = appearance
        proxy.compactAppearance = appearance
    }

    /// The two bar colours iOS 17 SwiftUI cannot express (#903 §6): the
    /// unselected item (`onSurfaceVariant`) and the hairline
    /// (`outlineVariant`). The background repeats
    /// `PebblesTabView`'s `toolbarBackground` so the bar is opaque before
    /// SwiftUI applies it. The selected item follows `.tint(primary)`.
    private static func configureTabBarAppearance() {
        let appearance = UITabBarAppearance()
        appearance.configureWithOpaqueBackground()
        appearance.backgroundColor = UIColor.pebbles(.surfaceContainer)
        appearance.shadowColor = UIColor.pebbles(.outlineVariant)

        let unselected = UIColor.pebbles(.onSurfaceVariant)
        for item in [
            appearance.stackedLayoutAppearance,
            appearance.inlineLayoutAppearance,
            appearance.compactInlineLayoutAppearance
        ] {
            item.normal.iconColor = unselected
            item.normal.titleTextAttributes = [.foregroundColor: unselected]
        }

        let proxy = UITabBar.appearance()
        proxy.standardAppearance = appearance
        proxy.scrollEdgeAppearance = appearance
    }
}
