import Foundation
import Testing
@testable import Pebbles

@Suite("Naming a batch, and leaving it")
@MainActor
struct BatchNamingTests {
    private let offline = URLError(.notConnectedToInternet)

    // MARK: - Naming

    @Test("Next sends the name alone, onto the moment already kept, and moves on at once")
    func next() async throws {
        let world = BatchWorld(), model = await world.kept(2)
        let first = model.items[0]
        let before = try #require(world.server.moments.first { $0.id == first.momentId }?.payload)
        model.edit(name: " Café, tôt ")
        model.next()
        #expect(model.naming?.at == 1 && model.draft == BatchModel.Texts())
        await world.settle()
        var expected = SaveMomentPayload()
        expected.id = first.momentId
        expected.name = "Café, tôt"
        #expect(world.texts == [expected])
        var after = before
        after.name = "Café, tôt"
        #expect(world.server.moments.first { $0.id == first.momentId }?.payload == after)
        #expect(world.server.moments.count == 2)
    }

    @Test("an empty or a skipped photo sends nothing")
    func skipped() async {
        let world = BatchWorld(), model = await world.kept(3)
        model.edit(name: "   ")
        model.next()
        model.edit(name: "Le canal")
        model.skip()
        #expect(model.naming?.at == 2 && model.draft == BatchModel.Texts())
        model.next()
        await world.settle()
        #expect(world.texts.isEmpty && model.phase == .summary && model.unnamed.count == 3)
    }

    @Test("a text that comes late, from the photo before, never lands on the next one")
    func late() async {
        let world = BatchWorld(), model = await world.kept(2)
        let first = model.items[0].id
        model.edit(name: "Un")
        model.next()
        model.edit(name: "Un", of: first)
        model.edit(words: "Au bord du canal", of: first)
        #expect(model.draft == BatchModel.Texts())
        model.next()
        await world.settle()
        #expect(world.texts.map(\.name) == ["Un"] && model.name(of: model.items[1].id) == nil)
    }

    @Test("a name keeps to its limit")
    func limit() async {
        let world = BatchWorld(), model = await world.kept(1)
        model.edit(name: String(repeating: "a", count: 200))
        #expect(model.draft.name.count == CaptureFlowModel.nameLimit)
    }

    @Test("Finish later saves the text on screen; the others are named later, with the words they have")
    func later() async {
        let world = BatchWorld(), model = await world.kept(3)
        model.edit(words: "Au bord du canal")
        model.next()
        model.edit(name: "Deux")
        model.finishLater()
        await world.settle()
        #expect(model.phase == .summary && model.unnamed.map(\.id) == [model.items[0].id, model.items[2].id])
        model.nameOthers()
        #expect(model.naming?.ids == [model.items[0].id, model.items[2].id])
        #expect(model.draft.words == "Au bord du canal")
        #expect(world.texts.count == 2)
    }

    @Test("the app leaving the screen saves the text once, and Skip takes it back")
    func hidden() async {
        let world = BatchWorld(), model = await world.kept(2)
        model.edit(name: "Le canal")
        model.validate()
        model.validate()
        await world.settle()
        #expect(model.naming?.at == 0 && model.draft.name == "Le canal")
        #expect(world.texts.map(\.name) == ["Le canal"])
        model.skip()
        await world.settle()
        #expect(world.texts.map(\.name) == ["Le canal", ""])
        #expect(model.unnamed.count == 2)
    }

    @Test("a name that could not be saved stays, is counted, and Retry sends it again")
    func unsaved() async {
        let world = BatchWorld(), model = await world.kept(2)
        world.server.faults = [.lostAnswer, .neverArrived]
        model.edit(name: "Un")
        model.next()
        model.edit(name: "Deux")
        model.finishLater()
        await world.settle()
        #expect(model.unsavedCount == 2 && model.items.map { model.name(of: $0.id) } == ["Un", "Deux"])
        await model.retry()
        #expect(model.unsavedCount == 0 && !model.isSending)
        #expect(world.server.moments.compactMap(\.payload.name).sorted() == ["Deux", "Un"])
        #expect(world.server.moments.count == 2)
    }

    @Test("the second of two quick taps does nothing on the page that has just come")
    func doubleTap() async {
        let world = BatchWorld(), model = await world.kept(3, rest: .seconds(60))
        model.next()
        #expect(model.naming?.at == 0)
        model.finishLater()
        model.nameOthers()
        #expect(model.phase == .summary)
    }

    // MARK: - Leaving

    @Test("leaving goes to the latest moment kept, or to the one asked for, and says so once")
    func leaves() async throws {
        let world = BatchWorld(), model = await world.kept(3)
        model.finishLater()
        let latest = try #require(model.items.last?.momentId)
        #expect(await model.leave() == .path(latest))
        #expect(await model.leave() == nil)
        model.close()
        #expect(world.changed == [latest])

        let other = await world.kept(2)
        other.finishLater()
        let first = try #require(other.items.first?.momentId)
        #expect(await other.leave(to: first) == .moment(first))
        #expect(world.changed.last == first)
    }

