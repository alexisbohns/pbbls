import Foundation

/// Turns the meters' decibels into the 0...1 loudness the voice machine draws.
enum VoiceLevel {

    /// Quieter than this reads as silence.
    private static let floorDecibels: Float = -50

    /// −50 dB up to 0 dB, linearly, clamped to 0...1. `AVAudioRecorder` and
    /// `AVAudioPlayer` report power in dB, with −160 as the floor.
    static func normalized(decibels: Float) -> Double {
        let span = Double(decibels - floorDecibels) / Double(-floorDecibels)
        return min(max(span, 0), 1)
    }
}
