import Foundation
import Testing
@testable import Pebbles

@Suite("CompleteDraftStore")
@MainActor
struct CompleteDraftStoreTests {

    private func store() -> (CompleteDraftStore, URL) {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("complete-drafts-\(UUID().uuidString)")
        return (CompleteDraftStore(directory: dir), dir)
    }

    private func file(_ dir: URL, _ moment: UUID) -> URL {
        dir.appendingPathComponent("\(moment.uuidString.lowercased()).json")
    }

    private final class OwnerBox { var id: UUID?; init(_ id: UUID?) { self.id = id } }

    private func answered() -> CompleteDraft {
        var draft = CompleteDraft()
        draft.valence = .highlightSmall
        draft.emotionIds = [UUID(), UUID()]
        draft.domainIds = [UUID(), UUID()]
        draft.pendingSoulIds = [UUID()]
        return draft
    }

    @Test("round-trips per moment, owner-checked")
    func roundTrip() {
        let (store, dir) = store()
        defer { try? FileManager.default.removeItem(at: dir) }
        let owner = UUID(), moment = UUID(), other = UUID()
        let draft = answered()
        store.save(draft, momentId: moment, ownerId: owner)
        #expect(store.load(momentId: moment, ownerId: owner) == draft)
        #expect(store.load(momentId: moment, ownerId: owner)?.domainIds == draft.domainIds)
        #expect(store.load(momentId: other, ownerId: owner) == nil)
    }

    @Test("people saved on the moment leave its draft; the others and the answers stay")
    func forgetPeople() {
        let (store, dir) = store()
        defer { try? FileManager.default.removeItem(at: dir) }
        let owner = UUID(), moment = UUID(), saved = UUID(), waiting = UUID()
        var draft = answered()
        draft.pendingSoulIds = [saved, waiting]
        store.save(draft, momentId: moment, ownerId: owner)
        store.forgetPeople([saved], momentId: moment, ownerId: owner)
        draft.pendingSoulIds = [waiting]
        #expect(store.load(momentId: moment, ownerId: owner) == draft)
        // A draft that held nothing else is no draft any more.
        var onlyPeople = CompleteDraft()
        onlyPeople.pendingSoulIds = [saved]
        store.save(onlyPeople, momentId: moment, ownerId: owner)
        store.forgetPeople([saved], momentId: moment, ownerId: owner)
        #expect(!FileManager.default.fileExists(atPath: file(dir, moment).path))
    }

    @Test("another account's file is deleted on read")
    func otherOwner() {
        let (store, dir) = store()
        defer { try? FileManager.default.removeItem(at: dir) }
        let moment = UUID()
        store.save(answered(), momentId: moment, ownerId: UUID())
        #expect(FileManager.default.fileExists(atPath: file(dir, moment).path))
        #expect(store.load(momentId: moment, ownerId: UUID()) == nil)
        #expect(!FileManager.default.fileExists(atPath: file(dir, moment).path))
    }

    @Test("a file that decodes to an empty draft is discarded")
    func emptyDecode() throws {
        let (store, dir) = store()
        defer { try? FileManager.default.removeItem(at: dir) }
        let owner = UUID(), moment = UUID()
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let body = #"{"owner_id":"\#(owner.uuidString)","moment_id":"\#(moment.uuidString)","visibility":"private"}"#
        try Data(body.utf8).write(to: file(dir, moment))
        #expect(store.load(momentId: moment, ownerId: owner) == nil)
        #expect(!FileManager.default.fileExists(atPath: file(dir, moment).path))
    }

