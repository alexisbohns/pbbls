import SwiftUI
import Testing
import UIKit
@testable import Pebbles

extension References {
    /// Moment objects part 1: the whole opened page, the header (the date between ‹ and ⋯),
    /// the card with nothing added and the sharing, note, voice machine, collections and
    /// pebble block printed below it. Study k4,
    /// "la page nue". The still has no `ScrollView` (the B2 harness cannot render one),
    /// so a long page is a taller image.
    @Suite("Held card page references")
    @MainActor
    struct HeldCardPageReferences {
        /// Photo, note, voice, public: all four blocks, the recto.
        @Test(arguments: ReferenceScheme.allCases)
        func fullPage(scheme: ReferenceScheme) async {
            await ReferenceImage.renderStonesAndSave(HeldCardStill(detail: HeldCardFixtures.fullPage, showsBar: true),
                                                     named: "page-full",
                                                     config: ReferenceConfig(scheme: scheme))
        }

        /// No photo, no note, no voice: the header over the card, then the sharing and the pebble block.
        @Test(arguments: ReferenceScheme.allCases)
        func bareMinimum(scheme: ReferenceScheme) async {
            await ReferenceImage.renderStonesAndSave(
                HeldCardStill(detail: HeldCardFixtures.bareMinimum, palette: HeldCardFixtures.blue,
                              families: ["sadness"], showsBar: true),
                named: "page-bare-minimum", config: ReferenceConfig(scheme: scheme))
        }

        /// A 3,000 character note: the page grows below the card, the card keeps its size.
        @Test(arguments: ReferenceScheme.allCases)
        func longNote(scheme: ReferenceScheme) async {
            await ReferenceImage.renderStonesAndSave(HeldCardStill(detail: HeldCardFixtures.longNote),
                                                     named: "page-long-note",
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

        /// Accessibility size 5, one scheme: the header's date takes two lines between the buttons.
        @Test
        func largestType() async {
            // `ReferenceConfig` pins only `.large` and `.accessibility2`; the size is set here, inside its pin.
            await ReferenceImage.renderStonesAndSave(
                HeldCardStill(detail: HeldCardFixtures.fullPage, showsBar: true)
                    .environment(\.dynamicTypeSize, .accessibility5),
                named: "page-full-ax5", config: ReferenceConfig(scheme: .paper))
        }

        /// Review Focus 5: accessibility size 5 and the longest French date (« Mer. 30 sept. 2026 · 20:30 »).
        /// The date wraps to two centred lines and never runs under a button; the buttons keep 44 pt.
        @Test
        func headerLargestType() async {
            await ReferenceImage.renderStonesAndSave(
                HeldCardStill(detail: HeldCardFixtures.septemberWednesday, showsBar: true, showsBlocks: false,
                              dateLocale: Locale(identifier: "fr_FR"))
                    .environment(\.dynamicTypeSize, .accessibility5),
                named: "page-header-ax5-fr-date", config: ReferenceConfig(scheme: .paper))
        }

        /// The same date at xxxLarge, the largest non-accessibility size: two centred lines at most,
        /// never cut to "…" and never under a button.
        @Test
        func headerXxxLargeType() async {
            await ReferenceImage.renderStonesAndSave(
                HeldCardStill(detail: HeldCardFixtures.septemberWednesday, showsBar: true, showsBlocks: false,
                              dateLocale: Locale(identifier: "fr_FR"))
                    .environment(\.dynamicTypeSize, .xxxLarge),
                named: "page-header-xxxl-fr-date", config: ReferenceConfig(scheme: .paper))
        }

        /// Right to left, one scheme: the blocks mirror, and ‹ trails.
        @Test
        func rightToLeft() async {
            await ReferenceImage.renderStonesAndSave(
                HeldCardStill(detail: HeldCardFixtures.fullPage, showsBar: true)
                    .environment(\.layoutDirection, .rightToLeft),
                named: "page-full-rtl", config: ReferenceConfig(scheme: .paper))
        }

        /// The card at the page's width, laid out alone: it reads the detail, so a longer note
        /// must not move it.
        private func cardSize(for detail: MomentDetail) throws -> CGSize {
            let pebble = try #require(detail.pebble)
            let card = PebbleCard(
                detail: detail, pebble: pebble, palette: HeldCardFixtures.joy, families: ["joy"],
                ratio: detail.snaps.first.flatMap { HeldCardFixtures.ratio($0.storagePath) },
                width: CardLayout.cardWidth(available: ReferenceConfig.phoneWidth),
                soulGlyphs: HeldCardFixtures.soulGlyphs, soulOrder: [])
                .environment(\.spineSnapSource, SpineFixturePhotos.source)
            let host = UIHostingController(rootView: card)
            return host.sizeThatFits(in: CGSize(width: ReferenceConfig.phoneWidth, height: .infinity))
        }
    }
}
