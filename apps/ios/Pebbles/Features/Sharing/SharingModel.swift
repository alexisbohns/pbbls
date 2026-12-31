import Foundation
import Observation
import os

/// What the sharing sheet reads and writes, injected so it is testable.
struct SharingStore {
    var connections: () async throws -> [Connection]
    var usualPhotoAnswer: () async throws -> Bool?
    var setAudience: (UUID, MomentSharing) async throws -> Void
    var setUsualPhotoAnswer: (Bool) async throws -> Void
}

extension SharingStore {
    @MainActor
    init(supabase: SupabaseService, connections: ConnectionsService) {
        let moments = MomentsService(client: supabase.client)
        self.init(
            connections: { try await connections.list() },
            usualPhotoAnswer: { try await moments.usualPhotoAnswer() },
            setAudience: { try await moments.setAudience(momentId: $0, sharing: $1) },
            setUsualPhotoAnswer: { answer in
                guard let userId = await supabase.session?.user.id else { return }
                try await moments.setUsualPhotoAnswer(answer, userId: userId)
            }
        )
    }
}

/// One moment's sharing while its sheet is up: the choice as it stands, then
/// one `set_moment_audience` call. Nothing is written before Save, and a failed
/// save keeps the choice so Save tries again.
@Observable
@MainActor
final class SharingModel: Identifiable {
    enum PeoplePhase: Equatable { case loading, loaded, failed }

    let momentId: UUID
    let hasPhoto: Bool
    let photo: PhotoAnswer
    private(set) var level: MomentAudience
    private(set) var selectedIds: Set<UUID>
    private(set) var connections: [Connection] = []
    private(set) var peoplePhase: PeoplePhase = .loading
    private(set) var isSaving = false
    private(set) var saveError: String?
    /// A save nobody answered, until one succeeds: who sees the moment is not known.
    private(set) var unanswered: MomentSharing?
    /// A save found the moment deleted.
    private(set) var isGone = false

    /// The moment has a name or a description: something to show without its photo.
    private let hasText: Bool
    private let saved: MomentSharing
    private let store: SharingStore
    private let logger = Logger(subsystem: "app.pbbls.ios", category: "sharing")

    /// `picked` joins the people chosen: "Show" on one of them led here for the photo.
    init(detail: MomentDetail, picked: UUID? = nil, store: SharingStore) {
        func isFilled(_ text: String?) -> Bool {
            !(text ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        }
        let sharing = detail.sharing ?? .onlyMe
        momentId = detail.id
        hasPhoto = !detail.snaps.isEmpty
        hasText = isFilled(detail.name) || isFilled(detail.description)
        saved = sharing
        // Never narrows a wider sharing.
        let start = [.secret, .people].contains(sharing.level) ? picked : nil
        level = start == nil ? sharing.level : .people
        selectedIds = start.map { sharing.connectionIds.union([$0]) } ?? sharing.connectionIds
        photo = PhotoAnswer(current: sharing.level.canCarryPhoto ? sharing.photosShared : nil)
        self.store = store
    }

    // MARK: What stands

    /// The photo question applies: the moment has one, and someone else can see it.
    var asksPhoto: Bool { hasPhoto && level.canCarryPhoto }

    /// `people` with nobody chosen yet: `MomentSharing` would read it as Only you.
    var needsPeople: Bool { level == .people && selectedIds.isEmpty }

    var choice: MomentSharing {
        MomentSharing(level: level, connectionIds: selectedIds, photosShared: asksPhoto && photo.value == true)
    }

    var canSave: Bool {
        // After a lost answer the server may hold another sharing than `saved`.
        !isSaving && !needsPeople && (!asksPhoto || photo.value != nil) && (choice != saved || unanswered != nil)
    }

    /// Shared, but with nothing in it for anyone else to see. Not said while
    /// the photo question is still open.
    var showsNothing: Bool {
        guard level != .secret, !hasText else { return false }
        return asksPhoto ? photo.value == false : true
    }

    var summary: String {
        var label = level.label
        label.locale = SpineStrings.appLocale
        return needsPeople ? String(localized: label) : choice.summary(connections: connections)
    }

    var selectedNames: String? {
        level == .people && !needsPeople && peoplePhase == .loaded ? summary : nil
    }

    // MARK: Changes

    func choose(_ level: MomentAudience) {
        self.level = level
        saveError = nil
    }

    func toggle(_ id: UUID) {
        if selectedIds.remove(id) == nil { selectedIds.insert(id) }
        saveError = nil
    }

    // MARK: Reads and the write

    func load() async {
        async let answer: Void = hasPhoto ? photo.load(store.usualPhotoAnswer) : ()
        await loadPeople()
        await answer
    }

    func loadPeople() async {
        if peoplePhase == .failed { peoplePhase = .loading }
        do {
            connections = try await store.connections()
            // Someone removed since: the server would refuse the whole choice.
            selectedIds.formIntersection(connections.map(\.id))
            peoplePhase = .loaded
        } catch is CancellationError {
            return
        } catch {
            logger.error("connections for sharing failed: \(error.localizedDescription, privacy: .private)")
            peoplePhase = .failed
        }
    }

    /// The saved sharing, or nil when it failed: the moment then keeps the one it had.
    func save() async -> MomentSharing? {
        guard canSave else { return nil }
        isSaving = true
        saveError = nil
        defer { isSaving = false }
        let choice = choice
        do {
            try await store.setAudience(momentId, choice)
        } catch {
            logger.error("set_moment_audience failed: \(error.localizedDescription, privacy: .private)")
            if WriteFailure(error) == .unanswered { unanswered = choice }
            isGone = WriteFailure(error) == .refused(.momentNotFound)
            saveError = Self.message(for: error.localizedDescription, isUnsure: unanswered != nil)
            if error.localizedDescription.contains("connection_not_found") { await loadPeople() }
            return nil
        }
        unanswered = nil
        if asksPhoto { await photo.remember(store.setUsualPhotoAnswer) }
        return choice
    }

    /// `isUnsure`: a save was not answered, so nobody knows that nothing changed.
    nonisolated static func message(for raw: String, isUnsure: Bool = false) -> String {
        if raw.contains("connection_not_found") {
            // swiftlint:disable:next line_length
            return String(localized: "You are no longer connected with someone you picked. Check the list and save again.")
        }
        if raw.contains("moment_not_found") { return MomentWriteError.momentNotFound.userMessage }
        if isUnsure { return unansweredShareMessage }
        return String(localized: "Couldn't change who can see it. Nothing changed, try again.")
    }
}
