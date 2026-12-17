import Foundation

/// The one VoiceOver label a moment object carries (#1751): the object is a
/// picture, so it reads as one sentence run. "Instant print. Le toit.
/// Sunday, 12 July 2026, 22:40. With Ana, Elio. Joy." An untitled moment
/// stands under its emotion's name (then the emotion is not read twice);
/// people fold as the object prints them ("With Ana, Elio & six others."),
/// from `ObjectPeople.line(for:…)`, so the model passes its own `namedInFull`;
/// the excerpt closes the label when the model prints it.
///
/// Memoised by everything the sentence reads (a small bounded memo, under a
/// lock), so a host rebuilding a model's struct on every body pass does not
/// format the sentence again.
enum ObjectSpeech {
    // swiftlint:disable:next function_parameter_count
    static func label(
        model: LocalizedStringResource, snapshot: MomentObjectSnapshot, soulNames: [String: String],
        soulOrder: [String], locale: Locale, carries excerpt: Bool,
        namedInFull: Int, dateLocale: Locale? = nil, calendar: Calendar = SpineCalendar.current
    ) -> String {
        let dateLocale = dateLocale ?? SpineStrings.dateLocale(app: locale, device: .current)
        let key = Key(model: model.key, snapshot: snapshot, names: snapshot.souls.map { soul in
            soulNames[soul.id.uuidString.lowercased()] ?? soul.name
        }, order: soulOrder, locale: locale.identifier, dateLocale: dateLocale.identifier,
                      hourCycle: "\(dateLocale.hourCycle)", zone: calendar.timeZone.identifier,
                      calendar: "\(calendar.identifier)", carries: excerpt, namedInFull: namedInFull)
        lock.lock()
        if let known = memo[key] {
            lock.unlock()
            return known
        }
        lock.unlock()
        let label = make(model: model, snapshot: snapshot, soulNames: soulNames, soulOrder: soulOrder,
                         locale: locale, carries: excerpt, namedInFull: namedInFull, dateLocale: dateLocale,
                         calendar: calendar)
        lock.lock()
        if memo.count >= memoLimit { memo.removeAll(keepingCapacity: true) }
        memo[key] = label
        lock.unlock()
        return label
    }

    // MARK: - The memo

    /// Everything the sentence reads. The snapshot carries the title, the
    /// date, the souls, the emotion and the excerpt; `names` the page's names
    /// for its souls, in the snapshot's order.
    private struct Key: Hashable {
        let model: String
        let snapshot: MomentObjectSnapshot
        let names: [String]
        let order: [String]
        let locale: String
        let dateLocale: String
        let hourCycle: String
        let zone: String
        let calendar: String
        let carries: Bool
        let namedInFull: Int
    }

    private static let lock = NSLock()
    private static var memo: [Key: String] = [:]
    /// A screen of objects is a few dozen labels; the memo is cleared whole when full.
    static let memoLimit = 128

    static var memoCount: Int {
        lock.lock()
        defer { lock.unlock() }
        return memo.count
    }

    // swiftlint:disable:next function_parameter_count
    private static func make(
        model: LocalizedStringResource, snapshot: MomentObjectSnapshot, soulNames: [String: String],
        soulOrder: [String], locale: Locale, carries excerpt: Bool, namedInFull: Int, dateLocale: Locale,
        calendar: Calendar
    ) -> String {
        let emotion = snapshot.emotion.map { emotionName($0, locale: locale) }
        let title = ObjectWords.trimmedName(snapshot)
        var sentences = [modelName(model, locale: locale)]
        sentences.append(title ?? emotion ?? capitalised(SpineCopy.untitled(locale: locale), locale: locale))
        sentences.append(dateTime(snapshot.happenedAt, calendar: calendar, dateLocale: dateLocale, locale: locale))
        let people = withPeople(snapshot, names: soulNames, order: soulOrder, locale: locale, namedInFull: namedInFull)
        if !people.isEmpty { sentences.append(people) }
        if let emotion, title != nil { sentences.append(emotion) }
        if excerpt, let words = snapshot.excerpt?.trimmingCharacters(in: .whitespacesAndNewlines), !words.isEmpty {
            sentences.append(words)
        }
        return sentences.map(closed).joined(separator: " ")
    }

    // MARK: - Pieces

    private static func modelName(_ model: LocalizedStringResource, locale: Locale) -> String {
        var resource = model
        resource.locale = locale
        return String(localized: resource)
    }

    /// "Saturday 12 July 2026, 22:40", "samedi 12 juillet 2026 à 22:40".
    private static func dateTime(_ date: Date, calendar: Calendar, dateLocale: Locale, locale: Locale) -> String {
        SpineStrings.format("path.objects.speech.dateTime", locale: locale,
                            SpineDates.fullDate(date, calendar: calendar, locale: dateLocale),
                            SpineDates.time(date, calendar: calendar, locale: dateLocale))
    }

    /// "With Ana, Elio." or "With Ana, Elio & six others."; "" for a solitary pebble.
    /// The same line `ObjectPeople` prints, names and skipped souls included.
    private static func withPeople(
        _ snapshot: MomentObjectSnapshot, names: [String: String], order: [String], locale: Locale, namedInFull: Int
    ) -> String {
        let people = ObjectPeople.line(for: snapshot, soulNames: names, order: order, locale: locale,
                                       namedInFull: namedInFull)
        var listed = people.line.named.compactMap { people.names[$0] }.joined(separator: ", ")
        if people.line.others > 0 {
            listed += " " + SpineCopy.others(count: people.line.others, words: people.line.othersWords, locale: locale)
        }
        return SpineCopy.withNames(listed, locale: locale)
    }

    /// The emotion's name as the card reads it (`EmotionRef.localizedName`:
    /// `emotion.<slug>.name`, falling back to the DB name), in `locale`'s
    /// language, its `.lproj` chosen as `SpineStrings` does (then English).
    private static func emotionName(_ emotion: EmotionRef, locale: Locale) -> String {
        let language = locale.language.languageCode?.identifier ?? "en"
        let bundle = lproj(language) ?? lproj("en") ?? .main
        return bundle.localizedString(forKey: "emotion.\(emotion.slug).name", value: emotion.name, table: nil)
    }

    private static func lproj(_ language: String) -> Bundle? {
        Bundle.main.path(forResource: language, ofType: "lproj").flatMap(Bundle.init(path:))
    }

    private static func capitalised(_ text: String, locale: Locale) -> String {
        guard let first = text.first else { return text }
        return String(first).uppercased(with: locale) + text.dropFirst()
    }

    /// A sentence ends once: a title that already ends in ".", "!", "?" or "…"
    /// takes no period; one that ends in ":", ";" or "," has it replaced by
    /// one, with the space before it dropped ("Le toit :" reads "Le toit.").
    static func closed(_ sentence: String) -> String {
        guard let last = sentence.last else { return sentence }
        if ".!?…".contains(last) { return sentence }
        if ":;,".contains(last) {
            var head = sentence.dropLast()
            while let end = head.last, end.isWhitespace { head = head.dropLast() }
            return String(head) + "."
        }
        return sentence + "."
    }
}
