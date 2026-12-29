import CoreGraphics
import CryptoKit
import Foundation
import ImageIO
import os
import UniformTypeIdentifiers

/// What names a kept picture.
enum ClothPictureKey {
    /// The engine's version counts neither `ClothLetters`, nor `ClothPainter`, nor the font:
    /// raise this when a change to one of them moves a picture.
    static let revision = 1

    /// Read once, when a picture is first looked for.
    static let version: String = {
        struct File: Decodable { let engine: String }
        do {
            guard let url = Bundle.main.url(forResource: "cloth-version", withExtension: "json") else {
                throw CocoaError(.fileNoSuchFile)
            }
            return "\(try JSONDecoder().decode(File.self, from: Data(contentsOf: url)).engine).\(revision)"
        } catch {
            Logger(subsystem: "app.pbbls.ios", category: "cloth")
                .error("no engine version: \(error.localizedDescription, privacy: .private)")
            return "unknown.\(revision)"
        }
    }()

    /// SHA-256 of every field of the job, the names and the strokes included. Nil for a job
    /// that does not encode (a number that is not finite): its picture is not kept.
    static func name(_ job: ClothJob) -> String? {
        let encoder = JSONEncoder()
        encoder.outputFormatting = .sortedKeys
        guard let data = try? encoder.encode(job) else { return nil }
        return SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
    }
}

/// The cloth's pictures kept on the device, `{root}/{version}/{name}.heic`, or `.png` for the sand.
///
/// - HEIC moves the sand's grain by up to 60 levels and saves nothing on it, so the sand is kept exact.
/// - Past `limit` bytes, the pictures used the longest ago go. `index.json` holds each file's
///   size and turn: a counter, since file dates would have to be declared to Apple. The folder
///   is what counts: the index is set right by it when it is first read.
/// - Another version's folder is never read, and goes at the first write.
/// - The pictures bear people's names. `SignedOutPurge` clears on sign-out: a writer takes
///   the `epoch` when it asks, and `clear()` moves it on. After a clear that failed, nothing
///   is read or written until it is done.
/// - A picture that cannot be read or written only means drawing again.
///
/// `@unchecked Sendable`: files are written and removed under `files`, the epoch and
/// what a clear still owes are under a lock of their own, so that reading them never
/// waits for a disk.
final class ClothPictureStore: @unchecked Sendable {
    static let standard = ClothPictureStore(
        root: (FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first
            ?? FileManager.default.temporaryDirectory).appendingPathComponent("cloth", isDirectory: true),
        version: ClothPictureKey.version)

    private struct Entry: Codable {
        let bytes: Int
        /// The higher, the later it was used.
        var turn: Int
    }

    private static let quality = 0.95
    private static let logger = Logger(subsystem: "app.pbbls.ios", category: "cloth")

    let root: URL
    private let version: @Sendable () -> String
    private let limit: Int
    fileprivate let reading = DispatchQueue(
        label: "app.pbbls.cloth.read", qos: .userInitiated, attributes: .concurrent, autoreleaseFrequency: .workItem)
    fileprivate let writing = DispatchQueue(
        label: "app.pbbls.cloth.write", qos: .utility, autoreleaseFrequency: .workItem)
    private let files = NSLock()
    /// `owed`: the last clear left files behind. Taken after `files`, never before.
    private let clears = OSAllocatedUnfairLock(initialState: (count: 0, owed: false))
    /// By file name. Nil until it is needed. Under `files`.
    private var index: [String: Entry]?
    /// Under `files`.
    private var prunedOldVersions = false
    #if DEBUG
    /// A test's hold on the reads, set before the first: each says it has its picture, then waits.
    fileprivate var readGate: (reached: DispatchSemaphore, release: DispatchSemaphore)?
    #endif

    /// `version` may be read from a file: it is asked for only once a picture is.
    init(root: URL, version: @autoclosure @escaping @Sendable () -> String, limit: Int = 40 * 1024 * 1024) {
        self.root = root
        self.version = version
        self.limit = limit
    }

    /// The purge count: take it when a write is asked for.
    var epoch: Int { clears.withLock { $0.count } }

    /// The kept picture, decoded in full.
    func read(_ job: ClothJob) async -> CGImage? {
        await withCheckedContinuation { continuation in
            reading.async {
                let picture = self.picture(of: job)
                #if DEBUG
                self.readGate?.reached.signal()
                self.readGate?.release.wait()
                #endif
                continuation.resume(returning: picture)
            }
        }
    }

    /// Encodes and keeps `image`, unless a purge ran since `epoch` was taken.
    func write(_ image: CGImage, for job: ClothJob, epoch: Int) async {
        await withCheckedContinuation { continuation in
            writing.async {
                self.keep(image, for: job, epoch: epoch)
                continuation.resume()
            }
        }
    }

