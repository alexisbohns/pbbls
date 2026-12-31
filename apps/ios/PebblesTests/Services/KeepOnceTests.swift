import Foundation
import Supabase
import Testing
@testable import Pebbles

/// `save_moment` and the reads around it, with the real primary keys: a photo or
/// a voice id is written once, an unknown moment id is refused, and any answer
/// can be lost after its write landed.
@MainActor
final class FakeMomentServer {
    enum Fault { case lostAnswer, neverArrived, refused(String) }

    private(set) var moments: [(id: UUID, payload: SaveMomentPayload)] = []
    private(set) var saves: [SaveMomentPayload] = []
    private(set) var lookups: [String] = []
    /// One per save, in order; an empty queue answers.
    var faults: [Fault?] = []
    var readsFail = false
    /// Added to every row of a read by name: what else the moment holds by then.
    var rowExtras: [String: Any] = [:]

    var store: KeepStore {
        KeepStore(
            save: { try self.save($0) },
            momentOfSnap: { id in
                try self.read("snap \(id)")
                return self.moments.first { $0.payload.snaps?.contains { $0.id == id } == true }?.id
            },
            momentOfVoice: { id in
                try self.read("voice \(id)")
                return self.moments.first { $0.payload.voice?.id == id }?.id
            },
            momentsNamed: { name, date in
                try self.read("name \(name)")
                let stamp = ISO8601Flexible.string(from: date)
                return try self.moments.enumerated().reversed().filter {
                    $0.element.payload.name == name
                        && $0.element.payload.happenedAt.map(ISO8601Flexible.string(from:)) == stamp
                }.map { try KeepRow.make($0.element.payload, id: $0.element.id, order: $0.offset, self.rowExtras) }
            })
    }

    private func read(_ lookup: String) throws {
        lookups.append(lookup)
        if readsFail { throw URLError(.notConnectedToInternet) }
    }

    private func save(_ payload: SaveMomentPayload) throws -> UUID {
        saves.append(payload)
        let fault = faults.isEmpty ? nil : faults.removeFirst()
        if case .refused(let slug) = fault { throw PostgrestError(code: "P0001", message: slug) }
        if case .neverArrived = fault { throw URLError(.notConnectedToInternet) }
        let id = try write(payload)
        if case .lostAnswer = fault { throw URLError(.networkConnectionLost) }
        return id
    }

    private func write(_ payload: SaveMomentPayload) throws -> UUID {
        let others = moments.filter { $0.id != payload.id }
        let taken = payload.snaps?.contains { snap in others.contains { $0.payload.snaps?.contains(snap) == true } }
        if taken == true || (payload.voice != nil && others.contains { $0.payload.voice?.id == payload.voice?.id }) {
            throw PostgrestError(code: "23505", message: "duplicate key value violates unique constraint")
        }
        guard let id = payload.id else {
            let new = UUID()
            moments.append((new, payload))
            return new
        }
        guard let index = moments.firstIndex(where: { $0.id == id }) else {
            throw PostgrestError(code: "P0002", message: "moment_not_found")
        }
        var row = moments[index].payload
        if let name = payload.name { row.name = name.isEmpty ? nil : name }
        if let words = payload.description { row.description = words.isEmpty ? nil : words }
        row.happenedAt = payload.happenedAt ?? row.happenedAt
        row.snaps = payload.snaps ?? row.snaps
        row.voice = payload.removeVoice == true ? nil : payload.voice ?? row.voice
        moments[index].payload = row
        return id
    }

    func delete(_ id: UUID) { moments.removeAll { $0.id == id } }
}

/// A `v_moments_full` row, decoded as the app decodes it.
enum KeepRow {
    static func make(
        _ payload: SaveMomentPayload, id: UUID = UUID(), order: Int = 0, _ extras: [String: Any] = [:]
    ) throws -> MomentDetail {
        var row: [String: Any] = [
            "id": id.uuidString, "user_id": MomentFixtures.ownerId,
            "happened_at": ISO8601Flexible.string(from: payload.happenedAt ?? .now),
            "created_at": "2026-12-31T09:00:0\(order).517203+00:00", "updated_at": "2026-12-31T09:00:00+00:00",
            "snaps": [Any](), "souls": [Any](), "audience": "secret", "audience_connection_ids": [Any](),
            "photos_shared": false
        ]
        row["name"] = payload.name
        row["description"] = payload.description
        row.merge(extras) { $1 }
        row = row.filter { !($0.value is Absent) }
        return try JSONDecoder().decode(MomentDetail.self, from: JSONSerialization.data(withJSONObject: row))
    }

