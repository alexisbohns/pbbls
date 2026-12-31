import Foundation
import Testing
@testable import Pebbles

@Suite("CaptureDraftStore")
@MainActor
struct CaptureDraftStoreTests {
    private func store() -> (CaptureDraftStore, URL) {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("capture-draft-\(UUID().uuidString)")
        return (CaptureDraftStore(directory: dir), dir)
    }

    private func draft() -> CaptureDraft {
        var draft = CaptureDraft()
        draft.name = "Lake"
        draft.description = "Cold"
        draft.happenedAt = Date(timeIntervalSince1970: 1_700_000_000)
        return draft
    }

    @Test("round-trips per owner with the snap reference and the edited flag")
    func roundTrip() {
        let (store, dir) = store()
        defer { try? FileManager.default.removeItem(at: dir) }
        let owner = UUID(), other = UUID(), snap = UUID()
        let saved = CaptureDraftSnapshot.Saved(draft: draft(), hasEditedDate: true,
                                               snap: .init(id: snap, storagePath: "u/s"))
        store.save(saved, ownerId: owner)
        #expect(store.load(ownerId: owner) == saved)
        #expect(store.load(ownerId: other) == nil)
    }

    @Test("an empty draft is not kept")
    func empty() {
        let (store, dir) = store()
        defer { try? FileManager.default.removeItem(at: dir) }
        let owner = UUID()
        store.save(.init(draft: CaptureDraft(), hasEditedDate: false, snap: nil), ownerId: owner)
        #expect(store.load(ownerId: owner) == nil)
    }

    @Test("whole-second timestamps survive the file")
    func seconds() {
        let (store, dir) = store()
        defer { try? FileManager.default.removeItem(at: dir) }
        let owner = UUID()
        var d = draft()
        d.happenedAt = Date(timeIntervalSince1970: 1_700_000_000.7)
        store.save(.init(draft: d, hasEditedDate: false, snap: nil), ownerId: owner)
        #expect(store.load(ownerId: owner)?.draft.happenedAt == Date(timeIntervalSince1970: 1_700_000_000))
    }

    @Test("a snapshot written before voices existed still decodes")
    func oldSnapshotWithoutVoiceStillDecodes() throws {
        let owner = UUID(), snap = UUID()
        let json = """
        {"owner_id":"\(owner.uuidString)","name":"Lake","description":"Cold",\
        "happened_at":"2026-10-14T08:30:00Z","has_edited_date":true,\
        "snap":{"id":"\(snap.uuidString)","storage_path":"u/s"}}
        """
        let snapshot = try JSONDecoder().decode(CaptureDraftSnapshot.self, from: Data(json.utf8))
        #expect(snapshot.ownerId == owner)
        #expect(snapshot.saved.voice == nil)
        #expect(snapshot.saved.trace.isEmpty)
        #expect(snapshot.saved.snap == .init(id: snap, storagePath: "u/s"))
        #expect(snapshot.saved.draft.name == "Lake")
    }

    @Test("a snapshot with only a voice is not empty and round-trips")
    func snapshotWithOnlyAVoiceIsNotEmpty() {
        let (store, dir) = store()
        defer { try? FileManager.default.removeItem(at: dir) }
        let owner = UUID(), voiceId = UUID()
        let voice = CaptureDraftVoice(id: voiceId, storagePath: "u/v/voice.m4a", durationMs: 12_000)
        let saved = CaptureDraftSnapshot.Saved(draft: CaptureDraft(), hasEditedDate: false, snap: nil, voice: voice)
        #expect(!saved.isEmpty)
        store.save(saved, ownerId: owner)
        #expect(store.load(ownerId: owner)?.voice == voice)
        #expect(CaptureDraftSnapshot.Saved(draft: CaptureDraft(), hasEditedDate: false, snap: nil).isEmpty)
    }

    @Test("the voice is written under its snake_case keys")
    func voiceKeys() throws {
        let owner = UUID(), voiceId = UUID()
        let voice = CaptureDraftVoice(id: voiceId, storagePath: "u/v/voice.m4a", durationMs: 12_000)
        let saved = CaptureDraftSnapshot.Saved(draft: CaptureDraft(), hasEditedDate: false, snap: nil, voice: voice)
        let data = try JSONEncoder().encode(CaptureDraftSnapshot(ownerId: owner, saved: saved))
        let text = try #require(String(bytes: data, encoding: .utf8))
        #expect(text.contains("\"storage_path\":\"u\\/v\\/voice.m4a\""))
        #expect(text.contains("\"duration_ms\":12000"))
    }

    @Test("a blank page whose save was not answered is kept, and goes at sign-out")
    func onlyATrace() {
        let (store, dir) = store()
        defer { try? FileManager.default.removeItem(at: dir) }
        let owner = UUID()
        var trace = KeepTrace()
        trace.add(.create, KeepTrace.Contents(SaveMomentPayload(capture: draft(), formSnap: nil, userId: owner)))
        var saved = CaptureDraftSnapshot.Saved(draft: CaptureDraft(), hasEditedDate: false, snap: nil)
        saved.trace = trace
        store.save(saved, ownerId: owner)
        #expect(store.load(ownerId: owner)?.trace == trace)
        store.clearAll()
        #expect(store.load(ownerId: owner) == nil)
    }
}
