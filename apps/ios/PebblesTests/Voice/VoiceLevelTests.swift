import Testing
@testable import Pebbles

@Suite("Voice level")
struct VoiceLevelTests {

    @Test("silence and anything below the floor read zero")
    func floor() {
        #expect(VoiceLevel.normalized(decibels: -160) == 0)
        #expect(VoiceLevel.normalized(decibels: -50) == 0)
    }

    @Test("the range between the floor and full scale is linear")
    func linear() {
        #expect(VoiceLevel.normalized(decibels: -25) == 0.5)
    }

    @Test("full scale and anything above it read one")
    func ceiling() {
        #expect(VoiceLevel.normalized(decibels: 0) == 1)
        #expect(VoiceLevel.normalized(decibels: 3) == 1)
    }
}
