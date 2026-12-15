import SwiftUI
import os

/// A material's grain (#1751), after the boards' `--grain`, `--fibre` and
/// `--kraft`: an alpha-only tile at device scale (512 px drawn over ~171 pt at
/// scale 3, so one noise cell is one pixel), drawn tiled in the kind's ink.
///
/// - paper and plastic: a fine tooth only (per-pixel noise, softened once with
///   its neighbours), so the sheet reads matte, not textured;
/// - fibre: the tooth, faint, under a few hundred hairline strands a few
///   points long, nearly horizontal (laid paper, telegram stock);
/// - kraft: speckle and short hairs in every direction, darker (multiplied)
///   and, on a second tile (`lightImage`), lighter than the base.
///
/// Every tile wraps: the tooth is periodic per pixel and each strand is drawn
/// again across the edges it crosses, so the tile repeats with no seam and no
/// mirror.
///
/// Cost, bounded: one fixed seed per kind, so the process holds at most five
/// tiles (paper, fibre, kraft dark and light, plastic), each 8-bit alpha only
/// (512 × 512 = 256 KiB). `prewarm(_:)` makes off the main thread only the
/// tiles the Path's loaded models draw (`MomentObject.grains`), none for a
/// Path of today's cards; a body that draws before they land makes its tile
/// lazily (never inside a `Canvas` closure, the `PostmarkNoiseImage` rule).
enum ObjectGrain: CaseIterable {
    case paper, fibre, kraft, plastic

    /// The tile's side in pixels.
    static let tile = 512
    /// Pixels per point: one noise cell per device pixel on a 3× screen.
    static let scale: CGFloat = 3

    /// The layer's opacity: the boards' `--grain` .07, `--fibre` .09, `--kraft` .5
    /// (multiplied), plastic .05, raised where a one-pixel tooth at the board's
    /// alpha does not show at 1:1.
    var opacity: Double {
        switch self {
        case .paper: 0.10
        case .fibre: 0.11
        case .kraft: 0.5
        case .plastic: 0.05
        }
    }

    var blendMode: BlendMode { self == .kraft ? .multiply : .normal }

    var ink: Color {
        switch self {
        case .paper: ObjectMaterials.grainInk
        case .fibre: ObjectMaterials.fibreInk
        case .kraft: ObjectMaterials.kraftInk
        case .plastic: ObjectMaterials.plasticInk
        }
    }

    /// The opacity of the lighter hairs (`lightImage`); 0 for a kind without them.
    var lightOpacity: Double { self == .kraft ? 0.35 : 0 }

    /// The kind's one seed, so two kinds never share a pattern and no caller grows the memo.
    private var seed: UInt64 {
        switch self {
        case .paper: 0x5041_5045_5200_0001
        case .fibre: 0x4649_4252_4500_0002
        case .kraft: 0x4B52_4146_5400_0003
        case .plastic: 0x504C_4153_5400_0004
        }
    }

    // MARK: - Recipes

    /// The tooth's strength in the tile's alpha (0…1, before `opacity`).
    private var tooth: Float {
        switch self {
        case .paper, .plastic: 1
        case .fibre: 0.55
        case .kraft: 0.3
        }
    }

    private struct Strands {
        var count: Int
        /// In pixels.
        var length: ClosedRange<Double>
        var width: ClosedRange<Double>
        var alpha: ClosedRange<Double>
        /// Around the horizontal, in radians; π is every direction.
        var spread: Double
    }

    private var darkStrands: Strands? {
        switch self {
        case .paper, .plastic: nil
        case .fibre: Strands(count: 320, length: 8...26, width: 0.6...1.1, alpha: 0.35...0.85, spread: 0.18)
        case .kraft: Strands(count: 170, length: 4...12, width: 0.6...1.1, alpha: 0.2...0.5, spread: .pi)
        }
    }

    private var lightStrands: Strands? {
        self == .kraft ? Strands(count: 150, length: 4...12, width: 0.6...1.2, alpha: 0.3...0.8, spread: .pi) : nil
    }

    /// Kraft's dark flecks: a share of pixels set near full alpha.
    private var speckRate: Double { self == .kraft ? 0.004 : 0 }

    // MARK: - Light and dark passes

    enum Pass: Hashable, CaseIterable { case dark, light }

    /// The five tiles: every kind's dark pass, and kraft's light one.
    static let tiles: [Key] = allCases.flatMap { kind in
        Pass.allCases.compactMap { pass in
            pass == .dark || kind.lightStrands != nil ? Key(kind: kind, pass: pass) : nil
        }
    }

