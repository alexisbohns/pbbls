import Foundation
import Testing
@testable import Pebbles

@Suite("Soul links")
struct SoulLinkTests {
    private static let lea = UUID()

    private func connection(_ name: String?, id: UUID = UUID()) -> Connection {
        SharedMomentFixtures.connection(id, name: name)
    }

    /// The bodies PostgREST returns for `SoulLink.columns`, explicit null included.
    @Test("a linked and an unlinked person decode")
    func decodes() throws {
        let json = Data("""
        [{"id":"5dabcb08-96a0-4ee0-8ae6-c247aec58ca8","name":"Léa","connection_id":"0b8f7c6e-3f0e-4e0f-9a43-0f7f0d1b2c3d"},
         {"id":"6dabcb08-96a0-4ee0-8ae6-c247aec58ca8","name":"Maman","connection_id":null}]
        """.utf8)
        let links = try JSONDecoder().decode([SoulLink].self, from: json)
        #expect(links.map(\.name) == ["Léa", "Maman"])
        #expect(links[0].connectionId == UUID(uuidString: "0B8F7C6E-3F0E-4E0F-9A43-0F7F0D1B2C3D"))
        #expect(links[1].connectionId == nil)
    }

    @Test("link_soul gets lowercased ids, and an explicit null to unlink")
    func params() throws {
        let soul = try #require(UUID(uuidString: "5DABCB08-96A0-4EE0-8AE6-C247AEC58CA8"))
        let peer = try #require(UUID(uuidString: "0B8F7C6E-3F0E-4E0F-9A43-0F7F0D1B2C3D"))
        func body(_ connectionId: UUID?) throws -> String {
            let encoder = JSONEncoder()
            encoder.outputFormatting = [.sortedKeys]
            let data = try encoder.encode(LinkSoulParams(soulId: soul, connectionId: connectionId))
            return String(bytes: data, encoding: .utf8) ?? ""
        }
        #expect(try body(peer) == #"{"p_connection_id":"0b8f7c6e-3f0e-4e0f-9a43-0f7f0d1b2c3d","p_soul_id":"5dabcb08-96a0-4ee0-8ae6-c247aec58ca8"}"#)
        #expect(try body(nil) == #"{"p_connection_id":null,"p_soul_id":"5dabcb08-96a0-4ee0-8ae6-c247aec58ca8"}"#)
    }

    @Test("a name matches a full name or its first word, without accents or case",
          arguments: ["Léa Martin", "lea", " LEA  martin "])
    func matches(name: String) {
        let people = [connection("Léa Martin", id: Self.lea), connection("Tom"), connection(nil)]
        #expect([SoulLink]().match(name: name, among: people)?.id == Self.lea)
    }

    @Test("two that could be, one already taken, or no name: no guess")
    func noMatch() {
        let one = connection("Léa Martin", id: Self.lea)
        #expect([SoulLink]().match(name: "Léa", among: [one, connection("Léa Petit")]) == nil)
        #expect([SoulLink]().match(name: "Martin", among: [one]) == nil)
        #expect([SoulLink]().match(name: "  ", among: [one, connection(nil)]) == nil)
        let taken = [SoulLink(id: UUID(), name: "Lili", connectionId: Self.lea)]
        #expect(taken.match(name: "Léa", among: [one]) == nil)
        // The free Léa is not a better guess because the other one is taken.
        #expect(taken.match(name: "Léa", among: [one, connection("Léa Petit")]) == nil)
    }
}
