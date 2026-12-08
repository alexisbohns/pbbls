import Foundation

/// The debounced device-local autosave of the unsaved moment page (record-flow
/// D2), flushed on background. Disabled until the restore has been attempted,
/// and again after a discard or a successful save: both clear the file, and a
/// late `onChange` (the coordinator nils its snap before its own await) must
/// not write the discarded page back.
///
/// Parked (`park()`): the quick sheet opened over a stored draft that holds a
/// voice, which that sheet can neither show nor keep. It leaves the draft as
/// it is, for the full flow to restore: a parked autosaver never writes and
/// never clears the file, for the whole life of that sheet.
@MainActor
final class CaptureDraftAutosaver {
    private let store: CaptureDraftStore
    private let debounce: Duration
    private let ownerId: () -> UUID?
    private var task: Task<Void, Never>?
    private var pending: CaptureDraftSnapshot.Saved?
    /// The account the pending edit was made under, captured at `schedule()`.
    private var pendingOwner: UUID?

    var enabled = false
    /// Set once by `park()`, never unset: `enabled` does not reach a parked autosaver.
    private(set) var isParked = false

    init(store: CaptureDraftStore, debounce: Duration = .milliseconds(800), ownerId: @escaping () -> UUID?) {
        self.store = store
        self.debounce = debounce
        self.ownerId = ownerId
    }

    /// The snap reference worth keeping across a kill: one that already lives
    /// in Storage. A pick still uploading is re-picked after a restore.
    static func savedSnap(from snap: FormSnap?, userId: UUID) -> CaptureDraftSnapshot.Snap? {
        switch snap {
        case .existing(let id, let path):
            return .init(id: id, storagePath: path)
        case .pending(let attached) where attached.state == .uploaded:
            return .init(id: attached.id, storagePath: attached.storagePrefix(userId: userId))
        default:
            return nil
        }
    }

    /// The voice reference worth keeping across a kill: a pending voice that
    /// already lives in Storage. One still uploading, or failed, is recorded
    /// again after a restore. A saved note is never kept: a restore re-seeds the
    /// voice as a pending upload, whose discard deletes the stored file.
    static func savedVoice(from voice: FormVoice?, userId: UUID) -> CaptureDraftSnapshot.Voice? {
        switch voice {
        case .pending(let attached) where attached.state == .uploaded:
            return .init(id: attached.id,
                         storagePath: VoicePath.make(userId: userId, voiceId: attached.id),
                         durationMs: attached.durationMs)
        default:
            return nil
        }
    }

    /// Whether a surface must leave the stored draft alone (I-2): the quick
    /// sheet facing a draft that carries a voice. It does not restore it, and
    /// its own save or cancel must not consume it, or the recording would be
    /// lost without the user ever seeing it. The full flow restores everything.
    static func parksDraft(isQuickSheet: Bool, saved: CaptureDraftSnapshot.Saved?) -> Bool {
        isQuickSheet && saved?.voice != nil
    }

    /// Leave the stored draft as it is, for good: no write, no clear.
    func park() {
        isParked = true
        task?.cancel()
        task = nil
        pending = nil
        pendingOwner = nil
    }

    func schedule(_ saved: CaptureDraftSnapshot.Saved) {
        guard enabled, !isParked else { return }
        pending = saved
        pendingOwner = ownerId()
        task?.cancel()
        // Holds `self` strongly on purpose: the debounce keeps the autosaver
        // alive until it fires, so a cover dismissed mid-debounce still
        // writes its last edit.
        task = Task {
            try? await Task.sleep(for: self.debounce)
            guard !Task.isCancelled else { return }
            self.flush()
        }
    }

    func flush() {
        task?.cancel()
        task = nil
        guard enabled, !isParked, let saved = pending else { return }
        let owner = pendingOwner
        pending = nil
        pendingOwner = nil
        // An edit made under one account never lands in another's file.
        guard let owner, ownerId() == owner else { return }
        store.save(saved, ownerId: owner)
    }

    /// Stops the autosave for good (until re-enabled) and deletes the file,
    /// unless parked: the file is then another surface's draft, kept as is.
    func clear() {
        enabled = false
        task?.cancel()
        task = nil
        pending = nil
        pendingOwner = nil
        guard !isParked else { return }
        if let owner = ownerId() { store.clear(ownerId: owner) }
    }
}
