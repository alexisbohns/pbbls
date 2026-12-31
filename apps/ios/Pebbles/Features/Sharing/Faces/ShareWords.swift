import Foundation

/// What the keep button says, and what is said when the moment was kept but not
/// shown. One or two people are named, more are counted. The words are the web's.
enum ShareWords: Equatable {
    case me, one(String), two(String, String), many(Int), connections, everyone

    /// `names` may hold fewer than the people picked, while they are unknown:
    /// they are then counted.
    init(pick: FacePick, names: [String]) {
        switch pick.level {
        case .secret: self = .me
        case .connections: self = .connections
        case .public: self = .everyone
        case .people:
            switch (pick.people.count, names.count) {
            case (0, _): self = .me
            case (1, 1): self = .one(names[0])
            case (2, 2): self = .two(names[0], names[1])
            default: self = .many(pick.people.count)
            }
        }
    }

    /// "Keep and show to Léa": a moment not kept yet.
    var keep: String { keep(in: SpineStrings.appLocale) }
    /// "Show to Léa": a moment already kept.
    var show: String { show(in: SpineStrings.appLocale) }
    /// "Kept for you. Léa can't see it yet": the save worked and the sharing did not.
    var notYet: String { notYet(in: SpineStrings.appLocale) }

    func keep(in locale: Locale) -> String {
        switch self {
        case .me: Self.read("Keep for me", locale)
        case .one(let name): Self.read("Keep and show to \(name)", locale)
        case .two(let first, let second): Self.read("Keep and show to \(Self.both(first, second, locale))", locale)
        case .many(let count): Self.read("Keep and show to \(count) people", locale)
        case .connections: Self.read("Keep and show to my connections", locale)
        case .everyone: Self.read("Keep and make public", locale)
        }
    }

    func show(in locale: Locale) -> String {
        switch self {
        case .me: Self.read("Show to…", locale)
        case .one(let name): Self.read("Show to \(name)", locale)
        case .two(let first, let second): Self.read("Show to \(Self.both(first, second, locale))", locale)
        case .many(let count): Self.read("Show to \(count) people", locale)
        case .connections: Self.read("Show to my connections", locale)
        case .everyone: Self.read("Make public", locale)
        }
    }

    func notYet(in locale: Locale) -> String {
        switch self {
        // Nobody was to see it, so nothing is missing: never asked for.
        case .me: Self.read("Keep for me", locale)
        case .one(let name): Self.read("Kept for you. \(name) can't see it yet", locale)
        case .two(let first, let second): Self.read("Kept for you. \(first) and \(second) can't see it yet", locale)
        case .many(let count): Self.read("Kept for you. \(count) people can't see it yet", locale)
        case .connections: Self.read("Kept for you. Your connections can't see it yet", locale)
        case .everyone: Self.read("Kept for you. It isn't public yet", locale)
        }
    }

    private static func both(_ first: String, _ second: String, _ locale: Locale) -> String {
        [first, second].formatted(.list(type: .and).locale(locale))
    }

    private static func read(_ words: LocalizedStringResource, _ locale: Locale) -> String {
        var words = words
        words.locale = locale
        return String(localized: words)
    }
}
