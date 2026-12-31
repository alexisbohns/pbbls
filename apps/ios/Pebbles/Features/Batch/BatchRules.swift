import Foundation

/// One photo of a batch, and the moment it becomes.
struct BatchItem: Identifiable, Equatable {
    enum State { case waiting, sending, kept, failed }

    /// The photo's id, made once: every attempt sends the same one, so a retry
    /// can never make a second moment.
    let id: UUID
    var happenedAt: Date
    /// False when the photo has no date: it is dated now.
    var isFromPhoto = false
    var state: State = .waiting
    var momentId: UUID?
}

struct BatchDay: Identifiable, Equatable {
    let day: Date
    var items: [BatchItem]

    var id: Date { day }
}

/// Several photos at once (F6): what is taken, and in which order it is shown.
/// The rules of `apps/web/lib/record/batch.ts`.
enum BatchRules {
    static let max = 20
    /// Photos sent at the same time.
    static let atOnce = 2

    /// The system's picker stops at the same number by itself.
    static func take<Photo>(_ picked: [Photo]) -> (taken: [Photo], left: Int) {
        (Array(picked.prefix(max)), Swift.max(0, picked.count - max))
    }

    /// Oldest first. Photos of the same instant keep the order they were picked in.
    static func oldestFirst(_ items: [BatchItem]) -> [BatchItem] {
        items.enumerated()
            .sorted { ($0.element.happenedAt, $0.offset) < ($1.element.happenedAt, $1.offset) }
            .map(\.element)
    }

    /// By day where the phone is, oldest first.
    static func byDay(_ items: [BatchItem], calendar: Calendar) -> [BatchDay] {
        oldestFirst(items).reduce(into: []) { days, item in
            let day = calendar.startOfDay(for: item.happenedAt)
            if days.last?.day == day {
                days[days.count - 1].items.append(item)
            } else {
                days.append(BatchDay(day: day, items: [item]))
            }
        }
    }

    /// The count VoiceOver hears: about four times in a batch, not at each photo.
    static func announcedKept(_ kept: Int, of total: Int) -> Int {
        guard kept < total else { return kept }
        let step = (total + 3) / 4
        return kept / step * step
    }
}