    struct Key: Hashable {
        let kind: ObjectGrain
        let pass: Pass
    }

    // MARK: - The memoised tiles

    private struct Tile {
        let cgImage: CGImage
        let image: Image
    }

    /// A failed tile is remembered as nil, so the error logs once per tile, not per body.
    @MainActor private static var memo: [Key: Tile?] = [:]
    /// The warm-up making each tile still in flight.
    @MainActor private static var warming: [Key: Task<Void, Never>] = [:]
    private static let logger = Logger(subsystem: "app.pbbls.ios", category: "objects")

    /// How many tiles the process holds; at most `tiles.count` (five).
    @MainActor static var memoCount: Int { memo.count }

    /// The tile as an `Image` for `.resizable(resizingMode: .tile)`, template-rendered so the kind's ink tints it.
    @MainActor
    static func image(_ kind: ObjectGrain) -> Image? {
        tile(Key(kind: kind, pass: .dark))?.image
    }

    /// The lighter hairs' tile (kraft), tinted by `ObjectMaterials.kraftLight`; nil for the other kinds.
    @MainActor
    static func lightImage(_ kind: ObjectGrain) -> Image? {
        kind.lightStrands == nil ? nil : tile(Key(kind: kind, pass: .light))?.image
    }

    /// The tile itself: 8-bit alpha only, so no literal and a quarter of RGBA's bytes.
    @MainActor
    static func cgImage(_ kind: ObjectGrain) -> CGImage? {
        tile(Key(kind: kind, pass: .dark))?.cgImage
    }

    /// The tiles `kinds` draw: each kind's dark pass, and kraft's light one.
    static func tiles(for kinds: Set<ObjectGrain>) -> [Key] {
        tiles.filter { kinds.contains($0.kind) }
    }

    /// The tiles of `kinds` not made yet and not in flight: what `prewarm` would make.
    @MainActor
    static func missing(_ kinds: Set<ObjectGrain>) -> [Key] {
        tiles(for: kinds).filter { memo[$0] == nil && warming[$0] == nil }
    }

    /// Makes the tiles `kinds` draw at utility priority, off the main thread,
    /// and hands them to the memo. Idempotent and cheap: nothing happens for
    /// no kind or once the tiles exist, and a call for tiles already in
    /// flight joins their warm-up. The Path calls it with its loaded models'
    /// grains (`MomentObjects.grains`), the lab with every kind. Returns the
    /// warm-up to await (tests), nil when nothing is left to make.
    @MainActor @discardableResult
    static func prewarm(_ kinds: Set<ObjectGrain> = Set(allCases)) -> Task<Void, Never>? {
        let wanted = tiles(for: kinds)
        let pending = Set(wanted.compactMap { warming[$0] })
        let toMake = missing(kinds)
        guard !toMake.isEmpty else {
            guard pending.count > 1 else { return pending.first }
            return Task { for task in pending { await task.value } }
        }
        let task = Task.detached(priority: .utility) {
            let made = toMake.map { ($0, make($0)) }
            await MainActor.run {
                for (key, cgImage) in made {
                    if memo[key] == nil { store(key, cgImage) }
                    warming[key] = nil
                }
            }
        }
        for key in toMake { warming[key] = task }
        guard !pending.isEmpty else { return task }
        return Task {
            await task.value
            for other in pending { await other.value }
        }
    }

    #if DEBUG
    /// Drops every tile, so a test can watch what a warm-up makes.
    @MainActor
    static func forgetTiles() {
        memo.removeAll()
    }
    #endif

    /// The lazy fallback: a body that draws before `prewarm` lands makes its tile here.
    @MainActor
    private static func tile(_ key: Key) -> Tile? {
        if let cached = memo[key] { return cached }
        return store(key, make(key))
    }

    @MainActor @discardableResult
    private static func store(_ key: Key, _ cgImage: CGImage?) -> Tile? {
        guard let cgImage else {
            logger.error("object grain \(String(describing: key.kind), privacy: .public) could not be made; drawn flat")
            memo[key] = .some(nil)
            return nil
        }
        let tile = Tile(cgImage: cgImage, image: Image(decorative: cgImage, scale: scale).renderingMode(.template))
        memo[key] = tile
        return tile
    }

    // MARK: - Making a tile (pure, any thread)

