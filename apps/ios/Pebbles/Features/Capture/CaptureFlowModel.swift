import Foundation
import Observation

/// The Capture flow's state machine (M58 D4 discipline: every interaction is
/// a method here and fires its haptic).
@Observable
@MainActor
final class CaptureFlowModel {

    /// Front-end only, as in the M58 flow.
    static let nameLimit = 40
    /// Front-end only, as the name. Three visible lines with a counter.
    static let descriptionLimit = 280

    enum WhenSource: Equatable { case now, photo, edited }

    var draft = CaptureDraft()
    private(set) var step: CaptureStep = .photo
    /// Mirrored from the `SnapUploadCoordinator` by the view.
    var hasSnap = false
    /// Mirrored from the `VoiceUploadCoordinator` by the view.
    var hasVoice = false
    private(set) var isSaving = false
    private(set) var saveError: String?
    /// The last pick or shot could not be read, or taken now. Said until the next one, or a save.
    private(set) var pickError: String?
    /// Set once the user changes the date themselves: a photo's capture date
    /// then never overrides their choice.
    private(set) var hasEditedDate = false
    /// Whether the when chip's date came from the photo.
    private(set) var seededFromPhoto = false

    var whenSource: WhenSource {
        if hasEditedDate { return .edited }
        return seededFromPhoto ? .photo : .now
    }

    private let haptic: @MainActor (TapHaptic) -> Void
    private let say: @MainActor (String) -> Void

    /// `startingAt: .moment` is the quick moment: the page without the start
    /// page. A restored draft lands on the page either way.
    init(haptic: @escaping @MainActor (TapHaptic) -> Void = { TapHaptics.play($0) },
         say: @escaping @MainActor (String) -> Void = { SpokenFailure.say($0) },
         startingAt step: CaptureStep = .photo) {
        self.haptic = haptic
        self.say = say
        self.step = step
    }

    /// D3: a moment needs a name, a photo or a voice.
    var canSave: Bool { hasSnap || hasVoice || MomentName.display(draft.name) != nil }

    /// Closing asks first. Words count, though they cannot be kept alone.
    var hasSomethingEntered: Bool { canSave || !draft.description.allSatisfy(\.isWhitespace) }

    /// Nothing on the page: a photo just taken or a voice just recorded is then a
    /// moment by itself, and is attached otherwise. A date someone set counts,
    /// and so does who the moment is for, or a save nobody answered.
    func isUntouched(photoIsComing: Bool, pick: FacePick, hasUnansweredSave: Bool) -> Bool {
        !hasSomethingEntered && !photoIsComing && !hasEditedDate && pick.level == .secret && !hasUnansweredSave
    }

    func advance() {
        guard let next = step.next else { return }
        haptic(.advance)
        step = next
    }

    func back() {
        guard let previous = step.previous else { return }
        haptic(.advance)
        step = previous
    }

    func go(to step: CaptureStep) {
        self.step = step
    }

    func setName(_ raw: String) {
        draft.name = String(raw.prefix(Self.nameLimit))
    }

    func setDescription(_ raw: String) {
        draft.description = String(raw.prefix(Self.descriptionLimit))
    }

    /// A draft from `CaptureDraftStore` after a kill (D2): straight to the page.
    func restore(_ saved: CaptureDraft, hasEditedDate: Bool) {
        draft = saved
        self.hasEditedDate = hasEditedDate
        step = .moment
    }

    /// The user's own edit of the when chip.
    func setHappenedAt(_ date: Date) {
        hasEditedDate = true
        draft.happenedAt = date
    }

    /// Seeds when from the picked photo's EXIF date, unless the user already
    /// set it. Nil is another photo without a date, or none: the date stays,
    /// and is no longer said to come from the photo.
    func applyCaptureDate(_ date: Date?) {
        guard !hasEditedDate else { return }
        guard let date else {
            seededFromPhoto = false
            return
        }
        seededFromPhoto = true
        draft.happenedAt = date
    }

    func beginSaving() {
        isSaving = true
        saveError = nil
    }

    /// Nothing was sent, because another save still runs: not a failure.
    func stopSaving() { isSaving = false }

    func succeed() {
        haptic(.success)
        isSaving = false
    }

    func fail(_ message: String) {
        haptic(.warning)
        isSaving = false
        saveError = message
        say(message)
    }

    func failPick(_ message: String) {
        pickError = message
        say(message)
    }

    func clearPickError() { pickError = nil }

    /// Several photos take the place of the page, which `reason` still holds: what
    /// is on its way or failed would be lost behind them. Refused, it says why.
    func mayTakeSeveral(waitingOn reason: String?) -> Bool {
        guard !isSaving else { return false }
        if let reason {
            failPick(reason)
            return false
        }
        clearPickError()
        return true
    }

    /// The page waits for something else now, or for nothing.
    func waitChanged(from old: String?) {
        if let old, pickError == old { clearPickError() }
    }
}
