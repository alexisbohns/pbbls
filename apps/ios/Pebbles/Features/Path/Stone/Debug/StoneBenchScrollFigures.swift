#if DEBUG
import Foundation

/// What `scroll.json` holds.
///
/// How to read the late frames on a 60 Hz screen, where a frame is 16.7 ms: `over20`
/// counts every missed one, `over33` two missed or more (33.3 ms is one missed frame,
/// just over the line), `over50` three or more (50 ms is two).
struct StoneBenchScrollFigures: Encodable {
    struct Pass: Encodable {
        var name = ""
        /// "cold": the first pass of the first bench launch since install. "warm": the engine
        /// had drawn the nine materials. "system cache": a new engine, after some drawing.
        var pipelines = ""
        /// Points a second, and points down before turning back.
        var speed = 0.0
        var distance = 0.0
        var frames = 0
        var over20 = 0
        var over33 = 0
        var over50 = 0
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
    }

    /// Every row once, a screen at a time, not timed: whether pictures leave with their rows.
    struct Memory: Encodable {
        var rows = 0
        var arrived = 0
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
    /// Bench launches before this one since install.
    var earlierLaunches = 0
    /// Signs from the golden files; 0 means they are missing and the run does not count.
    var signs = 0
    var passes: [Pass] = []
    var memory: Memory?
}

/// What decides whether a pass can be believed.
enum StoneBenchScrollCheck {
    static func reason(missing: Int, failed: Int, gaveUp: Bool, arrived: Int) -> String? {
        var reasons: [String] = []
        if gaveUp { reasons.append("drawing was given up") }
        if failed > 0 { reasons.append("\(failed) stones failed") }
        if missing > 0 { reasons.append("\(missing) rows not on the device") }
        if reasons.isEmpty, arrived == 0 { reasons.append("no picture arrived") }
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
