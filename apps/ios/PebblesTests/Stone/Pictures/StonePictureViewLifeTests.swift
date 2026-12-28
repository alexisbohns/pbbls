import CoreGraphics
import Foundation
import Observation
import SwiftUI
import Testing
import UIKit
@testable import Pebbles

/// What a stone does when it is covered, moved, mirrored or missing its files.
@MainActor
@Suite("Stone picture view, its life", .serialized, .timeLimit(.minutes(1)))
struct StonePictureViewLifeTests {
    private let inside = CGPoint(x: 90, y: 90)
    private let below = CGPoint(x: 100, y: 118)
    private let red = ScreenPixel(204, 76, 51)
    private let blue = ScreenPixel(51, 76, 204)
    private let joy = ScreenPixel(161, 92, 8)
    private let ground = ScreenPixel(0, 255, 0)

    @Observable
    final class Cover {
        var covered = false
        var night = false
    }

    /// A stone on a tab that another can cover: it disappears, and its state stays.
    private struct Coverable: View {
        @Bindable var cover: Cover
        let pictures: StonePictures

        var body: some View {
            TabView(selection: $cover.covered) {
                ZStack {
                    Color(.sRGB, red: 0, green: 1, blue: 0, opacity: 1)
                    StonePictureView(
                        inputs: StoneSamples.job().inputs, size: CGSize(width: 56, height: 56), pictures: pictures)
                        .environment(\.colorScheme, cover.night ? .dark : .light)
                }
                .ignoresSafeArea()
                .toolbar(.hidden, for: .tabBar)
                .tag(false)
                Color.black.toolbar(.hidden, for: .tabBar).tag(true)
            }
        }
    }

    @Test("a stone covered then seen again is asked again and not drawn again")
    func disappearThenReappear() async throws {
        let painter = FakeStonePainter()
        let pictures = pictures(painter)
        let cover = Cover()
        let screen = try StoneScreen(Coverable(cover: cover, pictures: pictures))
        try await until { screen.pixel(inside).isNear(red) }
        cover.covered = true
        try await until { pictures.slotCount == 0 }
        cover.covered = false
        try await until { pictures.slotCount == 1 && screen.pixel(inside).isNear(red) }
        #expect(painter.painted.count == 1)
    }

    @Test("a theme changed while covered shows the former picture on return")
    func changeWhileCovered() async throws {
        let painter = FakeStonePainter()
        let pictures = pictures(painter)
        let cover = Cover()
        let screen = try StoneScreen(Coverable(cover: cover, pictures: pictures))
        try await until { screen.pixel(inside).isNear(red) }
        cover.covered = true
        try await until { pictures.slotCount == 0 }
        painter.holdPaints()
        cover.night = true
        cover.covered = false
        try await until { painter.painted.count == 2 }
        // The tab fades in.
        try await until { screen.pixel(CGPoint(x: 30, y: 30)).isNear(ground) }
        #expect(screen.pixel(inside).isNear(red))
        #expect(screen.pixel(below).isNear(ground))
        painter.releaseAllPaints()
        try await until { screen.pixel(inside).isNear(blue) }
    }

    @Test("a frame that is not square: the shape and the picture overflow it")
    func nonSquare() async throws {
        let painter = FakeStonePainter()
        painter.holdPaints()
        let pictures = pictures(painter)
        let screen = try StoneScreen(StonePictureView(
            inputs: StoneSamples.job().inputs, size: CGSize(width: 56, height: 34), pictures: pictures))
        // Under the frame, which ends at 117, inside the square shape, which ends at 128.
        try await until { painter.painted.count == 1 }
        #expect(screen.pixel(CGPoint(x: 100, y: 120)).isNear(joy))
        painter.releaseAllPaints()
        // Above and left of the frame, inside the picture.
        try await until { screen.pixel(CGPoint(x: 70, y: 70)).isNear(red) }
    }

    @Test("a right to left screen does not mirror the stone")
    func rightToLeft() async throws {
        let painter = FakeStonePainter()
        let pictures = pictures(painter)
        let screen = try StoneScreen(StonePictureView(
            inputs: StoneSamples.job().inputs, size: CGSize(width: 56, height: 56), pictures: pictures)
            .environment(\.layoutDirection, .rightToLeft))
        try await until { screen.pixel(inside).isNear(red) }
    }

    @Test("a stone that waits tells where it is, a ready one does not")
    func noPositionOnceReady() async throws {
        let painter = FakeStonePainter()
        painter.holdPaints()
        let pictures = pictures(painter)
        let job = StoneJob(
            inputs: StoneSamples.job().inputs, density: Double(min(UIScreen.main.scale, 3)), night: false)
        func stone(down: CGFloat) -> some View {
            StonePictureView(inputs: job.inputs, size: CGSize(width: 56, height: 56), pictures: pictures)
                .offset(y: down)
        }
        let screen = try StoneScreen(stone(down: 0))
        try await until { pictures.distances(job).first.map { $0 > 0 } ?? false }
        let before = pictures.distances(job)
        screen.show(stone(down: 40))
        try await until { pictures.distances(job) != before }
        painter.releaseAllPaints()
        try await until { screen.pixel(CGPoint(x: 90, y: 130)).isNear(red) }
        let ready = pictures.distances(job)
        screen.show(stone(down: 0))
        try await until { screen.pixel(CGPoint(x: 90, y: 90)).isNear(red) }
        try await Task.sleep(for: .milliseconds(200))
        #expect(pictures.distances(job) == ready)
    }

    @Test("without the outlines' file, a grey shape holds the place")
    func greyWithoutTheFile() throws {
        let screen = try StoneScreen(
            StoneSilhouette(inputs: StoneSamples.job().inputs, signed: false, outlines: nil)
                .frame(width: 56, height: 56))
        #expect(screen.pixel(CGPoint(x: 100, y: 100)).isNear(ScreenPixel(134, 134, 134)))
        #expect(screen.pixel(CGPoint(x: 74, y: 74)).isNear(ground))
    }

    @Test("a sign is parsed once")
    func signParsedOnce() {
        let cache = StoneSignCache()
        let tree = [GlyphStroke(d: "M100,30 L100,170", width: 6)]
        let first = cache.path(for: tree)
        #expect(cache.path(for: tree) === first)
        #expect(cache.path(for: [GlyphStroke(d: "M0,0 L10,10", width: 6)]) !== first)
    }

    private func pictures(_ painter: FakeStonePainter) -> StonePictures {
        StonePictures(
            open: { try await painter.open() },
            store: StonePictureStore(root: StoneSamples.folder(), version: "test"))
    }
}
