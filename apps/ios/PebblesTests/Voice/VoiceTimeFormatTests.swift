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

    @Test("the spoken value follows the locale's plurals")
    func spokenValue() {
        let english = Locale(identifier: "en_US")
        #expect(VoiceTimeFormat.spoken(ms: 42_000, locale: english) == "42 seconds")
        #expect(VoiceTimeFormat.spoken(ms: 1_000, locale: english) == "1 second")
        #expect(VoiceTimeFormat.spoken(ms: 60_000, locale: english) == "1 minute")
        // French sets the number and the unit apart with a no-break space.
        let french = VoiceTimeFormat.spoken(ms: 42_000, locale: Locale(identifier: "fr_FR"))
        #expect(french.replacingOccurrences(of: "\u{00A0}", with: " ")
            .replacingOccurrences(of: "\u{202F}", with: " ") == "42 secondes")
    }
}
