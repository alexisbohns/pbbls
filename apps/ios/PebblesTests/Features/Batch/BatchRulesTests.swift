import Foundation
import Testing
@testable import Pebbles

@Suite("Batch rules")
struct BatchRulesTests {
    private func item(_ iso: String) throws -> BatchItem {
        BatchItem(id: UUID(), happenedAt: try #require(ISO8601Flexible.parse(iso)))
    }

    private func calendar(_ zone: String) throws -> Calendar {
        var calendar = Calendar(identifier: .iso8601)
        calendar.timeZone = try #require(TimeZone(identifier: zone))
        return calendar
    }

    @Test("the first twenty are taken, and the others counted")
    func takesTwenty() {
        let (taken, left) = BatchRules.take(Array(0..<25))
        #expect(taken == Array(0..<20))
        #expect(left == 5)
        #expect(BatchRules.take(Array(0..<3)).left == 0)
    }

    @Test("oldest first, and in the order picked at the same instant")
    func order() throws {
        let late = try item("2026-12-20T10:00:00Z")
        let first = try item("2026-12-19T10:00:00Z"), second = try item("2026-12-19T10:00:00Z")
        #expect(BatchRules.oldestFirst([late, first, second]) == [first, second, late])
    }

    @Test("days are the phone's own, oldest first")
    func days() throws {
        // 23:30 UTC is already the next day in Paris.
        let evening = try item("2026-12-19T23:30:00Z"), noon = try item("2026-12-20T11:00:00Z")
        let morning = try item("2026-12-19T09:00:00Z")
        let all = [noon, evening, morning]
        let days = BatchRules.byDay(all, calendar: try calendar("Europe/Paris"))
        #expect(days.map(\.items) == [[morning], [evening, noon]])
        #expect(BatchRules.byDay(all, calendar: try calendar("UTC")).map(\.items) == [[morning, evening], [noon]])
    }

    @Test("VoiceOver hears a quarter of the batch at a time, and the end")
    func announced() {
        #expect((0...20).map { BatchRules.announcedKept($0, of: 20) }
                == [0, 0, 0, 0, 0, 5, 5, 5, 5, 5, 10, 10, 10, 10, 10, 15, 15, 15, 15, 15, 20])
        #expect((0...3).map { BatchRules.announcedKept($0, of: 3) } == [0, 1, 2, 3])
        #expect(BatchRules.announcedKept(5, of: 6) == 4)
    }
}
