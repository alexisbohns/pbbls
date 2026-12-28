import CoreGraphics
import Foundation
import Testing
@testable import Pebbles

extension StonePicture {
    var isWaiting: Bool { if case .waiting = self { true } else { false } }
    var isFailed: Bool { if case .failed = self { true } else { false } }
    var isReady: Bool { if case .ready = self { true } else { false } }
}

@MainActor
struct PicturesBench {
    /// An ask that is dropped releases its stone: the bench holds them.
    private final class Asks { var all: [StoneAsk] = [] }
    private let asks = Asks()

    let painter = FakeStonePainter()
    let sleeper = ManualSleep()
    let store = StonePictureStore(root: StoneSamples.folder(), version: "test.1")
    let pictures: StonePictures

    init(unsavedLimit: Int = StonePictures.unsavedLimit) {
        let (painter, sleeper) = (painter, sleeper)
        pictures = StonePictures(
            open: { try await painter.open() }, store: store, unsavedLimit: unsavedLimit,
            sleep: { try await sleeper.sleep($0) })
    }

    @discardableResult
    func ask(_ job: StoneJob, away: CGFloat) -> StoneAsk {
        let ask = pictures.ask(job, away: away)
        asks.all.append(ask)
        return ask
    }

    /// Nothing is being read, drawn or written.
    func idle() async throws {
        try await until { pictures.isIdle }
    }

    func ready(_ job: StoneJob) async throws {
        try await until { pictures.look(job).isReady }
    }

    func kept(_ job: StoneJob) -> Bool {
        store.file(for: job).map { FileManager.default.fileExists(atPath: $0.path) } ?? false
    }
}

/// A stone named by its size, so that the painter's record reads as the order.
func stone(_ displayed: Int) -> StoneJob {
    StoneSamples.job(displayed, displayed: displayed)
}
