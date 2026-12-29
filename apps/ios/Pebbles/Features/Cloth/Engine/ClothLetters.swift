import CoreGraphics
import CoreText
import Foundation
import UIKit

/// How much of each pixel the names cover, a byte a pixel, row 0 at the top.
struct ClothMask {
    let width: Int
    let height: Int
    let bytes: Data
}

/// The names of a band, which only the app can write, since only it has the font.
/// They follow `write` in `packages/cloth/scripts/pictures-page.ts`, whose pictures were approved.
enum ClothLetters {
    /// Added after each letter, in points.
    private static let spacing = -0.15
    /// The round stroke that thickens the letters enough to be sewn.
    private static let stroke = 0.35
    /// The line the letters stand on, from the top of their strip: 18 points of 26.
    private static let baseline = 18.0 / 26
    /// Kept clear at the edges of the strip, where the shader looks for the end of a letter.
    private static let margin = 1.0

    /// The name as it can be sewn: without what has colours of its own, then cut to `widest` points.
    static func sewn(_ name: String, size: Double, widest: Double = 120) -> String {
        let plain = String(name.filter { !isColoured($0, size: size) })
            .split(whereSeparator: \.isWhitespace).joined(separator: " ")
        guard width(plain, size: size) > widest else { return plain }
        // The most letters that fit, looked for by halves.
        var fits = 0, over = plain.count
        while over - fits > 1 {
            let count = (fits + over) / 2
            if width(cut(plain, to: count), size: size) <= widest { fits = count } else { over = count }
        }
        return cut(plain, to: fits)
    }

    private static func cut(_ text: String, to count: Int) -> String {
        text.prefix(count).trimmingCharacters(in: .whitespaces) + "…"
    }

    static func width(_ text: String, size: Double) -> Double {
        CTLineGetTypographicBounds(line(text, size: size), nil, nil, nil)
    }

    /// One column's slice of the names. `strip` is their place in the picture, in points, its room
    /// included; `slice` the plan's `Column.letters`, in pixels, of which there are `perPoint` in a
    /// point. Nil when the slice has no size, or a name no memory.
    static func mask(_ names: [ClothName], strip: CGRect, slice: CGRect, perPoint: Double) -> ClothMask? {
        let (width, height) = (Int(slice.width), Int(slice.height))
        guard width > 0, height > 0 else { return nil }
        var bytes = Data(count: width * height)
        for name in names {
            let letters = outline(name, in: strip, perPoint: perPoint)
            let place = letters.boundingBoxOfPath.insetBy(dx: -stroke * perPoint, dy: -stroke * perPoint).integral
            let shown = place.intersection(slice)
            guard !letters.isEmpty, !shown.isEmpty else { continue }
            // Each name is drawn whole, wherever the slice cuts it: Core Graphics rounds an edge by where
            // the canvas begins, and two columns would not agree on a letter they share.
            guard let whole = drawn(letters, in: place, line: stroke * perPoint) else { return nil }
            let from = (x: Int(place.minX), y: Int(place.minY)), to = (x: Int(slice.minX), y: Int(slice.minY))
            whole.bytes.withUnsafeBytes { (letters: UnsafeRawBufferPointer) in
                bytes.withUnsafeMutableBytes { (bytes: UnsafeMutableRawBufferPointer) in
                    for row in Int(shown.minY)..<Int(shown.maxY) {
                        let source = (row - from.y) * whole.width - from.x, target = (row - to.y) * width - to.x
                        for column in Int(shown.minX)..<Int(shown.maxX) {
                            bytes[target + column] = max(bytes[target + column], letters[source + column])
                        }
                    }
                }
            }
        }
        return ClothMask(width: width, height: height, bytes: bytes)
    }

    /// The letters filled, then thickened by their stroke. `place` is in the pixels of the letters.
    private static func drawn(_ letters: CGPath, in place: CGRect, line: Double) -> ClothMask? {
        let (width, height) = (Int(place.width), Int(place.height))
        // Alpha alone: what is drawn is coverage, whatever its colour.
        guard let context = CGContext(
            data: nil, width: width, height: height, bitsPerComponent: 8, bytesPerRow: width,
            space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGImageAlphaInfo.alphaOnly.rawValue)
        else { return nil }
        // A context has its first row at the top and counts up from the foot.
        context.concatenate(CGAffineTransform(a: 1, b: 0, c: 0, d: -1, tx: -place.minX, ty: place.maxY))
        context.setLineWidth(line)
        context.setLineJoin(.round)
        for mode in [CGPathDrawingMode.fill, .stroke] {
            context.addPath(letters)
            context.drawPath(using: mode)
        }
        guard let start = context.data else { return nil }
        return ClothMask(width: width, height: height, bytes: Data(bytes: start, count: width * height))
    }

    /// A name's letters in the picture's pixels, y down. One taller than the strip, as accents piled up
    /// or another script's letters can be, is made smaller until it is whole.
    private static func outline(_ name: ClothName, in strip: CGRect, perPoint: Double) -> CGPath {
        let line = line(name.text, size: name.size)
        let letters = CGMutablePath()
        for run in runs(of: line) {
            let count = CTRunGetGlyphCount(run)
            var glyphs = [CGGlyph](repeating: 0, count: count)
            var places = [CGPoint](repeating: .zero, count: count)
            CTRunGetGlyphs(run, CFRange(), &glyphs)
            CTRunGetPositions(run, CFRange(), &places)
            guard let font = font(of: run) else { continue }
            for (glyph, place) in zip(glyphs, places) {
                guard let shape = CTFontCreatePathForGlyph(font, glyph, nil) else { continue }
                letters.addPath(shape, transform: CGAffineTransform(translationX: place.x, y: place.y))
            }
        }
        guard !letters.isEmpty else { return letters }
        let foot = strip.minY + strip.height * baseline
        let room = (above: foot - strip.minY - margin, below: strip.maxY - foot - margin)
        let bounds = letters.boundingBoxOfPath.insetBy(dx: -stroke / 2, dy: -stroke / 2)
        let scale = min(1, room.above / max(bounds.maxY, 1), room.below / max(-bounds.minY, 1))
        let left = strip.minX + name.centre - CTLineGetTypographicBounds(line, nil, nil, nil) * scale / 2
        var place = CGAffineTransform(
            a: scale * perPoint, b: 0, c: 0, d: -scale * perPoint, tx: left * perPoint, ty: foot * perPoint)
        return letters.copy(using: &place) ?? letters
    }

    private static func line(_ text: String, size: Double) -> CTLine {
        let font = YsabeauFace.uiFont(size: size, weight: 600, italic: false, features: [])
        return CTLineCreateWithAttributedString(
            NSAttributedString(string: text, attributes: [.font: font, .kern: spacing]))
    }

    private static func runs(of line: CTLine) -> [CTRun] { CTLineGetGlyphRuns(line) as? [CTRun] ?? [] }

    /// The font a run is written with: Core Text takes another by itself for the letters ours has not got.
    private static func font(of run: CTRun) -> CTFont? {
        (CTRunGetAttributes(run) as NSDictionary)[kCTFontAttributeName] as? UIFont
    }

    /// An emoji is a picture in its font: one thread cannot sew it.
    private static func isColoured(_ character: Character, size: Double) -> Bool {
        runs(of: line(String(character), size: size)).contains { run in
            font(of: run).map { CTFontGetSymbolicTraits($0).contains(.traitColorGlyphs) } ?? false
        }
    }
}
