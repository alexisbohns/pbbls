import CoreGraphics
import Foundation
import SwiftUI
import Testing
@testable import Pebbles

/// While a stone waits, the same stone at another size stands in, from memory only.
@MainActor
@Suite("Stone picture stand-in", .serialized, .timeLimit(.minutes(1)))
struct StonePictureStandInTests {
    private let tree = [GlyphStroke(d: "M100,30 L100,170", width: 6)]
    private let red = ScreenPixel(204, 76, 51)
    private let joy = ScreenPixel(161, 92, 8)
    private let blue = ScreenPixel(51, 76, 204)
    private let inside = CGPoint(x: 90, y: 90)

    private func pictures(_ painter: FakeStonePainter, root: URL = StoneSamples.folder()) -> StonePictures {
        StonePictures(open: { try await painter.open() }, store: StonePictureStore(root: root, version: "test"))
    }

    /// Has the stone drawn and lets it go: it stays in the memory's cache.
    private func draw(_ job: StoneJob, in pictures: StonePictures) async throws {
        #expect(await pictures.settled(job, within: .seconds(20)))
        try await until { pictures.isIdle }
    }

    private func found(_ job: StoneJob, in pictures: StonePictures) -> CGImage? {
        guard case .ready(let picture) = pictures.look(job) else { return nil }
        return picture
    }

    @Test("the same stone at another size stands in, from the cache or from who holds it")
    func anotherSize() async throws {
        let painter = FakeStonePainter()
        let pictures = pictures(painter)
        let small = StoneSamples.job(strokes: tree, displayed: 34)
        try await draw(small, in: pictures)
        let big = StoneSamples.job(strokes: tree, displayed: 150)
        let cached = try #require(pictures.standIn(for: big))
        #expect(cached === found(small, in: pictures))
        // Looking did not take it from the cache.
        #expect(pictures.standIn(for: big) === cached)

        let ask = pictures.ask(small, away: 0)
        #expect(pictures.standIn(for: big) === cached)
        ask.cancel()
        #expect(found(small, in: pictures) === cached)
    }

    @Test("the nearest larger size is taken first, else the largest smaller one")
    func nearestSize() async throws {
        let painter = FakeStonePainter()
        let pictures = pictures(painter)
        for displayed in [34, 44, 96, 150] {
            try await draw(StoneSamples.job(displayed: displayed), in: pictures)
        }
        let picture = { found(StoneSamples.job(displayed: $0), in: pictures) }
        #expect(pictures.standIn(for: StoneSamples.job(displayed: 56)) === picture(96))
        #expect(pictures.standIn(for: StoneSamples.job(displayed: 200)) === picture(150))
        #expect(pictures.standIn(for: StoneSamples.job(displayed: 30)) === picture(34))
    }

    @Test("never another theme, sign, pebble, emotion, valence or density")
    func neverAnotherStone() async throws {
        let painter = FakeStonePainter()
        let pictures = pictures(painter)
        try await draw(StoneSamples.job(strokes: tree, displayed: 34), in: pictures)
        let others = [
            StoneSamples.job(strokes: tree, displayed: 56, night: true),
            StoneSamples.job(strokes: [GlyphStroke(d: "M30,100 L170,100", width: 6)], displayed: 56),
            StoneSamples.job(displayed: 56),
            StoneSamples.job(2, strokes: tree, displayed: 56),
            StoneSamples.job(families: ["fear"], strokes: tree, displayed: 56),
            StoneSamples.job(intensity: 3, strokes: tree, displayed: 56),
            StoneSamples.job(strokes: tree, displayed: 56, density: 2)
        ]
        for job in others { #expect(pictures.standIn(for: job) == nil) }
    }

    @Test("memory only: a picture kept on the device alone does not stand in")
    func neverFromTheDevice() async throws {
        let painter = FakeStonePainter()
        let pictures = pictures(painter)
        try await draw(StoneSamples.job(displayed: 34), in: pictures)
        pictures.emptyMemory()
        #expect(pictures.standIn(for: StoneSamples.job(displayed: 56)) == nil)
        #expect(pictures.isIdle)
    }

    @Test("on screen the stand-in shows while the stone waits, then the stone, at once")
    func standsInThenIsReplaced() async throws {
        let painter = FakeStonePainter()
        let pictures = pictures(painter)
        try await draw(StoneSamples.job(displayed: 34), in: pictures)
        painter.holdPaints()
        painter.paintBlue()
        // Whatever animates the change, the stone's own view refuses it.
        let screen = try StoneScreen(stone(pictures).transaction { $0.animation = .linear(duration: 30) })
        try await until { painter.painted.count == 2 }
        #expect(screen.pixel(inside).isNear(red))
        painter.releaseAllPaints()
        try await until { pictures.isIdle }
        try await until { !screen.pixel(inside).isNear(red) }
        // No cross-fade: the first pixel that changes is already the new picture's.
        #expect(screen.pixel(inside).isNear(blue))
    }

    @Test("with no stand-in the flat shape shows")
    func noStandInShowsTheOutline() async throws {
        let painter = FakeStonePainter()
        painter.holdPaints()
        let pictures = pictures(painter)
        let screen = try StoneScreen(stone(pictures))
        try await until { painter.painted.count == 1 }
        #expect(screen.pixel(inside).isNear(joy))
        painter.releaseAllPaints()
    }

    @Test("a view that left keeps no stand-in")
    func nothingRetained() async throws {
        let painter = FakeStonePainter()
        let pictures = pictures(painter)
        try await draw(StoneSamples.job(displayed: 34), in: pictures)
        painter.holdPaints()
        let screen = try StoneScreen(stone(pictures))
        try await until { painter.painted.count == 2 }
        #expect(screen.pixel(inside).isNear(red))
        screen.show(Color.clear)
        try await until { pictures.slotCount == 0 }
        pictures.emptyMemory()
        try await Task.sleep(for: StoneHold.grace + .milliseconds(500))
        #expect(pictures.livingPictures == 0)
        painter.releaseAllPaints()
    }

    @Test("a stone that cannot be drawn keeps its stand-in on screen")
    func keptWhenTheDrawingFails() async throws {
        let painter = FakeStonePainter()
        let pictures = pictures(painter)
        try await draw(StoneSamples.job(displayed: 34), in: pictures)
        painter.fail(StoneSamples.job().inputs.pebbleId, with: StoneEngineError.script("no"))
        let screen = try StoneScreen(stone(pictures))
        try await until { pictures.failedCount == 1 && pictures.isIdle }
        // The body that follows the failure has run.
        try await Task.sleep(for: .milliseconds(300))
        #expect(screen.pixel(inside).isNear(red))
    }

    @Test("a failed stone that left keeps no picture either")
    func nothingRetainedAfterAFailure() async throws {
        let painter = FakeStonePainter()
        let pictures = pictures(painter)
        try await draw(StoneSamples.job(displayed: 34), in: pictures)
        painter.fail(StoneSamples.job().inputs.pebbleId, with: StoneEngineError.script("no"))
        let screen = try StoneScreen(stone(pictures))
        try await until { pictures.failedCount == 1 && pictures.isIdle }
        screen.show(Color.clear)
        try await until { pictures.slotCount == 0 }
        pictures.emptyMemory()
        try await Task.sleep(for: StoneHold.grace + .milliseconds(500))
        #expect(pictures.livingPictures == 0)
    }

    private func stone(_ pictures: StonePictures) -> some View {
        StonePictureView(
            inputs: StoneSamples.job(displayed: 56).inputs, size: CGSize(width: 56, height: 56), pictures: pictures)
    }
}
