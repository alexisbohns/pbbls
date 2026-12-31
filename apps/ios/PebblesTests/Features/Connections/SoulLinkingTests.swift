import Foundation
import Supabase
import Testing
@testable import Pebbles

/// "Is Inès also your connection?" while noting who was there.
@Suite("Linking while noting")
@MainActor
struct SoulLinkingTests {
    @MainActor
    private final class Server {
        enum Fault { case refused(String), lostAnswer, neverArrived }
        var connections: [Connection] = []
        var links: [SoulLink] = []
        var faults: [Fault?] = []
        var readsFail = false
        var writes: [UUID?] = []
        /// What VoiceOver was told.
        var said: [String] = []
        var duringWrite: () -> Void = {}
        var duringRead: () -> Void = {}
        /// Reads fail from the next write on.
        var losesReads = false

        var store: SoulConnectionStore {
            SoulConnectionStore(connections: {
                if self.readsFail { throw URLError(.notConnectedToInternet) }
                return self.connections
            }, links: {
                if self.readsFail { throw URLError(.notConnectedToInternet) }
                let answer = self.links
                let runs = self.duringRead
                self.duringRead = {}
                runs()
                return answer
            }, link: { soul, connection in
                self.writes.append(connection)
                self.duringWrite()
                if self.losesReads { self.readsFail = true }
                await Task.yield()
                let fault = self.faults.isEmpty ? nil : self.faults.removeFirst()
                if case .refused(let slug) = fault { throw PostgrestError(code: "P0001", message: slug) }
                if case .neverArrived = fault { throw URLError(.notConnectedToInternet) }
                self.set(soul, connection)
                if case .lostAnswer = fault { throw URLError(.networkConnectionLost) }
            })
        }

        func set(_ soul: UUID, _ connection: UUID?) {
            let name = links.first { $0.id == soul }?.name ?? ""
            links = links.filter { $0.id != soul } + [SoulLink(id: soul, name: name, connectionId: connection)]
        }

        func connection(of soul: UUID) -> UUID? { links.first { $0.id == soul }?.connectionId }
    }

    private let sInes = UUID(), sTom = UUID()
    private let ines = SharedMomentFixtures.connection(name: "Inès Moreau")
    private let tom = SharedMomentFixtures.connection(name: "Tom")
    private let declines: LinkDeclineStore
    private let owner = UUID()

