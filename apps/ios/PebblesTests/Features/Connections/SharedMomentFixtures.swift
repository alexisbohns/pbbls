import Foundation
@testable import Pebbles

/// `list_shared_moments` as the live project answered on 2026-12-24, captured
/// with throwaway accounts: a named share with its photo, a moment with no name
/// whose photo stays private, and one with no description.
enum SharedMomentFixtures {
    static let captured = Data(#"""
[{"id": "767f209a-b3a8-47e4-8362-6b08750afe32", "name": "Coffee", "photos": [{"id": "73fefce2-1fe9-407b-b00e-2746f81ec0dd", "author": {"display_name": "Tom"}, "storage_path": "76a98aee-26b8-47c0-a9e1-01f0d2495474/73fefce2-1fe9-407b-b00e-2746f81ec0dd"}], "shared_as": "you", "description": "The first one outside since October.", "happened_at": "2026-12-20T09:12:00Z"}, {"id": "c4818cc0-1596-4e86-96d6-5e487b4d84ff", "name": null, "photos": [], "shared_as": "connections", "description": "No name, just words.", "happened_at": "2026-12-19T18:00:00Z"}, {"id": "5dabcb08-96a0-4ee0-8ae6-c247aec58ca8", "name": "No words", "photos": [], "shared_as": "public", "description": null, "happened_at": "2026-12-18T07:30:00Z"}]
"""#.utf8)

    /// The same shape with a second photo by someone who is not the owner. No
    /// client can add one yet, so it cannot be captured (spec A11).
    static let withGuestPhoto = Data(#"""
[{"id": "767f209a-b3a8-47e4-8362-6b08750afe32", "name": "Coffee", "photos": [{"id": "73fefce2-1fe9-407b-b00e-2746f81ec0dd", "author": {"display_name": "Tom"}, "storage_path": "76a98aee-26b8-47c0-a9e1-01f0d2495474/73fefce2-1fe9-407b-b00e-2746f81ec0dd"}, {"id": "2b1f6a4e-1c1f-4f39-9a52-0d6c0b8f7e11", "author": {"display_name": "Léa"}, "storage_path": "49d96986-592d-4cdc-baef-26170b66df79/2b1f6a4e-1c1f-4f39-9a52-0d6c0b8f7e11"}], "shared_as": "you", "description": null, "happened_at": "2026-12-20T09:12:00Z"}]
"""#.utf8)

    static func page(_ data: Data = captured) throws -> SharedMomentsPage {
        try JSONDecoder().decode(SharedMomentsPage.self, from: data)
    }

    static func connection(_ id: UUID = UUID(), name: String? = "Tom") -> Connection {
        Connection(connectionId: id, connectedAt: Date(timeIntervalSince1970: 1_790_000_000),
                   peer: ConnectionPeer(displayName: name, glyph: nil))
    }
}
