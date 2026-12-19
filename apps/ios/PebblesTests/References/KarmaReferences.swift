import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// The two karma moments. Both are plain SwiftUI, so they go through
    /// `ImageRenderer` like the component suites: the earned-karma capsule, and
    /// the achievement card over its scrim (one badge, then the first of two).
    @Suite("Karma references") @MainActor
    struct KarmaReferences {
        private static func capsule(_ reason: KarmaReason, amount: Int) -> some View {
            KarmaEarnedCapsule(content: KarmaEarnedContent(amount: amount, reason: reason), onTap: {})
                .padding(Spacing.lg)
                .frame(width: ReferenceConfig.phoneWidth, height: 120)
                .background(Color.pebbles.surface)
        }

        private static func moment(_ cards: [AchievementMomentCard]) -> some View {
            let service = AchievementNotificationService()
            service.present(cards: cards)
            return AchievementMomentView()
                .environment(service)
                .frame(width: ReferenceConfig.phoneWidth, height: ReferenceImage.hostedHeight)
                .background(Color.pebbles.surface)
        }

        private static let firstSoul = AchievementMomentCard(
            id: "first-soul", title: "First soul", description: "Add your first soul.", karmaGranted: 5)
        private static let steady = AchievementMomentCard(
            id: "steady-week", title: "A steady week", description: "Record a moment seven days in a row.",
            karmaGranted: 20)

        @Test(arguments: ReferenceScheme.allCases)
        func karmaEarnedCreated(scheme: ReferenceScheme) {
            ReferenceImage.renderAndSave(Self.capsule(.pebbleCreated, amount: 5), named: "karmaEarnedCreated",
                                         config: ReferenceConfig(scheme: scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func karmaEarnedEnriched(scheme: ReferenceScheme) {
            ReferenceImage.renderAndSave(Self.capsule(.pebbleEnriched, amount: 15), named: "karmaEarnedEnriched",
                                         config: ReferenceConfig(scheme: scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func achievementMomentOne(scheme: ReferenceScheme) {
            ReferenceImage.renderAndSave(Self.moment([Self.firstSoul]), named: "achievementMomentOne",
                                         config: ReferenceConfig(scheme: scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func achievementMomentOfTwo(scheme: ReferenceScheme) {
            ReferenceImage.renderAndSave(Self.moment([Self.firstSoul, Self.steady]), named: "achievementMomentOfTwo",
                                         config: ReferenceConfig(scheme: scheme))
        }
    }
}
