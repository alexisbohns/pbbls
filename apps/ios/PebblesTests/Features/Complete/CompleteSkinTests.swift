import Foundation
import Testing
@testable import Pebbles

@Suite("Complete skin")
struct CompleteSkinTests {

    @Test("no pebble on the moment: the first call sends the proposal")
    func noPebbleSendsProposal() {
        #expect(CompleteSkin.firstCall(proposal: "tag", existing: .none) == "tag")
    }

    @Test("a pebble with no skin: the first call sends the proposal")
    func nilSkinSendsProposal() {
        #expect(CompleteSkin.firstCall(proposal: "tag", existing: .pebble(skin: nil)) == "tag")
    }

    @Test("a pebble that already has a skin: the first call omits it")
    func existingSkinIsKept() {
        #expect(CompleteSkin.firstCall(proposal: "tag", existing: .pebble(skin: "instant")) == nil)
        #expect(CompleteSkin.kept(proposal: "tag", existing: .pebble(skin: "instant")) == "instant")
    }

    @Test("a failed pre-write read: the first call sends the proposal")
    func failedReadSendsProposal() {
        #expect(CompleteSkin.firstCall(proposal: "tag", existing: .unknown) == "tag")
        #expect(CompleteSkin.kept(proposal: "tag", existing: .unknown) == "tag")
    }

    @Test("the content a detail gives: the first snap's path and the voice")
    func contentFromDetail() throws {
        let voiced = try JSONDecoder().decode(MomentDetail.self, from: Self.twoSnapsAndVoice)
        let content = CompletingContent(detail: voiced)
        #expect(content.photoPath == "6f7265ea-320e-4231-b94c-1f3f37bdf18c/11111111-1111-4111-8111-111111111111")
        #expect(content.hasVoice)
        #expect(content.description == "On the train home.")

        let bare = try JSONDecoder().decode(MomentDetail.self, from: MomentFixtures.connectionMoment)
        let empty = CompletingContent(detail: bare)
        #expect(empty.photoPath == nil)
        #expect(!empty.hasVoice)
    }

    @Test("the flow's summary feeds the proposal: photo and words, voice and no photo")
    func flowSummaryProposes() {
        var draft = CompleteDraft()
        draft.valence = .highlightMedium
        let photo = CompletingContent(description: "Rain.", photoPath: "u/p", hasVoice: false)
        let summary = MomentSummary(completing: photo, id: UUID(), name: nil, happenedAt: .now, draft: draft,
                                    result: nil, emotion: nil, souls: [], skin: nil)
        let snapshot = MomentObjectSnapshot(summary: summary, ratio: nil)
        #expect(snapshot.hasPhoto)
        #expect(snapshot.excerpt == "Rain.")
        #expect(MomentObjectProposal.slug(for: snapshot, domainSlugs: ["family"]) == "old-print")

        let voice = CompletingContent(description: "  ", photoPath: nil, hasVoice: true)
        let voiced = MomentObjectSnapshot(
            summary: MomentSummary(completing: voice, id: UUID(), name: nil, happenedAt: .now, draft: draft,
                                   result: nil, emotion: nil, souls: [], skin: nil),
            ratio: nil)
        #expect(voiced.excerpt == nil)
        #expect(MomentObjectProposal.slug(for: voiced, domainSlugs: []) == "cassette")
    }

    // swiftlint:disable line_length
    /// The captured voiced detail (`MomentFixtures.Captured.detailVoiced`)
    /// with a note and two snaps, so "first" is tested against a second.
    private static let twoSnapsAndVoice = Data(#"""
{"id":"da733068-331e-4152-b382-551fe60f1328","user_id":"6f7265ea-320e-4231-b94c-1f3f37bdf18c","name":"Voice note on the train","description":"On the train home.","happened_at":"2026-12-08T08:15:00+00:00","hidden_at":null,"created_at":"2026-12-08T00:36:37.075622+00:00","updated_at":"2026-12-08T00:36:37.075622+00:00","snaps":[{"id": "11111111-1111-4111-8111-111111111111", "sort_order": 0, "storage_path": "6f7265ea-320e-4231-b94c-1f3f37bdf18c/11111111-1111-4111-8111-111111111111"},{"id": "22222222-2222-4222-8222-222222222222", "sort_order": 1, "storage_path": "6f7265ea-320e-4231-b94c-1f3f37bdf18c/22222222-2222-4222-8222-222222222222"}],"pebble":null,"voice":{"id": "02886352-41ed-44fd-85d9-4211eefaffa3", "duration_ms": 42000, "storage_path": "6f7265ea-320e-4231-b94c-1f3f37bdf18c/02886352-41ed-44fd-85d9-4211eefaffa3/voice.m4a"}}
"""#.utf8)
    // swiftlint:enable line_length
}
