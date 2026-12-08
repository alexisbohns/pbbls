import SwiftUI
import UIKit

/// The voice recorder as a native medium sheet (#1728). Opens on a large
/// record button; recording shows the 60 s countdown and Stop; the sheet hands
/// the finished recording to `onDone` the moment it exists (redo lives on the
/// player row, so there is no keep/redo step here).
///
/// Calling rules: the sheet owns its `VoiceRecorder` and `discard()`s it when
/// it goes away without a kept recording (a dropped recorder would keep the
/// microphone open). After `onDone` it never discards: the file now belongs to
/// the caller's upload coordinator.
///
/// `onCancel` runs once when the user leaves without a recording, whether by
/// Cancel or by swiping the sheet down.
struct VoiceRecorderSheet: View {
    let onDone: (RecordedVoice) -> Void
    let onCancel: () -> Void

    @State private var recorder = VoiceRecorder(capture: SystemVoiceCapture())
    /// True once the sheet has handed its recording over or been cancelled.
    @State private var isHandled = false
    @Environment(\.scenePhase) private var scenePhase

    var body: some View {
        NavigationStack {
            VoiceRecorderContent(
                state: recorder.state,
                remainingSeconds: recorder.remainingSeconds,
                onStart: { Task { await recorder.start() } },
                onStop: { recorder.stop() },
                onOpenSettings: openSettings
            )
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    PebbleToolbarButton("Cancel") { cancel() }
                }
            }
        }
        .presentationDetents([.medium])
        .presentationDragIndicator(.visible)
        .pebblesScreen()
        .onChange(of: recorder.state) { _, state in
            guard case .finished(let recorded) = state, !isHandled else { return }
            isHandled = true
            onDone(recorded)
        }
        // Coming back from Settings with the microphone allowed: start over from
        // the record button instead of leaving the old refusal on screen.
        .onChange(of: scenePhase) { _, phase in
            if phase == .active, recorder.state == .denied { recorder.discard() }
        }
        .onDisappear {
            guard !isHandled else { return }
            isHandled = true
            recorder.discard()
            onCancel()
        }
    }

    private func cancel() {
        guard !isHandled else { return }
        isHandled = true
        recorder.discard()
        onCancel()
    }

    private func openSettings() {
        guard let url = URL(string: UIApplication.openSettingsURLString) else { return }
        UIApplication.shared.open(url)
    }
}

/// The sheet's body drawn from plain values, so a preview or a reference
/// render can show any state without a microphone.
struct VoiceRecorderContent: View {
    let state: VoiceRecorder.State
    let remainingSeconds: Int
    let onStart: () -> Void
    let onStop: () -> Void
    let onOpenSettings: () -> Void

    @ScaledMetric(relativeTo: .largeTitle) private var recordSide: CGFloat = 88

    var body: some View {
        VStack(spacing: Spacing.xl) {
            Text("Say it")
                .pebblesFont(.headline)
                .foregroundStyle(Color.pebbles.onSurface)
                .accessibilityAddTraits(.isHeader)
            Spacer(minLength: 0)
            centrepiece
            Spacer(minLength: 0)
        }
        .padding(.horizontal, Spacing.lg)
        .padding(.top, Spacing.md)
        .padding(.bottom, Spacing.lg)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
    }

    @ViewBuilder
    private var centrepiece: some View {
        switch state {
        case .recording:
            VStack(spacing: Spacing.xl) {
                countdown
                stopButton
            }
        case .denied:
            VStack(spacing: Spacing.lg) {
                Text("Pebbles can't use the microphone. Allow it in Settings to record a voice.")
                    .pebblesFont(.body)
                    .foregroundStyle(Color.pebbles.onSurfaceVariant)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
                Button(action: onOpenSettings) { Text("Open Settings") }
                    .buttonStyle(PebblesPrimaryButtonStyle())
            }
        case .failed:
            VStack(spacing: Spacing.lg) {
                Text("Recording didn't start. Try again.")
                    .pebblesFont(.subhead)
                    .foregroundStyle(Color.pebbles.onSurfaceVariant)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
                recordButton
            }
        case .idle, .finished:
            recordButton
        }
    }

    private var recordButton: some View {
        Button(action: onStart) {
            PbblsGlyphView(.microphone, size: 36, relativeTo: .largeTitle,
                           style: AnyShapeStyle(Color.pebbles.onPrimary))
                .frame(width: recordSide, height: recordSide)
                .background(Circle().fill(Color.pebbles.primary))
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Record a voice")
    }

    /// The largest element of the sheet, in the Spine's `title` rank.
    private var countdown: some View {
        Text(verbatim: VoiceTimeFormat.clock(seconds: remainingSeconds))
            .spineType(.title)
            .monospacedDigit()
            .foregroundStyle(Color.pebbles.onSurface)
            .accessibilityLabel("Time left")
            .accessibilityValue(Text(verbatim: VoiceTimeFormat.countdownValue(seconds: remainingSeconds)))
            .accessibilityAddTraits(.updatesFrequently)
    }

    private var stopButton: some View {
        Button(action: onStop) {
            HStack(spacing: Spacing.sm) {
                PbblsGlyphView(.stopCircle, .row)
                Text("Stop")
            }
        }
        .buttonStyle(PebblesPrimaryButtonStyle())
    }
}

#Preview("Idle") {
    VoiceRecorderContent(state: .idle, remainingSeconds: 60, onStart: {}, onStop: {}, onOpenSettings: {})
        .background(Color.pebbles.surface)
}

#Preview("Recording") {
    VoiceRecorderContent(state: .recording, remainingSeconds: 42, onStart: {}, onStop: {}, onOpenSettings: {})
        .background(Color.pebbles.surface)
}

#Preview("Denied") {
    VoiceRecorderContent(state: .denied, remainingSeconds: 60, onStart: {}, onStop: {}, onOpenSettings: {})
        .background(Color.pebbles.surface)
}
