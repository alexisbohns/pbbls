import Foundation
import Testing
@testable import Pebbles

/// Who the pebble's last page says sees the moment: nobody it does not know of (contract, point 7).
@Suite("Sentence and who sees the moment")
@MainActor
struct SentenceAudienceTests: KeepFixtures {
    private let everyone = MomentSharing(level: .public)
    private let connected = MomentSharing(level: .connections)

    /// One moment, its server, and what the app knows of who sees it.
    @MainActor
    private struct Stage {
        let server = FakeMomentServer()
        let shares = PendingShares()
        let id: UUID

        init(_ payload: SaveMomentPayload) {
            server.seed(payload)
            id = server.moments[0].id
        }

        /// The moment is shared on the server, whatever this phone heard of it.
        func share(_ sharing: MomentSharing) async {
            _ = await server.sharer().share(id, sharing)
        }

        /// The four answers, then "See my pebble". `moment` stands in for the read of the moment.
        func make(moment: (() async throws -> MomentDetail)? = nil) async throws -> CompletionResult {
            let store = CompleteDraftStore(
                directory: FileManager.default.temporaryDirectory.appendingPathComponent("audience-\(UUID())"))
            let owner = UUID()
            var draft = CompleteDraft()
            draft.valence = .highlightMedium
            draft.emotionIds = [UUID()]
            draft.domainIds = [UUID()]
            store.save(draft, momentId: id, ownerId: owner)
            var clock = ContinuousClock.now
            let model = CompleteFlowModel(shares: shares, haptic: { _ in }, now: { clock }, pause: {})
            let real = server.pebbles(of: id)
            await model.open(
                people: [], drafts: CompleteDraftKeeper(store: store, momentId: id, account: { owner }),
                server: PebbleServer(moment: moment ?? real.moment, people: real.people, setPeople: real.setPeople,
                                     complete: real.complete, karma: real.karma, glyph: real.glyph,
                                     souls: real.souls))
            clock += .seconds(1)
            return try #require(await model.make { "tag" })
        }

        func named(_ result: CompletionResult) -> MomentSharing? { shares.sharing(for: id, since: result.seen) }
    }

    private func stage() -> Stage { Stage(payload()) }

    @Test func aShareStillUnansweredNamesNobody() async throws {
        let stage = stage()
        stage.shares.set(.init(sharing: everyone, failure: .unchecked, names: []), for: stage.id)
        let result = try await stage.make()
        #expect(result.seen.sharing == nil)
        #expect(stage.named(result) == nil)
        #expect(stage.shares.isUnchecked(stage.id), "a read the app made by itself does not end the doubt")
    }

    @Test func aShareThatIsFoundIsNamed() async throws {
        let stage = stage()
        stage.shares.set(.init(sharing: everyone, failure: .unchecked, names: []), for: stage.id)
        await stage.share(everyone)
        let result = try await stage.make()
        #expect(result.seen.sharing == everyone)
        #expect(!stage.shares.isUnchecked(stage.id))
    }

    @Test func anOlderReadDoesNotUndoAShareSaved() async throws {
        let stage = stage()
        let result = try await stage.make(moment: {
            // Read at Me, then the share is saved, and only then does the read land.
            let old = try stage.server.detail(stage.id)
            stage.shares.saved(everyone, for: stage.id)
            return old
        })
        #expect(result.seen.sharing == everyone)
        #expect(stage.named(result) == everyone)
    }

    @Test func aFailedReadNamesOnlyWhatWasSaved() async throws {
        let failing: () async throws -> MomentDetail = { throw URLError(.notConnectedToInternet) }
        let saved = stage()
        saved.shares.saved(everyone, for: saved.id)
        let kept = try await saved.make(moment: failing)
        #expect(saved.named(kept) == everyone)
        let read = stage()
        _ = try await read.shares.read(read.id, isCheck: false) { try read.server.detail(read.id) }
        let unknown = try await read.make(moment: failing)
        #expect(read.named(unknown) == nil, "an earlier read is not what is known now")
    }

    /// The pebble's answer was lost, and the moment read once more: that read counts like any other.
    @Test func theReadAfterALostAnswerSaysWhoSeesIt() async throws {
        let stage = stage()
        await stage.share(connected)
        stage.server.completionFaults = [.lostAnswer]
        var reads = 0
        let result = try await stage.make(moment: {
            reads += 1
            if reads == 1 { throw URLError(.notConnectedToInternet) }
            return try stage.server.detail(stage.id)
        })
        #expect(reads == 2)
        #expect(result.seen.sharing == nil)
        #expect(stage.named(result) == connected)
    }

    @Test func theReadAfterALostAnswerDoesNotEndADoubt() async throws {
        let stage = stage()
        stage.shares.set(.init(sharing: everyone, failure: .unchecked, names: []), for: stage.id)
        stage.server.completionFaults = [.lostAnswer]
        let result = try await stage.make()
        #expect(stage.named(result) == nil)
        #expect(stage.shares.isUnchecked(stage.id))
    }
}
