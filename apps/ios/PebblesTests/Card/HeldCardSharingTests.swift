import Foundation
import Testing
@testable import Pebbles

/// Who sees the moment, on its own page: never fewer people than the truth.
@Suite("The held card says who sees it")
@MainActor
struct HeldCardSharingTests: KeepFixtures {
    private struct Failure: Error {}
    private static let everyone = MomentSharing(level: .public)

    @MainActor
    private final class Rig {
        let server = FakeMomentServer()
        let pendings = PendingShares()
        let id: UUID
        let model: HeldCardModel

        init(_ payload: SaveMomentPayload) throws {
            server.seed(payload)
            id = try #require(server.moments.first?.id)
            model = HeldCardModel(momentId: id, origin: .path, pendings: pendings, onChanged: {})
        }

        func read() async { await model.load { try self.server.detail(self.id) } }
    }

    /// A page open on a moment for Me.
    private func page() async throws -> Rig {
        let rig = try Rig(payload("Swim", snap: snap()))
        await rig.read()
        #expect(rig.model.detail?.sharing == .onlyMe)
        return rig
    }

    @Test("what was saved shows at once, and stays though the next read fails")
    func saved() async throws {
        let rig = try await page()
        let bare = try #require(rig.model.detail)
        rig.model.sharingSaved(Self.everyone)
        #expect(rig.model.detail?.sharing == Self.everyone)
        await rig.model.load { throw Failure() }
        #expect(rig.model.detail?.sharing == Self.everyone)
        #expect(rig.model.sharing(of: bare) == Self.everyone, "the page under the print too")
    }

    @Test("a read begun before the save does not undo it; one begun after says who sees it")
    func staleRead() async throws {
        let rig = try await page()
        await rig.model.load {
            let old = try rig.server.detail(rig.id)
            rig.model.sharingSaved(Self.everyone)
            return old
        }
        #expect(rig.model.detail?.sharing == Self.everyone)
        await rig.read()
        #expect(rig.model.detail?.sharing == .onlyMe, "changed elsewhere since")
    }

    @Test("after a lost answer nobody is named until a read begun after it finds what was asked")
    func unsure() async throws {
        let rig = try await page()
        await rig.model.load {
            let old = try rig.server.detail(rig.id)
            _ = await rig.server.flow().share(rig.id, Self.everyone)
            rig.model.sharingUnsure(Self.everyone)
            return old
        }
        #expect(rig.model.isAudienceInDoubt && rig.model.detail?.sharing == nil)
        await rig.model.load { throw Failure() }
        #expect(rig.model.isAudienceInDoubt && rig.model.detail?.sharing == nil)
        await rig.read()
        #expect(!rig.model.isAudienceInDoubt && rig.model.detail?.sharing == Self.everyone)
    }

    @Test("a read of the page's own that finds Me proves nothing: the share may still land")
    func ownReadAtMe() async throws {
        let rig = try await page()
        rig.model.sharingUnsure(Self.everyone)
        await rig.read()
        #expect(rig.model.isAudienceInDoubt && rig.model.detail?.sharing == nil)
        // The tap is the check.
        let asked = await rig.model.audienceToAsk { try rig.server.detail(rig.id) }
        #expect(asked == .ask(try #require(rig.model.detail)))
        #expect(!rig.model.isAudienceInDoubt && rig.model.detail?.sharing == .onlyMe)
    }

    @Test("a tap while the page reads waits for that read, then opens")
    func tapDuringARead() async throws {
        let rig = try await page()
        rig.model.sharingUnsure(Self.everyone)
        var tap: Task<HeldCardModel.Asking, Never>?
        var reads = 0
        await rig.model.load {
            tap = Task { await rig.model.audienceToAsk {
                reads += 1
                return try rig.server.detail(rig.id)
            } }
            for _ in 0..<20 { await Task.yield() }
            #expect(reads == 0, "it waits")
            return try rig.server.detail(rig.id)
        }
        #expect(await tap?.value == .ask(try #require(rig.model.detail)))
        #expect(reads == 1 && !rig.model.isAudienceInDoubt)
    }

    @Test("in doubt, the sheet opens on what a read says, and not at all when it fails")
    func asking() async throws {
        let rig = try await page()
        #expect(await rig.model.audienceToAsk { throw Failure() } == .ask(try #require(rig.model.detail)))
        rig.model.sharingUnsure(Self.everyone)
        #expect(await rig.model.audienceToAsk { throw Failure() } == .unreadable)
        _ = await rig.server.flow().share(rig.id, Self.everyone)
        let asked = await rig.model.audienceToAsk { try rig.server.detail(rig.id) }
        guard case .ask(let detail) = asked else {
            Issue.record("the sheet did not open: \(asked)")
            return
        }
        #expect(detail.sharing == Self.everyone)
    }

    @Test("shared or in doubt from a page over it, the card follows")
    func fromTheFlow() async throws {
        let rig = try await page()
        rig.pendings.saved(Self.everyone, for: rig.id)
        #expect(rig.model.detail?.sharing == Self.everyone)
        rig.pendings.set(.init(sharing: .onlyMe, failure: .unchecked, names: []), for: rig.id)
        #expect(rig.model.detail?.sharing == nil)
    }

    @Test("a seed is not believed against what is known, nor the reverse")
    func seeded() throws {
        let rig = try Rig(payload("Swim"))
        let seed = try rig.server.detail(rig.id)
        #expect(rig.model.sharing(of: seed) == .onlyMe)
        rig.pendings.saved(Self.everyone, for: rig.id)
        #expect(rig.model.sharing(of: seed) == nil)
        rig.model.sharingUnsure(.onlyMe)
        #expect(rig.model.sharing(of: seed) == nil && rig.model.isAudienceInDoubt)
    }
}