    /// Everything kept: the sign-out purge.
    func clear() {
        files.withLock {
            clears.withLock { $0 = ($0.count + 1, true) }
            index = nil
            _ = isCleared()
        }
    }

    /// Under `files`. Does what the last clear still owes. False while it cannot be done.
    private func isCleared() -> Bool {
        guard clears.withLock({ $0.owed }) else { return true }
        do {
            if FileManager.default.fileExists(atPath: root.path) { try FileManager.default.removeItem(at: root) }
            clears.withLock { $0.owed = false }
            return true
        } catch {
            Self.logger.error("clearing the kept cloth failed: \(error.localizedDescription, privacy: .private)")
            return false
        }
    }

    private var folder: URL { root.appendingPathComponent(version(), isDirectory: true) }

    private func file(for job: ClothJob) -> URL? {
        ClothPictureKey.name(job).map { folder.appendingPathComponent($0 + (Self.isExact(job) ? ".png" : ".heic")) }
    }

    private func picture(of job: ClothJob) -> CGImage? {
        // The lock only when a clear is owed: a read waits for no write.
        if clears.withLock({ $0.owed }) {
            guard files.withLock({ isCleared() }) else { return nil }
        }
        guard let url = file(for: job), FileManager.default.fileExists(atPath: url.path) else { return nil }
        let name = url.lastPathComponent
        do {
            let picture = Self.decode(try Data(contentsOf: url), exact: Self.isExact(job))
            if picture == nil {
                // Gone, so that the picture drawn anew takes its place.
                Self.logger.error("a kept cloth is no picture")
                try files.withLock {
                    index?[name] = nil
                    try FileManager.default.removeItem(at: url)
                }
            } else {
                // After the picture is given: nobody waits for the index.
                writing.async { self.use(name) }
            }
            return picture
        } catch {
            Self.logger.error("kept cloth unreadable: \(error.localizedDescription, privacy: .private)")
            return nil
        }
    }

    private func keep(_ image: CGImage, for job: ClothJob, epoch: Int) {
        guard let url = file(for: job) else {
            Self.logger.error("a cloth has no name: not kept")
            return
        }
        guard let data = Self.encode(image, exact: Self.isExact(job)) else {
            Self.logger.error("a cloth did not encode")
            return
        }
        files.withLock {
            guard epoch == self.epoch, isCleared() else { return }
            pruneOldVersionsOnce()
            do {
                try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
                try data.write(to: url, options: .atomic)
            } catch {
                Self.logger.error("keeping a cloth failed: \(error.localizedDescription, privacy: .private)")
                return
            }
            guard var index = indexed() else { return }
            index[url.lastPathComponent] = Entry(bytes: data.count, turn: Self.nextTurn(index))
            save(dropped(index))
        }
    }

    /// Until it is done: a folder that will not go is tried again at the next write.
    private func pruneOldVersionsOnce() {
        guard !prunedOldVersions else { return }
        do {
            var left = false
            let isKept = FileManager.default.fileExists(atPath: root.path)
            for name in isKept ? try FileManager.default.contentsOfDirectory(atPath: root.path) : []
            where name != version() {
                do {
                    try FileManager.default.removeItem(at: root.appendingPathComponent(name))
                } catch {
                    Self.logger.error("an old cloth will not go: \(error.localizedDescription, privacy: .private)")
                    left = true
                }
            }
            prunedOldVersions = !left
        } catch {
            Self.logger.error("old cloth cannot be listed: \(error.localizedDescription, privacy: .private)")
        }
    }
}

/// The index, always under `files`.
extension ClothPictureStore {
    private static let indexName = "index.json"

    private static func nextTurn(_ index: [String: Entry]) -> Int {
        (index.values.map(\.turn).max() ?? 0) + 1
    }

    /// Every file of the folder, with the turn the index last gave it: none is the oldest.
    /// Nil when the folder cannot be listed: what is not known must not be saved.
    private func indexed() -> [String: Entry]? {
        if let index { return index }
        guard FileManager.default.fileExists(atPath: folder.path) else { return [:] }
        let found: [URL]
        do {
            found = try FileManager.default.contentsOfDirectory(at: folder, includingPropertiesForKeys: [.fileSizeKey])
        } catch {
            Self.logger.error("the kept cloth cannot be listed: \(error.localizedDescription, privacy: .private)")
            return nil
        }
        var turns: [String: Entry] = [:]
        let listed = folder.appendingPathComponent(Self.indexName)
        if FileManager.default.fileExists(atPath: listed.path) {
            do {
                turns = try JSONDecoder().decode([String: Entry].self, from: Data(contentsOf: listed))
            } catch {
                Self.logger.error("the cloth's index is made again: \(error.localizedDescription, privacy: .private)")
            }
        }
        var index: [String: Entry] = [:]
        for file in found where file.lastPathComponent != Self.indexName {
            var bytes = 0
            do {
                bytes = try file.resourceValues(forKeys: [.fileSizeKey]).fileSize ?? 0
            } catch {
                Self.logger.error("a kept cloth has no size: \(error.localizedDescription, privacy: .private)")
            }
            index[file.lastPathComponent] = Entry(bytes: bytes, turn: turns[file.lastPathComponent]?.turn ?? 0)
        }
        self.index = index
        return index
    }

