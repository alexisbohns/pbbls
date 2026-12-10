import SwiftUI

/// The recorder sheet's decisions as pure functions, so a test pins them
/// without a view or a microphone.
enum VoiceRecorderSheetLogic {

    /// Back from Settings with the refusal still on screen: start over from the
    /// record button. Only after the user went to Settings from this sheet, so
    /// the scene's inactive/active hop around the system permission alert never
    /// wipes a fresh refusal.
    static func shouldResetDenied(phase: ScenePhase, didOpenSettings: Bool, state: VoiceRecorder.State) -> Bool {
        phase == .active && didOpenSettings && state == .denied
    }

    /// A swipe down must not close the sheet while it records, nor while a
    /// take waits to be kept: that would throw it away without a question.
    /// Cancel still discards, after asking where there is a take.
    static func blocksSwipeDismiss(state: VoiceRecorder.State) -> Bool {
        switch state {
        case .recording, .finished: return true
        case .idle, .denied, .failed: return false
        }
    }

    /// Only a finished take can be handed to the form.
    static func canKeep(state: VoiceRecorder.State) -> Bool {
        if case .finished = state { return true }
        return false
    }

    /// Cancel asks first only when there is a take to lose.
    static func needsDiscardConfirmation(state: VoiceRecorder.State) -> Bool {
        if case .finished = state { return true }
        return false
    }
}
