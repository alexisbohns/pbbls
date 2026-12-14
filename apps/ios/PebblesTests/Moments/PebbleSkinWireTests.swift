import Foundation
import Testing
@testable import Pebbles

/// `pebbles.skin` and `path_moments.excerpt` on the wire (#1743): the readers
/// take every shape the database emits, including today's production rows
/// that carry neither key, and the writer omits a skin it was not given, so
/// `complete_pebble` keeps the stored one.
@Suite("Pebble skin on the wire")
struct PebbleSkinWireTests {

    private static let momentId = UUID(uuidString: "daa2a992-16d1-459a-90d0-e3d42fb863a9")!

    @Test("path_moments and v_moments_full decode every skin shape the database emits")
    func foreignPayloads() throws {
        // Today's production payload: no `skin` key, no `excerpt` column.
        let todayRows = try JSONDecoder().decode([MomentSummary].self, from: MomentFixtures.Captured.pathMoments)
        let todayRow = try #require(todayRows.first)
        #expect(try #require(todayRow.pebble).skin == nil)
        #expect(todayRow.excerpt == nil)
        let todayDetail = try JSONDecoder().decode(MomentDetail.self, from: MomentFixtures.Captured.detailCompleted)
        #expect(try #require(todayDetail.pebble).skin == nil)

        let cases: [(literal: String, expected: String?)] = [
            ("null", nil),
            (#""instant""#, "instant"),
            (#""future-model""#, "future-model")
        ]
        for (literal, expected) in cases {
            let rows = try JSONDecoder().decode([MomentSummary].self,
                                                from: PebbleSkinFixtures.pathRow(skinLiteral: literal))
            #expect(try #require(rows.first?.pebble).skin == expected)
            let detail = try JSONDecoder().decode(MomentDetail.self,
                                                  from: PebbleSkinFixtures.detailRow(skinLiteral: literal))
            #expect(try #require(detail.pebble).skin == expected)
        }
    }

    @Test("path_moments.excerpt decodes present, null and absent")
    func excerptDecodes() throws {
        let present = try JSONDecoder().decode([MomentSummary].self,
                                               from: PebbleSkinFixtures.pathRow(skinLiteral: "null"))
        #expect(try #require(present.first).excerpt == "Coffee with Ana before the train.")
        let rows = try JSONDecoder().decode([MomentSummary].self, from: PebbleSkinFixtures.pathExcerpts)
        try #require(rows.count == 2)
        #expect(rows[1].excerpt == nil)
        let absent = try JSONDecoder().decode([MomentSummary].self, from: MomentFixtures.Captured.pathMomentsVoice)
        #expect(absent.allSatisfy { $0.excerpt == nil })
    }

    @Test("a moment with no pebble keeps its excerpt")
    func noPebbleKeepsExcerpt() throws {
        let rows = try JSONDecoder().decode([MomentSummary].self, from: PebbleSkinFixtures.pathExcerpts)
        let row = try #require(rows.first)
        #expect(row.pebble == nil)
        #expect(row.excerpt == "The rails hummed all the way to Lyon and I")
    }

    @Test("complete_pebble omits an untouched skin and sends a chosen one")
    func payloadOmitsUntouchedSkin() throws {
        var payload = CompletePebblePayload(momentId: Self.momentId)
        let untouched = try #require(String(data: JSONEncoder().encode(payload), encoding: .utf8))
        #expect(!untouched.contains("skin"))

        payload.skin = "tag"
        let chosen = try #require(String(data: JSONEncoder().encode(payload), encoding: .utf8))
        #expect(chosen.contains(#""skin":"tag""#))
    }

    @Test("the seed and the summary carry the skin both ways")
    func seedCarriesSkin() throws {
        let rows = try JSONDecoder().decode([MomentSummary].self,
                                            from: PebbleSkinFixtures.pathRow(skinLiteral: #""instant""#))
        let summary = try #require(rows.first)
        let seeded = try #require(MomentDetail(seed: summary))
        #expect(seeded.pebble?.skin == "instant")
        #expect(MomentSummary(detail: seeded).pebble?.skin == "instant")

        let detail = try JSONDecoder().decode(MomentDetail.self,
                                              from: PebbleSkinFixtures.detailRow(skinLiteral: #""tag""#))
        #expect(MomentSummary(detail: detail).pebble?.skin == "tag")
    }
}
