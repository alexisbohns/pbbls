import Foundation
import Testing
@testable import Pebbles

@Suite("Who a moment is for, on its page")
@MainActor
struct AudienceChoiceTests {
    private struct Offline: Error {}

    private final class Server {
        var connections: [Connection]?
        var suggestions: [UUID]?
        var usual: Bool?
        var usualWrites: [Bool] = []
    }

    private let lea = SharingFixtures.connection(UUID(), "Léa")
    private let tom = SharingFixtures.connection(UUID(), "Tom")
    private let ines = SharingFixtures.connection(UUID(), "Inès")

    private func server(usual: Bool? = nil) -> Server {
        let server = Server()
        server.connections = [lea, tom, ines]
        server.suggestions = [tom.id, lea.id]
        server.usual = usual
        return server
    }

    private func choice(_ server: Server, photo: Bool = false, name: String = "", words: String = "",
                        voice: Bool = false) async -> AudienceChoice {
        let choice = AudienceChoice(store: AudienceChoice.Store(
            connections: {
                guard let connections = server.connections else { throw Offline() }
                return connections
            },
            suggestions: {
                guard let suggestions = server.suggestions else { throw Offline() }
                return suggestions
            },
            usualPhotoAnswer: { server.usual },
            setUsualPhotoAnswer: { server.usualWrites.append($0) }))
        await choice.load()
        choice.moment = .init(hasPhoto: photo, hasVoice: voice, name: name, words: words)
        return choice
    }

    @Test("it starts at Me: nothing asked, nothing said, nobody sees it")
    func start() async {
        let choice = await choice(server(), photo: true)
        #expect(choice.pick == .me)
        #expect(!choice.asksPhoto && choice.isAnswered && !choice.nothingToShow)
        #expect(choice.sharing == .onlyMe)
        #expect(choice.words == .me)
    }

    @Test("the server's order is suggested; the newest connections when it cannot say")
    func suggestions() async {
        let answered = server()
        #expect(await choice(answered).suggestions == [tom.id, lea.id])
        answered.suggestions = nil
        #expect(await choice(answered).suggestions == [lea.id, tom.id, ines.id])
    }

    @Test("a photo not shared, no name and no words show nothing, and one letter clears it")
    func nothingToShow() async {
        let choice = await choice(server(), photo: true)
        choice.tap(lea.id)
        #expect(!choice.nothingToShow, "not said while the photo question is open")
        choice.photo.pick(false)
        #expect(choice.nothingToShow)
        choice.moment.name = "L"
        #expect(!choice.nothingToShow)
        choice.moment.name = "  \n"
        #expect(choice.nothingToShow, "a blank name counts as none")
        choice.moment.words = "a"
        #expect(!choice.nothingToShow)
        choice.moment.words = ""
        choice.photo.pick(true)
        #expect(!choice.nothingToShow)
    }

    @Test("a voice alone shows nothing: nobody hears it")
    func voiceAlone() async {
        let choice = await choice(server(), voice: true)
        choice.tap(lea.id)
        #expect(choice.nothingToShow)
        #expect(!choice.isReady)
    }

    @Test("the first photo question waits for an answer, which becomes the usual one")
    func firstPhoto() async {
        let server = server()
        let choice = await choice(server, photo: true, name: "Swim")
        choice.tap(lea.id)
        #expect(choice.asksPhoto && !choice.isAnswered && !choice.isReady)
        choice.photo.pick(true)
        #expect(choice.isAnswered && choice.isReady)
        #expect(choice.sharing == MomentSharing(level: .people, connectionIds: [lea.id], photosShared: true))
        await choice.rememberPhotoAnswer()?.value
        #expect(server.usualWrites == [true])
    }

    @Test("the usual answer stands by itself, and is not written again")
    func usualPhoto() async {
        let server = server(usual: true)
        let choice = await choice(server, photo: true)
        choice.choose(.public)
        #expect(choice.isAnswered && choice.sharing.photosShared)
        choice.photo.pick(false)
        await choice.rememberPhotoAnswer()?.value
        #expect(server.usualWrites.isEmpty)
    }

