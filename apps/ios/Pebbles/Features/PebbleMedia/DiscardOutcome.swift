import Foundation
import os

/// What became of an uploaded photo or voice the person no longer wants (F5).
enum DiscardOutcome {
    case removed
    /// A moment holds it: its save landed, whatever the phone was told.
    case inUse
    /// The read or the removal failed. The files stay for the orphan sweep.
    case unknown

    private static let logger = Logger(subsystem: "app.pbbls.ios", category: "media-discard")

    /// Removes the files only once a read shows no row uses them.
    static func discard(
        isUsed: () async throws -> Bool,
        remove: () async throws -> Void
    ) async -> DiscardOutcome {
        do {
            guard try await !isUsed() else {
                logger.notice("discard: a moment uses these files, kept")
                return .inUse
            }
            try await remove()
            return .removed
        } catch {
            logger.error("discard failed, files kept: \(error.localizedDescription, privacy: .private)")
            return .unknown
        }
    }
}
