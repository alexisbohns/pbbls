import Foundation
import Testing
@testable import Pebbles

/// A moment object's one VoiceOver label (#1751): model, title, date and time,
/// people as the object folds them, emotion, and the excerpt when printed.
@Suite("Object speech")
struct ObjectSpeechTests {

    private static let paris: Calendar = {
        var calendar = Calendar(identifier: .iso8601)
        calendar.timeZone = TimeZone(identifier: "Europe/Paris") ?? .gmt
        return calendar
    }()
    private static let en = Locale(identifier: "en")
    private static let british = SpineStrings.dateLocale(app: en, device: Locale(identifier: "en_GB"))
    /// Sunday, 12 July 2026, 22:40 in Paris.
    private static let date: Date = {
        let components = DateComponents(year: 2026, month: 7, day: 12, hour: 22, minute: 40)
        return paris.date(from: components) ?? .distantPast
    }()
    private static let names = ["Ana", "Elio", "Nour", "Mara", "Bruno", "Ines", "Yann", "Lou"]

    static func snapshot(name: String?, souls: Int = 2, excerpt: String? = nil, emotion: Bool = true,
                         slug: String = "test-joy", soulNames: [String] = names) -> MomentObjectSnapshot {
        let summary = MomentSummary(
            id: UUID(), name: name, happenedAt: date, createdAt: date, firstSnapPath: nil,
            pebble: MomentSummary.PebbleSummary(
                id: UUID(), intensity: 2, positiveness: 1, visibility: .private,
                emotion: emotion ? EmotionRef(id: UUID(), slug: slug, name: "Joy") : nil, glyph: nil,
                souls: soulNames.prefix(souls).map { PathSoul(id: UUID(), name: $0, glyphId: nil) }, skin: nil),
            hasVoice: false, excerpt: excerpt)
        return MomentObjectSnapshot(summary: summary, ratio: nil)
    }

    private static func label(_ snapshot: MomentObjectSnapshot, carries: Bool = false,
                              soulNames: [String: String] = [:], soulOrder: [String] = []) -> String {
        ObjectSpeech.label(model: "Instant print", snapshot: snapshot, soulNames: soulNames, soulOrder: soulOrder,
                           locale: en, carries: carries, namedInFull: 3, dateLocale: british, calendar: paris)
    }

