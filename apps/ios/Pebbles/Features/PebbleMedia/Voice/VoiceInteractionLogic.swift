import CoreGraphics
import SwiftUI

/// The recorder sheet's decisions as pure functions, so a test pins them
/// without a view or a microphone.
enum VoiceRecorderSheetLogic {

    /// May a tap on the record button start a recording? Never once the sheet
    /// has handed its recording over (`isHandled`): `VoiceRecorder.start()`
    /// deletes the previous file first, and by then that file belongs to the
    /// upload coordinator. Only the idle and failed states offer the button;
    /// `.denied` goes through Settings, and a running or finished recording
    /// has nothing to start.
    static func canStart(state: VoiceRecorder.State, isHandled: Bool) -> Bool {
        guard !isHandled else { return false }
        switch state {
        case .idle, .failed: return true
        case .recording, .finished, .denied: return false
        }
    }

    /// Back from Settings with the refusal still on screen: start over from the
    /// record button. Only after the user went to Settings from this sheet, so
    /// the scene's inactive/active hop around the system permission alert never
    /// wipes a fresh refusal.
    static func shouldResetDenied(phase: ScenePhase, didOpenSettings: Bool, state: VoiceRecorder.State) -> Bool {
        phase == .active && didOpenSettings && state == .denied
    }

    /// A swipe down must not close the sheet while it records: that would
    /// throw away up to a minute without a question. Cancel still discards.
    static func blocksSwipeDismiss(state: VoiceRecorder.State) -> Bool {
        state == .recording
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
