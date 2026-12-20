import SwiftUI
import UIKit
import os

/// The four tags' faces and sizes. Space Mono Bold is the label maker's
/// die, Courier Prime the typewriter's, Caveat the app's own hand, Reenie
/// Beanie the felt pen. Space Mono and Courier Prime ship as Latin subsets
/// (about 16 and 23 KB: Latin-1, Œ œ Ÿ, dashes, quotes and the ellipsis); a
/// character outside them falls back to the system's cascade.
///
/// Each grows with Dynamic Type from its body size like `title3`, up to the
/// Spine's ceiling and the face's own cap, so the longest day ("MERCREDI 30",
/// "Wednesday 30") still fits the open column (330 pt).
enum DayTagFace {
    case embossed, typed, corners, masking

    init(_ style: DayTagStyle) {
        switch style {
        case .embossed: self = .embossed
        case .typed: self = .typed
        case .corners: self = .corners
        case .masking: self = .masking
        }
    }

    /// The PostScript names of the two faces bundled for the tags (`UIAppFonts`).
    static let spaceMonoBold = "SpaceMono-Bold"
    static let courierPrime = "CourierPrime-Regular"
    static let reenieBeanie = "ReenieBeanie"

    /// The size at the default Dynamic Type size.
    var baseSize: CGFloat {
        switch self {
        case .embossed: 16
        case .typed: 16
        case .corners: 25
        case .masking: 28
        }
    }

    /// Never larger, whatever the Dynamic Type size.
    var maxSize: CGFloat {
        switch self {
        case .embossed: 27
        case .typed: 26
        case .corners: 40
        case .masking: 44
        }
    }

    /// Between letters, in ems: the die's pitch, the typewriter's.
    var trackingEm: CGFloat {
        switch self {
        case .embossed: 0.06
        case .typed: 0.02
        case .corners, .masking: 0
        }
    }

    func size(dynamicTypeSize: DynamicTypeSize) -> CGFloat {
        let category = SpineType.contentSizeCategory(min(dynamicTypeSize, SpineType.dynamicTypeCeiling))
        let traits = UITraitCollection(preferredContentSizeCategory: category)
        let scaled = UIFontMetrics(forTextStyle: .title3).scaledValue(for: baseSize, compatibleWith: traits)
        return min(scaled, maxSize).rounded()
    }

    func uiFont(dynamicTypeSize: DynamicTypeSize) -> UIFont {
        uiFont(size: size(dynamicTypeSize: dynamicTypeSize))
    }

    private static let cache = NSCache<NSString, UIFont>()
    private static let logger = Logger(subsystem: "app.pbbls.ios", category: "objects")

    func uiFont(size: CGFloat) -> UIFont {
        let key = "\(self)|\(size)" as NSString
        if let cached = Self.cache.object(forKey: key) { return cached }
        let font: UIFont
        switch self {
        case .embossed: font = Self.named(Self.spaceMonoBold, size: size, fallback: .bold)
        case .typed: font = Self.named(Self.courierPrime, size: size, fallback: .regular)
        case .corners: font = UIFont.pebblesCaveat(size: size, weight: 600)
        case .masking:
            font = UIFont(name: Self.reenieBeanie, size: size) ?? UIFont.systemFont(ofSize: size)
        }
        Self.cache.setObject(font, forKey: key)
        return font
    }

    /// A bundled face, or the system's monospaced one (logged once per size) when it is missing.
    private static func named(_ name: String, size: CGFloat, fallback: UIFont.Weight) -> UIFont {
        if let font = UIFont(name: name, size: size) { return font }
        logger.error("day tag face \(name, privacy: .public) is not registered; drawn in the system mono")
        return UIFont.monospacedSystemFont(ofSize: size, weight: fallback)
    }

    /// The width `text` takes in `font` with `tracking` after every character but the last.
    static func width(_ text: String, font: UIFont, tracking: CGFloat) -> CGFloat {
        let plain = (text as NSString).size(withAttributes: [.font: font]).width
        return ceil(plain + tracking * CGFloat(max(text.count - 1, 0)))
    }
}
