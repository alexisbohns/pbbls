import Foundation
import Testing
@testable import Pebbles

/// The app is killed while a save is on its way. "Killed" is a new model and a
/// new `KeepOnce` over the same draft folder and the same server.
@Suite("A save cut short by a kill")
@MainActor
struct KilledSaveTests {

    /// One run of the app, with its moment page up. As `CaptureFlowView` wires it.
    @MainActor
    private final class Phone {
        let model = CaptureFlowModel(haptic: { _ in }, startingAt: .moment)
        var photo: CaptureDraftSnap? { didSet { schedule() } }
        var voice: CaptureDraftVoice? { didSet { schedule() } }
        let autosaver: CaptureDraftAutosaver
        private let world: World
        private lazy var flow: KeepFlow = {
            let once = KeepOnce(store: world.server.store, trace: autosaver.trace) { [autosaver] in
                autosaver.record($0)
            }
            return KeepFlow(store: KeepFlow.Store(
                save: { try await once.save($0) }, share: { _, _ in }, connections: { [] }))
        }()

        init(_ world: World) {
            self.world = world
            let owner = world.owner
            autosaver = CaptureDraftAutosaver(store: world.drafts, debounce: .seconds(60), ownerId: { owner })
            if let saved = world.drafts.load(ownerId: world.owner) {
                model.restore(saved.draft, hasEditedDate: saved.hasEditedDate)
                photo = saved.snap
                voice = saved.voice
                autosaver.restore(saved)
            } else {
                model.draft.happenedAt = Date(timeIntervalSince1970: 1_798_704_000.4)
            }
            autosaver.enabled = true
        }

        func write(_ name: String? = nil, words: String? = nil) {
            if let name { model.setName(name) }
            if let words { model.setDescription(words) }
            schedule()
        }

        private func schedule() {
            autosaver.schedule(.init(draft: model.draft, hasEditedDate: model.hasEditedDate, snap: photo, voice: voice))
        }

        @discardableResult
        func keep() async -> KeepOutcome? {
            let snap = photo.map {
                FormSnap.pending(AttachedSnap(id: $0.id, localThumb: Data(), state: .uploaded))
            }
            var payload = SaveMomentPayload(capture: model.draft, formSnap: snap, userId: world.owner)
            payload.voice = voice.map { .init(id: $0.id, storagePath: $0.storagePath, durationMs: $0.durationMs) }
            return await flow.keep(payload, sharing: .onlyMe) { [autosaver] in autosaver.clear() }
        }
    }

    @MainActor
    private final class World {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("killed-\(UUID().uuidString)")
        let owner = UUID()
        let server = FakeMomentServer()
        private(set) lazy var drafts = CaptureDraftStore(directory: dir)

        deinit { try? FileManager.default.removeItem(at: dir) }

        func newPhoto() -> CaptureDraftSnap {
            let id = UUID()
            return .init(id: id, storagePath: AttachedSnap(id: id, localThumb: Data(), state: .uploaded)
                .storagePrefix(userId: owner))
        }

        func newVoice() -> CaptureDraftVoice {
            let id = UUID()
            return .init(id: id, storagePath: VoicePath.make(userId: owner, voiceId: id), durationMs: 4_000)
        }

        /// Presses Keep and dies as the save leaves: nothing reaches the disk after.
        func killDuringSave(_ phone: Phone, _ end: FakeMomentServer.Fault) async {
            server.faults = [end]
            server.onSave = { phone.autosaver.enabled = false }
            await phone.keep()
            server.onSave = {}
        }

        var moment: SaveMomentPayload? { server.moments.count == 1 ? server.moments[0].payload : nil }
        var onDisk: CaptureDraftSnapshot.Saved? { drafts.load(ownerId: owner) }
    }

    enum Held: CaseIterable { case photo, voice, name }
    enum Next: CaseIterable { case asItIs, otherWords, otherPhoto, removed }

    private func page(_ held: Held, in world: World) -> Phone {
        let phone = Phone(world)
        phone.write("Swim", words: "By the canal")
        if held == .photo { phone.photo = world.newPhoto() }
        if held == .voice { phone.voice = world.newVoice() }
        return phone
    }

