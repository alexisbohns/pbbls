import Foundation
import Supabase
import Testing
@testable import Pebbles

/// `apps/web/lib/record/{kept,pending-share}.test.ts`, on the phone.
@Suite("The kept page")
@MainActor
struct KeptModelTests: KeepFixtures {
    private static let lea = UUID(), tom = UUID()

    @MainActor
    private final class Rig {
        let server = FakeMomentServer()
        let pendings = PendingShares()
        let id: UUID
        let model: KeptModel
        var backgrounds: [String] = []
        var changes = 0
        /// What VoiceOver was told.
        var said: [String] = []
        var pebbles = 0
        let voices = FakeVoiceRepository()

        init(_ payload: SaveMomentPayload, isAtOnce: Bool = true) async throws {
            server.seed(payload)
            server.connections = [KeptModelTests.lea, KeptModelTests.tom]
            id = try #require(server.moments.first?.id)
            let server = server, id = id, sharer = server.sharer(), store = server.store
            let choice = AudienceChoice(store: AudienceChoice.Store(
                connections: {
                    zip([KeptModelTests.lea, KeptModelTests.tom], ["Léa", "Tom"]).map {
                        Connection(connectionId: $0, connectedAt: .now,
                                   peer: ConnectionPeer(displayName: $1, glyph: nil))
                    }.filter { server.connections.contains($0.id) }
                },
                suggestions: { [] }, usualPhotoAnswer: { true }, setUsualPhotoAnswer: { _ in }))
            await choice.load()
            var log: (String) -> Void = { _ in }
            var changed: () -> Void = {}
            var say: (String) -> Void = { _ in }
            var made: () -> Void = {}
            model = KeptModel(
                moment: try server.detail(id), isAtOnce: isAtOnce, audience: choice,
                store: .init(read: {
                    let seen = try server.detail(id)
                    let waits = server.beforeAnswer
                    server.beforeAnswer = nil
                    await waits?()
                    return seen
                }, save: { _ = try await store.save($0) },
                             share: { await sharer.share(id, $0) },
                             links: { try server.linkList() }, connections: { try server.connectionList() }),
                pendings: pendings,
                background: BackgroundTime {
                    log("begin")
                    return { log("end") }
                },
                onChanged: { changed() }, onPebbleMade: { made() }, say: { say($0) })
            log = { [unowned self] in backgrounds.append($0) }
            changed = { [unowned self] in changes += 1 }
            say = { [unowned self] in said.append($0) }
            made = { [unowned self] in pebbles += 1 }
        }

        func name() -> String? { server.moments.first?.payload.name }

        func recording() throws -> PendingShot {
            let file = FileManager.default.temporaryDirectory.appendingPathComponent("\(UUID().uuidString).m4a")
            try Data("voice".utf8).write(to: file)
            let owner = UUID()
            return PendingShot(
                .voice(RecordedVoice(fileURL: file, durationMs: 4_000),
                       VoiceUploadCoordinator(repo: voices, retryDelay: .milliseconds(1))),
                takenAt: .now, account: { owner }, onto: id, background: .none, say: { self.said.append($0) },
                save: { payload, _ in try await self.server.store.save(payload) })
        }
    }

    private func photoPage() async throws -> Rig { try await Rig(payload(nil, snap: snap())) }
    private func people(_ ids: UUID...) -> MomentSharing { MomentSharing(level: .people, connectionIds: Set(ids)) }

    // MARK: - Doors

    @Test("all three on a bare moment, in order; an answered one is not offered")
    func doors() throws {
        let row = payload("Swim")
        #expect(KeptDoor.open(for: try KeepRow.make(row)) == [.people, .pebble, .voice])
        let ana: [String: Any] = ["souls": [["id": UUID().uuidString, "name": "Ana"]]]
        #expect(KeptDoor.open(for: try KeepRow.make(row, ana)) == [.pebble, .voice])
        let spoken: [String: Any] = ["voice": ["id": UUID().uuidString, "storage_path": "u/v/voice.m4a",
                                               "duration_ms": 4_000] as [String: Any]]
        #expect(KeptDoor.open(for: try KeepRow.make(row, spoken)) == [.people, .pebble])
    }

    // MARK: - Every way on waits for the text

    @Test("a door waits for the text", arguments: [KeptModel.Way.people, .pebble, .sharing])
    func aDoorWaitsForFlush(way: KeptModel.Way) async throws {
        let rig = try await photoPage()
        rig.model.edit(name: "The lake")
        #expect(await rig.model.go(way) != nil)
        #expect(rig.name() == "The lake")
        rig.server.faults = [.neverArrived]
        rig.model.edit(name: "The lake at noon")
        #expect(await rig.model.go(way) == nil)
        #expect(rig.model.fields.failure != nil && rig.model.fields.draft.name == "The lake at noon")
    }

