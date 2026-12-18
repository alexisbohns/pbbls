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

    @Test("no slug draws the proposal")
    func resolveNil() {
        let type = MomentObjects.resolve(nil, for: Self.snapshot(photo: true, words: false, voice: false))
        #expect(type == InstantObject.self)
    }

    @Test("a slug this build does not know draws the proposal")
    func resolveUnknown() {
        let type = MomentObjects.resolve("polaroid-from-the-future",
                                         for: Self.snapshot(photo: false, words: false, voice: false))
        #expect(type == TagObject.self)
    }

    @Test("classic resolves to classic")
    func resolveClassic() {
        let type = MomentObjects.resolve("classic", for: Self.snapshot(photo: false, words: true, voice: true))
        #expect(type == ClassicObject.self)
        #expect(type.slug == "classic")
    }

    @Test("a model whose photo need is unmet draws the proposal; met, it draws itself")
    func resolveUnmetPhoto() {
        let registry = MomentObjectStubs.registry
        let bare = MomentObjects.resolve("test-photo", for: Self.snapshot(photo: false, words: false, voice: false),
                                         among: registry)
        let photo = MomentObjects.resolve("test-photo", for: Self.snapshot(photo: true, words: false, voice: false),
                                          among: registry)
        #expect(bare == TagObject.self)
        #expect(photo == PhotoStubObject.self)
    }

    @Test("a model that needs words draws the proposal without an excerpt")
    func resolveUnmetWords() {
        let registry = MomentObjectStubs.registry
        #expect(MomentObjects.resolve("test-words", for: Self.snapshot(photo: false, words: false, voice: false),
                                      among: registry) == TagObject.self)
        #expect(MomentObjects.resolve("test-words", for: Self.snapshot(photo: false, words: true, voice: false),
                                      among: registry) == WordsStubObject.self)
    }

    @Test("a known model whose needs are unmet draws the proposal for the content")
    func resolveUnmetGivesProposal() {
        #expect(MomentObjects.resolve("instant", for: Self.snapshot(photo: false, words: true, voice: false))
            == TelegramObject.self)
        #expect(MomentObjects.resolve("telegram", for: Self.snapshot(photo: true, words: false, voice: false))
            == InstantObject.self)
        #expect(MomentObjects.resolve("cassette", for: Self.snapshot(photo: false, words: false, voice: false))
            == TagObject.self)
        #expect(MomentObjects.resolve("old-print", for: Self.snapshot(photo: false, words: false, voice: true))
            == CassetteObject.self)
    }

    @Test("a known model whose needs are met draws itself")
    func resolveMetKeeps() {
        #expect(MomentObjects.resolve("tag", for: Self.snapshot(photo: true, words: false, voice: false))
            == TagObject.self)
        #expect(MomentObjects.resolve("cassette", for: Self.snapshot(photo: false, words: false, voice: true))
            == CassetteObject.self)
    }

    // (photo, words, voice, the content proposal)
    // swiftlint:disable:next large_tuple
    private static let proposals: [(Bool, Bool, Bool, any MomentObject.Type)] = [
        (true, false, false, InstantObject.self), (false, true, false, TelegramObject.self),
        (false, false, true, CassetteObject.self), (false, false, false, TagObject.self)
    ]

    @Test("no slug and an unknown slug draw the proposal; only a stored classic draws classic")
    func resolveNilAndUnknownDrawProposal() {
        for (photo, words, voice, expected) in Self.proposals {
            let snapshot = Self.snapshot(photo: photo, words: words, voice: voice)
            #expect(MomentObjects.resolve(nil, for: snapshot) == expected)
            #expect(MomentObjects.resolve("future-model", for: snapshot) == expected)
            #expect(MomentObjects.resolve("classic", for: snapshot) == ClassicObject.self)
        }
    }

    // MARK: - The Path's rule

    private static func summary(photo: Bool, words: Bool, voice: Bool, pebble: Bool = true,
                                skin: String? = nil) -> MomentSummary {
        MomentSummary(
            id: UUID(), name: "A moment", happenedAt: date, createdAt: date,
            firstSnapPath: photo ? "owner/moment/photo.jpg" : nil,
            pebble: pebble ? MomentSummary.PebbleSummary(id: UUID(), intensity: 2, positiveness: 1,
                                                         visibility: .private, emotion: nil, glyph: nil,
                                                         souls: [], skin: skin) : nil,
            hasVoice: voice, excerpt: words ? "A few words." : nil)
    }

    /// Part C2 (decision log 2026-12-17, amended spec): a moment with no
    /// pebble has no skin, so it draws its proposal, unsealed.
    @Test("a moment with no pebble draws its proposal: words, photo, voice, nothing")
    func bareMomentDrawsItsProposal() {
        let words = Self.summary(photo: false, words: true, voice: false, pebble: false)
        let photo = Self.summary(photo: true, words: false, voice: false, pebble: false)
        let voice = Self.summary(photo: false, words: false, voice: true, pebble: false)
        let nothing = Self.summary(photo: false, words: false, voice: false, pebble: false)
        #expect(MomentObjects.resolve(nil, for: MomentObjectSnapshot(summary: words, ratio: nil))
            == TelegramObject.self)
        #expect(MomentObjects.resolve(nil, for: MomentObjectSnapshot(summary: photo, ratio: 1.5))
            == InstantObject.self)
        #expect(MomentObjects.resolve(nil, for: MomentObjectSnapshot(summary: voice, ratio: nil))
            == CassetteObject.self)
        #expect(MomentObjects.resolve(nil, for: MomentObjectSnapshot(summary: nothing, ratio: nil))
            == TagObject.self)
        for moment in [words, photo, voice, nothing] {
            #expect(MomentObjects.drawsObject(moment))
        }
    }

    @Test("bare moments make their proposals' grains")
    func bareGrains() {
        let photo = Self.summary(photo: true, words: false, voice: false, pebble: false)
        let words = Self.summary(photo: false, words: true, voice: false, pebble: false)
        #expect(MomentObjects.grains(for: [photo, words]) == [.paper, .fibre])
    }

    @Test("a pebble draws an object unless it stored classic and has no photo")
    func drawsObjectFollowsResolve() {
        #expect(MomentObjects.drawsObject(Self.summary(photo: false, words: false, voice: false)))
        #expect(MomentObjects.drawsObject(Self.summary(photo: false, words: true, voice: false, skin: "instant")))
        #expect(MomentObjects.drawsObject(Self.summary(photo: true, words: false, voice: false, skin: "classic")))
        #expect(!MomentObjects.drawsObject(Self.summary(photo: false, words: true, voice: true, skin: "classic")))
    }

    @Test("a week of moments with no stored model makes its proposals' grains")
    func grainsCountProposals() {
        let week = [Self.summary(photo: true, words: false, voice: false),
                    Self.summary(photo: false, words: true, voice: false),
                    Self.summary(photo: false, words: false, voice: true)]
        #expect(MomentObjects.grains(for: week) == [.paper, .fibre, .plastic])
        #expect(MomentObjects.grains(for: [Self.summary(photo: false, words: false, voice: false, skin: "classic")])
            .isEmpty)
    }

    // MARK: - Allowed, registered, proposal

    @Test("the picker offers the models the content meets, in registry order, classic last")
    func allowedFiltersNeeds() {
        let slugs = { (photo: Bool, words: Bool, voice: Bool) in
            MomentObjects.allowed(for: Self.snapshot(photo: photo, words: words, voice: voice)).map { $0.slug }
        }
        #expect(slugs(true, false, false) == ["instant", "old-print", "tag", "classic"])
        #expect(slugs(false, true, false) == ["tag", "telegram", "classic"])
        #expect(slugs(false, false, true) == ["tag", "cassette", "classic"])
    }

    @Test("a registered slug gives its model; an unknown one gives none")
    func registered() {
        #expect(MomentObjects.registered("telegram") == TelegramObject.self)
        #expect(MomentObjects.registered("classic") == ClassicObject.self)
        #expect(MomentObjects.registered("future-model") == nil)
    }

    @Test("the proposal weighs domains only with a photo")
    func proposalReadsDomains() {
        let photo = Self.snapshot(photo: true, words: true, voice: false)
        #expect(MomentObjects.proposal(for: photo, domainSlugs: ["family"]) == OldPrintObject.self)
        #expect(MomentObjects.proposal(for: photo, domainSlugs: ["travel"]) == TagObject.self)
        #expect(MomentObjects.proposal(for: photo, domainSlugs: []) == InstantObject.self)
        let words = Self.snapshot(photo: false, words: true, voice: false)
        #expect(MomentObjects.proposal(for: words, domainSlugs: ["family"]) == TelegramObject.self)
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

// MARK: - Bare moments (part C2)

extension MomentObjectsTests {
    /// Part C2: the bare page draws the object the Path drew, so the flight
    /// lands on the same model. A bare moment's `path_moments` row and its
    /// `v_moments_full` payload, verbatim (photo only, and words only).
    @Test("a bare moment's Path row and its opened detail give the same snapshot and model")
    @MainActor
    func bareSnapshotsAgree() throws {
        let rows = try JSONDecoder().decode([MomentSummary].self, from: MomentFixtures.pathMoments)
        let photoId = "1c8d4a6f-3e52-4b9f-a07c-2d3e4f5a6b7c"
        let photoRow = try #require(rows.first { $0.id.uuidString.lowercased() == photoId })
        let photoDetail = try JSONDecoder().decode(MomentDetail.self, from: MomentFixtures.photoOnlyMoment)
        let wordsRow = try #require(try JSONDecoder().decode([MomentSummary].self, from: Self.bareWordsRow).first)
        let wordsDetail = try JSONDecoder().decode(MomentDetail.self, from: Self.bareWordsDetail)
        for (row, detail) in [(photoRow, photoDetail), (wordsRow, wordsDetail)] {
            #expect(row.pebble == nil && detail.pebble == nil)
            let fromRow = MomentObjectSnapshot(summary: row, ratio: nil)
            let fromDetail = MomentObjectSnapshot(summary: MomentSummary(detail: detail), ratio: nil)
            #expect(fromRow == fromDetail)
            #expect(!fromRow.hasPebble)
            #expect(MomentObjects.resolve(nil, for: fromRow) == MomentObjects.resolve(nil, for: fromDetail))
            #expect(CardRecto.model(detail: detail, pebble: nil, given: nil)
                == MomentObjects.resolve(nil, for: fromRow))
        }
        #expect(MomentObjects.resolve(nil, for: MomentObjectSnapshot(summary: wordsRow, ratio: nil))
            == TelegramObject.self)
    }

    private static let bareWordsRow = Data("""
    [{"id": "2d9e5b70-4f63-4ca0-b18d-3e4f5a6b7c8d", "name": "Quiet evening",
      "happened_at": "2026-09-30T21:15:07+00:00", "created_at": "2026-09-30T21:15:07.123456+00:00",
      "first_snap_path": null, "pebble": null, "has_voice": false, "excerpt": "Rain on the window."}]
    """.utf8)

    private static let bareWordsDetail = Data("""
    {"id": "2d9e5b70-4f63-4ca0-b18d-3e4f5a6b7c8d", "user_id": "5f0e1d2c-3b4a-4958-8776-655443322110",
     "name": "Quiet evening", "description": "Rain on the window.", "happened_at": "2026-09-30T21:15:07+00:00",
     "hidden_at": null, "created_at": "2026-09-30T21:15:07.123456+00:00",
     "updated_at": "2026-09-30T21:15:07.123456+00:00", "snaps": [], "pebble": null}
    """.utf8)
}
