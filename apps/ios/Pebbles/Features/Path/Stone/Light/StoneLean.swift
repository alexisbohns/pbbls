import Foundation

/// Turns readings of gravity into leans of the light: -1 to 1 each way, right and up of the
/// screen positive. The first reading is the rest: how the phone was held as the pebble opened.
///
/// A lamp fixed in the room above the phone goes toward the edge that is raised, so the way up
/// says where the light goes.
struct StoneLean {
    /// How soon the light answers, in degrees: seven tenths of the way there. It goes on more and more gently,
    /// and never hits an end.
    static let quick = 8.0
    /// The rest is never further than this: past it, it follows the phone, so that turning back is seen at once.
    static let reach = 16.0
    /// Below it the phone is held still.
    static let none = 0.5
    /// A hand is never quite still: less than this since the last lean draws nothing again.
    static let step = 0.15

    private var rest: SIMD2<Double>?
    /// The reading of the last lean.
    private var held = SIMD2<Double>.zero

    /// `gravity` as Core Motion gives it, toward the ground, in the axes of a phone held upright.
    /// Nil for a reading of nothing.
    mutating func read(gravity: SIMD3<Double>) -> SIMD2<Float>? {
        let length = (gravity * gravity).sum().squareRoot()
        guard length > 0 else { return nil }
        let now = SIMD2(-gravity.x, -gravity.y) / length
        guard var rest else {
            rest = now
            held = now
            return .zero
        }
        if Self.size(now - held) >= Self.sine(Self.step) { held = now }
        var moved = held - rest
        let far = Self.size(moved) / Self.sine(Self.reach)
        if far > 1 {
            rest += moved * (1 - 1 / far)
            self.rest = rest
            moved = held - rest
        }
        // From nothing, not from a jump, once the phone is no longer still.
        let size = Self.size(moved), none = Self.sine(Self.none)
        guard size > none else { return .zero }
        let answer = (size - none) / Self.sine(Self.quick)
        let share = moved / size * (answer / (1 + answer * answer).squareRoot())
        return SIMD2(Float(share.x), Float(share.y))
    }

    private static func size(_ way: SIMD2<Double>) -> Double { (way * way).sum().squareRoot() }

    private static func sine(_ degrees: Double) -> Double { sin(degrees * .pi / 180) }
}
