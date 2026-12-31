import Foundation
import Testing
@testable import Pebbles

/// What the page says while it cannot be kept, on the page and when closing.
@Suite("What the moment page waits for")
@MainActor
struct CaptureWaitTests {
    private let photos = SnapUploadCoordinatorTests.FakeRepo()
    private let recordings = FakeVoiceRepository()
    private let snaps: SnapUploadCoordinator
    private let voices: VoiceUploadCoordinator
    private var wait: CaptureWait { CaptureWait(snaps: snaps, voices: voices) }

    private let photoFailed = String(localized: "Photo upload failed. Retry or remove it.")
    private let voiceFailed = String(localized: "Voice upload failed. Retry or remove it.")

    init() {
        snaps = SnapUploadCoordinator(repo: photos, retryDelay: .milliseconds(1))
        voices = VoiceUploadCoordinator(repo: recordings, retryDelay: .milliseconds(1))
    }

    private func failPhoto() {
        snaps.seedExisting(.pending(AttachedSnap(id: UUID(), localThumb: Data(), state: .failed)))
    }

    private func failVoice() async {
        recordings.uploadResults = Array(repeating: .failure(FakeVoiceFailure(tag: "offline")), count: 5)
        voices.attach(RecordedVoice(fileURL: URL(fileURLWithPath: "/tmp/none.m4a"), durationMs: 2_000), userId: UUID())
        await voices.settleUploads()
    }

    private func audience(_ moment: AudienceChoice.Moment = .init(),
                          level: MomentAudience = .secret) -> AudienceChoice {
        let choice = AudienceChoice(store: .init(connections: { [] }, suggestions: { [] },
                                                 usualPhotoAnswer: { nil }, setUsualPhotoAnswer: { _ in }))
        choice.moment = moment
        choice.choose(level)
        return choice
    }

    @Test("nothing on its way, nothing to wait for")
    func ready() {
        #expect(wait.reason == nil && wait.photoFailure == nil && wait.voiceFailure == nil)
        #expect(wait.reasonNotToKeep(canSave: true, audience: audience()) == nil)
    }

    @Test("a photo being read is waited for before the coordinator has it")
    func reading() {
        #expect(CaptureWait(photoIsBeingRead: true, snaps: snaps, voices: voices).reason
                == String(localized: "Photo is still uploading."))
    }

    @Test("a failed voice is said, and a failed photo before it")
    func failed() async {
        await failVoice()
        #expect(wait.reason == voiceFailed && wait.voiceFailure == voiceFailed && wait.photoFailure == nil)
        failPhoto()
        #expect(wait.reason == photoFailed && wait.photoFailure == photoFailed)
        #expect(wait.reasonNotToKeep(canSave: true, audience: audience()) == photoFailed)
    }

    @Test("closing says what is missing: the photo's answer, something to keep, something to show")
    func closing() async {
        #expect(wait.reasonNotToKeep(canSave: false, audience: audience())
                == String(localized: "Add a name or a photo first."))
        let unanswered = audience(.init(hasPhoto: true), level: .connections)
        #expect(wait.reasonNotToKeep(canSave: true, audience: unanswered) == String(localized: "The photo too?"))
        await unanswered.load()
        unanswered.photo.pick(false)
        #expect(unanswered.blockedReason != nil)
        #expect(wait.reasonNotToKeep(canSave: true, audience: unanswered) == unanswered.blockedReason)
        unanswered.photo.pick(true)
        #expect(wait.reasonNotToKeep(canSave: true, audience: unanswered) == nil)
    }
}
