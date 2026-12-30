import SwiftUI
import Testing
import UIKit
@testable import Pebbles

@Suite("Pebble band view", .serialized, .timeLimit(.minutes(1)))
@MainActor
struct PebbleBandViewTests {
    private let bench = ClothPicturesBench()
    private var painter: FakeClothPainter { bench.painter }

    private static let screen = CGSize(width: 402, height: 400)
    /// In the band, which the screen's middle holds: its top is at 127.
    private let probe = CGPoint(x: 150, y: 177)
    private let ground = ScreenPixel(0, 255, 0)
    /// The fake picture's first quarter, by day, and what is seen there of a picture half as wide.
    private let former = ScreenPixel(204, 76, 51)
    private let next = ScreenPixel(26, 191, 89)

    private static let strokes = [GlyphStroke(d: "M 40,40 L 160,160", width: 6)]

    private static func person(_ name: String, drawn: Bool = false) -> PebbleBand.Person {
        PebbleBand.Person(id: name, name: name, strokes: drawn ? strokes : nil)
    }

    private func band(_ people: [PebbleBand.Person], text: DynamicTypeSize = .large) -> some View {
        PebbleBandView(people: people, pictures: bench.pictures)
            .environment(\.colorScheme, .light)
            .environment(\.displayScale, 3)
            .dynamicTypeSize(text)
    }

    private func window(_ view: some View) throws -> StoneScreen {
        try StoneScreen(view, size: Self.screen)
    }

    private func shows(_ pixel: ScreenPixel, _ screen: StoneScreen) -> Bool {
        screen.pixel(probe).isNear(pixel)
    }

    @Test("its height is held before any picture, and nothing is drawn in it", arguments: [
        (DynamicTypeSize.large, 146.0), (.accessibility3, 159.0)
    ])
    func heldFromTheFirstFrame(text: DynamicTypeSize, height: Double) async throws {
        painter.hold()
        let people = [Self.person("Mara")]
        let host = UIHostingController(rootView: band(people, text: text))
        #expect(host.sizeThatFits(in: CGSize(width: 402, height: 2000)) == CGSize(width: 402, height: height))
        let screen = try window(band(people, text: text))
        try await until { painter.opens == 1 }
        for x in [20.0, 201, 380] {
            #expect(screen.pixel(CGPoint(x: x, y: 200)).isNear(ground))
        }
        painter.release()
    }

    @Test("the former band stays until the next is drawn, then gives way with nothing between")
    func noBlink() async throws {
        painter.draw(side: 1200)
        let screen = try window(band([Self.person("Mara"), Self.person("Elio")]))
        try await until { shows(former, screen) }
        painter.hold()
        painter.draw(side: 600)
        screen.show(band([Self.person("Mara", drawn: true), Self.person("Elio")]))
        try await until { painter.painted.count == 2 }
        #expect(shows(former, screen))
        painter.release()
        while !shows(next, screen) {
            try #require(shows(former, screen))
            try await Task.sleep(for: .milliseconds(2))
        }
    }

    @Test("a next band that cannot be drawn takes the former one's place all the same")
    func nextCannotBeDrawn() async throws {
        painter.draw(side: 1200)
        let screen = try window(band([Self.person("Mara")]))
        try await until { shows(former, screen) }
        painter.failPaints([ClothError.script("cloth: no")])
        screen.show(band([Self.person("Elio")]))
        // Its flat shape, not the former picture.
        try await until { painter.painted.count == 2 && !shows(former, screen) && !shows(ground, screen) }
    }

    @Test("only the width given is ever asked for")
    func oneAskOnly() async throws {
        let screen = try window(band([Self.person("Mara")]))
        try await until { !painter.painted.isEmpty && bench.pictures.isIdle }
        let widths = painter.painted.map { job -> Double? in
            guard case .band(let band) = job.piece else { return nil }
            return band.width
        }
        #expect(widths == [402])
        withExtendedLifetime(screen) {}
    }

    /// People enough to be wider than the screen from six on.
    private static func crowd(_ count: Int) -> [PebbleBand.Person] {
        (0..<count).map { person("P\($0)") }
    }

    /// Nothing can be drawn, so the flat cloth stands for each band: it is as wide as its cloth.
    private func flatCrowd() throws -> StoneScreen {
        painter.failPaints(Array(repeating: ClothError.script("cloth: no"), count: 3))
        return try window(band(Self.crowd(12)))
    }

