import Foundation
import Observation
import os

/// "Who was there?" (F14): a set chosen here and written once on Done, over who
/// the moment has by then (`MomentPeopleWriter`).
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

    /// The people the last Done left on the moment; nil when it changed nothing.
    private(set) var written: [UUID]?
    /// Those the last Done noted, in the order chosen; nobody who was there before.
    private(set) var added: [UUID] = []
    /// People added here that no longer exist: the server refused the set, and a
    /// fresh list is without them.
    private(set) var goneSouls: Set<UUID> = []
    /// A write failed, perhaps only its answer: the moment may hold it.
    var isUnsure: Bool { writer.isUnsure }

    /// The moment's unfinished pebble lets go of these people (F23): those taken off,
    /// as the write leaves, whatever its answer; everyone it dealt with once confirmed.
    @ObservationIgnored var forget: (Set<UUID>) -> Void = { _ in }
    /// Everyone this sheet has shown as chosen.
    private var shown: Set<UUID>

    /// Who was there when the sheet opened.
    private let before: Set<UUID>
    private let writer: MomentPeopleWriter
    private let read: (UUID) async throws -> [UUID]
    private let write: (UUID, [UUID]) async throws -> Void
    private let reloadSouls: () async -> [UUID]?
    private let say: @MainActor (String) -> Void
    private let logger = Logger(subsystem: "app.pbbls.ios", category: "who-was-there")

    /// `read` says who the moment holds now, just before a write. `reloadSouls`
    /// reads the owner's souls again and returns those that still exist, nil when
    /// they cannot be read: the server's refusal names nobody.
    init(momentId: UUID, saved: [UUID],
         read: @escaping (UUID) async throws -> [UUID],
         write: @escaping (UUID, [UUID]) async throws -> Void,
         reloadSouls: @escaping () async -> [UUID]?,
         say: @escaping @MainActor (String) -> Void = { SpokenFailure.say($0) }) {
        self.momentId = momentId
        writer = MomentPeopleWriter(start: saved)
        selection = saved
        shown = Set(saved)
        before = Set(saved)
        self.read = read
        self.write = write
        self.reloadSouls = reloadSouls
        self.say = say
    }

    /// True once the moment holds the choice, so the sheet can close. A second
    /// tap while one write runs does nothing.
    func done() async -> Bool {
        guard !isSaving else { return false }
        saveError = nil
        written = nil
        added = []
        shown.formUnion(selection)
        let takenOff = shown.subtracting(selection)
        isSaving = true
        defer { isSaving = false }
        do {
            written = try await writer.write(selection, read: { try await read(momentId) },
                                             send: {
                                                 forget(takenOff)
                                                 try await write(momentId, $0)
                                             })
            if let written {
                added = selection.filter { !before.contains($0) && written.contains($0) }
                selection = written
                forget(shown.union(written))
            }
            return true
        } catch {
            logger.error("saving who was there failed: \(error.localizedDescription, privacy: .private)")
            let message = userMessageForMomentWriteError(error)
            saveError = message
            let refusal = knownMomentWriteError(error)
            // Once the moment is gone the sheet closes, and the page behind says so.
            if refusal != .momentNotFound { say(message) }
            await recover(from: refusal)
            return false
        }
    }

    private func recover(from refusal: MomentWriteError?) async {
        switch refusal {
        case .momentNotFound:
            momentIsGone = true
        case .soulNotOwned:
            // They leave the choice; writing the others waits for another Done. The
            // moment's own people stay: a list without them proves nothing.
            guard let known = await reloadSouls() else { return }
            let gone = Set(selection).subtracting(writer.start ?? []).subtracting(known)
            selection.removeAll(where: gone.contains)
            goneSouls.formUnion(gone)
        default:
            break
        }
    }
}
