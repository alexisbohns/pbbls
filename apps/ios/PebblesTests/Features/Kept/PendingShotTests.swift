import Foundation
import Supabase
import Testing
import UIKit
@testable import Pebbles

@Suite("A photo or a voice kept at once")
@MainActor
struct PendingShotTests {
    private struct Boom: Error {}

    /// One phone: its draft folder and its account outlive a kill.
    @MainActor
    private final class Phone {
        let server = FakeMomentServer()
        let photos = SnapUploadCoordinatorTests.FakeRepo()
        let voices = FakeVoiceRepository()
        let owner = UUID()
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("pending-shot-\(UUID().uuidString)")
        var drafts: CaptureDraftStore { CaptureDraftStore(directory: folder) }
        var draft: CaptureDraftSnapshot.Saved? { drafts.load(ownerId: owner) }

        /// A shot with a `KeepOnce` of its own.
        func shot(at date: Date = Date(timeIntervalSince1970: 1_700_000_000.7)) -> PendingShot {
            let image = UIGraphicsImageRenderer(size: CGSize(width: 8, height: 8)).image { context in
                UIColor.gray.setFill()
                context.fill(CGRect(x: 0, y: 0, width: 8, height: 8))
            }
            let once = KeepOnce(store: server.store)
            return PendingShot(.photo(image, SnapUploadCoordinator(repo: photos, retryDelay: .milliseconds(1))),
                               takenAt: date, userId: owner, drafts: drafts, background: .none) {
                try await once.save($0)
            }
        }

        func recording(onto moment: UUID? = nil) throws -> (PendingShot, URL) {
            let file = FileManager.default.temporaryDirectory.appendingPathComponent("\(UUID().uuidString).m4a")
            try Data("voice".utf8).write(to: file)
            let once = KeepOnce(store: server.store)
            let shot = PendingShot(
                .voice(RecordedVoice(fileURL: file, durationMs: 4_000),
                       VoiceUploadCoordinator(repo: voices, retryDelay: .milliseconds(1))),
                takenAt: Date(timeIntervalSince1970: 1_700_000_000), userId: owner, onto: moment,
                drafts: drafts, background: .none) { try await once.save($0) }
            return (shot, file)
        }

        /// The page the next opening brings back, kept at Me by a new app.
        func keepRestoredPage() async throws -> UUID {
            let page = try #require(draft)
            var payload = SaveMomentPayload(capture: page.draft, formSnap: nil, userId: owner)
            payload.snaps = page.snap.map { [.init(id: $0.id, storagePath: $0.storagePath, sortOrder: 0)] }
            payload.voice = page.voice.map { .init(id: $0.id, storagePath: $0.storagePath, durationMs: $0.durationMs) }
            return try await KeepOnce(store: server.store).save(payload)
        }

        var uploads: [UUID] {
            photos.calls.compactMap { if case .upload(let id, _) = $0 { return id } else { return nil } }
        }
        var discarded: [UUID] {
            photos.calls.compactMap { if case .discardUnused(let id, _) = $0 { return id } else { return nil } }
        }
    }

    // MARK: - Kept

    @Test("a shot is kept once, for the person alone, at the shutter's second and with no name")
    func keepsAShot() async throws {
        let phone = Phone(), shot = phone.shot()
        async let first: Void = shot.start()
        async let second: Void = shot.start()
        _ = await (first, second)
        let row = try #require(phone.server.moments.first)
        #expect(shot.state == .kept(row.id))
        #expect(phone.server.saves.count == 1 && phone.server.shares.isEmpty)
        #expect(row.payload.name == nil)
        #expect(row.payload.happenedAt == Date(timeIntervalSince1970: 1_700_000_000))
        #expect(row.payload.snaps?.map(\.id) == phone.uploads)
        await shot.retry()
        await shot.discard()
        #expect(phone.server.saves.count == 1 && phone.discarded.isEmpty)
    }

    @Test("a recording is kept once, and its file on the phone goes")
    func keepsARecording() async throws {
        let phone = Phone(), (shot, file) = try phone.recording()
        await shot.start()
        #expect(phone.server.moments.first?.payload.voice?.durationMs == 4_000)
        #expect(!FileManager.default.fileExists(atPath: file.path))
    }

    @Test("added to a moment, a voice makes no other moment and changes nothing else on it")
    func ontoAMoment() async throws {
        let phone = Phone()
        var kept = SaveMomentPayload()
        kept.name = "Swim"
        phone.server.seed(kept)
        let id = try #require(phone.server.moments.first?.id)
        phone.server.faults = [.lostAnswer]
        let (shot, _) = try phone.recording(onto: id)
        await shot.start()
        #expect(shot.isFailed)
        // On disk it would come back as another moment.
        #expect(phone.draft == nil)
        await shot.retry()
        #expect(shot.state == .kept(id))
        #expect(phone.server.moments.count == 1)
        #expect(phone.server.moments.first?.payload.name == "Swim")
        #expect(phone.server.saves.allSatisfy { $0.id == id && $0.happenedAt == nil })
    }

