import SwiftUI
@testable import Pebbles

/// The service graph a whole screen reads from the environment, seeded without a
/// network. The screen suites wrap their view in this and hand it to
/// `ReferenceImage.renderHostedAndSave`. Only the fixtures each screen needs are
/// passed; the rest stay empty.
@MainActor
enum ScreenHost {
    static func wrap<V: View>(
        _ view: V,
        domains: [Domain] = [],
        souls: [SoulWithGlyph] = [],
        collections: [PebbleCollection] = [],
        emotions: [EmotionWithPalette] = []
    ) -> some View {
        let supabase = SupabaseService()
        let refs = ReferenceDataService(client: supabase.client)
        refs.replace(domains: domains, souls: souls, collections: collections)
        let palettes = EmotionPaletteService(client: supabase.client)
        palettes.replace(rows: emotions)
        return view
            .environment(supabase)
            .environment(refs)
            .environment(palettes)
            .environment(AchievementsService(client: supabase.client))
            .environment(KarmaNotificationService())
            .environment(ConnectionsService(supabase: supabase))
            // SettingsSheet's Developer section reads it in a Debug build.
            .environment(OnboardingGateModel(defaults: UserDefaults(suiteName: "screen-host-\(UUID())") ?? .standard))
            .environment(\.stoneSweeps, false)
    }

    /// A stable id for a fixture row.
    static func uuid(_ number: Int) -> UUID {
        UUID(uuidString: String(format: "aaaaaaaa-0000-4000-8000-%012d", number)) ?? UUID()
    }
}
