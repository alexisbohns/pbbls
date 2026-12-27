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
    private let reading = DispatchQueue(
        label: "app.pbbls.stones.read", qos: .userInitiated, autoreleaseFrequency: .workItem)
    private let writing = DispatchQueue(
        label: "app.pbbls.stones.write", qos: .utility, autoreleaseFrequency: .workItem)
    private let files = NSLock()
    private let clears = OSAllocatedUnfairLock(initialState: 0)
    /// Under `files`.
    private var prunedOldVersions = false

    init(root: URL, version: String = StonePictureKey.version) {
        self.root = root
        self.version = version
    }

    /// The purge count: take it when a write is asked for.
    var epoch: Int { clears.withLock { $0 } }

    func file(for job: StoneJob) -> URL {
        root.appendingPathComponent(version, isDirectory: true)
            .appendingPathComponent(StonePictureKey.name(job) + ".heic")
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
        let url = file(for: job)
        guard FileManager.default.fileExists(atPath: url.path) else { return nil }
        do {
            let picture = Self.decode(try Data(contentsOf: url))
            if picture == nil { Self.logger.error("a kept stone is no picture") }
            return picture
        } catch {
            Self.logger.error("kept stone unreadable: \(error.localizedDescription, privacy: .private)")
            return nil
        }
    }

    private func keep(_ image: CGImage, for job: StoneJob, epoch: Int) {
        guard let data = Self.encode(image) else {
            Self.logger.error("a stone did not encode")
            return
        }
        let url = file(for: job)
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
    /// at the first draw on screen.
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
        return context.makeImage()
    }
}
