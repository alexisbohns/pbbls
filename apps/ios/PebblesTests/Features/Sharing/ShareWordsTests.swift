import Foundation
import Testing
@testable import Pebbles

/// The words of the keep button: `apps/web/lib/sharing/save-words.test.ts` and
/// the web catalogue's `sharing.keep`, `sharing.show` and `sharing.kept`.
@Suite("The words of who sees a moment")
struct ShareWordsTests {
    private static let en = Locale(identifier: "en")
    private static let fr = Locale(identifier: "fr")

    private func words(_ level: MomentAudience, people: Int = 0, names: [String] = []) -> ShareWords {
        ShareWords(pick: FacePick(level: level, people: (0..<people).map { _ in UUID() }), names: names)
    }

    @Test("one or two are named, more are counted")
    func reading() {
        #expect(words(.secret) == .me)
        #expect(words(.people) == .me)
        #expect(words(.connections) == .connections)
        #expect(words(.public) == .everyone)
        #expect(words(.people, people: 1, names: ["Léa"]) == .one("Léa"))
        #expect(words(.people, people: 2, names: ["Léa", "Tom"]) == .two("Léa", "Tom"))
        #expect(words(.people, people: 3, names: ["Léa", "Tom", "Inès"]) == .many(3))
    }

    @Test("people whose names are not all known are counted")
    func unknownNames() {
        #expect(words(.people, people: 1) == .many(1))
        #expect(words(.people, people: 2, names: ["Léa"]) == .many(2))
    }

    @Test("keep", arguments: [
        (ShareWords.me, "Keep for me", "Garder pour moi"),
        (.one("Léa"), "Keep and show to Léa", "Garder et montrer à Léa"),
        (.two("Léa", "Tom"), "Keep and show to Léa and Tom", "Garder et montrer à Léa et Tom"),
        (.many(1), "Keep and show to 1 person", "Garder et montrer à 1 personne"),
        (.many(8), "Keep and show to 8 people", "Garder et montrer à 8 personnes"),
        (.connections, "Keep and show to my connections", "Garder et montrer à mes connexions"),
        (.everyone, "Keep and make public", "Garder et rendre public")
    ])
    func keep(words: ShareWords, english: String, french: String) {
        #expect(words.keep(in: Self.en) == english)
        #expect(words.keep(in: Self.fr) == french)
    }

    @Test("show", arguments: [
        (ShareWords.me, "Show to…", "Montrer à…"),
        (.one("Léa"), "Show to Léa", "Montrer à Léa"),
        (.two("Léa", "Tom"), "Show to Léa and Tom", "Montrer à Léa et Tom"),
        (.many(8), "Show to 8 people", "Montrer à 8 personnes"),
        (.connections, "Show to my connections", "Montrer à mes connexions"),
        (.everyone, "Make public", "Rendre public")
    ])
    func show(words: ShareWords, english: String, french: String) {
        #expect(words.show(in: Self.en) == english)
        #expect(words.show(in: Self.fr) == french)
    }

    @Test("kept, and not seen yet", arguments: [
        (ShareWords.one("Léa"), "Kept for you. Léa can't see it yet", "Gardé pour toi. Léa ne le voit pas encore"),
        (.two("Léa", "Tom"), "Kept for you. Léa and Tom can't see it yet",
         "Gardé pour toi. Léa et Tom ne le voient pas encore"),
        (.many(1), "Kept for you. 1 person can't see it yet", "Gardé pour toi. 1 personne ne le voit pas encore"),
        (.many(8), "Kept for you. 8 people can't see it yet", "Gardé pour toi. 8 personnes ne le voient pas encore"),
        (.connections, "Kept for you. Your connections can't see it yet",
         "Gardé pour toi. Tes connexions ne le voient pas encore"),
        (.everyone, "Kept for you. It isn't public yet", "Gardé pour toi. Il n'est pas encore public")
    ])
    func notYet(words: ShareWords, english: String, french: String) {
        #expect(words.notYet(in: Self.en) == english)
        #expect(words.notYet(in: Self.fr) == french)
    }
}
