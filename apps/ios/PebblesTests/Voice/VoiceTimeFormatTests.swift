import Foundation
import Testing
@testable import Pebbles

@Suite("Voice time format")
struct VoiceTimeFormatTests {

    @Test("clock writes whole seconds as m:ss", arguments: [
        (0, "0:00"), (999, "0:00"), (1_000, "0:01"), (42_000, "0:42"), (59_999, "0:59"),
        (60_000, "1:00"), (65_000, "1:05"), (-5, "0:00")
    ])
    func clock(ms: Int, expected: String) {
        #expect(VoiceTimeFormat.clock(ms: ms) == expected)
    }

    @Test("the countdown reads whole seconds as m:ss")
    func countdownClock() {
        #expect(VoiceTimeFormat.clock(seconds: 60) == "1:00")
        #expect(VoiceTimeFormat.clock(seconds: 42) == "0:42")
        #expect(VoiceTimeFormat.clock(seconds: 0) == "0:00")
    }

    @Test("elapsed time follows progress, clamped to the voice")
    func elapsed() {
        #expect(VoiceTimeFormat.elapsedMs(progress: 0.5, durationMs: 42_000) == 21_000)
        #expect(VoiceTimeFormat.clock(ms: VoiceTimeFormat.elapsedMs(progress: 0.5, durationMs: 42_000)) == "0:21")
        #expect(VoiceTimeFormat.elapsedMs(progress: 0, durationMs: 42_000) == 0)
        #expect(VoiceTimeFormat.elapsedMs(progress: 1.4, durationMs: 42_000) == 42_000)
        #expect(VoiceTimeFormat.elapsedMs(progress: -1, durationMs: 42_000) == 0)
    }

    @Test("the countdown's spoken value follows the locale's plurals")
    func spokenCountdown() {
        let english = Locale(identifier: "en_US")
        #expect(VoiceTimeFormat.countdownValue(seconds: 42, locale: english) == "42 seconds")
        #expect(VoiceTimeFormat.countdownValue(seconds: 1, locale: english) == "1 second")
        #expect(VoiceTimeFormat.countdownValue(seconds: 60, locale: english) == "1 minute")
        // French sets the number and the unit apart with a no-break space.
        let french = VoiceTimeFormat.countdownValue(seconds: 42, locale: Locale(identifier: "fr_FR"))
        #expect(french.replacingOccurrences(of: "\u{00A0}", with: " ")
            .replacingOccurrences(of: "\u{202F}", with: " ") == "42 secondes")
    }
}