    @Test("one moment, with the last words and the last photo", arguments: Held.allCases, Next.allCases)
    func keptAgain(held: Held, next: Next) async throws {
        for end in [FakeMomentServer.Fault.lostAnswer, .neverArrived] {
            let world = World()
            await world.killDuringSave(page(held, in: world), end)

            let phone = Phone(world)
            switch next {
            case .asItIs: break
            case .otherWords: phone.write("Dawn", words: "Cold")
            case .otherPhoto: phone.photo = world.newPhoto()
            case .removed:
                phone.photo = nil
                phone.voice = nil
            }
            let (photo, voice) = (phone.photo?.id, phone.voice?.id)
            let outcome = await phone.keep()

            #expect(world.server.moments.count == 1, "\(end)")
            let moment = try #require(world.server.moments.last)
            #expect(outcome == .kept(moment.id), "\(end)")
            #expect(moment.payload.name == (next == .otherWords ? "Dawn" : "Swim"))
            #expect(moment.payload.description == (next == .otherWords ? "Cold" : "By the canal"))
            #expect(moment.payload.snaps?.first?.id == photo, "\(end)")
            #expect(moment.payload.voice?.id == voice, "\(end)")
            #expect(world.onDisk == nil, "kept: the whole draft goes")
        }
    }

    @Test("the page is on disk when the save leaves, though its autosave was still waiting")
    func onDiskBeforeTheSave() async throws {
        let world = World()
        let phone = page(.photo, in: world)
        phone.voice = world.newVoice()
        #expect(world.onDisk == nil, "the debounce has not fired")
        var during: CaptureDraftSnapshot.Saved?
        world.server.onSave = { during = world.onDisk }
        await phone.keep()
        let saved = try #require(during)
        #expect(saved.snap == phone.photo && saved.voice == phone.voice)
        #expect(saved.draft.name == "Swim" && saved.trace.attempts.count == 1)
    }

    @Test("on a retry the page is on disk before the look for its moment")
    func onDiskBeforeTheLookup() async throws {
        let world = World()
        let phone = page(.name, in: world)
        world.server.faults = [.lostAnswer]
        await phone.keep()
        phone.write("Dawn")
        phone.photo = world.newPhoto()
        world.server.readsFail = true
        #expect(await phone.keep() == .unanswered)
        #expect(world.server.saves.count == 1)
        #expect(world.onDisk?.snap == phone.photo && world.onDisk?.draft.name == "Dawn")
        #expect(world.onDisk?.trace.attempts.count == 1)
    }

    @Test("editing the restored page, even to nothing, keeps what was sent")
    func editsKeepTheTrace() async throws {
        let world = World()
        await world.killDuringSave(page(.name, in: world), .lostAnswer)

        let second = Phone(world)
        second.write("", words: "")
        second.autosaver.flush()
        let third = Phone(world)
        third.write("Dawn")
        third.autosaver.flush()
        #expect(world.onDisk?.trace.attempts.count == 1)

        await Phone(world).keep()
        #expect(world.moment?.name == "Dawn")
        #expect(world.moment?.description == nil)
    }

    @Test("a refusal leaves the page on disk, and nothing to look for")
    func refused() async throws {
        let world = World()
        world.server.faults = [.refused("media_quota_exceeded")]
        await page(.photo, in: world).keep()
        #expect(world.onDisk?.trace.isEmpty == true)
        #expect(world.onDisk?.draft.name == "Swim")
    }

    @Test("a lost answer without a kill stays on disk too")
    func unanswered() async throws {
        let world = World()
        world.server.faults = [.lostAnswer]
        await page(.name, in: world).keep()
        #expect(world.onDisk?.trace.attempts.count == 1)
    }

    @Test("discarding deletes it")
    func discarded() async throws {
        let world = World()
        await world.killDuringSave(page(.name, in: world), .lostAnswer)
        let phone = Phone(world)
        phone.autosaver.clear()
        #expect(world.onDisk == nil && phone.autosaver.trace.isEmpty)
        #expect(Phone(world).autosaver.trace.isEmpty)
    }

    @Test("killed twice: the first save landed, then a save onto it landed or not",
          arguments: [true, false], [true, false])
    func killedTwice(updateLands: Bool, newPhoto: Bool) async throws {
        let world = World()
        await world.killDuringSave(page(.photo, in: world), .lostAnswer)

        let second = Phone(world)
        second.write("Dawn")
        if newPhoto { second.photo = world.newPhoto() }
        await world.killDuringSave(second, updateLands ? .lostAnswer : .neverArrived)
        #expect(world.onDisk?.trace.attempts.count == 2)

        let third = Phone(world)
        await third.keep()
        #expect(world.moment?.name == "Dawn")
        #expect(world.moment?.snaps?.first?.id == second.photo?.id)
    }

    /// Known limit: the phone knows the moment only by what it sent.
    @Test("a photo replaced from another device leaves nothing to find: a second moment")
    func replacedElsewhere() async throws {
        let world = World()
        await world.killDuringSave(page(.photo, in: world), .lostAnswer)
        world.server.elsewhere { $0.snaps = [.init(id: UUID(), storagePath: "u/other", sortOrder: 0)] }
        await Phone(world).keep()
        #expect(world.server.moments.count == 2)
    }
}
