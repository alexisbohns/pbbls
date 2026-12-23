import Foundation
import Observation
import os

/// What a connection's page shows (#1851): the person, and the moments they
/// share with the caller, a page at a time. The fetches are injected, so the
/// paging is tested without a network.
@Observable
@MainActor
final class ConnectionDetailModel {
    enum Phase: Equatable {
        case loading
        case loaded
        /// Removed on either side, or never the caller's: the server does not say which.
        case gone
        case failed
    }

    typealias FetchPage = (_ after: SharedMoment?) async throws -> SharedMomentsPage

    private(set) var phase: Phase = .loading
    private(set) var connection: Connection?
    private(set) var moments: [SharedMoment] = []
    private(set) var hasMore = false
    private(set) var isLoadingMore = false
    private(set) var moreFailed = false

    private let connectionId: UUID
    private let logger = Logger(subsystem: "app.pbbls.ios", category: "connection-detail")

    init(connectionId: UUID) {
        self.connectionId = connectionId
    }

    func load(connections: () async throws -> [Connection], page: FetchPage) async {
        // A refresh keeps the list on screen, and keeps it when it fails.
        let refreshing = phase == .loaded
        if !refreshing { phase = .loading }
        moreFailed = false
        do {
            guard let found = try await connections().first(where: { $0.connectionId == connectionId }) else {
                phase = .gone
                return
            }
            let first = try await page(nil)
            connection = found
            moments = first.moments
            hasMore = first.hasMore
            phase = .loaded
        } catch {
            guard !Task.isCancelled else { return }
            if Self.isGone(error) { phase = .gone } else if !refreshing { phase = .failed }
            logger.error("connection page failed: \(error.localizedDescription, privacy: .private)")
        }
    }

    func loadMore(page: FetchPage) async {
        guard phase == .loaded, hasMore, !isLoadingMore, let last = moments.last else { return }
        isLoadingMore = true
        moreFailed = false
        defer { isLoadingMore = false }
        do {
            let next = try await page(last)
            let shown = Set(moments.map(\.id))
            moments += next.moments.filter { !shown.contains($0.id) }
            // A page with nothing readable cannot move the cursor: stop, not ask for it forever.
            hasMore = next.hasMore && !next.moments.isEmpty
        } catch {
            guard !Task.isCancelled else { return }
            if Self.isGone(error) { phase = .gone } else { moreFailed = true }
            logger.error("next shared moments failed: \(error.localizedDescription, privacy: .private)")
        }
    }

    private static func isGone(_ error: Error) -> Bool {
        error.localizedDescription.lowercased().contains("not_found")
    }
}
