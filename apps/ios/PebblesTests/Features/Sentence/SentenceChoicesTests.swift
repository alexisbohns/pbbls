import Foundation
import Testing
@testable import Pebbles

/// What the last two questions offer. The tables are the web's
/// (`apps/web/lib/record/sentence-choices.ts`).
@Suite("Sentence choices")
struct SentenceChoicesTests {

    @Test func tenEmotionsMatchTheSharedTable() {
        let table = [
            "3/1": "proud confident brave joyful happy amused grateful calm worried amazed",
            "2/1": "joyful happy amused amazed proud confident brave grateful calm worried",
            "1/1": "grateful calm peaceful surprised joyful happy amused proud confident ashamed",
            "3/0": "grateful calm peaceful surprised joyful happy amused proud confident worried",
            "2/0": "grateful calm peaceful surprised worried scared stressed joyful happy angry",
            "1/0": "grateful calm peaceful surprised angry frustrated annoyed joyful happy worried",
            "3/-1": "sad lonely disappointed discouraged worried scared stressed angry frustrated ashamed",
            "2/-1": "angry frustrated annoyed irritated worried scared stressed ashamed guilty sad",
            "1/-1": "ashamed guilty embarrassed indifferent sad lonely disappointed worried scared angry"
        ]
        for (answers, expected) in table {
            let parts = answers.split(separator: "/").compactMap { Int($0) }
            let ten = SentenceChoices.tenEmotions(intensity: parts[0], positiveness: parts[1])
            #expect(ten.joined(separator: " ") == expected, "\(answers)")
        }
    }

    @Test func tenDomainsFollowWhoWasThere() {
        #expect(SentenceChoices.tenDomains(withPeople: true).joined(separator: " ")
                == "friends family partner dating community hobbies travel work health selfcare")
        #expect(SentenceChoices.tenDomains(withPeople: false).joined(separator: " ")
                == "work hobbies health selfcare fitness travel tasks identity friends family")
    }

    @Test func theTablesHoldEverySlugOnce() {
        #expect(SentenceChoices.emotionFamilies.values.flatMap { $0 }.sorted() == ReferenceSlugs.emotions.sorted())
        #expect(Set(SentenceChoices.emotionFamilies.keys) == Set(ReferenceSlugs.emotionCategories))
        #expect(SentenceChoices.domainGroups(withPeople: true).flatMap(\.slugs).sorted()
                == ReferenceSlugs.domains.sorted())
    }

    @Test func myPeopleComeFirstOnlyWhenSomeoneIsNoted() {
        #expect(SentenceChoices.domainGroups(withPeople: true).map(\.kind) == [.people, .own, .days, .world])
        #expect(SentenceChoices.domainGroups(withPeople: false).map(\.kind) == [.own, .days, .world, .people])
    }

    // MARK: Cells

    private let ten = ["a", "b", "c", "d"]

    @Test func aPickOutsideTheTenTakesTheLastFreeCell() {
        #expect(SentenceChoices.cells(ten, picked: ["z"]) == ["a", "b", "c", "z"])
        #expect(SentenceChoices.cells(ten, picked: ["d", "z"]) == ["a", "b", "z", "d"])
        #expect(SentenceChoices.cells(ten, picked: ["y", "z"]) == ["a", "b", "y", "z"])
        #expect(SentenceChoices.cells(ten, picked: ["b"]) == ten)
    }

    @Test func noCellMovesWhilePicking() {
        var shown = SentenceChoices.ShownCells(ten, picked: ["z"])
        #expect(shown.cells == ["a", "b", "c", "z"])
        shown.update(ten, picked: [])
        #expect(shown.cells == ["a", "b", "c", "z"])
        shown.update(ten, picked: ["a"])
        #expect(shown.cells == ["a", "b", "c", "z"])
        shown.update(["e", "f", "g", "h"], picked: ["a"])
        #expect(shown.cells == ["e", "f", "g", "a"])
    }

    // MARK: The full lists

    private func row(_ slug: String, _ family: String, name: String? = nil) -> EmotionWithPalette {
        SentenceFixtures.emotion(slug, family: family, name: name)
    }

    @Test func theFullListFollowsTheAnswersAndTheAppendix() {
        let rows = [row("sad", "sadness"), row("brave", "pride"), row("zest", "joy"), row("happy", "joy"),
                    row("joyful", "joy"), row("odd", "zodiac"), row("proud", "pride")]
        let sections = SentenceChoices.emotionSections(rows, valence: .highlightLarge) { $0.slug }
        #expect(sections.map(\.family) == ["pride", "joy", "sadness", "zodiac"])
        #expect(sections.first { $0.family == "joy" }?.rows.map(\.slug) == ["joyful", "happy", "zest"])
    }

    @Test func theSearchIgnoresCaseAndAccents() {
        let rows = [row("proud", "pride", name: "Fierté"), row("sad", "sadness", name: "Tristesse")]
        #expect(SentenceChoices.search(rows, for: " FIERTE ") { $0.name }.map(\.slug) == ["proud"])
        #expect(SentenceChoices.search(rows, for: "tés") { $0.name }.map(\.slug) == ["sad"])
        #expect(SentenceChoices.search(rows, for: "  ") { $0.name }.isEmpty)
        #expect(SentenceChoices.search(rows, for: "xyz") { $0.name }.isEmpty)
    }

    @Test func aDomainOutsideTheGroupsEndsTheList() {
        let domain = { (slug: String) in Domain(id: UUID(), slug: slug, name: slug, label: "") }
        let rows = [domain("work"), domain("zoo"), domain("art")]
        #expect(SentenceChoices.otherDomains(rows) { $0.name }.map(\.slug) == ["art", "zoo"])
    }
}