    @Test("Done waits for the text, typed during the save included")
    func doneWaitsForFlush() async throws {
        let rig = try await photoPage()
        var typed: String? = "The lake"
        rig.server.duringSave = {
            if let text = typed { rig.model.edit(name: text) }
            typed = nil
        }
        rig.model.edit(name: "The")
        #expect(await rig.model.go(.done) == .close)
        #expect(rig.name() == "The lake")
    }

    @Test("Done after a failed save keeps the page and the text")
    func doneAfterAFailedSave() async throws {
        let rig = try await photoPage()
        rig.server.faults = [.lostAnswer]
        rig.model.edit(words: "Cold.")
        #expect(await rig.model.go(.done) == nil)
        #expect(rig.model.fields.draft.words == "Cold.")
        #expect(await rig.model.go(.done) == .close)
        #expect(rig.server.moments.first?.payload.description == "Cold.")
    }

    /// A page whose text, or date, cannot be saved: nothing gets through.
    private func offline(date: Bool = false) async throws -> Rig {
        let rig = try await photoPage()
        rig.server.faults = Array(repeating: .neverArrived, count: 9)
        if date { rig.model.edit(happenedAt: when.addingTimeInterval(-3_600)) } else { rig.model.edit(words: "Cold.") }
        return rig
    }

    @Test("offline: the first Done stays and says why, the next one asks, and Leave gives up that text only",
          arguments: [false, true])
    func leavesOffline(date: Bool) async throws {
        let rig = try await offline(date: date)
        #expect(await rig.model.go(.done) == nil)
        #expect(rig.model.fields.failure != nil && !rig.model.asksToLeave)
        #expect(await rig.model.go(.done) == nil)
        #expect(rig.server.saves.count == 2, "the second one tries again before it asks")
        #expect(rig.model.asksToLeave)
        rig.model.leave()
        #expect(!rig.model.asksToLeave)
        // The page closing, or the app leaving the screen, sends nothing more.
        await rig.model.leftScreen()
        #expect(rig.server.saves.count == 2 && rig.server.moments.count == 1)
    }

    @Test("the question reads as on the web, at one", arguments: [
        ("en", "What you wrote on one moment isn’t saved.", "Leave", "Keep editing"),
        ("fr", "Ce que tu as écrit sur un moment n’est pas enregistré.", "Quitter", "Continuer à modifier")
    ])
    func leaveWords(locale: String, question: String, leave: String, keep: String) {
        let words: [LocalizedStringResource] = ["What you wrote on \(1) moments isn’t saved.", "Leave", "Keep editing"]
        let read = words.map { word in
            var word = word
            word.locale = Locale(identifier: locale)
            return String(localized: word)
        }
        #expect(read == [question, leave, keep])
    }

    @Test("Keep editing keeps the text; typing again starts over")
    func keepsEditing() async throws {
        let rig = try await offline()
        _ = await rig.model.go(.done)
        _ = await rig.model.go(.done)
        rig.model.keepEditing()
        #expect(!rig.model.asksToLeave && rig.model.fields.draft.words == "Cold.")
        _ = await rig.model.go(.done)
        #expect(rig.model.asksToLeave, "nothing typed since: it asks again")
        rig.model.keepEditing()
        rig.model.edit(words: "Cold. Clear.")
        #expect(await rig.model.go(.done) == nil)
        #expect(!rig.model.asksToLeave)
        rig.server.faults = []
        #expect(await rig.model.go(.done) == .close)
        #expect(rig.server.moments.first?.payload.description == "Cold. Clear.")
    }

