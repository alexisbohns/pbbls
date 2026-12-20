import Foundation
import Testing
@testable import Pebbles

/// A Spine press opens the held card with the press's summary as its seed, the
/// page's persons order and the tab it came from. A stone press opens the page
/// exactly as a slot press does: there is no face to ask for.
@Suite("Spine open requests")
@MainActor
struct SpineOpenRequestTests {
    private func summary(pebble: Bool) -> MomentSummary {
        let id = UUID()
        return MomentSummary(
            id: id, name: "Picnic", happenedAt: Vectors.at("2026-10-08T19:00:00Z"),
            createdAt: Vectors.at("2026-10-08T19:00:00Z"), firstSnapPath: nil,
            pebble: pebble ? MomentSummary.PebbleSummary(id: id, intensity: 2, positiveness: 1, visibility: .private,
                                                         emotion: nil, glyph: nil, souls: []) : nil)
    }

    @Test("the seed, the persons order and the origin ride along")
    func ridesAlong() {
        let moment = summary(pebble: true)
        let request = HeldCardRequest(SpineOpen(momentId: moment.id, summary: moment, soulOrder: ["a"]),
                                      origin: .path, onChanged: {})
        #expect(request.momentId == moment.id && request.id == moment.id)
        #expect(request.seed?.id == moment.id && request.soulOrder == ["a"] && request.origin == .path)
    }

    @Test("a bare moment's press opens its page the same way")
    func bare() {
        let moment = summary(pebble: false)
        let request = HeldCardRequest(SpineOpen(momentId: moment.id, summary: moment, soulOrder: []),
                                      origin: .path, onChanged: {})
        #expect(request.seed?.id == moment.id && request.soulOrder.isEmpty && request.origin == .path)
    }
}
