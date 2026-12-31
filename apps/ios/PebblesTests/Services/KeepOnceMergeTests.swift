import Foundation
import Testing
@testable import Pebbles

/// Saving onto the moment found again: what changed here is sent, what another
/// device did stays.
@Suite("Kept once — another device changed it meanwhile")
@MainActor
struct KeepOnceMergeTests: KeepFixtures {
    private let server = FakeMomentServer()

    private var moment: SaveMomentPayload { server.moments[0].payload }

    /// A first save whose answer was lost, whether or not the app was killed since.
    private func lost(_ page: SaveMomentPayload, killed: Bool) async -> KeepOnce {
        var trace = KeepTrace()
        let keep = KeepOnce(store: server.store) { trace = $0 }
        server.faults = [.lostAnswer]
        _ = await failure(keep, page)
        return killed ? KeepOnce(store: server.store, trace: trace) : keep
    }

    @Test("a photo added there stays on a voice kept here", arguments: [true, false])
    func photoAddedThere(killed: Bool) async throws {
        let (recording, theirs) = (voice(), snap())
        let keep = await lost(payload(nil, voice: recording), killed: killed)
        server.elsewhere { $0.snaps = [theirs] }
        _ = try await keep.save(payload(nil, voice: recording))
        #expect(moment.snaps == [theirs] && moment.voice == recording)
    }

    @Test("a photo replaced there is not sent back", arguments: [true, false])
    func photoReplacedThere(killed: Bool) async throws {
        let (photo, recording, theirs) = (snap(), voice(), snap())
        let keep = await lost(payload(snap: photo, voice: recording), killed: killed)
        server.elsewhere { $0.snaps = [theirs] }
        _ = try await keep.save(payload("Dawn", snap: photo, voice: recording))
        #expect(moment.snaps == [theirs] && moment.name == "Dawn")
    }

    @Test("a name, words and a date given there stay", arguments: [true, false])
    func textsChangedThere(killed: Bool) async throws {
        let photo = snap(), later = when.addingTimeInterval(3_600)
        let keep = await lost(payload(nil, snap: photo), killed: killed)
        server.elsewhere {
            $0.name = "Lake"
            $0.description = "Cold"
            $0.happenedAt = later
        }
        _ = try await keep.save(payload(nil, snap: photo))
        #expect(moment.name == "Lake" && moment.description == "Cold" && moment.happenedAt == later)
        #expect(server.moments.count == 1)
    }

    @Test("a photo removed here goes, unless it was replaced there")
    func photoRemovedHere() async throws {
        for replaced in [false, true] {
            let server = FakeMomentServer(), theirs = snap(), recording = voice()
            let keep = KeepOnce(store: server.store)
            server.faults = [.lostAnswer]
            _ = await failure(keep, payload(snap: snap(), voice: recording))
            if replaced { server.elsewhere { $0.snaps = [theirs] } }
            _ = try await keep.save(payload(voice: recording))
            #expect(server.moments[0].payload.snaps == (replaced ? [theirs] : []))
        }
    }

    @Test("a voice removed here goes, unless it was replaced there")
    func voiceRemovedHere() async throws {
        for replaced in [false, true] {
            let server = FakeMomentServer(), theirs = voice(), photo = snap()
            let keep = KeepOnce(store: server.store)
            server.faults = [.lostAnswer]
            _ = await failure(keep, payload(snap: photo, voice: voice()))
            if replaced { server.elsewhere { $0.voice = theirs } }
            _ = try await keep.save(payload(snap: photo))
            #expect(server.moments[0].payload.voice == (replaced ? theirs : nil))
        }
    }

    @Test("a photo replaced here and there: the one chosen here is the last")
    func photoReplacedBoth() async throws {
        let recording = voice(), mine = snap()
        let keep = await lost(payload(snap: snap(), voice: recording), killed: true)
        server.elsewhere { $0.snaps = [snap()] }
        _ = try await keep.save(payload(snap: mine, voice: recording))
        #expect(moment.snaps == [mine])
    }

    @Test("a voice replaced here and there: the one recorded here is the last")
    func voiceReplacedBoth() async throws {
        let photo = snap(), mine = voice()
        let keep = await lost(payload(snap: photo, voice: voice()), killed: true)
        server.elsewhere { $0.voice = voice() }
        _ = try await keep.save(payload(snap: photo, voice: mine))
        #expect(moment.voice == mine)
    }

    // MARK: - Several attempts

