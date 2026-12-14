import SwiftUI

/// Every way a screen leaves its voice player behind (#1728), in one place:
/// the page disappears, an edit sheet, the Complete flow or a delete takes
/// over, or an edit replaced the voice (a fresh playback, so the new note starts
/// clean; a removed voice only stops).
struct VoicePlaybackStops: ViewModifier {
    let playback: VoicePlayback
    let voiceId: UUID?
    /// A sheet, a cover or the delete dialog is up.
    let isLeaving: Bool
    /// Swaps in a new playback after the old one has been stopped.
    let replace: () -> Void

    func body(content: Content) -> some View {
        content
            .onChange(of: isLeaving) { _, leaving in
                if leaving { playback.stop() }
            }
            .onChange(of: voiceId) { _, _ in
                playback.stop()
                replace()
            }
            .onDisappear { playback.stop() }
    }
}
