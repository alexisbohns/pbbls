import CoreGraphics
import Foundation
import SwiftUI
import Testing
@testable import Pebbles

/// `tag` (#1751, board f2): the kraft tag, alone under its loop without a
/// photo, tied to a small print by its string with one. Its layout is in
/// units of the object's width; its string is computed from it.
@Suite("Tag object")
@MainActor
struct TagAssemblyTests {
    private static func close(_ a: CGFloat, _ b: CGFloat, _ tolerance: CGFloat = 0.05) -> Bool {
        abs(a - b) <= tolerance
    }

    @Test("needs nothing: with or without a photo")
    func needs() {
        #expect(TagObject.needs == MomentObjectNeeds(photo: .either, words: false, voice: false))
        #expect(TagObject.slug == "tag")
        #expect(TagObject.needs.met(by: ObjectReferenceFixtures.noPhotoWords))
        #expect(TagObject.needs.met(by: ObjectReferenceFixtures.noPhotoVoice))
        #expect(TagObject.needs.met(by: ObjectReferenceFixtures.photo(.square)))
        let resolved = MomentObjects.resolve("tag", for: ObjectReferenceFixtures.noPhotoWords)
        #expect(ObjectIdentifier(resolved) == ObjectIdentifier(TagObject.self))
    }

    @Test("draws the card's kraft and fibre and the print's paper")
    func grains() {
        #expect(Set(TagObject.grains) == [.kraft, .fibre, .paper])
    }

    @Test("registered")
    func registered() {
        #expect(MomentObjects.all.contains { ObjectIdentifier($0) == ObjectIdentifier(TagObject.self) })
    }

    @Test("without a photo: the tag alone under its loop, 72 % of the width, centred")
    func noPhotoLayout() {
        let layout = TagAssembly.layout(ratio: nil)
        #expect(layout.size.width == 100 && Self.close(layout.size.height, 128.88))
        #expect(layout.loop)
        #expect(layout.print == nil)
        #expect(layout.tag.width == 72 && layout.tag.midX == 50)
        #expect(Self.close(layout.tag.minY, 15.84) && Self.close(layout.tag.height, 113.04))
        #expect(layout.tag.maxY == layout.size.height)
        #expect(Self.close(TagObject.aspect(for: ObjectReferenceFixtures.noPhotoWords), 100 / 128.88, 0.0005))
    }

    /// The Path's height cap already kept the lone tag narrow: its size there does not grow with its frame.
    @Test("on the Path, the lone tag stands at the intensity's cap, no wider than 72 % of the column")
    func lonePathWidth() {
        let column = SpineLayout.Open.column(width: 393)
        let layout = TagAssembly.layout(ratio: nil)
        for intensity in 1...3 {
            let width = ObjectSizes.pathWidth(aspect: layout.size.width / layout.size.height, intensity: intensity,
                                              column: column)
            #expect(layout.tag.width / 100 * width <= 0.72 * column, "intensity \(intensity)")
            #expect(Self.close(layout.size.height / 100 * width, CardSizes.cap(intensity)), "intensity \(intensity)")
        }
    }

    @Test("a landscape photo: the print over the tag's shoulder")
    func landscapeLayout() throws {
        let layout = TagAssembly.layout(ratio: 1.5)
        let print = try #require(layout.print)
        #expect(Self.close(print.minX, 6) && Self.close(print.minY, 6))
        #expect(Self.close(print.width, 75.8) && Self.close(print.height, 52.13))
        #expect(Self.close(layout.tag.minY, 42.13))
        #expect(Self.close(layout.tag.minX, 43) && Self.close(layout.tag.width, 52))
        #expect(Self.close(layout.size.height, 123.77))
        #expect(!layout.loop)
    }

    @Test("a portrait photo: 44 × 66, the tag lower")
    func portraitLayout() throws {
        let layout = TagAssembly.layout(ratio: 2.0 / 3.0)
        let print = try #require(layout.print)
        #expect(Self.close(print.width - 2 * TagAssembly.border, 44))
        #expect(Self.close(print.height - 2 * TagAssembly.border, 66))
        #expect(Self.close(layout.tag.minY, 60.8))
    }

