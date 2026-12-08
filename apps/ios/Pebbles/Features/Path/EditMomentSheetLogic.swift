import Foundation

/// Pure decisions of `EditMomentSheet`, kept out of the view so they can be tested.
enum EditMomentSheetLogic {
    /// Whether the sheet's `onDisappear` may clean up the voice (a pending
    /// recording's files, the detached list). It may only when the edit sheet
    /// itself is going away without a save. Presenting the crop editor's
    /// full-screen cover can fire `onDisappear` while the sheet stays, and the
    /// photo picker and the voice recorder are presented over the sheet too:
    /// cleaning up then would drop the edit in progress (a removal, a redo).
    static func shouldCleanUpVoiceOnDisappear(
        didSave: Bool,
        isCropping: Bool,
        showsVoiceRecorder: Bool,
        isPhotoPickerOnScreen: Bool
    ) -> Bool {
        !didSave && !isCropping && !showsVoiceRecorder && !isPhotoPickerOnScreen
    }
}
