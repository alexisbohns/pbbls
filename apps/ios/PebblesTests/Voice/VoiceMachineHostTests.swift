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

    @Test("the clock runs only while the tape moves", arguments: [
        (VoiceMachineSnapshot.Phase.empty, false), (.recording, true), (.recorded, false), (.playing, true),
        (.paused, false), (.finished, false), (.loading, false), (.unavailable, false), (.denied, false),
        (.uploading, false), (.uploadFailed, false)
    ])
    func moves(phase: VoiceMachineSnapshot.Phase, moves: Bool) {
        #expect(VoiceMachineHost.moves(phase) == moves)
    }

    @Test("at rest a frame draws what the host read, so a phase change at rest reaches the skin")
    func frameAtRest() {
        var reads = 0
        let recorded = snapshot(.recorded)
        let frame = VoiceMachineHost.frameSnapshot(resting: recorded, now: .now) { _ in
            reads += 1
            return self.snapshot(.empty, duration: 0)
        }
        #expect(frame == recorded)
        #expect(reads == 0)
    }

    @Test("while the tape moves a frame reads a fresh snapshot")
    func frameWhileMoving() {
        let later = snapshot(.playing, elapsed: 22)
        let frame = VoiceMachineHost.frameSnapshot(resting: snapshot(.playing, elapsed: 21), now: .now) { _ in later }
        #expect(frame == later)
    }

    @Test("VoiceOver follows the drawn order: record or stop, play or pause, redo, retry")
    func actionsInDrawnOrder() {
        #expect(VoiceMachineHost.actions(for: snapshot(.paused, elapsed: 21)) == [.stop, .play, .redo])
        #expect(VoiceMachineHost.actions(for: snapshot(.unavailable, duration: 0)) == [.record, .redo])
    }

    @Test("a value only where it describes the element")
    func values() {
        let recording = snapshot(.recording, elapsed: 20.4, duration: 20.4, remaining: 39.6)
        #expect(VoiceMachineHost.value(for: .stop, in: recording)
                == "\(VoiceTimeFormat.spoken(ms: 40_000)) left")
        let playing = snapshot(.playing, elapsed: 21.8)
        let expected = "\(VoiceTimeFormat.spoken(ms: 21_000)) of \(VoiceTimeFormat.spoken(ms: 42_000))"
        #expect(VoiceMachineHost.value(for: .pause, in: playing) == expected)
        #expect(VoiceMachineHost.value(for: .play, in: snapshot(.paused, elapsed: 21.8)) == expected)
        #expect(VoiceMachineHost.value(for: .stop, in: playing) == nil)
        #expect(VoiceMachineHost.value(for: .record, in: snapshot(.empty, duration: 0)) == nil)
        #expect(VoiceMachineHost.value(for: .redo, in: playing) == nil)
        #expect(VoiceMachineHost.value(for: .retryUpload, in: snapshot(.uploadFailed)) == nil)
    }

    // MARK: - Record key

    @Test("the record key: stop while recording, record where allowed, dead otherwise", arguments: [
        (VoiceMachineSnapshot.Phase.empty, true, VoiceMachineIntent?.some(.record)),
        (.empty, false, nil),
        (.recording, true, .stop),
        (.recorded, true, nil),
        (.playing, true, nil),
        (.paused, true, nil),
        (.finished, true, nil),
        (.loading, true, nil),
        (.unavailable, true, .record),
        (.unavailable, false, nil),
        (.denied, true, nil),
        (.uploading, true, nil),
        (.uploadFailed, true, nil)
    ])
    func recordKey(phase: VoiceMachineSnapshot.Phase, recorderPresent: Bool, intent: VoiceMachineIntent?) {
        let duration: TimeInterval = phase == .recording ? 20 : 42
        let s = snapshot(phase, elapsed: phase == .recording ? 20 : 0, duration: duration,
                         remaining: phase == .recording ? 40 : nil, canRecord: recorderPresent)
        #expect(MagnetoSkin.recordKeyIntent(s) == intent)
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