    init() throws {
        declines = LinkDeclineStore(defaults: try #require(UserDefaults(suiteName: "soul-linking-\(UUID())")))
    }

    private func server() -> Server {
        let server = Server()
        server.connections = [ines, tom]
        server.links = [SoulLink(id: sInes, name: "Inès", connectionId: nil),
                        SoulLink(id: sTom, name: "Tom", connectionId: nil)]
        return server
    }

    private func linking(_ server: Server, before: [UUID] = [], account: UUID? = nil) async -> SoulLinking {
        let account = account ?? owner
        let model = SoulLinking(before: before, store: server.store, declines: .init(
            isDeclined: { declines.isDeclined($0, $1, ownerId: account) },
            decline: { declines.decline($0, $1, ownerId: account) }), say: { server.said.append($0) })
        await model.load()
        return model
    }

    @Test("Yes links once however many taps, then offers Undo")
    func yes() async throws {
        let server = server(), model = await linking(server)
        let question = try #require(model.question(staged: [sInes]))
        #expect(question.name == "Inès" && question.connection == ines && !model.isLinked(sInes))
        async let first: Void = model.link(question)
        async let second: Void = model.link(question)
        _ = await (first, second)
        await model.link(question)
        #expect(server.writes == [ines.id])
        #expect(model.isLinked(sInes) && model.made == question && model.question(staged: [sInes]) == nil)
    }

    @Test("Undo takes back this link alone, and does not ask again")
    func undo() async throws {
        let server = server(), model = await linking(server)
        let question = try #require(model.question(staged: [sInes]))
        await model.link(question)
        async let first: Void = model.undo()
        async let second: Void = model.undo()
        _ = await (first, second)
        #expect(server.writes == [ines.id, nil] && server.connection(of: sInes) == nil)
        #expect(model.made == nil && !model.isLinked(sInes) && model.question(staged: [sInes]) == nil)
    }

    @Test("Undo leaves a link changed elsewhere since")
    func undoNotOurs() async throws {
        let server = server(), model = await linking(server)
        await model.link(try #require(model.question(staged: [sInes])))
        server.set(sInes, tom.id)
        await model.undo()
        #expect(server.writes == [ines.id] && server.connection(of: sInes) == tom.id && model.made == nil)
    }

    @Test("two links are undone one after the other, the latest first")
    func undoTwo() async throws {
        let server = server(), model = await linking(server)
        for staged in [[sInes], [sInes, sTom]] { await model.link(try #require(model.question(staged: staged))) }
        #expect(model.made?.soulId == sTom)
        await model.undo()
        #expect(server.connection(of: sTom) == nil && server.connection(of: sInes) == ines.id)
        #expect(model.made?.soulId == sInes)
    }

    @Test("an Undo that fails says so and can be tried again; one that landed unanswered is done")
    func undoFails() async throws {
        let server = server(), model = await linking(server)
        await model.link(try #require(model.question(staged: [sInes])))
        server.faults = [.neverArrived]
        await model.undo()
        #expect(model.failure?.message == String(localized: "Couldn't undo this link. Try again."))
        #expect(model.made != nil && model.isLinked(sInes))
        #expect(server.said == [String(localized: "Couldn't undo this link. Try again.")])
        server.faults = [.lostAnswer]
        await model.undo()
        #expect(server.said.count == 1)
        #expect(model.made == nil && model.failure == nil && !model.isLinked(sInes))
    }

    @Test("a refused link is said, and the question stays to try again")
    func refused() async throws {
        let server = server(), model = await linking(server)
        let question = try #require(model.question(staged: [sInes]))
        server.faults = [.neverArrived]
        await model.link(question)
        #expect(model.failure == .init(soulId: sInes, message: String(localized: "Couldn't link. Try again.")))
        #expect(model.question(staged: [sInes]) == question && model.made == nil && !model.isSaving)
        #expect(server.said == [String(localized: "Couldn't link. Try again.")])
        await model.link(question)
        #expect(server.said.count == 1)
        #expect(model.failure == nil && model.isLinked(sInes))
    }

    @Test("linked elsewhere meanwhile: said, the lists are read again, and the question goes")
    func taken() async throws {
        let server = server(), model = await linking(server)
        let question = try #require(model.question(staged: [sInes]))
        server.links.append(SoulLink(id: UUID(), name: "Nès", connectionId: ines.id))
        server.faults = [.refused("connection_already_linked")]
        await model.link(question)
        #expect(model.failure?.message == SoulLinkRefusal.alreadyLinked.message)
        #expect(model.question(staged: [sInes]) == nil)
    }

    @Test("a link whose answer was lost is read again: made, it can be undone")
    func lostAnswer() async throws {
        let server = server(), model = await linking(server)
        let question = try #require(model.question(staged: [sInes]))
        server.faults = [.lostAnswer]
        await model.link(question)
        #expect(model.made == question && model.failure == nil && model.isLinked(sInes))
    }

    @Test("No is remembered for this account and pair, and by no other account")
    func declined() async throws {
        let server = server(), model = await linking(server)
        let question = try #require(model.question(staged: [sTom, sInes]))
        await model.decline(question)
        await model.decline(question)
        #expect(model.question(staged: [sTom, sInes])?.soulId == sTom)
        #expect(await linking(server).question(staged: [sInes]) == nil, "the next time the sheet opens")
        #expect(await linking(server, account: UUID()).question(staged: [sInes]) != nil)
        #expect(server.writes.isEmpty)
    }

    @Test("nothing is asked of who was there before, while the lists are unknown, or once unpicked")
    func silent() async {
        let server = server()
        #expect(await linking(server, before: [sInes]).question(staged: [sInes]) == nil)
        #expect(await linking(server).question(staged: []) == nil)
        server.readsFail = true
        let offline = await linking(server)
        #expect(offline.question(staged: [sInes]) == nil && offline.match("Inès") == nil)
    }

    @Test("a read crossed by a link never puts the old links back")
    func staleLoad() async throws {
        let server = server(), model = await linking(server)
        let question = try #require(model.question(staged: [sInes]))
        var write: Task<Void, Never>?
        server.duringRead = { write = Task { await model.link(question) } }
        await model.load()
        await write?.value
        #expect(model.isLinked(sInes) && model.question(staged: [sInes]) == nil)
    }

    @Test("an Undo that fails is said though its person has been unpicked since")
    func undoFailsUnpicked() async throws {
        let server = server(), model = await linking(server)
        await model.link(try #require(model.question(staged: [sInes])))
        server.faults = [.neverArrived]
        await model.undo()
        #expect(model.shownFailure(staged: [])?.message == String(localized: "Couldn't undo this link. Try again."))
    }

    @Test("a link that fails is not said once its person is unpicked")
    func linkFailsUnpicked() async throws {
        let server = server(), model = await linking(server)
        server.faults = [.neverArrived]
        await model.link(try #require(model.question(staged: [sInes])))
        #expect(model.shownFailure(staged: [sInes]) != nil && model.shownFailure(staged: [sTom]) == nil)
    }

    // MARK: - No answer, and no way to check

    /// Yes was tapped: its answer was lost, and nothing can be read since.
    private func unsure(hasLanded: Bool) async throws -> (Server, SoulLinking, LinkQuestion) {
        let server = server(), model = await linking(server)
        let question = try #require(model.question(staged: [sInes]))
        server.faults = [hasLanded ? .lostAnswer : .neverArrived]
        server.losesReads = true
        await model.link(question)
        return (server, model, question)
    }

    @Test("it is not said as a refusal, and a No that cannot be checked is not kept")
    func unsureNo() async throws {
        let (server, model, question) = try await unsure(hasLanded: true)
        let unknown = SoulLinking.Failure(soulId: sInes, message: String(localized: "Something went wrong. Please try again."))
        #expect(model.failure == unknown && model.question(staged: [sInes]) == question)
        await model.decline(question)
        #expect(model.failure == unknown && model.question(staged: [sInes]) == question && !model.isSaving)
        #expect(!declines.isDeclined(sInes, ines.id, ownerId: owner))
        #expect(server.writes == [ines.id])
    }

    @Test("a No that finds the link made shows it, with Undo, and is not kept")
    func unsureNoFindsIt() async throws {
        let (server, model, question) = try await unsure(hasLanded: true)
        server.readsFail = false
        server.losesReads = false
        await model.decline(question)
        #expect(model.made == question && model.isLinked(sInes) && model.failure == nil)
        #expect(!declines.isDeclined(sInes, ines.id, ownerId: owner))
        await model.undo()
        #expect(server.connection(of: sInes) == nil && model.question(staged: [sInes]) == nil)
    }

    @Test("a No that finds no link is kept")
    func unsureNoFindsNone() async throws {
        let (server, model, question) = try await unsure(hasLanded: false)
        server.readsFail = false
        await model.decline(question)
        #expect(model.made == nil && model.failure == nil && model.question(staged: [sInes]) == nil)
        #expect(declines.isDeclined(sInes, ines.id, ownerId: owner))
    }

    @Test("the next read that works finds the link made, and offers Undo")
    func unsureThenRead() async throws {
        let (server, model, question) = try await unsure(hasLanded: true)
        server.readsFail = false
        await model.load()
        #expect(model.made == question && model.failure == nil && model.question(staged: [sInes]) == nil)
    }

    // MARK: - Someone new

    @Test("Add and link: created once, noted before the link, and linked")
    func addAndLink() async {
        let server = server(), model = await linking(server)
        let zoe = SharedMomentFixtures.connection(name: "Zoé Blanc"), soul = UUID()
        server.connections.append(zoe)
        await model.load()
        #expect(model.match("zoe") == zoe)
        var creations = 0
        let create = { () async -> (id: UUID, name: String)? in
            creations += 1
            #expect(model.isSaving && server.writes.isEmpty)
            await Task.yield()
            return (soul, "Zoé")
        }
        async let first: Void = model.addAndLink(to: zoe, create: create)
        async let second: Void = model.addAndLink(to: zoe, create: create)
        _ = await (first, second)
        #expect(creations == 1 && server.writes == [zoe.id])
        #expect(model.isLinked(soul) && model.made?.soulId == soul && !model.isSaving)
        await model.undo()
        #expect(creations == 1 && server.writes == [zoe.id, nil])
    }

    @Test("Add and link, and the link fails: the person stays, and the question asks to link again")
    func addAndLinkFails() async throws {
        let server = server(), model = await linking(server), soul = UUID()
        server.links = []
        await model.load()
        server.duringWrite = { #expect(model.question(staged: [soul]) == nil, "not asked about meanwhile") }
        server.faults = [.neverArrived]
        await model.addAndLink(to: ines, create: { (soul, "Inès") })
        #expect(model.failure?.soulId == soul && model.made == nil)
        let question = try #require(model.question(staged: [soul]))
        server.duringWrite = {}
        await model.link(question)
        #expect(model.isLinked(soul))
    }

    @Test("Add and link, and the creation fails: nothing is linked")
    func creationFails() async {
        let server = server(), model = await linking(server)
        await model.addAndLink(to: ines, create: { nil })
        #expect(server.writes.isEmpty && !model.isSaving && model.failure == nil)
    }

    @Test("Add without linking: never asked about them")
    func apart() async {
        let server = server(), model = await linking(server), soul = UUID()
        server.links = []
        await model.load()
        await model.addApart(from: ines, create: { (soul, "Inès") })
        #expect(model.question(staged: [soul]) == nil && server.writes.isEmpty)
        #expect(declines.isDeclined(soul, ines.id, ownerId: owner))
    }

    @Test("someone added by name alone is asked about, though the lists are older")
    func createdThenAsked() async {
        let server = server(), model = await linking(server), soul = UUID()
        server.links = []
        await model.load()
        model.created(soul, name: "Inès")
        #expect(model.question(staged: [soul])?.connection == ines)
        await model.load()
        #expect(model.question(staged: [soul])?.connection == ines)
    }
}
