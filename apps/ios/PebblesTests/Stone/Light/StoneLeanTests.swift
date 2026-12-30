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
        #expect(right.x > 0.7 && right.x < 0.8 && abs(right.y) < 0.001)
        let leftRead = lean.read(gravity: gravity(pitch: 0, roll: -10))
        let left = try #require(leftRead)
        #expect(abs(left.x + right.x) < 0.0001)
        let upRead = lean.read(gravity: gravity(pitch: 10))
        let up = try #require(upRead)
        #expect(up.y > 0.7 && abs(up.x) < 0.001)
        let downRead = lean.read(gravity: gravity(pitch: -10))
        let down = try #require(downRead)
        #expect(abs(down.y + up.y) < 0.0001)
    }

    @Test("a small movement is already seen, and a larger one never hits an end")
    func answers() throws {
        var lean = StoneLean()
        _ = lean.read(gravity: gravity(pitch: 0))
        let leans = [3.0, 5, 8, 12, 16].map { lean.read(gravity: gravity(pitch: 0, roll: $0))?.x ?? 0 }
        #expect(leans[0] > 0.28 && leans[1] > 0.45 && leans[4] > 0.85 && leans[4] < 1)
        #expect(zip(leans, leans.dropFirst()).allSatisfy { $0 < $1 })
    }

    @Test("leaving stillness is no jump")
    func leavesStillness() throws {
        var lean = StoneLean()
        _ = lean.read(gravity: gravity(pitch: 0))
        let read = lean.read(gravity: gravity(pitch: 0, roll: 0.7))
        #expect(try #require(read).x < 0.04)
    }

    @Test("however far the phone has gone, turning back is seen at once")
    func turnsBack() {
        var lean = StoneLean()
        _ = lean.read(gravity: gravity(pitch: 0))
        let leans = [50.0, 40, 20].map { lean.read(gravity: gravity(pitch: 0, roll: $0))?.x ?? 9 }
        #expect(leans[0] > 0.85 && leans[0] < 1)
        #expect(leans[1] < leans[0] - 0.1)
        #expect(leans[2] < 0)
    }

    @Test("a hand that trembles asks for no other image")
    func trembles() {
        var lean = StoneLean()
        _ = lean.read(gravity: gravity(pitch: 40))
        let leans = [45, 45.1, 44.9, 45.3].map { lean.read(gravity: gravity(pitch: $0)) }
        #expect(leans[1] == leans[0] && leans[2] == leans[0] && leans[3] != leans[0])
    }

    @Test("a hand that shakes under half a degree leans nothing, and the size of the reading does not count")
    func still() throws {
        var lean = StoneLean()
        _ = lean.read(gravity: gravity(pitch: 40))
        let shaken = lean.read(gravity: gravity(pitch: 40.5))
        #expect(shaken == .zero)
        let one = lean.read(gravity: gravity(pitch: 50))
        let twoRead = lean.read(gravity: gravity(pitch: 50) * 9.81)
        let two = try #require(twoRead)
        #expect(abs(try #require(one).y - two.y) < 0.0001)
        let nothing = lean.read(gravity: .zero)
        #expect(nothing == nil)
    }
}