    /// Leaves a key out of the row, as an older server would.
    struct Absent {}
}

@MainActor
@Suite("Kept once")
struct KeepOnceTests {
    private let when = Date(timeIntervalSince1970: 1_798_704_000)
    private let server = FakeMomentServer()

    private func snap() -> SaveMomentPayload.Snap {
        let id = UUID()
        return SaveMomentPayload.Snap(id: id, storagePath: "u/\(id)", sortOrder: 0)
    }

    private func voice() -> SaveMomentPayload.Voice {
        let id = UUID()
        return SaveMomentPayload.Voice(id: id, storagePath: "u/\(id)/voice.m4a", durationMs: 4_000)
    }

    private func payload(
        _ name: String? = "Swim", words: String? = nil,
        snap: SaveMomentPayload.Snap? = nil, voice: SaveMomentPayload.Voice? = nil
    ) -> SaveMomentPayload {
        var payload = SaveMomentPayload()
        payload.name = name
        payload.description = words
        payload.happenedAt = when
        payload.snaps = snap.map { [$0] }
        payload.voice = voice
        return payload
    }

    /// Runs a save that must fail, and says how.
    private func failure(_ keep: KeepOnce, _ payload: SaveMomentPayload) async -> WriteFailure? {
        do {
            _ = try await keep.save(payload)
            return nil
        } catch { return WriteFailure(error) }
    }

    // MARK: - After a lost answer

    @Test func lostAnswerThenRetryIsOneMoment() async throws {
        for payload in [payload(snap: snap()), payload(nil, voice: voice()), payload(words: "By the canal")] {
            let server = FakeMomentServer()
            server.faults = [.lostAnswer]
            let keep = KeepOnce(store: server.store)

            #expect(await failure(keep, payload) == .unanswered)
            let id = try await keep.save(payload)

            #expect(server.moments.map(\.id) == [id])
        }
    }

    @Test func wordsChangedAfterALostAnswer() async throws {
        server.faults = [.lostAnswer]
        let keep = KeepOnce(store: server.store)
        let photo = snap()

        _ = await failure(keep, payload(words: "By the canal", snap: photo))
        let id = try await keep.save(payload("Swim at dawn", snap: photo))

        let second = try #require(server.saves.last)
        #expect(second.id == id)
        #expect(second.name == "Swim at dawn")
        // "" clears: the words went from the page.
        #expect(second.description == "")
        // The photo is the one it holds: not sent again.
        #expect(second.snaps == nil)
        #expect(server.moments.count == 1)
        #expect(server.moments[0].payload.name == "Swim at dawn")
        #expect(server.moments[0].payload.description == nil)
        #expect(server.moments[0].payload.snaps == [photo])
    }

    @Test func photoReplacedAfterALostAnswer() async throws {
        server.faults = [.lostAnswer]
        let keep = KeepOnce(store: server.store)
        let (first, second) = (snap(), snap())

        _ = await failure(keep, payload(snap: first))
        let id = try await keep.save(payload(snap: second))

        #expect(server.lookups == ["snap \(first.id)"])
        #expect(server.moments.map(\.id) == [id])
        #expect(server.moments[0].payload.snaps == [second])
    }

    @Test func photoRemovedAfterALostAnswer() async throws {
        server.faults = [.lostAnswer]
        let keep = KeepOnce(store: server.store)

        _ = await failure(keep, payload(snap: snap()))
        _ = try await keep.save(payload())

        #expect(server.saves.last?.snaps == [])
        #expect(server.moments.count == 1)
    }

    @Test func voiceRemovedAfterALostAnswer() async throws {
        server.faults = [.lostAnswer]
        let keep = KeepOnce(store: server.store)

        _ = await failure(keep, payload(voice: voice()))
        _ = try await keep.save(payload())

        #expect(server.saves.last?.removeVoice == true)
        #expect(server.moments.count == 1)
        #expect(server.moments[0].payload.voice == nil)
    }

    @Test func nameOnlyIsFoundByNameDateAndWords() async throws {
        server.faults = [.lostAnswer]
        let keep = KeepOnce(store: server.store)

        _ = await failure(keep, payload("Coffee", words: "With Tom"))
        let id = try await keep.save(payload("Coffee", words: "With Tom and Ana"))

        #expect(server.lookups == ["name Coffee"])
        #expect(server.moments.map(\.id) == [id])
        #expect(server.moments[0].payload.description == "With Tom and Ana")
    }

