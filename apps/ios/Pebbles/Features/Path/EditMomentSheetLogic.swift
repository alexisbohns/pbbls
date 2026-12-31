import Foundation

/// How the saves of one edit ended, until one succeeds.
struct EditMomentSaves: Equatable {
    /// Why the last one did not go through, ready to show.
    private(set) var error: String?
    /// One was not answered: the moment may hold the edit, whatever the next ones say.
    private(set) var isUnsure = false

    mutating func begin() { error = nil }

    /// Nothing was sent.
    mutating func hold(_ reason: String) { error = reason }

    mutating func fail(_ error: Error) {
        self.error = userMessageForKeepError(error)
        if WriteFailure(error) == .unanswered { isUnsure = true }
    }
}

/// Pure decisions of `EditMomentSheet`, kept out of the view so they can be tested.
enum EditMomentSheetLogic {
    /// Whether the sheet's `onDisappear` may clean up the voice (a pending
    /// recording's files, the detached list). It may only when the edit sheet
    /// itself is going away without a save. Presenting the crop editor's
    /// full-screen cover can fire `onDisappear` while the sheet stays, and the
    /// photo picker, the voice recorder and the listening sheet are presented
    /// over the sheet too: cleaning up then would drop the edit in progress (a
    /// pending take, a removal, a redo).
    static func shouldCleanUpVoiceOnDisappear(
        didSave: Bool,
        isCropping: Bool,
        showsVoiceRecorder: Bool,
        listensToVoice: Bool,
        isPhotoPickerOnScreen: Bool
    ) -> Bool {
        !didSave && !isCropping && !showsVoiceRecorder && !listensToVoice && !isPhotoPickerOnScreen
    }
}
