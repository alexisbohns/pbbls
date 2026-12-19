import Foundation
import Testing
@testable import Pebbles

@Suite("Pebble block content") struct PebbleBlockContentTests {
    let fr = Locale(identifier: "fr_FR")

    private func pebble(_ polarity: ValencePolarity = .neutral, _ size: ValenceSizeGroup = .small,
                        domains: Int = 0) -> MomentDetail.Pebble {
        let positiveness: Int
        switch polarity {
        case .lowlight: positiveness = -1
        case .neutral: positiveness = 0
        case .highlight: positiveness = 1
        }
        let intensity: Int
        switch size {
        case .small: intensity = 1
        case .medium: intensity = 2
        case .large: intensity = 3
        }
        let refs = (0..<domains).map { DomainRef(id: UUID(), slug: "domain-\($0)", name: "Domain \($0)") }
        return MomentDetail.Pebble(
            id: UUID(), intensity: intensity, positiveness: positiveness, visibility: .private,
            emotion: EmotionRef(id: UUID(), slug: "joy", name: "Joy"), glyph: nil, domains: refs, souls: [],
            collections: [])
    }

    @Test func filledWords() {
        let c = PebbleBlockContent.of(HeldCardFixtures.fullPage.pebble)       // positiveness 1, intensity 2
        #expect(PebbleBlockWords.value(.polarity, c, locale: fr) == "positif")
        #expect(PebbleBlockWords.value(.intensity, c, locale: fr) == "de la semaine")
        #expect(PebbleBlockWords.value(.emotion, c, locale: fr) == c.emotion?.localizedName.lowercased(with: fr))
        #expect(PebbleBlockWords.value(.stone, c, locale: fr) == nil)
    }

    @Test func intensityKeepsDayWeekMonth() {
        let words = ValenceSizeGroup.allCases.map {
            PebbleBlockWords.value(.intensity, .of(pebble(.neutral, $0)), locale: fr)
        }
        #expect(words == ["du jour", "de la semaine", "du mois"])
    }

    @Test func emptyAsks() {
        #expect(PebbleBlockCell.allCases.map { PebbleBlockWords.value($0, .empty, locale: fr) }
            == ["une pierre", "laquelle ?", "lesquels ?", "quel sens ?", "de quand ?"])
    }

    @Test func threeDomainsAtMost() { #expect(PebbleBlockContent.of(pebble(domains: 5)).domains.count == 3) }

    @Test func seededPebbleHasNoQuestions() {
        let seeded = PebbleBlockContent.of(pebble(domains: 0))
        #expect(PebbleBlockWords.value(.domains, seeded, locale: fr) == nil)
        #expect(PebbleBlockWords.accessibilityLabel(.domains, seeded, locale: fr) == "Domaines")
    }

    @Test func cellReadsLabelThenValue() {
        #expect(PebbleBlockWords.accessibilityLabel(.polarity, .of(pebble(.highlight, .small)), locale: fr)
            == "Polarité, positif")
    }

    @Test func figures() {
        #expect(BlockFigures.polarityStack.first == .highlight)
        #expect(BlockFigures.polarityStack.filter { BlockFigures.inks($0, chosen: .neutral) } == [.neutral])
        #expect(!BlockFigures.intensityRow.contains { BlockFigures.inks($0, chosen: nil) })
    }

    // Beyond the brief's seven: the empty block, the stone and the domains' names.

    @Test func nilPebbleIsEmpty() {
        #expect(PebbleBlockContent.of(nil) == .empty)
        #expect(PebbleBlockContent.empty.isEmpty)
        #expect(PebbleBlockContent.empty.polarity == nil)
        #expect(PebbleBlockContent.empty.intensity == nil)
        #expect(!PebbleBlockContent.of(pebble()).isEmpty)
    }

    @Test func emptyStoneReadsAsAuthored() {
        #expect(PebbleBlockWords.accessibilityLabel(.stone, .empty, locale: fr) == "Une pierre")
        #expect(PebbleBlockWords.label(.stone) == nil)
        #expect(PebbleBlockWords.label(.polarity) != nil)
    }

    @Test func filledStoneReadsItsKind() {
        let c = PebbleBlockContent.of(pebble(.highlight, .large))
        #expect(PebbleBlockWords.accessibilityLabel(.stone, c, locale: fr)
            == SpineCopy.stoneKind(.highlightLarge, locale: fr))
    }

    @Test func domainNamesJoinInTheLocalesList() {
        let c = PebbleBlockContent.of(pebble(domains: 2))
        let names = c.domains.map { PebbleBlockWords.domainName($0, locale: fr) }
        #expect(names == ["domain 0", "domain 1"])
        #expect(PebbleBlockWords.accessibilityLabel(.domains, c, locale: fr) == "Domaines, domain 0 et domain 1")
    }

    @Test func emptyAccessibilityLabelsCarryTheQuestion() {
        #expect(PebbleBlockWords.accessibilityLabel(.emotion, .empty, locale: fr) == "Émotion, laquelle ?")
    }
}
