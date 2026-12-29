import CoreGraphics
import Foundation
import Metal
import Testing
@testable import Pebbles

@Suite("Cloth picture store")
struct ClothPictureStoreTests {
    private func files(_ store: ClothPictureStore, _ version: String = "a.1") throws -> [String] {
        try FileManager.default.contentsOfDirectory(atPath: store.root.appendingPathComponent(version).path)
            .filter { $0 != "index.json" }
    }

    /// Room for three sample pictures and a half.
    private func roomForThree() async throws -> Int {
        let store = ClothPictureStore(root: ClothSamples.folder(), version: "a.1")
        defer { store.clear() }
        await store.write(try StoneSamples.picture(), for: ClothSamples.job(), epoch: store.epoch)
        let name = try #require(try files(store).first)
        return try Data(contentsOf: store.root.appendingPathComponent("a.1/\(name)")).count * 7 / 2
    }

    @Test("a picture comes back with its transparency")
    func readsBackWhatItWrote() async throws {
        let store = ClothPictureStore(root: ClothSamples.folder(), version: "a.1")
        defer { store.clear() }
        let picture = try StoneSamples.picture()
        await store.write(picture, for: ClothSamples.job(), epoch: store.epoch)

        let kept = try #require(await store.read(ClothSamples.job()))

        #expect(kept.alphaInfo == .premultipliedLast)
        let (was, now) = (try ClothPixels(picture), try ClothPixels(kept))
        try #require(was.width == now.width && was.height == now.height)
        // Well inside each flat patch, and in what is clear.
        for (column, row) in [(8, 8), (24, 8), (16, 26)] {
            #expect(zip(was[column, row], now[column, row]).allSatisfy { abs($0 - $1) <= 4 })
        }
        #expect(await store.read(ClothSamples.job(2)) == nil)
    }

