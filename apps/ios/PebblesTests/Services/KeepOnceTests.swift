import Foundation
import Supabase
import Testing
@testable import Pebbles

@MainActor
@Suite("Kept once")
struct KeepOnceTests: KeepFixtures {
    private let server = FakeMomentServer()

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

    @Test("deleted between the look and the save: refused once, then an ordinary save")
    func deletedInBetween() async throws {
        server.faults = [.lostAnswer]
        let keep = KeepOnce(store: server.store)
        _ = await failure(keep, payload(snap: snap()))
        server.onSave = { server.delete(server.moments[0].id) }
        #expect(await failure(keep, payload(snap: snap())) == .refused(.momentNotFound))
        server.onSave = {}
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

        // Without memory of the save, a page without a photo proves nothing: it stays.
        #expect(try await KeepOnce(store: server.store).save(payload(voice: recording)) == id)
        #expect(server.moments[0].payload.snaps == [other])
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
