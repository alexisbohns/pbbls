import Foundation
import Testing
@testable import Pebbles

@Suite("EditMomentDraft and its payload")
struct EditMomentDraftTests {

    private let userId = MomentFixtures.uuid(MomentFixtures.ownerId)

    @Test("prefills from the moment; null name and description become empty")
    func prefill() throws {
        let photoOnly = try JSONDecoder().decode(MomentDetail.self, from: MomentFixtures.photoOnlyMoment)
        let draft = EditMomentDraft(from: photoOnly)
        #expect(draft.name == "")
        #expect(draft.description == "")
        #expect(draft.happenedAt == photoOnly.happenedAt)
    }

    @Test("prefills a named moment verbatim")
    func prefillNamed() throws {
        let completed = try JSONDecoder().decode(MomentDetail.self, from: MomentFixtures.completedMoment)
        let draft = EditMomentDraft(from: completed)
        #expect(draft.name == "Coffee with Ana")
        #expect(draft.description == "First rain of autumn.")
    }

    @Test("savable with a name or a photo (R6)")
    func canSave() {
        var draft = EditMomentDraft(happenedAt: .now, name: " ", description: "")
        #expect(!draft.canSave(hasSnap: false, hasVoice: false))
        #expect(draft.canSave(hasSnap: true, hasVoice: false))
        draft.name = "Coffee"
        #expect(draft.canSave(hasSnap: false, hasVoice: false))
    }