    @Test("past the limit, the picture used the longest ago goes", arguments: [false, true])
    func dropsTheLeastRecentlyUsed(reopened: Bool) async throws {
        let root = ClothSamples.folder()
        let limit = try await roomForThree()
        var store = ClothPictureStore(root: root, version: "a.1", limit: limit)
        defer { store.clear() }
        let picture = try StoneSamples.picture()
        for number in 1...3 { await store.write(picture, for: ClothSamples.job(number), epoch: store.epoch) }
        #expect(await store.read(ClothSamples.job(1)) != nil)
        if reopened {
            await store.settled()
            store = ClothPictureStore(root: root, version: "a.1", limit: limit)
        }

        await store.write(picture, for: ClothSamples.job(4), epoch: store.epoch)

        #expect(try files(store).count == 3)
        #expect(await store.read(ClothSamples.job(2)) == nil)
        for number in [1, 3, 4] { #expect(await store.read(ClothSamples.job(number)) != nil) }
    }

    @Test("an index that is broken, gone or behind is made again from the folder", arguments: ["{", nil, "{}"])
    func rebuildsABrokenIndex(left: String?) async throws {
        let root = ClothSamples.folder()
        let limit = try await roomForThree()
        let old = ClothPictureStore(root: root, version: "a.1", limit: limit)
        let picture = try StoneSamples.picture()
        for number in 1...3 { await old.write(picture, for: ClothSamples.job(number), epoch: old.epoch) }
        let index = root.appendingPathComponent("a.1/index.json")
        #expect(FileManager.default.fileExists(atPath: index.path))
        try FileManager.default.removeItem(at: index)
        if let left { try Data(left.utf8).write(to: index) }

        let store = ClothPictureStore(root: root, version: "a.1", limit: limit)
        defer { store.clear() }
        #expect(await store.read(ClothSamples.job(1)) != nil)
        await store.write(picture, for: ClothSamples.job(4), epoch: store.epoch)

        // The three were counted: one made room for the fourth, and not the one just read.
        #expect(try files(store).count == 3)
        #expect(await store.read(ClothSamples.job(1)) != nil)
        #expect(await store.read(ClothSamples.job(4)) != nil)
    }

    @Test("another version's pictures are never read, and go at the first write")
    func anotherVersionIsNeverRead() async throws {
        let root = ClothSamples.folder()
        let old = ClothPictureStore(root: root, version: "a.1")
        let new = ClothPictureStore(root: root, version: "b.1")
        defer { new.clear() }
        await old.write(try StoneSamples.picture(), for: ClothSamples.job(), epoch: old.epoch)

        #expect(await new.read(ClothSamples.job()) == nil)
        await new.write(try StoneSamples.picture(), for: ClothSamples.job(2), epoch: new.epoch)

        #expect(try FileManager.default.contentsOfDirectory(atPath: root.path) == ["b.1"])
    }

    @Test("a write asked for before a clear does not land")
    func clearMovesTheEpoch() async throws {
        let store = ClothPictureStore(root: ClothSamples.folder(), version: "a.1")
        let epoch = store.epoch
        store.clear()

        await store.write(try StoneSamples.picture(), for: ClothSamples.job(), epoch: epoch)

        #expect(!FileManager.default.fileExists(atPath: store.root.path))
    }

    @Test("a file that will not go is still counted, and goes when it can")
    func aFileThatWillNotGo() async throws {
        let store = ClothPictureStore(root: ClothSamples.folder(), version: "a.1", limit: try await roomForThree())
        defer { store.clear() }
        let picture = try StoneSamples.picture()
        await store.write(picture, for: ClothSamples.job(1), epoch: store.epoch)
        let first = store.root.appendingPathComponent("a.1/\(try #require(try files(store).first))").path
        try FileManager.default.setAttributes([.immutable: true], ofItemAtPath: first)
        defer { try? FileManager.default.setAttributes([.immutable: false], ofItemAtPath: first) }
        for number in 2...4 { await store.write(picture, for: ClothSamples.job(number), epoch: store.epoch) }
        // The next oldest made room in its place.
        #expect(try files(store).count == 3)
        #expect(FileManager.default.fileExists(atPath: first))

        try FileManager.default.setAttributes([.immutable: false], ofItemAtPath: first)
        await store.write(picture, for: ClothSamples.job(5), epoch: store.epoch)
        #expect(try files(store).count == 3)
        #expect(!FileManager.default.fileExists(atPath: first))
    }

    @Test("another version's folder that will not go is tried again at the next write")
    func oldVersionIsTriedAgain() async throws {
        let root = ClothSamples.folder()
        let picture = try StoneSamples.picture()
        let old = ClothPictureStore(root: root, version: "a.1")
        await old.write(picture, for: ClothSamples.job(1), epoch: old.epoch)
        let folder = root.appendingPathComponent("a.1").path
        try FileManager.default.setAttributes([.posixPermissions: 0o555], ofItemAtPath: folder)

        let store = ClothPictureStore(root: root, version: "b.1")
        defer { store.clear() }
        await store.write(picture, for: ClothSamples.job(2), epoch: store.epoch)
        // It takes nothing from the picture asked for.
        #expect(try files(store, "b.1").count == 1)
        try #require(FileManager.default.fileExists(atPath: folder))

        try FileManager.default.setAttributes([.posixPermissions: 0o755], ofItemAtPath: folder)
        await store.write(picture, for: ClothSamples.job(3), epoch: store.epoch)
        #expect(!FileManager.default.fileExists(atPath: folder))
    }

    @Test("a folder that cannot be listed leaves the index as it was")
    func unlistable() async throws {
        let root = ClothSamples.folder()
        let old = ClothPictureStore(root: root, version: "a.1")
        defer { old.clear() }
        for number in 1...2 {
            await old.write(try StoneSamples.picture(), for: ClothSamples.job(number), epoch: old.epoch)
        }
        let folder = root.appendingPathComponent("a.1")
        let index = try Data(contentsOf: folder.appendingPathComponent("index.json"))
        try FileManager.default.setAttributes([.posixPermissions: 0o333], ofItemAtPath: folder.path)
        defer { try? FileManager.default.setAttributes([.posixPermissions: 0o755], ofItemAtPath: folder.path) }

        let store = ClothPictureStore(root: root, version: "a.1")
        await store.write(try StoneSamples.picture(), for: ClothSamples.job(3), epoch: store.epoch)

        #expect(try Data(contentsOf: folder.appendingPathComponent("index.json")) == index)
        try FileManager.default.setAttributes([.posixPermissions: 0o755], ofItemAtPath: folder.path)
        #expect(try files(store).count == 3)
    }

    @Test("after a clear that failed, nothing is read or written until one succeeds")
    func clearIsTriedAgain() async throws {
        let store = ClothPictureStore(root: ClothSamples.folder(), version: "a.1")
        let picture = try StoneSamples.picture()
        await store.write(picture, for: ClothSamples.job(1), epoch: store.epoch)
        let folder = store.root.appendingPathComponent("a.1").path
        try FileManager.default.setAttributes([.posixPermissions: 0o555], ofItemAtPath: folder)
        store.clear()
        try #require(FileManager.default.fileExists(atPath: folder))

        #expect(await store.read(ClothSamples.job(1)) == nil)
        try FileManager.default.setAttributes([.posixPermissions: 0o755], ofItemAtPath: folder)
        #expect(await store.read(ClothSamples.job(1)) == nil)
        #expect(!FileManager.default.fileExists(atPath: store.root.path))
        await store.write(picture, for: ClothSamples.job(2), epoch: store.epoch)
        #expect(await store.read(ClothSamples.job(2)) != nil)
        store.clear()
    }

    @Test("a picture cut short is a miss, and its file goes", arguments: [1, 70, 99], [false, true])
    func truncated(percent: Int, sand: Bool) async throws {
        let store = ClothPictureStore(root: ClothSamples.folder(), version: "a.1")
        defer { store.clear() }
        let job = sand ? ClothGolden.job(.sand(ClothSand(side: 361, pebbles: []))) : ClothSamples.job()
        await store.write(try StoneSamples.picture(side: 200), for: job, epoch: store.epoch)
        let name = try #require(try files(store).first)
        let file = store.root.appendingPathComponent("a.1/\(name)")
        let whole = try Data(contentsOf: file)
        try whole.prefix(whole.count * percent / 100).write(to: file)

        #expect(await store.read(job) == nil)
        #expect(try files(store).isEmpty)
    }

    @Test("every field of a job is in its name, those of the people too")
    func namesEveryField() throws {
        let job = ClothSamples.job()
        let name = job.names[0]
        let others = [
            ClothSamples.job(2), ClothSamples.job(density: 2), ClothSamples.job(night: true),
            ClothJob(piece: .tongue(ClothTongue(end: .round)), names: job.names, density: 3, night: false),
            ClothJob(piece: .tongue(ClothTongue(end: .split)), names: job.names, density: 3, night: false),
            ClothJob(piece: job.piece, names: [], density: 3, night: false),
            ClothJob(piece: job.piece, names: [.init(text: name.text, centre: 99, size: 16)], density: 3, night: false),
            ClothJob(piece: job.piece, names: [.init(text: name.text, centre: 100, size: 15)], density: 3, night: false)
        ]
        let names = Set(try ([job] + others).map { try #require(ClothPictureKey.name($0)) })
        #expect(names.count == others.count + 1)
        #expect(ClothPictureKey.name(ClothSamples.job()) == ClothPictureKey.name(job))
    }

    @Test("a job that will not encode is not kept, and nothing falls", arguments: [Double.nan, .infinity])
    func unencodable(density: Double) async throws {
        let store = ClothPictureStore(root: ClothSamples.folder(), version: "a.1")
        let job = ClothSamples.job(density: density)
        await store.write(try StoneSamples.picture(), for: job, epoch: store.epoch)
        #expect(await store.read(job) == nil)
    }

    @Test("the version is the engine's and the app's own")
    func version() {
        #expect(ClothPictureKey.version.wholeMatch(of: /[0-9a-f]{12}\.\d+/) != nil)
    }
}

/// What a kept picture loses, on the real ones.
extension ClothPictureStoreTests {
    /// `CLOTH.paper`, which the sand's layer is worked out for.
    private static let paper = (day: [254.0, 249, 239], night: [19.0, 19, 21])

    /// The farthest a level moves between the two, once each is laid on the paper.
    private func farthest(_ one: ClothPixels, _ other: ClothPixels, night: Bool) -> Double {
        let paper = night ? Self.paper.night : Self.paper.day
        var farthest = 0.0
        for at in stride(from: 0, to: one.bytes.count, by: 4) {
            // Premultiplied: the paper shows through by what the alpha leaves.
            let seen = Double(other.bytes[at + 3]) - Double(one.bytes[at + 3])
            for channel in 0..<3 {
                let own = Double(one.bytes[at + channel]) - Double(other.bytes[at + channel])
                farthest = max(farthest, abs(own + paper[channel] * seen / 255))
            }
        }
        return farthest
    }

    @Test("the sand is kept without a change the eye could see",
          .enabled(if: MTLCreateSystemDefaultDevice() != nil), arguments: ["type", "charge"], [false, true])
    func theSandSurvivesTheStore(month: String, night: Bool) async throws {
        let engine = try await ClothEngine.open()
        defer { engine.close() }
        let store = ClothPictureStore(root: ClothSamples.folder(), version: "a.1")
        defer { store.clear() }
        let job = ClothGolden.job(try ClothGolden.sand(month), night: night)
        let drawn = try await engine.paint(job)
        await store.write(drawn, for: job, epoch: store.epoch)
        let kept = try #require(await store.read(job))

        let (was, now) = (try ClothPixels(drawn), try ClothPixels(kept))
        try #require(was.width == now.width && was.height == now.height)
        #expect(farthest(was, now, night: night) <= 3)
    }
}