    /// One tile: the tooth written straight into an 8-bit alpha buffer, then the strands stroked over it.
    static func make(_ key: Key) -> CGImage? {
        let side = tile
        let kind = key.kind
        var random = SplitMix64(seed: key.pass == .dark ? kind.seed : ~kind.seed)
        var alphas = [UInt8](repeating: 0, count: side * side)
        if key.pass == .dark { writeTooth(kind, into: &alphas, side: side, random: &random) }
        return alphas.withUnsafeMutableBytes { buffer -> CGImage? in
            guard let context = CGContext(data: buffer.baseAddress, width: side, height: side, bitsPerComponent: 8,
                                          bytesPerRow: side, space: CGColorSpaceCreateDeviceGray(),
                                          bitmapInfo: CGImageAlphaInfo.alphaOnly.rawValue)
            else { return nil }
            if let strands = key.pass == .dark ? kind.darkStrands : kind.lightStrands {
                draw(strands, in: context, side: side, random: &random)
            }
            return context.makeImage()
        }
    }

    /// Per-pixel noise (one byte each) softened once with its four wrapped
    /// neighbours (a tooth of one to two pixels), squared, times the kind's
    /// `tooth`, plus kraft's flecks. `side` is a power of two: wrap by mask.
    private static func writeTooth(_ kind: ObjectGrain, into alphas: inout [UInt8], side: Int,
                                   random: inout SplitMix64) {
        let count = side * side
        let mask = side - 1
        var noise = [UInt8](repeating: 0, count: count)
        noise.withUnsafeMutableBufferPointer { cells in
            var index = 0
            while index < count {
                // Eight cells per draw of the generator.
                var bits = random.next()
                for _ in 0..<8 where index < count {
                    cells[index] = UInt8(truncatingIfNeeded: bits)
                    bits >>= 8
                    index += 1
                }
            }
        }
        // (soft / 255)² × tooth × 255, with `soft` in 0…255.
        let tooth = kind.tooth / 255
        let specks = kind.speckRate
        noise.withUnsafeBufferPointer { cells in
            alphas.withUnsafeMutableBufferPointer { out in
                for y in 0..<side {
                    let row = y * side, up = ((y - 1) & mask) * side, down = ((y + 1) & mask) * side
                    for x in 0..<side {
                        let left = (x - 1) & mask, right = (x + 1) & mask
                        let around = Float(cells[row + left]) + Float(cells[row + right])
                            + Float(cells[up + x]) + Float(cells[down + x])
                        let soft = 0.5 * Float(cells[row + x]) + 0.125 * around
                        var alpha = soft * soft * tooth
                        if specks > 0, random.nextUnit() < specks {
                            alpha = 255 * Float(0.45 + 0.25 * random.nextUnit())
                        }
                        out[row + x] = UInt8(min(alpha, 255).rounded())
                    }
                }
            }
        }
    }

    /// Short straight hairs, each drawn again across every edge it crosses, so the tile wraps.
    private static func draw(_ strands: Strands, in context: CGContext, side: Int, random: inout SplitMix64) {
        func pick(_ range: ClosedRange<Double>) -> Double {
            range.lowerBound + (range.upperBound - range.lowerBound) * random.nextUnit()
        }
        let size = Double(side)
        context.setLineCap(.round)
        for _ in 0..<strands.count {
            let x = random.nextUnit() * size, y = random.nextUnit() * size
            let angle = (random.nextUnit() * 2 - 1) * strands.spread
            let half = pick(strands.length) / 2
            let dx = cos(angle) * half, dy = sin(angle) * half
            context.setLineWidth(pick(strands.width))
            context.setStrokeColor(gray: 0, alpha: pick(strands.alpha))
            for offsetX in [-size, 0, size] {
                for offsetY in [-size, 0, size] {
                    let cx = x + offsetX, cy = y + offsetY
                    guard cx + half > 0, cx - half < size, cy + half > 0, cy - half < size else { continue }
                    context.move(to: CGPoint(x: cx - dx, y: cy - dy))
                    context.addLine(to: CGPoint(x: cx + dx, y: cy + dy))
                    context.strokePath()
                }
            }
        }
    }
}

/// A material's grain laid over it: the kind's tile in its ink, tiled, at its
/// opacity and blend, and kraft's lighter hairs over that. Hidden from
/// VoiceOver; draw it inside the material's shape.
struct ObjectGrainLayer: View {
    let kind: ObjectGrain

    var body: some View {
        ZStack {
            if let image = ObjectGrain.image(kind) {
                image
                    .resizable(resizingMode: .tile)
                    .foregroundStyle(kind.ink)
                    .opacity(kind.opacity)
                    .blendMode(kind.blendMode)
            }
            if let light = ObjectGrain.lightImage(kind) {
                light
                    .resizable(resizingMode: .tile)
                    .foregroundStyle(ObjectMaterials.kraftLight)
                    .opacity(kind.lightOpacity)
            }
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}
