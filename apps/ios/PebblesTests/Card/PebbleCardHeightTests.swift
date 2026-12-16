import SwiftUI
import Testing
import UIKit
@testable import Pebbles

/// The opened card is the Path card scaled: at rest on the recto its shell hugs
/// the recto, and only a verso that is taller makes the panel taller once
/// turned (`FaceStack`).
@Suite("PebbleCard height")
@MainActor
struct PebbleCardHeightTests {
    private func height(of detail: MomentDetail, face: CardFace, progress: Double = 0,
                        model: (any MomentObject.Type)? = nil) throws -> CGFloat {
        let pebble = try #require(detail.pebble)
        let card = PebbleCard(
            detail: detail, pebble: pebble, palette: HeldCardFixtures.joy,
            ratio: detail.snaps.first.flatMap { HeldCardFixtures.ratio($0.storagePath) },
            width: CardLayout.cardWidth(available: ReferenceConfig.phoneWidth), domains: HeldCardFixtures.domains,
            collectionGlyphs: HeldCardFixtures.collectionGlyphs, soulGlyphs: HeldCardFixtures.soulGlyphs,
            soulOrder: [], turn: CardTurnModel(face: face, progress: progress), turnByDrag: false, model: model)
            .environment(\.spineSnapSource, SpineFixturePhotos.source)
        let host = UIHostingController(rootView: card)
        return host.sizeThatFits(in: CGSize(width: ReferenceConfig.phoneWidth, height: .infinity)).height
    }

    @Test("the recto hugs its face: shorter than the verso when the verso is taller")
    func rectoHugs() throws {
        let recto = try height(of: HeldCardFixtures.fullPage, face: .recto)
        let verso = try height(of: HeldCardFixtures.fullPage, face: .verso)
        #expect(recto > 0)
        #expect(recto < verso)
    }

    @Test("a turn eases the height, and is as tall as the verso before it shows")
    func easesBetween() throws {
        let recto = try height(of: HeldCardFixtures.fullPage, face: .recto)
        let verso = try height(of: HeldCardFixtures.fullPage, face: .verso)
        let early = try height(of: HeldCardFixtures.fullPage, face: .recto, progress: 0.25)
        #expect(early > recto && early < verso)
        #expect(abs(early - (recto + verso) / 2) < 1)
        // At the half the panel already holds the verso, so the verso never overflows the shell.
        let half = try height(of: HeldCardFixtures.fullPage, face: .recto, progress: 0.5)
        #expect(abs(half - verso) < 1)
        // The same turn seen from the verso, running back: held, then shrinking.
        let held = try height(of: HeldCardFixtures.fullPage, face: .verso, progress: 0.4)
        #expect(abs(held - verso) < 1)
        let back = try height(of: HeldCardFixtures.fullPage, face: .verso, progress: 0.75)
        #expect(abs(back - early) < 1)
    }

    /// A model with its own ground has no shell around the panel: at rest the
    /// card is the object's own height, and the turn still eases to the verso.
    @Test("a bare object: the recto is the object, the turn eases to the verso")
    func bareObject() throws {
        let width = CardLayout.cardWidth(available: ReferenceConfig.phoneWidth)
        let recto = try height(of: HeldCardFixtures.f1, face: .recto, model: BareStubObject.self)
        #expect(abs(recto - width / BareStubObject.shape) < 0.5)
        let verso = try height(of: HeldCardFixtures.f1, face: .verso, model: BareStubObject.self)
        #expect(verso >= recto)
        let early = try height(of: HeldCardFixtures.f1, face: .recto, progress: 0.25, model: BareStubObject.self)
        #expect(abs(early - (recto + verso) / 2) < 1)
    }
}
