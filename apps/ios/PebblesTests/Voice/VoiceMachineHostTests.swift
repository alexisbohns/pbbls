import Foundation
import Testing
@testable import Pebbles

@Suite("Voice machine host and magnéto readout") @MainActor
struct VoiceMachineHostTests {

    private func snapshot(
        _ phase: VoiceMachineSnapshot.Phase, elapsed: TimeInterval = 0, duration: TimeInterval = 42,
        remaining: TimeInterval? = nil, canRecord: Bool = true, canRedo: Bool = true
    ) -> VoiceMachineSnapshot {
        let allowed = VoiceMachinePhaseLogic.allowed(phase)
        return VoiceMachineSnapshot(
            phase: phase, elapsed: elapsed, duration: duration,
            remaining: remaining ?? duration - elapsed, level: 0,
            canRecord: canRecord && allowed.contains(.record), canPlay: allowed.contains(.play),
            canStop: allowed.contains(.stop), canRedo: canRedo && allowed.contains(.redo), date: nil
        )
    }

    // MARK: - Actions

    @Test("VoiceOver offers what the phase allows, in key order")
    func actionsFollowThePhase() {
        #expect(VoiceMachineHost.actions(for: snapshot(.empty, duration: 0)) == [.record])
        #expect(VoiceMachineHost.actions(for: snapshot(.recording, elapsed: 20, duration: 20, remaining: 40))
                == [.stop])
        #expect(VoiceMachineHost.actions(for: snapshot(.playing, elapsed: 21)) == [.stop, .pause, .redo])
        #expect(VoiceMachineHost.actions(for: snapshot(.uploadFailed)) == [.play, .redo, .retryUpload])
        #expect(VoiceMachineHost.actions(for: snapshot(.denied, duration: 0)).isEmpty)
    }

    @Test("an action the context cannot do is not offered")
    func actionsDropWhatTheContextCannotDo() {
        #expect(VoiceMachineHost.actions(for: snapshot(.recorded, canRedo: false)) == [.play])
        #expect(VoiceMachineHost.actions(for: snapshot(.unavailable, duration: 0, canRecord: false)) == [.redo])
    }

    @Test("the host scales down to 0.9 at most, never up")
    func scale() {
        #expect(VoiceMachineHost.scale(forWidth: 393, natural: 340) == 1)
        #expect(abs(VoiceMachineHost.scale(forWidth: 320, natural: 340) - 320.0 / 340.0) < 1e-9)
        #expect(VoiceMachineHost.scale(forWidth: 250, natural: 340) == VoiceMachineHost.minimumScale)
    }

    @Test("the clock runs only while the tape moves")
    func moves() {
        #expect(VoiceMachineHost.moves(.recording))
        #expect(VoiceMachineHost.moves(.playing))
        #expect(!VoiceMachineHost.moves(.paused))
        #expect(!VoiceMachineHost.moves(.recorded))
    }

    @Test("the spoken time left: the minute, to the cap, to the end")
    func spokenTimeLeft() {
        let en = Locale(identifier: "en")
        #expect(VoiceMachineHost.spokenTimeLeft(snapshot(.empty, duration: 0))
                == VoiceTimeFormat.spoken(ms: 60_000))
        #expect(VoiceMachineHost.spokenTimeLeft(snapshot(.recording, elapsed: 20.4, duration: 20.4, remaining: 39.6))
                == VoiceTimeFormat.spoken(ms: 40_000))
        #expect(VoiceMachineHost.spokenTimeLeft(snapshot(.playing, elapsed: 21))
                == VoiceTimeFormat.spoken(ms: 21_000))
        #expect(VoiceTimeFormat.spoken(ms: 21_000, locale: en).contains("21"))
    }

    // MARK: - Readout

    @Test("before a take the display reads the whole minute left")
    func readoutEmpty() {
        let readout = MagnetoReadout(snapshot(.empty, duration: 0))
        #expect(readout.time == "1:00")
        #expect(readout.caption == .left)
        #expect(!readout.isRecording)
    }

    @Test("recording reads the time left, rounded up")
    func readoutRecording() {
        let readout = MagnetoReadout(snapshot(.recording, elapsed: 20.3, duration: 20.3, remaining: 39.7))
        #expect(readout.time == "0:40")
        #expect(readout.caption == .left)
        #expect(readout.isRecording)
        #expect(!readout.isWarning)
    }

    @Test("the last five seconds warn, not the sixth")
    func readoutWarning() {
        #expect(MagnetoReadout(snapshot(.recording, elapsed: 55, duration: 55, remaining: 5)).isWarning)
        #expect(MagnetoReadout(snapshot(.recording, elapsed: 56.5, duration: 56.5, remaining: 3.5)).isWarning)
        #expect(!MagnetoReadout(snapshot(.recording, elapsed: 54.5, duration: 54.5, remaining: 5.5)).isWarning)
    }

    @Test("listening reads the time into the take over its length")
    func readoutListening() {
        let readout = MagnetoReadout(snapshot(.playing, elapsed: 21.8))
        #expect(readout.time == "0:21")
        #expect(readout.caption == .total("/ 0:42"))
        #expect(!readout.isWarning)
        #expect(MagnetoReadout(snapshot(.recorded)).time == "0:00")
    }
}
