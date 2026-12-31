import Foundation
import Testing
@testable import Pebbles

/// What each end of a press leaves on the moment page (F5, F12).
@Suite("One press of the page's button")
@MainActor
struct CaptureSavingTests: KeepFixtures {

    @MainActor
    private final class Page {
        let server = FakeMomentServer()
        let owner = UUID()
        let photos = SnapUploadCoordinatorTests.FakeRepo()
        let model = CaptureFlowModel(haptic: { _ in }, startingAt: .photo)
        let snaps: SnapUploadCoordinator
        let voices = VoiceUploadCoordinator(repo: FakeVoiceRepository(), retryDelay: .milliseconds(1))
        let drafts = CaptureDraftStore(directory: FileManager.default.temporaryDirectory
            .appendingPathComponent("capture-saving-\(UUID().uuidString)"))
        let autosaver: CaptureDraftAutosaver
        lazy var flow = server.flow { [autosaver] in autosaver.record($0) }

        init() {
            snaps = SnapUploadCoordinator(repo: photos, retryDelay: .milliseconds(1))
            autosaver = CaptureDraftAutosaver(store: drafts, ownerId: { [owner] in owner })
            autosaver.enabled = true
            let snap = AttachedSnap(id: UUID(), localThumb: Data(), state: .uploaded)
            snaps.seedExisting(.pending(snap))
            model.setName("Swim")
            model.hasSnap = true
            autosaver.schedule(.init(draft: model.draft, hasEditedDate: false,
                                     snap: CaptureDraftAutosaver.savedSnap(from: snaps.formSnap, userId: owner)))
        }

        var draft: CaptureDraftSnapshot.Saved? { drafts.load(ownerId: owner) }

        func press(_ sharing: MomentSharing = .onlyMe) async -> CaptureSaving.Kept? {
            await CaptureSaving(model: model, snaps: snaps, voices: voices, autosaver: autosaver, userId: owner)
                .press(flow, sharing: sharing)
        }
    }

    @Test("kept: its page opens on what was sent, and no draft is left")
    func kept() async throws {
        let page = Page()
        var during: CaptureDraftSnapshot.Saved?
        page.server.duringSave = { during = page.draft }
        let result = try #require(await page.press())
        #expect(result.outcome == .kept(result.id) && result.sent.name == "Swim")
        // On disk before the save leaves, not when the autosave would have run.
        #expect(during?.snap != nil && during?.draft.name == "Swim")
        #expect(page.draft == nil)
    }

    @Test("a save refused or not answered keeps the page, its photo and its draft, and says so on the moment page",
          arguments: [.refused("not_authorized"), .lostAnswer, .neverArrived] as [FakeMomentServer.Fault])
    func failed(fault: FakeMomentServer.Fault) async throws {
        let page = Page()
        page.server.faults = [fault]
        #expect(await page.press() == nil)
        #expect(page.model.step == .moment && page.model.saveError != nil && !page.model.isSaving)
        #expect(page.draft?.snap != nil && page.snaps.formSnap != nil && page.photos.calls.isEmpty)
        // Unlocked: the next press sends the same photo, and one moment is there.
        #expect(await page.press() != nil)
        #expect(page.server.moments.count == 1)
    }

    @Test("a press while another runs sends nothing and says nothing")
    func second() async {
        let page = Page()
        page.server.duringSave = { [unowned page] in
            page.server.duringSave = nil
            #expect(await page.press() == nil)
        }
        #expect(await page.press() != nil)
        #expect(page.server.saves.count == 1 && page.model.saveError == nil)
    }

    @Test("a sharing that failed is still a kept moment", arguments: [true, false])
    func shareFailed(isAnswered: Bool) async throws {
        let page = Page(), lea = UUID()
        page.server.connections = [lea]
        page.server.shareFaults = [isAnswered ? .refused("not_authorized") : .lostAnswer]
        let asked = MomentSharing(level: .people, connectionIds: [lea])
        let result = try #require(await page.press(asked))
        #expect(result.outcome == (isAnswered ? .keptShareRefused(result.id, asked)
                                              : .keptShareUnchecked(result.id, asked)))
        #expect(page.draft == nil && page.model.saveError == nil)
    }
}
