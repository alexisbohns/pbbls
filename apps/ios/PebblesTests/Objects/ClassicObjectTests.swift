import CoreGraphics
import Foundation
import Testing
@testable import Pebbles

/// `classic`, today's card on the moment object contract (#1743): the opened
/// page keeps the model the Path drew, and its aspect is the Spine card's.
@Suite("Classic object")
struct ClassicObjectTests {

    private static let date = Date(timeIntervalSince1970: 1_791_000_000)

    // MARK: - The seeded open

    /// The held card opens drawn from the Path's summary (`MomentDetail(seed:)`)
    /// and the load replaces it with `v_moments_full`'s detail: the model
    /// resolved from the summary is the one the opened page resolves from the
    /// detail built from it, so the card never swaps model when the load lands.
    /// `test-words` needs the excerpt: it resolves on the Path (the row has
    /// one), so it must resolve on the seeded and the loaded card too.
    @Test("a seeded open keeps the model the Path drew",
          arguments: ["null", #""classic""#, #""future-model""#, #""test-words""#])
    func seedKeepsTheModel(_ skinLiteral: String) throws {
        let summary = try #require(try JSONDecoder()
            .decode([MomentSummary].self, from: PebbleSkinFixtures.pathRow(skinLiteral: skinLiteral)).first)
        let seed = try #require(MomentDetail(seed: summary))
        let seedPebble = try #require(seed.pebble)
        let loaded = try JSONDecoder().decode(MomentDetail.self,
                                              from: PebbleSkinFixtures.detailRow(skinLiteral: skinLiteral))
        let loadedPebble = try #require(loaded.pebble)

        let registry = MomentObjectStubs.registry
        let onPath = MomentObjects.resolve(summary.pebble?.skin,
                                           for: MomentObjectSnapshot(summary: summary, ratio: nil), among: registry)
        // The opened page resolves as `CardRecto` does: the detail's skin, the
        // snapshot of `MomentSummary(detail:)`.
        let seeded = MomentObjects.resolve(seedPebble.skin,
                                           for: MomentObjectSnapshot(summary: MomentSummary(detail: seed), ratio: nil),
                                           among: registry)
        let landed = MomentObjects.resolve(loadedPebble.skin,
                                           for: MomentObjectSnapshot(summary: MomentSummary(detail: loaded),
                                                                     ratio: nil),
                                           among: registry)
        #expect(ObjectIdentifier(onPath) == ObjectIdentifier(seeded))
        #expect(ObjectIdentifier(onPath) == ObjectIdentifier(landed))
        #expect(seedPebble.skin == summary.pebble?.skin)
    }

    @Test("a seeded detail gives back its summary's excerpt and voice, and the Path's snapshot")
    func seedIsLossless() throws {
        let summary = MomentSummary(
            id: UUID(), name: "Lyon", happenedAt: Self.date, createdAt: Self.date,
            firstSnapPath: "owner/moment/photo.jpg",
            pebble: MomentSummary.PebbleSummary(
                id: UUID(), intensity: 3, positiveness: -1, visibility: .private,
                emotion: EmotionRef(id: UUID(), slug: "calm", name: "Calm"), glyph: nil,
                souls: [PathSoul(id: UUID(), name: "Ana", glyphId: UUID())], skin: "classic"),
            hasVoice: true, excerpt: "The rails hummed all the way.")
        let seed = try #require(MomentDetail(seed: summary))
        let back = MomentSummary(detail: seed)
        #expect(back.excerpt == "The rails hummed all the way.")
        #expect(back.hasVoice)
        #expect(MomentObjectSnapshot(summary: back, ratio: 1.5) == MomentObjectSnapshot(summary: summary, ratio: 1.5))
    }

    @Test("a loaded detail carries nothing of a seed")
    func loadedHasNoSeed() throws {
        let loaded = try JSONDecoder().decode(MomentDetail.self,
                                              from: PebbleSkinFixtures.detailRow(skinLiteral: "null"))
        #expect(loaded.seeded == nil)
        #expect(MomentSummary(detail: loaded).hasVoice == false)
    }

    // MARK: - Aspect

    private static func snapshot(intensity: Int, ratio: CGFloat?) -> MomentObjectSnapshot {
        let summary = MomentSummary(
            id: UUID(), name: "A moment", happenedAt: date, createdAt: date,
            firstSnapPath: ratio == nil ? nil : "owner/moment/photo.jpg",
            pebble: MomentSummary.PebbleSummary(id: UUID(), intensity: intensity, positiveness: 0,
                                                visibility: .private, emotion: nil, glyph: nil, souls: []))
        return MomentObjectSnapshot(summary: summary, ratio: ratio)
    }

    @Test("classic's aspect is the Spine card's at its intensity's cap",
          arguments: [1, 2, 3], [CGFloat(2) / 3, 1, CGFloat(16) / 9, nil])
    func classicAspectMatchesCardSizes(_ intensity: Int, _ ratio: CGFloat?) {
        let size = CardSizes.cardSize(intensity: intensity, ratio: ratio, column: .greatestFiniteMagnitude)
        let aspect = ClassicObject.aspect(for: Self.snapshot(intensity: intensity, ratio: ratio))
        #expect(abs(aspect - size.width / size.height) < 0.0001)
    }

    @Test("a portrait photo makes a taller card than a landscape one")
    func classicAspectFollowsTheRatio() {
        let portrait = ClassicObject.aspect(for: Self.snapshot(intensity: 2, ratio: CGFloat(2) / 3))
        let square = ClassicObject.aspect(for: Self.snapshot(intensity: 2, ratio: nil))
        let landscape = ClassicObject.aspect(for: Self.snapshot(intensity: 2, ratio: CGFloat(16) / 9))
        #expect(portrait < square)
        #expect(square < landscape)
    }

    // MARK: - Forms

    @Test("the Path form caps u at 4.4; the opened form scales with the width")
    func unitsByForm() {
        #expect(ClassicObject.u(width: 280, form: .path) == 4)
        #expect(ClassicObject.u(width: 400, form: .path) == 4.4)
        #expect(ClassicObject.u(width: 350, form: .opened) == CardLayout.u(cardWidth: 350))
    }

    @Test("a snapshot knows whether its moment has a pebble")
    func snapshotHasPebble() {
        #expect(Self.snapshot(intensity: 2, ratio: nil).hasPebble)
        let bare = MomentSummary(id: UUID(), name: nil, happenedAt: Self.date, createdAt: Self.date,
                                 firstSnapPath: nil, pebble: nil)
        let snapshot = MomentObjectSnapshot(summary: bare, ratio: nil)
        #expect(!snapshot.hasPebble)
        #expect(snapshot.valence == .neutralMedium)
    }
}
