import Foundation
import Testing
@testable import Pebbles

/// `apps/web/lib/sharing/proposals.test.ts`, the part of F16. Names are matched in `SoulLinkTests`.
@Suite("Link proposals")
struct LinkProposalsTests {
    private static let sTom = UUID(), sInes = UUID(), sMax = UUID()
    private static let tom = SharedMomentFixtures.connection(name: "Tom")
    private static let ines = SharedMomentFixtures.connection(name: "Inès Moreau")
    private static let unlinked = [SoulLink(id: sTom, name: "Tom", connectionId: nil),
                                   SoulLink(id: sInes, name: "Inès", connectionId: nil),
                                   SoulLink(id: sMax, name: "Max", connectionId: nil)]

    private func ask(before: [UUID] = [], staged: [UUID] = [sTom, sInes, sMax], links: [SoulLink] = unlinked,
                     connections: [Connection]? = [ines, tom],
                     isDeclined: (UUID, UUID) -> Bool = { _, _ in false }) -> [UUID]? {
        LinkProposals.question(before: before, staged: staged, links: links, connections: connections,
                               isDeclined: isDeclined).map { [$0.soulId, $0.connection.id] }
    }

    @Test("asks for the latest picked first, one at a time")
    func latestFirst() {
        #expect(ask() == [Self.sInes, Self.ines.id])
        #expect(ask { $0 == Self.sInes && $1 == Self.ines.id } == [Self.sTom, Self.tom.id])
        #expect(ask { _, _ in true } == nil)
    }

    @Test("asks nothing of those already there, unpicked, or linked")
    func notAsked() {
        #expect(ask(before: [Self.sInes]) == [Self.sTom, Self.tom.id])
        #expect(ask(staged: [Self.sMax]) == nil)
        #expect(ask(links: [SoulLink(id: Self.sTom, name: "Tom", connectionId: Self.tom.id),
                            SoulLink(id: Self.sInes, name: "Inès", connectionId: Self.ines.id)]) == nil)
    }

    @Test("asks nothing while the connections are not known")
    func unknown() {
        #expect(ask(connections: nil) == nil)
    }

    @Test("asks of someone whose connection is gone, for the one they are now")
    func connectionGone() {
        #expect(ask(staged: [Self.sTom], links: [SoulLink(id: Self.sTom, name: "Tom", connectionId: UUID())])
                    == [Self.sTom, Self.tom.id])
    }

    @Test("two connections with the first name, or one that is someone else already: no question")
    func ambiguous() {
        let other = SharedMomentFixtures.connection(name: "Inès Petit")
        #expect(ask(staged: [Self.sInes], connections: [Self.ines, other]) == nil)
        let taken = Self.unlinked + [SoulLink(id: UUID(), name: "Nès", connectionId: Self.ines.id)]
        #expect(ask(staged: [Self.sInes], links: taken) == nil)
    }
}
