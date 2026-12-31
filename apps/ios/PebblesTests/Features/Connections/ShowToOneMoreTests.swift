import Foundation
import Supabase
import Testing
@testable import Pebbles

/// "Show this moment to Tom too?", from the question to who sees the moment, for both pages.
@Suite("Show to one more person")
@MainActor
struct ShowToOneMoreTests: KeepFixtures {
    private static let tom = UUID(), ines = UUID(), lea = UUID()
    private static let sTom = UUID(), sInes = UUID()

    @MainActor
    private final class Rig {
        let server = FakeMomentServer()
        let pendings = PendingShares()
        let id: UUID
        let model: ShowToOneMore
        var duringRead: () async -> Void = {}
        private let sharer: MomentShare
        /// What VoiceOver was told.
        var said: [String] = []

        init(_ payload: SaveMomentPayload, sharing: MomentSharing = .onlyMe) throws {
            server.seed(payload)
            id = try #require(server.moments.first?.id)
            server.connections = [tom, ines, lea]
            server.connectionNames = [tom: "Tom", ines: "Inès Moreau", lea: "Léa"]
            server.links = [SoulLink(id: sTom, name: "Tommy", connectionId: tom),
                            SoulLink(id: sInes, name: "Inès", connectionId: ines)]
            server.souls[id] = [.init(id: sTom, name: "Tommy"), .init(id: sInes, name: "Inès")]
            server.shareElsewhere(sharing, on: id)
            sharer = server.sharer()
            var say: (String) -> Void = { _ in }
            model = ShowToOneMore(momentId: id, pendings: pendings, say: { say($0) })
            say = { [unowned self] in said.append($0) }
        }

        var store: ShowToOneMore.Store {
            .init(links: { try self.server.linkList() }, connections: { try self.server.connectionList() },
                  read: { try await self.pendings.read(self.id, isCheck: false) {
                      await self.duringRead()
                      return try self.server.detail(self.id)
                  } }, share: { await self.sharer.share(self.id, $0) })
        }

        /// The moment as a page draws it.
        func moment() throws -> MomentDetail {
            var detail = try server.detail(id)
            detail.sharing = pendings.sharing(for: id, otherwise: detail.sharing)
            return detail
        }

        func question() throws -> ShowProposal? { model.question(on: try moment()) }

        func show() async throws -> ShowToOneMore.Outcome {
            await model.show(try #require(try question()), on: try moment(), store)
        }

        func check() async throws {
            _ = try await pendings.read(id, isCheck: true) { try self.server.detail(self.id) }
        }
    }

    private func people(_ ids: UUID..., photo: Bool = false) -> MomentSharing {
        MomentSharing(level: .people, connectionIds: Set(ids), photosShared: photo)
    }

    /// A page just told that these people were noted.
    private func asked(_ souls: [UUID] = [sTom], _ payload: SaveMomentPayload? = nil,
                       sharing: MomentSharing = .onlyMe) async throws -> Rig {
        let rig = try Rig(payload ?? self.payload(), sharing: sharing)
        await rig.model.offer(souls, rig.store)
        return rig
    }

    @Test("two people added are asked one at a time, in order; No is for this time only")
    func inOrder() async throws {
        let rig = try await asked([Self.sInes, Self.sTom])
        let ines = try #require(try rig.question())
        #expect(ines.name == "Inès Moreau")
        rig.model.decline(ines)
        rig.model.decline(ines)
        #expect(try rig.question()?.name == "Tom")
        #expect(try await rig.show() == .shown)
        #expect(try rig.question() == nil)
        #expect(rig.server.shares.map(\.sharing) == [people(Self.tom)])
        await rig.model.offer([Self.sInes], rig.store)
        #expect(try rig.question()?.name == "Inès Moreau", "noted again")
    }

    @Test("someone added while the first question, or its share, is under way waits their turn")
    func addedMeanwhile() async throws {
        let rig = try await asked()
        rig.duringRead = {
            rig.duringRead = {}
            await rig.model.offer([Self.sInes], rig.store)
            #expect(rig.model.isRunning)
        }
        #expect(try await rig.show() == .shown)
        #expect(rig.server.shares.map(\.sharing) == [people(Self.tom)])
        #expect(try rig.question()?.name == "Inès Moreau")
        #expect(try await rig.show() == .shown)
        #expect(rig.server.sharing(of: rig.id) == people(Self.tom, Self.ines))
    }

