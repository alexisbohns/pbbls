import SwiftUI
import UIKit
import os

/// Who a moment was with, as an object prints it (#1751): each named soul as
/// its `SoulMark` and name, the rest folded into the card's "& six others", as
/// one wrapping `Text` in the object's own ink. A model names a fixed count
/// (`namedInFull`), never the host's, so the Path and the opened page name the
/// same people. Its ranks never scale (`Scaling.none`), separators and marks
/// included: the object is a picture, and the model's one VoiceOver label
/// (`ObjectSpeech`) reads everyone, from the same `line(for:…)`.
///
/// The line has no vertical bound: a model with a fixed-height area passes
/// `lineLimit`.
struct ObjectPeople: View {
    let snapshot: MomentObjectSnapshot
    let context: MomentObjectContext
    /// At least 3, `PeopleLines`' floor: past it the line names two and folds the rest.
    let namedInFull: Int
    let markSide: CGFloat
    let name: SpineType.Style
    let ink: Color
    /// The most lines the people may take; nil is unbounded.
    let lineLimit: Int?

    init(snapshot: MomentObjectSnapshot, context: MomentObjectContext, namedInFull: Int, markSide: CGFloat,
         name: SpineType.Style, ink: Color, lineLimit: Int? = nil) {
        self.snapshot = snapshot
        self.context = context
        self.namedInFull = namedInFull
        self.markSide = markSide
        self.name = name
        self.ink = ink
        self.lineLimit = lineLimit
    }

    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    @Environment(\.legibilityWeight) private var legibilityWeight
    @Environment(\.displayScale) private var displayScale
    /// The ink is resolved for the scheme and contrast before the marks are drawn to images.
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.colorSchemeContrast) private var colorSchemeContrast

    private var locale: Locale { SpineStrings.appLocale }

    var body: some View {
        let people = Self.line(for: snapshot, soulNames: context.soulNames, order: context.soulOrder,
                               locale: locale, namedInFull: namedInFull)
        if !people.line.named.isEmpty {
            let resolved = SpineType.resolve(name, dynamicTypeSize: dynamicTypeSize, legibilityWeight: legibilityWeight)
            text(people.line, names: people.names)
                // Every run carries its rank; this is the line's own font, so nothing falls back to `.body`.
                .font(Font(resolved.uiFont))
                .foregroundStyle(ink)
                .lineLimit(lineLimit)
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityHidden(true)
        }
    }

    // `Text + Text`, not interpolation: an interpolated `Text` is a localised key.
    private func text(_ line: PeopleLine, names: [String: String]) -> Text {
        let resolved = Self.resolve(ink, scheme: colorScheme, contrast: colorSchemeContrast)
        // On the half-point grid, so a unit that varies continuously does not render a mark per width.
        let markSide = (markSide * 2).rounded() / 2
        var placeholder = resolved
        placeholder.opacity *= 0.5
        let inks = SoulMark.Inks(glyph: resolved, placeholder: placeholder)
        var runs: [Text] = []
        for (index, id) in line.named.enumerated() {
            if index > 0 { runs.append(span("\u{2002}", name)) }
            let mark = SoulMark.image(strokes: context.soulGlyphs[id], side: markSide, inks: inks, scale: displayScale)
            runs.append(Text(mark).baselineOffset(-markSide * 0.18))
            runs.append(span("\u{2009}", name))
            runs.append(span(display(names[id] ?? ""), name))
        }
        if line.others > 0 {
            var aside = name
            aside.isUppercase = false
            let others = SpineCopy.others(count: line.others, words: line.othersWords, locale: locale)
            runs.append(span(" ", aside))
            runs.append(span(others, aside).foregroundColor(ink.opacity(0.75)))
        }
        return runs.reduce(Text(verbatim: ""), +)
    }

    /// `ink` for this scheme and contrast, through UIKit's traits: the two
    /// values the view reads, never the whole environment, so nothing else
    /// redraws the object. Exactly what `Color.resolve(in:)` gives for them.
    static func resolve(_ ink: Color, scheme: ColorScheme, contrast: ColorSchemeContrast) -> Color.Resolved {
        let traits = UITraitCollection { traits in
            traits.userInterfaceStyle = scheme == .dark ? .dark : .light
            traits.accessibilityContrast = contrast == .increased ? .high : .normal
        }
        var red: CGFloat = 0, green: CGFloat = 0, blue: CGFloat = 0, alpha: CGFloat = 0
        UIColor(ink).resolvedColor(with: traits).getRed(&red, green: &green, blue: &blue, alpha: &alpha)
        return Color.Resolved(colorSpace: .sRGB, red: Float(red), green: Float(green), blue: Float(blue),
                              opacity: Float(alpha))
    }

    private func span(_ words: String, _ style: SpineType.Style) -> Text {
        Text(verbatim: words).spineSpan(style, dynamicTypeSize: dynamicTypeSize, legibilityWeight: legibilityWeight)
    }

    /// A caps rank's names in capitals, in the app's language (a `Text` span carries no `textCase`).
    private func display(_ words: String) -> String {
        name.isUppercase ? words.uppercased(with: locale) : words
    }

    // MARK: - The line, shared with `ObjectSpeech`

    private static let logger = Logger(subsystem: "app.pbbls.ios", category: "objects")
    private static let lock = NSLock()
    private static var loggedUnnamed: Set<String> = []

    /// The people line an object prints and reads. Names come from the page
    /// first, the snapshot's second (`SpineCardFace`'s and
    /// `SpineStoneDescription`'s precedence), so a renamed soul reads the same
    /// on an object and on today's card. A soul with no name is skipped, logged
    /// once, so the picture never prints a bare mark and the label agrees.
    static func line(
        for snapshot: MomentObjectSnapshot, soulNames: [String: String], order: [String], locale: Locale,
        namedInFull: Int
    ) -> (line: PeopleLine, names: [String: String]) {
        var names = soulNames
        for soul in snapshot.souls {
            let key = soul.id.uuidString.lowercased()
            names[key] = names[key] ?? soul.name
        }
        let named = snapshot.soulIds.filter { id in
            let trimmed = names[id]?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
            guard trimmed.isEmpty else { return true }
            lock.lock()
            let first = loggedUnnamed.insert(id).inserted
            lock.unlock()
            if first { logger.warning("a soul with no name is left off a moment object") }
            return false
        }
        let line = PeopleLines.peopleLine(named, order: order, locale: locale, namedInFull: namedInFull)
        return (line, names)
    }
}
