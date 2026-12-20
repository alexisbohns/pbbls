import CoreGraphics
import CoreText
import Foundation
import Testing
import UIKit
@testable import Pebbles

/// The open Path's day tags: their words in both languages, the marks drawn
/// from the day (stable, bounded, distinct from one day to the next), the
/// stored setting and the faces bundled for them.
@Suite("Day tags")
struct DayTagTests {
    typealias V = Vectors

    static let monday = V.local(2026, 11, 14)
    static let wednesday = V.local(2026, 11, 16)

    // MARK: - Words

    @Test("each material writes the day its own way, in both languages")
    func words() {
        func words(_ style: DayTagStyle, _ date: Date, _ locale: Locale) -> String {
            DayTagStyle.words(date, style: style, calendar: V.paris, locale: locale)
        }
        #expect(words(.embossed, Self.monday, V.fr) == "LUNDI 14")
        #expect(words(.embossed, Self.wednesday, V.en) == "WEDNESDAY 16")
        #expect(words(.typed, Self.monday, V.fr) == "Lundi 14")
        #expect(words(.typed, Self.monday, V.en) == "Monday 14")
        #expect(words(.corners, Self.wednesday, V.fr) == "Mercredi 16")
        #expect(words(.masking, Self.monday, V.fr) == "lundi 14")
        #expect(words(.masking, Self.monday, V.en) == "Monday 14")
    }

    @Test("only the first character is raised to a capital")
    func capitalizedFirst() {
        #expect(DayTagStyle.capitalizedFirst("élan vital", locale: V.fr) == "Élan vital")
        #expect(DayTagStyle.capitalizedFirst("", locale: V.fr) == "")
    }

    // MARK: - Marks

    @Test("a day always draws the same marks, whatever the hour")
    func stable() {
        let morning = DayTagMarks(date: V.local(2026, 11, 14, 7), calendar: V.paris)
        let night = DayTagMarks(date: V.local(2026, 11, 14, 23, 59), calendar: V.paris)
        #expect(morning == night)
        #expect(morning.tilt(range: 1.6) == night.tilt(range: 1.6))
        #expect(morning.tear(teeth: 6, depth: 4, salt: 1) == night.tear(teeth: 6, depth: 4, salt: 1))
    }

    @Test("two days draw different marks")
    func distinct() {
        let monday = DayTagMarks(date: Self.monday, calendar: V.paris)
        let tuesday = DayTagMarks(date: V.local(2026, 11, 15), calendar: V.paris)
        #expect(monday != tuesday)
        #expect(monday.tilt(range: 1.6) != tuesday.tilt(range: 1.6))
    }

    @Test("the marks stay in their bounds", arguments: 0..<60)
    func bounds(day: Int) {
        let date = V.local(2026, 0, 1, 12).addingTimeInterval(Double(day) * 86_400)
        let marks = DayTagMarks(date: date, calendar: V.paris)
        let tilt = marks.tilt(range: 2)
        #expect(abs(tilt) <= 2 && abs(tilt) >= 0.4)
        #expect(marks.drifts(count: 12, amplitude: 0.7, salt: 1).allSatisfy { abs($0) <= 0.7 })
        let inks = marks.inks(count: 12, low: 0.72)
        #expect(inks.count == 12 && inks.allSatisfy { $0 >= 0.72 && $0 <= 1 })
        let tear = marks.tear(teeth: 6, depth: 4, salt: 1)
        #expect(tear.count == 7 && tear.allSatisfy { $0 >= 0 && $0 <= 4 })
        let cuts = marks.cuts(slant: 3)
        // The scissors start each cut at one corner of its end.
        #expect(min(cuts.leadingTop, cuts.leadingBottom) == 0)
        #expect(min(cuts.trailingTop, cuts.trailingBottom) == 0)
        #expect(max(cuts.leadingTop, cuts.leadingBottom, cuts.trailingTop, cuts.trailingBottom) <= 3)
    }

    @Test("the marks' lists are as long as asked, never negative")
    func counts() {
        let marks = DayTagMarks(seed: 42)
        #expect(marks.drifts(count: 0, amplitude: 1, salt: 0).isEmpty)
        #expect(marks.inks(count: -1, low: 0.5).isEmpty)
        #expect(marks.tear(teeth: 0, depth: 2, salt: 0).count == 2)
    }

    // MARK: - Setting

    @Test("the stored values never change, and an unknown one reads the fallback")
    func storage() {
        #expect(DayTagStyle.allCases.map(\.rawValue) == ["embossed", "typed", "corners", "masking"])
        #expect(DayTagStyle(rawValue: "sticker") == nil)
        #expect(DayTagStyle.fallback == .embossed)
        #expect(DayTagStyle.storageKey == "path.dayTag.style")
    }

    @Test("each style asks for the grain it draws")
    func grains() {
        #expect(DayTagStyle.embossed.grains == [.plastic])
        #expect(DayTagStyle.typed.grains == [.paper])
        #expect(DayTagStyle.corners.grains == [.paper])
        #expect(DayTagStyle.masking.grains == [.fibre])
    }

    // MARK: - Faces

    @Test("the label maker's and the typewriter's faces are bundled and resolve",
          arguments: [("SpaceMono-Bold", "Space Mono"), ("CourierPrime-Regular", "Courier Prime")])
    func faces(_ postScript: String, _ family: String) {
        #expect(Bundle.main.url(forResource: postScript, withExtension: "ttf") != nil, "missing \(postScript).ttf")
        let font = UIFont(name: postScript, size: 16)
        #expect(font?.familyName == family)
    }

    @Test("the faces resolve through DayTagFace, French included", arguments: [DayTagFace.embossed, .typed])
    func faceGlyphs(_ face: DayTagFace) {
        let font = face.uiFont(size: 16)
        #expect(font.fontName != UIFont.monospacedSystemFont(ofSize: 16, weight: .regular).fontName)
        let ctFont = font as CTFont
        var characters = Array("ÉÈÊÀÇÛÔŒéèêàçûôœ—".utf16)
        var glyphs = [CGGlyph](repeating: 0, count: characters.count)
        #expect(CTFontGetGlyphsForCharacters(ctFont, &characters, &glyphs, characters.count))
    }

    @Test("a tag grows with Dynamic Type, up to its cap", arguments: [DayTagFace.embossed, .typed, .corners, .masking])
    func sizes(_ face: DayTagFace) {
        #expect(face.size(dynamicTypeSize: .large) == face.baseSize)
        #expect(face.size(dynamicTypeSize: .accessibility5) <= face.maxSize)
        #expect(face.size(dynamicTypeSize: .xSmall) <= face.baseSize)
    }
}
