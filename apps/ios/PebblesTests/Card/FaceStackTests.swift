import SwiftUI
import Testing
import UIKit
@testable import Pebbles

/// The panel's height as the layout computes it from its committed face and its
/// animatable progress (`FaceStack`), and the animated turn that drives it.
@Suite("FaceStack", .serialized)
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

    // MARK: - The animated turn

    /// Mounts the real card in a window, turns it with an animation the way the button does,
    /// and reads the shell's height on every frame SwiftUI reports. Sampled by the clock, so the
    /// bounds are loose; the half of a linear turn is where the verso starts to show.
    private func sample(face: CardFace, landed: inout [CGFloat]) async throws
        -> (samples: [(t: Double, height: CGFloat)], total: Double) {
        let detail = HeldCardFixtures.fullPage
        let pebble = try #require(detail.pebble)
        let turn = CardTurnModel(face: face)
        let heights = HeightLog()
        let root = PebbleCard(
            detail: detail, pebble: pebble, palette: HeldCardFixtures.joy,
            ratio: detail.snaps.first.flatMap { HeldCardFixtures.ratio($0.storagePath) },
            width: CardLayout.cardWidth(available: ReferenceConfig.phoneWidth), domains: HeldCardFixtures.domains,
            collectionGlyphs: HeldCardFixtures.collectionGlyphs, soulGlyphs: HeldCardFixtures.soulGlyphs,
            soulOrder: [], turn: turn, turnByDrag: false)
            .environment(\.spineSnapSource, SpineFixturePhotos.source)
            .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { heights.record($0) }
        let controller = UIHostingController(rootView: root)
        let window = UIWindow(frame: CGRect(x: 0, y: 0, width: ReferenceConfig.phoneWidth, height: 1_400))
        window.rootViewController = controller
        window.makeKeyAndVisible()
        defer { window.isHidden = true }
        try await Task.sleep(for: .milliseconds(300))
        heights.start()
        let duration = 1.0
        withAnimation(.linear(duration: duration)) { turn.progress = 1 }
        try await Task.sleep(for: .milliseconds(1_300))
        // The landing, as the turn commits it: the other face at 0, no animation.
        let beforeLanding = heights.samples.count
        CardTurnMotion.land(turn)
        try await Task.sleep(for: .milliseconds(300))
        landed = Array(heights.samples.dropFirst(beforeLanding).map(\.height))
        return (Array(heights.samples.prefix(beforeLanding)), duration)
    }

    @Test("a real animated turn to the verso is the verso's height by the half")
    func animatedToVerso() async throws {
        var landed: [CGFloat] = []
        let log = try await sample(face: .recto, landed: &landed)
        let heights = log.samples
        let rectoHeight = try #require(heights.first).height
        let versoHeight = try #require(heights.last).height
        #expect(versoHeight > rectoHeight + 50)
        let late = heights.filter { $0.t > 0.65 * log.total }
        #expect(!late.isEmpty)
        #expect(late.allSatisfy { abs($0.height - versoHeight) < 2 })
        // It does ease: something between the two heights was drawn.
        #expect(heights.contains { $0.height > rectoHeight + 2 && $0.height < versoHeight - 2 })
        // The landing moves nothing: no frame after it is at another height.
        #expect(landed.allSatisfy { abs($0 - versoHeight) < 2 })
    }

    @Test("a real animated turn from the verso holds its height until the half")
    func animatedToRecto() async throws {
        var landed: [CGFloat] = []
        let log = try await sample(face: .verso, landed: &landed)
        let heights = log.samples
        let versoHeight = try #require(heights.first).height
        let early = heights.filter { $0.t < 0.35 * log.total }
        #expect(!early.isEmpty)
        #expect(early.allSatisfy { abs($0.height - versoHeight) < 2 })
        let last = try #require(heights.last).height
        #expect(last < versoHeight - 50)
        #expect(landed.allSatisfy { abs($0 - last) < 2 })
    }
}

/// Heights the card reported, with the time since the turn began.
@MainActor
private final class HeightLog {
    private(set) var samples: [(t: Double, height: CGFloat)] = []
    private var began: ContinuousClock.Instant?
    private var latest: CGFloat = 0

    func record(_ height: CGFloat) {
        latest = height
        guard let began else { return }
        let elapsed = began.duration(to: .now)
        samples.append((Double(elapsed.components.seconds) + Double(elapsed.components.attoseconds) * 1e-18, height))
    }

    func start() {
        began = .now
        samples = [(0, latest)]
    }
}
