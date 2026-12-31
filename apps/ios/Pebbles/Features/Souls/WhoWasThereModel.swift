import Foundation
import Observation
import os

/// The people of a moment as a set, in the order they were added (F14).
enum MomentPeople {
    /// `current`, then whoever `adding` brings that is not in it yet.
    static func merged(_ current: [UUID], adding: [UUID]) -> [UUID] {
        var seen: Set<UUID> = []
        return (current + adding).filter { seen.insert($0).inserted }
    }
}

/// "Who was there?" (F14): a set chosen here and written once, whole, on Done.
/// Leaving any other way writes nothing; a failed write keeps the choice.
@Observable
@MainActor
final class WhoWasThereModel {
    let momentId: UUID
    var selection: [UUID]
    private(set) var isSaving = false
    private(set) var saveError: String?
    /// The moment was deleted meanwhile: there is nothing left to ask about.
    private(set) var momentIsGone = false

    /// A write failed and none has gone through since. Its answer may be all that
    /// was lost, so the moment may hold either set.
    private(set) var isUnsure = false

    /// What the moment holds, as last read or written.
    private var saved: [UUID]
    private let write: (UUID, [UUID]) async throws -> Void
    private let reloadSouls: () async -> [UUID]?
    private let logger = Logger(subsystem: "app.pbbls.ios", category: "who-was-there")

    /// `reloadSouls` reads the owner's souls again and returns those that still
    /// exist, nil when they cannot be read: the server's refusal names nobody.
    init(momentId: UUID, saved: [UUID],
         write: @escaping (UUID, [UUID]) async throws -> Void,
         reloadSouls: @escaping () async -> [UUID]?) {
        self.momentId = momentId
        self.saved = saved
        selection = saved
        self.write = write
        self.reloadSouls = reloadSouls
    }

    /// True once the moment holds the choice, so the sheet can close. A second
    /// tap while one write runs does nothing.
    func done() async -> Bool {
        guard !isSaving else { return false }
        saveError = nil
        let chosen = selection
        guard isUnsure || Set(chosen) != Set(saved) else { return true }
        isSaving = true
        defer { isSaving = false }
        do {
            try await write(momentId, chosen)
            saved = chosen
            isUnsure = false
            return true
        } catch {
            logger.error("set_moment_souls failed: \(error.localizedDescription, privacy: .private)")
            isUnsure = true
            saveError = userMessageForMomentWriteError(error)
            await recover(from: knownMomentWriteError(error))
            return false
        }
    }

    private func recover(from refusal: MomentWriteError?) async {
        switch refusal {
        case .momentNotFound:
            momentIsGone = true
        case .soulNotOwned:
            // They leave the choice; writing the others waits for another Done.
            guard let known = await reloadSouls() else { return }
            selection = selection.filter { known.contains($0) }
        default:
            break
        }
    }
}