    @Test("the print and the tag stay inside the object; tilted, inside the raster's room")
    func tagInsideBounds() throws {
        let u: CGFloat = 3
        for ratio in (0...15).map({ 0.5 + CGFloat($0) * 0.1 }) + [nil] {
            let layout = TagAssembly.layout(ratio: ratio)
            let bounds = CGRect(origin: .zero, size: layout.size)
            #expect(bounds.contains(layout.tag), "tag at \(String(describing: ratio))")
            if let print = layout.print { #expect(bounds.contains(print), "print at \(String(describing: ratio))") }
            // Every corner, turned as drawn, either way round, lies inside the frame grown by the raster's room.
            let room = TagObject.room(for: layout, u: u)
            let grown = CGRect(x: -room.leading / u, y: -room.top / u,
                               width: layout.size.width + (room.leading + room.trailing) / u,
                               height: layout.size.height + (room.top + room.bottom) / u)
            for (placed, sign) in [(layout, 1.0), (layout.mirrored, -1.0)] {
                var parts = [(placed.tag, placed.print == nil ? 0 : sign * TagAssembly.tagTilt)]
                if let print = placed.print { parts.append((print, sign * TagAssembly.printTilt)) }
                for (rect, tilt) in parts {
                    for corner in TagAssembly.corners(rect) {
                        let turned = TagAssembly.rotate(corner, about: CGPoint(x: rect.midX, y: rect.midY),
                                                        degrees: tilt)
                        #expect(grown.contains(turned), "corner at \(String(describing: ratio)), tilt \(tilt)")
                    }
                }
            }
            // The tilts are slight: no corner passes the frame by more than two units.
            let overhang = TagAssembly.overhang(layout)
            #expect(overhang.top < 2 && overhang.leading < 2 && overhang.bottom < 2)
            #expect(overhang.leading == overhang.trailing)
        }
    }

    @Test("a panorama or a screenshot is cropped to 2:1 or 1:2; a probing photo is square")
    func aspectClampsRatio() {
        #expect(TagAssembly.aspect(ratio: 4, hasPhoto: true) == TagAssembly.aspect(ratio: 2, hasPhoto: true))
        #expect(TagAssembly.aspect(ratio: 0.2, hasPhoto: true) == TagAssembly.aspect(ratio: 0.5, hasPhoto: true))
        #expect(TagAssembly.aspect(ratio: nil, hasPhoto: true) == TagAssembly.aspect(ratio: 1, hasPhoto: true))
        #expect(TagAssembly.aspect(ratio: 1.5, hasPhoto: false) == TagAssembly.aspect(ratio: nil, hasPhoto: false))
        let snapshot = ObjectReferenceFixtures.photo(.landscape)
        #expect(TagObject.aspect(for: snapshot) == TagAssembly.aspect(ratio: snapshot.photoRatio, hasPhoto: true))
    }

    /// The string really fastens: round the print, its two turns reach past
    /// the print's sides and start and end under it (tucked behind the edges),
    /// its two bands cross the whole face, it knots on the face, and its lead,
    /// as drawn, reaches the eyelet. Without a photo, the loop leaves the
    /// eyelet and comes back to it, rising above the tag inside the object.
    /// Which strand lies over which (the draw order) is pinned by the references.
    @Test("the string fastens")
    func stringFastens() throws {
        for ratio: CGFloat in [0.5, 2.0 / 3.0, 1, 1.5, 2] {
            let layout = TagAssembly.layout(ratio: ratio)
            let print = try #require(layout.print)
            let string = TagString.geometry(layout, mirrored: false)
            #expect(string.turns.count == 2)
            for turn in string.turns {
                let outside = turn.reach.x < 0 || turn.reach.x > print.width
                #expect(outside, "a turn reaches past the edge at \(ratio)")
                for end in [turn.start, turn.end] {
                    #expect(end.x > 0 && end.x < print.width, "a turn's end is tucked under the print at \(ratio)")
                }
            }
            #expect(string.turns.contains { $0.reach.x < 0 } && string.turns.contains { $0.reach.x > print.width })
            #expect(string.bands.count == 2)
            for band in string.bands {
                #expect(band.start.x <= 0 && band.end.x >= print.width, "a band crosses the face at \(ratio)")
            }
            let knot = string.knotOnPrint
            #expect(knot.x > 0 && knot.x < print.width && knot.y > 0 && knot.y < print.height)
            let eyelet = TagAssembly.eyeletCentre(layout, tilt: TagAssembly.tagTilt)
            #expect(Self.close(string.leadEnd.x, eyelet.x, 0.001) && Self.close(string.leadEnd.y, eyelet.y, 0.001))
            #expect(!string.lead.isEmpty && !string.under.isEmpty && !string.over.isEmpty && !string.knot.isEmpty)
            // Walk the lead as it is drawn (object units, frame at scale 1): it reaches the eyelet's
            // centre, then turns round its rim and ends on the reinforcing ring.
            let drawn = TagString(geometry: string, part: .lead)
                .path(in: CGRect(origin: .zero, size: layout.size))
            var points: [CGPoint] = []
            drawn.forEach { element in
                switch element {
                case .move(let point), .line(let point): points.append(point)
                case .quadCurve(let point, _), .curve(let point, _, _): points.append(point)
                case .closeSubpath: break
                }
            }
            #expect(points.contains { hypot($0.x - eyelet.x, $0.y - eyelet.y) < 0.001 }, "the lead reaches the eyelet")
            let end = try #require(points.last)
            let ring = TagAssembly.ring / 2 * layout.tag.width / 100
            #expect(hypot(end.x - eyelet.x, end.y - eyelet.y) <= ring, "the lead ends on the eyelet's ring")
        }
        let lone = TagAssembly.layout(ratio: nil)
        let loop = TagString.geometry(lone, mirrored: false)
        #expect(loop.turns.isEmpty && loop.bands.isEmpty && loop.lead.isEmpty)
        let eyelet = TagAssembly.eyeletCentre(lone, tilt: 0)
        for end in [loop.loopStart, loop.loopEnd] {
            #expect(hypot(end.x - eyelet.x, end.y - eyelet.y) < TagAssembly.eyelet / 2, "the loop ends in the eyelet")
        }
        #expect(loop.loopApex.y < lone.tag.minY && loop.loopApex.y > 0)
        #expect(!loop.over.isEmpty && !loop.knot.isEmpty)
    }

    @Test("right to left, the assembly is mirrored")
    func mirrored() throws {
        let layout = TagAssembly.layout(ratio: 1.5)
        let mirror = layout.mirrored
        let print = try #require(mirror.print)
        #expect(Self.close(print.maxX, 94) && Self.close(mirror.tag.minX, 5))
        let string = TagString.geometry(mirror, mirrored: true)
        let eyelet = TagAssembly.eyeletCentre(mirror, tilt: -TagAssembly.tagTilt)
        #expect(Self.close(string.leadEnd.x, eyelet.x, 0.001) && Self.close(string.leadEnd.y, eyelet.y, 0.001))
    }

    /// The struck date: the date locale's day, month and year, and its time, in capitals.
    @Test("the date stamp")
    func dateStamp() throws {
        let date = try #require(ISO8601Flexible.parse("2026-10-08T21:00:00+02:00"))
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = try #require(TimeZone(identifier: "Europe/Paris"))
        let french = TagObject.stamp(date, calendar: calendar, locale: Locale(identifier: "fr"))
        #expect(french.date == "8 OCT. 2026")
        #expect(french.time == "21:00")
        let american = TagObject.stamp(date, calendar: calendar, locale: Locale(identifier: "en_US"))
        #expect(american.date == "OCT 8, 2026")
        #expect(american.time == "9:00\u{202F}PM")
    }
}