    // MARK: - Failed

    @Test("a failed upload saves nothing and keeps the photo; Retry sends the same one")
    func failedUpload() async throws {
        let phone = Phone(), shot = phone.shot()
        phone.photos.uploadResults = [.failure(Boom()), .failure(Boom())]
        await shot.start()
        #expect(shot.state == .failed)
        #expect(shot.message == String(localized: "home.camera.uploadFailed"))
        #expect(phone.server.saves.isEmpty && phone.draft == nil)
        await shot.retry()
        #expect(Set(phone.uploads).count == 1 && phone.uploads.count == 3)
        #expect(phone.server.moments.count == 1)
    }

    @Test("a failed voice upload keeps the recording, and Retry sends the same one")
    func failedVoice() async throws {
        let phone = Phone(), (shot, file) = try phone.recording()
        phone.voices.uploadResults = [.failure(Boom()), .failure(Boom())]
        await shot.start()
        #expect(shot.isFailed && FileManager.default.fileExists(atPath: file.path))
        await shot.retry()
        #expect(phone.server.moments.count == 1)
        let ids = phone.voices.uploads.map { if case .upload(let id, _) = $0 { id } else { UUID() } }
        #expect(Set(ids).count == 1)
    }

    @Test("a save without an answer is said, uploads nothing again, and is kept once by Retry")
    func lostAnswer() async throws {
        let phone = Phone(), shot = phone.shot()
        phone.server.faults = [.lostAnswer]
        await shot.start()
        #expect(shot.state == .failed && shot.message == unansweredKeepMessage)
        await shot.retry()
        #expect(phone.server.moments.count == 1 && phone.uploads.count == 1)
        #expect(shot.state == .kept(try #require(phone.server.moments.first?.id)))
    }

    @Test("Discard goes through the check that no moment uses it, once, and nothing follows")
    func discards() async throws {
        let phone = Phone(), shot = phone.shot()
        phone.server.faults = [.refused("not_authorized")]
        await shot.start()
        async let first: Void = shot.discard()
        async let second: Void = shot.discard()
        _ = await (first, second)
        #expect(shot.state == .discarded)
        #expect(phone.discarded == phone.uploads)
        await shot.retry()
        #expect(phone.server.moments.isEmpty && phone.server.saves.count == 1)
        #expect(phone.draft == nil)
    }

    @Test("while it is being sent it cannot be let go")
    func lockedWhileSending() async throws {
        let phone = Phone(), shot = phone.shot()
        phone.server.duringSave = { await shot.discard() }
        await shot.start()
        #expect(phone.server.moments.count == 1 && phone.discarded.isEmpty)
        #expect(shot.isKept)
    }

    // MARK: - Killed

    @Test("its reference is on disk before the save leaves, and gone once it is kept")
    func referenceOnDisk() async throws {
        let phone = Phone(), shot = phone.shot()
        var during: CaptureDraftSnapshot.Saved?
        phone.server.duringSave = { during = phone.draft }
        await shot.start()
        let written = try #require(during)
        #expect(written.snap?.id == phone.uploads.first)
        #expect(written.draft.happenedAt == Date(timeIntervalSince1970: 1_700_000_000))
        #expect(phone.draft == nil)
    }

    @Test("killed after the server kept it, or before the save reached it: one moment, whoever keeps the page again",
          arguments: [.lostAnswer, .neverArrived] as [FakeMomentServer.Fault])
    func killedDuringTheSave(fault: FakeMomentServer.Fault) async throws {
        for isPhoto in [true, false] {
            let phone = Phone()
            phone.server.faults = [fault]
            // Killed: what the first app knew is gone, but for the folder and the server.
            if isPhoto { await phone.shot().start() } else { await (try phone.recording().0).start() }
            phone.server.faults = []
            let id = try await phone.keepRestoredPage()
            #expect(phone.server.moments.map(\.id) == [id])
            let row = try #require(phone.server.moments.first?.payload)
            #expect(isPhoto ? row.snaps?.count == 1 : row.voice != nil)
            #expect(row.happenedAt == Date(timeIntervalSince1970: 1_700_000_000))
            #expect(phone.server.shares.isEmpty)
        }
    }

    @Test("words another page left on disk are still there after the shot, and during it")
    func anotherPageOnDisk() async throws {
        let phone = Phone()
        var draft = CaptureDraft()
        draft.name = "Lake"
        draft.description = "Cold"
        draft.happenedAt = Date(timeIntervalSince1970: 1_600_000_000)
        let page = CaptureDraftSnapshot.Saved(draft: draft, hasEditedDate: true, snap: nil)
        phone.drafts.save(page, ownerId: phone.owner)
        var during: CaptureDraftSnapshot.Saved?
        phone.server.duringSave = { during = phone.draft }
        await phone.shot().start()
        #expect(during?.draft.name == "Lake" && during?.snap != nil)
        #expect(phone.draft == page)
        #expect(phone.server.moments.first?.payload.name == nil)
    }
}
