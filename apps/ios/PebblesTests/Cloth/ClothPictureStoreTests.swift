import CoreGraphics
import CryptoKit
import Foundation
import Metal
import Testing
import UIKit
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

    /// The only file kept, whatever the format calls it.
    private func onlyFile(_ store: ClothPictureStore) throws -> URL {
        let names = try files(store)
        try #require(names.count == 1)
        return store.root.appendingPathComponent("a.1/\(names[0])")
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

/// A kept picture is the one drawn, to the byte.
extension ClothPictureStoreTests {
    enum Real: CaseIterable { case band, patch, tongue, sand }

    private func job(_ real: Real, night: Bool) throws -> ClothJob {
        switch real {
        case .band: try ClothGolden.job(ClothGolden.six, night: night)
        case .patch: ClothGolden.job(try ClothGolden.patch(scallop: [[238, 224, 198], [70, 100, 132]]), night: night)
        case .tongue: ClothGolden.job(.tongue(ClothTongue(end: .split)), night: night)
        case .sand: ClothGolden.job(try ClothGolden.sand("type"), night: night)
        }
    }

    private func expectTheSame(_ kept: CGImage, as drawn: CGImage) throws {
        let (was, now) = (try ClothPixels(drawn), try ClothPixels(kept))
        #expect(was.width == now.width && was.height == now.height)
        // Not in the macro: it would print them all.
        let same = was.bytes == now.bytes
        #expect(same)
        #expect(kept.bitmapInfo == drawn.bitmapInfo && kept.colorSpace == drawn.colorSpace)
        #expect(kept.bytesPerRow == kept.width * 4)
    }

    private func expectItSurvives(_ job: ClothJob) async throws {
        let engine = try await ClothEngine.open()
        defer { engine.close() }
        let root = ClothSamples.folder()
        let store = ClothPictureStore(root: root, version: "a.1")
        defer { store.clear() }
        let drawn = try await engine.paint(job)
        await store.write(drawn, for: job, epoch: store.epoch)
        // As after a launch.
        let kept = try #require(await ClothPictureStore(root: root, version: "a.1").read(job))
        try expectTheSame(kept, as: drawn)
    }

    @Test("a picture comes back as it was drawn, to the byte",
          .enabled(if: MTLCreateSystemDefaultDevice() != nil), arguments: Real.allCases, [false, true])
    func readsBackWhatItWrote(real: Real, night: Bool) async throws {
        try await expectItSurvives(try job(real, night: night))
    }

    @Test("so does the sand, however full its month",
          .enabled(if: MTLCreateSystemDefaultDevice() != nil), arguments: ["leger", "charge"], [false, true])
    func theSandSurvivesTheStore(month: String, night: Bool) async throws {
        try await expectItSurvives(ClothGolden.job(try ClothGolden.sand(month), night: night))
    }

    @Test("nothing is kept of what a row has after its last pixel")
    func leavesThePaddingOut() async throws {
        let side = 33, row = side * 4 + 60
        // No two rows alike, all opaque, and a padding that would be seen.
        var bytes = [UInt8](repeating: 0xEE, count: row * side)
        for y in 0..<side {
            for x in 0..<side {
                let at = y * row + x * 4
                bytes.replaceSubrange(at..<at + 4, with: [UInt8(y), UInt8(x), 7, 255])
            }
        }
        let space = try #require(CGColorSpace(name: CGColorSpace.sRGB))
        let provider = try #require(CGDataProvider(data: Data(bytes) as CFData))
        let padded = try #require(CGImage(
            width: side, height: side, bitsPerComponent: 8, bitsPerPixel: 32, bytesPerRow: row,
            space: space, bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.premultipliedLast.rawValue),
            provider: provider, decode: nil, shouldInterpolate: true, intent: .defaultIntent))
        let store = ClothPictureStore(root: ClothSamples.folder(), version: "a.1")
        defer { store.clear() }
        await store.write(padded, for: ClothSamples.job(), epoch: store.epoch)

        try expectTheSame(try #require(await store.read(ClothSamples.job())), as: padded)
    }

    @Test("a picture of another format than the engine's is not kept")
    func refusesAnotherFormat() async throws {
        let space = try #require(CGColorSpace(name: CGColorSpace.sRGB))
        let context = try #require(CGContext(
            data: nil, width: 8, height: 8, bitsPerComponent: 8, bytesPerRow: 32, space: space,
            bitmapInfo: CGImageAlphaInfo.premultipliedFirst.rawValue | CGBitmapInfo.byteOrder32Little.rawValue))
        let store = ClothPictureStore(root: ClothSamples.folder(), version: "a.1")
        await store.write(try #require(context.makeImage()), for: ClothSamples.job(), epoch: store.epoch)
        #expect(!FileManager.default.fileExists(atPath: store.root.path))
    }
}

