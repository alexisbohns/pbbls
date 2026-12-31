import Foundation
import Supabase
import Testing
@testable import Pebbles

@Suite("EditMomentSheetLogic")
struct EditMomentSheetLogicTests {

    private func shouldClean(
        didSave: Bool = false,
        isCropping: Bool = false,
        showsVoiceRecorder: Bool = false,
        listensToVoice: Bool = false,
        isPhotoPickerOnScreen: Bool = false
    ) -> Bool {
        EditMomentSheetLogic.shouldCleanUpVoiceOnDisappear(
            didSave: didSave,
            isCropping: isCropping,
            showsVoiceRecorder: showsVoiceRecorder,
            listensToVoice: listensToVoice,
            isPhotoPickerOnScreen: isPhotoPickerOnScreen
        )
    }

    @Test("the sheet really going away without a save cleans up the voice")
    func cleansUpWhenTheSheetGoes() {
        #expect(shouldClean())
    }

    @Test("a saved moment's voice is never cleaned up")
    func skipsAfterASave() {
        #expect(!shouldClean(didSave: true))
    }

    @Test("the crop editor over the sheet does not clean up")
    func skipsWhileCropping() {
        #expect(!shouldClean(isCropping: true))
    }

    @Test("the voice recorder over the sheet does not clean up")
    func skipsWhileRecording() {
        #expect(!shouldClean(showsVoiceRecorder: true))
    }

    @Test("the listening sheet over the sheet does not clean up")
    func skipsWhileListening() {
        #expect(!shouldClean(listensToVoice: true))
    }

    @Test("the photo picker over the sheet does not clean up")
    func skipsWhilePickingAPhoto() {
        #expect(!shouldClean(isPhotoPickerOnScreen: true))
    }

    // MARK: - A save that did not go through

    @Test("a refused save says that it failed, and the moment is as it was")
    func refusedSave() {
        var saves = EditMomentSaves()
        saves.fail(PostgrestError(code: "P0001", message: "media_quota_exceeded"))
        #expect(saves.error == MomentWriteError.mediaQuotaExceeded.userMessage && !saves.isUnsure)
        saves.begin()
        #expect(saves.error == nil)
    }

    @Test("a save nobody answered says that it could not be checked, and a refusal after it settles nothing")
    func unansweredSave() {
        var saves = EditMomentSaves()
        saves.fail(URLError(.networkConnectionLost))
        #expect(saves.error == unansweredKeepMessageInTests && saves.isUnsure)
        saves.begin()
        saves.fail(PostgrestError(code: "P0001", message: "invalid_snap"))
        #expect(saves.error == MomentWriteError.invalidSnap.userMessage && saves.isUnsure)
        saves.begin()
        saves.hold(String(localized: "Photo is still uploading."))
        #expect(saves.isUnsure)
    }

    private var unansweredKeepMessageInTests: String {
        String(localized: "We couldn't check that your moment was kept. Try again: it won't be kept twice.")
    }
}
