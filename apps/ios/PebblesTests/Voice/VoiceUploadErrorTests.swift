import Foundation
import Supabase
import Testing
@testable import Pebbles

/// How Storage's "that object already exists" answer is recognised (#1728), so
/// a retry after a lost response can count the upload as done.
@Suite("Voice upload duplicate detection")
struct VoiceUploadErrorTests {

    private func httpError(status: Int, body: String = "") throws -> HTTPError {
        let url = try #require(URL(string: "https://example.supabase.co/storage/v1/object/pebbles-voice/x"))
        let response = try #require(HTTPURLResponse(url: url, statusCode: status, httpVersion: nil, headerFields: nil))
        return HTTPError(data: Data(body.utf8), response: response)
    }

    @Test("the decoded 409 Duplicate body is a duplicate")
    func decodedDuplicate() {
        let error = StorageError(statusCode: "409", message: "The resource already exists", error: "Duplicate")
        #expect(StorageDuplicate.isAlreadyExists(error))
    }

    @Test("a 409 status code alone is a duplicate")
    func statusCodeOnly() {
        #expect(StorageDuplicate.isAlreadyExists(StorageError(statusCode: "409", message: "exists")))
    }

    @Test("the Duplicate error name alone is a duplicate, whatever the case")
    func errorNameOnly() {
        #expect(StorageDuplicate.isAlreadyExists(StorageError(message: "exists", error: "duplicate")))
    }

    @Test("an undecodable 409 response is a duplicate")
    func rawHTTPConflict() throws {
        #expect(StorageDuplicate.isAlreadyExists(try httpError(status: 409, body: "conflict")))
    }

    @Test("other Storage and transport errors are not duplicates")
    func otherErrors() throws {
        #expect(!StorageDuplicate.isAlreadyExists(
            StorageError(statusCode: "413", message: "too large", error: "Payload too large")
        ))
        #expect(!StorageDuplicate.isAlreadyExists(
            StorageError(statusCode: "403", message: "new row violates row-level security", error: "Unauthorized")
        ))
        #expect(!StorageDuplicate.isAlreadyExists(try httpError(status: 500)))
        #expect(!StorageDuplicate.isAlreadyExists(URLError(.timedOut)))
        #expect(!StorageDuplicate.isAlreadyExists(VoiceUploadError.emptyFile))
    }
}
