import AVFoundation
import os

/// The shared `AVAudioSession` as the voice feature needs it. The app rests on
/// `.ambient` + `.mixWithOthers` (see `AudioService`); recording and playing a
/// voice note borrow the session and `restoreAmbient()` gives it back.
enum VoiceAudioSession {

    private static let logger = Logger(subsystem: "app.pbbls.ios", category: "voice-session")

    /// Records through the built-in mic and, if anything plays meanwhile, out
    /// of the speaker rather than the earpiece.
    static func beginRecording() throws {
        let session = AVAudioSession.sharedInstance()
        try session.setCategory(.playAndRecord, mode: .default, options: [.defaultToSpeaker])
        try session.setActive(true)
    }

    /// Plays a voice note aloud, ignoring the Ring/Silent switch: the user
    /// pressed play on it.
    static func beginPlayback() throws {
        let session = AVAudioSession.sharedInstance()
        try session.setCategory(.playback)
        try session.setActive(true)
    }

    /// Puts back what `AudioService` sets. Never deactivates, for the same
    /// reason it never does: deactivating could notify other apps' sessions.
    static func restoreAmbient() {
        do {
            try AVAudioSession.sharedInstance()
                .setCategory(AudioService.sessionCategory, options: AudioService.sessionOptions)
        } catch {
            logger.error("restoring the ambient session failed: \(error.localizedDescription, privacy: .public)")
        }
    }
}
