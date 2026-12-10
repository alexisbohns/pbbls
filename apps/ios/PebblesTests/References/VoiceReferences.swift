import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// The voice recorder sheet (#1728, #1735), the voice chip and its listening
    /// sheet, and the voice player row at the phone width: both schemes, English and French on Paper.
    @Suite("Voice references") @MainActor
    struct VoiceReferences {
        /// A medium detent on an iPhone 15: about half of 852 pt.
        private static let sheetHeight: CGFloat = 420

        private static func locales(_ scheme: ReferenceScheme) -> Set<ReferenceLocale> {
            scheme == .paper ? [.en, .fr] : [.en]
        }

        private static func config(_ scheme: ReferenceScheme) -> ReferenceConfig {
            ReferenceConfig(scheme: scheme, locales: locales(scheme))
        }

        // MARK: - Views

        /// The sheet as the app draws it, around a machine that reads a literal snapshot (no engines).
        private static func sheet(
            _ state: VoiceRecorder.State, phase: VoiceMachineSnapshot.Phase,
            elapsed: TimeInterval = 0, duration: TimeInterval = 0
        ) -> some View {
            let cap = TimeInterval(VoiceLimits.maxMs / 1000)
            let recording = phase == .recording
            let allowed = VoiceMachinePhaseLogic.allowed(phase)
            let snapshot = VoiceMachineSnapshot(
                phase: phase,
                elapsed: elapsed,
                duration: recording ? elapsed : duration,
                remaining: recording ? cap - elapsed : duration - elapsed,
                level: 0,
                canRecord: allowed.contains(.record),
                canPlay: allowed.contains(.play),
                canStop: allowed.contains(.stop),
                canRedo: allowed.contains(.redo),
                date: nil
            )
            return VoiceRecorderContent(
                state: state, canKeep: VoiceRecorderSheetLogic.canKeep(state: state),
                onKeep: {}, onOpenSettings: {}, scrolls: false,
                machine: { VoiceMachineHost(snapshot: { _ in snapshot }, send: { _ in }) }
            )
            .frame(width: ReferenceConfig.phoneWidth, height: sheetHeight)
            .background(Color.pebbles.surface)
        }

        /// The row as the moment page draws it: on the surface, in the page's gutters.
        private static func row(
            upload: AttachedVoice.UploadState?, player: VoicePlayer.State, progress: Double = 0,
            withControls: Bool = true
        ) -> some View {
            VoicePlayerRowContent(
                upload: upload, playerState: player, progress: progress, durationMs: 42_000,
                onPlay: {}, onSeek: { _ in },
                onRedo: withControls ? {} : nil,
                onRemove: withControls ? {} : nil,
                onRetry: upload == .failed ? {} : nil,
                animatesSpinner: false
            )
            .padding(Spacing.lg)
            .frame(width: ReferenceConfig.phoneWidth, alignment: .leading)
            .background(Color.pebbles.surface)
        }

        /// The chip as a page draws it: leading-aligned on the surface, in the page's gutters.
        private static func chip(upload: AttachedVoice.UploadState?) -> some View {
            VoiceChip(durationMs: 42_000, date: nil, upload: upload, action: {})
                .padding(Spacing.lg)
                .frame(width: ReferenceConfig.phoneWidth, alignment: .leading)
                .background(Color.pebbles.surface)
        }

        /// The listening sheet around a machine that reads a literal snapshot (no engines).
        private static func listeningSheet(
            phase: VoiceMachineSnapshot.Phase, upload: AttachedVoice.UploadState? = nil,
            elapsed: TimeInterval = 0, withControls: Bool = true
        ) -> some View {
            let duration: TimeInterval = 42
            let allowed = VoiceMachinePhaseLogic.allowed(phase)
            let snapshot = VoiceMachineSnapshot(
                phase: phase, elapsed: elapsed, duration: duration, remaining: duration - elapsed, level: 0,
                canRecord: false, canPlay: allowed.contains(.play), canStop: allowed.contains(.stop),
                canRedo: withControls && allowed.contains(.redo), date: nil
            )
            return VoiceListeningContent(
                upload: upload,
                onRetry: upload == .failed ? {} : nil,
                onRemove: withControls ? {} : nil,
                scrolls: false,
                machine: { VoiceMachineHost(snapshot: { _ in snapshot }, send: { _ in }) }
            )
            .frame(width: ReferenceConfig.phoneWidth, height: sheetHeight)
            .background(Color.pebbles.surface)
        }

        // MARK: - Tests

        /// Nothing recorded yet: the record key is the only one lit, Keep waits.
        @Test(arguments: ReferenceScheme.allCases)
        func sheetReady(scheme: ReferenceScheme) {
            ReferenceImage.assertMatches(Self.sheet(.idle, phase: .empty), named: "sheetReady",
                                         config: Self.config(scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func sheetRecording(scheme: ReferenceScheme) {
            ReferenceImage.assertMatches(Self.sheet(.recording, phase: .recording, elapsed: 18),
                                         named: "sheetRecording", config: Self.config(scheme))
        }

        /// A take waiting to be kept: play and redo on the machine, Keep enabled.
        @Test(arguments: ReferenceScheme.allCases)
        func sheetReview(scheme: ReferenceScheme) {
            let recorded = RecordedVoice(fileURL: URL(fileURLWithPath: "/dev/null"), durationMs: 17_000)
            ReferenceImage.assertMatches(Self.sheet(.finished(recorded), phase: .recorded, duration: 17),
                                         named: "sheetReview", config: Self.config(scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func sheetDenied(scheme: ReferenceScheme) {
            ReferenceImage.assertMatches(Self.sheet(.denied, phase: .denied), named: "sheetDenied",
                                         config: Self.config(scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func chipSaved(scheme: ReferenceScheme) {
            ReferenceImage.assertMatches(Self.chip(upload: nil), named: "chipSaved", config: Self.config(scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func chipUploading(scheme: ReferenceScheme) {
            ReferenceImage.assertMatches(Self.chip(upload: .uploading), named: "chipUploading",
                                         config: Self.config(scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func chipFailed(scheme: ReferenceScheme) {
            ReferenceImage.assertMatches(Self.chip(upload: .failed), named: "chipFailed",
                                         config: Self.config(scheme))
        }

        /// A saved voice in the edit form's listening sheet: the machine, then Remove.
        @Test(arguments: ReferenceScheme.allCases)
        func listeningRecorded(scheme: ReferenceScheme) {
            ReferenceImage.assertMatches(Self.listeningSheet(phase: .recorded), named: "listeningRecorded",
                                         config: Self.config(scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func listeningPlaying(scheme: ReferenceScheme) {
            ReferenceImage.assertMatches(Self.listeningSheet(phase: .playing, elapsed: 17),
                                         named: "listeningPlaying", config: Self.config(scheme))
        }

        /// A failed upload: the wording and a tonal Retry under the machine.
        @Test(arguments: ReferenceScheme.allCases)
        func listeningFailed(scheme: ReferenceScheme) {
            ReferenceImage.assertMatches(Self.listeningSheet(phase: .uploadFailed, upload: .failed),
                                         named: "listeningFailed", config: Self.config(scheme))
        }

        /// The moment page: nothing to redo or remove, the redo key is dead.
        @Test
        func listeningReadOnly() {
            ReferenceImage.assertMatches(Self.listeningSheet(phase: .recorded, withControls: false),
                                         named: "listeningReadOnly", config: ReferenceConfig(scheme: .paper))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func rowReady(scheme: ReferenceScheme) {
            ReferenceImage.assertMatches(Self.row(upload: .uploaded, player: .paused, progress: 0.5),
                                         named: "rowReady", config: Self.config(scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func rowUploading(scheme: ReferenceScheme) {
            ReferenceImage.assertMatches(Self.row(upload: .uploading, player: .idle),
                                         named: "rowUploading", config: Self.config(scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func rowFailed(scheme: ReferenceScheme) {
            ReferenceImage.assertMatches(Self.row(upload: .failed, player: .idle),
                                         named: "rowFailed", config: Self.config(scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func rowUnavailable(scheme: ReferenceScheme) {
            ReferenceImage.assertMatches(Self.row(upload: nil, player: .unavailable),
                                         named: "rowUnavailable", config: Self.config(scheme))
        }

        /// A detail screen's plain player: no redo, remove or retry.
        @Test
        func rowPlayerOnly() {
            ReferenceImage.assertMatches(Self.row(upload: nil, player: .playing, progress: 0.25, withControls: false),
                                         named: "rowPlayerOnly", config: ReferenceConfig(scheme: .paper))
        }
    }
}
