import Foundation
import Testing
@testable import Pebbles

/// The card model proposal (spec "The proposal"): content first, domains
/// second, and the proposal is always a model whose needs the moment meets.
@Suite("Moment object proposal")
struct MomentObjectProposalTests {

    struct Row: CustomTestStringConvertible, Sendable {
        let photo: Bool
        let words: Bool
        let voice: Bool
        let domains: Set<String>
        let expected: String

        init(_ photo: Bool, _ words: Bool, _ voice: Bool, _ domains: Set<String>, _ expected: String) {
            self.photo = photo
            self.words = words
            self.voice = voice
            self.domains = domains
            self.expected = expected
        }

        var testDescription: String {
            "photo \(photo), words \(words), voice \(voice), domains \(domains.sorted()) → \(expected)"
        }
    }

    private static let date = Date(timeIntervalSince1970: 1_791_000_000)

    private static func fixtureSnapshot(photo: Bool, words: Bool, voice: Bool) -> MomentObjectSnapshot {
        let summary = MomentSummary(
            id: UUID(), name: "A moment", happenedAt: date, createdAt: date,
            firstSnapPath: photo ? "owner/moment/photo.jpg" : nil,
            pebble: MomentSummary.PebbleSummary(id: UUID(), intensity: 2, positiveness: 1, visibility: .private,
                                                emotion: nil, glyph: nil, souls: []),
            hasVoice: voice, excerpt: words ? "A few words." : nil)
        return MomentObjectSnapshot(summary: summary, ratio: photo ? 1.5 : nil)
    }

    private static let domainSets: [Set<String>] = [[], ["family"], ["travel"], ["work"]]

    /// Every photo × words × voice × domain set; `expected` is unused here.
    private static var combinations: [Row] {
        var all: [Row] = []
        for photo in [false, true] {
            for words in [false, true] {
                for voice in [false, true] {
                    for domains in domainSets {
                        all.append(Row(photo, words, voice, domains, ""))
                    }
                }
            }
        }
        return all
    }

    @Test("the proposal follows the rules in order", arguments: [
        Row(false, false, true, [], "cassette"),
        Row(false, true, true, [], "cassette"),
        Row(false, true, false, [], "telegram"),
        Row(false, false, false, [], "tag"),
        Row(false, true, false, ["family"], "telegram"),
        Row(true, false, false, ["family"], "old-print"),
        Row(true, false, false, ["identity"], "old-print"),
        Row(true, false, false, ["spirituality"], "old-print"),
        Row(true, false, false, ["travel"], "tag"),
        Row(true, false, false, ["hobbies"], "tag"),
        Row(true, false, false, ["fitness"], "tag"),
        Row(true, false, false, ["travel", "family"], "old-print"),
        Row(true, false, false, ["work"], "instant"),
        Row(true, false, false, [], "instant"),
        Row(true, true, true, ["friends"], "instant")
    ])
    func table(_ row: Row) {
        let slug = MomentObjectProposal.slug(hasPhoto: row.photo, hasWords: row.words, hasVoice: row.voice,
                                             domainSlugs: row.domains)
        #expect(slug == row.expected)
    }

    @Test("the proposal is always a registered model whose needs the moment meets")
    func proposalAlwaysMeetsNeeds() throws {
        for combo in Self.combinations {
            let snapshot = Self.fixtureSnapshot(photo: combo.photo, words: combo.words, voice: combo.voice)
            let slug = MomentObjectProposal.slug(for: snapshot, domainSlugs: combo.domains)
            let model = try #require(MomentObjects.all.first { $0.slug == slug },
                                     "\(slug) is not registered")
            #expect(model.needs.met(by: snapshot),
                    "\(slug) unmet for photo \(combo.photo), words \(combo.words), voice \(combo.voice)")
        }
    }

    @Test("the snapshot overload reads the snapshot's photo, words and voice")
    func snapshotOverloadAgrees() {
        for combo in Self.combinations {
            let snapshot = Self.fixtureSnapshot(photo: combo.photo, words: combo.words, voice: combo.voice)
            let fromFlags = MomentObjectProposal.slug(hasPhoto: combo.photo, hasWords: combo.words,
                                                      hasVoice: combo.voice, domainSlugs: combo.domains)
            #expect(MomentObjectProposal.slug(for: snapshot, domainSlugs: combo.domains) == fromFlags)
        }
    }
}
