import Foundation
import Supabase

/// Storage's "that object already exists" answer. Every media path is a UUID
/// that one photo or one recording ever writes, so it means an earlier attempt
/// landed and its answer was lost: the file is there.
enum StorageDuplicate {
    /// Storage replies `{"statusCode":"409","error":"Duplicate","message":"The
    /// resource already exists"}`, with HTTP status 409 or, on older servers,
    /// 400 (the library then throws a decoded `StorageError`); a body it cannot
    /// decode surfaces as an `HTTPError` carrying the response.
    static func isAlreadyExists(_ error: Error) -> Bool {
        if let error = error as? StorageError {
            return error.statusCode == "409" || error.error?.lowercased() == "duplicate"
        }
        if let error = error as? HTTPError { return error.response.statusCode == 409 }
        return false
    }

    /// Runs one upload; a file already there counts as uploaded.
    static func countingAsUploaded(_ upload: () async throws -> Void) async throws {
        do {
            try await upload()
        } catch where isAlreadyExists(error) {
            return
        }
    }
}