    @Test("two quick taps send one share, and the second never answers the next question")
    func twoTaps() async throws {
        let rig = try await asked([Self.sTom, Self.sInes])
        let tapped = try #require(try rig.question()), moment = try rig.moment()
        async let first = rig.model.show(tapped, on: moment, rig.store)
        async let second = rig.model.show(tapped, on: moment, rig.store)
        #expect(Set([await first, await second].map { $0 == .shown }) == [true, false])
        #expect(await rig.model.show(tapped, on: try rig.moment(), rig.store) == .nothing)
        #expect(rig.server.shares.count == 1)
        #expect(try rig.question()?.name == "Inès Moreau")
    }

    @Test("at some people, they join them and the photo's answer stands", arguments: [true, false])
    func joins(photo: Bool) async throws {
        let rig = try await asked([Self.sTom], payload(snap: snap()), sharing: people(Self.lea, photo: photo))
        #expect(try await rig.show() == .shown)
        #expect(rig.server.sharing(of: rig.id) == people(Self.lea, Self.tom, photo: photo))
        #expect(try rig.moment().sharing == people(Self.lea, Self.tom, photo: photo))
    }

    @Test("at Me with a photo the sheet opens with them picked, and nothing is sent")
    func sheet() async throws {
        let rig = try await asked([Self.sTom], payload(snap: snap()))
        guard case .sheet(let detail, let picked) = try await rig.show() else {
            Issue.record("no sheet")
            return
        }
        #expect(picked == Self.tom && !detail.snaps.isEmpty && rig.server.shares.isEmpty)
        #expect(try rig.question() == nil, "answered: it does not come back when the sheet closes")
    }

    @Test("changed elsewhere to a wider sharing, or they see it already: nothing is sent, and the question goes",
          arguments: [MomentSharing(level: .public), MomentSharing(level: .connections),
                      MomentSharing(level: .people, connectionIds: [tom])])
    func seenElsewhere(now: MomentSharing) async throws {
        let rig = try await asked([Self.sTom], sharing: people(Self.lea))
        let tapped = try #require(try rig.question()), moment = try rig.moment()
        rig.server.shareElsewhere(now, on: rig.id)
        #expect(await rig.model.show(tapped, on: moment, rig.store) == .nothing)
        #expect(rig.server.shares.isEmpty && rig.server.sharing(of: rig.id) == now)
        #expect(try rig.question() == nil && rig.model.note == nil && rig.model.problem == nil)
        #expect(rig.pendings.sharing(for: rig.id, otherwise: nil) == now)
    }

    @Test("what was not shown is said once: unread, no longer a connection, refused, not answered")
    func says() async throws {
        let unread = try await asked()
        let first = try #require(try unread.question()), seen = try unread.moment()
        unread.server.readsFail = true
        _ = await unread.model.show(first, on: seen, unread.store)
        #expect(unread.said == [try #require(unread.model.problem)])
        let gone = try await asked()
        let tapped = try #require(try gone.question()), moment = try gone.moment()
        gone.server.connections = [Self.lea]
        _ = await gone.model.show(tapped, on: moment, gone.store)
        #expect(gone.said == [try #require(gone.model.note)])
        for fault in [FakeMomentServer.Fault.refused("not_authorized"), .lostAnswer] {
            let rig = try await asked()
            rig.server.shareFaults = [fault]
            _ = try await rig.show()
            #expect(rig.said == [try #require(rig.model.pending?.message)])
        }
        let shown = try await asked()
        #expect(try await shown.show() == .shown && shown.said.isEmpty)
    }

    @Test("back at Me elsewhere: they alone are sent, not those the page still shows")
    func backAtMe() async throws {
        let rig = try await asked([Self.sTom], sharing: people(Self.lea))
        let tapped = try #require(try rig.question()), moment = try rig.moment()
        rig.server.shareElsewhere(.onlyMe, on: rig.id)
        #expect(await rig.model.show(tapped, on: moment, rig.store) == .shown)
        #expect(rig.server.sharing(of: rig.id) == people(Self.tom))
    }

