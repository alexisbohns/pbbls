import Foundation

/// A moment's voice note as `v_moments_full.voice` carries it (#1728):
/// `{id, storage_path, duration_ms}`, or JSON null when the moment has none.
struct VoiceNote: Decodable, Equatable, Hashable {
    let id: UUID
    let storagePath: String
    let durationMs: Int

    private enum CodingKeys: String, CodingKey {
        case id
        case storagePath = "storage_path"
        case durationMs = "duration_ms"
    }
}
