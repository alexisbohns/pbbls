import Foundation
import Testing
@testable import Pebbles

/// #1146 §State model: the page's model loads `v_moments_full` and reloads in
/// place; every save, delete and completion calls the opener once and bumps
/// `MomentsRevision` once from the opener's tab; a delete that closes the page
/// sets `leaving` before it returns, so that close never flies (E4).
@Suite("HeldCardModel")
@MainActor
struct HeldCardModelTests {
    struct Failure: Error {}
    final class Calls: @unchecked Sendable { var count = 0 }

    private func detail(_ data: Data = MomentFixtures.completedMoment) throws -> MomentDetail {
        try JSONDecoder().decode(MomentDetail.self, from: data)
    }

    private func model(_ calls: Calls = Calls()) -> HeldCardModel {
        HeldCardModel(momentId: MomentFixtures.uuid("0b7c3f5e-2d41-4a8e-9f6b-1c2d3e4f5a6b"), origin: .people,
                      onChanged: { calls.count += 1 })
    }

    @Test("the first load publishes the detail")
    func firstLoad() async throws {
        let model = model()
        #expect(model.phase == .loading)
        let fresh = try detail()
        await model.load { fresh }
        #expect(model.phase == .loaded)
        #expect(model.detail?.id == fresh.id)
    }

    @Test("the people just written show at once, by name, whatever the reload does")
    func peopleSaved() async throws {
        let model = model()
        let fresh = try detail()
        await model.load { fresh }
        let ana = try #require(fresh.people.first), ben = UUID(), abel = UUID()
        model.peopleSaved(MomentPeople.named(
            [ana.id, ben, abel], in: [ana, .init(id: ben, name: "Ben"), .init(id: abel, name: "Abel")]))
        await model.load { throw Failure() }
        #expect(model.detail?.people.map(\.name) == ["Abel", "Ana", "Ben"])
        #expect(model.detail?.people.contains(ana) == true)
        model.peopleSaved([])
        #expect(model.detail?.people.isEmpty == true)
    }

    @Test("a failed first load fails; a failed reload keeps the page")
    func failures() async throws {
        let first = model()
        await first.load { throw Failure() }
        #expect(first.phase == .failed)
        let shown = model()
        let fresh = try detail()
        await shown.load { fresh }
        await shown.load { throw Failure() }
        #expect(shown.phase == .loaded && shown.detail != nil)
    }

    @Test("only the latest load applies when two overlap")
    func latestLoadWins() async throws {
        let model = model()
        let stale = try detail()
        let fresh = try detail(MomentFixtures.Captured.detailPhoto)
        let gate = AsyncStream<Void>.makeStream()
        let started = Calls()
        async let slow: Void = model.load {
            started.count = 1
            for await _ in gate.stream { break }
            return stale
        }
        // The model runs on the main actor: let the slow load begin before the fast one.
        while started.count == 0 { await Task.yield() }
        await model.load { fresh }
        gate.continuation.yield()
        gate.continuation.finish()
        await slow
        #expect(model.detail?.id == fresh.id)
    }

    @Test("isLoading is true while the latest fetch is in flight, false after it succeeds or throws")
    func isLoadingDuringFetch() async throws {
        let model = model()
        let fresh = try detail()
        #expect(!model.isLoading)
        let seen = Calls()
        await model.load {
            seen.count = model.isLoading ? 1 : -1
            return fresh
        }
        #expect(seen.count == 1)
        #expect(!model.isLoading)
        await model.load { throw Failure() }
        #expect(!model.isLoading)

        // Two overlapping loads: false only once the latest returns, whatever the order.
        let firstGate = AsyncStream<Void>.makeStream()
        let secondGate = AsyncStream<Void>.makeStream()
        let started = Calls()
        async let first: Void = model.load {
            started.count += 1
            for await _ in firstGate.stream { break }
            return fresh
        }
        while started.count < 1 { await Task.yield() }
        async let second: Void = model.load {
            started.count += 1
            for await _ in secondGate.stream { break }
            return fresh
        }
        while started.count < 2 { await Task.yield() }
        #expect(model.isLoading)
        firstGate.continuation.yield()
        firstGate.continuation.finish()
        await first
        #expect(model.isLoading)
        secondGate.continuation.yield()
        secondGate.continuation.finish()
        await second
        #expect(!model.isLoading)
    }

