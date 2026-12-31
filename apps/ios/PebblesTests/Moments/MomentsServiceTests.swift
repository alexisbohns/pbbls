import Foundation
import Supabase
import Testing
@testable import Pebbles

@Suite("MomentsService pure helpers")
struct MomentsServiceTests {

    @Test("a collection list keeps only moments whose pebble is linked")
    func filtersByPebbleIds() throws {
        let all = try JSONDecoder().decode([MomentSummary].self, from: MomentFixtures.pathMoments)
        let legacyPebble = MomentFixtures.uuid("3eaf6c81-5074-4db1-82e9-4f5a6b7c8d9e")
        let kept = MomentsService.moments(all, carrying: [legacyPebble])
        #expect(kept.map(\.id) == [legacyPebble])
        // A moment id that is not a pebble id never matches.
        let byMomentId = MomentsService.moments(all, carrying: [all[0].id])
        #expect(byMomentId.isEmpty)
    }

    @Test("a person's list keeps their moments by moment id, bare ones included")
    func filtersByMomentIds() throws {
        let all = try JSONDecoder().decode([MomentSummary].self, from: MomentFixtures.pathMoments)
        let kept = MomentsService.moments(all, among: [all[0].id, all[1].id])
        #expect(kept.map(\.id) == [all[0].id, all[1].id])
        #expect(kept[1].pebble == nil)
        #expect(MomentsService.moments(all, among: []).isEmpty)
    }

    @Test("the opened page asks for who was there")
    func detailColumnsAskForSouls() {
        #expect(MomentsService.detailColumns.components(separatedBy: ", ").contains("souls"))
    }

    @Test("a JSON null resolver answer (or an empty body) is no glyph")
    func nullGlyph() throws {
        #expect(try MomentsService.decodeOptionalGlyph(Data("null".utf8)) == nil)
        #expect(try MomentsService.decodeOptionalGlyph(Data()) == nil)
        let glyph = Data(#"{"id":"4759c37c-68a6-46a6-b4fc-046bd0316752","name":null,"strokes":[],"view_box":"0 0 200 200","source":"domain"}"#.utf8)
        #expect(try MomentsService.decodeOptionalGlyph(glyph)?.source == .domain)
    }

    @Test("delete_moment's answer lists the storage prefixes to remove")
    func deleteMomentResult() throws {
        let json = Data(#"{"storage_paths": ["u/a", "u/b"]}"#.utf8)
        #expect(try JSONDecoder().decode(DeleteMomentResult.self, from: json).storagePaths == ["u/a", "u/b"])
        let none = Data(#"{"storage_paths": []}"#.utf8)
        #expect(try JSONDecoder().decode(DeleteMomentResult.self, from: none).storagePaths.isEmpty)
    }

    /// Nobody is signed in: row security would answer "no rows", which must
    /// never read as "no moment uses this photo" (F5).
    @Test("without a session, looking for a kept moment fails instead of finding none")
    func lookupsNeedASession() async throws {
        let client = SupabaseClient(
            supabaseURL: try #require(URL(string: "http://127.0.0.1:9")), supabaseKey: "none",
            options: .init(auth: .init(storage: NoSession())))
        let service = MomentsService(client: client)
        await #expect(throws: AuthError.self) { try await service.momentOfSnap(UUID()) }
        await #expect(throws: AuthError.self) { try await service.momentOfVoice(UUID()) }
        await #expect(throws: AuthError.self) {
            try await service.moments(named: "Coffee", at: .now, ownedBy: UUID())
        }
    }

    @Test("a kept moment is looked for among the caller's own, untouched ones, and the server does the sorting out")
    func lookupByNameRequest() async throws {
        let userId = UUID()
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [EmptyAnswers.self]
        let client = SupabaseClient(
            supabaseURL: try #require(URL(string: "http://kept-lookup.test")), supabaseKey: "none",
            options: .init(auth: .init(storage: SignedIn(userId: userId), autoRefreshToken: false),
                           global: .init(session: URLSession(configuration: config))))

        let rows = try await MomentsService(client: client).moments(
            named: "Swim + run", at: Date(timeIntervalSince1970: 1_798_704_000.7), ownedBy: userId)

        #expect(rows.isEmpty)
        let url = try #require(EmptyAnswers.urls.first { $0.path().hasSuffix("/v_moments_full") })
        let items = try #require(URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems)
        let filters = Dictionary(items.map { ($0.name, $0.value ?? "") }, uniquingKeysWith: { $0 + "|" + $1 })
        #expect(filters["user_id"]?.lowercased() == "eq.\(userId.uuidString.lowercased())")
        #expect(filters["name"] == "eq.Swim + run")
        #expect(filters["happened_at"] == "eq.2026-12-31T08:00:00Z")
        #expect(filters["audience"] == "eq.secret")
        #expect(filters["voice"] == "is.NULL")
        #expect(filters["pebble"] == "is.NULL")
        #expect(filters["order"]?.hasPrefix("created_at.desc") == true)
    }
}

private struct NoSession: AuthLocalStorage {
    func store(key: String, value: Data) throws {}
    func retrieve(key: String) throws -> Data? { nil }
    func remove(key: String) throws {}
}

/// A session that is good for an hour.
private struct SignedIn: AuthLocalStorage {
    let userId: UUID
    func store(key: String, value: Data) throws {}
    func retrieve(key: String) throws -> Data? {
        let user = User(id: userId, appMetadata: [:], userMetadata: [:], aud: "authenticated",
                        createdAt: .now, updatedAt: .now)
        return try JSONEncoder().encode(Session(
            accessToken: "token", tokenType: "bearer", expiresIn: 3_600,
            expiresAt: Date.now.addingTimeInterval(3_600).timeIntervalSince1970, refreshToken: "refresh", user: user))
    }
    func remove(key: String) throws {}
}

/// Answers every request with no rows, and remembers what was asked.
private final class EmptyAnswers: URLProtocol, @unchecked Sendable {
    private static let lock = NSLock()
    private nonisolated(unsafe) static var asked: [URL] = []

    static var urls: [URL] { lock.withLock { asked } }

    override static func canInit(with request: URLRequest) -> Bool { true }
    override static func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        guard let url = request.url, let response = HTTPURLResponse(
            url: url, statusCode: 200, httpVersion: nil, headerFields: ["Content-Type": "application/json"]
        ) else { return }
        Self.lock.withLock { Self.asked.append(url) }
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        client?.urlProtocol(self, didLoad: Data("[]".utf8))
        client?.urlProtocolDidFinishLoading(self)
    }

    override func stopLoading() {}
}
