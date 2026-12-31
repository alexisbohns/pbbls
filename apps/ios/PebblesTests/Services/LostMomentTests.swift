import Foundation
import Testing
@testable import Pebbles

@MainActor
@Suite("Kept once — a match by name")
struct LostMomentTests: KeepFixtures {
    private let server = FakeMomentServer()

    @Test func twoCoffeesAtEightAreTwoMoments() async throws {
        let keep = KeepOnce(store: server.store)
        _ = try await keep.save(payload("Coffee", words: "With Ana"))
        server.faults = [.neverArrived]
        _ = await failure(keep, payload("Coffee", words: "With Tom"))
        _ = try await keep.save(payload("Coffee", words: "With Tom"))

        #expect(server.saves.last?.id == nil)
        #expect(server.moments.map(\.payload.description) == ["With Ana", "With Tom"])
    }

    /// What tells an older moment from the one the lost save would have made.
    enum Older: CaseIterable {
        case photo, voice, pebble, person, shared, toConnections, unknownPeople, unknownAudience, laterSecond, otherName

        func row(of payload: SaveMomentPayload) throws -> MomentDetail {
            var payload = payload
            var extras: [String: Any] = [:]
            switch self {
            case .photo: extras["snaps"] = [["id": UUID().uuidString, "storage_path": "u/s", "sort_order": 0]]
            case .voice: extras["voice"] = ["id": UUID().uuidString, "storage_path": "u/v", "duration_ms": 4_000]
            case .pebble:
                let whole = try JSONSerialization.jsonObject(with: MomentFixtures.completedMoment) as? [String: Any]
                extras["pebble"] = whole?["pebble"]
            case .person: extras["souls"] = [["id": MomentFixtures.soulId, "name": "Ana"]]
            case .shared:
                extras["audience"] = "people"
                extras["audience_connection_ids"] = [UUID().uuidString]
            case .toConnections: extras["audience"] = "connections"
            case .unknownPeople: extras["souls"] = KeepRow.Absent()
            case .unknownAudience: extras["audience"] = "someday"
            case .laterSecond: payload.happenedAt = payload.happenedAt?.addingTimeInterval(1)
            case .otherName: payload.name = "Tea"
            }
            return try KeepRow.make(payload, extras)
        }
    }

    @Test(arguments: Older.allCases)
    func anOlderMomentIsNeverTaken(_ older: Older) throws {
        let lost = payload("Coffee")
        let same = try KeepRow.make(lost)
        #expect(KeepOnce.lostMoment(of: lost, among: [same]) == same.id)
        #expect(KeepOnce.lostMoment(of: lost, among: [try older.row(of: lost)]) == nil)
    }

    @Test("a person noted since the lost save leaves that moment alone, end to end")
    func personNotedMeansAnOrdinarySave() async throws {
        server.faults = [.lostAnswer]
        server.rowExtras = ["souls": [["id": MomentFixtures.soulId, "name": "Ana"]]]
        let keep = KeepOnce(store: server.store)
        _ = await failure(keep, payload("Coffee"))
        _ = try await keep.save(payload("Coffee"))
        #expect(server.saves.last?.id == nil)
    }

    @Test func noWordsMatchesNoWords() throws {
        let bare = try KeepRow.make(payload("Coffee"))
        let told = try KeepRow.make(payload("Coffee", words: "With Tom"))
        #expect(KeepOnce.lostMoment(of: payload("Coffee"), among: [bare]) == bare.id)
        #expect(KeepOnce.lostMoment(of: payload("Coffee", words: ""), among: [bare]) == bare.id)
        #expect(KeepOnce.lostMoment(of: payload("Coffee"), among: [told]) == nil)
        #expect(KeepOnce.lostMoment(of: payload("Coffee", words: "With Tom"), among: [bare]) == nil)
    }

    @Test("the name is compared trimmed, the date without its fraction")
    func trimmedNameAndWholeSecond() throws {
        let row = try KeepRow.make(payload("Coffee"))
        var lost = payload(" Coffee ")
        lost.happenedAt = when.addingTimeInterval(0.7)
        #expect(KeepOnce.lostMoment(of: lost, among: [row]) == row.id)
    }

    @Test func theNewestOfTwoIsTaken() throws {
        let older = try KeepRow.make(payload("Coffee"), order: 1)
        let newer = try KeepRow.make(payload("Coffee"), order: 2)
        #expect(KeepOnce.lostMoment(of: payload("Coffee"), among: [newer, older]) == newer.id)
        #expect(KeepOnce.lostMoment(of: payload("Coffee"), among: [older, newer]) == newer.id)
    }
}
