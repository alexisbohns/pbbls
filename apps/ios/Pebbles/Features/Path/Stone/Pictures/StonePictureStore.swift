import CoreGraphics
import Foundation
import ImageIO
import os
import UniformTypeIdentifiers

/// The stones' pictures kept on the device, `{root}/{version}/{name}.heic`.
///
/// - Another version's folder is never read, and goes at the first write. No size
///   limit: the system clears Caches.
/// - Writes are atomic. `SignedOutPurge` clears on sign-out: a writer takes the
///   `epoch` when it asks, and `clear()` moves it on.
/// - A picture that cannot be read or written only means drawing again.
///
/// `@unchecked Sendable`: files are written and removed under `files`, the epoch
/// is under its own lock so that reading it never waits for a disk.
final class StonePictureStore: @unchecked Sendable {
    static let standard = StonePictureStore(root: (FileManager.default.urls(
        for: .cachesDirectory, in: .userDomainMask).first ?? FileManager.default.temporaryDirectory)
        .appendingPathComponent("stones", isDirectory: true))

    private static let quality = 0.95
    private static let logger = Logger(subsystem: "app.pbbls.ios", category: "stones")

    let root: URL
    private let version: String
    fileprivate let reading = DispatchQueue(
        label: "app.pbbls.stones.read", qos: .userInitiated, attributes: .concurrent, autoreleaseFrequency: .workItem)
    private let writing = DispatchQueue(
        label: "app.pbbls.stones.write", qos: .utility, autoreleaseFrequency: .workItem)
    private let files = NSLock()
    private let clears = OSAllocatedUnfairLock(initialState: 0)
    /// Under `files`.
    private var prunedOldVersions = false
    #if DEBUG
    /// A test's hold on the writes, set before the first: each waits for one signal.
    fileprivate var writeGate: DispatchSemaphore?
    #endif

    init(root: URL, version: String = StonePictureKey.version) {
        self.root = root
        self.version = version
    }

    /// The purge count: take it when a write is asked for.
    var epoch: Int { clears.withLock { $0 } }

    /// Nil for a job that has no name.
    func file(for job: StoneJob) -> URL? {
        StonePictureKey.name(job).map {
            root.appendingPathComponent(version, isDirectory: true).appendingPathComponent($0 + ".heic")
        }
    }

    /// The kept picture, decoded in full.
    func read(_ job: StoneJob) async -> CGImage? {
        await withCheckedContinuation { continuation in
            reading.async { continuation.resume(returning: self.picture(of: job)) }
        }
    }

    /// Encodes and keeps `image`, unless a purge ran since `epoch` was taken.
    func write(_ image: CGImage, for job: StoneJob, epoch: Int) async {
        await withCheckedContinuation { continuation in
            writing.async {
                #if DEBUG
                self.writeGate?.wait()
                #endif
                self.keep(image, for: job, epoch: epoch)
                continuation.resume()
            }
        }
    }

    /// Everything kept: the sign-out purge.
    func clear() {
        files.withLock {
            clears.withLock { $0 += 1 }
            guard FileManager.default.fileExists(atPath: root.path) else { return }
            do {
                try FileManager.default.removeItem(at: root)
            } catch {
                Self.logger.error("clearing the kept stones failed: \(error.localizedDescription, privacy: .private)")
            }
        }
    }

    private func picture(of job: StoneJob) -> CGImage? {
        guard let url = file(for: job), FileManager.default.fileExists(atPath: url.path) else { return nil }
        do {
            let picture = Self.decode(try Data(contentsOf: url))
            if picture == nil {
                // Gone, so that the picture drawn anew takes its place.
                Self.logger.error("a kept stone is no picture")
                try files.withLock { try FileManager.default.removeItem(at: url) }
            }
            return picture
        } catch {
            Self.logger.error("kept stone unreadable: \(error.localizedDescription, privacy: .private)")
            return nil
        }
    }

    private func keep(_ image: CGImage, for job: StoneJob, epoch: Int) {
        guard let url = file(for: job) else {
            Self.logger.error("a stone has no name: not kept")
            return
        }
        guard let data = Self.encode(image) else {
            Self.logger.error("a stone did not encode")
            return
        }
        files.withLock {
            guard epoch == self.epoch else { return }
            pruneOldVersionsOnce()
            do {
                try FileManager.default.createDirectory(
                    at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
                try data.write(to: url, options: .atomic)
            } catch {
                Self.logger.error("keeping a stone failed: \(error.localizedDescription, privacy: .private)")
            }
        }
    }

    private func pruneOldVersionsOnce() {
        guard !prunedOldVersions else { return }
        prunedOldVersions = true
        let names = (try? FileManager.default.contentsOfDirectory(atPath: root.path)) ?? []
        for name in names where name != version {
            try? FileManager.default.removeItem(at: root.appendingPathComponent(name))
        }
    }

    /// HEIC with its alpha.
    static func encode(_ image: CGImage) -> Data? {
        let data = NSMutableData()
        guard let out = CGImageDestinationCreateWithData(data, UTType.heic.identifier as CFString, 1, nil) else {
            return nil
        }
        let options = [kCGImageDestinationLossyCompressionQuality: quality] as CFDictionary
        CGImageDestinationAddImage(out, image, options)
        return CGImageDestinationFinalize(out) ? data as Data : nil
    }

    /// Drawn into a bitmap of the engine's format, so that nothing is left to decode
    /// at the first draw on screen. Nil when no pixel is covered: a HEIC cut short
    /// decodes at its full size, all clear.
    static func decode(_ data: Data) -> CGImage? {
        guard let source = CGImageSourceCreateWithData(data as CFData, nil),
              let lazy = CGImageSourceCreateImageAtIndex(source, 0, nil),
              let space = CGColorSpace(name: CGColorSpace.sRGB),
              let context = CGContext(
                data: nil, width: lazy.width, height: lazy.height, bitsPerComponent: 8,
                bytesPerRow: lazy.width * 4, space: space,
                bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)
        else { return nil }
        context.draw(lazy, in: CGRect(x: 0, y: 0, width: lazy.width, height: lazy.height))
        return covers(context) ? context.makeImage() : nil
    }

    /// Stops at the first covered pixel, from the middle rows out, where a stone is.
    private static func covers(_ context: CGContext) -> Bool {
        guard let bytes = context.data?.assumingMemoryBound(to: UInt8.self) else { return false }
        let (width, height, row) = (context.width, context.height, context.bytesPerRow)
        for step in 0...height / 2 {
            for y in [height / 2 + step, height / 2 - step - 1] where y >= 0 && y < height {
                for x in 0..<width where bytes[y * row + x * 4 + 3] != 0 { return true }
            }
        }
        return false
    }
}

#if DEBUG
/// What the tests look through.
extension StonePictureStore {
    /// Lets the writes through one `signal` at a time.
    func holdEachWrite() -> DispatchSemaphore {
        let semaphore = DispatchSemaphore(value: 0)
        writeGate = semaphore
        return semaphore
    }

    /// Stops the reads until the semaphore is signalled.
    func holdReads() -> DispatchSemaphore {
        let semaphore = DispatchSemaphore(value: 0)
        reading.async(flags: .barrier) { semaphore.wait() }
        return semaphore
    }
}
#endif
