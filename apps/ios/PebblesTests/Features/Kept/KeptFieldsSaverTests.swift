import Foundation
import Testing
@testable import Pebbles

/// `apps/web/lib/record/{kept,save-queue}.test.ts`, on the phone.
@Suite("The fields of a kept moment")
@MainActor
struct KeptFieldsSaverTests: KeepFixtures {

    private func saved(_ name: String? = "Swim", words: String? = "Cold.", photo: Bool = false,
                       voice: Bool = false) throws -> MomentDetail {
        let server = FakeMomentServer()
        server.seed(payload(name, words: words, snap: photo ? snap() : nil, voice: voice ? self.voice() : nil))
        return try server.detail(#require(server.moments.first?.id))
    }

    private func change(_ moment: MomentDetail, name: String? = nil, words: String? = nil,
                        at date: Date? = nil) -> SaveMomentPayload? {
        KeptFieldsSaver.payload(saved: moment, name: name ?? moment.name ?? "",
                                words: words ?? moment.description ?? "", happenedAt: date ?? moment.happenedAt)
    }

    // MARK: - What is sent

    @Test("only the keys that changed, and the moment's id")
    func changedKeysOnly() throws {
        let moment = try saved()
        var name = SaveMomentPayload()
        name.id = moment.id
        name.name = "The lake"
        #expect(change(moment, name: " The lake ") == name)
        var words = SaveMomentPayload()
        words.id = moment.id
        words.description = ""
        #expect(change(moment, words: "") == words)
        #expect(change(moment) == nil)
        #expect(change(moment, name: "Swim ") == nil)
    }

    @Test("a new date alone is saved, at whole seconds")
    func aNewDateAloneIsSaved() throws {
        let moment = try saved()
        let sent = try #require(change(moment, at: when.addingTimeInterval(3_600.7)))
        #expect(sent.happenedAt == when.addingTimeInterval(3_600))
        #expect(sent.name == nil && sent.description == nil && sent.id == moment.id)
    }

    @Test("opening the calendar saves nothing")
    func openingTheCalendarSavesNothing() throws {
        #expect(change(try saved(), at: when.addingTimeInterval(0.4)) == nil)
    }

    @Test("a moment is never left with nothing in it")
    func neverEmptied() throws {
        #expect(change(try saved(), name: "") == nil)
        #expect(change(try saved(photo: true), name: "")?.name == "")
        #expect(change(try saved(voice: true), name: "")?.name == "")
    }

    // MARK: - One save at a time

    /// A saver over a fake server, with its moment.
    private func rig(photo: Bool = true) throws -> (FakeMomentServer, KeptFieldsSaver, UUID) {
        let server = FakeMomentServer()
        server.seed(payload(nil, snap: photo ? snap() : nil))
        let id = try #require(server.moments.first?.id)
        let store = server.store
        return (server, KeptFieldsSaver(saved: try server.detail(id)) { _ = try await store.save($0) }, id)
    }

    private func type(_ name: String, in saver: KeptFieldsSaver) {
        saver.edited(name: name, words: saver.draft.words, happenedAt: saver.draft.happenedAt)
    }

    @Test("typed during a write: it is sent after it, only the last, and flush waits for it")
    func flushWaitsForTheLastText() async throws {
        let (server, saver, _) = try rig()
        var typed = ["The la", "The lake"]
        server.duringSave = {
            typed.forEach { type($0, in: saver) }
            typed = []
        }
        type("The", in: saver)
        #expect(await saver.flush())
        #expect(server.saves.map(\.name) == ["The", "The lake"])
        #expect(server.moments.first?.payload.name == "The lake")
        #expect(await saver.flush())
        #expect(server.saves.count == 2)
    }

    @Test("two flushes at once send one save")
    func oneSave() async throws {
        let (server, saver, _) = try rig()
        type("The lake", in: saver)
        async let first = saver.flush()
        async let second = saver.flush()
        #expect(await [first, second] == [true, true])
        #expect(server.saves.count == 1)
    }

    @Test("a failed save keeps the text, says so, and the next one sends it",
          arguments: [.refused("not_authorized"), .lostAnswer, .neverArrived] as [FakeMomentServer.Fault])
    func failedSaveKeepsTheText(fault: FakeMomentServer.Fault) async throws {
        let (server, saver, _) = try rig()
        server.faults = [fault]
        type("The lake", in: saver)
        #expect(await saver.flush() == false)
        #expect(saver.draft.name == "The lake" && saver.failure != nil)
        #expect(await saver.flush())
        #expect(saver.failure == nil)
        #expect(server.moments.first?.payload.name == "The lake")
    }

    @Test("after a lost answer, a text set back is sent all the same: the other may have landed")
    func setBackAfterALostAnswer() async throws {
        let (server, saver, _) = try rig()
        server.faults = [.lostAnswer]
        type("The lake", in: saver)
        #expect(await saver.flush() == false)
        type("", in: saver)
        #expect(await saver.flush())
        #expect(server.moments.first?.payload.name == nil)
    }

    @Test("a name emptied on a moment with nothing else is not sent, and is not taken for saved")
    func emptiedIsSaid() async throws {
        let server = FakeMomentServer()
        server.seed(payload("Swim"))
        let store = server.store
        let saver = KeptFieldsSaver(saved: try server.detail(#require(server.moments.first?.id))) {
            _ = try await store.save($0)
        }
        saver.edited(name: "", words: "Words nobody may lose", happenedAt: when)
        #expect(await saver.flush() == false)
        #expect(server.saves.isEmpty)
        #expect(saver.failure == MomentWriteError.momentEmpty.userMessage)
        #expect(saver.draft.words == "Words nobody may lose")
    }

    @Test("a moment deleted elsewhere is said to be gone")
    func gone() async throws {
        let (server, saver, id) = try rig()
        server.delete(id)
        type("The lake", in: saver)
        #expect(await saver.flush() == false)
        #expect(saver.isGone)
    }

    // MARK: - The moment read again

    @Test("words added elsewhere show, and what is being typed stays")
    func adoptsWhatWasNotTouched() async throws {
        let (server, saver, id) = try rig()
        type("The lake ", in: saver)
        #expect(await saver.flush())
        var other = SaveMomentPayload()
        other.id = id
        other.description = "Added at the end of the pebble"
        _ = try await server.store.save(other)
        type("The lake at n", in: saver)
        saver.adopt(try server.detail(id), since: saver.writes)
        #expect(saver.draft.words == "Added at the end of the pebble")
        #expect(saver.draft.name == "The lake at n")
        #expect(await saver.flush())
        #expect(server.moments.first?.payload.description == "Added at the end of the pebble")
        #expect(server.moments.first?.payload.name == "The lake at n")
    }

    @Test("a read begun before a save changes nothing")
    func oldReadIsLeft() async throws {
        let (server, saver, id) = try rig()
        let old = try server.detail(id), writes = saver.writes
        type("The lake", in: saver)
        #expect(await saver.flush())
        saver.adopt(old, since: writes)
        #expect(saver.draft.name == "The lake")
    }

    @Test("a read begun during a save, and answered from before it, puts no older text back")
    func readBegunDuringASave() async throws {
        let server = FakeMomentServer()
        server.seed(payload("Swim", words: "Cold."))
        let id = try #require(server.moments.first?.id)
        let before = try server.detail(id)
        var since = 0
        var saver: KeptFieldsSaver!
        saver = KeptFieldsSaver(saved: before) { payload in
            since = saver.writes
            _ = try await server.store.save(payload)
        }
        saver.edited(name: "The lake", words: "Cold.", happenedAt: before.happenedAt)
        #expect(await saver.flush())
        saver.adopt(before, since: since)
        #expect(saver.draft.name == "The lake")
        // A read begun after it is adopted as usual.
        server.elsewhere { $0.name = "The canal" }
        saver.adopt(try server.detail(id), since: saver.writes)
        #expect(saver.draft.name == "The canal")
    }
}
