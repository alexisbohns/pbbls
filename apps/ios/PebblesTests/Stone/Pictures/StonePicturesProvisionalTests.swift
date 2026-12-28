import CoreGraphics
import Foundation
import Testing
@testable import Pebbles

/// A stone drawn grey because the palettes had not loaded is shown, and never kept on the device.
@MainActor
@Suite("Stone picture provisional", .timeLimit(.minutes(1)))
struct StonePicturesProvisionalTests {
    @Test("it is drawn and shown, and nothing is written")
    func shownNotWritten() async throws {
        let painter = FakeStonePainter()
        let root = StoneSamples.folder()
        let pictures = StonePictures(open: { try await painter.open() },
                                     store: StonePictureStore(root: root, version: "test"))
        let job = StoneSamples.job(families: [StoneInputs.unloadedFamily])
        #expect(await pictures.settled(job, within: .seconds(20)))
        try await until { pictures.isIdle }
        #expect(pictures.look(job).isReady)
        #expect(!FileManager.default.fileExists(atPath: root.path))
    }
}
