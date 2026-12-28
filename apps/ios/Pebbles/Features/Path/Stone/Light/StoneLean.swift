import Foundation

/// Turns readings of gravity into leans of the light: -1 to 1 each way, right and up of the
/// screen positive. The first reading is the rest: how the phone was held as the pebble opened.
///
/// A lamp fixed in the room above the phone goes toward the edge that is raised, so the way up
/// says where the light goes. The numbers are Android's (`StoneTilt.kt`), approved by hand.
struct StoneLean {
    /// The light leans all the way there, in degrees from the rest.
    static let full = 25.0
    /// Below it the phone is held still.
    static let none = 1.0

    private var rest: SIMD2<Double>?

    /// `gravity` as Core Motion gives it, toward the ground, in the axes of a phone held upright.
    /// Nil for a reading of nothing.
    mutating func read(gravity: SIMD3<Double>) -> SIMD2<Float>? {
        let length = (gravity * gravity).sum().squareRoot()
        guard length > 0 else { return nil }
        let now = SIMD2(-gravity.x, -gravity.y) / length
        guard let rest else {
            rest = now
            return .zero
        }
        let moved = now - rest
        guard (moved * moved).sum().squareRoot() >= Self.sine(Self.none) else { return .zero }
        let share = (moved / Self.sine(Self.full)).clamped(lowerBound: SIMD2(-1, -1), upperBound: SIMD2(1, 1))
        return SIMD2(Float(share.x), Float(share.y))
    }

    private static func sine(_ degrees: Double) -> Double { sin(degrees * .pi / 180) }
}
