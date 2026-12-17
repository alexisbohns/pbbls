import CoreGraphics
import Foundation
import Testing
@testable import Pebbles

/// `instant` (#1751): the instant print. A photo, or no instant; its shape is
/// the photo window over the bottom margin, `100 / (33 + 88 / r)`.
@Suite("Instant object")
@MainActor
struct InstantObjectTests {
    @Test("needs a photo, and nothing else")
    func needs() {
        #expect(InstantObject.needs == MomentObjectNeeds(photo: .required, words: false, voice: false))
        #expect(InstantObject.slug == "instant")
        #expect(!InstantObject.needs.met(by: ObjectReferenceFixtures.noPhotoWords))
        #expect(!InstantObject.needs.met(by: ObjectReferenceFixtures.noPhotoVoice))
        #expect(InstantObject.needs.met(by: ObjectReferenceFixtures.photo(.square)))
    }

    @Test("draws paper's grain, and only that")
    func grains() {
        #expect(InstantObject.grains == [.paper])
    }

    @Test("the aspect follows the photo's ratio")
    func aspectByRatio() {
        #expect(abs(InstantLayout.aspect(ratio: 1) - 100 / 121) < 0.0005)
        #expect(abs(InstantLayout.aspect(ratio: 1.5) - 100 / (33 + 88 / 1.5)) < 0.0005)
        #expect(abs(InstantLayout.aspect(ratio: 2 / 3) - 100 / 165) < 0.0005)
        let snapshot = ObjectReferenceFixtures.photo(.landscape)
        #expect(InstantObject.aspect(for: snapshot) == InstantLayout.aspect(ratio: snapshot.photoRatio))
    }

    @Test("a panorama or a screenshot is cropped to 2:1 or 1:2")
    func aspectClampsRatio() {
        #expect(InstantLayout.aspect(ratio: 4) == InstantLayout.aspect(ratio: 2))
        #expect(InstantLayout.aspect(ratio: 0.2) == InstantLayout.aspect(ratio: 0.5))
    }

    @Test("a photo still probing is drawn square")
    func pendingIsSquare() {
        #expect(InstantLayout.aspect(ratio: nil) == InstantLayout.aspect(ratio: 1))
    }

    @Test("a moment without a photo reads as the proposal, telegram for its words")
    func resolvesWithoutPhotoToProposal() {
        let type = MomentObjects.resolve("instant", for: ObjectReferenceFixtures.noPhotoWords)
        #expect(ObjectIdentifier(type) == ObjectIdentifier(TelegramObject.self))
        let photo = MomentObjects.resolve("instant", for: ObjectReferenceFixtures.photo(.portrait))
        #expect(ObjectIdentifier(photo) == ObjectIdentifier(InstantObject.self))
    }

    @Test("registered")
    func registered() {
        #expect(MomentObjects.all.contains { ObjectIdentifier($0) == ObjectIdentifier(InstantObject.self) })
    }

    @Test("the date stamp: abbreviated weekday, day, month, year, then the time")
    func dateLine() throws {
        let date = try #require(ISO8601Flexible.parse("2026-07-11T22:40:00+02:00"))
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = try #require(TimeZone(identifier: "Europe/Paris"))
        #expect(InstantLayout.dateLine(date, calendar: calendar, locale: Locale(identifier: "fr"))
                == "sam. 11 juil. 2026 · 22:40")
    }
}
