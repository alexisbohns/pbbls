import CoreGraphics
import Foundation
import JavaScriptCore
import SwiftUI
import Testing
import UIKit
@testable import Pebbles

@MainActor
@Suite("Stone picture view", .serialized, .timeLimit(.minutes(1)))
struct StonePictureViewTests {

    // MARK: - Geometry

    @Test("the picture is one and a half times the longest side, on the stone's centre", arguments: [
        (CGSize(width: 34, height: 27.2), CGRect(x: -8.5, y: -11.9, width: 51, height: 51)),
        (CGSize(width: 44, height: 44), CGRect(x: -11, y: -11, width: 66, height: 66)),
        (CGSize(width: 54, height: 64.5), CGRect(x: -21.375, y: -16.125, width: 96.75, height: 96.75))
    ])
    func frameIsTheStones(size: CGSize, picture: CGRect) {
        let found = StonePictureView.pictureRect(in: size)
        #expect(abs(found.minX - picture.minX) < 1e-9)
        #expect(abs(found.minY - picture.minY) < 1e-9)
        #expect(abs(found.width - picture.width) < 1e-9)
        #expect(abs(found.height - picture.height) < 1e-9)
    }

    @Test("the picture overflows without taking room")
    func overflowTakesNoRoom() {
        let size = CGSize(width: 56, height: 45)
        let host = UIHostingController(rootView: StonePictureView(
            inputs: StoneSamples.job().inputs, size: size, pictures: rig(FakeStonePainter()).pictures))
        #expect(host.sizeThatFits(in: CGSize(width: 400, height: 400)) == size)
    }

    // MARK: - The flat shape

    @Test("the flat shape wears the colour of the main emotion the file knows", arguments: [
        (["peace", "joy"], "#487C5A"), (["nope", "anger"], "#8E4242"), (["nope"], "#868686"), ([], "#868686")
    ])
    func silhouetteColourIsTheMainFamily(families: [String], colour: String) throws {
        let outlines = try #require(StoneOutlines.shared)
        #expect(outlines.colour(of: families) == colour)
    }

    @Test("the flat shape is the script's")
    func outlinesAreTheScripts() throws {
        let url = try #require(Bundle.main.url(forResource: "layout", withExtension: "js"))
        let context = try #require(JSContext())
        context.evaluateScript(try String(contentsOf: url, encoding: .utf8))
        let outlines = try #require(StoneOutlines.shared)
        var inputs = try StoneGolden.stones().map(\.inputs)
        // Every shape, and numbers out of range.
        for positiveness in -2...2 {
            for intensity in 0...4 {
                inputs.append(StoneSamples.job(
                    positiveness: positiveness, intensity: intensity, families: ["new", "fear"]).inputs)
            }
        }
        for stone in inputs {
            let text = try #require(String(bytes: try JSONEncoder().encode(stone), encoding: .utf8))
            let value = try #require(context.objectForKeyedSubscript("stonesOutline")?.call(withArguments: [text]))
            let want = try #require(value.toDictionary())
            let points = try #require(want["points"] as? [[Double]])
            let found = outlines.points(positiveness: stone.positiveness, intensity: stone.intensity)
            try #require(found.count == points.count)
            for (mine, theirs) in zip(found, points) {
                #expect(abs(mine.x - theirs[0]) <= 0.0006 && abs(mine.y - theirs[1]) <= 0.0006)
            }
            #expect(outlines.colour(of: stone.families) == want["colour"] as? String)
        }
    }

    // MARK: - On screen

    /// Inside the shape and inside the red quarter of the fake picture.
    private let inside = CGPoint(x: 90, y: 90)
    /// Inside the shape, where the fake picture is clear.
    private let below = CGPoint(x: 100, y: 118)
    private let red = ScreenPixel(204, 76, 51)
    private let joy = ScreenPixel(161, 92, 8)
    private let ground = ScreenPixel(0, 255, 0)

    @Test("the picture takes the flat shape's place")
    func thePictureTakesItsPlace() async throws {
        let painter = FakeStonePainter()
        painter.holdPaints()
        let rig = rig(painter)
        let screen = try StoneScreen(stone(1, pictures: rig.pictures))
        try await until { painter.painted.count == 1 }
        #expect(screen.pixel(inside).isNear(joy))
        #expect(screen.pixel(below).isNear(joy))
        painter.releaseAllPaints()
        try await until { screen.pixel(inside).isNear(red) }
        #expect(screen.pixel(below).isNear(ground))
    }

