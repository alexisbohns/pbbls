import Foundation
import Observation
import os

/// Who a moment is for while its page is up (F7 to F10): the pick, the photo's
/// answer, the people to offer. It always starts at Me, and is never written to
/// disk: a page restored after a kill asks again (F3).
@Observable
@MainActor
final class AudienceChoice {
    struct Store {
        /// Newest first.
        var connections: () async throws -> [Connection]
        var suggestions: () async throws -> [UUID]
        var usualPhotoAnswer: () async throws -> Bool?
        var setUsualPhotoAnswer: (Bool) async throws -> Void
    }

    /// What the page holds, as far as who sees it is concerned.
    struct Moment: Equatable {
        var hasPhoto = false
        var hasVoice = false
        var name = ""
        var words = ""

        var hasName: Bool { !name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
        var hasWords: Bool { !words.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
    }

    private(set) var pick = FacePick.me
    let photo = PhotoAnswer()
    /// Kept up to date by the page.
    var moment = Moment()

    /// Nil until read, and when that failed.
    private(set) var connections: [Connection]?
    private(set) var peopleFailed = false
    /// Someone picked is no longer a connection and left the pick. Said until
    /// the next change.
    private(set) var lostSomeone = false

    /// The server's order; nil until read, and when that failed.
    private var serverSuggestions: [UUID]?
    private let store: Store
    private let logger = Logger(subsystem: "app.pbbls.ios", category: "audience-choice")

    init(store: Store) {
        self.store = store
    }

    // MARK: What stands

    var suggestions: [UUID] {
        FaceRules.suggestions(server: serverSuggestions, connections: connections?.map(\.id) ?? [])
    }

    var faces: [Face] {
        FaceRules.faces(pick: pick, connections: connections?.map(\.id), suggested: suggestions)
    }

    var words: ShareWords { words(for: pick) }

    /// The photo question applies: there is one, and someone else would see it.
    var asksPhoto: Bool { moment.hasPhoto && pick.level.canCarryPhoto }

    /// The question can be answered, and waits for it.
    var photoIsDue: Bool { asksPhoto && !photo.isLoading && photo.value == nil }

    /// Nothing left to answer before the button.
    var isAnswered: Bool { !asksPhoto || photo.value != nil }

    /// Shared, but with nothing in it for anyone else to see (F10). Not said
    /// while the photo question is open.
    var nothingToShow: Bool {
        guard pick.level != .secret, !moment.hasName, !moment.hasWords else { return false }
        return !asksPhoto || photo.value == false
    }

    var isReady: Bool { isAnswered && !nothingToShow }

    var sharing: MomentSharing {
        MomentSharing(level: pick.level, connectionIds: Set(pick.people),
                      photosShared: asksPhoto && photo.value == true)
    }

    /// The words of a sharing that did not go through, in the order picked.
    func words(for sharing: MomentSharing) -> ShareWords {
        words(for: FacePick(level: sharing.level, people: pick.people.filter(sharing.connectionIds.contains)))
    }

    private func words(for pick: FacePick) -> ShareWords {
        ShareWords(pick: pick, names: names(of: pick.people))
    }

    /// Names in the ids' order. Someone not known is left out.
    func names(of ids: [UUID]) -> [String] {
        ids.compactMap { id in connections?.first { $0.id == id }?.displayName }
    }

    // MARK: What is said
    // swiftlint:disable line_length

    /// Why the button waits (F10), in orange.
    var blockedReason: String? {
        guard nothingToShow else { return nil }
        guard moment.hasVoice else {
            return moment.hasPhoto
                ? String(localized: "Nothing would show: this moment has no name or description, and its photo stays private.")
                : String(localized: "Nothing would show: this moment has no name or description.")
        }
        if case .one(let name) = words {
            return String(localized: "\(name) won't hear your voice. Without a name or words, there would be nothing to see.")
        }
        return String(localized: "Nobody will hear your voice. Without a name or words, there would be nothing to see.")
    }

    /// Worth knowing before the button, and no reason to wait.
    var hint: String? {
        if lostSomeone { return String(localized: "Someone you picked is no longer a connection.") }
        guard moment.hasVoice, moment.hasName, !moment.hasWords, !moment.hasPhoto,
              case .one(let name) = words else { return nil }
        return String(localized: "\(name) will see the name and date. Not your voice.")
    }

    // swiftlint:enable line_length
    // MARK: Changes

    func tap(_ person: UUID) {
        pick = pick.tapping(person: person)
        lostSomeone = false
    }

    func choose(_ level: MomentAudience) {
        pick = pick.choosing(level)
        lostSomeone = false
    }

    // MARK: Reads and the write

    func load() async {
        async let answer: Void = photo.load(store.usualPhotoAnswer)
        // Together, so the row is not drawn twice in two orders.
        async let suggested = suggestionsOrNil()
        let read = await readConnections()
        serverSuggestions = await suggested
        apply(read)
        await answer
    }

    /// Again, for the list of people: after a failure, or an invite.
    func loadPeople() async {
        apply(await readConnections())
    }

    /// The server refused a sharing. `gone` are known to be connections no more:
    /// they leave at once, and the people are read again. The page says who
    /// left, so the row does not.
    func refused(without gone: Set<UUID>) async {
        if let connections { apply(connections.filter { !gone.contains($0.id) }) }
        lostSomeone = false
        await loadPeople()
        lostSomeone = false
    }

    /// The page says who left, so the row does not.
    func lossIsSaid() { lostSomeone = false }

    /// The first answer becomes the usual one, once the moment is shared with it.
    /// Best effort, so nobody waits for it, and it outlives the page.
    @discardableResult
    func rememberPhotoAnswer() -> Task<Void, Never>? {
        guard asksPhoto else { return nil }
        return Task { [photo, store] in await photo.remember(store.setUsualPhotoAnswer) }
    }

    private func suggestionsOrNil() async -> [UUID]? {
        do {
            return try await store.suggestions()
        } catch {
            logger.error("sharing_suggestions failed: \(error.localizedDescription, privacy: .private)")
            return nil
        }
    }

    private func readConnections() async -> [Connection]? {
        do {
            return try await store.connections()
        } catch {
            logger.error("connections for a moment failed: \(error.localizedDescription, privacy: .private)")
            return nil
        }
    }

    private func apply(_ read: [Connection]?) {
        peopleFailed = read == nil
        // A read that failed takes nobody off.
        guard let read else { return }
        connections = read
        let known = pick.people.filter { id in read.contains { $0.id == id } }
        guard known != pick.people else { return }
        lostSomeone = true
        pick = known.isEmpty ? .me : FacePick(level: .people, people: known)
    }
}
