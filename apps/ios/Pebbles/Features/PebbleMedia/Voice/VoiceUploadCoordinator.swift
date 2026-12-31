import Foundation
import os

/// Single source of truth for the voice note attached to an in-progress moment
/// form: the form-layer state (`formVoice`) and every transition (record →
/// upload → retry → replace → remove → cancel). It is `SnapUploadCoordinator`
/// for one audio file, sent in `save_moment`.
///
/// Every form that saves a voice calls `beginCommit()` right before the save,
/// then `markSaved(userId:)` once it succeeded or `abortCommit()` once it
/// failed. In between, the voice can be neither removed, replaced, detached nor
/// cleaned up: its row may not exist yet, so a read would find it unused.
///
/// Storage deletes happen in exactly two situations: a pending upload the user
/// discarded or replaced (only once a read shows no moment uses it, F5:
/// `discardUnused`), and, after the save that dropped their row, the
/// files of existing notes the form detached (`purgeDetached`). An existing
/// note's file is never deleted before that save, because until then the
/// moment still references it.
///
/// Local temp recording: the coordinator keeps `localURL` for its whole life so
/// the player can play the pending voice without a download. The file is
/// deleted when the voice is removed, replaced or cancelled, and by
/// `discardLocalFiles()` once the save succeeded.
///
/// After a save succeeded the form calls, in this order:
/// `await purgeDetached()`, `markSaved(userId:)`, `discardLocalFiles()`.
/// `markSaved` turns the pending voice into the saved note it now is, so no
/// later cancel, remove or replace deletes a file the moment references.
@MainActor
@Observable
final class VoiceUploadCoordinator {

    // MARK: - State

    private(set) var formVoice: FormVoice?

    /// Storage paths of saved notes the user removed or replaced in this form.
    /// Their row goes with the next save (`remove_voice`, or the replacing
    /// `voice`); their file goes in `purgeDetached()`, after it succeeds.
    @ObservationIgnored private var detachedStoragePaths: [String] = []

    /// Recordings of voices `markSaved` turned into saved notes, kept for
    /// local playback until `discardLocalFiles()`.
    @ObservationIgnored private var retainedLocalFiles: [URL] = []

    /// True from `beginCommit()` until `markSaved(userId:)` or `abortCommit()`.
    @ObservationIgnored private var isCommitLocked = false

    @ObservationIgnored private var uploadTasks: [Task<Void, Never>] = []

    @ObservationIgnored private let repo: PebbleVoiceRepositoryProtocol
    @ObservationIgnored private let retryDelay: Duration
    private static let logger = Logger(subsystem: "app.pbbls.ios", category: "voice-coordinator")

    // MARK: - Derived state

    /// True while the pending voice is uploading.
    var isUploading: Bool {
        if case .pending(let voice) = formVoice, voice.state == .uploading { return true }
        return false
    }

    /// True when the pending voice's last upload attempt failed.
    var hasFailed: Bool {
        if case .pending(let voice) = formVoice, voice.state == .failed { return true }
        return false
    }

    /// True while save must wait: the voice is uploading, or failed and needs
    /// the user to retry or remove it.
    var isBlocking: Bool { isUploading || hasFailed }

    /// True when a saved note was detached and no new voice replaced it: the
    /// save carries `removeVoice = true`.
    var removedExisting: Bool { !detachedStoragePaths.isEmpty && formVoice == nil }

    // MARK: - Init

    init(
        repo: PebbleVoiceRepositoryProtocol,
        initialVoice: VoiceNote? = nil,
        retryDelay: Duration = .seconds(2)
    ) {
        self.repo = repo
        self.formVoice = initialVoice.map { .existing($0) }
        self.retryDelay = retryDelay
    }

    // MARK: - User-driven transitions

    /// A finished recording: it replaces whatever voice the form holds and
    /// starts uploading under a fresh id. A saved note it replaces is queued
    /// for `purgeDetached()`; a pending one it replaces loses its files now.
    /// While a save is in flight it is turned away, and its recording deleted.
    func attach(_ recorded: RecordedVoice, userId: UUID) {
        guard !isCommitLocked else {
            Self.logger.notice("voice ignored: the form is saving")
            deleteLocalFile(recorded.fileURL)
            return
        }
        // A saved note this replaces is no longer played from disk.
        discardRetainedLocalFiles()
        switch formVoice {
        case .existing(let note):
            detachedStoragePaths.append(note.storagePath)
        case .pending(let replaced):
            Self.logger.notice("replacing pending voice \(replaced.id.uuidString, privacy: .public)")
            discardPending(replaced, userId: userId)
        case nil:
            break
        }

        let voice = AttachedVoice(
            id: UUID(),
            localURL: recorded.fileURL,
            durationMs: recorded.durationMs,
            state: .uploading
        )
        formVoice = .pending(voice)
        startUpload(voice, userId: userId)
    }

