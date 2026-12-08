import Foundation
import Testing
@testable import Pebbles

@Suite("CaptureDraftAutosaver")
@MainActor
struct CaptureDraftAutosaverTests {
    private func store() -> (CaptureDraftStore, URL) {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("capture-autosave-\(UUID().uuidString)")
        return (CaptureDraftStore(directory: dir), dir)
    }

    private func saved(name: String) -> CaptureDraftSnapshot.Saved {
        var draft = CaptureDraft()
        draft.name = name
        draft.happenedAt = Date(timeIntervalSince1970: 1_700_000_000)
        return .init(draft: draft, hasEditedDate: false, snap: nil)
    }

    @Test("schedule then flush writes the last page once")
    func scheduleThenFlush() {
        let (store, dir) = store()
        defer { try? FileManager.default.removeItem(at: dir) }
        let owner = UUID()
        let autosaver = CaptureDraftAutosaver(store: store, debounce: .seconds(60), ownerId: { owner })
        autosaver.enabled = true
        autosaver.schedule(saved(name: "Lake"))
        autosaver.schedule(saved(name: "Lake at dawn"))
        #expect(store.load(ownerId: owner) == nil)
        autosaver.flush()
        #expect(store.load(ownerId: owner) == saved(name: "Lake at dawn"))
        // Nothing pending: a second flush does not touch the file.
        store.clear(ownerId: owner)
        autosaver.flush()
        #expect(store.load(ownerId: owner) == nil)
    }

    @Test("a disabled autosaver never writes")
    func disabled() {
        let (store, dir) = store()
        defer { try? FileManager.default.removeItem(at: dir) }
        let owner = UUID()
        let autosaver = CaptureDraftAutosaver(store: store, debounce: .seconds(60), ownerId: { owner })
        autosaver.schedule(saved(name: "Lake"))
        autosaver.flush()
        #expect(store.load(ownerId: owner) == nil)
    }

    @Test("clear deletes the file and stops later writes")
    func clear() {
        let (store, dir) = store()
        defer { try? FileManager.default.removeItem(at: dir) }
        let owner = UUID()
        store.save(saved(name: "Lake"), ownerId: owner)
        let autosaver = CaptureDraftAutosaver(store: store, debounce: .seconds(60), ownerId: { owner })
        autosaver.enabled = true
        autosaver.clear()
        #expect(store.load(ownerId: owner) == nil)
        autosaver.schedule(saved(name: "Lake"))
        autosaver.flush()
        #expect(store.load(ownerId: owner) == nil)
    }