    @Test func typedWordsAreNotUsedToSearch() async throws {
        server.faults = [.lostAnswer]
        let keep = KeepOnce(store: server.store)

        _ = await failure(keep, payload("Coffee"))
        var retry = payload("Tea", words: "Green")
        retry.happenedAt = when.addingTimeInterval(3_600)
        _ = try await keep.save(retry)

        #expect(server.lookups == ["name Coffee"])
        #expect(server.moments.count == 1)
        #expect(server.moments[0].payload.name == "Tea")
        #expect(server.moments[0].payload.happenedAt == retry.happenedAt)
    }

    @Test func nothingFoundSavesNormally() async throws {
        server.faults = [.neverArrived]
        let keep = KeepOnce(store: server.store)

        _ = await failure(keep, payload(snap: snap()))
        _ = try await keep.save(payload(snap: snap()))

        #expect(server.saves.last?.id == nil)
        #expect(server.moments.count == 1)
    }

    @Test func failedLookupSavesNothing() async throws {
        server.faults = [.lostAnswer]
        let keep = KeepOnce(store: server.store)
        _ = await failure(keep, payload(snap: snap()))

        server.readsFail = true
        #expect(await failure(keep, payload("Later", snap: snap())) == .unanswered)
        #expect(server.saves.count == 1)

        // Still remembered: once reads work again, the moment is found.
        server.readsFail = false
        _ = try await keep.save(payload("Later", snap: snap()))
        #expect(server.moments.count == 1)
    }

    @Test("a lookup the server refuses still says nothing about the moment")
    func refusedLookupIsUnanswered() async throws {
        var store = server.store
        store.momentOfSnap = { _ in throw PostgrestError(code: "PGRST301", message: "JWT expired") }
        server.faults = [.lostAnswer]
        let keep = KeepOnce(store: store)

        _ = await failure(keep, payload(snap: snap()))
        #expect(await failure(keep, payload(snap: snap())) == .unanswered)
        #expect(server.saves.count == 1)
    }

    @Test("the answer to the retry is lost too, and the photo changed each time")
    func lostTwice() async throws {
        server.faults = [.lostAnswer, .lostAnswer]
        let keep = KeepOnce(store: server.store)
        let last = snap()

        _ = await failure(keep, payload(snap: snap()))
        _ = await failure(keep, payload(snap: snap()))
        _ = try await keep.save(payload(snap: last))

        #expect(server.moments.count == 1)
        #expect(server.moments[0].payload.snaps == [last])
    }

    @Test("the photo is taken back to the first one after a second save that never arrived")
    func unsureOfThePhotoSendsIt() async throws {
        server.faults = [.lostAnswer, .lostAnswer]
        let keep = KeepOnce(store: server.store)
        let first = snap()

        _ = await failure(keep, payload(snap: first))
        _ = await failure(keep, payload(snap: snap()))
        _ = try await keep.save(payload(snap: first))

        #expect(server.moments.count == 1)
        #expect(server.moments[0].payload.snaps == [first])
    }

    @Test("a refused retry still knows its moment")
    func refusedRetryKeepsTheMoment() async throws {
        server.faults = [.lostAnswer, .refused("media_quota_exceeded")]
        let keep = KeepOnce(store: server.store)

        _ = await failure(keep, payload(snap: snap()))
        #expect(await failure(keep, payload(snap: snap())) == .refused(.mediaQuotaExceeded))
        _ = try await keep.save(payload(snap: snap()))

        #expect(server.moments.count == 1)
    }

    @Test("a moment deleted meanwhile is let go: the next save is an ordinary one")
    func deletedMeanwhile() async throws {
        server.faults = [.lostAnswer, .refused("media_quota_exceeded")]
        let keep = KeepOnce(store: server.store)
        _ = await failure(keep, payload(snap: snap()))
        _ = await failure(keep, payload(snap: snap()))
        server.delete(server.moments[0].id)

        #expect(await failure(keep, payload(snap: snap())) == .refused(.momentNotFound))
        _ = try await keep.save(payload(snap: snap()))
        #expect(server.moments.count == 1)
    }

    @Test("once answered, the next save is another moment")
    func successForgets() async throws {
        server.faults = [.lostAnswer]
        let keep = KeepOnce(store: server.store)
        _ = await failure(keep, payload("Coffee"))
        _ = try await keep.save(payload("Coffee"))
        _ = try await keep.save(payload("Coffee"))
        #expect(server.moments.count == 2)
    }

