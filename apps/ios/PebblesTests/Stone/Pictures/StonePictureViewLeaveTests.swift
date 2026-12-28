import CoreGraphics
import Foundation
import Observation
import SwiftUI
import Testing
import UIKit
@testable import Pebbles

/// A view can be told it disappeared while it is still seen: never a hole.
@MainActor
@Suite("Stone picture view, leaving", .serialized, .timeLimit(.minutes(1)))
struct StonePictureViewLeaveTests {
    private let red = ScreenPixel(204, 76, 51)
    private let past = StoneHold.grace + .milliseconds(500)

    @MainActor
    private final class Count { var emptied = 0 }

    private func leave(_ hold: StoneHold, _ count: Count) {
        hold.leave { count.emptied += 1 }
    }

    @Test("a view that left empties its drawing a moment later, not at once")
    func emptiesLater() async throws {
        let (hold, count) = (StoneHold(), Count())
        hold.appear()
        leave(hold, count)
        try await Task.sleep(for: StoneHold.grace / 2)
        #expect(count.emptied == 0)
        try await until { count.emptied == 1 }
    }

    @Test("a view that appears again is not emptied")
    func appearingCancels() async throws {
        let (hold, count) = (StoneHold(), Count())
        hold.appear()
        leave(hold, count)
        hold.appear()
        try await Task.sleep(for: past)
        #expect(count.emptied == 0)
    }

    @Test("told it appeared again before it disappeared, the view is still on screen")
    func appearBeforeDisappear() async throws {
        let (hold, count) = (StoneHold(), Count())
        hold.appear()
        hold.appear()
        leave(hold, count)
        try await Task.sleep(for: past)
        #expect(count.emptied == 0)
        // Then it does leave.
        leave(hold, count)
        try await until { count.emptied == 1 }
    }

    @Test("a disappearance nobody announced does not count against the next appearance")
    func unannounced() async throws {
        let (hold, count) = (StoneHold(), Count())
        leave(hold, count)
        hold.appear()
        leave(hold, count)
        try await until { count.emptied == 1 }
    }

    @Observable
    final class Model { var shown = true }

    private struct Removable: View {
        let model: Model
        let pictures: StonePictures

        var body: some View {
            ZStack {
                if model.shown {
                    StonePictureView(
                        inputs: StoneSamples.job().inputs, size: CGSize(width: 56, height: 56), pictures: pictures)
                        .transition(.offset(y: 40))
                }
            }
        }
    }

    @Test("removed with a slow transition: it keeps its picture until it is gone")
    func removalWithTransition() async throws {
        let painter = FakeStonePainter()
        let pictures = StonePictures(
            open: { try await painter.open() },
            store: StonePictureStore(root: StoneSamples.folder(), version: "test"))
        let model = Model()
        let screen = try StoneScreen(Removable(model: model, pictures: pictures))
        // Inside the stone wherever the transition has taken it in these two seconds.
        let point = CGPoint(x: 92, y: 95)
        try await until { screen.pixel(point).isNear(red) }

        withAnimation(.linear(duration: 4)) { model.shown = false }
        for _ in 0..<2 {
            try await Task.sleep(for: StoneHold.grace * 0.9)
            #expect(screen.pixel(point, updated: false).isNear(red))
        }
    }
}
