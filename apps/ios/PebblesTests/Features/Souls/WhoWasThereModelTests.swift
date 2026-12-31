import Foundation
import Supabase
import Testing
@testable import Pebbles

@Suite("Who was there model")
@MainActor
struct WhoWasThereModelTests {

    private final class Server {
        var writes: [[UUID]] = []
        var failure: Error?
        var reloads = 0
        /// The souls that still exist; nil when they cannot be read.
        var known: [UUID]?
        /// Holds a write until the test lets it go.
        var held: CheckedContinuation<Void, Never>?
        var holds = false
    }

    private let moment = UUID()
    private let lea = UUID()
    private let tom = UUID()

    private func model(_ server: Server, saved: [UUID]) -> WhoWasThereModel {
        WhoWasThereModel(momentId: moment, saved: saved, write: { id, souls in
            #expect(id == moment)
            server.writes.append(souls)
            if server.holds { await withCheckedContinuation { server.held = $0 } }
            if let failure = server.failure { throw failure }
        }, reloadSouls: {
            server.reloads += 1
            return server.known
        })
    }

    @Test("Done on an unchanged set closes without a write, whatever the order")
    func unchanged() async {
        let server = Server()
        let model = model(server, saved: [lea, tom])
        #expect(model.selection == [lea, tom])
        model.selection = [tom, lea]
        #expect(await model.done())
        #expect(server.writes.isEmpty)
    }

    @Test("a choice left without Done writes nothing")
    func dismissed() async {
        let server = Server()
        let model = model(server, saved: [lea])
        model.selection = [lea, tom]
        await Task.yield()
        #expect(server.writes.isEmpty)
    }

    @Test("Done writes the whole set once, and an emptied one too")
    func writes() async {
        let server = Server()
        let model = model(server, saved: [lea])
        model.selection = [lea, tom]
        #expect(await model.done())
        #expect(await model.done())
        #expect(server.writes == [[lea, tom]])
        model.selection = []
        #expect(await model.done())
        #expect(server.writes.last == [])
        #expect(server.writes.count == 2)
    }

    @Test("a failure keeps the choice, says so without the server's words, and Done tries again")
    func retry() async {
        let server = Server()
        server.failure = PostgrestError(code: "XX000", message: "internal detail")
        let model = model(server, saved: [])
        model.selection = [tom]
        #expect(await !model.done())
        #expect(model.selection == [tom])
        #expect(model.saveError == String(localized: "Couldn't save. Please try again."))
        #expect(!model.isSaving && !model.momentIsGone)
        #expect(server.reloads == 0)
        server.failure = nil
        #expect(await model.done())
        #expect(model.saveError == nil)
        #expect(server.writes == [[tom], [tom]])
    }

    @Test("after a lost answer the moment may hold the new set: Done on the old one writes it")
    func lostAnswer() async {
        let server = Server()
        server.failure = URLError(.networkConnectionLost)
        let model = model(server, saved: [lea])
        #expect(!model.isUnsure)
        model.selection = [lea, tom]
        #expect(await !model.done())
        #expect(model.isUnsure)
        server.failure = nil
        model.selection = [lea]
        #expect(await model.done())
        #expect(server.writes == [[lea, tom], [lea]])
        #expect(!model.isUnsure)
    }

    @Test("someone deleted meanwhile leaves the choice, the others stay, and nothing is written by itself")
    func soulGone() async {
        let server = Server()
        server.failure = PostgrestError(code: "42501", message: "soul_not_owned")
        server.known = [lea]
        let model = model(server, saved: [])
        model.selection = [lea, tom]
        #expect(await !model.done())
        #expect(server.reloads == 1)
        #expect(model.selection == [lea])
        #expect(server.writes.count == 1)
        server.failure = nil
        #expect(await model.done())
        #expect(server.writes.last == [lea])
    }

    @Test("a list that cannot be read again drops nobody")
    func soulGoneUnread() async {
        let server = Server()
        server.failure = PostgrestError(code: "42501", message: "soul_not_owned")
        let model = model(server, saved: [])
        model.selection = [lea, tom]
        #expect(await !model.done())
        #expect(model.selection == [lea, tom])
    }

    @Test("a moment deleted meanwhile is said to be gone")
    func momentGone() async {
        let server = Server()
        server.failure = PostgrestError(code: "P0002", message: "moment_not_found")
        let model = model(server, saved: [])
        model.selection = [lea]
        #expect(await !model.done())
        #expect(model.momentIsGone)
    }

    @Test("two quick taps on Done write once")
    func twoTaps() async {
        let server = Server()
        server.holds = true
        let model = model(server, saved: [])
        model.selection = [lea]
        let first = Task { await model.done() }
        while server.held == nil { await Task.yield() }
        #expect(model.isSaving)
        #expect(await !model.done())
        server.held?.resume()
        #expect(await first.value)
        #expect(server.writes == [[lea]])
    }
}
