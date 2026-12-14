import SwiftUI
import Testing
@testable import Pebbles

/// The panel's height as the layout computes it from its committed face and its
/// animatable progress (`FaceStack`).
@Suite("FaceStack")
@MainActor
struct FaceStackTests {
    private let recto: CGFloat = 400
    private let verso: CGFloat = 600

    private func height(_ face: CardFace, _ progress: Double) -> CGFloat {
        FaceStack(face: face, progress: progress).panelHeight(recto: recto, verso: verso)
    }

    @Test("recto to verso: the verso's height at and past the half, before it shows")
    func toVerso() {
        #expect(height(.recto, 0) == 400)
        #expect(height(.recto, 0.25) == 500)
        #expect(height(.recto, 0.5) == 600)
        #expect(height(.recto, 0.75) == 600)
        #expect(height(.recto, 1) == 600)
    }

    @Test("verso to recto: the verso's height held until the half, then shrinking")
    func toRecto() {
        #expect(height(.verso, 0) == 600)
        #expect(height(.verso, 0.25) == 600)
        #expect(height(.verso, 0.5) == 600)
        #expect(height(.verso, 0.75) == 500)
        #expect(height(.verso, 1) == 400)
    }

    @Test("the landing changes face and progress together without moving the height")
    func landing() {
        #expect(height(.recto, 1) == height(.verso, 0))
        #expect(height(.verso, 1) == height(.recto, 0))
    }

    @Test("the layout's animatable data is the progress, so an animation interpolates the progress")
    func animatesProgress() {
        var stack = FaceStack(face: .recto, progress: 0)
        stack.animatableData = 0.25
        #expect(stack.progress == 0.25)
        #expect(stack.panelHeight(recto: recto, verso: verso) == 500)
        // Halfway through a spring that is at the half of the turn, the panel is the verso's already.
        stack.animatableData = 0.5
        #expect(stack.panelHeight(recto: recto, verso: verso) == 600)
        stack.face = .verso
        stack.animatableData = 0.25
        #expect(stack.panelHeight(recto: recto, verso: verso) == 600)
    }

    @Test("a taller recto keeps both faces at its height")
    func tallRecto() {
        let tall = FaceStack(face: .recto, progress: 0.3).panelHeight(recto: 700, verso: 500)
        #expect(tall == 700)
    }
}
