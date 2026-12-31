import Foundation
import Testing
@testable import Pebbles

@Suite("What unanswered saves left behind")
@MainActor
struct KeepTraceTests: KeepFixtures {

    private func contents(
        _ name: String? = "Swim", snap: SaveMomentPayload.Snap? = nil, voice: SaveMomentPayload.Voice? = nil
    ) -> KeepTrace.Contents {
        KeepTrace.Contents(payload(name, words: "Cold", snap: snap, voice: voice))
    }

    @Test("it reads back as it was written, with the moment found")
    func roundTrip() throws {
        let photo = snap()
        var trace = KeepTrace()
        trace.add(.create, contents(snap: photo, voice: voice()))
        trace.found(UUID(), by: photo.id)
        trace.add(.update, contents("Dawn"))
        let data = try JSONEncoder().encode(trace)
        #expect(try JSONDecoder().decode(KeepTrace.self, from: data) == trace)
    }

    @Test("the same attempt again counts once")
    func identicalAttempts() {
        var trace = KeepTrace()
        let page = contents(snap: snap())
        for _ in 0..<50 { trace.add(.create, page) }
        #expect(trace.attempts.count == 1)
    }

    @Test("only what may have made the moment found is compared")
    func makers() {
        let (photo, recording) = (snap(), voice())
        var trace = KeepTrace()
        trace.add(.create, contents())
        trace.add(.create, contents(voice: recording))
        trace.add(.create, contents(snap: photo, voice: recording))
        trace.found(UUID(), by: photo.id)
        #expect(trace.moment?.makers == [contents(snap: photo, voice: recording)])
        trace.found(UUID(), by: recording.id)
        #expect(trace.moment?.makers.count == 2)
        trace.found(UUID(), as: contents())
        #expect(trace.moment?.makers == [contents()])
        #expect(trace.attempts.count == 3, "the others stay in the trace")
    }

    @Test("removing the photo sent here leaves one added elsewhere beside it")
    func removalKeepsTheirs() {
        let (mine, theirs) = (snap(), snap())
        var trace = KeepTrace()
        trace.add(.create, contents(snap: mine))
        trace.found(UUID(), by: mine.id)
        var now = contents(snap: mine)
        now.photos.append(theirs)
        #expect(trace.update(holding: now, to: contents())?.snaps == [theirs])
    }

    @Test("a deleted moment is forgotten with the saves onto it, not what made it")
    func deleted() {
        let photo = snap()
        var trace = KeepTrace()
        trace.add(.create, contents(snap: photo))
        trace.found(UUID(), by: photo.id)
        trace.add(.update, contents("Dawn"))
        trace.forgetMoment()
        #expect(trace.moment == nil && trace.creates.count == 1 && trace.attempts.count == 1)
    }

    /// Verbatim rows, one as Postgres writes microseconds, one with explicit nulls.
    @Test("a moment is read as the server writes it, and an unreadable date fails the read")
    func rows() throws {
        let id = UUID()
        let full = """
        {"name": "Swim", "description": "Cold", "happened_at": "2026-12-31T08:00:00.517203+00:00", "snaps": \
        [{"id": "\(id.uuidString.lowercased())", "storage_path": "u/s", "sort_order": 0}], \
        "voice": {"id": "\(id.uuidString.lowercased())", "storage_path": "u/v/voice.m4a", "duration_ms": 4000}}
        """
        let row = try JSONDecoder().decode(MomentContentsRow.self, from: Data(full.utf8)).contents
        #expect(row.name == "Swim" && row.words == "Cold" && row.photos.map(\.id) == [id] && row.voice?.id == id)
        #expect(row.happenedAt.map(ISO8601Flexible.string(from:)) == "2026-12-31T08:00:00Z")

        let bare = #"{"name":null,"description":null,"happened_at":"2026-12-31T08:00:00+00:00","snaps":[],"voice":null}"#
        let none = try JSONDecoder().decode(MomentContentsRow.self, from: Data(bare.utf8)).contents
        #expect(none.isEmpty && none.words == nil)

        let odd = bare.replacingOccurrences(of: "2026-12-31T08", with: "soon")
        #expect(throws: DecodingError.self) {
            try JSONDecoder().decode(MomentContentsRow.self, from: Data(odd.utf8))
        }
    }
}
