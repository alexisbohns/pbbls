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

/// Why a voice file was refused before any network call.
enum VoiceUploadError: Error, Equatable {
    case emptyFile
    case fileTooLarge(byteCount: Int)
    /// Storage already holds an object at this path. The path is a UUID only
    /// one attachment ever writes, so this means an earlier attempt landed and
    /// its response was lost: the file is there.
    case alreadyExists
}

/// Storage operations for `pebbles-voice`. Stateless except for the injected
/// `SupabaseClient`. Errors propagate; callers decide whether to retry, surface
/// to the user, or fire-and-forget.
@MainActor
struct PebbleVoiceRepository: PebbleVoiceRepositoryProtocol {

    private static let bucketId = "pebbles-voice"
    /// What the bucket's `allowed_mime_types` accepts.
    nonisolated static let contentType = "audio/mp4"
    /// The bucket's `file_size_limit`.
    nonisolated static let maxBytes = 1_048_576
    private static let signedUrlTTL: Int = 3600    // 1 h
    private static let logger = Logger(subsystem: "app.pbbls.ios", category: "voice-repo")

    let client: SupabaseClient

    /// Upload the recorded file at `{user}/{voice}/voice.m4a`. Never an upsert:
    /// the bucket has no update policy, so a retry that finds the object there
    /// already is a conflict the caller decides about. A missing, empty or
    /// oversize file throws before or instead of a successful upload.
    func upload(fileURL: URL, voiceId: UUID, userId: UUID) async throws {
        let data = try await Task.detached { try Data(contentsOf: fileURL) }.value
        try Self.validate(byteCount: data.count)
        let path = VoicePath.make(userId: userId, voiceId: voiceId)
        // `data:`, not `fileURL:`: the library ignores `contentType` for a URL
        // and derives the part's type from the extension (`audio/x-m4a` for
        // .m4a), which the bucket's `audio/mp4` allow-list rejects.
        do {
            _ = try await client.storage.from(Self.bucketId).upload(
                path,
                data: data,
                options: FileOptions(contentType: Self.contentType, upsert: false)
            )
        } catch where Self.isAlreadyExists(error) {
            throw VoiceUploadError.alreadyExists
        }
    }

    /// Whether `error` is Storage's duplicate-object answer. Storage replies
    /// `{"statusCode":"409","error":"Duplicate","message":"The resource
    /// already exists"}`, with HTTP status 409 or, on older servers, 400 (the
    /// library then throws a decoded `StorageError`); a body it cannot decode
    /// surfaces as an `HTTPError` carrying the response.
    nonisolated static func isAlreadyExists(_ error: Error) -> Bool {
        if let error = error as? StorageError {
            return error.statusCode == "409" || error.error?.lowercased() == "duplicate"
        }
        if let error = error as? HTTPError { return error.response.statusCode == 409 }
        return false
    }

    /// Refuses what the bucket would: an empty file, or one over the size cap.
    nonisolated static func validate(byteCount: Int) throws {
        guard byteCount > 0 else { throw VoiceUploadError.emptyFile }
        guard byteCount <= maxBytes else { throw VoiceUploadError.fileTooLarge(byteCount: byteCount) }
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
