import Foundation
import Testing
@testable import Pebbles

/// The contract's part 2 additions (#1751): which models wear the card shell,
/// their names, and the stone seed and valence a model reads from its snapshot.
@Suite("Moment object contract")
struct MomentObjectContractTests {

    private static let date = Date(timeIntervalSince1970: 1_791_000_000)

    @Test("only classic wears the card shell")
    func onlyClassicWearsTheShell() {
        for type in MomentObjects.all {
            #expect(type.wearsCardShell == (ObjectIdentifier(type) == ObjectIdentifier(ClassicObject.self)),
                    "\(type.slug)")
        }
        #expect(ClassicObject.wearsCardShell)
        #expect(!BareStubObject.wearsCardShell)
    }

    @Test("every model has its own name")
    func displayNamesAreUnique() {
        let names = MomentObjects.all.map { String(localized: $0.displayName) }
        #expect(Set(names).count == names.count)
        #expect(names.allSatisfy { !$0.isEmpty })
    }

    /// `SpineStone(moment:)` seeds with `StableHash.seed(moment.pebble?.id ?? moment.id)`.
    @Test("the stone seed is the Spine stone's")
    func seedMatchesSpineStone() throws {
        let fixture = try #require(SpineFixtureWeek.moments.first { $0.pebble != nil })
        let pebble = try #require(fixture.pebble)
        #expect(MomentObjectSnapshot(summary: fixture, ratio: nil).stoneSeed == StableHash.seed(pebble.id))

        let blank = MomentSummary(id: UUID(), name: nil, happenedAt: Self.date, createdAt: Self.date,
                                  firstSnapPath: "owner/moment/photo.jpg", pebble: nil, hasVoice: false, excerpt: nil)
        #expect(MomentObjectSnapshot(summary: blank, ratio: 1).stoneSeed == StableHash.seed(blank.id))
    }

    @Test("the snapshot keeps the pebble's id, for its stone, the moment's without a pebble")
    func stoneId() throws {
        let row = try #require(try JSONDecoder()
            .decode([MomentSummary].self, from: PebbleSkinFixtures.pathRow(skinLiteral: "null")).first)
        let detail = try JSONDecoder().decode(MomentDetail.self,
                                              from: PebbleSkinFixtures.detailRow(skinLiteral: "null"))
        let onPath = MomentObjectSnapshot(summary: row, ratio: nil)
        #expect(onPath.stoneId == row.pebble?.id)
        #expect(MomentObjectSnapshot(summary: MomentSummary(detail: detail), ratio: nil).stoneId == onPath.stoneId)
    }

    /// The opened page builds its snapshot from `v_moments_full`'s detail; its
    /// stone must be the one the Path drew from the `path_moments` row.
    @Test("the seed from the detail is the seed from the Path")
    func seedFromDetailIsSeedFromPath() throws {
        let row = try #require(try JSONDecoder()
            .decode([MomentSummary].self, from: PebbleSkinFixtures.pathRow(skinLiteral: "null")).first)
        let detail = try JSONDecoder().decode(MomentDetail.self,
                                              from: PebbleSkinFixtures.detailRow(skinLiteral: "null"))
        let onPath = MomentObjectSnapshot(summary: row, ratio: nil).stoneSeed
        #expect(MomentObjectSnapshot(summary: MomentSummary(detail: detail), ratio: nil).stoneSeed == onPath)
        let seeded = try #require(MomentDetail(seed: row))
        #expect(MomentObjectSnapshot(summary: MomentSummary(detail: seeded), ratio: nil).stoneSeed == onPath)
    }

    @Test("the valence is the pebble's", arguments: [(1, -1), (2, 0), (3, 1), (1, 1), (3, -1)])
    func valenceMatchesPebble(_ pair: (Int, Int)) {
        let pebble = MomentSummary.PebbleSummary(id: UUID(), intensity: pair.0, positiveness: pair.1,
                                                 visibility: .private, emotion: nil, glyph: nil, souls: [])
        let summary = MomentSummary(id: UUID(), name: nil, happenedAt: Self.date, createdAt: Self.date,
                                    firstSnapPath: nil, pebble: pebble, hasVoice: false, excerpt: nil)
        #expect(MomentObjectSnapshot(summary: summary, ratio: nil).valence == pebble.valence)
    }

    // MARK: - Unsealed

    /// Part C2: a moment with no pebble keeps its mark's room, so the mark
    /// lands in place with no reflow.
    @Test("an unsealed object keeps the sealed one's aspect")
    @MainActor
    func unsealedKeepsAspect() {
        let pairs = zip(ObjectReferenceFixtures.coverage(pebble: true),
                        ObjectReferenceFixtures.coverage(pebble: false))
        for type in MomentObjects.all {
            for (sealed, unsealed) in pairs where type.needs.met(by: sealed) {
                #expect(!unsealed.hasPebble)
                #expect(type.aspect(for: unsealed) == type.aspect(for: sealed), "\(type.slug)")
            }
        }
    }

    @Test("a context built without a landing has its mark laid")
    func contextDefaultsToLaid() {
        let context = MomentObjectContext(palette: nil, families: [], soulNames: [:], soulGlyphs: [:], soulOrder: [])
        #expect(context.markLanding == 1)
    }

    // MARK: - drawsObject

    private static func moment(photo: Bool, skin: String?) -> MomentSummary {
        MomentSummary(id: UUID(), name: "A moment", happenedAt: date, createdAt: date,
                      firstSnapPath: photo ? "owner/moment/photo.jpg" : nil,
                      pebble: MomentSummary.PebbleSummary(id: UUID(), intensity: 2, positiveness: 0,
                                                          visibility: .private, emotion: nil, glyph: nil, souls: [],
                                                          skin: skin),
                      hasVoice: false, excerpt: nil)
    }

    @Test("the Path draws an object for a photo or a model other than classic, the proposal included")
    func drawsObject() {
        let stubs = MomentObjectStubs.registry
        #expect(MomentObjects.drawsObject(Self.moment(photo: false, skin: "test-bare"), among: stubs))
        #expect(!MomentObjects.drawsObject(Self.moment(photo: false, skin: "classic"), among: stubs))
        #expect(MomentObjects.drawsObject(Self.moment(photo: false, skin: nil), among: stubs))
        #expect(MomentObjects.drawsObject(Self.moment(photo: false, skin: "future-model"), among: stubs))
        #expect(MomentObjects.drawsObject(Self.moment(photo: true, skin: nil), among: stubs))
        #expect(MomentObjects.drawsObject(Self.moment(photo: true, skin: "test-bare"), among: stubs))
    }
}
