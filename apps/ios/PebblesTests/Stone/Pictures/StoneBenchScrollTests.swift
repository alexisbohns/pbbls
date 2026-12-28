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

    @Test("a pass fails for rows not kept, a failed stone, drawing given up or nothing drawn")
    func verdicts() {
        func reason(missing: Int = 0, failed: Int = 0, gaveUp: Bool = false, arrived: Int = 5) -> String? {
            StoneBenchScrollCheck.reason(missing: missing, failed: failed, gaveUp: gaveUp, arrived: arrived)
        }
        #expect(reason() == nil)
        #expect(reason(missing: 3) == "3 rows not on the device")
        #expect(reason(failed: 1) == "1 stones failed")
        #expect(reason(gaveUp: true) == "drawing was given up")
        #expect(reason(arrived: 0) == "no picture arrived")
        #expect(reason(missing: 1, failed: 2) == "2 stones failed, 1 rows not on the device")
    }
}