    @Test("a card save's hold ends with its reload, or at once when the save fails")
    func printHold() async throws {
        let model = model()
        let fresh = try detail()
        await model.load { fresh }
        #expect(!model.printHeld)

        // The save lands: the reload that follows ends the hold, together with isLoading.
        model.holdPrint()
        #expect(model.printHeld)
        let seen = Calls()
        await model.load {
            seen.count = model.printHeld ? 1 : -1
            return fresh
        }
        #expect(seen.count == 1)
        #expect(!model.printHeld && !model.isLoading)

        // A load already in flight when the hold starts is not the save's reload.
        let gate = AsyncStream<Void>.makeStream()
        let started = Calls()
        async let earlier: Void = model.load {
            started.count = 1
            for await _ in gate.stream { break }
            return fresh
        }
        while started.count == 0 { await Task.yield() }
        model.holdPrint()
        gate.continuation.yield()
        gate.continuation.finish()
        await earlier
        #expect(model.printHeld)

        // The save fails: no reload follows, the release ends the hold.
        model.releasePrint()
        #expect(!model.printHeld)
    }

    @Test("a change calls the opener once and bumps the revision once, from the opener's tab")
    func changed() {
        let calls = Calls()
        let model = model(calls)
        let revision = MomentsRevision()
        model.changed(revision)
        #expect(calls.count == 1)
        #expect(revision.value == 1 && revision.lastOrigin == .people)
    }

    @Test("deleting the moment closes the page, leaving first")
    func deleteMoment() async throws {
        let calls = Calls()
        let model = model(calls)
        let revision = MomentsRevision()
        let target = MomentDeleteTarget(detail: try detail())
        let outcome = await model.delete(.moment, target: target, revision: revision) { _, _ in }
        #expect(outcome == .closes)
        #expect(model.leaving)
        #expect(calls.count == 1 && revision.value == 1)
    }

    @Test("deleting only the pebble reloads the page in place")
    func deletePebble() async throws {
        let model = model()
        let revision = MomentsRevision()
        let target = MomentDeleteTarget(detail: try detail())
        let outcome = await model.delete(.pebbleKeepMoment, target: target, revision: revision) { _, _ in }
        #expect(outcome == .reloads)
        #expect(!model.leaving)
        #expect(revision.value == 1)
    }

    @Test("a failed delete changes nothing and says so")
    func deleteFails() async throws {
        let calls = Calls()
        let model = model(calls)
        let revision = MomentsRevision()
        let target = MomentDeleteTarget(detail: try detail())
        let outcome = await model.delete(.moment, target: target, revision: revision) { _, _ in throw Failure() }
        #expect(outcome == .failed)
        #expect(!model.leaving && !model.isDeleting)
        #expect(calls.count == 0 && revision.value == 0)
    }

    // MARK: - Completion (D6)

    @Test("a reload finding a pebble on a bare moment publishes the pebble and the completion together")
    func completion() async throws {
        let model = model()
        let bare = try detail(MomentFixtures.photoOnlyMoment)
        let completed = try detail()
        await model.load { bare }
        #expect(model.completion == nil)
        await model.load { completed }
        #expect(model.detail?.pebble != nil)
        #expect(model.completion == HeldCardModel.Completion(pebbleId: try #require(completed.pebble?.id),
                                                              unsealed: bare))
    }

    @Test("the completion keeps the bare detail the page draws until the print, through the skin save's reload")
    func completionKeepsTheBareDetail() async throws {
        let model = model()
        let bare = try detail(MomentFixtures.photoOnlyMoment)
        let completed = try detail()
        await model.load { bare }
        await model.load { completed }
        #expect(model.completion?.unsealed == bare)
        #expect(model.detail == completed)
        await model.load { completed }
        #expect(model.completion?.unsealed == bare)
        #expect(model.detail == completed)
    }

    @Test("the completion holds through a later reload until it is shown")
    func holds() async throws {
        let model = model()
        let bare = try detail(MomentFixtures.photoOnlyMoment)
        let completed = try detail()
        await model.load { bare }
        await model.load { completed }
        await model.load { completed }
        #expect(model.completion != nil)
        model.printEnded()
        #expect(model.completion == nil && model.announcing)
        await model.load { completed }
        #expect(model.completion == nil)
        model.announced()
        #expect(!model.announcing)
    }

    @Test("the completion clears when the pebble disappears")
    func clears() async throws {
        let model = model()
        let bare = try detail(MomentFixtures.photoOnlyMoment)
        await model.load { bare }
        await model.load { try detail() }
        await model.load { bare }
        #expect(model.completion == nil)
    }

    @Test("a completed moment opened as such never prints")
    func noPrintOnOpen() async throws {
        let model = model()
        await model.load { try detail() }
        #expect(model.completion == nil)
    }
}

