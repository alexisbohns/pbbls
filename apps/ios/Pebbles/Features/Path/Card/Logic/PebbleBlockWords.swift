import Foundation

/// What each cell of the pebble block says: its small-caps label, its value
/// in lowercase, and the sentence VoiceOver reads. A cell with no pebble yet
/// asks a question in the value's place; a pebble whose domains have not
/// arrived (a seeded open) asks nothing, its hollows stay blind.
enum PebbleBlockWords {
    private static let labels: [PebbleBlockCell: LocalizedStringResource] = [
        .emotion: LocalizedStringResource("pebble.block.label.emotion", defaultValue: "Emotion",
                                          comment: "Pebble block: small-caps label of the emotion cell"),
        .domains: LocalizedStringResource("pebble.block.label.domains", defaultValue: "Domains",
                                          comment: "Pebble block: small-caps label of the domains cell"),
        .polarity: LocalizedStringResource("pebble.block.label.polarity", defaultValue: "Polarity",
                                           comment: "Pebble block: small-caps label of the polarity cell"),
        .intensity: LocalizedStringResource("pebble.block.label.intensity", defaultValue: "Intensity",
                                            comment: "Pebble block: small-caps label of the intensity cell")
    ]

    /// The stone cell's question as authored (« Une pierre »); it prints no label, so this is its whole text.
    static let stoneQuestion = LocalizedStringResource(
        "pebble.block.ask.stone", defaultValue: "A stone",
        comment: "Pebble block: the stone cell asks on a bare moment")

    /// The cell's small-caps label; nil for the stone, which prints none.
    static func label(_ cell: PebbleBlockCell) -> LocalizedStringResource? { labels[cell] }

    /// The cell's value, lowercased with `locale`. On an empty block it is the question the cell asks;
    /// nil when the cell prints no value: the filled stone, and a pebble's domains cell
    /// (its names sit under the seals).
    static func value(_ cell: PebbleBlockCell, _ content: PebbleBlockContent, locale: Locale) -> String? {
        if content.isEmpty {
            return string("pebble.block.ask.\(askKey(cell))", locale: locale).lowercased(with: locale)
        }
        switch cell {
        case .stone, .domains:
            return nil
        case .emotion:
            return content.emotion?.localizedName.lowercased(with: locale)
        case .polarity:
            return content.polarity.map { string("pebble.block.polarity.\($0.rawValue)", locale: locale) }?
                .lowercased(with: locale)
        case .intensity:
            return content.intensity.map { string("pebble.block.intensity.\($0.rawValue)", locale: locale) }?
                .lowercased(with: locale)
        }
    }

    /// A domain's name under its seal, lowercased.
    static func domainName(_ ref: DomainRef, locale: Locale) -> String {
        ref.localizedName.lowercased(with: locale)
    }

    /// "Label, value" as authored: a filled stone reads its kind, the empty one « Une pierre », and the domains
    /// read their names joined by the locale's list format; a pebble with no domains yet reads the label alone.
    static func accessibilityLabel(_ cell: PebbleBlockCell, _ content: PebbleBlockContent,
                                   locale: Locale) -> String {
        switch cell {
        case .stone:
            guard let valence = content.valence else { return string(stoneQuestion.key, locale: locale) }
            return SpineCopy.stoneKind(valence, locale: locale)
        case .domains where !content.isEmpty:
            guard !content.domains.isEmpty else { return labelText(cell, locale: locale) }
            let names = content.domains.map { domainName($0, locale: locale) }
            return "\(labelText(cell, locale: locale)), \(names.formatted(.list(type: .and).locale(locale)))"
        default:
            let label = labelText(cell, locale: locale)
            guard let value = value(cell, content, locale: locale) else { return label }
            return "\(label), \(value)"
        }
    }

    private static func labelText(_ cell: PebbleBlockCell, locale: Locale) -> String {
        label(cell).map { string($0.key, locale: locale) } ?? ""
    }

    private static func askKey(_ cell: PebbleBlockCell) -> String {
        switch cell {
        case .stone: return "stone"
        case .emotion: return "emotion"
        case .domains: return "domains"
        case .polarity: return "polarity"
        case .intensity: return "intensity"
        }
    }

    private static func string(_ key: String, locale: Locale) -> String {
        SpineStrings.string(key, locale: locale)
    }
}
