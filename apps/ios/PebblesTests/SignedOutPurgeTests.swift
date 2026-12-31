import Foundation
import Testing
@testable import Pebbles

/// On a shared or handed-over phone, whatever survives a sign-out is served to
/// the next account. These pin that the purge leaves nothing of the previous
/// user in any store it owns.
@Suite("SignedOutPurge")
@MainActor
struct SignedOutPurgeTests {

    private struct Fixture {
        let purge: SignedOutPurge
        let completeDrafts: CompleteDraftStore
        let completeDraftsDirectory: URL
        let captureDrafts: CaptureDraftStore
        let refs: ReferenceDataService
        let stats: PathStatsService
        let urlCache: URLCache
        let wrapCache: WrapDiskCache
        let stones: StonePictureStore
        let cloth: ClothPictures
        let keptCloth: ClothPictureStore
    }

    private let owner = UUID()
    private let sleeper = ManualSleep()

    private func makeFixture() -> Fixture {
        let supabase = SupabaseService()
        let completeDraftsDirectory = FileManager.default.temporaryDirectory
            .appendingPathComponent("signed-out-purge-drafts-\(UUID().uuidString)")
        let completeDrafts = CompleteDraftStore(directory: completeDraftsDirectory)
        let refs = ReferenceDataService(client: supabase.client)
        let stats = PathStatsService(supabase: supabase)
        // Memory-only, so the test never touches the app's real disk cache.
        let urlCache = URLCache(memoryCapacity: 1_000_000, diskCapacity: 0)
        let wrapCache = WrapDiskCache(root: FileManager.default.temporaryDirectory
            .appendingPathComponent("signed-out-purge-wraps-\(UUID().uuidString)"))
        let captureDrafts = CaptureDraftStore(directory: FileManager.default.temporaryDirectory
            .appendingPathComponent("signed-out-purge-capture-\(UUID().uuidString)"))
        let stones = StonePictureStore(root: StoneSamples.folder(), version: "test.1")
        let stonePictures = StonePictures(open: { throw StoneEngineError.unavailable }, store: stones)
        let keptCloth = ClothPictureStore(root: ClothSamples.folder(), version: "test.1")
        let cloth = ClothPictures(
            open: { FakeClothPainter() }, store: keptCloth, sleep: { [sleeper] in try await sleeper.sleep($0) })
        let pendingShares = PendingShares()
        let defaults = UserDefaults(suiteName: "signed-out-purge-\(UUID())") ?? .standard
        let purge = SignedOutPurge(
            completeDrafts: completeDrafts,
            captureDrafts: captureDrafts,
            refs: refs,
            stats: stats,
            snapURLs: SnapURLCache(provider: FakeSignedURLProvider(), now: { Date() }),
            urlCache: urlCache,
            wrapCache: wrapCache,
            stonePictures: stonePictures,
            clothPictures: cloth,
            pendingShares: pendingShares,
            linkDeclines: LinkDeclineStore(defaults: defaults)
        )
        return Fixture(
            purge: purge,
            completeDrafts: completeDrafts, completeDraftsDirectory: completeDraftsDirectory,
            captureDrafts: captureDrafts, refs: refs, stats: stats, urlCache: urlCache, wrapCache: wrapCache,
            stones: stones, cloth: cloth, keptCloth: keptCloth
        )
    }

    @Test("A sharing that did not go through, with its names, is forgotten")
    func forgetsPendingShares() {
        let fixture = makeFixture(), moment = UUID()
        fixture.purge.pendingShares.set(
            .init(sharing: MomentSharing(level: .people, connectionIds: [UUID()]), failure: .refused, names: ["Léa"]),
            for: moment)

        fixture.purge.run()

        #expect(fixture.purge.pendingShares.pending(for: moment) == nil)
    }

