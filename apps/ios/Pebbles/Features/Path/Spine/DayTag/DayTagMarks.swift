import CoreGraphics
import Foundation

/// What makes one day's tag its own (the boards' "never quite straight"):
/// its tilt, each letter's small drift and ink, where the scissors cut the
/// tape's ends and how the masking tape tore. Drawn from the day itself
/// (year, month, day through `StableHash`), so a tag looks the same on every
/// visit and on every device, never random. Pure, so the tests pin it.
struct DayTagMarks: Equatable {
    let seed: UInt64

    init(seed: UInt64) {
        self.seed = seed
    }

    /// The day in `calendar` (its zone): the same local day always draws the same tag.
    init(date: Date, calendar: Calendar) {
        let parts = calendar.dateComponents([.year, .month, .day], from: date)
        let key = "\(parts.year ?? 0)-\(parts.month ?? 0)-\(parts.day ?? 0)"
        let hash = UInt64(StableHash.fnv1a(key))
        self.init(seed: hash << 32 | UInt64(StableHash.fnv1a(String(key.reversed()))))
    }

    /// One generator per use, so adding a mark never moves another.
    private func random(_ salt: UInt64) -> SplitMix64 {
        SplitMix64(seed: seed ^ salt)
    }

    /// The tag's tilt in degrees, in ±`range`, never closer to straight than a fifth of it.
    func tilt(range: Double) -> Double {
        var generator = random(0x7417)
        let magnitude = range * (0.2 + 0.8 * generator.nextUnit())
        return generator.nextUnit() < 0.5 ? -magnitude : magnitude
    }

    /// `count` offsets in ±`amplitude`: each letter's drift off the line.
    func drifts(count: Int, amplitude: CGFloat, salt: UInt64) -> [CGFloat] {
        var generator = random(0xD21F ^ salt)
        return (0..<max(count, 0)).map { _ in amplitude * CGFloat(2 * generator.nextUnit() - 1) }
    }

    /// `count` ink strengths in `low…1`: how hard each key struck.
    func inks(count: Int, low: Double) -> [Double] {
        var generator = random(0x1A4C)
        return (0..<max(count, 0)).map { _ in low + (1 - low) * generator.nextUnit() }
    }

    /// Where the scissors cut both ends, as insets from a straight end, up to `slant`.
    func cuts(slant: CGFloat) -> TapeCuts {
        var generator = random(0xC075)
        func next() -> CGFloat { slant * CGFloat(generator.nextUnit()) }
        // One corner of each end is the cut's start (0), the other runs back by up to `slant`.
        let leadingTop = generator.nextUnit() < 0.5
        let trailingTop = generator.nextUnit() < 0.5
        let lead = next(), trail = next()
        return TapeCuts(leadingTop: leadingTop ? lead : 0, leadingBottom: leadingTop ? 0 : lead,
                        trailingTop: trailingTop ? trail : 0, trailingBottom: trailingTop ? 0 : trail)
    }

    /// A torn end's profile: `teeth + 1` insets in `0…depth`, top to bottom,
    /// alternately deeper and shallower, as paper tape tears.
    func tear(teeth: Int, depth: CGFloat, salt: UInt64) -> [CGFloat] {
        var generator = random(0x7EA2 ^ salt)
        return (0...max(teeth, 1)).map { index -> CGFloat in
            let base = index.isMultiple(of: 2) ? 0.15 : 0.55
            return depth * CGFloat(base + 0.45 * generator.nextUnit())
        }
    }
}

/// How far each corner of a cut tape's ends runs back from a straight end, in points.
struct TapeCuts: Equatable {
    var leadingTop: CGFloat
    var leadingBottom: CGFloat
    var trailingTop: CGFloat
    var trailingBottom: CGFloat

    static let straight = TapeCuts(leadingTop: 0, leadingBottom: 0, trailingTop: 0, trailingBottom: 0)
}