    @Test("savedSnap keeps only a snap that lives in Storage")
    func savedSnap() {
        let userId = UUID(), snapId = UUID()
        #expect(CaptureDraftAutosaver.savedSnap(from: .existing(id: snapId, storagePath: "u/s"), userId: userId)
            == .init(id: snapId, storagePath: "u/s"))
        let uploaded = AttachedSnap(id: snapId, localThumb: Data(), state: .uploaded)
        #expect(CaptureDraftAutosaver.savedSnap(from: .pending(uploaded), userId: userId)
            == .init(id: snapId, storagePath: uploaded.storagePrefix(userId: userId)))
        let uploading = AttachedSnap(id: snapId, localThumb: Data(), state: .uploading)
        #expect(CaptureDraftAutosaver.savedSnap(from: .pending(uploading), userId: userId) == nil)
        #expect(CaptureDraftAutosaver.savedSnap(from: nil, userId: userId) == nil)
    }

    @Test("savedVoice is nil while the voice is uploading, failed, or absent")
    func savedVoiceIsNilWhileUploading() {
        let userId = UUID(), voiceId = UUID()
        let uploading = AttachedVoice(id: voiceId, localURL: nil, durationMs: 4_000, state: .uploading)
        #expect(CaptureDraftAutosaver.savedVoice(from: .pending(uploading), userId: userId) == nil)
        let failed = AttachedVoice(id: voiceId, localURL: nil, durationMs: 4_000, state: .failed)
        #expect(CaptureDraftAutosaver.savedVoice(from: .pending(failed), userId: userId) == nil)
        #expect(CaptureDraftAutosaver.savedVoice(from: nil, userId: userId) == nil)
    }

    @Test("savedVoice keeps an uploaded pending voice")
    func savedVoiceKeepsAnUploadedVoice() {
        let userId = UUID(), voiceId = UUID()
        let uploaded = AttachedVoice(id: voiceId, localURL: nil, durationMs: 4_000, state: .uploaded)
        #expect(CaptureDraftAutosaver.savedVoice(from: .pending(uploaded), userId: userId)
            == .init(id: voiceId, storagePath: VoicePath.make(userId: userId, voiceId: voiceId), durationMs: 4_000))
    }

    @Test("savedVoice never keeps a saved note: a restore would delete its file")
    func savedVoiceIsNilForAnExistingNote() {
        let note = VoiceNote(id: UUID(), storagePath: "u/v/voice.m4a", durationMs: 9_000)
        #expect(CaptureDraftAutosaver.savedVoice(from: .existing(note), userId: UUID()) == nil)
    }

    // MARK: - A parked draft (the quick sheet and a draft holding a voice)

    private func withVoice(_ page: CaptureDraftSnapshot.Saved) -> CaptureDraftSnapshot.Saved {
        var page = page
        page.voice = CaptureDraftVoice(id: UUID(), storagePath: "u/v/voice.m4a", durationMs: 5_000)
        return page
    }

    /// Every file of the store's directory, byte for byte.
    private func files(in dir: URL) -> [String: Data] {
        let names = (try? FileManager.default.contentsOfDirectory(atPath: dir.path)) ?? []
        var out: [String: Data] = [:]
        for name in names {
            out[name] = FileManager.default.contents(atPath: dir.appendingPathComponent(name).path)
        }
        return out
    }

    @Test("the quick sheet parks a draft that carries a voice")
    func quickSheetParksADraftThatCarriesAVoice() {
        #expect(CaptureDraftAutosaver.parksDraft(isQuickSheet: true, saved: withVoice(saved(name: "Lake"))))
        // A voice alone, with nothing else on the page, is parked too.
        #expect(CaptureDraftAutosaver.parksDraft(
            isQuickSheet: true,
            saved: withVoice(.init(draft: CaptureDraft(), hasEditedDate: false, snap: nil))
        ))
    }

    @Test("the quick sheet restores a draft without a voice")
    func quickSheetRestoresADraftWithoutAVoice() {
        #expect(!CaptureDraftAutosaver.parksDraft(isQuickSheet: true, saved: saved(name: "Lake")))
        #expect(!CaptureDraftAutosaver.parksDraft(isQuickSheet: true, saved: nil))
    }

    @Test("the full flow never parks a draft")
    func fullFlowNeverParks() {
        #expect(!CaptureDraftAutosaver.parksDraft(isQuickSheet: false, saved: withVoice(saved(name: "Lake"))))
        #expect(!CaptureDraftAutosaver.parksDraft(isQuickSheet: false, saved: saved(name: "Lake")))
        #expect(!CaptureDraftAutosaver.parksDraft(isQuickSheet: false, saved: nil))
    }

    @Test("a parked autosaver never writes or clears the stored draft")
    func aParkedAutosaverNeverWritesOrClears() {
        let (store, dir) = store()
        defer { try? FileManager.default.removeItem(at: dir) }
        let owner = UUID()
        let parked = withVoice(saved(name: "Lake at dawn"))
        store.save(parked, ownerId: owner)
        let before = files(in: dir)
        #expect(!before.isEmpty)

        let autosaver = CaptureDraftAutosaver(store: store, debounce: .seconds(60), ownerId: { owner })
        autosaver.park()
        // The restore's `defer` re-enables every autosaver; a parked one stays parked.
        autosaver.enabled = true
        #expect(autosaver.isParked)

        autosaver.schedule(saved(name: "Typed in the quick sheet"))
        autosaver.flush()
        #expect(files(in: dir) == before)
        #expect(store.load(ownerId: owner) == parked)

        // Its Save and its Cancel both end in clear(): the parked draft survives.
        autosaver.clear()
        #expect(files(in: dir) == before)
        #expect(store.load(ownerId: owner) == parked)
        autosaver.schedule(saved(name: "After the clear"))
        autosaver.flush()
        #expect(files(in: dir) == before)
    }

    @Test("the full flow writes its own voice, and none once it was removed")
    func fullFlowAutosaveWritesItsOwnVoice() {
        let (store, dir) = store()
        defer { try? FileManager.default.removeItem(at: dir) }
        let owner = UUID()
        let own = CaptureDraftVoice(id: UUID(), storagePath: "u/v/voice.m4a", durationMs: 5_000)
        let autosaver = CaptureDraftAutosaver(store: store, debounce: .seconds(60), ownerId: { owner })
        autosaver.enabled = true
        var page = saved(name: "Lake")
        page.voice = own
        autosaver.schedule(page)
        autosaver.flush()
        #expect(store.load(ownerId: owner)?.voice == own)
        autosaver.schedule(saved(name: "Lake"))
        autosaver.flush()
        #expect(store.load(ownerId: owner)?.voice == nil)
    }
}