/// A file that is not whole and the store's own is no picture.
extension ClothPictureStoreTests {
    struct Damage: CustomTestStringConvertible, Sendable {
        let testDescription: String
        let done: @Sendable (Data) throws -> Data

        init(_ name: String, _ done: @escaping @Sendable (Data) throws -> Data) {
            (testDescription, self.done) = (name, done)
        }

        static func cut(_ name: String, to length: @escaping @Sendable (Int) -> Int) -> Damage {
            Damage(name) { $0.prefix(length($0.count)) }
        }

        static func changed(_ name: String, at place: @escaping @Sendable (Int) -> Int) -> Damage {
            Damage(name) { whole in
                var file = whole
                file[place(whole.count)] ^= 1
                return file
            }
        }

        /// The digest is made right again: only the sizes can tell.
        static func sized(_ width: UInt32, _ height: UInt32) -> Damage {
            Damage("\(width) by \(height)") { whole in
                let sizes = [width, height].flatMap { size in withUnsafeBytes(of: size.littleEndian) { Array($0) } }
                let rest = Data(sizes) + whole.dropFirst(40)
                return Data(SHA256.hash(data: rest)) + rest
            }
        }

        /// A file is its digest, its width at 32, its height at 36, then its pixels at 40.
        static let all: [Damage] = [
            .cut("empty") { _ in 0 }, .cut("one byte") { _ in 1 }, .cut("no pixels") { _ in 40 },
            .cut("half") { $0 / 2 }, .cut("the last byte gone") { $0 - 1 },
            Damage("a byte too many") { $0 + [0] },
            .changed("digest") { _ in 0 }, .changed("width") { _ in 32 }, .changed("height") { _ in 36 },
            .changed("middle") { $0 / 2 }, .changed("last byte") { $0 - 1 },
            .sized(0, 200), .sized(UInt32(ClothPainter.widest) + 1, 1), .sized(1, UInt32(ClothPainter.widest) + 1),
            .sized(.max, .max), .sized(200, 201),
            Damage("a PNG") { _ in try #require(UIImage(cgImage: StoneSamples.picture(side: 200)).pngData()) },
            Damage("a text") { _ in Data(String(repeating: "no picture ", count: 40).utf8) }
        ]
    }

    @Test("a damaged file is a miss, goes, and leaves its place to the next picture", arguments: Damage.all)
    func damaged(_ damage: Damage) async throws {
        let store = ClothPictureStore(root: ClothSamples.folder(), version: "a.1")
        defer { store.clear() }
        let job = ClothSamples.job(), picture = try StoneSamples.picture(side: 200)
        await store.write(picture, for: job, epoch: store.epoch)
        let file = try onlyFile(store)
        try damage.done(try Data(contentsOf: file)).write(to: file)

        #expect(await store.read(job) == nil)
        #expect(try files(store).isEmpty)

        await store.write(picture, for: job, epoch: store.epoch)
        #expect(await store.read(job) != nil)
    }

    @Test("what the tests know of the file is true")
    func layout() async throws {
        let store = ClothPictureStore(root: ClothSamples.folder(), version: "a.1")
        defer { store.clear() }
        await store.write(try StoneSamples.picture(side: 200), for: ClothSamples.job(), epoch: store.epoch)
        let file = try Data(contentsOf: try onlyFile(store))
        #expect(file.prefix(32) == Data(SHA256.hash(data: file.dropFirst(32))))
        #expect(Array(file[32..<40]) == [200, 0, 0, 0, 200, 0, 0, 0])
    }
}
