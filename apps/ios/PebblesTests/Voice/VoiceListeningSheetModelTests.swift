import Foundation
import Testing
@testable import Pebbles

@MainActor
@Suite("Voice listening sheet model")
struct VoiceListeningSheetModelTests {

    private static let note = VoiceNote(id: UUID(), storagePath: "u/v/voice.m4a", durationMs: 42_000)

    @MainActor
    private final class Rig {
        let engine = FakeEngine()
        let player: VoicePlayer
        var model: VoiceListeningSheetModel!
        var firstPlayCalls = 0
        var retryCalls = 0
        let t0 = ContinuousClock.now

        init(voice: FormVoice = .existing(VoiceListeningSheetModelTests.note), allowsRedo: Bool = true) {
            let engine = self.engine
            player = VoicePlayer(
                clock: ManualTestClock(), makeEngine: { _ in engine }, download: { $0 },
                beginSession: {}, restoreSession: {}
            )
            model = VoiceListeningSheetModel(
                voice: voice, player: player, date: nil, allowsRedo: allowsRedo,
                onFirstPlay: { [unowned self] in firstPlayCalls += 1 },
                onRetry: { [unowned self] in retryCalls += 1 }
            )
        }

        func snapshot() -> VoiceMachineSnapshot { model.machine.snapshot(now: t0) }

        func startPlaying() {
            player.load(local: FileManager.default.temporaryDirectory.appendingPathComponent("v.m4a"))
            player.toggle()
        }
    }

    private func pending(_ state: AttachedVoice.UploadState) -> FormVoice {
        .pending(AttachedVoice(id: UUID(), localURL: nil, durationMs: 17_000, state: state))
    }

    @Test
    func dismissingTheSheetStopsAPlayingVoice() {
        let rig = Rig()
        rig.startPlaying()
        #expect(rig.player.state == .playing)
        rig.model.didDismiss()
        #expect(rig.player.state == .ready)
        #expect(rig.player.progress == 0)
    }

    @Test
    func dismissingTheSheetCancelsALoadInFlight() {
        let rig = Rig()
        // A pending load leaves the player loading; stopping it rests the player at idle.
        rig.player.load(local: FileManager.default.temporaryDirectory.appendingPathComponent("v.m4a"))
        rig.model.didDismiss()
        #expect(rig.player.state != .playing)
    }

    @Test
    func aListeningOnlyMachineNeverAllowsRecord() {
        for voice in [FormVoice.existing(Self.note), pending(.uploaded), pending(.failed), pending(.uploading)] {
            let rig = Rig(voice: voice)
            #expect(!rig.snapshot().canRecord)
            rig.model.machine.send(.record)
            #expect(rig.player.state == .idle)
        }
    }

    @Test
    func redoIsNotAllowedWhenTheCallerGivesNoRedo() {
        let rig = Rig(allowsRedo: false)
        #expect(!rig.snapshot().canRedo)
        rig.model.machine.send(.redo)
        #expect(!rig.model.asksToRedo)
    }

    @Test
    func redoAsksBeforeAnythingIsReplaced() {
        let rig = Rig()
        #expect(rig.snapshot().canRedo)
        rig.model.machine.send(.redo)
        #expect(rig.model.asksToRedo)
    }

    @Test
    func theFirstPlayUsesTheCallersLoadingPath() {
        let rig = Rig()
        rig.model.machine.send(.play)
        #expect(rig.firstPlayCalls == 1)
    }

    @Test
    func theMachineFollowsTheOwnersUploadState() {
        let rig = Rig(voice: pending(.uploading))
        #expect(rig.snapshot().phase == .uploading)
        rig.model.update(voice: pending(.failed))
        #expect(rig.snapshot().phase == .uploadFailed)
        #expect(rig.model.upload == .failed)
    }

    @Test
    func aSavedVoiceHasNoUploadState() {
        let rig = Rig()
        #expect(rig.model.upload == nil)
        #expect(rig.model.durationMs == 42_000)
        #expect(rig.snapshot().phase == .recorded)
    }

    @Test
    func aConfirmedRemoveWaitsForTheSheetToClose() {
        var followUp = VoiceListeningFollowUp()
        #expect(followUp.take() == nil)

        followUp.ask(.remove)
        #expect(followUp.pending == .remove)
        #expect(followUp.take() == .remove)
        // Once: a second dismissal runs nothing.
        #expect(followUp.take() == nil)
    }

    @Test
    func aConfirmedRedoIsNotARemove() {
        var followUp = VoiceListeningFollowUp()
        followUp.ask(.redo)
        #expect(followUp.take() == .redo)
        #expect(followUp.take() == nil)
    }

    @Test
    func theRetryKeyReachesTheCallersRetry() {
        let rig = Rig(voice: pending(.failed))
        rig.model.machine.send(.retryUpload)
        #expect(rig.retryCalls == 1)
    }
}
