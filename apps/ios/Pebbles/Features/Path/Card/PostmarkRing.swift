import SwiftUI
import UIKit
import os

/// One ring character: `angle` clockwise from the top to its middle, in radians.
struct PostmarkRingGlyph: Equatable {
    let character: Character
    let angle: Double
}

/// The ring's layout (Android's `RingLayout.of`, the mock's `ring.js`): every
/// character advances by its own measured width plus the fit's tracking, and
/// the fit measures a string as the sum of those same widths, so the ring
/// closes exactly. Measured at font scale 1 through stack B's `postmarkRing`
/// rank, a deliberate exception: decoration in a fixed stamp, the names read
/// elsewhere.
struct PostmarkRing {
    let glyphs: [PostmarkRingGlyph]
    /// The baseline's radius, in absolute points (the type does not scale).
    let baseline: CGFloat
    let size: CGFloat
    /// The drawn advances plus the tracking, once round.
    let span: CGFloat
    let uiFont: UIFont

    static func font(size: CGFloat) -> UIFont {
        SpineType.resolve(SpineType.Style.postmarkRing(size), dynamicTypeSize: .large, legibilityWeight: nil).uiFont
    }

    static func layout(name: String, diameter: CGFloat, locale: Locale) -> PostmarkRing {
        let baseline = diameter / 2 - CardLayout.postmarkTextInset
        var fonts: [CGFloat: UIFont] = [:]
        func font(_ size: CGFloat) -> UIFont {
            if let known = fonts[size] { return known }
            let made = Self.font(size: size)
            fonts[size] = made
            return made
        }
        func advance(_ character: Character, _ size: CGFloat) -> CGFloat {
            (String(character) as NSString).size(withAttributes: [.font: font(size)]).width
        }
        let fit = RingFits.fit(name: name, circumference: 2 * .pi * baseline, locale: locale) { text, size in
            text.reduce(0) { $0 + advance($1, size) }
        }
        let characters = Array(fit.text)
        let unitLength = characters.count / max(fit.repetitions, 1)
        let nameLength = unitLength - RingFits.separator.count
        var nameSpan: CGFloat = 0
        for index in 0..<max(nameLength, 0) {
            nameSpan += advance(characters[index], fit.size) + (index < nameLength - 1 ? fit.tracking : 0)
        }
        var arc = -nameSpan / 2
        var glyphs: [PostmarkRingGlyph] = []
        for character in characters {
            let width = advance(character, fit.size)
            if !character.isWhitespace {
                glyphs.append(PostmarkRingGlyph(character: character, angle: Double((arc + width / 2) / baseline)))
            }
            arc += width + fit.tracking
        }
        return PostmarkRing(glyphs: glyphs, baseline: baseline, size: fit.size, span: arc + nameSpan / 2,
                            uiFont: font(fit.size))
    }
}

/// The noise as an image whose alpha is `PostmarkNoise`'s, for the draw to cut
/// with or tint. Its colour channels are zero (premultiplied), so no literal.
/// Memoised per seed (the size is `CardLayout.noiseSize`), and made in the
/// view's body, never inside a `Canvas` draw closure: `alphas(size:seed:)`
/// allocates on every call.
@MainActor
enum PostmarkNoiseImage {
    /// A failed image is remembered as nil, so the error logs once per seed, not per body.
    private static var cache: [UInt64: Image?] = [:]
    private static let logger = Logger(subsystem: "app.pbbls.ios", category: "held-card")

    static func image(seed: UInt64) -> Image? {
        if let cached = cache[seed] { return cached }
        let size = CardLayout.noiseSize
        let alphas = PostmarkNoise.alphas(size: size, seed: seed)
        var pixels = [UInt8](repeating: 0, count: size * size * 4)
        for (index, alpha) in alphas.enumerated() { pixels[index * 4 + 3] = alpha }
        guard let provider = CGDataProvider(data: Data(pixels) as CFData),
              let cgImage = CGImage(width: size, height: size, bitsPerComponent: 8, bitsPerPixel: 32,
                                    bytesPerRow: size * 4,
                                    space: CGColorSpace(name: CGColorSpace.sRGB) ?? CGColorSpaceCreateDeviceRGB(),
                                    bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.premultipliedLast.rawValue),
                                    provider: provider, decode: nil, shouldInterpolate: true, intent: .defaultIntent)
        else {
            logger.error("postmark noise image could not be made; the stamp draws without texture")
            cache[seed] = .some(nil)
            return nil
        }
        let image = Image(decorative: cgImage, scale: 1)
        cache[seed] = image
        return image
    }
}