    @Test("hidden until drawn, no flat shape is seen before the picture, and one that fails is not lost")
    func nothingBeforeThePicture() async throws {
        let painter = FakeStonePainter()
        painter.holdPaints()
        let rig = rig(painter)
        let screen = try StoneScreen(stone(1, isHiddenUntilDrawn: true, pictures: rig.pictures))
        try await until { painter.painted.count == 1 }
        #expect(screen.pixel(inside).isNear(ground) && screen.pixel(below).isNear(ground))
        painter.releaseAllPaints()
        try await until { screen.pixel(inside).isNear(red) }

        let other = FakeStonePainter()
        other.failPaints([StoneEngineError.script("stones: no")])
        let failing = self.rig(other)
        let shown = try StoneScreen(stone(1, isHiddenUntilDrawn: true, pictures: failing.pictures))
        try await until { shown.pixel(inside).isNear(joy) }
    }

    @Test("a new theme keeps the last picture while the next is drawn")
    func keepsTheLastPictureWhileTheNextIsDrawn() async throws {
        let painter = FakeStonePainter()
        let rig = rig(painter)
        let screen = try StoneScreen(stone(1, pictures: rig.pictures))
        try await until { screen.pixel(inside).isNear(red) }
        painter.holdPaints()
        screen.show(stone(1, night: true, pictures: rig.pictures))
        try await until { painter.painted.count == 2 }
        #expect(painter.painted.last?.night == true)
        #expect(screen.pixel(inside).isNear(red))
        // The flat shape would cover this.
        #expect(screen.pixel(below).isNear(ground))
        painter.releaseAllPaints()
        // And the new one takes its place.
        try await until { screen.pixel(inside).isNear(ScreenPixel(51, 76, 204)) }
    }

    @Test("a view reused for another pebble never shows the former stone")
    func anotherPebbleShowsItsOutline() async throws {
        let painter = FakeStonePainter()
        let rig = rig(painter)
        let screen = try StoneScreen(stone(1, pictures: rig.pictures))
        try await until { screen.pixel(inside).isNear(red) }
        painter.holdPaints()
        screen.show(stone(2, pictures: rig.pictures))
        try await until { painter.painted.count == 2 }
        #expect(screen.pixel(inside).isNear(joy))
        #expect(screen.pixel(below).isNear(joy))
        painter.releaseAllPaints()
    }

    @Test("a stone that cannot be drawn keeps its flat shape, with its sign")
    func failedShowsTheSign() async throws {
        let painter = FakeStonePainter()
        painter.failPaints([StoneEngineError.script("stones: no")])
        let rig = rig(painter)
        let tree = [GlyphStroke(d: "M100,30 L100,170", width: 6)]
        let screen = try StoneScreen(stone(1, strokes: tree, pictures: rig.pictures))
        try await until { screen.pixel(CGPoint(x: 100, y: 100)).isNear(ScreenPixel(255, 255, 255)) }
        #expect(screen.pixel(inside).isNear(joy))
    }

    @Test("a stone is asked for once while on screen, and anew before the former ask is let go")
    func asksWhileOnScreen() async throws {
        let painter = FakeStonePainter()
        painter.holdPaints()
        let rig = rig(painter)
        let screen = try StoneScreen(stone(1, pictures: rig.pictures))
        try await until { painter.painted.count == 1 }
        // The same stone drawn again asks nothing.
        screen.show(stone(1, pictures: rig.pictures))
        try await Task.sleep(for: .milliseconds(200))
        #expect(rig.pictures.askLog == [1])
        screen.show(stone(1, night: true, pictures: rig.pictures))
        try await until { rig.pictures.askLog.count == 3 }
        #expect(rig.pictures.askLog == [1, 2, -1])
        screen.show(Color.clear)
        try await until { rig.pictures.slotCount == 0 }
        painter.releaseAllPaints()
    }

    // MARK: - Support

    struct Rig {
        let pictures: StonePictures
    }

