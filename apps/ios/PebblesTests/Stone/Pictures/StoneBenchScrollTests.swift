import Foundation
import Testing
@testable import Pebbles

/// What lets `scroll.json` be believed: that stones were drawn and kept.
@MainActor
@Suite("Stone scroll bench", .timeLimit(.minutes(1)))
struct StoneBenchScrollTests {

    @Test("the pictures count what was asked, drawn and read")
    func tally() async throws {
        let painter = FakeStonePainter()
        let failing = StoneSamples.job(2)
        painter.fail(failing.inputs.pebbleId, with: StoneEngineError.script("stones: no"))
        let store = StonePictureStore(root: StoneSamples.folder(), version: "test")
        let pictures = StonePictures(open: { try await painter.open() }, store: store)
        let asks = [StoneSamples.job(1), failing].map { pictures.ask($0, away: 0) }
        // A second ask of a stone already asked for is not one stone more.
        let again = pictures.ask(StoneSamples.job(1), away: 0)
        try await until { pictures.isIdle }
        #expect(pictures.tally.asked == 2)
        #expect(pictures.tally.drawn == 1)
        #expect(pictures.tally.read == 0)
        #expect(pictures.failedCount == 1)
        #expect(!pictures.gaveUp)
        (asks + [again]).forEach { $0.cancel() }

        let later = StonePictures(open: { try await painter.open() }, store: store)
        let ask = later.ask(StoneSamples.job(1), away: 0)
        try await until { later.isIdle }
        #expect(later.tally.read == 1)
        #expect(later.tally.drawn == 0)
        ask.cancel()
    }

    @Test("only the rows with a picture on the device count as kept")
    func rowsOnDevice() async throws {
        let store = StonePictureStore(root: StoneSamples.folder(), version: "test")
        let jobs = (1...3).map { StoneSamples.job($0) }
        await store.write(try StoneSamples.picture(), for: jobs[0], epoch: store.epoch)
        await store.write(try StoneSamples.picture(), for: jobs[2], epoch: store.epoch)
        #expect(await StoneBenchScrollCheck.onDevice(jobs, in: store) == 2)
    }

    @Test("a pass fails for rows not kept, a failed stone, drawing given up or too few pictures")
    func verdicts() {
        func reason(
            missing: Int = 0, failed: Int = 0, gaveUp: Bool = false, unseen: Bool = false,
            arrived: Int = 5, expected: Int = 1
        ) -> String? {
            StoneBenchScrollCheck.reason(StoneBenchScrollCheck.Found(
                missingRows: missing, failed: failed, gaveUp: gaveUp, stonesNeverCame: unseen,
                arrived: arrived, expected: expected))
        }
        #expect(reason() == nil)
        #expect(reason(missing: 3) == "3 rows not on the device")
        #expect(reason(failed: 1) == "1 stones failed")
        #expect(reason(gaveUp: true) == "drawing was given up")
        #expect(reason(unseen: true) == "stones on screen never came")
        #expect(reason(arrived: 0) == "no picture arrived")
        #expect(reason(arrived: 799, expected: 800) == "799 pictures arrived of 800")
        #expect(reason(arrived: 0, expected: 0) == nil)
        #expect(reason(missing: 1, failed: 2) == "2 stones failed, 1 rows not on the device")
    }

    @Test("the memory pass fails for more pictures, or more memory, than the cache and a screen")
    func memoryVerdict() {
        #expect(StoneBenchScrollCheck.memoryReason(alive: 209, keptMB: 90, onScreen: 11) == nil)
        #expect(StoneBenchScrollCheck.memoryReason(alive: 210, keptMB: 90, onScreen: 11)
            == "210 pictures alive, over 209")
        #expect(StoneBenchScrollCheck.memoryReason(alive: 11, keptMB: 182, onScreen: 11)
            == "182 MB kept, over 96")
    }

    @Test("late frames are counted by the frames missed at 60 Hz", arguments: [
        (16.7, 0), (24.9, 0), (33.3, 1), (41.0, 1), (50.0, 2), (66.7, 3)
    ])
    func lateFrames(gap: Double, missed: Int) {
        var pass = StoneBenchScrollFigures.Pass()
        pass.count(gap: gap)
        #expect(pass.frames == 1)
        #expect(pass.missedOneOrMore == (missed >= 1 ? 1 : 0))
        #expect(pass.missedTwoOrMore == (missed >= 2 ? 1 : 0))
        #expect(pass.missedThreeOrMore == (missed >= 3 ? 1 : 0))
    }
}
