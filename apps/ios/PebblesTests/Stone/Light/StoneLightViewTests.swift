import CoreGraphics
import Foundation
import Observation
import SwiftUI
import Testing
import UIKit
@testable import Pebbles

@MainActor
@Suite("Stone light view", .serialized, .timeLimit(.minutes(1)))
struct StoneLightViewTests {
    private let inside = CGPoint(x: 90, y: 90)
    private let red = ScreenPixel(204, 76, 51)
    private let blue = ScreenPixel(51, 76, 204)

    /// A phone leaned by the test.
    final class HandTilt: TiltSource {
        private var stream: AsyncStream<SIMD2<Float>>.Continuation?
        private(set) var starts = 0
        private(set) var isRead = false

        func leans() -> AsyncStream<SIMD2<Float>> {
            starts += 1
            let start = starts
            isRead = true
            return AsyncStream { stream in
                self.stream = stream
                stream.onTermination = { _ in
                    Task { @MainActor in if start == self.starts { self.isRead = false } }
                }
            }
        }

        func lean(_ x: Float, _ y: Float) { stream?.yield(SIMD2(x, y)) }
    }

    @Observable
    final class Page {
        var allowed = true
        var phase = ScenePhase.active
        var pebble = 1
        var away: CGFloat = 0
        var isShown = true
    }

    private struct Opened: View {
        let page: Page
        let pictures: StonePictures
        let tilt: HandTilt

        var body: some View {
            if page.isShown {
                StoneLightView(inputs: StoneSamples.job(page.pebble).inputs, size: CGSize(width: 56, height: 56),
                               pictures: pictures, tilt: tilt)
                    .offset(y: page.away)
                    .environment(\.stoneLightAllowed, page.allowed)
                    .environment(\.scenePhase, page.phase)
            }
        }
    }

    private let painter = FakeStonePainter()
    private let tilt = HandTilt()
    private let page = Page()

    private func screen() throws -> (StoneScreen, StonePictures) {
        let pictures = StonePictures(open: { [painter] in try await painter.open() },
                                     store: StonePictureStore(root: StoneSamples.folder()))
        return (try StoneScreen(Opened(page: page, pictures: pictures, tilt: tilt)), pictures)
    }

    @Test("the picture shows until the phone leans, then the light in its place")
    func follows() async throws {
        painter.holdPaints()
        let (screen, pictures) = try screen()
        try await until { painter.painted.count == 1 }
        #expect(tilt.starts == 0)
        painter.releaseAllPaints()
        try await until { screen.pixel(inside).isNear(red) && tilt.isRead }
        tilt.lean(0, 0)
        try await Task.sleep(for: .milliseconds(50))
        #expect(painter.lit.isEmpty)
        tilt.lean(1, 0)
        try await until { screen.pixel(inside).isNear(blue) }
        #expect(painter.lit == painter.painted && pictures.lights.count == 1)
    }

    @Test("a sheet, an app that is left and a stone out of sight stop it, and its image stays",
          arguments: [\Page.allowed, \Page.isActive, \Page.isNear])
    func stops(_ condition: ReferenceWritableKeyPath<Page, Bool>) async throws {
        let (screen, pictures) = try screen()
        try await until { tilt.isRead }
        tilt.lean(1, 0)
        try await until { screen.pixel(inside).isNear(blue) }
        page[keyPath: condition] = false
        try await until { !tilt.isRead && pictures.lights.isEmpty && painter.lightCloses == 1 }
        page[keyPath: condition] = true
        try await until { tilt.isRead && tilt.starts == 2 }
        #expect(screen.pixel(inside).isNear(blue))
    }

    @Test("off under Reduce Motion and Low Power Mode")
    func wanted() {
        #expect(StoneLightView.isWanted(reduceMotion: false, lowPower: false))
        #expect(!StoneLightView.isWanted(reduceMotion: true, lowPower: false))
        #expect(!StoneLightView.isWanted(reduceMotion: false, lowPower: true))
    }

    /// As when Control Center is pulled: the queue is paused by the same change that ends the light.
    @Test("an app that is no longer active, its light moving, gets the last image", arguments: [true, false])
    func inactive(pausedFirst: Bool) async throws {
        let (screen, pictures) = try screen()
        try await until { tilt.isRead }
        // Leaned at each look: on a slow machine a single lean is over before its image is seen.
        // Two moving images in a row: the first of them has been shown.
        var side: Float = 1
        try await until {
            side = -side
            tilt.lean(side, 0)
            return screen.pixel(inside).isNear(blue) && painter.lightDraws.suffix(2) == [true, true]
        }
        if pausedFirst { pictures.setPaused(true) }
        page.phase = .inactive
        if !pausedFirst { pictures.setPaused(true) }
        try await until { painter.lightCloses == 1 && painter.closes == 1 }
        #expect(painter.lightDraws.last == false)
        pictures.setPaused(false)
        page.phase = .active
        try await until { tilt.starts == 2 && tilt.isRead }
        try await until {
            side = -side
            tilt.lean(side, 0)
            return painter.lit.count == 2
        }
    }

    @Test("another pebble in its place shows its own picture, and the first light is closed")
    func anotherPebble() async throws {
        let (screen, _) = try screen()
        try await until { tilt.isRead }
        tilt.lean(1, 0)
        try await until { screen.pixel(inside).isNear(blue) }
        page.pebble = 2
        try await until { screen.pixel(inside).isNear(red) && painter.lightCloses == 1 }
    }

    @Test("a page that goes gives everything back")
    func goes() async throws {
        let (screen, pictures) = try screen()
        try await until { tilt.isRead }
        tilt.lean(1, 0)
        try await until { screen.pixel(inside).isNear(blue) }
        page.isShown = false
        try await until { !tilt.isRead && pictures.lights.isEmpty && painter.lightCloses == 1 }
    }
}

private extension StoneLightViewTests.Page {
    var isActive: Bool {
        get { phase == .active }
        set { phase = newValue ? .active : .inactive }
    }

    var isNear: Bool {
        get { away == 0 }
        set { away = newValue ? 0 : 5000 }
    }
}