    @Test("a No stays when the photo is replaced, though the usual answer is Yes")
    func photoChanged() async {
        let choice = await choice(server(usual: true), photo: true, name: "Swim")
        choice.tap(lea.id)
        choice.photo.pick(false)
        choice.moment.hasPhoto = false
        choice.moment.hasPhoto = true
        #expect(choice.isAnswered && !choice.sharing.photosShared)
    }

    @Test("the first answer is written though the page has gone on")
    func remembersAfterLeaving() async {
        let server = server()
        var choice: AudienceChoice? = await choice(server, photo: true, name: "Swim")
        choice?.tap(lea.id)
        choice?.photo.pick(true)
        let write = choice?.rememberPhotoAnswer()
        choice = nil
        await write?.value
        #expect(server.usualWrites == [true])
    }

    @Test("an answer left at Me shares no photo and is not remembered")
    func backToMe() async {
        let server = server()
        let choice = await choice(server, photo: true, name: "Swim")
        choice.tap(lea.id)
        choice.photo.pick(true)
        choice.tap(lea.id)
        #expect(choice.pick == .me && choice.sharing == .onlyMe)
        await choice.rememberPhotoAnswer()?.value
        #expect(server.usualWrites.isEmpty)
    }

    @Test("someone no longer a connection leaves the pick at the next read, and it is said")
    func gone() async {
        let server = server()
        let choice = await choice(server, name: "Swim")
        choice.tap(lea.id)
        choice.tap(tom.id)
        server.connections = [tom]
        await choice.loadPeople()
        #expect(choice.pick == FacePick(level: .people, people: [tom.id]))
        #expect(choice.lostSomeone)
        server.connections = [ines]
        await choice.loadPeople()
        #expect(choice.pick == .me)
        choice.tap(ines.id)
        #expect(!choice.lostSomeone)
    }

    @Test("connections that cannot be read take nobody off, and stay unknown")
    func offline() async {
        let server = server()
        let known = await choice(server)
        known.tap(lea.id)
        server.connections = nil
        await known.loadPeople()
        #expect(known.pick.people == [lea.id])
        let unknown = await choice(server)
        #expect(unknown.connections == nil && unknown.peopleFailed)
        #expect(unknown.faces == [.me(on: true), .other, .connections(on: false), .everyone(on: false)])
    }

    @Test("the names, in the order picked")
    func names() async {
        let choice = await choice(server())
        choice.tap(tom.id)
        choice.tap(lea.id)
        #expect(choice.words == .two("Tom", "Léa"))
    }

    // MARK: The button says who

    @Test("the button that names nobody is there for Me alone, and sends nothing else")
    func pebbleButton() async {
        let choice = await choice(server(), photo: true, name: "Swim")
        #expect(choice.offersPebble)
        #expect(choice.sharing(makingPebble: true) == .onlyMe)
        choice.photo.pick(true)
        choice.tap(lea.id)
        #expect(!choice.offersPebble)
        #expect(choice.sharing(makingPebble: true) == nil)
        #expect(choice.sharing(makingPebble: false) == choice.sharing)
        for level in [MomentAudience.connections, .public] {
            choice.choose(level)
            #expect(!choice.offersPebble)
            #expect(choice.sharing(makingPebble: true) == nil)
        }
        choice.choose(.secret)
        #expect(choice.offersPebble && choice.sharing(makingPebble: true) == .onlyMe)
    }

    @Test("what the keep button and the question on leaving say is what is sent")
    func labelAndSending() async {
        let choice = await choice(server(), name: "Swim")
        func sends(_ words: ShareWords, _ level: MomentAudience, _ people: [UUID]) -> Bool {
            choice.words == words && choice.sharing(makingPebble: false)
                == MomentSharing(level: level, connectionIds: Set(people), photosShared: false)
        }
        #expect(sends(.me, .secret, []))
        choice.tap(lea.id)
        #expect(sends(.one("Léa"), .people, [lea.id]))
        choice.tap(tom.id)
        #expect(sends(.two("Léa", "Tom"), .people, [lea.id, tom.id]))
        choice.tap(ines.id)
        #expect(sends(.many(3), .people, [lea.id, tom.id, ines.id]))
        choice.choose(.connections)
        #expect(sends(.connections, .connections, []))
        choice.choose(.public)
        #expect(sends(.everyone, .public, []))
    }
}