    /// A draft restored after a process kill held an uploaded voice: seed it as a
    /// pending, already-uploaded one with no local recording, so leaving without
    /// saving still deletes its stored file (`cancelAndCleanup`), and a new
    /// recording replaces it. A no-op when the form already holds a voice.
    func restoreUploaded(id: UUID, durationMs: Int) {
        guard formVoice == nil else { return }
        formVoice = .pending(AttachedVoice(id: id, localURL: nil, durationMs: durationMs, state: .uploaded))
    }

    /// Re-run the upload after the user tapped retry. Only valid for a pending
    /// voice that failed and still has its local file. No-op otherwise.
    func retryCurrent(userId: UUID) {
        guard case .pending(let voice) = formVoice, voice.state == .failed, voice.localURL != nil else { return }
        applyState(.uploading, voiceId: voice.id)
        startUpload(voice, userId: userId)
    }

    /// Remove the pending voice, delete its Storage file and its local
    /// recording. Safe in any state. No-op unless the voice is `.pending`, and
    /// while a save is in flight.
    func removePending(userId: UUID) async {
        guard !isCommitLocked, case .pending(let voice) = formVoice else { return }
        formVoice = nil
        deleteLocalFile(voice.localURL)
        await discardUncancelled(voice.id, userId: userId)
    }

    /// Remove the saved note from the form. No RPC: the next `save_moment`
    /// carries `remove_voice` and the file goes in `purgeDetached()`. No-op
    /// unless the voice is `.existing`, and while a save is in flight.
    func detachExisting() {
        guard !isCommitLocked, case .existing(let note) = formVoice else { return }
        detachedStoragePaths.append(note.storagePath)
        formVoice = nil
    }

    /// The voice `save_moment` should set: only a pending voice whose upload
    /// finished. Nil while uploading, when failed, and for an existing note,
    /// which the server already holds and must not be re-sent.
    func payloadVoice(userId: UUID) -> SaveMomentPayload.Voice? {
        guard case .pending(let voice) = formVoice, voice.state == .uploaded else { return nil }
        return SaveMomentPayload.Voice(
            id: voice.id,
            storagePath: VoicePath.make(userId: userId, voiceId: voice.id),
            durationMs: voice.durationMs
        )
    }

    /// Best-effort file cleanup for the saved notes the form detached. Call
    /// only after the save that dropped their rows succeeded; the orphan sweep
    /// is the backstop.
    func purgeDetached() async {
        let paths = detachedStoragePaths
        detachedStoragePaths = []
        for path in paths {
            await repo.deleteFile(storagePath: path)
        }
    }

    /// Delete the local recording once a save succeeded and the form is done
    /// with it. The voice stays `.pending(.uploaded)` but can no longer be
    /// played from disk.
    func discardLocalFiles() {
        discardRetainedLocalFiles()
        guard case .pending(let voice) = formVoice, voice.localURL != nil else { return }
        deleteLocalFile(voice.localURL)
        formVoice = .pending(AttachedVoice(
            id: voice.id, localURL: nil, durationMs: voice.durationMs, state: voice.state
        ))
    }

    /// The recording the player can play without a download: the pending
    /// voice's, or the one a saved voice was recorded from.
    var localPlaybackURL: URL? {
        if case .pending(let voice) = formVoice { return voice.localURL }
        if case .existing = formVoice { return retainedLocalFiles.last }
        return nil
    }

    /// Called by the form right before its save RPC: until `markSaved` or
    /// `abortCommit`, the voice stays as the save sends it.
    func beginCommit() {
        isCommitLocked = true
    }

    /// Called by the form when its save failed: the form is open again and keeps
    /// its voice for a retry. Letting go of it then goes through `discardUnused`,
    /// as the save may have landed without an answer.
    func abortCommit() {
        isCommitLocked = false
    }

    /// The save that sent `payloadVoice` succeeded: the pending, uploaded voice
    /// is now the moment's saved note (`.existing`), so cancel, remove and
    /// replace treat it as one: nothing deletes its file before a later save
    /// drops its row (`attach` queues it for `purgeDetached`). Its recording
    /// stays for playback until `discardLocalFiles()`. In any other state,
    /// including while the upload is still running, it only opens the form again.
    ///
    /// Call after `purgeDetached()`: that is what consumed the detached list
    /// the save carried, so nothing is cleared here (and a list not yet purged
    /// is never lost).
    func markSaved(userId: UUID) {
        isCommitLocked = false
        guard case .pending(let voice) = formVoice, voice.state == .uploaded else { return }
        if let url = voice.localURL { retainedLocalFiles.append(url) }
        formVoice = .existing(VoiceNote(
            id: voice.id,
            storagePath: VoicePath.make(userId: userId, voiceId: voice.id),
            durationMs: voice.durationMs
        ))
    }

