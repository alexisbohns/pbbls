import Foundation

/// The share-by-link URL of a public moment (M51), by its pebble's id or its own. Canonical host, matching
/// the invite-link convention (Connection.swift) — the uuid is the capability,
/// lowercased to match how the web app prints ids.
enum SharedPebbleLink {
    static func url(for id: UUID) -> URL {
        URL(string: "https://www.pbbls.app/p/\(id.uuidString.lowercased())")!
    }
}