    @Test("The links someone said No to are forgotten, for every account, and nothing else")
    func forgetsLinkDeclines() {
        let fixture = makeFixture(), soul = UUID(), connection = UUID(), other = UUID()
        let declines = fixture.purge.linkDeclines
        declines.defaults.set("dark", forKey: "theme")
        for account in [owner, other] { declines.decline(soul, connection, ownerId: account) }
        #expect(declines.isDeclined(soul, connection, ownerId: owner))

        fixture.purge.run()

        for account in [owner, other] { #expect(!declines.isDeclined(soul, connection, ownerId: account)) }
        #expect(declines.defaults.string(forKey: "theme") == "dark")
    }

    @Test("The kept stones are deleted from disk")
    func clearsKeptStones() async throws {
        let fixture = makeFixture()
        await fixture.stones.write(try StoneSamples.picture(), for: StoneSamples.job(), epoch: fixture.stones.epoch)
        #expect(FileManager.default.fileExists(atPath: fixture.stones.root.path))

        fixture.purge.run()

        #expect(!FileManager.default.fileExists(atPath: fixture.stones.root.path))
    }

    @Test("The cloth, which bears people's names, is forgotten in memory and on disk")
    func forgetsCloth() async throws {
        let fixture = makeFixture()
        #expect(await fixture.cloth.picture(ClothSamples.job()) != nil)
        try await until { fixture.cloth.isIdle }
        #expect(FileManager.default.fileExists(atPath: fixture.keptCloth.root.path))

        fixture.purge.run()

        #expect(fixture.cloth.look(ClothSamples.job()) == nil)
        // A screen still closing asks for it again.
        #expect(await fixture.cloth.picture(ClothSamples.job()) == nil)
        #expect(!FileManager.default.fileExists(atPath: fixture.keptCloth.root.path))
    }

    @Test("The Path's kept wraps are deleted from disk, for every owner")
    func clearsKeptWraps() {
        let fixture = makeFixture()
        fixture.wrapCache.write(Data("{}".utf8), page: "strip", owner: owner.uuidString, zone: "Europe/Paris")
        fixture.wrapCache.write(Data("{}".utf8), page: "strip", owner: "someone-else", zone: "Europe/Paris")
        #expect(fixture.wrapCache.read("strip", owner: owner.uuidString, zone: "Europe/Paris") != nil)

        fixture.purge.run()

        #expect(fixture.wrapCache.read("strip", owner: owner.uuidString, zone: "Europe/Paris") == nil)
        #expect(!FileManager.default.fileExists(atPath: fixture.wrapCache.root.path))
    }

    @Test("Half-finished Complete flows are deleted from disk")
    func clearsCompleteDrafts() {
        let fixture = makeFixture()
        defer { try? FileManager.default.removeItem(at: fixture.completeDraftsDirectory) }
        let moment = UUID()
        var draft = CompleteDraft()
        draft.valence = .highlightSmall
        draft.emotionId = UUID()
        fixture.completeDrafts.save(draft, momentId: moment, ownerId: owner)
        #expect(fixture.completeDrafts.load(momentId: moment, ownerId: owner) == draft)

        fixture.purge.run()

        #expect(fixture.completeDrafts.load(momentId: moment, ownerId: owner) == nil)
        #expect(!FileManager.default.fileExists(atPath: fixture.completeDraftsDirectory.path))
    }

    @Test("Unsaved moment pages are deleted from disk, for every owner")
    func clearsCaptureDrafts() {
        let fixture = makeFixture()
        let other = UUID()
        var draft = CaptureDraft()
        draft.name = "Coffee"
        fixture.captureDrafts.save(.init(draft: draft, hasEditedDate: false, snap: nil), ownerId: owner)
        draft.description = "A few words"
        fixture.captureDrafts.save(.init(draft: draft, hasEditedDate: true, snap: nil), ownerId: other)
        fixture.captureDrafts.save(.init(draft: draft, hasEditedDate: false), ownerId: owner, .shot(UUID()))
        #expect(fixture.captureDrafts.load(ownerId: owner)?.draft.name == "Coffee")
        #expect(fixture.captureDrafts.load(ownerId: other)?.hasEditedDate == true)

        fixture.purge.run()

        #expect(fixture.captureDrafts.next(ownerId: owner) == nil)
        #expect(fixture.captureDrafts.next(ownerId: other) == nil)
    }

    @Test("Souls and collections are forgotten, shared domains are kept")
    func resetsReferenceData() {
        let fixture = makeFixture()
        let collection = PebbleCollection(id: UUID(), name: "Therapy")
        fixture.refs.replace(domains: [], souls: [], collections: [collection])
        #expect(fixture.refs.hasLoaded)

        fixture.purge.run()

        #expect(fixture.refs.souls.isEmpty)
        #expect(fixture.refs.collections.isEmpty)
        // A composer opened by the next user must wait for their own lists.
        #expect(!fixture.refs.hasLoaded)
    }

    @Test("Path stats are forgotten and reload for the next user")
    func resetsStats() {
        let fixture = makeFixture()
        fixture.stats.karma = 42
        fixture.stats.pebbles = 7
        fixture.stats.daysPracticed = 3
        fixture.stats.assiduity = [true, false]

        fixture.purge.run()

        #expect(fixture.stats.karma == nil)
        #expect(fixture.stats.pebbles == nil)
        #expect(fixture.stats.daysPracticed == nil)
        #expect(fixture.stats.assiduity == nil)
        #expect(!fixture.stats.hasLoaded)
    }

    @Test("Cached photo responses are removed")
    func clearsURLCache() throws {
        let fixture = makeFixture()
        let url = try #require(URL(string: "https://example.com/storage/v1/object/sign/snaps/a.jpg"))
        let request = URLRequest(url: url)
        let response = try #require(HTTPURLResponse(
            url: url, statusCode: 200, httpVersion: "HTTP/1.1", headerFields: nil
        ))
        fixture.urlCache.storeCachedResponse(
            CachedURLResponse(response: response, data: Data("jpeg".utf8)), for: request
        )
        #expect(fixture.urlCache.cachedResponse(for: request) != nil)

        fixture.purge.run()

        #expect(fixture.urlCache.cachedResponse(for: request) == nil)
    }
}
