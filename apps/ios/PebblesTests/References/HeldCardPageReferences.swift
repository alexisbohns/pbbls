import SwiftUI
import Testing
import UIKit
@testable import Pebbles

extension References {
    /// Moment objects part 1: the whole opened page, the card with nothing added and
    /// the date row, note, voice machine and privacy printed below it. Study k4,
    /// "la page nue". The still has no `ScrollView` (the B2 harness cannot render one),
    /// so a long page is a taller image.
    @Suite("Held card page references")
    @MainActor
    struct HeldCardPageReferences {
        /// Photo, note, voice, public: all four blocks, the recto.
        @Test(arguments: ReferenceScheme.allCases)
        func fullPage(scheme: ReferenceScheme) {
            ReferenceImage.renderAndSave(HeldCardStill(detail: HeldCardFixtures.fullPage), named: "page-full",
                                         config: ReferenceConfig(scheme: scheme))
        }

        /// The verso: the voice block is still there, the turn control names the moment.
        @Test(arguments: ReferenceScheme.allCases)
        func fullPageVerso(scheme: ReferenceScheme) {
            ReferenceImage.renderAndSave(HeldCardStill(detail: HeldCardFixtures.fullPage, face: .verso),
                                         named: "page-full-verso", config: ReferenceConfig(scheme: scheme))
        }

        /// No photo, no note, no voice: the date row and the privacy, one rule between.
        @Test(arguments: ReferenceScheme.allCases)
        func bareMinimum(scheme: ReferenceScheme) {
            ReferenceImage.renderAndSave(
                HeldCardStill(detail: HeldCardFixtures.bareMinimum, palette: HeldCardFixtures.blue),
                named: "page-bare-minimum", config: ReferenceConfig(scheme: scheme))
        }

        /// A 3,000 character note: the page grows below the card, the card keeps its size.
        @Test(arguments: ReferenceScheme.allCases)
        func longNote(scheme: ReferenceScheme) {
            ReferenceImage.renderAndSave(HeldCardStill(detail: HeldCardFixtures.longNote), named: "page-long-note",
                                         config: ReferenceConfig(scheme: scheme))
        }

        /// The note changes the page, never the card: the card is measured alone for both
        /// notes, and the whole still is rendered to show that only its height under the card grew.
        @Test
        func longNoteLeavesTheCardAlone() throws {
            let short = try cardSize(for: HeldCardFixtures.fullPage)
            let long = try cardSize(for: HeldCardFixtures.longNote)
            #expect(short.height > 0)
            #expect(long == short)

            let config = ReferenceConfig(scheme: .paper)
            let shortPage = try #require(ReferenceImage.render(HeldCardStill(detail: HeldCardFixtures.fullPage),
                                                               config: config, locale: .en))
            let longPage = try #require(ReferenceImage.render(HeldCardStill(detail: HeldCardFixtures.longNote),
                                                              config: config, locale: .en))
            #expect(longPage.height > shortPage.height)
        }

        /// Accessibility size 5, one scheme: the date and the turn stack instead of colliding.
        @Test
        func largestType() {
            // `ReferenceConfig` pins only `.large` and `.accessibility2`; the size is set here, inside its pin.
            ReferenceImage.renderAndSave(
                HeldCardStill(detail: HeldCardFixtures.fullPage).environment(\.dynamicTypeSize, .accessibility5),
                named: "page-full-ax5", config: ReferenceConfig(scheme: .paper))
        }

        /// Right to left, one scheme: the blocks mirror.
        @Test
        func rightToLeft() {
            ReferenceImage.renderAndSave(
                HeldCardStill(detail: HeldCardFixtures.fullPage).environment(\.layoutDirection, .rightToLeft),
                named: "page-full-rtl", config: ReferenceConfig(scheme: .paper))
        }

        /// The card at the page's width, laid out alone: it reads the detail, so a longer note
        /// must not move it.
        private func cardSize(for detail: MomentDetail) throws -> CGSize {
            let pebble = try #require(detail.pebble)
            let card = PebbleCard(
                detail: detail, pebble: pebble, palette: HeldCardFixtures.joy,
                ratio: detail.snaps.first.flatMap { HeldCardFixtures.ratio($0.storagePath) },
                width: CardLayout.cardWidth(available: ReferenceConfig.phoneWidth), domains: HeldCardFixtures.domains,
                collectionGlyphs: HeldCardFixtures.collectionGlyphs, soulGlyphs: HeldCardFixtures.soulGlyphs,
                soulOrder: [], turn: CardTurnModel(face: .recto, progress: 0), turnByDrag: false)
                .environment(\.spineSnapSource, SpineFixturePhotos.source)
            let host = UIHostingController(rootView: card)
            return host.sizeThatFits(in: CGSize(width: ReferenceConfig.phoneWidth, height: .infinity))
        }
    }
}