    /// The first attempt did not carry the voice that led here, so it cannot
    /// have made this moment and does not count.
    @Test("the first never arrived, the second landed, the photo changed there: the old one is not sent back",
          arguments: [true, false])
    func secondAttemptLanded(killed: Bool) async throws {
        let (photo, recording, theirs) = (snap(), voice(), snap())
        var trace = KeepTrace()
        var keep = KeepOnce(store: server.store) { trace = $0 }
        server.faults = [.neverArrived, .lostAnswer]
        _ = await failure(keep, payload())
        if killed { keep = KeepOnce(store: server.store, trace: trace) { trace = $0 } }
        let page = payload("Dawn", snap: photo, voice: recording)
        _ = await failure(keep, page)
        server.elsewhere { $0.snaps = [theirs] }
        if killed { keep = KeepOnce(store: server.store, trace: trace) }
        _ = try await keep.save(page)
        #expect(server.moments.count == 1)
        #expect(moment.snaps == [theirs] && moment.voice == recording && moment.name == "Dawn")
    }

    enum Change: CaseIterable {
        case name, words, wordsCleared, date, photoRemoved, photoReplaced, voiceRemoved, voiceReplaced
    }

    /// The other side of the same rule: the first attempt did make the moment,
    /// late, so what changed after it is sent.
    @Test("the first landed after the second was lost: what changed between them is not missing",
          arguments: Change.allCases, [true, false])
    func firstLandsLate(change: Change, killed: Bool) async throws {
        let first = payload(words: "By the canal", snap: snap(), voice: voice())
        var page = first
        switch change {
        case .name: page.name = "Dawn"
        case .words: page.description = "Cold"
        case .wordsCleared: page.description = nil
        case .date: page.happenedAt = when.addingTimeInterval(3_600)
        case .photoRemoved: page.snaps = nil
        case .photoReplaced: page.snaps = [snap()]
        case .voiceRemoved: page.voice = nil
        case .voiceReplaced: page.voice = voice()
        }
        // Found by the lookup, or by the 23505 when it lands after the lookup.
        for landsAfterTheLookup in [false, true] {
            let server = FakeMomentServer()
            var trace = KeepTrace()
            var keep = KeepOnce(store: server.store) { trace = $0 }
            server.faults = [.neverArrived, .neverArrived]
            _ = await failure(keep, first)
            _ = await failure(keep, page)
            if killed { keep = KeepOnce(store: server.store, trace: trace) }
            if landsAfterTheLookup {
                server.onSave = {
                    server.onSave = {}
                    _ = try? server.land(first)
                }
            } else {
                _ = try server.land(first)
            }
            _ = try await keep.save(page)
            #expect(server.moments.count == 1)
            let moment = server.moments[0].payload
            #expect(KeepTrace.Contents(moment) == KeepTrace.Contents(page))
        }
    }

    @Test("a name alone that landed late takes what changed after it", arguments: [true, false])
    func nameAloneLandsLate(addsPhoto: Bool) async throws {
        let keep = KeepOnce(store: server.store)
        server.faults = [.neverArrived, .neverArrived]
        _ = await failure(keep, payload("Swim"))
        let page = payload("Dawn", words: "Cold", snap: addsPhoto ? snap() : nil)
        _ = await failure(keep, page)
        _ = try server.land(payload("Swim"))
        _ = try await keep.save(page)
        #expect(server.moments.count == 1)
        #expect(KeepTrace.Contents(moment) == KeepTrace.Contents(page))
    }

    /// Either attempt may have made it, so the last choice made here wins.
    @Test("both attempts carried the voice that leads here, and the photo changed here and there")
    func eitherAttempt() async throws {
        let (photo, recording) = (snap(), voice())
        let keep = KeepOnce(store: server.store)
        server.faults = [.neverArrived, .lostAnswer]
        _ = await failure(keep, payload(snap: snap(), voice: recording))
        _ = await failure(keep, payload(snap: photo, voice: recording))
        server.elsewhere { $0.snaps = [snap()] }
        _ = try await keep.save(payload(snap: photo, voice: recording))
        #expect(server.moments.count == 1 && moment.snaps == [photo])
    }

