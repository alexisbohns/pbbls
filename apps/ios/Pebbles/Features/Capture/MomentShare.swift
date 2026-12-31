import Foundation
import os

/// `set_moment_audience` on a moment that is kept, and how it ended.
/// One instance per page: one share at a time.
@MainActor
final class MomentShare {
    struct Store {
        var share: (UUID, MomentSharing) async throws -> Void
        var connections: () async throws -> [UUID]
    }

    private let store: Store
    private var isRunning = false
    private let logger = Logger(subsystem: "app.pbbls.ios", category: "moment-share")

    init(store: Store) {
        self.store = store
    }

    convenience init(moments: MomentsService, connections: ConnectionsService) {
        self.init(store: Store(
            share: { try await moments.setAudience(momentId: $0, sharing: $1) },
            connections: { try await connections.list().map(\.id) }))
    }

    /// Nil when nothing was sent: a share is still running.
    func share(_ id: UUID, _ sharing: MomentSharing) async -> KeepOutcome? {
        guard !isRunning else { return nil }
        isRunning = true
        defer { isRunning = false }
        return await send(sharing, for: id)
    }

    /// For `KeepFlow`, which runs one press at a time itself.
    func send(_ sharing: MomentSharing, for id: UUID) async -> KeepOutcome {
        // A moment is kept at Me already.
        guard sharing.isShared else { return .kept(id) }
        do {
            try await store.share(id, sharing)
            return .kept(id)
        } catch {
            logger.error("set_moment_audience failed: \(error.localizedDescription, privacy: .private)")
            switch WriteFailure(error) {
            case .unanswered: return .keptShareUnchecked(id, sharing)
            case .refused(.momentNotFound): return .gone(id)
            case .refused: break
            }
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
