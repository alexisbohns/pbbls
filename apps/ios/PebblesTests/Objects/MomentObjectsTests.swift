import Foundation
import Testing
@testable import Pebbles

/// The moment object contract (#1743, spec "The contract"): what a model
/// needs, how a slug resolves to a model, and the snapshot a model draws.
@Suite("Moment objects")
struct MomentObjectsTests {

    private static let date = Date(timeIntervalSince1970: 1_791_000_000)

    private static func snapshot(photo: Bool, words: Bool, voice: Bool) -> MomentObjectSnapshot {
        let summary = MomentSummary(
            id: UUID(), name: "A moment", happenedAt: date, createdAt: date,
            firstSnapPath: photo ? "owner/moment/photo.jpg" : nil,
            pebble: MomentSummary.PebbleSummary(id: UUID(), intensity: 2, positiveness: 1, visibility: .private,
                                                emotion: nil, glyph: nil, souls: []),
            hasVoice: voice, excerpt: words ? "A few words." : nil)
        return MomentObjectSnapshot(summary: summary, ratio: photo ? 1.5 : nil)
    }

    // MARK: - Needs

    @Test("needs are met by the snapshot's photo, words and voice", arguments: [
        // (photo need, words, voice, snapshot photo, words, voice, met)
        (MomentObjectNeeds.Presence.required, false, false, true, false, false, true),
        (.required, false, false, false, false, false, false),
        (.forbidden, false, false, true, false, false, false),
        (.forbidden, false, false, false, false, false, true),
        (.either, false, false, true, false, false, true),
        (.either, false, false, false, false, false, true),
        (.either, true, false, false, true, false, true),
        (.either, true, false, false, false, false, false),
        (.either, false, true, false, false, true, true),
        (.either, false, true, false, false, false, false),
        (.forbidden, true, false, false, true, true, true),
        (.forbidden, true, false, true, true, false, false),
        (.required, true, true, true, true, true, true),
        (.required, true, true, true, false, true, false)
    ])
    // swiftlint:disable:next large_tuple
    func needsMet(_ row: (MomentObjectNeeds.Presence, Bool, Bool, Bool, Bool, Bool, Bool)) {
        let needs = MomentObjectNeeds(photo: row.0, words: row.1, voice: row.2)
        #expect(needs.met(by: Self.snapshot(photo: row.3, words: row.4, voice: row.5)) == row.6)
    }

    // MARK: - Resolve

    @Test("no slug draws classic")
    func resolveNil() {
        let type = MomentObjects.resolve(nil, for: Self.snapshot(photo: true, words: false, voice: false))
        #expect(type == ClassicObject.self)
    }

    @Test("a slug this build does not know draws classic")
    func resolveUnknown() {
        let type = MomentObjects.resolve("polaroid-from-the-future",
                                         for: Self.snapshot(photo: false, words: false, voice: false))
        #expect(type == ClassicObject.self)
    }

    @Test("classic resolves to classic")
    func resolveClassic() {
        let type = MomentObjects.resolve("classic", for: Self.snapshot(photo: false, words: true, voice: true))
        #expect(type == ClassicObject.self)
        #expect(type.slug == "classic")
    }

    @Test("a model whose photo need is unmet draws classic; met, it draws itself")
    func resolveUnmetPhoto() {
        let registry = MomentObjectStubs.registry
        let bare = MomentObjects.resolve("test-photo", for: Self.snapshot(photo: false, words: false, voice: false),
                                         among: registry)
        let photo = MomentObjects.resolve("test-photo", for: Self.snapshot(photo: true, words: false, voice: false),
                                          among: registry)
        #expect(bare == ClassicObject.self)
        #expect(photo == PhotoStubObject.self)
    }

