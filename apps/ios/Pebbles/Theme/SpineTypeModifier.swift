import SwiftUI
import UIKit

extension SpineType {
    /// A rank resolved for one environment.
    struct Resolved {
        let size: CGFloat
        let weight: Int
        let tracking: CGFloat
        /// Added between lines; negative when the rank asks for less than the
        /// font's natural line height.
        let lineSpacing: CGFloat
        let uiFont: UIFont
    }

    /// Text ranks stop growing here (≈ 194 % at body size), the iOS twin of
    /// Android's font-scale 2.0 ceiling.
    static let dynamicTypeCeiling: DynamicTypeSize = .accessibility2

    /// Pure, so tests pin Dynamic Type and Bold Text without a view.
    static func resolve(
        _ style: Style, dynamicTypeSize: DynamicTypeSize, legibilityWeight: LegibilityWeight?
    ) -> Resolved {
        let traits = UITraitCollection(
            preferredContentSizeCategory: contentSizeCategory(min(dynamicTypeSize, dynamicTypeCeiling))
        )
        let size: CGFloat
        switch style.scaling {
        case .text(let textStyle):
            size = UIFontMetrics(forTextStyle: uiTextStyle(textStyle))
                .scaledValue(for: style.size, compatibleWith: traits)
        case .card(let cap):
            size = style.size * min(cap, UIFontMetrics(forTextStyle: .body).scaledValue(for: 1, compatibleWith: traits))
        case .none:
            size = style.size
        }
        // A custom face gets no Bold Text from the system, and the Spine is text-heavy.
        // Capped per face, so Caveat never asks for more than its axis carries.
        let bolder = min(style.weight + 100, style.face.maxWeight)
        let weight = legibilityWeight == .bold ? max(style.weight, bolder) : style.weight
        let uiFont: UIFont
        switch style.face {
        case .ysabeau:
            uiFont = YsabeauFace.uiFont(size: size, weight: weight, italic: style.italic, features: style.features)
        case .caveat:
            uiFont = UIFont.pebblesCaveat(size: size, weight: weight)
        case .inclusive:
            uiFont = InclusiveFace.uiFont(size: size, weight: weight, italic: style.italic)
        case .reenieBeanie:
            uiFont = UIFont.bundled("ReenieBeanie", size: size)
        case .mono:
            uiFont = UIFont.monospacedSystemFont(ofSize: size, weight: systemWeight(weight))
        }
        let factor = style.size > 0 ? size / style.size : 1
        let lineSpacing = style.lineHeight.map { $0 * factor - uiFont.lineHeight } ?? 0
        return Resolved(size: size, weight: weight, tracking: style.trackingEm * size,
                        lineSpacing: lineSpacing, uiFont: uiFont)
    }

    /// A CSS weight (100…900) as the system font's nearest weight.
    static func systemWeight(_ weight: Int) -> UIFont.Weight {
        switch weight {
        case ..<150: return .ultraLight
        case ..<250: return .thin
        case ..<350: return .light
        case ..<450: return .regular
        case ..<550: return .medium
        case ..<650: return .semibold
        case ..<750: return .bold
        case ..<850: return .heavy
        default:     return .black
        }
    }

    static func contentSizeCategory(_ size: DynamicTypeSize) -> UIContentSizeCategory {
        UIContentSizeCategory(size)
    }

    // One case per text style: SwiftUI ships no `UIFont.TextStyle` initialiser.
    // swiftlint:disable:next cyclomatic_complexity
    static func uiTextStyle(_ style: Font.TextStyle) -> UIFont.TextStyle {
        switch style {
        case .largeTitle:  return .largeTitle
        case .title:       return .title1
        case .title2:      return .title2
        case .title3:      return .title3
        case .headline:    return .headline
        case .subheadline: return .subheadline
        case .body:        return .body
        case .callout:     return .callout
        case .footnote:    return .footnote
        case .caption:     return .caption1
        case .caption2:    return .caption2
        default:           return .body
        }
    }
}

extension View {
    /// Apply a Spine rank: font, tracking, line spacing and case, resolved from
    /// the SwiftUI environment (not `UITraitCollection.current`), so it reacts to
    /// Dynamic Type and a test can pin it with `.environment(\.dynamicTypeSize, …)`.
    /// Never add `.bold()` or `.fontWeight()` after it.
    func spineType(_ style: SpineType.Style) -> some View {
        modifier(SpineTypeModifier(style: style))
    }
}

private struct SpineTypeModifier: ViewModifier {
    let style: SpineType.Style
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    @Environment(\.legibilityWeight) private var legibilityWeight

    func body(content: Content) -> some View {
        let resolved = SpineType.resolve(style, dynamicTypeSize: dynamicTypeSize, legibilityWeight: legibilityWeight)
        content
            .font(Font(resolved.uiFont))
            .tracking(resolved.tracking)
            .lineSpacing(resolved.lineSpacing)
            .textCase(style.isLowercase ? .lowercase : style.isUppercase ? .uppercase : nil)
    }
}