    /// The form was cancelled. A pending voice loses its Storage file and its
    /// local recording; a saved note is never touched, and the notes the form
    /// had detached stay where they are. No-op while a save is in flight: the
    /// voice is the save's.
    func cancelAndCleanup(userId: UUID) async {
        guard !isCommitLocked else { return }
        detachedStoragePaths = []
        discardRetainedLocalFiles()
        guard case .pending(let voice) = formVoice else {
            formVoice = nil
            return
        }
        formVoice = nil
        deleteLocalFile(voice.localURL)
        await discardUncancelled(voice.id, userId: userId)
    }

    /// Waits for every upload started so far, retries included. For tests and
    /// teardown; the UI observes `isUploading` instead.
    func settleUploads() async {
        while !uploadTasks.isEmpty {
            await uploadTasks.removeFirst().value
        }
    }

    // MARK: - Private

    private func startUpload(_ voice: AttachedVoice, userId: UUID) {
        guard let fileURL = voice.localURL else { return }
        uploadTasks.append(Task {
            await self.upload(fileURL: fileURL, voiceId: voice.id, userId: userId)
        })
    }

    /// Upload, then clean up after the form if it moved on meanwhile: a voice
    /// removed, replaced or cancelled while uploading is no longer held, so its
    /// file goes too, even when the attempts reported failure (a lost response
    /// can hide an object that landed). A delete issued earlier may have found
    /// nothing yet.
    private func upload(fileURL: URL, voiceId: UUID, userId: UUID) async {
        await performUpload(fileURL: fileURL, voiceId: voiceId, userId: userId)
        guard pendingVoiceId != voiceId else { return }
        Self.logger.notice("late upload: deleting orphaned \(voiceId.uuidString, privacy: .public)")
        await discardUncancelled(voiceId, userId: userId)
    }

    /// One automatic retry after `retryDelay`, then `.failed`. The retry is
    /// skipped when the voice was removed or replaced during the delay.
    private func performUpload(fileURL: URL, voiceId: UUID, userId: UUID) async {
        if await attempt(fileURL: fileURL, voiceId: voiceId, userId: userId, label: "first attempt") {
            applyState(.uploaded, voiceId: voiceId)
            return
        }
        try? await Task.sleep(for: retryDelay)
        guard pendingVoiceId == voiceId else {
            Self.logger.notice("voice upload not retried: \(voiceId.uuidString, privacy: .public) was dropped")
            return
        }
        if await attempt(fileURL: fileURL, voiceId: voiceId, userId: userId, label: "retry") {
            applyState(.uploaded, voiceId: voiceId)
        } else {
            applyState(.failed, voiceId: voiceId)
        }
    }

    /// One upload. "The object is already there" counts as success: the path
    /// is a fresh UUID only this attachment writes and Storage writes objects
    /// atomically, so an earlier attempt landed and only its response was lost.
    /// The repository reports that as `VoiceUploadError.alreadyExists`.
    private func attempt(fileURL: URL, voiceId: UUID, userId: UUID, label: String) async -> Bool {
        do {
            try await repo.upload(fileURL: fileURL, voiceId: voiceId, userId: userId)
            return true
        } catch VoiceUploadError.alreadyExists {
            Self.logger.notice("voice upload (\(label, privacy: .public)): already stored, counted as uploaded")
            return true
        } catch {
            Self.logger.warning(
                "voice upload failed (\(label, privacy: .public)): \(error.localizedDescription, privacy: .private)"
            )
            return false
        }
    }

    /// Mutates the pending voice's state only while it is still the voice that
    /// upload belongs to.
    private func applyState(_ state: AttachedVoice.UploadState, voiceId: UUID) {
        guard case .pending(var voice) = formVoice, voice.id == voiceId else { return }
        voice.state = state
        formVoice = .pending(voice)
    }

    private var pendingVoiceId: UUID? {
        if case .pending(let voice) = formVoice { return voice.id }
        return nil
    }

    /// A pending voice that is replaced: its local file goes now, its Storage
    /// file as soon as it has one (an upload still in flight deletes its own
    /// file when it lands).
    private func discardPending(_ voice: AttachedVoice, userId: UUID) {
        deleteLocalFile(voice.localURL)
        guard voice.state != .uploading else { return }
        Task { await self.discardUncancelled(voice.id, userId: userId) }
    }

    /// A cleanup delete that must run even when its caller's task was
    /// cancelled: the unstructured task keeps the main actor but not the
    /// cancellation, which would make the Storage request throw before it is
    /// sent and orphan the file.
    private func discardUncancelled(_ voiceId: UUID, userId: UUID) async {
        _ = await Task { await self.repo.discardUnused(voiceId: voiceId, userId: userId) }.value
    }

    private func discardRetainedLocalFiles() {
        retainedLocalFiles.forEach { deleteLocalFile($0) }
        retainedLocalFiles = []
    }

    private func deleteLocalFile(_ url: URL?) {
        guard let url, FileManager.default.fileExists(atPath: url.path) else { return }
        do {
            try FileManager.default.removeItem(at: url)
        } catch {
            let name = url.lastPathComponent
            let reason = error.localizedDescription
            Self.logger.error("could not delete \(name, privacy: .public): \(reason, privacy: .public)")
        }
    }
}