    private func save(_ index: [String: Entry]) {
        self.index = index
        do {
            try JSONEncoder().encode(index).write(
                to: folder.appendingPathComponent(Self.indexName), options: .atomic)
        } catch {
            Self.logger.error("the cloth's index was not kept: \(error.localizedDescription, privacy: .private)")
        }
    }

    /// Without the files that no longer fit, removed the oldest first.
    private func dropped(_ index: [String: Entry]) -> [String: Entry] {
        var left = index
        var total = index.values.reduce(0) { $0 + $1.bytes }
        for (name, entry) in index.sorted(by: { $0.value.turn < $1.value.turn }) where total > limit {
            let file = folder.appendingPathComponent(name)
            do {
                try FileManager.default.removeItem(at: file)
            } catch {
                Self.logger.error("a kept cloth will not go: \(error.localizedDescription, privacy: .private)")
                // Still there, still counted: the next one makes room.
                if FileManager.default.fileExists(atPath: file.path) { continue }
            }
            left[name] = nil
            total -= entry.bytes
        }
        return left
    }

    /// Takes the lock itself. A file gone since it was read, by a purge or for want of room, is left out.
    private func use(_ name: String) {
        files.withLock {
            guard isCleared(), var index = indexed(), index[name] != nil else { return }
            let turn = Self.nextTurn(index)
            index[name]?.turn = turn
            save(index)
        }
    }
}

/// The files' format.
extension ClothPictureStore {
    /// The type and the checksum of a PNG's last chunk, which holds nothing.
    private static let pngEnd: [UInt8] = Array("IEND".utf8) + [0xAE, 0x42, 0x60, 0x82]

    private static func isExact(_ job: ClothJob) -> Bool {
        if case .sand = job.piece { true } else { false }
    }

    /// PNG or HEIC, with its alpha.
    private static func encode(_ image: CGImage, exact: Bool) -> Data? {
        let data = NSMutableData()
        let format = (exact ? UTType.png : .heic).identifier as CFString
        guard let out = CGImageDestinationCreateWithData(data, format, 1, nil) else { return nil }
        let options = [kCGImageDestinationLossyCompressionQuality: quality] as CFDictionary
        CGImageDestinationAddImage(out, image, options)
        return CGImageDestinationFinalize(out) ? data as Data : nil
    }

    /// Drawn into a bitmap of the engine's format, so that nothing is left to decode
    /// at the first draw on screen. Nil for a file cut short, which ImageIO reads at its
    /// full size: a HEIC all clear, a PNG clear from where it stops, so its end is looked for.
    private static func decode(_ data: Data, exact: Bool) -> CGImage? {
        guard !exact || data.suffix(pngEnd.count).elementsEqual(pngEnd),
              let source = CGImageSourceCreateWithData(data as CFData, nil),
              let lazy = CGImageSourceCreateImageAtIndex(source, 0, nil),
              let space = CGColorSpace(name: CGColorSpace.sRGB),
              let context = CGContext(
                data: nil, width: lazy.width, height: lazy.height, bitsPerComponent: 8,
                bytesPerRow: lazy.width * 4, space: space,
                bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)
        else { return nil }
        context.draw(lazy, in: CGRect(x: 0, y: 0, width: lazy.width, height: lazy.height))
        guard let bytes = context.data?.assumingMemoryBound(to: UInt8.self) else { return nil }
        // Stops at the first covered pixel, a few rows down.
        let covered = stride(from: 3, to: context.bytesPerRow * context.height, by: 4).contains { bytes[$0] != 0 }
        return covered ? context.makeImage() : nil
    }
}

#if DEBUG
/// What the tests look through.
extension ClothPictureStore {
    /// Holds each read between its picture and whoever asked, until `release` is signalled.
    func holdReads() -> (reached: DispatchSemaphore, release: DispatchSemaphore) {
        let gate = (reached: DispatchSemaphore(value: 0), release: DispatchSemaphore(value: 0))
        readGate = gate
        return gate
    }

    /// Stops the writes until the semaphore is signalled.
    func holdWrites() -> DispatchSemaphore {
        let semaphore = DispatchSemaphore(value: 0)
        writing.async { semaphore.wait() }
        return semaphore
    }

    /// Returns once what was asked so far is read and written, the index too.
    func settled() async {
        await withCheckedContinuation { continuation in
            reading.async(flags: .barrier) { self.writing.async { continuation.resume() } }
        }
    }
}
#endif
