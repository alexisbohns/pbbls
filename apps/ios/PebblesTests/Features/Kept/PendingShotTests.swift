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
        /// What the next opening brings back.
        var draft: CaptureDraftSnapshot.Saved? { drafts.next(ownerId: owner)?.saved }
        /// The page someone was writing, whatever else waits.
        var page: CaptureDraftSnapshot.Saved? { drafts.load(ownerId: owner) }
        /// Nil once signed out.
        lazy var session: UUID? = owner
        /// What VoiceOver was told.
        var said: [String] = []

        /// A shot with a `KeepOnce` of its own.
        func shot(at date: Date = Date(timeIntervalSince1970: 1_700_000_000.7), side: CGFloat = 8) -> PendingShot {
            let format = UIGraphicsImageRendererFormat()
            format.scale = 1
            let size = CGSize(width: side, height: side)
            let image = UIGraphicsImageRenderer(size: size, format: format).image { context in
                UIColor.gray.setFill()
                context.fill(CGRect(origin: .zero, size: size))
            }
            return PendingShot(.photo(image, SnapUploadCoordinator(repo: photos, retryDelay: .milliseconds(1))),
                               takenAt: date, account: { self.session }, drafts: drafts, background: .none,
                               say: { self.said.append($0) }, store: { _ in self.server.store })
        }

        func recording(onto moment: UUID? = nil) throws -> (PendingShot, URL) {
            let file = FileManager.default.temporaryDirectory.appendingPathComponent("\(UUID().uuidString).m4a")
            try Data("voice".utf8).write(to: file)
            let media = PendingShot.Media.voice(RecordedVoice(fileURL: file, durationMs: 4_000),
                                                VoiceUploadCoordinator(repo: voices, retryDelay: .milliseconds(1)))
            let takenAt = Date(timeIntervalSince1970: 1_700_000_000)
            guard let moment else {
                return (PendingShot(media, takenAt: takenAt, account: { self.session }, drafts: drafts,
                                    background: .none, say: { self.said.append($0) },
                                    store: { _ in self.server.store }), file)
            }
            return (PendingShot(media, takenAt: takenAt, account: { self.session }, onto: moment,
                                background: .none,
                                save: { payload, _ in try await self.server.store.save(payload) }), file)
        }

        /// The next opening, in a new app: the page it brings back, its file and its trace.
        func reopen() -> (page: CaptureDraftSnapshot.Saved?, autosaver: CaptureDraftAutosaver) {
            let autosaver = CaptureDraftAutosaver(store: drafts, ownerId: { self.session })
            let page = autosaver.restoreNext()
            autosaver.enabled = true
            return (page, autosaver)
        }

        /// Keeps the page the next opening brings back, as `CaptureFlowView` does.
        func keepRestoredPage(_ change: (inout SaveMomentPayload) -> Void = { _ in }) async throws -> UUID {
            let (restored, autosaver) = reopen()
            let page = try #require(restored)
            autosaver.schedule(page)
            var payload = SaveMomentPayload(capture: page.draft, formSnap: nil, userId: owner)
            payload.snaps = page.snap.map { [.init(id: $0.id, storagePath: $0.storagePath, sortOrder: 0)] }
            payload.voice = page.voice.map { .init(id: $0.id, storagePath: $0.storagePath, durationMs: $0.durationMs) }
            change(&payload)
            let id = try await KeepOnce(store: server.store, trace: autosaver.trace) { autosaver.record($0) }
                .save(payload)
            autosaver.clear()
            return id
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
        #expect(shot.discard() == nil)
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

    @Test("the page shows the photo as it was sent, not the camera's")
    func showsWhatWasSent() async throws {
        let phone = Phone(), shot = phone.shot(side: 2_000)
        #expect(shot.photo?.size.width == 2_000)
        await shot.start()
        #expect(shot.photo?.size.width == 1_024)
    }

    // MARK: - Failed

    @Test("each failure is said once, when it happens")
    func says() async throws {
        let phone = Phone(), shot = phone.shot()
        phone.photos.uploadResults = [.failure(Boom()), .failure(Boom())]
        await shot.start()
        #expect(phone.said == [String(localized: "home.camera.uploadFailed")])
        phone.server.faults = [.lostAnswer]
        await shot.retry()
        #expect(phone.said == [String(localized: "home.camera.uploadFailed"), unansweredKeepMessage])
        await shot.retry()
        #expect(phone.said.count == 2)
    }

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
        let first = shot.discard(), second = shot.discard()
        #expect(first != nil && second == nil)
        await first?.value
        #expect(shot.state == .discarded)
        #expect(phone.discarded == phone.uploads)
        await shot.retry()
        #expect(phone.server.moments.isEmpty && phone.server.saves.count == 1)
        #expect(phone.draft == nil)
    }

    @Test("while it is being sent it cannot be let go")
    func lockedWhileSending() async throws {
        let phone = Phone(), shot = phone.shot()
        phone.server.duringSave = { #expect(shot.discard() == nil) }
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
        // With what was sent, for the look a new app starts with.
        #expect(written.trace.attempts.map(\.page.photos.first?.id) == [phone.uploads.first])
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

    @Test("a page restored after a kill undoes nothing done to its moment meanwhile")
    func namedElsewhere() async throws {
        let phone = Phone()
        phone.server.faults = [.lostAnswer]
        await phone.shot().start()
        phone.server.elsewhere { $0.name = "Swim" }
        _ = try await phone.keepRestoredPage()
        #expect(phone.server.moments.count == 1 && phone.server.moments.first?.payload.name == "Swim")
        #expect(phone.draft == nil)
    }

    // MARK: - Another page waits

    /// Someone was writing this, with a photo of its own, when the app died.
    private func unsavedPage(on phone: Phone) -> CaptureDraftSnapshot.Saved {
        var draft = CaptureDraft()
        draft.name = "Lake"
        draft.description = "Cold"
        draft.happenedAt = Date(timeIntervalSince1970: 1_600_000_000)
        let page = CaptureDraftSnapshot.Saved(draft: draft, hasEditedDate: true,
                                              snap: .init(id: UUID(), storagePath: "u/lake"))
        phone.drafts.save(page, ownerId: phone.owner)
        return page
    }

    @Test("kept or discarded, a shot removes its own file and never touches the page that waits")
    func anotherPageOnDisk() async throws {
        let phone = Phone(), page = unsavedPage(on: phone)
        var during: CaptureDraftSnapshot.Saved?
        phone.server.duringSave = { during = phone.page }
        await phone.shot().start()
        #expect(during == page && phone.page == page && phone.draft == page)
        #expect(phone.server.moments.first?.payload.name == nil)

        phone.server.duringSave = nil
        phone.server.faults = [.refused("not_authorized")]
        let refused = phone.shot()
        await refused.start()
        #expect(phone.draft?.snap?.id == phone.uploads.last && phone.page == page)
        await refused.discard()?.value
        #expect(phone.draft == page)
    }

    @Test("killed with a shot unanswered: it comes back first, the other page at the opening after, as two moments")
    func shotFirst() async throws {
        let phone = Phone(), page = unsavedPage(on: phone)
        phone.server.faults = [.lostAnswer]
        await phone.shot().start()

        let shown = phone.reopen()
        #expect(shown.page?.snap?.id == phone.uploads.first && shown.page?.draft.name == "")
        #expect(phone.page == page)
        // What is written on it goes to its own file.
        var edited = try #require(shown.page)
        edited.draft.name = "The canal"
        shown.autosaver.schedule(edited)
        shown.autosaver.flush()
        #expect(phone.page == page && phone.draft?.draft.name == "The canal")

        let shot = try await phone.keepRestoredPage()
        #expect(phone.server.moments.map(\.id) == [shot])
        #expect(phone.server.moments.first?.payload.name == "The canal")

        #expect(phone.reopen().page == page)
        let lake = try await phone.keepRestoredPage()
        #expect(phone.server.moments.map(\.id) == [shot, lake])
        #expect(phone.server.moments.last?.payload.name == "Lake" && phone.draft == nil)
    }

    @Test("a shot taken while an older one still waits: each has its file and its trace, the older one first")
    func twoShots() async throws {
        let phone = Phone()
        phone.server.faults = [.neverArrived, .lostAnswer]
        await phone.shot(at: Date(timeIntervalSince1970: 1_700_000_000)).start()
        await phone.shot(at: Date(timeIntervalSince1970: 1_700_000_900)).start()
        let sent = phone.uploads
        #expect(sent.count == 2)
        for expected in sent {
            let (page, autosaver) = phone.reopen()
            #expect(page?.snap?.id == expected)
            #expect(autosaver.trace.attempts.flatMap(\.page.photos).map(\.id) == [expected])
            _ = try await phone.keepRestoredPage()
        }
        #expect(phone.server.moments.count == 2 && phone.draft == nil)
        #expect(Set(phone.server.moments.compactMap { $0.payload.snaps?.first?.id }) == Set(sent))
    }

    // MARK: - Signed out

    @Test("signed out, or another account, by the end of the upload: nothing is saved", arguments: [false, true])
    func accountChanges(toAnother: Bool) async throws {
        let phone = Phone(), (shot, _) = try phone.recording()
        phone.voices.onUpload = { _ in phone.session = toAnother ? UUID() : nil }
        await shot.start()
        #expect(phone.server.saves.isEmpty && phone.server.moments.isEmpty)
        #expect(shot.isFailed && shot.message == MomentWriteError.notAuthenticated.userMessage)
        // Nor by a Retry of the other one: the file is not theirs.
        await shot.retry()
        #expect(phone.server.saves.isEmpty && phone.voices.uploads.count == 1)
        phone.session = phone.owner
        await shot.retry()
        #expect(phone.server.moments.count == 1 && phone.voices.uploads.count == 1)
    }

    @Test("without a session nothing is lost: it says so, and Retry sends it once someone is signed in")
    func noSession() async throws {
        let phone = Phone(), shot = phone.shot()
        phone.session = nil
        await shot.start()
        #expect(shot.isFailed && shot.message == MomentWriteError.notAuthenticated.userMessage)
        #expect(phone.uploads.isEmpty)
        phone.session = phone.owner
        await shot.retry()
        #expect(phone.server.moments.count == 1)

        phone.session = nil
        let (voice, file) = try phone.recording()
        await voice.start()
        #expect(voice.isFailed && FileManager.default.fileExists(atPath: file.path))
        await voice.discard()?.value
        #expect(!FileManager.default.fileExists(atPath: file.path))
    }
}
