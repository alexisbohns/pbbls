import Foundation
import Testing
@testable import Pebbles

@Suite("CompletePebblePayload encoding")
struct CompletePebblePayloadEncodingTests {

    private func object(_ payload: CompletePebblePayload) throws -> [String: Any] {
        let data = try JSONEncoder().encode(payload)
        return try #require(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    private let momentId = UUID(uuidString: "0B7C3F5E-2D41-4A8E-9F6B-1C2D3E4F5A6B")!

    @Test("moment_id alone: every other key omitted")
    func minimal() throws {
        let json = try object(CompletePebblePayload(momentId: momentId))
        #expect(json.keys.sorted() == ["moment_id"])
        #expect(json["moment_id"] as? String == "0b7c3f5e-2d41-4a8e-9f6b-1c2d3e4f5a6b")
    }

    @Test("a full completion, lowercase ids, never who can see it (#1849)")
    func full() throws {
        let emotion = UUID(uuidString: "22222222-2222-4222-8222-222222222222")!
        let domain = UUID(uuidString: "33333333-3333-4333-8333-333333333333")!
        var payload = CompletePebblePayload(momentId: momentId)
        payload.emotionId = emotion
        payload.intensity = 2
        payload.positiveness = 1
        payload.domainIds = [domain]
        payload.collectionIds = []
        let json = try object(payload)
        #expect(json["emotion_id"] as? String == "22222222-2222-4222-8222-222222222222")
        #expect(json["intensity"] as? Int == 2)
        #expect(json["positiveness"] as? Int == 1)
        #expect(json["visibility"] == nil)
        #expect(json["domain_ids"] as? [String] == ["33333333-3333-4333-8333-333333333333"])
        #expect((json["collection_ids"] as? [String])?.isEmpty == true)
        #expect(json["cards"] == nil)
    }

    private func completedDraft() -> CompleteDraft {
        var draft = CompleteDraft()
        draft.valence = .highlightMedium
        draft.emotionId = UUID(uuidString: "22222222-2222-4222-8222-222222222222")!
        draft.domainIds = [UUID(uuidString: "33333333-3333-4333-8333-333333333333")!]
        return draft
    }

    @Test("people never travel with the pebble: they are the moment's")
    func completePayloadHasNoPeopleKeys() throws {
        var draft = completedDraft()
        draft.soulIds = [UUID()]
        draft.collectionId = UUID()
        let json = try object(try #require(CompletePebblePayload(momentId: momentId, draft: draft)))
        #expect(json["soul_ids"] == nil)
        #expect(json["new_souls"] == nil)
        #expect(json["domain_ids"] != nil)
    }

    @Test("the first call with a skin: the full completion plus the skin")
    func firstCallWithSkin() throws {
        var payload = try #require(CompletePebblePayload(momentId: momentId, draft: completedDraft()))
        payload.skin = "old-print"
        let json = try object(payload)
        #expect(Set(json.keys) == ["moment_id", "emotion_id", "intensity", "positiveness",
                                   "domain_ids", "collection_ids", "skin"])
        #expect(json["skin"] as? String == "old-print")
    }

    @Test("the first call without a skin: no skin key")
    func firstCallWithoutSkin() throws {
        let payload = try #require(CompletePebblePayload(momentId: momentId, draft: completedDraft()))
        #expect(payload.skin == nil)
        let json = try object(payload)
        #expect(json["skin"] == nil)
        #expect(json["emotion_id"] != nil)
    }

    @Test("the second call: exactly moment_id and skin")
    func secondCallKeys() throws {
        var payload = CompletePebblePayload(momentId: momentId)
        payload.skin = "telegram"
        let json = try object(payload)
        #expect(Set(json.keys) == ["moment_id", "skin"])
        #expect(json["skin"] as? String == "telegram")
    }
}
