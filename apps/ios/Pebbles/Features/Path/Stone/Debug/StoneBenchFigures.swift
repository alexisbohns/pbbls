#if DEBUG
import Foundation

/// What the bench found, written to `Documents/figures.json` as it goes.
struct StoneBenchFigures: Codable {
    struct Material: Codable {
        /// Its three pipelines, built side by side in this launch: wall time. The first
        /// material's also has the geometry's and the reduction's, which all share.
        var pipelinesMs = 0.0
        /// Its first stone at 56 pt after that, layout included. The first stone with a
        /// drawing also builds the pipeline that measures it.
        var firstStoneMs = 0.0
        /// The two together, the gate's figure in any launch.
        var totalMs = 0.0
        var error: String?
    }

    struct Spread: Codable {
        let count: Int
        let medianMs: Double
        let maxMs: Double
        /// The sample that took longest.
        let worst: String

        init?(_ samples: [(name: String, ms: Double)]) {
            let sorted = samples.sorted { $0.ms < $1.ms }
            guard let last = sorted.last else { return nil }
            count = sorted.count
            medianMs = sorted[sorted.count / 2].ms
            maxMs = last.ms
            worst = last.name
        }
    }

    /// Megabytes of `phys_footprint`.
    struct Memory: Codable {
        var beforeOpening = 0.0
        var peakNineAt56 = 0.0
        var peakNineAt240 = 0.0
        var afterTwelveSigns = 0.0
        var afterClose = 0.0
    }

    /// Levels of 255 between a picture and its HEIC, on the pixels either one covers.
    struct Difference: Codable {
        var mean = 0.0
        var p99 = 0
        var max = 0

        init(_ levels: [Int] = []) {
            let sorted = levels.sorted()
            guard let last = sorted.last else { return }
            mean = Double(sorted.reduce(0, +)) / Double(sorted.count)
            p99 = sorted[(sorted.count - 1) * 99 / 100]
            max = last
        }
    }

    /// One picture as the store would keep it, against PNG.
    struct Kept: Codable {
        var encodeMs = 0.0
        /// Full, ready to draw. The first of a launch also loads the codec.
        var decodeMs = 0.0
        var heicBytes = 0
        var pngBytes = 0
        /// Both pictures over the theme's list background.
        var colour = Difference()
        var alpha = Difference()
    }

    /// `running`, then `done` as the last thing written.
    var state = "running"
    /// The token of the launch, so that an earlier file is not taken for this one.
    var run = ""
    var device = ""
    var system = ""
    var scale = 0.0
    var density = 0.0
    /// The priority the engine and the layout ran at.
    var qos = ""
    /// Launches of the bench before this one, on this install.
    var earlierLaunches = 0
    var engineOpenMs = 0.0
    var materials: [String: Material] = [:]
    /// The eighteen domains' drawings, each on the nine materials, nothing cached.
    var layoutOfSigns: Spread?
    var layoutOfSignsByMaterial: [String: Spread] = [:]
    var layoutOfDenseDrawings: [String: Double] = [:]
    /// A 56 pt stone without its layout: the passes and the copy out.
    var paintAt56: Spread?
    /// Of those paints, the GPU's own time, and the CPU's (textures, encoding, copy).
    /// What is left of a paint is waiting for the GPU to take the work and give it back.
    /// Each median is taken on its own, so they do not add up to the paint's.
    var gpuAt56: Spread?
    var cpuAt56: Spread?
    var twelveStonesMs = 0.0
    var memoryMB = Memory()
    var goldenPictures = 0
    /// By material, size and theme.
    var kept: [String: Kept] = [:]
    var errors: [String] = []

    func write(to url: URL) throws {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.prettyPrinted, .sortedKeys]
        try encoder.encode(self).write(to: url, options: .atomic)
    }
}

/// The memory the system counts against the app, and its highest value while some work runs.
enum StoneBenchMemory {
    static func footprint() -> Double {
        var info = task_vm_info_data_t()
        var count = mach_msg_type_number_t(MemoryLayout<task_vm_info_data_t>.size / MemoryLayout<natural_t>.size)
        let result = withUnsafeMutablePointer(to: &info) { pointer in
            pointer.withMemoryRebound(to: integer_t.self, capacity: Int(count)) {
                task_info(mach_task_self_, task_flavor_t(TASK_VM_INFO), $0, &count)
            }
        }
        return result == KERN_SUCCESS ? Double(info.phys_footprint) / 1_048_576 : 0
    }

    /// Looks every 2 ms: the textures of a stone live for tens of milliseconds.
    static func peak(during work: () async throws -> Void) async rethrows -> Double {
        let queue = DispatchQueue(label: "app.pbbls.stones.bench.memory", qos: .userInteractive)
        var highest = footprint()
        let timer = DispatchSource.makeTimerSource(queue: queue)
        timer.schedule(deadline: .now(), repeating: .milliseconds(2))
        timer.setEventHandler { highest = max(highest, footprint()) }
        timer.resume()
        defer { timer.cancel() }
        try await work()
        return queue.sync { max(highest, footprint()) }
    }
}
#endif
