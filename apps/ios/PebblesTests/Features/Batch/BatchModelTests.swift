import Foundation
import Testing
@testable import Pebbles

@Suite("Several photos at once")
@MainActor
struct BatchModelTests {
    private let offline = URLError(.notConnectedToInternet)

    // MARK: - The board

    @Test("each photo has its own date, and one without a date is now; oldest first")
    func dates() async {
        let world = BatchWorld()
        let model = world.batch(["2026:12:20 09:12:00", nil, "2026:12:19 10:08:00"])
        #expect(!model.isRead)
        await model.read()
        #expect(model.isRead && model.thumbs.count == 3)
        #expect(model.items.map(\.isFromPhoto) == [true, true, false])
        #expect(model.items.last?.happenedAt == BatchWorld.now)
        let hours = model.items.prefix(2).map { Calendar.current.component(.hour, from: $0.happenedAt) }
        #expect(hours == [10, 9])
    }

    @Test("nothing is kept before every date is read, and twenty at most are")
    func twentyAtMost() async {
        let world = BatchWorld(), model = world.batch(Array(repeating: nil, count: 25))
        #expect(model.items.count == 20 && model.left == 5)
        await model.keepAll()
        #expect(model.phase == .board && world.photos.uploads.isEmpty)
        await model.read()
        await model.keepAll()
        #expect(world.server.moments.count == 20)
    }

    // MARK: - Keeping

    @Test("one moment per photo, at its date, with its photo and nothing else; two at a time")
    func keeps() async throws {
        let world = BatchWorld(), model = await world.ready(6)
        async let first: Void = model.keepAll()
        async let second: Void = model.keepAll()
        _ = await (first, second)
        #expect(world.server.saves.count == 6 && world.server.shares.isEmpty)
        #expect(world.photos.mostAtOnce == 2)
        for item in model.items {
            let row = try #require(world.server.moments.first { $0.id == item.momentId }?.payload)
            #expect(row.snaps?.map(\.id) == [item.id])
            #expect(row.happenedAt == item.happenedAt)
            #expect(row.name == nil && row.description == nil && row.voice == nil)
        }
        // Read once: its bytes are not asked for again.
        #expect(world.loads.values.allSatisfy { $0 == 1 })
        #expect(model.phase == .naming && model.naming?.ids == model.items.map(\.id))
    }

    @Test("the third of six fails: five are kept, the third is named, and Retry sends it alone under its id")
    func oneFails() async {
        let world = BatchWorld(), model = await world.ready(6)
        let third = model.items[2].id
        world.photos.failures[third] = [offline, offline]
        await model.keepAll()
        #expect(model.items.map(\.state) == [.kept, .kept, .failed, .kept, .kept, .kept])
        #expect(model.naming?.ids.contains(third) == false)
        model.finishLater()
        #expect(model.keptCount == 5 && model.failedCount == 1)
        let before = world.photos.uploads.count
        async let first: Void = model.retry()
        async let second: Void = model.retry()
        _ = await (first, second)
        #expect(Array(world.photos.uploads.dropFirst(before)) == [third])
        #expect(model.failedCount == 0 && world.server.moments.count == 6)
        #expect(!model.isRetrying && !model.isSending)
    }

    @Test("a lost answer, then Retry, is one moment", arguments: [true, false])
    func lostAnswer(isFoundAtOnce: Bool) async {
        let world = BatchWorld(), model = await world.ready(1)
        world.server.faults = [.lostAnswer]
        world.server.readsFail = !isFoundAtOnce
        await model.keepAll()
        #expect(model.items[0].state == (isFoundAtOnce ? .kept : .failed))
        world.server.readsFail = false
        await model.retry()
        #expect(model.items[0].state == .kept)
        #expect(world.server.moments.map(\.id) == [model.items[0].momentId])
        #expect(world.photos.uploads.count == 1)
    }

    @Test("a refusal is not asked for twice")
    func refused() async {
        let world = BatchWorld(), model = await world.ready(1)
        world.server.faults = [.refused("invalid_snap")]
        await model.keepAll()
        #expect(model.items[0].state == .failed && world.server.saves.count == 1)
        #expect(model.phase == .summary)
    }

    @Test("a photo that cannot be read fails alone; once it can, it is kept at its own date")
    func unreadable() async {
        let world = BatchWorld()
        world.unreadable = [1]
        let model = world.batch(["2026:12:19 10:00:00", "2026:12:18 10:00:00", "2026:12:20 10:00:00"])
        await model.read()
        await model.keepAll()
        model.finishLater()
        #expect(model.keptCount == 2 && model.failedCount == 1)
        world.unreadable = []
        await model.retry()
        #expect(model.keptCount == 3)
        #expect(!model.items.contains { !$0.isFromPhoto })
        #expect(model.items == BatchRules.oldestFirst(model.items))
        #expect(world.server.moments.last?.payload.happenedAt == model.items[0].happenedAt)
    }

    @Test("uploads the system cancelled leave no photo on its way, and name what is left")
    func anInterruptedBatchNamesWhatIsLeft() async {
        let world = BatchWorld(), model = await world.ready(5)
        for item in model.items.dropFirst(2) {
            world.photos.failures[item.id] = [URLError(.cancelled), URLError(.networkConnectionLost)]
        }
        await model.keepAll()
        #expect(model.items.map(\.state) == [.kept, .kept, .failed, .failed, .failed])
        #expect(!model.isSending)
        model.finishLater()
        await model.retry()
        #expect(world.server.moments.count == 5)
    }

    @Test("another account during the upload: the photo is not saved as theirs")
    func accountChanged() async {
        let world = BatchWorld(), model = await world.ready(1)
        world.photos.isHeld = true
        let keeping = Task { await model.keepAll() }
        await world.settle()
        world.account = UUID()
        world.photos.open()
        await keeping.value
        #expect(model.items[0].state == .failed && world.server.saves.isEmpty)
    }

    @Test("signed out, nothing is sent")
    func signedOut() async {
        let world = BatchWorld(), model = await world.ready(2)
        world.account = nil
        await model.keepAll()
        #expect(model.failedCount == 2 && world.photos.uploads.isEmpty && world.server.saves.isEmpty)
    }

    @Test("achievements are checked once, when something is kept at last, before the pages behind hear of it")
    func achievements() async {
        let world = BatchWorld(), model = await world.ready(2)
        for item in model.items { world.photos.failures[item.id] = [offline, offline] }
        await model.keepAll()
        #expect(model.phase == .summary && world.achievements == 0)
        await model.retry()
        #expect(world.achievements == 1 && world.changed.isEmpty)
        model.nameOthers()
        model.finishLater()
        _ = await model.leave()
        #expect(world.achievements == 1)
    }
}
