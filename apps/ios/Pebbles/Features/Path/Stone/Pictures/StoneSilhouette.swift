import CoreGraphics
import Foundation
import os
import SwiftUI

/// The flat shapes and colours of `outlines.json`, written by the package: what stands
/// in before the engine is open. Read once.
struct StoneOutlines: Decodable {
    private let shapes: [String: [String: [[Double]]]]
    private let colours: [String: String]
    private let unknown: String

    static let shared = load(.main)

    private static func load(_ bundle: Bundle) -> StoneOutlines? {
        do {
            guard let url = bundle.url(forResource: "outlines", withExtension: "json") else {
                throw CocoaError(.fileNoSuchFile)
            }
            return try JSONDecoder().decode(StoneOutlines.self, from: Data(contentsOf: url))
        } catch {
            Logger(subsystem: "app.pbbls.ios", category: "stones")
                .error("no stone outlines: \(error.localizedDescription, privacy: .public)")
            return nil
        }
    }

    /// In a box from -1 to 1, y down. Numbers are read as the package's `sizeOf` and
    /// `polarityOf` read them.
    func points(positiveness: Int, intensity: Int) -> [CGPoint] {
        let points = shapes[String(min(max(intensity, 1), 3))]?[String(positiveness.signum())] ?? []
        return points.compactMap { $0.count == 2 ? CGPoint(x: $0[0], y: $0[1]) : nil }
    }

    /// `#rrggbb` of the first family the file knows.
    func colour(of families: [String]) -> String {
        families.lazy.compactMap { colours[$0] }.first ?? unknown
    }
}

/// The flat shape over the whole of its square box.
struct StoneSilhouette: View {
    let inputs: StoneInputs
    /// With its sign: the stone cannot be drawn, and this is what stays.
    let signed: Bool
    var outlines = StoneOutlines.shared
    @State private var sign = StoneSignCache()

    /// The colour of no known feeling, should the file be missing.
    private static let grey = "#868686"

    var body: some View {
        if let outlines {
            StoneOutlineShape(points: outlines.points(
                positiveness: inputs.positiveness, intensity: inputs.intensity))
                .fill(Self.colour(outlines.colour(of: inputs.families)))
                .overlay {
                    if signed, let strokes = inputs.strokes {
                        StoneSignShape(sign: sign.path(for: strokes))
                    }
                }
        } else {
            Ellipse().fill(Self.colour(Self.grey))
        }
    }

    private static func colour(_ hex: String) -> Color {
        let value = UInt32(hex.dropFirst(), radix: 16) ?? 0
        let channel = { (shift: UInt32) in Double((value >> shift) & 0xff) / 255 }
        return Color(.sRGB, red: channel(16), green: channel(8), blue: channel(0))
    }
}

private struct StoneOutlineShape: Shape {
    let points: [CGPoint]

    func path(in rect: CGRect) -> Path {
        var path = Path()
        path.addLines(points.map {
            CGPoint(x: rect.midX + $0.x * rect.width / 2, y: rect.midY + $0.y * rect.height / 2)
        })
        path.closeSubpath()
        return path
    }
}

/// The sign's parsed strokes, in glyph space: parsed once, not at each body.
final class StoneSignCache {
    private var parsed: (strokes: [GlyphStroke], path: CGPath)?

    func path(for strokes: [GlyphStroke]) -> CGPath {
        if let parsed, parsed.strokes == strokes { return parsed.path }
        let path = CGMutablePath()
        for stroke in strokes {
            if let one = SVGPathParser.parse(stroke.d) { path.addPath(one) }
        }
        parsed = (strokes, path)
        return path
    }
}

/// The sign's strokes in white, placed and weighted as the web's `StoneSilhouette` does.
private struct StoneSignShape: View {
    let sign: CGPath

    var body: some View {
        GeometryReader { proxy in
            // Glyph space (200 units) into the box from -1 to 1, then into points.
            let half = proxy.size.width / 2
            let scale = 0.0042 * half
            let transform = CGAffineTransform(a: scale, b: 0, c: 0, d: scale, tx: 0.58 * half, ty: 0.58 * half)
            Path(sign).applying(transform)
                .stroke(Color.white, style: StrokeStyle(lineWidth: 9 * scale, lineCap: .round, lineJoin: .round))
        }
    }
}