    @Test("a photo added since, at Me: the sheet asks about it")
    func photoSince() async throws {
        let rig = try await asked()
        let tapped = try #require(try rig.question()), moment = try rig.moment()
        rig.server.elsewhere { $0.snaps = [snap()] }
        guard case .sheet = await rig.model.show(tapped, on: moment, rig.store) else {
            Issue.record("no sheet")
            return
        }
        #expect(rig.server.shares.isEmpty)
    }

    @Test("a photo added since at some people is private there, and stays so")
    func photoSinceAtPeople() async throws {
        let rig = try await asked([Self.sTom], payload(snap: snap()), sharing: people(Self.lea, photo: true))
        let tapped = try #require(try rig.question()), moment = try rig.moment()
        // The server takes the photos back when one is added.
        rig.server.elsewhere { $0.snaps?.append(snap()) }
        rig.server.shareElsewhere(people(Self.lea), on: rig.id)
        #expect(await rig.model.show(tapped, on: moment, rig.store) == .shown)
        #expect(rig.server.sharing(of: rig.id) == people(Self.lea, Self.tom))
    }

    @Test("the connection is gone: nothing is sent, and the page says it")
    func connectionGone() async throws {
        let rig = try await asked()
        let tapped = try #require(try rig.question()), moment = try rig.moment()
        rig.server.connections = [Self.lea]
        #expect(await rig.model.show(tapped, on: moment, rig.store) == .nothing)
        #expect(rig.server.shares.isEmpty)
        #expect(rig.model.note == String(localized: "Someone you picked is no longer a connection."))
        #expect(try rig.question() == nil)
    }

    @Test("the connection goes while the share is on its way: said, with nothing to retry")
    func connectionGoneDuringShare() async throws {
        let rig = try await asked([Self.sTom], sharing: people(Self.lea))
        rig.server.onShare = { rig.server.connections = [Self.lea] }
        #expect(try await rig.show() == .nothing)
        #expect(rig.model.note != nil && rig.model.pending == nil)
        #expect(try rig.moment().sharing == people(Self.lea) && rig.question() == nil)
    }

    @Test("taken off the moment, here or elsewhere, the question goes and nothing is sent")
    func takenOff() async throws {
        let rig = try await asked([Self.sTom, Self.sInes])
        let tapped = try #require(try rig.question()), moment = try rig.moment()
        rig.server.souls[rig.id] = [.init(id: Self.sInes, name: "Inès")]
        #expect(await rig.model.show(tapped, on: moment, rig.store) == .nothing)
        #expect(rig.server.shares.isEmpty && rig.model.note == nil)
        #expect(try rig.question()?.name == "Inès Moreau")
        rig.server.souls[rig.id] = []
        rig.model.peopleSaved([])
        #expect(try rig.question() == nil)
        rig.server.souls[rig.id] = [.init(id: Self.sInes, name: "Inès")]
        #expect(try rig.question() == nil, "someone else noting them again asks nothing here")
    }

    @Test("a read that fails sends nothing, says so and keeps the question")
    func readFails() async throws {
        let rig = try await asked()
        let tapped = try #require(try rig.question()), moment = try rig.moment()
        rig.server.readsFail = true
        #expect(await rig.model.show(tapped, on: moment, rig.store) == .nothing)
        #expect(rig.server.shares.isEmpty && rig.model.problem != nil)
        #expect(rig.model.question(on: moment) == tapped)
        rig.server.readsFail = false
        #expect(try await rig.show() == .shown)
        #expect(rig.model.problem == nil)
    }

    @Test("the lists cannot be read as someone is noted: nothing is asked")
    func offerFails() async throws {
        let rig = try Rig(payload())
        rig.server.readsFail = true
        await rig.model.offer([Self.sTom], rig.store)
        rig.server.readsFail = false
        #expect(try rig.question() == nil)
    }

    @Test("the moment is gone: before the share, and during it")
    func momentGone() async throws {
        for isDuringShare in [false, true] {
            let rig = try await asked()
            let tapped = try #require(try rig.question()), moment = try rig.moment()
            if isDuringShare {
                rig.server.onShare = { rig.server.delete(rig.id) }
            } else {
                rig.server.delete(rig.id)
            }
            #expect(await rig.model.show(tapped, on: moment, rig.store) == .gone)
        }
    }

    // MARK: - A share that did not go through

