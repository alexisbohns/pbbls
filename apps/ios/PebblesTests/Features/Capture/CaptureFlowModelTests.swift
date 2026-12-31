import Foundation
import Testing
@testable import Pebbles

@Suite("CaptureFlowModel")
@MainActor
struct CaptureFlowModelTests {

    private final class Recorder { var taps: [TapHaptic] = [] }

    private func model() -> (CaptureFlowModel, Recorder) {
        let recorder = Recorder()
        return (CaptureFlowModel(haptic: { recorder.taps.append($0) }), recorder)
    }

    @Test("a photo or a voice is a moment by itself only when nothing at all is on the page")
    func untouched() {
        func isUntouched(_ change: (CaptureFlowModel) -> Void = { _ in }, photoIsComing: Bool = false,
                         pick: FacePick = .me, hasUnansweredSave: Bool = false) -> Bool {
            let model = CaptureFlowModel(haptic: { _ in }, startingAt: .moment)
            change(model)
            return model.isUntouched(photoIsComing: photoIsComing, pick: pick, hasUnansweredSave: hasUnansweredSave)
        }
        #expect(isUntouched() && isUntouched({ $0.setDescription("  ") }))
        #expect(!isUntouched({ $0.setName("Swim") }) && !isUntouched({ $0.setDescription("Cold") }))
        #expect(!isUntouched({ $0.hasSnap = true }) && !isUntouched({ $0.hasVoice = true }))
        #expect(!isUntouched({ $0.setHappenedAt(.now) }) && !isUntouched(photoIsComing: true))
        #expect(!isUntouched(pick: FacePick(level: .people, people: [UUID()])))
        #expect(!isUntouched(pick: FacePick(level: .connections, people: [])))
        #expect(!isUntouched(hasUnansweredSave: true))
    }

    @Test("each failure is said once, when it happens")
    func says() {
        var said: [String] = []
        let model = CaptureFlowModel(haptic: { _ in }, say: { said.append($0) })
        model.fail(on: .moment, "Not kept")
        #expect(said == ["Not kept"] && model.saveError == "Not kept")
        model.failPick("Unreadable")
        #expect(said == ["Not kept", "Unreadable"] && model.pickError == "Unreadable")
        model.clearPickError()
        #expect(model.pickError == nil && said.count == 2)
        // The same words again are another failure.
        model.beginSaving()
        model.fail("Not kept")
        #expect(said.last == "Not kept" && said.count == 3)
    }

    @Test("photo advances to the moment page, which is the last step")
    func advance() {
        let (model, recorder) = model()
        model.advance()
        #expect(model.step == .moment)
        model.advance()
        #expect(model.step == .moment)
        #expect(recorder.taps == [.advance])
    }

    @Test("the quick moment starts on the page, and a restore still lands there")
    func startsAtMomentPage() {
        let quick = CaptureFlowModel(haptic: { _ in }, startingAt: .moment)
        #expect(quick.step == .moment)
        let (model, _) = model()
        #expect(model.step == .photo)
        model.restore(CaptureDraft(), hasEditedDate: false)
        #expect(model.step == .moment)
    }

    @Test("the words are clamped to the description limit")
    func descriptionClamp() {
        let (model, _) = model()
        model.setDescription(String(repeating: "x", count: 300))
        #expect(model.draft.description.count == CaptureFlowModel.descriptionLimit)
    }

    @Test("the when chip reads from the photo until the user edits it")
    func whenChip() {
        let (model, _) = model()
        #expect(model.whenSource == .now)
        model.applyCaptureDate(Date(timeIntervalSince1970: 1_700_000_000))
        #expect(model.whenSource == .photo)
        model.setHappenedAt(Date())
        #expect(model.whenSource == .edited)
    }

    @Test("restore lands on the moment page with the saved fields")
    func restore() {
        let (model, _) = model()
        var saved = CaptureDraft()
        saved.name = "Lake"
        saved.description = "Cold water"
        saved.happenedAt = Date(timeIntervalSince1970: 1_700_000_000)
        model.restore(saved, hasEditedDate: true)
        #expect(model.step == .moment)
        #expect(model.draft == saved)
        #expect(model.whenSource == .edited)
    }

    @Test("savable with a name or a photo, not with neither (D3)")
    func canSave() {
        let (model, _) = model()
        #expect(!model.canSave)
        model.setName("   ")
        #expect(!model.canSave)
        model.hasSnap = true
        #expect(model.canSave)
        model.hasSnap = false
        model.setName("Coffee")
        #expect(model.canSave)
    }

    @Test("a voice alone is enough to save")
    func voiceAloneCanSave() {
        let (model, _) = model()
        #expect(!model.canSave)
        model.hasVoice = true
        #expect(model.canSave)
        model.hasVoice = false
        #expect(!model.canSave)
    }

    @Test("the name is clamped to 40 characters")
    func clamp() {
        let (model, _) = model()
        model.setName(String(repeating: "a", count: 55))
        #expect(model.draft.name.count == CaptureFlowModel.nameLimit)
    }

    @Test("the photo's capture date seeds when; nil leaves now")
    func captureDate() {
        let (model, _) = model()
        let before = model.draft.happenedAt
        model.applyCaptureDate(nil)
        #expect(model.draft.happenedAt == before)
        let exif = Date(timeIntervalSince1970: 1_700_000_000)
        model.applyCaptureDate(exif)
        #expect(model.draft.happenedAt == exif)
    }

    @Test("another photo without a date, or none, keeps the date and no longer credits the photo")
    func photoGone() {
        let (model, _) = model()
        let exif = Date(timeIntervalSince1970: 1_700_000_000)
        model.applyCaptureDate(exif)
        model.applyCaptureDate(nil)
        #expect(model.draft.happenedAt == exif)
        #expect(model.whenSource == .now)
    }

    @Test("words alone are something to keep, and not enough to save")
    func wordsAlone() {
        let (model, _) = model()
        #expect(!model.hasSomethingEntered)
        model.setDescription("  \n")
        #expect(!model.hasSomethingEntered)
        model.setDescription("By the canal")
        #expect(model.hasSomethingEntered && !model.canSave)
        model.setDescription("")
        model.hasVoice = true
        #expect(model.hasSomethingEntered && model.canSave)
    }

    @Test("a save that did not start leaves the page as it was")
    func notStarted() {
        let (model, recorder) = model()
        model.beginSaving()
        model.stopSaving()
        #expect(!model.isSaving && model.saveError == nil)
        #expect(recorder.taps.isEmpty)
    }

    @Test("a date the user set is never overridden by the photo's")
    func editedDateWins() {
        let (model, _) = model()
        let edited = Date(timeIntervalSince1970: 1_600_000_000)
        model.setHappenedAt(edited)
        #expect(model.hasEditedDate)
        model.applyCaptureDate(Date(timeIntervalSince1970: 1_700_000_000))
        #expect(model.draft.happenedAt == edited)
    }

    @Test("save outcomes: success haptic, failure keeps the error and stays")
    func outcomes() {
        let (model, recorder) = model()
        model.go(to: .moment)
        model.beginSaving()
        #expect(model.isSaving)
        model.fail("nope")
        #expect(!model.isSaving)
        #expect(model.saveError == "nope")
        model.beginSaving()
        #expect(model.saveError == nil)
        model.succeed()
        #expect(recorder.taps == [.warning, .success])
    }
}
