import Foundation
import Testing
@testable import Pebbles

/// `apps/web/lib/sharing/proposals.test.ts`, the part of F15.
@Suite("Show proposals")
struct ShowProposalsTests {
    private static let sTom = UUID(), sInes = UUID(), sMax = UUID()
    private static let tom = SharedMomentFixtures.connection(name: "Tom")
    private static let ines = SharedMomentFixtures.connection(name: "Inès Moreau")
    private static let lea = SharedMomentFixtures.connection(name: "Léa Martin")
    private static let links = [SoulLink(id: sTom, name: "Tom", connectionId: tom.id),
                                SoulLink(id: sInes, name: "Inès", connectionId: ines.id),
                                SoulLink(id: sMax, name: "Max", connectionId: nil)]

    private func moment(_ name: String? = "Le canal", words: String? = nil, photo: Bool = false,
                        sharing: MomentSharing? = .onlyMe, people: [UUID] = [sTom, sInes, sMax],
                        extras: [String: Any] = [:]) throws -> MomentDetail {
        var payload = SaveMomentPayload()
        payload.name = name
        payload.description = words
        payload.happenedAt = Date(timeIntervalSince1970: 1_798_000_000)
        if photo { payload.snaps = [.init(id: UUID(), storagePath: "u/p1", sortOrder: 0)] }
        var detail = try KeepRow.make(payload, extras)
        detail.souls = people.map { .init(id: $0, name: "x") }
        detail.sharing = sharing
        return detail
    }

    private func people(_ list: Connection..., photo: Bool = false) -> MomentSharing {
        MomentSharing(level: .people, connectionIds: Set(list.map(\.id)), photosShared: photo)
    }

    private func propose(_ added: [UUID], _ moment: MomentDetail,
                         _ connections: [Connection] = [ines, tom]) -> [String] {
        ShowProposals.list(added: added, links: Self.links, connections: connections, moment: moment).map(\.name)
    }

    @Test("keeps the order of adding, and leaves out who is not linked")
    func order() throws {
        let moment = try moment()
        #expect(propose([Self.sTom, Self.sMax, Self.sInes], moment) == ["Tom", "Inès Moreau"])
        #expect(propose([Self.sInes, Self.sTom], moment) == ["Inès Moreau", "Tom"])
        #expect(propose([Self.sMax, UUID()], moment).isEmpty)
    }

    @Test("asks nothing when they can already see it, nor at a level that is not known")
    func alreadySeen() throws {
        #expect(propose([Self.sTom, Self.sInes], try moment(sharing: people(Self.tom))) == ["Inès Moreau"])
        for sharing in [MomentSharing(level: .connections), MomentSharing(level: .public), nil] {
            #expect(propose([Self.sTom], try moment(sharing: sharing)).isEmpty)
        }
    }

    @Test("asks nothing for a connection that is gone, nor for someone no longer noted")
    func gone() throws {
        #expect(propose([Self.sTom], try moment(), [Self.ines]).isEmpty)
        #expect(propose([Self.sTom], try moment(people: [Self.sInes])).isEmpty)
    }

    @Test("asks nothing when there is nothing they could read or see")
    func nothingToSee() throws {
        #expect(propose([Self.sTom], try moment(nil)).isEmpty)
        #expect(propose([Self.sTom], try moment(" ", words: "\n")).isEmpty)
        let voice: [String: Any] = ["voice": ["id": UUID().uuidString, "storage_path": "u/v", "duration_ms": 9]
                                        as [String: Any]]
        #expect(propose([Self.sTom], try moment(nil, extras: voice)).isEmpty)
        #expect(propose([Self.sTom], try moment(nil, words: "La lumière")) == ["Tom"])
        // At Me the photo is still a question; once answered no, it stays private.
        #expect(propose([Self.sTom], try moment(nil, photo: true)) == ["Tom"])
        #expect(propose([Self.sTom], try moment(nil, photo: true, sharing: people(Self.ines))).isEmpty)
        #expect(propose([Self.sTom], try moment(nil, photo: true, sharing: people(Self.ines, photo: true))) == ["Tom"])
    }

    private func accept(_ moment: MomentDetail,
                        _ connections: [Connection] = [ines, tom, lea]) throws -> ShowProposals.Acceptance {
        ShowProposals.accept(Self.tom.id, sharing: try #require(moment.sharing), moment: moment,
                             connections: connections)
    }

    @Test("at Me with no photo, shares with them alone; with one, the sheet asks about it")
    func atMe() throws {
        #expect(try accept(moment()) == .share(people(Self.tom)))
        #expect(try accept(moment(photo: true)) == .openSheet(picked: Self.tom.id))
    }

    @Test("joins the people already chosen, and the photo's answer stands", arguments: [true, false])
    func joins(photo: Bool) throws {
        #expect(try accept(moment(photo: true, sharing: people(Self.lea, photo: photo)))
                    == .share(people(Self.lea, Self.tom, photo: photo)))
    }

    @Test("does not send someone who is gone: the server would refuse everyone")
    func dropsGone() throws {
        let gone = SharedMomentFixtures.connection(name: "Gone")
        #expect(try accept(moment(sharing: people(Self.lea, gone))) == .share(people(Self.lea, Self.tom)))
    }

    @Test("sends nothing once they can see it: it would take it away from everyone else")
    func seen() throws {
        for sharing in [MomentSharing(level: .connections), MomentSharing(level: .public), people(Self.tom)] {
            #expect(try accept(moment(sharing: sharing)) == .alreadySeen)
        }
        #expect(try accept(moment(sharing: MomentSharing(level: .public)), [Self.lea]) == .alreadySeen)
    }

    @Test("tells someone no longer a connection from someone who sees it")
    func notConnected() throws {
        for sharing in [.onlyMe, MomentSharing(level: .connections), people(Self.tom)] {
            #expect(try accept(moment(sharing: sharing), [Self.lea]) == .notConnected)
        }
    }

    @Test("a photo made private meanwhile, with nothing else to see, is left to the sheet")
    func onlyAPrivatePhoto() throws {
        #expect(try accept(moment(nil, photo: true, sharing: people(Self.lea))) == .openSheet(picked: Self.tom.id))
    }
}
