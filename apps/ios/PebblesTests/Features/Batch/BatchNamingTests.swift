import Foundation
import Testing
@testable import Pebbles

@Suite("Naming a batch")
@MainActor
struct BatchNamingTests {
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
}