    @Test("refused: said by name, the audience still named, and the question does not come back")
    func refused() async throws {
        let rig = try await asked([Self.sTom, Self.sInes], sharing: people(Self.lea))
        rig.server.shareFaults = [.refused("rate_limited")]
        #expect(try await rig.show() == .nothing)
        let pending = try #require(rig.model.pending)
        #expect(pending.failure == .refused && !pending.missesAName)
        #expect(pending.message == String(localized: "\("Tom") can’t see this moment yet"))
        #expect(try rig.moment().sharing == people(Self.lea), "never only Me")
        #expect(try rig.question() == nil, "the next one waits for this one")
        // A read of the page's own changes nothing of it.
        _ = try await rig.pendings.read(rig.id, isCheck: false) { try rig.server.detail(rig.id) }
        #expect(rig.model.pending?.failure == .refused)
        rig.server.shareElsewhere(people(Self.ines), on: rig.id)
        #expect(await rig.model.retry(rig.store) == .shown)
        #expect(rig.server.sharing(of: rig.id) == people(Self.ines, Self.tom), "Retry reads again: not Léa")
        #expect(rig.model.pending == nil)
    }

    @Test("refused, then public elsewhere: Retry sends nothing and the line goes")
    func refusedThenPublic() async throws {
        let rig = try await asked()
        rig.server.shareFaults = [.refused("rate_limited")]
        _ = try await rig.show()
        rig.server.shareElsewhere(MomentSharing(level: .public), on: rig.id)
        #expect(await rig.model.retry(rig.store) == .nothing)
        #expect(rig.server.shares.count == 1 && rig.model.pending == nil)
    }

    @Test("refused, then the connection goes, or they are taken off: the line goes with them", arguments: [true, false])
    func refusedThenGone(isConnection: Bool) async throws {
        let rig = try await asked()
        rig.server.shareFaults = [.refused("rate_limited")]
        _ = try await rig.show()
        if isConnection { rig.server.connections = [] } else { rig.model.peopleSaved([Self.sInes]) }
        #expect(await rig.model.retry(rig.store) == .nothing)
        #expect(rig.model.pending == nil && rig.server.shares.count == 1)
        #expect((rig.model.note != nil) == isConnection)
    }

    @Test("no answer, and it landed: nobody is named until the moment is read again")
    func lostAndLanded() async throws {
        let rig = try await asked([Self.sTom], sharing: people(Self.lea))
        rig.server.shareFaults = [.lostAnswer]
        #expect(try await rig.show() == .nothing)
        #expect(rig.model.pending?.message == unansweredShareMessage)
        #expect(try rig.moment().sharing == nil && rig.question() == nil)
        #expect(await rig.model.retry(rig.store) == .nothing, "only a check may settle it")
        try await rig.check()
        #expect(rig.model.pending == nil)
        #expect(try rig.moment().sharing == people(Self.lea, Self.tom) && rig.question() == nil)
    }

    @Test("no answer, and it never arrived: the check says they are left out, and Retry adds them",
          arguments: [MomentSharing.onlyMe, MomentSharing(level: .people, connectionIds: [lea])])
    func lostAndNotLanded(before: MomentSharing) async throws {
        let rig = try await asked([Self.sTom], sharing: before)
        rig.server.shareFaults = [.neverArrived]
        _ = try await rig.show()
        #expect(try rig.moment().sharing == nil)
        // The page's own read proves nothing: the share may still land.
        _ = try await rig.pendings.read(rig.id, isCheck: false) { try rig.server.detail(rig.id) }
        #expect(rig.model.pending?.failure == .unchecked)
        try await rig.check()
        #expect(rig.model.pending?.failure == .refused)
        #expect(rig.model.pending?.message == String(localized: "\("Tom") can’t see this moment yet"))
        #expect(try rig.moment().sharing == before)
        #expect(await rig.model.retry(rig.store) == .shown)
        #expect(rig.server.sharing(of: rig.id).connectionIds == before.connectionIds.union([Self.tom]))
    }

    @Test("no answer, and wider elsewhere since: the check ends it")
    func lostThenWider() async throws {
        let rig = try await asked()
        rig.server.shareFaults = [.neverArrived]
        _ = try await rig.show()
        rig.server.shareElsewhere(MomentSharing(level: .connections), on: rig.id)
        try await rig.check()
        #expect(rig.model.pending == nil)
        #expect(try rig.moment().sharing?.level == .connections)
    }
}
