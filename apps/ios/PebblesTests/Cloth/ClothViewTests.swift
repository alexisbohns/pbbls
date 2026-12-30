import CoreGraphics
import SwiftUI
import Testing
import UIKit
@testable import Pebbles

@Suite("Cloth view", .serialized, .timeLimit(.minutes(1)))
@MainActor
struct ClothViewTests {
    private let bench = ClothPicturesBench()
    private var painter: FakeClothPainter { bench.painter }

    /// 100 points square, so from 50 to 150 on the screen, and its picture from 38.
    private func band(_ centre: Double = 50, width: Double = 100) -> ClothPiece {
        .band(ClothBand(
            width: width, height: 100, centre: centre, ends: true, marks: [], names: .init(top: 60, height: 26)))
    }

    private func cloth(
        _ piece: ClothPiece? = nil, name: String = "Elio", night: Bool = false, density: Double = 3,
        awaited: ClothView.Awaited = .flat
    ) -> some View {
        ClothView(
            piece: piece ?? band(), names: [ClothName(text: name, centre: 50, size: 16)], awaited: awaited,
            pictures: bench.pictures)
            // Always, so that a new theme or screen is the same view.
            .environment(\.colorScheme, night ? .dark : .light)
            .environment(\.displayScale, density)
    }

    // The fake picture is 32 pixels wide: colour in its first quarter, nothing under the cloth's middle.
    private let corner = CGPoint(x: 40, y: 40)
    private let middle = CGPoint(x: 100, y: 80)
    private let ground = ScreenPixel(0, 255, 0)
    private let day = ScreenPixel(204, 76, 51)
    private let night = ScreenPixel(51, 76, 204)

    private func flat(night: Bool = false) -> ScreenPixel {
        let cloth = ClothFlatRules.cotton(night: night).cloth
        let level = { (part: Double) in Int((part * 255).rounded()) }
        return ScreenPixel(level(cloth.red), level(cloth.green), level(cloth.blue))
    }

    private func showsFlat(_ screen: StoneScreen, night: Bool = false) -> Bool {
        screen.pixel(middle).isNear(flat(night: night)) && screen.pixel(corner).isNear(ground)
    }

    private func shows(_ picture: ScreenPixel, _ screen: StoneScreen) -> Bool {
        screen.pixel(corner).isNear(picture) && screen.pixel(middle).isNear(ground)
    }

    @Test("it takes the cloth's own room, and no more")
    func sizeIsTheCloths() throws {
        for piece in [
            band(), .tongue(ClothTongue(end: .split)), try ClothGolden.patch(radius: 31), try ClothGolden.sand("leger")
        ] {
            let host = UIHostingController(rootView: ClothView(piece: piece, pictures: bench.pictures))
            for room in [40.0, 2000] {
                #expect(host.sizeThatFits(in: CGSize(width: room, height: room)) == piece.size)
            }
        }
    }

    @Test("the flat cloth stays while the engine does not open")
    func staysFlat() async throws {
        painter.hold()
        let screen = try StoneScreen(cloth())
        try await until { painter.opens == 1 }
        #expect(showsFlat(screen))
        #expect(bench.pictures.waiting == 1)
        painter.release()
    }

    @Test("the flat cloth stays when the picture cannot be drawn")
    func staysFlatAfterAFailure() async throws {
        painter.failPaints([ClothError.script("cloth: no")])
        let screen = try StoneScreen(cloth())
        try await until { painter.painted.count == 1 && bench.pictures.isIdle }
        #expect(showsFlat(screen))
    }

    @Test("awaited with nothing, no flat cloth is seen before the picture")
    func nothingBeforeThePicture() async throws {
        painter.hold()
        let screen = try StoneScreen(cloth(awaited: .nothing))
        try await until { painter.opens == 1 }
        #expect(screen.pixel(middle).isNear(ground) && screen.pixel(corner).isNear(ground))
        painter.release()
        try await until { shows(day, screen) }
    }

    @Test("awaited with nothing, a cloth that cannot be drawn is still seen flat")
    func flatAfterAFailure() async throws {
        painter.failPaints([ClothError.script("cloth: no")])
        let screen = try StoneScreen(cloth(awaited: .nothing))
        try await until { showsFlat(screen) }
    }

    @Test("the picture takes its place, around the cloth", arguments: [LayoutDirection.leftToRight, .rightToLeft])
    func thePictureTakesItsPlace(direction: LayoutDirection) async throws {
        let screen = try StoneScreen(cloth().environment(\.layoutDirection, direction))
        try await until { shows(day, screen) }
        #expect(screen.pixel(CGPoint(x: 37, y: 40)).isNear(ground) && screen.pixel(CGPoint(x: 39, y: 39)).isNear(day))
        #expect(painter.painted.map(\.density) == [3])
    }

