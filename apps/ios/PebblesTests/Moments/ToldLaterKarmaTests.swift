import Foundation
import Testing
@testable import Pebbles

/// Words or a voice added to a completed pebble earn 1 karma (#1944, #1946).
@Suite("Karma for a pebble told later")
struct ToldLaterKarmaTests {

    private func detail(_ data: Data) throws -> MomentDetail {
        try JSONDecoder().decode(MomentDetail.self, from: data)
    }

    /// The captured moment, its pebble at another valence.
    private func moment(positiveness: Int, intensity: Int) throws -> MomentDetail {
        let captured = try JSONSerialization.jsonObject(with: MomentFixtures.completedMoment)
        var json = try #require(captured as? [String: Any])
        var pebble = try #require(json["pebble"] as? [String: Any])
        pebble["positiveness"] = positiveness
        pebble["intensity"] = intensity
        json["pebble"] = pebble
        return try detail(JSONSerialization.data(withJSONObject: json))
    }

    @Test("an edit announces the gain of the moment's own pebble")
    func announced() throws {
        let moment = try moment(positiveness: 1, intensity: 3)
        #expect(moment.karmaPebbleId == moment.pebble?.id)
        #expect(moment.karmaPebbleId != nil)
    }

    @Test("a small lowlight is announced, a high-distress one stays quiet")
    func quiet() throws {
        #expect(try moment(positiveness: -1, intensity: 2).karmaPebbleId != nil)
        #expect(try moment(positiveness: -1, intensity: 3).karmaPebbleId == nil)
    }

    @Test("a bare moment announces nothing")
    func bare() throws {
        #expect(try detail(MomentFixtures.photoOnlyMoment).karmaPebbleId == nil)
    }

    @Test("the end screen promises karma for words only when it will say so")
    @MainActor func hint() {
        #expect(CompleteRicherStep.wordsHint(hasVoice: false, quiet: false) != nil)
        #expect(CompleteRicherStep.wordsHint(hasVoice: true, quiet: false) == nil)
        #expect(CompleteRicherStep.wordsHint(hasVoice: false, quiet: true) == nil)
    }
}
