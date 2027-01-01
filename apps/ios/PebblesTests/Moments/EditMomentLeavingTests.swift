import Foundation
import Testing
@testable import Pebbles

@Suite("Leaving Edit moment")
struct EditMomentLeavingTests: KeepFixtures {
    private let photo = UUID(), note = UUID()

    /// "Swim", with a photo and a voice.
    private func moment() throws -> MomentDetail {
        var kept = payload("Swim")
        kept.description = "Cold."
        kept.snaps = [.init(id: photo, storagePath: "u/p", sortOrder: 0)]
        kept.voice = .init(id: note, storagePath: "u/v.m4a", durationMs: 4_000)
        return MomentDetail(kept: UUID(), kept, userId: UUID(), sharing: .onlyMe)
    }

    @Test("nothing changed: it leaves, by Cancel or pulled down")
    func unchanged() {
        let leaving = EditMomentLeaving()
        #expect(!leaving.holdsSheet && leaving.way == .leave)
    }

    @Test("a change is asked about first, and said to be lost")
    func changed() {
        let leaving = EditMomentLeaving(hasChanges: true)
        #expect(leaving.holdsSheet && leaving.way == .ask && leaving.savesNothing)
    }

    @Test("after a save nobody answered it asks, and does not say that nothing is saved", arguments: [false, true])
    func unsure(hasChanges: Bool) {
        let leaving = EditMomentLeaving(isUnsure: true, hasChanges: hasChanges)
        #expect(leaving.holdsSheet && leaving.way == .ask && !leaving.savesNothing)
    }

    @Test("a save is waited for, without a question")
    func saving() {
        let leaving = EditMomentLeaving(isSaving: true, isUnsure: true, hasChanges: true)
        #expect(leaving.holdsSheet && leaving.way == .stay)
    }

    @Test("once left, nothing on the sheet can be pressed: Save would send a moment without its photo")
    func leftAlready() {
        let leaving = EditMomentLeaving(hasChanges: true, isLeaving: true)
        #expect(leaving.isLocked && leaving.way == .stay)
        #expect(EditMomentLeaving(isSaving: true).isLocked)
        #expect(!EditMomentLeaving(isUnsure: true, hasChanges: true).isLocked)
    }

    @Test("a text or a date is a change; put back, or with a space after it, it is none")
    func texts() throws {
        let moment = try moment()
        var draft = EditMomentDraft(from: moment)
        #expect(!draft.differs(from: moment))
        draft.description = "Cold. We stayed."
        #expect(draft.differs(from: moment))
        draft.description = "Cold.\n"
        #expect(!draft.differs(from: moment))
        draft.setName("")
        #expect(draft.differs(from: moment))
        draft.setName("Swim")
        draft.happenedAt = moment.happenedAt.addingTimeInterval(60)
        #expect(draft.differs(from: moment))
    }

    @Test("a photo or a voice taken off, or another one, is a change")
    func media() throws {
        let moment = try moment()
        #expect(!moment.hasAnotherPhoto(.existing(id: photo, storagePath: "u/p")))
        #expect(moment.hasAnotherPhoto(nil))
        #expect(moment.hasAnotherPhoto(.pending(AttachedSnap(id: UUID(), localThumb: Data(), state: .uploading))))
        let voice = try #require(moment.voice)
        #expect(!moment.hasAnotherVoice(.existing(voice)))
        #expect(moment.hasAnotherVoice(nil))
        #expect(moment.hasAnotherVoice(.pending(AttachedVoice(id: UUID(), localURL: nil, durationMs: 1,
                                                              state: .uploaded))))
        let bare = MomentDetail(kept: UUID(), payload("Swim"), userId: UUID(), sharing: .onlyMe)
        #expect(!bare.hasAnotherPhoto(nil) && !bare.hasAnotherVoice(nil))
    }
}
