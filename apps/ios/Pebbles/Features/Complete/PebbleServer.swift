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

    init(_ error: Error) {
        switch WriteFailure(error) {
        case .refused(.momentNotFound):
            message = MomentWriteError.momentNotFound.userMessage
            canRetry = false
        case .refused(.notAuthenticated):
            message = MomentWriteError.notAuthenticated.userMessage
        case .refused:
            message = String(localized: "Couldn't save. Please try again.")
        case .unanswered:
            // The pebble may be there: this says no more than what is known.
            message = String(localized: "Something went wrong. Please try again.")
        }
    }
}

extension MomentDetail.Pebble {
    /// The pebble says what `payload` asked for.
    func holds(_ payload: CompletePebblePayload) -> Bool {
        intensity == payload.intensity && positiveness == payload.positiveness
            && [emotion.id, secondaryEmotion?.id].compactMap { $0 } == payload.emotionIds
            && Set(domains.map(\.id)) == Set(payload.domainIds ?? [])
    }
}
