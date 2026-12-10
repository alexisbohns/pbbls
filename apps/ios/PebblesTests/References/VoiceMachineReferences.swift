import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// The magnéto (#1735) through the host, one literal snapshot per phase, no
    /// engines: both schemes, English and French on Paper, and recording at
    /// 320 pt (Display Zoom), where the host scales it down.
    @Suite("Voice machine references") @MainActor
    struct VoiceMachineReferences {

        private static func config(_ scheme: ReferenceScheme, width: CGFloat = ReferenceConfig.phoneWidth)
            -> ReferenceConfig {
            ReferenceConfig(scheme: scheme, locales: scheme == .paper ? [.en, .fr] : [.en], width: width)
        }

        /// The host as a sheet draws it: on the surface, with room for the cast shadow.
        private static func machine(_ snapshot: VoiceMachineSnapshot) -> some View {
            VoiceMachineHost(snapshot: { _ in snapshot }, send: { _ in })
                .padding(.vertical, Spacing.lg)
                .frame(maxWidth: .infinity)
                .background(Color.pebbles.surface)
        }

        private static func snapshot(
            _ phase: VoiceMachineSnapshot.Phase, elapsed: TimeInterval = 0, duration: TimeInterval = 42
        ) -> VoiceMachineSnapshot {
            let cap = TimeInterval(VoiceLimits.maxMs / 1000)
            let recording = phase == .recording
            let allowed = VoiceMachinePhaseLogic.allowed(phase)
            return VoiceMachineSnapshot(
                phase: phase,
                elapsed: elapsed,
                duration: recording ? elapsed : duration,
                remaining: recording ? cap - elapsed : duration - elapsed,
                level: 0,
                canRecord: allowed.contains(.record),
                canPlay: allowed.contains(.play),
                canStop: allowed.contains(.stop),
                canRedo: allowed.contains(.redo),
                date: nil,
                secondsLeft: recording ? Int((cap - elapsed).rounded(.up)) : 0,
                isNearCap: recording && cap - elapsed <= 5
            )
        }

        private func check(_ snapshot: VoiceMachineSnapshot, _ name: String, _ scheme: ReferenceScheme) {
            ReferenceImage.assertMatches(Self.machine(snapshot), named: name, config: Self.config(scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func empty(scheme: ReferenceScheme) {
            check(Self.snapshot(.empty, duration: 0), "machineEmpty", scheme)
        }

        @Test(arguments: ReferenceScheme.allCases)
        func recording20(scheme: ReferenceScheme) {
            check(Self.snapshot(.recording, elapsed: 20), "machineRecording20", scheme)
        }

        /// The last five seconds: the digits turn to `error`.
        @Test(arguments: ReferenceScheme.allCases)
        func recording56(scheme: ReferenceScheme) {
            check(Self.snapshot(.recording, elapsed: 56), "machineRecording56", scheme)
        }

        @Test(arguments: ReferenceScheme.allCases)
        func recorded(scheme: ReferenceScheme) {
            check(Self.snapshot(.recorded), "machineRecorded", scheme)
        }

        @Test(arguments: ReferenceScheme.allCases)
        func playing(scheme: ReferenceScheme) {
            check(Self.snapshot(.playing, elapsed: 21), "machinePlaying", scheme)
        }

        @Test(arguments: ReferenceScheme.allCases)
        func paused(scheme: ReferenceScheme) {
            check(Self.snapshot(.paused, elapsed: 21), "machinePaused", scheme)
        }

        @Test(arguments: ReferenceScheme.allCases)
        func finished(scheme: ReferenceScheme) {
            check(Self.snapshot(.finished), "machineFinished", scheme)
        }

        @Test(arguments: ReferenceScheme.allCases)
        func uploading(scheme: ReferenceScheme) {
            check(Self.snapshot(.uploading), "machineUploading", scheme)
        }

        @Test(arguments: ReferenceScheme.allCases)
        func uploadFailed(scheme: ReferenceScheme) {
            check(Self.snapshot(.uploadFailed), "machineUploadFailed", scheme)
        }

        @Test(arguments: ReferenceScheme.allCases)
        func denied(scheme: ReferenceScheme) {
            check(Self.snapshot(.denied, duration: 0), "machineDenied", scheme)
        }

        /// Display Zoom: 320 pt offers less than 340, the host scales to 0.94.
        @Test
        func recordingNarrow() {
            ReferenceImage.assertMatches(Self.machine(Self.snapshot(.recording, elapsed: 20)),
                                         named: "machineRecordingNarrow",
                                         config: Self.config(.paper, width: 320))
        }
    }
}
