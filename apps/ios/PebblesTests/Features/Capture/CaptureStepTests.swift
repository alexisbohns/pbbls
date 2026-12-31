import Testing
@testable import Pebbles

@Suite("CaptureStep")
struct CaptureStepTests {
    @Test("the start page, then the moment page")
    func order() {
        #expect(CaptureStep.allCases == [.photo, .moment])
        #expect(CaptureStep.photo.next == .moment)
        #expect(CaptureStep.moment.next == nil)
        #expect(CaptureStep.moment.previous == .photo)
    }

    @Test("a start opens on the pictures, a moment on its page, with the prompt if there is one")
    func entries() {
        #expect(RecordEntry.start.step == .photo)
        #expect(RecordEntry.start.prompt == nil)
        #expect(RecordEntry.moment(prompt: nil).step == .moment)
        #expect(RecordEntry.moment(prompt: "What was good today?").prompt?.key == "What was good today?")
    }

    @Test("the prompt replaces the moment page's title only")
    func titles() {
        #expect(CaptureStep.photo.title(prompt: "What was good today?").key == "New moment")
        #expect(CaptureStep.moment.title(prompt: "What was good today?").key == "What was good today?")
        #expect(CaptureStep.moment.title(prompt: nil).key == "Your moment")
    }
}