    @Test("blank name and description are sent as \"\" to clear (A2); snaps always sent")
    func payload() throws {
        let momentId = UUID()
        let draft = EditMomentDraft(
            happenedAt: Date(timeIntervalSince1970: 1_791_793_800), name: "  ", description: " \n"
        )
        let payload = SaveMomentPayload(edit: draft, momentId: momentId, formSnap: nil, userId: userId)
        #expect(payload.id == momentId)
        #expect(payload.name == "")
        #expect(payload.description == "")
        #expect(payload.snaps == [])
        #expect(payload.happenedAt == draft.happenedAt)

        let json = try #require(
            JSONSerialization.jsonObject(with: JSONEncoder().encode(payload)) as? [String: Any]
        )
        #expect(json["id"] as? String == momentId.uuidString.lowercased())
        #expect(json["name"] as? String == "")
        #expect(json["description"] as? String == "")
        #expect(json["happened_at"] as? String == "2026-10-12T08:30:00Z")
        #expect((json["snaps"] as? [Any])?.isEmpty == true)
    }

    @Test("a kept photo is sent as the whole snap set")
    func payloadKeepsPhoto() throws {
        let snapId = UUID()
        let draft = EditMomentDraft(happenedAt: .now, name: "Coffee", description: "")
        let payload = SaveMomentPayload(
            edit: draft,
            momentId: UUID(),
            formSnap: .existing(id: snapId, storagePath: "uid/\(snapId)"),
            userId: userId
        )
        #expect(payload.snaps == [SaveMomentPayload.Snap(id: snapId, storagePath: "uid/\(snapId)", sortOrder: 0)])
        #expect(payload.name == "Coffee")
    }

    @Test("the name is clamped to 40 like Capture")
    func clamp() {
        var draft = EditMomentDraft(happenedAt: .now, name: "", description: "")
        draft.setName(String(repeating: "b", count: 50))
        #expect(draft.name.count == 40)
    }

    // MARK: - Voice (#1728)

    private func note() -> VoiceNote {
        let id = UUID()
        return VoiceNote(id: id, storagePath: VoicePath.make(userId: userId, voiceId: id), durationMs: 9_000)
    }

    private func recording() throws -> RecordedVoice {
        let url = FileManager.default.temporaryDirectory
            .appendingPathComponent("edit-voice-\(UUID().uuidString.lowercased())")
            .appendingPathExtension("m4a")
        try Data("stub".utf8).write(to: url)
        return RecordedVoice(fileURL: url, durationMs: 4_000)
    }

    /// The payload the sheet builds from the coordinator's state.
    @MainActor
    private func payload(_ voices: VoiceUploadCoordinator, name: String = "Coffee") -> SaveMomentPayload {
        let draft = EditMomentDraft(happenedAt: .now, name: name, description: "")
        return SaveMomentPayload(
            edit: draft, momentId: UUID(), formSnap: nil,
            voice: voices.payloadVoice(userId: userId), removeVoice: voices.removedExisting, userId: userId
        )
    }

    @Test("an unnamed moment with only a voice can be saved")
    func unnamedMomentWithOnlyAVoiceCanSave() {
        let draft = EditMomentDraft(happenedAt: .now, name: " ", description: "")
        #expect(draft.canSave(hasSnap: false, hasVoice: true))
        #expect(!draft.canSave(hasSnap: false, hasVoice: false))
    }

    @MainActor
    @Test("removing the only thing the moment has cannot be saved")
    func removingTheOnlyThingCannotSave() {
        let voices = VoiceUploadCoordinator(repo: FakeVoiceRepository(), initialVoice: note())
        voices.detachExisting()
        let draft = EditMomentDraft(happenedAt: .now, name: "", description: "")
        #expect(!draft.canSave(hasSnap: false, hasVoice: voices.formVoice != nil))
        let named = EditMomentDraft(happenedAt: .now, name: "Coffee", description: "")
        #expect(named.canSave(hasSnap: false, hasVoice: voices.formVoice != nil))
    }

    @MainActor
    @Test("removing a saved voice sends remove_voice and no voice")
    func payloadCarriesRemoveVoice() throws {
        let voices = VoiceUploadCoordinator(repo: FakeVoiceRepository(), initialVoice: note())
        voices.detachExisting()
        let built = payload(voices)
        #expect(built.removeVoice == true)
        #expect(built.voice == nil)
        let json = try #require(
            JSONSerialization.jsonObject(with: JSONEncoder().encode(built)) as? [String: Any]
        )
        #expect(json["remove_voice"] as? Bool == true)
        #expect(json["voice"] == nil)
    }

    @MainActor
    @Test("an untouched voice sends neither key")
    func payloadCarriesNeitherKeyWhenVoiceUntouched() throws {
        let built = payload(VoiceUploadCoordinator(repo: FakeVoiceRepository(), initialVoice: note()))
        #expect(built.voice == nil)
        #expect(built.removeVoice == nil)
        let none = payload(VoiceUploadCoordinator(repo: FakeVoiceRepository()))
        #expect(none.voice == nil)
        #expect(none.removeVoice == nil)
        let json = try #require(
            JSONSerialization.jsonObject(with: JSONEncoder().encode(built)) as? [String: Any]
        )
        #expect(json["voice"] == nil)
        #expect(json["remove_voice"] == nil)
    }

    @Test("a voice and remove_voice are never sent together")
    func payloadNeverCarriesBothVoiceKeys() {
        let draft = EditMomentDraft(happenedAt: .now, name: "Coffee", description: "")
        let voice = SaveMomentPayload.Voice(id: UUID(), storagePath: "u/v", durationMs: 1_000)
        let built = SaveMomentPayload(
            edit: draft, momentId: UUID(), formSnap: nil, voice: voice, removeVoice: true, userId: userId
        )
        #expect(built.voice == voice)
        #expect(built.removeVoice == nil)
    }

    @MainActor
    @Test("replacing a saved voice sends only the new one")
    func replacingAVoiceSendsOnlyTheNewVoice() async throws {
        let voices = VoiceUploadCoordinator(
            repo: FakeVoiceRepository(), initialVoice: note(), retryDelay: .milliseconds(1)
        )
        voices.attach(try recording(), userId: userId)
        await voices.settleUploads()
        let built = payload(voices)
        #expect(built.voice?.durationMs == 4_000)
        #expect(built.removeVoice == nil)
    }

    @MainActor
    @Test("detaching then recording again sends only the new voice")
    func detachedThenReRecordedSendsOnlyTheNewVoice() async throws {
        let voices = VoiceUploadCoordinator(
            repo: FakeVoiceRepository(), initialVoice: note(), retryDelay: .milliseconds(1)
        )
        voices.detachExisting()
        voices.attach(try recording(), userId: userId)
        await voices.settleUploads()
        let built = payload(voices)
        #expect(built.voice != nil)
        #expect(built.removeVoice == nil)
    }
}
