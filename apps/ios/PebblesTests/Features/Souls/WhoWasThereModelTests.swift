import Foundation
import Supabase
import Testing
@testable import Pebbles

@Suite("Who was there model")
@MainActor
struct WhoWasThereModelTests {

    private final class Server {
        /// Who the moment holds now, whoever put them there.
        var people: [UUID]
        var reads = 0
        var readFailure: Error?
        var writes: [[UUID]] = []
        var failure: Error?
        /// The write lands although `failure` is all the phone hears.
        var landsAnyway = false
        var reloads = 0
        /// The souls that still exist; nil when they cannot be read.
        var known: [UUID]?
        /// Holds a write until the test lets it go.
        var held: CheckedContinuation<Void, Never>?
        var holds = false
        /// What VoiceOver was told.
        var said: [String] = []

        init(people: [UUID] = []) { self.people = people }
    }

    private let moment = UUID()
    private let lea = UUID()
    private let tom = UUID()
    /// Noted on another device; this phone has never heard of them.
    private let zoe = UUID()

    private func model(_ server: Server, saved: [UUID]) -> WhoWasThereModel {
        WhoWasThereModel(momentId: moment, saved: saved, read: { id in
            #expect(id == moment)
            server.reads += 1
            if let failure = server.readFailure { throw failure }
            return server.people
        }, write: { id, souls in
            #expect(id == moment)
            server.writes.append(souls)
            if server.holds { await withCheckedContinuation { server.held = $0 } }
            if server.failure == nil || server.landsAnyway { server.people = souls }
            if let failure = server.failure { throw failure }
        }, reloadSouls: {
            server.reloads += 1
            return server.known
        }, say: { server.said.append($0) })
    }

