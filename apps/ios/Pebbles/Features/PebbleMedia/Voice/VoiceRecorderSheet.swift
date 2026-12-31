import SwiftUI
import UIKit

/// The voice recorder as a native sheet sized to its content (#1728): the voice machine
/// (#1735) under a "Say it" heading. Recording stops by the stop key, at 60 s
/// or on an interruption, and the sheet then stays open on a review step: the
/// person can listen, redo, or press Keep, which is the only thing that hands
/// the take to `onDone`.
///
/// Calling rules: the sheet owns its `VoiceRecorder` and `VoicePlayer` and
/// discards the take when it goes away without a kept recording (a dropped
/// recorder would keep the microphone open). After `onDone` it never discards:
/// the file now belongs to the caller's upload coordinator.
///
/// `onCancel` runs once when the user leaves without keeping, whether by
/// Cancel (after a question, if there is a take) or by dismissal.
struct VoiceRecorderSheet: View {
    @State private var model: VoiceRecorderSheetModel
    /// Set when the user goes to Settings from the denied message.
    @State private var didOpenSettings = false
    @State private var asksToDiscard = false
    /// The content column's measured height; the detent follows it so Keep is never below the fold.
    @State private var contentHeight = VoiceSheetDetent.initialContentHeight
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.dismiss) private var dismiss

    /// `keepsOnStop`: the take goes to `onDone` as it stops, without the review step.
    init(keepsOnStop: Bool = false, onDone: @escaping (RecordedVoice) -> Void, onCancel: @escaping () -> Void) {
        _model = State(initialValue: VoiceRecorderSheetModel(
            recorder: VoiceRecorder(capture: SystemVoiceCapture()),
            player: VoicePlayer(),
            keepsOnStop: keepsOnStop,
            onDone: onDone,
            onCancel: onCancel
        ))
    }

    var body: some View {
        NavigationStack {
            VoiceRecorderContent(
                state: model.recorder.state,
                canKeep: model.canKeep,
                onKeep: keep,
                onOpenSettings: openSettings,
                showsKeep: !model.keepsOnStop,
                machine: { VoiceMachineHost(model: model.machine).disabled(model.isHandled) }
            )
            .onPreferenceChange(VoiceSheetContentHeightKey.self) { height in
                if height > 0 { contentHeight = height }
            }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    PebbleToolbarButton("Cancel") { cancel() }
                }
            }
        }
        .presentationDetents(VoiceSheetDetent.detents(forContentHeight: contentHeight))
        .presentationDragIndicator(.visible)
        .interactiveDismissDisabled(VoiceRecorderSheetLogic.blocksSwipeDismiss(state: model.recorder.state))
        .pebblesScreen()
        .confirmationDialog("Discard this recording?", isPresented: $asksToDiscard, titleVisibility: .visible) {
            Button("Discard", role: .destructive) { model.cancel() }
            Button("Cancel", role: .cancel) {}
        }
        .onChange(of: model.recorder.state) { _, _ in model.recorderStateDidChange() }
        // Coming back from Settings with the microphone allowed: start over from
        // the record key instead of leaving the old refusal on screen.
        .onChange(of: scenePhase) { _, phase in
            let reset = VoiceRecorderSheetLogic.shouldResetDenied(
                phase: phase, didOpenSettings: didOpenSettings, state: model.recorder.state
            )
            if reset {
                didOpenSettings = false
                model.recorder.discard()
            }
        }
        .onDisappear { model.cancel() }
    }

    private func keep() {
        if model.keep() { dismiss() }
    }

    private func cancel() {
        if model.needsDiscardConfirmation {
            asksToDiscard = true
        } else {
            model.cancel()
        }
    }

    private func openSettings() {
        guard let url = URL(string: UIApplication.openSettingsURLString) else { return }
        didOpenSettings = true
        UIApplication.shared.open(url)
    }
}

