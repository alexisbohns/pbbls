import CoreGraphics
import Testing
@testable import Pebbles

/// Part C2 (#1796): the one curve every model's mark lands on. It fades in
/// early, falls from 1.6 to a press at 0.96, then settles at 1.
@Suite("Pebble mark landing")
struct PebbleMarkLandingTests {
    private static let grid = (0...100).map { Double($0) / 100 }

    @Test("absent at 0, laid at 1")
    func ends() {
        #expect(PebbleMarkLanding.opacity(0) == 0)
        #expect(PebbleMarkLanding.opacity(1) == 1)
        #expect(PebbleMarkLanding.scale(0) == 1.6)
        #expect(PebbleMarkLanding.scale(1) == 1)
    }

    @Test("it presses, then settles")
    func pressesThenSettles() {
        let press = PebbleMarkLanding.scale(PebbleMarkLanding.pressAt)
        #expect(press == 0.96)
        let lowest = Self.grid.map(PebbleMarkLanding.scale).min()
        #expect(lowest == press)

        let opacities = Self.grid.map(PebbleMarkLanding.opacity)
        #expect(zip(opacities, opacities.dropFirst()).allSatisfy { $0 <= $1 })
        #expect(PebbleMarkLanding.opacity(0.35) == 1)
    }

    @Test("past either end it holds")
    func clamps() {
        #expect(PebbleMarkLanding.opacity(-1) == 0)
        #expect(PebbleMarkLanding.scale(-1) == 1.6)
        #expect(PebbleMarkLanding.opacity(2) == 1)
        #expect(PebbleMarkLanding.scale(2) == 1)
    }
}