    @Test("Done on an unchanged set closes without a write, whatever the order")
    func unchanged() async {
        let server = Server(people: [lea, tom])
        let model = model(server, saved: [lea, tom])
        #expect(model.selection == [lea, tom])
        model.selection = [tom, lea]
        #expect(await model.done())
        #expect(server.writes.isEmpty && server.reads == 0)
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
        let server = Server(people: [lea])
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

    @Test("each failed Done is said once; a moment that is gone closes the sheet, and its page says so")
    func says() async {
        let server = Server()
        server.failure = URLError(.notConnectedToInternet)
        let model = model(server, saved: [])
        model.selection = [tom]
        let line = String(localized: "Couldn't save. Please try again.")
        #expect(await !model.done())
        #expect(server.said == [line])
        #expect(await !model.done())
        #expect(server.said == [line, line])
        server.failure = PostgrestError(code: "P0002", message: "moment_not_found")
        #expect(await !model.done())
        #expect(model.momentIsGone && server.said.count == 2)
    }

    @Test("after a lost answer the moment may hold the new set: Done on the old one writes it")
    func lostAnswer() async {
        let server = Server(people: [lea])
        server.failure = URLError(.networkConnectionLost)
        server.landsAnyway = true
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
        #expect(model.goneSouls == [tom])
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

    // MARK: Someone else changes the moment too

    @Test("someone noted on another device since the page loaded stays, whatever is changed here")
    func notedElsewhere() async {
        let server = Server(people: [lea, tom, zoe])
        let model = model(server, saved: [lea])
        model.selection = [lea, tom]
        #expect(await model.done())
        model.selection = model.selection.filter { $0 != lea }
        #expect(await model.done())
        #expect(server.people == [tom, zoe])
        #expect(model.written == [tom, zoe])
        #expect(model.selection == [tom, zoe], "the choice takes the set really written")
    }

    @Test("someone taken off on another device is not brought back")
    func takenOffElsewhere() async {
        let server = Server(people: [lea])
        let model = model(server, saved: [lea, tom])
        model.selection = [lea, tom, zoe]
        #expect(await model.done())
        #expect(server.writes == [[lea, zoe]])
    }

    @Test("a choice opened before the people were known takes nobody off")
    func openedTooEarly() async {
        let server = Server(people: [lea, zoe])
        let model = model(server, saved: [])
        model.selection = [tom]
        #expect(await model.done())
        #expect(server.writes == [[lea, zoe, tom]])
    }

    @Test("nothing is written when the moment cannot be read just before: the choice stays, Done tries again")
    func unreadable() async {
        let server = Server(people: [lea, zoe])
        server.readFailure = URLError(.notConnectedToInternet)
        let model = model(server, saved: [lea])
        model.selection = [lea, tom]
        #expect(await !model.done())
        #expect(server.writes.isEmpty)
        #expect(model.selection == [lea, tom])
        #expect(model.saveError != nil)
        #expect(!model.isUnsure, "nothing was sent")
        server.readFailure = nil
        #expect(await model.done())
        #expect(server.writes == [[lea, zoe, tom]])
    }

    @Test("a lost write that landed is confirmed by the same set, and erases nobody it brought along")
    func lostThenRetried() async {
        let server = Server(people: [lea, zoe])
        server.failure = URLError(.networkConnectionLost)
        server.landsAnyway = true
        let model = model(server, saved: [lea])
        model.selection = [lea, tom]
        #expect(await !model.done())
        server.failure = nil
        #expect(await model.done())
        #expect(server.writes == [[lea, zoe, tom], [lea, zoe, tom]])
        #expect(server.people == [lea, zoe, tom])
        #expect(!model.isUnsure)
    }

    @Test("after a lost write, a page still showing the old people erases nobody")
    func oldPageAfterALostWrite() async {
        let server = Server(people: [lea, tom])
        let model = model(server, saved: [lea])
        model.selection = [lea, zoe]
        #expect(await model.done())
        #expect(server.writes == [[lea, tom, zoe]])
    }

    @Test("a refusal drops who was added and is gone, never someone the moment already had")
    func refusalKeepsTheMomentsPeople() async {
        let server = Server(people: [zoe])
        server.failure = PostgrestError(code: "42501", message: "soul_not_owned")
        server.known = [lea]
        let model = model(server, saved: [zoe])
        model.selection = [zoe, lea, tom]
        #expect(await !model.done())
        #expect(model.selection == [zoe, lea])
        #expect(model.goneSouls == [tom])
    }

    @Test("a moment found gone by the read closes too")
    func momentGoneAtTheRead() async {
        let server = Server()
        server.readFailure = PostgrestError(code: "P0002", message: "moment_not_found")
        let model = model(server, saved: [])
        model.selection = [lea]
        #expect(await !model.done())
        #expect(model.momentIsGone)
        #expect(server.writes.isEmpty)
    }

    // MARK: Late writes and waiting drafts

    @Test("a lost write still on its way is overruled: the settled set is sent, not taken for done")
    func lateWrite() async {
        let server = Server(people: [lea])
        server.failure = URLError(.networkConnectionLost)
        let model = model(server, saved: [lea])
        model.selection = [lea, tom]
        #expect(await !model.done())
        // Not landed when the moment is read again; it lands afterwards.
        server.failure = nil
        model.selection = [lea]
        #expect(await model.done())
        #expect(server.writes == [[lea, tom], [lea]])
        #expect(!model.isUnsure)
    }

    @Test("two lost writes in a row: whoever the first one added and is no longer wanted still leaves")
    func lostTwice() async {
        let server = Server(people: [lea])
        server.failure = URLError(.networkConnectionLost)
        let model = model(server, saved: [lea])
        model.selection = [lea, tom]
        #expect(await !model.done())
        model.selection = [lea]
        #expect(await !model.done())
        // The first one lands at last, and Zoé was noted elsewhere.
        server.people = [lea, tom, zoe]
        server.failure = nil
        #expect(await model.done())
        #expect(server.people == [lea, zoe])
    }

    @Test("someone taken off leaves the waiting draft even when the answer is lost")
    func removalReachesTheDraft() async throws {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("who-drafts-\(UUID().uuidString)")
        defer { try? FileManager.default.removeItem(at: dir) }
        let store = CompleteDraftStore(directory: dir)
        let owner = UUID(), ana = UUID()
        var draft = CompleteDraft()
        draft.valence = .neutralSmall
        draft.pendingSoulIds = [ana, zoe]
        store.save(draft, momentId: moment, ownerId: owner)
        let server = Server(people: [lea, ana])
        server.failure = URLError(.networkConnectionLost)
        server.landsAnyway = true
        let model = model(server, saved: [lea, ana])
        model.forget = { store.forgetPeople($0, momentId: moment, ownerId: owner) }
        model.selection = [lea]
        #expect(await !model.done())
        // The sheet is closed on that. The next flow restores what waits.
        let left = try #require(store.load(momentId: moment, ownerId: owner))
        #expect(left.pendingSoulIds == [zoe], "Ana is gone, Zoé was never shown here")
    }

    @Test("a write that went through takes everyone it dealt with out of the draft")
    func successReachesTheDraft() async {
        var forgotten: Set<UUID> = []
        let server = Server(people: [lea, zoe])
        let model = model(server, saved: [lea])
        model.forget = { forgotten.formUnion($0) }
        model.selection = [tom]
        #expect(await model.done())
        #expect(forgotten == [lea, tom, zoe])
    }

    @Test("those a Done noted, in the order chosen, without who was there before")
    func added() async {
        let server = Server(people: [lea])
        let model = model(server, saved: [lea])
        #expect(await model.done() && model.added.isEmpty)
        model.selection = [zoe, lea, tom]
        // Zoé was noted elsewhere meanwhile: chosen here all the same.
        server.people = [lea, zoe]
        #expect(await model.done())
        #expect(model.added == [zoe, tom])
    }

    @Test("a refused write noted nobody; the Done that lands after a lost answer did")
    func addedAfterALostAnswer() async {
        let server = Server()
        server.failure = URLError(.networkConnectionLost)
        server.landsAnyway = true
        let model = model(server, saved: [])
        model.selection = [tom]
        #expect(await !model.done() && model.added.isEmpty)
        server.failure = nil
        #expect(await model.done())
        #expect(model.added == [tom])
    }
}
