import Foundation

/// How a voice note's time is written: the `m:ss` of the countdown and the
/// player row, and the spoken form VoiceOver reads. Pure, so the sheet and the
/// row share one reading and a test pins it.
enum VoiceTimeFormat {

    /// `m:ss` of a length in milliseconds, whole seconds rounded down:
    /// `0 → "0:00"`, `42_000 → "0:42"`, `60_000 → "1:00"`. Negative reads as zero.
    static func clock(ms: Int) -> String {
        let total = max(ms, 0) / 1000
        return "\(total / 60):" + String(format: "%02d", total % 60)
    }

    /// `m:ss` of a whole-second count (the recorder's countdown).
    static func clock(seconds: Int) -> String {
        clock(ms: max(seconds, 0) * 1000)
    }

    /// The milliseconds already played at `progress` (clamped to 0...1) of a
    /// voice that runs `durationMs`.
    static func elapsedMs(progress: Double, durationMs: Int) -> Int {
        let clamped = min(max(progress, 0), 1)
        return Int((clamped * Double(max(durationMs, 0))).rounded())
    }

    /// A length as words for VoiceOver, in the user's language: "42 seconds",
    /// "1 minute, 5 seconds". The system formatter owns the plurals.
    static func spoken(ms: Int, locale: Locale = .current) -> String {
        let seconds = max(ms, 0) / 1000
        return Duration.seconds(seconds).formatted(
            .units(allowed: [.minutes, .seconds], width: .wide).locale(locale)
        )
    }

    /// What VoiceOver reads as the countdown's value.
    static func countdownValue(seconds: Int, locale: Locale = .current) -> String {
        spoken(ms: max(seconds, 0) * 1000, locale: locale)
    }
}
