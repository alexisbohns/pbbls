import Foundation
import Supabase
import os

/// Minimal signing surface the cache depends on. `PebbleSnapRepository`
/// is the live conformance; tests inject a fake.
@MainActor
protocol SignedURLProviding {
    func signedURLs(storagePrefix: String) async throws
        -> PebbleSnapRepository.SignedURLs
}

/// Abstraction over snap Storage + RPC operations so callers (notably
/// `SnapUploadCoordinator`) can be unit-tested with a fake. The live
/// conformance is `PebbleSnapRepository`.
@MainActor
protocol PebbleSnapRepositoryProtocol {
    func uploadProcessed(_ processed: ProcessedImage, snapId: UUID, userId: UUID) async throws
    @discardableResult
    func discardUnused(snapId: UUID, userId: UUID) async -> DiscardOutcome
    func deleteFiles(storagePrefix: String) async
}

/// Storage operations for `pebbles-media`. Stateless except for the injected
/// `SupabaseClient`. Errors propagate; callers decide whether to retry, surface
/// to the user, or fire-and-forget.
@MainActor
struct PebbleSnapRepository: PebbleSnapRepositoryProtocol, SignedURLProviding {

    nonisolated static let bucketId = "pebbles-media"
    private static let signedUrlTTL: Int = 3600    // 1 h
    private static let logger = Logger(subsystem: "app.pbbls.ios", category: "snap-repo")

    let client: SupabaseClient

    /// Upload original + thumb in parallel. The two `Data` blobs come from
    /// `ImagePipeline.process`.
    func uploadProcessed(
        _ processed: ProcessedImage,
        snapId: UUID,
        userId: UUID
    ) async throws {
        let bucket = client.storage.from(Self.bucketId)
        let options = FileOptions(contentType: "image/jpeg")
        try await Self.store(processed, under: Self.storagePrefix(userId: userId, snapId: snapId)) { path, data in
            _ = try await bucket.upload(path, data: data, options: options)
        }
    }

    /// Returns once each of the two files is uploaded or already there, from an
    /// attempt whose answer was lost (F5); throws if either is neither. A
    /// duplicate never cuts the other file's answer short.
    nonisolated static func store(
        _ processed: ProcessedImage,
        under prefix: String,
        upload: @escaping @Sendable (String, Data) async throws -> Void
    ) async throws {
        async let original: Void = StorageDuplicate.countingAsUploaded {
            try await upload("\(prefix)/original.jpg", processed.original)
        }
        async let thumb: Void = StorageDuplicate.countingAsUploaded {
            try await upload("\(prefix)/thumb.jpg", processed.thumb)
        }
        _ = try await (original, thumb)
    }

    /// Deletes a photo nobody saved, once a read shows no row uses it (F5): its
    /// save may have landed and only the answer been lost. Never throws; when
    /// it cannot tell, the files stay for the orphan sweep.
    @discardableResult
    func discardUnused(snapId: UUID, userId: UUID) async -> DiscardOutcome {
        let prefix = Self.storagePrefix(userId: userId, snapId: snapId)
        return await DiscardOutcome.discard(
            isUsed: { try await MomentsService(client: client).momentOfSnap(snapId) != nil },
            remove: {
                _ = try await client.storage.from(Self.bucketId)
                    .remove(paths: ["\(prefix)/original.jpg", "\(prefix)/thumb.jpg"])
            })
    }

    /// Best-effort cleanup variant for callers that already have the
    /// `storage_path` string (a `delete_moment` result, or a photo detached in
    /// Edit moment).
    func deleteFiles(storagePrefix prefix: String) async {
        let originalPath = "\(prefix)/original.jpg"
        let thumbPath    = "\(prefix)/thumb.jpg"
        do {
            _ = try await client.storage.from(Self.bucketId)
                .remove(paths: [originalPath, thumbPath])
        } catch {
            Self.logger.error(
                "snap delete failed for prefix \(prefix, privacy: .public): \(error.localizedDescription, privacy: .private)"
            )
        }
    }

    /// One round-trip for both URLs of a snap. Caller is responsible for
    /// caching by `snapId` until expiry.
    struct SignedURLs {
        let original: URL
        let thumb: URL
    }

    func signedURLs(snapId: UUID, userId: UUID) async throws -> SignedURLs {
        try await signedURLs(storagePrefix: Self.storagePrefix(userId: userId, snapId: snapId))
    }

    /// Build the canonical storage prefix for a snap: `{user_id}/{snap_id}`,
    /// both lowercased so the path matches Postgres `auth.uid()::text` for
    /// the bucket RLS policy.
    private static func storagePrefix(userId: UUID, snapId: UUID) -> String {
        "\(userId.uuidString.lowercased())/\(snapId.uuidString.lowercased())"
    }

    /// Read-path overload: caller already has the `storage_path` string from
    /// `public.snaps.storage_path` and doesn't need to know the snap/user IDs.
    func signedURLs(storagePrefix prefix: String) async throws -> SignedURLs {
        let originalPath = "\(prefix)/original.jpg"
        let thumbPath    = "\(prefix)/thumb.jpg"
        let signed = try await client.storage.from(Self.bucketId)
            .createSignedURLs(paths: [originalPath, thumbPath], expiresIn: Self.signedUrlTTL)
        guard signed.count == 2 else { throw URLError(.badServerResponse) }
        return SignedURLs(original: signed[0], thumb: signed[1])
    }
}
