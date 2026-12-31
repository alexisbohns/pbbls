import Foundation

/// The debounced device-local autosave of the unsaved moment page (record-flow
/// D2), flushed on background. Disabled until the restore has been attempted,
/// and again after a discard or a successful save: both clear the file, and a
/// late `onChange` (the coordinator nils its snap before its own await) must
/// not write the discarded page back.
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
    /// The file this page is written to.
    private(set) var slot: CaptureDraftStore.Slot
    /// The saves of this page nobody answered, written with every version of it.
    private(set) var trace = KeepTrace()
    /// The page as last told, and the account it was written under.
    private var page: (saved: CaptureDraftSnapshot.Saved, owner: UUID)?

    init(store: CaptureDraftStore, slot: CaptureDraftStore.Slot = .page, debounce: Duration = .milliseconds(800),
         ownerId: @escaping () -> UUID?) {
        self.store = store
        self.slot = slot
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

    func schedule(_ saved: CaptureDraftSnapshot.Saved) {
        guard enabled else { return }
        pending = saved
        pendingOwner = ownerId()
        page = pendingOwner.map { (saved, $0) }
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

    /// Takes over what waits on disk, and from here on writes to its file: the
    /// page, and what an earlier run sent. Nil when nothing waits. Whatever else
    /// waits stays as it is, for the opening after.
    func restoreNext() -> CaptureDraftSnapshot.Saved? {
        flush()
        let owner = ownerId()
        let next = owner.flatMap { store.next(ownerId: $0) }
        slot = next?.slot ?? .page
        trace = next?.saved.trace ?? KeepTrace()
        page = owner.flatMap { owner in next.map { ($0.saved, owner) } }
        return next?.saved
    }

    /// Writes the page and the trace at once, before a save leaves.
    func record(_ trace: KeepTrace) {
        guard enabled else { return }
        self.trace = trace
        guard let page else { return }
        pending = page.saved
        pendingOwner = page.owner
        flush()
    }

    func flush() {
        task?.cancel()
        task = nil
        guard enabled, var saved = pending else { return }
        let owner = pendingOwner
        pending = nil
        pendingOwner = nil
        // An edit made under one account never lands in another's file.
        guard let owner, ownerId() == owner else { return }
        saved.trace = trace
        store.save(saved, ownerId: owner, slot)
    }

    /// Lets the page go. True when a save of it was never answered: a moment may
    /// be there, and the pages that show moments have to look.
    func abandon() -> Bool {
        let mayBeKept = !trace.isEmpty
        clear()
        return mayBeKept
    }

    /// Stops the autosave for good (until re-enabled) and deletes the file.
    func clear() {
        // Also once signed out: the page says whose file it is.
        let owner = page?.owner ?? ownerId()
        enabled = false
        task?.cancel()
        task = nil
        pending = nil
        pendingOwner = nil
        page = nil
        trace = KeepTrace()
        if let owner { store.clear(ownerId: owner, slot) }
    }
}
