import Foundation

/// What making one moment's pebble asks of the server. Tests stand in for it.
@MainActor
struct PebbleServer {
    let moment: () async throws -> MomentDetail
    /// Who was there, by the moment's own list.
    let people: () async throws -> [MomentDetail.SoulRef]
    let setPeople: ([UUID]) async throws -> Void
    let complete: (CompletePebblePayload) async throws -> UUID
    let karma: (UUID) async throws -> Int
    let glyph: (UUID) async throws -> PebbleGlyph?
    /// Everyone the owner has now, read again; nil when that failed.
    let souls: () async -> [UUID]?
}

/// What the page behind the flow is told of a write of the moment's people.
@MainActor
struct PeopleListener {
    var sending: () -> Void = {}
    var saved: ([MomentDetail.SoulRef]) -> Void = { _ in }
    var unsure: () -> Void = {}
}

/// The server refused the sentence, or never answered.
struct SentenceFailure: Equatable {
    let message: String
    /// The moment is gone: nothing is left to try.
    var canRetry = true

    /// The pebble being edited was removed, or replaced, on another device.
    static let pebbleGone = SentenceFailure(String(localized: "This pebble no longer exists."), canRetry: false)

    private init(_ message: String, canRetry: Bool) {
        self.message = message
        self.canRetry = canRetry
    }

    init(_ error: Error) {
        switch WriteFailure(error) {
        case .refused(.momentNotFound):
            message = MomentWriteError.momentNotFound.userMessage
            canRetry = false
        case .refused(.notAuthenticated):
            message = MomentWriteError.notAuthenticated.userMessage
        case .refused(.collectionNotOwned):
            message = MomentWriteError.collectionNotOwned.userMessage
        case .refused:
            message = String(localized: "Couldn't save. Please try again.")
        case .unanswered:
            // The pebble may be there: this says no more than what is known.
            message = String(localized: "Something went wrong. Please try again.")
        }
    }
}

extension MomentDetail.Pebble {
    /// The pebble says everything `payload` asked for. What it does not carry was not asked.
    func holds(_ payload: CompletePebblePayload) -> Bool {
        payload.intensity.map { $0 == intensity } != false
            && payload.positiveness.map { $0 == positiveness } != false
            && payload.emotionIds.map { $0 == [emotion.id, secondaryEmotion?.id].compactMap { $0 } } != false
            && payload.domainIds.map { Set($0) == Set(domains.map(\.id)) } != false
            && payload.collectionIds.map { Set($0) == Set(collections.map(\.id)) } != false
    }
}
