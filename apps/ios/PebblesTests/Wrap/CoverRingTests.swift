import CoreGraphics
import Foundation
import SwiftUI
import Testing
@testable import Pebbles

/// Read off the screen: the stones must sit where the sand is raked for them, at any side.
@MainActor
@Suite("The cover's ring", .serialized, .timeLimit(.minutes(1)))
struct CoverRingTests {
    @Test("on a ring smaller than its full size, a stone sits at its seat", arguments: [160, 120] as [CGFloat])
    func seated(side: CGFloat) async throws {
        let cover = MonthCover(
            days: [CoverDay(day: 7, pebbles: [
                CoverPebble(momentId: "00000000-0000-4000-8000-000000000000", emotionId: nil, intensity: 3,
                            polarity: .neutral)
            ])],
            soulsInOrder: [], soulsByPresence: [], inks: [], papers: [])
        let wrap = MonthWrap(
            month: CalendarMonth(year: 2026, month: 10), daysInMonth: 31, firstWeekday: 3, pebbles: 1, people: 0,
            sections: [], cover: cover, weeks: nil, milestones: nil, persons: nil, previousMonth: nil, gem: nil,
            fineEmotions: nil, domains: nil, tone: nil, hours: nil)
        let seat = try #require(await ClothRings.shared.seats(CoverStone.pebbles(cover)).first)

        // Its moment is not loaded: a flat shape, drawn at once, in the grey of no family.
        let screen = try StoneScreen(CoverRing(wrap: wrap, cover: cover, lookups: WrapLookups(), side: side))

        // The ring is in the middle of the screen's 200 points.
        let origin = (200 - side) / 2
        let centre = CGPoint(x: origin + seat.x * side / 361, y: origin + seat.y * side / 361)
        let colour = try #require(StoneOutlines.shared).colour(of: [])
        let value = try #require(Int(colour.dropFirst(), radix: 16))
        let grey = ScreenPixel((value >> 16) & 0xff, (value >> 8) & 0xff, value & 0xff)
        try await until { screen.pixel(centre).isNear(grey) }
    }
}
