import Foundation
import Testing
@testable import Pebbles

@Suite("CompletePebblePayload from CompleteDraft")
struct CompletePebblePayloadFromDraftTests {

    private let momentId = UUID()
    private let emotion = UUID()
    private let domain = UUID()
    private let otherDomain = UUID()

    @Test("an incomplete draft makes no payload")
    func incomplete() {
        var draft = CompleteDraft()
        draft.valence = .neutralMedium
        draft.emotionId = emotion
        #expect(CompletePebblePayload(momentId: momentId, draft: draft) == nil)
    }

    @Test("a complete draft sends every key the flow owns (A2)")
    func complete() throws {
        var draft = CompleteDraft()
        draft.valence = .lowlightLarge
        draft.emotionId = emotion
        draft.domainIds = [domain, otherDomain]
        let payload = try #require(CompletePebblePayload(momentId: momentId, draft: draft))
        #expect(payload.intensity == 3)
        #expect(payload.positiveness == -1)
        #expect(payload.domainIds == [domain, otherDomain])
        #expect(payload.emotionIds == [emotion])
        // Not chosen here: a pebble already in a collection stays there.
        #expect(payload.collectionIds == nil)
    }

    @Test("both emotions travel, main first, and never the one-emotion key")
    func bothEmotions() throws {
        let second = UUID()
        var draft = CompleteDraft()
        draft.valence = .lowlightLarge
        draft.emotionIds = [emotion, second]
        draft.domainIds = [domain]
        draft.collectionId = otherDomain
        let payload = try #require(CompletePebblePayload(momentId: momentId, draft: draft))
        let data = try JSONEncoder().encode(payload)
        let json = try #require(JSONSerialization.jsonObject(with: data) as? [String: Any])
        #expect(json["emotion_ids"] as? [String]
                == [emotion.uuidString.lowercased(), second.uuidString.lowercased()])
        #expect(json["emotion_id"] == nil)
        #expect(json["collection_ids"] as? [String] == [otherDomain.uuidString.lowercased()])
    }

    @Test("a prefilled domain set left as is is omitted, so complete_pebble keeps it")
    func prefilledDomains() throws {
        var draft = CompleteDraft()
        draft.valence = .neutralSmall
        draft.emotionId = emotion
        draft.domainIds = [domain]
        draft.prefill = CompleteDraft.Prefill(domainIds: [domain], collectionId: nil)
        let payload = try #require(CompletePebblePayload(momentId: momentId, draft: draft))
        #expect(payload.domainIds == nil)
        draft.domainIds = [domain, otherDomain]
        let changed = try #require(CompletePebblePayload(momentId: momentId, draft: draft))
        #expect(changed.domainIds == [domain, otherDomain])
    }

    @Test("a fresh draft is empty, one domain fills it")
    func isEmpty() {
        var draft = CompleteDraft()
        #expect(draft.isEmpty)
        draft.domainIds = [domain]
        #expect(!draft.isEmpty)
    }
}
