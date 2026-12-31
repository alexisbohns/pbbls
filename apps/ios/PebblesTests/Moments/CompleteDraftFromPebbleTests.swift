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

    @Test("the second emotion comes too: the payload sends them whole")
    func bothEmotions() throws {
        let detail = try JSONDecoder().decode(MomentDetail.self, from: MomentFixtures.completedMoment)
        var pebble = try #require(detail.pebble)
        let calm = EmotionRef(id: UUID(), slug: "calm", name: "Calm")
        pebble.secondaryEmotion = calm
        let draft = CompleteDraft(from: pebble)
        #expect(draft.emotionIds == [MomentFixtures.uuid(MomentFixtures.joyId), calm.id])
        #expect(CompletePebblePayload(momentId: detail.id, draft: draft)?.emotionIds == draft.emotionIds)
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