    @Test("a picture already in memory is there at the first frame")
    func firstFrame() async throws {
        let names = [ClothName(text: "Elio", centre: 50, size: 16)]
        let job = ClothJob(piece: band(), names: names, density: 3, night: false)
        #expect(await bench.pictures.picture(job) != nil)
        // It runs no task: what it shows is the first body alone.
        let renderer = ImageRenderer(content: cloth().padding(50).background(Color(cgColor: UIColor.green.cgColor)))
        renderer.scale = 3
        let shot = try #require(renderer.cgImage)
        #expect(ScreenPixel(of: shot, at: corner, scale: 3).isNear(day))
        #expect(ScreenPixel(of: shot, at: middle, scale: 3).isNear(ground))
    }

    @Test("a denser screen asks for three pixels a point, no more")
    func densityIsBounded() async throws {
        painter.hold()
        let screen = try StoneScreen(cloth(density: 4))
        try await until { painter.opens == 1 }
        painter.release()
        try await until { painter.painted.count == 1 }
        #expect(painter.painted.first?.density == 3)
        withExtendedLifetime(screen) {}
    }

    @Test("when the night changes, the last picture stays until the next is ready")
    func nightKeepsTheLastPicture() async throws {
        let screen = try StoneScreen(cloth())
        try await until { shows(day, screen) }
        painter.hold()
        screen.show(cloth(night: true))
        try await until { painter.painted.count == 2 }
        #expect(shows(day, screen))
        painter.release()
        try await until { shows(night, screen) }
    }

    @Test("a picture just shown stays when the night changes at once")
    func nightKeepsAPictureJustShown() async throws {
        painter.hold()
        let screen = try StoneScreen(cloth())
        try await until { painter.opens == 1 }
        let names = [ClothName(text: "Elio", centre: 50, size: 16)]
        let job = ClothJob(piece: band(), names: names, density: 3, night: false)
        var seen: [Bool] = []
        // Told as the picture enters memory, before the view's task, which waits for it, can go on.
        withObservationTracking { _ = bench.pictures.look(job) } onChange: {
            MainActor.assumeIsolated {
                painter.hold()
                // Another screen for the same picture: the view looks at memory now.
                screen.show(cloth(density: 4))
                seen.append(shows(day, screen))
                screen.show(cloth(night: true, density: 4))
                seen.append(shows(day, screen))
            }
        }
        painter.release()
        try await until { painter.painted.count == 2 }
        #expect(seen == [true, true])
        #expect(shows(day, screen))
        painter.release()
        try await until { shows(night, screen) }
    }

    @Test("a night that cannot be drawn does not keep the day's picture")
    func nightThatFails() async throws {
        let screen = try StoneScreen(cloth())
        try await until { shows(day, screen) }
        painter.failPaints([ClothError.script("cloth: no")])
        screen.show(cloth(night: true))
        try await until { showsFlat(screen, night: true) }
    }

    @Test("another cloth, other people or another screen never show the last picture", arguments: 0..<4)
    func neverAnothersPicture(change: Int) async throws {
        let screen = try StoneScreen(cloth())
        try await until { shows(day, screen) }
        painter.hold()
        switch change {
        case 0: screen.show(cloth(band(40)))
        case 1: screen.show(cloth(name: "Jules"))
        case 2: screen.show(cloth(density: 2))
        default: screen.show(cloth(band(40), night: true))
        }
        try await until { painter.painted.count == 2 }
        #expect(showsFlat(screen, night: change == 3))
        painter.release()
        try await until { shows(change == 3 ? night : day, screen) }
    }

    @Test("a picture that memory drops stays on the screen")
    func holdsItsPicture() async throws {
        let screen = try StoneScreen(cloth())
        try await until { shows(day, screen) }
        bench.pictures.dropMemory()
        try #require(bench.pictures.look(painter.painted[0]) == nil)
        for _ in 0..<5 { await Task.yield() }
        #expect(shows(day, screen))
        #expect(painter.painted.count == 1)
    }

    @Test("sign-out takes the names off the screen, and the next session asks again")
    func signOut() async throws {
        let screen = try StoneScreen(cloth())
        try await until { shows(day, screen) }
        bench.pictures.forget()
        try await until { showsFlat(screen) }
        #expect(painter.painted.count == 1)
        painter.hold()
        bench.pictures.sessionStarted()
        try await until { painter.opens == 2 }
        // Nothing of the former session was held.
        #expect(showsFlat(screen))
        painter.release()
        try await until { shows(day, screen) }
    }

    @Test("a session that starts at once never shows the former one's cloth")
    func sessionsWithNothingBetween() async throws {
        let screen = try StoneScreen(cloth())
        try await until { shows(day, screen) }
        painter.hold()
        bench.pictures.forget()
        bench.pictures.sessionStarted()
        #expect(showsFlat(screen))
        try await until { painter.opens == 2 }
        #expect(showsFlat(screen))
        painter.release()
        try await until { shows(day, screen) }
    }
}
