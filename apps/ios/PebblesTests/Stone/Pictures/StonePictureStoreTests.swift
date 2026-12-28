import CoreGraphics
import Foundation
import Testing
@testable import Pebbles

@Suite("Stone picture store")
struct StonePictureStoreTests {

    private func bytes(_ image: CGImage) throws -> [UInt8] {
        [UInt8](try #require(image.dataProvider?.data) as Data)
    }

    @Test("a picture comes back with its transparency")
    func roundTrip() async throws {
        let store = StonePictureStore(root: StoneSamples.folder(), version: "a.1")
        defer { store.clear() }
        let picture = try StoneSamples.picture()
        await store.write(picture, for: StoneSamples.job(), epoch: store.epoch)

        let kept = try #require(await store.read(StoneSamples.job()))

        #expect(kept.width == picture.width)
        #expect(kept.height == picture.height)
        #expect(kept.alphaInfo == .premultipliedLast)
        let (was, now) = (try bytes(picture), try bytes(kept))
        try #require(was.count == now.count)
        let alphaOff = stride(from: 3, to: was.count, by: 4).map { abs(Int(was[$0]) - Int(now[$0])) }.max() ?? 0
        #expect(alphaOff <= 2)
        // Well inside each flat patch: an edge is where a lossy format blurs.
        for (column, row) in [(8, 8), (24, 8)] {
            let at = (row * picture.width + column) * 4
            let colourOff = (0..<3).map { abs(Int(was[at + $0]) - Int(now[at + $0])) }.max() ?? 0
            #expect(colourOff <= 4)
        }
        #expect(await store.read(StoneSamples.job(2)) == nil)
    }

    @Test("another version's pictures are never read, and go at the first write")
    func formerVersion() async throws {
        let root = StoneSamples.folder()
        let old = StonePictureStore(root: root, version: "a.1")
        let new = StonePictureStore(root: root, version: "b.1")
        defer { new.clear() }
        await old.write(try StoneSamples.picture(), for: StoneSamples.job(), epoch: old.epoch)

        #expect(await new.read(StoneSamples.job()) == nil)
        await new.write(try StoneSamples.picture(), for: StoneSamples.job(), epoch: new.epoch)

        #expect(try FileManager.default.contentsOfDirectory(atPath: root.path) == ["b.1"])
    }

    @Test("a write asked for before a clear does not land")
    func clearMovesTheEpoch() async throws {
        let store = StonePictureStore(root: StoneSamples.folder(), version: "a.1")
        let epoch = store.epoch
        store.clear()

        await store.write(try StoneSamples.picture(), for: StoneSamples.job(), epoch: epoch)

        #expect(!FileManager.default.fileExists(atPath: store.root.path))
    }

    @Test("a file that is no picture reads as none")
    func unreadable() async throws {
        let store = StonePictureStore(root: StoneSamples.folder(), version: "a.1")
        defer { store.clear() }
        let file = try #require(store.file(for: StoneSamples.job()))
        try FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        try Data("not a picture".utf8).write(to: file)

        #expect(await store.read(StoneSamples.job()) == nil)
    }

    @Test("a picture cut short is a miss, and its file goes", arguments: [70, 90, 99])
    func truncated(percent: Int) async throws {
        let store = StonePictureStore(root: StoneSamples.folder(), version: "a.1")
        defer { store.clear() }
        await store.write(try StoneSamples.picture(side: 200), for: StoneSamples.job(), epoch: store.epoch)
        let file = try #require(store.file(for: StoneSamples.job()))
        let whole = try Data(contentsOf: file)
        try whole.prefix(whole.count * percent / 100).write(to: file)

        #expect(await store.read(StoneSamples.job()) == nil)
        #expect(!FileManager.default.fileExists(atPath: file.path))
    }

    @Test("a job that will not encode is not kept, and nothing falls", arguments: [Double.nan, .infinity])
    func unencodable(width: Double) async throws {
        let store = StonePictureStore(root: StoneSamples.folder(), version: "a.1")
        defer { store.clear() }
        let job = StoneSamples.job(strokes: [GlyphStroke(d: "M0,0 L10,10", width: width)])

        await store.write(try StoneSamples.picture(), for: job, epoch: store.epoch)

        #expect(await store.read(job) == nil)
    }
}
