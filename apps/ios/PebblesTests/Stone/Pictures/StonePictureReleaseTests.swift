import CoreGraphics
import Foundation
import SwiftUI
import Testing
import UIKit
@testable import Pebbles

/// A row that left the screen holds no picture, whatever SwiftUI keeps of it.
@MainActor
@Suite("Stone picture release", .serialized, .timeLimit(.minutes(1)))
struct StonePictureReleaseTests {
    private static let count = 40
    private static let row: CGFloat = 100

    private struct List: View {
        let pictures: StonePictures

        var body: some View {
            ScrollView {
                LazyVStack(spacing: 0) {
                    ForEach(0..<StonePictureReleaseTests.count, id: \.self) { index in
                        StonePictureView(
                            inputs: StoneSamples.job(index + 1).inputs, size: CGSize(width: 56, height: 56),
                            pictures: pictures)
                            .frame(maxWidth: .infinity)
                            .frame(height: StonePictureReleaseTests.row)
                    }
                }
            }
            .background(Color(.sRGB, red: 0, green: 1, blue: 0, opacity: 1))
        }
    }

    private let red = ScreenPixel(204, 76, 51)

    @Test("rows scrolled past let go of their pictures, and show them again at once")
    func rowsLetGo() async throws {
        let painter = FakeStonePainter()
        let pictures = StonePictures(
            open: { try await painter.open() },
            store: StonePictureStore(root: StoneSamples.folder(), version: "test"))
        let screen = try StoneScreen(List(pictures: pictures))
        let scrollView = try #require(await screen.scrollView())
        let top = scrollView.contentOffset.y
        for offset in stride(from: 0, through: CGFloat(Self.count - 2) * Self.row, by: Self.row * 2) {
            scrollView.contentOffset.y = top + offset
            try await Task.sleep(for: .milliseconds(30))
            try await until { pictures.isIdle }
        }
        #expect(painter.painted.count >= Self.count - 2)
        pictures.emptyMemory()
        // A row empties its drawing a moment after it left.
        try await Task.sleep(for: StoneHold.grace + .milliseconds(500))
        // Two rows fit the window of 200 points, and one peeks at each end.
        #expect(painter.alive <= 4, "\(painter.alive) pictures alive")

        // Back to the top: the rows SwiftUI kept draw again.
        scrollView.contentOffset.y = top
        try await Task.sleep(for: .milliseconds(30))
        try await until { pictures.isIdle }
        try await until { screen.pixel(CGPoint(x: 90, y: scrollViewMiddle(0))).isNear(red) }
    }

    /// The middle of a row on screen, a little left of and above the stone's centre.
    private func scrollViewMiddle(_ row: Int) -> CGFloat {
        CGFloat(row) * Self.row + Self.row / 2 - 10
    }

    @Test("a row that comes back with its picture in memory draws it at once")
    func comesBackWithoutBlank() async throws {
        let painter = FakeStonePainter()
        let pictures = StonePictures(
            open: { try await painter.open() },
            store: StonePictureStore(root: StoneSamples.folder(), version: "test"))
        let screen = try StoneScreen(List(pictures: pictures))
        let scrollView = try #require(await screen.scrollView())
        let top = scrollView.contentOffset.y
        let point = CGPoint(x: 90, y: scrollViewMiddle(0))
        try await until { screen.pixel(point).isNear(red) }
        scrollView.contentOffset.y = top + Self.row * 6
        try await until { pictures.isIdle }
        try await Task.sleep(for: StoneHold.grace + .milliseconds(500))
        scrollView.contentOffset.y = top
        // Rendered at once, with nothing else run on the main actor in between: no read
        // and no draw could have brought it.
        #expect(screen.pixel(point).isNear(red))
    }

    @Test("a stone draws its ready picture where nothing appears, as the reference renders do")
    func rendersWithoutAppearing() async throws {
        let painter = FakeStonePainter()
        let pictures = StonePictures(
            open: { try await painter.open() },
            store: StonePictureStore(root: StoneSamples.folder(), version: "test"))
        let job = StoneJob(inputs: StoneSamples.job().inputs, density: 1, night: false)
        let ask = pictures.ask(job, away: 0)
        try await until { pictures.isIdle }
        let renderer = ImageRenderer(content: StonePictureView(
            inputs: job.inputs, size: CGSize(width: 56, height: 56), pictures: pictures)
            .frame(width: 100, height: 100))
        renderer.scale = 1
        let shot = try #require(renderer.cgImage)
        #expect(ScreenPixel(of: shot, at: CGPoint(x: 40, y: 40), scale: 1).isNear(red))
        ask.cancel()
    }
}