/// The sheet's body drawn from plain values and a machine view, so a preview
/// or a reference render can show any state without a microphone.
struct VoiceRecorderContent<Machine: View>: View {
    let state: VoiceRecorder.State
    let canKeep: Bool
    let onKeep: () -> Void
    let onOpenSettings: () -> Void
    /// The reference render cannot draw a `ScrollView`; the app always scrolls
    /// (at accessibility sizes the message and the button outgrow the detent).
    var scrolls = true
    var showsKeep = true
    @ViewBuilder let machine: () -> Machine

    var body: some View {
        if scrolls {
            GeometryReader { proxy in
                ScrollView {
                    column
                        .reportsVoiceSheetContentHeight()
                        .frame(minHeight: proxy.size.height, alignment: .top)
                }
                .scrollBounceBehavior(.basedOnSize)
            }
        } else {
            column.frame(maxHeight: .infinity, alignment: .top)
        }
    }

    private var column: some View {
        VStack(spacing: Spacing.lg) {
            Text("Say it")
                .pebblesFont(.headline)
                .foregroundStyle(Color.pebbles.onSurface)
                .accessibilityAddTraits(.isHeader)
            machineRow
            message
            if showsKeep, state != .denied {
                Button(action: onKeep) { Text("Keep") }
                    .buttonStyle(PebblesPrimaryButtonStyle())
                    .disabled(!canKeep)
                    .padding(.horizontal, Spacing.lg)
            }
        }
        .padding(.top, Spacing.md)
        .padding(.bottom, Spacing.lg)
        .frame(maxWidth: .infinity)
    }

    /// The machine at its natural size, scaled down to the width and no further
    /// than the host allows; narrower than that, it scrolls sideways.
    @ViewBuilder
    private var machineRow: some View {
        if scrolls {
            ViewThatFits(in: .horizontal) {
                machine()
                ScrollView(.horizontal) { machine() }
                    .scrollIndicators(.hidden)
            }
        } else {
            machine()
        }
    }

    /// Under the machine: why it cannot record, and how to fix it.
    @ViewBuilder
    private var message: some View {
        switch state {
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
            .padding(.horizontal, Spacing.lg)
        case .failed:
            Text("Recording didn't start. Try again.")
                .pebblesFont(.subhead)
                .foregroundStyle(Color.pebbles.onSurfaceVariant)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.horizontal, Spacing.lg)
        case .idle, .recording, .finished:
            EmptyView()
        }
    }
}

#if DEBUG
private func previewSnapshot(_ phase: VoiceMachineSnapshot.Phase, duration: TimeInterval = 0) -> VoiceMachineSnapshot {
    let allowed = VoiceMachinePhaseLogic.allowed(phase)
    return VoiceMachineSnapshot(
        phase: phase, elapsed: 0, duration: duration, remaining: duration, level: 0,
        canRecord: allowed.contains(.record), canPlay: allowed.contains(.play),
        canStop: allowed.contains(.stop), canRedo: allowed.contains(.redo), date: nil
    )
}

#Preview("Ready") {
    VoiceRecorderContent(state: .idle, canKeep: false, onKeep: {}, onOpenSettings: {},
        machine: { VoiceMachineHost(snapshot: { _ in previewSnapshot(.empty) }, send: { _ in }) }
    )
    .background(Color.pebbles.surface)
}

#Preview("Review") {
    let take = RecordedVoice(fileURL: URL(fileURLWithPath: "/dev/null"), durationMs: 17_000)
    VoiceRecorderContent(state: .finished(take), canKeep: true, onKeep: {}, onOpenSettings: {},
        machine: { VoiceMachineHost(snapshot: { _ in previewSnapshot(.recorded, duration: 17) }, send: { _ in }) }
    )
    .background(Color.pebbles.surface)
}

#Preview("Denied") {
    VoiceRecorderContent(state: .denied, canKeep: false, onKeep: {}, onOpenSettings: {},
        machine: { VoiceMachineHost(snapshot: { _ in previewSnapshot(.denied) }, send: { _ in }) }
    )
    .background(Color.pebbles.surface)
}
#endif
