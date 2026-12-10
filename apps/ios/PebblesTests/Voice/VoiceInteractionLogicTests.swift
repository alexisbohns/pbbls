import CoreGraphics
import SwiftUI
import Testing
@testable import Pebbles

@Suite("Voice recorder sheet logic")
struct VoiceRecorderSheetLogicTests {

    private let recorded = RecordedVoice(fileURL: URL(fileURLWithPath: "/tmp/v.m4a"), durationMs: 5_000)

    @Test("back from Settings while still denied resets to the record button")
    func resetsAfterSettings() {
        #expect(VoiceRecorderSheetLogic.shouldResetDenied(phase: .active, didOpenSettings: true, state: .denied))
    }

    @Test("a fresh refusal is not wiped by the permission alert's inactive/active hop")
    func keepsFreshRefusal() {
        #expect(!VoiceRecorderSheetLogic.shouldResetDenied(phase: .active, didOpenSettings: false, state: .denied))
    }

    @Test("no reset when not denied or not active")
    func noOtherReset() {
        #expect(!VoiceRecorderSheetLogic.shouldResetDenied(phase: .active, didOpenSettings: true, state: .idle))
        #expect(!VoiceRecorderSheetLogic.shouldResetDenied(phase: .active, didOpenSettings: true, state: .recording))
        #expect(!VoiceRecorderSheetLogic.shouldResetDenied(phase: .inactive, didOpenSettings: true, state: .denied))
        #expect(!VoiceRecorderSheetLogic.shouldResetDenied(phase: .background, didOpenSettings: true, state: .denied))
    }

    private var everyState: [VoiceRecorder.State] { [.idle, .recording, .finished(recorded), .denied, .failed] }

    @Test("a swipe cannot close the sheet while it records or while a take is unkept, and can otherwise")
    func swipeDismissBlockedWhileRecordingAndInReview() {
        #expect(VoiceRecorderSheetLogic.blocksSwipeDismiss(state: .recording))
        #expect(VoiceRecorderSheetLogic.blocksSwipeDismiss(state: .finished(recorded)))
        for state in [VoiceRecorder.State.idle, .denied, .failed] {
            #expect(!VoiceRecorderSheetLogic.blocksSwipeDismiss(state: state))
        }
    }

    @Test("only a take can be kept")
    func keepsOnlyATake() {
        for state in everyState {
            let isTake = state == .finished(recorded)
            #expect(VoiceRecorderSheetLogic.canKeep(state: state) == isTake)
        }
    }

    @Test("only a take is worth a discard question")
    func confirmsOnlyATake() {
        for state in everyState {
            let isTake = state == .finished(recorded)
            #expect(VoiceRecorderSheetLogic.needsDiscardConfirmation(state: state) == isTake)
        }
    }
}

@Suite("Voice seek logic")
struct VoiceSeekLogicTests {

    @Test("a touch maps to a fraction of the line, clamped")
    func fraction() {
        #expect(VoiceSeekLogic.fraction(x: 100, width: 200) == 0.5)
        #expect(VoiceSeekLogic.fraction(x: 0, width: 200) == 0)
        #expect(VoiceSeekLogic.fraction(x: -30, width: 200) == 0)
        #expect(VoiceSeekLogic.fraction(x: 260, width: 200) == 1)
    }

    @Test("a line with no width has no fraction")
    func zeroWidth() {
        #expect(VoiceSeekLogic.fraction(x: 10, width: 0) == nil)
        #expect(VoiceSeekLogic.fraction(x: 10, width: -4) == nil)
    }

    @Test("only sideways drags seek")
    func horizontal() {
        #expect(VoiceSeekLogic.isHorizontal(translation: CGSize(width: 20, height: 3)))
        #expect(VoiceSeekLogic.isHorizontal(translation: CGSize(width: -20, height: 3)))
        #expect(!VoiceSeekLogic.isHorizontal(translation: CGSize(width: 3, height: 20)))
        #expect(!VoiceSeekLogic.isHorizontal(translation: CGSize(width: 10, height: -10)))
    }
}
