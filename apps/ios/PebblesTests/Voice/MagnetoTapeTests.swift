import SwiftUI
import Testing
@testable import Pebbles

@Suite("Magneto tape geometry")
struct MagnetoTapeTests {

    private static func snapshot(
        _ phase: VoiceMachineSnapshot.Phase,
        elapsed: TimeInterval = 0,
        duration: TimeInterval = 0
    ) -> VoiceMachineSnapshot {
        VoiceMachineSnapshot(
            phase: phase,
            elapsed: elapsed,
            duration: duration,
            remaining: max(0, duration - elapsed),
            level: 0,
            canRecord: false,
            canPlay: false,
            canStop: false,
            canRedo: false,
            date: nil
        )
    }

    private func expectClose(_ value: CGFloat, _ expected: CGFloat) {
        #expect(abs(value - expected) < 0.01, "\(value) is not within 0.01 of \(expected)")
    }

    @Test("A bare hub holds no tape and a full minute fills the reel")
    func packRadiusEnds() {
        expectClose(MagnetoTape.packRadius(seconds: 0), 15)
        expectClose(MagnetoTape.packRadius(seconds: 60), 40)
    }

    @Test("The pack's area grows linearly with the seconds on it")
    func packRadiusIsAreaLinear() {
        let bare: Double = 15 * 15
        let full: Double = 40 * 40
        let expected: Double = (bare + (full - bare) / 4).squareRoot()
        expectClose(MagnetoTape.packRadius(seconds: 15), CGFloat(expected))
    }

    @Test("Seconds outside the minute are clamped")
    func packRadiusClamps() {
        expectClose(MagnetoTape.packRadius(seconds: -3), 15)
        expectClose(MagnetoTape.packRadius(seconds: 90), 40)
    }

    @Test("While recording the supply holds what is left of the minute")
    func recording() {
        let reels = MagnetoTape.reels(Self.snapshot(.recording, elapsed: 20))
        expectClose(reels.supply, MagnetoTape.packRadius(seconds: 40))
        expectClose(reels.takeUp, MagnetoTape.packRadius(seconds: 20))
    }

    @Test("A recorded take at rest holds the whole take on the supply")
    func recordedAtRest() {
        let reels = MagnetoTape.reels(Self.snapshot(.recorded, elapsed: 0, duration: 42))
        expectClose(reels.supply, MagnetoTape.packRadius(seconds: 42))
        expectClose(reels.takeUp, 15)
    }

    @Test("A full minute recorded: the supply held it all at rest, the take-up holds it at the cap")
    func fullMinute() {
        let recorded = MagnetoTape.reels(Self.snapshot(.recorded, elapsed: 0, duration: 60))
        expectClose(recorded.supply, MagnetoTape.packRadius(seconds: 60))
        expectClose(recorded.takeUp, MagnetoTape.hubRadius)

        let atCap = MagnetoTape.reels(Self.snapshot(.recording, elapsed: 60, duration: 60))
        expectClose(atCap.supply, MagnetoTape.hubRadius)
        expectClose(atCap.takeUp, MagnetoTape.packRadius(seconds: 60))
    }

    @Test("While playing the tape moves from supply to take-up")
    func playing() {
        let reels = MagnetoTape.reels(Self.snapshot(.playing, elapsed: 10, duration: 42))
        expectClose(reels.supply, MagnetoTape.packRadius(seconds: 32))
        expectClose(reels.takeUp, MagnetoTape.packRadius(seconds: 10))
    }

    @Test("Empty holds a full minute on the supply and nothing on the take-up")
    func empty() {
        let reels = MagnetoTape.reels(Self.snapshot(.empty))
        expectClose(reels.supply, 40)
        expectClose(reels.takeUp, 15)
    }

    @Test("A phase with no voice yet reads as empty")
    func noVoiceYet() {
        for phase: VoiceMachineSnapshot.Phase in [.loading, .unavailable, .denied] {
            let reels = MagnetoTape.reels(Self.snapshot(phase))
            expectClose(reels.supply, 40)
            expectClose(reels.takeUp, 15)
        }
    }

    @Test("The reels turn 120 degrees per second of elapsed time while recording or playing")
    func angleMoves() {
        let recording = MagnetoTape.angle(Self.snapshot(.recording, elapsed: 2.5), reduceMotion: false)
        let playing = MagnetoTape.angle(Self.snapshot(.playing, elapsed: 5, duration: 30), reduceMotion: false)
        #expect(abs(recording.degrees - 300) < 0.001)
        #expect(abs(playing.degrees - 600) < 0.001)
    }

    @Test("Pausing holds the angle: paused and playing at the same position agree")
    func angleHoldsOnPause() {
        let paused = MagnetoTape.angle(Self.snapshot(.paused, elapsed: 10, duration: 42), reduceMotion: false)
        let playing = MagnetoTape.angle(Self.snapshot(.playing, elapsed: 10, duration: 42), reduceMotion: false)
        #expect(abs(paused.degrees - 1200) < 0.001)
        #expect(paused == playing)
    }

    @Test("Where nothing has moved the angle is zero")
    func angleAtRest() {
        for phase: VoiceMachineSnapshot.Phase in [.empty, .recorded] {
            let angle = MagnetoTape.angle(Self.snapshot(phase, elapsed: 0, duration: 10), reduceMotion: false)
            #expect(angle == .zero)
        }
    }

    @Test("Reduce motion keeps the reels still")
    func angleReduceMotion() {
        let recording = MagnetoTape.angle(Self.snapshot(.recording, elapsed: 20), reduceMotion: true)
        let playing = MagnetoTape.angle(Self.snapshot(.playing, elapsed: 5, duration: 30), reduceMotion: true)
        #expect(recording == .zero)
        #expect(playing == .zero)
    }
}
