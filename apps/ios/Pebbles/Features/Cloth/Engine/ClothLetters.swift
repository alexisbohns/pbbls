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

/// The names of a band. The script sews those whose signs its alphabet has (`ClothAlphabet`). The app
/// writes the others with the font, and every name on the flat cloth, by the package's rules, `ClothLettering`.
enum ClothLetters {
    /// How far a band's names follow the text size: it grows with larger text, and never shrinks.
    static func followed(_ textScale: Double) -> Double { min(max(textScale, 1), 1.5) }

    /// The name as it can be sewn: without what has colours of its own, then cut to `widest` points.
    static func sewn(_ name: String, size: Double, widest: Double = ClothLettering.widest) -> String {
        // A sign of the alphabet is never an emoji: only the others are worth asking the font about.
        let kept = String(name.filter {
            ClothAlphabet.width(String($0), size: size) != nil || !isColoured($0, size: size)
        })
        // A sign that shows nothing, pasted with a name, must not send it to the font. A name the alphabet
        // cannot sew anyway keeps them: Persian and Hindi shape their letters with them.
        let bare = spaced(String(String.UnicodeScalarView(
            kept.unicodeScalars.filter { !$0.properties.isDefaultIgnorableCodePoint })))
        let plain = ClothAlphabet.width(bare, size: size) == nil ? spaced(kept) : bare
        guard width(plain, size: size) > widest else { return plain }
        // The most letters that fit, looked for by halves.
        var fits = 0, over = plain.count
        while over - fits > 1 {
            let count = (fits + over) / 2
            if width(cut(plain, to: count), size: size) <= widest { fits = count } else { over = count }
        }
        return cut(plain, to: fits)
    }

    /// One space between words, none around them.
    private static func spaced(_ text: String) -> String {
        text.split(whereSeparator: \.isWhitespace).joined(separator: " ")
    }

    private static func cut(_ text: String, to count: Int) -> String {
        text.prefix(count).trimmingCharacters(in: .whitespaces) + "…"
    }

    /// As wide as its thread; as wide as the font writes it for a name the alphabet lacks a sign of.
    static func width(_ text: String, size: Double) -> Double {
        ClothAlphabet.width(text, size: size) ?? CTLineGetTypographicBounds(line(text, size: size), nil, nil, nil)
    }

    /// A name as it is written: its letters' cover, and where they stand in the picture's pixels.
    struct Written {
        let place: CGRect
        let cover: ClothMask
    }

    /// Every name, written once for all the columns. `strip` is their place in the picture, in points,
    /// its room included; there are `perPoint` pixels in a point. Nil when a name finds no memory.
    ///
    /// Each is drawn whole, wherever the columns cut it: Core Graphics rounds an edge by where the
    /// canvas begins, and two columns would not agree on a letter they share.
    static func written(_ names: [ClothName], strip: CGRect, perPoint: Double) -> [Written]? {
        let stroke = ClothLettering.stroke * perPoint
        var written: [Written] = []
        for name in names {
            let letters = outline(name, in: strip, perPoint: perPoint)
            guard !letters.isEmpty else { continue }
            let place = letters.boundingBoxOfPath.insetBy(dx: -stroke, dy: -stroke).integral
            guard let cover = drawn(letters, in: place, line: stroke) else { return nil }
            written.append(Written(place: place, cover: cover))
        }
        return written
    }

    /// One column's slice of the names: `slice` is the plan's `Column.letters`, in pixels. Nil when it has no size.
    static func mask(_ names: [Written], slice: CGRect) -> ClothMask? {
        let (width, height) = (Int(slice.width), Int(slice.height))
        guard width > 0, height > 0 else { return nil }
        var bytes = Data(count: width * height)
        for name in names {
            let (place, whole) = (name.place, name.cover)
            let shown = place.intersection(slice)
            guard !shown.isEmpty else { continue }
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
    static func outline(_ name: ClothName, in strip: CGRect, perPoint: Double) -> CGPath {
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
        let foot = strip.minY + strip.height * ClothLettering.baseline / ClothLettering.strip
        let room = (
            above: foot - strip.minY - ClothLettering.margin, below: strip.maxY - foot - ClothLettering.margin)
        let bounds = letters.boundingBoxOfPath.insetBy(
            dx: -ClothLettering.stroke / 2, dy: -ClothLettering.stroke / 2)
        let scale = min(1, room.above / max(bounds.maxY, 1), room.below / max(-bounds.minY, 1))
        let left = strip.minX + name.centre - CTLineGetTypographicBounds(line, nil, nil, nil) * scale / 2
        var place = CGAffineTransform(
            a: scale * perPoint, b: 0, c: 0, d: -scale * perPoint, tx: left * perPoint, ty: foot * perPoint)
        return letters.copy(using: &place) ?? letters
    }

    /// The fonts a name is written in: the app's, and whatever takes over for the signs it lacks.
    static func fonts(of text: String, size: Double) -> [CTFont] {
        runs(of: line(text, size: size)).compactMap(font(of:))
    }

    /// A name the script sews is spaced as its thread, so that the flat cloth has it where it will lie.
    private static func line(_ text: String, size: Double) -> CTLine {
        let spacing = ClothAlphabet.width(text, size: size) == nil ? ClothLettering.spacing : ClothAlphabet.spacing
        return CTLineCreateWithAttributedString(
            NSAttributedString(string: text, attributes: [.font: written(size: size), .kern: spacing]))
    }

    /// Ysabeau, and for the scripts it lacks the system's fonts at the same weight: left to itself,
    /// Core Text takes their regular. Kept for a size: asking for the list is slow, and the cover measures
    /// its names at every evaluation of its body.
    static func written(size: Double) -> UIFont {
        let key = NSNumber(value: size)
        if let kept = writingFonts.object(forKey: key) { return kept }
        let font = cascading(size: size)
        writingFonts.setObject(font, forKey: key)
        return font
    }

    /// Safe from any thread. Bounded: the sizes are few, but the text size moves them.
    private static let writingFonts: NSCache<NSNumber, UIFont> = {
        let cache = NSCache<NSNumber, UIFont>()
        cache.countLimit = 16
        return cache
    }()

    private static func cascading(size: Double) -> UIFont {
        let font = YsabeauFace.uiFont(size: size, weight: ClothLettering.weight, italic: false, features: [])
        let system = UIFont.systemFont(ofSize: size, weight: YsabeauFace.nearestSystemWeight(ClothLettering.weight))
        let cascade = CTFontCopyDefaultCascadeListForLanguages(system, Locale.preferredLanguages as CFArray)
        guard let cascade else { return font }
        return UIFont(descriptor: font.fontDescriptor.addingAttributes([.cascadeList: cascade]), size: size)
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