    @Test("the label reads model, title, date and time, people, emotion")
    func labelReadsInOrder() {
        #expect(Self.label(Self.snapshot(name: "Le toit"))
                == "Instant print. Le toit. Sunday, 12 July 2026, 22:40. With Ana, Elio. Joy.")
    }

    @Test("an untitled moment stands under its emotion, read once")
    func untitledUsesEmotion() {
        #expect(Self.label(Self.snapshot(name: nil))
                == "Instant print. Joy. Sunday, 12 July 2026, 22:40. With Ana, Elio.")
        #expect(Self.label(Self.snapshot(name: "", emotion: false))
                == "Instant print. Untitled. Sunday, 12 July 2026, 22:40. With Ana, Elio.")
    }

    @Test("eight souls fold as the object prints them")
    func eightSoulsFold() {
        #expect(Self.label(Self.snapshot(name: "Le toit", souls: 8))
                == "Instant print. Le toit. Sunday, 12 July 2026, 22:40. With Ana, Elio & six others. Joy.")
    }

    @Test("a solitary pebble names nobody")
    func noSoulsOmitsWith() {
        let label = Self.label(Self.snapshot(name: "Le toit", souls: 0))
        #expect(label == "Instant print. Le toit. Sunday, 12 July 2026, 22:40. Joy.")
        #expect(!label.contains("With"))
    }

    @Test("the excerpt is read only when the model prints it")
    func excerptOnlyWhenCarried() {
        let snapshot = Self.snapshot(name: "Le toit!", excerpt: "The rails hummed all the way…")
        #expect(Self.label(snapshot, carries: false)
                == "Instant print. Le toit! Sunday, 12 July 2026, 22:40. With Ana, Elio. Joy.")
        let carried = "Instant print. Le toit! Sunday, 12 July 2026, 22:40. With Ana, Elio. Joy. "
            + "The rails hummed all the way…"
        #expect(Self.label(snapshot, carries: true) == carried)
    }

    @Test("French reads its own date, time and fold")
    func frenchLabel() {
        let fr = Locale(identifier: "fr")
        let france = SpineStrings.dateLocale(app: fr, device: Locale(identifier: "fr_FR"))
        let label = ObjectSpeech.label(model: "Instant print", snapshot: Self.snapshot(name: "Le toit", souls: 8),
                                       soulNames: [:], soulOrder: [], locale: fr, carries: false,
                                       namedInFull: 3, dateLocale: france, calendar: Self.paris)
        #expect(label.contains("dimanche 12 juillet 2026 à 22:40."))
        #expect(label.contains("Avec Ana, Elio & six autres."))
    }

    @Test("the page's name wins over the snapshot's, as on the card")
    func pageNameWins() throws {
        let snapshot = Self.snapshot(name: "Le toit")
        let ana = try #require(snapshot.soulIds.first)
        #expect(Self.label(snapshot, soulNames: [ana: "Anaïs"])
                == "Instant print. Le toit. Sunday, 12 July 2026, 22:40. With Anaïs, Elio. Joy.")
    }

    @Test("the persons order reorders the names")
    func orderReorders() {
        let snapshot = Self.snapshot(name: "Le toit")
        #expect(Self.label(snapshot, soulOrder: snapshot.soulIds.reversed())
                == "Instant print. Le toit. Sunday, 12 July 2026, 22:40. With Elio, Ana. Joy.")
    }

    @Test("a soul with no name is left out, as the picture leaves it out")
    func unnamedSoulSkipped() {
        let snapshot = Self.snapshot(name: "Le toit", souls: 3, soulNames: ["Ana", " ", "Nour"])
        #expect(Self.label(snapshot)
                == "Instant print. Le toit. Sunday, 12 July 2026, 22:40. With Ana, Nour. Joy.")
    }

    @Test("a title ending in a colon closes with a period")
    func colonCloses() {
        #expect(Self.label(Self.snapshot(name: "Le toit:", souls: 0))
                == "Instant print. Le toit. Sunday, 12 July 2026, 22:40. Joy.")
        #expect(Self.label(Self.snapshot(name: "Le toit,", souls: 0)).hasPrefix("Instant print. Le toit. Sunday"))
    }

    @Test("a whitespace-only title is no title")
    func blankTitleIsUntitled() {
        #expect(Self.label(Self.snapshot(name: "  \n "))
                == "Instant print. Joy. Sunday, 12 July 2026, 22:40. With Ana, Elio.")
        #expect(Self.label(Self.snapshot(name: " Le toit  ", souls: 0))
                == "Instant print. Le toit. Sunday, 12 July 2026, 22:40. Joy.")
    }

    @Test("a closing colon drops the space before it")
    func frenchColonCloses() {
        #expect(ObjectSpeech.closed("Le toit :") == "Le toit.")
        #expect(ObjectSpeech.closed("Le toit ;") == "Le toit.")
        #expect(ObjectSpeech.closed("Le toit") == "Le toit.")
        #expect(ObjectSpeech.closed("Le toit!") == "Le toit!")
    }

    @Test("the label is memoised by what it reads, and bounded")
    func labelIsMemoised() throws {
        let snapshot = Self.snapshot(name: "Le toit")
        let first = Self.label(snapshot)
        #expect(ObjectSpeech.memoCount >= 1)
        #expect(Self.label(snapshot) == first)
        // A renamed soul is a different sentence, not a stale one.
        let ana = try #require(snapshot.soulIds.first)
        #expect(Self.label(snapshot, soulNames: [ana: "Anaïs"]) != first)
        #expect(Self.label(snapshot, carries: true) == first)
        for index in 0..<(ObjectSpeech.memoLimit + 2) {
            _ = Self.label(Self.snapshot(name: "Moment \(index)"))
        }
        #expect(ObjectSpeech.memoCount <= ObjectSpeech.memoLimit)
    }

    @Test("the emotion reads its catalog name in the label's language")
    func emotionInFrench() {
        let fr = Locale(identifier: "fr")
        let france = SpineStrings.dateLocale(app: fr, device: Locale(identifier: "fr_FR"))
        let label = ObjectSpeech.label(model: "Instant print",
                                       snapshot: Self.snapshot(name: "Le toit", souls: 0, slug: "calm"),
                                       soulNames: [:], soulOrder: [], locale: fr, carries: false,
                                       namedInFull: 3, dateLocale: france, calendar: Self.paris)
        #expect(label.hasSuffix(" Calme."))
        #expect(Self.label(Self.snapshot(name: "Le toit", souls: 0, slug: "calm")).hasSuffix(" Calm."))
    }
}
