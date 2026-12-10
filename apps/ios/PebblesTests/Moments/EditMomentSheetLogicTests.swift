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
}
