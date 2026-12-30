import CoreGraphics

/// How a birth plays: the package's `birthOf` and `clockOf`.
struct StoneBirthFilm: Equatable, Sendable {
    /// Which birth it is, as `long-dawn` or `break`.
    let id: String
    let clock: StoneBirthClock
    let feel: StoneBirthFeel
}

/// What the hand feels of a birth, in seconds from the first image: the package's `feelOf`.
struct StoneBirthFeel: Equatable, Sendable, Decodable {
    /// One blow: its force, and its edge from dull to dry, 0 to 1.
    struct Tap: Equatable, Sendable, Decodable {
        let at: Double
        let force: Float
        let edge: Float
    }

    /// Something that lasts; its forces are sampled evenly, from its first instant to its last.
    struct Hum: Equatable, Sendable, Decodable {
        let at: Double
        let lasts: Double
        let force: [Float]
        let edge: Float
    }

    /// In order, never two so close that they blur.
    let taps: [Tap]
    let hums: [Hum]

    var isEmpty: Bool { taps.isEmpty && hums.isEmpty }

    /// The same, counted from `seconds` later. What was due by then is due at once.
    func from(_ seconds: Double) -> StoneBirthFeel {
        StoneBirthFeel(
            taps: taps.map { Tap(at: max(0, $0.at - seconds), force: $0.force, edge: $0.edge) },
            hums: hums.map { Hum(at: max(0, $0.at - seconds), lasts: $0.lasts, force: $0.force, edge: $0.edge) })
    }
}

/// When everything happens, in seconds from the first image.
struct StoneBirthClock: Equatable, Sendable, Decodable {
    let strokes: [StoneBirthStroke]
    /// The first touch of the tool, its last, the end. Without a sign the first two are one.
    let begins: Double
    let closes: Double
    let ends: Double
    /// Where something gives way.
    let shocks: [Double]
    /// The tool's speed over its pace, sampled evenly from `begins` to `closes`.
    let pressure: [Double]
}

/// One stroke of the sign under the tool.
struct StoneBirthStroke: Equatable, Sendable, Decodable {
    let at: Double
    let lasts: Double
}

/// A stone being born, kept baked by what draws it. To close when it is no longer needed.
protocol StoneBirthing: Sendable {
    var film: StoneBirthFilm { get }
    func draw(at seconds: Double) async throws -> CGImage
    func close()
}

/// The bytes a birth is drawn from.
struct StoneBirthSheet {
    let stone: StoneSheet
    /// The same stone before the tool, where it differs.
    let before: StoneSheet?
    let birth: StoneScript.Birth
    /// The whole film: progress, share of the sign cut, lean.
    let images: [SIMD4<Float>]

    /// The film `seconds` in, between two of its images.
    func image(at seconds: Double) -> SIMD4<Float> {
        let last = images.count - 1
        let at = min(Double(last), max(0, seconds * birth.filmRate))
        let index = min(last - 1, Int(at))
        return images[index] + (images[index + 1] - images[index]) * Float(at - Double(index))
    }
}
