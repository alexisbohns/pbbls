import CoreGraphics
import Foundation
import Testing
@testable import Pebbles

/// `telegram` (#1751, boards h7 and k2): the message pasted on the form as
/// strips of tape, in capitals, "STOP" at each sentence's end. The strips are
/// laid out by a pure function over a measure, here one point per character.
@Suite("Telegram strips")
@MainActor
struct TelegramStripsTests {
    private static let fr = Locale(identifier: "fr_FR")
    private static let en = Locale(identifier: "en_US")
    private static let measure: (String) -> CGFloat = { CGFloat($0.count) }

    // MARK: - The message

    @Test("sentence ends become STOP, the word stop stays")
    func stopsReplacePunctuation() {
        let message = TelegramStrips.message(name: "Il a dit oui", excerpt: "Rendez-vous dimanche. Ça stop!",
                                             locale: Self.fr)
        #expect(message == "IL A DIT OUI STOP RENDEZ-VOUS DIMANCHE STOP ÇA STOP STOP")
    }

    @Test("French capitals keep their accents")
    func frenchUppercase() {
        let message = TelegramStrips.message(name: "été", excerpt: "garçon", locale: Self.fr)
        #expect(message == "ÉTÉ STOP GARÇON")
    }

    @Test("a name alone ends with STOP")
    func nameOnly() {
        #expect(TelegramStrips.message(name: "  Une nuit sans sommeil ", excerpt: nil, locale: Self.fr)
            == "UNE NUIT SANS SOMMEIL STOP")
        #expect(TelegramStrips.message(name: "Une nuit sans sommeil.", excerpt: "", locale: Self.fr)
            == "UNE NUIT SANS SOMMEIL STOP")
    }

    @Test("an excerpt alone is the message")
    func excerptOnly() {
        #expect(TelegramStrips.message(name: nil, excerpt: "Still awake. Counted   breaths", locale: Self.en)
            == "STILL AWAKE STOP COUNTED BREATHS")
        #expect(TelegramStrips.message(name: " ", excerpt: "Still awake.", locale: Self.en) == "STILL AWAKE STOP")
    }

    @Test("a name that ends its sentence gets one STOP, not two")
    func nameWithPunctuation() {
        #expect(TelegramStrips.message(name: "She said yes!", excerpt: "Lunch on Sunday.", locale: Self.en)
            == "SHE SAID YES STOP LUNCH ON SUNDAY STOP")
    }

    @Test("an excerpt the database cut mid-sentence takes no trailing STOP")
    func cutExcerpt() {
        #expect(TelegramStrips.message(name: "Night", excerpt: "Three twelve and still the eyes", locale: Self.en)
            == "NIGHT STOP THREE TWELVE AND STILL THE EYES")
    }

    @Test("an ellipsis ends a sentence like a period, once")
    func ellipsis() {
        #expect(TelegramStrips.message(name: nil, excerpt: "And then…", locale: Self.en) == "AND THEN STOP")
        #expect(TelegramStrips.message(name: nil, excerpt: "And then... nothing", locale: Self.en)
            == "AND THEN STOP NOTHING")
        #expect(TelegramStrips.message(name: nil, excerpt: "Quoi ?! Non", locale: Self.fr) == "QUOI STOP NON")
    }

    @Test("apostrophes, hyphens, decimals and emoji are kept")
    func keptCharacters() {
        #expect(TelegramStrips.message(name: "Mum’s place", excerpt: "Rendez-vous at 3.5 km 🎉. Yes",
                                       locale: Self.en)
            == "MUM’S PLACE STOP RENDEZ-VOUS AT 3.5 KM 🎉 STOP YES")
        #expect(TelegramStrips.message(name: "l'été", excerpt: nil, locale: Self.fr) == "L'ÉTÉ STOP")
    }

    @Test("marks inside a sentence keep the closers and apostrophes after them")
    func innerMarksKeepClosers() {
        #expect(TelegramStrips.message(name: nil, excerpt: "(etc.), ok", locale: Self.en) == "(ETC.), OK")
        #expect(TelegramStrips.message(name: nil, excerpt: "The U.S.'s flag", locale: Self.en)
            == "THE U.S.'S FLAG")
        // At a sentence's end the closers stay and the mark becomes STOP.
        #expect(TelegramStrips.message(name: nil, excerpt: "Il a dit «oui.» Puis", locale: Self.fr)
            == "IL A DIT «OUI» STOP PUIS")
    }

    /// Today's behaviour, pinned: an abbreviation's period ends a sentence (no
    /// list of abbreviations), ß uppercases to SS, a mark glued to an emoji stays.
    @Test("abbreviations, sharp s and a mark before an emoji, as they are today")
    func pinnedBehaviour() {
        #expect(TelegramStrips.message(name: nil, excerpt: "Dr. Martin est venu.", locale: Self.fr)
            == "DR STOP MARTIN EST VENU STOP")
        #expect(TelegramStrips.message(name: "Straße", excerpt: nil, locale: Locale(identifier: "de_DE"))
            == "STRASSE STOP")
        #expect(TelegramStrips.message(name: nil, excerpt: "Fini.🎉 Bravo", locale: Self.fr) == "FINI.🎉 BRAVO")
        #expect(TelegramStrips.message(name: nil, excerpt: "Fini. 🎉 Bravo", locale: Self.fr)
            == "FINI STOP 🎉 BRAVO")
    }

    @Test("right-to-left text is not uppercased, its sentence marks become STOP")
    func rightToLeft() {
        let hebrew = TelegramStrips.message(name: "לילה בלי שינה", excerpt: "עדיין ער. ספרתי נשימות", locale: Self.en)
        #expect(hebrew == "לילה בלי שינה STOP עדיין ער STOP ספרתי נשימות")
        let arabic = TelegramStrips.message(name: nil, excerpt: "هل أنت مستيقظ؟ نعم", locale: Self.en)
        #expect(arabic == "هل أنت مستيقظ STOP نعم")
    }

    @Test("nothing to say is an empty message and no strips")
    func emptyGivesNoLines() {
        #expect(TelegramStrips.message(name: nil, excerpt: nil, locale: Self.en).isEmpty)
        #expect(TelegramStrips.message(name: "  ", excerpt: "\n", locale: Self.en).isEmpty)
        #expect(TelegramStrips.lines("", widths: [20, 20], measure: Self.measure).isEmpty)
        #expect(TelegramStrips.lines("A B", widths: [], measure: Self.measure).isEmpty)
    }

    // MARK: - The strips

    @Test("greedy on words, one strip per width")
    func greedyLines() {
        let lines = TelegramStrips.lines("IL A DIT OUI STOP RENDEZ-VOUS", widths: [12, 12, 12, 12],
                                         measure: Self.measure)
        #expect(lines == ["IL A DIT OUI", "STOP", "RENDEZ-VOUS"])
    }

    @Test("a long message: four strips, each within its width, the last ends with an ellipsis")
    func atMostFourLines() {
        let words = (0..<60).map { "WORD\($0 % 10)" }.joined(separator: " ")
        #expect(words.count >= 300)
        let widths: [CGFloat] = [20, 20, 14, 14]
        let lines = TelegramStrips.lines(words, widths: widths, measure: Self.measure)
        #expect(lines.count == 4)
        for (line, width) in zip(lines, widths) {
            #expect(CGFloat(line.count) <= width, "\(line)")
        }
        #expect(lines.last?.hasSuffix("…") == true)
    }

    @Test("a word wider than its strip breaks between characters; nothing is lost before the ellipsis")
    func longWordBreaks() {
        let word = String((0..<160).map { Character(UnicodeScalar(UInt8(65 + $0 % 26))) })
        let widths: [CGFloat] = [20, 20, 14, 14]
        let lines = TelegramStrips.lines(word, widths: widths, measure: Self.measure)
        #expect(lines.map(\.count) == [20, 20, 14, 14])
        #expect(lines.last?.hasSuffix("…") == true)
        let kept = lines.joined().replacingOccurrences(of: "…", with: "")
        #expect(word.hasPrefix(kept))
        #expect(kept.count == 67)
    }

    @Test("a word that fits nowhere still fills a strip and the rest follows")
    func longWordBetweenShortOnes() {
        let lines = TelegramStrips.lines("AB CDEFGHIJKL M", widths: [6, 6, 6], measure: Self.measure)
        #expect(lines == ["AB", "CDEFGH", "IJKL M"])
    }

    @Test("an emoji is never split")
    func emojiNeverSplits() {
        let family = "👨‍👩‍👧‍👦"
        let run = String(repeating: family, count: 30)
        let lines = TelegramStrips.lines(run, widths: [8, 8, 5, 5], measure: Self.measure)
        #expect(lines.count == 4)
        for line in lines {
            #expect(line.allSatisfy { String($0) == family || $0 == "…" }, "\(line)")
        }
        #expect(lines.last?.hasSuffix("…") == true)
    }

    @Test("the ellipsis fits even on a strip one character wide")
    func ellipsisOnNarrowStrip() {
        let lines = TelegramStrips.lines("ABC DEF", widths: [1], measure: Self.measure)
        #expect(lines == ["…"])
    }

    @Test("a message that fits exactly takes no ellipsis")
    func exactFit() {
        let lines = TelegramStrips.lines("ABCD EFGH", widths: [4, 4], measure: Self.measure)
        #expect(lines == ["ABCD", "EFGH"])
        // The next word exactly fills the rest of a strip after earlier words.
        #expect(TelegramStrips.lines("AB CD EF GHIJ", widths: [8, 4], measure: Self.measure) == ["AB CD EF", "GHIJ"])
    }

    @Test("a grapheme wider than its strip takes the strip, and leaves no empty one")
    func oversizedGraphemeLeavesNoEmptyStrip() {
        let family = "👨‍👩‍👧‍👦"
        #expect(TelegramStrips.lines(family, widths: [0.5, 5], measure: Self.measure) == [family])
        #expect(TelegramStrips.lines(family + " AB", widths: [0.5, 5], measure: Self.measure) == [family, "AB"])
    }

    @Test("the words box counts the excerpt's words")
    func wordCountCountsExcerpt() {
        #expect(TelegramStrips.wordCount("Il a dit oui. Rendez-vous") == 5)
        #expect(TelegramStrips.wordCount(nil) == 0)
        #expect(TelegramStrips.wordCount("  one\ttwo\nthree  ") == 3)
    }

    // MARK: - The model

    @Test("needs words and no photo")
    func needs() {
        #expect(TelegramObject.slug == "telegram")
        #expect(TelegramObject.needs == MomentObjectNeeds(photo: .forbidden, words: true, voice: false))
        #expect(TelegramObject.needs.met(by: ObjectReferenceFixtures.noPhotoWords))
        #expect(!TelegramObject.needs.met(by: ObjectReferenceFixtures.noPhotoVoice))
        #expect(!TelegramObject.needs.met(by: ObjectReferenceFixtures.longest))
        #expect(!TelegramObject.needs.met(by: ObjectReferenceFixtures.photo(.square)))
        let resolved = MomentObjects.resolve("telegram", for: ObjectReferenceFixtures.noPhotoWords)
        #expect(ObjectIdentifier(resolved) == ObjectIdentifier(TelegramObject.self))
    }

    @Test("draws the fibre's grain, and only that")
    func grains() {
        #expect(TelegramObject.grains == [.fibre])
    }

    @Test("the form does not grow with the message")
    func aspectIsConstant() {
        #expect(TelegramObject.aspect(for: ObjectReferenceFixtures.noPhotoWords) == 1.36)
        #expect(TelegramObject.aspect(for: ObjectReferenceFixtures.longest(photo: nil)) == 1.36)
    }

    @Test("the form's printed words are in the catalog, en and fr")
    func printedWords() {
        let keys = ["header": ("Telegram", "Télégramme"), "words": ("Words", "Mots"),
                    "filedOn": ("Filed on", "Déposé le"), "at": ("At", "À"), "to": ("To", "Destinataire")]
        for (key, values) in keys {
            #expect(SpineStrings.string("path.objects.telegram.\(key)", locale: Self.en) == values.0)
            #expect(SpineStrings.string("path.objects.telegram.\(key)", locale: Self.fr) == values.1)
        }
        #expect(SpineStrings.string("path.objects.telegram.header", locale: Self.fr).uppercased(with: Self.fr)
            == "TÉLÉGRAMME")
        var name = TelegramObject.displayName
        name.locale = Self.fr
        #expect(String(localized: name) == "Télégramme")
    }

    @Test("registered")
    func registered() {
        #expect(MomentObjects.all.contains { ObjectIdentifier($0) == ObjectIdentifier(TelegramObject.self) })
    }
}
