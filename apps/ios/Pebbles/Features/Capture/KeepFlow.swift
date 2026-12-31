import Foundation
import os

/// How keeping a moment ended. A share that failed never undoes the save: the
/// moment is there, for its owner alone or not yet known.
enum KeepOutcome: Equatable {
    case kept(UUID)
    /// Kept; the server refused the sharing. What is left to ask for: people no
    /// longer connected are off it, and Me means nobody is left.
    case keptShareRefused(UUID, MomentSharing)
    /// Kept; nobody knows whether the sharing landed.
    case keptShareUnchecked(UUID, MomentSharing)
    /// Kept, then deleted elsewhere before it could be shared.
    case gone(UUID)
    /// Not kept, and why, ready to show.
    case refused(String)
    /// The save was not answered: the moment may be there.
    case unanswered

    /// Someone left the pick and someone is still on it. With nobody left the
    /// outcome says it all by itself.
    func lostSomeone(from asked: MomentSharing) -> Bool {
        guard case .keptShareRefused(_, let left) = self, left.isShared else { return false }
        return !asked.connectionIds.isSubset(of: left.connectionIds)
    }
}

/// One press of the button: `save_moment`, then `set_moment_audience` when
/// someone else is to see the moment (F12). Two calls, never one, so a moment
/// is private until the second is answered.
///
/// One instance per moment being written, like the `KeepOnce` behind its save.
@MainActor
final class KeepFlow {
    struct Store {
        /// Through one `KeepOnce`.
        var save: (SaveMomentPayload) async throws -> UUID
        var share: (UUID, MomentSharing) async throws -> Void
        var connections: () async throws -> [UUID]
    }

    private let store: Store
    private let sharer: MomentShare
    private var isRunning = false
    /// Set once the save worked: nothing after that may save again.
    private var keptId: UUID?
    private let logger = Logger(subsystem: "app.pbbls.ios", category: "keep-flow")

    init(store: Store) {
        self.store = store
        sharer = MomentShare(store: .init(share: store.share, connections: store.connections))
    }

    /// Nil when nothing was started: a press is still running. The page keeps
    /// what is on it, and says nothing.
    ///
    /// `onKept` runs once, as soon as the moment is known to be kept and before
    /// anyone is shown it: the page's draft must be gone by then. Brought back
    /// after a kill it would make a second moment, or put words meant for Me on
    /// a moment someone already sees.
    func keep(_ payload: SaveMomentPayload, sharing: MomentSharing, onKept: () -> Void = {}) async -> KeepOutcome? {
        guard !isRunning else { return nil }
        isRunning = true
        defer { isRunning = false }
        if let keptId { return await sharer.send(sharing, for: keptId) }
        do {
            let id = try await store.save(payload)
            keptId = id
            onKept()
            return await sharer.send(sharing, for: id)
        } catch is KeepOnce.StillSaving {
            return nil
        } catch {
            logger.error("save_moment failed: \(error.localizedDescription, privacy: .private)")
            guard WriteFailure(error) == .unanswered else { return .refused(userMessageForKeepError(error)) }
            return .unanswered
        }
    }
}
