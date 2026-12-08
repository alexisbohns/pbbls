import Foundation

/// How long a moment's voice note may run, in milliseconds. The database
/// enforces the same bounds (`moment_voices.duration_ms`); the recorder and
/// the picker check them first so the user never meets the server's error.
enum VoiceLimits {
    static let maxMs = 60_000
    static let minMs = 1_000
}
