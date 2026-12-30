import Foundation
import os

/// Where a month's stones sit, asked of the cloth's own script so that the stones and the furrows raked
/// around them always agree. It needs no Metal, and holds no names: sign-out leaves it alone.
actor ClothRings {
    typealias Run = @Sendable ([ClothSand.Pebble]) throws -> [ClothSeat]

    /// The script is opened for the one question and let go with its answer.
    static let shared = ClothRings()

    private static let kept = 12
    private static let logger = Logger(subsystem: "app.pbbls.ios", category: "cloth")

    private let run: Run
    /// The last asked is last.
    private var answers: [(month: [ClothSand.Pebble], seats: [ClothSeat])] = []

    init(run: @escaping Run = { try ClothScript(bundle: .main).ring($0) }) {
        self.run = run
    }

    /// One seat for each pebble, in the order asked. Nothing here awaits, so a second ask for the same
    /// month waits for the first and finds its answer.
    func seats(_ pebbles: [ClothSand.Pebble]) async -> [ClothSeat] {
        guard !pebbles.isEmpty else { return [] }
        if let at = answers.firstIndex(where: { $0.month == pebbles }) {
            let answer = answers.remove(at: at)
            answers.append(answer)
            return answer.seats
        }
        do {
            let seats = try run(pebbles)
            answers.append((pebbles, seats))
            if answers.count > Self.kept { answers.removeFirst() }
            return seats
        } catch {
            // Not kept: the next ask tries the script again.
            Self.logger.error("could not place a month's stones: \(String(describing: error), privacy: .private)")
            return Self.onTheirDays(pebbles)
        }
    }

    /// Without the script: each stone on its day, as wide as the ring would have it, but with no room
    /// made between neighbours. The figures are `packages/cloth/src/ring.ts`'s.
    private static func onTheirDays(_ pebbles: [ClothSand.Pebble]) -> [ClothSeat] {
        let centre = ClothSand.monthSide / 2
        let radius = 131.0
        let widths = pebbles.map { [22.0, 32, 46][min(max($0.intensity - 1, 0), 2)] }
        // A crowded month's stones are all smaller.
        let shrink = 0.87 * min(1, (2 * .pi * radius * 1.35 / widths.reduce(0, +)).squareRoot())
        return zip(pebbles, widths).map { pebble, width in
            // From the foot, clockwise, 32 places around.
            let angle = .pi / 2 + Double(pebble.day) / 32 * 2 * .pi
            return ClothSeat(
                x: centre + radius * cos(angle), y: centre + radius * sin(angle), width: width * shrink)
        }
    }
}