    func rig(_ painter: FakeStonePainter) -> Rig {
        let store = StonePictureStore(root: StoneSamples.folder(), version: "test")
        return Rig(pictures: StonePictures(open: { try await painter.open() }, store: store))
    }

    /// A joy stone, 56 points square.
    private func stone(
        _ number: Int, strokes: [GlyphStroke]? = nil, night: Bool = false, isHiddenUntilDrawn: Bool = false,
        pictures: StonePictures
    ) -> some View {
        StonePictureView(
            inputs: StoneSamples.job(number, strokes: strokes).inputs, size: CGSize(width: 56, height: 56),
            isHiddenUntilDrawn: isHiddenUntilDrawn, pictures: pictures)
            // Always, so that a new theme is the same view.
            .environment(\.colorScheme, night ? .dark : .light)
    }
}

struct ScreenPixel: CustomStringConvertible {
    let red, green, blue: Int

    init(_ red: Int, _ green: Int, _ blue: Int) {
        (self.red, self.green, self.blue) = (red, green, blue)
    }

    func isNear(_ other: ScreenPixel) -> Bool {
        max(abs(red - other.red), abs(green - other.green), abs(blue - other.blue)) <= 6
    }

    var description: String { "(\(red), \(green), \(blue))" }
}

/// A view in a window, of 200 points square unless said, on green, looked at pixel by pixel.
@MainActor
final class StoneScreen {
    private let window: UIWindow
    private let host: UIHostingController<AnyView>

    init(_ view: some View, size: CGSize = CGSize(width: 200, height: 200)) throws {
        let scene = try #require(UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first)
        host = UIHostingController(rootView: Self.onGreen(view))
        window = UIWindow(windowScene: scene)
        window.frame = CGRect(origin: .zero, size: size)
        window.rootViewController = host
        window.isHidden = false
    }

    func show(_ view: some View) { host.rootView = Self.onGreen(view) }

    /// The first scroll view on the screen, as UIKit has it.
    var scroll: UIScrollView? {
        func find(_ view: UIView) -> UIScrollView? {
            view as? UIScrollView ?? view.subviews.lazy.compactMap { find($0) }.first
        }
        return find(window)
    }

    private static func onGreen(_ view: some View) -> AnyView {
        AnyView(ZStack {
            Color(.sRGB, red: 0, green: 1, blue: 0, opacity: 1)
            view
        }.ignoresSafeArea())
    }

    func image(updated: Bool = true) -> UIImage {
        let format = UIGraphicsImageRendererFormat()
        format.scale = 3
        format.preferredRange = .standard
        return UIGraphicsImageRenderer(size: window.bounds.size, format: format).image { _ in
            window.drawHierarchy(in: window.bounds, afterScreenUpdates: updated)
        }
    }

    func pixel(_ point: CGPoint, updated: Bool = true) -> ScreenPixel {
        image(updated: updated).cgImage.map { ScreenPixel(of: $0, at: point, scale: 3) } ?? ScreenPixel(0, 0, 0)
    }

    /// The scroll view under the SwiftUI one, once it is there.
    func scrollView() async -> UIScrollView? {
        func find(_ view: UIView) -> UIScrollView? {
            (view as? UIScrollView) ?? view.subviews.lazy.compactMap(find).first
        }
        for _ in 0..<100 {
            if let found = find(host.view) { return found }
            try? await Task.sleep(for: .milliseconds(10))
        }
        return nil
    }
}

extension ScreenPixel {
    /// The middle device pixel of a point of a rendered image.
    init(of shot: CGImage, at point: CGPoint, scale: CGFloat) {
        var bytes = [UInt8](repeating: 0, count: 4)
        bytes.withUnsafeMutableBytes { memory in
            guard let space = CGColorSpace(name: CGColorSpace.sRGB),
                  let context = CGContext(
                    data: memory.baseAddress, width: 1, height: 1, bitsPerComponent: 8, bytesPerRow: 4,
                    space: space, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)
            else { return }
            let height = CGFloat(shot.height)
            context.draw(shot, in: CGRect(
                x: -(point.x * scale), y: point.y * scale + 1 - height,
                width: CGFloat(shot.width), height: height))
        }
        self.init(Int(bytes[0]), Int(bytes[1]), Int(bytes[2]))
    }
}
