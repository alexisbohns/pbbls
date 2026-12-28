import Foundation
import Testing
@testable import Pebbles

@Suite("Stone lean")
struct StoneLeanTests {
    /// Gravity for a phone first held `pitch` degrees up from lying flat, its right edge raised by `roll`.
    private func gravity(pitch: Double, roll: Double = 0) -> SIMD3<Double> {
        let (pitch, roll) = (pitch * .pi / 180, roll * .pi / 180)
        return SIMD3(-sin(roll), -sin(pitch) * cos(roll), -cos(pitch) * cos(roll))
    }

    @Test("nothing at the first reading, however the phone is held", arguments: [0.0, 40, 90])
    func rest(pitch: Double) {
        var lean = StoneLean()
        let first = lean.read(gravity: gravity(pitch: pitch, roll: 12))
        #expect(first == .zero)
    }

    @Test("a raised right edge leans the light right, a raised top edge leans it up")
    func directions() throws {
        var lean = StoneLean()
        _ = lean.read(gravity: gravity(pitch: 0))
        let rightRead = lean.read(gravity: gravity(pitch: 0, roll: 10))
        let right = try #require(rightRead)
        #expect(right.x > 0.3 && right.x < 0.5 && abs(right.y) < 0.001)
        let leftRead = lean.read(gravity: gravity(pitch: 0, roll: -10))
        let left = try #require(leftRead)
        #expect(left.x == -right.x)
        let upRead = lean.read(gravity: gravity(pitch: 10))
        let up = try #require(upRead)
        #expect(up.y > 0.3 && abs(up.x) < 0.001)
        let downRead = lean.read(gravity: gravity(pitch: -10))
        let down = try #require(downRead)
        #expect(down.y == -up.y)
    }

    @Test("full at 25 degrees, and never more")
    func full() throws {
        var lean = StoneLean()
        _ = lean.read(gravity: gravity(pitch: 0))
        let full = lean.read(gravity: gravity(pitch: 0, roll: 25))
        #expect(abs(try #require(full).x - 1) < 0.001)
        let beyond = lean.read(gravity: gravity(pitch: 0, roll: 80))
        #expect(beyond == SIMD2(1, 0))
    }

    @Test("a hand that shakes under one degree leans nothing, and the size of the reading does not count")
    func still() throws {
        var lean = StoneLean()
        _ = lean.read(gravity: gravity(pitch: 40))
        let shaken = lean.read(gravity: gravity(pitch: 40.8))
        #expect(shaken == .zero)
        let one = lean.read(gravity: gravity(pitch: 50))
        let twoRead = lean.read(gravity: gravity(pitch: 50) * 9.81)
        let two = try #require(twoRead)
        #expect(abs(try #require(one).y - two.y) < 0.0001)
        let nothing = lean.read(gravity: .zero)
        #expect(nothing == nil)
    }
}
