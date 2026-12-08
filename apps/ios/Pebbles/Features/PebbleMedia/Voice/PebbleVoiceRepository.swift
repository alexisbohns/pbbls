import Foundation
import Supabase
import os

/// Abstraction over voice-note Storage operations so callers can be
/// unit-tested with a fake. The live conformance is `PebbleVoiceRepository`.
@MainActor
protocol PebbleVoiceRepositoryProtocol {
    func upload(fileURL: URL, voiceId: UUID, userId: UUID) async throws
    func deleteFile(storagePath: String) async          // best-effort, logs, never throws
    func signedURL(storagePath: String) async throws -> URL
}

/// The one place a voice object path is built: `{user_id}/{voice_id}/voice.m4a`,
/// both ids lowercased so the path matches Postgres `auth.uid()::text` for the
/// bucket policy and the check `save_moment` runs on `storage_path`.
enum VoicePath {
    static func make(userId: UUID, voiceId: UUID) -> String {
        "\(userId.uuidString.lowercased())/\(voiceId.uuidString.lowercased())/voice.m4a"
    }
}

/// Storage operations for `pebbles-voice`. Stateless except for the injected
/// `SupabaseClient`. Errors propagate; callers decide whether to retry, surface
/// to the user, or fire-and-forget.
@MainActor
struct PebbleVoiceRepository: PebbleVoiceRepositoryProtocol {

    private static let bucketId = "pebbles-voice"
    private static let signedUrlTTL: Int = 3600    // 1 h
    private static let logger = Logger(subsystem: "app.pbbls.ios", category: "voice-repo")

    let client: SupabaseClient

    /// Upload the recorded file at `{user}/{voice}/voice.m4a`. Never an upsert:
    /// the bucket has no update policy, so a retry that finds the object there
    /// already is a conflict the caller decides about.
    func upload(fileURL: URL, voiceId: UUID, userId: UUID) async throws {
        let path = VoicePath.make(userId: userId, voiceId: voiceId)
        _ = try await client.storage.from(Self.bucketId).upload(
            path,
            fileURL: fileURL,
            options: FileOptions(contentType: "audio/mp4", upsert: false)
        )
    }

    /// Best-effort cleanup of a voice note's file. Logs failures but does not
    /// throw — the orphan-sweep follow-up will catch any residue.
    func deleteFile(storagePath: String) async {
        do {
            _ = try await client.storage.from(Self.bucketId).remove(paths: [storagePath])
        } catch {
            let reason = error.localizedDescription
            Self.logger.error(
                "voice delete failed for \(storagePath, privacy: .public): \(reason, privacy: .private)"
            )
        }
    }

    /// Read-path: the `storage_path` string comes from `v_moments_full.voice`.
    /// Caller is responsible for caching until expiry.
    func signedURL(storagePath: String) async throws -> URL {
        try await client.storage.from(Self.bucketId)
            .createSignedURL(path: storagePath, expiresIn: Self.signedUrlTTL)
    }
}
