#if DEBUG
import Foundation

/// What the layout script takes, in milliseconds. It runs on the caller's thread.
struct StoneBenchLayout {
    /// By material, each domain's drawing.
    private(set) var signs: [String: [(name: String, ms: Double)]] = [:]
    private(set) var dense: [String: Double] = [:]

    private let script: StoneScript
    private var made = 0

    private init(script: StoneScript) {
        self.script = script
    }

    static func measure(_ inputs: StoneBenchInputs) throws -> StoneBenchLayout {
        var signs: [String: [(name: String, ms: Double)]] = [:]
        for stone in inputs.nine(displayed: 56) {
            // A script for each material: whatever it keeps serves no other. Freed before the next.
            try autoreleasepool {
                var bench = StoneBenchLayout(script: try StoneScript(bundle: .main))
                // The outline's field is unpacked, and the code read once, before anything is timed.
                _ = try bench.time(stone, strokes: nil)
                let material = try bench.time(stone, strokes: StoneBenchInputs.tree).material
                signs[material] = try inputs.signs.map { sign in
                    (sign.name, try bench.time(stone, strokes: sign.strokes).ms)
                }
            }
        }
        var bench = StoneBenchLayout(script: try StoneScript(bundle: .main))
        bench.signs = signs
        // The golden stones' own ids: a layout's search starts from the seed.
        // The dense drawings are told by the length of their paths: a domain's sign stays under half of this.
        for golden in inputs.golden where (golden.inputs.strokes?.reduce(0) { $0 + $1.d.count } ?? 0) > 8_500 {
            try bench.timeDense(golden.sign ?? "", golden.row, golden.inputs)
        }
        if let endless = inputs.endless { try bench.timeDense("endless", endless.row, endless.inputs) }
        return bench
    }

    private mutating func timeDense(_ name: String, _ row: Int, _ stone: StoneInputs) throws {
        _ = try time(stone, strokes: nil, id: stone.pebbleId)
        let found = try time(stone, strokes: stone.strokes, id: stone.pebbleId)
        dense["\(name) on \(found.material), row \(row)"] = found.ms
    }

    /// Laid out and copied out, as the engine does before it draws. A new id unless one is given.
    private mutating func time(
        _ stone: StoneInputs, strokes: [GlyphStroke]?, id: UUID? = nil
    ) throws -> (material: String, ms: Double) {
        made += 1
        // A width of its own per sample, too small to be seen: the script reads the drawing anew.
        let unseen = strokes?.map { GlyphStroke(d: $0.d, width: $0.width + Double(made) * 1e-6) }
        let fresh = StoneInputs(
            positiveness: stone.positiveness, intensity: stone.intensity, families: stone.families,
            strokes: unseen, pebbleId: id ?? UUID(), displayed: stone.displayed)
        let clock = ContinuousClock()
        let start = clock.now
        let plan = try script.plan(StoneJob(inputs: fresh, density: 3, night: false))
        for pass in ["matter", "right", "left", "up", "down", "geometry", "light"] { _ = try script.pass(pass) }
        if let key = plan.sign {
            _ = try script.pass("sign")
            _ = try script.sign(key)
        }
        return (plan.material, StoneBench.milliseconds(clock.now - start))
    }
}
#endif