    @Test("the file body uses complete_pebble's keys (A3)")
    func wireKeys() throws {
        let (store, dir) = store()
        defer { try? FileManager.default.removeItem(at: dir) }
        let moment = UUID()
        store.save(answered(), momentId: moment, ownerId: UUID())
        let data = try Data(contentsOf: file(dir, moment))
        let json = try #require(JSONSerialization.jsonObject(with: data) as? [String: Any])
        #expect(Set(json.keys) == [
            "owner_id", "moment_id", "intensity", "positiveness", "emotion_ids", "domain_ids", "soul_ids"
        ])
    }

    /// Writes `body` as the moment's file, and reads it back.
    private func read(_ body: String, _ store: CompleteDraftStore, _ dir: URL, moment: UUID,
                      owner: UUID) throws -> CompleteDraft? {
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let head = #""owner_id":"\#(owner.uuidString)","moment_id":"\#(moment.uuidString)""#
        try Data("{\(head),\(body)}".utf8).write(to: file(dir, moment))
        return store.load(momentId: moment, ownerId: owner)
    }

    private func list(_ ids: [UUID]) -> String {
        "[" + ids.map { "\"\($0.uuidString)\"" }.joined(separator: ",") + "]"
    }

    @Test("a file of the previous version gives back its one emotion and its people")
    func previousVersion() throws {
        let (store, dir) = store()
        defer { try? FileManager.default.removeItem(at: dir) }
        let owner = UUID(), moment = UUID(), joy = UUID(), ana = UUID()
        let body = #""intensity":2,"positiveness":1,"emotion_id":"\#(joy.uuidString)","soul_ids":\#(list([ana]))"#
        let draft = try #require(try read(body, store, dir, moment: moment, owner: owner))
        #expect(draft.emotionIds == [joy])
        #expect(draft.pendingSoulIds == [ana])
        #expect(draft.valence == .highlightMedium)
    }

    @Test("a file with more than the sentence holds is cut, each emotion once")
    func tooMany() throws {
        let (store, dir) = store()
        defer { try? FileManager.default.removeItem(at: dir) }
        let owner = UUID(), moment = UUID(), ids = (0..<4).map { _ in UUID() }
        let body = #""emotion_ids":\#(list([ids[0], ids[0], ids[1], ids[2]])),"domain_ids":\#(list(ids))"#
        let draft = try #require(try read(body, store, dir, moment: moment, owner: owner))
        #expect(draft.emotionIds == [ids[0], ids[1]])
        #expect(draft.domainIds == Array(ids.prefix(3)))
    }

    @Test("a polarity outside the scale is no answer")
    func offScale() throws {
        let (store, dir) = store()
        defer { try? FileManager.default.removeItem(at: dir) }
        let draft = try read(#""intensity":2,"positiveness":7"#, store, dir, moment: UUID(), owner: UUID())
        #expect(draft?.intensity == 2)
        #expect(draft?.positiveness == nil)
    }

    @Test("a polarity alone survives in the file")
    func polarityAloneSurvivesADraft() {
        let (store, dir) = store()
        defer { try? FileManager.default.removeItem(at: dir) }
        let owner = UUID(), moment = UUID()
        var draft = CompleteDraft()
        draft.positiveness = -1
        store.save(draft, momentId: moment, ownerId: owner)
        #expect(store.load(momentId: moment, ownerId: owner)?.positiveness == -1)
        #expect(store.load(momentId: moment, ownerId: owner)?.intensity == nil)
    }

    @Test("an empty draft clears; clear(momentId:) and clearAll scope correctly")
    func clearing() {
        let (store, dir) = store()
        defer { try? FileManager.default.removeItem(at: dir) }
        let owner = UUID(), a = UUID(), b = UUID()
        store.save(answered(), momentId: a, ownerId: owner)
        store.save(answered(), momentId: b, ownerId: owner)
        store.save(CompleteDraft(), momentId: a, ownerId: owner)
        #expect(store.load(momentId: a, ownerId: owner) == nil)
        store.clear(momentId: b)
        #expect(store.load(momentId: b, ownerId: owner) == nil)
        store.save(answered(), momentId: a, ownerId: owner)
        store.clearAll()
        #expect(store.load(momentId: a, ownerId: owner) == nil)
    }

    @Test("an unreadable file is discarded, not thrown")
    func unreadable() throws {
        let (store, dir) = store()
        defer { try? FileManager.default.removeItem(at: dir) }
        let moment = UUID()
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        try Data("{nope".utf8).write(to: file(dir, moment))
        #expect(store.load(momentId: moment, ownerId: UUID()) == nil)
    }

    @Test("an answer given under one account never lands in another's file")
    func ownerSwitch() {
        let (store, dir) = store()
        defer { try? FileManager.default.removeItem(at: dir) }
        let ownerA = UUID(), ownerB = UUID(), moment = UUID()
        let owner = OwnerBox(nil)
        let keeper = CompleteDraftKeeper(store: store, momentId: moment, account: { owner.id })
        #expect(keeper.read() == .notYet)
        keeper.save(answered())
        #expect(!FileManager.default.fileExists(atPath: file(dir, moment).path))
        owner.id = ownerA
        #expect(keeper.read() == .nothing)
        owner.id = ownerB
        keeper.save(answered())
        #expect(!FileManager.default.fileExists(atPath: file(dir, moment).path))
        owner.id = ownerA
        let draft = answered()
        keeper.save(draft)
        #expect(keeper.read() == .draft(draft))
        keeper.clear()
        #expect(keeper.read() == .nothing)
    }
}