    @Test("a door that stayed is not a Done, and a save that gets through takes the question away")
    func onlyDoneAsks() async throws {
        let rig = try await offline()
        for way in [KeptModel.Way.people, .pebble, .sharing] { #expect(await rig.model.go(way) == nil) }
        #expect(await rig.model.go(.done) == nil)
        #expect(!rig.model.asksToLeave)
        _ = await rig.model.go(.done)
        #expect(rig.model.asksToLeave)
        rig.server.faults = []
        await rig.model.leftScreen()
        #expect(!rig.model.asksToLeave)
        // Typed again, and leaving the field fails: only a Done may ask.
        rig.server.faults = [.neverArrived]
        rig.model.edit(words: "Cold. Clear.")
        #expect(await !rig.model.fields.flush())
        #expect(!rig.model.asksToLeave)
        #expect(await rig.model.go(.done) == .close)
        #expect(rig.server.moments.first?.payload.description == "Cold. Clear.")
    }

    @Test("a voice that failed holds the page by itself; removed, offline, the text's rule applies")
    func voiceThenText() async throws {
        let rig = try await offline()
        rig.server.readsFail = true
        await rig.model.add(try rig.recording())
        for _ in 1...3 { #expect(await rig.model.go(.done) == nil) }
        #expect(!rig.model.asksToLeave)
        await rig.model.discardVoice()
        #expect(await rig.model.go(.done) == nil)
        #expect(!rig.model.asksToLeave)
        #expect(await rig.model.go(.done) == nil)
        #expect(rig.model.asksToLeave)
    }

    @Test("back from the pebble or a sheet, while the moment is read again, the same rule holds")
    func leavesWhileReading() async throws {
        let rig = try await offline()
        var asked = false
        rig.server.beforeAnswer = {
            _ = await rig.model.go(.done)
            _ = await rig.model.go(.done)
            asked = rig.model.asksToLeave
        }
        await rig.model.read()
        #expect(asked && rig.model.asksToLeave)
    }

    @Test("deleted elsewhere: the page says so, and asks nothing")
    func goneAsksNothing() async throws {
        let rig = try await photoPage()
        rig.model.edit(words: "Cold.")
        rig.server.delete(rig.id)
        for _ in 1...2 { _ = await rig.model.go(.done) }
        #expect(rig.model.isGone && !rig.model.asksToLeave)
    }

    @Test("two quick taps do one thing")
    func twoTaps() async throws {
        let rig = try await photoPage()
        rig.model.edit(name: "The lake")
        async let first = rig.model.go(.done)
        async let second = rig.model.go(.pebble)
        let ways = await [first, second]
        #expect(ways.compactMap { $0 }.count == 1)
        #expect(rig.server.saves.count == 1)
    }

    @Test("leaving the app saves what was typed, with time to finish")
    func backgroundFlushes() async throws {
        let rig = try await photoPage()
        rig.model.edit(name: "The lake")
        await rig.model.leftScreen()
        #expect(rig.name() == "The lake")
        #expect(rig.backgrounds == ["begin", "end"])
    }

    // MARK: - Show

    @Test("Show saves the text first, then shares with who is named, photo as answered")
    func showWaitsForFlush() async throws {
        let rig = try await photoPage()
        rig.model.edit(name: "The lake")
        rig.model.audience.tap(Self.lea)
        var nameWhenShown: String?
        rig.server.onShare = { nameWhenShown = rig.name() }
        async let first: Void = rig.model.show()
        async let second: Void = rig.model.show()
        _ = await (first, second)
        #expect(nameWhenShown == "The lake")
        let asked = MomentSharing(level: .people, connectionIds: [Self.lea], photosShared: true)
        #expect(rig.server.shares.map(\.sharing) == [asked])
        #expect(rig.model.sharing == asked && !rig.model.isAtMe)
    }

    @Test("a text that was not saved is shown to nobody")
    func showAfterAFailedSave() async throws {
        let rig = try await photoPage()
        rig.server.faults = [.neverArrived]
        rig.model.edit(name: "The lake")
        rig.model.audience.tap(Self.lea)
        await rig.model.show()
        #expect(rig.server.shares.isEmpty && rig.model.isAtMe)
        #expect(rig.model.fields.failure != nil)
    }

    @Test("at Me there is nobody to show it to")
    func nobodyPicked() async throws {
        let rig = try await photoPage()
        await rig.model.show()
        #expect(rig.server.shares.isEmpty && !rig.model.canShow)
    }

    // MARK: - A sharing that did not go through

    /// A page whose Show to Léa ended this way.
    private func shown(_ fault: FakeMomentServer.Fault) async throws -> Rig {
        let rig = try await photoPage()
        rig.model.edit(name: "The lake")
        rig.model.audience.tap(Self.lea)
        rig.server.shareFaults = [fault]
        await rig.model.show()
        return rig
    }

    @Test("a refused one offers Retry, which sends only the sharing, once")
    func refusedOffersRetry() async throws {
        let rig = try await shown(.refused("not_authorized"))
        #expect(rig.model.pending?.failure == .refused && rig.model.pending?.names == ["Léa"])
        await rig.model.checkSharing()
        #expect(rig.model.pending?.failure == .refused)
        let saves = rig.server.saves.count
        async let first: Void = rig.model.retryShare()
        async let second: Void = rig.model.retryShare()
        _ = await (first, second)
        #expect(rig.server.shares.count == 2 && rig.server.saves.count == saves)
        #expect(rig.model.pending == nil && rig.model.sharing?.isShared == true)
    }

    @Test("an unchecked one is never asked again, nor said to be at Me")
    func uncheckedOffersNoRetry() async throws {
        let rig = try await shown(.lostAnswer)
        #expect(rig.model.pending?.failure == .unchecked && !rig.model.isAtMe)
        await rig.model.retryShare()
        await rig.model.show()
        #expect(rig.server.shares.count == 1)
    }

    @Test("Check again finds it shared: the line goes")
    func checkFindsItShared() async throws {
        let rig = try await shown(.lostAnswer)
        await rig.model.checkSharing()
        #expect(rig.model.pending == nil && rig.model.sharing?.connectionIds == [Self.lea])
        #expect(rig.server.shares.count == 1)
    }

    @Test("Check again finds it at Me: it may be asked again")
    func checkFindsItAtMe() async throws {
        let rig = try await shown(.neverArrived)
        await rig.model.checkSharing()
        #expect(rig.model.pending?.failure == .refused)
        await rig.model.retryShare()
        #expect(rig.model.pending == nil && rig.model.sharing?.connectionIds == [Self.lea])
    }

    @Test("Check again finds it deleted: the page closes")
    func checkFindsItDeleted() async throws {
        let rig = try await shown(.lostAnswer)
        rig.server.delete(rig.id)
        await rig.model.checkSharing()
        #expect(rig.model.isGone)
    }

    @Test("the page's own read may come before the sharing: at Me, it settles nothing; as asked, it does")
    func ownReadSettlesOnlyWhatWasAsked() async throws {
        let rig = try await shown(.neverArrived)
        #expect(await rig.model.read())
        #expect(rig.model.pending?.failure == .unchecked && !rig.model.isAtMe)
        let landed = try await shown(.lostAnswer)
        #expect(await landed.model.read())
        #expect(landed.model.pending == nil && landed.model.sharing?.isShared == true)
    }

    @Test("of a read and a check side by side, the one begun later says who sees it")
    func laterReadWins() async throws {
        // The older read lands last.
        let read = try await shown(.neverArrived)
        read.server.beforeAnswer = {
            _ = await read.server.sharer().share(read.id, people(Self.lea))
            await read.model.checkSharing()
        }
        await read.model.read()
        #expect(read.model.sharing?.connectionIds == [Self.lea] && read.model.pending == nil)
        // The older check does.
        let check = try await shown(.neverArrived)
        check.server.beforeAnswer = {
            _ = await check.server.sharer().share(check.id, people(Self.lea))
            await check.model.read()
        }
        await check.model.checkSharing()
        // Not as asked, photo included, but begun after the person asked: it counts.
        #expect(check.model.sharing?.connectionIds == [Self.lea] && check.model.pending == nil)
    }

    @Test("an old read of the page does not undo what the pebble's last page saved")
    func readBegunBeforeAnotherPageSaved() async throws {
        let rig = try await photoPage()
        let everyone = MomentSharing(level: .public)
        rig.server.beforeAnswer = { rig.pendings.saved(everyone, for: rig.id) }
        await rig.model.read()
        #expect(rig.pendings.sharing(for: rig.id, otherwise: nil) == everyone)
        #expect(rig.model.sharing == everyone && !rig.model.isAtMe)
    }

    @Test("what the page learns of who sees it is known to the next one")
    func toldToTheNextPage() async throws {
        let rig = try await photoPage()
        rig.model.audience.tap(Self.lea)
        await rig.model.show()
        rig.server.readsFail = true
        rig.model.sharingSaved(MomentSharing(level: .public))
        #expect(rig.pendings.sharing(for: rig.id, otherwise: nil)?.level == .public)
    }

    @Test("Check again cannot read: the line stays")
    func checkFails() async throws {
        let rig = try await shown(.lostAnswer)
        rig.server.readsFail = true
        await rig.model.checkSharing()
        #expect(rig.model.pending?.failure == .unchecked && !rig.model.isGone && !rig.model.isAtMe)
    }

    @Test("someone gone is left out of the Retry, which is never widened")
    func someoneGone() async throws {
        let rig = try await photoPage()
        rig.model.edit(name: "The lake")
        rig.server.connections = [Self.tom]
        rig.model.audience.tap(Self.lea)
        rig.model.audience.tap(Self.tom)
        await rig.model.show()
        #expect(rig.model.pending?.names == ["Tom"])
        #expect(rig.model.note == String(localized: "Someone you picked is no longer a connection."))
        #expect(rig.model.audience.pick.people == [Self.tom])
        #expect(rig.model.audience.connections?.map(\.id) == [Self.tom])
        // Said once, by the page.
        #expect(!rig.model.audience.lostSomeone)
        await rig.model.retryShare()
        #expect(rig.server.shares.last?.sharing.level == .people)
        #expect(rig.server.shares.last?.sharing.connectionIds == [Self.tom])
        #expect(rig.model.note == nil)
    }

    @Test("Retry with someone unnamed first reads who they are and shares nothing; the next one shares")
    func retryNamesEveryoneFirst() async throws {
        let rig = try await photoPage()
        let asked = MomentSharing(level: .people, connectionIds: [Self.lea, Self.tom], photosShared: true)
        // As another page leaves it: refused, with no name.
        rig.pendings.set(.init(sharing: asked, failure: .refused, names: []), for: rig.id)
        rig.server.readsFail = true
        await rig.model.retryShare()
        #expect(rig.server.shares.isEmpty && rig.model.pending?.names == [] && rig.model.problem != nil)
        rig.server.readsFail = false
        await rig.model.retryShare()
        #expect(rig.server.shares.isEmpty && rig.model.pending?.names == ["Léa", "Tom"] && rig.model.problem == nil)
        await rig.model.retryShare()
        #expect(rig.server.shares.map(\.sharing) == [asked] && rig.model.pending == nil)
    }

    @Test("that read finds someone no longer connected off the Retry, or the moment shared already")
    func retryReadsFirst() async throws {
        let rig = try await photoPage()
        rig.model.audience.tap(Self.lea)
        rig.model.audience.tap(Self.tom)
        rig.server.connections = [Self.tom]
        rig.pendings.set(.init(sharing: people(Self.lea, Self.tom), failure: .refused, names: ["Tom"]), for: rig.id)
        await rig.model.retryShare()
        // Said once, by the page.
        #expect(!rig.model.audience.lostSomeone && rig.model.audience.pick.people == [Self.tom])
        #expect(rig.server.shares.isEmpty && rig.model.pending?.sharing == people(Self.tom))
        #expect(rig.model.pending?.names == ["Tom"] && rig.model.note != nil)
        rig.server.connections = []
        rig.pendings.set(.init(sharing: people(Self.lea), failure: .refused, names: []), for: rig.id)
        await rig.model.retryShare()
        #expect(rig.server.shares.isEmpty && rig.model.pending == nil && rig.model.isAtMe && rig.model.note != nil)

        let shared = try await photoPage()
        _ = await shared.server.sharer().share(shared.id, people(Self.lea))
        shared.pendings.set(.init(sharing: people(Self.lea), failure: .refused, names: []), for: shared.id)
        await shared.model.retryShare()
        #expect(shared.server.shares.count == 1 && shared.model.pending == nil)
        #expect(shared.model.sharing?.isShared == true)
    }

    @Test("three people all named are counted by design: the Retry shares at once")
    func retryCountedByDesign() async throws {
        let rig = try await photoPage()
        let ana = UUID()
        rig.server.connections.append(ana)
        rig.pendings.set(.init(sharing: people(Self.lea, Self.tom, ana), failure: .refused,
                               names: ["Léa", "Tom", "Ana"]), for: rig.id)
        await rig.model.retryShare()
        #expect(rig.server.shares.count == 1)
    }

    @Test("Retry sends exactly what was refused, the photo's answer included")
    func retrySendsWhatWasRefused() async throws {
        let rig = try await photoPage()
        rig.model.edit(name: "The lake")
        rig.model.audience.tap(Self.lea)
        // Not the usual answer.
        rig.model.audience.photo.pick(false)
        rig.server.shareFaults = [.refused("not_authorized")]
        await rig.model.show()
        rig.model.audience.photo.pick(true)
        await rig.model.retryShare()
        #expect(rig.server.shares.map(\.sharing) == [people(Self.lea), people(Self.lea)])
    }

    @Test("Show sends the photo's answer that was on screen at the tap")
    func showSendsTheAnswerAtTheTap() async throws {
        let rig = try await photoPage()
        rig.model.edit(name: "The lake")
        rig.model.audience.tap(Self.lea)
        rig.server.onSave = { rig.model.audience.photo.pick(false) }
        await rig.model.show()
        #expect(rig.server.shares.map(\.sharing.photosShared) == [true])
    }

    @Test("after a lost answer nobody is named, while the moment is read again included")
    func namesNobodyWhileReading() async throws {
        let rig = try await shown(.lostAnswer)
        #expect(rig.model.sharing == nil)
        var during: MomentSharing? = .onlyMe
        rig.server.beforeAnswer = { during = rig.model.sharing }
        await rig.model.checkSharing()
        #expect(during == nil && rig.model.sharing?.connectionIds == [Self.lea])
    }

    @Test("while a sharing is being sent, Done does nothing, and its refusal is seen")
    func doneWaitsForTheSharing() async throws {
        let rig = try await photoPage()
        rig.model.edit(name: "The lake")
        rig.model.audience.tap(Self.lea)
        rig.server.shareFaults = [.refused("not_authorized")]
        var left: [KeptModel.Opening?] = []
        rig.server.duringSave = { left.append(await rig.model.go(.done)) }
        var wasBusy = false
        rig.server.onShare = { wasBusy = rig.model.isBusy }
        await rig.model.show()
        #expect(left == [nil] && wasBusy && rig.model.pending?.failure == .refused)
    }

    @Test("while a sharing is being sent, every way out waits, and nothing opens over its refusal",
          arguments: [KeptModel.Way.done, .people, .pebble, .sharing])
    func everyWayWaitsForTheSharing(way: KeptModel.Way) async throws {
        let rig = try await photoPage()
        rig.model.edit(name: "The lake")
        rig.model.audience.tap(Self.lea)
        rig.server.shareFaults = [.refused("not_authorized")]
        var opened: KeptModel.Opening?
        var recorded = true
        rig.server.duringSave = {
            opened = await rig.model.go(way)
            recorded = rig.model.openRecorder()
        }
        await rig.model.show()
        #expect(opened == nil && !recorded && rig.model.pending?.failure == .refused)
    }

    @Test("Show is taken at the tap: no way opens while the keyboard closes",
          arguments: [KeptModel.Way.done, .people, .pebble, .sharing])
    func showIsTakenAtTheTap(way: KeptModel.Way) async throws {
        let rig = try await photoPage()
        rig.model.edit(name: "The lak")
        rig.model.audience.tap(Self.lea)
        var opened: KeptModel.Opening?
        var recorded = true
        await rig.model.show {
            opened = await rig.model.go(way)
            recorded = rig.model.openRecorder()
            // The keyboard's last correction still gets in.
            rig.model.edit(name: "The lake")
        }
        #expect(opened == nil && !recorded)
        #expect(rig.server.shares.count == 1 && rig.name() == "The lake")
    }

    @Test("a way is taken at the tap too: nothing is shared from behind the page it opens")
    func aWayIsTakenAtTheTap() async throws {
        let rig = try await photoPage()
        rig.model.edit(name: "The lake")
        rig.model.audience.tap(Self.lea)
        #expect(await rig.model.go(.people) { await rig.model.show() } != nil)
        #expect(rig.server.shares.isEmpty)
        #expect(!rig.model.isBusy)
    }

    @Test("a failed save keeps the page, while the first read is still running included",
          arguments: [KeptModel.Way.done, .people, .pebble, .sharing])
    func failedSaveDuringTheFirstRead(way: KeptModel.Way) async throws {
        let rig = try await photoPage()
        rig.model.edit(words: "Cold.")
        rig.server.faults = [.neverArrived]
        var stayed = false
        rig.server.beforeAnswer = { stayed = await rig.model.go(way) == nil }
        await rig.model.read()
        #expect(stayed && rig.model.fields.failure != nil && rig.model.fields.draft.words == "Cold.")
    }

    @Test("nobody left: it stays with the person, and nothing is left to retry")
    func nobodyLeft() async throws {
        let rig = try await photoPage()
        rig.model.edit(name: "The lake")
        rig.server.connections = []
        rig.model.audience.tap(Self.lea)
        await rig.model.show()
        #expect(rig.model.pending == nil && rig.model.isAtMe && rig.model.note != nil)
        #expect(rig.model.audience.pick == .me && !rig.model.canShow && !rig.model.audience.lostSomeone)
    }

    @Test("someone gone leaves the pick, though the people read again are not up to date")
    func someoneGoneUnread() async throws {
        let rig = try await photoPage()
        rig.model.audience.tap(Self.lea)
        rig.model.audience.tap(Self.tom)
        await rig.model.settle(.keptShareRefused(rig.id, people(Self.tom)), asked: people(Self.lea, Self.tom),
                               names: ["Léa", "Tom"])
        #expect(rig.model.audience.pick.people == [Self.tom] && rig.model.pending?.names == ["Tom"])
    }

    @Test("a page that opens on a sharing refused or unanswered says so",
          arguments: [KeepOutcome.keptShareRefused(UUID(), .onlyMe), .keptShareUnchecked(UUID(), .onlyMe)])
    func opensOnTheOutcome(kind: KeepOutcome) async throws {
        let rig = try await Rig(payload("Swim"), isAtOnce: false)
        let asked = people(Self.lea)
        if case .keptShareRefused = kind {
            await rig.model.settle(.keptShareRefused(rig.id, asked), asked: asked, names: ["Léa"])
            #expect(rig.model.pending?.message == ShareWords.one("Léa").notYet)
        } else {
            await rig.model.settle(.keptShareUnchecked(rig.id, asked), asked: asked, names: ["Léa"])
            #expect(rig.model.pending?.failure == .unchecked && !rig.model.isAtMe)
        }
    }

    @Test("a sharing sheet closed on a lost answer leaves the page not knowing")
    func sheetUnsure() async throws {
        let rig = try await Rig(payload("Swim"), isAtOnce: false)
        rig.model.sharingUnsure(people(Self.lea))
        #expect(rig.model.pending?.failure == .unchecked && rig.model.pending?.names == ["Léa"])
        #expect(!rig.model.isAtMe)
    }

    // MARK: - VoiceOver

    @Test("a text that could not be saved is said once a try, but not under the alert that asks to leave")
    func saysAFailedSave() async throws {
        let rig = try await offline()
        #expect(await rig.model.go(.done) == nil)
        #expect(rig.said == [try #require(rig.model.fields.failure)])
        #expect(await rig.model.go(.done) == nil)
        #expect(rig.model.asksToLeave && rig.said.count == 1)
        rig.model.keepEditing()
        #expect(await !rig.model.fields.flush())
        #expect(rig.said.count == 2)
    }

    @Test("a moment that is gone is said by its alert alone", arguments: [false, true])
    func saysNothingOfAGoneMoment(byAVoice: Bool) async throws {
        let rig = try await Rig(payload("Swim"), isAtOnce: false)
        rig.server.delete(rig.id)
        if byAVoice { await rig.model.add(try rig.recording()) } else {
            rig.model.edit(words: "Cold.")
            _ = await rig.model.go(.done)
        }
        #expect(rig.model.isGone && rig.said.isEmpty)
    }

    @Test("a sharing refused or not answered is said once, and again when a check cannot tell")
    func saysASharing() async throws {
        let refused = try await shown(.refused("not_authorized"))
        #expect(refused.said == [ShareWords.one("Léa").notYet])
        let unchecked = try await shown(.lostAnswer)
        #expect(unchecked.said == [unansweredShareMessage])
        unchecked.server.readsFail = true
        await unchecked.model.checkSharing()
        #expect(unchecked.said == [unansweredShareMessage, unansweredShareMessage])
        let sheet = try await photoPage()
        sheet.model.sharingUnsure(people(Self.lea))
        #expect(sheet.said == [unansweredShareMessage])
    }

    @Test("who is left out is said with the refusal, or alone when nobody is left")
    func saysTheNote() async throws {
        let rig = try await photoPage()
        await rig.model.settle(.keptShareRefused(rig.id, people(Self.tom)), asked: people(Self.lea, Self.tom),
                               names: ["Léa", "Tom"])
        let note = try #require(rig.model.note)
        #expect(rig.said == ["\(ShareWords.one("Tom").notYet)\n\(note)"])
        await rig.model.settle(.keptShareRefused(rig.id, .onlyMe), asked: people(Self.tom), names: ["Tom"])
        #expect(rig.said.last == rig.model.note && rig.said.count == 2)
    }

    @Test("a door that cannot open is said, and a voice that failed")
    func saysADoorAndAVoice() async throws {
        let rig = try await Rig(payload("Swim"), isAtOnce: false)
        rig.server.readsFail = true
        #expect(await rig.model.go(.people) == nil)
        #expect(rig.said == [try #require(rig.model.problem)])
        rig.server.readsFail = false
        rig.server.faults = [.neverArrived]
        await rig.model.add(try rig.recording())
        #expect(rig.said.last == unansweredKeepMessage && rig.said.count == 2)
    }

    @Test("its pebble made is told apart from a change")
    func pebbleMade() async throws {
        let rig = try await photoPage()
        rig.model.pebbleMade()
        #expect(rig.pebbles == 1 && rig.changes == 1)
        rig.model.peopleSaved([])
        #expect(rig.pebbles == 1 && rig.changes == 2)
    }

    // MARK: - Deleted elsewhere

    @Test("a moment deleted elsewhere is found gone by any way on",
          arguments: [KeptModel.Way.people, .pebble, .sharing, .done])
    func goneByASave(way: KeptModel.Way) async throws {
        let rig = try await photoPage()
        rig.model.edit(name: "The lake")
        rig.server.delete(rig.id)
        #expect(await rig.model.go(way) == nil)
        #expect(rig.model.isGone)
        #expect(await rig.model.go(.done) == nil)
    }

    @Test("Show finds it gone")
    func goneByAShare() async throws {
        let rig = try await photoPage()
        rig.model.edit(name: "The lake")
        #expect(await rig.model.fields.flush())
        rig.model.audience.tap(Self.lea)
        rig.server.delete(rig.id)
        await rig.model.show()
        #expect(rig.model.isGone && rig.model.pending == nil)
    }

    // MARK: - Who was there

    @Test("after a lost answer, neither the chooser nor the pebble opens before the moment is read",
          arguments: [KeptModel.Way.people, .pebble])
    func peopleInDoubt(way: KeptModel.Way) async throws {
        let rig = try await Rig(payload("Swim"), isAtOnce: false)
        #expect(await rig.model.read())
        rig.model.peopleUnsure()
        rig.server.readsFail = true
        #expect(await rig.model.go(way) == nil)
        #expect(rig.model.problem != nil)
        rig.server.readsFail = false
        let ana = MomentDetail.SoulRef(id: UUID(), name: "Ana")
        rig.server.souls[rig.id] = [ana]
        switch await rig.model.go(way) {
        case .people(let detail): #expect(detail.people == [ana])
        case .pebble(let content): #expect(content.people == [ana.id])
        default: Issue.record("the door did not open")
        }
    }

    @Test("the pebble starts from what was just written")
    func pebbleContent() async throws {
        let rig = try await photoPage()
        rig.model.edit(words: "Cold.")
        guard case .pebble(let content) = await rig.model.go(.pebble) else {
            Issue.record("the door did not open")
            return
        }
        #expect(content.description == "Cold." && content.photoPath != nil)
    }

    // MARK: - A voice

    @Test("while the recorder is open nothing leaves the page, and the text is saved behind it")
    func recorderHoldsThePage() async throws {
        let rig = try await photoPage()
        rig.model.edit(name: "The lake")
        #expect(rig.model.openRecorder())
        #expect(!rig.model.openRecorder())
        #expect(await rig.model.go(.done) == nil)
        try await until { rig.name() == "The lake" }
        rig.model.recorderClosed()
        #expect(await rig.model.go(.done) == .close)
    }

    @Test("a voice goes on the moment at once, and its door goes with it")
    func addsAVoice() async throws {
        let rig = try await Rig(payload("Swim"), isAtOnce: false)
        await rig.model.add(try rig.recording())
        #expect(rig.server.moments.count == 1 && rig.server.moments.first?.payload.voice != nil)
        #expect(rig.model.doors == [.people, .pebble] && rig.model.comingVoice == nil)
    }

    @Test("a voice that failed keeps the page until Retry or Discard")
    func failedVoiceKeepsThePage() async throws {
        let rig = try await Rig(payload("Swim"), isAtOnce: false)
        rig.server.faults = [.neverArrived, .neverArrived]
        await rig.model.add(try rig.recording())
        #expect(rig.model.comingVoice?.isFailed == true)
        #expect(await rig.model.go(.done) == nil)
        #expect(await rig.model.go(.pebble) == nil)
        await rig.model.retryVoice()
        #expect(rig.model.comingVoice?.isFailed == true)
        await rig.model.discardVoice()
        #expect(rig.model.doors.contains(.voice))
        #expect(await rig.model.go(.done) == .close)
    }

    @Test("a voice not answered says it could not be checked; let go, the moment is read before another is offered")
    func unansweredVoice() async throws {
        let rig = try await Rig(payload("Swim"), isAtOnce: false)
        rig.server.faults = [.neverArrived]
        await rig.model.add(try rig.recording())
        #expect(rig.model.comingVoice?.message == unansweredKeepMessage)
        rig.server.readsFail = true
        await rig.model.discardVoice()
        #expect(rig.model.comingVoice == nil && !rig.model.doors.contains(.voice))
        #expect(await rig.model.go(.done) == .close)
        rig.server.readsFail = false
        #expect(await rig.model.read())
        #expect(rig.model.doors.contains(.voice))
    }

    /// Whatever Done refuses for a voice is on screen, with its Retry and Discard.
    private func expectBlockedAndShown(_ rig: Rig, _ when: Comment) async {
        #expect(await rig.model.go(.done) == nil, when)
        #expect(rig.model.comingVoice?.isFailed == true, when)
    }

    @Test("a voice that failed is shown for as long as it blocks Done", arguments: [false, true])
    func failedVoiceIsShown(isUnsure: Bool) async throws {
        let rig = try await photoPage()
        rig.server.faults = [isUnsure ? .neverArrived : .refused("not_authorized")]
        await rig.model.add(try rig.recording())
        await expectBlockedAndShown(rig, "as it fails")
        rig.server.readsFail = true
        await rig.model.read()
        await expectBlockedAndShown(rig, "after a read that failed")
        rig.model.edit(words: "Cold.")
        rig.server.faults = [.neverArrived]
        #expect(await !rig.model.fields.flush())
        await expectBlockedAndShown(rig, "beside a text that was not saved")
        rig.server.readsFail = false
        rig.server.elsewhere { $0.voice = voice() }
        await rig.model.read()
        #expect(rig.model.moment.voice != nil)
        await expectBlockedAndShown(rig, "beside another voice, added elsewhere")
        rig.server.readsFail = true
        await rig.model.discardVoice()
        #expect(rig.model.comingVoice == nil)
        #expect(await rig.model.go(.done) == .close)
        #expect(rig.server.moments.first?.payload.description == "Cold.")
    }

    @Test("a voice that landed without an answer is found by any read, and the page can be left")
    func landedVoice() async throws {
        let rig = try await Rig(payload("Swim"), isAtOnce: false)
        rig.server.faults = [.lostAnswer]
        await rig.model.add(try rig.recording())
        #expect(rig.model.comingVoice?.isFailed == true)
        #expect(await rig.model.read())
        #expect(rig.model.comingVoice == nil && rig.model.moment.voice != nil)
        // Home and the Path have not heard of it either.
        #expect(rig.changes == 1)
        #expect(await rig.model.read())
        #expect(rig.changes == 1)
        #expect(await rig.model.go(.done) == .close)
        #expect(rig.voices.deletedPaths.isEmpty)
    }

    @Test("let go though it had landed: the moment shows it, and no other voice is offered")
    func landedVoiceLetGo() async throws {
        let rig = try await Rig(payload("Swim"), isAtOnce: false)
        rig.server.faults = [.lostAnswer]
        await rig.model.add(try rig.recording())
        await rig.model.discardVoice()
        #expect(rig.model.moment.voice != nil && !rig.model.doors.contains(.voice))
        #expect(rig.changes == 1)
        #expect(await rig.model.read())
        #expect(rig.changes == 1)
    }

    @Test("a voice sent to a moment deleted elsewhere finds it gone")
    func goneByAVoice() async throws {
        let rig = try await Rig(payload("Swim"), isAtOnce: false)
        rig.server.delete(rig.id)
        await rig.model.add(try rig.recording())
        #expect(rig.model.isGone)
    }
}