/// #1914: after a write of the people whose answer was lost, nothing opens on
/// the old list, neither the chooser nor the Complete flow.
@Suite("HeldCardModel, people in doubt")
@MainActor
struct HeldCardPeopleDoubtTests {
    private struct Failure: Error {}

    /// Léa and Tom on a bare moment, and the same without Tom.
    private func details() throws -> (old: MomentDetail, fresh: MomentDetail) {
        let rows = try JSONDecoder().decode([MomentDetail].self, from: MomentFixtures.Web.momentsWithPeople)
        let old = try #require(rows.first { $0.pebble == nil })
        var fresh = old
        fresh.souls = old.people.filter { $0.name == "Léa" }
        return (old, fresh)
    }

    private func opened(on detail: MomentDetail) async -> HeldCardModel {
        let model = HeldCardModel(momentId: detail.id, origin: .path, onChanged: {})
        await model.load { detail }
        return model
    }

    @Test("sure of its people, the page opens the chooser and the flow on them, without a read")
    func sure() async throws {
        let (old, _) = try details()
        let model = await opened(on: old)
        #expect(await model.peopleToAsk { throw Failure() } == .ask(old))
        #expect(model.completingContent.people == old.people.map(\.id))
    }

    @Test("reload succeeded: both open on what it read")
    func reloaded() async throws {
        let (old, fresh) = try details()
        let model = await opened(on: old)
        model.doubtPeople()
        #expect(model.completingContent.people == nil)
        await model.load { fresh }
        #expect(await model.peopleToAsk { throw Failure() } == .ask(fresh))
        #expect(model.completingContent.people == fresh.people.map(\.id))
    }

    @Test("reload failed: the chooser reads first, stays closed while it cannot, and the flow gets nobody known")
    func reloadFailed() async throws {
        let (old, fresh) = try details()
        let model = await opened(on: old)
        model.doubtPeople()
        await model.load { throw Failure() }
        #expect(model.completingContent.people == nil)
        #expect(await model.peopleToAsk { throw Failure() } == .unreadable)
        #expect(await model.peopleToAsk { fresh } == .ask(fresh))
    }

    @Test("reload running: a tap reads for itself, and the slow reload changes nothing after it")
    func reloadRunning() async throws {
        let (old, fresh) = try details()
        let model = await opened(on: old)
        model.doubtPeople()
        let gate = AsyncStream<Void>.makeStream()
        async let slow: Void = model.load {
            for await _ in gate.stream { break }
            return old
        }
        while !model.isLoading { await Task.yield() }
        #expect(model.completingContent.people == nil)
        #expect(await model.peopleToAsk { fresh } == .ask(fresh))
        gate.continuation.yield()
        await slow
        #expect(model.detail == fresh)
    }

    @Test("a second tap while the first one reads does nothing")
    func secondTap() async throws {
        let (old, fresh) = try details()
        let model = await opened(on: old)
        model.doubtPeople()
        let first = await model.peopleToAsk {
            #expect(await model.peopleToAsk { fresh } == .busy)
            return fresh
        }
        #expect(first == .ask(fresh))
    }

    @Test("a load begun before the doubt does not end it")
    func earlierLoad() async throws {
        let (old, _) = try details()
        let model = await opened(on: old)
        await model.load {
            model.doubtPeople()
            return old
        }
        #expect(model.completingContent.people == nil)
    }

    @Test("the flow closed while its write runs: no read counts before the write ends")
    func writeUnderway() async throws {
        let (old, fresh) = try details()
        let model = await opened(on: old)
        model.peopleWriteStarted()
        #expect(await model.peopleToAsk { old } == .unreadable)
        await model.load { old }
        #expect(model.completingContent.people == nil)
        model.doubtPeople()
        #expect(await model.peopleToAsk { fresh } == .ask(fresh))
    }

    @Test("a write that went through ends the doubt, even if the reload then fails")
    func confirmed() async throws {
        let (old, fresh) = try details()
        let model = await opened(on: old)
        model.peopleWriteStarted()
        model.peopleSaved(fresh.people)
        await model.load { throw Failure() }
        #expect(await model.peopleToAsk { throw Failure() } == .ask(fresh))
    }
}