    @Test("a save onto it was not answered: what it carried is sent again if it is not there",
          arguments: [FakeMomentServer.Fault.lostAnswer, .neverArrived].indices, [true, false])
    func updateUnanswered(index: Int, killed: Bool) async throws {
        let fault = [FakeMomentServer.Fault.lostAnswer, .neverArrived][index]
        let recording = voice(), last = snap()
        var trace = KeepTrace()
        var keep = KeepOnce(store: server.store) { trace = $0 }
        server.faults = [.lostAnswer, fault]
        _ = await failure(keep, payload(words: "By the canal", snap: snap(), voice: recording))
        let page = payload("Dawn", snap: last)
        _ = await failure(keep, page)
        if killed { keep = KeepOnce(store: server.store, trace: trace) }
        _ = try await keep.save(page)
        #expect(server.moments.count == 1)
        #expect(moment.name == "Dawn" && moment.description == nil)
        #expect(moment.snaps == [last] && moment.voice == nil)
    }

    @Test("a name alone is known again after a save onto it changed the name")
    func renamedByAnUnansweredUpdate() async throws {
        let keep = KeepOnce(store: server.store)
        server.faults = [.lostAnswer, .lostAnswer]
        _ = await failure(keep, payload("Swim"))
        _ = await failure(keep, payload("Dawn"))
        _ = try await keep.save(payload("Dusk"))
        #expect(server.moments.count == 1 && moment.name == "Dusk")
    }

    @Test("emptied half here and half there: the name still on the page goes with it")
    func neverSentEmpty() async throws {
        let photo = snap()
        let keep = await lost(payload("Swim", snap: photo), killed: false)
        server.elsewhere { $0.name = nil }
        _ = try await keep.save(payload("Swim"))
        #expect(moment.name == "Swim" && moment.snaps == [])
    }

    @Test("the name cleared here is cleared, though the photo gone there comes back with it")
    func neverSentEmptyClearsTheName() async throws {
        let photo = snap()
        let keep = await lost(payload("Swim", snap: photo, voice: voice()), killed: false)
        server.elsewhere { $0.snaps = [] }
        _ = try await keep.save(payload(nil, snap: photo))
        #expect(moment.name == nil && moment.voice == nil && moment.snaps == [photo])
    }

    @Test("changed there after a save onto it was not answered: that stays", arguments: [true, false])
    func changedThereAfterAnUpdate(killed: Bool) async throws {
        let (photo, recording, theirs) = (snap(), voice(), snap())
        var trace = KeepTrace()
        var keep = KeepOnce(store: server.store) { trace = $0 }
        server.faults = [.lostAnswer, .lostAnswer]
        _ = await failure(keep, payload("Swim", snap: photo, voice: recording))
        let page = payload("Dawn", snap: photo, voice: recording)
        _ = await failure(keep, page)
        server.elsewhere {
            $0.snaps = [theirs]
            $0.description = "Cold"
        }
        if killed { keep = KeepOnce(store: server.store, trace: trace) }
        _ = try await keep.save(page)
        #expect(server.moments.count == 1)
        #expect(moment.name == "Dawn" && moment.description == "Cold")
        #expect(moment.snaps == [theirs] && moment.voice == recording)
    }

    @Test("the moment is known but cannot be read: nothing is sent, and it is still known after")
    func knownMomentUnread() async throws {
        var trace = KeepTrace()
        let keep = KeepOnce(store: server.store) { trace = $0 }
        server.faults = [.lostAnswer, .neverArrived]
        _ = await failure(keep, payload("Swim"))
        _ = await failure(keep, payload("Dawn"))
        let known = trace

        server.readsFail = true
        #expect(await failure(keep, payload("Dusk")) == .unanswered)
        #expect(server.saves.count == 2 && trace == known && known.moment != nil)

        server.readsFail = false
        _ = try await keep.save(payload("Dusk"))
        #expect(server.moments.count == 1 && moment.name == "Dusk")
    }

    // MARK: - No memory of the attempt

    @Test("found by its photo with no memory: what the page holds is sent, what it lacks is left alone")
    func noMemory() async throws {
        let photo = snap(), theirs = voice()
        _ = try await KeepOnce(store: server.store).save(payload("Swim", words: "Cold", snap: photo))
        server.elsewhere { $0.voice = theirs }
        _ = try await KeepOnce(store: server.store).save(payload(nil, words: "Colder", snap: photo))
        #expect(moment.name == "Swim" && moment.description == "Colder")
        #expect(moment.voice == theirs && moment.snaps == [photo])
        #expect(server.saves.last?.snaps == nil)
    }

    @Test("a page the moment already holds is not sent again")
    func nothingToSend() async throws {
        let keep = await lost(payload(snap: snap()), killed: false)
        let page = moment
        _ = try await keep.save(page)
        #expect(server.saves.count == 1)
    }
}
