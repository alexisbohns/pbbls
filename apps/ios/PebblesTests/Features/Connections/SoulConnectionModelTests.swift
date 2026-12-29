import Foundation
import Testing
@testable import Pebbles

@Suite("Soul connection model")
@MainActor
struct SoulConnectionModelTests {
    private struct Refused: LocalizedError { let errorDescription: String? }

    private final class Server {
        var connections: [Connection] = []
        var links: [SoulLink] = []
        var refusal: String?
        var readFails = false
        var writes: [UUID?] = []
    }

    private let soul = UUID()
    private let lea = SharedMomentFixtures.connection(name: "Léa Martin")
    private let tom = SharedMomentFixtures.connection(name: "Tom")

    private func server(linkedTo id: UUID? = nil, others: [SoulLink] = []) -> Server {
        let server = Server()
        server.connections = [lea, tom]
        server.links = [SoulLink(id: soul, name: "Léa", connectionId: id)] + others
        return server
    }

    private func model(_ server: Server) async -> SoulConnectionModel {
        let model = SoulConnectionModel(soulId: soul, store: SoulConnectionStore(
            connections: {
                if server.readFails { throw Refused(errorDescription: "offline") }
                return server.connections
            },
            links: { server.links },
            link: { _, id in
                if let refusal = server.refusal { throw Refused(errorDescription: refusal) }
                server.writes.append(id)
            }))
        await model.load()
        return model
    }

    @Test("nothing is asked without connections, or when they cannot be read")
    func hidden() async {
        let empty = server()
        empty.connections = []
        #expect(await !model(empty).showsRow)
        let offline = server()
        offline.readFails = true
        #expect(await !model(offline).showsRow)
        #expect(await model(server()).showsRow)
    }

    @Test("the same name is picked but not written until Link")
    func link() async {
        let server = server()
        let model = await model(server)
        model.startPicking(name: "Léa")
        #expect(model.pickedId == lea.id && model.canLink)
        #expect(server.writes.isEmpty && model.linked == nil)
        #expect(await model.link())
        #expect(server.writes == [lea.id])
        #expect(model.linked?.id == lea.id)
    }

    @Test("a link is changed in one write")
    func change() async {
        let server = server(linkedTo: lea.id)
        let model = await model(server)
        model.startPicking(name: "Léa")
        #expect(model.pickedId == lea.id && !model.canLink)
        model.pick(tom)
        #expect(await model.link())
        #expect(server.writes == [tom.id])
        #expect(model.linked?.id == tom.id)
    }

    @Test("undo writes null; a failed one keeps the link and says so")
    func undo() async {
        let server = server(linkedTo: lea.id)
        let model = await model(server)
        server.refusal = "offline"
        await model.unlink()
        #expect(model.linked?.id == lea.id && model.unlinkError != nil)
        server.refusal = nil
        await model.unlink()
        #expect(server.writes == [nil])
        #expect(model.linked == nil && model.unlinkError == nil)
    }

    @Test("someone else's connection cannot be picked")
    func taken() async {
        let model = await model(server(others: [SoulLink(id: UUID(), name: "Tommy", connectionId: tom.id)]))
        #expect(model.taken(tom)?.name == "Tommy")
        model.startPicking(name: "Zoé")
        model.pick(tom)
        #expect(model.pickedId == nil && !model.canLink)
    }

    @Test("a connection linked elsewhere meanwhile is said, and shown as taken")
    func alreadyLinked() async {
        let server = server()
        let model = await model(server)
        model.startPicking(name: "Léa")
        server.refusal = "connection_already_linked"
        server.links.append(SoulLink(id: UUID(), name: "Lili", connectionId: lea.id))
        #expect(await !model.link())
        #expect(model.linkError == SoulLinkRefusal.alreadyLinked.message)
        #expect(model.taken(lea)?.name == "Lili" && model.pickedId == nil)
    }

    @Test("a connection removed meanwhile is said, and leaves the list")
    func connectionGone() async {
        let server = server()
        let model = await model(server)
        model.startPicking(name: "Léa")
        server.refusal = "connection_not_found"
        server.connections = [tom]
        #expect(await !model.link())
        #expect(model.linkError == SoulLinkRefusal.connectionGone.message)
        #expect(model.connections.map(\.id) == [tom.id] && model.pickedId == nil)
    }

    @Test("any other failure keeps the pick, to try again")
    func otherFailure() async {
        let server = server()
        let model = await model(server)
        model.startPicking(name: "Léa")
        server.refusal = "The network connection was lost."
        #expect(await !model.link())
        #expect(model.linkError != nil && model.canLink)
        server.refusal = nil
        #expect(await model.link())
        #expect(model.linkError == nil)
    }
}
