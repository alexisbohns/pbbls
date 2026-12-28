#if DEBUG
import Foundation

/// What `scroll.json` holds.
///
/// Late frames: at 60 Hz a frame is 16.7 ms, so a gap of 33.3 ms is one frame missed.
/// The thresholds lie halfway between frames (25, 42 and 58 ms): `missedOneOrMore`,
/// `missedTwoOrMore` and `missedThreeOrMore` count gaps over them. On a faster screen
/// they still count frames of 60 Hz.
struct StoneBenchScrollFigures: Encodable {
    struct Pass: Encodable {
        var name = ""
        /// What is known of the pipelines: whether anything was drawn before this pass in this
        /// launch (`earlierLaunches` says how many bench launches there were before it). The
        /// state of the system's shader cache is not known.
        var drawnBefore = ""
        /// Points a second, and points down before turning back.
        var speed = 0.0
        var distance = 0.0
        var frames = 0
        var missedOneOrMore = 0
        var missedTwoOrMore = 0
        var missedThreeOrMore = 0
        var longestMs = 0.0
        /// Where the longest gap was.
        var longestAtRow = 0
        var longestAtSecond = 0.0
        var longestGoingBack = false
        /// Stones asked for in the pass, pictures that arrived while it scrolled (drawn or
        /// read), those of them drawn, and stones that failed.
        var asked = 0
        var arrived = 0
        var drawn = 0
        var failedStones = 0
        /// Of the rows on screen, the share that had their picture, sampled while scrolling.
        var readyShare = 0.0
        var samples = 0
        /// Stones on screen when the scroll stopped, those ready then, and how long until all were.
        var onScreen = 0
        var readyAtEnd = 0
        var msUntilAllReady: Double?
        var addedPeakMB = 0.0
        /// The rows that had to be on the device before this pass, and those that were.
        var rowsToKeep: Int?
        var rowsOnDevice: Int?
        var failed = false
        var reason: String?

        mutating func count(gap: Double) {
            frames += 1
            if gap > 25 { missedOneOrMore += 1 }
            if gap > 42 { missedTwoOrMore += 1 }
            if gap > 58 { missedThreeOrMore += 1 }
        }
    }

    /// Every row once, a screen at a time, not timed: whether pictures leave with their rows.
    struct Memory: Encodable {
        var rows = 0
        var arrived = 0
        /// Stones still asked for once the last row is reached: a screen's worth, unless
        /// rows left behind keep their ask.
        var stillAsked = 0
        /// Pictures something still holds, and the most there should be (`memoryReason`).
        var alive = 0
        var aliveLimit = 0
        var keptMB = 0.0
        var keptLimitMB = 0.0
        var beforeMB = 0.0
        var peakMB = 0.0
        /// Some seconds after the last row, the list still there.
        var afterMB = 0.0
        var failed = false
        var reason: String?
    }

    var run = ""
    var state = "running"
    var framesPerSecond = 0
    /// Bench launches (`--run`, `--scroll`) before this one since install.
    var earlierLaunches = 0
    /// Signs from the golden files; 0 means they are missing and the run does not count.
    var signs = 0
    var passes: [Pass] = []
    var memory: Memory?
}

/// What decides whether a pass can be believed.
enum StoneBenchScrollCheck {
    /// What a pass saw go wrong, and the pictures it had against those it needed.
    struct Found {
        var missingRows = 0
        var failed = 0
        var gaveUp = false
        /// Some stone on screen at the end never came.
        var stonesNeverCame = false
        var arrived = 0
        var expected = 1
    }

    static func reason(_ found: Found) -> String? {
        var reasons: [String] = []
        if found.gaveUp { reasons.append("drawing was given up") }
        if found.failed > 0 { reasons.append("\(found.failed) stones failed") }
        if found.missingRows > 0 { reasons.append("\(found.missingRows) rows not on the device") }
        if found.stonesNeverCame { reasons.append("stones on screen never came") }
        // Only when nothing above says why.
        if reasons.isEmpty, found.arrived < found.expected {
            reasons.append(found.arrived == 0
                ? "no picture arrived" : "\(found.arrived) pictures arrived of \(found.expected)")
        }
        return reasons.isEmpty ? nil : reasons.joined(separator: ", ")
    }

    /// What a walk may leave: the cache's pictures (48 MB, 198 of 252 px a side) and a
    /// screen's, in number; in memory, the cache, the open engine (about 45 MB) and the screen.
    static func memoryLimits(onScreen: Int) -> (pictures: Int, megabytes: Double) {
        let picture = 252 * 252 * 4
        let megabyte = 1_048_576.0
        return (
            StonePictures.memoryLimit / picture + onScreen,
            Double(StonePictures.memoryLimit) / megabyte + 45 + Double(onScreen * picture) / megabyte)
    }

    static func memoryReason(alive: Int, keptMB: Double, onScreen: Int) -> String? {
        let limit = memoryLimits(onScreen: onScreen)
        var reasons: [String] = []
        if alive > limit.pictures { reasons.append("\(alive) pictures alive, over \(limit.pictures)") }
        if keptMB > limit.megabytes {
            reasons.append("\(Int(keptMB.rounded())) MB kept, over \(Int(limit.megabytes.rounded()))")
        }
        return reasons.isEmpty ? nil : reasons.joined(separator: ", ")
    }

    /// Read back, not only looked for.
    static func onDevice(_ jobs: [StoneJob], in store: StonePictureStore) async -> Int {
        var found = 0
        for job in jobs where await store.read(job) != nil { found += 1 }
        return found
    }
}
#endif
