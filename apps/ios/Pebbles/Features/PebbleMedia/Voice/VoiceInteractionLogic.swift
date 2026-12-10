import CoreGraphics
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

/// The player row's seek line, as pure functions.
enum VoiceSeekLogic {

    /// Where a touch at `x` lands on a line `width` wide, as a fraction clamped
    /// to 0...1. Nil on a line with no width.
    static func fraction(x: CGFloat, width: CGFloat) -> Double? {
        guard width > 0 else { return nil }
        return Double(min(max(x / width, 0), 1))
    }

    /// A drag seeks only when it travels more sideways than up or down, so a
    /// vertical swipe that starts on the line still scrolls the page or
    /// dismisses the sheet.
    static func isHorizontal(translation: CGSize) -> Bool {
        abs(translation.width) > abs(translation.height)
    }
}
