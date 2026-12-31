import Foundation
import Supabase
import Testing
@testable import Pebbles

@Suite("SupabaseService auth state")
@MainActor
struct SupabaseServiceTests {
    @Test("Service initializes with no session and initializing true")
    func initialStateIsInitializingWithNoSession() {
        let service = SupabaseService()
        #expect(service.session == nil)
        #expect(service.isInitializing == true)
    }

    // A nil session once initialization is over is what runs `SignedOutPurge`,
    // which deletes the unsaved entries. These pin when that may happen.

    @Test("Offline with an expired access token stays signed in", .timeLimit(.minutes(1)))
    func expiredSessionOfflineStaysSignedIn() async throws {
        let userId = UUID()
        let storage = try InMemoryAuthStorage(expiredSessionFor: userId)
        let service = SupabaseService(authStorage: storage, urlSession: .stubbed(by: OfflineURLProtocol.self))
        let observing = Task { await service.start() }
        defer { observing.cancel() }

        try await until { !service.isInitializing }
        #expect(service.session?.user.id == userId)

        // The refresh fails for want of a network, and that changes nothing.
        await #expect(throws: (any Error).self) { try await service.client.auth.session }
        #expect(service.session?.user.id == userId)
        #expect(!storage.isEmpty)
    }

    @Test("A session the server has revoked signs out", .timeLimit(.minutes(1)))
    func revokedSessionSignsOut() async throws {
        let storage = try InMemoryAuthStorage(expiredSessionFor: UUID())
        let service = SupabaseService(authStorage: storage, urlSession: .stubbed(by: RevokedURLProtocol.self))
        let observing = Task { await service.start() }
        defer { observing.cancel() }

        try await until { !service.isInitializing && service.session == nil }
        #expect(storage.isEmpty)
    }

    @Test("No stored session reads as signed out", .timeLimit(.minutes(1)))
    func noStoredSessionIsSignedOut() async throws {
        let service = SupabaseService(
            authStorage: InMemoryAuthStorage(), urlSession: .stubbed(by: OfflineURLProtocol.self))
        let observing = Task { await service.start() }
        defer { observing.cancel() }

        try await until { !service.isInitializing }
        #expect(service.session == nil)
    }

    @Test("Signing out offline with an expired token still signs out", .timeLimit(.minutes(1)))
    func signOutOfflineSignsOut() async throws {
        let storage = try InMemoryAuthStorage(expiredSessionFor: UUID())
        let service = SupabaseService(authStorage: storage, urlSession: .stubbed(by: OfflineURLProtocol.self))
        let observing = Task { await service.start() }
        defer { observing.cancel() }
        try await until { !service.isInitializing }

        await service.signOut()

        try await until { service.session == nil }
        #expect(storage.isEmpty)
    }
}

/// Stands in for the Keychain, so a test never reads or writes the app's session.
private final class InMemoryAuthStorage: AuthLocalStorage, @unchecked Sendable {
    private let lock = NSLock()
    private var values: [String: Data] = [:]

    var isEmpty: Bool { lock.withLock { values.isEmpty } }

    init() {}

    /// Holds, under the SDK's default key, a session whose access token ran out an hour ago.
    init(expiredSessionFor userId: UUID) throws {
        let expired = Date().addingTimeInterval(-3600)
        let session = Session(
            accessToken: "expired-access-token",
            tokenType: "bearer",
            expiresIn: 3600,
            expiresAt: expired.timeIntervalSince1970,
            refreshToken: "refresh-token",
            user: User(
                id: userId, appMetadata: [:], userMetadata: [:], aud: "authenticated",
                createdAt: expired, updatedAt: expired)
        )
        let project = try #require(AppEnvironment.supabaseURL.host()?.split(separator: ".").first)
        values["sb-\(project)-auth-token"] = try JSONEncoder().encode(session)
    }

    func store(key: String, value: Data) throws { lock.withLock { values[key] = value } }
    func retrieve(key: String) throws -> Data? { lock.withLock { values[key] } }
    func remove(key: String) throws { lock.withLock { values[key] = nil } }
}

private extension URLSession {
    static func stubbed(by stub: URLProtocol.Type) -> URLSession {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.protocolClasses = [stub]
        return URLSession(configuration: configuration)
    }
}

/// Every request fails as it does with no network.
private final class OfflineURLProtocol: URLProtocol {
    override static func canInit(with request: URLRequest) -> Bool { true }
    override static func canonicalRequest(for request: URLRequest) -> URLRequest { request }
    override func stopLoading() {}
    override func startLoading() {
        client?.urlProtocol(self, didFailWithError: URLError(.notConnectedToInternet))
    }
}

/// GoTrue's answer to a refresh token whose session is gone.
private final class RevokedURLProtocol: URLProtocol {
    override static func canInit(with request: URLRequest) -> Bool { true }
    override static func canonicalRequest(for request: URLRequest) -> URLRequest { request }
    override func stopLoading() {}
    override func startLoading() {
        guard let url = request.url,
              let response = HTTPURLResponse(
                url: url, statusCode: 400, httpVersion: "HTTP/1.1",
                headerFields: [
                    "Content-Type": "application/json",
                    "X-Supabase-Api-Version": "2024-01-01"
                ])
        else {
            client?.urlProtocol(self, didFailWithError: URLError(.badURL))
            return
        }
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        let body = #"{"code":"refresh_token_not_found","message":"Invalid Refresh Token"}"#
        client?.urlProtocol(self, didLoad: Data(body.utf8))
        client?.urlProtocolDidFinishLoading(self)
    }
}