    /// The cloth's two ends of the screen, near its top, where nothing is sewn.
    private func edges(_ screen: StoneScreen) -> [ScreenPixel] {
        [1.0, 401].map { screen.pixel(CGPoint(x: $0, y: 147)) }
    }

    private func covered(_ screen: StoneScreen) -> Bool {
        edges(screen).allSatisfy { !$0.isNear(ground) }
    }

    private func scrollToEnd(_ screen: StoneScreen) async throws -> UIScrollView {
        try await until { covered(screen) && (screen.scroll?.contentSize.width ?? 0) > 402 }
        let scroll = try #require(screen.scroll)
        scroll.setContentOffset(CGPoint(x: scroll.contentSize.width - 402, y: 0), animated: false)
        try await Task.sleep(for: .milliseconds(500))
        #expect(covered(screen))
        return scroll
    }

    @Test("scrolled to its end, a band left with two people is on the screen, at its place")
    func shrinksToFit() async throws {
        let screen = try flatCrowd()
        let scroll = try await scrollToEnd(screen)
        screen.show(band(Self.crowd(2)))
        try await until { painter.painted.count == 2 }
        try await Task.sleep(for: .milliseconds(800))
        #expect(covered(screen), "offset \(scroll.contentOffset.x), content \(scroll.contentSize.width)")
    }

    @Test("scrolled to its end, a band left with eight people ends at the screen's edge, its last stop")
    func shrinksAndStillScrolls() async throws {
        let screen = try flatCrowd()
        let scroll = try await scrollToEnd(screen)
        let former = scroll.contentSize.width
        screen.show(band(Self.crowd(8)))
        try await until { painter.painted.count == 2 }
        try await Task.sleep(for: .milliseconds(800))
        #expect(scroll.contentSize.width > 402 && scroll.contentSize.width < former)
        #expect(covered(screen))
        print("shrunk 12 to 8: offset \(scroll.contentOffset.x), end \(scroll.contentSize.width - 402), "
            + "former end \(former - 402)")
    }

    @Test("after a sign-out it is gone, and in the next session its own picture comes, not the former one")
    func nextSession() async throws {
        painter.draw(side: 1200)
        let screen = try window(band([Self.person("Mara")]))
        try await until { shows(former, screen) }
        bench.pictures.forget()
        try await until { shows(ground, screen) }
        painter.hold()
        painter.draw(side: 600)
        bench.pictures.sessionStarted()
        // A sign-out closed the engine: the next one is held as it opens.
        try await until { painter.opens == 2 }
        #expect(shows(ground, screen))
        painter.release()
        while !shows(next, screen) {
            try #require(!shows(former, screen))
            try await Task.sleep(for: .milliseconds(2))
        }
    }

    @Test("memory dropped while the former band is shown does not make it blink")
    func memoryDropped() async throws {
        painter.draw(side: 1200)
        let screen = try window(band([Self.person("Mara"), Self.person("Elio")]))
        try await until { shows(former, screen) && bench.pictures.isIdle }
        painter.hold()
        painter.draw(side: 600)
        screen.show(band([Self.person("Mara", drawn: true), Self.person("Elio")]))
        try await until { painter.painted.count == 2 }
        bench.pictures.dropMemory()
        for _ in 0..<20 {
            try #require(shows(former, screen))
            try await Task.sleep(for: .milliseconds(5))
        }
        painter.release()
        while !shows(next, screen) {
            try #require(shows(former, screen))
            try await Task.sleep(for: .milliseconds(2))
        }
    }

    @Test("without people it is gone at once, and whoever comes next starts from nothing")
    func leavesWithItsPeople() async throws {
        painter.draw(side: 1200)
        let screen = try window(band([Self.person("Mara"), Self.person("Elio")]))
        try await until { shows(former, screen) }
        screen.show(band([]))
        // Never a half of it: a fade would be neither.
        while !shows(ground, screen) {
            try #require(shows(former, screen))
            try await Task.sleep(for: .milliseconds(2))
        }
        #expect(UIHostingController(rootView: band([])).sizeThatFits(in: Self.screen).height == 0)
        painter.hold()
        screen.show(band([Self.person("Jules")]))
        try await until { painter.painted.count == 2 }
        #expect(shows(ground, screen))
        painter.release()
    }
}
