import Foundation
import Testing
@testable import Pebbles

@Suite("CompleteDraft init(from: MomentDetail.Pebble)")
struct CompleteDraftFromPebbleTests {

    @Test("prefills every pebble field, every domain (cap 3) and the first collection (R5, A6)")
    func prefill() throws {
        let detail = try JSONDecoder().decode(MomentDetail.self, from: MomentFixtures.completedMoment)
        let pebble = try #require(detail.pebble)
        let draft = CompleteDraft(from: pebble)
        #expect(draft.valence == .highlightMedium)
        #expect(draft.emotionId == MomentFixtures.uuid(MomentFixtures.joyId))
        #expect(draft.domainIds == pebble.domains.map(\.id))
        #expect(draft.domainIds == [MomentFixtures.uuid(MomentFixtures.domainId)])
        // The moment's, not the pebble's: an edit neither holds nor sends them.
        #expect(draft.pendingSoulIds.isEmpty)
        #expect(draft.collectionId == MomentFixtures.uuid(MomentFixtures.collectionId))
        #expect(draft.isComplete)
    }

    /// The caller's pebble: joy, its second emotion if any, and `domains`.
    private func pebble(second: EmotionRef? = nil, domains: [UUID] = [UUID()]) throws -> MomentDetail.Pebble {
        let refs = domains.map { ["id": $0.uuidString, "slug": "d", "name": "D"] }
        let row: [String: Any] = [
            "id": UUID().uuidString, "intensity": 3, "positiveness": -1, "visibility": "secret",
            "emotion": ["id": joy.uuidString, "slug": "joyful", "name": "Joy"], "domains": refs
        ]
        var pebble = try JSONDecoder().decode(MomentDetail.Pebble.self,
                                              from: JSONSerialization.data(withJSONObject: row))
        pebble.secondaryEmotion = second
        return pebble
    }

    private let joy = UUID()
    private let calm = EmotionRef(id: UUID(), slug: "calm", name: "Calm")

    private func json(_ draft: CompleteDraft) throws -> [String: Any] {
        let payload = try #require(CompletePebblePayload(momentId: UUID(), draft: draft))
        let data = try JSONEncoder().encode(payload)
        return try #require(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    @Test func aPebbleFillsBothEmotions() throws {
        let draft = CompleteDraft(from: try pebble(second: calm))
        #expect(draft.emotionIds == [joy, calm.id])
        #expect(draft.intensity == 3 && draft.positiveness == -1)
    }

    @Test func fourLegacyDomainsUntouchedAreKept() throws {
        let four = (0..<4).map { _ in UUID() }
        var state = SentenceState(draft: CompleteDraft(from: try pebble(second: calm, domains: four)))
        #expect(state.draft.domainIds == four)
        state.reduce(.duration(1))
        #expect(Set(try json(state.draft).keys) == ["moment_id", "intensity"])
    }

    @Test func answeringDomainsAgainSendsAtMostThree() throws {
        let four = (0..<4).map { _ in UUID() }
        var state = SentenceState(question: .domain, draft: CompleteDraft(from: try pebble(domains: four)))
        state.reduce(.domain(UUID()))
        #expect(state.draft.domainIds == four, "full: one has to leave first")
        state.reduce(.domain(four[0]))
        state.reduce(.domain(UUID()))
        let sent = try json(state.draft)
        #expect(sent["domain_ids"] as? [String] == four.dropFirst().map { $0.uuidString.lowercased() })
        #expect(Set(sent.keys) == ["moment_id", "domain_ids"])
    }

    @Test func removingTheSecondSendsOne() throws {
        var state = SentenceState(question: .emotion, draft: CompleteDraft(from: try pebble(second: calm)))
        state.reduce(.emotion(calm.id))
        let sent = try json(state.draft)
        #expect(sent["emotion_ids"] as? [String] == [joy.uuidString.lowercased()])
        #expect(Set(sent.keys) == ["moment_id", "emotion_ids"])
    }

    @Test("either emotion changed sends both, main first")
    func changingTheSecondSendsBoth() throws {
        var draft = CompleteDraft(from: try pebble(second: calm))
        let fear = UUID()
        draft.emotionIds = [joy, fear]
        #expect(try json(draft)["emotion_ids"] as? [String] == [joy, fear].map { $0.uuidString.lowercased() })
        draft.emotionIds = [calm.id, joy]
        #expect(try json(draft)["emotion_ids"] as? [String] == [calm.id, joy].map { $0.uuidString.lowercased() })
    }

    @Test func editSendsNoSkin() throws {
        var draft = CompleteDraft(from: try pebble())
        draft.intensity = 1
        #expect(try json(draft)["skin"] == nil)
    }

    @Test("the same domains in another order are the same answer")
    func orderOfDomainsIsNoChange() throws {
        let two = [UUID(), UUID()]
        var draft = CompleteDraft(from: try pebble(domains: two))
        draft.domainIds = two.reversed()
        #expect(Set(try json(draft).keys) == ["moment_id"])
    }

    @Test("a legacy pebble with no domain is not complete until one is picked")
    func legacy() throws {
        let detail = try JSONDecoder().decode(MomentDetail.self, from: MomentFixtures.legacyMoment)
        let draft = CompleteDraft(from: try #require(detail.pebble))
        #expect(draft.domainIds.isEmpty)
        #expect(!draft.isComplete)
    }

    @Test("the untouched prefilled draft keeps the pebble's sets by omitting them (#1099)")
    func payload() throws {
        let detail = try JSONDecoder().decode(MomentDetail.self, from: MomentFixtures.completedMoment)
        let draft = CompleteDraft(from: try #require(detail.pebble))
        let payload = try #require(CompletePebblePayload(momentId: detail.id, draft: draft))
        #expect(payload.momentId == detail.id)
        #expect(payload.domainIds == nil)
        #expect(payload.collectionIds == nil)
    }
}
