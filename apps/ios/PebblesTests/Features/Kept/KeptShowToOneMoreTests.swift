import Foundation
import Testing
@testable import Pebbles

/// "Show this moment to Tom too?" on the kept page: what the page adds to `ShowToOneMoreTests`.
@Suite("The kept page offers to show it to one more")
@MainActor
struct KeptShowToOneMoreTests: KeepFixtures {
    private static let tom = UUID(), lea = UUID(), sTom = UUID()

    @MainActor
    private final class Rig {
        let server = FakeMomentServer()
        let pendings = PendingShares()
        let id: UUID
        let model: KeptModel
        var changes = 0

        init(_ payload: SaveMomentPayload, isAtOnce: Bool = false, sharing: MomentSharing = .onlyMe) async throws {
            server.seed(payload)
            let id = try #require(server.moments.first?.id)
            self.id = id
            server.connections = [tom, lea]
            server.connectionNames = [tom: "Tom", lea: "Léa"]
            server.links = [SoulLink(id: sTom, name: "Tommy", connectionId: tom)]
            server.shareElsewhere(sharing, on: id)
            let server = server, sharer = server.sharer(), store = server.store
            let choice = AudienceChoice(store: .init(
                connections: { try server.connectionList() }, suggestions: { [] },
                usualPhotoAnswer: { true }, setUsualPhotoAnswer: { _ in }))
            await choice.load()
            var changed: () -> Void = {}
            model = KeptModel(
                moment: try server.detail(id), isAtOnce: isAtOnce, audience: choice,
                store: .init(read: { try server.detail(id) }, save: { _ = try await store.save($0) },
                             share: { await sharer.share(id, $0) },
                             links: { try server.linkList() }, connections: { try server.connectionList() }),
                pendings: pendings, background: .none, onChanged: { changed() })
            changed = { [unowned self] in changes += 1 }
            await model.read()
        }

        /// The sheet's Done, with Tommy.
        func note() async {
            server.souls[id] = [.init(id: sTom, name: "Tommy")]
            model.peopleSaved([.init(id: sTom, name: "Tommy")])
            await model.offerToShow([sTom])
        }

        func show() async throws -> KeptModel.Opening? {
            await model.showToOneMore(try #require(model.showQuestion))
        }
    }

    private func people(_ ids: UUID...) -> MomentSharing { MomentSharing(level: .people, connectionIds: Set(ids)) }

    @Test("asked, shown on a tap, and the page says who sees it")
    func shows() async throws {
        let rig = try await Rig(payload(), sharing: people(Self.lea))
        #expect(rig.model.showQuestion == nil)
        await rig.note()
        #expect(rig.model.showQuestion?.name == "Tom" && rig.server.shares.isEmpty)
        let before = rig.changes
        #expect(try await rig.show() == nil)
        #expect(rig.model.sharing == people(Self.lea, Self.tom) && rig.model.showQuestion == nil)
        #expect(rig.changes == before + 1)
    }

    @Test("what was typed is saved first; when it cannot be, nothing is shown and the question stays")
    func flushes() async throws {
        let rig = try await Rig(payload())
        await rig.note()
        rig.model.edit(words: "Cold.")
        rig.server.faults = [.neverArrived]
        #expect(try await rig.show() == nil)
        #expect(rig.server.shares.isEmpty && rig.model.fields.failure != nil && rig.model.showQuestion != nil)
        #expect(try await rig.show() == nil)
        #expect(rig.server.moments.first?.payload.description == "Cold.")
        #expect(rig.server.shares.count == 1)
    }

    @Test("Done waits while it is sent, and a refusal is on the page")
    func doneWaits() async throws {
        let rig = try await Rig(payload(), sharing: people(Self.lea))
        await rig.note()
        rig.server.shareFaults = [.refused("rate_limited")]
        var isBusy = false
        rig.server.onShare = { isBusy = rig.model.isBusy }
        #expect(try await rig.show() == nil)
        #expect(isBusy && !rig.model.isBusy)
        #expect(rig.model.pending?.message == String(localized: "\("Tom") can’t see this moment yet"))
        #expect(rig.model.sharing == people(Self.lea) && rig.model.showQuestion == nil)
        #expect(await rig.model.retryOneMore() == nil)
        #expect(rig.model.sharing == people(Self.lea, Self.tom) && rig.model.pending == nil)
    }

    @Test("no answer: no audience is named until Check again")
    func unanswered() async throws {
        let rig = try await Rig(payload(), sharing: people(Self.lea))
        await rig.note()
        rig.server.shareFaults = [.lostAnswer]
        _ = try await rig.show()
        #expect(rig.model.sharing == nil && rig.model.pending?.failure == .unchecked)
        await rig.model.checkSharing()
        #expect(rig.model.sharing == people(Self.lea, Self.tom) && rig.model.pending == nil)
    }

    @Test("a photo at Me opens the sheet with them picked")
    func sheet() async throws {
        let rig = try await Rig(payload(snap: snap()))
        await rig.note()
        guard case .showing(let detail, let picked) = try await rig.show() else {
            Issue.record("no sheet")
            return
        }
        #expect(picked == Self.tom && detail.snaps.count == 1 && rig.server.shares.isEmpty && !rig.model.isBusy)
    }

    @Test("behind the bar that offers to show it, the question waits, and comes once shared")
    func behindTheBar() async throws {
        let rig = try await Rig(payload("Swim"), isAtOnce: true)
        await rig.note()
        #expect(rig.model.showQuestion == nil)
        rig.model.sharingSaved(people(Self.lea))
        #expect(rig.model.showQuestion?.name == "Tom")
    }

    @Test("waits for a sharing that did not go through, and gives nothing once the moment is gone")
    func waits() async throws {
        let rig = try await Rig(payload())
        await rig.note()
        rig.pendings.set(.init(sharing: people(Self.lea), failure: .refused, names: ["Léa"]), for: rig.id)
        #expect(rig.model.showQuestion == nil)
        rig.pendings.saved(.onlyMe, for: rig.id)
        let tapped = try #require(rig.model.showQuestion)
        rig.server.delete(rig.id)
        #expect(await rig.model.showToOneMore(tapped) == nil)
        #expect(rig.model.isGone && rig.server.shares.isEmpty)
    }
}
