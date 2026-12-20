import Foundation

/// The held card as the scene keeps it (#1146 D7), under
/// `@SceneStorage("heldCard")` in `RootView`: which moment and the print under
/// way (E3). A relaunch after a background kill reopens the card at rest.
/// Decoding is tolerant: a `face` saved by a build that still turned the card
/// is ignored, a missing print is none, and data that is not a snapshot is no
/// card. New pattern, named in the E1c PR.
struct HeldCardSnapshot: Codable, Equatable {
    var momentId: UUID
    var printingFor: UUID?

    init(momentId: UUID, printingFor: UUID? = nil) {
        self.momentId = momentId
        self.printingFor = printingFor
    }

    private enum CodingKeys: String, CodingKey {
        case momentId, printingFor
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        momentId = try container.decode(UUID.self, forKey: .momentId)
        printingFor = (try? container.decodeIfPresent(UUID.self, forKey: .printingFor)) ?? nil
    }

    static func decoded(from data: Data) -> HeldCardSnapshot? {
        try? JSONDecoder().decode(HeldCardSnapshot.self, from: data)
    }

    var encoded: Data? {
        try? JSONEncoder().encode(self)
    }
}
