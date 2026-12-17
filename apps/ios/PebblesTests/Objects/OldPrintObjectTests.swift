import CoreGraphics
import Foundation
import Testing
@testable import Pebbles

/// `old-print` (#1751, board g6): the black-framed silver print. A photo, or
/// no old print; its shape is the border, the frame and the photo over the
/// margin, `100 / (26.1 + 90.6 / r)`.
@Suite("Old print object")
@MainActor
struct OldPrintObjectTests {
    @Test("needs a photo, and nothing else")
    func needs() {
        #expect(OldPrintObject.needs == MomentObjectNeeds(photo: .required, words: false, voice: false))
        #expect(OldPrintObject.slug == "old-print")
        #expect(!OldPrintObject.needs.met(by: ObjectReferenceFixtures.noPhotoWords))
        #expect(!OldPrintObject.needs.met(by: ObjectReferenceFixtures.noPhotoVoice))
        #expect(OldPrintObject.needs.met(by: ObjectReferenceFixtures.photo(.square)))
    }

    @Test("draws paper's grain, and only that")
    func grains() {
        #expect(OldPrintObject.grains == [.paper])
    }

    @Test("the aspect follows the photo's ratio")
    func aspectByRatio() {
        #expect(abs(OldPrintLayout.aspect(ratio: 1) - 100 / 116.7) < 0.0005)
        #expect(abs(OldPrintLayout.aspect(ratio: 1.5) - 100 / 86.5) < 0.0005)
        #expect(abs(OldPrintLayout.aspect(ratio: 2 / 3) - 100 / 162) < 0.0005)
        let snapshot = ObjectReferenceFixtures.photo(.landscape)
        #expect(OldPrintObject.aspect(for: snapshot) == OldPrintLayout.aspect(ratio: snapshot.photoRatio))
    }

    @Test("a panorama or a screenshot is cropped to 2:1 or 1:2")
    func aspectClampsRatio() {
        #expect(OldPrintLayout.aspect(ratio: 4) == OldPrintLayout.aspect(ratio: 2))
        #expect(OldPrintLayout.aspect(ratio: 0.2) == OldPrintLayout.aspect(ratio: 0.5))
        #expect(OldPrintLayout.aspect(ratio: nil) == OldPrintLayout.aspect(ratio: 1))
    }

    /// The film edge: the day as decoration either side, the date and time on
    /// the app's date locale between them (its order, its hour cycle).
    @Test("the edge markings")
    func edgeTexts() throws {
        let date = try #require(ISO8601Flexible.parse("2026-08-03T19:05:00+02:00"))
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = try #require(TimeZone(identifier: "Europe/Paris"))
        let french = OldPrintLayout.edge(date: date, locale: Locale(identifier: "fr"), calendar: calendar)
        #expect(french.leading == "▸ 3")
        #expect(french.centre == "03/08/2026 · 19:05")
        #expect(french.trailing == "3A")
        let american = OldPrintLayout.edge(date: date, locale: Locale(identifier: "en_US"), calendar: calendar)
        #expect(american.leading == "▸ 3")
        #expect(american.centre == "08/03/2026 · 7:05\u{202F}PM")
        #expect(american.trailing == "3A")
    }

    @Test("a moment without a photo reads as the proposal, telegram for its words")
    func resolvesWithoutPhotoToProposal() {
        let type = MomentObjects.resolve("old-print", for: ObjectReferenceFixtures.noPhotoWords)
        #expect(ObjectIdentifier(type) == ObjectIdentifier(TelegramObject.self))
        let photo = MomentObjects.resolve("old-print", for: ObjectReferenceFixtures.photo(.portrait))
        #expect(ObjectIdentifier(photo) == ObjectIdentifier(OldPrintObject.self))
    }

    @Test("registered")
    func registered() {
        #expect(MomentObjects.all.contains { ObjectIdentifier($0) == ObjectIdentifier(OldPrintObject.self) })
    }
}
