import Compression
import CoreGraphics
import CryptoKit
import Foundation
import os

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

/// The cloth's pictures kept on the device, `{root}/{version}/{name}.cloth`: their pixels as they are.
///
/// - Packed with LZFSE. On an iPhone 15 a HEIC band or a PNG sand took 12 to 28 ms to read, for a limit
///   of 10, where unpacking the pixels takes 1 to 5.
/// - Past `limit` bytes, the pictures used the longest ago go. `index.json` holds each file's
///   size and turn: a counter, since file dates would have to be declared to Apple. The folder
///   is what counts: the index is set right by it when it is first read.
/// - Another version's folder is never read, and goes at the first write.
/// - The pictures bear people's names. `SignedOutPurge` clears on sign-out: a writer takes
///   the `epoch` when it asks, and `clear()` moves it on. After a clear that failed, nothing
///   is read or written until it is done, in this launch only: the next one does not know of it.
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

    private static let logger = Logger(subsystem: "app.pbbls.ios", category: "cloth")

    let root: URL
    private let version: @Sendable () -> String
    private let limit: Int
    fileprivate let reading = DispatchQueue(
        label: "app.pbbls.cloth.read", qos: .userInitiated, attributes: .concurrent, autoreleaseFrequency: .workItem)
    fileprivate let writing = DispatchQueue(
        label: "app.pbbls.cloth.write", qos: .utility, autoreleaseFrequency: .workItem)
    private let files = NSLock()
    /// `owed`: the last clear left files behind. Known to this launch only. Taken after `files`, never before.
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

    /// The kept picture, unpacked in full.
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

    /// Packs and keeps `image`, unless a purge ran since `epoch` was taken.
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
        ClothPictureKey.name(job).map { folder.appendingPathComponent($0 + ".cloth") }
    }

    private func picture(of job: ClothJob) -> CGImage? {
        // The lock only when a clear is owed: a read waits for no write.
        if clears.withLock({ $0.owed }) {
            guard files.withLock({ isCleared() }) else { return nil }
        }
        guard let url = file(for: job), FileManager.default.fileExists(atPath: url.path) else { return nil }
        let name = url.lastPathComponent
        do {
            let picture = try Self.unpack(try Data(contentsOf: url))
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
        let data: Data
        do {
            data = try Self.pack(image)
        } catch {
            Self.logger.error("a cloth was not packed: \(error.localizedDescription, privacy: .private)")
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

/// The files' format: a SHA-256 of all that follows it, the width and the height (four bytes each, the
/// lowest first), then the pixels in LZFSE, row after row from the top, as the engine gives them.
extension ClothPictureStore {
    private static let digest = SHA256.byteCount
    private static let header = digest + 8
    /// Bytes in a pixel.
    private static let pixel = 4

    /// Beside the picture: a copy of its pixels, the only way to them, and the file.
    private static func pack(_ image: CGImage) throws -> Data {
        // What the engine draws, and what `ClothPages` gives back. Anything else would be read wrong.
        guard image.bitmapInfo.rawValue == CGImageAlphaInfo.premultipliedLast.rawValue,
              image.bitsPerComponent == 8, image.bitsPerPixel == 8 * pixel,
              image.colorSpace?.name == CGColorSpace.sRGB, max(image.width, image.height) <= ClothPainter.widest,
              let pixels = image.dataProvider?.data as Data?,
              pixels.count >= image.bytesPerRow * (image.height - 1) + image.width * pixel
        else { throw CocoaError(.coderInvalidValue) }
        var file = Data(count: digest)
        for side in [image.width, image.height] {
            withUnsafeBytes(of: UInt32(side).littleEndian) { file.append(contentsOf: $0) }
        }
        let packer = try OutputFilter(.compress, using: .lzfse) { if let part = $0 { file.append(part) } }
        // A row may have more than its pixels.
        for start in stride(from: 0, to: image.bytesPerRow * image.height, by: image.bytesPerRow) {
            try packer.write(pixels[start..<start + image.width * pixel])
        }
        try packer.finalize()
        file.replaceSubrange(..<digest, with: Data(SHA256.hash(data: file[digest...])))
        return file
    }

    /// Unpacked where the image reads it, so that nothing is copied, nor left to decode at the first draw
    /// on screen. Nil for a file that is not whole or not the store's. It throws for want of memory: the
    /// file is then no less good.
    private static func unpack(_ file: Data) throws -> CGImage? {
        guard file.count > header, SHA256.hash(data: file[digest...]) == file.prefix(digest) else { return nil }
        func side(at start: Int) -> Int { file[start..<start + 4].reversed().reduce(0) { $0 << 8 | Int($1) } }
        let (width, height) = (side(at: digest), side(at: digest + 4))
        // No more room than the engine itself would take.
        guard min(width, height) > 0, max(width, height) <= ClothPainter.widest else { return nil }
        let pages = try ClothPages(width: width, height: height)
        let count = file.withUnsafeBytes { bytes in
            let packed = bytes.bindMemory(to: UInt8.self)
            guard let from = packed.baseAddress, let to = pages.bytes.bindMemory(to: UInt8.self).baseAddress else {
                return 0
            }
            // Never writes past the room it is given.
            return compression_decode_buffer(
                to, pages.bytes.count, from + header, packed.count - header, nil, COMPRESSION_LZFSE)
        }
        return count == pages.bytes.count ? try pages.image() : nil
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
