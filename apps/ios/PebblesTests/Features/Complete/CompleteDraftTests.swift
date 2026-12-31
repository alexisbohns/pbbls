import Foundation
import Testing
@testable import Pebbles

/// #1099 D8: Edit pebble remembers what it prefilled, so the payload can tell
/// an untouched field from a changed one. The Complete flow never sets it.
@Suite("CompleteDraft prefill")
struct CompleteDraftTests {
    @Test("init(from:) records the pebble whole")
    func prefilled() throws {
        let detail = try JSONDecoder().decode(MomentDetail.self, from: MomentFixtures.completedMoment)
        let draft = CompleteDraft(from: try #require(detail.pebble))
        #expect(draft.prefill == CompleteDraft.Prefill(
            intensity: 2, positiveness: 1, emotionIds: [MomentFixtures.uuid(MomentFixtures.joyId)],
            domainIds: [MomentFixtures.uuid(MomentFixtures.domainId)],
            collectionIds: [MomentFixtures.uuid(MomentFixtures.collectionId),
                            MomentFixtures.uuid("99999999-9999-4999-8999-999999999999")]
        ))
    }

    @Test("a legacy pebble with no domain and no collection prefills none, not nothing")
    func legacy() throws {
        let detail = try JSONDecoder().decode(MomentDetail.self, from: MomentFixtures.legacyMoment)
        let draft = CompleteDraft(from: try #require(detail.pebble))
        let prefill = try #require(draft.prefill)
        #expect(prefill.domainIds.isEmpty && prefill.collectionIds.isEmpty)
    }

    @Test("a fresh draft, the Complete flow's, has no prefill")
    func fresh() {
        #expect(CompleteDraft().prefill == nil)
    }

    @Test("isEmpty ignores the prefill")
    func emptiness() {
        var draft = CompleteDraft()
        draft.prefill = CompleteDraft.Prefill(intensity: 1, positiveness: 0, emotionIds: [UUID()],
                                              domainIds: [UUID()], collectionIds: [UUID()])
        #expect(draft.isEmpty)
    }

    @Test("complete needs a valence, an emotion and at least one domain; three domains at most")
    func complete() {
        var draft = CompleteDraft()
        draft.valence = .highlightSmall
        draft.emotionId = UUID()
        #expect(!draft.isComplete)
        draft.domainIds = [UUID()]
        #expect(draft.isComplete)
        #expect(CompleteDraft.domainCap == 3)
    }
}