    @Test("leaving while photos go asks; staying keeps them all")
    func asksThenStays() async {
        let world = BatchWorld(), model = await world.ready(4)
        world.photos.isHeld = true
        let keeping = Task { await model.keepAll() }
        await world.settle()
        #expect(await model.leave() == nil && model.question == .photos)
        // Asked already.
        #expect(await model.leave() == nil)
        model.stay(.photos)
        #expect(model.question == nil)
        // The question goes when the last photo is in.
        _ = await model.leave()
        world.photos.open()
        await keeping.value
        #expect(model.question == nil && model.phase == .naming && world.server.moments.count == 4)
    }

    @Test("leaving anyway starts no other photo, lets those under way finish, and never names")
    func leavesAnyway() async {
        let world = BatchWorld(), model = await world.ready(6)
        world.photos.isHeld = true
        let keeping = Task { await model.keepAll() }
        await world.settle()
        _ = await model.leave()
        #expect(await model.leaveAnyway(.photos) == .path(nil))
        #expect(world.changed.isEmpty)
        world.photos.open()
        await keeping.value
        #expect(world.server.moments.count == 2 && model.phase == .keeping)
        #expect(world.photos.discarded.isEmpty)
        // Known only now.
        #expect(world.changed == [model.items[1].momentId] && world.achievements == 1)
    }

    @Test("left halfway, the pages behind hear of what is kept, then of what lands after")
    func tellsTwice() async {
        let world = BatchWorld(), model = await world.ready(4)
        world.photos.onUpload = { [photos = world.photos] in if photos.uploads.count == 3 { photos.isHeld = true } }
        let keeping = Task { await model.keepAll() }
        await world.settle()
        let latest = model.items[1].momentId
        _ = await model.leave()
        #expect(await model.leaveAnyway(.photos) == .path(latest))
        #expect(world.changed == [latest] && world.achievements == 1)
        world.photos.open()
        await keeping.value
        #expect(world.changed == [latest, model.items[3].momentId] && world.achievements == 2)
    }

    @Test("leaving with a name that cannot be saved tries once more, then asks")
    func asksAboutTexts() async {
        let world = BatchWorld(), model = await world.kept(2)
        world.server.faults = [.neverArrived, .neverArrived]
        model.edit(name: "Un")
        model.finishLater()
        await world.settle()
        #expect(await model.leave() == nil && model.question == .texts)
        #expect(world.texts.map(\.name) == ["Un", "Un"])
        model.stay(.texts)
        #expect(model.name(of: model.items[0].id) == "Un" && !model.isLeaving)
        // This time it goes through: nothing to ask.
        #expect(await model.leave() != nil)
        #expect(world.server.moments.contains { $0.payload.name == "Un" })
    }

    @Test("leaving anyway gives up that name and nothing else")
    func givesUpTheText() async {
        let world = BatchWorld(), model = await world.kept(2)
        world.server.faults = [.neverArrived, .neverArrived]
        model.edit(name: "Un")
        model.finishLater()
        _ = await model.leave()
        #expect(await model.leaveAnyway(.texts) == .path(model.items[1].momentId))
        #expect(world.server.moments.count == 2)
    }

    @Test("a page taken away while naming saves the text on screen")
    func closed() async {
        let world = BatchWorld(), model = await world.kept(2)
        model.edit(name: "Un")
        model.close()
        model.close()
        await world.settle()
        #expect(world.texts.map(\.name) == ["Un"])
    }

    // MARK: - Files

    @Test("what was uploaded for nothing goes on leaving; what a moment may use stays")
    func files() async {
        let world = BatchWorld(), model = await world.ready(4)
        let ids = model.items.map(\.id)
        world.server.readsFail = true
        world.photos.failures[ids[0]] = [offline, offline]
        // The second is refused, the third has no answer and cannot be checked.
        world.server.faults = [.refused("invalid_snap"), .lostAnswer]
        await model.keepAll()
        #expect(model.items.map(\.state) == [.failed, .failed, .failed, .kept])
        #expect(world.photos.discarded.isEmpty)
        model.finishLater()
        _ = await model.leave()
        await world.settle()
        #expect(Set(world.photos.discarded) == Set([ids[0], ids[1]]))
    }

    @Test("a photo that fails after the page was left takes its files with it")
    func lateFailure() async {
        let world = BatchWorld(), model = await world.ready(1)
        world.photos.isHeld = true
        world.photos.failures[model.items[0].id] = [offline]
        let keeping = Task { await model.keepAll() }
        await world.settle()
        model.close()
        #expect(world.photos.discarded.isEmpty)
        world.photos.open()
        await keeping.value
        await world.settle()
        #expect(world.photos.discarded == [model.items[0].id])
        #expect(world.photos.uploads.count == 1)
    }
}