    @Test("a model that needs words draws classic without an excerpt")
    func resolveUnmetWords() {
        let registry = MomentObjectStubs.registry
        #expect(MomentObjects.resolve("test-words", for: Self.snapshot(photo: false, words: false, voice: false),
                                      among: registry) == ClassicObject.self)
        #expect(MomentObjects.resolve("test-words", for: Self.snapshot(photo: false, words: true, voice: false),
                                      among: registry) == WordsStubObject.self)
    }

    @Test("every registered slug is unique")
    func slugsAreUnique() {
        let slugs = MomentObjects.all.map { $0.slug }
        #expect(!slugs.isEmpty)
        #expect(Set(slugs).count == slugs.count)
    }

    // MARK: - Snapshot

    @Test("a moment's Path row and its opened detail give the same snapshot")
    func snapshotFromSummaryAndDetailMatch() throws {
        // The same moment as path_moments and v_moments_full emit it.
        let row = try #require(try JSONDecoder()
            .decode([MomentSummary].self, from: PebbleSkinFixtures.pathRow(skinLiteral: #""classic""#)).first)
        let detail = try JSONDecoder().decode(MomentDetail.self,
                                              from: PebbleSkinFixtures.detailRow(skinLiteral: #""classic""#))
        let fromRow = MomentObjectSnapshot(summary: row, ratio: nil)
        #expect(fromRow == MomentObjectSnapshot(summary: MomentSummary(detail: detail), ratio: nil))
        #expect(fromRow.excerpt == "Coffee with Ana before the train.")
        #expect(fromRow.souls.map(\.name) == ["Ana"])
    }

    @Test("a Path soul's glyph id never makes its snapshot differ from the opened page's")
    func snapshotIgnoresSoulGlyphId() throws {
        let row0 = try #require(String(bytes: PebbleSkinFixtures.pathRow(skinLiteral: "null"), encoding: .utf8))
        let glyphed = row0
            .replacingOccurrences(of: #""name": "Ana", "glyph_id": null"#,
                                  with: #""name": "Ana", "glyph_id": "5b0e7a52-3c1f-4c1e-9a3e-2f1f4c7d9b10""#)
        let row = try #require(try JSONDecoder().decode([MomentSummary].self, from: Data(glyphed.utf8)).first)
        #expect(row.pebble?.souls.first?.glyphId != nil)
        let detail = try JSONDecoder().decode(MomentDetail.self,
                                              from: PebbleSkinFixtures.detailRow(skinLiteral: "null"))
        #expect(MomentObjectSnapshot(summary: row, ratio: nil)
            == MomentObjectSnapshot(summary: MomentSummary(detail: detail), ratio: nil))
    }

    @Test("a long note cut by the database and by the opened page gives the same snapshot")
    func snapshotFromSummaryAndDetailMatchLongNote() throws {
        let detail = HeldCardFixtures.longNote
        let pebble = try #require(detail.pebble)
        // path_moments' row for this moment: `private.excerpt(description, 160)`, cut on a word.
        let row = MomentSummary(
            id: detail.id, name: detail.name, happenedAt: detail.happenedAt, createdAt: detail.createdAt,
            firstSnapPath: detail.snaps.first?.storagePath,
            pebble: MomentSummary.PebbleSummary(
                id: pebble.id, intensity: pebble.intensity, positiveness: pebble.positiveness,
                visibility: pebble.visibility, emotion: pebble.emotion, glyph: pebble.glyph,
                souls: pebble.souls.map { PathSoul(id: $0.id, name: $0.name, glyphId: nil) }),
            hasVoice: true,
            excerpt: "We walked down to the fountain a little before the lights came on. Ana had brought a "
                + "thermos of tea and Elio a bag of small oranges. Nobody said much for a")
        let ratio = HeldCardFixtures.ratio(HeldCardFixtures.fountain)
        let fromRow = MomentObjectSnapshot(summary: row, ratio: ratio)
        #expect(fromRow == MomentObjectSnapshot(summary: MomentSummary(detail: detail), ratio: ratio))
        #expect(fromRow.hasPhoto)
        #expect(fromRow.hasVoice)
        #expect(fromRow.intensity == 2)
        #expect(fromRow.positiveness == 1)
    }

    @Test("a moment with no pebble draws as the Spine's blank card: medium, neutral, no emotion")
    func snapshotWithoutPebble() {
        let summary = MomentSummary(id: UUID(), name: nil, happenedAt: Self.date, createdAt: Self.date,
                                    firstSnapPath: "owner/moment/photo.jpg", pebble: nil)
        let snapshot = MomentObjectSnapshot(summary: summary, ratio: 1.5)
        #expect(snapshot.intensity == 2)
        #expect(snapshot.positiveness == 0)
        #expect(!snapshot.hasPebble)
        #expect(snapshot.valence == .neutralMedium)
        #expect(snapshot.emotion == nil)
        #expect(snapshot.glyph == nil)
        #expect(snapshot.souls.isEmpty)
        #expect(snapshot.hasPhoto)
        #expect(snapshot.photoRatio == 1.5)
    }
}
