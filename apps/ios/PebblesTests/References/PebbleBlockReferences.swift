import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// The pebble block (part 2) alone, at the card's width on the page ground of a
    /// 393 pt phone: the filled box after mock A, the three kinds in another ink,
    /// long domain names, a payload with five domains, and the seed's open.
    @Suite("Pebble block references")
    @MainActor
    struct PebbleBlockReferences {
        /// Joy, a highlight of the week, two domains: mock A.
        @Test(arguments: ReferenceScheme.allCases)
        func filled(scheme: ReferenceScheme) async {
            await ReferenceImage.renderStonesAndSave(BlockStill(detail: HeldCardFixtures.blockFilled),
                                                     named: "block-filled",
                                                     config: ReferenceConfig(scheme: scheme))
        }

        /// One image per kind, in fear's ink: the chosen curve and figure move, the others stay blind.
        @Test(arguments: ReferenceScheme.allCases)
        func threeKinds(scheme: ReferenceScheme) async {
            for kind in HeldCardFixtures.blockKinds {
                let still = BlockStill(detail: kind.detail, palette: HeldCardFixtures.fear, families: ["fear"])
                await ReferenceImage.renderStonesAndSave(still, named: "block-\(kind.name)",
                                                         config: ReferenceConfig(scheme: scheme))
            }
        }

        /// « développement personnel », « santé mentale », « vie de famille »: centred, wrapped, never cut.
        @Test(arguments: ReferenceScheme.allCases)
        func longDomainNames(scheme: ReferenceScheme) async {
            await ReferenceImage.renderStonesAndSave(BlockStill(detail: HeldCardFixtures.blockLongDomains),
                                                     named: "block-long-domains",
                                                     config: ReferenceConfig(scheme: scheme))
        }

        /// Five domains in the payload, three seals in the cell.
        @Test(arguments: ReferenceScheme.allCases)
        func fiveDomainsShowThree(scheme: ReferenceScheme) async {
            await ReferenceImage.renderStonesAndSave(BlockStill(detail: HeldCardFixtures.blockFiveDomains),
                                                     named: "block-five-domains",
                                                     config: ReferenceConfig(scheme: scheme))
        }

        /// The Path's seed: no domains yet, three blind hollows and no question.
        @Test(arguments: ReferenceScheme.allCases)
        func seeded(scheme: ReferenceScheme) async {
            await ReferenceImage.renderStonesAndSave(BlockStill(detail: HeldCardFixtures.blockSeeded),
                                                     named: "block-seeded",
                                                     config: ReferenceConfig(scheme: scheme))
        }

        /// Accessibility size 5, one scheme, long names: the box grows, figures and seals keep their size.
        @Test
        func largestType() async {
            // `ReferenceConfig` pins only `.large` and `.accessibility2`; the size is set here, inside its pin.
            await ReferenceImage.renderStonesAndSave(
                BlockStill(detail: HeldCardFixtures.blockLongDomains).environment(\.dynamicTypeSize, .accessibility5),
                named: "block-long-domains-ax5", config: ReferenceConfig(scheme: .paper))
        }

        /// The bare moment's block (part 3): the empty box asking to be filled, with no palette yet.
        @Test(arguments: ReferenceScheme.allCases)
        func empty(scheme: ReferenceScheme) async {
            await ReferenceImage.renderStonesAndSave(BlockStill(detail: HeldCardFixtures.f4, palette: nil,
                                                                families: []), named: "block-empty",
                                                     config: ReferenceConfig(scheme: scheme))
        }

        /// Accessibility size 5, one scheme: the empty block reads whole words.
        @Test
        func emptyLargestType() async {
            let still = BlockStill(detail: HeldCardFixtures.f4, palette: nil, families: [])
            await ReferenceImage.renderStonesAndSave(still.environment(\.dynamicTypeSize, .accessibility5),
                                                     named: "block-empty-ax5",
                                                     config: ReferenceConfig(scheme: .paper))
        }

        /// Right to left, one scheme: the stone leads on the right.
        @Test
        func rightToLeft() async {
            await ReferenceImage.renderStonesAndSave(
                BlockStill(detail: HeldCardFixtures.blockFilled).environment(\.layoutDirection, .rightToLeft),
                named: "block-filled-rtl", config: ReferenceConfig(scheme: .paper))
        }

        /// The seed's block and the loaded one stand the same height, so the box does not
        /// grow by a line when the domains land (one-line names on both).
        @Test
        func seededBlockKeepsItsHeight() throws {
            let config = ReferenceConfig(scheme: .paper)
            let seeded = try #require(ReferenceImage.render(BlockStill(detail: HeldCardFixtures.blockSeeded),
                                                            config: config, locale: .en))
            let filled = try #require(ReferenceImage.render(BlockStill(detail: HeldCardFixtures.blockFilled),
                                                            config: config, locale: .en))
            #expect(seeded.height > 0)
            #expect(seeded.height == filled.height)
        }

        /// The empty block on a bare moment and the filled one stand the same height at the default
        /// type, so the completion's crossfade from one to the other does not jump.
        @Test
        func emptyBlockKeepsItsHeight() throws {
            let config = ReferenceConfig(scheme: .paper)
            let empty = try #require(ReferenceImage.render(BlockStill(detail: HeldCardFixtures.f4),
                                                           config: config, locale: .en))
            let filled = try #require(ReferenceImage.render(BlockStill(detail: HeldCardFixtures.blockFilled),
                                                            config: config, locale: .en))
            #expect(empty.height > 0)
            #expect(empty.height == filled.height)
        }
    }
}

/// The pebble block alone at the card's width, centred on the page ground of a 393 pt phone.
private struct BlockStill: View {
    let detail: MomentDetail
    var palette: EmotionPalette? = HeldCardFixtures.joy
    var families = ["joy"]

    var body: some View {
        PebbleBlock(content: .of(detail.pebble), pebble: detail.pebble, palette: palette, families: families,
                    domains: HeldCardFixtures.domains,
                    width: CardLayout.cardWidth(available: ReferenceConfig.phoneWidth))
            .padding(.vertical, 24)
            .frame(width: ReferenceConfig.phoneWidth)
            .background(Color.pebbles.surface)
    }
}
