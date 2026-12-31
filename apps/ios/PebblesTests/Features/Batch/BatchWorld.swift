import Foundation
import ImageIO
import Supabase
import UIKit
import UniformTypeIdentifiers
@testable import Pebbles

/// A phone with photos to keep several at once, its storage and its server.
@MainActor
final class BatchWorld {
    /// Storage: which photos do not go up, how many go at once, what stays.
    @MainActor
    final class Photos: PebbleSnapRepositoryProtocol {
        /// By photo id, one per attempt, in order; an empty queue uploads.
        var failures: [UUID: [Error]] = [:]
        private(set) var uploads: [UUID] = []
        private(set) var discarded: [UUID] = []
        private(set) var mostAtOnce = 0
        private var running = 0
        var onUpload: () -> Void = {}
        /// Holds every upload until `open`.
        var isHeld = false
        private var waiting: [CheckedContinuation<Void, Never>] = []

        func uploadProcessed(_ processed: ProcessedImage, snapId: UUID, userId: UUID) async throws {
            uploads.append(snapId)
            onUpload()
            running += 1
            mostAtOnce = max(mostAtOnce, running)
            defer { running -= 1 }
            if isHeld { await withCheckedContinuation { waiting.append($0) } } else { await Task.yield() }
            guard var left = failures[snapId], !left.isEmpty else { return }
            let failure = left.removeFirst()
            failures[snapId] = left
            throw failure
        }

        func open() {
            isHeld = false
            waiting.forEach { $0.resume() }
            waiting = []
        }

        func discardUnused(snapId: UUID, userId: UUID) async -> DiscardOutcome {
            discarded.append(snapId)
            return .removed
        }

        func deleteFiles(storagePrefix: String) async {}
    }

    let server = FakeMomentServer()
    let photos = Photos()
    lazy var account: UUID? = UUID()
    /// How many times each photo's bytes were asked for, by its place.
    private(set) var loads: [Int: Int] = [:]
    /// Places whose bytes cannot be had.
    var unreadable: Set<Int> = []
    /// What each photo shows, in turn.
    var pictures = [BatchWorld.grey]
    private(set) var achievements = 0
    /// Nil when a moment may be there and nobody knows which.
    private(set) var changed: [UUID?] = []
    /// Holds every save of a text until `openTexts`.
    var holdsTexts = false
    private var heldTexts: [CheckedContinuation<Void, Never>] = []
    var textsWaiting: Int { heldTexts.count }

    static let now = Date(timeIntervalSince1970: 1_798_700_000)

    /// Photo `n` was taken `dates[n]`, and without one it carries no date.
    func batch(_ dates: [String?], rest: Duration = .zero) -> BatchModel {
        BatchModel(
            dates.enumerated().map { place, date in { [self] in
                loads[place, default: 0] += 1
                return unreadable.contains(place) ? nil : Self.jpeg(pictures[place % pictures.count], takenAt: date)
            } },
            now: Self.now,
            server: .init(
                photo: .init(account: { self.account }, photos: photos, store: { _ in self.server.store }),
                saveText: {
                    if self.holdsTexts { await withCheckedContinuation { self.heldTexts.append($0) } }
                    _ = try await self.server.store.save($0)
                }),
            background: .none, rest: rest, haptic: { _ in },
            onAchievements: { self.achievements += 1 }, onChanged: { self.changed.append($0) })
    }

    /// A batch of `count` photos, an hour apart, read and in order.
    func ready(_ count: Int, rest: Duration = .zero) async -> BatchModel {
        let model = batch((0..<count).map { String(format: "2026:12:19 %02d:00:00", $0) }, rest: rest)
        await model.read()
        return model
    }

    /// The same, kept: the first one is being named.
    func kept(_ count: Int, rest: Duration = .zero) async -> BatchModel {
        let model = await ready(count, rest: rest)
        await model.keepAll()
        return model
    }

    func openTexts() {
        holdsTexts = false
        heldTexts.forEach { $0.resume() }
        heldTexts = []
    }

    /// Every save of a text that reached the phone's edge.
    var texts: [SaveMomentPayload] { server.saves.filter { $0.id != nil } }

    /// Lets what runs behind the page finish.
    func settle() async {
        for _ in 0..<200 { await Task.yield() }
    }

    static let grey = UIGraphicsImageRenderer(size: CGSize(width: 8, height: 8)).image { context in
        UIColor.gray.setFill()
        context.fill(CGRect(x: 0, y: 0, width: 8, height: 8))
    }

    static func jpeg(_ image: UIImage, takenAt date: String?) -> Data {
        let output = NSMutableData()
        guard let cgImage = image.cgImage,
              let destination = CGImageDestinationCreateWithData(output, UTType.jpeg.identifier as CFString, 1, nil)
        else { return Data() }
        let exif = date.map { [kCGImagePropertyExifDictionary: [kCGImagePropertyExifDateTimeOriginal: $0]] }
        CGImageDestinationAddImage(destination, cgImage, exif as CFDictionary?)
        CGImageDestinationFinalize(destination)
        return output as Data
    }
}

extension BatchModel {
    /// Typed on the photo on screen.
    func edit(name: String) {
        if let naming { edit(name: name, of: naming.id) }
    }

    func edit(words: String) {
        if let naming { edit(words: words, of: naming.id) }
    }
}
