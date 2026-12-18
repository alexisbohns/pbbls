import CoreGraphics
import Foundation
import Testing
@testable import Pebbles

/// `cassette` (#1751, boards i5 "sans photo" and k3): a compact audio
/// cassette for a moment with a voice and no photo. A fixed shape, whatever
/// the moment; the band's ink chosen against the pebble's colour.
@Suite("Cassette object")
@MainActor
struct CassetteObjectTests {
    @Test("needs a voice and no photo")
    func needs() {
        #expect(CassetteObject.needs == MomentObjectNeeds(photo: .forbidden, words: false, voice: true))
        #expect(CassetteObject.slug == "cassette")
        #expect(CassetteObject.needs.met(by: ObjectReferenceFixtures.noPhotoVoice))
        #expect(CassetteObject.needs.met(by: ObjectReferenceFixtures.voice(id: 1, name: "Call", souls: 3)))
        #expect(!CassetteObject.needs.met(by: ObjectReferenceFixtures.voice(id: 2, name: "Call", photo: .square)))
        #expect(!CassetteObject.needs.met(by: ObjectReferenceFixtures.noPhotoWords))
        #expect(!CassetteObject.needs.met(by: ObjectReferenceFixtures.photo(.landscape)))
    }

    @Test("draws the shell's plastic and the label's paper")
    func grains() {
        #expect(Set(CassetteObject.grains) == [.plastic, .paper])
    }

    @Test("the emotion is not printed twice: an untitled cassette's title is already its name")
    func emotionNotTwice() {
        let untitled = ObjectReferenceFixtures.voice(id: 6, name: "  ", souls: 1)
        #expect(ObjectWords.title(untitled, locale: Locale(identifier: "en")) == untitled.emotion?.localizedName)
        #expect(CassetteObject.stampEmotion(untitled) == nil)
        let titled = ObjectReferenceFixtures.voice(id: 7, name: "Call", souls: 1)
        #expect(CassetteObject.stampEmotion(titled) == titled.emotion?.localizedName)
        #expect(CassetteObject.stampEmotion(titled) != nil)
    }

    @Test("the aspect is a compact cassette's, for every moment")
    func aspectIsConstant() {
        let fixtures = [ObjectReferenceFixtures.noPhotoVoice, ObjectReferenceFixtures.noPhotoWords,
                        ObjectReferenceFixtures.longest, ObjectReferenceFixtures.longest(photo: nil),
                        ObjectReferenceFixtures.noGlyph, ObjectReferenceFixtures.emojiTitle,
                        ObjectReferenceFixtures.voice(id: 3, name: nil, souls: 8)]
            + ObjectReferenceFixtures.Photo.allCases.map { ObjectReferenceFixtures.photo($0) }
        for snapshot in fixtures {
            #expect(CassetteObject.aspect(for: snapshot) == 1.58)
        }
    }

    @Test("a voice with a photo reads as the proposal, instant")
    func resolvesWithPhotoToProposal() {
        let withPhoto = MomentObjects.resolve("cassette",
                                              for: ObjectReferenceFixtures.voice(id: 4, name: "Call", photo: .portrait))
        #expect(ObjectIdentifier(withPhoto) == ObjectIdentifier(InstantObject.self))
        let voice = MomentObjects.resolve("cassette", for: ObjectReferenceFixtures.noPhotoVoice)
        #expect(ObjectIdentifier(voice) == ObjectIdentifier(CassetteObject.self))
    }

    @Test("the shell: 3u corners, the foot 60u at its base, 46u at its top, 13u tall")
    func shellGeometry() {
        let rect = CGRect(x: 0, y: 0, width: 100, height: 100 / 1.58)
        let foot = CassetteShell.foot(in: rect)
        #expect(foot.base == 60)
        #expect(foot.top == 46)
        #expect(foot.height == 13)
        let bounds = CassetteShell().path(in: rect).boundingRect
        #expect(abs(bounds.width - 100) < 0.01)
        #expect(abs(bounds.height - rect.height) < 0.01)
        let footPath = CassetteShell.footPath(in: rect).boundingRect
        #expect(abs(footPath.width - 60) < 0.01)
        #expect(abs(footPath.minY - (rect.height - 13)) < 0.01)
    }

    @Test("the band's ink: light on a dark band, dark on a pale one")
    func bandInk() {
        // The inks are the day's resolved roles: onSurface dark, onPrimary light.
        let dark = CassetteLayout.darkInkLuminance, light = CassetteLayout.lightInkLuminance
        #expect(dark < 0.05)
        #expect(light > 0.8)
        // The choice is the ink with the higher real contrast, on either side of the crossing.
        for band in stride(from: 0.0, through: 1.0, by: 0.05) {
            let picked = CassetteLayout.bandTakesDarkInk(luminance: band) ? dark : light
            let other = picked == dark ? light : dark
            #expect(CassetteLayout.contrast(band, picked) >= CassetteLayout.contrast(band, other), "at \(band)")
        }
        #expect(abs(CassetteLayout.contrast(1, 0) - 21) < 0.0001)
        #expect(CassetteLayout.bandTakesDarkInk(luminance: 0.05) == false)
        #expect(CassetteLayout.bandTakesDarkInk(luminance: 0.15) == false)
        #expect(CassetteLayout.bandTakesDarkInk(luminance: 0.3) == true)
        #expect(CassetteLayout.bandTakesDarkInk(luminance: 0.8) == true)
        #expect(abs(CassetteLayout.luminance(red: 1, green: 1, blue: 1) - 1) < 0.0001)
        #expect(CassetteLayout.luminance(red: 0, green: 0, blue: 0) == 0)
        // The board's berry band (#8E4955) takes the light ink.
        let berry = CassetteLayout.luminance(red: 0x8E / 255, green: 0x49 / 255, blue: 0x55 / 255)
        #expect(!CassetteLayout.bandTakesDarkInk(luminance: berry))
    }

    @Test("the label's date: short weekday, the locale's numeric date and its time")
    func dateLine() throws {
        let date = try #require(ISO8601Flexible.parse("2026-11-22T16:05:00+01:00"))
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = try #require(TimeZone(identifier: "Europe/Paris"))
        let french = CassetteLayout.dateLine(date, calendar: calendar, locale: Locale(identifier: "fr"))
        #expect(french == "DIM 22/11/2026 · 16:05")
        let american = CassetteLayout.dateLine(date, calendar: calendar, locale: Locale(identifier: "en_US"))
        #expect(american == "SUN 11/22/2026 · 4:05\u{202F}PM")
    }

    @Test("registered")
    func registered() {
        #expect(MomentObjects.all.contains { ObjectIdentifier($0) == ObjectIdentifier(CassetteObject.self) })
    }
}
