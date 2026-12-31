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
    /// Not kept, and why, ready to show.
    case refused(String)
    /// The save was not answered: the moment may be there.
    case unanswered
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
    private var isRunning = false
    /// Set once the save worked: nothing after that may save again.
    private var keptId: UUID?
    private let logger = Logger(subsystem: "app.pbbls.ios", category: "keep-flow")

    init(store: Store) {
        self.store = store
    }

    /// Nil when nothing was started: a press is still running. The page keeps
    /// what is on it, and says nothing.
    func keep(_ payload: SaveMomentPayload, sharing: MomentSharing) async -> KeepOutcome? {
        guard !isRunning else { return nil }
        isRunning = true
        defer { isRunning = false }
        if let keptId { return await send(sharing, for: keptId) }
        do {
            let id = try await store.save(payload)
            keptId = id
            return await send(sharing, for: id)
        } catch is KeepOnce.StillSaving {
            return nil
        } catch {
            logger.error("save_moment failed: \(error.localizedDescription, privacy: .private)")
            guard WriteFailure(error) == .unanswered else { return .refused(userMessageForKeepError(error)) }
            return .unanswered
        }
    }

    /// Asks again for a sharing that was refused. The save is not repeated.
    func share(_ momentId: UUID, _ sharing: MomentSharing) async -> KeepOutcome? {
        guard !isRunning else { return nil }
        isRunning = true
        defer { isRunning = false }
        return await send(sharing, for: momentId)
    }

    private func send(_ sharing: MomentSharing, for id: UUID) async -> KeepOutcome {
        // A moment is kept at Me already.
        guard sharing.isShared else { return .kept(id) }
        do {
            try await store.share(id, sharing)
            return .kept(id)
        } catch {
            logger.error("set_moment_audience failed: \(error.localizedDescription, privacy: .private)")
            guard WriteFailure(error) != .unanswered else { return .keptShareUnchecked(id, sharing) }
            guard error.localizedDescription.contains("connection_not_found") else {
                return .keptShareRefused(id, sharing)
            }
            return .keptShareRefused(id, await withoutGone(sharing))
        }
    }

    /// The same sharing without whoever is no longer a connection. Never sent
    /// by itself: the next press, or Retry, names who is left.
    private func withoutGone(_ sharing: MomentSharing) async -> MomentSharing {
        do {
            let left = sharing.connectionIds.intersection(try await store.connections())
            return MomentSharing(level: sharing.level, connectionIds: left, photosShared: sharing.photosShared)
        } catch {
            logger.error("connections after a refused share failed: \(error.localizedDescription, privacy: .private)")
            return sharing
        }
    }
}
