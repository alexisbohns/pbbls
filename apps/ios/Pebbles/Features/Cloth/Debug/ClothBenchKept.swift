#if DEBUG
import CoreGraphics
import Foundation

/// What a picture costs once it is kept: `ClothPictureStore` as the app uses it, in a folder of the bench's own.
struct ClothBenchKept: Codable {
    var fileKB = 0.0
    var writeMs = 0.0
    /// Twenty reads, each by a store just opened. The first follows the write in the same process, and iOS most
    /// likely still holds the file in memory: a real first read, after a launch, takes at least that long.
    var readFirstMs = 0.0
    var read: StoneBenchFigures.Spread?
    /// The first draw of each picture read, into a bitmap as the screen has them.
    var drawFirstMs = 0.0
    var draw: StoneBenchFigures.Spread?
    /// The same pictures drawn once more: a first draw that takes longer had something left to decode.
    var drawAgain: StoneBenchFigures.Spread?
    /// The highest memory above what was held just before, in one more write and one more read, untimed. The
    /// write's is beside the picture, the read's counts it. The read's is understated: it uses again the memory
    /// that the write has just freed, and is over in a few looks.
    var writeRiseMB = 0.0
    var readRiseMB = 0.0

    static let folder = FileManager.default.temporaryDirectory.appendingPathComponent("cloth-bench", isDirectory: true)
    private static let version = "bench"

    /// `root` is removed, before and after.
    static func measure(_ image: CGImage, of job: ClothJob, in root: URL) async throws -> ClothBenchKept {
        func remove() throws {
            if FileManager.default.fileExists(atPath: root.path) { try FileManager.default.removeItem(at: root) }
        }
        try remove()
        let result: Result<ClothBenchKept, any Error>
        do {
            result = .success(try await measured(image, of: job, in: root))
        } catch {
            result = .failure(error)
        }
        try remove()
        return try result.get()
    }

    private static func measured(_ image: CGImage, of job: ClothJob, in root: URL) async throws -> ClothBenchKept {
        let clock = ContinuousClock()
        var kept = ClothBenchKept()
        let writer = ClothPictureStore(root: root, version: version)
        var start = clock.now
        await writer.write(image, for: job, epoch: writer.epoch)
        kept.writeMs = (clock.now - start).milliseconds
        kept.fileKB = try size(in: root)

        let screen = try Screen(width: image.width, height: image.height)
        var reads: [Double] = [], draws: [Double] = [], again: [Double] = []
        for _ in 1...ClothBench.runs {
            let store = ClothPictureStore(root: root, version: version)
            start = clock.now
            let picture = await store.read(job)
            reads.append((clock.now - start).milliseconds)
            guard let picture, picture.width == image.width, picture.height == image.height else {
                throw ClothBenchError.notKept
            }
            draws.append(clock.measure { screen.draw(picture) }.milliseconds)
            again.append(clock.measure { screen.draw(picture) }.milliseconds)
            // The index is written after a read: not during the next.
            await store.settled()
        }
        func spread(_ all: [Double]) -> StoneBenchFigures.Spread? {
            .init(all.enumerated().map { (name: "run \($0 + 1)", ms: $1) })
        }
        (kept.readFirstMs, kept.drawFirstMs) = (reads[0], draws[0])
        (kept.read, kept.draw, kept.drawAgain) = (spread(reads), spread(draws), spread(again))

        kept.writeRiseMB = await rise { await writer.write(image, for: job, epoch: writer.epoch) }
        await writer.settled()
        // Held until the memory is read.
        var last: CGImage?
        kept.readRiseMB = await rise { last = await writer.read(job) }
        withExtendedLifetime(last) {}
        await writer.settled()
        return kept
    }

    private static func rise(during work: () async -> Void) async -> Double {
        let rest = StoneBenchMemory.footprint()
        return await StoneBenchMemory.peak(during: work) - rest
    }

    /// Of the one picture there.
    private static func size(in root: URL) throws -> Double {
        let folder = root.appendingPathComponent(version)
        guard FileManager.default.fileExists(atPath: folder.path),
              let file = try FileManager.default.contentsOfDirectory(
                at: folder, includingPropertiesForKeys: [.fileSizeKey]).first(where: { $0.pathExtension != "json" }),
              let bytes = try file.resourceValues(forKeys: [.fileSizeKey]).fileSize
        else { throw ClothBenchError.notKept }
        return Double(bytes) / 1024
    }

    /// Blue first, as the screen has its pixels. Its memory is touched beforehand, to count for nothing.
    private struct Screen {
        private let context: CGContext
        private let place: CGRect

        init(width: Int, height: Int) throws {
            guard let space = CGColorSpace(name: CGColorSpace.sRGB),
                  let context = CGContext(
                    data: nil, width: width, height: height, bitsPerComponent: 8, bytesPerRow: 0, space: space,
                    bitmapInfo: CGImageAlphaInfo.premultipliedFirst.rawValue | CGBitmapInfo.byteOrder32Little.rawValue)
            else { throw ClothBenchError.noCanvas }
            place = CGRect(x: 0, y: 0, width: width, height: height)
            context.setFillColor(gray: 0.5, alpha: 1)
            context.fill(place)
            self.context = context
        }

        func draw(_ picture: CGImage) {
            autoreleasepool {
                context.draw(picture, in: place)
                context.flush()
            }
        }
    }
}

extension ClothBenchKept {
    /// For the lab's page.
    var line: String {
        func ms(_ value: Double?) -> String { value.map { $0.formatted(.number.precision(.fractionLength(1))) } ?? "?" }
        return "\(Int(fileKB.rounded())) KB, written in \(ms(writeMs)) ms, "
            + "read in \(ms(readFirstMs)) first, \(ms(read?.medianMs)) median, \(ms(read?.maxMs)) worst, "
            + "drawn in \(ms(drawFirstMs)) first, \(ms(draw?.medianMs)) median, \(ms(draw?.maxMs)) worst"
    }
}
#endif
