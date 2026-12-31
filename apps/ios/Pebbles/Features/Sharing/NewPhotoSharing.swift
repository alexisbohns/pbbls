import Foundation
import Observation
import os

/// Shows a shared moment's new photo, once the moment is saved (#1851). The
/// server made that photo private; a yes opens it for whoever was named beside
/// the question, or fewer. If the moment now reaches more people, nothing is sent
/// and the question is asked again, naming them.
@Observable
@MainActor
final class NewPhotoSharing {
    struct Store {
        var read: () async throws -> MomentDetail
        var setAudience: (MomentSharing) async throws -> Void
    }

    enum Problem: Equatable {
        /// The photo is still private.
        case failed
        /// A sharing was not answered: nobody knows who sees the photo.
        case unsure
        /// The moment reaches more people than were named; the photo is private.
        case wider(MomentSharing)
    }

    private(set) var problem: Problem?
    private(set) var isSending = false
    /// Who was named beside the question.
    private var shown: MomentSharing
    private var isUnsure = false
    private let momentId: UUID
    private let store: Store
    private let pendings: PendingShares
    @ObservationIgnored private let logger = Logger(subsystem: "app.pbbls.ios", category: "new-photo")

    init(momentId: UUID, shown: MomentSharing, store: Store, pendings: PendingShares = .shared) {
        self.momentId = momentId
        self.shown = shown
        self.store = store
        self.pendings = pendings
    }

    /// True when nothing is left to do.
    func share() async -> Bool {
        guard !isSending else { return false }
        isSending = true
        defer { isSending = false }
        do {
            // Asked again after a lost answer, the read is the person's own check.
            let read = try await pendings.read(momentId, isCheck: isUnsure, store.read)
            guard let now = read.sharing else { return stop(.failed) }
            pendings.nothingLeftToAsk(momentId)
            isUnsure = false
            // Back at Me: nobody to show it to.
            guard now.isShared, !now.photosShared else { return done() }
            guard now.isNoWider(than: shown) else { return stop(.wider(now)) }
            return await send(MomentSharing(level: now.level, connectionIds: now.connectionIds, photosShared: true))
        } catch {
            logger.error("reading before the new photo failed: \(error.localizedDescription, privacy: .private)")
            return stop(.failed)
        }
    }

    /// Yes, to those named by `.wider`.
    func shareWithShown() async -> Bool {
        if case .wider(let now) = problem { shown = now }
        return await share()
    }

    private func send(_ asked: MomentSharing) async -> Bool {
        do {
            try await store.setAudience(asked)
            pendings.saved(asked, for: momentId)
            return done()
        } catch {
            logger.error("sharing the new photo failed: \(error.localizedDescription, privacy: .private)")
            if WriteFailure(error) == .unanswered {
                isUnsure = true
                pendings.set(.init(sharing: asked, failure: .unchecked, names: []), for: momentId)
            }
            return stop(.failed)
        }
    }

    private func done() -> Bool {
        problem = nil
        return true
    }

    private func stop(_ reason: Problem) -> Bool {
        problem = isUnsure ? .unsure : reason
        return false
    }
}

extension MomentSharing {
    /// Everyone who sees it at this sharing sees it at `other` too.
    func isNoWider(than other: MomentSharing) -> Bool {
        let order: [MomentAudience] = [.secret, .people, .connections, .public]
        let mine = order.firstIndex(of: level) ?? 0, others = order.firstIndex(of: other.level) ?? 0
        guard mine == others else { return mine < others }
        return connectionIds.isSubset(of: other.connectionIds)
    }
}