    // MARK: - A match by name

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

    // MARK: - 23505: a page restored after a kill remembers nothing

    @Test func duplicateKeyFindsBySnapThenVoice() async throws {
        let (photo, recording) = (snap(), voice())
        let id = try await KeepOnce(store: server.store).save(payload(snap: photo, voice: recording))

        // The photo leads to it, and is not sent again.
        #expect(try await KeepOnce(store: server.store).save(payload("Dawn", snap: photo, voice: recording)) == id)
        #expect(server.lookups == ["snap \(photo.id)"])
        #expect(server.saves.last?.snaps == nil)

        // The photo changed since: the voice leads to it, and the new photo goes with it.
        let other = snap()
        #expect(try await KeepOnce(store: server.store).save(payload(snap: other, voice: recording)) == id)
        #expect(server.lookups.suffix(2) == ["snap \(other.id)", "voice \(recording.id)"])
        #expect(server.moments.count == 1)
        #expect(server.moments[0].payload.snaps == [other])

        // The photo was removed since: it goes from the moment too.
        #expect(try await KeepOnce(store: server.store).save(payload(voice: recording)) == id)
        #expect(server.moments[0].payload.snaps == [])
    }

    @Test func duplicateKeyWithNoRowRethrows() async throws {
        let duplicate = PostgrestError(code: "23505", message: "duplicate key value")
        var saves = 0
        var store = server.store
        store.save = { _ in saves += 1; throw duplicate }

        await #expect { try await KeepOnce(store: store).save(payload(snap: snap(), voice: voice())) } throws: {
            ($0 as? PostgrestError)?.code == "23505"
        }
        #expect(saves == 1)
        // Neither photo nor voice: nothing to look for, and never by name.
        await #expect(throws: PostgrestError.self) { try await KeepOnce(store: store).save(payload("Coffee")) }
        #expect(server.lookups.count == 2)
    }

    @Test("a 23505 whose lookup fails is remembered, even if the photo changes next")
    func duplicateKeyThenFailedLookup() async throws {
        let photo = snap()
        _ = try await KeepOnce(store: server.store).save(payload(snap: photo))
        let keep = KeepOnce(store: server.store)

        server.readsFail = true
        #expect(await failure(keep, payload(snap: photo)) == .unanswered)
        server.readsFail = false
        _ = try await keep.save(payload(snap: snap()))

        #expect(server.moments.count == 1)
    }

    // MARK: - Refusals, and moments that have an id

    @Test func aRefusalIsNotRemembered() async throws {
        server.faults = [.refused("moment_empty")]
        let keep = KeepOnce(store: server.store)

        #expect(await failure(keep, payload(snap: snap())) == .refused(.momentEmpty))
        _ = try await keep.save(payload(snap: snap()))

        #expect(server.lookups.isEmpty)
        #expect(server.saves.last?.id == nil)
    }

    @Test("a moment that already has its id is saved as it is")
    func anEditIsSentAsItIs() async throws {
        let id = try await KeepOnce(store: server.store).save(payload("Coffee"))
        var edit = payload("Tea")
        edit.id = id
        server.faults = [.lostAnswer]
        let keep = KeepOnce(store: server.store)

        _ = await failure(keep, edit)
        _ = try await keep.save(edit)

        #expect(server.lookups.isEmpty)
        #expect(server.saves.suffix(2) == [edit, edit])
    }

    @Test("a code is a refusal; anything without one is a lost answer")
    func writeFailures() {
        #expect(WriteFailure(PostgrestError(code: "P0001", message: "moment_empty")) == .refused(.momentEmpty))
        #expect(WriteFailure(PostgrestError(code: "23505", message: "duplicate key")) == .refused(nil))
        #expect(WriteFailure(PostgrestError(message: "upstream timed out")) == .unanswered)
        #expect(WriteFailure(URLError(.timedOut)) == .unanswered)
        #expect(WriteFailure(CancellationError()) == .unanswered)
    }

    @Test("an unanswered save says it could not be checked; a refusal keeps its own line")
    func messages() {
        let unchecked = String(localized: "We couldn't check that your moment was kept. Try again: it won't be kept twice.")
        #expect(userMessageForKeepError(URLError(.timedOut)) == unchecked)
        #expect(userMessageForKeepError(PostgrestError(code: "P0001", message: "media_quota_exceeded"))
            == MomentWriteError.mediaQuotaExceeded.userMessage)
    }
}
